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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiOff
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.EntryKind
import app.hsocial.mobile.core.PromptAttempt
import app.hsocial.mobile.core.SessionDetail
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.core.json
import app.hsocial.mobile.core.sessions.WorkflowGraphSnapshot
import app.hsocial.mobile.core.sessions.WorkflowHostGroup
import app.hsocial.mobile.core.sessions.WorkflowHostGroupPartition
import app.hsocial.mobile.core.sessions.WorkflowNode
import app.hsocial.mobile.core.sessions.WorkflowNodeStatus
import app.hsocial.mobile.core.sessions.WorkflowVisualStatus
import app.hsocial.mobile.core.sessions.partitionHostGroupWorkers
import app.hsocial.mobile.core.sessions.partitionWorkflowWorkers
import app.hsocial.mobile.core.sessions.pickDefaultWorkflowNodeKey
import app.hsocial.mobile.core.sessions.resolveWorkflowVisualStatus
import app.hsocial.mobile.core.sessions.shouldUseDirectTopology
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.LogoOrbitLoader
import app.hsocial.mobile.designsystem.MarkdownText
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.hsocialOrbitColor
import app.hsocial.mobile.features.conversation.BotPresentationCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

private enum class WorkflowViewMode { Graph, List }
private enum class WorkerPortMode { Vertical, Left, Right }

private data class MeasuredEdgePath(
    val path: Path,
    val status: WorkflowVisualStatus,
    val scope: String,
    val isReturn: Boolean = false,
    val highlight: Boolean = false,
)

private fun formatWorkflowDuration(durationMs: Double?): String? {
    val ms = durationMs ?: return null
    if (ms < 500.0) return null
    if (ms < 10_000.0) return String.format(Locale.US, "%.1fs", ms / 1000.0)
    val sec = (ms / 1000.0).toInt()
    return if (sec < 60) "${sec}s" else "${sec / 60}分${sec % 60}秒"
}

private fun resolveNodeViaHostId(
    model: AppModel,
    parentHostId: String,
    parentViaHostId: String?,
    nodeHostId: String,
): String? {
    if (nodeHostId == parentHostId) return parentViaHostId
    return model.targetInfo(nodeHostId, null)?.viaHostId
        ?: model.targetInfo(nodeHostId, parentViaHostId ?: parentHostId)?.viaHostId
}

@Composable
private fun rememberSharedSecondClock(active: Boolean): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    return nowMs
}

/**
 * 工作流拓扑与所选节点实时检查器 BottomSheet（对齐 PC v0.8.1 WorkflowCollabPane + WorkflowGraphCanvas + WorkflowNodeInspector）：
 * - 上半区：点阵背景 DAG 拓扑画布（≥5 节点渐进解锁拓扑/列表切换、搜索、状态/范围筛选与折叠已完成）
 * - 下半区：所选子会话实时订阅流 + 工具摘要 + 停止 / 进入完整会话 + 内联追问输入框（或只读说明条）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkflowTopologySheet(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    session: SessionDetail,
    parentRunning: Boolean,
    initialNodeKey: String? = null,
    onOpenFullSession: (targetHostId: String, targetViaHostId: String?, targetSessionId: String) -> Unit,
    onDelegateSubAgent: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val uiTick by model.uiTick.collectAsState()

    val graph = remember(uiTick, hostId, viaHostId, session, parentRunning) {
        model.workflowGraph(hostId, viaHostId, session, parentRunning)
    }

    var graphOpen by remember(session.id) { mutableStateOf(true) }
    var viewMode by remember(session.id) { mutableStateOf(WorkflowViewMode.Graph) }
    var statusFilter by remember(session.id) { mutableStateOf("all") }
    var scopeFilter by remember(session.id) { mutableStateOf("all") }
    var query by remember(session.id) { mutableStateOf("") }
    var collapseDone by remember(session.id) { mutableStateOf(true) }
    var expandedHostIds by remember(session.id) { mutableStateOf(emptySet<String>()) }
    var selectedKey by remember(session.id, initialNodeKey) { mutableStateOf(initialNodeKey) }

    val effectiveSelectedKey = remember(graph.workers, selectedKey) {
        pickDefaultWorkflowNodeKey(graph.workers, selectedKey)
    }
    val selectedNode = remember(graph.workers, effectiveSelectedKey) {
        graph.workers.firstOrNull { it.key == effectiveSelectedKey }
    }

    val isLargeFanOut = graph.workers.size >= 5
    val effectiveViewMode = if (isLargeFanOut) viewMode else WorkflowViewMode.Graph
    val effectiveStatusFilter = if (
        !isLargeFanOut || statusFilter == "all" ||
        graph.workers.any { resolveWorkflowVisualStatus(it).name == statusFilter }
    ) {
        if (isLargeFanOut) statusFilter else "all"
    } else {
        "all"
    }
    val effectiveScopeFilter = if (
        !isLargeFanOut || scopeFilter == "all" ||
        graph.workers.any { it.scope == scopeFilter }
    ) {
        if (isLargeFanOut) scopeFilter else "all"
    } else {
        "all"
    }

    val partition = remember(
        graph.workers,
        effectiveStatusFilter,
        effectiveScopeFilter,
        isLargeFanOut,
        query,
        effectiveViewMode,
        collapseDone,
        effectiveSelectedKey,
    ) {
        partitionWorkflowWorkers(
            workers = graph.workers,
            statusFilter = effectiveStatusFilter,
            scopeFilter = effectiveScopeFilter,
            query = if (isLargeFanOut) query else "",
            collapseDone = isLargeFanOut && effectiveViewMode == WorkflowViewMode.Graph && collapseDone,
            selectedKey = effectiveSelectedKey,
        )
    }

    val hasAnyRunningWorker = remember(graph.workers) {
        graph.workers.any { it.visualStatus == WorkflowVisualStatus.running }
    }
    val nowMs = rememberSharedSecondClock(hasAnyRunningWorker)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .background(c.desk)
                .imePadding(),
        ) {
            // 顶部拖拽条指示器
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.card)
                    .padding(top = 8.dp, bottom = 4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(c.lineControl),
                )
            }

            // 顶部状态摘要条 + 委派入口
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.card)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = if (graph.runningCount > 0) c.link else c.ink2,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "工作流拓扑",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                    maxLines = 1,
                )

                val summaryText = when {
                    graph.waitingCount > 0 -> "${graph.waitingCount} 待确认 · ${graph.workers.size} 节点"
                    graph.runningCount > 0 -> "${graph.runningCount}/${graph.workers.size} 运行中"
                    else -> "${graph.workers.size} 节点"
                }
                val summaryBg = when {
                    graph.waitingCount > 0 || graph.runningCount > 0 -> c.attentionTint
                    else -> c.subtle
                }
                val summaryFg = when {
                    graph.waitingCount > 0 || graph.runningCount > 0 -> c.attentionText
                    else -> c.ink2
                }
                Text(
                    text = summaryText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = summaryFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(summaryBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )

                Spacer(Modifier.weight(1f))

                if (onDelegateSubAgent != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.subtle)
                            .border(0.5.dp, c.lineControl, RoundedCornerShape(8.dp))
                            .clickable(onClick = onDelegateSubAgent)
                            .padding(horizontal = 8.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = c.ink, modifier = Modifier.size(13.dp))
                        Text("委派", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(c.subtle)
                        .clickable { graphOpen = !graphOpen },
                ) {
                    Icon(
                        imageVector = if (graphOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (graphOpen) "收起拓扑" else "展开拓扑",
                        tint = c.ink2,
                        modifier = Modifier.size(17.dp),
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(c.subtle)
                        .clickable(onClick = onDismiss),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = c.ink2, modifier = Modifier.size(16.dp))
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

            // 上半区：拓扑画布 或 高密列表（可折叠）
            if (graphOpen) {
                // ≥5 节点渐进解锁：视图切换、搜索、状态/范围筛选、折叠已完成
                if (isLargeFanOut) {
                    WorkflowLargeFanOutControls(
                        viewMode = effectiveViewMode,
                        onViewModeChange = { viewMode = it },
                        statusFilter = effectiveStatusFilter,
                        onStatusFilterChange = { statusFilter = it },
                        scopeFilter = effectiveScopeFilter,
                        onScopeFilterChange = { scopeFilter = it },
                        query = query,
                        onQueryChange = { query = it },
                        collapseDone = collapseDone,
                        onToggleCollapseDone = {
                            collapseDone = !collapseDone
                            expandedHostIds = emptySet()
                        },
                        counts = partition.counts,
                        localCount = partition.localCount,
                        deviceCount = partition.deviceCount,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                }

                if (effectiveViewMode == WorkflowViewMode.Graph) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        WorkflowGraphCanvas(
                            graph = graph,
                            visibleWorkers = if (isLargeFanOut) partition.filtered else graph.workers,
                            collapseDone = isLargeFanOut && effectiveStatusFilter != "done" && query.isBlank() && collapseDone,
                            expandedHostIds = expandedHostIds,
                            selectedKey = effectiveSelectedKey,
                            nowMs = nowMs,
                            onSelectNode = { selectedKey = it },
                            onExpandHost = { hostGroupId -> expandedHostIds = expandedHostIds + hostGroupId },
                        )
                    }
                } else {
                    WorkflowCompactNodeList(
                        workers = partition.filtered,
                        selectedKey = effectiveSelectedKey,
                        nowMs = nowMs,
                        onSelectNode = { selectedKey = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 250.dp),
                    )
                }
            } else if (graph.workers.isNotEmpty()) {
                // 拓扑收起时的紧凑节点切换条
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(c.card)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    graph.workers.forEach { w ->
                        val active = w.key == effectiveSelectedKey
                        val vs = w.visualStatus
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) c.link.copy(alpha = 0.12f) else c.subtle)
                                .border(0.5.dp, if (active) c.link else c.line, RoundedCornerShape(8.dp))
                                .clickable { selectedKey = w.key }
                                .padding(horizontal = 8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(statusDotColor(vs)),
                            )
                            if (w.scope == "device") {
                                Icon(
                                    platformDeviceIcon(w.platform, w.headless),
                                    contentDescription = null,
                                    tint = if (active) c.link else c.ink2,
                                    modifier = Modifier.size(12.dp),
                                )
                            } else {
                                AgentMark(w.agentId, size = 12.dp)
                            }
                            Text(
                                text = if (w.scope == "device") (w.role?.takeIf(String::isNotBlank) ?: w.hostName) else (w.role?.takeIf(String::isNotBlank) ?: w.title),
                                fontSize = 11.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) c.link else c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 140.dp),
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = c.line)

            // 下半区：所选节点实时检查器
            if (selectedNode != null) {
                WorkflowNodeInspectorPane(
                    model = model,
                    parentHostId = hostId,
                    parentViaHostId = viaHostId,
                    node = selectedNode,
                    uiTick = uiTick,
                    onOpenFullSession = onOpenFullSession,
                    onDelegateSubAgent = onDelegateSubAgent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(c.app)
                        .padding(24.dp),
                ) {
                    Text(
                        text = "选择一个节点查看实时执行过程并直接追问",
                        fontSize = 13.sp,
                        color = c.ink3,
                    )
                }
            }
        }
    }
}

@Composable
private fun statusDotColor(status: WorkflowVisualStatus): Color {
    val c = Theme.colors
    return when (status) {
        WorkflowVisualStatus.waiting -> c.attentionDot
        WorkflowVisualStatus.running -> c.orange
        WorkflowVisualStatus.error -> c.danger
        WorkflowVisualStatus.queued -> c.ink3
        WorkflowVisualStatus.done -> c.ok
        WorkflowVisualStatus.offline -> c.faint
    }
}

/**
 * 与 PC 端 `.ks-wf-sq-spinner` 一致的 10dp 静止圆角方框沿边流光加载器（复用通用 SquareSpinner）。
 */
