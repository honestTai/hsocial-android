package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.sessions.*
import kotlin.test.*
import kotlinx.coroutines.*
import org.junit.Test

class WorkflowGraphAndV081Test {
    private val t0 = "2026-01-01T00:00:00Z"
    private val t1 = "2026-01-01T00:00:01Z"
    private val t2 = "2026-01-01T00:00:02Z"
    private val parent = SessionDetail("p", "Parent", "codex", "m", permissionMode = PermissionMode.full,
        projectId = "project", createdAt = t0, updatedAt = t0, entries = emptyList(), mcpServerIds = listOf("pkg"))
    private fun row(id: String, parentId: String? = null, running: Boolean = false) = SessionDigest(
        id, "Title $id", "codex", "m", createdAt = t0, updatedAt = t0, running = running,
        tone = SessionTone.idle, line = "", pending = emptyList(), parentSessionId = parentId)
    private fun host(id: String, online: Boolean = true, grant: String = "full") = ControlTarget(
        id, name = "Host $id", platform = "linux", headless = true, online = online, usable = online,
        grant = grant, transportLabel = "LAN", sessionCount = 0, runningCount = 0, pendingCount = 0)
    private fun event(id: String, target: String?, action: String = "start_session", status: String = "done",
        remote: String? = null) = CollabMeta(id, if (remote == null) "local" else "device", action, "out", status,
        CollabHostRef("a", "A"), remote?.let { CollabHostRef(it, "B") }, targetSessionId = target, startedAt = t0)
    private fun graph(
        events: List<CollabMeta> = emptyList(), local: List<SessionDigest> = emptyList(),
        remote: List<SessionDigest> = emptyList(), peer: ControlTarget = host("b"),
        root: SessionDetail = parent, running: Boolean = false,
    ) = buildSessionWorkflowGraph(root.copy(collabs = events), local,
        WorkflowHostContext("a", mapOf("a" to local, "b" to remote), listOf(host("a"), peer), mapOf("alias" to "b")), running)

