package app.hsocial.mobile.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.hsocial.mobile.core.AppUpdateChecker
import app.hsocial.mobile.core.NeedsYouItem
import app.hsocial.mobile.core.notifications.NotificationManager
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.features.bots.BotDetailScreen
import app.hsocial.mobile.features.bots.BotsScreen
import app.hsocial.mobile.features.files.FilePreviewScreen
import app.hsocial.mobile.features.files.ReportsFilesScreen
import app.hsocial.mobile.features.home.DemoWorkbenchScreen
import app.hsocial.mobile.features.home.HomeScreen
import app.hsocial.mobile.features.inbox.InboxScreen
import app.hsocial.mobile.features.inbox.RequestSheet
import app.hsocial.mobile.features.manage.ManageScreen
import app.hsocial.mobile.features.pairing.PairingFlowScreen
import app.hsocial.mobile.features.plugins.PluginAppHostScreen
import app.hsocial.mobile.features.remote.RemoteBrowserScreen
import app.hsocial.mobile.features.remote.RemoteHubScreen
import app.hsocial.mobile.features.remote.RemoteScreenScreen
import app.hsocial.mobile.features.remote.RemoteTerminalScreen
import app.hsocial.mobile.features.schedules.DeviceSchedulesScreen
import app.hsocial.mobile.features.sessions.LiveTopologyMonitorScreen
import app.hsocial.mobile.features.sessions.NewSessionScreen
import app.hsocial.mobile.features.sessions.SessionDetailScreen
import app.hsocial.mobile.features.settings.ConnectionsScreen
import app.hsocial.mobile.features.settings.QuickSearchSheet
import app.hsocial.mobile.features.settings.YouScreen

/**
 * 应用主壳（1:1 复刻 iOS MainShellView.swift）：
 * - 单一外层路由栈：进入二级页后自动隐藏底栏并支持系统返回键；
 * - 底部 4 个 Tab：对话 · 设备（定时关注角标）· 助理（待审批草稿角标）· 我（新版本角标）；
 * - 非对话 Tab 底部悬浮「待你处理」条；
 * - 托管全局快速搜索、待处理弹层、配对流程全屏页、强制更新弹窗与通知深链路由。
 */
