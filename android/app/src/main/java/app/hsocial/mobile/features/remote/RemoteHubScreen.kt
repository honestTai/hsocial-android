package app.hsocial.mobile.features.remote

import android.app.Activity
import android.content.Context
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ScreenShare
import androidx.compose.material.icons.automirrored.rounded.StopScreenShare
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.app.services.HostRuntime
import app.hsocial.mobile.broadcast.ScreenShareService
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.GitBranchesState
import app.hsocial.mobile.core.GitChangesSummary
import app.hsocial.mobile.core.GitDiffPayload
import app.hsocial.mobile.core.ManageClient
import app.hsocial.mobile.core.ManagePage
import app.hsocial.mobile.core.ManagedMarket
import app.hsocial.mobile.core.RemoteClient
import app.hsocial.mobile.core.RemoteError
import app.hsocial.mobile.core.RemoteStatus
import app.hsocial.mobile.core.ScheduleDateFormat
import app.hsocial.mobile.core.ScheduleJob
import app.hsocial.mobile.core.SystemStats
import app.hsocial.mobile.core.UsageQuotas
import app.hsocial.mobile.core.WorkspaceAppDescriptor
import app.hsocial.mobile.core.WorkspaceAppsListResponse
import app.hsocial.mobile.core.endsRemote
import app.hsocial.mobile.core.freeRelayDesktopDisabledMessage
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.CardRow
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.Chevron
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.glassCapsule
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.files.DeviceInboxSheet
import app.hsocial.mobile.features.schedules.ScheduleEditorSheet
import app.hsocial.mobile.features.sessions.GitReviewSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 设备全能工作台（1:1 复刻 iOS RemoteHubView.swift）：
 * 选一台电脑或云服务器，统一掌控它的远程桌面、工具、本机定时任务与全部工作台管理。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteHubScreen(
    model: AppModel,
    onNavigate: (AppRoute) -> Unit,
    onAddComputer: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("hsocial", Context.MODE_PRIVATE) }
    val uiTick by model.uiTick.collectAsState()

    var savedHost by remember { mutableStateOf(prefs.getString("remote.host", "").orEmpty()) }
    var showDeviceMenu by remember { mutableStateOf(false) }

    var status by remember { mutableStateOf<RemoteStatus?>(null) }
    var statusHost by remember { mutableStateOf<String?>(null) }
    var issue by remember { mutableStateOf<RemoteError?>(null) }
    var issueHost by remember { mutableStateOf<String?>(null) }
    var quotas by remember { mutableStateOf<UsageQuotas?>(null) }
    var quotasHost by remember { mutableStateOf<String?>(null) }
    var systemStats by remember { mutableStateOf<SystemStats?>(null) }
    var statsHost by remember { mutableStateOf<String?>(null) }
    var marketUpdates by remember { mutableIntStateOf(0) }
    var marketHost by remember { mutableStateOf<String?>(null) }
    var workspaceApps by remember { mutableStateOf<List<WorkspaceAppDescriptor>>(emptyList()) }
    var workspaceAppsHost by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }

    var busyAgent by remember { mutableStateOf<String?>(null) }
    var busyScheduleId by remember { mutableStateOf<String?>(null) }
    var showNewSchedule by remember { mutableStateOf(false) }
    var inboxTarget by remember { mutableStateOf<ControlTarget?>(null) }
    var gitTarget by remember { mutableStateOf<ControlTarget?>(null) }
    var pendingShareHostId by remember { mutableStateOf<String?>(null) }
    val sharingHostId by ScreenShareService.activeHostId.collectAsState()

    val targets = remember(model.controlTargets, uiTick) { model.controlTargets }
    val target = remember(targets, savedHost) {
        targets.firstOrNull { it.hostId == savedHost }
            ?: targets.firstOrNull { it.usable }
            ?: targets.firstOrNull()
    }

    val current = if (statusHost == target?.hostId) status else null
    val currentIssue = if (issueHost == target?.hostId) issue else null
    val currentQuotas = if (quotasHost == target?.hostId) quotas else null
    val currentStats = if (statsHost == target?.hostId) systemStats else null
    val currentMarketUpdates = if (marketHost == target?.hostId) marketUpdates else 0
    val currentWorkspaceApps = remember(workspaceApps, workspaceAppsHost, target?.hostId) {
        if (workspaceAppsHost != target?.hostId) emptyList()
        else workspaceApps
            .filter { it.enabled && it.hasUI }
            .sortedWith(compareBy<WorkspaceAppDescriptor> { it.sortOrder }.thenBy { it.id })
    }
    val allowed = current?.allowed == true
    val switchState = target?.let { model.runtime(it.viaHostId ?: it.hostId)?.remoteControl } == true

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        val hostId = pendingShareHostId
        pendingShareHostId = null
        if (hostId == null) return@rememberLauncherForActivityResult
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            runCatching {
                ScreenShareService.start(context, hostId, res.resultCode, res.data!!)
            }.onSuccess {
                val name = model.hostDisplayName(hostId)
                model.showToast("display", "正在投屏到 $name，可在通知栏随时停止")
            }.onFailure {
                model.showToast("exclamationmark.triangle.fill", "无法启动投屏，请重试", true)
            }
        }
    }

    suspend fun loadStatus(t: ControlTarget) {
        if (!t.usable) return
        val id = t.hostId
        val client = RemoteClient(model, id)
        try {
            val next = client.status()
            if (target?.hostId != id) return
            status = next
            statusHost = id
            issue = null
            issueHost = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (target?.hostId != id) return
            if (statusHost != id || e.endsRemote) status = null
            issue = (e as? RemoteError) ?: RemoteError("failed", e.message ?: "请求失败")
            issueHost = id
        }
    }

    suspend fun loadTelemetry(t: ControlTarget) {
        if (!t.usable) return
        val id = t.hostId
        val next = runCatching {
            model.callTarget<SystemStats>(
                hostId = id,
                viaHostId = t.viaHostId,
                method = "system.stats",
                params = mapOf("expectedHostId" to id.json),
                timeout = 6.0,
            )
        }.getOrNull() ?: return
        if (target?.hostId == id) {
            systemStats = next
            statsHost = id
        }
    }

    suspend fun loadQuotas(t: ControlTarget) {
        if (!t.usable) return
        val id = t.hostId
        val next = runCatching { model.quotas(t) }.getOrNull() ?: return
        if (target?.hostId == id) {
            quotas = next
            quotasHost = id
        }
    }

    suspend fun loadMarketBadge(t: ControlTarget) {
        if (!t.usable) return
        val id = t.hostId
        val snap = runCatching {
            model.callTarget<ManagedMarket>(
                hostId = id,
                viaHostId = t.viaHostId,
                method = "marketplace.status",
                params = mapOf("expectedHostId" to id.json),
                timeout = 12.0,
            )
        }.getOrNull() ?: return
        if (target?.hostId == id) {
            val fallbackCount = snap.platforms.count { it.updateAvailable == true } +
                snap.workspaceApps.count { it.updateAvailable == true }
            marketUpdates = snap.updatablePluginCount ?: fallbackCount
            marketHost = id
        }
    }

    suspend fun loadWorkspaceApps(t: ControlTarget) {
        if (!t.usable) return
        val id = t.hostId
        val res = runCatching {
            model.callTarget<WorkspaceAppsListResponse>(
                hostId = id,
                viaHostId = t.viaHostId,
                method = "workspaceApps.list",
                params = mapOf("expectedHostId" to id.json),
                timeout = 10.0,
            )
        }.getOrNull() ?: return
        if (target?.hostId == id) {
            workspaceApps = res.apps
            workspaceAppsHost = id
        }
    }

    // 5s / 10s 轮询遥控状态与系统遥测
    LaunchedEffect(target?.id, target?.usable, switchState, tick) {
        val t = target ?: return@LaunchedEffect
        if (!t.usable) return@LaunchedEffect
        while (isActive) {
            loadStatus(t)
            if (!isActive) break
            loadTelemetry(t)
            delay(if (current?.allowed == false) 10_000L else 5_000L)
        }
    }

    // 切换设备或权限变化时加载项目、额度、定时与市场更新徽标
    LaunchedEffect(target?.id, target?.usable, target?.grant) {
        val t = target ?: return@LaunchedEffect
        if (!t.usable) return@LaunchedEffect
        if (model.projects[t.hostId] == null) {
            launch { runCatching { model.loadProjects(t) } }
        }
        launch { loadQuotas(t) }
        launch { runCatching { model.refreshSchedulesForTarget(t.hostId, t.viaHostId) } }
        launch { loadMarketBadge(t) }
        launch { loadWorkspaceApps(t) }
    }

    fun openAgent(agent: RemoteStatus.Agent, t: ControlTarget) {
        when (agent.tool) {
            "terminal" -> onNavigate(AppRoute.RemoteTerminal(t.hostId, agent.id))
            "browser" -> onNavigate(AppRoute.RemoteBrowser(t.hostId, agent.id))
            else -> onNavigate(AppRoute.RemoteScreen(t.hostId))
        }
    }

    fun holdAgent(agent: RemoteStatus.Agent, t: ControlTarget) {
        busyAgent = agent.key
        scope.launch {
            try {
                val params = agent.id?.let { mapOf("id" to it.json) } ?: emptyMap()
                RemoteClient(model, t.hostId).send("remote.${agent.tool}", if (agent.taken) "release" else "take", params)
                if (!agent.taken) openAgent(agent, t)
            } catch (e: Exception) {
                model.showToast("exclamationmark.triangle.fill", e.message ?: "操作失败", true)
            } finally {
                busyAgent = null
                tick++
            }
        }
    }

    fun quickToggleSchedule(t: ControlTarget, job: ScheduleJob, enabled: Boolean) {
        busyScheduleId = job.id
        scope.launch {
            try {
                model.toggleSchedule(t.hostId, t.viaHostId, job.id, enabled)
            } catch (e: Exception) {
                model.showToast("exclamationmark.triangle.fill", ManageClient.explain(e), true)
            } finally {
                busyScheduleId = null
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.desk)) {
        // 顶部标题栏 + 设备切换器
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 20.dp, end = 16.dp),
        ) {
            Text("设备", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = c.ink)
            Spacer(Modifier.weight(1f))
            if (target != null) {
                Box {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(38.dp)
                            .widthIn(max = 210.dp)
                            .glassCapsule()
                            .clickable { showDeviceMenu = true }
                            .padding(horizontal = 12.dp),
                    ) {
                        HostGlyph(platform = target.platform, size = 14.dp, tint = c.ink)
                        Text(
                            text = target.name,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (target.online) c.online else c.faint),
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "切换设备",
                            tint = c.ink3,
                            modifier = Modifier.size(16.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = showDeviceMenu,
                        onDismissRequest = { showDeviceMenu = false },
                    ) {
                        targets.forEach { t ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${t.name} · ${t.routeCaption}",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (t.hostId == target.hostId) Icons.Rounded.Check else Icons.Rounded.Computer,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                onClick = {
                                    showDeviceMenu = false
                                    savedHost = t.hostId
                                    prefs.edit().putString("remote.host", t.hostId).apply()
                                },
                            )
                        }
                        HorizontalDivider(color = c.lineSubtle)
                        DropdownMenuItem(
                            text = { Text("电脑与连接") },
                            leadingIcon = { Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            onClick = {
                                showDeviceMenu = false
                                onNavigate(AppRoute.Computers)
                            },
                        )
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                scope.launch {
                    refreshing = true
                    try {
                        target?.let { t ->
                            loadStatus(t)
                            loadQuotas(t)
                            loadTelemetry(t)
                            runCatching { model.refreshSchedulesForTarget(t.hostId, t.viaHostId) }
                            loadMarketBadge(t)
                            loadWorkspaceApps(t)
                        }
                    } finally {
                        refreshing = false
                    }
                }
            },
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = if (model.allPendingItems.isNotEmpty()) 120.dp else 36.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (target == null) {
                    item(key = "empty") {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 16.dp),
                        ) {
                            Text("还没有设备", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text(
                                text = "配对电脑或云服务器后，可以在这里直接操作屏幕、终端、浏览器、本机定时与全部工作台配置。",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = c.ink2,
                            )
                            SolidPrimaryButton(onClick = onAddComputer, height = 46.dp, radius = 14.dp) {
                                Text("扫码添加")
                            }
                        }
                    }
                } else {
                    // 1. 遥测条
                    if (target.usable && currentStats != null) {
                        item(key = "telemetry") {
                            TelemetryStrip(model = model, target = target, stats = currentStats)
                        }
                    }

                    // 2. 主控制卡片（离线 / 未允许 / 失败 / 云端终端 / 远程桌面）
                    val desktopBlockedByFreeRelay = current?.desktop?.blockedByFreeRelay == true ||
                        model.isRemoteDesktopBlockedByFreeRelay(target.hostId)
                    item(key = "hero") {
                        when {
                            !target.usable -> OfflineHeroCard(model = model, target = target)
                            current != null && !current.allowed -> DeniedHeroCard(status = current, target = target)
                            currentIssue != null && current == null -> FailedHeroCard(issue = currentIssue, target = target, onRetry = { tick++ })
                            target.headless -> CloudTerminalHeroCard(
                                allowed = allowed && target.usable,
                                onClick = { onNavigate(AppRoute.RemoteTerminal(target.hostId, null)) },
                            )
                            else -> ScreenHeroCard(
                                current = current,
                                target = target,
                                allowed = allowed,
                                blockedByFreeRelay = desktopBlockedByFreeRelay,
                                onClick = {
                                    if (desktopBlockedByFreeRelay) {
                                        model.showToast("network.slash", current?.desktop?.blockedReason ?: freeRelayDesktopDisabledMessage)
                                        onNavigate(AppRoute.Computers)
                                    } else {
                                        onNavigate(AppRoute.RemoteScreen(target.hostId))
                                    }
                                },
                            )
                        }
                    }

                    // 3. 手机投屏到电脑（Android MediaProjection）
                    val supportsShare = model.runtime(target.hostId)?.connection?.welcome?.screenShare == true && target.usable
                    if (supportsShare) {
                        item(key = "share") {
                            val isSharingThis = sharingHostId == target.hostId
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .surfaceCard(radius = 18.dp, padding = 14.dp)
                                    .clickable {
                                        if (isSharingThis) {
                                            ScreenShareService.stop(context)
                                            model.showToast("display", "已停止投屏")
                                        } else {
                                            val directHost = model.runtime(target.hostId)?.host
                                            if (directHost == null) {
                                                model.showToast("wifi.slash", "电脑当前未直连，暂时无法投屏", true)
                                            } else {
                                                val mgr = context.getSystemService(MediaProjectionManager::class.java)
                                                if (mgr == null) {
                                                    model.showToast("exclamationmark.triangle.fill", "系统投屏面板暂不可用，请重试", true)
                                                } else {
                                                    pendingShareHostId = target.hostId
                                                    screenCaptureLauncher.launch(mgr.createScreenCaptureIntent())
                                                }
                                            }
                                        }
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp)) {
                                    Icon(
                                        imageVector = if (isSharingThis) Icons.AutoMirrored.Rounded.StopScreenShare else Icons.AutoMirrored.Rounded.ScreenShare,
                                        contentDescription = null,
                                        tint = if (isSharingThis) c.attentionDot else c.ink,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isSharingThis) "正在投屏到 ${target.name}（点此停止）" else "投屏到 ${target.name}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isSharingThis) c.attentionText else c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "电脑上会显示这台手机的屏幕，只能看",
                                        fontSize = 12.5.sp,
                                        color = c.ink3,
                                    )
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // 4. 手机 → 电脑线路图
                    item(key = "route") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp)
                                .clickable { onNavigate(AppRoute.Computers) },
                        ) {
                            RouteDiagram(
                                target = target,
                                runtime = model.runtime(target.viaHostId ?: target.hostId),
                            )
                        }
                    }

                    // 5. 六宫格快捷入口（屏幕 / 终端 / 浏览器 / 文件 / Git / 互传）
                    item(key = "tiles") {
                        QuickTilesGrid(
                            model = model,
                            target = target,
                            current = current,
                            allowed = allowed,
                            desktopBlockedByFreeRelay = desktopBlockedByFreeRelay,
                            onNavigate = onNavigate,
                            onOpenGit = { gitTarget = target },
                            onOpenInbox = { inboxTarget = target },
                        )
                    }

                    // 6. 本机定时任务卡片
                    item(key = "schedules_$uiTick") {
                        SchedulesPreviewSection(
                            model = model,
                            target = target,
                            busyScheduleId = busyScheduleId,
                            onOpenAll = { onNavigate(AppRoute.Schedules(target.hostId)) },
                            onNewSchedule = { showNewSchedule = true },
                            onToggle = { job, on -> quickToggleSchedule(target, job, on) },
                        )
                    }

                    // 6.5 工作台插件直达列表
                    if (currentWorkspaceApps.isNotEmpty()) {
                        item(key = "workspace_apps") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                ) {
                                    Text("工作台插件", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                    Spacer(Modifier.weight(1f))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.clickable(enabled = target.usable) {
                                            onNavigate(AppRoute.Manage(target.hostId, ManagePage.market))
                                        },
                                    ) {
                                        Text("管理", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink3)
                                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(16.dp))
                                    }
                                }
                                CardSection {
                                    currentWorkspaceApps.forEachIndexed { idx, app ->
                                        if (idx > 0) RowDivider(inset = 60.dp)
                                        CardRow(
                                            title = "${app.displayName}  v${app.version}",
                                            detail = app.description,
                                            lead = {
                                                IconTile(
                                                    icon = Icons.Rounded.Apps,
                                                    color = c.attentionDot,
                                                    size = 38.dp,
                                                )
                                            },
                                            trail = { Chevron() },
                                            onClick = if (target.usable) ({
                                                onNavigate(AppRoute.PluginApp(target.hostId, app.id, app.displayName))
                                            }) else null,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 7. 管理工作台（2 列 10 宫格）
                    item(key = "manage") {
                        ManageHubGrid(
                            target = target,
                            marketUpdates = currentMarketUpdates,
                            onOpenPage = { page -> onNavigate(AppRoute.Manage(target.hostId, page)) },
                        )
                    }

                    // 8. 智能体正在使用（观看 / 接管 / 交还）
                    val activeAgents = current?.agents.orEmpty()
                    if (activeAgents.isNotEmpty() && target.usable) {
                        item(key = "agents") {
                            ActiveAgentsSection(
                                agents = activeAgents,
                                busyAgent = busyAgent,
                                onWatch = { openAgent(it, target) },
                                onToggleHold = { holdAgent(it, target) },
                            )
                        }
                    }

                    // 9. 额度进度条
                    val quotaProviders = currentQuotas?.providers?.filter { p ->
                        p.windows?.any { it.usedPercent != null } == true
                    }.orEmpty()
                    if (quotaProviders.isNotEmpty()) {
                        item(key = "quotas") {
                            QuotaProgressSection(providers = quotaProviders)
                        }
                    }
                }
            }
        }
    }

    // 文件互传弹层
    inboxTarget?.let { t ->
        DeviceInboxSheet(
            model = model,
            target = t,
            choose = null,
            onDismiss = { inboxTarget = null },
        )
    }

    // Git 仓库选择 + 差异审查弹层
    gitTarget?.let { t ->
        GitProjectsSheet(
            model = model,
            target = t,
            onDismiss = { gitTarget = null },
        )
    }

    // 新建定时任务弹层
    if (showNewSchedule && target != null) {
        ScheduleEditorSheet(
            model = model,
            target = target,
            existing = null,
            onDismiss = { showNewSchedule = false },
        )
    }
}

