package app.hsocial.mobile.features.sessions

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.EntryKind
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.PromptAttempt
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.core.json
import app.hsocial.mobile.core.sessions.LiveMonitorScope
import app.hsocial.mobile.core.sessions.LiveTopologyDeviceGroup
import app.hsocial.mobile.core.sessions.LiveTopologyEdge
import app.hsocial.mobile.core.sessions.LiveTopologyEdgeKind
import app.hsocial.mobile.core.sessions.LiveTopologyNode
import app.hsocial.mobile.core.sessions.LiveTopologyStatus
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.hsocialOrbitColor
import app.hsocial.mobile.designsystem.rememberReducedMotion
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 全局跨设备实时会话拓扑监控页（Live Session Topology Monitor）：
 * - 实时 / 最近切换（无运行中会话时温和回落最近活跃）；
 * - 按设备与智能体筛选；
 * - 按设备分组的极简工作室卡片 + 真实坐标 Canvas 委派/跨设备贝塞尔连线；
 * - 运行态统一采用圆角方形流光 SquareSpinner；
 * - 点击节点打开底部详情检查抽屉（最新动态、快捷追问、直达原会话）。
 */
@Composable
fun LiveTopologyMonitorScreen(
    model: AppModel,
    onOpenSession: (hostId: String, viaHostId: String?, sessionId: String) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()
    val reducedMotion = rememberReducedMotion()

    var monitorScope by remember { mutableStateOf(LiveMonitorScope.LIVE) }
    var deviceFilter by remember { mutableStateOf("all") }
    var agentFilter by remember { mutableStateOf("all") }
    var refreshing by remember { mutableStateOf(false) }
    var inspectedNode by remember { mutableStateOf<LiveTopologyNode?>(null) }

    val snapshot = remember(uiTick, monitorScope, deviceFilter, agentFilter) {
        model.liveTopology(
            scope = monitorScope,
            deviceFilter = deviceFilter,
            agentFilter = agentFilter,
        )
    }

    // Reset stale filters if filtered device/agent is no longer available
    LaunchedEffect(snapshot.availableDevices, snapshot.availableAgents) {
        if (deviceFilter != "all" && snapshot.availableDevices.none { it.hostId == deviceFilter }) {
            deviceFilter = "all"
        }
        if (agentFilter != "all" && snapshot.availableAgents.none { it.agentId == agentFilter }) {
            agentFilter = "all"
        }
    }

    // Keep inspected node synced with latest snapshot
    val liveInspected = inspectedNode?.let { sel ->
        snapshot.nodes.firstOrNull { it.key == sel.key } ?: sel
    }

    val hasAnimatedEdge = snapshot.edges.any { it.status == LiveTopologyStatus.RUNNING }
    val flowPhase = if (hasAnimatedEdge && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "live_topo_flow")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "live_topo_phase",
        )
        anim
    } else {
        0f
    }

    var rootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val nodeRects = remember { mutableStateMapOf<String, Rect>() }

    Column(modifier = Modifier.fillMaxSize().background(c.desk)) {
        // Top header bar
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            GlassCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                size = 40.dp,
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("实时拓扑", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Text(
                    text = "${snapshot.runningCount} 运行中 · ${snapshot.waitingCount} 待处理 · ${snapshot.activeDeviceCount} 台活跃设备",
                    fontSize = 12.sp,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(c.card)
                    .border(0.5.dp, c.line, CircleShape)
                    .clickable(enabled = !refreshing) {
                        refreshing = true
                        scope.launch {
                            try {
                                model.refreshAll()
                            } finally {
                                refreshing = false
                            }
                        }
                    },
            ) {
                if (refreshing) {
                    SquareSpinner(size = 18.dp)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = c.ink, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Scope toggle: LIVE / RECENT
        FilterTabs(
            selection = monitorScope,
            items = listOf(
                LiveMonitorScope.LIVE to "实时${if (snapshot.liveTotalBeforeFilters > 0) " (${snapshot.liveTotalBeforeFilters})" else ""}",
                LiveMonitorScope.RECENT to "最近活跃",
            ),
            onSelect = { monitorScope = it },
            modifier = Modifier.padding(bottom = 8.dp),
        )

        // Gentle fallback banner when LIVE has 0 active sessions
        if (snapshot.fallbackToRecent) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.card)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
                Text(
                    text = "当前没有运行中的会话，已自动展示最近活跃会话",
                    fontSize = 12.5.sp,
                    color = c.ink2,
                )
            }
            Spacer(Modifier.height(6.dp))
        }

        // Device & Agent filter capsules
        if (snapshot.availableDevices.size > 1 || snapshot.availableAgents.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                if (snapshot.availableDevices.size > 1) {
                    TopologyFilterChip(
                        label = "全部设备",
                        selected = deviceFilter == "all",
                        onClick = { deviceFilter = "all" },
                    )
                    snapshot.availableDevices.forEach { dev ->
                        TopologyFilterChip(
                            label = "${dev.hostName} (${dev.count})",
                            selected = deviceFilter == dev.hostId,
                            leading = { HostGlyph(dev.platform, size = 12.dp, tint = if (deviceFilter == dev.hostId) c.onInkFill else c.ink3) },
                            onClick = { deviceFilter = if (deviceFilter == dev.hostId) "all" else dev.hostId },
                        )
                    }
                }
                if (snapshot.availableAgents.size > 1) {
                    if (snapshot.availableDevices.size > 1) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .width(1.dp)
                                .height(16.dp)
                                .background(c.line),
                        )
                    }
                    TopologyFilterChip(
                        label = "全部智能体",
                        selected = agentFilter == "all",
                        onClick = { agentFilter = "all" },
                    )
                    snapshot.availableAgents.forEach { ag ->
                        TopologyFilterChip(
                            label = "${ag.agentLabel} (${ag.count})",
                            selected = agentFilter == ag.agentId,
                            leading = { AgentMark(ag.agentId, size = 13.dp) },
                            onClick = { agentFilter = if (agentFilter == ag.agentId) "all" else ag.agentId },
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        // Main topology canvas + device groups
        if (snapshot.devices.isEmpty()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp),
            ) {
                Icon(Icons.Rounded.Hub, contentDescription = null, tint = c.faint, modifier = Modifier.size(36.dp))
                Text("暂无可监控的会话拓扑", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Text("在线设备有会话运行、等待审批或跨设备委派时，会在这里实时连线展示。", fontSize = 13.sp, color = c.ink3)
            }
        } else {
            val validKeys = remember(snapshot) { snapshot.nodes.mapTo(HashSet()) { it.key } }
            LaunchedEffect(validKeys) {
                nodeRects.keys.retainAll(validKeys)
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { rootCoords = it },
                ) {
                    // Device group cards
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 22.dp, top = 8.dp, bottom = 32.dp),
                    ) {
                        snapshot.devices.forEach { group ->
                            TopologyDeviceGroupCard(
                                group = group,
                                onNodePositioned = { key, coords ->
                                    val root = rootCoords
                                    if (root != null && root.isAttached && coords.isAttached) {
                                        nodeRects[key] = root.localBoundingBoxOf(coords, clipBounds = false)
                                    }
                                },
                                onSelectNode = { inspectedNode = it },
                            )
                        }
                    }

                    // Real-coordinate Canvas overlay for delegation & cross-device links
                    if (snapshot.edges.isNotEmpty()) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            val dashCross = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
                            val strokeW = 1.5.dp.toPx()
                            val gutterX = size.width - 10.dp.toPx()

                            snapshot.edges.forEachIndexed { idx, edge ->
                                val from = nodeRects[edge.fromKey] ?: return@forEachIndexed
                                val to = nodeRects[edge.toKey] ?: return@forEachIndexed
                                val isCross = edge.kind == LiveTopologyEdgeKind.CROSS_DEVICE
                                val isRunning = edge.status == LiveTopologyStatus.RUNNING
                                val isWaiting = edge.status == LiveTopologyStatus.WAITING

                                val color = when {
                                    isWaiting -> c.attentionDot.copy(alpha = 0.80f)
                                    isCross && isRunning -> c.orange.copy(alpha = 0.82f)
                                    isCross -> c.link.copy(alpha = 0.65f)
                                    isRunning -> c.ink2.copy(alpha = 0.68f)
                                    else -> c.ink3.copy(alpha = 0.36f)
                                }

                                val path = Path()
                                val p0: Offset
                                val p1: Offset
                                val p2: Offset
                                val p3: Offset
                                if (isCross) {
                                    val laneX = gutterX - (idx % 3) * 4.dp.toPx()
                                    p0 = Offset(from.right, from.center.y)
                                    p3 = Offset(to.right, to.center.y)
                                    p1 = Offset(laneX, from.center.y)
                                    p2 = Offset(laneX, to.center.y)
                                } else {
                                    val railX = minOf(from.left, to.left) + 8.dp.toPx()
                                    p0 = Offset(railX, from.bottom)
                                    p3 = Offset(to.left, to.center.y)
                                    p1 = Offset(railX, to.center.y)
                                    p2 = Offset((railX + to.left) * 0.5f, to.center.y)
                                }

                                path.moveTo(p0.x, p0.y)
                                path.cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)

                                drawPath(
                                    path = path,
                                    color = color,
                                    style = Stroke(
                                        width = if (isRunning || isWaiting) strokeW * 1.15f else strokeW,
                                        cap = StrokeCap.Round,
                                        pathEffect = if (isCross) dashCross else null,
                                    ),
                                )

                                // Endpoint dots
                                drawCircle(color = color, radius = 2.6.dp.toPx(), center = p0)
                                drawCircle(color = color, radius = 3.0.dp.toPx(), center = p3)

                                // Animated flowing pulse particle on active edges
                                if (isRunning && !reducedMotion) {
                                    val t = ((flowPhase + idx * 0.23f) % 1f)
                                    val inv = 1f - t
                                    val bx = inv * inv * inv * p0.x + 3 * inv * inv * t * p1.x + 3 * inv * t * t * p2.x + t * t * t * p3.x
                                    val by = inv * inv * inv * p0.y + 3 * inv * inv * t * p1.y + 3 * inv * t * t * p2.y + t * t * t * p3.y
                                    drawCircle(
                                        color = if (isCross) c.orange else c.link,
                                        radius = 3.2.dp.toPx(),
                                        center = Offset(bx, by),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom detail inspection drawer
    if (liveInspected != null) {
        LiveNodeInspectorSheet(
            model = model,
            node = liveInspected,
            onOpenSession = {
                val targetNode = liveInspected
                inspectedNode = null
                onOpenSession(targetNode.hostId, targetNode.viaHostId, targetNode.sessionId)
            },
            onDismiss = { inspectedNode = null },
        )
    }
}

@Composable
private fun TopologyFilterChip(
    label: String,
    selected: Boolean,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(if (selected) c.inkFill else c.card)
            .border(0.5.dp, if (selected) c.inkFill else c.line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
    ) {
        if (leading != null) leading()
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) c.onInkFill else c.ink2,
            maxLines = 1,
        )
    }
}

@Composable
private fun TopologyDeviceGroupCard(
    group: LiveTopologyDeviceGroup,
    onNodePositioned: (key: String, coords: LayoutCoordinates) -> Unit,
    onSelectNode: (LiveTopologyNode) -> Unit,
) {
    val c = Theme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .surfaceCard(radius = 18.dp, padding = 13.dp),
    ) {
        // Device header
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.subtle),
            ) {
                HostGlyph(group.platform, size = 15.dp, tint = c.ink)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(group.hostName, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = buildList {
                    if (group.transportLabel.isNotBlank()) add(group.transportLabel)
                    group.cpuPercent?.let { add("CPU ${it.roundToInt()}%") }
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(meta, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (group.runningCount > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(c.subtle)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    SquareSpinner(size = 12.dp, remote = group.viaHostId != null)
                    Text("${group.runningCount}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = c.ink)
                }
            }
            if (group.waitingCount > 0) {
                StatusChip("${group.waitingCount} 待处理", tone = StatusChipTone.Attention)
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

        // Session node cards
        group.nodes.forEach { node ->
            val isLocalChild = node.parentKey?.startsWith("${group.hostId}:") == true
            TopologyNodeRow(
                node = node,
                indented = isLocalChild,
                onPositioned = { coords -> onNodePositioned(node.key, coords) },
                onClick = { onSelectNode(node) },
            )
        }
    }
}

@Composable
private fun TopologyNodeRow(
    node: LiveTopologyNode,
    indented: Boolean,
    onPositioned: (LayoutCoordinates) -> Unit,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    val borderColor = when (node.status) {
        LiveTopologyStatus.WAITING -> c.attentionRing
        LiveTopologyStatus.ERROR -> c.dangerBorder
        else -> c.lineSubtle
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (indented) 16.dp else 0.dp)
            .onGloballyPositioned(onPositioned)
            .clip(RoundedCornerShape(13.dp))
            .background(if (node.contextParent) c.desk.copy(alpha = 0.65f) else c.desk)
            .border(0.6.dp, borderColor, RoundedCornerShape(13.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        if (indented) {
            Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(13.dp))
        }
        val isRemoteNode = node.viaHostId != null || node.session.remoteOrigin != null
        AgentDisc(
            agentId = node.agentId,
            size = 28.dp,
            waiting = node.status == LiveTopologyStatus.WAITING,
            running = node.status == LiveTopologyStatus.RUNNING,
            failed = node.status == LiveTopologyStatus.ERROR,
            remote = isRemoteNode,
            cutoutColor = c.desk,
        )

        Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = node.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                StatusChip(node.roleLabel, tone = StatusChipTone.Neutral)
            }
            val sub = buildList {
                if (node.modelLabel.isNotBlank()) add(node.modelLabel)
                node.projectName?.takeIf(String::isNotBlank)?.let { add(it) }
                Format.relative(node.updatedAt).takeIf(String::isNotBlank)?.let { add(it) }
            }.joinToString(" · ")
            if (sub.isNotBlank()) {
                Text(sub, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        // Status glyph: AgentDisc already carries LogoOrbitLoader when running
        when (node.status) {
            LiveTopologyStatus.RUNNING -> Text(
                text = "运行中",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = hsocialOrbitColor(remote = node.viaHostId != null || node.session.remoteOrigin != null),
            )
            LiveTopologyStatus.WAITING -> Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(c.attentionTint)
                    .padding(horizontal = 6.dp, vertical = 3.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(c.attentionDot))
                Text("${node.waitingCount}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
            }
            LiveTopologyStatus.ERROR -> Icon(Icons.Rounded.Error, contentDescription = "异常", tint = c.danger, modifier = Modifier.size(16.dp))
            LiveTopologyStatus.DONE -> Icon(Icons.Rounded.CheckCircle, contentDescription = "完成", tint = c.ok, modifier = Modifier.size(15.dp))
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveNodeInspectorSheet(
    model: AppModel,
    node: LiveTopologyNode,
    onOpenSession: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val uiTick by model.uiTick.collectAsState()
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.76f).dp

    var followUp by remember(node.key) { mutableStateOf("") }
    var sending by remember(node.key) { mutableStateOf(false) }
    val attempt = remember(node.key) { PromptAttempt() }

    DisposableEffect(node.hostId, node.viaHostId, node.sessionId) {
        val lease = model.acquireSessionSubscription(node.hostId, node.viaHostId, node.sessionId)
        onDispose { model.releaseSessionSubscription(lease) }
    }

    LaunchedEffect(node.hostId, node.viaHostId, node.sessionId) {
        if (model.isTargetUsable(node.hostId, node.viaHostId)) {
            model.loadSession(node.hostId, node.viaHostId, node.sessionId)
        }
    }

    val detail = remember(uiTick, node.key) { model.sessionDetail(node.hostId, node.viaHostId, node.sessionId) }
    val loading = remember(uiTick, node.key) { model.sessionLoading(node.hostId, node.viaHostId, node.sessionId) }
    val recentEntries = remember(detail?.entries) {
        detail?.entries.orEmpty()
            .filter { !it.text.isNullOrBlank() || !it.title.isNullOrBlank() || !it.command.isNullOrBlank() }
            .takeLast(12)
    }

    fun sendQuickFollowUp() {
        val trimmed = followUp.trim()
        if (trimmed.isEmpty() || sending) return
        sending = true
        scope.launch {
            try {
                val base = mapOf<String, JSONValue>(
                    "expectedHostId" to node.hostId.json,
                    "sessionId" to node.sessionId.json,
                    "text" to trimmed.json,
                )
                model.sendPromptResult(node.hostId, node.viaHostId, attempt.prepare(base))
                followUp = ""
                model.showToast("paperplane.fill", "已发送追问指令")
            } catch (e: Exception) {
                model.showToast("exclamationmark.triangle.fill", e.message ?: "发送失败", true)
            } finally {
                sending = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            // Inspector header
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                val isRemoteNode = node.viaHostId != null || node.session.remoteOrigin != null
                AgentDisc(
                    agentId = node.agentId,
                    size = 28.dp,
                    waiting = node.status == LiveTopologyStatus.WAITING,
                    running = node.status == LiveTopologyStatus.RUNNING,
                    failed = node.status == LiveTopologyStatus.ERROR,
                    remote = isRemoteNode,
                    cutoutColor = c.desk,
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(node.title, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    }
                    Text(
                        text = listOfNotNull(node.hostName, node.roleLabel, node.modelLabel.takeIf(String::isNotBlank)).joinToString(" · "),
                        fontSize = 12.sp,
                        color = c.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                PillButton(text = "打开会话", solid = true, onClick = onOpenSession)
            }

            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

            // Latest activity feed
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 320.dp),
            ) {
                when {
                    detail == null && loading -> {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SquareSpinner(size = 22.dp, remote = node.viaHostId != null)
                                Text("正在读取会话最新动态…", fontSize = 12.5.sp, color = c.ink3)
                            }
                        }
                    }
                    recentEntries.isEmpty() -> {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("暂无可展示的最新动态", fontSize = 13.sp, color = c.ink3)
                        }
                    }
                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            itemsIndexed(recentEntries, key = { i, e -> "${e.id}_$i" }) { _, entry ->
                                LiveInspectorEntryCard(entry = entry, onOpenSession = onOpenSession)
                            }
                        }
                    }
                }
            }

            // Quick follow-up input
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.composerCard)
                        .border(0.5.dp, c.line, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    if (followUp.isEmpty()) {
                        Text("向该会话发送快捷追问指令…", fontSize = 13.5.sp, color = c.faint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BasicTextField(
                        value = followUp,
                        onValueChange = { followUp = it },
                        textStyle = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp, color = c.ink),
                        cursorBrush = SolidColor(c.orange),
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val canSend = followUp.trim().isNotEmpty() && !sending && model.isTargetUsable(node.hostId, node.viaHostId)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (canSend) c.orange else c.subtle)
                        .clickable(enabled = canSend) {
                            focusManager.clearFocus()
                            sendQuickFollowUp()
                        },
                ) {
                    if (sending) {
                        SquareSpinner(size = 15.dp, tint = Color.White, strokeWidth = 1.8.dp)
                    } else {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = "发送追问",
                            tint = if (canSend) Color.White else c.faint,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveInspectorEntryCard(
    entry: SessionEntry,
    onOpenSession: () -> Unit,
) {
    val c = Theme.colors
    val label = when (entry.kind) {
        EntryKind.user -> "你"
        EntryKind.assistant -> "回复"
        EntryKind.tool -> entry.title?.ifBlank { null } ?: "工具调用"
        EntryKind.permission -> "待审批"
        EntryKind.question -> "待回答"
        else -> "动态"
    }
    val body = entry.text?.trim()?.takeIf(String::isNotBlank)
        ?: entry.command?.trim()?.takeIf(String::isNotBlank)
        ?: entry.title?.trim().orEmpty()

    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (entry.kind == EntryKind.permission && entry.status == "pending") c.attentionTint else c.card)
            .border(
                0.5.dp,
                if (entry.kind == EntryKind.permission && entry.status == "pending") c.attentionRing else c.lineSubtle,
                RoundedCornerShape(12.dp),
            )
            .clickable(enabled = entry.kind == EntryKind.permission || entry.kind == EntryKind.question, onClick = onOpenSession)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (entry.kind == EntryKind.tool) {
                val rt = ToolRuntimeKind.detect(entry.title, entry.command)
                ToolRuntimeTile(runtime = rt, loading = entry.status == "running", failed = entry.status == "failed" || entry.status == "error", size = 18.dp)
            }
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.weight(1f))
            if (entry.kind == EntryKind.permission && entry.status == "pending") {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("去处理", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
                    Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = c.attentionText, modifier = Modifier.size(12.dp))
                }
            }
        }
        if (body.isNotBlank()) {
            Text(
                text = body,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = c.ink,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
