package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.infrastructure.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.sessions.SessionDetailCache.Key
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SessionCacheTest {
    @Test fun lruAcrossHubsAndPinnedBudget() {
        val cache = SessionDetailCache(2, 8192)
        val (a, b, c) = listOf("a", "b", "c").map { Key(it, "p", "s") }
        val detail = sessionBody("body")
        cache.put(detail, a)
        cache.put(detail, b)
        assertNotNull(cache[a])
        cache.put(detail, c)
        assertNull(cache[b])
        cache.pin("a", peerKey = "p:s")
        cache.put(sessionBody("a".repeat(9000)), a)
        assertNull(cache[c])
        cache.trim(purge = true)
        assertNotNull(cache[a])
        cache.pin("a")
        assertNull(cache[a])
    }
    @Test fun peerDropLeavesDirectAndIndependentBudgetIntact() {
        val cache = SessionDetailCache(1, 4096)
        val direct = Key("hub", null, "s")
        val proxied = Key("hub", "peer", "s:child")
        cache.put(sessionBody("direct"), direct)
        cache.put(sessionBody("peer"), proxied)
        cache.pin("hub", "s", "peer:s:child")
        cache.trim(true)
        assertNotNull(cache[direct])
        assertNotNull(cache[proxied])
        cache.drop("hub", "peer")
        assertNull(cache[proxied])
        assertTrue(cache.bucket("hub").peers.isEmpty())
        assertNotNull(cache[direct])
        cache.drop("hub")
        assertNull(cache[direct])
        assertEquals(512 + 224 + 7, sessionBody("猫🚀").estimatedBytes)
    }
    @Test fun replacementCostAndDeterministicEviction() {
        val lru = BoundedLRU<String, String>(2, 12)
        lru.put("one", "a", 6)
        lru.put("two", "b", -2)
        assertEquals("one", lru["a"])
        assertEquals(listOf("b", "a"), lru.keys)
        lru.put("new", "a", 12)
        assertEquals(12L, lru.cost)
        lru.put("three", "c", 2, setOf("a"))
        assertEquals(listOf("a"), lru.keys)
        lru.trim(emptySet(), true)
        assertEquals(0L, lru.cost)
    }
    @Test fun sharedWorkSurvivesCancelledWaiterAndExplicitCancellationAllowsReplacement() = runTest {
        val shared = RequestCoalescer<String, Int>()
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        suspend fun request() = shared.run("a") { calls++; gate.await(); 42 }
        val first = async(start = CoroutineStart.UNDISPATCHED) { request() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { request() }
        first.cancel()
        gate.complete(Unit)
        assertEquals(42, second.await())
        assertEquals(1, calls)
        val stuck = async(start = CoroutineStart.UNDISPATCHED) { shared.run("a") { awaitCancellation() } }
        shared.cancel { it == "a" }
        assertEquals(7, shared.run("a") { 7 })
        stuck.join()
        assertTrue(stuck.isCancelled)
        assertTrue(runCatching { shared.run("a") { error("failed") } }.isFailure)
        assertEquals(9, shared.run("a") { 9 })
    }
    @Test fun limiterBoundsParallelismAndReturnsPermitsOnFailure() = runTest {
        val limiter = RequestLimiter(2)
        var active = 0
        var peak = 0
        assertTrue(runCatching { limiter.run { error("test") } }.isFailure)
        val results = (0..7).map { i -> async {
            limiter.run {
                active++
                peak = maxOf(active, peak)
                delay(10)
                active--
                i
            }
        } }.awaitAll()
        assertEquals((0..7).toList(), results)
        assertEquals(2, peak)
    }
}
