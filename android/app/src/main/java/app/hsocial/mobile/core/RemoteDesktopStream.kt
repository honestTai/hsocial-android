package app.hsocial.mobile.core

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.hsocial.mobile.core.relay.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.serialization.Serializable

@Serializable
data class DesktopDisplay(
    val id: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val main: Boolean,
)

enum class DesktopQuality(val label: String) {
    auto("自动"),
    sharp("清晰优先"),
    smooth("省流量");

    val rawValue
        get() = name

    val id
        get() = name
}

class DesktopVideoPacket(
    val key: Boolean,
    val seq: UInt,
    val width: Int,
    val height: Int,
    val config: ByteArray,
    val data: ByteArray,
) {
    fun encode(): ByteArray {
        require(config.size <= 65535 && width in 0..65535 && height in 0..65535)
        return ByteBuffer.allocate(12 + config.size + data.size)
            .put(1)
            .put(if (key) 1 else 0)
            .putInt(seq.toInt())
            .putShort(width.toShort())
            .putShort(height.toShort())
            .putShort(config.size.toShort())
            .put(config)
            .put(data)
            .array()
    }

    companion object {
        fun parse(raw: ByteArray): DesktopVideoPacket? {
            if (raw.size < 12 || raw[0].toInt() != 1) return null
            val b = ByteBuffer.wrap(raw).apply { position(2) }
            val seq = b.int.toUInt()
            val w = b.short.toInt() and 65535
            val h = b.short.toInt() and 65535
            val n = b.short.toInt() and 65535
            if (n > b.remaining()) return null
            return DesktopVideoPacket(
                raw[1].toInt() == 1,
                seq,
                w,
                h,
                raw.copyOfRange(12, 12 + n),
                raw.copyOfRange(12 + n, raw.size),
            )
        }

        fun control(raw: ByteArray): JSONValue? =
            if (raw.firstOrNull()?.toInt() == 2)
                runCatching { JSONValue.decodeFromByteArray(raw.copyOfRange(1, raw.size)) }
                    .getOrNull()
            else null
    }
}

internal object Avc {
    private val prefix = byteArrayOf(0, 0, 0, 1)

    fun annexB(data: ByteArray, length: Int = 4): ByteArray {
        require(length in 1..4 && data.isNotEmpty())
        val b = ByteBuffer.wrap(data)
        val out = ByteArrayOutputStream()
        while (b.hasRemaining()) {
            require(b.remaining() >= length)
            var n = 0
            repeat(length) { n = (n shl 8) or (b.get().toInt() and 255) }
            require(n in 1..b.remaining())
            out.write(prefix)
            out.write(data, b.position(), n)
            b.position(b.position() + n)
        }
        return out.toByteArray()
    }

    fun parameters(config: ByteArray): List<ByteArray> {
        require(config.size >= 7 && config[0].toInt() == 1)
        val b = ByteBuffer.wrap(config).apply { position(5) }
        return List(2) { index ->
            val out = ByteArrayOutputStream()
            val count = b.get().toInt() and (if (index == 0) 31 else 255)
            require(count > 0)
            repeat(count) {
                val n = b.short.toInt() and 65535
                require(n in 1..b.remaining())
                out.write(prefix)
                out.write(config, b.position(), n)
                b.position(b.position() + n)
            }
            out.toByteArray()
        }
    }

    fun units(bytes: ByteArray): List<ByteArray> = buildList {
        var start = 0
        var zeros = 0
        for (i in bytes.indices) {
            if (bytes[i].toInt() == 1 && zeros >= 2) {
                if (i - zeros > start) add(bytes.copyOfRange(start, i - zeros))
                start = i + 1
            }
            zeros = if (bytes[i].toInt() == 0) zeros + 1 else 0
        }
        if (start < bytes.size) add(bytes.copyOfRange(start, bytes.size))
    }

    fun avcc(units: List<ByteArray>): ByteArray =
        ByteBuffer.allocate(units.sumOf { 4 + it.size })
            .apply {
                units.forEach {
                    putInt(it.size)
                    put(it)
                }
            }
            .array()