@Composable
fun MainShellScreen(
    model: AppModel,
    updater: AppUpdateChecker,
    appearanceMode: Int,
    onAppearanceChange: (Int) -> Unit,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    val uiTick by model.uiTick.collectAsState()
    val updateState by updater.state.collectAsState()
    val pendingDeepLink by NotificationManager.shared.pendingTarget.collectAsState()

    val backStack = remember { mutableStateListOf<AppRoute>() }
    var tab by remember { mutableStateOf(RootTab.Chats) }
    var showSearch by remember { mutableStateOf(false) }
    var showRequestSheet by remember { mutableStateOf(false) }
    var showPairing by remember { mutableStateOf(false) }
    var showDemo by remember { mutableStateOf(false) }

    fun push(route: AppRoute) {
        backStack.add(route)
    }

    fun pop() {
        if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex)
    }

    fun handleDeepLinkTarget(target: NotificationManager.DeepLinkTarget) {
        when (target) {
            is NotificationManager.DeepLinkTarget.Session -> {
                val via = model.targetInfo(target.hostId, null)?.viaHostId
                push(AppRoute.Session(target.hostId, via, target.sessionId))
            }
            is NotificationManager.DeepLinkTarget.Schedules -> push(AppRoute.Schedules(target.hostId))
            NotificationManager.DeepLinkTarget.Inbox -> push(AppRoute.Inbox)
        }
    }

    DisposableEffect(model) {
        NotificationManager.shared.onOpenTarget = { handleDeepLinkTarget(it) }
        onDispose { NotificationManager.shared.onOpenTarget = null }
    }

    LaunchedEffect(pendingDeepLink) {
        if (pendingDeepLink != null) {
            NotificationManager.shared.consumeTarget()?.let { handleDeepLinkTarget(it) }
        }
    }

    BackHandler(enabled = showPairing || showDemo || backStack.isNotEmpty()) {
        when {
            showPairing -> showPairing = false
            showDemo -> showDemo = false
            backStack.isNotEmpty() -> pop()
        }
    }

    val topRoute = backStack.lastOrNull()
    val pendingItems = remember(model.allPendingItems, uiTick) { model.allPendingItems }
    val pendingDraftCount = remember(model.allPendingDrafts, uiTick) { model.allPendingDrafts.size }
    val scheduleBadge = remember(model.totalScheduleAttentionCount, model.totalPendingInboxCount, uiTick) {
        model.totalScheduleAttentionCount + model.totalPendingInboxCount
    }
    val hasUpdateBadge = remember(updateState) { updater.shouldShowBanner }

    Box(modifier = Modifier.fillMaxSize().background(c.desk)) {
        if (topRoute == null) {
            Column(
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        RootTab.Chats -> HomeScreen(
                            model = model,
                            updater = updater,
                            onNavigate = ::push,
                            onReview = { showRequestSheet = true },
                            onSearch = { showSearch = true },
                            onAddComputer = { showPairing = true },
                            onOpenDemo = { showDemo = true },
                        )
                        RootTab.Remote -> RemoteHubScreen(
                            model = model,
                            onNavigate = ::push,
                            onAddComputer = { showPairing = true },
                        )
                        RootTab.Bots -> BotsScreen(
                            model = model,
                            onNavigate = ::push,
                            onOpenInbox = { push(AppRoute.Inbox) },
                            onAddComputer = { showPairing = true },
                        )
                        RootTab.Me -> YouScreen(
                            model = model,
                            updater = updater,
                            appearanceMode = appearanceMode,
                            onAppearanceChange = onAppearanceChange,
                            onNavigate = ::push,
                            onAddComputer = { showPairing = true },
                        )
                    }

                    // 首页顶部已有待处理提醒，这里只在其他 Tab 底部悬浮展示
                    if (tab != RootTab.Chats && pendingItems.isNotEmpty()) {
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            NeedsYouBar(
                                items = pendingItems,
                                onTap = { showRequestSheet = true },
                            )
                        }
                    }
                }

                // 底部 4 Tab 栏
                ShellBottomBar(
                    selected = tab,
                    scheduleBadge = scheduleBadge,
                    draftBadge = pendingDraftCount,
                    updateBadge = hasUpdateBadge,
                    onSelect = { next ->
                        if (tab != next) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tab = next
                        }
                    },
                )
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
            ) {
                when (topRoute) {
                    is AppRoute.Session -> SessionDetailScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        initialViaHostId = topRoute.viaHostId,
                        sessionId = topRoute.sessionId,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.Bot -> BotDetailScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        initialViaHostId = topRoute.viaHostId,
                        botId = topRoute.botId,
                        isRootTab = false,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.File -> FilePreviewScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        viaHostId = topRoute.viaHostId,
                        target = topRoute.target,
                        displayName = topRoute.name,
                        sessionId = topRoute.sessionId,
                        worktreePath = topRoute.worktreePath,
                        projectId = topRoute.projectId,
                        onBack = ::pop,
                    )
                    AppRoute.LiveTopology -> LiveTopologyMonitorScreen(
                        model = model,
                        onOpenSession = { hostId, viaHostId, sid ->
                            push(AppRoute.Session(hostId, viaHostId, sid))
                        },
                        onBack = ::pop,
                    )
                    AppRoute.Inbox -> InboxScreen(
                        model = model,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.NewSession -> NewSessionScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        initialProjectId = topRoute.projectId,
                        initialProjectName = topRoute.projectName,
                        initialPrompt = topRoute.prompt,
                        onCreated = { viaHostId, sessionId ->
                            if (backStack.lastOrNull() == topRoute) {
                                backStack[backStack.lastIndex] = AppRoute.Session(topRoute.hostId, viaHostId, sessionId)
                            }
                        },
                        onBack = ::pop,
                    )
                    AppRoute.Computers -> ConnectionsScreen(
                        model = model,
                        onAddComputer = { showPairing = true },
                        onBack = ::pop,
                    )
                    is AppRoute.Manage -> ManageScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        page = topRoute.page,
                        folder = topRoute.folder,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.PluginApp -> PluginAppHostScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        pluginId = topRoute.pluginId,
                        initialTitle = topRoute.title,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.Schedules -> DeviceSchedulesScreen(
                        model = model,
                        initialHostId = topRoute.hostId,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.Files -> ReportsFilesScreen(
                        model = model,
                        initialHostId = topRoute.hostId,
                        onNavigate = ::push,
                        onBack = ::pop,
                    )
                    is AppRoute.RemoteScreen -> RemoteScreenScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        onBack = ::pop,
                    )
                    is AppRoute.RemoteTerminal -> RemoteTerminalScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        initialId = topRoute.terminalId,
                        onBack = ::pop,
                    )
                    is AppRoute.RemoteBrowser -> RemoteBrowserScreen(
                        model = model,
                        hostId = topRoute.hostId,
                        initialId = topRoute.browserId,
                        onBack = ::pop,
                    )
                }
            }
        }

        // 全屏交互演示工作台（完整覆盖底栏并响应系统返回键）
        if (showDemo) {
            Box(modifier = Modifier.fillMaxSize().zIndex(45f)) {
                DemoWorkbenchScreen(
                    onClose = { showDemo = false },
                    onStartPairing = {
                        showDemo = false
                        showPairing = true
                    },
                )
            }
        }

        // 全屏添加设备配对流
        if (showPairing) {
            Box(modifier = Modifier.fillMaxSize().zIndex(50f)) {
                PairingFlowScreen(
                    model = model,
                    initialLink = null,
                    onDismiss = { showPairing = false },
                )
            }
        }
    }

    // 快速搜索弹层
    if (showSearch) {
        QuickSearchSheet(
            model = model,
            onOpenSession = { hostId, viaHostId, sid ->
                showSearch = false
                push(AppRoute.Session(hostId, viaHostId, sid))
            },
            onOpenBot = { hostId, viaHostId, botId ->
                showSearch = false
                push(AppRoute.Bot(hostId, viaHostId, botId))
            },
            onOpenFile = { hostId, viaHostId, target, name ->
                showSearch = false
                push(AppRoute.File(hostId, viaHostId, target, name))
            },
            onDismiss = { showSearch = false },
        )
    }

    // 待你处理审批弹层
    if (showRequestSheet) {
        RequestSheet(
            model = model,
            onJumpToSession = { hostId, viaHostId, sid ->
                showRequestSheet = false
                push(AppRoute.Session(hostId, viaHostId, sid))
            },
            onDismiss = { showRequestSheet = false },
        )
    }

    // 强制更新弹窗
    val mandatoryUpdate = updateState.available?.takeIf { updater.isMandatory }
    if (mandatoryUpdate != null) {
        AppUpdateSheet(
            updater = updater,
            info = mandatoryUpdate,
            onCopyLink = { model.showToast("doc.on.doc", "已复制下载链接") },
            onDismiss = {},
        )
    }
}

