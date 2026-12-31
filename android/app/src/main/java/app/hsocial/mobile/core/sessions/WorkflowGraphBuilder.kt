package app.hsocial.mobile.core.sessions

import app.hsocial.mobile.core.*
import java.time.Instant

enum class WorkflowNodeStatus { idle, running, waiting, done, error, offline }
enum class WorkflowVisualStatus { waiting, running, error, queued, done, offline }

data class WorkflowNode(
    val key: String,
    val kind: String,
    val scope: String,
    val hostId: String,
    val hostName: String,
    val platform: String?,
    val headless: Boolean?,
    val transportLabel: String?,
    val sessionId: String?,
    val agentId: String,
    val modelId: String?,
    val effort: String?,
    val title: String,
    val role: String?,
    val status: WorkflowNodeStatus,
    val startedAt: String?,
    val durationMs: Double?,
    val turnCount: Int?,
    val online: Boolean,
    val owned: Boolean,
    val readOnlyReason: String?,
    val native: Boolean = false,
    val toolEntryId: String? = null,
) {
    val agentLabel = agentShortName(agentId)
    val modelLabel = modelShortName(modelId, effort)
    val canFollowUp get() = kind == "worker" && !native && online && sessionId != null && readOnlyReason == null
    val canStop get() = canFollowUp
    val canArchive get() = canFollowUp && owned
    val visualStatus get() = resolveWorkflowVisualStatus(this)
}

data class WorkflowJoinNode(val label: String, val summary: String, val status: WorkflowNodeStatus)

data class WorkflowGraphSnapshot(val root: WorkflowNode, val workers: List<WorkflowNode>) {
    val runningCount = workers.count { it.status == WorkflowNodeStatus.running }
    val waitingCount = workers.count { it.status == WorkflowNodeStatus.waiting }
    val errorCount = workers.count { it.status == WorkflowNodeStatus.error }
    val offlineCount = workers.count { !it.online || it.status == WorkflowNodeStatus.offline }
    val doneCount = workers.count { it.online && it.status == WorkflowNodeStatus.done }
    val hasMultiDevice = workers.any { it.scope == "device" }
    val hasMultiAgent = workers.isNotEmpty()
    val join = if (workers.isEmpty()) null else WorkflowJoinNode(
        "汇总收敛 & 交付输出",
        when {
            runningCount > 0 -> "等待 $runningCount 个运行中节点收敛"
            waitingCount > 0 -> "$waitingCount 个节点等待你确认"
            offlineCount > 0 && doneCount == 0 && errorCount == 0 -> "$offlineCount 个节点当前离线，状态待同步"
            offlineCount > 0 -> "已完成 $doneCount 路 · $offlineCount 路离线待同步"
            else -> "已聚合 ${workers.size} 路节点结论到主会话"
        },
        when {
            runningCount > 0 || root.status == WorkflowNodeStatus.running -> WorkflowNodeStatus.running
            waitingCount > 0 -> WorkflowNodeStatus.waiting
            errorCount > 0 && doneCount == 0 -> WorkflowNodeStatus.error
            offlineCount > 0 -> WorkflowNodeStatus.offline
            else -> WorkflowNodeStatus.done
        },
    )
}

data class WorkflowPartitionResult(
    val counts: Map<String, Int>,
    val localCount: Int,
    val deviceCount: Int,
    val filtered: List<WorkflowNode>,
    val visible: List<WorkflowNode>,
    val foldedDone: List<WorkflowNode>,
)

fun resolveWorkflowVisualStatus(node: WorkflowNode): WorkflowVisualStatus = when {
    !node.online || node.status == WorkflowNodeStatus.offline -> WorkflowVisualStatus.offline
    node.status == WorkflowNodeStatus.idle -> WorkflowVisualStatus.queued
    node.status == WorkflowNodeStatus.running && node.sessionId == null && !node.native -> WorkflowVisualStatus.queued
    else -> WorkflowVisualStatus.valueOf(node.status.name)
}

fun pickDefaultWorkflowNodeKey(workers: List<WorkflowNode>, currentKey: String? = null): String? =
    workers.find { it.key == currentKey }?.key
        ?: workers.find { it.status == WorkflowNodeStatus.waiting }?.key
        ?: workers.find { it.status == WorkflowNodeStatus.running }?.key
        ?: workers.lastOrNull { it.sessionId != null }?.key
        ?: workers.lastOrNull()?.key

