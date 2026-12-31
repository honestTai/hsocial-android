package app.hsocial.mobile.app

import android.content.Context
import androidx.compose.runtime.*
import app.hsocial.mobile.app.services.*
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.files.FileRepository
import app.hsocial.mobile.core.infrastructure.RequestLimiter
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.store.*
import java.time.Instant
import java.util.UUID
import kotlin.reflect.KProperty
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class ToastMessage(
    val icon: String,
    val text: String,
    val isError: Boolean = false,
    val id: UUID = UUID.randomUUID(),
)

/** Snapshot-backed values for Compose, with read-only flows for lifecycle-aware collectors. */
private class Observable<T>(initial: T, private val changed: (T) -> Unit) {
    private var snapshot by mutableStateOf(initial)
    private val stream = MutableStateFlow(initial)
    val flow = stream.asStateFlow()

    operator fun getValue(owner: Any?, property: KProperty<*>) = snapshot

    operator fun setValue(owner: Any?, property: KProperty<*>, next: T) {
        if (snapshot == next) return
        snapshot = next
        stream.value = next
        changed(next)
    }
}

class AppModel(
    savedHosts: List<KnownHost> = emptyList(),
    val context: android.app.Application? = null,
    private val relayCatalog: OfficialRelayCatalogClient? = context?.let { OfficialRelayCatalogClient(it) },
    transferReceipts: TransferReceiptStore? = null,
) :
    SessionSubscriptions,
    SessionService,
    BotService,
    FileService,
    ScheduleService,
    SessionActivity {
    companion object {
        lateinit var shared: AppModel
            private set

        @Synchronized
        fun initialize(context: Context) {
            if (!::shared.isInitialized) {
                shared =
                    AppModel(
                        KnownHostStore(context).load(),
                        context.applicationContext as android.app.Application,
                    )
                ShortPairingCode.routes = { shared.shortCodeRoutes }
            }
        }

        fun resolveLiveActivityPresentation(
            targets: List<ControlTarget>,
            pendingItems: List<NeedsYouItem>,
            pendingDraftsCount: Int,
            sessionsForTarget: (ControlTarget) -> List<SessionDigest>,
            detailForTarget: (ControlTarget, String) -> SessionDetail?,
            schedulesForTarget: (ControlTarget) -> SchedulesSnapshot?,
        ) =
            resolvePresentation(
                targets,
                pendingItems,
                pendingDraftsCount,
                sessionsForTarget,
                detailForTarget,
                schedulesForTarget,
            )

        private val fallbackBotTemplates =
            listOf(
                BotTemplate(
                    "assistant",
                    "assistant",
                    "个人总助理",
                    "sparkles",
                    "#2563EB",
                    "日常工作台总管：理解本地项目、整理文档与待办、跨设备派发任务并自动汇总结果。",
                    "confirm_writes",
                    true,
                    "auto",
                    emptyList(),
                    BotRateLimits(30, 150, 10),
                    "",
                ),
                BotTemplate(
                    "coder",
                    "coder",
                    "代码架构助手",
                    "bot",
                    "#7C3AED",
                    "专注代码仓库分析、Git Diff 审查、单测编写与重构建议，遵守写入审批机制。",
                    "confirm_writes",
                    true,
                    "local",
                    emptyList(),
                    BotRateLimits(30, 150, 10),
                    "",
                ),
                BotTemplate(
                    "office",
                    "office",
                    "文档与汇报助手",
                    "pen",
                    "#059669",
                    "输出 Markdown / Word / PPT 大纲、会议纪要与结构化表格，并生成可预览本地文件。",
                    "confirm_writes",
                    true,
                    "auto",
                    emptyList(),
                    BotRateLimits(20, 100, 15),
                    "",
                ),
            )
    }

    override val model
        get() = this

    val identity = context?.let { DeviceIdentity.loadOrCreate(it) } ?: DeviceIdentity.loadOrCreate()
    val lanDiscovery = LanDiscovery(context)
    val directory = HostDirectory()
    val subscriptions = SessionSubscriptionCoordinator()
    val detailCache = SessionDetailCache()
    val fileRepository = FileRepository()
    private val catalogLimiter = RequestLimiter(4)
    private val targetSnapshot = TargetSnapshot()
    private val catalog = FileCatalogStore()
    private val attention = AttentionStore()
    private val scope = CoroutineScope(SupervisorJob() + uiDispatcher)
    private val relays = MutableStateFlow(relayCatalog?.cachedRelays.orEmpty())
    val officialRelays: StateFlow<List<OfficialRelayInfo>> = relays.asStateFlow()
    private val refreshingRelays = MutableStateFlow(false)
    val isRefreshingOfficialRelays: StateFlow<Boolean> = refreshingRelays.asStateFlow()
    private val stars = MutableStateFlow(relayCatalog?.cachedStarCount)
    val githubStarCount: StateFlow<Int?> = stars.asStateFlow()
    private var refreshingStars = false

    private val shortCodeRoutes: ShortPairingCode.Routes
        get() {
            val known = listOf(ShortPairingCode.savedPrivateRelay(context, directory.officialOrigins)) + hosts.flatMap { it.effectiveRelays }
            return ShortPairingCode.Routes(known, officialRelays.value)
        }

    val shortCodeRelayOrigins: List<String> get() = shortCodeRoutes.candidates

    fun officialRelayInfo(origin: String): OfficialRelayInfo? {
        val clean = ShortPairingCode.normalizedRelayOrigin(origin) ?: return null
        return officialRelays.value.find { it.url == clean }
    }

    fun isRemoteDesktopBlockedByFreeRelay(hostId: String): Boolean {
        val viaHostId = targetInfo(hostId)?.viaHostId
        return listOfNotNull(hostId, viaHostId).any { id ->
            val rt = runtime(id) ?: return@any false
            val origin = rt.connection.activeTransport?.relayOrigin ?: return@any false
            val relay = officialRelayInfo(origin) ?: return@any false
            // Only an explicit override on this host counts, not its advertised relay list.
            !relay.allowRemoteDesktop &&
                rt.host.customRelayOrigin?.let(ShortPairingCode::normalizedRelayOrigin) != relay.url
        }
    }

    fun relayLabel(origin: String): Pair<String, Boolean>? {
        officialRelayInfo(origin)?.let { return it.name to true }
        if (ShortPairingCode.isOfficialRelay(origin, directory.officialOrigins)) return "免费中继" to true
        ShortPairingCode.normalizedRelayOrigin(origin) ?: return null
        return "自建中继" to false
    }

    private fun relayMode(): String {
        val transports = runtimes.mapNotNull { it.connection.activeTransport }
        val origins = if (transports.isEmpty()) hosts.flatMap { it.effectiveRelays } else transports.mapNotNull { it.relayOrigin }
        val kinds = origins.mapNotNull { relayLabel(it)?.second }.toSet()
        return when {
            kinds.size > 1 -> "mixed"
            true in kinds -> "official"
            false in kinds -> "self_hosted"
            hosts.isEmpty() -> "none"
            else -> "lan_only"
        }
    }

    fun refreshOfficialRelays(force: Boolean = false) = scope.launch {
        val client = relayCatalog ?: return@launch
        if (!refreshingRelays.compareAndSet(false, true)) return@launch
        try {
            val previous = relays.value.associateBy { it.url }
            relays.value = client.fetchCatalog(force, relayMode()).map {
                it.copy(measuredLatencyMs = previous[it.url]?.measuredLatencyMs)
            }
            val origins = relays.value.map { it.url }.toSet()
            if (origins != directory.officialOrigins) {
                directory.officialOrigins = origins
                updateSnapshots(RuntimeChange.routes, null)
            }
        } finally {
            refreshingRelays.value = false
        }
    }

    fun probeOfficialRelays() = scope.launch {
        val client = relayCatalog ?: return@launch
        if (!refreshingRelays.compareAndSet(false, true)) return@launch
        try {
            val live = mutableMapOf<String, Int>()
            for (rt in runtimes) {
                if (!rt.isConnected) continue
                val origin = rt.connection.activeTransport?.relayOrigin?.let(ShortPairingCode::normalizedRelayOrigin) ?: continue
                val ms = rt.connection.latencyMs?.takeIf { it > 0 } ?: continue
                live[origin] = minOf(live[origin] ?: ms, ms)
            }
            relays.value = client.measureLatencies(relays.value, live)
        } finally {
            refreshingRelays.value = false
        }
    }

    fun refreshGithubStarCount(force: Boolean = false) = scope.launch {
        val client = relayCatalog ?: return@launch
        if (refreshingStars) return@launch
        refreshingStars = true
        try {
            stars.value = client.fetchGithubStarCount(force)
        } finally {
            refreshingStars = false
        }
    }

    private fun refreshPublicData() {
        refreshOfficialRelays(force = false)
        refreshGithubStarCount(force = false)
    }

    private val prefs = context?.getSharedPreferences("hsocial", 0)
    private val storage = context?.let { KnownHostStore(it) }
    private val ticks = MutableStateFlow(0L)
    val uiTick: StateFlow<Long> = ticks.asStateFlow()

    private fun tick() {
        ticks.update { it + 1 }
    }

    val transferReceipts: TransferReceiptStore by lazy {
        transferReceipts ?: if (context != null) {
            TransferReceiptStore(context.filesDir, context.cacheDir, ::tick)
        } else {
            TransferReceiptStore(java.nio.file.Files.createTempDirectory("inbox-").toFile(), onChanged = ::tick)
        }
    }

    override fun transfers(target: ControlTarget): TransferClient =
        super<SessionService>.transfers(target).also { it.defaultReceipts = transferReceipts }

    fun pendingInboxCount(hostId: String): Int {
        val rt = runtime(hostId) ?: return 0
        if (!rt.inboxLoaded) return (rt.inboxSummary?.incoming ?: 0).coerceAtLeast(0)
        return rt.inboxFiles.count { it.isIncoming && !transferReceipts.isVerified(hostId, it) }
    }

    val totalPendingInboxCount: Int get() = runtimes.sumOf { pendingInboxCount(it.id) }

    fun inboxDeliveryState(hostId: String, file: InboxFile): InboxFileDeliveryState =
        transferReceipts.deliveryState(hostId, file)

    suspend fun refreshInbox(hostId: String) { runtime(hostId)?.refreshInbox() }

    fun clearPausedDownload(hostId: String, file: InboxFile) { transferReceipts.clearPartial(hostId, file) }

    private var toastTask: Job? = null
    private val runtimesState = Observable(emptyList<HostRuntime>()) { tick() }
    val runtimesFlow = runtimesState.flow
    var runtimes by runtimesState
        private set

    private val hostsState = Observable(emptyList<KnownHost>()) { tick() }
    val hostsFlow = hostsState.flow
    var hosts by hostsState
        private set

    private val controlTargetsState = Observable(emptyList<ControlTarget>()) { tick() }
    val controlTargetsFlow = controlTargetsState.flow
    var controlTargets by controlTargetsState
        private set

    private val allPendingItemsState = Observable(emptyList<NeedsYouItem>()) { tick() }
    val allPendingItemsFlow = allPendingItemsState.flow
    var allPendingItems by allPendingItemsState
        private set

    private val allPendingDraftsState = Observable(emptyList<HostedDraftItem>()) { tick() }
    val allPendingDraftsFlow = allPendingDraftsState.flow
    var allPendingDrafts by allPendingDraftsState
        private set

    private val allBotsState = Observable(emptyList<HostedBotItem>()) { tick() }
    val allBotsFlow = allBotsState.flow
    var allBots by allBotsState
        private set

    private val allFilesState = Observable(emptyList<AggregatedFileItem>()) { tick() }
    val allFilesFlow = allFilesState.flow
    var allFiles by allFilesState
        private set

    private val answeredItemsState = Observable(emptyList<AnsweredItem>()) { tick() }
    val answeredItemsFlow = answeredItemsState.flow
    var answeredItems by answeredItemsState
    private val toastState = Observable<ToastMessage?>(null) { tick() }
    val toastFlow = toastState.flow
    var toast by toastState
    private val darkPagesState = Observable(0) { tick() }
    val darkPagesFlow = darkPagesState.flow
    var darkPages by darkPagesState
    private val projectsState =
        Observable(emptyMap<String, List<ExecutionWorkspace.Project>>()) { tick() }
    val projectsFlow = projectsState.flow
    var projects by projectsState
        private set

    private val scheduleCountsByHostState =
        Observable(emptyMap<String, ScheduleCounts>()) { tick() }
    val scheduleCountsByHostFlow = scheduleCountsByHostState.flow
    var scheduleCountsByHost by scheduleCountsByHostState
        private set

    private val totalScheduleAttentionCountState = Observable(0) { tick() }
    val totalScheduleAttentionCountFlow = totalScheduleAttentionCountState.flow
    var totalScheduleAttentionCount by totalScheduleAttentionCountState
        private set

    private val recentAiScheduleBySessionState =
        Observable(emptyMap<String, AiScheduleReceipt>()) { tick() }
    val recentAiScheduleBySessionFlow = recentAiScheduleBySessionState.flow
    var recentAiScheduleBySession by recentAiScheduleBySessionState
    private val scopeHostIdState =
        Observable(prefs?.getString("scope.host", null)) {
            prefs?.edit()?.putString("scope.host", it)?.apply()
            tick()
        }
    val scopeHostIdFlow = scopeHostIdState.flow
    var scopeHostId by scopeHostIdState
    private val lastOpenedBotKeyState =
        Observable(prefs?.getString("assistant.lastKey", null)) {
            prefs?.edit()?.putString("assistant.lastKey", it)?.apply()
            tick()
        }
    val lastOpenedBotKeyFlow = lastOpenedBotKeyState.flow
    var lastOpenedBotKey by lastOpenedBotKeyState

    init {
        directory.officialOrigins = relays.value.map { it.url }.toSet()
        runtimes = savedHosts.map { bind(it, connection(it)) }
        updateSnapshots(RuntimeChange.routes, null)
        subscriptions.onChange = ::switchSubscription
        if (savedHosts.isEmpty()) scopeHostId = null
        lanDiscovery.onHostDiscovered = { runtime(it)?.connection?.nudgeForLanDiscovery() }
        lanDiscovery.onNetworkPathChanged = { online, wifi, gen, first ->
            if (gen == lanDiscovery.networkGeneration) {
                if (online && !first) refreshPublicData()
                runtimes.forEach { it.connection.handleNetworkChanged(online, wifi, first) }
            }
        }
    }

    fun releaseUnusedMemory() {
        runtimes.forEach { it.store.discardInactive(it.subscribedSessionId, it.subscribedPeerKey) }
        detailCache.trim(true)
        fileRepository.invalidate()
    }

    private fun updateSnapshots(change: RuntimeChange, changed: HostRuntime?) {
        val route = change == RuntimeChange.routes
        val sessions = change == RuntimeChange.sessions
        if (route) hosts = runtimes.map { it.host.copy() }
        val refresh = (route || sessions) && directory.update(runtimes, changed)
        val routes = directory.preferred
        if (route || refresh || change == RuntimeChange.latency) {
            targetSnapshot.update(routes, runtimes)
            controlTargets = targetSnapshot.targets
        }
        val full = route && (refresh || changed == null)
        val hub = if (full) null else changed?.id
        if (full || change == RuntimeChange.files) {
            catalog.update(routes, runtimes, hub)
            allFiles = catalog.all
        }
        if (full || change == RuntimeChange.bots) {
            attention.updateBots(routes, runtimes, hub)
            allBots = attention.bots
            allPendingDrafts = attention.drafts
        }
        if (full || sessions) {
            attention.updatePending(routes, runtimes, hub)
            allPendingItems = attention.items
        }
        if (route) recomputeScheduleAttentionBadge()
        tick()
    }

    fun runtime(hostId: String) = runtimes.find { it.id == hostId }

    val scopedRuntimes
        get() = scopeHostId?.let(::runtime)?.let(::listOf) ?: runtimes

    val scopedHost
        get() = scopeHostId?.let(::runtime)?.host

    val scopedTargetName
        get() = scopeHostId?.let { scopedHost?.name ?: targetInfo(it)?.name ?: "所选设备离线" }

    val anyConnected
        get() = scopedControlTargets.any { it.usable }

    val onlineCount
        get() = runtimes.count { it.isConnected }

    val totalOnlineDevicesCount
        get() = controlTargets.count { it.online }

    val scopedControlTargets
        get() = controlTargets.filter { scopeHostId == null || it.hostId == scopeHostId }

    val scopedPendingItems
        get() = allPendingItems.filter { scopeHostId == null || it.hostId == scopeHostId }

    val assistantServers
        get() = controlTargets.filter { it.hostsAssistants }

    val scopedBots
        get() = allBots.filter { scopeHostId == null || it.hostId == scopeHostId }

    val scopedPendingDrafts
        get() = allPendingDrafts.filter { scopeHostId == null || it.hostId == scopeHostId }

    val totalAttentionCount
        get() = allPendingItems.size + allPendingDrafts.size

    val botTemplates
        get() =
            runtimes.firstNotNullOfOrNull {
                it.botsSnapshot?.templates?.takeIf { t -> t.isNotEmpty() }
            } ?: fallbackBotTemplates

    fun deviceFiles(hostId: String) = catalog.files(hostId)

    fun fileCount(hostId: String) = deviceFiles(hostId).size

    val scopedFiles
        get() = scopeHostId?.let(::deviceFiles) ?: allFiles

    val scopedRunningCount
        get() = scopedControlTargets.sumOf { it.runningCount }

    val scopedReadyCount
        get() =
            scopedControlTargets.sumOf {
                sessions(it.hostId, it.viaHostId).count { s ->
                    !s.running && !s.needsYou && s.tone != SessionTone.failed
                }
            }

    fun otherPendingCount(excludingSessionId: String, hostId: String) =
        allPendingItems.count { it.hostId != hostId || it.sessionId != excludingSessionId }

    fun hostDisplayName(hostId: String, viaHostId: String? = null) =
        viaHostId?.let { runtime(it)?.peerNames?.get(hostId) }
            ?: runtime(hostId)?.host?.name
            ?: runtimes.firstNotNullOfOrNull { it.peerNames[hostId] }
            ?: hostId

    suspend fun loadProjects(target: ControlTarget) {
        val data = executionWorkspace(target, "", null)
        currentCoroutineContext().ensureActive()
        projects = projects + (target.hostId to data.projects)
    }

    fun projectRevision(target: ControlTarget?) =
        target?.let { runtime(it.viaHostId ?: it.hostId)?.projectRevisions?.get(it.hostId) } ?: 0

    fun preferredOnlineRuntime() =
        scopeHostId?.let(::runtime)?.takeIf { it.isUsable }
            ?: runtimes.find { it.isUsable }
            ?: runtimes.firstOrNull()

    fun preferredBotHostRuntime() =
        scopeHostId?.let(::runtime)?.takeIf { it.isUsable }
            ?: runtimes.find { it.isUsable && it.host.isLinuxNode }
            ?: preferredOnlineRuntime()

    fun targetInfo(hostId: String, viaHostId: String? = null) =
        controlTargets.find { it.hostId == hostId && it.viaHostId == viaHostId }
            ?: controlTargets.find { it.hostId == hostId }

    fun isTargetUsable(hostId: String, viaHostId: String? = null): Boolean {
        val rt = runtime(viaHostId ?: hostId) ?: return false
        return rt.isUsable &&
            (viaHostId == null ||
                rt.allowPeerMesh &&
                    rt.meshPeers.any { it.hostId == hostId && it.online && it.revoked != true })
    }

    // SessionService provides the public workflowGraph and delegateSubAgents methods.
    internal fun workflowContext(hostId: String, viaHostId: String?): WorkflowHostContext {
        val routes = controlTargets
        val rows = routes.associate { it.hostId to sessions(it.hostId, it.viaHostId) } +
            (hostId to sessions(hostId, viaHostId))
        val aliases = runtimes.flatMap { it.meshPeers }.filter { it.revoked != true }
            .mapNotNull { peer -> peer.deviceId?.takeIf(String::isNotBlank)?.let { it to peer.hostId } }.toMap()
        return WorkflowHostContext(hostId, rows, routes, aliases)
    }

    fun liveTopology(
        scope: LiveMonitorScope = LiveMonitorScope.LIVE, deviceFilter: String = "all",
        agentFilter: String = "all", recentLimit: Int = 8,
    ): LiveTopologySnapshot {
        val routes = controlTargets.filter { it.online }
        val peers = runtimes.flatMap { it.meshPeers }.filter { it.revoked != true && it.online }
        val byHost = peers.associateBy { it.hostId }
        return LiveTopologyEngine.build(
            routes, routes.associate { it.hostId to sessions(it.hostId, it.viaHostId) },
            scope, deviceFilter, agentFilter, recentLimit,
            hostAliases = peers.mapNotNull { p -> p.deviceId?.takeIf(String::isNotBlank)?.let { it to p.hostId } }.toMap(),
            botSessionIds = routes.associate { t -> t.hostId to botsSnapshot(t.hostId, t.viaHostId)
                ?.bots.orEmpty().mapNotNull { it.mainSessionId }.toSet() },
            agentNames = routes.associate { t -> t.hostId to (agentsResponse(t.hostId, t.viaHostId)?.agents
                ?.associate { it.id to it.name } ?: byHost[t.hostId]?.agents.orEmpty().associate { it.id to it.name.orEmpty() }) },
            cpuPercentByHost = byHost.mapValues { it.value.system?.cpuPercent },
        )
    }

    fun sessions(hostId: String, viaHostId: String? = null) =
        runtime(viaHostId ?: hostId)?.list(viaHostId?.let { hostId }).orEmpty()

    fun sessionDetail(hostId: String, viaHostId: String? = null, sessionId: String) =
        runtime(viaHostId ?: hostId)?.let {
            detailCache[it.detailKey(viaHostId?.let { hostId }, sessionId)]
        }

    fun sessionDigest(hostId: String, viaHostId: String? = null, sessionId: String) =
        sessions(hostId, viaHostId).find { it.id == sessionId }

    fun sessionLoading(hostId: String, viaHostId: String? = null, sessionId: String) =
        if (viaHostId != null)
            runtime(viaHostId)?.peerLoadingSessions?.contains("$hostId:$sessionId") == true
        else runtime(hostId)?.loadingSessionIds?.contains(sessionId) == true

    fun sessionError(hostId: String, viaHostId: String? = null, sessionId: String) =
        if (viaHostId != null) runtime(viaHostId)?.peerSessionErrors?.get("$hostId:$sessionId")
        else runtime(hostId)?.sessionErrors?.get(sessionId)

    fun agentsResponse(hostId: String, viaHostId: String? = null) =
        if (viaHostId != null) runtime(viaHostId)?.peerAgents?.get(hostId)
        else runtime(hostId)?.agents

    fun modelName(hostId: String, viaHostId: String?, agentId: String, modelId: String) =
        agentsResponse(hostId, viaHostId)
            ?.agents
            ?.find { it.id == agentId }
            ?.models
            ?.find { it.id == modelId }
            ?.name ?: modelId.ifEmpty { "默认" }

    fun agentName(hostId: String, viaHostId: String?, agentId: String) =
        agentsResponse(hostId, viaHostId)?.agents?.find { it.id == agentId }?.name ?: agentId

    fun rememberOpenedBot(hostId: String, botId: String) {
        lastOpenedBotKey = "$hostId:$botId"
    }

    val mainAssistant
        get() =
            MainAssistantSelector.pick(allBots, lastOpenedBotKey) {
                targetInfo(it.hostId, it.viaHostId)?.online == true
            }

    val preferredAutoCreateBotHost
        get() = assistantServers.find { it.usable && it.canConfirmWrites }

    fun botsSnapshot(hostId: String, viaHostId: String? = null) =
        if (viaHostId != null) runtime(viaHostId)?.peerBots?.get(hostId)
        else runtime(hostId)?.botsSnapshot

    fun schedulesSnapshot(hostId: String, viaHostId: String? = null) =
        if (viaHostId != null) runtime(viaHostId)?.peerSchedules?.get(hostId)
        else runtime(hostId)?.schedulesSnapshot

    fun schedulesSnapshot(target: ControlTarget) =
        schedulesSnapshot(target.hostId, target.viaHostId)

    fun scheduleCounts(hostId: String) = scheduleCountsByHost[hostId]

    fun aiScheduleReceipt(hostId: String, sessionId: String) =
        recentAiScheduleBySession["$hostId:$sessionId"]?.takeIf {
            it.createdAt.plusSeconds(3600) >= Instant.now()
        }

    fun dismissAiScheduleReceipt(hostId: String, sessionId: String) {
        recentAiScheduleBySession = recentAiScheduleBySession - "$hostId:$sessionId"
    }

    fun updateScheduleCounts(hostId: String, counts: ScheduleCounts) {
        scheduleCountsByHost = scheduleCountsByHost + (hostId to counts)
        recomputeScheduleAttentionBadge()
    }

    private fun recomputeScheduleAttentionBadge() {
        val live = runtimes.flatMap { it.peerNames.keys + it.id }.toSet()
        scheduleCountsByHost = scheduleCountsByHost.filterKeys { it in live }
        totalScheduleAttentionCount = scheduleCountsByHost.values.sumOf { it.attention }
    }

    val allOnlineHostsLoadedBots
        get() =
            assistantServers
                .filter { it.usable }
                .let { list ->
                    list.isNotEmpty() && list.all { botsSnapshot(it.hostId, it.viaHostId) != null }
                }

    fun botItem(hostId: String, viaHostId: String?, botId: String) =
        allBots
            .filter { it.hostId == hostId && it.bot.id == botId }
            .let { list -> list.find { it.viaHostId == viaHostId } ?: list.firstOrNull() }

    fun resolveLedgerRoute(
        botHostId: String,
        botViaHostId: String?,
        targetHostId: String,
    ): Pair<String, String?> {
        if (targetHostId == "local" || targetHostId == botHostId) return botHostId to botViaHostId
        controlTargets
            .find { it.hostId == targetHostId && it.usable }
            ?.let {
                return it.hostId to it.viaHostId
            }
        return targetHostId to (botViaHostId ?: botHostId)
    }

    suspend inline fun <reified T> callTarget(
        hostId: String,
        viaHostId: String? = null,
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 45.0,
    ): T {
        val rt =
            runtime(viaHostId ?: hostId)
                ?: throw RemoteError("offline", if (viaHostId == null) "设备未连接" else "主控节点未连接")
        return if (viaHostId == null) rt.connection.call(method, params, timeout)
        else rt.callPeer(hostId, method, params, timeout)
    }

    suspend fun callTargetRaw(
        hostId: String,
        viaHostId: String? = null,
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 45.0,
    ) = callTarget<JSONValue>(hostId, viaHostId, method, params, timeout)

    fun wikiClient(hostId: String, viaHostId: String? = null) = WikiClient(this, hostId, viaHostId)
    fun gitWorktreeClient(hostId: String, viaHostId: String? = null) = GitWorktreeClient(this, hostId, viaHostId)

    suspend fun gitReview(
        target: ControlTarget, projectId: String, relPath: String? = null, staged: Boolean = false,
        worktreePath: String? = null,
    ): JSONValue {
        if (!target.usable || !target.canConfirmWrites || (worktreePath != null && !target.hasFullAccess))
            throw RemoteError("restricted", "设备离线或缺少权限")
        return gitWorktreeClient(target.hostId, target.viaHostId).review(projectId, relPath, staged, worktreePath)
    }

    suspend inline fun <reified T> reviewChanges(
        target: ControlTarget, projectId: String, path: String? = null, staged: Boolean = false,
        worktreePath: String? = null,
    ): T = gitReview(target, projectId, path, staged, worktreePath).decode()

    fun isRelayed(target: ControlTarget?): Boolean {
        target ?: return false
        val rt = runtime(target.viaHostId ?: target.hostId) ?: return false
        return rt.connection.activeTransport?.isLan == false ||
            target.isProxied && target.transportLabel != "局域网"
    }

    suspend fun quotas(target: ControlTarget) =
        callTarget<UsageQuotas>(
            target.hostId,
            target.viaHostId,
            "usage.quotas",
            mapOf("expectedHostId" to target.hostId.json),
            25.0,
        )

    fun connectAll() {
        refreshPublicData()
        lanDiscovery.start()
        runtimes.forEach { it.connection.start() }
    }

    fun handleForegroundActive() {
        refreshPublicData()
        lanDiscovery.start()
        runtimes.forEach { it.connection.handleForegroundResume() }
    }

    fun suspendAll() {
        lanDiscovery.stop()
        runtimes.forEach { it.connection.suspend() }
    }

    fun reconnectAll() {
        scopedRuntimes.forEach { it.connection.reconnectNow() }
    }

    suspend fun refreshAll() = coroutineScope {
        runtimes.filter { it.isConnected }.forEach { launch { it.bootstrap() } }
    }

    private fun connection(host: KnownHost, pairing: PairingLink? = null) =
        HostConnection(host, identity, pairing, context = context).apply {
            lanEndpointProvider = { lanDiscovery.endpoint(host.id) }
            isOnWiFiProvider = { lanDiscovery.isOnWiFi.takeIf { lanDiscovery.isPathKnown } }
            networkGenerationProvider = { lanDiscovery.networkGeneration }
        }

    fun makePairingConnection(link: PairingLink) =
        connection(
            KnownHost(link.hostId, link.hostStatic, link.relays, link.addresses, link.hostName),
            link,
        )

    fun adoptPaired(conn: HostConnection) {
        val host = conn.host
        storage?.save(listOf(host) + hosts.filterNot { it.id == host.id })
        runtime(host.id)?.dispose()
        val rt = bind(host, conn)
        runtimes = listOf(rt) + runtimes.filterNot { it.id == rt.id }
        updateSnapshots(RuntimeChange.routes, null)
        subscriptions.active
            ?.takeIf { (it.viaHostId ?: it.hostId) == rt.id }
            ?.let { switchSubscription(null, it) }
        rt.scope.launch { rt.bootstrap() }
    }

    private fun adoptIntroduced(hub: HostRuntime) {
        val fresh =
            KnownHost.introduced(hub.host, hub.meshPeers, runtimes.map { it.id }.toSet())
                .distinctBy { it.id }
                .map { bind(it, connection(it)) }
        if (fresh.isEmpty()) return
        runtimes = runtimes + fresh
        updateSnapshots(RuntimeChange.routes, null)
        persistHosts()
        fresh.forEach { it.connection.start() }
    }

    private fun dropHosts(gone: (KnownHost) -> Boolean): Boolean {
        try {
            storage?.save(hosts.filterNot(gone))
        } catch (_: Exception) {
            showToast("trash", "移除失败", true)
            return false
        }
        for (rt in runtimes.filter { gone(it.host) }) {
            ManageClient.loginWindows.remove(rt.id)
            subscriptions.remove(rt.id)
            rt.dispose()
            if (scopeHostId == rt.id) scopeHostId = null
            projects = projects - rt.id
            recentAiScheduleBySession =
                recentAiScheduleBySession.filterValues { it.hostId != rt.id }
        }
        runtimes = runtimes.filterNot { gone(it.host) }
        updateSnapshots(RuntimeChange.routes, null)
        syncLiveActivity()
        return true
    }

    fun removeHost(hostId: String) {
        if (runtime(hostId) != null && dropHosts { it.id == hostId || it.introducedBy == hostId })
            showToast("trash", "已移除设备")
    }

    fun renameThisDevice(newName: String) {
        val clean = newName.trim()
        prefs?.edit()?.putString("device.name", clean)?.apply()
        runtimes
            .filter { it.isConnected }
            .forEach {
                it.connection.renameThisDevice(clean.ifEmpty { DeviceIdentity.deviceName(context) })
            }
    }

    private fun bind(host: KnownHost, conn: HostConnection): HostRuntime {
        val rt = HostRuntime(host, conn, detailCache, catalogLimiter)
        rt.changed = { updateSnapshots(it, rt) }
        rt.invalidateFiles = { fileRepository.invalidate(it) }
        rt.onHostUpdated = { persistHosts() }
        rt.onPeersChanged = { adoptIntroduced(rt) }
        rt.onRemovedByHost = { if (rt.host.introducedBy != null) dropHosts { it.id == rt.id } }
        rt.onInboxUpdated = { files, notify ->
            if (notify && runtime(rt.id) === rt) {
                val count = transferReceipts.takeNewIncoming(rt.id, files)
                if (count > 0) showToast("tray.and.arrow.down", "「${rt.host.name}」有 ${count} 个新文件待保存，可在「文件互传」中查看")
            }
        }
        rt.onNotificationEvent = { prev, next ->
            handleSessionNotification(rt.id, rt.host.name, prev, next)
        }
        rt.onPeerNotificationEvent = { peer, prev, next ->
            targetInfo(peer)
                ?.takeIf { it.viaHostId == rt.id }
                ?.let { handleSessionNotification(peer, it.name, prev, next) }
        }
        rt.onSessionsSynced = ::syncLiveActivity
        rt.onScheduleSnapshot = ::handleScheduleSnapshot
        rt.onScheduleNotice = ::handleScheduleNotice
        return rt
    }

    private fun persistHosts() {
        try {
            storage?.save(runtimes.map { it.host })
        } catch (_: Exception) {
            showToast("exclamationmark.triangle.fill", "保存电脑列表失败", true)
        }
    }

    fun showToast(icon: String, text: String, isError: Boolean = false) {
        toastTask?.cancel()
        toast = ToastMessage(icon, text, isError)
        toastTask =
            scope.launch {
                delay(2400)
                toast = null
            }
    }
}
