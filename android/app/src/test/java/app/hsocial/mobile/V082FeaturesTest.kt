package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.services.*
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.hexLower
import app.hsocial.mobile.core.files.*
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.store.KnownHost
import java.security.MessageDigest
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class V082FeaturesTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun json(text: String) = JSONValue.decodeFromByteArray(text.toByteArray())
    private val now = "2026-01-01T00:00:00Z"
    private val tree = "C:\\work trees\\测试"
    private val page = """{"vaultId":"global","slug":"a","title":"A","path":"pages/a.md","content":"# A","body":"A","tags":["t"],"sources":["raw/x"],"updatedAt":"$now","version":"v1","headings":[{"level":1,"text":"A","id":"a"}],"links":[{"slug":"b","label":"B","exists":false}],"backlinks":[{"slug":"c","title":"C","excerpt":"x"}]}"""
    private val raw = """{"name":"x.txt","relPath":"raw/x.txt","size":5,"updatedAt":"$now","ext":".txt"}"""
    private val calls = mutableListOf<Pair<String, Map<String, JSONValue>>>()
    private val args get() = calls.last().second
    private fun rpc(vararg replies: Pair<String, String>, via: String? = "hub") = TargetRpc("peer", via) {
        host, route, method, params, timeout ->
        assertEquals("peer", host)
        assertEquals(via, route)
        assertEquals(host.json, params["expectedHostId"])
        if (method in setOf("projects.gitPush", "projects.gitCreatePr")) assertTrue(timeout >= 180)
        calls += method to params
        json(replies.toMap().getValue(method))
    }

    @Test fun wikiDirectSummariesAndTagCounts() = runTest {
        val client = WikiClient(rpc(
            "wiki.listVaults" to """{"vaults":[{"id":"global","kind":"global","name":"Wiki","pageCount":1,"rawCount":0,"exists":true}]}""",
            "wiki.listPages" to """{"vaultId":"global","pages":[{"slug":"a","title":"A","path":"a.md","updatedAt":"$now","tags":["t"],"links":["b"],"backlinkCount":2,"excerpt":"A"}],"tags":[{"tag":"t","count":1}]}""", via = null))
        assertNull(client.listVaults().single().path)
        val response = client.listPages("global", "t", "A")
        assertEquals(listOf(WikiTagCount("t", 1)), response.tags)
        assertEquals(listOf("b"), response.pages.single().links)
        assertEquals("A".json, args["query"])
        assertEquals("t".json, args["tag"])
    }

    @Test fun wikiPageAndGraphEnvelopes() = runTest {
        val client = WikiClient(rpc("wiki.readPage" to """{"page":$page}""",
            "wiki.graph" to """{"vaultId":"global","nodes":[{"id":"b","title":"B","tags":[],"degree":1,"missing":true}],"edges":[]}"""))
        val result = client.readPage("global", "a")
        assertEquals("a", result.headings.single().id)
        assertFalse(result.links.single().exists)
        assertEquals("c", result.backlinks.single().slug)
        assertTrue(client.graph().nodes.single().missing)
    }

    @Test fun wikiGlobalSearchOmitsVaultAndUsesSnippet() = runTest {
        val client = WikiClient(rpc("wiki.search" to """{"query":"q","results":[{"vaultId":"v","vaultName":"V","slug":"s","title":"S","tags":[],"snippet":"hello","score":1.5,"updatedAt":"$now"}]}"""))
        val result = client.search("q", limit = 12).single()
        assertEquals(12, args["limit"]?.int)
        assertFalse("vaultId" in args)
        assertEquals("[Wiki · V (v) / S (s)]\nhello", WikiReferenceFormatter.formatReference(result))
        client.search("q", "v")
        assertEquals("v".json, args["vaultId"])
    }

    @Test fun wikiUpdatePreservesOmittedMetadataAndChecksVersion() = runTest {
        val client = WikiClient(rpc("wiki.savePage" to """{"page":$page,"created":false}"""))
        val response = client.savePage("global", "a", "A", "A", emptyList(), mode = "update", expectedVersion = "v0")
        assertEquals("v1", response.page.version)
        assertFalse(response.created)
        assertEquals("v0".json, args["expectedVersion"])
        assertTrue(args.getValue("tags").array!!.isEmpty())
        assertFalse("sources" in args)
        client.savePage("global", title = "B", body = "B", mode = "create", sources = listOf("x"))
        assertEquals(listOf("x".json), args["sources"]?.array)
        assertFalse("slug" in args || "expectedVersion" in args)
    }

    @Test fun wikiDeletionNeverInventsConfirmation() = runTest {
        val client = WikiClient(rpc("wiki.deletePage" to """{"ok":false,"slug":"x"}"""))
        assertFalse(client.deletePage("global", "x", false, "v1").ok)
        assertEquals(false, args["confirmed"]?.bool)
        assertEquals("v1".json, args["expectedVersion"])
    }

    @Test fun wikiRawOnlyUsesInlineText() = runTest {
        val client = WikiClient(rpc("wiki.listRaw" to """{"vaultId":"global","items":[$raw]}""",
            "wiki.readRaw" to """{"vaultId":"global","name":"x.txt","content":"hello","redacted":true}""",
            "wiki.ingestRaw" to """{"item":$raw}"""))
        val file = client.listRaw().single()
        assertTrue(client.readRaw("global", file.name).redacted)
        assertEquals(file, client.ingestRaw("global", file.name, "hello"))
        assertEquals(setOf("expectedHostId", "vaultId", "name", "content"), args.keys)
        assertEquals("hello".json, args["content"])
    }

    @Test fun wikiQuickTriggerRequiresWordBoundaryAndInputTail() {
        assertEquals("", WikiQuickTrigger.detect("@wiki"))
        assertEquals("搜索 词", WikiQuickTrigger.detect("请参考\n@WiKi 搜索 词"))
        assertNull(WikiQuickTrigger.detect("test@wiki"))
        assertNull(WikiQuickTrigger.detect("@wikipedia"))
        assertNull(WikiQuickTrigger.detect("@wiki old\nnext"))
    }

    @Test fun wikiReferenceClipsWithoutSplittingSurrogates() {
        val text = "a".repeat(2399)
        assertEquals("[Wiki · V (v) / T (t)]\n$text\n…",
            WikiReferenceFormatter.formatReference("V", "v", "T", "t", " $text🚀 end "))
    }

    private val graph = WikiGraphData(nodes = listOf("a", "b", "c").map {
        WikiGraphNode(it, tags = listOf("test"), degree = if (it == "b") 2 else 1)
    }, edges = listOf(WikiGraphEdge("a", "b"), WikiGraphEdge("b", "c")))

    @Test fun wikiPhysicsMatchesDesktopSeedSevenAfterWarmup() {
        val sim = WikiGraphSimulation(graph, seed = 7)
        sim.step(1.0 / 60)
        // Captured from createLiveGraphSim + stepLiveGraphSim in desktop master 202c859.
        val b = sim.nodeById.getValue("b")
        assertEquals(69.43143027658166, b.x, 1e-8)
        assertEquals(-102.48314038199707, b.y, 1e-8)
        assertEquals(2.1030363421107054, b.vx, 1e-8)
        assertEquals(0.76596, sim.alpha, 1e-9)
    }

    @Test fun wikiPhysicsIgnoresDanglingEdgesAndSelfLinks() {
        val sim = WikiGraphSimulation(graph.copy(edges = graph.edges + listOf(WikiGraphEdge("b", "b"), WikiGraphEdge("x", "a"))))
        assertEquals(graph.edges, sim.edges)
        assertEquals(setOf("a", "c"), sim.neighborsById["b"])
        assertEquals(0.0, WikiGraphSimulation(null).bounds().width)
        assertTrue(sim.nodes.all { it.x - it.radius >= sim.bounds().minX && it.y + it.radius <= sim.bounds().maxY })
    }

    @Test fun wikiDragPinsAndTransmitsTwoHopsThenCools() {
        val sim = WikiGraphSimulation(graph)
        sim.relax(500)
        assertEquals(0.0, sim.alpha)
        val (a, b, c) = listOf("a", "b", "c").map(sim.nodeById::getValue)
        val bx = b.vx
        val cx = c.vx
        val end = a.x + 10
        sim.beginDrag("a", a.x, a.y)
        sim.drag("a", end, 20.0)
        assertEquals(1.8, b.vx - bx, 1e-8)
        assertEquals(0.6, c.vx - cx, 1e-8)
        sim.step()
        assertEquals(end, a.x)
        assertEquals(20.0, a.y)
        sim.endDrag("a")
        assertNull(a.fx)
        assertEquals(0.0, sim.alphaTarget)
        sim.relax(500)
        sim.reheat()
        assertEquals(1.0, sim.alpha)
    }

    @Test fun wikiLargeGridOverlapAndNonFiniteInputStayFinite() {
        val sim = WikiGraphSimulation(WikiGraphData(nodes = (0..99).map { WikiGraphNode("$it") }, edges = emptyList()), compact = true)
        for (id in listOf("0", "1")) {
            sim.beginDrag(id, 0.0, 0.0)
            sim.endDrag(id)
        }
        sim.beginDrag("0", Double.NaN, 0.0)
        sim.drag("1", Double.MAX_VALUE, -Double.MAX_VALUE)
        sim.step(Double.NaN)
        sim.endDrag("1")
        sim.step(Double.POSITIVE_INFINITY)
        sim.reheat(Double.NaN)
        sim.relax(10)
        assertTrue(sim.nodes.all { listOf(it.x, it.y, it.vx, it.vy).all(Double::isFinite) })
        assertTrue(sim.bounds().height.isFinite() && sim.time.isFinite() && sim.alpha.isFinite())
    }
    private fun host(id: String) = ControlTarget(id, name = id, platform = "linux", headless = true, online = true,
        usable = true, transportLabel = "LAN", grant = "full", sessionCount = 0, runningCount = 0, pendingCount = 0)
    private fun row(id: String, parent: String? = null, running: Boolean = false) = SessionDigest(
        id, id, "codex", "m", createdAt = now, updatedAt = now, running = running, tone = SessionTone.idle,
        line = "", pending = emptyList(), parentSessionId = parent)
    private val hosts = listOf(host("a"), host("b"))

    @Test fun topologyDeduplicatesRoutesButKeepsSameIdAcrossDevices() {
        val topology = LiveTopologyEngine.build(listOf(host("a").copy(viaHostId = "b")) + hosts,
            mapOf("a" to listOf(row("x", running = true), row("x").copy(updatedAt = "2025-12-31T23:59:59Z")),
                "b" to listOf(row("x", running = true))))
        assertEquals(listOf("a:x", "b:x"), topology.nodes.map { it.key })
        assertNull(topology.nodes.first().viaHostId)
        assertEquals(2, topology.activeDeviceCount)
    }

    @Test fun topologySortsByUrgencyAndCountsWaitingOnlyOnce() {
        val rows = listOf(row("d"), row("e").copy(failed = true), row("r", running = true),
            row("w", running = true).copy(questionCount = 3, pendingCount = 2))
        val top = LiveTopologyEngine.build(hosts, mapOf("a" to rows), LiveMonitorScope.RECENT)
        assertEquals(LiveTopologyStatus.entries.toList(), top.nodes.map { it.status })
        assertEquals(3, top.nodes.first().waitingCount)
        assertEquals(1, top.waitingCount)
        assertEquals(1, top.runningCount)
        assertEquals(2, top.liveTotalBeforeFilters)
        assertFalse(top.fallbackToRecent)
    }

    @Test fun topologyExpandsLocalAndRemoteParentsWithoutReverseCollaboration() {
        val parent = row("p", "root").copy(delegateRole = "复核")
        val child = row("c", running = true).copy(remoteOrigin = RemoteOriginRef("alias", "A", sessionId = "p"),
            activeCollab = ActiveCollabSummary("follow", "device", "send_message", "out", "a", targetSessionId = "p", startedAt = now))
        val top = LiveTopologyEngine.build(hosts, mapOf("a" to listOf(parent, row("root")), "b" to listOf(child)),
            hostAliases = mapOf("alias" to "a"))
        assertEquals(2, top.nodes.count { it.contextParent })
        assertEquals("a:p", top.nodes.first { it.key == "b:c" }.parentKey)
        assertTrue(top.devices.single { it.hostId == "a" }.hasLocalHierarchy)
        assertEquals(setOf("a:root->a:p", "a:p->b:c"), top.edges.map { it.id }.toSet())
        assertEquals(LiveTopologyEdgeKind.entries.toSet(), top.edges.map { it.kind }.toSet())
    }

    @Test fun topologyLinksActiveCollabEvenWithoutParent() {
        val a = row("a", running = true).copy(activeCollab = ActiveCollabSummary("x", "device", "start_session", "out",
            targetHostId = "b", targetSessionId = "b", startedAt = now, role = "执行"))
        val top = LiveTopologyEngine.build(hosts, mapOf("a" to listOf(a), "b" to listOf(row("b", running = true))))
        assertEquals("执行", top.edges.single().label)
        assertEquals("a:a->b:b", top.edges.single().id)
    }

    @Test fun topologyFallbackUsesRecentQuotaAndOnlyOneExtraParent() {
        val rows = listOf(row("old"), row("p", "old"), row("new", "p").copy(updatedAt = "2026-02-02T00:00:00Z"))
        val top = LiveTopologyEngine.build(hosts, mapOf("a" to rows), recentLimit = 1)
        assertTrue(top.fallbackToRecent)
        assertEquals(listOf("new", "p"), top.nodes.map { it.sessionId })
        assertTrue(top.nodes.last().contextParent)
        assertTrue(LiveTopologyEngine.build(hosts, mapOf("a" to rows), recentLimit = -1).nodes.isEmpty())
    }

    @Test fun topologyLiveDepthAndFiltersAreIndependent() {
        val rows = (0..6).map { row("$it", "${it + 1}", it == 0) }
        val top = LiveTopologyEngine.build(hosts, mapOf("a" to rows), deviceFilter = "b")
        assertFalse(top.fallbackToRecent)
        assertEquals(5, top.availableDevices.single().count)
        assertEquals(5, top.availableAgents.single().count)
        assertTrue(top.nodes.isEmpty() && top.edges.isEmpty())
    }

    @Test fun topologyHidesArchivedBotIdentitiesAndOfflineHosts() {
        val a = row("a", running = true)
        val rows = listOf(a.copy(archived = true), a.copy(id = "b", origin = "bot"),
            a.copy(id = "c", title = "  [个人 Agent 身份] x"), a.copy(id = "d"), a.copy(id = "e", title = "[数字员工身份]"))
        val top = LiveTopologyEngine.build(listOf(host("a"), host("b").copy(online = false)),
            mapOf("a" to rows, "b" to listOf(a)), botSessionIds = mapOf("a" to setOf("d")))
        assertTrue(top.nodes.isEmpty())
    }

    @Test fun gitWorktreeListCreateRemoveUseProjectLevelContract() = runTest {
        val client = GitWorktreeClient(rpc(
            "projects.worktrees" to """{"projectId":"p","isGit":true,"worktrees":[{"path":"root","branch":null,"head":"h","isMain":true,"isManaged":false,"dirty":true}]}""",
            "projects.createWorktree" to """{"projectId":"p","worktreePath":"w","branch":"dev","head":"h","baseBranch":"main"}""",
            "projects.removeWorktree" to """{"ok":true,"removedPath":"w","deletedBranch":null}"""))
        assertTrue(client.listWorktrees("p").worktrees.single().dirty)
        val result = client.createWorktree("p", "dev", "main", "Task")
        assertEquals("Task".json, args["sessionTitle"])
        assertEquals("main".json, args["baseBranch"])
        client.removeWorktree("p", result.worktreePath, confirmed = true, force = true)
        assertEquals("w".json, args["worktreePath"])
        assertEquals(true, args["force"]?.bool)
        assertEquals(false, args["confirmDeliverablesLoss"]?.bool)
        assertEquals(false, args["deleteBranch"]?.bool)
    }

    private val shared = """{"projectId":"p","isGit":true,"shareGit":true,"branch":"dev","head":"h","local":[],"remote":[],"occupied":[]}"""
    private val status = """{"projectId":"p","projectName":"P","isGit":true,"branch":"dev","head":"h","changedFiles":[{"path":"x","oldPath":"y","code":"R","staged":true,"unstaged":false,"untracked":false}],"totalChangedCount":201,"truncated":true}"""
    private val patch = """{"projectId":"p","relPath":"x","diff":"+x","staged":true,"truncated":false}"""

    @Test fun gitStatusAndDiffPreserveRenamesAndWorktree() = runTest {
        val client = GitWorktreeClient(rpc("projects.gitStatus" to status, "projects.gitDiff" to patch, via = null))
        assertEquals("y", client.gitStatus("p", tree).changedFiles.single().oldPath)
        assertEquals("+x", client.gitDiff("p", tree, "x", true).diff)
        assertTrue(calls.all { it.second["worktreePath"] == tree.json })
        assertEquals("x".json, args["relPath"])
        assertTrue(args.getValue("staged").bool!!)
    }

    @Test fun gitReviewRoutesWorktreeWithoutFallingBackToMain() = runTest {
        val client = GitWorktreeClient(rpc("projects.gitStatus" to status, "projects.gitDiff" to patch,
            "projects.gitBranches" to shared, "projects.gitReview" to patch))
        assertTrue(client.review("p", null, false, tree).decode<GitChangesSummary>().limited)
        assertEquals("+x", client.review("p", "x", true, tree).decode<GitDiffPayload>().diff)
        assertTrue(calls.all { it.second["worktreePath"] == tree.json })
        client.review("p", "x", true, null)
        assertEquals("projects.gitReview", calls.last().first)
        assertFalse("worktreePath" in args)
    }

    @Test fun gitIndexExplicitPathsAndAllAreIndependent() = runTest {
        val client = GitWorktreeClient(rpc("projects.gitStage" to """{"ok":true}""", "projects.gitUnstage" to """{"ok":true}"""))
        assertTrue(client.gitStage("p", tree, listOf("a b", "[file]")).ok)
        assertEquals(listOf("a b".json, "[file]".json), args["paths"]?.array)
        assertEquals(false, args["all"]?.bool)
        assertTrue(client.gitUnstage("p", tree, all = true).ok)
        assertEquals(true, args["all"]?.bool)
        assertTrue(calls.all { it.second["worktreePath"] == tree.json })
    }

    @Test fun gitWritesRetainConsentRefsAndPrFallback() = runTest {
        val client = GitWorktreeClient(rpc(
            "projects.gitCommit" to """{"ok":true,"sha":"h","branch":"dev","summary":"msg"}""",
            "projects.gitPush" to """{"ok":true,"branch":"dev","remote":"origin"}""",
            "projects.gitCreatePr" to """{"ok":false,"usedGh":false,"url":null,"fallbackUrl":"compare"}"""))
        assertEquals("h", client.gitCommit("p", tree, "msg", true, "dev", null).sha)
        assertEquals(JSONValue.Null, args["expectedHead"])
        assertEquals("origin", client.gitPush("p", tree, true, "dev", "h", false).remote)
        assertEquals(false, args["setUpstream"]?.bool)
        assertEquals("compare", client.gitCreatePr("p", tree, "Title", true, "dev", "h", "Body", "main", true).fallbackUrl)
        assertEquals(true, args["draft"]?.bool)
        assertEquals("main".json, args["baseBranch"])
        assertEquals("h".json, args["expectedHead"])
        for ((_, request) in calls) {
            assertEquals("dev".json, request["expectedBranch"])
            assertEquals(true, request["confirmed"]?.bool)
            assertEquals(tree.json, request["worktreePath"])
        }
    }

    @Test fun gitBranchesAndSwitchForwardEvenNullRefs() = runTest {
        val state = """{"projectId":"p","isGit":true,"branch":null,"head":"h","local":[],"remote":[],"occupied":[]}"""
        val client = GitWorktreeClient(rpc("projects.gitBranches" to state, "projects.gitSwitch" to state))
        val branches = client.gitBranches("p", true, tree)
        assertEquals(true, args["summaryOnly"]?.bool)
        client.gitSwitch(branches, "local", "main", tree, false)
        assertEquals(JSONValue.Null, args["expectedBranch"])
        assertEquals("h".json, args["expectedHead"])
        assertEquals(false, args["confirmed"]?.bool)
        assertTrue(calls.all { it.second["worktreePath"] == tree.json })
    }

    @Test fun sessionWorktreeOptionsAreOptionalAndGrantBound() {
        fun params(enabled: Boolean?, grant: String = "full") = createSessionParams(host("a").copy(grant = grant),
            "T", "codex", "m", "p", null, PermissionMode.full, listOf("mcp"), enabled, if (enabled == true) "dev" else null)
        assertFalse("useWorktree" in params(null) || "worktreeBranch" in params(null))
        assertEquals(false, params(false).getValue("useWorktree").bool)
        assertEquals("dev".json, params(true)["worktreeBranch"])
        assertEquals("restricted", assertFailsWith<RemoteError> { params(true, "confirm_writes") }.code)
    }

    @Test fun sessionWorktreeMetadataSurvivesDetailDigestAndLegacyFrames() {
        val legacy = json("""{"id":"s","title":"T","agentId":"a","modelId":"m","createdAt":"$now","updatedAt":"$now","entries":[]}""").decode<SessionDetail>()
        assertNull(legacy.worktreePath)
        assertNull(JSONValue.from(row("s")).decode<SessionDigest>().worktreeRemoved)
        val detail = legacy.copy(worktreePath = tree, worktreeBranch = "dev", worktreeRemoved = true)
        val model = AppModel(listOf(KnownHost("a", ByteArray(32) { 1 }, name = "A")))
        val runtime = assertNotNull(model.runtime("a"))
        val digest = runtime.makeDigest(JSONValue.from(detail).decode(), false)
        assertEquals(tree, digest.worktreePath)
        assertEquals("dev", digest.worktreeBranch)
        assertEquals(true, digest.worktreeRemoved)
        assertTrue(model.liveTopology().nodes.isEmpty())
    }
    private fun tooLarge(id: String = "session-files/s/x.pdf", target: String = id, size: Long = 8388609): RemoteError {
        val body = """{"type":"error","id":7,"error":{"code":"too_large","message":"large","detail":{"downloadTarget":"$target","other":"ignore","file":{"id":"$id","name":"x.pdf","relPath":"/private/x.pdf","ext":".pdf","kind":"pdf","mime":"application/pdf","size":$size,"nativePath":"ignore"}}}}"""
        val reply = IncomingMessage.decode(body.toByteArray(), mapOf(7 to RPCProjection.file), false) as IncomingMessage.Reply
        return assertIs<RemoteError>(reply.result.exceptionOrNull())
    }

    @Test fun oversizedPreviewRetainsOnlySafeDownloadFields() {
        val error = tooLarge()
        val info = assertNotNull(error.filePreviewTooLargeInfo)
        assertEquals("session-files/s/x.pdf", info.downloadTarget)
        assertEquals("x.pdf", info.file.relPath)
        assertEquals(8388609L, info.file.size)
        assertTrue(info.canDownload)
        assertEquals(setOf("file", "downloadTarget"), error.detail?.keys)
        assertNull(error.detail?.get("file")?.get("nativePath"))
        assertFalse(error.toString().contains("x.pdf"))
        assertFalse(tooLarge("project-exports/prj_demo/x.pdf", size = 67108865).filePreviewTooLargeInfo!!.canDownload)
    }

    @Test fun oversizedPreviewRejectsTraversalMismatchAndBoundary() {
        for (id in listOf("workspace/../x.pdf", "home-exports/.hidden/x.pdf", "C:/x.pdf", "attachment/x.pdf", "workspace/a:/x.pdf"))
            assertNull(tooLarge(id).detail)
        assertNull(tooLarge(target = "workspace/other.pdf").detail)
        assertNull(tooLarge(size = 8388608).filePreviewTooLargeInfo)
        assertNull(RemoteRPCException("restricted", "no", tooLarge().detail).detail)
    }

    @Test fun fileListAndReadScopeRoutesMatch() {
        for (via in listOf(null, "hub")) {
            val list = fileListCall("a", via, "s", tree, "p", true)
            val key = FileRequest("a", via, "workspace/x", true, "s", tree, "p")
            val read = key.readCall(true)
            assertEquals(if (via == null) "mobile.files.list" else "files.list", list.method)
            assertEquals(if (via == null) "mobile.files.read" else "files.read", read.method)
            val agent = key.copy(target = "session-files/s/x").readCall(true)
            assertEquals("files.readAgent", agent.method)
            for (call in listOf(list, read, agent)) {
                assertEquals("s".json, call.params["sessionId"])
                assertEquals(tree.json, call.params["worktreePath"])
                assertEquals("p".json, call.params["projectId"])
                assertEquals("a".json, call.params["expectedHostId"])
            }
        }
        assertEquals(setOf("expectedHostId", "forceRefresh"), fileListCall("a", null, null, null, null, false).params.keys)
    }

    @Test fun fileCacheIsolatesSessionWorktreeAndProject() = runTest {
        val repo = FileRepository()
        val base = FileRequest("a", target = "workspace/x")
        val variants = listOf(base, base.copy(sessionId = "s"), base.copy(worktreePath = tree), base.copy(projectId = "p"))
        val file = RemoteFileMeta("x", "x", relPath = "x", ext = "", kind = "text", mime = "text/plain", size = 1.0, updatedAt = now)
        for ((i, key) in variants.withIndex()) {
            val value = repo.read(key) { RemoteFilePayload(file = file, encoding = "utf8", text = "$i") }
            assertEquals("$i", value.text)
        }
        assertEquals("0", repo.read(base) { fail("expected cached payload") }.text)
    }

    private val sha = MessageDigest.getInstance("SHA-256").digest("ab".toByteArray()).hexLower
    @Test fun exportReopensNewIdAndResumesAfterNetworkFailure() = runTest {
        var opens = 0
        val offsets = mutableListOf<Int>()
        val store = TransferReceiptStore(tmp.root)
        fun client() = TransferClient("peer", tmp.root) { method, params ->
            assertEquals("peer".json, params["expectedHostId"])
            when (method) {
                "transfers.openExport" -> {
                    assertEquals("session-files/s/x.pdf".json, params["target"])
                    assertEquals("s".json, params["sessionId"])
                    assertEquals(tree.json, params["worktreePath"])
                    assertEquals("p".json, params["projectId"])
                    JSONValue.from(InboxFile("export_${++opens}", "x.pdf", sha, 2))
                }
                "transfers.read" -> {
                    val pos = params.getValue("offset").int!!
                    offsets += pos
                    assertEquals("export_$opens".json, params["id"])
                    if (pos == 1 && opens == 1) throw RemoteError("offline", "offline")
                    val data = if (pos == 0) "YQ==" else "Yg=="
                    json("""{"offset":${pos + 1},"data":"$data","eof":${pos == 1}}""")
                }
                else -> fail(method)
            }
        }.also { it.defaultReceipts = store }
        suspend fun open() = client().openExportTransfer("session-files/s/x.pdf", "s", tree, "p")
        assertFailsWith<RemoteError> { open() }
        assertEquals(listOf(0, 1, 1, 1), offsets)
        offsets.clear()
        assertEquals("ab", open().readText())
        assertEquals(listOf(1), offsets)
        assertTrue(store.isVerified("peer", InboxFile("export_2", "x.pdf", sha, 2)))
    }

    @Test fun exportRejectsCorruptionAndDoesNotIssueReceipt() = runTest {
        val file = InboxFile("export_file", "x.pdf", sha, 2)
        val store = TransferReceiptStore(tmp.root)
        val client = TransferClient("peer", tmp.root) { method, params ->
            if (method == "transfers.openExport") {
                assertEquals(setOf("target", "expectedHostId"), params.keys)
                JSONValue.from(file)
            } else json("""{"offset":2,"data":"Y2Q=","eof":true}""")
        }.also { it.defaultReceipts = store }
        assertEquals("transfer", assertFailsWith<RemoteError> { client.openExportTransfer("workspace/x.pdf") }.code)
        assertFalse(store.isVerified("peer", file))
    }
    @Test fun worktreeReviewFiltersSensitiveAndUntrackedPathsBeforeDiff() = runTest {
        val response = json(status).decode<GitStatusResp>()
        val sample = response.changedFiles.single()
        val hidden = listOf(sample.copy(path = "secret.key"), sample.copy(path = "app/.env.local"), sample.copy(untracked = true))
        assertTrue(response.copy(changedFiles = hidden).asReview().changedFiles.isEmpty())
        val client = GitWorktreeClient(rpc("projects.gitStatus" to status, "projects.gitBranches" to shared))
        assertFailsWith<RemoteError> { client.review("p", "x", false, tree) }
        assertFailsWith<RemoteError> { client.review("p", "other", true, tree) }
        assertFalse(calls.any { it.first == "projects.gitDiff" })
    }

    @Test fun worktreeReviewHonorsProjectSharingBeforeReadingChanges() = runTest {
        val client = GitWorktreeClient(rpc("projects.gitBranches" to shared.replace("\"shareGit\":true", "\"shareGit\":false")))
        assertEquals("restricted", assertFailsWith<RemoteError> { client.review("p", null, false, tree) }.code)
        assertEquals("projects.gitBranches", calls.single().first)
        assertEquals(tree.json, args["worktreePath"])
    }

    @Test fun exportOverPreviewLimitWritesAllChunksAndFinalByte() = runTest {
        val size = 8 * 1024 * 1024 + 1
        val info = assertNotNull(tooLarge(size = size.toLong()).filePreviewTooLargeInfo)
        val block = ByteArray(TransferClient.chunkSize) { it.toByte() }
        val digest = MessageDigest.getInstance("SHA-256")
        repeat(128) { digest.update(block) }
        digest.update(42.toByte())
        val file = InboxFile("export_big", info.file.name, digest.digest().hexLower, size)
        val encoded = java.util.Base64.getEncoder().encodeToString(block)
        var reads = 0
        val client = TransferClient("peer", tmp.root) { method, params ->
            if (method == "transfers.openExport") {
                assertEquals(info.downloadTarget.json, params["target"])
                JSONValue.from(file)
            } else {
                val pos = params.getValue("offset").int!!
                assertEquals(reads++ * block.size, pos)
                val next = minOf(size, pos + block.size)
                JSONValue.Object(mapOf("offset" to JSONValue.Number(next), "eof" to JSONValue.Bool(next == size),
                    "data" to (if (next == size) "Kg==" else encoded).json))
            }
        }
        var progress = 0.0
        val result = client.openExportTransfer(info.downloadTarget, "s") { progress = it }
        assertEquals(129, reads)
        assertEquals(size.toLong(), result.length())
        assertEquals(1.0, progress)
        assertEquals(42, java.io.RandomAccessFile(result, "r").use { it.seek(size - 1L); it.read() })
    }

    @Test fun localBridgeRoutesDirectAndForwardedCallsAndKeepsErrorDetails() = runBlocking {
        withTimeout(15000) {
            TestBridge().use { server ->
                val model = AppModel(listOf(server.host), transferReceipts = TransferReceiptStore(tmp.root))
                val ready = CompletableDeferred<Unit>()
                val finished = CompletableDeferred<Unit>()
                val bridge = async(Dispatchers.IO) {
                    server.accept {
                        json("""{"type":"welcome","protocol":1,"host":{"hostId":"hub","name":"PC","platform":"linux","version":"1"},"device":{"deviceId":"phone","name":"Phone","grant":"full"}}""")
                        while (true) {
                            val req = request()
                            val id = req["id"]?.int ?: continue
                            val params = req["params"]!!
                            val result = when (req["method"]?.string) {
                                "mobile.sessions" -> {
                                    ready.complete(Unit)
                                    """{"sessions":[]}"""
                                }
                                "wiki.listVaults" -> {
                                    assertEquals("hub".json, params["expectedHostId"])
                                    """{"vaults":[]}"""
                                }
                                "mobile.peers.call" -> {
                                    assertEquals("peer".json, params["hostId"])
                                    val inner = params["params"]!!
                                    assertEquals("peer".json, inner["expectedHostId"])
                                    when (params["method"]?.string) {
                                        "wiki.graph" -> """{"vaultId":"global","nodes":[],"edges":[]}"""
                                        "projects.gitStatus" -> {
                                            assertEquals(tree.json, inner["worktreePath"])
                                            status
                                        }
                                        "files.read" -> {
                                            assertEquals(tree.json, inner["worktreePath"])
                                            assertEquals("s".json, inner["sessionId"])
                                            val target = "workspace/x.pdf"
                                            json("""{"type":"error","id":$id,"error":{"code":"too_large","message":"large","detail":{"downloadTarget":"$target","file":{"id":"$target","name":"x.pdf","ext":".pdf","kind":"pdf","mime":"application/pdf","size":8388609}}}}""")
                                            break
                                        }
                                        else -> "{}"
                                    }
                                }
                                "acp.createSession" -> {
                                    assertEquals(true, params["useWorktree"]?.bool)
                                    assertEquals("dev".json, params["worktreeBranch"])
                                    """{"session":{"id":"s","agentId":"codex","modelId":"m","title":"T","createdAt":"$now","updatedAt":"$now","entries":[],"projectId":"p","worktreePath":"/work","worktreeBranch":"dev"}}"""
                                }
                                "transfers.list" -> """{"version":1,"hash":"sha256","chunkBytes":65536,"files":[]}"""
                                else -> "{}"
                            }
                            json("""{"type":"response","id":$id,"result":$result}""")
                        }
                        finished.await()
                    }
                }
                try {
                    withContext(uiDispatcher) {
                        model.connectAll()
                        ready.await()
                        assertTrue(model.wikiClient("hub").listVaults().isEmpty())
                        assertTrue(model.wikiClient("peer", "hub").graph().nodes.isEmpty())
                        assertEquals("dev", model.gitWorktreeClient("peer", "hub").gitStatus("p", tree).branch)
                        val session = model.createSession("hub", title = "T", agentId = "codex", modelId = "m",
                            projectId = "p", useWorktree = true, worktreeBranch = "dev")
                        assertEquals("/work", session.worktreePath)
                        assertEquals("dev", model.sessionDigest("hub", null, session.id)?.worktreeBranch)
                        val error = assertFailsWith<RemoteError> {
                            model.readRemoteFile("peer", "hub", "workspace/x.pdf", sessionId = "s", worktreePath = tree)
                        }
                        assertEquals("workspace/x.pdf", error.filePreviewTooLargeInfo?.downloadTarget)
                    }
                } finally {
                    finished.complete(Unit)
                    withContext(NonCancellable + uiDispatcher) { model.suspendAll() }
                }
                bridge.await()
            }
        }
    }
}
