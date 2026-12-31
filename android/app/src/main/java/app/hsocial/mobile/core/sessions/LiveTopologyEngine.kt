package app.hsocial.mobile.core.sessions

import app.hsocial.mobile.core.*
import java.time.Instant

enum class LiveMonitorScope { LIVE, RECENT }
enum class LiveTopologyStatus { WAITING, RUNNING, ERROR, DONE }
enum class LiveTopologyEdgeKind { LOCAL_DELEGATE, CROSS_DEVICE }

interface LiveTopologyHost {
    val target: ControlTarget
    val hostId get() = target.hostId
    val viaHostId get() = target.viaHostId
    val hostName get() = target.name.ifEmpty { hostId }
    val platform get() = target.platform
    val headless get() = target.headless
    val online get() = target.online
    val grant get() = target.grant ?: "readonly"
    val transportLabel get() = target.transportLabel + (target.latencyMs?.takeIf { it > 0 }?.let { " ${it}ms" } ?: "")
}

data class LiveTopologyNode(
    override val target: ControlTarget, val session: SessionDigest,
    val agentLabel: String = agentShortName(session.agentId), val contextParent: Boolean = false,
    val parentKey: String? = null,
) : LiveTopologyHost {
    val sessionId = session.id
    val key = "$hostId:$sessionId"
    val agentId = session.agentId
    val modelId = session.modelId
    val modelLabel = modelShortName(modelId, session.effort).orEmpty()
    val title = session.title.ifEmpty { agentLabel }
    val projectName = session.projectName
    val running = session.running
    val waitingCount = maxOf(session.pendingCount, session.openQuestions, session.pending.size)
    val status = when {
        waitingCount > 0 -> LiveTopologyStatus.WAITING
        running -> LiveTopologyStatus.RUNNING
        session.failed || session.tone == SessionTone.failed -> LiveTopologyStatus.ERROR
        else -> LiveTopologyStatus.DONE
    }
    val isScheduled = session.origin == "schedule" || !session.scheduleId.isNullOrEmpty()
    val isSubAgent = !session.parentSessionId.isNullOrEmpty() || !session.remoteOrigin?.sessionId.isNullOrEmpty() ||
        session.origin == "delegate"
    val roleLabel = session.delegateRole?.takeIf(String::isNotEmpty) ?: when {
        isScheduled -> "定时任务"
        session.remoteOrigin != null -> "跨设备协作"
        isSubAgent -> "子智能体"
        else -> "主会话"
    }
    val updatedAt = session.updatedAt
    val createdAt = session.createdAt
    internal val timestamp = runCatching { Instant.parse(updatedAt).toEpochMilli() }.getOrDefault(Long.MIN_VALUE)
}

data class LiveTopologyEdge(
    val fromKey: String, val toKey: String, val kind: LiveTopologyEdgeKind,
    val status: LiveTopologyStatus, val label: String? = null,
) { val id = "$fromKey->$toKey" }

data class LiveTopologyDeviceGroup(
    override val target: ControlTarget, val nodes: List<LiveTopologyNode>, val cpuPercent: Double? = null,
) : LiveTopologyHost {
    val latencyMs = target.latencyMs
    val runningCount = nodes.count { it.status == LiveTopologyStatus.RUNNING }
    val waitingCount = nodes.count { it.status == LiveTopologyStatus.WAITING }
    val errorCount = nodes.count { it.status == LiveTopologyStatus.ERROR }
    val doneCount = nodes.count { it.status == LiveTopologyStatus.DONE }
    val hasLocalHierarchy = nodes.any { it.parentKey?.startsWith("$hostId:") == true }
}

data class LiveTopologySnapshot(
    val devices: List<LiveTopologyDeviceGroup>, val edges: List<LiveTopologyEdge>,
    val availableDevices: List<Device>, val availableAgents: List<Agent>,
    val fallbackToRecent: Boolean, val liveTotalBeforeFilters: Int,
) {
    data class Device(override val target: ControlTarget, val count: Int) : LiveTopologyHost
    data class Agent(val agentId: String, val agentLabel: String, val count: Int)
    val nodes = devices.flatMap { it.nodes }
    val runningCount = devices.sumOf { it.runningCount }
    val waitingCount = devices.sumOf { it.waitingCount }
    val activeDeviceCount = devices.count { it.runningCount + it.waitingCount > 0 }
}

object LiveTopologyEngine {
    private val recent = compareByDescending<LiveTopologyNode> { it.timestamp }.thenBy { it.key }
    private val priority = compareBy<LiveTopologyNode> { it.status }.then(recent)
    private val deviceOrder = compareByDescending<LiveTopologyDeviceGroup> { it.hostId == "local" }
        .thenByDescending { it.waitingCount }.thenByDescending { it.runningCount }.thenBy { it.hostName }.thenBy { it.hostId }

