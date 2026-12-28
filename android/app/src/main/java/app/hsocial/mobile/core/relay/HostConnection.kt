package app.hsocial.mobile.core.relay

import android.content.Context
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.*
import app.hsocial.mobile.core.store.*
import java.io.*
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString

internal val uiDispatcher by lazy {
    if (System.getProperty("java.vm.name") == "Dalvik") Dispatchers.Main.immediate
    else Dispatchers.Default.limitedParallelism(1)
}

private fun now() = System.nanoTime() / 1_000_000

private val http by lazy { OkHttpClient.Builder().followRedirects(false).build() }

object RelaySelector {
    fun rank(candidates: List<String>, probes: Map<String, Int?>, officialOrigins: Set<String> = emptySet()) =
        candidates.mapNotNull(ShortPairingCode::normalizedRelayOrigin).distinct()
            .sortedWith(compareBy({ it in officialOrigins }, { probes[it] ?: Int.MAX_VALUE }))

    fun prioritizedAfterDrop(ranked: List<String>, droppedOrigin: String?, officialOrigins: Set<String> = emptySet()) =
        ranked.sortedWith(compareBy({ it in officialOrigins }, { it == droppedOrigin }))

    fun shouldSwitchToFasterRelay(
        currentOrigin: String,
        currentLatencyMs: Int?,
        candidateOrigin: String,
        candidateLatencyMs: Int?,
    ): Boolean {
        if (
            currentOrigin == candidateOrigin ||
                currentLatencyMs == null ||
                candidateLatencyMs == null ||
                currentLatencyMs <= 0 ||
                candidateLatencyMs <= 0
        )
            return false
        val saved = currentLatencyMs - candidateLatencyMs
        return saved >= 30 && saved * 100L >= currentLatencyMs * 30L
    }

    fun displayName(origin: String): String {
        if (ShortPairingCode.isOfficialRelay(origin)) return "官方免费中继"
        val host = runCatching { URI(origin).host?.lowercase() }.getOrNull() ?: origin
        val key = host.substringBefore('.')
        fun region(prefix: String) = key == prefix || key.startsWith("$prefix-")
        return when {
            region("hk") || key.startsWith("hongkong") -> "香港中继"
            region("sg") || key.startsWith("singapore") -> "新加坡中继"
            region("jp") || key.startsWith("tokyo") -> "日本中继"
            region("us") -> "美国中继"
            region("eu") -> "欧洲中继"
            else -> host
        }
    }
}

class RelayRound(
    candidates: List<String>,
    probes: Map<String, Int?>,
    droppedOrigin: String? = null,
    officialOrigins: Set<String> = emptySet(),
) {
    val remaining =
        RelaySelector.prioritizedAfterDrop(RelaySelector.rank(candidates, probes, officialOrigins), droppedOrigin, officialOrigins)
            .toMutableList()

    fun next() = remaining.removeFirstOrNull()
}

sealed class TransportKind {
    data class Lan(val label: String) : TransportKind()

    data class Relay(val origin: String) : TransportKind()

    val routeLabel
        get() = if (this is Lan) label else displayLabel

    val isLan
        get() = this is Lan

    val relayOrigin
        get() = (this as? Relay)?.origin

    val relayHost
        get() = relayOrigin?.let { if (ShortPairingCode.isOfficialRelay(it)) "官方免费中继" else URI(it).host ?: it }

    val displayLabel
        get() = relayOrigin?.let(RelaySelector::displayName) ?: "局域网"

    val shortLabel
        get() = if (isLan) "局域网直连" else displayLabel

    val compactBadgeLabel
        get() = if (isLan) "局域网" else "中继"
}

typealias ActiveTransport = TransportKind

sealed class ConnectionState(val shortLabel: String) {
    data object Idle : ConnectionState("未连接")

    data object Connecting : ConnectionState("连接中…")

