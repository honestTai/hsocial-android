package app.hsocial.mobile.app.services

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.notifications.NotificationManager
import java.time.Instant

interface ScheduleService {
    val model: AppModel

    private fun updateReceipt(
        host: String,
        id: String,
        change: (AiScheduleReceipt) -> AiScheduleReceipt?,
    ) {
        model.recentAiScheduleBySession =
            model.recentAiScheduleBySession
                .mapNotNull { (key, receipt) ->
                    val next =
                        if (receipt.hostId == host && receipt.jobId == id) change(receipt)
                        else receipt
                    next?.let { key to it }
                }
                .toMap()
    }

    fun handleScheduleSnapshot(hostId: String, snap: SchedulesSnapshot?) {
        if (snap == null) {
            // Direct pairing was removed. A different hub can still have a valid projection.
            val alternate = model.runtimes.firstNotNullOfOrNull { it.peerSchedules[hostId] }
            model.updateScheduleCounts(hostId, alternate?.counts ?: ScheduleCounts(0, 0, 0, 0))
            if (alternate == null) model.recentAiScheduleBySession =
                model.recentAiScheduleBySession.filterValues { it.hostId != hostId }
            return
        }
        model.updateScheduleCounts(hostId, snap.counts)
        model.syncLiveActivity()
        val change = snap.lastChange ?: return
        val job = change.job
        if (change.action == "created" && job != null && job.isAiCreated) {
            val sid = change.sourceSessionId
            if (!sid.isNullOrEmpty()) {
                val receipt =
                    AiScheduleReceipt(
                        hostId,
                        sid,
                        job.id,
                        job.name,
                        job.scheduleText ?: job.trigger.expr ?: "定时",
                        job.enabled,
                        job.permissionMode,
                        job.isZeroTokenShell,
                        Instant.now(),
                    )
                val next = model.recentAiScheduleBySession + ("$hostId:$sid" to receipt)
                model.recentAiScheduleBySession =
                    if (next.size > 16) next - next.minBy { it.value.createdAt }.key else next
            }
            model.showToast(
                "calendar.badge.clock",
                "AI 已在 ${snap.hostName ?: model.targetInfo(hostId)?.name ?: "设备"} 创建定时：${job.name}",
            )
        } else if (change.action == "deleted" && change.jobId != null)
            updateReceipt(hostId, change.jobId) { null }
        else if (job != null)
            updateReceipt(hostId, job.id) {
                it.copy(
                    enabled = job.enabled,
                    name = job.name,
                    scheduleText = job.scheduleText ?: it.scheduleText,
                )
            }
    }

    fun handleScheduleNotice(hostId: String, channel: String, event: JSONValue) {
        val target = model.targetInfo(hostId)
        val host = target?.name ?: "设备"
        val name = event["jobName"]?.string ?: "定时任务"
        val nm = NotificationManager.shared
        val kind: String
        val sid: String?
        val detail: String
        val jobId: String
        when (channel) {
            "schedule:attention" -> {
                jobId = event["jobId"]?.string ?: "schedule"
                sid = event["sessionId"]?.string
                val breaker = event["kind"]?.string == "circuit_breaker"
                kind = if (breaker) "circuit_breaker" else "approval"
                detail =
                    event["reason"]?.string.orEmpty().ifEmpty {
                        if (breaker) "连续失败已暂停，请打开定时中心检查" else "定时任务正在等待你的确认"
                    }
                if (breaker)
                    model.showToast("exclamationmark.triangle.fill", "$host 定时「$name」连续失败已熔断", true)
                else model.showToast("hand.raised.fill", "$host 定时「$name」等待你审批")
            }
            "schedule:runFinished" -> {
                val run =
                    runCatching { event["run"]?.decode<ScheduleRunRecord>() }.getOrNull() ?: return
                jobId = run.jobId
                sid = run.sessionId
                val reason = run.error ?: run.summary.orEmpty()
                when {
                    run.status in setOf("failed", "timed_out") -> {
                        kind = "failed"
                        detail = reason.ifEmpty { "执行失败，点开查看详情" }
                        model.showToast("exclamationmark.triangle.fill", "$host「$name」执行失败", true)
                    }
                    run.escalated == true -> {
                        kind = "escalated"
                        detail = reason.ifEmpty { "已唤醒 AI 完成诊断" }
                        model.showToast("sparkles", "$host「$name」检测到异常，已完成 AI 诊断")
                    }
                    run.status == "succeeded" -> {
                        kind = "completed"
                        detail = reason.ifEmpty { "定时任务已完成" }
                    }
                    else -> return
                }
            }
            else -> return
        }
        nm.notifyScheduleEvent(hostId, host, jobId, name, sid, kind, detail)
        if (kind in setOf("approval", "completed") || model.liveActivityPresentation() != null)
            model.syncLiveActivity()
        else
            nm.updateLiveActivity(
                LiveActivityPresentation(
                    host,
                    target?.platform ?: "darwin",
                    name,
                    detail,
                    if (kind == "escalated") "completed" else "failed",
                    0,
                    0,
                    "定时任务",
                    sid,
                    hostId,
                    isSchedule = true,
                    routeKind = if (sid.isNullOrEmpty()) "schedules" else "session",
                ),
                12,
            )
    }

