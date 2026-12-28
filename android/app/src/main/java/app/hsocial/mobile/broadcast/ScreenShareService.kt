package app.hsocial.mobile.broadcast

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.projection.*
import android.os.*
import app.hsocial.mobile.R
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ScreenShareService : Service() {
    companion object {
        private const val channel = "screen-share"
        private const val notificationId = 1001

        private val _activeHostId = MutableStateFlow<String?>(null)
        val activeHostId: StateFlow<String?> = _activeHostId.asStateFlow()

        fun start(context: Context, hostId: String, resultCode: Int, data: Intent) {
            require(resultCode == Activity.RESULT_OK)
            context.startForegroundService(
                Intent(context, ScreenShareService::class.java)
                    .putExtra("hostId", hostId)
                    .putExtra("consent", data)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenShareService::class.java))
        }
    }

    private var projection: MediaProjection? = null
    private var encoder: ScreenEncoder? = null
    private var link: ScreenShareLink? = null
    private var inForeground = false
    private val callback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }

            override fun onCapturedContentResize(width: Int, height: Int) {
                encoder?.resize(width, height)
            }
        }

    override fun onBind(intent: Intent?) = null

    private fun buildNotification(title: String): Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(channel, "手机投屏", NotificationManager.IMPORTANCE_LOW)
        )
        val stop =
            PendingIntent.getService(
                this,
                notificationId,
                Intent(this, javaClass).setAction("stop"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val stopAction =
            Notification.Action.Builder(null, "停止投屏", stop).build()
        return Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_stat_hsocial)
            .setContentTitle(title)
            .setOngoing(true)
            .addAction(stopAction)
            .build()
    }

    private fun enterForeground(title: String) {
        val notification = buildNotification(title)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                notificationId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(notificationId, notification)
        }
        inForeground = true
    }

    @Suppress("DEPRECATION")
    private fun extractConsent(intent: Intent?): Intent? {
        if (intent == null) return null
        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra("consent", Intent::class.java)
        } else {
            intent.getParcelableExtra("consent")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            stopSelf()
            return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY

        val model = AppModel.shared
        val hostId = intent?.getStringExtra("hostId").orEmpty()
        val host = model.runtime(hostId)?.host
        val title = if (host != null) "正在投屏到 ${host.name}" else "正在准备手机投屏"

        try {
            // Android 12+ 要求通过 startForegroundService 拉起后尽快调用 startForeground，
            // 先完成前台挂载再执行后续校验，避免异常早退触发 ForegroundServiceDidNotStartInTimeException。
            enterForeground(title)

            val resolvedHost = requireNotNull(host) { "目标主机不可用" }
            val data = requireNotNull(extractConsent(intent)) { "缺少投屏授权凭证" }
            val capture =
                requireNotNull(
                    getSystemService(MediaProjectionManager::class.java)
                        ?.getMediaProjection(Activity.RESULT_OK, data)
                )
            projection = capture
            capture.registerCallback(callback, Handler(mainLooper))
            val metrics = resources.displayMetrics
            val video =
                ScreenEncoder(
                    capture,
                    metrics.widthPixels,
                    metrics.heightPixels,
                    metrics.densityDpi,
                ) {
                    stopSelf()
                }
            encoder = video
            _activeHostId.value = resolvedHost.id
            link =
                ScreenShareLink(resolvedHost, model.identity, video, applicationContext) {
                        model.showToast("display", it)
                        stopSelf()
                    }
                    .also {
                        it.connection.lanEndpointProvider = { model.lanDiscovery.endpoint(resolvedHost.id) }
                        it.start()
                    }
        } catch (_: Exception) {
            _activeHostId.value = null
            model.showToast("display", "无法启动投屏，请重新授权", true)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (Build.VERSION.SDK_INT < 34) {
            resources.displayMetrics.let { encoder?.resize(it.widthPixels, it.heightPixels) }
        }
    }

    override fun onDestroy() {
        _activeHostId.value = null
        link?.stop()
        link = null
        encoder?.release()
        encoder = null
        val capture = projection
        projection = null
        runCatching { capture?.unregisterCallback(callback) }
        runCatching { capture?.stop() }
        if (inForeground) {
            inForeground = false
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        super.onDestroy()
    }
}
