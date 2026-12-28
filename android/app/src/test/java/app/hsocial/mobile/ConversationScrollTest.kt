package app.hsocial.mobile

import app.hsocial.mobile.features.conversation.ConversationScrollCommand
import app.hsocial.mobile.features.conversation.ConversationScrollMode
import app.hsocial.mobile.features.conversation.ConversationScrollState
import app.hsocial.mobile.features.conversation.ConversationWindowState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationScrollTest {
    private data class Item(val id: String)

    @Test
    fun windowPinsInitialAnchorAndExpandsEarlierPreservingTopAnchor() {
        val window = ConversationWindowState(pageSize = 3)
        val items = (1..10).map { Item("m$it") }

        window.lockInitialAnchorIfNeeded(items) { it.id }
        assertEquals("m8", window.anchorItemId)

        // Appending new items never evicts already displayed history
        val grown = items + Item("m11") + Item("m12")
        val slice1 = window.slice(grown, idSelector = { it.id })
        assertEquals(listOf("m8", "m9", "m10", "m11", "m12"), slice1.displayed.map { it.id })
        assertEquals(7, slice1.hiddenCount)

        // Expand earlier returns previous top id
        val preserved = window.expandEarlier(grown, idSelector = { it.id }, step = 3)
        assertEquals("m8", preserved)
        assertEquals("m5", window.anchorItemId)

        val slice2 = window.slice(grown, idSelector = { it.id })
        assertEquals("m5", slice2.displayed.first().id)
        assertEquals(4, slice2.hiddenCount)
    }

    @Test
    fun scrollStateIsolatesReadingHistoryFromStreamingUpdates() {
        val state = ConversationScrollState()
        assertEquals(ConversationScrollMode.InitialLoad, state.mode)

        val first = state.onContentUpdated("sig-1", hasContent = true, nowSec = 1.0)
        assertEquals(ConversationScrollCommand.JumpBottomImmediate, first)
        assertEquals(ConversationScrollMode.Following, state.mode)

        // Throttled within 85ms
        assertEquals(
            ConversationScrollCommand.None,
            state.onContentUpdated("sig-2", hasContent = true, nowSec = 1.04),
        )
        // Allowed after 85ms
        assertEquals(
            ConversationScrollCommand.FollowBottomCoalesced,
            state.onContentUpdated("sig-3", hasContent = true, nowSec = 1.15),
        )

        // User scrolls up to read history
        state.userBeganDragging()
        state.updateDistanceFromBottom(240.0, isInteracting = true)
        state.userBeganDecelerating()
        state.scrollBecameIdle(240.0)
        assertEquals(ConversationScrollMode.ReadingHistory, state.mode)
        assertTrue(state.showsJumpToBottomButton)

        // Streaming update & viewport shrink must NOT yank back to bottom
        assertEquals(
            ConversationScrollCommand.None,
            state.onContentUpdated("sig-4", hasContent = true, nowSec = 2.0),
        )
        assertEquals(
            ConversationScrollCommand.None,
            state.onViewportShrank(nowSec = 2.5),
        )

        // Explicit jump resumes following
        assertEquals(
            ConversationScrollCommand.ScrollBottomAnimated,
            state.requestExplicitJumpToBottom(nowSec = 3.0),
        )
        assertEquals(ConversationScrollMode.Following, state.mode)
        assertFalse(state.showsJumpToBottomButton)
    }
}
