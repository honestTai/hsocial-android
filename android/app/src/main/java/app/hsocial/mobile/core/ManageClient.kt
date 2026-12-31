package app.hsocial.mobile.core

import androidx.compose.runtime.*
import app.hsocial.mobile.app.AppModel
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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
            "mcp.oauthBegin", "mcp.oauthFinish", "mcp.oauthCancel", "mcp.oauthSignOut",
            "mcp.setShare", "mcp.syncExport", "mcp.syncImport" -> 65.0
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

    private fun mcpEdit(instanceId: String, expectedRevision: Int? = null) = buildMap {
        put("instanceId", instanceId.json)
        put("clientRequestId", newClientRequestId().json)
        expectedRevision?.let { put("expectedRevision", JSONValue.Number(it)) }
    }

    suspend fun beginMcpOAuth(
        instanceId: String, expectedRevision: Int, redirectUri: String,
        clientId: String? = null, clientSecret: String? = null,
        clearCustomClient: Boolean? = null, force: Boolean? = null,
    ): McpV2OAuthStartResult = call("mcp.oauthBegin", mcpEdit(instanceId, expectedRevision) + buildMap {
        put("redirectUri", redirectUri.json)
        clientId?.let { put("clientId", it.json) }
        clientSecret?.let { put("clientSecret", it.json) }
        clearCustomClient?.let { put("clearCustomClient", JSONValue.Bool(it)) }
        force?.let { put("force", JSONValue.Bool(it)) }
    })

    suspend fun finishMcpOAuth(
        instanceId: String, expectedRevision: Int, flowId: String, state: String, code: String? = null,
    ): McpV2OAuthStatus? = call<JSONValue>("mcp.oauthFinish", mcpEdit(instanceId, expectedRevision) +
        mapOf("flowId" to flowId.json, "state" to state.json, "code" to code.json))["oauth"]?.decode<McpV2OAuthStatus?>()

    suspend fun cancelMcpOAuth(instanceId: String, flowId: String) =
        send("mcp.oauthCancel", mcpEdit(instanceId) + ("flowId" to flowId.json))

    suspend fun signOutMcpOAuth(instanceId: String, expectedRevision: Int) =
        send("mcp.oauthSignOut", mcpEdit(instanceId, expectedRevision))

    suspend fun setMcpShare(
        instanceId: String, expectedRevision: Int, shareWithOtherAgents: Boolean, shareWithAllAgents: Boolean = false,
    ) = send("mcp.setShare", mcpEdit(instanceId, expectedRevision) + mapOf(
        "shareWithOtherAgents" to JSONValue.Bool(shareWithOtherAgents),
        "shareWithAllAgents" to JSONValue.Bool(shareWithAllAgents),
    ))

    suspend fun syncMcp(
        instanceId: String, includePolicy: Boolean = true, includeDisabledTools: Boolean = true,
        targetHostIds: List<String>,
    ): List<McpV2SyncPeerResult> = coroutineScope {
        require(targetHostIds.isNotEmpty() && targetHostIds.all { it.isNotBlank() && it != hostId })
        val payload = try {
            val source = call<JSONValue>("mcp.syncExport", mapOf(
                "instanceId" to instanceId.json, "includePolicy" to JSONValue.Bool(includePolicy),
                "includeDisabledTools" to JSONValue.Bool(includeDisabledTools),
            ))
            projectMcpSync(source, includePolicy, includeDisabledTools)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { null }
        targetHostIds.distinct().map { id ->
            async {
                val peer = ManageClient(model, id)
                val route = peer.target
                val name = route?.name ?: id
                fun failed(reason: String, status: String = "error") =
                    McpV2SyncPeerResult(id, name, false, status, error = reason)
                when {
                    payload == null -> failed("来源配置无法读取或无法安全同步", "unsupported")
                    route == null || !route.usable || !route.online -> failed("目标设备离线")
                    !route.hasFullAccess -> failed("目标设备未授予完全访问权限")
                    else -> try {
                        val result = peer.call<JSONValue>("mcp.syncImport", mapOf(
                            "payload" to payload, "clientRequestId" to newClientRequestId().json,
                        ))
                        decodeMcpSyncResult(id, name, result)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) { failed("同步失败，请检查目标设备、权限与目录版本") }
                }
            }
        }.awaitAll()
    }

    suspend fun setGoogleServices(serviceIds: List<String>): ManagedGoogleEnvelope =
        call("google.setServices", mapOf("serviceIds" to JSONValue.from(serviceIds)))

    suspend fun beginGoogleOAuth(redirectUri: String, serviceIds: List<String>? = null): String =
        call<JSONValue>("google.begin", buildMap {
            put("redirectUri", redirectUri.json)
            serviceIds?.let { put("serviceIds", JSONValue.from(it)) }
        })["url"]?.string?.takeIf { it.startsWith("https://accounts.google.com/") }
            ?: throw RemoteError("invalid_result", "Google 授权地址无效")

    suspend fun finishGoogleOAuth(state: String, code: String?): ManagedGoogleEnvelope =
        call("google.finish", mapOf("state" to state.json, "code" to code.json))

    private fun providerParams(agentId: String, provider: Map<String, JSONValue>, apply: Boolean) =
        mapOf("agentId" to agentId.json, "provider" to JSONValue.Object(provider.filterKeys {
            it in setOf("id", "source", "name", "note", "web", "icon", "base", "key", "keyField", "protocol",
                "models", "modelList", "confirmKeyReuse", "confirmKeyReuseOrigin", "cloneFrom") || (apply && it == "env")
        }))

    suspend fun saveProvider(agentId: String, provider: Map<String, JSONValue>): ManagedProviders =
        call("providers.save", providerParams(agentId, provider, false))

    suspend fun applyProvider(agentId: String, provider: Map<String, JSONValue>): ManagedProviders =
        call("providers.apply", providerParams(agentId, provider, true))

    suspend fun syncProviderToAgents(
        agentId: String, id: String, targetAgentIds: List<String>, activate: Boolean = false,
    ): ManagedProviders = call("providers.syncAgents", mapOf(
        "agentId" to agentId.json, "id" to id.json, "targetAgentIds" to JSONValue.from(targetAgentIds),
        "activate" to JSONValue.Bool(activate),
    ))

    suspend fun moveProvider(agentId: String, id: String, delta: Int): ManagedProviders =
        call("providers.move", mapOf("agentId" to agentId.json, "id" to id.json, "delta" to JSONValue.Number(delta)))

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
