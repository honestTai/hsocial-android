package app.hsocial.mobile

import app.hsocial.mobile.core.sessions.SessionSubscriptionCoordinator
import org.junit.Assert.*
import org.junit.Test

class SessionSubscriptionTest {
    @Test fun nestedSameTargetAndOutOfOrderRelease() {
        val c = SessionSubscriptionCoordinator()
        val changes = mutableListOf<String?>()
        c.onChange = { _, next -> changes.add(next?.sessionId) }
        val bot = c.acquire("p", "hub", "bot")
        val middle = c.acquire("p", "hub", "bot")
        val detail = c.acquire("h", null, "s")
        c.release(middle)
        c.release(detail)
        assertEquals("hub", c.active?.viaHostId)
        c.release(detail)
        c.release(bot)
        assertEquals(listOf("bot", "s", "bot", null), changes)
    }
    @Test fun removingHubOrPeerRevealsPreviousTarget() {
        val c = SessionSubscriptionCoordinator()
        c.acquire("other", null, "base")
        c.acquire("p", "hub", "s")
        c.acquire("hub", null, "local")
        c.remove("hub")
        assertEquals("base", c.active?.sessionId)
        c.acquire("p", "new", "s")
        c.remove("p")
        assertEquals("other", c.active?.hostId)
        c.remove("other")
        assertNull(c.active)
    }
}