    fun config(sps: ByteArray, pps: ByteArray): ByteArray {
        require(sps.size in 4..65535 && pps.size in 1..65535)
        return ByteBuffer.allocate(11 + sps.size + pps.size)
            .put(1)
            .put(sps, 1, 3)
            .put(0xff.toByte())
            .put(0xe1.toByte())
            .putShort(sps.size.toShort())
            .put(sps)
            .put(1)
            .putShort(pps.size.toShort())
            .put(pps)
            .array()
    }
}

/** MediaCodec may emit a previous frame, several frames, or none after an input. */
internal class DesktopFrameAcks {
    private val pending = linkedMapOf<Long, UInt>()
    private var lastTimeUs = Long.MIN_VALUE

    fun submit(seq: UInt, nowUs: Long): Long {
        lastTimeUs = maxOf(lastTimeUs + 1, nowUs)
        pending[lastTimeUs] = seq
        return lastTimeUs
    }

    fun decoded(timeUs: Long) = pending.remove(timeUs)

    fun stalled(nowUs: Long): Boolean =
        pending.keys.firstOrNull()?.let { nowUs - it >= 1_200_000L } ?: false

    // Retire discarded inputs too, or the sender can exhaust its entire ACK window.
    fun discard(): List<UInt> = pending.values.toList().also { pending.clear() }
}

/** A lost reference invalidates subsequent deltas. Retire them without closing the RPC stream. */
internal class DesktopFrameQueue(capacity: Int = 8) {
    val frames = Channel<DesktopVideoPacket>(capacity)
    private var waitingForKey = true

    // Single producer on the connection dispatcher, single consumer on the codec worker.
    fun offer(packet: DesktopVideoPacket, discard: (UInt) -> Unit): Boolean {
        if (!waitingForKey || packet.key) {
            if (frames.trySend(packet).isSuccess) {
                waitingForKey = false
                return true
            }
            while (true) discard(frames.tryReceive().getOrNull()?.seq ?: break)
            if (packet.key && frames.trySend(packet).isSuccess) return true
        }
        waitingForKey = true
        discard(packet.seq)
        return false
    }
}

private class DesktopDecoder {
    private var codec: MediaCodec? = null
    private var output: Surface? = null
    private var config: ByteArray? = null
    private var width = 0
    private var height = 0
    private var length = 4
    private val info = MediaCodec.BufferInfo()

    fun drop() {
        runCatching { codec?.release() }
        codec = null
        output = null
        config = null
    }

    fun needsReset(surface: Surface?, packet: DesktopVideoPacket?): Boolean =
        codec != null && (output !== surface || surface?.isValid != true ||
            (packet != null && (packet.width != width || packet.height != height ||
                (packet.key && !packet.config.contentEquals(config)))))

    fun queue(p: DesktopVideoPacket, surface: Surface?, timeUs: Long) {
        require(surface != null && surface.isValid)
        if (codec == null) {
            require(p.key)
            val params = Avc.parameters(p.config)
            length = (p.config[4].toInt() and 3) + 1
            val format = MediaFormat.createVideoFormat("video/avc", p.width, p.height)
            params.forEachIndexed { index, bytes ->
                format.setByteBuffer("csd-$index", ByteBuffer.wrap(bytes))
            }
            val next = MediaCodec.createDecoderByType("video/avc")
            codec = next
            output = surface
            config = p.config
            width = p.width
            height = p.height
            next.configure(format, surface, null, 0)
            next.start()
        }
        check(output === surface)
        val decoder = checkNotNull(codec)
        val data = Avc.annexB(p.data, length)
        val id = decoder.dequeueInputBuffer(20000)
        check(id >= 0)
        decoder.getInputBuffer(id)!!.apply {
            clear()
            put(data)
        }
        decoder.queueInputBuffer(id, 0, data.size, timeUs, 0)
    }

