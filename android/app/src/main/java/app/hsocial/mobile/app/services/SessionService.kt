package app.hsocial.mobile.app.services

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import java.time.Instant
import kotlinx.coroutines.CancellationException

internal suspend fun <T> AppModel.withFeedback(work: suspend () -> T): T? =
    try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        showToast("exclamationmark.triangle.fill", e.message ?: "请求失败", true)
        null
    }

interface SessionService {
    val model: AppModel

    suspend fun loadSession(hostId: String, viaHostId: String? = null, sessionId: String) {
        if (viaHostId == null) model.runtime(hostId)?.loadSession(sessionId)
        else model.runtime(viaHostId)?.loadPeerSession(hostId, sessionId)
    }

    fun parentSession(hostId: String, viaHostId: String?, parentId: String?) =
        parentId?.takeIf { it.isNotEmpty() }?.let { model.sessionDigest(hostId, viaHostId, it) }

    fun childSessions(hostId: String, viaHostId: String?, parentId: String) =
        model
            .sessions(hostId, viaHostId)
            .filter { it.parentSessionId == parentId }
            .sortedWith(
                compareBy<SessionDigest> { if (it.needsYou) 0 else if (it.running) 1 else 2 }
                    .thenByDescending { it.updatedAt }
            )

    private fun args(hostId: String, sid: String) =
        mapOf("expectedHostId" to hostId.json, "sessionId" to sid.json)

    suspend fun cancelWatch(hostId: String, viaHostId: String? = null, sessionId: String) {
        model.withFeedback {
            model.callTargetRaw(hostId, viaHostId, "acp.cancelWatch", args(hostId, sessionId), 15.0)
            loadSession(hostId, viaHostId, sessionId)
        }
    }

    suspend fun reportToParentSession(
        hostId: String,
        viaHostId: String? = null,
        parentSessionId: String,
        childTitle: String,
        summaryText: String,
    ): Boolean {
        if (summaryText.isBlank()) return false
        return model.withFeedback {
            sendPrompt(
                hostId,
                viaHostId,
                args(hostId, parentSessionId) +
                    ("text" to "【子 Agent 汇报 · $childTitle】\n${summaryText.trim().take(4000)}".json),
            )
            model.showToast("paperplane.fill", "已汇入父会话继续")
            true
        } ?: false
    }

    suspend fun subscribeSession(hostId: String, viaHostId: String? = null, sessionId: String?) {
        if (viaHostId == null) model.runtime(hostId)?.subscribe(sessionId)
        else model.runtime(viaHostId)?.subscribePeer(hostId, sessionId)
    }

    suspend fun unsubscribeSession(hostId: String, viaHostId: String? = null, sessionId: String) {
        if (viaHostId == null) model.runtime(hostId)?.unsubscribe(sessionId)
        else
            model
                .runtime(viaHostId)
                ?.takeIf { it.subscribedPeerKey == "$hostId:$sessionId" }
                ?.subscribePeer(hostId, null)
    }

    suspend fun ensureAgentsLoaded(hostId: String, viaHostId: String? = null) {
        val rt = model.runtime(viaHostId ?: hostId)?.takeIf { it.isUsable } ?: return
        if (model.agentsResponse(hostId, viaHostId) == null) {
            if (viaHostId == null) rt.refreshAgents() else rt.refreshPeerAgents(hostId)
        }
    }

    fun storeAgents(response: AgentsResponse, target: ControlTarget) {
        val rt = model.runtime(target.viaHostId ?: target.hostId) ?: return
        if (target.isProxied) rt.peerAgents[target.hostId] = response else rt.agents = response
        rt.emit()
    }

    suspend fun reloadAgents(target: ControlTarget) {
        if (target.viaHostId != null)
            model.runtime(target.viaHostId)?.refreshPeerAgents(target.hostId)
        else model.runtime(target.hostId)?.refreshAgents()
    }

