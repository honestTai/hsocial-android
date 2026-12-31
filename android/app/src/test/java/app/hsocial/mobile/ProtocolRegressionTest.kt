package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.services.*
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.files.*
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.store.*
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProtocolRegressionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun corruptIdentityCannotDialOrReplaceTheStoredIdentity() {
        val dir = temp.newFolder()
        val path = dir.resolve("device.static.v2").apply { writeBytes(byteArrayOf(7)) }
        val identity = DeviceIdentity.loadOrCreate(SecureKeyStore(dir))
        assertNotNull(identity.keychainError)
        assertEquals(1L, path.length())
        val conn = HostConnection(testHost(), identity)
        conn.start()
        conn.reconnectNow()
        assertTrue(conn.state.isTerminal)
        assertEquals(0, conn.generation)
    }

    @Test fun symlinkedDirectoryCannotBeOverwritten() {
        val dir = temp.newFolder()
        val store = KnownHostStore(dir)
        val foreign = temp.newFolder()
        val link = dir.resolve("hsocial").toPath()
        createTestSymlink(link, foreign.toPath())
        assertFails { store.save(emptyList()) }
        assertTrue(foreign.listFiles()!!.isEmpty())
    }

    @Test fun futureHostListCannotBeOverwritten() {
        val dir = temp.newFolder()
        val store = KnownHostStore(dir)
        val link = dir.resolve("hsocial").toPath()
        Files.createDirectory(link)
        val path = link.resolve("known-hosts.json").toFile()
        for (raw in listOf("""{"version":2,"hosts":[]}""", "{", """{"version":1,"hosts":[{"hostId":"a","name":"x","hostStatic":"AA=="}]}""")) {
            path.writeText(raw)
            assertTrue(store.load().isEmpty())
            assertFails { KnownHostStore(dir).save(emptyList()) }
            assertEquals(raw, path.readText())
        }
    }

    @Test fun lateDiscoveryCannotWakeASuspendedConnection() {
        val conn = HostConnection(testHost(), DeviceIdentity.loadOrCreate())
        conn.suspend()
        val before = conn.generation
        conn.nudgeForLanDiscovery()
        try { assertEquals(before, conn.generation) } finally { conn.suspend() }
    }

    @Test fun invalidApprovalWatermarkDoesNotAdvanceOrPublish() {
        val rt = AppModel(listOf(testHost())).runtimes.single()
        rt.handlePush(SessionPush(null, "a", 1, SessionPush.Projection.Detail(sessionBody("first"), false)))
        val page = MobileResumeResponse("a", 1, 3, approvalsSeq = 2, hasMore = false,
            requiresSnapshot = true, session = sessionBody("stale"), events = emptyList())
        assertTrue(rt.applyResumeResponse(page, null, "s", rt.store.readBarrier(null)))
        assertEquals(1, rt.store.cursor(null, "s")?.seq)
        assertEquals("first", rt.details["s"]?.entries?.single()?.text)
    }

    @Test fun unsequencedReplyCannotOverwriteNewerCachedDetail() {
        val rt = AppModel(listOf(testHost())).runtimes.single()
        rt.handlePush(SessionPush(null, "a", 1, SessionPush.Projection.Detail(sessionBody("new").copy(updatedAt = "3"), false)))
        rt.handlePush(SessionPush(null, "a", 2, SessionPush.Projection.Digest(digestRow("s", "2"))))
        rt.applySessionResponse(SessionResponse(sessionBody("old").copy(updatedAt = "2")), null, "s", rt.store.readBarrier(null))
        assertEquals("new", rt.details["s"]?.entries?.single()?.text)
    }

    @Test fun earlierFileReadDispatchedLastCannotPoisonNewerCache() = runTest {
        val repo = FileRepository()
        val key = FileRequest("hub", target = "exports/x")
        fun payload(text: String) = RemoteFilePayload(file = RemoteFileMeta("x", "x", relPath = key.target,
            ext = "txt", mime = "text/plain", kind = "text", size = 1.0, updatedAt = "1"), encoding = "utf8", text = text)
        val old = async(start = CoroutineStart.UNDISPATCHED) { repo.read(key) { payload("old") } }
        withContext(Dispatchers.Unconfined) { repo.read(key, force = true) { payload("fresh") } }
        old.await()
        assertEquals("fresh", repo.read(key) { error("lost cache") }.text)
    }

    @Test fun wrongChunkCompletionIsRejectedAndTempFileRemoved() = runTest {
        val client = TransferClient("hub", temp.root) { _, _ ->
            JSONValue.from(mapOf("offset" to JSONValue.Number(1), "data" to "YQ==".json, "eof" to JSONValue.Bool(false)))
        }
        val file = InboxFile("f", "a", "ca978112ca1bbdcafac231b39a23dc4da786eff8147c4e72b9807785afee48bb", 1)
        assertFailsWith<RemoteError> { client.download(file) }
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun restrictedCloseStopsAutomaticReconnect() = runBlocking {
        TestBridge().use { server ->
            val conn = HostConnection(server.host, DeviceIdentity.loadOrCreate())
            val peer = async(Dispatchers.IO) { server.accept { json("""{"type":"closing","reason":"restricted"}""") } }
            try {
                withContext(uiDispatcher) { conn.start() }
                peer.await()
                val closed = withTimeoutOrNull(1500) { conn.stateFlow.first { it.isTerminal } }
                assertEquals("restricted", (closed as? ConnectionState.Closing)?.code)
            } finally { withContext(uiDispatcher) { conn.suspend() } }
        }
    }

    @Test fun onlyUnconfirmedPromptsReuseTheirRequestId() = withBridge({
        val ids = List(3) { index ->
            val req = request()
            assertEquals("acp.prompt", req["method"]?.string)
            val id = req["id"]?.int
            if (index == 0) json("""{"type":"error","id":$id,"error":{"code":"timeout"}}""")
            else json("""{"type":"response","id":$id,"result":{"sessionId":"s","steered":true}}""")
            req["params"]?.get("clientRequestId")?.string
        }
        assertNotNull(ids.first())
        assertEquals(ids[0], ids[1])
        assertNotEquals(ids[1], ids[2])
    }) { model, _ ->
        val attempt = PromptAttempt()
        val params = mapOf("expectedHostId" to "hub".json, "sessionId" to "s".json, "text" to "继续".json)
        assertFailsWith<RemoteError> { model.sendPromptResult("hub", null, attempt.prepare(params)) }
        repeat(2) { assertEquals(true, model.sendPromptResult("hub", null, attempt.prepare(params)).steered) }
    }

    @Test fun changingSessionDuringResumeCannotResubscribeOldSession() = withBridge({
        val resume = request()
        assertEquals("mobile.resume", resume["method"]?.string)
        val switched = request()
        assertEquals("next", switched["params"]?.get("sessionId")?.string)
        json("""{"type":"response","id":${switched["id"]?.int},"result":{}}""")
        json("""{"type":"error","id":${resume["id"]?.int},"error":{"code":"unknown_method"}}""")
        val barrier = request()
        assertEquals("barrier", barrier["method"]?.string)
        json("""{"type":"response","id":${barrier["id"]?.int},"result":{}}""")
    }) { _, rt ->
        rt.subscribedSessionId = "s"
        rt.store.reducer(null).alignCursor("A", 4, "s")
        coroutineScope {
            val resume = launch(start = CoroutineStart.UNDISPATCHED) { rt.resumeOrLoadSession("s", null) }
            rt.subscribe("next")
            resume.join()
            rt.connection.callRaw("barrier")
        }
    }

    private fun schedule(rev: Int) = SchedulesSnapshot(
        revision = rev, settings = ScheduleSettings(1, false), counts = ScheduleCounts(1, 1, 0, 0),
        jobs = listOf(ScheduleJob("j", "test", enabled = true, trigger = ScheduleTrigger("cron"),
            executor = ScheduleExecutor("shell_command", command = "echo test"))),
    )

    @Test fun grantChangePurgesProjectedDataForBothHops() {
        val rt = AppModel(listOf(testHost())).runtimes.single()
        rt.grant = "full"
        rt.meshPeers = listOf(MeshPeerInfo("p", "peer", online = true, grant = "full"))
        rt.applySchedulesSnapshot(schedule(2))
        rt.applyPeerSchedulesSnapshot("p", schedule(2))
        rt.handleEvent(JSONValue.from(mapOf("channel" to "peer:grant:updated".json, "grant" to "readonly".json)), "p")
        assertEquals("readonly", rt.meshPeers.single().grant)
        assertNull(rt.peerSchedules["p"])
        assertNotNull(rt.schedulesSnapshot)
        rt.grant = "readonly"
        assertNull(rt.schedulesSnapshot)
    }

    @Test fun lateInitialScheduleSnapshotCannotReplaceANewerPush() {
        val rt = AppModel(listOf(testHost())).runtimes.single()
        rt.applySchedulesSnapshot(schedule(4))
        rt.applySchedulesSnapshot(schedule(0))
        assertEquals(4, rt.schedulesSnapshot?.revision)
    }

    @Test fun removalPurgesOfflineAttentionAndDeviceData() {
        val model = AppModel(listOf(testHost()))
        val rt = model.runtimes.single()
        rt.grant = "full"
        rt.sessions = listOf(digestRow("s"))
        rt.meshPeers = listOf(MeshPeerInfo("p", "peer", online = true))
        rt.botsSnapshot = BotsSnapshot(emptyList(), emptyList())
        rt.applySchedulesSnapshot(schedule(1).copy(counts = ScheduleCounts(1, 1, 0, 1)))
        assertEquals(1, model.totalScheduleAttentionCount)
        rt.connection.onRemoved!!.invoke()
        assertEquals(0, model.totalScheduleAttentionCount)
        assertTrue(rt.sessions.isEmpty())
        assertTrue(rt.meshPeers.isEmpty())
        assertNull(rt.botsSnapshot)
        assertNull(rt.schedulesSnapshot)
        assertEquals("readonly", rt.grant)
    }

    @Test fun lateMeshListCannotRestoreAPeerRemovedByPush() = withBridge({
        val list = request()
        assertEquals("mobile.peers.list", list["method"]?.string)
        json("""{"type":"event","event":{"channel":"peers:status","peers":[]}}""")
        json("""{"type":"response","id":${list["id"]?.int},"result":{"allowPeerMesh":true,"peers":[{"hostId":"old","name":"old","online":false}]}}""")
    }) { _, rt ->
        rt.refreshMeshPeers()
        assertTrue(rt.meshPeers.isEmpty())
    }

    @Test fun zeroTimeoutNeverEnqueuesAMutatingCall() = runTest {
        val dispatcher = RPCDispatcher()
        var sent = false
        assertFailsWith<RemoteError> { dispatcher.wait(1, RPCProjection.raw, 0.0) { sent = true } }
        assertFalse(sent)
        assertTrue(dispatcher.isEmpty)
    }

    @Test fun missingLanWelcomeFallsBackToRelayInTheSameGeneration() = runBlocking {
        TestBridge().use { server ->
            val conn = HostConnection(server.host.copy(relays = listOf(server.origin)), DeviceIdentity.loadOrCreate())
            val release = CompletableDeferred<Unit>()
            val peer = async(Dispatchers.IO) {
                server.accept { /* Drop after Noise, before welcome. */ }
                server.accept(relay = true) { welcome(); release.await() }
            }
            try {
                withContext(uiDispatcher) {
                    conn.start()
                    val generation = conn.generation
                    withTimeout(5000) { conn.stateFlow.first { it.isConnected } }
                    assertEquals(generation, conn.generation)
                    assertEquals(server.origin, conn.activeTransport?.relayOrigin)
                }
            } finally {
                release.complete(Unit)
                withContext(NonCancellable + uiDispatcher) { conn.suspend() }
            }
            peer.await()
        }
    }

    @Test fun discoveredImportNeverDefaultsToAllPlugins() = withBridge({
        reply("plugins.list", """{"plugins":[],"skills":[],"customPlugins":[],"mcpCatalog":[],"discoveredMcps":[{"id":"ext_a","name":"A"},{"id":"ext_b","name":"B"}]}""")
        val p = reply("plugins.importDiscovered", """{"importedCount":1}""")
        assertEquals(listOf("A".json), p["names"]?.array)
        assertNull(p["id"])
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        client.call<ManagedTools>("plugins.list")
        client.send("plugins.importDiscovered", mapOf("id" to "ext_a".json))
        assertFailsWith<RemoteError> { client.send("plugins.importDiscovered", mapOf("id" to "gone".json)) }
        assertFailsWith<RemoteError> { client.send("plugins.importDiscovered") }
    }

    @Test fun settingsUseDesktopFieldNamesAndPreserveNestedConfig() = withBridge({
        reply("workspace.instructions", """{"instructions":"existing"}""")
        assertEquals("new", reply("workspace.instructions", """{"instructions":"new"}""")["instructions"]?.string)
        reply("config.list", """{"global":{"proxy_enabled":false},"number":5}""")
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        val result = client.call<JSONValue>("workspace.instructions")
        assertEquals("existing", result["content"]?.string)
        assertEquals(result["content"], result["instructions"])
        client.send("workspace.instructions", mapOf("action" to "save".json, "content" to "new".json))
        val cfg = client.call<JSONValue>("config.list")
        assertEquals(false, cfg["global"]?.get("proxy_enabled")?.bool)
        assertEquals("false", cfg["values"]?.get("global.proxy_enabled")?.string)
        assertEquals("5", cfg["values"]?.get("number")?.string)
    }

    @Test fun managementWritesMatchTheDesktopAllowlist() = withBridge({
        for (method in listOf("projects.shareGit", "projects.shareExports")) {
            val p = reply(method)
            assertEquals("p", p["id"]?.string)
            assertNull(p["projectId"])
            assertEquals(true, p["enabled"]?.bool)
        }
        assertEquals("p", reply("projects.files")["projectId"]?.string)
        assertEquals("test", reply("mcp.add")["rawInput"]?.string)
        assertEquals("cat", reply("mcp.add")["catalogId"]?.string)
        assertEquals("id", reply("providers.test")["provider"]?.get("id")?.string)
        for (agent in listOf("codex", "claude-code")) {
            val p = reply("providers.connect")
            assertEquals(setOf("agentId", "provider", "expectedHostId"), p.`object`?.keys)
            val provider = assertNotNull(p["provider"])
            assertEquals("base", provider["base"]?.string)
            assertTrue(provider["key"] is JSONValue.Str)
            assertEquals(if (agent == "codex") "model" else null, provider["models"]?.string)
        }
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        for (method in listOf("projects.shareGit", "projects.shareExports", "projects.files"))
            client.send(method, mapOf("projectId" to "p".json, "enabled" to JSONValue.Bool(true)))
        client.send("mcp.add", mapOf("config" to "test".json))
        client.send("mcp.add", mapOf("catalogId" to "cat".json))
        client.send("providers.test", mapOf("agentId" to "codex".json, "id" to "id".json))
        for (agent in listOf("codex", "claude-code"))
            client.send("providers.connect", mapOf("agentId" to agent.json, "base" to "base".json,
                "model" to "model".json, "apiKey" to "".json))
    }

    @Test fun managementDoesNotReportRejectedActionsAsSuccessful() = withBridge({
        reply("marketplace.update", """{"ok":false}""")
        reply("browser.captureOneClick", """{"status":"pending"}""")
        reply("browser.captureOneClick", """{"status":"saved"}""")
        assertEquals("sub-testlogin", reply("browser.close")["sessionId"]?.string)
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        val window = LoginWindow("sub-testlogin", "test")
        ManageClient.loginWindows["hub"] = window
        val params = mapOf("sessionId" to window.sessionId.json, "platform" to window.platform.json)
        try {
            assertFailsWith<RemoteError> { client.send("marketplace.update", mapOf("id" to "a".json)) }
            assertFailsWith<RemoteError> { client.send("browser.captureOneClick", params) }
            assertEquals(window, ManageClient.loginWindows["hub"])
            client.send("browser.captureOneClick", params)
            assertNull(ManageClient.loginWindows["hub"])
        } finally { ManageClient.loginWindows.remove("hub") }
    }

    @Test fun browserWheelUsesDesktopDeltaAndIgnoresHorizontalOnlyMotion() = withBridge({
        val p = reply("remote.browser")
        assertEquals("scroll", p["action"]?.string)
        assertEquals(-23.5, p["delta"]?.double)
        assertNull(p["dy"])
        assertNull(p["dx"])
        assertEquals("key", reply("remote.browser")["action"]?.string)
    }) { model, _ ->
        val client = RemoteClient(model, "hub")
        val page = mapOf("id" to "page".json, "dx" to JSONValue.Number(9))
        client.send("remote.browser", "scroll", page + ("dy" to JSONValue.Number(-23.5)))
        client.send("remote.browser", "scroll", page + ("dy" to JSONValue.Number(0)))
        client.send("remote.browser", "key", mapOf("id" to "page".json, "key" to "Enter".json))
    }

    @Test fun browserInputWaitsForPreviousWriteWithoutBlockingFrameReads() = withBridge({
        val first = request()
        assertEquals("insert", first["params"]?.get("action")?.string)
        assertEquals("frame", reply("remote.browser")["action"]?.string)
        json("""{"type":"response","id":${first["id"]?.int},"result":{}}""")
        assertEquals("key", reply("remote.browser")["action"]?.string)
    }) { model, _ ->
        val client = RemoteClient(model, "hub")
        val page = mapOf("id" to "page".json)
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { client.send("remote.browser", "insert", page + ("text" to "demo".json)) }
            launch(start = CoroutineStart.UNDISPATCHED) { client.send("remote.browser", "key", page + ("key" to "Enter".json)) }
            client.call<JSONValue>("remote.browser", "frame", page)
        }
    }

    @Test fun anAssistantPushWinsOverAnOlderListResponse() = withBridge({
        val req = request()
        assertEquals("bots.list", req["method"]?.string)
        json("""{"type":"event","event":{"channel":"bots:updated","bots":[],"drafts":[],"pendingDraftCount":2}}""")
        json("""{"type":"response","id":${req["id"]?.int},"result":{"bots":[],"drafts":[],"pendingDraftCount":1}}""")
    }) { _, rt ->
        rt.refreshBots()
        assertEquals(2, rt.botsSnapshot?.pendingDraftCount)
    }

    @Test fun failedScheduleDeletionKeepsTheReceipt() = withBridge({
        reply("schedules.delete", """{"ok":false}""")
        reply("schedules.list", """{"settings":{"maxConcurrent":1,"pausedAll":false},"counts":{"total":0,"enabled":0,"running":0,"attention":0},"jobs":[]}""")
    }) { model, _ ->
        val receipt = AiScheduleReceipt("hub", "s", "j", "job", "daily", true, null, false, java.time.Instant.now())
        model.recentAiScheduleBySession = mapOf("hub:s" to receipt)
        assertFalse(model.deleteSchedule("hub", null, "j"))
        assertEquals(receipt, model.aiScheduleReceipt("hub", "s"))
    }

    @Test fun managementDeadlinesCoverTheBridgeAndRespectLongerRequests() {
        val client = ManageClient(AppModel(listOf(testHost())), "hub")
        assertEquals(185.0, client.timeoutFor("marketplace.install", 60.0))
        assertEquals(65.0, client.timeoutFor("usage.sessions", 35.0))
        assertEquals(45.0, client.timeoutFor("providers.connect", 35.0))
        assertEquals(240.0, client.timeoutFor("acp.installAgent", 240.0))
        assertEquals(0.0, client.timeoutFor("acp.installAgent", 0.0))
    }

    @Test fun peerReintroducedWithSameGrantCannotInheritAnOldScheduleReply() = withBridge({
        val req = request()
        assertEquals("mobile.peers.call", req["method"]?.string)
        assertEquals("schedules.list", req["params"]?.get("method")?.string)
        json("""{"type":"response","id":${req["id"]?.int},"result":{"settings":{"maxConcurrent":1,"pausedAll":false},"counts":{"total":0,"enabled":0,"running":0,"attention":0},"jobs":[]}}""")
    }) { _, rt ->
        val peer = MeshPeerInfo("p", "peer", online = true, grant = "full")
        rt.meshPeers = listOf(peer)
        coroutineScope {
            val old = async(start = CoroutineStart.UNDISPATCHED) { runCatching { rt.readSchedules("p") } }
            rt.meshPeers = emptyList()
            rt.meshPeers = listOf(peer)
            assertEquals("restricted", old.await().exceptionOrNull()?.remoteCode)
        }
        assertNull(rt.peerSchedules["p"])
    }

    @Test fun adjacentWheelMovesCoalesceUntilThePreviousWriteCompletes() = withBridge({
        val first = request()
        assertEquals("insert", first["params"]?.get("action")?.string)
        reply("remote.browser") // independent frame read
        json("""{"type":"response","id":${first["id"]?.int},"result":{}}""")
        assertEquals(7.0, reply("remote.browser")["delta"]?.double)
    }) { model, _ ->
        val client = RemoteClient(model, "hub")
        val page = mapOf("id" to "page".json)
        coroutineScope {
            launch(start = CoroutineStart.UNDISPATCHED) { client.send("remote.browser", "insert", page + ("text" to "demo".json)) }
            for (n in listOf(2, 5)) launch(start = CoroutineStart.UNDISPATCHED) {
                client.send("remote.browser", "scroll", page + ("dy" to JSONValue.Number(n)))
            }
            client.call<JSONValue>("remote.browser", "frame", page)
        }
    }

    @Test fun networkLossDoesNotRedialUntilThePathReturns() {
        val conn = HostConnection(testHost(), DeviceIdentity.loadOrCreate())
        conn.handleNetworkChanged(false, false)
        conn.start()
        conn.reconnectNow()
        conn.nudgeForLanDiscovery()
        assertEquals(0, conn.generation)
        conn.handleNetworkChanged(true, true)
        try { assertTrue(conn.generation > 0) } finally { conn.suspend() }
    }
}

internal fun withBridge(serve: suspend TestBridge.Peer.() -> Unit, check: suspend (AppModel, HostRuntime) -> Unit) = runBlocking {
    withTimeout(6000) {
        TestBridge().use { server ->
            val model = AppModel(listOf(server.host))
            val rt = model.runtimes.single()
            rt.connection.onConnected = null
            val release = CompletableDeferred<Unit>()
            val peer = async(Dispatchers.IO) { server.accept { welcome(); serve(); release.await() } }
            try {
                withContext(uiDispatcher) {
                    rt.connection.start()
                    rt.stateFlow.first { it.isConnected }
                    check(model, rt)
                }
            } finally {
                release.complete(Unit)
                withContext(NonCancellable + uiDispatcher) { rt.dispose() }
            }
            peer.await()
        }
    }
}

internal fun TestBridge.Peer.reply(method: String, body: String = "{}"): JSONValue {
    val req = request()
    assertEquals(method, req["method"]?.string)
    json("""{"type":"response","id":${req["id"]?.int},"result":$body}""")
    val params = assertNotNull(req["params"])
    assertEquals("hub", params["expectedHostId"]?.string)
    return params
}

internal fun createTestSymlink(link: java.nio.file.Path, target: java.nio.file.Path) {
    try {
        Files.createSymbolicLink(link, target)
    } catch (e: java.nio.file.FileSystemException) {
        val reason = e.reason.orEmpty()
        val missingPrivilege = System.getProperty("os.name").orEmpty().startsWith("Windows") &&
            (reason.contains("客户端没有所需的特权") || reason.contains("required privilege is not held", true))
        if (!missingPrivilege) throw e
        org.junit.Assume.assumeTrue("Windows 缺少 SeCreateSymbolicLinkPrivilege", false)
    }
}