fun partitionWorkflowWorkers(
    workers: List<WorkflowNode>, statusFilter: String = "all", scopeFilter: String = "all",
    query: String = "", collapseDone: Boolean = false, selectedKey: String? = null,
): WorkflowPartitionResult {
    val counts = WorkflowVisualStatus.entries.associate { status ->
        status.name to workers.count { it.visualStatus == status }
    } + ("all" to workers.size)
    val deviceCount = workers.count { it.scope == "device" }
    val q = query.trim()
    val filtered = workers.filter { w ->
        (statusFilter == "all" || w.visualStatus.name == statusFilter) &&
            (scopeFilter == "all" || w.scope == scopeFilter) &&
            (q.isEmpty() || listOfNotNull(w.hostName, w.agentLabel, w.title, w.role, w.modelId, w.modelLabel)
                .any { it.contains(q, ignoreCase = true) })
    }
    val ordered = if (workers.size <= 4) filtered else filtered.sortedBy { it.visualStatus.ordinal }
    val fold = collapseDone && workers.size > 4 && statusFilter != "done" && q.isEmpty()
    val (quiet, active) = ordered.partition { fold && it.visualStatus == WorkflowVisualStatus.done && it.key != selectedKey }
    val keep = (2 - active.size).coerceAtLeast(0)
    return WorkflowPartitionResult(counts, workers.size - deviceCount, deviceCount, ordered,
        active + quiet.take(keep), quiet.drop(keep))
}

data class WorkflowHostGroup(
    val id: String,
    val hostId: String,
    val hostName: String,
    val platform: String?,
    val headless: Boolean?,
    val transportLabel: String?,
    val scope: String,
    val workers: List<WorkflowNode>,
    val runningCount: Int,
    val waitingCount: Int,
    val errorCount: Int,
    val queuedCount: Int,
    val doneCount: Int,
    val offlineCount: Int,
    val aggregateStatus: WorkflowVisualStatus,
    val converged: Boolean,
)

data class WorkflowHostGroupPartition(
    val group: WorkflowHostGroup,
    val visible: List<WorkflowNode>,
    val foldedDone: List<WorkflowNode>,
)

/**
 * 按执行主机与作用域 (`local:$hostId` / `device:$hostId`) 将节点分组，
 * 优先提升需要关注的设备组（waiting > running > error > queued > done > offline），同紧急度保持原序。
 */
fun groupWorkflowWorkersByHost(workers: List<WorkflowNode>): List<WorkflowHostGroup> {
    if (workers.isEmpty()) return emptyList()
    val buckets = linkedMapOf<String, MutableList<WorkflowNode>>()
    for (w in workers) {
        val id = "${w.scope}:${w.hostId}"
        buckets.getOrPut(id) { mutableListOf() }.add(w)
    }
    val indexed = buckets.entries.mapIndexed { firstIndex, (id, list) ->
        val first = list.first()
        var runningCount = 0
        var waitingCount = 0
        var errorCount = 0
        var queuedCount = 0
        var doneCount = 0
        var offlineCount = 0
        var aggregateStatus = WorkflowVisualStatus.offline
        var bestRank = Int.MAX_VALUE

        for (w in list) {
            val vs = w.visualStatus
            when (vs) {
                WorkflowVisualStatus.waiting -> waitingCount++
                WorkflowVisualStatus.running -> runningCount++
                WorkflowVisualStatus.error -> errorCount++
                WorkflowVisualStatus.queued -> queuedCount++
                WorkflowVisualStatus.done -> doneCount++
                WorkflowVisualStatus.offline -> offlineCount++
            }
            if (vs.ordinal < bestRank) {
                bestRank = vs.ordinal
                aggregateStatus = vs
            }
        }

        val orderedWorkers = if (list.size <= 4) list.toList() else list.sortedBy { it.visualStatus.ordinal }
        firstIndex to WorkflowHostGroup(
            id = id,
            hostId = first.hostId,
            hostName = first.hostName,
            platform = first.platform,
            headless = first.headless,
            transportLabel = first.transportLabel,
            scope = first.scope,
            workers = orderedWorkers,
            runningCount = runningCount,
            waitingCount = waitingCount,
            errorCount = errorCount,
            queuedCount = queuedCount,
            doneCount = doneCount,
            offlineCount = offlineCount,
            aggregateStatus = aggregateStatus,
            converged = list.isNotEmpty() &&
                runningCount == 0 &&
                waitingCount == 0 &&
                errorCount == 0 &&
                queuedCount == 0 &&
                offlineCount == 0,
        )
    }

    return indexed
        .sortedWith(compareBy<Pair<Int, WorkflowHostGroup>> { it.second.aggregateStatus.ordinal }.thenBy { it.first })
        .map { it.second }
}

