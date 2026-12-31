package app.hsocial.mobile.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.hsocial.mobile.core.AppUpdateChecker
import app.hsocial.mobile.core.AppUpdateInfo
import app.hsocial.mobile.core.store.PairingLink
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Locale

enum class PairingInputMode(val label: String) {
    Scan("扫码"),
    Code("8 位配对码"),
    Link("配对链接"),
}

private enum class GuideScenario(val title: String) {
    Desktop("Windows / Mac"),
    Linux("Linux 服务器"),
}

/**
 * 未配对任何设备时的引导页（1:1 复刻 iOS WelcomeView）。
 */
@Composable
fun WelcomeScreen(
    onStartPairing: (PairingInputMode?) -> Unit,
    onQuickLink: (PairingLink) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    var scenario by remember { mutableStateOf(GuideScenario.Desktop) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(c.desk),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(c.subtle),
            ) {
                Icon(
                    imageVector = if (scenario == GuideScenario.Desktop) Icons.Rounded.Devices else Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = c.ink,
                    modifier = Modifier.size(34.dp),
                )
            }

            Text(
                text = "hsocial 设备互联",
                fontSize = 27.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
            )

            Text(
                text = "远程连接你的电脑或 7×24 Linux 无头服务器：实时跟进智能体对话、一键审批写入操作、随时预览产出文档。",
                fontSize = 14.5.sp,
                lineHeight = 21.sp,
                color = c.ink2,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(c.subtle)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = c.ok, modifier = Modifier.size(14.dp))
                Text(
                    text = "Noise 端到端加密 · 局域网零配置直连 · 私有中继可选",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.ink3,
                )
            }

            // 分段场景切换
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(c.subtle)
                    .padding(3.dp),
            ) {
                GuideScenario.entries.forEach { item ->
                    val active = scenario == item
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .then(
                                if (active) {
                                    Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(c.raised)
                                        .border(0.5.dp, c.line, RoundedCornerShape(10.dp))
                                } else {
                                    Modifier.clip(RoundedCornerShape(10.dp))
                                },
                            )
                            .clickable { scenario = item },
                    ) {
                        Icon(
                            imageVector = if (item == GuideScenario.Desktop) Icons.Rounded.LaptopMac else Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = if (active) c.ink else c.ink3,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = item.title,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (active) c.ink else c.ink3,
                        )
                    }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .surfaceCard(radius = 18.dp, padding = 16.dp),
            ) {
                if (scenario == GuideScenario.Desktop) {
                    WelcomeStepRow(1, "在电脑左侧点「设备与 Agent」→「配对与管理设备」，开启连接并生成配对码")
                    WelcomeStepRow(2, "确认手机与电脑在同一 Wi-Fi 或 Tailscale（无需任何中继）")
                    WelcomeStepRow(3, "点击下方扫码，在电脑弹窗核对 6 位数字并点「允许」")
                } else {
                    WelcomeStepRow(1, "在 Linux 服务器启动无头节点（可选开启内置私有零知识中继）")
                    WelcomeStepRow(2, "运行 pair 命令获取配对链接或 8 位短码")
                    WelcomeStepRow(3, "在下方扫码、输入 8 位短码或粘贴链接，核对 6 位码放行")
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            SolidPrimaryButton(
                onClick = { onStartPairing(PairingInputMode.Scan) },
                height = 50.dp,
                radius = 16.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (scenario == GuideScenario.Desktop) "扫码添加电脑" else "扫码添加 Linux 服务器", fontSize = 15.5.sp)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                SecondaryRingButton(
                    onClick = { onStartPairing(PairingInputMode.Code) },
                    height = 44.dp,
                    radius = 14.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Pin, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("8 位短码")
                }
                SecondaryRingButton(
                    onClick = {
                        val text = clipboard.getText()?.text
                        val parsed = text?.let { runCatching { PairingLink.parse(it) }.getOrNull() }
                        if (parsed != null) onQuickLink(parsed) else onStartPairing(PairingInputMode.Link)
                    },
                    height = 44.dp,
                    radius = 14.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("粘贴链接")
                }
            }
        }
    }
}

@Composable
private fun WelcomeStepRow(number: Int, text: String) {
    val c = Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.Top) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(c.primaryFill),
        ) {
            Text("$number", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.primaryLabel)
        }
        Text(text, fontSize = 14.5.sp, lineHeight = 20.sp, color = c.ink, modifier = Modifier.weight(1f))
    }
}

/**
 * 首页顶部更新横幅（1:1 复刻 iOS AppUpdateBanner）。
 */
@Composable
fun AppUpdateBanner(
    info: AppUpdateInfo,
    mandatory: Boolean,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .background(c.card)
            .border(0.6.dp, c.line, RoundedCornerShape(15.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(c.primaryFill),
        ) {
            Icon(Icons.Rounded.ArrowCircleDown, contentDescription = null, tint = c.primaryLabel, modifier = Modifier.size(19.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("发现新版本 ${info.displayVersion}", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (mandatory) {
                    Text(
                        text = "重要更新",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.attentionText,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.attentionTint)
                            .padding(horizontal = 6.dp, vertical = 1.5.dp),
                    )
                }
            }
            Text(info.summaryLine, fontSize = 12.sp, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(28.dp)
                .clip(CircleShape)
                .background(c.primaryFill)
                .padding(horizontal = 10.dp),
        ) {
            Text("更新", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.primaryLabel)
        }
        if (!mandatory) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "忽略本次更新提示", tint = c.ink3, modifier = Modifier.size(15.dp))
            }
        }
    }
}

