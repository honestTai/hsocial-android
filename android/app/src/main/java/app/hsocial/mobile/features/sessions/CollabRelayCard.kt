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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.CollabMeta
import app.hsocial.mobile.core.CollabTargetRef
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.TypingDots
import kotlinx.coroutines.delay
import java.time.Instant
import java.util.Locale

data class RemoteLinkedSession(
    val hostId: String,
    val viaHostId: String?,
    val hostName: String,
    val platform: String?,
    val headless: Boolean?,
    val sessionId: String,
    val title: String,
    val agentId: String,
    val role: String?,
    val running: Boolean,
    val waiting: Boolean,
    val failed: Boolean,
    val updatedAt: String,
) {
    val id get() = "$hostId:$sessionId"
}

data class ResolvedCollabSnapshot(
    val targetHostId: String?,
    val targetViaHostId: String?,
    val sessionId: String?,
    val title: String?,
    val agentId: String?,
    val liveRunning: Boolean,
    val canJump: Boolean,
    val jumpLabel: String?,
)

// ==================== Semantic Tool Runtime Brand Tiles & GPU Orbital Arc ====================

enum class ToolRuntimeKind(
    val verbLabel: String,
    val ringColorA: Color,
    val ringColorB: Color,
) {
    Python("运行 Python", Color(0xFF3776AB), Color(0xFFFFD43B)),
    TypeScript("前端构建", Color(0xFF3178C6), Color(0xFF60A5FA)),
    Node("运行 Node", Color(0xFF5FA04E), Color(0xFF86EFAC)),
    Rust("运行 Cargo", Color(0xFFCE422B), Color(0xFFF59E0B)),
    Swift("运行 Swift", Color(0xFFF05138), Color(0xFFFB923C)),
    Go("运行 Go", Color(0xFF00ADD8), Color(0xFF38BDF8)),
    Git("Git 操作", Color(0xFFF05032), Color(0xFFFB923C)),
    Docker("容器命令", Color(0xFF2496ED), Color(0xFF60A5FA)),
    Mcp("调用工具", Color(0xFF6D5EF6), Color(0xFFA78BFA)),
    Browser("浏览网页", Color(0xFF2563EB), Color(0xFF38BDF8)),
    Shell("运行脚本", Color(0xFF64748B), Color(0xFF94A3B8));

    companion object {
        fun detect(title: String?, command: String?, category: String? = null): ToolRuntimeKind {
            val raw = "${title.orEmpty()} ${command.orEmpty()}".lowercase(Locale.ROOT)
            return when {
                "browser" in raw || "playwright" in raw || "web_search" in raw || "web_fetch" in raw || "navigate" in raw -> Browser
                category == "mcp" || "mcp__" in raw || "device_" in raw || "workbench_agents" in raw ->
                    if ("python" in raw || ".py" in raw) Python else Mcp
                "python" in raw || "pytest" in raw || "pip " in raw || "pip3" in raw || "uv " in raw || ".py" in raw -> Python
                "git " in raw || "gh " in raw -> Git
                "docker" in raw || "kubectl" in raw || "podman" in raw -> Docker
                "cargo" in raw || "rustc" in raw || ".rs" in raw -> Rust
                "swift" in raw || "xcodebuild" in raw || "simctl" in raw -> Swift
                "go test" in raw || "go build" in raw || "go run" in raw || ".go" in raw -> Go
                "tsc" in raw || "vite" in raw || "eslint" in raw || ".tsx" in raw || ".ts" in raw -> TypeScript
                "node " in raw || "npm " in raw || "pnpm " in raw || "npx " in raw || "vitest" in raw || "yarn " in raw -> Node
                else -> Shell
            }
        }
    }
}

/**
 * 光学统一 24dp 语义品牌图标底块：识别 Python / TS / Node / Rust / Git / Docker / MCP 等生态标；
 * 仅在 loading=true 时挂载 GPU graphicsLayer 旋转微弧（空闲行零 InfiniteTransition 分配）。
 */
@Composable
fun ToolRuntimeTile(
    runtime: ToolRuntimeKind,
    loading: Boolean = false,
    failed: Boolean = false,
    size: Dp = 24.dp,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val corner = RoundedCornerShape(size * 0.29f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(corner)
                .background(if (failed) c.dangerTint else c.subtle)
                .border(0.5.dp, if (failed) c.dangerBorder else c.lineSubtle, corner),
        ) {
            if (failed) {
                Icon(Icons.Rounded.Error, contentDescription = null, tint = c.danger, modifier = Modifier.size(size * 0.56f))
            } else {
                RuntimeGlyph(runtime = runtime, size = size)
            }
        }

        if (loading && !failed) {
            OrbitalMicroArc(
                colorA = runtime.ringColorA,
                colorB = runtime.ringColorB,
                size = size + 4.dp,
            )
        }
    }
}

