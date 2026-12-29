package app.hsocial.mobile

import app.hsocial.mobile.core.SessionDetail
import app.hsocial.mobile.features.conversation.ConversationScrollCommand
import app.hsocial.mobile.features.conversation.ConversationScrollMode
import app.hsocial.mobile.features.conversation.ConversationScrollState
import app.hsocial.mobile.features.conversation.ConversationWindowState
import app.hsocial.mobile.features.conversation.ThreadBlock
import kotlinx.serialization.json.Json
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

    @Test
    fun collabToolEntryLiftsOutOfWorkGroupAndDecodesRemoteOrigin() {
        val raw = """
            {
              "id": "s1",
              "title": "Main",
              "agentId": "antigravity",
              "modelId": "gemini-4",
              "createdAt": "2026-12-28T10:00:00.000Z",
              "updatedAt": "2026-12-28T10:01:00.000Z",
              "remoteOrigin": {
                "hostId": "host_mac",
                "hostName": "MacBook Pro",
                "platform": "darwin",
                "sessionId": "parent_1",
                "sessionTitle": "架构联调",
                "collabId": "clb_1"
              },
              "collabs": [
                {
                  "id": "clb_1",
                  "scope": "device",
                  "action": "start_session",
                  "direction": "outbound",
                  "status": "running",
                  "sourceHost": {"hostId": "host_mac", "hostName": "MacBook Pro", "platform": "darwin"},
                  "targetHost": {"hostId": "host_linux", "hostName": "Linux Server", "platform": "linux", "headless": true},
                  "targetAgentId": "codex",
                  "role": "后端联调",
                  "startedAt": "2026-12-28T10:00:00.000Z"
                }
              ],
              "entries": [
                {"id": "u1", "kind": "user", "at": "1", "text": "dispatch"},
                {"id": "tool1", "kind": "tool", "at": "2", "title": "read", "status": "done"},
                {
                  "id": "tool_collab",
                  "kind": "tool",
                  "at": "3",
                  "title": "启动子智能体会话",
                  "status": "running",
                  "collab": {
                    "id": "clb_1",
                    "scope": "device",
                    "action": "start_session",
                    "direction": "outbound",
                    "status": "running",
                    "sourceHost": {"hostId": "host_mac", "hostName": "MacBook Pro", "platform": "darwin"},
                    "targetHost": {"hostId": "host_linux", "hostName": "Linux Server", "platform": "linux", "headless": true},
                    "targetAgentId": "codex",
                    "role": "后端联调",
                    "startedAt": "2026-12-28T10:00:00.000Z"
                  }
                }
              ]
            }
        """.trimIndent()
        val parser = Json { ignoreUnknownKeys = true }
        val detail = parser.decodeFromString<SessionDetail>(raw)
        assertEquals("host_mac", detail.remoteOrigin?.hostId)
        assertEquals("clb_1", detail.remoteOrigin?.collabId)
        assertEquals("host_linux", detail.activeCollab?.targetHostId)
        assertEquals("正在与「Linux Server」协作 · 后端联调", detail.activeCollab?.liveLine)

        val blocks = ThreadBlock.group(detail.entries)
        assertEquals(listOf("u:u1", "w:tool1", "c:tool_collab"), blocks.map { it.id })
        val collabBlock = blocks[2] as ThreadBlock.Collab
        assertEquals("Linux Server", collabBlock.entry.collab?.targetHost?.hostName)
        assertTrue(collabBlock.showsActivity)
    }
}