    @Test fun ancestorsCrossLocalAndRemoteLinksAndCycles() {
        val local = row("up").copy(remoteOrigin = RemoteOriginRef("alias", "B", sessionId = "far"))
        val remote = listOf(row("far", "top"), row("top").copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "up")))
        val root = parent.copy(parentSessionId = "up")
        val ctx = WorkflowHostContext("a", mapOf("a" to listOf(local), "b" to remote), emptyList(), mapOf("alias" to "b"))
        assertEquals(setOf("a:up", "b:far", "b:top"), collectAncestorSessionKeys(root, ctx))
        val events = listOf(event("1", "top", remote = "b"), event("2", "up"), event("3", "p"), event("4", "top"))
        assertEquals(listOf("a:top"), graph(events, listOf(local), remote, root = root).workers.map { it.key })
    }

    @Test fun unrelatedSessionsAndRejectedSendsCannotClaimForeignNodes() {
        val events = listOf(event("1", "x", "get_session"), event("2", "x", "stop_session"),
            event("3", "x", "send_message", "running"), event("4", "y", "send_message", "error"),
            event("5", "z", status = "error"))
        val g = graph(events, listOf(row("x", "other"), row("y"), row("foreign", "other")))
        assertTrue(g.workers.isEmpty())
        assertNull(g.join)
        assertFalse(g.hasMultiAgent)
    }

    @Test fun explicitAcceptanceAndLegacyResponses() {
        val send = event("r", "other", "send_message", "running")
        assertFalse(isAcceptedDispatchEvent(send))
        assertTrue(isAcceptedDispatchEvent(send.copy(dispatchAccepted = true)))
        assertTrue(isAcceptedDispatchEvent(send.copy(status = "done")))
        assertTrue(isAcceptedDispatchEvent(send.copy(status = "error", targetStatus = "idle")))
        val w = graph(listOf(send.copy(dispatchAccepted = true))).workers.single()
        assertTrue(w.canFollowUp && w.canStop)
        assertFalse(w.owned || w.canArchive)
    }

    @Test fun nativeTelemetryNeverGetsManagedIdentity() {
        val raw = event("builtin", "x", remote = "b").copy(native = true, targetStatus = "running", toolEntryId = "entry")
        val e = JSONValue.from(raw).decode<CollabMeta>()
        val n = graph(listOf(e)).workers.single()
        assertEquals("native:builtin", n.key)
        assertEquals("entry", n.toolEntryId)
        assertNull(n.sessionId)
        assertTrue(n.native && !n.canFollowUp && !n.canStop && !n.canArchive)
        assertEquals(WorkflowVisualStatus.running, n.visualStatus)
    }

    @Test fun lostHistoryRecoversOnlyOwnedChildrenOnCorrectHost() {
        val owned = row("same").copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "p"))
        val wrongHost = row("other").copy(remoteOrigin = RemoteOriginRef("c", "C", sessionId = "p"))
        val wrongParent = row("foreign").copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "other"))
        val g = graph(local = listOf(row("same", "p")), remote = listOf(owned, wrongHost, wrongParent))
        assertEquals(listOf("b:same", "a:same"), g.workers.map { it.key })
        assertTrue(g.hasMultiDevice && g.workers.all { it.owned && it.canArchive })
    }

    @Test fun remoteOriginMatchesPendingStartBySourceAndCollabId() {
        val origin = RemoteOriginRef("a", "A", sessionId = "p", collabId = "start")
        val rows = listOf(row("bad").copy(remoteOrigin = origin.copy(hostId = "c")), row("ok").copy(remoteOrigin = origin))
        val target = event("start", null, status = "running", remote = "alias")
        val w = graph(listOf(target), remote = rows).workers.single()
        assertEquals("b:ok", w.key)
        assertTrue(w.owned)
    }

    @Test fun pendingDispatchesDoNotCollapse() {
        val events = listOf("1", "2").map { event(it, null, status = "running").copy(role = "review") }
        val g = graph(events)
        assertEquals(2, g.workers.size)
        assertTrue(g.workers.all { !it.canStop && it.visualStatus == WorkflowVisualStatus.queued })
    }

    @Test fun offlineAndReadonlyCapabilities() {
        val remote = listOf(row("child", running = true).copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "p")))
        val off = graph(remote = remote, peer = host("b", false))
        assertEquals(1, off.offlineCount)
        assertEquals(WorkflowNodeStatus.offline, off.join?.status)
        assertFalse(off.workers.single().canFollowUp)
        val restricted = graph(remote = remote, peer = host("b", grant = "readonly"))
        assertFalse(restricted.workers.single().canArchive)
        assertEquals(1, restricted.runningCount)
    }

    @Test fun archivedNotRevivedByStaleStatus() {
        val event = event("start", "old").copy(targetStatus = "running")
        val row = row("old", "p").copy(archived = true)
        assertTrue(graph(listOf(event), listOf(row)).workers.isEmpty())
        assertEquals(1, graph(listOf(event), listOf(row.copy(running = true))).runningCount)
    }

    @Test fun freshestIdleOverridesStaleRunningAndOlderPollCannotWin() {
        val poll = event("a", "x", "get_session").copy(finishedAt = t2, targetStatus = "idle")
        val stale = poll.copy(id = "b", finishedAt = t1, targetStatus = "running")
        val child = row("x", "p", true).copy(updatedAt = t1)
        assertEquals(1, graph(listOf(poll, stale), listOf(child)).doneCount)
        assertEquals(1, graph(listOf(stale.copy(targetStatus = "idle")), listOf(child.copy(updatedAt = t2))).runningCount)
        assertEquals(1, graph(listOf(stale), listOf(child.copy(running = false))).runningCount)
    }

    @Test fun lifecycleMergesWithoutMixingModelAndEffort() {
        val first = event("first", "x").copy(targetModelId = "m", targetEffort = "max", role = "read")
        val next = event("next", "x", "send_message").copy(startedAt = t1, finishedAt = t2, targetModelId = "gemini-4-neon")
        val later = event("poll", "x", "get_session").copy(startedAt = "2026-01-02T00:00:00Z", finishedAt = "2026-01-02T00:00:02Z")
        val w = graph(listOf(first, next, later)).workers.single()
        assertEquals(2, w.turnCount)
        assertEquals(t1, w.startedAt)
        assertEquals(1000.0, w.durationMs)
        assertEquals("read", w.role)
        assertNull(w.effort)
        assertEquals("Gemini Neon", w.modelLabel)
    }

    @Test fun partitionsRankFoldAndKeepSelection() {
        val rows = (1..5).map { row("$it", "p") } + row("run", "p", true) + row("ask", "p").copy(questionCount = 1)
        val g = graph(local = rows)
        assertEquals("a:ask", pickDefaultWorkflowNodeKey(g.workers))
        assertEquals("a:run", pickDefaultWorkflowNodeKey(g.workers, "a:run"))
        val p = partitionWorkflowWorkers(g.workers, collapseDone = true, selectedKey = "a:3")
        assertEquals(listOf("a:ask", "a:run", "a:3"), p.visible.map { it.key })
        assertEquals(4, p.foldedDone.size)
        assertEquals(5, p.counts["done"])
        assertEquals(2, partitionWorkflowWorkers(g.workers.take(5), collapseDone = true).visible.size)
        assertEquals(5, partitionWorkflowWorkers(g.workers, statusFilter = "done", collapseDone = true).visible.size)
        assertEquals(1, partitionWorkflowWorkers(g.workers, query = "ASK").visible.size)
        assertEquals(0, partitionWorkflowWorkers(g.workers, scopeFilter = "device").visible.size)
    }

    private val child = parent.copy(id = "child", parentSessionId = "p", permissionMode = PermissionMode.confirmWrites)
    private fun sessionReply(detail: SessionDetail, running: Boolean = false) = JSONValue.from(SessionResponse(detail, running))
    private fun started(id: String) = JSONValue.Object(mapOf("sessionId" to id.json, "running" to JSONValue.Bool(true)))
    private val ok = JSONValue.Object(mapOf("ok" to JSONValue.Bool(true)))
    private suspend fun delegate(
        root: SessionDetail = parent, copies: Int = 1, context: Boolean = false, known: Set<String> = emptySet(),
        limit: PermissionMode = PermissionMode.confirmWrites, rpc: SessionCall,
    ) = dispatchSubAgents("a", root, copies, "gemini", "new", "high", "review", "task", context, known, { limit }, rpc)

    @Test fun delegationCapsCopiesAndPermissionAndOnlyIncludesLatestReply() = runBlocking {
        val root = parent.copy(entries = listOf(SessionEntry("1", kind = EntryKind.user, at = t0, text = "old"),
            SessionEntry("2", kind = EntryKind.assistant, at = t0, text = "answer"),
            SessionEntry("3", kind = EntryKind.tool, at = t0, text = "tool")))
        var n = 0
        val result = delegate(root, copies = 10, context = true) { method, params ->
            assertEquals("a", params["expectedHostId"]?.string)
            assertEquals("confirm_writes", params["permissionMode"]?.string)
            if (method == "acp.createSession") {
                n++
                assertEquals("review #$n", params["delegateRole"]?.string)
                assertEquals("p", params["parentSessionId"]?.string)
                assertEquals("project", params["projectId"]?.string)
                assertEquals("pkg", params["mcpServerIds"]?.array?.single()?.string)
                sessionReply(child.copy(id = "c$n"))
            } else {
                assertEquals("acp.prompt", method)
                assertEquals("c$n", params["sessionId"]?.string)
                assertEquals("task\n\n---\n【来自上游会话「Parent」的最新结论参考】\nanswer", params["text"]?.string)
                started("c$n")
            }
        }
        assertEquals(listOf("c1", "c2", "c3"), result.createdSessionIds)
        assertEquals(0, result.failedCount)
    }

    @Test fun readonlyParentCannotBeElevatedByFullDevice() = runBlocking {
        val result = delegate(parent.copy(permissionMode = PermissionMode.readonly), copies = 0, limit = PermissionMode.full) { m, p ->
            assertEquals("readonly", p["permissionMode"]?.string)
            if (m == "acp.createSession") sessionReply(child.copy(permissionMode = PermissionMode.readonly))
            else {
                assertEquals("task", p["text"]?.string)
                started("child")
            }
        }
        assertEquals(1, result.created.size)
    }

    @Test fun missingParentRollsBackBeforePrompt() = runBlocking {
        val methods = mutableListOf<String>()
        val result = delegate { m, _ ->
            methods += m
            if (m == "acp.deleteSession") ok else sessionReply(child.copy(parentSessionId = null))
        }
        assertEquals(listOf("acp.createSession", "acp.getSession", "acp.deleteSession"), methods)
        assertEquals(1, result.failedCount)
        assertTrue(result.cleanupFailedIds.isEmpty())
    }

    @Test fun failureOnlyRemovesEmptyNewChildAndPreservesOtherCopies() = runBlocking {
        var n = 0
        val deleted = mutableListOf<String>()
        val result = delegate(copies = 2) { m, p ->
            when (m) {
                "acp.createSession" -> sessionReply(child.copy(id = "c${++n}"))
                "acp.prompt" -> if (n == 1) error("fixture") else started("c2")
                "acp.getSession" -> sessionReply(child.copy(id = "c1"))
                "acp.deleteSession" -> { deleted += p.getValue("sessionId").string!!; ok }
                else -> error("unexpected")
            }
        }
        assertEquals(listOf("c1"), deleted)
        assertEquals(listOf("c2"), result.createdSessionIds)
        assertEquals(1, result.failedCount)
    }

    @Test fun ambiguousPromptFailureDoesNotDeleteLiveOrNonemptySessions() = runBlocking {
        val entry = SessionEntry("e", kind = EntryKind.user, at = t1, text = "active")
        for (reply in listOf(sessionReply(child, true), sessionReply(child.copy(entries = listOf(entry))),
            sessionReply(child.copy(createdAt = t2)))) {
            val result = delegate { method, _ ->
                when (method) {
                    "acp.createSession" -> sessionReply(child)
                    "acp.prompt" -> error("timeout")
                    "acp.getSession" -> reply
                    else -> fail("unexpected deletion")
                }
            }
            assertEquals(listOf("child"), result.cleanupFailedIds)
        }
    }

    @Test fun reusedSessionIdIsNeverPromptedOrDeleted() = runBlocking {
        val result = delegate(known = setOf("child")) { method, _ ->
            assertEquals("acp.createSession", method)
            sessionReply(child)
        }
        assertEquals(1, result.failedCount)
    }

    @Test fun capabilityDowngradeAfterCreationAbortsPrompt() = runBlocking {
        val calls = mutableListOf<String>()
        var grant = PermissionMode.full
        val result = dispatchSubAgents("a", parent, 1, null, null, null, null, "work", false,
            emptySet(), { grant }) { m, _ ->
            calls += m
            grant = PermissionMode.readonly
            if (m == "acp.deleteSession") ok else sessionReply(child)
        }
        assertEquals(1, result.failedCount)
        assertEquals(listOf("acp.createSession", "acp.getSession", "acp.deleteSession"), calls)
    }

    @Test fun appModelDelegationAndGraphUseTheSelectedRoute() = withBridge({
        val source = JSONValue.from(SessionResponse(parent.copy(permissionMode = PermissionMode.readonly), false))
        val fresh = child.copy(permissionMode = PermissionMode.readonly)
        val target = JSONValue.from(SessionResponse(fresh, false))
        assertEquals("p", reply("acp.getSession", source.element().toString())["sessionId"]?.string)
        val request = reply("acp.createSession", target.element().toString())
        assertEquals("readonly", request["permissionMode"]?.string)
        assertEquals("p", request["parentSessionId"]?.string)
        val prompt = reply("acp.prompt", """{"sessionId":"child","running":true}""")
        assertEquals("readonly", prompt["permissionMode"]?.string)
        assertEquals("child", prompt["sessionId"]?.string)
        val list = JSONValue.from(MobileSessionsResponse(sessions = listOf(row("child", "p", true))))
        val read = request()
        assertEquals("mobile.sessions", read["method"]?.string)
        json("""{"type":"response","id":${read["id"]?.int},"result":${list.element()}}""")
    }) { model, rt ->
        rt.grant = "full"
        val result = model.delegateSubAgents("hub", null, "p", prompt = "task")
        assertEquals(listOf("child"), result.createdSessionIds)
        val g = model.workflowGraph("hub", null, parent, false)
        assertEquals("hub:child", g.workers.single().key)
        assertEquals(1, g.runningCount)
    }

    @Test fun cancellationPropagatesAfterRollback() = runBlocking {
        var deleted = false
        assertFailsWith<CancellationException> {
            delegate { method, _ ->
                when (method) {
                    "acp.prompt" -> throw CancellationException()
                    "acp.deleteSession" -> { deleted = true; ok }
                    else -> sessionReply(child)
                }
            }
        }
        assertTrue(deleted)
    }

    @Test fun hostGroupingRanksUrgentHostsTracksConvergenceAndFoldsPerHost() {
        val localDone = listOf(row("l1", "p"), row("l2", "p"))
        val remoteRows = listOf(
            row("r1", running = true).copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "p")),
            row("r2", running = true).copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "p")),
        ) + (1..8).map { idx ->
            row("d$idx").copy(remoteOrigin = RemoteOriginRef("a", "A", sessionId = "p"))
        }

        // Small single-host (<=4) uses lightweight direct topology
        val smallGraph = graph(local = listOf(row("s1", "p"), row("s2", "p", running = true), row("s3", "p")))
        val smallGroups = groupWorkflowWorkersByHost(smallGraph.workers)
        assertEquals(1, smallGroups.size)
        assertTrue(shouldUseDirectTopology(smallGroups, smallGraph.workers))
        assertEquals(WorkflowVisualStatus.running, smallGroups.single().aggregateStatus)
        assertFalse(smallGroups.single().converged)

        // Multi-device 12-node topology (2 local done + 10 remote: 2 running, 8 done)
        val fullGraph = graph(local = localDone, remote = remoteRows)
        val groups = groupWorkflowWorkersByHost(fullGraph.workers)
        assertEquals(2, groups.size)
        assertFalse(shouldUseDirectTopology(groups, fullGraph.workers))
        assertEquals("device:b", groups[0].id)
        assertEquals(2, groups[0].runningCount)
        assertEquals(8, groups[0].doneCount)
        assertEquals(WorkflowVisualStatus.running, groups[0].aggregateStatus)
        assertFalse(groups[0].converged)
        assertEquals("local:a", groups[1].id)
        assertEquals(2, groups[1].doneCount)
        assertEquals(WorkflowVisualStatus.done, groups[1].aggregateStatus)
        assertTrue(groups[1].converged)

        // Per-host folding keeps selected done node & never hides completed-only host
        val folded = partitionHostGroupWorkers(fullGraph.workers, collapseDone = true, selectedKey = "b:d5")
        assertEquals(2, folded.size)
        assertEquals(listOf("b:r1", "b:r2", "b:d5"), folded[0].visible.map { it.key })
        assertEquals(7, folded[0].foldedDone.size)
        assertEquals(2, folded[1].visible.size)
        assertEquals(0, folded[1].foldedDone.size)

        // Individual host expansion reveals all 10 workers cleanly
        val expanded = partitionHostGroupWorkers(
            fullGraph.workers,
            collapseDone = true,
            selectedKey = "b:d5",
            expandedHostIds = setOf("device:b"),
        )
        assertEquals(10, expanded[0].visible.size)
        assertEquals(0, expanded[0].foldedDone.size)
    }
}
