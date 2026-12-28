package app.hsocial.mobile.core

import android.net.Uri
import java.util.Base64
import kotlinx.serialization.Serializable
import java.security.MessageDigest

// MARK: - Workspace App Protocol Models (aligned 1:1 with desktop/bridge/workspace-app-manager.mjs & iOS WorkspaceApps.swift)

@Serializable
data class WorkspaceAppDescriptor(
    val id: String,
    val kind: String? = null,
    val protocolVersion: String? = null,
    val name: String,
    val enName: String? = null,
    val version: String,
    val minHostVersion: String? = null,
    val description: String? = null,
    val enDescription: String? = null,
    val author: String? = null,
    val enabled: Boolean = false,
    val installedAt: String? = null,
    val sidebar: Sidebar? = null,
    val ui: UI? = null,
    val provides: Provides? = null,
    val permissions: List<String> = emptyList(),
) {
    @Serializable
    data class Sidebar(
        val label: String,
        val enLabel: String? = null,
        val icon: String? = null,
        val order: Int? = null,
        val badgeKey: String? = null,
    )

    @Serializable
    data class UI(
        val entry: String,
    )

    @Serializable
    data class Provides(
        val platformsDir: String? = null,
        val platformIds: List<String>? = null,
        val skillsDir: String? = null,
    )

    val displayName: String
        get() = sidebar?.label?.takeIf { it.isNotBlank() } ?: name

    val hasUI: Boolean
        get() = !ui?.entry.isNullOrBlank()

    val sortOrder: Int
        get() = sidebar?.order ?: 100
}

@Serializable
data class WorkspaceAppsListResponse(
    val apps: List<WorkspaceAppDescriptor> = emptyList(),
)

@Serializable
data class WorkspaceAppAsset(
    val pluginId: String,
    val version: String,
    val entry: String,
    val path: String,
    val mimeType: String,
    val base64: String,
    val byteLength: Int? = null,
    val sha256: String? = null,
) {
    fun decodeBytes(): ByteArray? = runCatching {
        Base64.getDecoder().decode(base64)
    }.getOrNull()
}

data class ParsedPluginRPC(
    val id: JSONValue?,
    val method: String,
    val params: Map<String, JSONValue>,
)

object WorkspaceAppHostProtocol {
    const val VIRTUAL_HOST = "hsocial-app.internal"

    fun verifyAsset(asset: WorkspaceAppAsset, expectedPluginId: String, expectedVersion: String, expectedPath: String): ByteArray? {
        if (asset.pluginId != expectedPluginId || asset.version != expectedVersion || asset.path != expectedPath) return null
        val length = asset.byteLength ?: return null
        if (length !in 0..(4 * 1024 * 1024) || asset.base64.length != ((length + 2) / 3) * 4) return null
        val digest = asset.sha256?.takeIf { it.length == 64 } ?: return null
        val bytes = asset.decodeBytes()?.takeIf { it.size == length } ?: return null
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return bytes.takeIf { actual.equals(digest, ignoreCase = true) }
    }

