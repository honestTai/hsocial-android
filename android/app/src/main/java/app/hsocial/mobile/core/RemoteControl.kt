package app.hsocial.mobile.core

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.relay.HostConnection
import app.hsocial.mobile.core.relay.uiDispatcher
import java.net.URI
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
data class RemoteOwner(
    val sessionId: String? = null,
    val sessionTitle: String? = null,
    val agentId: String? = null,
)

@Serializable
data class RemoteTerminal(
    val id: String,
    val name: String,
    val exitCode: Int? = null,
    val agent: Boolean,
    val held: Boolean,
    val projectName: String? = null,
    val sessionId: String? = null,
    val sessionTitle: String? = null,
    val agentId: String? = null,
) {
    val writable
        get() = exitCode == null && (!agent || held)
}

@Serializable
data class RemoteWindow(val supported: Boolean, val active: Active? = null) {
    @Serializable
    data class Active(
        val name: String,
        val title: String? = null,
        val expires: Double? = null,
        val held: Boolean,
        val shared: Boolean,
        val sessionTitle: String? = null,
        val agentId: String? = null,
    ) {
        val writable
            get() = !shared || held
    }
}

@Serializable
data class RemoteBrowserPage(
    val id: String,
    val held: Boolean,
    val agentUsed: Boolean? = null,
    val tabCount: Int? = null,
    val title: String? = null,
    val url: String? = null,
    val projectName: String? = null,
    val sessionId: String? = null,
    val sessionTitle: String? = null,
    val agentId: String? = null,
) {
    val writable
        get() = sessionId == null || held

    val displayTitle
        get() =
            title?.takeIf { it.isNotEmpty() } ?: runCatching { URI(url).host }.getOrNull() ?: "空白页"
}

const val freeRelayDesktopDisabledCode = "free_relay_desktop_disabled"
const val freeRelayDesktopDisabledMessage = "官方免费中继不支持远程桌面（仅支持对话、审批、终端与文件传输），请在局域网下使用或配置自建私有中继。"

@Serializable
data class RemoteStatus(
    val allowed: Boolean,
    val reason: String? = null,
    val hop: String? = null,
    val platform: String? = null,
    val terminals: List<RemoteTerminal>? = null,
    val computer: RemoteWindow? = null,
    val desktop: Desktop? = null,
    val browsers: List<RemoteBrowserPage>? = null,
    val agents: List<Agent>? = null,
) {
    @Serializable
    data class Agent(
        val tool: String,
        val state: String,
        val id: String? = null,
        val sessionId: String? = null,
        val sessionTitle: String? = null,
        val agentId: String? = null,
    ) {
        val key
            get() = "$tool-${sessionId.orEmpty()}"

        val taken
            get() = state == "taken"
    }

    @Serializable
    data class Desktop(
        val supported: Boolean,
        val blockedByFreeRelay: Boolean? = null,
        val blockedReason: String? = null,
    )
}

@Serializable
data class SystemStats(
    val cpuPercent: Int? = null,
    val memUsedMB: Int? = null,
    val memPercent: Int? = null,
    val totalMemMB: Int? = null,
    val cpuCores: Int? = null,
    val loadAvg: List<Double>? = null,
    val diskTotalMB: Int? = null,
    val diskFreeMB: Int? = null,
    val diskPercent: Int? = null,
)

@Serializable
data class RemoteFrame(
    val open: Boolean? = null,
    val loading: Boolean? = null,
    val id: String? = null,
    val title: String? = null,
    val url: String? = null,
    val app: String? = null,
    val held: Boolean? = null,
    val expires: Double? = null,
    val width: Double? = null,
    val height: Double? = null,
    val image: String? = null,
    val frameId: String? = null,
    val tabs: List<Tab>? = null,
) {
    @Serializable
    data class Tab(
        val targetId: String,
        val title: String? = null,
        val url: String? = null,
        val active: Boolean? = null,
    ) {
        val id
            get() = targetId
    }
}

@Serializable
data class RemoteApps(
    val trusted: Boolean,
    val screenRecording: Boolean? = null,
    val apps: List<App>,
) {
    @Serializable
    data class App(val pid: Int, val name: String, val active: Boolean? = null) {
        val id
            get() = pid
    }
}

@Serializable
data class RemoteWindows(val windows: List<Window>) {
    @Serializable
    data class Window(val index: Int, val title: String) {
        val id
            get() = index
    }
}

@Serializable data class RemoteTerminalList(val terminals: List<RemoteTerminal>)

@Serializable data class RemoteBrowserList(val browsers: List<RemoteBrowserPage>)

