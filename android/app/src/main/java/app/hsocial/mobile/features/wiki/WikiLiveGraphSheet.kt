package app.hsocial.mobile.features.wiki

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.WikiClient
import app.hsocial.mobile.core.WikiGraphData
import app.hsocial.mobile.core.WikiGraphSimulation
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.rememberReducedMotion
import app.hsocial.mobile.designsystem.surfaceCard
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 60fps 实时弹性 Wiki 知识图谱弹层：
 * - 基于 `WikiGraphSimulation` 的力导向弹性物理；
 * - 柔和二次贝塞尔连线 + 流动光粒；
 * - 节点标签绘制在所有连线与节点之上并自动碰撞防遮挡；
 * - 支持双指缩放、画布平移与单指拖拽节点（1/2 跳邻居弹性跟随）；
 * - 支持暂停/继续、舒展 (`reheat`)、适配视图及节点悬浮详情卡直达词条。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiLiveGraphSheet(
    client: WikiClient,
    vaultId: String,
    vaultName: String,
    activeSlug: String?,
    canCreateMissing: Boolean,
    onOpenPage: (slug: String, missing: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val density = LocalDensity.current
    val reducedMotion = rememberReducedMotion()
    val textMeasurer = rememberTextMeasurer()
    val sheetHeight = (LocalConfiguration.current.screenHeightDp * 0.90f).dp

    var graphData by remember(vaultId) { mutableStateOf<WikiGraphData?>(null) }
    var loading by remember(vaultId) { mutableStateOf(true) }
    var error by remember(vaultId) { mutableStateOf<String?>(null) }
    var simulation by remember(vaultId) { mutableStateOf<WikiGraphSimulation?>(null) }

    var paused by remember { mutableStateOf(false) }
    var selectedNodeId by remember(vaultId) { mutableStateOf(activeSlug) }
    var frameTick by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var fittedOnce by remember(vaultId) { mutableStateOf(false) }

    fun fitToBounds(sim: WikiGraphSimulation, size: IntSize) {
        if (size.width <= 0 || size.height <= 0 || sim.nodes.isEmpty()) return
        val b = sim.bounds()
        val pad = with(density) { 48.dp.toPx() }
        val spanW = max(b.width.toFloat(), 120f)
        val spanH = max(b.height.toFloat(), 120f)
        val sx = (size.width - pad * 2f) / spanW
        val sy = (size.height - pad * 2f) / spanH
        val targetZoom = min(sx, sy).coerceIn(0.38f, 1.8f)
        val cx = ((b.minX + b.maxX) * 0.5).toFloat()
        val cy = ((b.minY + b.maxY) * 0.5).toFloat()
        zoom = targetZoom
        pan = Offset(
            x = size.width * 0.5f - cx * targetZoom,
            y = size.height * 0.5f - cy * targetZoom,
        )
    }

    LaunchedEffect(vaultId) {
        loading = true
        error = null
        try {
            val data = client.graph(vaultId)
            graphData = data
            val sim = WikiGraphSimulation(
                graph = data,
                activeSlug = activeSlug,
                compact = false,
                bloom = !reducedMotion,
            )
            if (reducedMotion) sim.relax(80)
            simulation = sim
            if (selectedNodeId != null && selectedNodeId !in sim.nodeById) {
                selectedNodeId = null
            }
            fittedOnce = false
        } catch (e: Exception) {
            error = e.message ?: "无法读取知识图谱"
        } finally {
            loading = false
        }
    }

    LaunchedEffect(simulation, canvasSize, fittedOnce) {
        val sim = simulation ?: return@LaunchedEffect
        if (!fittedOnce && canvasSize.width > 0 && canvasSize.height > 0) {
            fitToBounds(sim, canvasSize)
            fittedOnce = true
        }
    }

    // 60fps simulation frame loop
    LaunchedEffect(simulation, paused, reducedMotion) {
        val sim = simulation ?: return@LaunchedEffect
        if (paused || reducedMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 1.0 / 60.0 else ((now - lastNanos) / 1_000_000_000.0).coerceIn(0.004, 0.04)
                lastNanos = now
                sim.step(dt)
                frameTick++
            }
        }
    }

    val clusterPalette = remember(c.isDark) {
        if (c.isDark) {
            listOf(
                Color(0xFF5B9AFF),
                Color(0xFF3FBF86),
                Color(0xFFFA6E28),
                Color(0xFFA78DF0),
                Color(0xFFD9B463),
                Color(0xFF98989B),
            )
        } else {
            listOf(
                Color(0xFF2563EB),
                Color(0xFF1F9D6B),
                Color(0xFFF2581B),
                Color(0xFF7A5CC0),
                Color(0xFFB47800),
                Color(0xFF64748B),
            )
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.canvas,
        tonalElevation = 0.dp,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
                .navigationBarsPadding(),
        ) {
            // Top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.desk)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("关系图谱 · $vaultName", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sim = simulation
                    if (sim != null) {
                        Text(
                            text = "${sim.nodes.size} 个词条 · ${sim.edges.size} 条关联",
                            fontSize = 12.sp,
                            color = c.ink3,
                        )
                    }
                }

                if (simulation != null) {
                    IconButton(
                        onClick = { paused = !paused },
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(c.card),
                    ) {
                        Icon(
                            imageVector = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (paused) "继续" else "暂停",
                            tint = c.ink,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    QuietButton(
                        onClick = {
                            paused = false
                            simulation?.reheat(1.0)
                            frameTick++
                        },
                        height = 34.dp,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("舒展", fontSize = 12.5.sp)
                    }
                    IconButton(
                        onClick = { simulation?.let { fitToBounds(it, canvasSize) } },
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(c.card),
                    ) {
                        Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "适配视图", tint = c.ink, modifier = Modifier.size(17.dp))
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(c.subtle),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = c.ink, modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

            // Interactive Canvas Area
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(c.canvas)
                    .onSizeChanged { canvasSize = it },
            ) {
                val sim = simulation
                when {
                    loading -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SquareSpinner(size = 24.dp)
                                Text("正在生成知识图谱…", fontSize = 13.sp, color = c.ink3)
                            }
                        }
                    }

                    error != null -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(error!!, fontSize = 14.sp, color = c.danger)
                        }
                    }

                    sim == null || sim.nodes.isEmpty() -> {
                        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text("当前知识库还没有可绘制的词条关联", fontSize = 14.sp, color = c.ink3)
                        }
                    }

                    else -> {
                        val touchSlopPx = with(density) { 6.dp.toPx() }
                        val hitRadiusPx = with(density) { 26.dp.toPx() }

                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(sim) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val downPos = down.position

                                        // Hit test node in screen coordinates
                                        var hitNodeId: String? = null
                                        var bestDist = Float.MAX_VALUE
                                        for (n in sim.nodes) {
                                            val sx = n.x.toFloat() * zoom + pan.x
                                            val sy = n.y.toFloat() * zoom + pan.y
                                            val dist = hypot(downPos.x - sx, downPos.y - sy)
                                            val threshold = max(hitRadiusPx, n.radius.toFloat() * zoom + 14f)
                                            if (dist <= threshold && dist < bestDist) {
                                                bestDist = dist
                                                hitNodeId = n.id
                                            }
                                        }

                                        var draggingNodeId: String? = null
                                        var moved = false
                                        var multiTouch = false

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.isEmpty()) break

                                            if (pressed.size >= 2) {
                                                if (draggingNodeId != null) {
                                                    sim.endDrag(draggingNodeId!!)
                                                    draggingNodeId = null
                                                }
                                                multiTouch = true
                                                val zoomFactor = event.calculateZoom()
                                                val panDelta = event.calculatePan()
                                                val centroid = event.calculateCentroid()
                                                val nextZoom = (zoom * zoomFactor).coerceIn(0.28f, 3.6f)
                                                val actualScale = nextZoom / zoom
                                                pan = Offset(
                                                    x = centroid.x - (centroid.x - pan.x) * actualScale + panDelta.x,
                                                    y = centroid.y - (centroid.y - pan.y) * actualScale + panDelta.y,
                                                )
                                                zoom = nextZoom
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            } else if (!multiTouch) {
                                                val change = pressed.first()
                                                val delta = change.position - change.previousPosition
                                                if (!moved && hypot(change.position.x - downPos.x, change.position.y - downPos.y) > touchSlopPx) {
                                                    moved = true
                                                    if (hitNodeId != null) {
                                                        draggingNodeId = hitNodeId
                                                        val wx = ((change.position.x - pan.x) / zoom).toDouble()
                                                        val wy = ((change.position.y - pan.y) / zoom).toDouble()
                                                        sim.beginDrag(hitNodeId!!, wx, wy)
                                                    }
                                                }
                                                if (moved) {
                                                    if (draggingNodeId != null) {
                                                        val wx = ((change.position.x - pan.x) / zoom).toDouble()
                                                        val wy = ((change.position.y - pan.y) / zoom).toDouble()
                                                        sim.drag(draggingNodeId!!, wx, wy)
                                                        frameTick++
                                                    } else {
                                                        pan += delta
                                                    }
                                                    change.consume()
                                                }
                                            }
                                        }

                                        if (draggingNodeId != null) {
                                            sim.endDrag(draggingNodeId!!)
                                            frameTick++
                                        } else if (!moved && !multiTouch) {
                                            selectedNodeId = hitNodeId
                                        }
                                    }
                                },
                        ) {
                            // Read frameTick so Compose redraws at 60fps
                            val tickSnapshot = frameTick
                            val simTime = sim.time
                            val selId = selectedNodeId
                            val selNeighbors = selId?.let { sim.neighborsById[it] }.orEmpty()

                            fun toScreen(n: WikiGraphSimulation.Node): Offset {
                                // Subtle ambient breathing offset (never written back into physics)
                                val ambientX = if (reducedMotion || paused || n.fx != null) 0f else (sin(simTime * 0.9 + n.phase) * 1.4).toFloat()
                                val ambientY = if (reducedMotion || paused || n.fx != null) 0f else (sin(simTime * 0.75 + n.phase * 1.3) * 1.4).toFloat()
                                return Offset(
                                    x = (n.x.toFloat() + ambientX) * zoom + pan.x,
                                    y = (n.y.toFloat() + ambientY) * zoom + pan.y,
                                )
                            }

                            // 1. Subtle studio dot grid
                            val gridStep = 28.dp.toPx() * zoom.coerceIn(0.6f, 1.8f)
                            if (gridStep >= 16f) {
                                val dotColor = c.ink.copy(alpha = if (c.isDark) 0.06f else 0.045f)
                                val startX = ((pan.x % gridStep) + gridStep) % gridStep
                                val startY = ((pan.y % gridStep) + gridStep) % gridStep
                                var gx = startX
                                while (gx < size.width) {
                                    var gy = startY
                                    while (gy < size.height) {
                                        drawCircle(dotColor, radius = 1.1.dp.toPx(), center = Offset(gx, gy))
                                        gy += gridStep
                                    }
                                    gx += gridStep
                                }
                            }

                            val screenPos = HashMap<String, Offset>(sim.nodes.size)
                            for (n in sim.nodes) {
                                screenPos[n.id] = toScreen(n)
                            }

                            // 2. Quadratic Bezier edges + flowing light particles
                            val edgeBaseWidth = 1.1.dp.toPx()
                            val edgeActiveWidth = 1.8.dp.toPx()
                            val particleRadius = 2.2.dp.toPx()

                            sim.edges.forEachIndexed { idx, edge ->
                                val p0 = screenPos[edge.source] ?: return@forEachIndexed
                                val p2 = screenPos[edge.target] ?: return@forEachIndexed
                                val dx = p2.x - p0.x
                                val dy = p2.y - p0.y
                                val dist = hypot(dx, dy).coerceAtLeast(1f)
                                val curveSign = if ((idx and 1) == 0) 1f else -1f
                                val bend = min(dist * 0.14f, 34f * zoom) * curveSign
                                val mid = Offset((p0.x + p2.x) * 0.5f, (p0.y + p2.y) * 0.5f)
                                val ctrl = Offset(mid.x - (dy / dist) * bend, mid.y + (dx / dist) * bend)

                                val isIncident = selId != null && (edge.source == selId || edge.target == selId)
                                val edgeColor = when {
                                    isIncident -> c.orange.copy(alpha = 0.65f)
                                    selId != null -> c.ink.copy(alpha = if (c.isDark) 0.08f else 0.06f)
                                    else -> c.ink.copy(alpha = if (c.isDark) 0.17f else 0.13f)
                                }

                                val path = Path().apply {
                                    moveTo(p0.x, p0.y)
                                    quadraticTo(ctrl.x, ctrl.y, p2.x, p2.y)
                                }
                                drawPath(
                                    path = path,
                                    color = edgeColor,
                                    style = Stroke(
                                        width = if (isIncident) edgeActiveWidth else edgeBaseWidth,
                                        cap = StrokeCap.Round,
                                    ),
                                )

                                // Flowing light particle along active or ambient edges
                                if (!paused && !reducedMotion && (selId == null || isIncident)) {
                                    val t = ((simTime * (if (isIncident) 0.42 else 0.22) + (idx * 0.19)) % 1.0).toFloat()
                                    val inv = 1f - t
                                    val px = inv * inv * p0.x + 2f * inv * t * ctrl.x + t * t * p2.x
                                    val py = inv * inv * p0.y + 2f * inv * t * ctrl.y + t * t * p2.y
                                    drawCircle(
                                        color = if (isIncident) c.orange.copy(alpha = 0.90f) else c.ink2.copy(alpha = 0.36f),
                                        radius = if (isIncident) particleRadius * 1.15f else particleRadius * 0.78f,
                                        center = Offset(px, py),
                                    )
                                }
                            }

                            // 3. Nodes
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 3f), 0f)
                            for (n in sim.nodes) {
                                val pos = screenPos[n.id] ?: continue
                                val r = (n.radius.toFloat() * zoom).coerceIn(4.5.dp.toPx(), 20.dp.toPx())
                                val isSelected = n.id == selId
                                val isActive = n.id == activeSlug
                                val isNeighbor = n.id in selNeighbors
                                val dimmed = selId != null && !isSelected && !isNeighbor

                                val fill = when {
                                    n.missing -> c.canvas
                                    n.clusterIdx in clusterPalette.indices -> clusterPalette[n.clusterIdx]
                                    else -> c.ink2
                                }
                                val alpha = if (dimmed) 0.26f else 1f

                                if (isSelected || isActive) {
                                    drawCircle(
                                        color = c.orange.copy(alpha = if (isSelected) 0.20f else 0.12f),
                                        radius = r + 6.dp.toPx(),
                                        center = pos,
                                    )
                                }

                                drawCircle(
                                    color = fill.copy(alpha = alpha),
                                    radius = r,
                                    center = pos,
                                )
                                drawCircle(
                                    color = when {
                                        isSelected -> c.orange
                                        n.missing -> c.ink3.copy(alpha = alpha)
                                        else -> c.canvas.copy(alpha = 0.9f)
                                    },
                                    radius = r,
                                    center = pos,
                                    style = Stroke(
                                        width = if (isSelected) 2.dp.toPx() else 1.2.dp.toPx(),
                                        pathEffect = if (n.missing) dashEffect else null,
                                    ),
                                )
                            }

                            // 4. Labels ALWAYS drawn above edges & nodes, with screen-space collision culling
                            val labelOrder = sim.nodes.sortedWith(
                                compareByDescending<WikiGraphSimulation.Node> { it.id == selId }
                                    .thenByDescending { it.id == activeSlug }
                                    .thenByDescending { it.id in selNeighbors }
                                    .thenByDescending { it.degree },
                            )
                            val placedRects = ArrayList<Rect>(labelOrder.size)
                            val maxLabelW = 116.dp.toPx().toInt()
                            val padH = 5.dp.toPx()
                            val padV = 2.dp.toPx()

                            for (n in labelOrder) {
                                val pos = screenPos[n.id] ?: continue
                                if (pos.x < -80f || pos.x > size.width + 80f || pos.y < -40f || pos.y > size.height + 40f) continue
                                val isSelected = n.id == selId
                                val isNeighbor = n.id in selNeighbors
                                val dimmed = selId != null && !isSelected && !isNeighbor
                                if (dimmed && zoom < 0.85f) continue

                                val r = (n.radius.toFloat() * zoom).coerceIn(4.5.dp.toPx(), 20.dp.toPx())
                                val textLayout = textMeasurer.measure(
                                    text = n.title.ifBlank { n.id },
                                    style = TextStyle(
                                        fontSize = if (isSelected) 12.sp else 11.sp,
                                        fontWeight = if (isSelected || n.id == activeSlug) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (dimmed) c.ink3.copy(alpha = 0.45f) else c.ink,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    constraints = Constraints(maxWidth = maxLabelW),
                                )
                                val tw = textLayout.size.width.toFloat()
                                val th = textLayout.size.height.toFloat()
                                val top = pos.y + r + 5.dp.toPx()
                                val left = pos.x - tw * 0.5f
                                val boxRect = Rect(
                                    left = left - padH,
                                    top = top - padV,
                                    right = left + tw + padH,
                                    bottom = top + th + padV,
                                )

                                if (!isSelected && placedRects.any { it.overlaps(boxRect) }) continue
                                placedRects.add(boxRect)

                                drawRoundRect(
                                    color = c.canvas.copy(alpha = if (isSelected) 0.94f else 0.82f),
                                    topLeft = Offset(boxRect.left, boxRect.top),
                                    size = Size(boxRect.width, boxRect.height),
                                    cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                                )
                                if (isSelected) {
                                    drawRoundRect(
                                        color = c.orange.copy(alpha = 0.45f),
                                        topLeft = Offset(boxRect.left, boxRect.top),
                                        size = Size(boxRect.width, boxRect.height),
                                        cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                                        style = Stroke(width = 0.8.dp.toPx()),
                                    )
                                }
                                drawText(
                                    textLayoutResult = textLayout,
                                    topLeft = Offset(left, top),
                                )
                            }

                            @Suppress("UNUSED_EXPRESSION")
                            tickSnapshot
                        }

                        // Floating node detail card
                        val selNode = selectedNodeId?.let { sim.nodeById[it] }
                        if (selNode != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(14.dp)
                                    .surfaceCard(radius = 18.dp, padding = 14.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = selNode.title.ifBlank { selNode.id },
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = c.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (selNode.missing) {
                                            StatusChip("未创建", tone = StatusChipTone.Attention)
                                        }
                                    }
                                    val neighborCount = sim.neighborsById[selNode.id]?.size ?: selNode.degree
                                    val tagSummary = selNode.tags.take(3).joinToString(" ") { "#$it" }
                                    Text(
                                        text = buildString {
                                            append("$neighborCount 条关联")
                                            if (tagSummary.isNotBlank()) append(" · $tagSummary")
                                        },
                                        fontSize = 12.sp,
                                        color = c.ink3,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!selNode.missing || canCreateMissing) {
                                    PillButton(
                                        text = if (selNode.missing) "新建词条" else "打开词条",
                                        solid = true,
                                        onClick = { onOpenPage(selNode.id, selNode.missing) },
                                    )
                                }
                            }
                        } else {
                            // Subtle gesture hint
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp)
                                    .clip(CircleShape)
                                    .background(c.card.copy(alpha = 0.90f))
                                    .border(0.5.dp, c.line, CircleShape)
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("拖拽节点弹性跟随 · 双指缩放 · 点选查看词条", fontSize = 11.5.sp, color = c.ink3)
                            }
                        }
                    }
                }
            }
        }
    }
}
