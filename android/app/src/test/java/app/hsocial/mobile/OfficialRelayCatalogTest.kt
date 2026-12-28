package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.relay.OfficialRelayCatalogClient
import app.hsocial.mobile.core.relay.uiDispatcher
import app.hsocial.mobile.core.relay.RelaySelector
import app.hsocial.mobile.core.relay.TransportKind
import app.hsocial.mobile.core.relay.RelayRound
import app.hsocial.mobile.core.store.PairingLink
import app.hsocial.mobile.core.store.ShortPairingCode
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfficialRelayCatalogTest {
    private val row = """
        {"id":"hk","name":"香港免费节点 01","enName":"HK 01","region":"HK","countryCode":"HK",
         "url":"https://HK.example/","tier":"free","providerName":"hsocial","authMode":"ticket",
         "status":"active","isDefault":true,"priority":10,"maxHosts":500,"note":"","enNote":"",
         "liveHosts":50,"loadPercent":10,"loadLevel":"low","healthStatus":"online","liveTunnels":9}
    """
    private val catalog = """
        {"ok":true,"schemaVersion":1,"relays":[$row,
        ${row.replace("HK.example", "bad.example/path")},
        ${row.replace("https://", "http://")},
        ${row.replace("hk", "sg").replace("HK.example", "sg.example")},
        ${row.replace("hk", "jp").replace("HK.example", "jp.example").replace("active", "draining")}]}
    """
    private val prefs = mutableMapOf<String, String>()

    @Test fun freeRelayIsTerminal() {
        assertEquals(setOf(
            "replaced", "kicked", "stopped", "remote_disabled", "free_relay_desktop_disabled", "host_blocked",
            "restricted", "unsupported", "screen_permission", "input_permission", "encoder", "no_display",
            "invalid_target", "NOT_FOUND", "busy", "viewer_limit", "METHOD_NOT_FOUND", "unknown_method"
        ), RemoteDesktopStream.terminalCodes)
        val stream = RemoteDesktopStream()
        fun ended(code: String) {
            val frame = byteArrayOf(2) + """{"type":"ended","code":"$code"}""".encodeToByteArray()
            stream.receiveControl(checkNotNull(DesktopVideoPacket.control(frame)))
        }
        ended("free_relay_desktop_disabled")
        assertEquals(RemoteDesktopStream.Phase.Ended(freeRelayDesktopDisabledMessage), stream.phase)
        ended("stopped")
        assertEquals(RemoteDesktopStream.Phase.Ended(freeRelayDesktopDisabledMessage), stream.phase)
    }

    @Test fun desktopStatusFromOldAndNewHosts() {
        fun desktop(json: String) = checkNotNull(wireJson.decodeFromString<RemoteStatus>(json).desktop)
        val legacy = desktop("""{"allowed":true,"desktop":{"supported":true}}""")
        assertNull(legacy.blockedByFreeRelay)
        assertNull(legacy.blockedReason)
        val blocked = desktop(
            """{"allowed":true,"desktop":{"supported":true,"blockedByFreeRelay":true,"blockedReason":"$freeRelayDesktopDisabledMessage"}}"""
        )
        assertTrue(blocked.supported)
        assertEquals(true, blocked.blockedByFreeRelay)
        assertEquals(freeRelayDesktopDisabledMessage, blocked.blockedReason)
    }

    private fun withDesktopBridge(
        relay: Boolean,
        respond: TestBridge.Peer.(JSONValue) -> Unit,
        check: suspend (AppModel, String) -> Unit,
    ) = runBlocking {
        withTimeout(8000) {
            TestBridge().use { server ->
                val client = OfficialRelayCatalogClient(prefs::get, prefs::set, testHttp { 503 to "" }) { 0L }
                val host = server.host.copy(
                    addresses = if (relay) emptyList() else server.host.addresses,
                    relays = listOf(server.origin),
                )
                val model = AppModel(listOf(host), relayCatalog = client)
                val hub = model.runtimes.single()
                hub.connection.onConnected = null
                val release = CompletableDeferred<Unit>()
                val peer = async(Dispatchers.IO) {
                    server.accept(relay = relay) {
                        welcome()
                        val open = request()
                        assertEquals("remote.desktop", open["method"]?.string)
                        assertEquals("open", open["params"]?.get("action")?.string)
                        respond(open)
                        release.await()
                    }
                }
                try {
                    withContext(uiDispatcher) {
                        hub.connection.start()
                        hub.stateFlow.first { it.isConnected }
                        check(model, server.origin)
                    }
                } finally {
                    release.complete(Unit)
                    withContext(NonCancellable + uiDispatcher) { hub.dispose() }
                }
                peer.await()
            }
        }
    }

    // Model a loopback relay via the cache so the production HTTPS filter stays intact.
    private suspend fun AppModel.cacheRelay(origin: String, allowed: Boolean) {
        val entry = JSONObject(row).put("url", origin).put("allowRemoteDesktop", allowed)
        prefs["catalog"] = """{"timestamp":0,"value":[$entry]}"""
        refreshOfficialRelays().join()
        assertEquals(allowed, officialRelayInfo(origin)?.allowRemoteDesktop)
    }

    @Test fun liveRelayRTTAndOfflinePeerLabelsFollowCurrentRoute() = withDesktopBridge(relay = true, respond = { open ->
        json("""{"type":"error","id":${open["id"]?.int},"error":{"code":"remote_disabled","message":"已关闭"}}""")
    }) { model, origin ->
        val hub = model.runtimes.single()
        model.cacheRelay(origin, allowed = true)
        assertEquals("官方免费", model.targetInfo("hub")?.transportLabel)
        hub.allowPeerMesh = true
        hub.meshPeers = listOf(MeshPeerInfo("peer", "Peer", online = false, transport = "lan", latencyMs = 12.0))
        val peer = checkNotNull(model.targetInfo("peer"))
        assertEquals("离线", peer.transportLabel)
        assertNull(peer.latencyMs)
        model.controlTargetsFlow.first { targets -> targets.any { it.hostId == "hub" && it.latencyMs != null } }
        model.probeOfficialRelays().join()
        assertEquals(hub.connection.latencyMs, model.officialRelays.value.single().measuredLatencyMs)
        RemoteDesktopStream().run(RemoteClient(model, "hub"))
    }

    @Test fun desktopPolicyFollowsActiveRouteAndHub() = withDesktopBridge(relay = true, respond = { open ->
        json("""{"type":"error","id":${open["id"]?.int},"error":{"code":"free_relay_desktop_disabled","message":"桌面已禁用"}}""")
    }) { model, origin ->
        val hub = model.runtimes.single()
        assertEquals(origin, hub.connection.activeTransport?.relayOrigin)
        assertFalse(model.isRemoteDesktopBlockedByFreeRelay("hub"))
        model.cacheRelay(origin, allowed = false)
        hub.allowPeerMesh = true
        hub.meshPeers = listOf(MeshPeerInfo("peer", "Peer", online = true))
        assertEquals("hub", model.targetInfo("peer")?.viaHostId)
        assertTrue(model.isRemoteDesktopBlockedByFreeRelay("hub"))
        assertTrue(model.isRemoteDesktopBlockedByFreeRelay("peer"))
        assertFalse(model.isRemoteDesktopBlockedByFreeRelay("unknown"))
        val stream = RemoteDesktopStream()
        stream.run(RemoteClient(model, "peer"))
        assertEquals(RemoteDesktopStream.Phase.Ended(freeRelayDesktopDisabledMessage), stream.phase)

        hub.host = hub.host.copy(customRelayOrigin = "$origin/")
        assertFalse(model.isRemoteDesktopBlockedByFreeRelay("peer"))
        hub.host = hub.host.copy(customRelayOrigin = "https://private.example")
        assertTrue(model.isRemoteDesktopBlockedByFreeRelay("hub"))
        model.cacheRelay(origin, allowed = true)
        assertFalse(model.isRemoteDesktopBlockedByFreeRelay("hub"))
        stream.run(RemoteClient(model, "hub"))
        assertEquals(RemoteDesktopStream.Phase.Ended("桌面已禁用"), stream.phase)
    }

    @Test fun lanAllowsDesktopButServerEndedFrameStopsRetries() = withDesktopBridge(relay = false, respond = { open ->
        val id = checkNotNull(open["params"]?.get("streamId")?.int).toUInt()
        json("""{"type":"response","id":${open["id"]?.int},"result":{}}""")
        sendBytes(id, byteArrayOf(2) + """{"type":"ended","code":"free_relay_desktop_disabled"}""".encodeToByteArray())
    }) { model, origin ->
        model.cacheRelay(origin, allowed = false)
        assertEquals(true, model.runtimes.single().connection.activeTransport?.isLan)
        assertFalse(model.isRemoteDesktopBlockedByFreeRelay("hub"))
        val stream = RemoteDesktopStream()
        stream.run(RemoteClient(model, "hub"))
        assertEquals(RemoteDesktopStream.Phase.Ended(freeRelayDesktopDisabledMessage), stream.phase)
    }

    @Test fun catalogAndPrivateFirstDiscovery() {
        val relays = OfficialRelayCatalogClient.decodeCatalog(catalog)
        assertEquals(listOf("hk", "sg", "jp"), relays.map { it.id })
        assertEquals(10, relays.first().loadPercent)
        assertEquals(0L, relays.first().maxBpsPerHost)
        assertFalse(relays.first().allowRemoteDesktop)
        val enabled = JSONObject(row).put("maxBpsPerHost", 123456).put("allowRemoteDesktop", true)
        val relay = OfficialRelayCatalogClient.decodeCatalog("""{"ok":true,"relays":[$enabled]}""").single()
        assertEquals(123456L, relay.maxBpsPerHost)
        assertTrue(relay.allowRemoteDesktop)
        assertEquals("香港免费节点 01", relays.first().name)
        assertNull(relays.first().measuredLatencyMs)
        val routes = ShortPairingCode.Routes(
            listOf("https://Mine.example/", "https://mine.example", "https://jp.example", "https://hk.example"), relays,
        )
        assertEquals(listOf("https://mine.example", "https://hk.example", "https://sg.example"), routes.candidates)
        assertEquals(listOf("https://mine.example"), routes.attempts("https://mine.example"))
        assertEquals(routes.candidates, routes.attempts(""))
        assertTrue(routes.attempts("https://jp.example").isEmpty())
    }

    @Test fun sparseCatalogPartialDecodeAndPrivatePriority() {
        val body = """{"ok":true,"relays":[null,42,{"id":"broken"},{"url":"https://bad.example"},{"id":"hk","status":"active","url":"https://hk.example","maxBpsPerHost":4294967296}]}"""
        val relays = OfficialRelayCatalogClient.decodeCatalog(body)
        assertEquals("hk", relays.single().name)
        assertEquals("unknown", relays.single().loadLevel)
        assertEquals(4_294_967_296L, relays.single().maxBpsPerHost)
        val official = ShortPairingCode.Routes(emptyList(), relays).catalog
        val free = "https://hk.example"
        val fast = "https://a.example"
        val slow = "https://b.example"
        val times = mapOf(free to 1, slow to 95, fast to 50)
        val candidates = listOf(free, slow, fast)
        assertEquals(listOf(fast, slow, free), RelaySelector.rank(candidates, times, official))
        assertEquals(listOf(slow, fast, free), RelayRound(candidates, times, fast, official).remaining)
    }

    @Test fun customCodeNeverFallsBackToCatalog() = runBlocking {
        val relays = OfficialRelayCatalogClient.decodeCatalog(catalog)
        val previous = ShortPairingCode.routes
        try {
            ShortPairingCode.routes = { ShortPairingCode.Routes(emptyList(), relays) }
            val attempts = mutableListOf<String>()
            val http = testHttp { req -> attempts.add(req.url.host); 404 to "" }
            for (origin in listOf("https://mine.example", "https://hk.example", "https://sg.example")) {
                val failure = runCatching { ShortPairingCode.redeem("K7M9-P4X2", origin, http) }.exceptionOrNull()
                assertTrue(failure is ShortPairingCode.RedeemError)
            }
            assertEquals(listOf("mine.example"), attempts)
        } finally { ShortPairingCode.routes = previous }
    }

    @Test fun installHashPersistsAndUsesFirstTwelveBytes() {
        fun newClient() = OfficialRelayCatalogClient(prefs::get, prefs::set)
        val hash = newClient().installHash
        assertTrue(hash.matches(Regex("[0-9a-f]{24}")))
        assertEquals(hash, newClient().installHash)
        prefs["hsocial.anonymous.install_id"] = "123e4567-e89b-42d3-a456-426614174000"
        assertEquals("320159ebe3219112484baaa0", newClient().installHash)
    }

    @Test fun headersIndependentCachesAndSilentFallback() = runBlocking {
        var now = 0L
        var calls = 0
        var offline = false
        val requests = mutableListOf<okhttp3.Request>()
        val http = testHttp { req ->
            calls++
            requests.add(req)
            when {
                offline -> 503 to ""
                req.url.encodedPath == "/api/public/github" -> 200 to """{"ok":true,"data":{"stars":0}}"""
                else -> 200 to catalog
            }
        }
        val client = OfficialRelayCatalogClient(prefs::get, prefs::set, http) { now }
        val relays = client.fetchCatalog(relayMode = "mixed")
        assertEquals(3, relays.size)
        assertEquals(0, client.fetchGithubStarCount())
        val first = requests.first()
        assertEquals("GET", first.method)
        assertEquals("https://hsocial.app/api/relays/catalog", first.url.toString())
        assertEquals(client.installHash, first.header("X-Hsocial-Install"))
        assertEquals("android", first.header("X-Hsocial-Platform"))
        assertEquals(BuildConfig.VERSION_NAME, first.header("X-Hsocial-Version"))
        assertEquals("mixed", first.header("X-Hsocial-Relay-Mode"))
        assertNull(requests.last().header("X-Hsocial-Install"))
        now += 21_599_000
        assertEquals(relays, client.fetchCatalog(relayMode = "mixed"))
        assertEquals(0, client.fetchGithubStarCount())
        assertEquals(2, calls)
        offline = true
        assertEquals(relays, client.fetchCatalog(force = true, relayMode = "mixed"))
        now += 1000
        assertEquals(relays, client.fetchCatalog(relayMode = "mixed"))
        assertEquals(0, client.fetchGithubStarCount())
        assertEquals(5, calls)
    }

    @Test fun coldStartFailureAndModelRefresh() = runBlocking {
        var reply = 404 to ""
        val http = testHttp { reply }
        val client = OfficialRelayCatalogClient(prefs::get, prefs::set, http)
        val model = AppModel(relayCatalog = client)
        model.refreshOfficialRelays().join()
        model.refreshGithubStarCount().join()
        assertTrue(model.officialRelays.value.isEmpty())
        assertNull(model.githubStarCount.value)
        assertNull(model.toast)
        assertFalse(model.isRefreshingOfficialRelays.value)
        reply = 200 to catalog
        model.refreshOfficialRelays().join()
        reply = 200 to """{"ok":true,"data":{"stars":42}}"""
        model.refreshGithubStarCount().join()
        assertEquals("香港免费节点 01" to true, model.relayLabel("https://HK.example/"))
        assertEquals("hk", model.officialRelayInfo(" https://HK.example/ ")?.id)
        assertNull(model.officialRelayInfo("https://hk.example/path"))
        assertEquals("自建中继" to false, model.relayLabel("https://private.example"))
        assertNull(model.relayLabel(""))
        assertEquals(42, model.githubStarCount.value)
        val restored = AppModel(relayCatalog = client)
        assertEquals(model.officialRelays.value, restored.officialRelays.value)
        assertEquals(42, restored.githubStarCount.value)
        reply = 200 to """{"ok":false,"relays":[]}"""
        model.refreshOfficialRelays(force = true).join()
        assertEquals(3, model.officialRelays.value.size)
        reply = 200 to """{"ok":true,"relays":[]}"""
        model.refreshOfficialRelays(force = true).join()
        assertTrue(model.officialRelays.value.isEmpty())
    }

    @Test fun officialRelayNeverBecomesPrivateInput() {
        val relays = OfficialRelayCatalogClient.decodeCatalog(catalog)
        val previous = ShortPairingCode.routes
        val saved = ShortPairingCode.savedPrivateRelay()
        try {
            ShortPairingCode.routes = null
            ShortPairingCode.saveDefaultRelay("https://JP.example/")
            ShortPairingCode.routes = { ShortPairingCode.Routes(emptyList(), relays) }
            assertEquals("", ShortPairingCode.savedPrivateRelay())
            assertEquals("官方免费中继", RelaySelector.displayName("https://HK.example/"))
            assertEquals("官方免费中继", TransportKind.Relay("https://HK.example:443/").routeLabel)
            assertFalse(ShortPairingCode.isOfficialRelay("https://hk.example:8443"))
            assertEquals("官方免费中继", RelaySelector.displayName("https://relay.hsocial.app"))
            assertEquals("https://mine.example", ShortPairingCode.saveDefaultRelay("https://Mine.example/"))
            assertNull(ShortPairingCode.saveDefaultRelay("https://hk.example"))
            assertEquals("https://mine.example", ShortPairingCode.savedPrivateRelay())
        } finally {
            ShortPairingCode.routes = previous
            ShortPairingCode.saveDefaultRelay(saved)
        }
    }

    @Test fun probesKeepOrderAndNeverSendInstallHeader() = runBlocking {
        val relays = OfficialRelayCatalogClient.decodeCatalog(catalog)
        val requests = java.util.concurrent.ConcurrentLinkedQueue<okhttp3.Request>()
        val http = testHttp { req ->
            requests.add(req)
            (if (req.url.host == "hk.example") 200 else 503) to "{}"
        }
        val measured = OfficialRelayCatalogClient(prefs::get, prefs::set, http).measureLatencies(relays)
        assertEquals(relays.map { it.id }, measured.map { it.id })
        assertEquals(1, measured.count { it.measuredLatencyMs != null })
        assertNotNull(measured.first().measuredLatencyMs)
        assertEquals(4, requests.size)
        assertEquals(listOf("/healthz", "/v1/ping"), requests.filter { it.url.host == "hk.example" }.map { it.url.encodedPath })
        assertTrue(requests.all { it.header("X-Hsocial-Install") == null })
    }

    @Test fun warmPingFailureFallsBackToHealthAndSkipsLiveNodes() = runBlocking {
        val paths = mutableListOf<String>()
        val http = testHttp { req ->
            paths.add(req.url.host + req.url.encodedPath)
            (if (req.url.encodedPath == "/healthz") 200 else 503) to ""
        }
        val client = OfficialRelayCatalogClient(prefs::get, prefs::set, http)
        val relays = OfficialRelayCatalogClient.decodeCatalog(catalog).take(2)
        val measured = client.measureLatencies(relays, mapOf("https://hk.example" to 43))
        assertEquals(listOf("sg.example/healthz", "sg.example/v1/ping"), paths)
        assertEquals(43, measured.first().measuredLatencyMs)
        assertNotNull(measured.last().measuredLatencyMs)
    }

    @Test fun freshInstallRedeemsOnSecondActiveRelay() = runBlocking {
        val relays = OfficialRelayCatalogClient.decodeCatalog(catalog)
        val previous = ShortPairingCode.routes
        try {
            ShortPairingCode.routes = { ShortPairingCode.Routes(emptyList(), relays) }
            val origin = ShortPairingCode.savedDefaultRelay()
            assertEquals("https://hk.example", origin)
            val file = checkNotNull(javaClass.getResourceAsStream("/interop-vectors.json"))
            val link = JSONObject(file.bufferedReader().use { it.readText() }).getString("linkV2Both")
            val attempts = mutableListOf<String>()
            val http = testHttp { req ->
                attempts.add(req.url.host)
                if (req.url.host == "sg.example") 200 to """{"link":"$link"}""" else 404 to ""
            }
            assertEquals(PairingLink.parse(link), ShortPairingCode.redeem("K7M9-P4X2", origin, http))
            assertEquals(listOf("hk.example", "sg.example"), attempts)
        } finally {
            ShortPairingCode.routes = previous
        }
    }
}
