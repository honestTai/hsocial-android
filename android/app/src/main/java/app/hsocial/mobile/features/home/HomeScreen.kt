package app.hsocial.mobile.features.home

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.app.AppUpdateBanner
import app.hsocial.mobile.app.AppUpdateSheet
import app.hsocial.mobile.core.AppExternalLinks
import app.hsocial.mobile.core.AppUpdateChecker
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.ConversationFolder
import app.hsocial.mobile.core.ScheduledSessionGroup
import app.hsocial.mobile.core.SessionDigest
import app.hsocial.mobile.core.SessionTone
import app.hsocial.mobile.core.SessionTreeNode
import app.hsocial.mobile.core.relay.ConnectionState
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.hsocialOrbitColor
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.launch

private enum class HomeScope { Normal, Scheduled }

/**
 * 首页「对话」树（1:1 复刻 iOS HomeView.swift）：
 * 设备 -> 文件夹 -> 对话（含子智能体树 + 定时会话切换 + 演示工作台 + 更新横幅 + 待你处理条）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    model: AppModel,
    updater: AppUpdateChecker,
    onNavigate: (AppRoute) -> Unit,
    onReview: () -> Unit,
    onSearch: () -> Unit,
    onAddComputer: () -> Unit,
    onOpenDemo: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("hsocial", Context.MODE_PRIVATE) }

    val updateState by updater.state.collectAsState()
    val uiTick by model.uiTick.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showUpdateSheet by remember { mutableStateOf(false) }
    var homeScope by remember { mutableStateOf(HomeScope.Normal) }

    var collapsedKeys by remember {
        mutableStateOf(
            prefs.getString("home.collapsed", "").orEmpty()
                .split("\n")
                .filter(String::isNotBlank)
                .toSet(),
        )
    }

    fun toggleCollapse(key: String) {
        val next = if (key in collapsedKeys) collapsedKeys - key else collapsedKeys + key
        collapsedKeys = next
        prefs.edit().putString("home.collapsed", next.joinToString("\n")).apply()
    }

    val targets = model.controlTargets
    val pendingItems = model.allPendingItems

    val partitionedByTarget = remember(targets, uiTick) {
        targets.associate { t ->
            t.hostId to SessionDigest.partitionBySchedule(model.sessions(t.hostId, t.viaHostId))
        }
    }
    val normalCount = partitionedByTarget.values.sumOf { it.normal.size }
    val scheduledCount = partitionedByTarget.values.sumOf { it.scheduled.size }
    val scheduledWaitingOrRunning = partitionedByTarget.values.sumOf { p -> p.scheduled.count { it.needsYou || it.running } }

    val activeScope = if (scheduledCount == 0) HomeScope.Normal else homeScope
    LaunchedEffect(scheduledCount) {
        if (scheduledCount == 0) homeScope = HomeScope.Normal
    }

    val allOffline = model.runtimes.isNotEmpty() && model.runtimes.all { rt ->
        !rt.isConnected && rt.state != ConnectionState.Connecting && rt.state != ConnectionState.Reconnecting
    }

    Column(modifier = Modifier.fillMaxSize().background(c.desk)) {
        // 顶部栏
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 20.dp, end = 16.dp),
        ) {
            Text("对话", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val liveActiveCount = remember(targets, uiTick) {
                    model.liveTopology().liveTotalBeforeFilters
                }
                GlassCircleButton(
                    icon = Icons.Rounded.Hub,
                    contentDescription = "实时拓扑",
                    size = 40.dp,
                    badgeCount = liveActiveCount,
                    onClick = { onNavigate(AppRoute.LiveTopology) },
                )
                GlassCircleButton(
                    icon = Icons.Rounded.Search,
                    contentDescription = "搜索",
                    size = 40.dp,
                    onClick = onSearch,
                )
                GlassCircleButton(
                    icon = Icons.Rounded.QrCodeScanner,
                    contentDescription = "添加电脑",
                    size = 40.dp,
                    onClick = onAddComputer,
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                if (!refreshing) {
                    refreshing = true
                    refreshTick++
                    scope.launch {
                        try {
                            model.refreshAll()
                            updater.check(force = false)
                        } finally {
                            refreshing = false
                        }
                    }
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 34.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                // 1. 更新横幅
                val updateInfo = updateState.available
                if (updateInfo != null && updater.shouldShowBanner) {
                    item(key = "update_banner") {
                        AppUpdateBanner(
                            info = updateInfo,
                            mandatory = updater.isMandatory,
                            onOpen = { showUpdateSheet = true },
                            onDismiss = { updater.skipCurrentUpdate() },
                        )
                    }
                }

                // 2. 密钥库告警横幅
                model.identity.keychainError?.let { err ->
                    item(key = "keystore_warn") {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.warningTint)
                                .border(0.5.dp, c.warning.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = c.warning, modifier = Modifier.size(18.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("密钥存储暂时不可用（${err.javaClass.simpleName}）", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                Text("已保留原设备密钥未覆盖，请解锁设备后重新打开 App", fontSize = 12.sp, color = c.ink2)
                            }
                        }
                    }
                }

                // 3. 未配对空态
                if (model.hosts.isEmpty()) {
                    item(key = "empty_pair_hero") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 16.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.primaryFill),
                            ) {
                                Icon(Icons.Rounded.Devices, contentDescription = null, tint = c.primaryLabel, modifier = Modifier.size(21.dp))
                            }
                            Text("配对你的电脑或 Linux 服务器", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text(
                                text = "连接后可以在手机上继续编程、审批 AI 任务、查看报告或远程接管桌面。",
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = c.ink2,
                            )
                            SolidPrimaryButton(
                                onClick = onAddComputer,
                                height = 42.dp,
                                radius = 13.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("扫码 / 8 位短码配对", fontSize = 14.5.sp)
                            }
                            QuietButton(
                                onClick = onOpenDemo,
                                height = 40.dp,
                                radius = 12.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("免配对体验交互演示（Interactive Demo）", fontSize = 13.5.sp)
                            }
                        }
                    }

                    item(key = "empty_github_cta") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 15.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(c.subtle),
                                ) {
                                    Icon(Icons.Rounded.Code, contentDescription = null, tint = c.ink2, modifier = Modifier.size(17.dp))
                                }
                                Text("还没有安装电脑端？", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            }
                            Text(
                                text = "hsocial 完全开源免费（AGPL-3.0），支持 macOS、Windows 与 Linux 无头服务器。",
                                fontSize = 13.sp,
                                lineHeight = 18.5.sp,
                                color = c.ink2,
                            )
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(c.subtle)
                                    .clickable { uriHandler.openUri(AppExternalLinks.githubRepoURL) },
                            ) {
                                Text("前往 GitHub 获取免费电脑端", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                Spacer(Modifier.width(5.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = c.ink2, modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                } else {
                    // 4. 待你处理横条
                    if (pendingItems.isNotEmpty()) {
                        item(key = "needs_you_strip") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(c.attentionTint)
                                    .border(0.6.dp, c.attentionRing, RoundedCornerShape(13.dp))
                                    .clickable(onClick = onReview)
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(c.attentionDot))
                                Text("${pendingItems.size} 项需要你处理", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
                                Spacer(Modifier.weight(1f))
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.attentionText, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // 5. 全部离线横幅
                    if (allOffline) {
                        item(key = "offline_banner") {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.warningTint)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = c.warning, modifier = Modifier.size(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("设备未连接", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                    Text("确认电脑端或 Linux 节点在线，或检查中继与局域网状态", fontSize = 12.sp, color = c.ink2)
                                }
                                QuietButton(onClick = { model.runtimes.forEach { it.connection.reconnectNow() } }) {
                                    Text("重试", fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    // 6. 正常对话 / 定时会话切换胶囊
                    if (scheduledCount > 0) {
                        item(key = "scope_bar") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ScopeCapsule(
                                    active = activeScope == HomeScope.Normal,
                                    label = "正常对话 $normalCount",
                                    leadingDot = false,
                                    leadingIcon = null,
                                    onClick = { homeScope = HomeScope.Normal },
                                )
                                ScopeCapsule(
                                    active = activeScope == HomeScope.Scheduled,
                                    label = "定时会话 $scheduledCount",
                                    leadingDot = scheduledWaitingOrRunning > 0,
                                    leadingIcon = if (scheduledWaitingOrRunning == 0) Icons.Rounded.EventRepeat else null,
                                    onClick = { homeScope = HomeScope.Scheduled },
                                )
                            }
                        }
                    }

                    // 7. 设备对话树
                    if (activeScope == HomeScope.Normal) {
                        items(targets, key = { "dev_${it.id}" }) { target ->
                            DeviceTreeCard(
                                model = model,
                                target = target,
                                sessions = partitionedByTarget[target.hostId]?.normal.orEmpty(),
                                refreshTick = refreshTick,
                                collapsedKeys = collapsedKeys,
                                onToggleCollapse = ::toggleCollapse,
                                onNavigate = onNavigate,
                            )
                        }
                    } else {
                        val scheduledTargets = targets.filter { partitionedByTarget[it.hostId]?.scheduled.orEmpty().isNotEmpty() }
                        items(scheduledTargets, key = { "sched_${it.id}" }) { target ->
                            ScheduledDeviceTreeCard(
                                model = model,
                                target = target,
                                sessions = partitionedByTarget[target.hostId]?.scheduled.orEmpty(),
                                collapsedKeys = collapsedKeys,
                                onToggleCollapse = ::toggleCollapse,
                                onNavigate = onNavigate,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUpdateSheet && updateState.available != null) {
        AppUpdateSheet(
            updater = updater,
            info = updateState.available!!,
            onCopyLink = { model.showToast("doc.on.doc", "已复制下载链接") },
            onDismiss = { showUpdateSheet = false },
        )
    }
}

@Composable
private fun ScopeCapsule(
    active: Boolean,
    label: String,
    leadingDot: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(32.dp)
            .clip(CircleShape)
            .background(if (active) c.inkFill else c.card)
            .border(0.5.dp, if (active) Color.Transparent else c.line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        if (leadingDot) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.attentionDot))
        } else if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = if (active) c.onInkFill else c.ink2, modifier = Modifier.size(14.dp))
        }
        Text(label, fontSize = 13.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, color = if (active) c.onInkFill else c.ink2)
    }
}

@Composable
private fun DeviceTreeCard(
    model: AppModel,
    target: ControlTarget,
    sessions: List<SessionDigest>,
    refreshTick: Int,
    collapsedKeys: Set<String>,
    onToggleCollapse: (String) -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val projects = model.projects[target.hostId]
    val projRev = model.projectRevision(target)
    var loadFailed by remember(target.hostId) { mutableStateOf(false) }

    LaunchedEffect(target.id, target.usable, refreshTick, projRev) {
        if (!target.usable) return@LaunchedEffect
        loadFailed = false
        try {
            model.loadProjects(target)
        } catch (_: Exception) {
            if (model.projects[target.hostId] == null) loadFailed = true
        }
    }

    val open = target.hostId !in collapsedKeys
    val expandable = target.usable || projects != null || sessions.isNotEmpty()
    val waitingTotal = sessions.count { it.needsYou }
    val runningTotal = sessions.count { it.running && !it.needsYou }
    val folders = remember(projects, sessions) { ConversationFolder.group(projects, sessions) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (target.online) 1f else 0.55f)
            .clip(RoundedCornerShape(16.dp))
            .background(c.card)
            .border(0.5.dp, c.line, RoundedCornerShape(16.dp)),
    ) {
        // 设备头
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 58.dp)
                .clickable(enabled = expandable) { onToggleCollapse(target.hostId) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.subtle),
            ) {
                HostGlyph(target.platform, size = 17.dp, tint = c.ink)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(target.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (target.online) c.online else c.faint))
                    val parts = buildList {
                        add(target.routeCaption)
                        if (target.online) {
                            target.latencyMs?.let { add("$it ms") }
                            model.scheduleCounts(target.hostId)?.enabled?.takeIf { it > 0 }?.let { add("$it 定时") }
                            if (!target.canConfirmWrites) add("只读")
                        }
                    }
                    Text(parts.joinToString(" · "), fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!open) ActivityLabel(waiting = waitingTotal, running = runningTotal, remote = target.isProxied)
            if (expandable) DisclosureChevron(open = open)
        }

        if (open && expandable) {
            folders.forEach { folder ->
                val folderKey = "${target.hostId}/${folder.id}"
                val folderOpen = folderKey !in collapsedKeys
                var expandedAll by remember(folderKey) { mutableStateOf(false) }
                val tree = folder.sessionTree

                HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clickable(enabled = folder.sessions.isNotEmpty()) { onToggleCollapse(folderKey) }
                        .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    if (folder.sessions.isNotEmpty()) {
                        DisclosureChevron(open = folderOpen)
                    } else {
                        Spacer(Modifier.width(16.dp))
                    }
                    Icon(
                        imageVector = if (folder.projectId == null) Icons.AutoMirrored.Rounded.Chat else Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = if (folder.projectId == null) c.faint else Color(0xFF3DAAF5),
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(folder.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!folder.branch.isNullOrBlank()) {
                                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(11.dp))
                                Text("${folder.branch} · ", fontSize = 11.5.sp, color = c.ink3, maxLines = 1)
                            }
                            val countLabel = when {
                                !folder.available -> "文件夹不可用"
                                folder.sessions.isEmpty() -> "还没有对话"
                                else -> "${folder.sessions.size} 个对话"
                            }
                            Text(countLabel, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!folderOpen) ActivityLabel(waiting = folder.waitingCount, running = folder.runningCount, remote = target.isProxied)
                    val canNew = target.usable && folder.available
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(enabled = canNew) {
                                onNavigate(
                                    AppRoute.NewSession(
                                        hostId = target.hostId,
                                        projectId = folder.projectId,
                                        projectName = if (folder.projectId == null) null else folder.name,
                                    ),
                                )
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(30.dp).clip(CircleShape).background(c.subtle),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "在${folder.name}里新建对话", tint = if (canNew) c.ink else c.faint, modifier = Modifier.size(17.dp))
                        }
                    }
                }

                if (folderOpen && tree.isNotEmpty()) {
                    val visibleRoots = if (expandedAll || tree.size <= 3) tree else tree.take(3)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 26.dp, end = 12.dp, bottom = 8.dp),
                    ) {
                        visibleRoots.forEach { node ->
                            SessionTreeBranch(
                                model = model,
                                target = target,
                                node = node,
                                depth = 0,
                                onNavigate = onNavigate,
                            )
                        }
                        if (tree.size > 3) {
                            TextButton(
                                onClick = { expandedAll = !expandedAll },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = if (expandedAll) "只看最近 3 个" else "查看全部 ${tree.size} 个对话",
                                    fontSize = 12.5.sp,
                                    color = c.ink3,
                                )
                            }
                        }
                    }
                }
            }

            if (projects == null) {
                HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    when {
                        loadFailed -> {
                            Text("无法读取文件夹", fontSize = 12.5.sp, color = c.ink3, modifier = Modifier.weight(1f))
                            Text(
                                text = "重试",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.link,
                                modifier = Modifier.clickable {
                                    loadFailed = false
                                    scope.launch {
                                        runCatching { model.loadProjects(target) }.onFailure { loadFailed = true }
                                    }
                                },
                            )
                        }
                        target.usable -> {
                            SquareSpinner(size = 14.dp, remote = target.isProxied)
                            Text("正在读取文件夹…", fontSize = 12.5.sp, color = c.ink3)
                        }
                        else -> {
                            Text("重新连接后显示文件夹", fontSize = 12.5.sp, color = c.ink3)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduledDeviceTreeCard(
    model: AppModel,
    target: ControlTarget,
    sessions: List<SessionDigest>,
    collapsedKeys: Set<String>,
    onToggleCollapse: (String) -> Unit,
    onNavigate: (AppRoute) -> Unit,
) {
    val c = Theme.colors
    val groups = remember(sessions) { ScheduledSessionGroup.group(sessions) }
    val devKey = "sched:${target.hostId}"
    val open = devKey !in collapsedKeys
    val waiting = sessions.count { it.needsYou }
    val running = sessions.count { it.running && !it.needsYou }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.card)
            .border(0.5.dp, c.line, RoundedCornerShape(16.dp)),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .clickable { onToggleCollapse(devKey) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            HostGlyph(target.platform, size = 18.dp, tint = c.ink)
            Column(modifier = Modifier.weight(1f)) {
                Text(target.name, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                val status = if (target.online) "" else "${target.transportLabel} · "
                Text("$status${groups.size} 个定时任务 · ${sessions.size} 次会话", fontSize = 12.sp, color = c.ink3)
            }
            if (!open) ActivityLabel(waiting = waiting, running = running, remote = target.isProxied)
            DisclosureChevron(open = open)
        }

        if (open) {
            groups.forEach { grp ->
                val grpKey = "sched:${target.hostId}/${grp.id}"
                val grpOpen = grpKey !in collapsedKeys
                var showAll by remember(grpKey) { mutableStateOf(false) }
                val tree = grp.sessionTree

                HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 50.dp)
                        .clickable { onToggleCollapse(grpKey) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    DisclosureChevron(open = grpOpen)
                    Icon(
                        Icons.Rounded.EventRepeat,
                        contentDescription = null,
                        tint = if (grp.waitingCount > 0 || grp.runningCount > 0) c.orange else c.ink2,
                        modifier = Modifier.size(17.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(grp.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${grp.sessions.size} 次执行 · 最近 ${Format.relative(grp.latestUpdatedAt)}", fontSize = 11.5.sp, color = c.ink3)
                    }
                }

                if (grpOpen) {
                    val visible = if (showAll || tree.size <= 3) tree else tree.take(3)
                    Column(modifier = Modifier.fillMaxWidth().padding(start = 26.dp, end = 12.dp, bottom = 8.dp)) {
                        visible.forEach { node ->
                            SessionTreeBranch(model, target, node, depth = 0, onNavigate = onNavigate)
                        }
                        if (tree.size > 3) {
                            TextButton(onClick = { showAll = !showAll }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text(if (showAll) "只看最近 3 次" else "查看全部 ${tree.size} 次执行", fontSize = 12.5.sp, color = c.ink3)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionTreeBranch(
    model: AppModel,
    target: ControlTarget,
    node: SessionTreeNode,
    depth: Int,
    onNavigate: (AppRoute) -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val s = node.session
    var showMenu by remember { mutableStateOf(false) }
    var childrenExpanded by remember(node.id) { mutableStateOf(node.anyDescendantRunning || node.anyDescendantNeedsYou) }
    var showAllChildren by remember(node.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (depth > 0) ((depth - 1) * 14 + 6).dp else 0.dp)
            .then(
                if (depth > 0) {
                    val railColor = c.line
                    Modifier
                        .drawBehind {
                            val strokeW = 1.2.dp.toPx()
                            drawRect(
                                color = railColor,
                                topLeft = Offset(0f, 3.dp.toPx()),
                                size = Size(strokeW, (size.height - 6.dp.toPx()).coerceAtLeast(0f)),
                            )
                        }
                        .padding(start = 8.dp)
                } else Modifier,
            ),
    ) {
        Box {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = if (depth > 0) 38.dp else 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        onClick = { onNavigate(AppRoute.Session(target.hostId, target.viaHostId, s.id)) },
                        onLongClick = { showMenu = true },
                    )
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            ) {
                if (depth > 0) {
                    Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(13.dp))
                }
                AgentDisc(
                    agentId = s.agentId,
                    size = if (depth > 0) 22.dp else 26.dp,
                    waiting = s.needsYou,
                    running = s.running,
                    failed = s.tone == SessionTone.failed,
                    remote = target.isProxied,
                    cutoutColor = c.card,
                )
                Text(
                    text = s.title.ifBlank { "未命名对话" },
                    fontSize = if (depth > 0) 13.5.sp else 14.5.sp,
                    fontWeight = if (s.needsYou) FontWeight.SemiBold else FontWeight.Normal,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!s.delegateRole.isNullOrBlank()) {
                    Text(
                        text = s.delegateRole!!,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.primaryLabel,
                        modifier = Modifier.clip(CircleShape).background(c.primaryFill).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                } else if (s.isScheduled) {
                    Text(
                        text = "定时",
                        fontSize = 10.5.sp,
                        color = c.ink3,
                        modifier = Modifier.clip(CircleShape).background(c.subtle).padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }

                when {
                    s.needsYou -> Text(
                        text = if (s.pending.isEmpty()) "等你回答" else "等你批准",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.attentionText,
                    )
                    s.running -> {
                        val p = s.planProgress
                        Text(
                            text = if (p != null) "${p.done}/${p.total} 步骤" else "运行中",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (target.isProxied) hsocialOrbitColor(remote = true) else c.attentionText,
                        )
                    }
                    s.tone == SessionTone.failed -> Text("失败", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.dangerText)
                    else -> Text(Format.relative(s.updatedAt), fontSize = 11.5.sp, color = c.ink3)
                }

                if (node.descendantCount > 0) {
                    val activeChild = node.anyDescendantRunning || node.anyDescendantNeedsYou
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (activeChild) c.attentionTint else if (childrenExpanded) c.primaryFill else c.subtle)
                            .clickable { childrenExpanded = !childrenExpanded }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, tint = if (activeChild) c.attentionText else c.ink3, modifier = Modifier.size(11.dp))
                        Text("${node.descendantCount}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (activeChild) c.attentionText else c.ink2)
                    }
                }
            }

            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(
                    text = { Text("删除对话", color = c.danger) },
                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = c.danger) },
                    onClick = {
                        showMenu = false
                        scope.launch { model.deleteSession(target.hostId, target.viaHostId, s.id) }
                    },
                )
            }
        }

        if (childrenExpanded && node.children.isNotEmpty() && depth < 3) {
            val sorted = remember(node.children) {
                node.children.sortedWith(
                    compareBy<SessionTreeNode> { if (it.session.needsYou) 0 else if (it.session.running) 1 else 2 }
                        .thenByDescending { it.session.updatedAt },
                )
            }
            val visible = if (showAllChildren || sorted.size <= 4) sorted else sorted.take(4)
            visible.forEach { child ->
                SessionTreeBranch(model, target, child, depth = depth + 1, onNavigate = onNavigate)
            }
            if (sorted.size > 4) {
                TextButton(
                    onClick = { showAllChildren = !showAllChildren },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = if (showAllChildren) "仅看前 4 个子智能体" else "展开其余 ${sorted.size - 4} 个子智能体",
                        fontSize = 11.5.sp,
                        color = c.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActivityLabel(waiting: Int, running: Int, remote: Boolean = false) {
    val c = Theme.colors
    when {
        waiting > 0 -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.attentionDot))
            Text("$waiting 待处理", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
        }
        running > 0 -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            SquareSpinner(size = 13.dp, remote = remote)
            Text(
                text = "$running 运行中",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (remote) hsocialOrbitColor(remote = true) else c.attentionText,
            )
        }
    }
}

@Composable
private fun DisclosureChevron(open: Boolean) {
    val angle by animateFloatAsState(targetValue = if (open) 90f else 0f, label = "chevron")
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = Theme.colors.faint,
        modifier = Modifier.size(16.dp).rotate(angle),
    )
}
