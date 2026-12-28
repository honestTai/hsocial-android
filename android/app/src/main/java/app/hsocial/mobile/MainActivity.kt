package app.hsocial.mobile

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.MainShellScreen
import app.hsocial.mobile.core.notifications.NotificationManager
import app.hsocial.mobile.core.store.PairingLink
import app.hsocial.mobile.designsystem.HsocialTheme
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.ToastBanner
import app.hsocial.mobile.designsystem.ToastMessage as UiToastMessage
import app.hsocial.mobile.features.pairing.PairingFlowScreen

/**
 * 主入口 Activity（1:1 复刻 iOS HsocialMobileApp.swift + OrientationGate）：
 * - 针对安卓各类挖孔/水滴/刘海/曲面屏：顶部状态栏与底栏仅填充纯色背景，所有业务内容被严格限制在
 *   `displayCutout ∪ systemBars` 之外的规整矩形安全区内（横竖屏均零遮挡、零裁切、无黑条）；
 * - 只有遥控页面（darkPages > 0）允许横屏、强制深色并保持屏幕常亮，其余页面固定竖屏；
 * - 接管 hsocial://live?...（通知深链）与 hsocial://pair#...（一键配对链接）；
 * - 顶层悬浮 ToastBanner 与初始连接/更新检查。
 */
class MainActivity : ComponentActivity() {
    private var pendingPairingLink by mutableStateOf<PairingLink?>(null)
    private var linkError by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingUri(intent?.data)
        }

        val prefs = getSharedPreferences("hsocial", Context.MODE_PRIVATE)

        setContent {
            val model = AppModel.shared
            val updater = HsocialApplication.updater
            val darkPages by model.darkPagesFlow.collectAsState()
            val toast by model.toastFlow.collectAsState()
            var appearanceMode by remember { mutableIntStateOf(prefs.getInt("appearance.mode", 0)) }

            val systemDark = isSystemInDarkTheme()
            val useDark = darkPages > 0 || when (appearanceMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }

            // OrientationGate + 屏幕常亮 + 系统栏亮/暗图标同步
            LaunchedEffect(darkPages, useDark) {
                val targetOrientation = if (darkPages > 0) {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
                if (requestedOrientation != targetOrientation) {
                    requestedOrientation = targetOrientation
                }
                if (darkPages > 0) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val barStyle = if (useDark) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            // 启动连接与更新检查
            LaunchedEffect(Unit) {
                model.connectAll()
                updater.check()
            }

            HsocialTheme(darkTheme = useDark) {
                val c = Theme.colors
                val topBg = if (darkPages > 0) Color.Black else c.desk
                val bottomBg = if (darkPages > 0) Color.Black else c.raised
                val topCutoutInsets = WindowInsets.displayCutout.union(WindowInsets.systemBars)
                val sideInsets = topCutoutInsets.only(WindowInsetsSides.Horizontal)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(topBg),
                ) {
                    // 顶部纯色安全带：严格把全部页面推到状态栏与任何刘海/挖孔之下，同时不留黑条
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(topBg)
                            .windowInsetsTopHeight(topCutoutInsets),
                    )

                    // 规整矩形安全内容区（横屏左右挖孔/水滴也完全避让，并消费 systemBars + displayCutout 防止子 Scaffold 重复留白）
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .windowInsetsPadding(sideInsets)
                            .consumeWindowInsets(topCutoutInsets),
                    ) {
                        MainShellScreen(
                            model = model,
                            updater = updater,
                            appearanceMode = appearanceMode,
                            onAppearanceChange = { next ->
                                appearanceMode = next
                                prefs.edit().putInt("appearance.mode", next).apply()
                            },
                        )

                        // 顶层配对深链全屏页
                        BackHandler(enabled = pendingPairingLink != null) {
                            pendingPairingLink = null
                        }
                        pendingPairingLink?.let { link ->
                            Box(modifier = Modifier.fillMaxSize().zIndex(80f)) {
                                PairingFlowScreen(
                                    model = model,
                                    initialLink = link,
                                    onDismiss = { pendingPairingLink = null },
                                )
                            }
                        }

                        // 顶部悬浮 Toast 提示条
                        androidx.compose.animation.AnimatedVisibility(
                            visible = toast != null,
                            enter = slideInVertically { -it } + fadeIn(),
                            exit = slideOutVertically { -it } + fadeOut(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp, start = 16.dp, end = 16.dp)
                                .zIndex(99f),
                        ) {
                            toast?.let { msg ->
                                ToastBanner(
                                    toast = UiToastMessage(
                                        text = msg.text,
                                        isError = msg.isError,
                                        id = msg.id.mostSignificantBits,
                                    ),
                                )
                            }
                        }
                    }

                    // 底部纯色导航安全带：与底部 Tab 栏融为一体，规避三键导航与小白条重叠
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bottomBg)
                            .windowInsetsBottomHeight(topCutoutInsets),
                    )
                }

                linkError?.let { err ->
                    AlertDialog(
                        onDismissRequest = { linkError = null },
                        title = { Text("无法配对") },
                        text = { Text(err) },
                        confirmButton = {
                            TextButton(onClick = { linkError = null }) { Text("好") }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingUri(intent.data)
    }

    private fun handleIncomingUri(uri: Uri?) {
        if (uri == null) return
        if (NotificationManager.shared.handleDeepLink(uri)) return
        val raw = uri.toString()
        if (uri.scheme.equals("hsocial", ignoreCase = true) || raw.contains("hsocial://pair", ignoreCase = true)) {
            try {
                pendingPairingLink = PairingLink.parse(raw)
            } catch (e: Exception) {
                linkError = e.message ?: "配对链接无效"
            }
        }
    }
}
