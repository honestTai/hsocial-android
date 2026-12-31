package app.hsocial.mobile

import app.hsocial.mobile.core.*
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import kotlin.test.*
import kotlinx.coroutines.*
import org.junit.Test

class ManageV081Test {
    private fun json(raw: String) = wireJson.decodeFromString<JSONValue>(raw)

    @Test fun oldHostStillDecodes() {
        val snapshot = json("""{"items":[{"id":"old","name":"Old"}],"catalog":[{"id":"a","name":"A"}]}""")
            .decode<McpV2Snapshot>()
        assertNull(snapshot.categories)
        assertNull(snapshot.items.single().oauth)
        assertFalse(snapshot.items.single().actions.canOAuth)
        assertFalse(snapshot.items.single().needsAttention)
        assertEquals("instant", snapshot.catalog.single().authGroup)
        val old = json("""{"google":{"available":true,"connected":false,"services":[]}}""").decode<ManagedGoogleEnvelope>()
        assertNull(old.google.enabledServiceIds)
        assertNull(old.google.signingIn)
    }

    @Test fun oauthStateTakesPrecedenceOverStaleHealth() {
        val v = json("""{"categories":[{"id":"cat","name":"分类","enName":"Category","order":2}],
            "items":[{"id":"a","name":"A","authMode":"oauth","actions":{"canOAuth":true},
            "oauth":{"state":"signing_in","flowId":"f","supported":true},"health":{"status":"connected"}}]}""")
            .decode<McpV2Snapshot>()
        assertEquals(2, v.categories?.single()?.order)
        val item = v.items.single()
        assertTrue(item.actions.canOAuth && item.isSigningIn)
        assertEquals("f", item.oauth?.flowId)
        assertEquals("neutral", item.healthBadge().second)
        for (state in listOf("expired", "needs_auth")) {
            val stale = item.copy(oauth = McpV2OAuthStatus(state = state))
            assertTrue(stale.needsAttention)
            assertEquals("attention", stale.healthBadge().second)
            assertFalse(stale.copy(policy = stale.policy.copy(mode = "disabled")).needsAttention)
        }
    }

    @Test fun catalogClassificationMatchesDesktop() {
        val t = json("""{"id":"cat","name":"A","requiredEnvKeys":["KEY"],"authMode":"oauth","accessMode":"direct",
            "docsUrl":"https://docs.example.org","requiresCustomClient":true,"maintenanceStatus":"active"}""")
            .decode<McpV2Template>()
        assertTrue(t.requiresCustomClient == true)
        assertEquals("oauth", t.authGroup)
        assertEquals("api_key", t.copy(authMode = "none").authGroup)
        assertEquals("api_key", t.copy(authMode = "api_key", requiredEnvKeys = emptyList()).authGroup)
        assertEquals("instant", t.copy(authMode = null, requiredEnvKeys = emptyList()).authGroup)
    }

    @Test fun allGoogleServicesKeepEnabledSeparateFromGranted() {
        val ids = "gmail calendar drive docs sheets slides tasks people chat forms meet classroom youtube".split(' ')
        val services = ids.mapIndexed { i, id ->
            val group = if (i < 9) "workspace" else if (i == 12) "media" else "workspace_extra"
            val kind = if (i < 9) "mcp" else "rest"
            """{"id":"$id","name":"$id","enName":"$id","enDescription":"info","granted":true,"enabled":${i == 0},"kind":"$kind","group":"$group"}"""
        }
        val status = json("""{"google":{"available":true,"connected":true,"signingIn":false,
            "enabledServiceIds":["gmail"],"services":[${services.joinToString()}]}}""").decode<ManagedGoogleEnvelope>().google
        assertEquals(ids, status.services.map { it.id })
        assertEquals(status.enabledServiceIds, status.services.filter { it.enabled == true }.map { it.id })
        assertEquals(9, status.services.count { it.kind == "mcp" && it.group == "workspace" })
        assertEquals("media", status.services.last().group)
        assertEquals("rest", status.services.last().kind)
        assertEquals(13, status.services.count { it.granted })
    }

    @Test fun providerModelsPreserveLegacyMappingsAndLists() {
        val p = json("""{"id":"x","name":"X","protocol":"responses","source":"custom","keyField":"field",
            "modelList":["a","b","a","c","d"],"models":"a"}""").decode<ManagedProviders.Item>()
        assertEquals("responses", p.protocol)
        assertEquals("a · b · c +1", p.modelSummary)
        assertEquals("one · two", p.copy(modelList = null, models = json("""{"sonnet":"one","opus":"two"}""")).modelSummary)
        assertEquals("old", p.copy(modelList = null, models = "old".json).modelSummary)
    }

