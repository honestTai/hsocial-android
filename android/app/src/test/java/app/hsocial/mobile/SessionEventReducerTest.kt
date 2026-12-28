package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.sessions.SessionEventReducer.Projection.*
import org.junit.Assert.*
import org.junit.Test

internal fun digestRow(id: String, updated: String = "1") = SessionDigest(id, "T", "a", "m", createdAt = "0", updatedAt = updated,
    running = false, tone = SessionTone.idle, line = "", pending = emptyList())
internal fun sessionBody(text: String, id: String = "s") = SessionDetail(id, "T", "a", "m", createdAt = "0", updatedAt = "1",
    entries = listOf(SessionEntry("e", kind = EntryKind.assistant, at = "1", text = text)))

class SessionEventReducerTest {
    @Test fun projectionOrderEpochAndDeletionBarrier() {
        val r = SessionEventReducer(2)
        val first = r.ticket
        assertTrue(r.accept(digest, "s", "a", 5))
        assertTrue(r.accept(detail, "s", "a", 5))
        assertFalse(r.accept(detail, "s", "a", 5))
        assertFalse(r.acceptRPC(first, "s"))
        val stale = r.ticket
        for (id in listOf("s", "t", "u")) assertTrue(r.accept(deleted, id, "a", 6))
        assertEquals(2, r.deletionCount)
        assertFalse(r.acceptRPC(stale, "s"))
        assertFalse(r.accept(detail, "u", "a", 7))
        assertTrue(r.accept(detail, "s", "b", 1))
        assertFalse(r.accept(digest, "s", "a", 9))
        assertEquals(0, r.deletionCount)
        assertFalse(r.sameGeneration(first))
        assertEquals("b", r.currentEpoch)
    }
    @Test fun delayedBodyAndStaleSnapshotCannotRollBackDigestOrDelete() {
        val r = SessionEventReducer()
        val before = r.ticket
        val current = digestRow("s", "5")
        assertTrue(r.accept(digest, "s", "A", 5))
        assertTrue(r.accept(detail, "s", "A", 4))
        assertTrue(r.hasDigest("s", 4))
        assertTrue(r.hasDigest("s", null, before))
        val merged = r.merge(MobileSessionsResponse("A", 4, listOf(digestRow("s"))), before, listOf(current))
        assertEquals(listOf(current), merged)
        assertNull(r.merge(MobileSessionsResponse("A", 4, emptyList()), before, listOf(current)))
        val pending = r.ticket
        assertTrue(r.accept(deleted, "s", "A", 7))
        assertFalse(r.acceptRPC(pending, "s"))
        assertTrue(r.merge(MobileSessionsResponse("A", 6, listOf(current)), pending, emptyList())!!.isEmpty())
        assertFalse(r.accept(digest, "s", "A", 7))
        assertTrue(r.accept(digest, "s", "A", 8))
        assertEquals(0, r.deletionCount)
    }
    @Test fun globalAndPerSessionCursorsAreIndependent() {
        val r = SessionEventReducer()
        r.alignCursor("A", 1)
        assertNull(r.cursor("s"))
        assertTrue(r.accept(detail, "s", "A", 2))
        val page = r.ticket
        assertTrue(r.acceptsPage(page, "A", 4, 4, "s"))
        r.alignCursor("A", 4, "s")
        assertEquals(4, r.cursor("s")?.seq)
        assertEquals(1, r.cursor()?.seq)
        assertTrue(r.accept(digest, "b", "A", 3))
        assertFalse(r.acceptsPage(page, "A", 2, 2, "s"))
        assertFalse(r.acceptsPage(r.ticket, "Z", 5, 5))
        assertNull(r.cursor("b"))
        r.alignCursor("A", 4)
        assertFalse(r.accept(digest, "unknown", "A", 3))
        val ticket = r.ticket
        r.invalidateReads()
        assertFalse(r.acceptRPC(ticket, "s"))
        assertFalse(r.acceptsPage(ticket, "A", 6, 6))
        assertEquals(4, r.cursor()?.seq)
    }
    @Test fun snapshotSortAndConcurrentUnsequencedRPC() {
        val r = SessionEventReducer()
        val first = r.ticket
        val items = listOf(digestRow("z"), digestRow("b", "3"), digestRow("a"))
        val result = r.merge(MobileSessionsResponse("A", 1, items), first, listOf(digestRow("gone")))!!
        assertEquals(listOf("b", "a", "z"), result.map { it.id })
        assertFalse(r.current(r.ticket, "gone"))
        assertFalse(r.acceptRPC(first, "z"))
        val next = r.ticket
        assertTrue(r.acceptRPC(next, "b"))
        assertFalse(r.acceptRPC(next, "b"))
        assertEquals(listOf("b"), r.merge(MobileSessionsResponse("A", null, emptyList()), next, result)?.map { it.id })
    }
    @Test fun resumeBoundaryValidationAndLegacyFallbacks() {
        val page = wireJson.decodeFromString<MobileResumeResponse>("""{"epoch":"A","fromSeq":1,"latestSeq":5,"hasMore":true,"requiresSnapshot":false,"events":[{"seq":3}],"pendingQuestions":[{"id":"q"}]}""")
        assertEquals(3, page.coveredThrough)
        assertEquals("q", page.pendingQuestions?.single()?.id)
        assertNull(page.copy(nextCursor = 4).coveredThrough)
        assertNull(page.copy(throughSeq = 3, nextCursor = 2).coveredThrough)
        assertNull(page.copy(latestSeq = 3).coveredThrough)
        assertNull(page.copy(events = listOf(JSONValue.from(mapOf("seq" to 3.5)))).coveredThrough)
        assertNull(page.copy(hasMore = false, throughSeq = 3).coveredThrough)
        assertEquals(5, page.copy(hasMore = false, events = emptyList()).coveredThrough)
        assertNull(page.copy(hasMore = false, latestSeq = -1).coveredThrough)
    }
    @Test fun approvalReconciliationOnlyCopiesChangedEntries() {
        val entries = listOf(EntryKind.permission, EntryKind.question, EntryKind.permission, EntryKind.tool).mapIndexed { i, kind ->
            SessionEntry("$i", kind = kind, at = "1", status = "pending")
        }
        val body = sessionBody("").copy(entries = entries)
        assertSame(body, SessionEventReducer.reconcileApprovals(body, setOf("0", "2"), setOf("1")))
        val reconciled = SessionEventReducer.reconcileApprovals(body, emptySet(), setOf("1"))
        assertEquals(listOf("resolved", "pending", "resolved", "pending"), reconciled.entries.map { it.status })
        assertTrue(body.entries.all { it.status == "pending" })
    }
}
