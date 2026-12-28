package app.hsocial.mobile

import android.app.Application
import androidx.lifecycle.*
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.AppUpdateChecker
import app.hsocial.mobile.core.notifications.NotificationManager
import app.hsocial.mobile.designsystem.MarkdownCache
import app.hsocial.mobile.features.conversation.ArtifactLinkExtractor
import app.hsocial.mobile.features.conversation.BotPresentationCache
import kotlinx.coroutines.*

class HsocialApplication : Application(), DefaultLifecycleObserver {
    companion object {
        lateinit var updater: AppUpdateChecker
            private set
    }

    private var background: Job? = null

    override fun onCreate() {
        super<Application>.onCreate()
        NotificationManager.initialize(this)
        AppModel.initialize(this)
        updater = AppUpdateChecker(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        background?.cancel()
        NotificationManager.shared.refreshAuthorizationStatus()
        AppModel.shared.handleForegroundActive()
        owner.lifecycleScope.launch { updater.check() }
    }

    override fun onStop(owner: LifecycleOwner) {
        background =
            owner.lifecycleScope.launch {
                delay(20000)
                AppModel.shared.suspendAll()
            }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MarkdownCache.clear()
        ArtifactLinkExtractor.clearCache()
        BotPresentationCache.clear()
        AppModel.shared.releaseUnusedMemory()
    }
}