    @Test fun effortAliasesAndDescriptions() {
        assertEquals(listOf("auto", "low", "medium", "high", "xhigh", "max", "ultra", "persistent"), canonicalEffortOrder)
        assertEquals("持久深思 ∞", effortDisplay("persistent"))
        for (e in canonicalEffortOrder) assertNotEquals(e, effortDescription(e))
        assertEquals(effortDisplay("xhigh"), effortDisplay("EXTRA_HIGH"))
        assertEquals(effortDisplay("xhigh"), effortDisplay("extra"))
        assertEquals("future", effortDisplay("future"))
    }

    @Test fun rejectUnsafeIconAuthorities() {
        fun safe(value: String) = ManagedMarket.Item("x", name = "X", icon = value).safeIconUrl
        val url = "https://cdn.example.org/icon.png?v=2"
        assertEquals(url, safe(url))
        for (host in listOf("localhost", "127.0.0.1", "2130706433", "0x7f000001", "[::1]", "[::ffff:127.0.0.1]",
            "127.1", "192.168.0.1", "10.0.0.1.nip.io", "printer.local.", "dns.internal", "office.lan",
            "a@cdn.example.org", "bad%40name.example.org", "localhost:9090", "svc.home.arpa", "intranet"))
            assertNull(safe("https://$host/a"))
        assertNull(safe("http://cdn.example.org/a"))
        assertNull(safe("file:///etc/hosts"))
        assertNull(safe("https://cdn.example.org/i?access_%74oken=fixture"))
    }

    @Test fun callbackParserRejectsAmbiguousRequests() {
        val good = "GET /oauth/callback?state=t&code=a%2Bb HTTP/1.1\r\n"
        assertEquals("a+b", parseOAuthCallbackRequest(good, "/oauth/callback")?.code)
        assertNull(parseOAuthCallbackRequest(good, "/"))
        for (bad in listOf("POST /?state=t&code=x", "GET //evil/?state=t&code=x", "GET /?state=t&code=x&state=t",
            "GET /?code=x", "GET /?state=t&code=%00", "GET /?state=t&code=x&error=bad", "GET /?state=t",
            "GET /?state=t&code=x&%63ode=y", "GET /other?state=t&code=x"))
            assertNull(parseOAuthCallbackRequest("$bad HTTP/1.1", null))
    }

    private fun authorize(redirect: String) = "https://auth.example.org/login?state=bound&redirect_uri=" +
        URLEncoder.encode(redirect, "UTF-8") + "&code_challenge_method=S256&code_challenge=" + "A".repeat(43)

    @Test fun bindRequiresExactRedirectAndPkce() {
        OAuthLoopbackServer().use { loop ->
            val redirect = loop.start()
            val url = authorize(redirect)
            for (bad in listOf(authorize("$redirect/"), url.replace("S256", "plain"), url.dropLast(1),
                url.replace("bound", ""), url.replace("https:", "http:"), "$url&state=duplicate")) {
                val error = assertFailsWith<IllegalArgumentException> { loop.bindAuthorizationUrl(bad) }
                assertFalse(error.message.orEmpty().contains("bound"))
            }
        }
    }

    private fun get(uri: URI, query: String): String = Socket().use { socket ->
        socket.connect(InetSocketAddress(uri.host, uri.port), 2000)
        socket.soTimeout = 4000
        val path = uri.path.ifEmpty { "/" }
        socket.getOutputStream().write("GET $path?$query HTTP/1.1\r\nHost: ${uri.authority}\r\n\r\n".encodeToByteArray())
        socket.getInputStream().bufferedReader().readText()
    }

    @Test fun mcpLoopbackIgnoresWrongStateThenCloses() = runBlocking {
        OAuthLoopbackServer().use { loop ->
            val redirect = loop.start()
            assertTrue(redirect.matches(Regex("""http://127\.0\.0\.1:[1-9]\d{0,4}/oauth/callback""")))
            loop.bindAuthorizationUrl(authorize(redirect))
            val result = async(Dispatchers.IO) { loop.awaitCallback(5000) }
            assertTrue(get(URI(redirect), "state=wrong&code=discard").startsWith("HTTP/1.1 400"))
            val html = get(URI(redirect), "state=bound&code=fixture%2Bvalue")
            assertTrue(html.contains("200 OK") && html.contains("授权") && html.contains("Authorization"))
            assertFalse(html.contains("fixture") || html.contains("bound"))
            assertEquals("fixture+value", result.await().code)
            assertFalse(result.await().toString().contains("fixture"))
            assertFails { get(URI(redirect), "state=bound&code=other") }
        }
        Unit
    }