    private val METHOD_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_.:-]*$")

    val hostUIMethods: Set<String> = setOf(
        "ui.setBadge",
        "ui.toast",
        "platforms.capture",
        "schedules.openInHost",
        "agents.launchSession",
    )

    val uiMethodPermissions: Map<String, String> = mapOf(
        "platforms.capture" to "browser.capture",
        "schedules.openInHost" to "schedules.manage",
        "agents.launchSession" to "agents.launch",
    )

    fun hasPermission(app: WorkspaceAppDescriptor, permission: String): Boolean =
        app.permissions.contains(permission)

    fun parsePluginRPC(rawJson: String): ParsedPluginRPC? {
        val value = runCatching { JSONValue.decodeFromByteArray(rawJson.encodeToByteArray()) }.getOrNull()
            ?: return null
        val obj = value.`object` ?: return null
        if (obj["jsonrpc"]?.string != "2.0") return null
        val method = obj["method"]?.string?.trim() ?: return null
        if (method.isEmpty() || method.length > 120 ||
            method == "__proto__" || method == "constructor" || method == "prototype" ||
            !METHOD_REGEX.matches(method)
        ) return null

        val rawId = obj["id"]
        val idValue = when (rawId) {
            null, JSONValue.Null -> null
            is JSONValue.Str, is JSONValue.Number -> rawId
            else -> return null
        }

        val params = when (val rawParams = obj["params"]) {
            null, JSONValue.Null -> emptyMap()
            is JSONValue.Object -> rawParams.values
            else -> return null
        }

        return ParsedPluginRPC(id = idValue, method = method, params = params)
    }

    fun entryUrl(pluginId: String, entry: String): String {
        val clean = entry.trimStart('/')
        return "https://$VIRTUAL_HOST/$pluginId/$clean"
    }

    /**
     * Resolve `https://hsocial-app.internal/<pluginId>/<relPath>` into a safe relative path,
     * rejecting traversal, foreign plugin IDs, or non-virtual hosts.
     */
    fun normalizeAssetPath(rawUrl: String, pluginId: String, entry: String): String? {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return null
        return normalizeAssetPath(uri.scheme, uri.host, uri.path, pluginId, entry)
    }

    fun normalizeAssetPath(
        scheme: String?,
        host: String?,
        rawPath: String?,
        pluginId: String,
        entry: String,
    ): String? {
        if (!scheme.equals("https", ignoreCase = true)) return null
        if (!host.equals(VIRTUAL_HOST, ignoreCase = true)) return null
        val trimmed = (rawPath ?: "").trimStart('/')
        val prefix = "$pluginId/"
        val rel = when {
            trimmed.equals(pluginId, ignoreCase = true) -> entry
            trimmed.startsWith(prefix, ignoreCase = true) -> trimmed.substring(prefix.length).ifEmpty { entry }
            else -> return null
        }
        if (rel.isEmpty() || rel.contains('\\') || rel.contains('\u0000') || rel.contains(':')) return null
        val segments = rel.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }

    fun summarizeConfirmAction(method: String, params: Map<String, JSONValue>): String {
        if (method == "platforms.invoke") {
            val parts = listOfNotNull(
                params["platform"]?.string?.takeIf { it.isNotBlank() } ?: "?",
                params["resource"]?.string?.takeIf { it.isNotBlank() },
                params["action"]?.string?.takeIf { it.isNotBlank() },
            )
            return "执行平台写操作：${parts.joinToString(" ")}"
        }
        return "执行操作：$method"
    }

    fun callTimeout(method: String): Double = when (method) {
        "platforms.invoke", "service.call" -> 95.0
        "platforms.health" -> 45.0
        else -> 35.0
    }

    fun injectNativeBootstrap(html: String): String {
        val snippet = """<script>(function(){if(typeof window.__hsocialNativePost!=='function'){window.__hsocialNativePost=function(j){try{window.__hsocialAndroid.postMessage(String(j));}catch(e){}};}})();</script>"""
        val tag = Regex("""<head(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<!doctype\s[^>]*>""", RegexOption.IGNORE_CASE).find(html)
        val offset = tag?.range?.last?.plus(1) ?: 0
        return html.substring(0, offset) + snippet + html.substring(offset)
    }

    fun themeTokens(isDark: Boolean): Map<String, JSONValue> = if (isDark) {
        mapOf(
            "--bg-canvas" to "#0E0E10".json,
            "--bg-sheet" to "#141416".json,
            "--bg-surface" to "#1C1C20".json,
            "--bg-sidebar" to "#141416".json,
            "--bg-subtle" to "#27272C".json,
            "--bg-hover" to "#2A2A30".json,
            "--bg-selected" to "#2E211B".json,
            "--bg-card-soft" to "#17171B".json,
            "--text-primary" to "#F4F4F6".json,
            "--text-secondary" to "#B4B5BC".json,
            "--text-tertiary" to "#878892".json,
            "--border-subtle" to "rgba(255,255,255,0.08)".json,
            "--border-default" to "rgba(255,255,255,0.13)".json,
            "--border-strong" to "rgba(255,255,255,0.22)".json,
            "--fox" to "#FA6E28".json,
            "--fox-soft" to "rgba(250,110,40,0.16)".json,
            "--fox-ink" to "#FF9866".json,
            "--fox-border" to "rgba(250,110,40,0.34)".json,
            "--accent" to "#5B9AFF".json,
            "--accent-soft" to "rgba(91,154,255,0.16)".json,
            "--success" to "#3FBF86".json,
            "--success-tint" to "#172B22".json,
            "--warning" to "#D9B463".json,
            "--warning-tint" to "#2D281C".json,
            "--danger" to "#E5605A".json,
            "--danger-tint" to "#2E1C1B".json,
        )
    } else {
        mapOf(
            "--bg-canvas" to "#F6F6F7".json,
            "--bg-sheet" to "#FFFFFF".json,
            "--bg-surface" to "#FFFFFF".json,
            "--bg-sidebar" to "#F6F6F7".json,
            "--bg-subtle" to "#ECEEF2".json,
            "--bg-hover" to "#F2F4F8".json,
            "--bg-selected" to "#FFF4EE".json,
            "--bg-card-soft" to "#FAFBFD".json,
            "--text-primary" to "#18181B".json,
            "--text-secondary" to "#52525B".json,
            "--text-tertiary" to "#71717A".json,
            "--border-subtle" to "rgba(0,0,0,0.07)".json,
            "--border-default" to "rgba(0,0,0,0.12)".json,
            "--border-strong" to "rgba(0,0,0,0.20)".json,
            "--fox" to "#F2581B".json,
            "--fox-soft" to "#FFF3EC".json,
            "--fox-ink" to "#C2410C".json,
            "--fox-border" to "#F9C7AE".json,
            "--accent" to "#2563EB".json,
            "--accent-soft" to "#EFF6FF".json,
            "--success" to "#16A34A".json,
            "--success-tint" to "#ECF8F2".json,
            "--warning" to "#B45309".json,
            "--warning-tint" to "#FEF3C7".json,
            "--danger" to "#DC2626".json,
            "--danger-tint" to "#FEE2E2".json,
        )
    }
}