    suspend fun respondPermission(item: NeedsYouItem, decision: String): Boolean {
        if (item.isQuestion || !item.permission.accepts(decision)) return false
        if (
            decision != "reject" &&
                model.targetInfo(item.hostId, item.viaHostId)?.canConfirmWrites != true
        ) {
            model.showToast("lock", "该设备当前只有读取权限，无法批准操作", true)
            return false
        }
        val ok =
            model.withFeedback {
                val res =
                    model.callTarget<OkResponse>(
                        item.hostId,
                        item.viaHostId,
                        "acp.permission",
                        args(item.hostId, item.sessionId) +
                            mapOf(
                                "permissionId" to item.permission.id.json,
                                "decision" to decision.json,
                            ),
                    )
                if (res.ok) {
                    val answered =
                        AnsweredItem(
                            item.id,
                            item.hostId,
                            item.viaHostId,
                            item.hostName,
                            item.sessionId,
                            item.sessionTitle,
                            item.agentId,
                            item.commandHeadline,
                            decision,
                            Instant.now(),
                        )
                    model.answeredItems = (listOf(answered) + model.answeredItems).take(100)
                    model.showToast(
                        if (decision == "reject") "xmark.circle.fill" else "checkmark.circle.fill",
                        answered.outcomeLabel,
                    )
                } else model.showToast("exclamationmark.triangle.fill", "该审批请求已被处理或已过期", true)
                res.ok
            } ?: false
        refreshSessionsForTarget(item.hostId, item.viaHostId, item.sessionId)
        return ok
    }

    suspend fun respondPermission(
        hostId: String,
        viaHostId: String? = null,
        sessionId: String,
        entry: SessionEntry,
        decision: String,
    ): Boolean {
        if (
            entry.localOnly == true ||
                entry.kind != EntryKind.permission ||
                entry.status != "pending"
        )
            return false
        val info = model.targetInfo(hostId, viaHostId)
        val detail = model.sessionDetail(hostId, viaHostId, sessionId)
        val digest = model.sessionDigest(hostId, viaHostId, sessionId)
        return respondPermission(
            NeedsYouItem(
                hostId,
                viaHostId,
                info?.viaHostName,
                info?.name ?: "电脑",
                info?.platform ?: "darwin",
                sessionId,
                detail?.title ?: digest?.title ?: "对话",
                detail?.agentId ?: digest?.agentId ?: "codex",
                PendingPermission(
                    entry.id,
                    entry.command.orEmpty(),
                    entry.at,
                    onceOnly = entry.onceOnly,
                ),
            ),
            decision,
        )
    }

    suspend fun refreshSessionsForTarget(
        hostId: String,
        viaHostId: String?,
        reloadSessionId: String? = null,
    ) {
        val rt = model.runtime(viaHostId ?: hostId) ?: return
        if (viaHostId == null) rt.refreshSessions() else rt.refreshPeerSessions(hostId)
        if (
            reloadSessionId != null &&
                model.sessionDetail(hostId, viaHostId, reloadSessionId) != null
        )
            loadSession(hostId, viaHostId, reloadSessionId)
    }

    suspend fun executionWorkspace(target: ControlTarget, agentId: String, projectId: String?) =
        model.callTarget<ExecutionWorkspace>(
            target.hostId,
            target.viaHostId,
            "acp.workspace",
            mapOf(
                "expectedHostId" to target.hostId.json,
                "agentId" to agentId.json,
                "projectId" to projectId.json,
            ),
            15.0,
        )

    fun transfers(target: ControlTarget) =
        TransferClient(target.hostId, model.context?.cacheDir) { method, params ->
            if (!model.isTargetUsable(target.hostId, target.viaHostId))
                throw RemoteError("offline", "设备离线，请重连后重试")
            model.callTargetRaw(target.hostId, target.viaHostId, method, params, 25.0)
        }