@Composable
private fun TelemetryStrip(model: AppModel, target: ControlTarget, stats: SystemStats) {
    val c = Theme.colors
    val ms = if (target.isProxied) target.latencyMs else (model.runtime(target.hostId)?.connection?.latencyMs ?: target.latencyMs)
    val memText = when {
        stats.memUsedMB != null && stats.totalMemMB != null ->
            String.format(Locale.US, "%.1f/%.0fG", stats.memUsedMB / 1024.0, stats.totalMemMB / 1024.0)
        stats.memPercent != null -> "${stats.memPercent}%"
        else -> "--"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .surfaceCard(radius = 14.dp, padding = 10.dp),
    ) {
        TelemetryCell(label = target.routeCaption, value = ms?.let { "$it ms" } ?: "在线", modifier = Modifier.weight(1f))
        Box(modifier = Modifier.width(0.5.dp).height(22.dp).background(c.lineSubtle))
        TelemetryCell(label = "CPU", value = stats.cpuPercent?.let { "$it%" } ?: "--", modifier = Modifier.weight(1f))
        Box(modifier = Modifier.width(0.5.dp).height(22.dp).background(c.lineSubtle))
        TelemetryCell(label = "内存", value = memText, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun TelemetryCell(label: String, value: String, modifier: Modifier = Modifier) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(horizontal = 4.dp),
    ) {
        Text(label, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = c.ink, maxLines = 1)
    }
}

@Composable
private fun OfflineHeroCard(model: AppModel, target: ControlTarget) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Text("${target.name} 离线", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            Text(
                text = if (target.isProxied) {
                    "转发它的电脑或这台电脑没有在线。"
                } else {
                    model.runtime(target.hostId)?.connection?.detailStatusLabel ?: "正在等待连接"
                },
                fontSize = 13.sp,
                color = c.ink3,
            )
        }
        QuietButton(
            onClick = { model.runtime(target.viaHostId ?: target.hostId)?.connection?.reconnectNow() },
            height = 36.dp,
            radius = 10.dp,
        ) {
            Text("重连")
        }
    }
}