@Composable
private fun ShellBottomBar(
    selected: RootTab,
    scheduleBadge: Int,
    draftBadge: Int,
    updateBadge: Boolean,
    onSelect: (RootTab) -> Unit,
) {
    val c = Theme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.raised),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(58.dp),
        ) {
            ShellTabItem(
                label = "对话",
                icon = Icons.AutoMirrored.Rounded.Chat,
                selected = selected == RootTab.Chats,
                badgeText = null,
                onClick = { onSelect(RootTab.Chats) },
                modifier = Modifier.weight(1f),
            )
            ShellTabItem(
                label = "设备",
                icon = Icons.Rounded.Devices,
                selected = selected == RootTab.Remote,
                badgeText = if (scheduleBadge > 0) (if (scheduleBadge > 99) "99+" else "$scheduleBadge") else null,
                onClick = { onSelect(RootTab.Remote) },
                modifier = Modifier.weight(1f),
            )
            ShellTabItem(
                label = "助理",
                icon = Icons.Rounded.AutoAwesome,
                selected = selected == RootTab.Bots,
                badgeText = if (draftBadge > 0) (if (draftBadge > 99) "99+" else "$draftBadge") else null,
                onClick = { onSelect(RootTab.Bots) },
                modifier = Modifier.weight(1f),
            )
            ShellTabItem(
                label = "我",
                icon = Icons.Rounded.Person,
                selected = selected == RootTab.Me,
                badgeText = if (updateBadge) "新" else null,
                onClick = { onSelect(RootTab.Me) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ShellTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeText: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(58.dp)
            .clickable(onClick = onClick),
    ) {
        Box {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) c.ink else c.faint,
                modifier = Modifier.size(23.dp),
            )
            if (badgeText != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 10.dp, y = (-5).dp)
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(CircleShape)
                        .background(c.attentionDot)
                        .padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) c.ink else c.ink3,
            maxLines = 1,
        )
    }
}

/**
 * 悬浮「待你处理」条（1:1 复刻 iOS NeedsYouBar）。
 */
@Composable
fun NeedsYouBar(
    items: List<NeedsYouItem>,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    val distinctAgents = remember(items) {
        val seen = ArrayList<String>(3)
        for (item in items) {
            if (item.agentId !in seen) {
                seen.add(item.agentId)
                if (seen.size == 3) break
            }
        }
        seen
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(c.raised, RoundedCornerShape(30.dp))
            .border(1.dp, c.attentionRing, RoundedCornerShape(30.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onTap()
            }
            .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-10).dp), verticalAlignment = Alignment.CenterVertically) {
            distinctAgents.forEachIndexed { idx, aid ->
                Box(modifier = Modifier.zIndex((3 - idx).toFloat())) {
                    AgentDisc(agentId = aid, size = 30.dp, waiting = true, cutoutColor = c.raised)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
            Text(
                text = if (items.size == 1) items[0].sessionTitle else "${items.size} 项待你处理",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (items.size == 1) {
                val only = items.first()
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (only.isDestructive) Icons.Rounded.Warning else Icons.Rounded.PanTool,
                        contentDescription = null,
                        tint = if (only.isDestructive) c.danger else c.attentionDot,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = only.commandHeadline,
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Text(
                    text = items.take(3).joinToString(" · ") { it.sessionTitle },
                    fontSize = 13.sp,
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowUp,
            contentDescription = "展开待处理",
            tint = c.attentionText,
            modifier = Modifier.size(18.dp),
        )
    }
}