    fun drain(onDecoded: (Long) -> Unit): Boolean {
        val decoder = codec ?: return false
        var rendered = false
        while (true) {
            val index = decoder.dequeueOutputBuffer(info, 0)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (index < 0) return rendered
            decoder.releaseOutputBuffer(index, true)
            onDecoded(info.presentationTimeUs)
            rendered = true
        }
    }
}

class RemoteDesktopStream {
    sealed interface Phase {
        data class Connecting(val message: String) : Phase

        data object Live : Phase

        data class Ended(val message: String) : Phase
    }

    data class State(
        val phase: Phase = Phase.Connecting(""),
        val size: Size = Size.Zero,
        val displays: List<DesktopDisplay> = emptyList(),
        val display: Int? = null,
        val rtt: Int? = null,
        val quality: DesktopQuality = DesktopQuality.auto,
    )

    companion object {
        val terminalCodes =
            setOf(
                "replaced",
                "kicked",
                "stopped",
                "remote_disabled",
                freeRelayDesktopDisabledCode,
                "host_blocked",
                "restricted",
                "unsupported",
                "screen_permission",
                "input_permission",
                "encoder",
                "no_display",
                "invalid_target",
                "NOT_FOUND",
                "busy",
                "viewer_limit",
                "METHOD_NOT_FOUND",
                "unknown_method",
            )
        val deadlines = listOf(1200L, 2500L, 4000L, 6000L)
    }

    private val current = MutableStateFlow(State())
    val state = current.asStateFlow()
    val phase
        get() = current.value.phase

    val size
        get() = current.value.size

    val displays
        get() = current.value.displays

    val display
        get() = current.value.display

    val rtt
        get() = current.value.rtt

    var quality: DesktopQuality
        get() = current.value.quality
        set(value) {
            if (quality != value) {
                current.update { it.copy(quality = value) }
                tell(mapOf("op" to "configure".json, "quality" to value.name.json))
            }
        }

    var onCursor: ((Offset) -> Unit)? = null
    var onClipboard: ((String) -> Unit)? = null
    @Volatile private var surface: Surface? = null
    private var stream: HostStream? = null
    private var over = false
    private var message = ""
    private var lastKey = 0L
    private var attempts = 0

    fun attachSurface(surface: Surface?) {
        if (this.surface === surface) return
        this.surface = surface
        lastKey = 0
        attempts = 0
        if (phase == Phase.Live) current.update { it.copy(phase = Phase.Connecting("正在恢复画面")) }
        if (surface != null) requestKeyframe()
    }

    suspend fun snapshot(): Bitmap? {
        val source = surface?.takeIf { it.isValid } ?: return null
        if (size.isEmpty() || size.width * size.height > 16_777_216) return null
        val bitmap =
            Bitmap.createBitmap(size.width.toInt(), size.height.toInt(), Bitmap.Config.ARGB_8888)
        return suspendCancellableCoroutine { cont ->
            try {
                PixelCopy.request(
                    source,
                    bitmap,
                    { result -> cont.resume(bitmap.takeIf { result == PixelCopy.SUCCESS && surface === source }) },
                    Handler(Looper.getMainLooper()),
                )
            } catch (_: IllegalArgumentException) {
                // TextureView can release its Surface between the validity check and the request.
                cont.resume(null)
            }
        }
    }

    fun tell(command: Map<String, JSONValue>) {
        stream?.send(JSONValue.Object(command).encodeToByteArray())
    }

    fun input(events: List<JSONValue>) {
        if (phase == Phase.Live)
            tell(mapOf("op" to "input".json, "events" to JSONValue.Array(events)))
    }

    fun select(display: Int) {
        current.update { it.copy(display = display) }
        tell(mapOf("op" to "configure".json, "display" to JSONValue.Number(display)))
    }

    fun clipboard(text: String? = null) {
        tell(
            buildMap {
                put("op", "clipboard".json)
                put("id", JSONValue.Number(if (text == null) 1 else 0))
                if (text != null) put("text", text.json)
            }
        )
    }

    fun stop() {
        over = true
        close()
    }