    suspend fun gitBranches(
        target: ControlTarget,
        projectId: String,
        summaryOnly: Boolean = false,
    ) =
        model.callTarget<GitBranchesState>(
            target.hostId,
            target.viaHostId,
            "projects.gitBranches",
            mapOf(
                "expectedHostId" to target.hostId.json,
                "projectId" to projectId.json,
                "summaryOnly" to JSONValue.Bool(summaryOnly),
            ),
            15.0,
        )

    suspend fun gitSwitch(
        target: ControlTarget,
        state: GitBranchesState,
        kind: String,
        name: String,
    ): GitBranchesState {
        if (!target.canConfirmWrites || !target.usable)
            throw RemoteError("restricted", "设备离线或缺少写入权限")
        return model.callTarget(
            target.hostId,
            target.viaHostId,
            "projects.gitSwitch",
            mapOf(
                "expectedHostId" to target.hostId.json,
                "projectId" to state.projectId.json,
                "kind" to kind.json,
                "name" to name.json,
                "expectedBranch" to state.branch.json,
                "expectedHead" to state.head.json,
                "confirmed" to JSONValue.Bool(true),
            ),
            30.0,
        )
    }

    suspend fun sendPromptResult(
        hostId: String,
        viaHostId: String?,
        params: Map<String, JSONValue>,
    ): PromptResponse {
        if (params["expectedHostId"]?.string != hostId || !model.isTargetUsable(hostId, viaHostId))
            throw RemoteError("offline", "所选设备已离线，请重连后再试")
        val response = model.callTarget<PromptResponse>(hostId, viaHostId, "acp.prompt", params)
        if (
            response.sessionId.isEmpty() ||
                params["sessionId"]?.string?.let { it != response.sessionId } == true
        )
            throw RemoteError("invalid_session", "执行设备返回的对话不匹配")
        (params as? PromptAttempt.Prepared)?.acknowledge()
        return response
    }

    suspend fun sendPrompt(hostId: String, viaHostId: String?, params: Map<String, JSONValue>) =
        sendPromptResult(hostId, viaHostId, params).sessionId

    suspend fun cancel(hostId: String, viaHostId: String? = null, sessionId: String) {
        attempt {
            model.callTargetRaw(
                hostId,
                viaHostId,
                "acp.cancel",
                args(hostId, sessionId),
            )
        }
    }

    suspend fun updateSession(
        hostId: String,
        viaHostId: String? = null,
        sessionId: String,
        permissionMode: PermissionMode? = null,
        agentId: String? = null,
        modelId: String? = null,
        effort: String? = null,
        clearEffort: Boolean = false,
    ) {
        val rt = model.runtime(viaHostId ?: hostId) ?: return
        val peer = viaHostId?.let { hostId }
        val ticket = rt.store.readBarrier(peer)
        val params = buildMap {
            putAll(args(hostId, sessionId))
            permissionMode?.let { put("permissionMode", it.rawValue.json) }
            agentId?.let { put("agentId", it.json) }
            modelId?.let { put("modelId", it.json) }
            if (effort != null || clearEffort) put("effort", effort.json)
        }
        model.withFeedback {
            rt.applySessionResponse(
                model.callTarget(hostId, viaHostId, "acp.updateSession", params),
                peer,
                sessionId,
                ticket,
            )
        }
    }

    suspend fun deleteSession(hostId: String, viaHostId: String? = null, sessionId: String) =
        model.withFeedback {
            val ok =
                model
                    .callTarget<OkResponse>(
                        hostId,
                        viaHostId,
                        "acp.deleteSession",
                        args(hostId, sessionId),
                    )
                    .ok
            if (ok) {
                model
                    .runtime(viaHostId ?: hostId)
                    ?.deleteLocal(viaHostId?.let { hostId }, sessionId)
                model.showToast("trash", "已删除对话")
            } else {
                model.showToast("exclamationmark.triangle.fill", "删除对话失败（对话不存在或已被移除）", true)
                refreshSessionsForTarget(hostId, viaHostId)
            }
            ok
        } ?: false

