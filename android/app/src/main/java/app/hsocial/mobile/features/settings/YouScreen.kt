package app.hsocial.mobile.features.settings

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.app.AppUpdateSheet
import app.hsocial.mobile.core.AppExternalLinks
import app.hsocial.mobile.core.AppUpdateChecker
import app.hsocial.mobile.core.IssueFeedbackCategory
import app.hsocial.mobile.core.notifications.NotificationManager
import app.hsocial.mobile.core.store.DeviceIdentity
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.CardRow
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.Chevron
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 「我」页面 + 快速全局搜索弹层 + 上手引导弹层（1:1 复刻 iOS YouView.swift）。
 */
@Composable
fun YouScreen(
    model: AppModel,
    updater: AppUpdateChecker,
    appearanceMode: Int,
    onAppearanceChange: (Int) -> Unit,
    onNavigate: (AppRoute) -> Unit,
    onAddComputer: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val nm = NotificationManager.shared
    val updateState by updater.state.collectAsState()
    val uiTick by model.uiTick.collectAsState()
    val starCount by model.githubStarCount.collectAsState()

    var showRenameDialog by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf(DeviceIdentity.deviceName(context)) }
    var nameVersion by remember { mutableIntStateOf(0) }
    var showGuideSheet by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var showFeedbackSheet by remember { mutableStateOf(false) }

    val deviceName = remember(nameVersion, uiTick) { DeviceIdentity.deviceName(context) }
    val totalSessions = remember(model.controlTargets, uiTick) {
        model.controlTargets.sumOf { model.sessions(it.hostId, it.viaHostId).size }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.desk)) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 20.dp),
        ) {
            Text("我", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = c.ink)
        }

        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = if (model.allPendingItems.isNotEmpty()) 120.dp else 36.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 1. 本机身份卡
            item(key = "identity_$nameVersion-$uiTick") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(52.dp).clip(CircleShape).background(c.subtle),
                            ) {
                                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = c.ink, modifier = Modifier.size(26.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(if (model.onlineCount > 0) c.online else c.faint)
                                    .border(2.dp, c.card, CircleShape),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(deviceName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                IconButton(
                                    onClick = {
                                        draftName = deviceName
                                        showRenameDialog = true
                                    },
                                    modifier = Modifier.size(26.dp),
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "修改本机名称", tint = c.ink3, modifier = Modifier.size(15.dp))
                                }
                            }
                            Text(
                                text = "${DeviceIdentity.osDescription} · 指纹 ${model.identity.deviceId.take(8)}",
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = c.ink3,
                            )
                        }
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatCell("${model.onlineCount}/${model.runtimes.size}", "在线设备", Modifier.weight(1f))
                        StatCell("$totalSessions", "远程对话", Modifier.weight(1f))
                        StatCell("${model.allPendingItems.size}", "待你处理", Modifier.weight(1f), highlight = model.allPendingItems.isNotEmpty())
                    }
                }
            }

            // 2. 电脑与连接
            item(key = "computers_$uiTick") {
                CardSection(
                    title = "电脑与连接 ${model.runtimes.size}",
                    trailing = {
                        Text(
                            text = "管理",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.link,
                            modifier = Modifier.clickable { onNavigate(AppRoute.Computers) },
                        )
                    },
                ) {
                    model.runtimes.forEachIndexed { idx, rt ->
                        if (idx > 0) RowDivider(inset = 58.dp)
                        val ver = rt.host.version.takeIf(String::isNotEmpty)?.let { " · v$it" }.orEmpty()
                        val badgeText = when {
                            rt.host.wasRemoved -> "已撤销"
                            rt.isConnected -> {
                                val t = rt.connection.activeTransport?.compactBadgeLabel ?: "在线"
                                val ms = rt.connection.latencyMs?.let { " · $it ms" }.orEmpty()
                                "$t$ms"
                            }
                            else -> rt.state.shortLabel
                        }
                        CardRow(
                            title = rt.host.name,
                            detail = "${rt.host.platformDisplayName}$ver",
                            onClick = { onNavigate(AppRoute.Computers) },
                            lead = {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.subtle),
                                ) {
                                    HostGlyph(rt.host.platform, size = 18.dp, tint = c.ink)
                                }
                            },
                            trail = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (rt.host.isLinuxNode) StatusChip("Linux", tone = StatusChipTone.Neutral)
                                    StatusChip(badgeText, tone = if (rt.isConnected) StatusChipTone.Good else StatusChipTone.Neutral)
                                    Chevron()
                                }
                            },
                        )
                    }
                    if (model.runtimes.isNotEmpty()) RowDivider(inset = 58.dp)
                    CardRow(
                        title = "添加电脑或 Linux 服务器",
                        onClick = onAddComputer,
                        lead = { IconTile(Icons.Rounded.AddCircleOutline, c.link, size = 36.dp) },
                        trail = { Chevron() },
                    )
                }
            }

            // 3. 连接与安全
            item(key = "security") {
                CardSection(title = "连接与安全") {
                    CardRow(
                        title = "快速上手与连接引导",
                        detail = "局域网直连、Linux 无头节点与排障手册",
                        onClick = { showGuideSheet = true },
                        lead = { IconTile(Icons.Rounded.Book, c.link, size = 36.dp) },
                        trail = { Chevron() },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "加密协议",
                        lead = { IconTile(Icons.Rounded.Lock, c.ok, size = 36.dp) },
                        trail = { Text("Noise IK · ChaChaPoly", fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.ink3) },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "手机权限",
                        lead = { IconTile(Icons.Rounded.VerifiedUser, c.orange, size = 36.dp) },
                        trail = { Text("在电脑的设备页调整", fontSize = 13.sp, color = c.ink3) },
                    )
                }
            }

            // 4. 通知与实时状态
            item(key = "notifications_${nm.authorizationStatus}") {
                CardSection(title = "通知与实时状态") {
                    CardRow(
                        title = "系统通知权限",
                        detail = if (nm.liveActivitiesEnabled) "通知与常驻实时状态已开启" else "开启后可在通知栏直接审批操作",
                        lead = { IconTile(Icons.Rounded.Notifications, c.orange, size = 36.dp) },
                        trail = {
                            if (nm.authorizationStatus) {
                                StatusChip("已允许", tone = StatusChipTone.Good)
                            } else {
                                PillButton(
                                    text = "开启",
                                    solid = true,
                                    onClick = {
                                        val act = context as? Activity
                                        if (act != null) nm.requestAuthorization(act) else nm.openSystemSettings()
                                    },
                                )
                            }
                        },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "操作审批提醒",
                        lead = { IconTile(Icons.Rounded.NotificationsActive, c.attentionDot, size = 36.dp) },
                        trail = {
                            Switch(
                                checked = nm.approvalAlertsEnabled,
                                onCheckedChange = { nm.approvalAlertsEnabled = it },
                            )
                        },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "任务完成与失败提醒",
                        lead = { IconTile(Icons.Rounded.Notifications, c.ok, size = 36.dp) },
                        trail = {
                            Switch(
                                checked = nm.completionAlertsEnabled,
                                onCheckedChange = { nm.completionAlertsEnabled = it },
                            )
                        },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "通知栏常驻实时状态",
                        detail = "常驻状态栏通知实时展示运行进度与快捷审批",
                        lead = { IconTile(Icons.Rounded.AutoAwesome, c.violet, size = 36.dp) },
                        trail = {
                            Switch(
                                checked = nm.liveActivityEnabled,
                                onCheckedChange = { nm.liveActivityEnabled = it },
                            )
                        },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "发送测试通知与实时状态预览",
                        onClick = {
                            nm.sendTestAlertAndLiveActivity(model.runtimes.firstOrNull()?.host?.name ?: "我的电脑")
                            model.showToast("bell.fill", "已发送测试通知")
                        },
                        lead = { IconTile(Icons.Rounded.NotificationsActive, c.link, size = 36.dp) },
                        trail = { Chevron() },
                    )
                }
            }

            // 5. 偏好设置
            item(key = "prefs_$appearanceMode-$nameVersion") {
                CardSection(title = "偏好设置") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Text("外观模式", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.ink)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.subtle).padding(3.dp),
                        ) {
                            listOf(0 to "跟随系统", 1 to "浅色", 2 to "深色").forEach { (value, label) ->
                                val active = appearanceMode == value
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (active) c.raised else Color.Transparent)
                                        .clickable { onAppearanceChange(value) },
                                ) {
                                    Text(label, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = if (active) c.ink else c.ink3)
                                }
                            }
                        }
                    }
                    RowDivider(inset = 16.dp)
                    CardRow(
                        title = "本机名称",
                        onClick = {
                            draftName = deviceName
                            showRenameDialog = true
                        },
                        lead = { IconTile(Icons.Rounded.Edit, c.ink2, size = 36.dp) },
                        trail = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(deviceName, fontSize = 13.5.sp, color = c.ink3)
                                Chevron()
                            }
                        },
                    )
                }
            }

            // 6. 关于
            item(key = "about_${updateState.available?.versionKey}-${updateState.isChecking}") {
                CardSection(
                    title = "关于",
                    note = "私钥保存在本机安全存储中且不随云端备份；同局域网默认加密直连，远程私有中继仅转发分桶密文。",
                ) {
                    CardRow(
                        title = "设备指纹",
                        detail = model.identity.deviceId,
                        onClick = {
                            clipboard.setText(AnnotatedString(model.identity.deviceId))
                            model.showToast("doc.on.doc", "已复制设备指纹")
                        },
                        lead = { IconTile(Icons.Rounded.Fingerprint, c.ink2, size = 36.dp) },
                        trail = { Icon(Icons.Rounded.ContentCopy, contentDescription = "复制", tint = c.ink3, modifier = Modifier.size(16.dp)) },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "版本",
                        lead = { IconTile(Icons.Rounded.SystemUpdate, c.ink2, size = 36.dp) },
                        trail = { Text(updater.currentDisplayVersion, fontSize = 13.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3) },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "检查更新",
                        onClick = {
                            if (updateState.available != null) {
                                showUpdateSheet = true
                            } else {
                                scope.launch {
                                    when (val res = updater.check(force = true)) {
                                        is AppUpdateChecker.ManualCheckOutcome.UpdateAvailable -> showUpdateSheet = true
                                        AppUpdateChecker.ManualCheckOutcome.UpToDate ->
                                            model.showToast("checkmark.circle.fill", "当前已是最新版本（${updater.currentDisplayVersion}）")
                                        is AppUpdateChecker.ManualCheckOutcome.Failed ->
                                            model.showToast("exclamationmark.triangle.fill", res.message, isError = true)
                                    }
                                }
                            }
                        },
                        lead = { IconTile(Icons.Rounded.SystemUpdate, c.link, size = 36.dp) },
                        trail = {
                            when {
                                updateState.isChecking -> Text("检查中…", fontSize = 13.sp, color = c.ink3)
                                updateState.available != null -> StatusChip("发现 ${updateState.available!!.displayVersion}", tone = StatusChipTone.Attention)
                                else -> Chevron()
                            }
                        },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "反馈问题 / 提交 Issue",
                        detail = "提交 Bug 或建议到 GitHub 主仓库（附带脱敏环境信息）",
                        onClick = { showFeedbackSheet = true },
                        lead = { IconTile(Icons.Rounded.BugReport, c.orange, size = 36.dp) },
                        trail = { Chevron() },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "开源仓库 · 给 hsocial 点个 Star",
                        detail = "AGPL-3.0 开源免费 · 支持持续迭代与下载桌面端",
                        onClick = { uriHandler.openUri(AppExternalLinks.githubRepoURL) },
                        lead = { IconTile(Icons.Rounded.Star, c.ink, size = 36.dp) },
                        trail = {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                val stars = starCount
                                if (stars != null && stars > 0) {
                                    StatusChip("★ $stars", tone = StatusChipTone.Neutral)
                                }
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                            }
                        },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "技术支持与使用文档",
                        onClick = { uriHandler.openUri(AppExternalLinks.supportURL) },
                        lead = { IconTile(Icons.AutoMirrored.Rounded.HelpOutline, c.link, size = 36.dp) },
                        trail = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp)) },
                    )
                    RowDivider(inset = 62.dp)
                    CardRow(
                        title = "隐私政策",
                        onClick = { uriHandler.openUri(AppExternalLinks.privacyURL) },
                        lead = { IconTile(Icons.Rounded.Policy, c.ok, size = 36.dp) },
                        trail = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp)) },
                    )
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("修改本机名称") },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    placeholder = { Text("输入显示在电脑端的名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    model.renameThisDevice(draftName)
                    nameVersion++
                    model.showToast("checkmark.circle.fill", "已同步本机名称")
                    showRenameDialog = false
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("取消") }
            },
        )
    }

    if (showGuideSheet) {
        SetupGuideSheet(
            onAddComputer = {
                showGuideSheet = false
                onAddComputer()
            },
            onDismiss = { showGuideSheet = false },
        )
    }

    if (showUpdateSheet && updateState.available != null) {
        AppUpdateSheet(
            updater = updater,
            info = updateState.available!!,
            onCopyLink = { model.showToast("doc.on.doc", "已复制下载链接") },
            onDismiss = { showUpdateSheet = false },
        )
    }

    if (showFeedbackSheet) {
        FeedbackIssueSheet(
            model = model,
            updater = updater,
            onDismiss = { showFeedbackSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedbackIssueSheet(
    model: AppModel,
    updater: AppUpdateChecker,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current

    var category by remember { mutableStateOf(IssueFeedbackCategory.Bug) }
    var title by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }

    val transportSummary = remember(model.runtimes, model.onlineCount) {
        val connected = model.runtimes.filter { it.isConnected }
        when {
            connected.isEmpty() -> "未连接"
            connected.all { it.connection.activeTransport?.isLan == true } -> "局域网直连"
            connected.any { it.connection.activeTransport?.isLan == true } -> "局域网与中继混合"
            else -> "加密中继"
        }
    }
    val deviceModel = remember {
        listOf(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
            .map { it.orEmpty().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
            .ifEmpty { "Android" }
    }
    val diagnostics = remember(updater.currentDisplayVersion, deviceModel, model.onlineCount, model.hosts.size, transportSummary) {
        AppExternalLinks.diagnosticSummary(
            appVersion = updater.currentDisplayVersion,
            osVersion = "Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})",
            deviceModel = deviceModel,
            onlineHosts = model.onlineCount,
            totalHosts = model.hosts.size,
            transportSummary = transportSummary,
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("反馈问题 / 提交 Issue", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
                }
            }
            item {
                FilterTabs(
                    items = IssueFeedbackCategory.entries.map { it to it.label },
                    selection = category,
                    onSelect = { category = it },
                )
            }
            item {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("问题标题（选填）") },
                    placeholder = { Text("例如：远程桌面横屏点击位置偏移") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                OutlinedTextField(
                    value = detail,
                    onValueChange = { detail = it },
                    minLines = 3,
                    maxLines = 6,
                    label = { Text("详细说明与复现步骤（选填）") },
                    placeholder = { Text("也可以留空，跳转 GitHub 后再补充截图与说明") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = c.ok, modifier = Modifier.size(15.dp))
                        Text("自动附带的脱敏环境信息", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    }
                    Text(
                        text = diagnostics,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.ink2,
                    )
                    Text(
                        text = "不包含密钥、设备指纹、主机名、IP、中继地址或聊天内容。",
                        fontSize = 11.5.sp,
                        color = c.ink3,
                    )
                }
            }
            item {
                SolidPrimaryButton(
                    onClick = {
                        val url = AppExternalLinks.issueReportURL(
                            category = category,
                            title = title,
                            description = detail,
                            diagnostics = diagnostics,
                        )
                        uriHandler.openUri(url)
                        onDismiss()
                    },
                    height = 48.dp,
                    radius = 14.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("前往 GitHub 主仓库提交 Issue")
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    QuietButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(diagnostics))
                            model.showToast("doc.on.doc", "已复制脱敏诊断信息")
                        },
                        height = 40.dp,
                        radius = 12.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("复制诊断信息")
                    }
                    QuietButton(
                        onClick = { uriHandler.openUri(AppExternalLinks.githubIssuesURL) },
                        height = 40.dp,
                        radius = 12.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("查看已有 Issue")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier, highlight: Boolean = false) {
    val c = Theme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = if (highlight) c.attentionText else c.ink)
        Text(label, fontSize = 12.sp, color = c.ink3)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetupGuideSheet(
    onAddComputer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val uriHandler = LocalUriHandler.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("快速上手与连接引导", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
            }
            GuideCard("1. Windows / Mac 局域网直连", "在电脑端 hsocial 打开「设备与 Agent」→「配对与管理设备」，开启连接后用手机扫码即可，同局域网或 Tailscale 下无需中继。")
            GuideCard("2. Linux 7×24 服务器与私有中继", "在服务器启动无头节点 `daemon.mjs`，如需公网访问可部署自带的零知识中继并生成 8 位短码或配对链接。")
            GuideCard("3. 局域网连接排查", "确保手机与电脑在同一 Wi-Fi，Windows 放行 18642 端口，代理工具 TUN 模式放行局域网网段。")
            SolidPrimaryButton(onClick = onAddComputer, height = 46.dp, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("立即添加新设备")
            }
            SecondaryRingButton(onClick = { uriHandler.openUri(AppExternalLinks.githubQuickStartURL) }, height = 44.dp, modifier = Modifier.fillMaxWidth()) {
                Text("打开 GitHub 完整文档")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun GuideCard(title: String, body: String) {
    val c = Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp)) {
        Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Text(body, fontSize = 13.sp, lineHeight = 19.sp, color = c.ink2)
    }
}

/**
 * 全局快速搜索弹层（1:1 复刻 iOS QuickSearchSheet）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickSearchSheet(
    model: AppModel,
    onOpenSession: (hostId: String, viaHostId: String?, sessionId: String) -> Unit,
    onOpenBot: (hostId: String, viaHostId: String?, botId: String) -> Unit,
    onOpenFile: (hostId: String, viaHostId: String?, target: String, name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val uiTick by model.uiTick.collectAsState()
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase(Locale.ROOT)

    val bots = remember(model.scopedBots, q, uiTick) {
        model.scopedBots.filter {
            q.isEmpty() || it.bot.name.lowercase(Locale.ROOT).contains(q) || it.bot.handle.lowercase(Locale.ROOT).contains(q)
        }.take(8)
    }
    val files = remember(model.scopedFiles, q, uiTick) {
        model.scopedFiles.filter {
            q.isEmpty() || it.file.name.lowercase(Locale.ROOT).contains(q) || it.hostName.lowercase(Locale.ROOT).contains(q)
        }.take(12)
    }
    val sessions = remember(model.scopedControlTargets, q, uiTick) {
        model.scopedControlTargets.flatMap { t ->
            model.sessions(t.hostId, t.viaHostId)
                .filter { q.isEmpty() || it.title.lowercase(Locale.ROOT).contains(q) || it.line.lowercase(Locale.ROOT).contains(q) }
                .map { t to it }
        }.take(20)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("搜索", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索个人助理、文件报告或对话") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            ) {
                if (bots.isNotEmpty()) {
                    item { Text("个人助理", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }
                    items(bots, key = { "b_${it.id}" }) { item ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.card)
                                .clickable { onOpenBot(item.hostId, item.viaHostId, item.bot.id) }
                                .padding(12.dp),
                        ) {
                            IconTile(Icons.Rounded.AutoAwesome, Color(item.bot.accentColorHex.toLong() or 0xFF000000), size = 34.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${item.bot.name}  @${item.bot.handle}", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.hostName, fontSize = 12.sp, color = c.ink3)
                            }
                        }
                    }
                }
                if (files.isNotEmpty()) {
                    item { Text("文件与报告", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }
                    items(files, key = { "f_${it.id}" }) { item ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.card)
                                .clickable { onOpenFile(item.hostId, item.viaHostId, item.file.relPath, item.file.name) }
                                .padding(12.dp),
                        ) {
                            IconTile(Icons.Rounded.Description, c.link, size = 34.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.file.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${item.hostName} · ${item.file.kindLabel} · ${item.file.sizeText}", fontSize = 12.sp, color = c.ink3)
                            }
                        }
                    }
                }
                if (sessions.isNotEmpty()) {
                    item { Text("对话", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }
                    items(sessions, key = { "s_${it.first.hostId}_${it.second.id}" }) { (target, s) ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.card)
                                .clickable { onOpenSession(target.hostId, target.viaHostId, s.id) }
                                .padding(12.dp),
                        ) {
                            AgentDisc(s.agentId, size = 28.dp, waiting = s.needsYou, running = s.running, remote = target.isProxied, cutoutColor = c.card)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.title.ifBlank { "未命名对话" }, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${target.name} · ${Format.relative(s.updatedAt)}", fontSize = 12.sp, color = c.ink3)
                            }
                        }
                    }
                }
                if (bots.isEmpty() && files.isEmpty() && sessions.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                            Text("没有匹配的结果", fontSize = 14.sp, color = c.ink3)
                        }
                    }
                }
            }
        }
    }
}
