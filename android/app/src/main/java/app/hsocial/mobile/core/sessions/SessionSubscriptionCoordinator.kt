package app.hsocial.mobile.core.sessions

import java.util.UUID

data class SessionSubscriptionLease(val id: UUID, val hostId: String, val viaHostId: String?, val sessionId: String)

class SessionSubscriptionCoordinator {
    data class Target(val hostId: String, val viaHostId: String?, val sessionId: String)
    private val stack = mutableListOf<SessionSubscriptionLease>()
    var active: Target? = null
        private set
    var onChange: ((Target?, Target?) -> Unit)? = null

    fun acquire(hostId: String, viaHostId: String? = null, sessionId: String): SessionSubscriptionLease {
        val lease = SessionSubscriptionLease(UUID.randomUUID(), hostId, viaHostId, sessionId)
        stack.add(lease)
        reconcile()
        return lease
    }
    fun release(lease: SessionSubscriptionLease) {
        stack.removeAll { it == lease }
        reconcile()
    }
    fun remove(hostId: String) {
        stack.removeAll { it.hostId == hostId || it.viaHostId == hostId }
        reconcile()
    }
    private fun reconcile() {
        val next = stack.lastOrNull()?.let { Target(it.hostId, it.viaHostId, it.sessionId) }
        val previous = active
        if (next == previous) return
        active = next
        onChange?.invoke(previous, next)
    }
}