@Composable
private fun RuntimeGlyph(runtime: ToolRuntimeKind, size: Dp) {
    val c = Theme.colors
    when (runtime) {
        ToolRuntimeKind.Python -> {
            Canvas(modifier = Modifier.size(size * 0.62f)) {
                val w = this.size.width
                val h = this.size.height
                drawRoundRect(
                    color = Color(0xFF3776AB),
                    topLeft = Offset(w * 0.14f, h * 0.08f),
                    size = Size(w * 0.56f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
                )
                drawRoundRect(
                    color = Color(0xFFFFD43B),
                    topLeft = Offset(w * 0.30f, h * 0.48f),
                    size = Size(w * 0.56f, h * 0.44f),
                    cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
                )
                drawCircle(Color.White, radius = w * 0.075f, center = Offset(w * 0.33f, h * 0.24f))
                drawCircle(Color.White, radius = w * 0.075f, center = Offset(w * 0.67f, h * 0.76f))
            }
        }
        ToolRuntimeKind.TypeScript -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size * 0.64f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF3178C6)),
            ) {
                Text("TS", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 8.sp)
            }
        }
        ToolRuntimeKind.Node -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size * 0.64f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF5FA04E)),
            ) {
                Text("N", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 8.5.sp)
            }
        }
        ToolRuntimeKind.Rust -> Icon(Icons.Rounded.Settings, contentDescription = null, tint = Color(0xFFCE422B), modifier = Modifier.size(size * 0.56f))
        ToolRuntimeKind.Swift -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size * 0.64f)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFFF05138)),
            ) {
                Text("S", fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 8.5.sp)
            }
        }
        ToolRuntimeKind.Go -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(size * 0.70f)
                    .height(size * 0.52f)
                    .clip(RoundedCornerShape(3.5.dp))
                    .background(Color(0xFF00ADD8)),
            ) {
                Text("Go", fontSize = 7.5.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 7.5.sp)
            }
        }
        ToolRuntimeKind.Git -> Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = Color(0xFFF05032), modifier = Modifier.size(size * 0.54f))
        ToolRuntimeKind.Docker -> Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = Color(0xFF2496ED), modifier = Modifier.size(size * 0.54f))
        ToolRuntimeKind.Mcp -> Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = Color(0xFF6D5EF6), modifier = Modifier.size(size * 0.54f))
        ToolRuntimeKind.Browser -> Icon(Icons.Rounded.Language, contentDescription = null, tint = c.link, modifier = Modifier.size(size * 0.56f))
        ToolRuntimeKind.Shell -> Icon(Icons.Rounded.Terminal, contentDescription = null, tint = c.ink2, modifier = Modifier.size(size * 0.54f))
    }
}

@Composable
private fun OrbitalMicroArc(colorA: Color, colorB: Color, size: Dp) {
    val transition = rememberInfiniteTransition(label = "tool_orbit")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbit_angle",
    )
    Canvas(
        modifier = Modifier
            .size(size)
            .graphicsLayer { rotationZ = angle },
    ) {
        drawArc(
            brush = Brush.sweepGradient(
                0f to Color.Transparent,
                0.22f to colorA,
                0.34f to colorB,
                0.35f to Color.Transparent,
            ),
            startAngle = 0f,
            sweepAngle = 122f,
            useCenter = false,
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

/** 极细 1.5dp 底部流光边线（仅运行态挂载，纯 Canvas 平移零布局重排）。 */
@Composable
fun SubtleBottomShimmer(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "row_shimmer")
    val progress by transition.animateFloat(
        initialValue = -0.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_x",
    )
    Canvas(modifier = modifier.fillMaxWidth().height(1.5.dp)) {
        val segW = size.width * 0.48f
        val startX = progress * size.width - segW * 0.5f
        val endX = startX + segW
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, color.copy(alpha = 0.45f), Color.Transparent),
                startX = startX,
                endX = endX,
            ),
        )
    }
}

internal fun platformDeviceIcon(platform: String?, headless: Boolean?): ImageVector = when {
    headless == true || platform.equals("linux", ignoreCase = true) -> Icons.Rounded.Dns
    platform.equals("darwin", ignoreCase = true) || platform.equals("macos", ignoreCase = true) -> Icons.Rounded.LaptopMac
    else -> Icons.Rounded.Computer
}

