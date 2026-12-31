package app.hsocial.mobile.core.sessions

import app.hsocial.mobile.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class DelegateSubAgentsResult(
    val created: List<SessionDetail>,
    val failedCount: Int,
    val firstError: String?,
    val cleanupFailedIds: List<String> = emptyList(),
) {
    val createdSessionIds get() = created.map { it.id }
}

internal typealias SessionCall = suspend (String, Map<String, JSONValue>) -> JSONValue

// A timed-out prompt may already be running. Re-read the child before any deletion.
private suspend fun rollbackChild(hostId: String, child: SessionDetail, call: SessionCall): Boolean =
    withContext(NonCancellable) {
        withTimeoutOrNull(12_000L) {
            try {
                val args = mapOf("expectedHostId" to hostId.json, "sessionId" to child.id.json)
                val result = call("acp.getSession", args)
                val current = result["session"] ?: return@withTimeoutOrNull false
                if (current == JSONValue.Null) return@withTimeoutOrNull true
                val entries = current["entries"]?.array ?: return@withTimeoutOrNull false
                val unchanged = current["id"]?.string == child.id && current["createdAt"]?.string == child.createdAt &&
                    current["parentSessionId"]?.string == child.parentSessionId
                val empty = entries.isEmpty() || entries.singleOrNull()?.get("kind")?.string == "error"
                if (!unchanged || !empty || result["running"]?.bool != false || current["pinned"]?.bool == true ||
                    current["archived"]?.bool == true || !current["queuedPrompts"]?.array.isNullOrEmpty()) return@withTimeoutOrNull false
                call("acp.deleteSession", args)["ok"]?.bool == true
            } catch (_: Exception) { false }
        } ?: false
    }

internal suspend fun dispatchSubAgents(
    hostId: String, parent: SessionDetail, copies: Int, agentId: String?, modelId: String?, effort: String?,
    delegateRole: String?, prompt: String, includeLastContext: Boolean, knownIds: Set<String>,
    ceiling: () -> PermissionMode, call: SessionCall,
): DelegateSubAgentsResult {
    val task = prompt.trim()
    require(task.isNotEmpty() && parent.id.isNotBlank()) { "请选择父会话并输入委派任务" }
    val count = copies.coerceIn(1, 3)
    val role = delegateRole?.trim()?.takeIf(String::isNotEmpty)
    val title = if (role == null) task.take(38) else "$role · ${task.take(26)}"
    val context = if (includeLastContext) parent.entries.lastOrNull {
        it.kind == EntryKind.assistant && it.localOnly != true && !it.text.isNullOrBlank()
    }?.text?.take(3200) else null
    val text = if (context == null) task else "$task\n\n---\n【来自上游会话「${parent.title}」的最新结论参考】\n$context"
    val created = mutableListOf<SessionDetail>()
    val protectedIds = (knownIds + parent.id).toMutableSet()
    val cleanupFailed = mutableListOf<String>()
    var firstError: String? = null
    repeat(count) { index ->
        var pending: SessionDetail? = null
        var failure = "无法创建子会话，请检查设备连接和权限"
        try {
            val suffix = if (count > 1) " #${index + 1}" else ""
            val permission = (parent.permissionMode ?: PermissionMode.readonly).capped(ceiling())
            val request = buildMap {
                put("expectedHostId", hostId.json)
                put("parentSessionId", parent.id.json)
                put("agentId", (agentId?.takeIf(String::isNotBlank) ?: parent.agentId).json)
                put("modelId", modelId.orEmpty().json)
                put("effort", effort.json)
                put("permissionMode", permission.rawValue.json)
                put("title", (title + suffix).json)
                if (role != null || count > 1) put("delegateRole", ((role ?: "副本") + suffix).json)
                parent.projectId?.let { put("projectId", it.json) }
                parent.mcpServerIds?.let { put("mcpServerIds", JSONValue.from(it)) }
                if (parent.origin == "schedule" || !parent.scheduleId.isNullOrBlank() ||
                    SessionDigest.hasScheduledTitlePrefix(parent.title)) {
                    put("origin", "schedule".json)
                    put("scheduleId", parent.scheduleId.json)
                    put("scheduleName", parent.scheduleName.json)
                    put("scheduleRunId", parent.scheduleRunId.json)
                } else put("origin", "delegate".json)
            }
            val child = checkNotNull(call("acp.createSession", request).decode<SessionResponse>().session)
            check(child.id.isNotBlank() && protectedIds.add(child.id) && child.entries.isEmpty() &&
                !child.pinned && !child.archived && child.queuedPrompts.isNullOrEmpty())
            pending = child
            failure = "主机未保留父会话关系，请更新主机后重试"
            check(child.parentSessionId == parent.id)
            failure = "子会话权限或设备授权已改变"
            val actual = child.permissionMode ?: permission
            check(actual.rank <= permission.rank && actual.rank <= ceiling().rank)
            failure = "子会话未能启动或已取消"
            val response = call("acp.prompt", PromptAttempt().prepare(mapOf(
                "expectedHostId" to hostId.json, "sessionId" to child.id.json,
                "text" to text.json, "permissionMode" to actual.rawValue.json,
            )))
            check(response["sessionId"]?.string == child.id && response["ok"]?.bool != false &&
                response["cancelled"]?.bool != true && response["running"]?.bool != false)
            pending = null
            created += child
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (firstError == null) firstError = failure
        } finally {
            pending?.let { if (!rollbackChild(hostId, it, call)) cleanupFailed += it.id }
        }
    }
    return DelegateSubAgentsResult(created, count - created.size, firstError, cleanupFailed)
}