    suspend fun answerQuestion(
        hostId: String,
        viaHostId: String?,
        sessionId: String,
        questionId: String,
        answers: Map<String, JSONValue>?,
    ): Boolean {
        return try {
            val result =
                model.callTarget<OkResponse>(
                    hostId,
                    viaHostId,
                    "acp.answerQuestion",
                    args(hostId, sessionId) +
                        mapOf(
                            "questionId" to questionId.json,
                            "action" to (if (answers == null) "decline" else "accept").json,
                            "answers" to JSONValue.Object(answers.orEmpty()),
                        ),
                )
            refreshSessionsForTarget(hostId, viaHostId, sessionId)
            result.ok
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val gone = e.remoteCode == "not_found"
            model.showToast(
                "exclamationmark.triangle.fill",
                if (gone) "这个问题已经处理过了" else e.message.orEmpty(),
                true,
            )
            if (gone) refreshSessionsForTarget(hostId, viaHostId, sessionId)
            false
        }
    }

    suspend fun compactSession(hostId: String, viaHostId: String?, sessionId: String) {
        model.withFeedback {
            val result =
                model.callTargetRaw(
                    hostId,
                    viaHostId,
                    "acp.compactSession",
                    args(hostId, sessionId),
                    60.0,
                )
            model.showToast(
                "checkmark.circle.fill",
                if (result["compacted"]?.bool == true) "已压缩上下文" else "目前没有可压缩的内容",
            )
            loadSession(hostId, viaHostId, sessionId)
        }
    }

    suspend fun dequeuePrompt(
        hostId: String,
        viaHostId: String?,
        sessionId: String,
        queueId: String,
    ) =
        model.withFeedback {
            model.callTargetRaw(
                hostId,
                viaHostId,
                "acp.dequeue",
                args(hostId, sessionId) + ("queueId" to queueId.json),
            )
            loadSession(hostId, viaHostId, sessionId)
            true
        } ?: false

    suspend fun queueAction(
        hostId: String,
        viaHostId: String?,
        sessionId: String,
        queueId: String,
        action: String,
    ): Boolean =
        model.withFeedback {
            val res =
                try {
                    model.callTarget<QueueActionResponse>(
                        hostId,
                        viaHostId,
                        "acp.queueAction",
                        args(hostId, sessionId) +
                            mapOf("queueId" to queueId.json, "action" to action.json),
                        25.0,
                    )
                } catch (e: RemoteError) {
                    if (e.code !in setOf("METHOD_NOT_FOUND", "unknown_method")) throw e
                    model.showToast("info.circle", "目标电脑端暂不支持队列插队，请更新桌面端或先撤回重发", true)
                    return@withFeedback false
                }
            if (!res.ok) {
                model.showToast("exclamationmark.triangle.fill", "队列操作未生效，请刷新后重试", true)
                loadSession(hostId, viaHostId, sessionId)
                return@withFeedback false
            }
            when {
                res.steered == true -> model.showToast("bolt.fill", "已插队引导当前回合")
                res.interrupted == true || res.started == true ->
                    model.showToast("bolt.fill", "已立即执行插队指令")
                res.promoted == true ->
                    model.showToast(
                        "arrow.up.to.line",
                        when (res.reason) {
                            "pending_approval" -> "当前在等审批，已置顶到队首"
                            "permission_mismatch" -> "权限与当前回合不一致，已置顶到队首"
                            "steerer_deferred" -> "当前回合暂未接收引导，已置顶到队首"
                            "agent_unsupported" -> "当前 Agent 不支持运行中引导，已置顶到队首"
                            else -> "已置顶到队首，下一轮优先执行"
                        },
                    )
            }
            loadSession(hostId, viaHostId, sessionId)
            true
        } ?: false
}
