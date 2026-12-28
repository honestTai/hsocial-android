package app.hsocial.mobile.app.services

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import kotlinx.coroutines.CancellationException

interface BotService {
    val model: AppModel

    suspend fun refreshBotsForTarget(hostId: String, viaHostId: String?) {
        if (viaHostId == null) model.runtime(hostId)?.refreshBots()
        else model.runtime(viaHostId)?.refreshPeerBots(hostId)
    }

    suspend fun preferredAgent(hostId: String, viaHostId: String?): AgentInfo {
        model.ensureAgentsLoaded(hostId, viaHostId)
        return model.agentsResponse(hostId, viaHostId)?.preferred
            ?: throw RemoteError("no_agent", "请先在这台设备上安装并登录一个智能体")
    }

    private suspend fun request(
        hostId: String,
        via: String?,
        method: String,
        params: Map<String, JSONValue>,
        timeout: Double = 45.0,
    ): JSONValue {
        val result = model.callTargetRaw(
            hostId, via, "bots.$method", params + ("expectedHostId" to hostId.json), timeout,
        )
        refreshBotsForTarget(hostId, via)
        return result
    }

    suspend fun createBotFromTemplate(
        hostId: String,
        viaHostId: String? = null,
        templateId: String,
    ): BotSummary? =
        model.withFeedback {
            val agent = preferredAgent(hostId, viaHostId)
            request(
                    hostId,
                    viaHostId,
                    "save",
                    mapOf(
                        "templateId" to templateId.json,
                        "agentId" to agent.id.json,
                        "modelId" to agent.defaultModel.json,
                    ),
                )
                .decode<BotSaveResponse>()
                .bot
                ?.also { model.showToast("sparkles", "已创建个人助理「${it.name}」") }
        }

    suspend fun saveBot(
        hostId: String,
        viaHostId: String? = null,
        params: Map<String, JSONValue>,
        toast: String = "已保存个人助理配置",
    ): BotSummary? =
        model.withFeedback {
            val res = request(hostId, viaHostId, "save", params).decode<BotSaveResponse>()
            model.showToast("checkmark.circle.fill", toast)
            res.bot
        }

    suspend fun toggleBot(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        enabled: Boolean,
    ) {
        model.withFeedback {
            request(
                hostId,
                viaHostId,
                "toggle",
                mapOf("id" to botId.json, "enabled" to JSONValue.Bool(enabled)),
            )
            model.showToast(
                if (enabled) "play.circle.fill" else "pause.circle.fill",
                if (enabled) "已启用个人助理" else "已暂停个人助理",
            )
        }
    }

    suspend fun deleteBot(hostId: String, viaHostId: String? = null, botId: String) =
        model.withFeedback {
            val ok =
                request(hostId, viaHostId, "delete", mapOf("id" to botId.json))
                    .decode<OkResponse>()
                    .ok
            if (ok) model.showToast("trash", "已移除个人助理")
            ok
        } ?: false

    suspend fun resetBotBreaker(hostId: String, viaHostId: String? = null, botId: String) {
        model.withFeedback {
            request(hostId, viaHostId, "resetBreaker", mapOf("id" to botId.json))
            model.showToast("checkmark.shield.fill", "已解除风控熔断")
        }
    }

    private suspend fun dispatch(
        host: String,
        via: String?,
        op: String,
        target: String?,
        args: Map<String, JSONValue>,
    ): BotDispatchResponse {
        val params = if (target.isNullOrEmpty()) args else args + ("targetHostId" to target.json)
        val result = request(host, via, op, params, 60.0).decode<BotDispatchResponse>()
        when {
            op == "handoff" ->
                model.showToast("arrow.triangle.branch", "已转派工单给 @${args["toBotHandle"]?.string}")
            result.queued == true ->
                model.showToast("clock.badge.checkmark", "目标电脑离线，已加入待办队列，上线自动执行")
            op == "run" -> model.showToast("paperplane.fill", "已派发给个人助理执行")
            result.mode != "main_chat" -> model.showToast("paperplane.fill", "已派往后台节点执行")
        }
        return result
    }

    suspend fun sendBotChat(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        text: String,
        attachmentIds: List<String> = emptyList(),
        targetHostId: String? = null,
        background: Boolean = false,
        agentId: String? = null,
        modelId: String? = null,
        effort: String? = null,
    ) =
        dispatch(
            hostId,
            viaHostId,
            "chat",
            targetHostId,
            buildMap {
                put("botId", botId.json)
                put("text", text.json)
                put("background", JSONValue.Bool(background))
                put("expectedHostId", hostId.json)
                if (attachmentIds.isNotEmpty())
                    put("attachmentIds", JSONValue.Array(attachmentIds.map { it.json }))
                if (!agentId.isNullOrEmpty()) put("agentId", agentId.json)
                modelId?.let { put("modelId", it.json) }
                effort?.let { put("effort", it.json) }
            },
        )