/** 单设备且节点数 <= 4 时退化为极简 1:1 直连拓扑（无需设备外框）。 */
fun shouldUseDirectTopology(groups: List<WorkflowHostGroup>, workers: List<WorkflowNode>): Boolean =
    groups.size == 1 && workers.size <= 4

/**
 * 按设备组独立折叠已完成节点：
 * - 永不因为折叠已完成而隐藏仅有已完成节点的设备组
 * - 保留活跃节点与当前选中节点；仅节点数 > 4 且未被单独展开的设备组折叠多余已完成项
 */
fun partitionHostGroupWorkers(
    workers: List<WorkflowNode>,
    collapseDone: Boolean = false,
    selectedKey: String? = null,
    expandedHostIds: Set<String> = emptySet(),
): List<WorkflowHostGroupPartition> {
    val groups = groupWorkflowWorkersByHost(workers)
    return groups.map { group ->
        if (!collapseDone || group.workers.size <= 4 || group.id in expandedHostIds) {
            WorkflowHostGroupPartition(group, group.workers, emptyList())
        } else {
            val visible = mutableListOf<WorkflowNode>()
            val folded = mutableListOf<WorkflowNode>()
            for (w in group.workers) {
                if (w.visualStatus == WorkflowVisualStatus.done && w.key != selectedKey) {
                    folded.add(w)
                } else {
                    visible.add(w)
                }
            }
            val minKeep = if (visible.isEmpty()) 3 else 2
            while (visible.size < minKeep && folded.isNotEmpty()) {
                visible.add(folded.removeAt(0))
            }
            if (folded.size == 1) {
                visible.add(folded.removeAt(0))
            }
            WorkflowHostGroupPartition(group, visible, folded)
        }
    }
}

/** Android uses real host IDs even for the executing host. A relay is a route, never a node identity. */
data class WorkflowHostContext(
    val executionHostId: String,
    val sessionsByHost: Map<String, List<SessionDigest>>,
    val targets: List<ControlTarget>,
    val hostAliases: Map<String, String> = emptyMap(),
) {
    internal val hosts = targets.associateBy { it.hostId }
    internal val index = sessionsByHost.mapValues { (_, list) -> list.associateBy { it.id } }
    internal fun host(raw: String?, local: String = executionHostId): String? {
        val id = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            id == "local" -> local
            id == executionHostId || id in hosts || id in sessionsByHost -> id
            else -> hostAliases[id] ?: id
        }
    }
}

fun collectAncestorSessionKeys(session: SessionDetail, ctx: WorkflowHostContext): Set<String> {
    val seen = mutableSetOf<String>()
    val queue = ArrayDeque<Pair<String, String>>()
    fun enqueue(host: String?, id: String?) {
        if (host != null && !id.isNullOrEmpty() && seen.add("$host:$id")) queue.addLast(host to id)
    }
    fun links(host: String, parent: String?, origin: RemoteOriginRef?) {
        enqueue(host, parent)
        enqueue(ctx.host(origin?.hostId, host), origin?.sessionId)
    }
    links(ctx.executionHostId, session.parentSessionId, session.remoteOrigin)
    var visited = 0
    while (queue.isNotEmpty() && visited++ < 32) {
        val (host, id) = queue.removeFirst()
        val summary = ctx.index[host]?.get(id) ?: continue
        links(host, summary.parentSessionId, summary.remoteOrigin)
    }
    return seen
}

private fun CollabMeta.dispatch() = action == "start_session" || action == "send_message"

