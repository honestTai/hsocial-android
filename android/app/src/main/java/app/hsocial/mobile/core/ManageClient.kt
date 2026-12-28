package app.hsocial.mobile.core

import androidx.compose.runtime.*
import app.hsocial.mobile.app.AppModel
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException

class ManageClient(val model: AppModel, val hostId: String) {
    companion object {
        val loginWindows = mutableStateMapOf<String, LoginWindow>()

        fun newClientRequestId(): String =
            "android-${UUID.randomUUID().toString().lowercase(Locale.ROOT)}"

        fun explain(error: Throwable) =
            if (
                error.remoteCode in setOf("unsupported", "METHOD_NOT_FOUND", "unknown_method") ||
                    error.message.orEmpty().contains("未知 Bridge 方法")
            )
                "电脑端版本不支持此操作，请更新后重试"
            else error.message ?: "请求失败"
    }

    var busy by mutableStateOf<String?>(null)
        private set

    val target
        get() = model.targetInfo(hostId, null)

    val canEdit
        get() = target?.let { it.usable && it.hasFullAccess } == true

    private var importable = emptyList<ManagedTools.Discovered>()

    // The desktop filters parameters before dispatch. In particular, omitting names
    // from importDiscovered would select *all* discovered servers.
    @PublishedApi
    internal fun wireParams(method: String, params: Map<String, JSONValue>): Map<String, JSONValue> {
        fun rename(old: String, new: String): Map<String, JSONValue> {
            val value = params[old] ?: return params
            return (params - old) + (new to (params[new] ?: value))
        }
        return when (method) {
            "plugins.importDiscovered" -> {
                val names = if ("names" in params) params["names"]?.array else {
                    val entry = importable.singleOrNull { it.id == params["id"]?.string }
                    entry?.let { listOf(it.name.json) }
                }
                if (names.isNullOrEmpty() || names.any { it !is JSONValue.Str || it.value.isBlank() })
                    throw RemoteError("invalid_params", "请刷新工具列表后重新选择要导入的 MCP")
                mapOf("names" to JSONValue.Array(names))
            }
            "mcp.add" -> rename("config", "rawInput")
            "projects.shareGit", "projects.shareExports" -> rename("projectId", "id")
            "workspace.instructions" -> {
                val wire = rename("content", "instructions")
                if (wire["action"]?.string == "save" && wire["instructions"] !is JSONValue.Str)
                    throw RemoteError("invalid_params", "缺少个人指令内容")
                wire
            }
            "providers.connect", "providers.test" -> {
                val provider = params["provider"] ?: JSONValue.Object(buildMap {
                    for (key in listOf("id", "name", "base", "protocol")) params[key]?.let { put(key, it) }
                    (params["key"] ?: params["apiKey"])?.let { put("key", it) }
                    if (method == "providers.connect" && params["agentId"]?.string != "claude-code")
                        (params["models"] ?: params["model"])?.let { put("models", it) }
                })
                params.filterKeys { it == "agentId" } + ("provider" to provider)
            }
            else -> params
        }
    }

    @PublishedApi
    internal fun timeoutFor(method: String, requested: Double): Double {
        if (requested <= 0) return requested
        val minimum = when (method) {
            "marketplace.install", "marketplace.update", "browser.captureOneClick",
            "acp.checkAgentUpdates", "acp.installAgent", "acp.updateAgent", "acp.oneClickSetup" -> 185.0
            "workspaceApps.call" -> 95.0
            "plugins.refresh", "mcp.check", "mcp.refresh", "mcp.runtime", "auth.status", "browser.launchSubAccount",
            "usage.summary", "usage.sessions", "doctor.run" -> 65.0
            "providers.connect", "google.finish" -> 45.0
            else -> 0.0
        }
        return maxOf(requested, minimum)
    }

    @PublishedApi
    internal fun adaptResult(method: String, result: Any?): Any? {
        if (result is ManagedTools && method in setOf("plugins.list", "plugins.refresh"))
            importable = result.importable
        if (result !is JSONValue.Object) return result
        return when (method) {
            "workspace.instructions" -> result["instructions"]?.let {
                JSONValue.Object(result.values + ("content" to it))
            } ?: result
            "config.list" -> {
                if (result["values"] is JSONValue.Object) return result
                val values = sortedMapOf<String, JSONValue>()
                fun flatten(key: String, v: JSONValue) {
                    if (v is JSONValue.Object) v.values.forEach { (k, item) -> flatten("$key.$k", item) }
                    else values[key] = v
                }
                result.values.forEach(::flatten)
                JSONValue.Object(result.values + ("values" to JSONValue.Object(values)))
            }
            else -> result
        }
    }

    suspend inline fun <reified T> call(
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 35.0,
    ): T {
        val route = target?.takeIf { it.usable } ?: throw RemoteError("offline", "电脑离线，重连后继续")
        val result =
            model.callTarget<T>(
                hostId,
                route.viaHostId,
                method,
                wireParams(method, params) + ("expectedHostId" to hostId.json),
                timeoutFor(method, timeout),
            )
        if (method == "browser.launchSubAccount" && result is LoginWindow)
            loginWindows[hostId] = result
        if (
            method == "browser.close" &&
                loginWindows[hostId]?.sessionId == params["sessionId"]?.string
        )
            loginWindows.remove(hostId)
        return adaptResult(method, result) as T
    }

    suspend fun send(
        method: String,
        params: Map<String, JSONValue> = emptyMap(),
        timeout: Double = 35.0,
    ) {
        val result = call<JSONValue>(method, params, timeout)
        when (method) {
            "browser.captureOneClick" -> {
                if (result["status"]?.string != "saved")
                    throw RemoteError("login", "尚未保存账号，请在电脑上完成登录后再试")
                val window = loginWindows[hostId] ?: return
                if (window.sessionId != params["sessionId"]?.string || window.platform != params["platform"]?.string) return
                try {
                    call<JSONValue>("browser.close", mapOf("sessionId" to window.sessionId.json))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Capture succeeded. Keep the matching window available for a close retry.
                }
            }
            "plugins.importDiscovered" -> if ((result["importedCount"]?.int ?: 0) <= 0)
                throw RemoteError("not_found", "未导入任何 MCP，请刷新工具列表")
            "marketplace.install", "marketplace.update", "marketplace.uninstall", "marketplace.togglePlatform" ->
                if (result["ok"]?.bool == false) throw RemoteError("failed", "电脑端未完成插件操作")
        }
    }

    suspend fun run(key: String, done: String? = null, work: suspend () -> Unit): Boolean {
        if (busy != null) return false
        busy = key
        return try {
            work()
            if (done != null) model.showToast("checkmark.circle.fill", done)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            model.showToast("exclamationmark.triangle.fill", explain(e), true)
            false
        } finally {
            busy = null
        }
    }
}