    @Test fun googleLoopbackDenialUsesRootWithoutTrailingSlash() = runBlocking {
        OAuthLoopbackServer().use { loop ->
            val redirect = loop.start("/")
            assertTrue(redirect.matches(Regex("""http://127\.0\.0\.1:\d{2,5}""")))
            loop.bindAuthorizationUrl(authorize(redirect))
            val result = async(Dispatchers.IO) { loop.awaitCallback(5000) }
            val html = get(URI(redirect), "state=bound&error=access_denied")
            assertTrue(html.contains("400 Bad Request"))
            assertFalse(html.contains("access_denied"))
            assertNull(result.await().code)
            assertEquals("access_denied", result.await().error)
        }
    }

    @Test fun listenerClosesOnTimeoutAndCancellation() = runBlocking {
        OAuthLoopbackServer().use { loop ->
            val uri = loop.start()
            loop.bindAuthorizationUrl(authorize(uri))
            assertFailsWith<SocketTimeoutException> { loop.awaitCallback(50) }
            assertFails { get(URI(uri), "state=bound&code=x") }
            val next = loop.start()
            loop.bindAuthorizationUrl(authorize(next))
            val waiter = launch { loop.awaitCallback() }
            delay(50)
            withTimeout(2000) { waiter.cancelAndJoin() }
            assertFails { get(URI(next), "state=bound&code=x") }
        }
        Unit
    }

    @Test fun syncRebuildsNestedPolicyAndRemovesCredentialValues() {
        val source = json("""{"command":"npx.cmd","args":["-y","@vendor/service"],"envKeys":["KEY"],"headerKeys":["X-Client"],
            "name":"MCP","env":{"KEY":"private-value"},"headers":{"X-Client":"private-value"},"oauth":{"state":"private-value"},
            "policy":{"agents":{"mode":"include","ids":["a"],"extra":"private-value"},"mode":"disabled",
            "disabledTools":["edit"],"unknown":"private-value"}}""")
        val clean = projectMcpSync(source)
        assertFalse(clean.toString().contains("private-value"))
        assertEquals("npx", clean["command"]?.string)
        assertEquals("KEY", clean["envKeys"]?.array?.single()?.string)
        assertEquals(setOf("disabledTools"), projectMcpSync(source, false)["policy"]?.`object`?.keys)
        assertEquals(setOf("mode", "agents"), projectMcpSync(source, true, false)["policy"]?.`object`?.keys)
        val catalog = projectMcpSync(json("""{"catalogId":"vendor/pkg","command":"sh","args":["-c"],"env":{"X":"bad"}}"""))
        assertEquals(setOf("policy", "catalogId"), catalog.values.keys)
    }

    @Test fun httpSyncKeepsOnlyTargetAndSafeFields() {
        val raw = json("""{"url":"https://service.example.org/mcp","name":"token fixture","description":"public",
            "authMode":"oauth","envKeys":[],"headerKeys":["Authorization"],"oauth":{"clientSecret":"fixture"}}""")
        val result = projectMcpSync(raw)
        assertEquals("https://service.example.org/mcp", result["url"]?.string)
        assertEquals("MCP", result["name"]?.string)
        assertEquals("public", result["description"]?.string)
        assertFalse(result.toString().contains("fixture"))
    }

    @Test fun credentialsEchoedInLabelsBlockSync() {
        val source = json("""{"url":"https://service.example.org/mcp","envKeys":["ID"],"headerKeys":[],
            "description":"public text repeated-value","env":{"ID":"repeated-value"}}""")
        assertFailsWith<IllegalArgumentException> { projectMcpSync(source) }
    }

    @Test fun unsupportedExportNeverReachesPeer() = withBridge({
        reply("mcp.syncExport", """{"url":"https://service.example.org/mcp?x=bad","envKeys":[],"headerKeys":[]}""")
    }) { model, rt ->
        rt.grant = "full"
        rt.allowPeerMesh = true
        rt.meshPeers = listOf(MeshPeerInfo("a", "A", online = true, grant = "full"))
        val result = ManageClient(model, "hub").syncMcp("x", targetHostIds = listOf("a"))
        assertEquals("unsupported", result.single().status)
    }

    @Test fun syncRejectsUnsafeArgumentsAndUrls() {
        for (field in listOf(""""url":"https://m.example.org/mcp?x=bad"""", """"url":"https://user@m.example.org/mcp"""",
            """"command":"sh","args":[]""", """"command":"npx","args":["--token"]""",
            """"command":"npx","args":["C:/private"]""", """"command":"npx","args":[{"extra":"bad"}]"""))
            assertFails { projectMcpSync(json("""{"envKeys":[],"headerKeys":[],$field}""")) }
    }