fun isAcceptedDispatchEvent(ev: CollabMeta): Boolean = when {
    !ev.dispatch() -> false
    ev.dispatchAccepted == true -> true
    ev.action == "send_message" -> ev.status == "done" || (ev.isError && !ev.targetStatus.isNullOrEmpty())
    else -> !ev.isError || !ev.targetStatus.isNullOrEmpty()
}

fun isOwnedChildSession(
    parentSession: SessionDetail, targetHostId: String, targetSessionId: String?,
    summary: SessionDigest?, ctx: WorkflowHostContext,
): Boolean {
    if (targetSessionId.isNullOrEmpty() || summary == null || summary.id != targetSessionId) return false
    if (targetHostId == ctx.executionHostId) return summary.parentSessionId == parentSession.id
    val origin = summary.remoteOrigin ?: return false
    return ctx.host(origin.hostId, targetHostId) == ctx.executionHostId && origin.sessionId == parentSession.id
}

internal fun agentShortName(id: String) = when (val key = id.trim().lowercase()) {
    "claude-code", "claude" -> "Claude"
    "opencode" -> "OpenCode"
    "codex", "gemini", "antigravity", "kimi", "qwen" -> key.replaceFirstChar(Char::uppercase)
    else -> id.take(18).ifEmpty { "Agent" }
}

internal fun modelShortName(model: String?, effort: String?): String? {
    val raw = model?.trim()?.takeUnless { it.lowercase() in setOf("", "default", "inherit") } ?: return null
    val name = raw.substringAfterLast('/')
    val suffix = Regex("""(?i)\s*\((low|medium|high|xhigh|max|default)\)$""").find(name)
    val base = name.removeSuffix(suffix?.value.orEmpty())
    val claude = Regex("""(?:claude-(opus|sonnet|haiku)-(\d+)(?:-(\d+))?|(opus|sonnet|haiku))""")
        .matchEntire(base.lowercase())?.groupValues
    val label = when (val key = base.lowercase()) {
        "gemini-4-neon", "gemini-4-hydrogen", "gemini-4-carbon", "gemini-helium", "gemini-4-helium" ->
            "Gemini " + key.substringAfterLast('-').replaceFirstChar(Char::uppercase)
        "gemini-pro-orchestrator-neon" -> "Orchestrator Neon"
        "gemini-pro-orchestrator" -> "Orchestrator Carbon"
        else -> when {
            claude != null -> "Claude " + (claude[1] + claude[4]).replaceFirstChar(Char::uppercase) +
                listOf(claude[2], claude[3]).filter(String::isNotEmpty).joinToString(".").let { if (it.isEmpty()) "" else " $it" }
            base.length > 26 -> base.take(25) + "…"
            else -> base
        }
    }
    val tag = when ((effort?.takeIf { it.isNotBlank() } ?: suffix?.groupValues?.get(1))?.lowercase()) {
        "low" -> "Low"
        "medium" -> "Med"
        "high" -> "High"
        "xhigh" -> "XHigh"
        "max" -> "Max"
        else -> return label
    }
    return "$label · $tag"
}

private fun String?.stamp(): Long? = this?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