@Composable
private fun rememberElapsedSec(startedAt: String, active: Boolean): Int {
    var nowMs by remember(startedAt, active) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt, active) {
        if (!active) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }
    if (!active) return 0
    val startMs = remember(startedAt) {
        runCatching { Instant.parse(startedAt).toEpochMilli() }.getOrNull() ?: System.currentTimeMillis()
    }
    return ((nowMs - startMs) / 1000L).toInt().coerceAtLeast(0)
}

/**
 * 极简纤细光尾彗星连线（与桌面端 / iOS 一致；非运行态零 InfiniteTransition 分配）。
 */
@Composable
fun CollabSignalConduit(
    isDevice: Boolean,
    direction: String,
    status: String,
    width: Dp = 40.dp,
) {
    val c = Theme.colors
    val accent = if (isDevice) c.link else c.orange

    if (status == "running") {
        val transition = rememberInfiniteTransition(label = "collab_comet")
        val rawPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "comet_phase",
        )
        val progress = when (direction) {
            "inbound" -> 1f - rawPhase
            "sync" -> if (rawPhase < 0.5f) rawPhase * 2f else (1f - rawPhase) * 2f
            else -> rawPhase
        }
        Canvas(modifier = Modifier.width(width).height(10.dp)) {
            val midY = size.height / 2f
            val lineH = 1.5.dp.toPx()
            drawRoundRect(
                color = c.line,
                topLeft = Offset(0f, midY - lineH / 2f),
                size = Size(size.width, lineH),
                cornerRadius = CornerRadius(lineH, lineH),
            )
            val tailLen = minOf(18.dp.toPx(), size.width * 0.45f)
            val headX = progress * size.width
            val startX = if (direction == "inbound") headX else (headX - tailLen).coerceAtLeast(0f)
            val endX = if (direction == "inbound") (headX + tailLen).coerceAtMost(size.width) else headX
            if (endX > startX) {
                val colors = if (direction == "inbound") {
                    listOf(accent.copy(alpha = 0.75f), Color.Transparent)
                } else {
                    listOf(Color.Transparent, accent.copy(alpha = 0.75f))
                }
                drawRoundRect(
                    brush = Brush.horizontalGradient(colors = colors, startX = startX, endX = endX),
                    topLeft = Offset(startX, midY - 0.85.dp.toPx()),
                    size = Size(endX - startX, 1.7.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx()),
                )
            }
            drawCircle(color = accent, radius = 2.4.dp.toPx(), center = Offset(headX, midY))
        }
        return
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width((width - 16.dp).coerceAtLeast(14.dp))
                .height(1.5.dp)
                .clip(CircleShape)
                .background(if (status == "error") c.dangerBorder else c.line),
        )
        when (status) {
            "done" -> Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(14.dp).clip(CircleShape).background(c.okTint),
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(9.5.dp))
            }
            "error" -> Icon(Icons.Rounded.Error, contentDescription = null, tint = c.danger, modifier = Modifier.size(13.dp))
            else -> Box(modifier = Modifier.size(5.5.dp).clip(CircleShape).background(accent))
        }
    }
}

/** 合并同一目标会话的 start_session / send_message / get_session，避免重复弹出多张大卡。 */
fun mergeCollabEntries(
    entries: List<SessionEntry>,
    snapshots: Map<String, ResolvedCollabSnapshot>,
): List<CollabMeta> {
    val order = ArrayList<String>()
    val buckets = LinkedHashMap<String, MutableList<CollabMeta>>()
    for (entry in entries) {
        val c = entry.collab ?: continue
        if (!c.isRichAction) continue
        val snap = snapshots[c.id]
        val sid = snap?.sessionId ?: c.targetSessionId
        val hostKey = if (c.isDevice) (snap?.targetHostId ?: c.targetHost?.hostId ?: "remote") else "local"
        val key = when {
            !sid.isNullOrBlank() -> "${c.scope}:$hostKey:session:$sid"
            !(c.role ?: c.targetTitle).isNullOrBlank() -> "${c.scope}:$hostKey:label:${(c.role ?: c.targetTitle)!!.trim().lowercase(Locale.ROOT)}"
            else -> "${c.scope}:$hostKey:${c.id}"
        }
        buckets.getOrPut(key) {
            order.add(key)
            ArrayList()
        }.add(c)
    }
    return order.mapNotNull { key ->
        val group = buckets[key] ?: return@mapNotNull null
        var lead = group.lastOrNull { it.isRunning } ?: group.last()
        for (ev in group) {
            if (lead.role.isNullOrBlank() && !ev.role.isNullOrBlank()) lead = lead.copy(role = ev.role)
            if (lead.targetTitle.isNullOrBlank() && !ev.targetTitle.isNullOrBlank()) lead = lead.copy(targetTitle = ev.targetTitle)
            if (lead.targetAgentId.isNullOrBlank() && !ev.targetAgentId.isNullOrBlank()) lead = lead.copy(targetAgentId = ev.targetAgentId)
            if (lead.targetSessionId.isNullOrBlank() && !ev.targetSessionId.isNullOrBlank()) lead = lead.copy(targetSessionId = ev.targetSessionId)
            if (lead.targetHost == null && ev.targetHost != null) lead = lead.copy(targetHost = ev.targetHost)
            if (lead.sourceAgentId.isNullOrBlank() && !ev.sourceAgentId.isNullOrBlank()) lead = lead.copy(sourceAgentId = ev.sourceAgentId)
        }
        lead
    }
}