    private fun close() {
        tell(mapOf("op" to "stop".json))
        stream?.close()
        stream = null
    }

    private fun requestKeyframe() {
        if (stream == null || surface?.isValid != true) return
        val now = System.nanoTime() / 1000000
        if (lastKey != 0L && now - lastKey < 1000) return
        if (phase != Phase.Live && attempts++ >= 3) return
        lastKey = now
        tell(mapOf("op" to "keyframe".json))
    }

    private fun end(code: String, detail: String?) {
        if (over) return
        val text = detail?.takeIf { it.isNotEmpty() }
            ?: if (code == freeRelayDesktopDisabledCode) freeRelayDesktopDisabledMessage else "连接已结束"
        message = text
        if (code in terminalCodes) {
            over = true
            current.update {
                it.copy(
                    phase =
                        Phase.Ended(
                            if (code in setOf("unsupported", "METHOD_NOT_FOUND", "unknown_method"))
                                "$text。如果电脑端不是最新版，请先更新。"
                            else text
                        )
                )
            }
        }
    }

    internal fun receiveControl(m: JSONValue) {
        when (m["type"]?.string) {
            "info" -> {
                val w = m["width"]?.double ?: 0.0
                val h = m["height"]?.double ?: 0.0
                val screens =
                    runCatching { m["displays"]?.decode<List<DesktopDisplay>>() }
                        .getOrNull()
                        .orEmpty()
                current.update {
                    it.copy(
                        size = if (w > 0 && h > 0) Size(w.toFloat(), h.toFloat()) else it.size,
                        display = m["display"]?.int,
                        displays = screens,
                    )
                }
                m["cursor"]?.let { c ->
                    onCursor?.invoke(
                        Offset(
                            (c["x"]?.double ?: 0.0).toFloat() * size.width,
                            (c["y"]?.double ?: 0.0).toFloat() * size.height,
                        )
                    )
                }
            }
            "stats" -> current.update { it.copy(rtt = m["rtt"]?.int?.takeIf { n -> n > 0 }) }
            "clipboard" -> if (m["id"]?.int == 1) onClipboard?.invoke(m["text"]?.string.orEmpty())
            "ended" -> {
                end(m["code"]?.string.orEmpty(), m["message"]?.string)
                stream?.close()
            }
        }
    }

