package app.hsocial.mobile.app.services

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.sessions.*
import kotlinx.coroutines.*

class SessionStore(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + uiDispatcher)
) {
    data class Key(val peer: String?, val id: String)

    data class Buffered(
        val detail: SessionDetail,
        val seq: Int?,
        val ticket: SessionEventReducer.Ticket,
        val publish: (Buffered) -> Unit,
    )

    val reducers = mutableMapOf<String?, SessionEventReducer>()
    private val buffered = mutableMapOf<Key, Buffered>()
    private val flushes = mutableMapOf<Key, Job>()

    fun reducer(peer: String?) = reducers.getOrPut(peer) { SessionEventReducer() }

    fun readBarrier(peer: String?) = reducer(peer).ticket

    fun cursor(peer: String?, sessionId: String? = null) = reducers[peer]?.cursor(sessionId)

    fun cancel(key: Key) {
        flushes.remove(key)?.cancel()
        buffered.remove(key)
    }

    fun reset(peer: String? = null) {
        if (peer == null) reducers.clear() else reducers.remove(peer)
        buffered.keys.filter { peer == null || it.peer == peer }.forEach(::cancel)
    }

    fun flush(key: Key) {
        flushes.remove(key)?.cancel()
        buffered.remove(key)?.let { it.publish(it) }
    }

    fun cancelPendingFlushes(peer: String? = null) {
        buffered.keys.filter { peer == null || it.peer == peer }.forEach(::flush)
        reducers.filterKeys { peer == null || it == peer }.values.forEach { it.invalidateReads() }
    }

    fun discardInactive(direct: String?, peerKey: String?) {
        buffered.keys
            .filter { if (it.peer == null) it.id != direct else "${it.peer}:${it.id}" != peerKey }
            .forEach(::flush)
    }

    fun buffer(detail: SessionDetail, seq: Int?, key: Key, publish: (Buffered) -> Unit) {
        buffered[key] = Buffered(detail, seq, readBarrier(key.peer), publish)
        flushes.getOrPut(key) {
            scope.launch {
                delay(55)
                flush(key)
            }
        }
    }

    companion object {
        fun isTextGrowth(next: SessionDetail, after: SessionDetail?): Boolean {
            after ?: return false
            val last = next.entries.lastOrNull() ?: return false
            val old = after.entries.lastOrNull() ?: return false
            val prefix = old.text?.takeIf { it.isNotEmpty() } ?: return false
            val text = last.text ?: return false
            return last.kind in setOf(EntryKind.assistant, EntryKind.thought) &&
                old.kind == last.kind &&
                last.id == old.id &&
                last.status == old.status &&
                next.entries.size == after.entries.size &&
                next.retry == after.retry &&
                next.plan == after.plan &&
                next.queuedPrompts == after.queuedPrompts &&
                next.artifacts == after.artifacts &&
                next.watch == after.watch &&
                next.title == after.title &&
                next.modelId == after.modelId &&
                next.agentId == after.agentId &&
                next.permissionMode == after.permissionMode &&
                text.length > prefix.length &&
                text.startsWith(prefix) &&
                (0 until next.entries.lastIndex).all { next.entries[it] == after.entries[it] }
        }
    }
}

/** Validate the whole page before moving a cursor or publishing its first event. */
internal fun HostRuntime.applyPage(
    response: MobileResumeResponse,
    peer: String?,
    sessionId: String?,
    since: SessionEventReducer.Ticket,
): Boolean {
    val through = response.coveredThrough ?: return true
    val reducer = store.reducers[peer] ?: return true
    if (
        !reducer.acceptsPage(since, response.epoch, through, response.latestSeq, sessionId) ||
            peer != null && !hasPeer(peer)
    )
        return true
    if (response.deleted == true) {
        if (sessionId == null || response.hasMore) return true
        deleteLocal(peer, sessionId, response.epoch, through)
        return false
    }
    // Reject inconsistent final pages before publishing events or moving the replay cursor.
    if (sessionId != null && !response.hasMore && (response.approvalsSeq ?: through) != through)
        return true
    fun running(sid: String) =
        response.running ?: list(peer).find { it.id == sid }?.running ?: false
    if (response.requiresSnapshot) {
        val snapshot = response.session ?: return true
        if (
            response.hasMore ||
                sessionId == null ||
                snapshot.id != sessionId ||
                snapshot.updatedAt < detailCache[detailKey(peer, sessionId)]?.updatedAt.orEmpty()
        )
            return true
        store.cancel(SessionStore.Key(peer, sessionId))
        publish(snapshot, running(sessionId), peer, through)
    } else {
        var previous = reducer.cursor(sessionId)?.seq ?: 0
        val pushes =
            response.events.map { event ->
                val push = legacyPush(event, peer) ?: return true
                val seq = push.seq ?: return true
                if (push.epoch != response.epoch || seq <= previous || seq > through) return true
                when (val projection = push.projection) {
                    is SessionPush.Projection.Detail -> if (projection.detail.id != sessionId) return true
                    is SessionPush.Projection.Digest, is SessionPush.Projection.Deleted ->
                        if (sessionId != null) return true
                }
                previous = seq
                push
            }
        pushes.forEach(::handlePush)
        if (
            sessionId != null &&
                pushes.isNotEmpty() &&
                store.cursor(peer, sessionId)?.seq != previous
        )
            return true
    }
    if (sessionId != null) store.flush(SessionStore.Key(peer, sessionId))
    reducer.alignCursor(response.epoch, through, sessionId)
    if (response.hasMore || sessionId == null) return false
    val cached = detailCache[detailKey(peer, sessionId)] ?: return true
    val perms = response.pendingPermissions?.map { it.id }?.toSet() ?: return false
    val questions = response.pendingQuestions?.map { it.id }?.toSet() ?: return false
    val next = SessionEventReducer.reconcileApprovals(cached, perms, questions)
    if (cached != next) publish(next, running(sessionId), peer, through)
    val pending = next.entries.filter { it.status == "pending" }
    return !pending.filter { it.kind == EntryKind.permission }.map { it.id }.containsAll(perms) ||
        !pending.filter { it.kind == EntryKind.question }.map { it.id }.containsAll(questions)
}
