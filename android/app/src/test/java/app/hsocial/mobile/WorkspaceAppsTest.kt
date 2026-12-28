package app.hsocial.mobile

import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.ManagedMarket
import app.hsocial.mobile.core.WorkspaceAppAsset
import app.hsocial.mobile.core.WorkspaceAppAssetCache
import app.hsocial.mobile.core.WorkspaceAssetPolicy
import app.hsocial.mobile.core.RemoteError
import app.hsocial.mobile.core.WorkspaceAppHostProtocol
import kotlin.test.assertFailsWith
import app.hsocial.mobile.core.WorkspaceAppsListResponse
import app.hsocial.mobile.core.json
import app.hsocial.mobile.core.wireJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceAppsTest {
    @Test
    fun decodesWorkspaceAppsDescriptorAndMarket() {
        val listJson = """
            {
              "apps": [
                {
                  "id": "creator-studio",
                  "kind": "workspace-app",
                  "protocolVersion": "1",
                  "name": "自媒体工作台",
                  "version": "1.0.0",
                  "description": "多平台内容与评论数据看板",
                  "enabled": true,
                  "sidebar": { "label": "自媒体工作台", "icon": "sparkles", "order": 10 },
                  "ui": { "entry": "ui/index.html" },
                  "permissions": ["platforms.read", "storage.private", "agents.launch"]
                }
              ]
            }
        """.trimIndent()
        val list = wireJson.decodeFromString<WorkspaceAppsListResponse>(listJson)
        assertEquals(1, list.apps.size)
        val app = list.apps[0]
        assertEquals("creator-studio", app.id)
        assertEquals("自媒体工作台", app.displayName)
        assertTrue(app.hasUI)
        assertTrue(WorkspaceAppHostProtocol.hasPermission(app, "agents.launch"))
        assertFalse(WorkspaceAppHostProtocol.hasPermission(app, "schedules.manage"))

        val marketJson = """
            {
              "registryStatus": "connected",
              "platforms": [],
              "workspaceApps": [
                { "id": "creator-studio", "kind": "workspace-app", "name": "自媒体工作台", "installed": true, "enabled": true, "ui": { "entry": "ui/index.html" } }
              ]
            }
        """.trimIndent()
        val market = wireJson.decodeFromString<ManagedMarket>(marketJson)
        assertEquals(1, market.workspaceApps.size)
        assertTrue(market.workspaceApps[0].isWorkspaceApp)
        assertTrue(market.workspaceApps[0].hasUI)
    }

    @Test
    fun decodesLegacyMarketWithoutWorkspaceApps() {
        val legacy = """{"platforms":[{"id":"x","name":"X","installed":true}]}"""
        val market = wireJson.decodeFromString<ManagedMarket>(legacy)
        assertTrue(market.workspaceApps.isEmpty())
        assertEquals(1, market.platforms.size)
    }

    @Test
    fun validatesPluginRpcMessages() {
        val ok = WorkspaceAppHostProtocol.parsePluginRPC(
            """{"jsonrpc":"2.0","id":"req-1","method":"platforms.health","params":{"verifyOnline":false}}""",
        )
        assertNotNull(ok)
        assertEquals(JSONValue.Str("req-1"), ok?.id)
        assertEquals("platforms.health", ok?.method)
        assertEquals(JSONValue.Bool(false), ok?.params?.get("verifyOnline"))

        assertNull(WorkspaceAppHostProtocol.parsePluginRPC("""{"jsonrpc":"1.0","id":1,"method":"ui.toast"}"""))
        assertNull(WorkspaceAppHostProtocol.parsePluginRPC("""{"jsonrpc":"2.0","id":1,"method":"__proto__"}"""))
        assertNull(WorkspaceAppHostProtocol.parsePluginRPC("""{"jsonrpc":"2.0","id":1,"method":"ui.toast","params":[1,2]}"""))
    }

    @Test
    fun normalizesAssetPathsAndBlocksTraversal() {
        val entry = "ui/index.html"
        assertEquals(
            "ui/styles.css",
            WorkspaceAppHostProtocol.normalizeAssetPath("https", WorkspaceAppHostProtocol.VIRTUAL_HOST, "/creator-studio/ui/styles.css", "creator-studio", entry),
        )
        assertEquals(
            "ui/__hsocial_sdk__.js",
            WorkspaceAppHostProtocol.normalizeAssetPath("https", WorkspaceAppHostProtocol.VIRTUAL_HOST, "/creator-studio/ui/__hsocial_sdk__.js", "creator-studio", entry),
        )
        assertEquals(
            entry,
            WorkspaceAppHostProtocol.normalizeAssetPath("https", WorkspaceAppHostProtocol.VIRTUAL_HOST, "/creator-studio/", "creator-studio", entry),
        )
        assertNull(WorkspaceAppHostProtocol.normalizeAssetPath("https", WorkspaceAppHostProtocol.VIRTUAL_HOST, "/creator-studio/ui/../secret.json", "creator-studio", entry))
        assertNull(WorkspaceAppHostProtocol.normalizeAssetPath("https", WorkspaceAppHostProtocol.VIRTUAL_HOST, "/other/ui/index.html", "creator-studio", entry))
        assertNull(WorkspaceAppHostProtocol.normalizeAssetPath("https", "evil.example", "/creator-studio/ui/index.html", "creator-studio", entry))
    }

    @Test
    fun summarizesConfirmActions() {
        val s = WorkspaceAppHostProtocol.summarizeConfirmAction(
            method = "platforms.invoke",
            params = mapOf("platform" to "x".json, "resource" to "comment".json, "action" to "add".json),
        )
        assertEquals("执行平台写操作：x comment add", s)
    }

    @Test fun verifiesAssetsAndIsolatesForwardedVersions() {
        val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        val asset = WorkspaceAppAsset("app", "1", "index.html", "a.js", "text/javascript", "YWJj", 3, hash)
        fun verify(value: WorkspaceAppAsset) = WorkspaceAppHostProtocol.verifyAsset(value, "app", "1", "a.js")
        assertEquals("abc", verify(asset)?.decodeToString())
        for (bad in listOf(asset.copy(pluginId = "other"), asset.copy(version = "2"), asset.copy(path = "b.js"),
            asset.copy(base64 = "!!!!"), asset.copy(base64 = "YWJk"), asset.copy(byteLength = 2),
            asset.copy(byteLength = null), asset.copy(sha256 = null))) assertNull(verify(bad))
        val list = wireJson.decodeFromString<WorkspaceAppsListResponse>(
            """{"apps":[{"id":"app","name":"A","version":"1","enabled":true}]}"""
        )
        val policy = WorkspaceAssetPolicy()
        val args = mapOf("pluginId" to "app".json, "path" to "a.js".json)
        policy.check(list, "workspaceApps.list", emptyMap(), "hub")
        policy.check(asset, "workspaceApps.readAsset", args, "hub")
        assertFailsWith<RemoteError> { policy.check(asset.copy(base64 = "YWJk"), "workspaceApps.readAsset", args, "hub") }
        val peer = mapOf("hostId" to "peer".json, "method" to "workspaceApps.readAsset".json, "params" to JSONValue.Object(args))
        assertFailsWith<RemoteError> { policy.check(asset, "mobile.peers.call", peer, "hub") }
        policy.check(list, "mobile.peers.call", peer + ("method" to "workspaceApps.list".json), "hub")
        policy.check(asset, "mobile.peers.call", peer, "hub")
    }

    @Test fun accessLRUAndByteLimit() {
        val cache = WorkspaceAppAssetCache
        fun put(path: String, bytes: ByteArray) = cache.put("h", "app", "1", path, bytes, "text/plain")
        fun get(path: String) = cache.get("h", "app", "1", path)?.bytes
        val chunk = ByteArray(4 * 1024 * 1024)
        try {
            repeat(6) { put(it.toString(), chunk) }
            assertNotNull(get("0"))
            put("6", byteArrayOf(1))
            assertNull(get("1"))
            assertNotNull(get("0"))
            put("6", chunk)
            assertNotNull(get("2"))
            cache.invalidate("h", "app")
            assertNull(get("0"))
            repeat(96) { put(it.toString(), byteArrayOf(1)) }
            get("0")!![0] = 2
            put("96", byteArrayOf(1))
            assertNull(get("1"))
            assertEquals(1, get("0")!![0].toInt())
        } finally { cache.invalidate("h", "app") }
    }

    @Test fun bootstrapPreservesDoctypeAndDoesNotMatchHeader() {
        val inject = WorkspaceAppHostProtocol::injectNativeBootstrap
        assertTrue(inject("<header>text</header>").startsWith("<script>"))
        assertTrue(inject("<!DOCTYPE html><header>text</header>").startsWith("<!DOCTYPE html><script>"))
        assertTrue(inject("<html><HeAd lang='en'></head>").startsWith("<html><HeAd lang='en'><script>"))
    }
}
