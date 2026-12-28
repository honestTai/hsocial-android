package app.hsocial.mobile.core.notifications

import android.app.*
import android.app.NotificationManager as SystemNotifications
import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.lifecycle.*
import app.hsocial.mobile.R
import app.hsocial.mobile.app.services.LiveActivityPresentation
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class NotificationManager private constructor(private val context: Application?) {
    companion object {
        @Volatile
        var shared = NotificationManager(null)
            private set

        fun initialize(context: Context) {
            shared = NotificationManager(context.applicationContext as Application)
            shared.createChannels()
        }

        private const val live = 1002
        private const val alerts = "hsocial-alerts"
        private const val status = "hsocial-live"
    }

    sealed interface DeepLinkTarget {
        data class Session(val hostId: String, val sessionId: String) : DeepLinkTarget

        data class Schedules(val hostId: String) : DeepLinkTarget

        data object Inbox : DeepLinkTarget
    }

    private val destination = MutableStateFlow<DeepLinkTarget?>(null)
    val pendingTarget = destination.asStateFlow()
    var onOpenTarget: ((DeepLinkTarget) -> Unit)? = null

    fun consumeTarget() = destination.getAndUpdate { null }

    fun handleDeepLink(uri: Uri?): Boolean {
        if (uri?.scheme != "hsocial" || uri.host != "live") return false
        val host = uri.getQueryParameter("hostId")
        val session = uri.getQueryParameter("sessionId")
        val target =
            when {
                !host.isNullOrEmpty() && !session.isNullOrEmpty() ->
                    DeepLinkTarget.Session(host, session)
                !host.isNullOrEmpty() && uri.getQueryParameter("tab") == "schedules" ->
                    DeepLinkTarget.Schedules(host)
                else -> DeepLinkTarget.Inbox
            }
        onOpenTarget?.invoke(target) ?: run { destination.value = target }
        return true
    }

    private val prefs = context?.getSharedPreferences("hsocial", 0)
    private val manager = context?.getSystemService(SystemNotifications::class.java)

    private fun preference(key: String) = mutableStateOf(prefs?.getBoolean(key, true) ?: true)

    private val enabled = preference("notify.enabled")
    private val approvals = preference("notify.approvals")
    private val completions = preference("notify.completions")
    private val activity = preference("notify.liveActivity")

    private fun save(key: String, state: MutableState<Boolean>, value: Boolean) {
        state.value = value
        prefs?.edit()?.putBoolean(key, value)?.apply()
    }

    var notificationsEnabled: Boolean
        get() = enabled.value
        set(value) = save("notify.enabled", enabled, value)

    var approvalAlertsEnabled: Boolean
        get() = approvals.value
        set(value) = save("notify.approvals", approvals, value)

    var completionAlertsEnabled: Boolean
        get() = completions.value
        set(value) = save("notify.completions", completions, value)

    var liveActivityEnabled: Boolean
        get() = activity.value
        set(value) {
            save("notify.liveActivity", activity, value)
            if (!value) endLiveActivity(true)
        }

    var authorizationStatus by mutableStateOf(manager?.areNotificationsEnabled() == true)
        private set

    val permissionStatusLabel
        get() = if (authorizationStatus) "已允许" else "已关闭"

    val liveActivitiesEnabled
        get() =
            authorizationStatus &&
                manager?.getNotificationChannel(status)?.importance !=
                    SystemNotifications.IMPORTANCE_NONE

    var hasActiveLiveActivity by mutableStateOf(false)
        private set

    private val seen = linkedSetOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + app.hsocial.mobile.core.relay.uiDispatcher)
    private var expiry: Job? = null
    private var last: LiveActivityPresentation? = null
    private var badge = 0
    private var transientUntil = 0L
    val hasActiveTransientAlert
        get() = System.currentTimeMillis() < transientUntil

    private val foreground
        get() =
            context != null &&
                ProcessLifecycleOwner.get()
                    .lifecycle
                    .currentState
                    .isAtLeast(Lifecycle.State.STARTED)

    fun createChannels() {
        manager?.createNotificationChannels(
            listOf(
                NotificationChannel(alerts, "审批与任务提醒", SystemNotifications.IMPORTANCE_HIGH),
                NotificationChannel(status, "任务实时状态", SystemNotifications.IMPORTANCE_LOW),
            )
        )
    }

    fun refreshAuthorizationStatus() {
        authorizationStatus = manager?.areNotificationsEnabled() == true
    }

    fun requestAuthorization(activity: Activity): Boolean {
        refreshAuthorizationStatus()
        if (!authorizationStatus && Build.VERSION.SDK_INT >= 33)
            activity.requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                301,
            )
        return authorizationStatus
    }

    fun openSystemSettings() {
        context?.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun builder(
        ctx: Context,
        channel: String,
        host: String?,
        session: String?,
        tab: String?,
    ): Notification.Builder {
        val uri =
            Uri.Builder()
                .scheme("hsocial")
                .authority("live")
                .apply {
                    host?.let { appendQueryParameter("hostId", it) }
                    session?.let { appendQueryParameter("sessionId", it) }
                    if (session.isNullOrEmpty() && tab != null) appendQueryParameter("tab", tab)
                }
                .build()
        val intent =
            Intent(Intent.ACTION_VIEW, uri)
                .setClassName(ctx, "${ctx.packageName}.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return Notification.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_hsocial)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    ctx,
                    uri.toString().hashCode(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
    }

    private fun post(id: Int, b: Notification.Builder) {
        refreshAuthorizationStatus()
        if (authorizationStatus)
            try {
                manager?.notify(id, b.build())
            } catch (_: SecurityException) {
                refreshAuthorizationStatus()
            }
    }

    private fun alert(
        key: String,
        title: String,
        text: String,
        host: String?,
        session: String?,
        tab: String? = null,
    ) {
        val ctx = context ?: return
        post(
            key.hashCode(),
            builder(ctx, alerts, host, session, tab)
                .setContentTitle(title)
                .setContentText(text.take(240))
                .setAutoCancel(true),
        )
    }

    fun notifyPendingApproval(
        hostId: String,
        hostName: String,
        sessionId: String,
        sessionTitle: String,
        approvalId: String,
        command: String,
    ) {
        val key = "$hostId:$approvalId"
        if (!notificationsEnabled || !approvalAlertsEnabled || !seen.add(key)) return
        if (seen.size > 200) seen.remove(seen.first())
        alert(
            key,
            "待你审批 · $hostName",
            "$sessionTitle · ${command.trim().take(120).ifEmpty { "Agent 正在等待你确认操作" }}",
            hostId,
            sessionId,
        )
    }

    fun notifyQuestion(
        hostId: String,
        hostName: String,
        sessionId: String,
        sessionTitle: String,
        at: String,
    ) {
        if (notificationsEnabled && approvalAlertsEnabled)
            alert(
                "$hostId:$sessionId:$at",
                "等你回答 · $hostName",
                "$sessionTitle · 智能体有问题需要你确认后才能继续",
                hostId,
                sessionId,
            )
    }

    fun notifySessionFinished(
        hostId: String,
        hostName: String,
        sessionId: String,
        sessionTitle: String,
        failed: Boolean,
        summary: String,
    ) {
        if (notificationsEnabled && completionAlertsEnabled && !foreground)
            alert(
                "done:$hostId:$sessionId",
                (if (failed) "任务执行失败" else "任务已完成") + " · $hostName",
                "$sessionTitle · ${summary.trim().take(120).ifEmpty { if (failed) "请点开查看错误详情" else "请点开查看结果与产出文件" }}",
                hostId,
                sessionId,
            )
    }

    fun notifyScheduleEvent(
        hostId: String,
        hostName: String,
        jobId: String,
        jobName: String,
        sessionId: String?,
        kind: String,
        summary: String,
    ) {
        val urgent = kind in setOf("circuit_breaker", "approval", "failed")
        if (
            !notificationsEnabled ||
                (if (urgent) !approvalAlertsEnabled && !completionAlertsEnabled
                else !completionAlertsEnabled || foreground)
        )
            return
        val title =
            when (kind) {
                "circuit_breaker" -> "定时任务已熔断"
                "approval" -> "等待审批"
                "failed" -> "定时任务失败"
                "escalated" -> "定时任务已升级"
                else -> "定时任务完成"
            }
        alert(
            "$hostId:$jobId:$kind",
            "$title · $hostName",
            "$jobName · $summary",
            hostId,
            sessionId,
            "schedules",
        )
    }

    fun syncBadge(count: Int) {
        badge = count
    }

    fun updateLiveActivity(p: LiveActivityPresentation, autoDismissAfter: Int? = null) {
        val ctx = context ?: return
        if (
            !liveActivityEnabled ||
                (last == p &&
                    hasActiveLiveActivity &&
                    autoDismissAfter == null &&
                    !hasActiveTransientAlert)
        )
            return
        val b =
            builder(ctx, status, p.hostId.takeIf { it.isNotEmpty() }, p.sessionId, p.routeKind)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentTitle("${p.title} · ${p.hostName}")
                .setContentText(p.statusText)
                .setNumber(badge)
                .setSubText("${p.runningCount} 运行中 · ${p.pendingCount} 待处理")
        if (p.stepTotal != null && p.stepDone != null) b.setProgress(p.stepTotal, p.stepDone, false)
        if (p.permissionId != null && p.sessionId != null) {
            fun action(decision: String, label: String) {
                val intent =
                    Intent(ctx, ApprovalBroadcastReceiver::class.java)
                        .setAction(decision)
                        .setData(
                            Uri.Builder()
                                .scheme("hsocial")
                                .authority("approval")
                                .appendPath(p.hostId)
                                .appendPath(p.sessionId)
                                .appendPath(p.permissionId)
                                .build()
                        )
                val button =
                    Notification.Action.Builder(
                        null,
                        label,
                        PendingIntent.getBroadcast(
                            ctx,
                            "$decision:${p.hostId}:${p.permissionId}".hashCode(),
                            intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                if (Build.VERSION.SDK_INT >= 31) button.setAuthenticationRequired(true)
                b.addAction(button.build())
            }
            if (p.canAllow) action("allow_once", "允许一次")
            action("reject", "拒绝")
        }
        transientUntil = autoDismissAfter?.let { System.currentTimeMillis() + it * 1000L } ?: 0
        expiry?.cancel()
        if (autoDismissAfter != null) {
            b.setTimeoutAfter(autoDismissAfter * 1000L)
            expiry =
                scope.launch {
                    delay(autoDismissAfter * 1000L)
                    endLiveActivity(true)
                }
        }
        post(live, b)
        last = p
        hasActiveLiveActivity = authorizationStatus
    }

    fun showLiveActivityNote(text: String) {
        last?.let {
            updateLiveActivity(
                it.copy(statusText = text, permissionId = null, canAllow = false),
                12,
            )
        } ?: alert("note", "hsocial", text, null, null, "inbox")
    }

    fun endLiveActivity(immediate: Boolean) {
        if (!immediate && hasActiveTransientAlert) return
        expiry?.cancel()
        expiry = null
        last = null
        transientUntil = 0
        manager?.cancel(live)
        hasActiveLiveActivity = false
    }

    fun sendTestAlertAndLiveActivity(hostName: String = "我的电脑") {
        alert("test", "hsocial 通知测试 · $hostName", "通知通道正常！后续待审批与任务完成会即时提醒。", null, null, "inbox")
        updateLiveActivity(
            LiveActivityPresentation(
                hostName,
                "",
                "实时状态预览",
                "正在同步远程任务与审批状态…",
                "running",
                1,
                0,
                "hsocial",
                null,
                "",
                routeKind = "inbox",
            ),
            12,
        )
    }
}
