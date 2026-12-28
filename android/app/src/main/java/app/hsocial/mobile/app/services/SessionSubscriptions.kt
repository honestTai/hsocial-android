package app.hsocial.mobile.app.services

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.json
import app.hsocial.mobile.core.sessions.*
import kotlinx.coroutines.*

interface SessionSubscriptions {
    val model: AppModel

    fun acquireSessionSubscription(hostId: String, viaHostId: String? = null, sessionId: String) =
        model.subscriptions.acquire(hostId, viaHostId, sessionId)

    fun releaseSessionSubscription(lease: SessionSubscriptionLease) =
        model.subscriptions.release(lease)

    fun switchSubscription(
        from: SessionSubscriptionCoordinator.Target?,
        to: SessionSubscriptionCoordinator.Target?,
    ) {
        if (from != null && (from.hostId != to?.hostId || from.viaHostId != to.viaHostId))
            model
                .runtime(from.viaHostId ?: from.hostId)
                ?.setSubscription(from.viaHostId?.let { from.hostId }, null)
        if (to != null)
            model
                .runtime(to.viaHostId ?: to.hostId)
                ?.setSubscription(to.viaHostId?.let { to.hostId }, to.sessionId)
    }
}

fun HostRuntime.setSubscription(peer: String?, session: String?): Job? {
    if (peer == null) {
        if (subscribedSessionId == session) return null
        subscribedSessionId = session
    } else {
        val key = session?.let { "$peer:$it" }
        if (subscribedPeerKey == key) return null
        subscribedPeerKey = key
    }
    return sendSubscription(peer, session)
}

fun HostRuntime.sendSubscription(peer: String?, session: String?): Job? {
    if (!isConnected) return null
    val previous = subscriptionTasks[peer]
    val generation = connection.generation
    val job =
        scope.launch(start = CoroutineStart.LAZY) {
            try {
                previous?.join()
                if (generation != connection.generation) return@launch
                attempt {
                    if (peer == null)
                        connection.callRaw(
                            "mobile.subscribe",
                            mapOf("sessionId" to session.json),
                            12.0,
                        )
                    else
                        connection.callRaw(
                            "mobile.peers.subscribe",
                            mapOf("hostId" to peer.json, "sessionId" to session.json),
                            12.0,
                        )
                }
            } finally {
                subscriptionTasks.remove(peer, coroutineContext.job)
            }
        }
    subscriptionTasks[peer] = job
    job.start()
    return job
}