    data class Confirming(val code: String, val expiresAt: Instant) : ConnectionState("等待电脑确认")

    data object Connected : ConnectionState("在线")

    data object Reconnecting : ConnectionState("重连中…")

    data class HostOffline(val since: Instant?) : ConnectionState("离线")

    data class Unreachable(val message: String) : ConnectionState("无法连接")

    data class Closing(val code: String, val message: String) :
        ConnectionState(
            when (code) {
                "removed" -> "已移除"
                "superseded" -> "已由新连接接管"
                "incompatible" -> "版本不兼容"
                else -> "已拒绝"
            }
        )

    val isConnected
        get() = this == Connected

    val isTerminal
        get() = this is Closing

    val detailLabel
        get() = detailLabel(null)

    fun detailLabel(transport: TransportKind?): String =
        when (this) {
            Idle -> "未连接"
            Connecting -> "正在寻找电脑（局域网直连优先）…"
            is Confirming -> "请在电脑上核对 6 位数字并点允许"
            Connected -> "${transport?.shortLabel ?: "在线"} · 端到端加密"
            Reconnecting -> "连接中断，正在重连…"
            is HostOffline ->
                since?.let {
                    "离线 · 上次在线 ${DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(it)}"
                } ?: "电脑离线"
            is Closing -> message
            is Unreachable -> message
        }
}

class HostStream
internal constructor(
    val id: UInt,
    internal val generation: Int,
    private val connection: HostConnection,
    internal val onData: (ByteArray) -> Unit,
    private val onClose: () -> Unit,
) : Closeable {
    private val closed = AtomicBoolean()

    fun send(data: ByteArray) {
        if (!closed.get()) connection.sendStream(this, data)
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            connection.forget(this)
            onClose()
        }
    }
}

private class Drop(val code: Int) : IOException()

private interface Wire : Closeable {
    val route: TransportKind

    suspend fun send(data: ByteArray)

    suspend fun receive(): ByteArray
}

private class Local(val socket: LanSocket, val rtt: Int) : Wire {
    override val route = TransportKind.Lan(socket.displayLabel)

    override suspend fun send(data: ByteArray) = socket.sendFrame(data)

    override suspend fun receive() = socket.receiveFrame()

    override fun close() = socket.close()
}

private class RelayWire(origin: String, hostId: String) : WebSocketListener(), Wire {
    override val route = TransportKind.Relay(origin)
    private val inbox = Channel<ByteArray>(256)
    private val socket =
        http.newWebSocket(Request.Builder().url("$origin/v1/hosts/$hostId/connect").build(), this)

    override fun onOpen(webSocket: WebSocket, response: Response) {
        webSocket.send("""{"type":"connect","features":["drain"]}""")
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        if (text == "ping") {
            webSocket.send("pong")
            return
        }
        if (text.length > 65536) {
            inbox.close(Drop(1009))
            return
        }
        when (
            runCatching { JSONValue.decodeFromByteArray(text.encodeToByteArray())["type"]?.string }
                .getOrNull()
        ) {
            "joined" -> if (!inbox.trySend(byteArrayOf()).isSuccess) inbox.close(Drop(1009))
            "drain" -> inbox.close(Drop(1001))
        }
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        if (bytes.size !in 1..65536 || !inbox.trySend(bytes.toByteArray()).isSuccess)
            inbox.close(Drop(1009))
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        inbox.close(Drop(code))
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        inbox.close(Drop(0))
    }

    override suspend fun send(data: ByteArray) {
        if (!socket.send(data.toByteString())) throw Drop(0)
    }

    override suspend fun receive() = inbox.receive()

    override fun close() {
        inbox.cancel()
        socket.cancel()
    }
}

/**
 * One job per connection generation. A single writer owns Noise send order, including all
 * fragments.
 */
