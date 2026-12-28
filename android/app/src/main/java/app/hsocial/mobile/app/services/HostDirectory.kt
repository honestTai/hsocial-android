package app.hsocial.mobile.app.services

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.store.ShortPairingCode

enum class RuntimeChange {
    routes,
    latency,
    sessions,
    files,
    bots,
    content,
}

class HostDirectory {
    internal var officialOrigins: Set<String> = emptySet()
    var preferred = emptyList<ControlTarget>()
        private set

    private val slices = mutableMapOf<String, List<ControlTarget>>()

    fun update(runtimes: List<HostRuntime>, changed: HostRuntime? = null): Boolean {
        if (changed == null) slices.clear()
        for (rt in changed?.let(::listOf) ?: runtimes) slices[rt.id] = routes(rt)
        val (direct, peers) =
            runtimes.flatMap { slices[it.id].orEmpty() }.partition { !it.isProxied }
        val next = ControlTarget.preferredRoutes(direct + peers)
        if (next == preferred) return false
        preferred = next
        return true
    }

    private fun transportLabel(rt: HostRuntime): String {
        if (!rt.isConnected) return rt.state.shortLabel
        val transport = rt.connection.activeTransport ?: return rt.state.shortLabel
        val origin = transport.relayOrigin
        return if (origin != null && ShortPairingCode.isOfficialRelay(origin, officialOrigins)) "官方免费"
        else transport.compactBadgeLabel
    }

    private fun routes(rt: HostRuntime) = buildList {
        fun pending(rows: List<SessionDigest>) = rows.sumOf { it.pending.size + it.openQuestions }
        add(
            ControlTarget(
                rt.id,
                name = rt.host.name,
                platform = rt.host.platform,
                headless = rt.host.headless,
                online = rt.isConnected,
                usable = rt.isUsable,
                transportLabel = transportLabel(rt),
                grant = rt.grant,
                sessionCount = rt.sessions.size,
                runningCount = rt.runningCount,
                pendingCount = pending(rt.sessions),
            )
        )
        if (rt.isUsable && rt.allowPeerMesh)
            for (p in rt.meshPeers.filter { it.revoked != true }) {
                val rows = rt.peerSessions[p.hostId].orEmpty()
                add(
                    ControlTarget(
                        p.hostId,
                        rt.id,
                        rt.host.name,
                        p.name,
                        p.safePlatform,
                        p.headless ?: p.isLinuxNode,
                        p.online,
                        p.online,
                        if (!p.online) "离线"
                        else if (p.viaReverseTunnel == true) "反向隧道"
                        else if (p.transport == "lan") "局域网" else "跨机穿透",
                        grant = PermissionMode.tighter(rt.grant, p.grant).rawValue,
                        sessionCount = maxOf(rows.size, p.sessionCount?.toInt() ?: 0),
                        runningCount =
                            maxOf(rows.count { it.running }, p.activeSessionCount?.toInt() ?: 0),
                        pendingCount = pending(rows),
                    )
                )
            }
    }
}

class TargetSnapshot {
    var targets = emptyList<ControlTarget>()
        private set

    fun update(routes: List<ControlTarget>, runtimes: List<HostRuntime>) {
        val hubs = runtimes.associateBy { it.id }
        targets =
            routes.map { t ->
                t.copy(
                    latencyMs =
                        if (!t.online) null
                        else if (t.isProxied)
                            hubs[t.viaHostId]
                                ?.meshPeers
                                ?.find { it.hostId == t.hostId }
                                ?.latencyMs
                                ?.toInt()
                        else hubs[t.hostId]?.connection?.latencyMs
                )
            }
    }
}