    private fun route(host: String, via: String?) = via ?: model.targetInfo(host)?.viaHostId

    suspend fun reloadSchedulesForTarget(
        hostId: String,
        viaHostId: String? = null,
    ): SchedulesSnapshot {
        val via = route(hostId, viaHostId)
        val runtime = model.runtime(via ?: hostId) ?: throw RemoteError("offline", "设备未连接")
        return runtime.readSchedules(via?.let { hostId })
    }

    suspend fun refreshSchedulesForTarget(hostId: String, viaHostId: String? = null) {
        attempt { reloadSchedulesForTarget(hostId, viaHostId) }
    }

    private suspend fun mutate(
        host: String,
        viaHostId: String?,
        op: String,
        params: Map<String, JSONValue>,
        timeout: Double = 20.0,
    ): JSONValue {
        val via = route(host, viaHostId)
        val result =
            model.callTargetRaw(
                host,
                via,
                "schedules.$op",
                params + ("expectedHostId" to host.json),
                timeout,
            )
        if (op == "delete" && result["ok"]?.bool == true)
            updateReceipt(host, params.getValue("id").string.orEmpty()) { null }
        if (op == "toggle") {
            val job = result.decode<ScheduleJobReply>().job
            updateReceipt(host, job.id) { it.copy(enabled = job.enabled) }
        }
        refreshSchedulesForTarget(host, via)
        return result
    }

    suspend fun saveSchedule(
        hostId: String,
        viaHostId: String? = null,
        job: Map<String, JSONValue>,
    ) =
        mutate(hostId, viaHostId, "save", mapOf("job" to JSONValue.Object(job)), 25.0)
            .decode<ScheduleJobReply>()
            .job

    suspend fun toggleSchedule(
        hostId: String,
        viaHostId: String? = null,
        id: String,
        enabled: Boolean,
    ) =
        mutate(
                hostId,
                viaHostId,
                "toggle",
                mapOf("id" to id.json, "enabled" to JSONValue.Bool(enabled)),
            )
            .decode<ScheduleJobReply>()
            .job

    suspend fun deleteSchedule(hostId: String, viaHostId: String? = null, id: String) =
        mutate(hostId, viaHostId, "delete", mapOf("id" to id.json)).decode<OkResponse>().ok

    suspend fun triggerSchedule(hostId: String, viaHostId: String? = null, id: String) =
        mutate(hostId, viaHostId, "trigger", mapOf("id" to id.json), 25.0)
            .decode<ScheduleTriggerReply>()

    suspend fun cancelScheduleRun(hostId: String, viaHostId: String? = null, id: String) =
        mutate(hostId, viaHostId, "cancelRun", mapOf("id" to id.json)).decode<ScheduleCancelReply>()

    suspend fun resetScheduleBreaker(
        hostId: String,
        viaHostId: String? = null,
        id: String,
        enable: Boolean = true,
    ) =
        mutate(
                hostId,
                viaHostId,
                "resetBreaker",
                mapOf("id" to id.json, "enable" to JSONValue.Bool(enable)),
            )
            .decode<ScheduleJobReply>()
            .job

    suspend fun setScheduleSettings(
        hostId: String,
        viaHostId: String? = null,
        maxConcurrent: Int? = null,
        pausedAll: Boolean? = null,
    ) {
        mutate(
            hostId,
            viaHostId,
            "setSettings",
            buildMap {
                maxConcurrent?.let { put("maxConcurrent", JSONValue.Number(it)) }
                pausedAll?.let { put("pausedAll", JSONValue.Bool(it)) }
            },
        )
    }

    suspend fun listScheduleRuns(
        hostId: String,
        viaHostId: String? = null,
        jobId: String,
        limit: Int = 30,
    ) =
        model.callTarget<ScheduleRunsResponse>(
            hostId,
            route(hostId, viaHostId),
            "schedules.runs",
            mapOf(
                "expectedHostId" to hostId.json,
                "id" to jobId.json,
                "limit" to JSONValue.Number(limit),
            ),
            20.0,
        )

    suspend fun previewSchedule(
        hostId: String,
        viaHostId: String? = null,
        trigger: Map<String, JSONValue>,
        count: Int = 5,
    ) =
        model.callTarget<SchedulePreviewResponse>(
            hostId,
            route(hostId, viaHostId),
            "schedules.preview",
            mapOf(
                "expectedHostId" to hostId.json,
                "trigger" to JSONValue.Object(trigger),
                "count" to JSONValue.Number(count),
            ),
            15.0,
        )
}
