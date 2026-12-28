package app.hsocial.mobile.core.sessions

import app.hsocial.mobile.core.*
import java.util.UUID

/** One reducer per physical route. Tickets also protect RPCs from hosts that omit seq. */
class SessionEventReducer(tombstoneLimit: Int = 256) {
    enum class Projection { detail, digest, deleted }
    @ConsistentCopyVisibility data class Ticket internal constructor(internal val generation: UUID, internal val revision: Long)
    data class Cursor(val epoch: String, val seq: Int)
    private class Version {
        var seq = 0
        var revision = 0L
        val projections = mutableSetOf<Projection>()
        val deleted get() = Projection.deleted in projections
    }
    private var generation = UUID.randomUUID()
    private var revision = 0L
    private var epoch: String? = null
    private val retired = ArrayDeque<String>()
    private val versions = mutableMapOf<String, Version>()
    private val tombstones = ArrayDeque<String>()
    private var floor = 0L
    private var globalDigestCursor = 0
    private val detailCursor = mutableMapOf<String, Int>()
    private var snapshotRevision = 0L
    private val limit = maxOf(1, tombstoneLimit)
    val ticket get() = Ticket(generation, revision)
    val deletionCount get() = tombstones.size
    val currentEpoch get() = epoch

    // A throttled live digest cannot establish coverage of the global stream.
    fun cursor(id: String? = null): Cursor? {
        val current = epoch?.takeIf(String::isNotEmpty) ?: return null
        val seq = if (id == null) globalDigestCursor else detailCursor[id] ?: 0
        return if (seq > 0) Cursor(current, seq) else null
    }
    fun invalidateReads() { generation = UUID.randomUUID() }
    fun acceptsPage(request: Ticket, epoch: String, through: Int, latest: Int, id: String? = null): Boolean {
        if (!sameGeneration(request) || request.revision < maxOf(floor, snapshotRevision) || epoch.isEmpty() ||
            (this.epoch != null && this.epoch != epoch) || through < (cursor(id)?.seq ?: 0)) return false
        return id == null || (current(request, id) && latest >= (versions[id]?.seq ?: 0))
    }
    fun alignCursor(epoch: String?, seq: Int, id: String? = null) {
        if (!advanceEpoch(epoch) || seq < 0) return
        revision++
        if (id != null) {
            detailCursor[id] = maxOf(seq, detailCursor[id] ?: 0)
            versions.getOrPut(id, ::Version).revision = revision
        } else {
            globalDigestCursor = maxOf(globalDigestCursor, seq)
            snapshotRevision = revision
        }
    }
    private fun advanceEpoch(next: String?): Boolean {
        if (next.isNullOrEmpty() || next == epoch) return true
        if (next in retired) return false
        epoch?.let {
            retired.addLast(it)
            if (retired.size > 8) retired.removeFirst()
            versions.clear()
            detailCursor.clear()
            tombstones.clear()
            invalidateReads()
            floor = 0
            snapshotRevision = 0
            globalDigestCursor = 0
        }
        epoch = next
        return true
    }
    fun sameGeneration(request: Ticket) = request.generation == generation
    fun current(request: Ticket, id: String) = sameGeneration(request) && request.revision >= maxOf(floor, snapshotRevision) &&
        (versions[id]?.revision ?: 0L) <= request.revision && versions[id]?.deleted != true
    fun acceptRPC(request: Ticket, id: String): Boolean {
        if (!current(request, id)) return false
        versions.getOrPut(id, ::Version).revision = ++revision
        return true
    }
    fun accept(kind: Projection, id: String, epoch: String?, seq: Int?): Boolean {
        if (!advanceEpoch(epoch)) return false
        val v = versions[id] ?: Version()
        val number = seq ?: 0
        if (number > 0) {
            if (id !in versions && number < globalDigestCursor) return false
            if (kind == Projection.detail) {
                if (number <= (detailCursor[id] ?: 0) || v.deleted) return false
                detailCursor[id] = number
            } else {
                if (number < v.seq || (number == v.seq && (v.deleted || kind in v.projections))) return false
            }
        } else if (v.deleted) return false
        if (v.deleted) tombstones.remove(id)
        if (number > v.seq || number == 0) v.projections.clear()
        v.seq = maxOf(v.seq, number)
        v.revision = ++revision
        if (number == v.seq || number == 0) v.projections.add(kind)
        versions[id] = v
        if (kind == Projection.deleted) {
            detailCursor.remove(id)
            tombstones.addLast(id)
            if (tombstones.size > limit) {
                val evicted = tombstones.removeFirst()
                floor = maxOf(floor, versions.remove(evicted)?.revision ?: 0L)
            }
        }
        return true
    }
    fun hasDigest(id: String, seq: Int?, bufferedAt: Ticket? = null): Boolean {
        val v = versions[id] ?: return false
        if (bufferedAt != null && maxOf(v.revision, snapshotRevision) > bufferedAt.revision) return true
        if (seq == null || seq <= 0) return false
        return v.seq > seq || (v.seq == seq && Projection.digest in v.projections)
    }
    fun merge(snapshot: MobileSessionsResponse, since: Ticket, existing: List<SessionDigest>): List<SessionDigest>? {
        val seq = snapshot.seq ?: 0
        if (!sameGeneration(since) || since.revision < floor || (since.revision < snapshotRevision && seq <= globalDigestCursor)) return null
        if (snapshot.epoch != null && epoch != null && snapshot.epoch != epoch && since.revision < revision) return null
        if (!advanceEpoch(snapshot.epoch) || (seq != 0 && seq < globalDigestCursor)) return null
        val rows = existing.distinctBy { it.id }.associateByTo(linkedMapOf()) { it.id }
        val incoming = snapshot.sessions.map { it.id }.toSet()
        fun newer(id: String): Boolean {
            val v = versions[id] ?: return false
            return (seq > 0 && v.seq > seq) || (v.revision > since.revision && (seq == 0 || v.seq == 0 || v.seq >= seq))
        }
        for (row in snapshot.sessions) {
            if (newer(row.id) || versions[row.id]?.deleted == true) continue
            rows[row.id] = row
            val version = versions.getOrPut(row.id, ::Version)
            if (seq > version.seq) {
                version.seq = seq
                version.projections.clear()
            }
            if (seq > 0) version.projections.add(Projection.digest)
        }
        for (id in rows.keys.toList()) {
            if (id in incoming || newer(id)) continue
            rows.remove(id)
            accept(Projection.deleted, id, null, seq)
        }
        globalDigestCursor = maxOf(globalDigestCursor, seq)
        snapshotRevision = ++revision
        return rows.values.sortedWith(compareByDescending<SessionDigest> { it.updatedAt }.thenBy { it.id })
    }
    companion object {
        fun reconcileApprovals(detail: SessionDetail, pendingPermissionIds: Set<String>, pendingQuestionIds: Set<String>): SessionDetail {
            var changed = false
            val entries = detail.entries.map { entry ->
                val resolved = entry.status == "pending" && when (entry.kind) {
                    EntryKind.permission -> entry.id !in pendingPermissionIds
                    EntryKind.question -> entry.id !in pendingQuestionIds
                    else -> false
                }
                if (resolved) { changed = true; entry.copy(status = "resolved") } else entry
            }
            return if (changed) detail.copy(entries = entries) else detail
        }
    }
}