private fun formatUpdateBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = 1024.0 * 1024.0
    return when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }
}

/**
 * 更新详情弹层（支持应用内 APK 远程下载、SHA-256 校验与系统安装器唤起）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppUpdateSheet(
    updater: AppUpdateChecker,
    info: AppUpdateInfo,
    onCopyLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val state by updater.state.collectAsState()
    val downloadState = state.downloadState
    val mandatory = info.isMandatory(updater.currentBuild)
    val inAppSupported = info.supportsInAppApkDownload

    DisposableEffect(lifecycleOwner, updater, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                updater.refreshInstallPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!mandatory) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(if (mandatory) "需要更新" else "发现新版本", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                if (!mandatory) {
                    TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .surfaceCard(radius = 18.dp, padding = 14.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.primaryFill),
                    ) {
                        Icon(Icons.Rounded.ArrowCircleDown, contentDescription = null, tint = c.primaryLabel, modifier = Modifier.size(28.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("hsocial ${info.displayVersion}", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        val metaParts = buildList {
                            add("当前 ${updater.currentDisplayVersion}")
                            info.size?.takeIf { it > 0L }?.let { add(formatUpdateBytes(it)) }
                            if (info.normalizedSha256 != null) add("SHA-256")
                        }
                        Text(metaParts.joinToString(" · "), fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("更新内容", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(start = 4.dp))
                    Text(
                        text = info.notes?.trim()?.ifEmpty { null } ?: "包含问题修复与体验优化，推荐更新到最新版本。",
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = c.ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .surfaceCard(radius = 16.dp, padding = 14.dp),
                    )
                }

                when (downloadState) {
                    is AppUpdateChecker.DownloadState.Downloading -> {
                        val total = downloadState.totalBytes
                        val loaded = downloadState.downloadedBytes
                        val progress = if (total > 0L) (loaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 14.dp, padding = 12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("正在下载安装包…", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                Spacer(Modifier.weight(1f))
                                val progressLabel = if (progress != null) {
                                    "${formatUpdateBytes(loaded)} / ${formatUpdateBytes(total)} · ${(progress * 100).toInt()}%"
                                } else {
                                    formatUpdateBytes(loaded)
                                }
                                Text(progressLabel, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                            }
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = c.inkFill,
                                    trackColor = c.subtle,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape),
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = c.inkFill,
                                    trackColor = c.subtle,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape),
                                )
                            }
                        }
                    }

                    AppUpdateChecker.DownloadState.Verifying -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 14.dp, padding = 12.dp),
                        ) {
                            Text("正在校验安装包完整性（SHA-256）…", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink)
                            LinearProgressIndicator(
                                color = c.inkFill,
                                trackColor = c.subtle,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape),
                            )
                        }
                    }

                    is AppUpdateChecker.DownloadState.ReadyToInstall -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 14.dp, padding = 12.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = if (downloadState.sha256Verified) c.successText else c.ink2,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = if (downloadState.sha256Verified) "安装包下载完成，SHA-256 校验通过" else "安装包下载完成，准备安装",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (downloadState.sha256Verified) c.successText else c.ink,
                                )
                            }
                            if (downloadState.needsUnknownSourcesPermission) {
                                Text(
                                    text = "请先在系统设置中开启「允许安装未知应用」，返回后点击下方立即安装。",
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = c.ink2,
                                )
                            }
                        }
                    }

                    is AppUpdateChecker.DownloadState.Failed -> {
                        Text(
                            text = downloadState.message,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = c.dangerText,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.dangerTint)
                                .border(0.6.dp, c.dangerBorder, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }

                    AppUpdateChecker.DownloadState.Idle -> Unit
                }
            }

            when (downloadState) {
                is AppUpdateChecker.DownloadState.Downloading,
                AppUpdateChecker.DownloadState.Verifying -> {
                    QuietButton(
                        onClick = { updater.cancelDownload() },
                        height = 46.dp,
                        radius = 14.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("取消下载")
                    }
                }

                is AppUpdateChecker.DownloadState.ReadyToInstall -> {
                    SolidPrimaryButton(
                        onClick = { scope.launch(Dispatchers.IO) { updater.installReadyApk(context, info) } },
                        height = 48.dp,
                        radius = 14.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (downloadState.needsUnknownSourcesPermission) "前往开启安装权限" else "立即安装")
                    }
                }

                AppUpdateChecker.DownloadState.Idle,
                is AppUpdateChecker.DownloadState.Failed -> {
                    SolidPrimaryButton(
                        onClick = {
                            if (inAppSupported) {
                                scope.launch { updater.downloadAndInstall(context, info) }
                            } else {
                                updater.openDownload(context, info)
                            }
                        },
                        height = 48.dp,
                        radius = 14.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = if (inAppSupported) Icons.Rounded.ArrowCircleDown else Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (inAppSupported && downloadState is AppUpdateChecker.DownloadState.Failed) {
                                "重新下载更新"
                            } else {
                                info.actionTitle
                            },
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (inAppSupported) {
                    QuietButton(
                        onClick = { updater.openDownload(context, info) },
                        height = 40.dp,
                        radius = 12.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("浏览器下载")
                    }
                }
                QuietButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(info.resolvedDownloadURL))
                        onCopyLink()
                    },
                    height = 40.dp,
                    radius = 12.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(if (inAppSupported) "复制链接" else "复制下载链接")
                }
                if (!mandatory) {
                    QuietButton(
                        onClick = {
                            updater.cancelDownload()
                            updater.skipCurrentUpdate()
                            onDismiss()
                        },
                        height = 40.dp,
                        radius = 12.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("暂不更新")
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