@Composable
private fun MiniSquareSpinner(
    color: Color,
    @Suppress("UNUSED_PARAMETER") coreColor: Color,
    modifier: Modifier = Modifier,
) {
    SquareSpinner(
        size = 12.dp,
        tint = color,
        cornerRadius = 3.2.dp,
        strokeWidth = 1.6.dp,
        modifier = modifier,
    )
}

/**
 * 与 PC 端 `.ks-live-orb.ks-live-orb-warm` 一致的柔光呼吸圆点。
 */
@Composable
private fun BreathingOrb(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "wf_live_orb")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.52f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wf_orb_alpha",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .alpha(pulse * 0.24f)
                .clip(CircleShape)
                .background(color),
        )
        Box(
            modifier = Modifier
                .size(5.5.dp)
                .alpha(pulse)
                .clip(CircleShape)
                .background(color),
        )
    }
}

/**
 * 6 态克制语义状态胶囊（与 PC v0.8.1 WorkflowStatusBadge 及 MiniSquareSpinner 1:1 一致）。
 */
@Composable
fun WorkflowStatusBadge(
    visualStatus: WorkflowVisualStatus,
    scope: String = "device",
    liveSec: Int = 0,
    customLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    when (visualStatus) {
        WorkflowVisualStatus.waiting -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
                    .clip(CircleShape)
                    .background(c.attentionTint)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                BreathingOrb(color = c.attentionDot)
                Text(customLabel ?: "待确认", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText, maxLines = 1)
            }
        }

        WorkflowVisualStatus.running -> {
            val isLocal = scope == "local"
            val orbitColor = hsocialOrbitColor(remote = !isLocal)
            val bg = if (isLocal) c.attentionTint else orbitColor.copy(alpha = 0.12f)
            val fg = if (isLocal) c.attentionText else orbitColor
            val baseLabel = customLabel ?: "运行中"
            val text = if (liveSec > 0) "$baseLabel ${liveSec}s" else baseLabel
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
                    .clip(CircleShape)
                    .background(bg)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                MiniSquareSpinner(color = orbitColor, coreColor = c.card)
                Text(text, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
            }
        }

        WorkflowVisualStatus.error -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
                    .clip(CircleShape)
                    .background(c.dangerTint)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Icon(Icons.Rounded.Error, contentDescription = null, tint = c.danger, modifier = Modifier.size(10.dp))
                Text(customLabel ?: "异常", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = c.danger, maxLines = 1)
            }
        }

        WorkflowVisualStatus.queued -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
                    .clip(CircleShape)
                    .background(c.subtle)
                    .border(0.5.dp, c.lineControl, CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(customLabel ?: "排队中", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = c.ink2, maxLines = 1)
            }
        }

        WorkflowVisualStatus.offline -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
                    .clip(CircleShape)
                    .background(c.subtle)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = c.ink3, modifier = Modifier.size(10.dp))
                Text(customLabel ?: "离线", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = c.ink3, maxLines = 1)
            }
        }

        WorkflowVisualStatus.done -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier
                    .clip(CircleShape)
                    .background(c.okTint)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(10.dp))
                Text(customLabel ?: "已完成", fontSize = 10.sp, fontWeight = FontWeight.Medium, color = c.successText, maxLines = 1)
            }
        }
    }
}