// Only the most recent dispatch cycle contributes elapsed time. Merge overlapping polls once.
private fun mergeCycle(events: List<CollabMeta>): CollabMeta {
    val reversed = events.asReversed()
    val primary = reversed.find { it.isRunning } ?: reversed.maxBy { (it.finishedAt ?: it.startedAt).stamp() ?: Long.MIN_VALUE }
    val dispatch = events.indexOfLast { it.dispatch() }
    val cycle = events.drop(dispatch.coerceAtLeast(0))
    var start = cycle.first().startedAt
    var earliest = start.stamp()
    var finish: Long? = null
    var lastStatus: String? = null
    var broke = false
    var duration: Double? = null
    val intervals = mutableListOf<Pair<Long, Long>>()
    fun continues(time: Long?): Boolean {
        val gap = (time ?: return true) - (finish ?: return true)
        return gap <= 0L || lastStatus == "running" && gap <= 1_800_000 || lastStatus != "idle" && gap <= 60_000
    }
    for (e in cycle) {
        val a = e.startedAt.stamp()
        val b = e.finishedAt.stamp()
        if (dispatch >= 0 && !e.dispatch() && !continues(a)) {
            broke = true
            break
        }
        if (a != null && (earliest == null || a < earliest)) {
            earliest = a
            start = e.startedAt
        }
        if (b != null) finish = maxOf(finish ?: b, b)
        if (a != null && b != null && b >= a) intervals += a to b
        else e.durationMs?.let { duration = (duration ?: 0.0) + it }
        e.targetStatus?.let { lastStatus = it }
    }
    if (primary.isRunning && !primary.dispatch() && (dispatch < 0 || broke || !continues(primary.startedAt.stamp())))
        start = primary.startedAt
    var end = Long.MIN_VALUE
    for ((a, b) in intervals.sortedBy { it.first }) {
        duration = (duration ?: 0.0) + (b - maxOf(a, end)).coerceAtLeast(0)
        end = maxOf(end, b)
    }
    val elapsed = finish?.let { it - (earliest ?: return@let null) }
    val model = primary.targetModelId ?: reversed.firstNotNullOfOrNull { it.targetModelId }
    return primary.copy(
        startedAt = start,
        durationMs = when {
            primary.isRunning -> primary.durationMs
            dispatch < 0 -> primary.durationMs ?: duration
            elapsed != null && elapsed >= 0 -> maxOf(elapsed.toDouble(), duration ?: 0.0)
            else -> duration ?: primary.durationMs
        },
        targetModelId = model,
        targetEffort = if (model == null) null else (primary.targetEffort.takeIf { primary.targetModelId == model }
            ?: reversed.firstNotNullOfOrNull { it.targetEffort.takeIf { _ -> it.targetModelId == model } }),
        targetTitle = primary.targetTitle ?: reversed.firstNotNullOfOrNull { it.targetTitle },
        targetAgentId = primary.targetAgentId ?: reversed.firstNotNullOfOrNull { it.targetAgentId },
        role = primary.role ?: reversed.firstNotNullOfOrNull { it.role },
    )
}