@Serializable data class RemotePageRef(val id: String? = null)

@Serializable
data class RemoteOutput(
    val exitCode: Int? = null,
    val agent: Boolean,
    val held: Boolean,
    val output: String,
    val reset: Boolean,
    val cursor: Int,
    val more: Boolean,
)

@Serializable
data class UsageQuotas(val providers: List<Provider>) {
    @Serializable
    data class Window(
        val id: String,
        val label: String,
        val usedPercent: Double? = null,
        val resetsAt: JSONValue? = null,
    )

    @Serializable
    data class Provider(val agentId: String, val name: String, val windows: List<Window>? = null) {
        val id
            get() = agentId
    }
}

enum class RemoteQuality(val rawValue: String) {
    auto("自动"),
    sharp("清晰"),
    smooth("省流量");

    val id
        get() = rawValue

    data class Settings(val maxDim: Int, val quality: Int, val pause: Double)

    fun settings(relayed: Boolean) =
        when (this) {
            auto -> if (relayed) Settings(1000, 42, 1.0) else Settings(1600, 65, 0.3)
            sharp -> Settings(1920, 78, if (relayed) 0.8 else 0.35)
            smooth -> Settings(900, 35, 1.2)
        }
}

class RemoteClient(val model: AppModel, val hostId: String) {
    val target
        get() = model.targetInfo(hostId, null)

    suspend inline fun <reified T> call(
        method: String,
        action: String? = null,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 20.0,
    ): T {
        val route = target?.takeIf { it.usable } ?: throw RemoteError("offline", "电脑离线，重连后继续")
        val args = params.toMutableMap()
        args["expectedHostId"] = hostId.json
        if (action != null) args["action"] = action.json
        return model.callTarget(hostId, route.viaHostId, method, args, timeout)
    }

    private val writes = Mutex()
    private class Wheel(val page: String?, val connection: HostConnection, val generation: Int, var delta: Double)
    private var lastWheel: Wheel? = null

    // Keep text and Enter ordered without making input wait for terminal long polls or frames.
    suspend fun send(method: String, action: String, params: Map<String, JSONValue> = emptyMap()) {
        sendResult(method, action, params)
    }

    suspend fun sendResult(
        method: String,
        action: String,
        params: Map<String, JSONValue> = emptyMap(),
    ): JSONValue? =
        withContext(uiDispatcher) {
            val route = target?.takeIf { it.usable } ?: throw RemoteError("offline", "电脑离线，重连后继续")
            val connection = model.runtime(route.viaHostId ?: hostId)?.connection
                ?: throw RemoteError("offline", "设备未连接")
            val generation = connection.generation
            val wheel = if (method == "remote.browser" && action == "scroll") {
                // remote-control.mjs accepts only a vertical delta. Merge adjacent pending moves.
                val dy = (params["delta"] ?: params["dy"])?.double ?: return@withContext null
                if (dy == 0.0 || !dy.isFinite()) return@withContext null
                val page = params["id"]?.string
                val pending = lastWheel
                if (pending != null && pending.page == page && pending.connection === connection &&
                    pending.generation == generation) {
                    pending.delta += dy
                    return@withContext null
                }
                Wheel(page, connection, generation, dy)
            } else null
            lastWheel = wheel
            try {
                writes.withLock {
                    if (lastWheel === wheel) lastWheel = null
                    if (generation != connection.generation || target?.id != route.id ||
                        model.runtime(route.viaHostId ?: hostId)?.connection !== connection)
                        throw RemoteError("offline", "设备连接已切换，请重试")
                    val args = if (wheel == null) params else
                        (params - "dx" - "dy") + ("delta" to JSONValue.Number(wheel.delta))
                    call<JSONValue>(method, action, args, if (method == "remote.browser") 40.0 else 20.0)
                }
            } finally {
                if (lastWheel === wheel) lastWheel = null
            }
        }

    suspend fun status() = call<RemoteStatus>("remote.status")
}

val Throwable.remoteCode
    get() = (this as? RemoteError)?.code.orEmpty()
val Throwable.endsRemote
    get() = remoteCode in setOf("remote_disabled", "not_found", "restricted", "invalid_target")

class RemoteQueue(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + uiDispatcher)
) {
    private var tail: Job? = null
    var depth = 0
        private set

    fun add(work: suspend () -> Unit) {
        val previous = tail
        depth++
        tail =
            scope
                .launch(start = CoroutineStart.LAZY) {
                    try {
                        previous?.join()
                        work()
                    } finally {
                        depth--
                    }
                }
                .also { it.start() }
    }
}