class HostConnection(
    host: KnownHost,
    private val identity: DeviceIdentity,
    private var pairing: PairingLink? = null,
    private val purpose: String? = null,
    private val context: Context? = null,
) {
    var host = host.copy()
        private set

    private val status =
        MutableStateFlow<ConnectionState>(
            when {
                host.wasRemoved -> ConnectionState.Closing("removed", "这台手机已被电脑移除")
                identity.keychainError != null -> ConnectionState.Closing(
                    "identity", "无法读取本机设备身份，请解锁手机后重新启动应用"
                )
                else -> ConnectionState.Idle
            }
        )
    val stateFlow = status.asStateFlow()
    var state: ConnectionState
        get() = status.value
        private set(value) {
            if (status.value != value) {
                status.value = value
                onRouteChanged?.invoke()
            }
        }

    var activeTransport: TransportKind? = null
        private set(value) {
            if (field != value) {
                field = value
                onRouteChanged?.invoke()
            }
        }

    var latencyMs: Int? = null
        private set(value) {
            if (field != value) {
                field = value
                onLatencyChanged?.invoke()
            }
        }

    val relayLatencyMs
        get() = latencyMs

    val detailStatusLabel
        get() = state.detailLabel(activeTransport)

    var dialingHint: String? = null
        private set

    var waitingHint: String? = null
        private set

    var welcome: WelcomePayload? = null
        private set

    var lanEndpointProvider: (() -> LanAddress?)? = null
    var isOnWiFiProvider: (() -> Boolean?)? = null
    var networkGenerationProvider: (() -> Int)? = null
    var onRouteChanged: (() -> Unit)? = null
    var onLatencyChanged: (() -> Unit)? = null
    var onSessionPush: ((SessionPush) -> Unit)? = null
    var onEvent: ((JSONValue) -> Unit)? = null
    var onConnected: ((WelcomePayload) -> Unit)? = null
    var onRemoved: (() -> Unit)? = null
    var onRenamed: ((String) -> Unit)? = null
    var generation = 0
        private set

    private val scope = CoroutineScope(SupervisorJob() + uiDispatcher)
    private var runner: Job? = null
    private var health: Job? = null
    private var wants = false
    private var ever = false
    private var online = true
    private var reconnectTimer: Job? = null
    private var failures = 0
    private var dropped: String? = null
    private var upgradeDelay = 15000L
    private var wire: Wire? = null
    private val pending = RPCDispatcher()
    private val streams = mutableMapOf<UInt, HostStream>()
    private var nextStream = 1u
    private val officialOrigins get() = ShortPairingCode.routes?.invoke()?.catalog.orEmpty()
    @PublishedApi internal val assetPolicy = WorkspaceAssetPolicy()
    private var nextId = 1
    private var outbound: Channel<(SecureChannel) -> List<ByteArray>>? = null
    private var lastIn = now()
    private var lastOut = now()
    private var ping: Long? = null
    private var probe: Pair<Long, CompletableDeferred<Unit>>? = null

    private data class Cache(val time: Long, val generation: Int, val values: Map<String, Int?>)

    private var cache: Cache? = null
    private val network
        get() = networkGenerationProvider?.invoke() ?: 0

    fun invalidateRelayProbeCache() {
        cache = null
        dropped = null
    }

    fun updateHostInfo(next: KnownHost) {
        host = host.copy(name = next.name, addresses = next.addresses, relays = next.relays)
    }

    fun start() {
        if (host.wasRemoved || state.isTerminal) return
        wants = true
        if (online && runner?.isActive != true) open()
    }

    fun suspend() {
        wants = false
        online = true
        reset("已进入后台")
        if (!state.isTerminal) state = ConnectionState.Idle
    }

    fun reconnectNow() {
        if (identity.keychainError != null || host.wasRemoved ||
            (state.isTerminal && pairing == null && (state as? ConnectionState.Closing)?.code != "restricted")) return
        failures = 0
        wants = true
        if (online) open()
    }

    fun handleForegroundResume() {
        if (host.wasRemoved || state.isTerminal) return
        wants = true
        if (!online) return
        when {
            activeTransport?.isLan == true && isOnWiFiProvider?.invoke() == false -> reconnectNow()
            state.isConnected -> checkHealth()
            wire == null && state != ConnectionState.Connecting -> reconnectNow()
            else -> start()
        }
    }

    fun handleNetworkChanged(hasNetwork: Boolean, isOnWiFi: Boolean, firstReport: Boolean = false) {
        invalidateRelayProbeCache()
        online = hasNetwork
        if (!wants || state.isTerminal) return
        if (!hasNetwork) {
            reset("当前无网络连接")
            state = ConnectionState.Unreachable("当前无网络连接")
            return
        }
        if (state is ConnectionState.Confirming) return
        if (
            firstReport &&
                runner?.isActive == true &&
                (isOnWiFi || host.effectiveRelays.isEmpty() || activeTransport?.isLan == false)
        )
            return
        if (state.isConnected && !(activeTransport?.isLan == true && !isOnWiFi)) checkHealth()
        else reconnectNow()
    }

    fun nudgeForLanDiscovery() {
        if (
            wants && online &&
                wire == null &&
                state !is ConnectionState.Connecting &&
                state !is ConnectionState.Reconnecting &&
                !state.isTerminal &&
                state !is ConnectionState.Confirming
        )
            reconnectNow()
    }

    private fun checkHealth() {
        val baseline = lastIn
        health?.cancel()
        ping = now()
        control("ping")
        health =
            scope.launch {
                delay(1500)
                if (lastIn <= baseline && ping != null) reconnectNow()
            }
    }

    private fun clear(reason: String) {
        health?.cancel()
        wire?.close()
        wire = null
        outbound?.cancel()
        outbound = null
        ping = null
        probe?.second?.complete(Unit)
        probe = null
        pending.failAll(RemoteError("offline", reason))
        streams.values.toList().forEach { it.close() }
        activeTransport = null
    }

    private fun reset(reason: String) {
        generation++
        reconnectTimer?.cancel()
        reconnectTimer = null
        runner?.cancel()
        runner = null
        clear(reason)
    }

    private fun terminal(code: String, message: String) {
        wants = false
        state = ConnectionState.Closing(code, message)
        reset(message)
    }

    private fun candidates() =
        (listOfNotNull(lanEndpointProvider?.invoke()) +
                host.addresses.mapNotNull(LanAddress::parse))
            .distinctBy { it.raw }
            .take(5)

    private suspend fun race(addresses: List<LanAddress>, timeout: Int): Local? {
        if (addresses.isEmpty()) return null
        val sockets = addresses.map { LanSocket(it) }
        var winner: Local? = null
        try {
            coroutineScope {
                val results = Channel<Local?>(sockets.size)
                val jobs =
                    sockets.map { socket ->
                        launch {
                            val hit =
                                try {
                                    Local(socket, socket.connect(timeout))
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    null
                                }
                            results.trySend(hit)
                        }
                    }
                withTimeoutOrNull(timeout.toLong()) {
                    for (i in sockets.indices) {
                        winner = results.receive()
                        if (winner != null) break
                    }
                }
                jobs.forEach { it.cancel() }
            }
            return winner
        } finally {
            val keep = if (currentCoroutineContext().isActive) winner?.socket else null
            sockets.filterNot { it === keep }.forEach { it.close() }
        }
    }

    private suspend fun probes(origins: List<String>, fresh: Boolean = false): Map<String, Int?> =
        coroutineScope {
            val net = network
            if (!fresh)
                cache
                    ?.takeIf {
                        it.generation == net &&
                            now() - it.time < 60000 &&
                            it.values.keys.containsAll(origins)
                    }
                    ?.let {
                        return@coroutineScope it.values
                    }
            val result = origins.associateWith<String, Int?> { null }.toMutableMap()
            val replies = Channel<Pair<String, Int?>>(origins.size)
            val jobs =
                origins.map { origin ->
                    launch {
                        val start = now()
                        val ms =
                            runCatching {
                                    http.fetch(Request.Builder().url("$origin/v1/ping").build(), 2)
                                }
                                .getOrNull()
                                ?.takeIf { it.code == 204 }
                                ?.let { maxOf(1, (now() - start).toInt()) }
                        replies.trySend(origin to ms)
                    }
                }
            var end = now() + 2100
            for (i in origins.indices) {
                val (origin, ms) = withTimeoutOrNull(end - now()) { replies.receive() } ?: break
                result[origin] = ms
                if (ms != null) end = minOf(end, now() + 150)
            }
            jobs.forEach { it.cancel() }
            if (net == network) cache = Cache(now(), net, result)
            result
        }

    private fun open(upgrade: Local? = null, preferred: String? = null) {
        reset("正在重新连接")
        val gen = generation
        state = if (ever) ConnectionState.Reconnecting else ConnectionState.Connecting
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val relays = host.effectiveRelays
                val lan =
                    if (
                        preferred != null ||
                            (relays.isNotEmpty() && isOnWiFiProvider?.invoke() == false)
                    )
                        emptyList()
                    else candidates()
                dialingHint = lan.take(2).joinToString(" / ") { it.raw }.ifEmpty { null }
                var code = 4404
                suspend fun attempt(socket: Wire): Boolean {
                    wire = socket
                    activeTransport = socket.route
                    dialingHint = socket.route.routeLabel
                    if (socket is Local) latencyMs = socket.rtt
                    try {
                        session(socket, gen)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        code = (e as? Drop)?.code ?: if (e is IOException) 1000 else 0
                    }
                    ensureActive()
                    // A completed Noise handshake alone is not an accepted connection.
                    val established = state.isConnected || state is ConnectionState.Confirming
                    if (established) dropped = socket.route.relayOrigin
                    clear(if (code == 4404) "电脑离线" else "连接已中断")
                    return established
                }
                val local =
                    upgrade
                        ?: race(
                            lan,
                            if (relays.isNotEmpty()) 350 else if (pairing != null) 20000 else 5000,
                        )
                var established = local != null && attempt(local)
                if (!established && relays.isNotEmpty()) {
                    val times = if (relays.size > 1) probes(relays) else emptyMap()
                    val official = officialOrigins
                    val round = RelayRound(relays, times, dropped, official)
                    dropped = null
                    for (origin in round.remaining.sortedWith(compareBy({ it in official }, { it != preferred }))) {
                        latencyMs = times[origin]
                        val relay =
                            try {
                                RelayWire(origin, host.hostId)
                            } catch (_: IllegalArgumentException) {
                                code = 0
                                continue
                            }
                        established = attempt(relay)
                        if (established) break
                    }
                }
                if (!wants || generation != gen) return@launch
                if (pairing != null) {
                    when {
                        established -> terminal("dropped", "等待电脑确认时连接断开，请重新配对")
                        code == 1000 || code == 4408 ->
                            terminal("codeNotValid", "配对码无效、已过期或握手超时，请在电脑上重新生成二维码")
                        else ->
                            terminal(
                                if (code == 4404) "offline" else "unreachable",
                                "无法连接电脑（已尝试 ${dialingHint ?: "未知地址"}），请确认桌面端「手机端」已开启且网络可达。",
                            )
                    }
                    return@launch
                }
                if (ever && established) {
                    state = ConnectionState.Reconnecting
                    if (failures > 0) delay(minOf(15000L, 500L shl minOf(failures - 1, 5)))
                    failures++
                    open()
                    reconnectTimer =
                        scope.launch {
                            delay(5000)
                            if (state == ConnectionState.Reconnecting)
                                state = ConnectionState.HostOffline(host.lastConnectedAt)
                        }
                    return@launch
                }
                state =
                    when {
                        lan.isEmpty() && relays.isEmpty() ->
                            ConnectionState.Unreachable("未检测到局域网地址，且未配置中继")
                        relays.isEmpty() && !ever -> ConnectionState.Unreachable("未在局域网找到电脑")
                        code == 4429 -> ConnectionState.Unreachable("自建中继限流，稍后重试")
                        code == 0 -> ConnectionState.Unreachable("无法连接自建中继服务器")
                        else -> ConnectionState.HostOffline(host.lastConnectedAt)
                    }
                delay(minOf(15000L, 500L shl minOf(failures++, 5)))
                if (wants && generation == gen) open()
            }
        runner = job
        job.invokeOnCompletion { upgrade?.close() }
        job.start()
    }

    private suspend fun session(socket: Wire, gen: Int): Unit = coroutineScope {
        val deadline = launch {
            delay(15000)
            throw Drop(4408)
        }
        if (socket is RelayWire) while (socket.receive().isNotEmpty()) ensureActive()
        val hs = NoiseHandshake(true, identity.staticKey, host.hostStatic, pairing?.psk)
        socket.send(withContext(Dispatchers.Default) { hs.writeMessage1() })
        val message = socket.receive()
        val keys = withContext(Dispatchers.Default) { hs.readMessage2(message) }
        ensureActive()
        val secure = SecureChannel(keys.send, keys.recv)
        val receiver = FrameReceiver(secure.receiver)
        val queue = Channel<(SecureChannel) -> List<ByteArray>>(256)
        outbound = queue
        lastIn = now()
        lastOut = lastIn
        launch {
            for (seal in queue) {
                val frames = withContext(Dispatchers.Default) { seal(secure) }
                for (frame in frames) {
                    socket.send(frame)
                    lastOut = now()
                }
            }
        }
        val device =
            JSONValue.Object(
                mapOf(
                    "name" to DeviceIdentity.deviceName(context).json,
                    "model" to DeviceIdentity.modelIdentifier.json,
                    "os" to DeviceIdentity.osDescription.json,
                )
            )
        enqueue(
            JSONValue.Object(
                buildMap {
                    put("type", "hello".json)
                    put("v", JSONValue.Number(1))
                    put("device", device)
                    purpose?.let { put("purpose", it.json) }
                }
            )
        )
        var confirmationDeadline = Long.MAX_VALUE
        if (pairing != null) {
            deadline.cancel()
            confirmationDeadline = now() + 120_000
            state =
                ConnectionState.Confirming(
                    NoiseHandshake.pairingCode(hs.handshakeHash),
                    Instant.now().plusSeconds(120),
                )
        }
        launch {
            while (isActive) {
                delay(2000)
                if (state is ConnectionState.Confirming && now() >= confirmationDeadline) {
                    terminal("expired", "电脑端确认已超时，请重新配对")
                    return@launch
                }
                val sent = ping
                if (sent != null) {
                    if (now() - sent >= 4000) throw Drop(4408)
                } else if (now() - lastIn >= 8000 || now() - lastOut >= 12000) {
                    ping = now()
                    control("ping")
                }
            }
        }
        while (isActive && gen == generation) {
            val frame = socket.receive()
            ensureActive()
            if (gen != generation) return@coroutineScope
            lastIn = now()
            if (frame.isEmpty()) continue
            val msg =
                withContext(Dispatchers.Default) {
                    receiver.receive(frame, pending.projections, onSessionPush != null)
                }
            ensureActive()
            when (msg) {
                is IncomingMessage.Bytes -> streams[msg.id]?.onData?.invoke(msg.data)
                is IncomingMessage.Event -> onSessionPush?.invoke(msg.push)
                is IncomingMessage.Reply -> pending.finish(msg.id, msg.result)
                is IncomingMessage.Control -> {
                    val m = msg.value
                    when (m["type"]?.string) {
                        "confirming" ->
                            (state as? ConnectionState.Confirming)?.let { current ->
                                m["expiresAt"]?.double?.let {
                                    val remaining = (it.toLong() - System.currentTimeMillis()).coerceIn(0, 120_000)
                                    confirmationDeadline = minOf(confirmationDeadline, now() + remaining)
                                    state = current.copy(expiresAt = Instant.ofEpochMilli(it.toLong()))
                                }
                            }
                        "welcome" ->
                            if (!state.isConnected) {
                                deadline.cancel()
                                reconnectTimer?.cancel()
                                val payload = runCatching { m.decode<WelcomePayload>() }.getOrNull()
                                if (
                                    payload == null ||
                                        payload.host.hostId != host.hostId ||
                                        (payload.protocolVersion ?: 1) != 1
                                ) {
                                    terminal("incompatible", "桌面端握手响应格式异常或协议版本不兼容，请升级后再试")
                                    return@coroutineScope
                                }
                                // Reset the retry budget only after the connection stays up.
                                launch {
                                    delay(10000)
                                    if (generation == gen) failures = 0
                                }
                                ever = true
                                pairing = null
                                welcome = payload
                                host =
                                    host.copy(
                                        name = payload.host.name,
                                        platform = payload.host.platform,
                                        version = payload.host.version,
                                        headless = payload.host.headless == true,
                                        addresses =
                                            payload.addresses?.mapNotNull {
                                                LanAddress.parse(it)?.raw
                                            } ?: host.addresses,
                                        relays = payload.relays ?: host.relays,
                                        lastConnectedAt = Instant.now(),
                                        wasRemoved = false,
                                    )
                                state = ConnectionState.Connected
                                onConnected?.invoke(payload)
                                if (socket is RelayWire) launch { upgrade(socket.route.origin) }
                                else upgradeDelay = 15000
                                launch { measureLatency() }
                            }
                        "closing" -> {
                            val code = m["reason"]?.string ?: "closed"
                            val text =
                                when (code) {
                                    "removed" -> {
                                        host = host.copy(wasRemoved = true)
                                        "这台手机已被电脑移除，需要重新扫码配对"
                                    }
                                    "superseded" -> "此设备已通过新连接接管"
                                    "restricted" -> "电脑端授权受限，请在电脑端检查授权后重新连接"
                                    "rejected" -> "电脑拒绝了这次配对请求"
                                    "expired" -> "电脑端确认已超时，请重新配对"
                                    "limit" -> "电脑已达最大配对数量，请先移除不用的设备"
                                    else -> throw Drop(1000)
                                }
                            terminal(code, text)
                            if (code == "removed") onRemoved?.invoke()
                        }
                        "renamed" ->
                            m["name"]
                                ?.string
                                ?.takeIf { it.isNotEmpty() }
                                ?.let {
                                    context
                                        ?.getSharedPreferences("hsocial", 0)
                                        ?.edit()
                                        ?.putString("device.name", it)
                                        ?.apply()
                                    onRenamed?.invoke(it)
                                }
                        "ping" -> control("pong")
                        "pong" -> {
                            (probe?.first ?: ping)?.let {
                                latencyMs = maxOf(1, (now() - it).toInt())
                            }
                            ping = null
                            probe?.second?.complete(Unit)
                            probe = null
                        }
                        "event" -> m["event"]?.let { onEvent?.invoke(it) }
                    }
                }
                else -> Unit
            }
        }
    }

    private suspend fun upgrade(origin: String) {
        while (true) {
            delay(upgradeDelay)
            if (streams.isNotEmpty()) continue
            val net = network
            val local = if (isOnWiFiProvider?.invoke() == false) null else race(candidates(), 350)
            if (local != null) {
                if (net != network || streams.isNotEmpty() || !pending.isEmpty) {
                    local.close()
                    continue
                }
                upgradeDelay = minOf(600000, upgradeDelay * 2)
                open(upgrade = local)
                return
            }
            val relays = host.effectiveRelays
            if (relays.size < 2) continue
            val times = probes(relays, true)
            val official = officialOrigins
            val best = RelaySelector.rank(relays, times, official).firstOrNull { times[it] != null } ?: continue
            if (origin !in official && best in official) continue
            val preferPrivate = origin in official && best !in official
            if (
                !preferPrivate && !RelaySelector.shouldSwitchToFasterRelay(
                    origin,
                    times[origin] ?: latencyMs,
                    best,
                    times[best],
                )
            )
                continue
            withTimeoutOrNull(10000) { while (!pending.isEmpty) delay(100) }
            if (net == network && streams.isEmpty() && pending.isEmpty) {
                upgradeDelay = minOf(600000, upgradeDelay * 2)
                open(preferred = best)
                return
            }
        }
    }

    suspend fun measureLatency() =
        withContext(uiDispatcher) {
            if (state.isConnected) {
                val waiter = CompletableDeferred<Unit>()
                probe?.second?.complete(Unit)
                probe = now() to waiter
                control("ping")
                try {
                    withTimeoutOrNull(4000) { waiter.await() }
                } finally {
                    if (probe?.second === waiter) probe = null
                }
            } else {
                val gen = generation
                val net = network
                val relays = host.effectiveRelays
                val times = probes(relays, true)
                val best = RelaySelector.rank(relays, times, officialOrigins).firstNotNullOfOrNull { times[it] }
                if (gen == generation && net == network && !state.isConnected && best != null)
                    latencyMs = best
            }
            Unit
        }

    private fun enqueue(value: JSONValue): Boolean =
        outbound?.trySend { it.sealJSON(value) }?.isSuccess == true

    private fun control(type: String) {
        enqueue(JSONValue.Object(mapOf("type" to type.json)))
    }

    fun renameThisDevice(name: String) {
        enqueue(JSONValue.Object(mapOf("type" to "rename".json, "name" to name.json)))
    }

    fun openStream(onData: (ByteArray) -> Unit, onClose: () -> Unit): HostStream? {
        if (!state.isConnected || outbound == null) return null
        return HostStream(nextStream++, generation, this, onData, onClose).also {
            streams[it.id] = it
        }
    }

    internal fun forget(stream: HostStream) {
        streams.remove(stream.id, stream)
    }

    internal fun sendStream(stream: HostStream, data: ByteArray) {
        if (
            stream.generation == generation &&
                streams[stream.id] === stream &&
                outbound?.trySend { it.sealBytes(stream.id or 0x80000000u, data) }?.isSuccess !=
                    true
        )
            stream.close()
    }

    @PublishedApi
    internal suspend fun request(
        method: String,
        params: Map<String, JSONValue>,
        projection: RPCProjection,
        timeout: Double,
    ): Any =
        withContext(uiDispatcher) {
            if (!state.isConnected || outbound == null)
                throw RemoteError("offline", detailStatusLabel)
            val id = nextId++
            val msg =
                JSONValue.Object(
                    mapOf(
                        "type" to "request".json,
                        "id" to JSONValue.Number(id),
                        "method" to method.json,
                        "params" to JSONValue.Object(params.toMap()),
                    )
                )
            pending.wait(id, projection, timeout) {
                if (!enqueue(msg)) throw RemoteError("offline", "连接已中断")
            }
        }

    suspend inline fun <reified T> call(
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 45.0,
    ): T {
        val value = request(method, params, RPCProjection.of(T::class), timeout)
        if (value is T) return value
        if (value is JSONValue) {
            val result = value.decode<T>()
            assetPolicy.check(result, method, params, host.hostId)
            return result
        }
        throw RemoteError("response", "响应类型与请求不符")
    }

    suspend fun callRaw(
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 45.0,
    ) = call<JSONValue>(method, params, timeout)
}