    fun build(
        targets: List<ControlTarget>, sessionsByHost: Map<String, List<SessionDigest>>,
        scope: LiveMonitorScope = LiveMonitorScope.LIVE, deviceFilter: String = "all", agentFilter: String = "all",
        recentLimit: Int = 8, hostAliases: Map<String, String> = emptyMap(),
        botSessionIds: Map<String, Set<String>> = emptyMap(), agentNames: Map<String, Map<String, String>> = emptyMap(),
        cpuPercentByHost: Map<String, Double?> = emptyMap(),
    ): LiveTopologySnapshot {
        val hosts = ControlTarget.preferredRoutes(targets.filter { it.online }).associateBy { it.hostId }
        fun resolve(raw: String): String? = raw.trim().let { if (it in hosts) it else hostAliases[it] }
        val pool = linkedMapOf<String, LiveTopologyNode>()
        for ((id, host) in hosts) for (session in sessionsByHost[id].orEmpty()) {
            val title = session.title.trimStart()
            if (session.archived || session.origin == "bot" || session.id in botSessionIds[id].orEmpty() ||
                title.startsWith("[个人 Agent 身份]") || title.startsWith("[数字员工身份]")) continue
            val label = agentNames[id]?.get(session.agentId)?.takeIf(String::isNotBlank) ?: agentShortName(session.agentId)
            val node = LiveTopologyNode(host, session, label)
            val old = pool[node.key]
            if (old == null || node.timestamp >= old.timestamp) pool[node.key] = node
        }
        fun parents(node: LiveTopologyNode) = buildList {
            val s = node.session
            s.parentSessionId?.takeIf { it.isNotEmpty() && it != s.id }?.let { add("${node.hostId}:$it") }
            s.remoteOrigin?.let { origin ->
                val host = resolve(origin.hostId)
                if (host != null && host != node.hostId && !origin.sessionId.isNullOrEmpty()) add("$host:${origin.sessionId}")
            }
        }

        val selected = pool.filterValues { it.running || it.waitingCount > 0 }.toMutableMap()
        val total = selected.size
        val fallback = scope == LiveMonitorScope.LIVE && total == 0
        val liveOnly = scope == LiveMonitorScope.LIVE && !fallback
        if (!liveOnly) pool.values.filterNot { it.key in selected }.sortedWith(recent).take(recentLimit.coerceAtLeast(0))
            .forEach { selected[it.key] = it }

        // Expand all roots breadth-first, so a shared ancestor always gets its shortest distance.
        var frontier = selected.values.toList()
        repeat(if (liveOnly) 4 else 1) {
            val next = mutableListOf<LiveTopologyNode>()
            for (child in frontier) for (key in parents(child)) {
                if (key in selected) continue
                val parent = pool[key]?.copy(contextParent = true) ?: continue
                selected[key] = parent
                next.add(parent)
            }
            frontier = next
        }
        val devices = selected.values.groupBy { it.hostId }.values.map { LiveTopologySnapshot.Device(it.first().target, it.size) }
        val agents = selected.values.groupBy { it.agentId }.map { (id, rows) ->
            LiveTopologySnapshot.Agent(id, rows.first().agentLabel, rows.size)
        }
        val visible = selected.filterValues {
            (deviceFilter == "all" || deviceFilter == it.hostId) && (agentFilter == "all" || agentFilter == it.agentId)
        }
        val edges = linkedMapOf<String, LiveTopologyEdge>()
        fun link(from: LiveTopologyNode, to: LiveTopologyNode, label: String?) {
            if (from.key == to.key) return
            val kind = if (from.hostId == to.hostId) LiveTopologyEdgeKind.LOCAL_DELEGATE else LiveTopologyEdgeKind.CROSS_DEVICE
            val edge = LiveTopologyEdge(from.key, to.key, kind, to.status, label?.takeIf(String::isNotEmpty))
            edges.putIfAbsent(edge.id, edge)
        }
        val linked = visible.values.map { node ->
            val ancestors = parents(node).mapNotNull(visible::get)
            ancestors.forEach { link(it, node, node.session.delegateRole) }
            if (ancestors.isEmpty()) node else node.copy(parentKey = ancestors.first().key)
        }
        // An active follow-up may point back at its owner. Ownership always wins.
        for (node in linked) {
            val c = node.session.activeCollab ?: continue
            if (c.targetSessionId.isNullOrEmpty()) continue
            val host = when {
                !c.targetHostId.isNullOrEmpty() -> resolve(c.targetHostId) ?: continue
                c.scope == "device" -> continue
                else -> node.hostId
            }
            val target = visible["$host:${c.targetSessionId}"] ?: continue
            if ("${target.key}->${node.key}" !in edges) link(node, target, c.role)
        }
        val groups = linked.groupBy { it.hostId }.map { (id, rows) ->
            LiveTopologyDeviceGroup(hosts.getValue(id), rows.sortedWith(priority), cpuPercentByHost[id])
        }.sortedWith(deviceOrder)
        return LiveTopologySnapshot(groups, edges.values.toList(), devices, agents, fallback, total)
    }
}