/**
 * 统一纯白/暗面细描边协作容器：单目标单行展示，多目标自动呈现清晰的「父节点 → 缩进子分支」树形层级。
 */
@Composable
fun CollabRelayGroup(
    entries: List<SessionEntry>,
    collabSnapshots: Map<String, ResolvedCollabSnapshot>,
    onJump: (CollabMeta) -> Unit,
    onOpenWatchTarget: (CollabTargetRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val merged = remember(entries, collabSnapshots) { mergeCollabEntries(entries, collabSnapshots) }
    if (merged.isEmpty()) return
    if (merged.size == 1) {
        val single = merged.first()
        CollabRelayCard(
            collab = single,
            snapshot = collabSnapshots[single.id],
            onJump = { onJump(single) },
            onOpenWatchTarget = onOpenWatchTarget,
            modifier = modifier,
        )
        return
    }

    val first = merged.first()
    val isDeviceGroup = merged.all { it.isDevice }
    val parentLabel = if (isDeviceGroup) first.sourceHost.hostName else CollabMeta.shortAgentName(first.sourceAgentId)
    val runningCount = merged.count { it.isRunning }
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(0.6.dp, c.line, shape),
    ) {
        // Explicit Parent Tree Header
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(c.subtle.copy(alpha = 0.65f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (isDeviceGroup) {
                Icon(
                    platformDeviceIcon(first.sourceHost.platform, first.sourceHost.headless),
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                AgentMark(agentId = first.sourceAgentId ?: "codex", size = 14.dp)
            }
            Text(parentLabel, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.SubdirectoryArrowRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(12.dp))
            Text(
                text = if (isDeviceGroup) "跨设备并行 · ${merged.size} 项" else "并行委派 · ${merged.size} 个子智能体",
                fontSize = 12.sp,
                color = c.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (runningCount > 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TypingDots(dotSize = 2.4.dp)
                    Text("$runningCount 运行中", fontSize = 11.sp, color = c.ink3)
                }
            } else {
                Text("全部完成", fontSize = 11.sp, color = c.faint)
            }
        }

        merged.forEach { collab ->
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
            CollabRelayCard(
                collab = collab,
                snapshot = collabSnapshots[collab.id],
                embedded = true,
                treeChild = true,
                onJump = { onJump(collab) },
                onOpenWatchTarget = onOpenWatchTarget,
            )
        }
    }
}

/**
 * 极简克制流式协作卡（纯白/暗面细描边，无橙/蓝渐变大底框与盒套盒）。
 */
@Composable
fun CollabRelayCard(
    collab: CollabMeta,
    snapshot: ResolvedCollabSnapshot?,
    onJump: () -> Unit,
    onOpenWatchTarget: (CollabTargetRef) -> Unit,
    embedded: Boolean = false,
    treeChild: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val resolvedSid = snapshot?.sessionId ?: collab.targetSessionId
    val resolvedTitle = snapshot?.title ?: collab.targetTitle
    val resolvedAgent = snapshot?.agentId ?: collab.targetAgentId
    val canJump = snapshot?.canJump == true
    val elapsedSec = rememberElapsedSec(collab.startedAt, collab.isRunning)

    val sourceLabel = if (collab.isDevice) collab.sourceHost.hostName else CollabMeta.shortAgentName(collab.sourceAgentId)
    val targetPrimary = if (collab.isDevice) {
        collab.targetHost?.hostName ?: "远端设备"
    } else {
        resolvedAgent?.takeIf(String::isNotBlank)?.let(CollabMeta::shortAgentName)
            ?: collab.role?.takeIf(String::isNotBlank)
            ?: resolvedTitle
            ?: "子智能体"
    }

    val detailText = buildList {
        if (collab.isError && !collab.error.isNullOrBlank()) {
            add(collab.error!!)
        } else if (collab.action == "send_attachment" && !collab.summary.isNullOrBlank()) {
            add("文件 · ${collab.summary}")
        } else {
            val topic = if (collab.isDevice) {
                collab.role ?: resolvedTitle ?: collab.summary
            } else {
                collab.role?.takeIf { it.isNotBlank() && it != targetPrimary }
                    ?: resolvedTitle?.takeIf { it.isNotBlank() && it != targetPrimary }
                    ?: collab.summary
            }
            if (!topic.isNullOrBlank()) add(topic)
            when {
                collab.isRunning && isEmpty() -> add(collab.actionLabel)
                !collab.isRunning && collab.action == "get_session" -> add("已收回结论")
                !collab.isRunning && isEmpty() -> add(collab.actionLabel)
            }
        }
    }.joinToString(" · ").ifBlank { null }

    val jumpLabel = if (canJump) {
        if (collab.isRunning) {
            snapshot?.jumpLabel ?: if (collab.isDevice) "前往查看" else "实时查看"
        } else if (embedded) {
            "查看"
        } else {
            if (collab.isDevice) "前往查看" else "查看子会话"
        }
    } else null

    val shape = RoundedCornerShape(12.dp)
    val cardModifier = if (embedded) {
        modifier.fillMaxWidth()
    } else {
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(0.6.dp, if (collab.isError) c.dangerBorder else c.line, shape)
    }

    Box(modifier = cardModifier) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (treeChild) {
                    Icon(
                        Icons.Rounded.SubdirectoryArrowRight,
                        contentDescription = null,
                        tint = c.faint,
                        modifier = Modifier.size(13.dp),
                    )
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.widthIn(max = 104.dp),
                    ) {
                        if (collab.isDevice) {
                            Icon(
                                imageVector = platformDeviceIcon(collab.sourceHost.platform, collab.sourceHost.headless),
                                contentDescription = null,
                                tint = c.ink2,
                                modifier = Modifier.size(12.5.dp),
                            )
                        } else {
                            AgentMark(agentId = collab.sourceAgentId ?: "codex", size = 13.5.dp)
                        }
                        Text(sourceLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                CollabSignalConduit(
                    isDevice = collab.isDevice,
                    direction = collab.direction,
                    status = collab.status,
                    width = if (treeChild) 30.dp else 36.dp,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    if (collab.isDevice) {
                        Icon(
                            imageVector = platformDeviceIcon(collab.targetHost?.platform, collab.targetHost?.headless),
                            contentDescription = null,
                            tint = c.ink2,
                            modifier = Modifier.size(12.5.dp),
                        )
                    } else {
                        AgentMark(agentId = resolvedAgent ?: "codex", size = 13.5.dp)
                    }
                    Text(
                        targetPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (collab.isError) c.dangerText else c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (collab.isRunning) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TypingDots(dotSize = 2.2.dp)
                        Text(
                            text = if (elapsedSec > 0) "${elapsedSec}s" else "进行中",
                            fontSize = 11.sp,
                            color = c.ink3,
                        )
                    }
                } else {
                    collab.formattedDuration?.let { dur ->
                        Text(dur, fontSize = 11.sp, color = c.faint)
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (!detailText.isNullOrBlank()) {
                    Text(
                        text = detailText,
                        fontSize = 12.sp,
                        color = if (collab.isError) c.dangerText else c.ink3,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = if (treeChild) 19.dp else 0.dp),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (!jumpLabel.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(25.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (collab.isRunning) c.subtle else Color.Transparent)
                            .clickable(onClick = onJump)
                            .padding(horizontal = if (collab.isRunning) 9.dp else 4.dp),
                    ) {
                        Text(
                            text = jumpLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (collab.isRunning) c.ink else c.ink2,
                        )
                        Icon(
                            Icons.Rounded.NorthEast,
                            contentDescription = null,
                            tint = if (collab.isRunning) c.ink else c.ink2,
                            modifier = Modifier.size(11.5.dp),
                        )
                    }
                } else if (collab.isRunning && collab.isDevice && collab.action == "start_session" && resolvedSid.isNullOrBlank()) {
                    Text("建立中…", fontSize = 11.sp, color = c.ink3)
                }
            }

            val targets = collab.targets.orEmpty()
            if (targets.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    targets.forEach { tgt ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(c.subtle)
                                .clickable { onOpenWatchTarget(tgt) }
                                .padding(horizontal = 8.dp),
                        ) {
                            if (!tgt.agentId.isNullOrBlank()) AgentMark(agentId = tgt.agentId, size = 11.dp)
                            Text(tgt.title, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp))
                            Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = c.ink3, modifier = Modifier.size(11.dp))
                        }
                    }
                }
            }
        }

        if (collab.isRunning) {
            SubtleBottomShimmer(
                color = if (collab.isDevice) c.link else c.orange,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** 轻量化单行跨设备探测条。 */
@Composable
fun CollabProbePill(collab: CollabMeta, modifier: Modifier = Modifier) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp),
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.CompareArrows,
            contentDescription = null,
            tint = when {
                collab.isError -> c.danger
                collab.isRunning -> c.link
                else -> c.ink3
            },
            modifier = Modifier.size(13.dp),
        )
        Text(collab.sourceHost.hostName, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 88.dp))
        collab.targetHost?.let { tgt ->
            Text("→", fontSize = 11.sp, color = c.faint)
            Text(tgt.hostName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 96.dp))
        }
        Text(
            collab.actionLabel,
            fontSize = 12.sp,
            color = if (collab.isError) c.dangerText else c.ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (collab.isRunning) {
            TypingDots(dotSize = 2.4.dp)
        } else {
            collab.formattedDuration?.let { Text(it, fontSize = 11.sp, color = c.faint) }
        }
    }
}

