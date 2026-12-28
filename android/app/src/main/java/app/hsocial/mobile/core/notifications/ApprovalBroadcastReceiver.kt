package app.hsocial.mobile.core.notifications

import android.content.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import app.hsocial.mobile.app.AppModel
import kotlinx.coroutines.*

class ApprovalBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val decision = intent.action?.takeIf { it == "allow_once" || it == "reject" } ?: return
        val parts =
            intent.data?.takeIf { it.scheme == "hsocial" && it.host == "approval" }?.pathSegments
                ?: return
        if (parts.size != 3 || parts.any { it.isBlank() }) return
        val result = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                withTimeout(8500) {
                    AppModel.shared.respondFromLiveActivity(parts[0], parts[1], parts[2], decision)
                }
            } catch (_: Exception) {
                NotificationManager.shared.showLiveActivityNote("没有提交成功，请打开 App 处理")
            } finally {
                try {
                    if (
                        !ProcessLifecycleOwner.get()
                            .lifecycle
                            .currentState
                            .isAtLeast(Lifecycle.State.STARTED)
                    )
                        AppModel.shared.suspendAll()
                } finally {
                    result.finish()
                }
            }
        }
    }
}