    @Test fun oauthAndShareUseRevisionAndFlow() = withBridge({
        val begin = reply("mcp.oauthBegin", """{"status":"redirect","flowId":"f","url":"https://a.example.org"}""")
        assertEquals(7, begin["expectedRevision"]?.int)
        assertTrue(begin["force"]?.bool == true)
        assertNull(begin["clientSecret"])
        val finish = reply("mcp.oauthFinish", """{"ok":true,"oauth":{"state":"connected"}}""")
        assertEquals("f", finish["flowId"]?.string)
        assertEquals(7, finish["expectedRevision"]?.int)
        assertEquals("f", reply("mcp.oauthCancel")["flowId"]?.string)
        assertEquals(7, reply("mcp.oauthSignOut")["expectedRevision"]?.int)
        val share = reply("mcp.setShare")
        assertEquals(false, share["shareWithAllAgents"]?.bool)
        assertEquals(true, share["shareWithOtherAgents"]?.bool)
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        assertEquals("f", client.beginMcpOAuth("a", 7, "http://127.0.0.1:12345/oauth/callback", force = true).flowId)
        assertEquals("connected", client.finishMcpOAuth("a", 7, "f", "test", "fixture")?.state)
        client.cancelMcpOAuth("a", "f")
        client.signOutMcpOAuth("a", 7)
        client.setMcpShare("a", 7, true)
    }

    @Test fun googleRpcDistinguishesMissingSelectionFromEmptySelection() = withBridge({
        val envelope = """{"google":{"available":true,"connected":false,"services":[]}}"""
        assertEquals("gmail", reply("google.setServices", envelope)["serviceIds"]?.array?.single()?.string)
        val url = """{"url":"https://accounts.google.com/o/oauth2/v2/auth"}"""
        assertNull(reply("google.begin", url)["serviceIds"])
        assertTrue(reply("google.begin", url)["serviceIds"]?.array?.isEmpty() == true)
        assertEquals(JSONValue.Null, reply("google.finish", envelope)["code"])
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        client.setGoogleServices(listOf("gmail"))
        client.beginGoogleOAuth("http://127.0.0.1:12345")
        client.beginGoogleOAuth("http://127.0.0.1:12345", emptyList())
        client.finishGoogleOAuth("state", null)
    }

    @Test fun providerRpcFiltersFields() = withBridge({
        val state = """{"agents":{},"savedId":"a"}"""
        val save = reply("providers.save", state)["provider"]
        assertEquals(setOf("name", "modelList"), save?.`object`?.keys)
        assertNotNull(reply("providers.apply", state)["provider"]?.get("env"))
        assertEquals(true, reply("providers.syncAgents", state)["activate"]?.bool)
        assertEquals(-1, reply("providers.move", state)["delta"]?.int)
    }) { model, _ ->
        val client = ManageClient(model, "hub")
        val p = mapOf("name" to "Test".json, "modelList" to JSONValue.from(listOf("m")),
            "env" to JSONValue.Object(emptyMap()), "other" to "x".json)
        assertEquals("a", client.saveProvider("codex", p).savedId)
        client.applyProvider("codex", p)
        client.syncProviderToAgents("codex", "a", listOf("gemini"), true)
        client.moveProvider("codex", "a", -1)
    }

    @Test fun syncImportsConcurrentlyInSelectionOrder() = withBridge({
        reply("mcp.syncExport", """{"catalogId":"pkg","policy":{},"extra":"blocked"}""")
        val requests = listOf(request(), request())
        for (r in requests.reversed()) {
            assertEquals("mobile.peers.call", r["method"]?.string)
            val p = assertNotNull(r["params"])
            assertEquals("mcp.syncImport", p["method"]?.string)
            val id = p["hostId"]?.string
            assertEquals(id, p["params"]?.get("expectedHostId")?.string)
            assertNull(p["params"]?.get("payload")?.get("extra"))
            json("""{"type":"response","id":${r["id"]?.int},"result":{"ok":true,"targetInstanceId":"$id","status":"synced"}}""")
        }
    }) { model, rt ->
        rt.grant = "full"
        rt.allowPeerMesh = true
        rt.meshPeers = listOf("b", "a").map { MeshPeerInfo(it, it, online = true, grant = "full") }
        val result = ManageClient(model, "hub").syncMcp("x", targetHostIds = listOf("a", "offline", "b", "a"))
        assertEquals(listOf("a", "offline", "b"), result.map { it.hostId })
        assertEquals(listOf(true, false, true), result.map { it.ok })
    }
}