    suspend fun run(client: RemoteClient) =
        withContext(uiDispatcher) {
            over = false
            message = ""
            current.update { it.copy(phase = Phase.Connecting("")) }
            var failures = 0
            try {
                while (isActive && !over) {
                    val route = client.target?.takeIf { it.usable }
                    val conn =
                        route?.let { client.model.runtime(it.viaHostId ?: it.hostId)?.connection }
                    if (conn == null) {
                        current.update { it.copy(phase = Phase.Connecting("电脑离线，正在等待重连")) }
                        delay(400)
                        continue
                    }
                    if (client.model.isRemoteDesktopBlockedByFreeRelay(client.hostId)) {
                        end(freeRelayDesktopDisabledCode, freeRelayDesktopDisabledMessage)
                        break
                    }
                    val started = System.nanoTime()
                    try {
                        session(client, conn)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        end(e.remoteCode, e.message)
                    } finally {
                        close()
                    }
                    if (over) break
                    failures =
                        if (System.nanoTime() - started > 10_000_000_000L) 0
                        else (failures + 1).coerceAtMost(4)
                    current.update {
                        it.copy(phase = Phase.Connecting(message.ifEmpty { "连接中断，正在重连" }))
                    }
                    delay(minOf(6000, 400L shl failures))
                }
            } finally {
                close()
            }
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun session(client: RemoteClient, connection: HostConnection) = coroutineScope {
        lastKey = 0
        attempts = 0
        val done = CompletableDeferred<Unit>()
        val queue = DesktopFrameQueue()
        fun ack(seq: UInt) = tell(mapOf("op" to "ack".json, "seq" to JSONValue.Number(seq.toLong())))
        val opened =
            connection.openStream(
                { bytes ->
                    val packet = DesktopVideoPacket.parse(bytes)
                    if (packet == null) DesktopVideoPacket.control(bytes)?.let(::receiveControl)
                    else if (!queue.offer(packet, ::ack)) requestKeyframe()
                },
                { done.complete(Unit) },
            ) ?: return@coroutineScope
        stream = opened
        val worker =
            launch(Dispatchers.Default) {
                val decoder = DesktopDecoder()
                val acks = DesktopFrameAcks()
                val ready = mutableListOf<UInt>()
                try {
                    while (isActive) {
                        val p =
                            select<DesktopVideoPacket?> {
                                queue.frames.onReceive { it }
                                onTimeout(15) { null }
                            }
                        ready.clear()
                        val nowUs = System.nanoTime() / 1000
                        val target = surface
                        val rendered =
                            runCatching {
                                    // Also retire an abandoned Surface while the desktop is static.
                                    if (decoder.needsReset(target, p)) {
                                        decoder.drop()
                                        ready.addAll(acks.discard())
                                    }
                                    if (p != null) {
                                        if (target == null) ready.add(p.seq)
                                        else decoder.queue(p, target, acks.submit(p.seq, nowUs))
                                    }
                                    val output =
                                        decoder.drain { time ->
                                            acks.decoded(time)?.let(ready::add)
                                        }
                                    check(!acks.stalled(nowUs))
                                    output
                                }
                                .onFailure {
                                    decoder.drop()
                                    ready.addAll(acks.discard())
                                }
                        if (ready.isNotEmpty() || rendered.getOrNull() != false)
                            withContext(uiDispatcher) {
                                if (over || stream !== opened || done.isCompleted) return@withContext
                                ready.forEach(::ack)
                                if (target !== surface || target?.isValid != true) return@withContext
                                if (rendered.isFailure) {
                                    if (phase == Phase.Live) {
                                        attempts = 0
                                        current.update { it.copy(phase = Phase.Connecting("正在恢复画面")) }
                                    }
                                    requestKeyframe()
                                } else if (rendered.getOrThrow())
                                    current.update { it.copy(phase = Phase.Live) }
                            }
                    }
                } finally {
                    decoder.drop()
                }
            }
        try {
            client.call<JSONValue>(
                "remote.desktop",
                "open",
                buildMap {
                    put("streamId", JSONValue.Number(opened.id.toLong()))
                    put("quality", quality.name.json)
                    display?.let { put("display", JSONValue.Number(it)) }
                },
            )
            val watch = launch {
                var watched: Surface? = null
                var since = 0L
                var next = 0
                while (isActive && !over && !done.isCompleted) {
                    val target = surface
                    val now = System.nanoTime() / 1_000_000
                    if (target !== watched || target?.isValid != true || phase == Phase.Live) {
                        watched = target
                        since = now
                        next = 0
                    } else if (now - since >= deadlines[next]) {
                        if (next == deadlines.lastIndex) {
                            message = "未收到画面，正在重连"
                            close()
                            break
                        }
                        next++
                        requestKeyframe()
                    }
                    delay(100)
                }
            }
            done.await()
            watch.cancel()
        } finally {
            worker.cancel()
            queue.frames.cancel()
        }
    }
}

object DesktopKeys {
    fun event(code: String, down: Boolean): JSONValue =
        JSONValue.Object(
            mapOf("t" to "key".json, "code" to code.json, "down" to JSONValue.Bool(down))
        )

    fun chord(codes: List<String>) =
        codes.map { event(it, true) } + codes.asReversed().map { event(it, false) }

    private val symbols =
        " \n-=[];',./\\`"
            .toList()
            .zip(
                "Space Enter Minus Equal BracketLeft BracketRight Semicolon Quote Comma Period Slash Backslash Backquote"
                    .split(' ')
            )
            .toMap()

    fun code(ch: Char) =
        when (ch) {
            in 'a'..'z',
            in 'A'..'Z' -> "Key${ch.uppercaseChar()}"
            in '0'..'9' -> "Digit$ch"
            else -> symbols[ch]
        }
}