    suspend fun ensureBotMainSession(hostId: String, viaHostId: String? = null, botId: String) =
        request(hostId, viaHostId, "ensureMainSession", mapOf("botId" to botId.json), 30.0)
            .decode<BotMainSessionResponse>()
            .sessionId

    suspend fun resetBotMainChat(hostId: String, viaHostId: String? = null, botId: String): String {
        val result =
            request(hostId, viaHostId, "newChat", mapOf("botId" to botId.json), 30.0)
                .decode<BotMainSessionResponse>()
        model.showToast("arrow.counterclockwise", "已开启新对话，长期记忆已保留")
        return result.sessionId
    }

    suspend fun clearBotNotice(hostId: String, viaHostId: String? = null, botId: String) {
        attempt {
            model.callTargetRaw(hostId, viaHostId, "bots.clearNotice",
                mapOf("id" to botId.json, "expectedHostId" to hostId.json))
        }
        refreshBotsForTarget(hostId, viaHostId)
    }

    suspend fun dispatchToBot(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        prompt: String,
        targetHostId: String? = null,
    ) =
        dispatch(
            hostId,
            viaHostId,
            "run",
            targetHostId,
            mapOf("botId" to botId.json, "prompt" to prompt.json),
        )

    suspend fun handoffBot(
        hostId: String,
        viaHostId: String? = null,
        fromBotId: String,
        toBotHandle: String,
        prompt: String,
        targetHostId: String? = null,
    ) =
        dispatch(
            hostId,
            viaHostId,
            "handoff",
            targetHostId,
            mapOf(
                "fromBotId" to fromBotId.json,
                "toBotHandle" to toBotHandle.json,
                "prompt" to prompt.json,
            ),
        )

    suspend fun addBotMemory(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        text: String,
        category: String,
    ) {
        model.withFeedback {
            request(
                hostId,
                viaHostId,
                "memory.add",
                mapOf("botId" to botId.json, "text" to text.json, "category" to category.json),
            )
            model.showToast("brain.head.profile", "已写入 Bot 长期记忆")
        }
    }

    suspend fun deleteBotMemory(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        memoryId: String,
    ) {
        model.withFeedback {
            request(
                hostId,
                viaHostId,
                "memory.delete",
                mapOf("botId" to botId.json, "memoryId" to memoryId.json),
            )
        }
    }

    suspend fun toggleBotRoutine(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        routineId: String,
        enabled: Boolean,
    ) {
        model.withFeedback {
            request(
                hostId,
                viaHostId,
                "routine.toggle",
                mapOf(
                    "botId" to botId.json,
                    "id" to routineId.json,
                    "enabled" to JSONValue.Bool(enabled),
                ),
            )
        }
    }

    suspend fun deleteBotRoutine(
        hostId: String,
        viaHostId: String? = null,
        botId: String,
        routineId: String,
    ) {
        model.withFeedback {
            request(
                hostId,
                viaHostId,
                "routine.delete",
                mapOf("botId" to botId.json, "id" to routineId.json),
            )
            model.showToast("trash", "已删除定时任务")
        }
    }

    suspend fun resolveBotDraftError(
        hostId: String,
        viaHostId: String? = null,
        draftId: String,
        decision: String,
        editedContent: String? = null,
        isEmail: Boolean = false,
    ): String? {
        val args = mutableMapOf("draftId" to draftId.json, "decision" to decision.json)
        if (!editedContent.isNullOrBlank()) args["editedContent"] = editedContent.json
        return try {
            request(hostId, viaHostId, "draft.resolve", args)
            val approve = decision == "approve"
            val text =
                if (isEmail) {
                    if (approve) "邮件已发送" else "已放弃发送"
                } else if (approve) "已批准该草稿" else "已驳回该草稿"
            model.showToast(if (approve) "checkmark.circle.fill" else "xmark.circle.fill", text)
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            (e.message ?: "请求失败").also {
                model.showToast("exclamationmark.triangle.fill", it, true)
            }
        }
    }

    suspend fun resolveBotDraft(
        hostId: String,
        viaHostId: String? = null,
        draftId: String,
        decision: String,
        editedContent: String? = null,
        isEmail: Boolean = false,
    ) = resolveBotDraftError(hostId, viaHostId, draftId, decision, editedContent, isEmail) == null
}