@Composable
private fun WorkflowLargeFanOutControls(
    viewMode: WorkflowViewMode,
    onViewModeChange: (WorkflowViewMode) -> Unit,
    statusFilter: String,
    onStatusFilterChange: (String) -> Unit,
    scopeFilter: String,
    onScopeFilterChange: (String) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    collapseDone: Boolean,
    onToggleCollapseDone: () -> Unit,
    counts: Map<String, Int>,
    localCount: Int,
    deviceCount: Int,
) {
    val c = Theme.colors
    val statusEntries = remember(counts) {
        listOf(
            WorkflowVisualStatus.waiting to "待确认",
            WorkflowVisualStatus.running to "运行中",
            WorkflowVisualStatus.error to "异常",
            WorkflowVisualStatus.queued to "排队中",
            WorkflowVisualStatus.done to "已完成",
            WorkflowVisualStatus.offline to "离线",
        ).filter { (st, _) -> (counts[st.name] ?: 0) > 0 }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(c.desk)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        // 第一行：拓扑/列表切换 + 搜索框 + 折叠已完成
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.subtle)
                    .padding(2.dp),
            ) {
                listOf(
                    Triple(WorkflowViewMode.Graph, Icons.Rounded.AccountTree, "拓扑"),
                    Triple(WorkflowViewMode.List, Icons.AutoMirrored.Rounded.List, "列表"),
                ).forEach { (mode, icon, title) ->
                    val on = mode == viewMode
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (on) c.card else Color.Transparent)
                            .clickable { onViewModeChange(mode) }
                            .padding(horizontal = 7.dp),
                    ) {
                        Icon(icon, contentDescription = null, tint = if (on) c.ink else c.ink3, modifier = Modifier.size(12.dp))
                        Text(title, fontSize = 11.5.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, color = if (on) c.ink else c.ink3)
                    }
                }
            }

            // 紧凑搜索框
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(c.card)
                    .border(0.5.dp, c.line, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("搜索节点/角色…", fontSize = 11.5.sp, color = c.faint, maxLines = 1)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 12.sp, color = c.ink),
                        cursorBrush = SolidColor(c.link),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "清除搜索",
                        tint = c.ink3,
                        modifier = Modifier
                            .size(13.dp)
                            .clickable { onQueryChange("") },
                    )
                }
            }

            if (viewMode == WorkflowViewMode.Graph && (counts["done"] ?: 0) > 2) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (collapseDone) c.primaryFill else c.card)
                        .border(0.5.dp, if (collapseDone) c.ink else c.line, RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleCollapseDone)
                        .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = if (collapseDone) "折叠已完成" else "全部展开",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (collapseDone) c.ink else c.ink3,
                    )
                }
            }
        }

        // 第二行：状态与范围筛选芯片
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            val allOn = statusFilter == "all"
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(25.dp)
                    .clip(CircleShape)
                    .background(if (allOn) c.inkFill else c.card)
                    .border(0.5.dp, if (allOn) Color.Transparent else c.line, CircleShape)
                    .clickable { onStatusFilterChange("all") }
                    .padding(horizontal = 9.dp),
            ) {
                Text(
                    text = "全部 ${counts["all"] ?: 0}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (allOn) c.onInkFill else c.ink2,
                )
            }

            statusEntries.forEach { (st, title) ->
                val active = statusFilter == st.name
                val cnt = counts[st.name] ?: 0
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(25.dp)
                        .clip(CircleShape)
                        .background(if (active) c.inkFill else c.card)
                        .border(0.5.dp, if (active) Color.Transparent else c.line, CircleShape)
                        .clickable { onStatusFilterChange(if (active) "all" else st.name) }
                        .padding(horizontal = 8.dp),
                ) {
                    Box(Modifier.size(5.5.dp).clip(CircleShape).background(statusDotColor(st)))
                    Text(
                        text = "$title $cnt",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (active) c.onInkFill else c.ink2,
                    )
                }
            }

            if (localCount > 0 && deviceCount > 0) {
                Box(Modifier.size(width = 1.dp, height = 14.dp).background(c.line))
                listOf("all" to "全范围", "local" to "子智能体", "device" to "跨设备").forEach { (id, title) ->
                    val on = scopeFilter == id
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(25.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (on) c.primaryFill else c.card)
                            .border(0.5.dp, if (on) c.lineControl else c.lineSubtle, RoundedCornerShape(7.dp))
                            .clickable { onScopeFilterChange(id) }
                            .padding(horizontal = 8.dp),
                    ) {
                        Text(
                            text = title,
                            fontSize = 11.sp,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (on) c.ink else c.ink3,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun portBorderColor(status: WorkflowVisualStatus, scope: String): Color {
    val c = Theme.colors
    return when (status) {
        WorkflowVisualStatus.running -> if (scope == "local") c.orange else c.link
        WorkflowVisualStatus.waiting -> c.attentionDot
        WorkflowVisualStatus.error -> c.danger
        WorkflowVisualStatus.done -> c.ok.copy(alpha = 0.72f)
        WorkflowVisualStatus.queued, WorkflowVisualStatus.offline -> c.lineControl
    }
}

private fun Modifier.registerPort(
    portKey: String,
    ancestorCoords: LayoutCoordinates?,
    registry: MutableMap<String, Offset>,
): Modifier = this.onGloballyPositioned { coords ->
    val root = ancestorCoords ?: return@onGloballyPositioned
    if (!root.isAttached || !coords.isAttached) return@onGloballyPositioned
    val center = Offset(coords.size.width / 2f, coords.size.height / 2f)
    val local = root.localPositionOf(coords, center)
    if (registry[portKey] != local) {
        registry[portKey] = local
    }
}

@Composable
private fun PortDot(
    portKey: String,
    status: WorkflowVisualStatus,
    scope: String,
    ancestorCoords: LayoutCoordinates?,
    registry: MutableMap<String, Offset>,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Box(
        modifier = modifier
            .size(7.dp)
            .clip(CircleShape)
            .background(c.card)
            .border(1.5.dp, portBorderColor(status, scope), CircleShape)
            .registerPort(portKey, ancestorCoords, registry),
    )
}

private fun cubicVerticalPath(p1: Offset, p2: Offset): Path = Path().apply {
    val dy = p2.y - p1.y
    val c = maxOf(16f, kotlin.math.abs(dy) * 0.52f)
    moveTo(p1.x, p1.y)
    cubicTo(p1.x, p1.y + c, p2.x, p2.y - c, p2.x, p2.y)
}

private fun roundedBranchPath(spineX: Float, startY: Float, targetX: Float, targetY: Float, maxRadius: Float): Path =
    Path().apply {
        val dir = if (targetX >= spineX) 1f else -1f
        val dx = kotlin.math.abs(targetX - spineX)
        val dy = targetY - startY
        val r = minOf(maxRadius, dx * 0.45f, kotlin.math.abs(dy) * 0.45f)
        moveTo(spineX, startY)
        if (r < 1.5f) {
            lineTo(spineX, targetY)
            lineTo(targetX, targetY)
        } else {
            val signY = if (dy >= 0f) 1f else -1f
            val turnY = targetY - signY * r
            lineTo(spineX, turnY)
            quadraticTo(spineX, targetY, spineX + dir * r, targetY)
            lineTo(targetX, targetY)
        }
    }

private fun stackedDispatchBusPath(rootOut: Offset, busX: Float, targetPt: Offset, r: Float, dropY: Float): Path =
    Path().apply {
        val midY = rootOut.y + dropY
        moveTo(rootOut.x, rootOut.y)
        lineTo(rootOut.x, midY - r)
        quadraticTo(rootOut.x, midY, rootOut.x - r, midY)
        lineTo(busX + r, midY)
        quadraticTo(busX, midY, busX, midY + r)
        lineTo(busX, targetPt.y - r)
        quadraticTo(busX, targetPt.y, busX + r, targetPt.y)
        lineTo(targetPt.x, targetPt.y)
    }

private fun stackedConvergeBusPath(sourcePt: Offset, busX: Float, joinIn: Offset, r: Float, liftY: Float): Path =
    Path().apply {
        val midY = joinIn.y - liftY
        moveTo(sourcePt.x, sourcePt.y)
        lineTo(busX - r, sourcePt.y)
        quadraticTo(busX, sourcePt.y, busX, sourcePt.y + r)
        lineTo(busX, midY - r)
        quadraticTo(busX, midY, busX - r, midY)
        lineTo(joinIn.x + r, midY)
        quadraticTo(joinIn.x, midY, joinIn.x, midY + r)
        lineTo(joinIn.x, joinIn.y)
    }

private fun DrawScope.drawWorkflowEdge(
    edge: MeasuredEdgePath,
    colors: app.hsocial.mobile.designsystem.HsocialColors,
    dashPhase: Float,
    breathAlpha: Float,
) {
    val widthPx = (if (edge.highlight) 1.9.dp else 1.25.dp).toPx()
    val activeWidthPx = (if (edge.highlight) 2.1.dp else 1.6.dp).toPx()

    if (edge.isReturn && edge.status == WorkflowVisualStatus.running) {
        drawPath(
            path = edge.path,
            color = colors.lineControl,
            style = Stroke(
                width = widthPx,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f),
            ),
        )
        return
    }

    when (edge.status) {
        WorkflowVisualStatus.running -> {
            drawPath(
                path = edge.path,
                color = colors.lineControl,
                style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val flowColor = if (edge.scope == "local") colors.orange else colors.link
            drawPath(
                path = edge.path,
                color = flowColor,
                style = Stroke(
                    width = activeWidthPx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(
                        floatArrayOf(5.dp.toPx(), 13.dp.toPx()),
                        -dashPhase,
                    ),
                ),
            )
        }

        WorkflowVisualStatus.waiting -> {
            drawPath(
                path = edge.path,
                color = colors.attentionDot.copy(alpha = breathAlpha),
                style = Stroke(
                    width = (if (edge.highlight) 2.dp else 1.45.dp).toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 5.dp.toPx()), 0f),
                ),
            )
        }

        WorkflowVisualStatus.error -> {
            drawPath(
                path = edge.path,
                color = colors.danger.copy(alpha = 0.58f),
                style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        WorkflowVisualStatus.queued, WorkflowVisualStatus.offline -> {
            drawPath(
                path = edge.path,
                color = colors.lineControl,
                style = Stroke(
                    width = 1.15.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx()), 0f),
                ),
            )
        }

        WorkflowVisualStatus.done -> {
            drawPath(
                path = edge.path,
                color = colors.ok.copy(alpha = if (edge.highlight) 0.68f else 0.44f),
                style = Stroke(width = widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/**
 * 点阵背景两级 DAG 拓扑画布（与 PC / iOS 重设计方案 1:1 对齐）：
 * - 单设备且 ≤ 4 节点（宽屏）：轻量 1:1 真实端口贝塞尔直连
 * - 多设备或 ≥ 5 节点（含手机窄屏）：按设备分组的两级拓扑 + 真实端口坐标测量 Canvas 连线
 *   - 手机竖屏（< 640dp）：左侧派发总线 + 右侧汇聚总线绕行，零连线穿卡；组内单列左总线直连每张卡
 *   - 平板宽屏（>= 640dp）：设备并排分栏 + 1:1 顶底贝塞尔；宽设备组（>= 440dp 且 ≥5 节点）启用中轴双列总线
 */
@Composable
private fun WorkflowGraphCanvas(
    graph: WorkflowGraphSnapshot,
    visibleWorkers: List<WorkflowNode>,
    collapseDone: Boolean = false,
    expandedHostIds: Set<String> = emptySet(),
    selectedKey: String?,
    nowMs: Long,
    onSelectNode: (String) -> Unit,
    onExpandHost: (String) -> Unit = {},
) {
    val c = Theme.colors
    val root = graph.root
    val join = graph.join
    val dotColor = c.line

    val hostPartitions = remember(visibleWorkers, collapseDone, selectedKey, expandedHostIds) {
        partitionHostGroupWorkers(
            workers = visibleWorkers,
            collapseDone = collapseDone,
            selectedKey = selectedKey,
            expandedHostIds = expandedHostIds,
        )
    }
    val groups = remember(hostPartitions) { hostPartitions.map { it.group } }
    val focusedHostGroupId = remember(selectedKey, hostPartitions) {
        if (selectedKey == null) null
        else hostPartitions.firstOrNull { p -> p.visible.any { it.key == selectedKey } }?.group?.id
    }

    val remoteHostCounts = remember(graph.workers) {
        buildMap<String, Int> {
            graph.workers.forEach { w ->
                if (w.scope == "device") put(w.hostId, (get(w.hostId) ?: 0) + 1)
            }
        }
    }

    val hasAnyRunning = remember(visibleWorkers, root.status) {
        root.status == WorkflowNodeStatus.running || visibleWorkers.any { it.visualStatus == WorkflowVisualStatus.running }
    }
    val hasAnyWaiting = remember(visibleWorkers) {
        visibleWorkers.any { it.visualStatus == WorkflowVisualStatus.waiting }
    }

    val dashPhase = if (hasAnyRunning) {
        val transition = rememberInfiniteTransition(label = "wf_edge_flow")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 36f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "wf_dash_phase",
        )
        phase
    } else {
        0f
    }

    val breathAlpha = if (hasAnyWaiting) {
        val transition = rememberInfiniteTransition(label = "wf_edge_breath")
        val a by transition.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 750, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "wf_breath_alpha",
        )
        a
    } else {
        0.85f
    }

    val localTotal = remember(graph.workers) { graph.workers.count { it.scope == "local" } }
    val remoteTotal = graph.workers.size - localTotal
    val hostCount = remember(graph.workers) { graph.workers.map { "${it.scope}:${it.hostId}" }.toSet().size }
    val rootSubText = remember(root, graph.workers.size, localTotal, remoteTotal, hostCount) {
        listOfNotNull(
            root.agentLabel,
            root.modelLabel,
            if (hostCount > 1) "$hostCount 分组 · ${graph.workers.size} 节点" else "派发 ${graph.workers.size} 个节点",
            if (localTotal > 0 && remoteTotal > 0) "子智能体 $localTotal · 跨设备 $remoteTotal" else null,
        ).joinToString(" · ")
    }
    val rootVisualStatus = if (root.status == WorkflowNodeStatus.running) WorkflowVisualStatus.running else WorkflowVisualStatus.done

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val availableWidth = maxWidth
        val isDirectMode = shouldUseDirectTopology(groups, visibleWorkers) &&
            (visibleWorkers.size <= 1 || availableWidth >= 420.dp)
        val stackLanes = !isDirectMode && (availableWidth < 640.dp || (groups.size >= 3 && availableWidth < 800.dp))

        var canvasCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val macroPorts = remember { mutableStateMapOf<String, Offset>() }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(c.app)
                .onGloballyPositioned { canvasCoords = it }
                .drawBehind {
                    val spacing = 16.dp.toPx()
                    val radius = 0.9.dp.toPx()
                    var y = spacing / 2f
                    while (y < size.height) {
                        var x = spacing / 2f
                        while (x < size.width) {
                            drawCircle(color = dotColor, radius = radius, center = Offset(x, y))
                            x += spacing
                        }
                        y += spacing
                    }
                },
        ) {
            // 真实端口坐标测量的顶/底宏观连线层
            Canvas(modifier = Modifier.matchParentSize()) {
                val rootOut = macroPorts["root-out"] ?: return@Canvas
                val joinIn = macroPorts["join-in"]

                if (isDirectMode) {
                    visibleWorkers.forEach { w ->
                        val pIn = macroPorts["node-in:${w.key}"]
                        val pOut = macroPorts["node-out:${w.key}"]
                        val vs = w.visualStatus
                        val hi = selectedKey == w.key
                        if (pIn != null) {
                            drawWorkflowEdge(
                                MeasuredEdgePath(cubicVerticalPath(rootOut, pIn), vs, w.scope, highlight = hi),
                                c, dashPhase, breathAlpha,
                            )
                        }
                        if (pOut != null && joinIn != null) {
                            drawWorkflowEdge(
                                MeasuredEdgePath(
                                    cubicVerticalPath(pOut, joinIn),
                                    vs,
                                    w.scope,
                                    isReturn = vs != WorkflowVisualStatus.done,
                                    highlight = hi,
                                ),
                                c, dashPhase, breathAlpha,
                            )
                        }
                    }
                } else {
                    val busRadius = 7.dp.toPx()
                    val busDrop = 14.dp.toPx()
                    val leftBusX = 11.dp.toPx()
                    val rightBusX = size.width - 11.dp.toPx()

                    hostPartitions.forEach { part ->
                        val g = part.group
                        val pIn = macroPorts["host-in:${g.id}"]
                        val pOut = macroPorts["host-out:${g.id}"]
                        val isHostHi = focusedHostGroupId == g.id

                        if (pIn != null) {
                            val dPath = if (stackLanes) {
                                stackedDispatchBusPath(rootOut, leftBusX, pIn, busRadius, busDrop)
                            } else {
                                cubicVerticalPath(rootOut, pIn)
                            }
                            drawWorkflowEdge(
                                MeasuredEdgePath(dPath, g.aggregateStatus, g.scope, highlight = isHostHi),
                                c, dashPhase, breathAlpha,
                            )
                        }
                        if (pOut != null && joinIn != null) {
                            val retStatus = if (g.converged) WorkflowVisualStatus.done else g.aggregateStatus
                            val cPath = if (stackLanes) {
                                stackedConvergeBusPath(pOut, rightBusX, joinIn, busRadius, busDrop)
                            } else {
                                cubicVerticalPath(pOut, joinIn)
                            }
                            drawWorkflowEdge(
                                MeasuredEdgePath(cPath, retStatus, g.scope, isReturn = !g.converged, highlight = isHostHi),
                                c, dashPhase, breathAlpha,
                            )
                        }
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                // 根编排节点卡片 + 底部真实出端口
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 320.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.card)
                            .border(
                                width = 0.5.dp,
                                color = if (rootVisualStatus == WorkflowVisualStatus.running) c.attentionRing else c.line,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                platformDeviceIcon(root.platform, root.headless),
                                contentDescription = null,
                                tint = c.ink2,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "${root.hostName} · 主控编排",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            WorkflowStatusBadge(
                                visualStatus = rootVisualStatus,
                                scope = "local",
                                customLabel = if (rootVisualStatus == WorkflowVisualStatus.running) "编排中" else "已完成",
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AgentMark(root.agentId, size = 11.5.dp)
                            Text(
                                text = rootSubText,
                                fontSize = 11.sp,
                                color = c.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (visibleWorkers.isNotEmpty()) {
                        PortDot(
                            portKey = "root-out",
                            status = rootVisualStatus,
                            scope = "local",
                            ancestorCoords = canvasCoords,
                            registry = macroPorts,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 3.5.dp),
                        )
                    }
                }

                // 中间层：轻量直连 OR 按设备分组总线
                if (visibleWorkers.isEmpty()) {
                    Text(
                        text = "当前筛选条件下没有匹配的协作节点",
                        fontSize = 12.sp,
                        color = c.ink3,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                } else if (isDirectMode) {
                    Spacer(Modifier.height(30.dp))
                    if (visibleWorkers.size == 1) {
                        val single = visibleWorkers.first()
                        WorkerNodeCard(
                            node = single,
                            selected = single.key == selectedKey,
                            grouped = false,
                            sharedHost = single.scope == "device" && (remoteHostCounts[single.hostId] ?: 0) > 1,
                            portMode = WorkerPortMode.Vertical,
                            portAncestor = canvasCoords,
                            portRegistry = macroPorts,
                            nowMs = nowMs,
                            onSelect = { onSelectNode(single.key) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 290.dp),
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            visibleWorkers.forEach { node ->
                                WorkerNodeCard(
                                    node = node,
                                    selected = node.key == selectedKey,
                                    grouped = false,
                                    sharedHost = node.scope == "device" && (remoteHostCounts[node.hostId] ?: 0) > 1,
                                    portMode = WorkerPortMode.Vertical,
                                    portAncestor = canvasCoords,
                                    portRegistry = macroPorts,
                                    nowMs = nowMs,
                                    onSelect = { onSelectNode(node.key) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.height(if (stackLanes) 28.dp else 34.dp))
                    if (stackLanes) {
                        // 手机竖屏：左右各留 16dp 总线通道，设备组纵向堆叠，零连线穿卡
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            hostPartitions.forEach { part ->
                                HostGroupContainer(
                                    part = part,
                                    stacked = true,
                                    selectedKey = selectedKey,
                                    highlighted = focusedHostGroupId == part.group.id,
                                    macroAncestor = canvasCoords,
                                    macroPorts = macroPorts,
                                    dashPhase = dashPhase,
                                    breathAlpha = breathAlpha,
                                    nowMs = nowMs,
                                    onSelectNode = onSelectNode,
                                    onExpandHost = { onExpandHost(part.group.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        // 平板宽屏：设备组按节点数加权并排
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            hostPartitions.forEach { part ->
                                val weight = when {
                                    part.visible.size >= 6 -> 2.1f
                                    part.visible.size >= 3 -> 1.35f
                                    else -> 1f
                                }
                                HostGroupContainer(
                                    part = part,
                                    stacked = false,
                                    selectedKey = selectedKey,
                                    highlighted = focusedHostGroupId == part.group.id,
                                    macroAncestor = canvasCoords,
                                    macroPorts = macroPorts,
                                    dashPhase = dashPhase,
                                    breathAlpha = breathAlpha,
                                    nowMs = nowMs,
                                    onSelectNode = onSelectNode,
                                    onExpandHost = { onExpandHost(part.group.id) },
                                    modifier = Modifier.weight(weight),
                                )
                            }
                        }
                    }
                }

                // 汇聚连线间隔 + 汇总收敛节点
                if (join != null && visibleWorkers.isNotEmpty()) {
                    Spacer(Modifier.height(if (stackLanes) 28.dp else 34.dp))

                    val joinVisualStatus = when {
                        join.status == WorkflowNodeStatus.waiting -> WorkflowVisualStatus.waiting
                        join.status == WorkflowNodeStatus.running -> WorkflowVisualStatus.running
                        join.status == WorkflowNodeStatus.error || graph.errorCount > 0 -> WorkflowVisualStatus.error
                        join.status == WorkflowNodeStatus.offline -> WorkflowVisualStatus.offline
                        else -> WorkflowVisualStatus.done
                    }
                    val joinBadgeLabel = when (joinVisualStatus) {
                        WorkflowVisualStatus.waiting -> "待确认"
                        WorkflowVisualStatus.running -> "汇聚中"
                        WorkflowVisualStatus.error -> if (graph.doneCount > 0) "${graph.errorCount} 异常" else "异常"
                        WorkflowVisualStatus.offline -> if (graph.doneCount > 0) "${graph.offlineCount} 离线" else "离线"
                        else -> "已收敛"
                    }
                    val joinBorder = when (joinVisualStatus) {
                        WorkflowVisualStatus.waiting -> c.attentionDot
                        WorkflowVisualStatus.error -> c.dangerBorder
                        WorkflowVisualStatus.running -> c.link.copy(alpha = 0.45f)
                        else -> c.line
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 320.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.card)
                                .border(0.5.dp, joinBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.CallMerge,
                                    contentDescription = null,
                                    tint = c.ink3,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = join.label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                WorkflowStatusBadge(
                                    visualStatus = joinVisualStatus,
                                    scope = "device",
                                    customLabel = joinBadgeLabel,
                                )
                            }
                            Text(
                                text = join.summary,
                                fontSize = 11.sp,
                                color = c.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        PortDot(
                            portKey = "join-in",
                            status = joinVisualStatus,
                            scope = "device",
                            ancestorCoords = canvasCoords,
                            registry = macroPorts,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(y = (-3.5).dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 设备分组容器：纯白细线卡片 + 中性灰头部 + 内部真实执行总线 Canvas（单列左总线 / 宽容器双列中轴总线）。
 */
@Composable
private fun HostGroupContainer(
    part: WorkflowHostGroupPartition,
    stacked: Boolean,
    selectedKey: String?,
    highlighted: Boolean,
    macroAncestor: LayoutCoordinates?,
    macroPorts: MutableMap<String, Offset>,
    dashPhase: Float,
    breathAlpha: Float,
    nowMs: Long,
    onSelectNode: (String) -> Unit,
    onExpandHost: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val g: WorkflowHostGroup = part.group
    val hostTitle = if (g.scope == "local") "${g.hostName} · 本机子智能体" else g.hostName
    val outStatus = if (g.converged) WorkflowVisualStatus.done else g.aggregateStatus

    val countParts = remember(g) {
        buildList {
            if (g.waitingCount > 0) add(Triple("${g.waitingCount} 待确认", c.attentionText, true))
            if (g.runningCount > 0) add(Triple("${g.runningCount} 运行中", if (g.scope == "local") c.attentionText else c.link, true))
            if (g.errorCount > 0) add(Triple("${g.errorCount} 异常", c.danger, true))
            if (g.doneCount > 0) add(Triple("${g.doneCount} 完成", c.ink3, false))
            if (g.offlineCount > 0) add(Triple("${g.offlineCount} 离线", c.ink3, false))
        }
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(11.dp))
                .background(c.card)
                .border(
                    width = if (highlighted) 1.dp else 0.5.dp,
                    color = if (highlighted) c.lineControl else c.line,
                    shape = RoundedCornerShape(11.dp),
                ),
        ) {
            // 中性灰设备头栏
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.desk)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(
                    platformDeviceIcon(g.platform, g.headless),
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier.size(12.5.dp),
                )
                Text(
                    text = hostTitle,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!g.transportLabel.isNullOrBlank()) {
                    Text(
                        text = g.transportLabel,
                        fontSize = 9.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = c.ink3,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(c.subtle)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    countParts.forEachIndexed { idx, (label, color, bold) ->
                        if (idx > 0) Text("·", fontSize = 10.5.sp, color = c.faint)
                        Text(
                            text = label,
                            fontSize = 10.5.sp,
                            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
                            color = color,
                            maxLines = 1,
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

            // 容器内部：真实总线 Canvas + 卡片列表
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val useDualSpine = part.visible.size >= 5 && maxWidth >= 440.dp
                var bodyCoords by remember(g.id, useDualSpine) { mutableStateOf<LayoutCoordinates?>(null) }
                val bodyPorts = remember(g.id, useDualSpine) { mutableStateMapOf<String, Offset>() }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { bodyCoords = it },
                ) {
                    // 设备内部总线与分支 Canvas
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val radiusPx = 7.dp.toPx()
                        val branchLeadPx = 12.dp.toPx()
                        val visiblePts = part.visible.mapNotNull { w ->
                            bodyPorts["node-spine:${w.key}"]?.let { Triple(w, w.visualStatus, it) }
                        }
                        if (visiblePts.isEmpty()) return@Canvas
                        val foldPt = bodyPorts["fold:${g.id}"]
                        val activePts = visiblePts.filter {
                            it.second == WorkflowVisualStatus.running || it.second == WorkflowVisualStatus.waiting
                        }
                        val maxActiveY = activePts.maxOfOrNull { it.third.y } ?: 0f
                        val trunkStatus = when {
                            activePts.any { it.second == WorkflowVisualStatus.waiting } -> WorkflowVisualStatus.waiting
                            activePts.isNotEmpty() -> WorkflowVisualStatus.running
                            else -> WorkflowVisualStatus.done
                        }

                        if (useDualSpine) {
                            val spineX = size.width / 2f
                            val lastY = foldPt?.y ?: visiblePts.maxOf { it.third.y }
                            drawWorkflowEdge(
                                MeasuredEdgePath(
                                    Path().apply { moveTo(spineX, 0f); lineTo(spineX, lastY) },
                                    WorkflowVisualStatus.done, g.scope,
                                ),
                                c, dashPhase, breathAlpha,
                            )
                            if (maxActiveY > 0f) {
                                drawWorkflowEdge(
                                    MeasuredEdgePath(
                                        Path().apply { moveTo(spineX, 0f); lineTo(spineX, maxActiveY) },
                                        trunkStatus, g.scope, highlight = highlighted,
                                    ),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                            if (!stacked && lastY < size.height) {
                                drawWorkflowEdge(
                                    MeasuredEdgePath(
                                        Path().apply { moveTo(spineX, lastY); lineTo(spineX, size.height) },
                                        outStatus, g.scope, isReturn = !g.converged,
                                    ),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                            visiblePts.forEach { (w, vs, pt) ->
                                val d = roundedBranchPath(spineX, maxOf(0f, pt.y - branchLeadPx), pt.x, pt.y, radiusPx)
                                drawWorkflowEdge(
                                    MeasuredEdgePath(d, vs, w.scope, highlight = selectedKey == w.key),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                            if (foldPt != null) {
                                drawWorkflowEdge(
                                    MeasuredEdgePath(
                                        Path().apply { moveTo(spineX, lastY); lineTo(foldPt.x, foldPt.y) },
                                        WorkflowVisualStatus.done, g.scope,
                                    ),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                        } else {
                            // 单列左总线
                            val spineX = 14.dp.toPx()
                            val lastY = foldPt?.y ?: visiblePts.maxOf { it.third.y }
                            drawWorkflowEdge(
                                MeasuredEdgePath(
                                    Path().apply { moveTo(spineX, 0f); lineTo(spineX, lastY) },
                                    WorkflowVisualStatus.done, g.scope,
                                ),
                                c, dashPhase, breathAlpha,
                            )
                            if (maxActiveY > 0f) {
                                drawWorkflowEdge(
                                    MeasuredEdgePath(
                                        Path().apply { moveTo(spineX, 0f); lineTo(spineX, maxActiveY) },
                                        trunkStatus, g.scope, highlight = highlighted,
                                    ),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                            visiblePts.forEach { (w, vs, pt) ->
                                val d = roundedBranchPath(spineX, maxOf(0f, pt.y - branchLeadPx), pt.x, pt.y, radiusPx)
                                drawWorkflowEdge(
                                    MeasuredEdgePath(d, vs, w.scope, highlight = selectedKey == w.key),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                            if (foldPt != null) {
                                val fd = roundedBranchPath(spineX, maxOf(0f, foldPt.y - branchLeadPx), foldPt.x, foldPt.y, radiusPx)
                                drawWorkflowEdge(
                                    MeasuredEdgePath(fd, WorkflowVisualStatus.done, g.scope),
                                    c, dashPhase, breathAlpha,
                                )
                            }
                        }
                    }

                    if (useDualSpine) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                        ) {
                            part.visible.chunked(2).forEach { pair ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    WorkerNodeCard(
                                        node = pair[0],
                                        selected = pair[0].key == selectedKey,
                                        grouped = true,
                                        sharedHost = false,
                                        portMode = WorkerPortMode.Right,
                                        portAncestor = bodyCoords,
                                        portRegistry = bodyPorts,
                                        nowMs = nowMs,
                                        onSelect = { onSelectNode(pair[0].key) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(26.dp))
                                    if (pair.size > 1) {
                                        WorkerNodeCard(
                                            node = pair[1],
                                            selected = pair[1].key == selectedKey,
                                            grouped = true,
                                            sharedHost = false,
                                            portMode = WorkerPortMode.Left,
                                            portAncestor = bodyCoords,
                                            portRegistry = bodyPorts,
                                            nowMs = nowMs,
                                            onSelect = { onSelectNode(pair[1].key) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    } else {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            if (part.foldedDone.isNotEmpty()) {
                                HostFoldedPill(
                                    hostGroupId = g.id,
                                    foldedCount = part.foldedDone.size,
                                    totalCount = g.workers.size,
                                    dualSpine = true,
                                    bodyCoords = bodyCoords,
                                    bodyPorts = bodyPorts,
                                    onExpand = onExpandHost,
                                )
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 26.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
                        ) {
                            part.visible.forEach { node ->
                                WorkerNodeCard(
                                    node = node,
                                    selected = node.key == selectedKey,
                                    grouped = true,
                                    sharedHost = false,
                                    portMode = WorkerPortMode.Left,
                                    portAncestor = bodyCoords,
                                    portRegistry = bodyPorts,
                                    nowMs = nowMs,
                                    onSelect = { onSelectNode(node.key) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (part.foldedDone.isNotEmpty()) {
                                HostFoldedPill(
                                    hostGroupId = g.id,
                                    foldedCount = part.foldedDone.size,
                                    totalCount = g.workers.size,
                                    dualSpine = false,
                                    bodyCoords = bodyCoords,
                                    bodyPorts = bodyPorts,
                                    onExpand = onExpandHost,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 设备容器的宏观入/出端口圆点
        if (stacked) {
            PortDot(
                portKey = "host-in:${g.id}",
                status = g.aggregateStatus,
                scope = g.scope,
                ancestorCoords = macroAncestor,
                registry = macroPorts,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-3.5).dp, y = 14.dp),
            )
            PortDot(
                portKey = "host-out:${g.id}",
                status = outStatus,
                scope = g.scope,
                ancestorCoords = macroAncestor,
                registry = macroPorts,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.5.dp, y = 14.dp),
            )
        } else {
            PortDot(
                portKey = "host-in:${g.id}",
                status = g.aggregateStatus,
                scope = g.scope,
                ancestorCoords = macroAncestor,
                registry = macroPorts,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = (-3.5).dp),
            )
            PortDot(
                portKey = "host-out:${g.id}",
                status = outStatus,
                scope = g.scope,
                ancestorCoords = macroAncestor,
                registry = macroPorts,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 3.5.dp),
            )
        }
    }
}

@Composable
private fun HostFoldedPill(
    hostGroupId: String,
    foldedCount: Int,
    totalCount: Int,
    dualSpine: Boolean,
    bodyCoords: LayoutCoordinates?,
    bodyPorts: MutableMap<String, Offset>,
    onExpand: () -> Unit,
) {
    val c = Theme.colors
    val shape = RoundedCornerShape(8.dp)
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .clip(shape)
                .background(c.desk)
                .border(0.5.dp, c.lineControl, shape)
                .clickable(onClick = onExpand)
                .padding(horizontal = 10.dp),
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(11.dp))
            Text(
                text = "已折叠 $foldedCount 个已完成节点 · 展开全部 ($totalCount)",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = c.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = c.ink3, modifier = Modifier.size(12.dp))
        }
        PortDot(
            portKey = "fold:$hostGroupId",
            status = WorkflowVisualStatus.done,
            scope = "device",
            ancestorCoords = bodyCoords,
            registry = bodyPorts,
            modifier = if (dualSpine) {
                Modifier.align(Alignment.TopCenter).offset(y = (-3.5).dp)
            } else {
                Modifier.align(Alignment.CenterStart).offset(x = (-3.5).dp)
            },
        )
    }
}

@Composable
private fun WorkerNodeCard(
    node: WorkflowNode,
    selected: Boolean,
    grouped: Boolean,
    sharedHost: Boolean,
    portMode: WorkerPortMode,
    portAncestor: LayoutCoordinates?,
    portRegistry: MutableMap<String, Offset>,
    nowMs: Long,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val visualStatus = node.visualStatus
    val running = visualStatus == WorkflowVisualStatus.running
    val startedMs = remember(node.startedAt) { Format.parseInstant(node.startedAt)?.toEpochMilli() }
    val liveSec = if (running && startedMs != null) ((nowMs - startedMs) / 1000L).toInt().coerceAtLeast(0) else 0
    val durText = if (!running) formatWorkflowDuration(node.durationMs) else null

    val isLocal = node.scope == "local"
    val promoteRemoteRole = !isLocal && (grouped || sharedHost) && (!node.role.isNullOrBlank() || node.title.isNotBlank())
    val primaryLabel = when {
        isLocal -> node.role?.takeIf(String::isNotBlank) ?: node.title.ifBlank { node.agentLabel }
        grouped -> node.role?.takeIf(String::isNotBlank) ?: node.title.ifBlank { node.agentLabel }
        promoteRemoteRole -> node.role?.takeIf(String::isNotBlank) ?: node.title
        else -> node.hostName
    }
    val subText = remember(grouped, isLocal, promoteRemoteRole, node, durText) {
        if (grouped || isLocal) {
            listOfNotNull(node.agentLabel, node.modelLabel, durText).joinToString(" · ")
        } else if (promoteRemoteRole) {
            listOfNotNull(node.hostName, node.transportLabel, node.agentLabel, node.modelLabel, durText).joinToString(" · ")
        } else {
            listOfNotNull(node.agentLabel, node.modelLabel, node.transportLabel, durText).joinToString(" · ")
        }
    }

    val shape = RoundedCornerShape(9.dp)
    val borderWidth = if (selected) 1.5.dp else if (visualStatus == WorkflowVisualStatus.waiting) 1.dp else 0.5.dp
    val borderColor = when {
        selected -> c.link
        visualStatus == WorkflowVisualStatus.waiting -> c.attentionDot
        visualStatus == WorkflowVisualStatus.error -> c.dangerBorder
        else -> c.line
    }

    Box(modifier = modifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (visualStatus == WorkflowVisualStatus.offline) 0.76f else 1f)
                .clip(shape)
                .background(c.card)
                .border(borderWidth, borderColor, shape)
                .clickable(onClick = onSelect)
                .padding(horizontal = 9.dp, vertical = 7.5.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                LogoOrbitLoader(
                    size = 20.dp,
                    loading = running,
                    tint = hsocialOrbitColor(remote = !isLocal),
                    backgroundColor = c.subtle,
                    borderColor = c.lineSubtle,
                    borderWidth = 0.8.dp,
                ) {
                    if (grouped || isLocal || promoteRemoteRole) {
                        AgentMark(node.agentId, size = 12.dp)
                    } else {
                        Icon(
                            platformDeviceIcon(node.platform, node.headless),
                            contentDescription = null,
                            tint = c.ink2,
                            modifier = Modifier.size(11.5.dp),
                        )
                    }
                }
                Text(
                    text = primaryLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (visualStatus == WorkflowVisualStatus.error) c.danger else c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                WorkflowStatusBadge(
                    visualStatus = visualStatus,
                    scope = node.scope,
                    liveSec = liveSec,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (isLocal) {
                    Text(
                        text = if (node.native) "内置" else "子智能体",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (node.native) c.ink3 else c.ink2,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(c.subtle)
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                } else if (!grouped && promoteRemoteRole) {
                    Icon(
                        platformDeviceIcon(node.platform, node.headless),
                        contentDescription = null,
                        tint = c.ink3,
                        modifier = Modifier.size(11.dp),
                    )
                } else if (!grouped) {
                    AgentMark(node.agentId, size = 11.dp)
                }
                Text(
                    text = subText,
                    fontSize = 10.5.sp,
                    color = c.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (!grouped && !isLocal && !promoteRemoteRole && !node.role.isNullOrBlank()) {
                Text(
                    text = node.role,
                    fontSize = 10.5.sp,
                    color = c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 卡片端口圆点（真实像素坐标注册）
        when (portMode) {
            WorkerPortMode.Vertical -> {
                PortDot(
                    portKey = "node-in:${node.key}",
                    status = visualStatus,
                    scope = node.scope,
                    ancestorCoords = portAncestor,
                    registry = portRegistry,
                    modifier = Modifier.align(Alignment.TopCenter).offset(y = (-3.5).dp),
                )
                PortDot(
                    portKey = "node-out:${node.key}",
                    status = visualStatus,
                    scope = node.scope,
                    ancestorCoords = portAncestor,
                    registry = portRegistry,
                    modifier = Modifier.align(Alignment.BottomCenter).offset(y = 3.5.dp),
                )
            }

            WorkerPortMode.Right -> {
                PortDot(
                    portKey = "node-spine:${node.key}",
                    status = visualStatus,
                    scope = node.scope,
                    ancestorCoords = portAncestor,
                    registry = portRegistry,
                    modifier = Modifier.align(Alignment.CenterEnd).offset(x = 3.5.dp),
                )
            }

            WorkerPortMode.Left -> {
                PortDot(
                    portKey = "node-spine:${node.key}",
                    status = visualStatus,
                    scope = node.scope,
                    ancestorCoords = portAncestor,
                    registry = portRegistry,
                    modifier = Modifier.align(Alignment.CenterStart).offset(x = (-3.5).dp),
                )
            }
        }
    }
}

@Composable
private fun WorkflowCompactNodeList(
    workers: List<WorkflowNode>,
    selectedKey: String?,
    nowMs: Long,
    onSelectNode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    if (workers.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .background(c.app)
                .padding(vertical = 24.dp),
        ) {
            Text("当前筛选条件下没有匹配的协作节点", fontSize = 12.5.sp, color = c.ink3)
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.background(c.app),
    ) {
        items(workers, key = { it.key }) { w ->
            val active = w.key == selectedKey
            val vs = w.visualStatus
            val running = vs == WorkflowVisualStatus.running
            val startedMs = remember(w.startedAt) { Format.parseInstant(w.startedAt)?.toEpochMilli() }
            val liveSec = if (running && startedMs != null) ((nowMs - startedMs) / 1000L).toInt().coerceAtLeast(0) else 0
            val durText = if (!running) formatWorkflowDuration(w.durationMs) else null

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) c.link.copy(alpha = 0.10f) else c.card)
                    .border(0.5.dp, if (active) c.link else c.lineSubtle, RoundedCornerShape(9.dp))
                    .clickable { onSelectNode(w.key) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                AgentMark(w.agentId, size = 15.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = w.role?.takeIf(String::isNotBlank) ?: w.title.ifBlank { w.hostName },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta = buildList {
                        if (w.scope == "device") add(w.hostName)
                        else add(if (w.native) "内置子代理" else "子智能体")
                        w.modelLabel?.let(::add)
                        durText?.let(::add)
                    }.joinToString(" · ")
                    Text(meta, fontSize = 10.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                WorkflowStatusBadge(visualStatus = vs, scope = w.scope, liveSec = liveSec)
            }
        }
    }
}

/**
 * 下半区所选节点实时检查器：订阅并加载所选子会话，展示最近消息/工具摘要、
 * 「进入完整会话」与「停止」按钮，以及条件显示的内联追问输入框或只读说明条。
 */
@Composable
private fun WorkflowNodeInspectorPane(
    model: AppModel,
    parentHostId: String,
    parentViaHostId: String?,
    node: WorkflowNode,
    uiTick: Long,
    onOpenFullSession: (targetHostId: String, targetViaHostId: String?, targetSessionId: String) -> Unit,
    onDelegateSubAgent: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val nodeViaHostId = remember(uiTick, parentHostId, parentViaHostId, node.hostId) {
        resolveNodeViaHostId(model, parentHostId, parentViaHostId, node.hostId)
    }
    val inspectSessionId = node.sessionId.takeUnless { node.native }
    var refreshNonce by remember(node.key) { mutableIntStateOf(0) }
    var followUpText by remember(node.key) { mutableStateOf("") }
    var sending by remember(node.key) { mutableStateOf(false) }
    var stopping by remember(node.key) { mutableStateOf(false) }
    val attempt = remember(node.key) { PromptAttempt() }

    // 实时订阅所选子会话（切换节点或关闭弹层自动释放并恢复父会话订阅）
    DisposableEffect(node.hostId, nodeViaHostId, inspectSessionId, node.online) {
        val sid = inspectSessionId
        val lease = if (sid != null && node.online) {
            model.acquireSessionSubscription(node.hostId, nodeViaHostId, sid)
        } else {
            null
        }
        onDispose {
            if (lease != null) model.releaseSessionSubscription(lease)
        }
    }

    LaunchedEffect(node.hostId, nodeViaHostId, inspectSessionId, node.online, refreshNonce) {
        val sid = inspectSessionId ?: return@LaunchedEffect
        if (node.online) {
            model.loadSession(node.hostId, nodeViaHostId, sid)
        }
    }

    val childDetail = remember(uiTick, node.hostId, nodeViaHostId, inspectSessionId) {
        inspectSessionId?.let { model.sessionDetail(node.hostId, nodeViaHostId, it) }
    }
    val childDigest = remember(uiTick, node.hostId, nodeViaHostId, inspectSessionId) {
        inspectSessionId?.let { model.sessionDigest(node.hostId, nodeViaHostId, it) }
    }
    val childLoading = remember(uiTick, node.hostId, nodeViaHostId, inspectSessionId) {
        inspectSessionId?.let { model.sessionLoading(node.hostId, nodeViaHostId, it) } == true
    }
    val childError = remember(uiTick, node.hostId, nodeViaHostId, inspectSessionId) {
        inspectSessionId?.let { model.sessionError(node.hostId, nodeViaHostId, it) }
    }
    val effectiveRunning = node.online && (childDigest?.running == true || node.status == WorkflowNodeStatus.running)

    val recentEntries = remember(childDetail?.entries) {
        childDetail?.entries.orEmpty().takeLast(18)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(node.key, recentEntries.size, recentEntries.lastOrNull()?.text?.length, effectiveRunning) {
        if (recentEntries.isNotEmpty()) {
            val targetIdx = recentEntries.lastIndex
            runCatching { listState.animateScrollToItem(targetIdx) }
        }
    }

    fun sendFollowUp() {
        val sid = inspectSessionId ?: return
        val trimmed = followUpText.trim()
        if (trimmed.isEmpty() || sending || !node.canFollowUp) return
        sending = true
        scope.launch {
            try {
                val payload = attempt.prepare(
                    mapOf(
                        "expectedHostId" to node.hostId.json,
                        "sessionId" to sid.json,
                        "text" to trimmed.json,
                    ),
                )
                val res = model.sendPromptResult(node.hostId, nodeViaHostId, payload)
                if (followUpText.trim() == trimmed) followUpText = ""
                when {
                    res.steered == true -> model.showToast("bolt.fill", "已实时补充给子节点")
                    res.queued == true -> model.showToast("clock", "已加入子节点队列")
                }
                model.loadSession(node.hostId, nodeViaHostId, sid)
            } catch (e: Exception) {
                model.showToast("exclamationmark.triangle.fill", e.message ?: "追问发送失败", true)
            } finally {
                sending = false
            }
        }
    }

    Column(
        modifier = modifier.background(c.app),
    ) {
        // 所选节点元信息与操作栏
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(c.card)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(
                platformDeviceIcon(node.platform, node.headless),
                contentDescription = null,
                tint = c.ink2,
                modifier = Modifier.size(13.5.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = node.role?.takeIf(String::isNotBlank) ?: node.title.ifBlank { node.hostName },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (node.native) {
                        Text(
                            text = "内置子代理",
                            fontSize = 10.sp,
                            color = c.ink3,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(c.subtle)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AgentMark(node.agentId, size = 11.dp)
                    val meta = listOfNotNull(
                        node.hostName,
                        node.agentLabel,
                        node.modelLabel,
                        node.transportLabel.takeUnless { node.native },
                    ).joinToString(" · ")
                    Text(meta, fontSize = 11.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (inspectSessionId != null && effectiveRunning && node.canStop) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.dangerTint)
                        .border(0.5.dp, c.dangerBorder, RoundedCornerShape(8.dp))
                        .clickable(enabled = !stopping) {
                            stopping = true
                            scope.launch {
                                try {
                                    model.cancel(node.hostId, nodeViaHostId, inspectSessionId)
                                } finally {
                                    stopping = false
                                }
                            }
                        }
                        .padding(horizontal = 8.dp),
                ) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, tint = c.danger, modifier = Modifier.size(12.dp))
                    Text(if (stopping) "停止中" else "停止", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.danger)
                }
            }

            if (inspectSessionId != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.subtle)
                        .clickable { refreshNonce++ },
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = c.ink2, modifier = Modifier.size(14.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.subtle)
                        .border(0.5.dp, c.line, RoundedCornerShape(8.dp))
                        .clickable { onOpenFullSession(node.hostId, nodeViaHostId, inspectSessionId) }
                        .padding(horizontal = 8.dp),
                ) {
                    Text("进入完整会话", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = c.ink2, modifier = Modifier.size(12.dp))
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

        // 中部消息与工具摘要流
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                node.native -> {
                    val dur = if (!effectiveRunning) formatWorkflowDuration(node.durationMs) else null
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.card)
                            .border(0.5.dp, c.line, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = node.role?.takeIf(String::isNotBlank) ?: node.title,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                                modifier = Modifier.weight(1f),
                            )
                            WorkflowStatusBadge(
                                visualStatus = node.visualStatus,
                                scope = node.scope,
                                customLabel = dur?.let { "已完成 · $it" },
                            )
                        }
                        Text(
                            text = node.readOnlyReason ?: "由代理内置子代理执行（仅观测状态）。如需实时查看执行过程、停止与追问，可改由工作台子智能体派发。",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = c.ink2,
                        )
                        if (onDelegateSubAgent != null) {
                            QuietButton(onClick = onDelegateSubAgent) {
                                Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(13.dp))
                                Text("改用工作台子智能体派发", fontSize = 12.sp, modifier = Modifier.padding(start = 5.dp))
                            }
                        }
                    }
                }

                inspectSessionId == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                    ) {
                        SquareSpinner(size = 20.dp, remote = node.scope != "local")
                        Text("子会话正在建立中，稍后自动展示执行过程…", fontSize = 12.5.sp, color = c.ink3)
                    }
                }

                childDetail == null && childLoading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                    ) {
                        SquareSpinner(size = 20.dp, remote = node.scope != "local")
                        Text("正在读取「${node.hostName}」执行过程…", fontSize = 12.5.sp, color = c.ink3)
                    }
                }

                childDetail == null && !childError.isNullOrBlank() -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.dangerTint)
                            .border(0.5.dp, c.dangerBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.danger, modifier = Modifier.size(15.dp))
                            Text("暂时无法读取该节点详情", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.dangerText)
                        }
                        Text(childError, fontSize = 12.sp, color = c.dangerText)
                        QuietButton(onClick = { refreshNonce++ }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(13.dp))
                            Text("重试", fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }

                recentEntries.isEmpty() -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (effectiveRunning) {
                                LogoOrbitLoader(
                                    size = 22.dp,
                                    loading = true,
                                    tint = hsocialOrbitColor(remote = node.scope != "local"),
                                    backgroundColor = c.card,
                                ) {
                                    AgentMark(node.agentId, size = 13.dp)
                                }
                            }
                            Text(
                                text = if (effectiveRunning) "智能体正在思考并准备执行第一步…" else "暂无消息记录",
                                fontSize = 12.5.sp,
                                color = c.ink3,
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        itemsIndexed(recentEntries, key = { idx, entry -> "${entry.id}_$idx" }) { _, entry ->
                            InspectorEntryItem(
                                entry = entry,
                                onOpenPending = {
                                    onOpenFullSession(node.hostId, nodeViaHostId, inspectSessionId)
                                },
                            )
                        }
                        if (effectiveRunning) {
                            item(key = "inspector_live_footer") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 2.dp),
                                ) {
                                    LogoOrbitLoader(
                                        size = 20.dp,
                                        loading = true,
                                        tint = hsocialOrbitColor(remote = node.scope != "local"),
                                        backgroundColor = c.card,
                                    ) {
                                        AgentMark(node.agentId, size = 12.dp)
                                    }
                                    Text("实时执行中…", fontSize = 12.sp, color = c.ink3)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部：内联追问输入框 或 克制的只读说明条
        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
        if (node.canFollowUp && inspectSessionId != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.desk)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.composerCard)
                        .border(0.5.dp, c.line, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    if (followUpText.isEmpty()) {
                        Text(
                            text = "向「${node.role?.takeIf(String::isNotBlank) ?: node.hostName}」直接追问…",
                            fontSize = 13.5.sp,
                            color = c.faint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = followUpText,
                        onValueChange = { followUpText = it },
                        textStyle = TextStyle(fontSize = 13.5.sp, lineHeight = 19.sp, color = c.ink),
                        cursorBrush = SolidColor(c.orange),
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val canSend = followUpText.trim().isNotEmpty() && !sending
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (canSend) c.orange else c.subtle)
                        .clickable(enabled = canSend) {
                            focusManager.clearFocus()
                            sendFollowUp()
                        },
                ) {
                    if (sending) {
                        SquareSpinner(size = 15.dp, tint = Color.White)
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
        } else {
            val readOnlyText = node.readOnlyReason ?: when {
                node.native -> "由代理内置子代理执行，仅可查看状态。"
                !node.online -> "该设备当前离线，重连后即可直接追问。"
                inspectSessionId == null -> "子会话正在建立中…"
                else -> "当前节点为只读状态，暂不可直接追问。"
            }
            val readOnlyIcon = when {
                !node.online -> Icons.Rounded.WifiOff
                node.native -> Icons.Rounded.Info
                else -> Icons.Rounded.Lock
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.desk)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.subtle)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Icon(readOnlyIcon, contentDescription = null, tint = c.ink3, modifier = Modifier.size(14.dp))
                Text(readOnlyText, fontSize = 12.sp, color = c.ink3, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun InspectorEntryItem(
    entry: SessionEntry,
    onOpenPending: () -> Unit,
) {
    val c = Theme.colors
    when (entry.kind) {
        EntryKind.user -> {
            val raw = BotPresentationCache.userDisplayText(entry.text.orEmpty())
            if (raw.isNotEmpty()) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    Text(
                        text = raw,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = c.ink,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(start = 36.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.subtle)
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                    )
                }
            }
        }

        EntryKind.assistant -> {
            val display = BotPresentationCache.assistantDisplayText(entry.text.orEmpty())
            if (display.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.card)
                        .border(0.5.dp, c.lineSubtle, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    MarkdownText(text = display, isStreaming = entry.streaming == true)
                }
            }
        }

        EntryKind.thought -> {
            val text = entry.text?.trim().orEmpty()
            if (text.isNotEmpty()) {
                Text(
                    text = text,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = c.ink3,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.subtle.copy(alpha = 0.65f))
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                )
            }
        }

        EntryKind.tool -> {
            val rt = remember(entry.title, entry.command) { ToolRuntimeKind.detect(entry.title, entry.command) }
            val isRunning = entry.status == "running"
            val isFailed = entry.status == "failed" || entry.status == "error"
            val label = entry.command?.takeIf(String::isNotBlank) ?: entry.title ?: "工具调用"
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(c.card)
                    .border(0.5.dp, if (isFailed) c.dangerBorder else c.lineSubtle, RoundedCornerShape(9.dp))
                    .padding(horizontal = 9.dp, vertical = 6.dp),
            ) {
                ToolRuntimeTile(runtime = rt, loading = isRunning, failed = isFailed, size = 20.dp)
                Text(
                    text = rt.verbLabel,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (isFailed) c.danger else c.ink2,
                    maxLines = 1,
                )
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (isFailed) c.dangerText else c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                when {
                    isRunning -> Text("执行中", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = c.attentionText)
                    isFailed -> Text("失败", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = c.danger)
                    else -> {
                        formatWorkflowDuration(entry.durationMs)?.let { dur ->
                            Text(dur, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = c.faint)
                        }
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(12.dp))
                    }
                }
            }
        }

        EntryKind.error -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(c.dangerTint)
                    .border(0.5.dp, c.dangerBorder, RoundedCornerShape(9.dp))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
            ) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.danger, modifier = Modifier.size(14.dp))
                Text(entry.text?.ifBlank { null } ?: "执行出错", fontSize = 12.sp, color = c.dangerText, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }

        EntryKind.permission, EntryKind.question -> {
            val isPending = entry.status == "pending"
            val label = when {
                entry.kind == EntryKind.question && isPending -> "子节点有问题待回答"
                entry.kind == EntryKind.question -> "问题已处理"
                isPending -> entry.command?.takeIf(String::isNotBlank) ?: "子节点请求操作确认"
                else -> entry.command?.takeIf(String::isNotBlank) ?: "审批已处理"
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (isPending) c.attentionTint else c.subtle)
                    .border(0.5.dp, if (isPending) c.attentionRing else c.lineSubtle, RoundedCornerShape(9.dp))
                    .then(if (isPending) Modifier.clickable(onClick = onOpenPending) else Modifier)
                    .padding(horizontal = 9.dp, vertical = 7.dp),
            ) {
                if (isPending) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(c.attentionDot))
                }
                Text(
                    text = label,
                    fontSize = 12.sp,
                    color = if (isPending) c.attentionText else c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isPending) {
                    Text("去处理 ›", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
                }
            }
        }

        EntryKind.unknown -> Unit
    }
}
