package app.hsocial.mobile.app.services

import androidx.compose.runtime.*
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.infrastructure.*
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.store.KnownHost
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class HostRuntime(
    host: KnownHost,
    val connection: HostConnection,
    val detailCache: SessionDetailCache = SessionDetailCache(),
    val catalogLimiter: RequestLimiter = RequestLimiter(4),
    internal val scope: CoroutineScope = CoroutineScope(SupervisorJob() + uiDispatcher),
) {
    val id = host.hostId
    val stateFlow = connection.stateFlow
    val state
        get() = connection.state

    val isConnected
        get() = state.isConnected

    val isUsable
        get() = isConnected

    val welcome
        get() = connection.welcome

    val store = SessionStore(scope)
    val catalogRequests = RequestCoalescer<String?, Unit>()
    private val ticks = MutableStateFlow(0L)
    val uiTick = ticks.asStateFlow()
    var changed: ((RuntimeChange) -> Unit)? = null
    var invalidateFiles: ((String) -> Unit)? = null
    var onTurnFinished: ((String?) -> Unit)? = null
    var onHostUpdated: ((KnownHost) -> Unit)? = null
    var onNotificationEvent: ((SessionDigest?, SessionDigest) -> Unit)? = null
    var onPeerNotificationEvent: ((String, SessionDigest?, SessionDigest) -> Unit)? = null
    var onSessionsSynced: (() -> Unit)? = null
    var onInboxUpdated: ((List<InboxFile>, Boolean) -> Unit)? = null
    var onPeersChanged: (() -> Unit)? = null
    var onRemovedByHost: (() -> Unit)? = null
    var onScheduleSnapshot: ((String, SchedulesSnapshot?) -> Unit)? = null
    var onScheduleNotice: ((String, String, JSONValue) -> Unit)? = null

    internal fun emit(kind: RuntimeChange = RuntimeChange.content) {
        ticks.value++
        changed?.invoke(kind)
    }

    private var hostData by mutableStateOf(host)
    var host: KnownHost
        get() = hostData
        set(value) {
            hostData = value
            emit(RuntimeChange.routes)
        }

    private var grantRevision = 0L
    private var meshRevision = 0L
    // A peer can disappear and be paired again with exactly the same ID and grant.
    private val peerAccess = mutableMapOf<String, Any>()
    private var grantData by mutableStateOf(welcome?.device?.grant ?: "readonly")
    var grant: String
        get() = grantData
        set(value) {
            if (grantData == value) return
            grantData = value
            grantRevision++
            // The bridge projects prompts and shell commands according to both grants.
            schedulesSnapshot = null
            peerSchedules.clear()
            catalogRequests.cancel { true }
            invalidateFiles?.invoke(id)
            files = emptyList()
            peerFiles.clear()
            emit(RuntimeChange.files)
            emit(RuntimeChange.routes)
        }

    var remoteControl by mutableStateOf(welcome?.device?.remoteControl == true)
    var agents by mutableStateOf<AgentsResponse?>(null)
    private var sessionRows by mutableStateOf(emptyList<SessionDigest>())
    var sessions: List<SessionDigest>
        get() = sessionRows
        set(value) {
            sessionRows = value
            emit(if (skipSummary) RuntimeChange.content else RuntimeChange.sessions)
        }

    private var skipSummary = false
    val details
        get() = detailCache.bucket(id).direct

    val peerDetails
        get() = detailCache.bucket(id).peers

    private var fileRows by mutableStateOf(emptyList<RemoteFileMeta>())
    var files: List<RemoteFileMeta>
        get() = fileRows
        set(value) {
            if (fileRows != value) {
                fileRows = value
                emit(RuntimeChange.files)
            }
        }

    private val botReads = mutableMapOf<String?, Any>()
    private var botData by mutableStateOf<BotsSnapshot?>(null)
    var botsSnapshot: BotsSnapshot?
        get() = botData
        set(value) {
            botReads.remove(null)
            botData = value
            emit(RuntimeChange.bots)
        }

    var schedulesSnapshot by mutableStateOf<SchedulesSnapshot?>(null)
    var inboxRevision by mutableIntStateOf(0)
        private set
    var inboxFiles by mutableStateOf(emptyList<InboxFile>())
        private set
    var inboxSummary by mutableStateOf(welcome?.inbox)
        private set
    var inboxLoaded by mutableStateOf(false)
        private set
    private var inboxRequest = 0L
    private var notifyInbox = false
    internal var inboxClient = TransferClient(id) { method, params ->
        connection.callRaw(method, params, 25.0)
    }

    val projectRevisions = mutableStateMapOf<String, Int>()
    var peerNames by mutableStateOf(emptyMap<String, String>())
        private set

    private var peerRows by mutableStateOf(emptyList<MeshPeerInfo>())
    var meshPeers: List<MeshPeerInfo>
        get() = peerRows
        set(value) {
            meshRevision++
            val previous = peerRows
            peerRows = value
            peerNames =
                value
                    .filter { it.revoked != true }
                    .distinctBy { it.hostId }
                    .associate { it.hostId to it.name }
            for (peer in previous) {
                val current = value.find { it.hostId == peer.hostId && it.revoked != true }
                if (current?.online == true && !peer.online) revisions.remove(peer.hostId)
                if (current == null || current.online != peer.online || current.grant != peer.grant)
                    peerAccess.remove(peer.hostId)
                if (current == null || current.grant != peer.grant) {
                    peerSchedules.remove(peer.hostId)
                    catalogRequests.cancel { it == peer.hostId }
                    peerFiles.remove(peer.hostId)
                    invalidateFiles?.invoke(peer.hostId)
                }
            }
            pruneRemovedPeerCaches()
            emit(RuntimeChange.routes)
        }

    var allowPeerMesh = false
        set(value) {
            if (field != value) {
                field = value
                if (!value) invalidateFiles?.invoke(id)
                emit(RuntimeChange.routes)
            }
        }

    val peerAgents = mutableStateMapOf<String, AgentsResponse>()
    val peerSessions = mutableStateMapOf<String, List<SessionDigest>>()
    val peerFiles = mutableStateMapOf<String, List<RemoteFileMeta>>()
    val peerBots = mutableStateMapOf<String, BotsSnapshot>()
    val peerSchedules = mutableStateMapOf<String, SchedulesSnapshot>()
    val peerLoadingSessions = mutableStateListOf<String>()
    val peerSessionErrors = mutableStateMapOf<String, String>()
    var lastSyncedAt by mutableStateOf<Instant?>(null)
    var subscribedSessionId: String? = null
        set(value) {
            field = value
            pinDetails()
        }

    var subscribedPeerKey: String? = null
        set(value) {
            field = value
            pinDetails()
        }

    var sessionsError by mutableStateOf<String?>(null)
    var botsError by mutableStateOf<String?>(null)
    var filesError by mutableStateOf<String?>(null)
    val sessionErrors = mutableStateMapOf<String, String>()
    val loadingSessionIds = mutableStateListOf<String>()
    internal val subscriptionTasks = mutableMapOf<String?, Job>()
    private val revisions = mutableMapOf<String?, Int>()
    val runningCount
        get() = sessions.count { it.running }

    val pendingItems
        get() =
            sessions.flatMap {
                NeedsYouItem.all(it, id, hostName = host.name, hostPlatform = host.platform)
            } +
                meshPeers
                    .filter { it.online && it.revoked != true }
                    .flatMap { p ->
                        list(p.hostId).flatMap {
                            NeedsYouItem.all(it, p.hostId, id, host.name, p.name, p.safePlatform)
                        }
                    }

    init {
        connection.onConnected = { payload ->
            this.host = connection.host
            inboxRevision++
            inboxRequest++
            inboxSummary = payload.inbox
            grant = payload.device?.grant ?: "readonly"
            remoteControl = payload.device?.remoteControl == true
            store.cancelPendingFlushes()
            revisions.clear()
            onHostUpdated?.invoke(this.host)
            scope.launch { bootstrap(true) }
        }
        connection.onRemoved = {
            this.host = connection.host
            onHostUpdated?.invoke(this.host)
            catalogRequests.cancel { true }
            invalidateFiles?.invoke(id)
            inboxRequest++
            inboxFiles = emptyList()
            inboxSummary = null
            inboxLoaded = false
            notifyInbox = false
            store.reset()
            detailCache.drop(id)
            grant = "readonly"
            remoteControl = false
            allowPeerMesh = false
            meshPeers = emptyList()
            files = emptyList()
            agents = null
            botsSnapshot = null
            schedulesSnapshot = null
            sessions = emptyList()
            ManageClient.loginWindows.remove(id)
            onScheduleSnapshot?.invoke(id, null)
            onSessionsSynced?.invoke()
            onRemovedByHost?.invoke()
        }
        connection.onSessionPush = ::handlePush
        connection.onRouteChanged = {
            if (!isConnected) store.cancelPendingFlushes()
            emit(RuntimeChange.routes)
        }
        connection.onLatencyChanged = { emit(RuntimeChange.latency) }
        connection.onEvent = { handleEvent(it) }
    }

    fun dispose() {
        changed = null
        scope.cancel()
        catalogRequests.cancel { true }
        store.reset()
        detailCache.drop(id)
        invalidateFiles?.invoke(id)
        connection.suspend()
    }

    suspend inline fun <reified T> callPeer(
        peerHostId: String,
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 35.0,
    ): T =
        connection.call(
            "mobile.peers.call",
            mapOf(
                "hostId" to peerHostId.json,
                "method" to method.json,
                "params" to JSONValue.Object(params),
                "timeoutMs" to JSONValue.Number(timeout * 1000),
            ),
            timeout + 5,
        )

    suspend fun callPeerRaw(
        peerHostId: String,
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 35.0,
    ) = callPeer<JSONValue>(peerHostId, method, params, timeout)

    private suspend inline fun <reified T> read(
        peer: String?,
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 45.0,
    ): T =
        if (peer == null) connection.call(method, params, timeout)
        else callPeer(peer, method, params, timeout)

    fun hasPeer(peer: String) = meshPeers.any { it.hostId == peer && it.revoked != true }

    fun pruneRemovedPeerCaches() {
        val valid = peerNames.keys
        val cached =
            peerDetails.keys +
                peerSessions.keys +
                peerFiles.keys +
                peerBots.keys +
                botReads.keys.filterNotNull() +
                peerAgents.keys +
                peerSchedules.keys +
                store.reducers.keys.filterNotNull() +
                revisions.keys.filterNotNull()
        for (key in cached - valid) {
            store.reset(key)
            detailCache.drop(id, key)
            revisions.remove(key)
            peerSchedules.remove(key)
            peerSessions.remove(key)
            peerAgents.remove(key)
            botReads.remove(key)
            peerBots.remove(key)
            peerFiles.remove(key)
            projectRevisions.remove(key)
        }
        catalogRequests.cancel { it != null && it !in valid }
        peerSessionErrors.keys.removeAll { it.substringBefore(':') !in valid }
        peerLoadingSessions.removeAll { it.substringBefore(':') !in valid }
    }

    // A newer list supersedes older replies, but must inherit an outstanding arrival notice.
    suspend fun refreshInbox(notifyNew: Boolean = false) {
        if (!isConnected) return
        val generation = connection.generation
        val request = ++inboxRequest
        notifyInbox = notifyInbox || notifyNew
        val rows = try {
            inboxClient.list()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { return }
        currentCoroutineContext().ensureActive()
        if (request != inboxRequest || generation != connection.generation || !isConnected) return
        inboxFiles = rows
        inboxLoaded = true
        val notify = notifyInbox
        notifyInbox = false
        onInboxUpdated?.invoke(rows, notify)
        emit()
    }

    suspend fun bootstrap(restore: Boolean = false) {
        if (!isConnected) return
        val generation = connection.generation
        if (restore) {
            subscribedSessionId?.let { resumeOrLoadSession(it, null) }
            if (generation != connection.generation) return
            subscribedPeerKey?.let {
                resumeOrLoadSession(it.substringAfter(':'), it.substringBefore(':'))
            }
            if (generation != connection.generation) return
            resumeOrRefreshSessions()
        }
        if (generation != connection.generation) return
        coroutineScope {
            if (!restore) launch { refreshSessions() }
            launch { refreshAgents() }
            launch { refreshBots() }
            launch { refreshFiles() }
            launch { refreshInbox(notifyNew = true) }
            if (restore) {
                launch { refreshSchedules() }
                launch { refreshMeshPeers() }
            }
        }
        if (!restore && generation == connection.generation) {
            subscribedSessionId?.let { loadSession(it) }
            coroutineScope {
                launch { refreshSchedules() }
                launch { refreshMeshPeers() }
            }
        }
    }

    suspend fun resumeOrRefreshSessions() = resume(null, null)

    suspend fun resumeOrLoadSession(sessionId: String, peer: String?) = resume(peer, sessionId)

    private suspend fun resume(peer: String?, sid: String?) {
        val gen = connection.generation
        fun stillCurrent() = gen == connection.generation && (sid == null ||
            if (peer == null) subscribedSessionId == sid
            else subscribedPeerKey == "$peer:$sid" && hasPeer(peer))
        if (!stillCurrent()) return
        val cursor = store.cursor(peer, sid)
        if (cursor != null)
            try {
                var after = cursor.seq
                for (page in 0..4) {
                    if (page == 0 && peer != null) {
                        sendSubscription(peer, sid)?.join()
                        if (!stillCurrent()) return
                    }
                    val args = buildMap {
                        put("epoch", cursor.epoch.json)
                        put("afterSeq", JSONValue.Number(after))
                        put("limit", JSONValue.Number(200))
                        if (sid != null) {
                            put("sessionId", sid.json)
                            put("subscribe", JSONValue.Bool(page == 0))
                        }
                    }
                    val ticket = store.readBarrier(peer)
                    val pageResult = read<MobileResumeResponse>(peer, "mobile.resume", args, 15.0)
                    if (!stillCurrent()) return
                    if (applyResumeResponse(pageResult, peer, sid, ticket)) break
                    if (!pageResult.hasMore) {
                        if (sid == null) sessionsError = null
                        lastSyncedAt = Instant.now()
                        return
                    }
                    val next = pageResult.coveredThrough ?: break
                    if (next <= after) break
                    after = next
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                /* Older hosts need a snapshot. */
            }
        if (!stillCurrent()) return
        if (sid == null) refreshSessions()
        else {
            // An earlier unsubscribe can still be in flight. Register before taking a snapshot.
            sendSubscription(peer, sid)?.join()
            if (stillCurrent()) load(peer, sid)
        }
    }

    suspend fun refreshSessions() {
        refreshList(null)
    }

    suspend fun refreshPeerSessions(peerHostId: String) {
        refreshList(peerHostId)
    }

    internal suspend fun refreshList(peer: String?): MobileSessionsResponse? {
        if (peer != null && (!isUsable || !hasPeer(peer))) return null
        val ticket = store.readBarrier(peer)
        try {
            val result =
                read<MobileSessionsResponse>(
                    peer,
                    "mobile.sessions",
                    timeout = if (peer == null) 45.0 else 25.0,
                )
            if (store.reducers[peer]?.sameGeneration(ticket) != true) return null
            mergeSessions(result, peer, ticket)
            if (peer == null) {
                sessionsError = null
                lastSyncedAt = Instant.now()
            }
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (peer == null) sessionsError = e.message
            return null
        }
    }

    suspend fun refreshAgents() {
        attempt {
            agents = connection.call<AgentsResponse>("acp.agents", timeout = 60.0)
            emit()
        }
    }

    suspend fun refreshPeerAgents(peerHostId: String) {
        attempt {
            val result = callPeer<AgentsResponse>(peerHostId, "acp.agents", timeout = 45.0)
            if (hasPeer(peerHostId)) {
                peerAgents[peerHostId] = result
                emit()
            }
        }
    }

    private fun Exception.visible() =
        message?.takeUnless { remoteCode in setOf("restricted", "unsupported") }

    suspend fun refreshBots() = readBots(null)

    suspend fun refreshPeerBots(peerHostId: String) = readBots(peerHostId)

    private suspend fun readBots(peer: String?) {
        if (peer != null && !hasPeer(peer)) return
        // bots.list has no sequence number. A newer request or push retires this read.
        val ticket = Any()
        val generation = connection.generation
        botReads[peer] = ticket
        fun current() = botReads[peer] === ticket && generation == connection.generation
        try {
            val result = read<BotsSnapshot>(peer, "bots.list", timeout = if (peer == null) 45.0 else 20.0)
            if (!current()) return
            if (peer == null) {
                botsSnapshot = result
                botsError = null
                lastSyncedAt = Instant.now()
            } else if (hasPeer(peer)) {
                peerBots[peer] = result
                emit(RuntimeChange.bots)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (peer == null && current()) botsError = e.visible()
        } finally {
            botReads.remove(peer, ticket)
        }
    }

    fun applySchedulesSnapshot(snap: SchedulesSnapshot) = schedules(null, snap)

    fun applyPeerSchedulesSnapshot(peerHostId: String, snap: SchedulesSnapshot) =
        schedules(peerHostId, snap)

    private fun schedules(peer: String?, snap: SchedulesSnapshot) {
        if (peer != null && !hasPeer(peer)) return
        // Zero is a real initial revision. A legacy host may omit the field altogether.
        snap.revision?.let { rev ->
            if (rev < (revisions[peer] ?: 0)) return
            revisions[peer] = rev
        }
        if (peer == null) {
            schedulesSnapshot = snap
            lastSyncedAt = Instant.now()
        } else peerSchedules[peer] = snap
        emit()
        onScheduleSnapshot?.invoke(peer ?: id, snap)
    }

    suspend fun refreshSchedules() = fetchSchedules(null)

    suspend fun refreshPeerSchedules(peerHostId: String) = fetchSchedules(peerHostId)

    private suspend fun fetchSchedules(peer: String?) = attempt { readSchedules(peer) }

    internal suspend fun readSchedules(peer: String?): SchedulesSnapshot {
        val gen = connection.generation
        val access = grantRevision
        if (peer != null && !hasPeer(peer)) throw RemoteError("offline", "设备未连接")
        val peerTicket = peer?.let { peerAccess.getOrPut(it) { Any() } }
        val snap = read<SchedulesSnapshot>(
            peer, "schedules.list", mapOf("expectedHostId" to (peer ?: id).json), 20.0,
        )
        if (gen != connection.generation || access != grantRevision ||
            (peer != null && (!hasPeer(peer) || peerAccess[peer] !== peerTicket)))
            throw RemoteError("restricted", "设备授权或连接已变更，请重新加载")
        schedules(peer, snap)
        return (if (peer == null) schedulesSnapshot else peerSchedules[peer])
            ?: throw RemoteError("offline", "定时任务已变更，请重新加载")
    }

    suspend fun refreshFiles(force: Boolean = false) = refreshCatalog(null, force)

    suspend fun refreshPeerFiles(peerHostId: String, force: Boolean = false) =
        refreshCatalog(peerHostId, force)

    private suspend fun refreshCatalog(peer: String?, force: Boolean) {
        if (peer != null && (!isUsable || !hasPeer(peer))) return
        try {
            catalogRequests.run(peer) {
                catalogLimiter.run {
                    val response =
                        read<RemoteFilesResponse>(
                            peer,
                            if (peer == null) "mobile.files.list" else "files.list",
                            mapOf("forceRefresh" to JSONValue.Bool(force)),
                            if (peer == null) 45.0 else 25.0,
                        )
                    currentCoroutineContext().ensureActive()
                    if (peer == null) {
                        files = response.files
                        filesError = null
                        lastSyncedAt = Instant.now()
                    } else if (hasPeer(peer)) {
                        peerFiles[peer] = response.files
                        emit(RuntimeChange.files)
                    }
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
        } catch (e: Exception) {
            if (peer == null) filesError = e.visible()
        }
    }

    suspend fun refreshMeshPeers() {
        attempt {
            val before = meshRevision
            val gen = connection.generation
            val res = connection.call<MobilePeersListResponse>("mobile.peers.list")
            if (before != meshRevision || gen != connection.generation) return@attempt
            allowPeerMesh = res.allowPeerMesh == true
            meshPeers = res.peers.filter { it.revoked != true }
            onPeersChanged?.invoke()
            refreshPeers(meshPeers.filter { it.online }.take(8))
        }
    }

    private suspend fun refreshPeers(peers: List<MeshPeerInfo>) {
        for (batch in peers.chunked(2)) coroutineScope {
            batch.forEach { launch { refreshPeerOverview(it.hostId) } }
        }
    }

    suspend fun refreshPeerOverview(peerHostId: String) {
        if (!isUsable) return
        coroutineScope {
            launch { refreshPeerSessions(peerHostId) }
            launch { refreshPeerFiles(peerHostId) }
            launch { refreshPeerBots(peerHostId) }
            launch { refreshPeerSchedules(peerHostId) }
        }
    }

    suspend fun loadSession(sessionId: String) = load(null, sessionId)

    suspend fun loadPeerSession(peerHostId: String, sessionId: String) = load(peerHostId, sessionId)

    private suspend fun load(peer: String?, sid: String) {
        if (peer != null && !hasPeer(peer)) return
        val ticket = store.readBarrier(peer)
        val key = peer?.let { "$it:$sid" } ?: sid
        val loading = if (peer == null) loadingSessionIds else peerLoadingSessions
        val errors = if (peer == null) sessionErrors else peerSessionErrors
        loading.add(key)
        emit()
        try {
            val response =
                read<SessionResponse>(
                    peer,
                    "acp.getSession",
                    mapOf("sessionId" to sid.json),
                    if (peer == null) 45.0 else 30.0,
                )
            if (store.reducers[peer]?.current(ticket, sid) != true) return
            if (response.session == null) errors[key] = "找不到该对话，可能已在电脑端删除"
            applySessionResponse(response, peer, sid, ticket)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (store.reducers[peer]?.current(ticket, sid) == true)
                errors[key] = e.message ?: "读取失败"
        } finally {
            loading.remove(key)
            emit()
        }
    }

    suspend fun subscribePeer(peerHostId: String, sessionId: String?) {
        setSubscription(peerHostId, sessionId)?.join()
    }

    suspend fun subscribe(sessionId: String?) {
        setSubscription(null, sessionId)?.join()
    }

    suspend fun unsubscribe(ifCurrent: String) {
        if (subscribedSessionId == ifCurrent) subscribe(null)
    }

    fun agent(id: String) = agents?.agents?.find { it.id == id }

    fun modelName(agentId: String, modelId: String) =
        agent(agentId)?.models?.find { it.id == modelId }?.name ?: modelId

    fun peerModelName(peerHostId: String, agentId: String, modelId: String) =
        peerAgents[peerHostId]
            ?.agents
            ?.find { it.id == agentId }
            ?.models
            ?.find { it.id == modelId }
            ?.name ?: modelId.ifEmpty { "默认" }

    fun handleEvent(event: JSONValue, peer: String? = null) {
        if (peer != null && !hasPeer(peer)) return
        val target = peer ?: id
        when (val channel = event["channel"]?.string) {
            "transfers:changed" -> {
                inboxRevision++
                if (peer == null) scope.launch { refreshInbox(notifyNew = event["added"]?.bool == true) }
                emit()
            }
            "projects:changed" -> {
                invalidateFiles?.invoke(target)
                projectRevisions[target] = (projectRevisions[target] ?: 0) + 1
                emit()
                scope.launch { refreshCatalog(peer, true) }
            }
            "acp:session",
            "acp:session:digest",
            "acp:session:deleted" -> handleLegacyPush(event, peer)
            "agents:changed" ->
                scope.launch {
                    if (peer == null) refreshAgents()
                    else if (peer in peerAgents) refreshPeerAgents(peer)
                }
            "bots:updated" ->
                runCatching { event.decode<BotsSnapshot>() }
                    .getOrNull()
                    ?.let {
                        if (peer == null) {
                            botsSnapshot = it
                            botsError = null
                        } else {
                            botReads.remove(peer)
                            peerBots[peer] = it
                            emit(RuntimeChange.bots)
                        }
                    }
            "schedules:updated" ->
                runCatching { event.decode<SchedulesSnapshot>() }
                    .getOrNull()
                    ?.let { schedules(peer, it) }
            "schedule:attention",
            "schedule:runFinished" -> onScheduleNotice?.invoke(target, channel, event)
            "peer:grant:updated" -> {
                val next = PermissionMode.from(event["grant"]?.string)?.rawValue ?: "readonly"
                if (peer == null) {
                    grant = next
                    if (isConnected) scope.launch {
                        launch { refreshSchedules() }
                        launch { refreshFiles(true) }
                        meshPeers.filter { it.online && it.revoked != true }.chunked(2).forEach { batch ->
                            coroutineScope {
                                batch.forEach { p ->
                                    launch { refreshPeerSchedules(p.hostId) }
                                    launch { refreshPeerFiles(p.hostId, true) }
                                }
                            }
                        }
                    }
                } else {
                    meshPeers = meshPeers.map { if (it.hostId == peer) it.copy(grant = next) else it }
                    if (isConnected) scope.launch {
                        launch { refreshPeerSchedules(peer) }
                        launch { refreshPeerFiles(peer, true) }
                    }
                }
            }
            "peer:remote:updated" ->
                if (peer == null) {
                    remoteControl = event["remoteControl"]?.bool == true
                    emit()
                }
            "peers:status" ->
                if (peer == null) {
                    val peers =
                        runCatching { event["peers"]?.decode<List<MeshPeerInfo>>() }.getOrNull()
                            ?: return
                    val before = meshPeers.filter { it.online }.map { it.hostId to it.grant }.toSet()
                    allowPeerMesh = true
                    meshPeers = peers.filter { it.revoked != true }
                    onPeersChanged?.invoke()
                    scope.launch {
                        refreshPeers(meshPeers.filter { it.online && (it.hostId to it.grant) !in before })
                    }
                }
            "peer:event" ->
                if (peer == null)
                    handleEvent(event["event"] ?: return, event["hostId"]?.string ?: return)
            "dashboard:updated" -> if (peer != null) scope.launch { refreshPeerFiles(peer, true) }
        }
    }

    fun handleLegacyPush(event: JSONValue, peer: String?) {
        legacyPush(event, peer)?.let(::handlePush)
    }

    fun legacyPush(event: JSONValue, peer: String?): SessionPush? {
        if (event["channel"]?.string == "peer:event") return null
        val p = runCatching { SessionPush.decode(event) }.getOrNull() ?: return null
        if (
            p.projection is SessionPush.Projection.Detail &&
                event["sessionId"]?.string != p.projection.detail.id
        )
            return null
        if (event["seq"]?.double != p.seq?.toDouble()) return null
        return p.copy(peer = peer)
    }

    fun detailKey(peer: String?, sid: String) = SessionDetailCache.Key(id, peer, sid)

    fun pinDetails() = detailCache.pin(id, subscribedSessionId, subscribedPeerKey)

    fun list(peer: String?) = if (peer == null) sessions else peerSessions[peer].orEmpty()

    private fun replace(peer: String?, rows: List<SessionDigest>) {
        if (peer == null) sessions = rows
        else {
            peerSessions[peer] = rows
            emit(if (skipSummary) RuntimeChange.content else RuntimeChange.sessions)
        }
    }

    fun mergeSessions(
        response: MobileSessionsResponse,
        peer: String?,
        since: SessionEventReducer.Ticket,
    ) {
        val old = list(peer)
        val next = store.reducers[peer]?.merge(response, since, old) ?: return
        if (next == old) return
        replace(peer, next)
        val live = next.map { it.id }.toSet()
        old.filterNot { it.id in live }.forEach { clearDetail(peer, it.id) }
        val running = old.filter { it.running }.map { it.id }.toSet()
        if (next.any { !it.running && it.id in running }) finishedTurn(peer)
        onSessionsSynced?.invoke()
    }

    fun applySessionResponse(
        response: SessionResponse,
        peer: String?,
        id: String,
        since: SessionEventReducer.Ticket,
    ) {
        val detail = response.session ?: return
        if (detail.id != id || store.reducers[peer]?.current(since, id) != true) return
        val old = list(peer).find { it.id == id }
        if (detail.updatedAt < old?.updatedAt.orEmpty() ||
            detail.updatedAt < detailCache[detailKey(peer, id)]?.updatedAt.orEmpty()) return
        if (store.reducers[peer]?.acceptRPC(since, id) != true) return
        store.cancel(SessionStore.Key(peer, id))
        publish(detail, response.running ?: old?.running ?: false, peer, null)
    }

    fun applyResumeResponse(
        response: MobileResumeResponse,
        peer: String?,
        sessionId: String?,
        since: SessionEventReducer.Ticket,
    ) = applyPage(response, peer, sessionId, since)

    fun handlePush(push: SessionPush) {
        val peer = push.peer
        if (peer != null && !hasPeer(peer)) return
        val reducer = store.reducer(peer)
        when (val p = push.projection) {
            is SessionPush.Projection.Deleted -> deleteLocal(peer, p.id, push.epoch, push.seq)
            is SessionPush.Projection.Digest -> {
                val row = p.digest
                if (
                    !reducer.accept(
                        SessionEventReducer.Projection.digest,
                        row.id,
                        push.epoch,
                        push.seq,
                    )
                )
                    return
                if (!row.running || row.needsYou || row.tone == SessionTone.failed)
                    store.flush(SessionStore.Key(peer, row.id))
                upsert(row, peer)
            }
            is SessionPush.Projection.Detail -> {
                val detail = p.detail
                if (
                    !reducer.accept(
                        SessionEventReducer.Projection.detail,
                        detail.id,
                        push.epoch,
                        push.seq,
                    )
                )
                    return
                val key = SessionStore.Key(peer, detail.id)
                if (
                    p.running &&
                        list(peer).find { it.id == detail.id }?.running == true &&
                        SessionStore.isTextGrowth(detail, detailCache[detailKey(peer, detail.id)])
                ) {
                    store.buffer(detail, push.seq, key) { latest ->
                        if (store.reducers[peer]?.sameGeneration(latest.ticket) == true)
                            publish(latest.detail, true, peer, latest.seq, latest.ticket)
                    }
                } else {
                    store.cancel(key)
                    publish(detail, p.running, peer, push.seq)
                }
            }
        }
    }

    internal fun publish(
        detail: SessionDetail,
        running: Boolean,
        peer: String?,
        seq: Int?,
        bufferedAt: SessionEventReducer.Ticket? = null,
    ) {
        detailCache.put(detail, detailKey(peer, detail.id))
        if (peer == null) sessionErrors.remove(detail.id)
        else peerSessionErrors.remove("$peer:${detail.id}")
        if (store.reducers[peer]?.hasDigest(detail.id, seq, bufferedAt) != true)
            upsert(makeDigest(detail, running), peer)
        emit()
    }

    fun deleteLocal(peer: String?, id: String, epoch: String? = null, seq: Int? = null) {
        if (!store.reducer(peer).accept(SessionEventReducer.Projection.deleted, id, epoch, seq))
            return
        replace(peer, list(peer).filterNot { it.id == id })
        clearDetail(peer, id)
        onSessionsSynced?.invoke()
    }

    private fun clearDetail(peer: String?, sid: String) {
        store.cancel(SessionStore.Key(peer, sid))
        detailCache.remove(detailKey(peer, sid))
        if (peer == null) sessionErrors.remove(sid) else peerSessionErrors.remove("$peer:$sid")
    }

    private fun finishedTurn(peer: String?) {
        onTurnFinished?.invoke(peer) ?: scope.launch { refreshCatalog(peer, true) }
    }

    fun upsert(digest: SessionDigest, peer: String?) {
        val rows = list(peer).toMutableList()
        val i = rows.indexOfFirst { it.id == digest.id }
        val old = rows.getOrNull(i)
        if (old == digest) return
        if (
            i >= 0 &&
                (i == 0 || rows[i - 1].updatedAt >= digest.updatedAt) &&
                (i == rows.lastIndex || rows[i + 1].updatedAt <= digest.updatedAt)
        )
            rows[i] = digest
        else {
            if (i >= 0) rows.removeAt(i)
            rows.add(
                rows.indexOfFirst { it.updatedAt <= digest.updatedAt }.takeIf { it >= 0 }
                    ?: rows.size,
                digest,
            )
        }
        skipSummary = old?.running == digest.running && !old.needsYou && !digest.needsYou
        try {
            replace(peer, rows)
        } finally {
            skipSummary = false
        }
        if (peer == null) onNotificationEvent?.invoke(old, digest)
        else if (hasPeer(peer)) onPeerNotificationEvent?.invoke(peer, old, digest)
        if (old?.running == true && !digest.running) finishedTurn(peer)
    }

    fun makeDigest(detail: SessionDetail, running: Boolean): SessionDigest =
        with(detail) {
            val pending =
                pendingPermissions.map { p ->
                    val cmd = p.command.orEmpty()
                    val destructive =
                        listOf(
                                "publish",
                                "post",
                                "delete",
                                "remove",
                                "send",
                                "comment",
                                "reply",
                                "follow",
                                "dm",
                                "upload",
                                "pay",
                                "transfer",
                            )
                            .any { cmd.contains(it, true) }
                    PendingPermission(p.id, cmd, p.at, destructive, p.onceOnly)
                }
            val questions = pendingQuestions.size
            val tool = entries.lastOrNull { it.kind == EntryKind.tool }
            val text =
                entries.lastOrNull { it.kind == EntryKind.assistant || it.kind == EntryKind.error }
            val activeCollab = if (running) detail.activeCollab else null
            val (tone, line) =
                when {
                    pending.isNotEmpty() -> SessionTone.waiting to pending.first().command
                    questions > 0 -> SessionTone.waiting to "等你回答"
                    running ->
                        SessionTone.running to
                            (retry?.label
                                ?: activeCollab?.liveLine
                                ?: tool
                                    ?.takeIf { it.status == "running" }
                                    ?.let { it.title ?: it.command }
                                ?: "正在执行…")
                    text?.kind == EntryKind.error || tool?.status == "error" ->
                        SessionTone.failed to (text?.text ?: tool?.title ?: "执行失败")
                    else -> SessionTone.idle to text?.text.orEmpty().take(80).replace('\n', ' ')
                }
            SessionDigest(
                detail.id,
                title,
                agentId,
                modelId,
                effort,
                permissionMode,
                projectId,
                projectName,
                createdAt,
                updatedAt,
                entries.size.toDouble(),
                running,
                tone,
                line,
                entries.count { it.kind == EntryKind.tool }.toDouble(),
                pending,
                questions,
                origin,
                scheduleId,
                scheduleName,
                if (running) plan else null,
                parentSessionId,
                delegateRole,
                remoteOrigin,
                activeCollab,
                worktreePath = detail.worktreePath,
                worktreeBranch = detail.worktreeBranch,
                worktreeRemoved = detail.worktreeRemoved,
                archived = detail.archived,
                failed = entries.lastOrNull()?.kind == EntryKind.error,
            )
        }

    fun syncDigest(detail: SessionDetail, running: Boolean) =
        upsert(makeDigest(detail, running), null)

    fun syncPeerDigest(peerHostId: String, detail: SessionDetail, running: Boolean) =
        upsert(makeDigest(detail, running), peerHostId)
}

internal suspend fun <T> attempt(work: suspend () -> T): T? =
    try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