fun buildSessionWorkflowGraph(
    session: SessionDetail, childSessions: List<SessionDigest>, hostCtx: WorkflowHostContext,
    parentRunning: Boolean,
): WorkflowGraphSnapshot {
    val home = hostCtx.executionHostId
    val rootHost = hostCtx.hosts[home]
    val root = WorkflowNode(
        key = "$home:${session.id}", kind = "orchestrator", scope = "local", hostId = home,
        hostName = rootHost?.name ?: home, platform = rootHost?.platform, headless = rootHost?.headless,
        transportLabel = rootHost?.transportLabel, sessionId = session.id, agentId = session.agentId,
        modelId = session.modelId, effort = session.effort, title = session.title, role = "主控编排",
        status = if (parentRunning) WorkflowNodeStatus.running else WorkflowNodeStatus.done,
        startedAt = session.createdAt, durationMs = null, turnCount = null,
        online = rootHost?.online == true, owned = false, readOnlyReason = null,
    )
    val excluded = collectAncestorSessionKeys(session, hostCtx) + root.key
    data class Target(val host: String, val id: String?, val key: String)
    val buckets = linkedMapOf<Target, MutableList<CollabMeta>>()
    for (event in session.collabs.orEmpty().filter { it.isSessionAction }) {
        val native = event.native == true
        val host = if (native || !event.isDevice) home else hostCtx.host(event.targetHost?.hostId) ?: "remote"
        val id = if (native) null else event.targetSessionId?.takeIf { it.isNotBlank() }
            ?: if (event.isDevice && event.action == "start_session") {
                hostCtx.sessionsByHost[host]?.find { row ->
                    val origin = row.remoteOrigin
                    origin != null && origin.collabId == event.id &&
                        hostCtx.host(origin.hostId, host) == hostCtx.host(event.sourceHost.hostId) &&
                        (origin.sessionId == null || origin.sessionId == session.id)
                }?.id
            } else null
        val key = when {
            native -> "native:${event.id}"
            id != null -> "$host:$id"
            else -> "pending:${event.scope}:${if (event.isDevice) host else "local"}:pending:${event.id}"
        }
        if (key !in excluded) buckets.getOrPut(Target(host, id, key)) { mutableListOf() }.add(event)
    }
    val workers = linkedMapOf<String, WorkflowNode>()
    val local = childSessions.filter { it.parentSessionId == session.id }.associateBy { it.id }

    fun add(target: Target, summary: SessionDigest?, events: List<CollabMeta>) {
        val (host, id, key) = target
        val c = if (events.isEmpty()) null else mergeCycle(events)
        val native = c?.native == true
        val owned = isOwnedChildSession(session, host, id, summary, hostCtx)
        val turns = events.count(::isAcceptedDispatchEvent)
        if (!native && !owned && turns == 0) return
        if (summary?.archived == true && !summary.running) return
        val meta = hostCtx.hosts[host]
        val online = meta?.online == true
        val authoritative = host == home && owned && summary?.archived != true && id in local
        val stamp = (c?.finishedAt ?: c?.startedAt).stamp()
        val updated = summary?.updatedAt.stamp()
        val fresh = updated == null || stamp != null && stamp >= updated
        val idle = fresh && c?.targetStatus == "idle" && !c.isRunning
        val running = (!idle && summary?.running == true) ||
            (c?.isRunning == true && (!authoritative || fresh)) || (fresh && c?.targetStatus == "running")
        val status = when {
            !online -> WorkflowNodeStatus.offline
            summary?.needsYou == true || (summary?.pendingCount ?: 0) > 0 -> WorkflowNodeStatus.waiting
            running -> WorkflowNodeStatus.running
            summary?.failed == true || summary?.tone == SessionTone.failed || (!authoritative && c?.isError == true) ->
                WorkflowNodeStatus.error
            else -> WorkflowNodeStatus.done
        }
        val reason = when {
            native -> "由代理内置子代理执行，仅可查看状态。"
            id == null -> "子会话正在建立中…"
            !online -> "该设备当前离线，重连后即可直接追问。"
            meta?.usable != true || !meta.canConfirmWrites -> "该设备授权为只读模式，暂不可直接追问。"
            else -> null
        }
        val agent = (if (authoritative) summary?.agentId else null) ?: c?.targetAgentId
            ?: summary?.agentId ?: if (native) session.agentId else "codex"
        val model = summary?.modelId?.takeIf { it.isNotEmpty() }
        val fallback = c?.targetHost.takeUnless { native }
        val role = (if (authoritative) summary?.delegateRole else null) ?: c?.role ?: summary?.delegateRole
        val title = (if (authoritative) summary?.title else null) ?: c?.targetTitle ?: summary?.title ?: role
            ?: if (native) "内置子代理" else agentShortName(agent)
        workers[key] = WorkflowNode(
            key = key, kind = "worker", scope = if (host == home) "local" else "device",
            hostId = host, hostName = meta?.name ?: fallback?.hostName ?: host,
            platform = meta?.platform ?: fallback?.platform, headless = meta?.headless ?: fallback?.headless,
            transportLabel = meta?.transportLabel ?: "远端", sessionId = id, agentId = agent,
            modelId = model ?: c?.targetModelId, effort = if (model != null) summary.effort else c?.targetEffort,
            title = title, role = role, status = status,
            startedAt = if (native || turns > 0 || c?.isRunning == true) c?.startedAt else summary?.createdAt ?: c?.startedAt,
            durationMs = c?.durationMs, turnCount = if (native) 1 else turns.takeIf { it > 0 },
            online = online, owned = owned, readOnlyReason = reason, native = native,
            toolEntryId = if (native) c?.toolEntryId else null,
        )
    }

    for ((target, events) in buckets) {
        val child = if (target.host == home) local[target.id] else null
        add(target, child ?: hostCtx.index[target.host]?.get(target.id), events)
    }
    fun discover(host: String, rows: Collection<SessionDigest>) {
        for (child in rows.sortedBy { it.createdAt }) {
            val key = "$host:${child.id}"
            if (key in excluded || key in workers || child.archived) continue
            if (isOwnedChildSession(session, host, child.id, child, hostCtx))
                add(Target(host, child.id, key), child, emptyList())
        }
    }
    for ((host, rows) in hostCtx.sessionsByHost) if (host != home) discover(host, rows)
    discover(home, local.values)
    return WorkflowGraphSnapshot(root, workers.values.toList())
}
