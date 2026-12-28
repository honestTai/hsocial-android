package app.hsocial.mobile.core.sessions

import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.SessionDetail
import kotlinx.serialization.Serializable

@Serializable data class MobileResumeApprovalRef(val id: String, val status: String? = null)

@Serializable
data class MobileResumeResponse(
    val epoch: String, val fromSeq: Int, val latestSeq: Int,
    val approvalsSeq: Int? = null, val throughSeq: Int? = null, val nextCursor: Int? = null,
    val hasMore: Boolean, val requiresSnapshot: Boolean, val deleted: Boolean? = null,
    val events: List<JSONValue>, val pendingPermissions: List<MobileResumeApprovalRef>? = null,
    val pendingQuestions: List<MobileResumeApprovalRef>? = null, val session: SessionDetail? = null,
    val running: Boolean? = null,
) {
    // Older hosts supply just the last event and the stream head.
    val coveredThrough: Int? get() {
        val last = events.lastOrNull()?.get("seq")?.double?.takeIf { it.toInt().toDouble() == it }?.toInt()
        val end = throughSeq ?: nextCursor ?: (if (hasMore) last else latestSeq) ?: return null
        if (end !in 0..latestSeq || (nextCursor != null && nextCursor != end)) return null
        return end.takeIf { if (hasMore) end == last && end < latestSeq else end == latestSeq }
    }
}