/** Check both direct and peer replies against the descriptors received on this connection. */
@PublishedApi internal class WorkspaceAssetPolicy {
    private val versions = mutableMapOf<String, Map<String, String>>()

    @Synchronized
    fun check(result: Any?, method: String, params: Map<String, JSONValue>, hostId: String) {
        val forwarded = method == "mobile.peers.call"
        val target = if (forwarded) params["hostId"]?.string else hostId
        val action = if (forwarded) params["method"]?.string else method
        val args = if (forwarded) params["params"]?.`object` else params
        if (result is WorkspaceAppsListResponse && action == "workspaceApps.list" && target != null) {
            versions[target] = result.apps.filter { it.enabled }.associate { it.id to it.version }
        }
        if (result !is WorkspaceAppAsset) return
        val plugin = args?.get("pluginId")?.string
        val path = args?.get("path")?.string
        val version = versions[target]?.get(plugin)
        if (action != "workspaceApps.readAsset" || plugin == null || version == null || path == null ||
            WorkspaceAppHostProtocol.verifyAsset(result, plugin, version, path) == null
        ) throw RemoteError("invalid_asset", "插件资源校验失败，请刷新插件列表")
    }
}

object WorkspaceAppAssetCache {
    private data class Key(val hostId: String, val pluginId: String, val version: String, val path: String)
    data class Entry(val bytes: ByteArray, val mimeType: String)

    private const val MAX_ENTRIES = 96
    private const val MAX_BYTES = 24 * 1024 * 1024
    private val map = LinkedHashMap<Key, Entry>(32, 0.75f, true)
    private var totalBytes = 0

    @Synchronized
    fun get(hostId: String, pluginId: String, version: String, path: String): Entry? =
        map[Key(hostId, pluginId, version, path)]?.let { it.copy(bytes = it.bytes.copyOf()) }

    @Synchronized
    fun put(hostId: String, pluginId: String, version: String, path: String, bytes: ByteArray, mimeType: String) {
        if (bytes.size > MAX_BYTES) return
        val key = Key(hostId, pluginId, version, path)
        totalBytes -= map.remove(key)?.bytes?.size ?: 0
        val it = map.values.iterator()
        while (map.size >= MAX_ENTRIES || totalBytes + bytes.size > MAX_BYTES) {
            totalBytes -= it.next().bytes.size
            it.remove()
        }
        map[key] = Entry(bytes.copyOf(), mimeType)
        totalBytes += bytes.size
    }

    @Synchronized
    fun invalidate(hostId: String, pluginId: String) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val (key, entry) = it.next()
            if (key.hostId == hostId && key.pluginId == pluginId) {
                totalBytes -= entry.bytes.size
                it.remove()
            }
        }
    }
}
