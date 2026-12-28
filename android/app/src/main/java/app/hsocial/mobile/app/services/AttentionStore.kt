package app.hsocial.mobile.app.services

import app.hsocial.mobile.core.*

class AttentionStore {
    var items = emptyList<NeedsYouItem>()
        private set

    var bots = emptyList<HostedBotItem>()
        private set

    var drafts = emptyList<HostedDraftItem>()
        private set

    private val pending = mutableMapOf<String, List<NeedsYouItem>>()
    private val assistants = mutableMapOf<String, List<HostedBotItem>>()
    private val approvals = mutableMapOf<String, List<HostedDraftItem>>()

    fun updatePending(
        routes: List<ControlTarget>,
        runtimes: List<HostRuntime>,
        changedHub: String? = null,
    ) {
        if (changedHub == null) pending.clear()
        val active = routes.map { it.id }.toSet()
        for (rt in runtimes) if (changedHub == null || rt.id == changedHub)
            pending[rt.id] =
                rt.pendingItems.filter { item ->
                    (item.viaHostId?.let { "$it->${item.hostId}" } ?: item.hostId) in active
                }
        items =
            runtimes
                .flatMap { pending[it.id].orEmpty() }
                .distinctBy { it.id }
                .sortedByDescending { it.permission.at }
    }

    fun updateBots(
        routes: List<ControlTarget>,
        runtimes: List<HostRuntime>,
        changedHub: String? = null,
    ) {
        if (changedHub == null) {
            assistants.clear()
            approvals.clear()
        }
        for (t in routes.filter { it.hostsAssistants }) {
            val hub = t.viaHostId ?: t.hostId
            if (changedHub != null && changedHub != hub) continue
            val rt = runtimes.find { it.id == hub } ?: continue
            val snap = if (t.isProxied) rt.peerBots[t.hostId] else rt.botsSnapshot
            assistants[t.id] =
                snap?.bots.orEmpty().map {
                    HostedBotItem(t.hostId, t.viaHostId, t.viaHostName, t.name, t.platform, it)
                }
            approvals[t.id] =
                snap
                    ?.drafts
                    .orEmpty()
                    .filter { it.status == "pending" }
                    .map {
                        HostedDraftItem(
                            t.hostId,
                            t.viaHostId,
                            t.viaHostName,
                            t.name,
                            t.platform,
                            it,
                        )
                    }
        }
        bots =
            routes
                .flatMap { assistants[it.id].orEmpty() }
                .sortedWith(
                    compareByDescending<HostedBotItem> { (it.bot.runningCount ?: 0) > 0 }
                        .thenByDescending { it.bot.updatedAt }
                )
        drafts =
            routes.flatMap { approvals[it.id].orEmpty() }.sortedByDescending { it.draft.createdAt }
    }
}