@Composable
private fun FailedHeroCard(issue: RemoteError, target: ControlTarget, onRetry: () -> Unit) {
    val c = Theme.colors
    val old = issue.code in setOf("unsupported", "restricted", "METHOD_NOT_FOUND")
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 16.dp),
    ) {
        Text(if (old) "需要更新电脑端" else "暂时读不到电脑状态", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Text(
            text = if (old) "${target.name} 上的 hsocial 版本还不支持手机遥控，更新并重新打开后即可使用。" else issue.message,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = c.ink2,
        )
        QuietButton(onClick = onRetry, height = 36.dp, radius = 10.dp) {
            Text("重试")
        }
    }
}

@Composable
private fun DeniedHeroCard(status: RemoteStatus, target: ControlTarget) {
    val c = Theme.colors
    val host = if (status.hop == "hub") (target.viaHostName ?: target.name) else target.name
    val peer = if (status.hop != "hub" && target.isProxied) "转发它的 ${target.viaHostName ?: "电脑"}" else "这台手机"
    val headless = target.headless || target.isLinuxNode

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
            Text("还没有允许遥控", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        }
        when (status.reason) {
            "readonly" -> Text(
                text = "$host 只给了${peer}读取权限。请在电脑的设备页把权限改为「写入确认」，再打开「允许遥控」。",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = c.ink2,
            )
            "unsupported" -> Text(
                text = "$host 这个版本不支持遥控，请更新后重试。",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = c.ink2,
            )
            else -> {
                Text("出于安全考虑，只能在电脑上打开：", fontSize = 14.sp, color = c.ink2)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("1. 在 $host 上打开 hsocial 的设备页", fontSize = 14.sp, color = c.ink2)
                    Text("2. 找到$peer，勾选「允许遥控」并确认", fontSize = 14.sp, color = c.ink2)
                    if (headless) {
                        Text(
                            text = "没有桌面时运行 daemon.mjs set-remote <设备编号> on",
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = c.ink3,
                        )
                    }
                }
            }
        }
        Text("打开后这里会自动更新。随时可以在电脑上关闭，立即生效。", fontSize = 13.sp, color = c.ink3)
    }
}

