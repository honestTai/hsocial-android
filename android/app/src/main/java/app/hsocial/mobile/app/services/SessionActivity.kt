package app.hsocial.mobile.app.services

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.notifications.NotificationManager
import kotlinx.coroutines.delay

data class LiveActivityPresentation(
    val hostName: String,
    val hostPlatform: String,
    val title: String,
    val statusText: String,
    val phase: String,
    val runningCount: Int,
    val pendingCount: Int,
    val agentName: String,
    val sessionId: String?,
    val hostId: String,
    val permissionId: String? = null,
    val canAllow: Boolean = false,
    val stepDone: Int? = null,
    val stepTotal: Int? = null,
    val isSchedule: Boolean = false,
    val routeKind: String? = "session",
)

internal fun resolvePresentation(
    targets: List<ControlTarget>,
    pendingItems: List<NeedsYouItem>,
    pendingDraftsCount: Int,
    sessionsForTarget: (ControlTarget) -> List<SessionDigest>,
    detailForTarget: (ControlTarget, String) -> SessionDetail?,
    schedulesForTarget: (ControlTarget) -> SchedulesSnapshot?,
): LiveActivityPresentation? {
    val jobs =
        targets.flatMap { t ->
            schedulesForTarget(t)
                ?.jobs
                .orEmpty()
                .filter { it.isRunning && it.isZeroTokenShell }
                .map { t to it }
        }
    val sessions =
        targets.flatMap { t -> sessionsForTarget(t).filter { it.running }.map { t to it } }
    val count = maxOf(targets.sumOf { it.runningCount }, sessions.size) + jobs.size
    pendingItems.firstOrNull()?.let { p ->
        val route = targets.find { it.hostId == p.hostId }
        return LiveActivityPresentation(
            p.hostName,
            p.hostPlatform,
            p.sessionTitle,
            p.commandHeadline,
            "pending",
            count,
            pendingItems.size + pendingDraftsCount,
            p.agentId,
            p.sessionId,
            p.hostId,
            p.permission.id.takeUnless { p.isQuestion },
            p.fitsQuickApproval && route?.canConfirmWrites == true,
            isSchedule =
                route?.let {
                    sessionsForTarget(it).find { s -> s.id == p.sessionId }?.isScheduled
                } == true,
        )
    }
    sessions.firstOrNull()?.let { (target, s) ->
        val plan = detailForTarget(target, s.id)?.planProgress ?: s.planProgress
        return LiveActivityPresentation(
            target.name,
            target.platform,
            s.title,
            plan?.current ?: s.line.ifEmpty { "正在执行任务…" },
            "running",
            count,
            0,
            s.agentId,
            s.id,
            target.hostId,
            stepDone = plan?.done,
            stepTotal = plan?.total,
            isSchedule = s.isScheduled,
        )
    }
    return jobs.firstOrNull()?.let { (target, job) ->
        val sid = job.state?.activeSessionId
        LiveActivityPresentation(
            target.name,
            target.platform,
            job.name,
            job.scheduleText ?: "零 Token 脚本运行中…",
            "running",
            count,
            0,
            job.executorBadge,
            sid,
            target.hostId,
            isSchedule = true,
            routeKind = if (sid.isNullOrEmpty()) "schedules" else "session",
        )
    }
}

interface SessionActivity {
    val model: AppModel

    fun handleSessionNotification(
        hostId: String,
        hostName: String,
        previous: SessionDigest?,
        current: SessionDigest,
    ) {
        if (
            previous != null &&
                previous.running == current.running &&
                previous.pending == current.pending &&
                previous.openQuestions == current.openQuestions &&
                previous.tone == current.tone &&
                previous.title == current.title &&
                previous.agentId == current.agentId &&
                previous.plan == current.plan &&
                previous.line == current.line
        )
            return
        val nm = NotificationManager.shared
        val known = previous?.pending.orEmpty().map { it.id }.toSet()
        for (p in current.pending.filterNot { it.id in known }) nm.notifyPendingApproval(
            hostId,
            hostName,
            current.id,
            current.title,
            p.id,
            p.command,
        )
        if (current.openQuestions > (previous?.openQuestions ?: 0))
            nm.notifyQuestion(hostId, hostName, current.id, current.title, current.updatedAt)
        if (previous?.running == true && !current.running)
            nm.notifySessionFinished(
                hostId,
                hostName,
                current.id,
                current.title,
                current.tone == SessionTone.failed,
                current.line,
            )
        syncLiveActivity()
    }

    fun liveActivityPresentation() =
        resolvePresentation(
            model.controlTargets,
            model.allPendingItems,
            model.allPendingDrafts.size,
            { model.sessions(it.hostId, it.viaHostId) },
            { t, id -> model.sessionDetail(t.hostId, t.viaHostId, id) },
            model::schedulesSnapshot,
        )

    fun syncLiveActivity() {
        val nm = NotificationManager.shared
        nm.syncBadge(model.totalAttentionCount)
        val p = liveActivityPresentation()
        if (p == null) nm.endLiveActivity(false) else nm.updateLiveActivity(p)
    }

    suspend fun respondFromLiveActivity(
        hostId: String,
        sessionId: String,
        permissionId: String,
        decision: String,
    ) {
        if (decision !in setOf("allow_once", "reject")) return
        model.connectAll()
        for (i in 0 until 60) {
            if (model.targetInfo(hostId)?.usable == true) break
            delay(200)
        }
        val route =
            model.targetInfo(hostId)?.takeIf { it.usable }
                ?: return NotificationManager.shared.showLiveActivityNote("没能连上电脑，请打开 App 处理")
        // A stale notification may survive process death, a route change, or a failed RPC.
        val runtime = model.runtime(route.viaHostId ?: hostId)
        val fresh =
            runtime?.refreshList(route.viaHostId?.let { hostId })
                ?: return NotificationManager.shared.showLiveActivityNote("无法核对审批状态，请打开 App 处理")
        val permission =
            fresh.sessions.find { it.id == sessionId }?.pending?.find { it.id == permissionId }
        val hit =
            model.allPendingItems.find {
                it.hostId == hostId &&
                    it.viaHostId == route.viaHostId &&
                    it.permission == permission &&
                    it.sessionId == sessionId &&
                    it.permission.id == permissionId &&
                    !it.isQuestion
            }
        if (hit == null) {
            model.showToast("checkmark.circle", "这项操作已经处理过了")
            syncLiveActivity()
            return
        }
        if (
            (decision == "reject" || hit.fitsQuickApproval) &&
                model.respondPermission(hit, decision)
        )
            syncLiveActivity()
        else NotificationManager.shared.showLiveActivityNote("没有提交成功，请打开 App 处理")
    }
}