/** 输入栏上方的极简纯白/暗面实时协作条。 */
@Composable
fun CollabLiveDock(
    collab: CollabMeta,
    parallelCount: Int,
    snapshot: ResolvedCollabSnapshot?,
    onJump: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val elapsedSec = rememberElapsedSec(collab.startedAt, true)
    val resolvedAgent = snapshot?.agentId ?: collab.targetAgentId
    val resolvedTitle = snapshot?.title ?: collab.targetTitle
    val primaryLabel = if (collab.isDevice) {
        val host = collab.targetHost?.hostName ?: "远端设备"
        when {
            !collab.role.isNullOrBlank() -> "$host · ${collab.role}"
            !resolvedTitle.isNullOrBlank() -> "$host · $resolvedTitle"
            else -> host
        }
    } else {
        val who = CollabMeta.shortAgentName(resolvedAgent)
        when {
            !collab.role.isNullOrBlank() && collab.role != who -> "$who · ${collab.role}"
            !resolvedTitle.isNullOrBlank() && resolvedTitle != who -> "$who · $resolvedTitle"
            else -> who
        }
    }

    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .background(c.card)
            .border(0.6.dp, c.line, shape),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 8.dp),
        ) {
            if (collab.isDevice) {
                Icon(
                    platformDeviceIcon(collab.sourceHost.platform, collab.sourceHost.headless),
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                AgentMark(agentId = collab.sourceAgentId ?: "codex", size = 13.dp)
            }

            CollabSignalConduit(isDevice = collab.isDevice, direction = collab.direction, status = "running", width = 26.dp)

            if (collab.isDevice) {
                Icon(
                    platformDeviceIcon(collab.targetHost?.platform, collab.targetHost?.headless),
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier.size(13.dp),
                )
            } else {
                AgentMark(agentId = resolvedAgent ?: "codex", size = 13.dp)
            }

            Text(primaryLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))

            if (parallelCount > 1) {
                Text(
                    text = "+${parallelCount - 1}",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.ink2,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(c.subtle)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }

            TypingDots(dotSize = 2.2.dp)
            Text(
                text = if (elapsedSec > 0) "${elapsedSec}s" else "进行中",
                fontSize = 11.sp,
                color = c.ink3,
            )

            if (snapshot?.canJump == true) {
                val label = snapshot.jumpLabel ?: if (collab.isDevice) "前往查看" else "实时查看"
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(c.subtle)
                        .clickable(onClick = onJump)
                        .padding(horizontal = 9.dp),
                ) {
                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = c.ink, modifier = Modifier.size(11.dp))
                }
            }
        }

        SubtleBottomShimmer(
            color = if (collab.isDevice) c.link else c.orange,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}