@Composable
private fun CloudTerminalHeroCard(allowed: Boolean, onClick: () -> Unit) {
    val c = Theme.colors
    val note = if (allowed) "24/7 无头 Linux 节点 · 打开持久化终端" else "打开「允许遥控」后即可直接接入终端"
    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF141416))
            .border(0.5.dp, c.line, RoundedCornerShape(18.dp))
            .clickable(enabled = allowed, onClick = onClick)
            .alpha(if (allowed) 1f else 0.7f)
            .padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.width(52.dp)) {
            Icon(Icons.Rounded.Terminal, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Text("云端终端", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(note, fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.7f))
        }
        if (allowed) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ScreenHeroCard(
    current: RemoteStatus?,
    target: ControlTarget,
    allowed: Boolean,
    blockedByFreeRelay: Boolean,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    val ready = current?.desktop?.supported == true
    val note = when {
        current == null -> "正在读取电脑状态…"
        !ready && current.desktop == null -> "请先更新电脑端 hsocial"
        !ready && target.headless -> "服务器没有桌面，请用下面的终端"
        !ready -> "这台电脑的版本还不支持，请更新 hsocial"
        blockedByFreeRelay -> "当前经官方免费中继连接，仅支持对话、审批、终端与文件；请切回局域网或配置自建私有中继"
        else -> "看到并操作整个桌面"
    }
    val enabled = allowed && ready

    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 116.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF141416))
            .border(0.5.dp, c.line, RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.75f)
            .padding(horizontal = 18.dp, vertical = 18.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.width(52.dp)) {
            Icon(
                imageVector = if (blockedByFreeRelay) Icons.Rounded.DesktopAccessDisabled else Icons.Rounded.DesktopWindows,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(34.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("远程桌面", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                if (ready && blockedByFreeRelay) {
                    Text(
                        text = "免费中继暂不支持",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
            Text(note, fontSize = 13.5.sp, color = Color.White.copy(alpha = 0.7f))
        }
        if (ready) {
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * 手机 → 电脑的线路图（1:1 复刻 iOS RouteDiagram）：正在用的线路为绿色实线，备用线路为灰色虚线。
 */
@Composable
fun RouteDiagram(target: ControlTarget, runtime: HostRuntime?) {
    val c = Theme.colors
    val lan = runtime?.connection?.activeTransport?.isLan == true && runtime.isConnected
    val relay = runtime?.isConnected == true && !lan
    val ms = runtime?.connection?.latencyMs?.let { " · $it ms" }.orEmpty()
    val hasRelay = runtime?.host?.effectiveRelays?.isNotEmpty() == true

    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.width(72.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.height(26.dp)) {
                Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            }
            Text("这台手机", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f),
        ) {
            RouteLane(
                icon = Icons.Rounded.Wifi,
                text = if (lan) "局域网直连$ms" else "局域网 · 未连通",
                active = lan,
            )
            RouteLane(
                icon = Icons.Rounded.Cloud,
                text = when {
                    !hasRelay -> "中继 · 未配置"
                    relay -> "${runtime?.connection?.activeTransport?.displayLabel ?: "加密中继"}$ms"
                    else -> "中继 · 待命"
                },
                active = relay,
            )
            if (target.isProxied) {
                Text("再由 ${target.viaHostName ?: "电脑"} 转发", fontSize = 11.sp, color = c.ink3)
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.width(78.dp),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.height(26.dp)) {
                HostGlyph(platform = target.platform, size = 22.dp, tint = if (target.online) c.ink else c.faint)
            }
            Text(
                text = target.name,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (target.online) c.ink else c.faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RouteLane(icon: ImageVector, text: String, active: Boolean) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = if (active) c.successText else c.ink3, modifier = Modifier.size(13.dp))
            Text(
                text = text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (active) c.successText else c.ink3,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val lineColor = if (active) c.online else c.faint.copy(alpha = 0.5f)
        Canvas(modifier = Modifier.fillMaxWidth().height(2.dp)) {
            drawLine(
                color = lineColor,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = if (active) 2.dp.toPx() else 1.dp.toPx(),
                pathEffect = if (active) null else PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()), 0f),
            )
        }
    }
}

@Composable
private fun QuickTilesGrid(
    model: AppModel,
    target: ControlTarget,
    current: RemoteStatus?,
    allowed: Boolean,
    desktopBlockedByFreeRelay: Boolean,
    onNavigate: (AppRoute) -> Unit,
    onOpenGit: () -> Unit,
    onOpenInbox: () -> Unit,
) {
    val terminals = current?.terminals.orEmpty()
    val browsers = current?.browsers.orEmpty()
    val usedTerminals = terminals.count { it.agent && !it.held && it.exitCode == null }
    val gitCount = model.projects[target.hostId]?.count { it.isGit == true } ?: 0
    val filesCount = model.fileCount(target.hostId)
    val pendingInbox = model.pendingInboxCount(target.hostId)
    val ready = allowed && target.usable

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            QuickTile(
                title = "屏幕",
                icon = Icons.Rounded.DesktopWindows,
                detail = when {
                    !ready -> "未开启"
                    desktopBlockedByFreeRelay -> "免费中继不可用"
                    current?.computer?.active == null -> "选择窗口"
                    else -> "1 个共享窗口"
                },
                dot = !desktopBlockedByFreeRelay && current?.computer?.active?.let { it.shared && !it.held } == true,
                enabled = ready && current?.computer?.supported == true,
                onClick = {
                    if (desktopBlockedByFreeRelay) {
                        model.showToast("network.slash", current?.desktop?.blockedReason ?: freeRelayDesktopDisabledMessage)
                        onNavigate(AppRoute.Computers)
                    } else {
                        onNavigate(AppRoute.RemoteScreen(target.hostId))
                    }
                },
                modifier = Modifier.weight(1f),
            )
            QuickTile(
                title = "终端",
                icon = Icons.Rounded.Terminal,
                detail = when {
                    !ready -> "未开启"
                    terminals.isEmpty() -> "新建"
                    usedTerminals > 0 -> "${terminals.size} 个 · $usedTerminals 占用"
                    else -> "${terminals.size} 个"
                },
                dot = usedTerminals > 0,
                enabled = ready,
                onClick = { onNavigate(AppRoute.RemoteTerminal(target.hostId, null)) },
                modifier = Modifier.weight(1f),
            )
            QuickTile(
                title = "浏览器",
                icon = Icons.Rounded.Language,
                detail = when {
                    !ready -> "未开启"
                    browsers.isEmpty() -> "打开网页"
                    else -> "${browsers.sumOf { maxOf(1, it.tabCount ?: 1) }} 个标签页"
                },
                dot = browsers.any { it.sessionId != null && !it.held },
                enabled = ready,
                onClick = { onNavigate(AppRoute.RemoteBrowser(target.hostId, null)) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            QuickTile(
                title = "文件",
                icon = Icons.Rounded.Folder,
                detail = if (filesCount == 0) "报告与导出物" else "$filesCount 个文件",
                enabled = true,
                onClick = { onNavigate(AppRoute.Files(target.hostId)) },
                modifier = Modifier.weight(1f),
            )
            QuickTile(
                title = "Git",
                icon = Icons.Rounded.AccountTree,
                detail = if (gitCount == 0) "没有仓库" else "$gitCount 个仓库",
                enabled = target.usable && gitCount > 0,
                onClick = onOpenGit,
                modifier = Modifier.weight(1f),
            )
            QuickTile(
                title = "互传",
                icon = Icons.Rounded.SwapVert,
                detail = if (pendingInbox > 0) "$pendingInbox 个待保存" else "收发文件",
                dot = pendingInbox > 0,
                enabled = target.usable,
                onClick = onOpenInbox,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickTile(
    title: String,
    icon: ImageVector,
    detail: String,
    dot: Boolean = false,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(c.subtle),
            ) {
                Icon(icon, contentDescription = title, tint = c.ink, modifier = Modifier.size(21.dp))
            }
            if (dot) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(c.attentionDot)
                        .border(2.dp, c.card, CircleShape),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1)
            Text(detail, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SchedulesPreviewSection(
    model: AppModel,
    target: ControlTarget,
    busyScheduleId: String?,
    onOpenAll: () -> Unit,
    onNewSchedule: () -> Unit,
    onToggle: (ScheduleJob, Boolean) -> Unit,
) {
    val c = Theme.colors
    val snap = model.schedulesSnapshot(target)
    val jobs = snap?.jobs.orEmpty()
    val enabledCount = snap?.counts?.enabled ?: 0
    val attentionCount = snap?.counts?.attention ?: 0

    Box(modifier = Modifier.padding(top = 4.dp).alpha(if (target.usable) 1f else 0.45f)) {
        CardSection(
            title = "本机定时任务",
            trailing = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable(enabled = target.usable, onClick = onOpenAll),
                ) {
                    Text(
                        text = when {
                            attentionCount > 0 -> "$attentionCount 关注"
                            jobs.isNotEmpty() -> "$enabledCount 启用"
                            else -> "全部"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (attentionCount > 0) c.attentionText else c.ink3,
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(15.dp))
                }
            },
        ) {
            when {
                !target.usable -> Text(
                    text = "重新连接后查看这台设备的定时任务",
                    fontSize = 13.5.sp,
                    color = c.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                )
                snap == null -> CardRow(
                    title = "查看 ${target.name} 的定时任务",
                    detail = "支持本机与云端定时可视化配置及对话创建同步",
                    lead = { IconTile(Icons.Rounded.EventRepeat, color = c.ink2, size = 38.dp) },
                    trail = { Chevron() },
                    onClick = onOpenAll,
                )
                jobs.isEmpty() -> CardRow(
                    title = "为 ${target.name} 创建定时任务",
                    detail = if (target.headless) "24/7 云端定时执行，支持智能体、助理与零 Token 探活" else "支持每日巡检、自动汇报与对话直接创建同步",
                    lead = { IconTile(Icons.Rounded.EventRepeat, color = c.attentionDot, size = 38.dp) },
                    trail = { Chevron() },
                    onClick = { if (target.canConfirmWrites) onNewSchedule() else onOpenAll() },
                )
                else -> {
                    jobs.take(3).forEachIndexed { idx, job ->
                        if (idx > 0) RowDivider(inset = 14.dp)
                        val canToggle = job.canMutate(target)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenAll)
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = job.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    when {
                                        job.isAiCreated -> StatusChip("AI 创建", StatusChipTone.Attention)
                                        job.isCircuitTripped -> StatusChip("已熔断", StatusChipTone.Attention)
                                        job.isZeroTokenShell -> StatusChip("零 Token", StatusChipTone.Neutral)
                                    }
                                }
                                Text(
                                    text = "${job.scheduleText ?: "定时"} · 下次 ${ScheduleDateFormat.nextLabel(job.state?.nextRunAt)}",
                                    fontSize = 12.sp,
                                    color = c.ink3,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (busyScheduleId == job.id) {
                                SquareSpinner(size = 22.dp, remote = true)
                            } else {
                                Switch(
                                    checked = job.enabled,
                                    onCheckedChange = { onToggle(job, it) },
                                    enabled = canToggle && busyScheduleId == null,
                                    colors = SwitchDefaults.colors(checkedTrackColor = c.online),
                                )
                            }
                        }
                    }
                    if (target.canConfirmWrites) {
                        RowDivider(inset = 14.dp)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clickable(onClick = onNewSchedule),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = c.link, modifier = Modifier.size(16.dp))
                            Text("新建定时任务", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.link)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManageHubGrid(
    target: ControlTarget,
    marketUpdates: Int,
    onOpenPage: (ManagePage) -> Unit,
) {
    val c = Theme.colors
    val rows = remember { ManagePage.hub.chunked(2) }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .alpha(if (target.usable) 1f else 0.45f),
    ) {
        Text(
            text = "管理工作台",
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.ink,
            modifier = Modifier.padding(start = 4.dp),
        )
        rows.forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { page ->
                    val locked = target.ceiling.rank < page.needs.rank
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .surfaceCard(radius = 18.dp, padding = 12.dp)
                            .clickable(enabled = target.usable) { onOpenPage(page) },
                    ) {
                        IconTile(
                            icon = managePageIcon(page),
                            color = managePageColor(page, c.isDark),
                            size = 38.dp,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                            Text(
                                text = page.title,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (locked) "需要${page.needs.label}" else page.summary,
                                fontSize = 11.5.sp,
                                color = c.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (locked) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.faint, modifier = Modifier.size(13.dp))
                        } else if (page == ManagePage.market && marketUpdates > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(c.attentionDot)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text("↑$marketUpdates", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun managePageIcon(page: ManagePage): ImageVector = when (page) {
    ManagePage.providers -> Icons.Rounded.Tune
    ManagePage.agents -> Icons.Rounded.Memory
    ManagePage.memory -> Icons.Rounded.Psychology
    ManagePage.wiki -> Icons.AutoMirrored.Rounded.MenuBook
    ManagePage.usage -> Icons.Rounded.BarChart
    ManagePage.tools -> Icons.Rounded.Build
    ManagePage.market -> Icons.Rounded.Apps
    ManagePage.accounts -> Icons.Rounded.Person
    ManagePage.google -> Icons.Rounded.Mail
    ManagePage.projects, ManagePage.folder -> Icons.Rounded.Folder
    ManagePage.settings -> Icons.Rounded.Settings
}

@Composable
private fun managePageColor(page: ManagePage, isDark: Boolean): Color {
    val c = Theme.colors
    return when (page) {
        ManagePage.providers -> if (isDark) Color(0xFF5B9AFF) else Color(0xFF0060E2)
        ManagePage.agents -> if (isDark) Color(0xFF35BDA3) else Color(0xFF0F8F78)
        ManagePage.memory -> c.violet
        ManagePage.wiki -> if (isDark) Color(0xFF4FBF8B) else Color(0xFF0E8F64)
        ManagePage.usage -> if (isDark) Color(0xFFE0A63A) else Color(0xFFC27A00)
        ManagePage.tools -> c.violet
        ManagePage.market -> c.attentionDot
        ManagePage.accounts -> if (isDark) Color(0xFF5AA5F5) else Color(0xFF257DE0)
        ManagePage.google -> if (isDark) Color(0xFF669DF6) else Color(0xFF1A73E8)
        ManagePage.projects, ManagePage.folder -> if (isDark) Color(0xFF55B4F7) else Color(0xFF2B8FD9)
        ManagePage.settings -> c.ink2
    }
}

@Composable
private fun ActiveAgentsSection(
    agents: List<RemoteStatus.Agent>,
    busyAgent: String?,
    onWatch: (RemoteStatus.Agent) -> Unit,
    onToggleHold: (RemoteStatus.Agent) -> Unit,
) {
    val c = Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("智能体正在使用", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(start = 4.dp))
        Column(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 0.dp).padding(horizontal = 14.dp, vertical = 5.dp)) {
            agents.forEachIndexed { idx, a ->
                if (idx > 0) RowDivider(inset = 42.dp)
                val toolLabel = when (a.tool) {
                    "terminal" -> "终端"
                    "browser" -> "浏览器"
                    "computer" -> "窗口"
                    else -> a.tool
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                ) {
                    AgentDisc(agentId = a.agentId.orEmpty(), size = 30.dp, running = !a.taken)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(toolLabel, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                        Text(
                            text = if (a.taken) "你已接管 · ${a.sessionTitle.orEmpty()}" else a.sessionTitle.orEmpty(),
                            fontSize = 12.sp,
                            color = c.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    QuietButton(onClick = { onWatch(a) }, height = 32.dp, radius = 10.dp) {
                        Text("观看", fontSize = 12.5.sp)
                    }
                    if (a.tool != "terminal" || a.id != null) {
                        QuietButton(
                            onClick = { onToggleHold(a) },
                            enabled = busyAgent == null,
                            height = 32.dp,
                            radius = 10.dp,
                        ) {
                            Text(if (a.taken) "交还" else "接管", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaProgressSection(providers: List<UsageQuotas.Provider>) {
    val c = Theme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("额度", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(start = 4.dp))
        Column(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 0.dp).padding(horizontal = 14.dp, vertical = 5.dp)) {
            providers.forEach { p ->
                p.windows.orEmpty().filter { it.usedPercent != null }.forEach { w ->
                    val used = (w.usedPercent ?: 0.0).coerceIn(0.0, 100.0)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("${p.name} · ${w.label}", fontSize = 13.sp, color = c.ink, modifier = Modifier.weight(1f))
                            Text(
                                text = "已用 ${used.roundToInt()}%",
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (used >= 90.0) c.attentionText else c.ink3,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(c.subtle),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth((used / 100.0).toFloat())
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(if (used >= 90.0) c.attentionDot else c.ink),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 选择一个 Git 仓库查看改动（1:1 复刻 iOS GitProjectsView）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GitProjectsSheet(
    model: AppModel,
    target: ControlTarget,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val repos = remember(model.projects, target.hostId) {
        model.projects[target.hostId]?.filter { it.isGit == true }.orEmpty()
    }
    val states = remember(target.hostId) { mutableStateMapOf<String, GitBranchesState>() }
    var picked by remember { mutableStateOf<GitBranchesState?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Git · ${target.name}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }

            if (repos.isEmpty()) {
                Text(
                    text = "这台设备暂未检测到 Git 仓库",
                    fontSize = 14.sp,
                    color = c.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp),
                ) {
                    items(repos, key = { it.id }) { p ->
                        val state = states[p.id]
                        LaunchedEffect(p.id) {
                            if (states[p.id] == null) {
                                runCatching { model.gitBranches(target, p.id, summaryOnly = true) }
                                    .onSuccess { states[p.id] = it }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 16.dp, padding = 14.dp)
                                .clickable(enabled = state != null) { picked = state },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                                    Text(state?.display ?: p.branch ?: "HEAD", fontSize = 12.sp, color = c.ink3)
                                }
                            }
                            if (state != null) {
                                if (state.shareGit != true) {
                                    Text("未共享差异", fontSize = 12.sp, color = c.ink3)
                                }
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(18.dp))
                            } else {
                                SquareSpinner(size = 16.dp, remote = true)
                            }
                        }
                    }
                }
            }
        }
    }

    picked?.let { branchState ->
        GitReviewSheet(
            target = target,
            projectId = branchState.projectId,
            shared = branchState.shareGit == true,
            model = model,
            onLoadSummary = { model.reviewChanges<GitChangesSummary>(target, branchState.projectId) },
            onLoadPatch = { relPath, staged -> model.reviewChanges<GitDiffPayload>(target, branchState.projectId, relPath, staged) },
            onDismiss = { picked = null },
        )
    }
}
