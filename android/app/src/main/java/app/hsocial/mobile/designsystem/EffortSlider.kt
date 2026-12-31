package app.hsocial.mobile.designsystem

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.AgentInfo
import app.hsocial.mobile.core.EffortOption
import app.hsocial.mobile.core.effortDescription
import app.hsocial.mobile.core.effortDisplay
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private data class EffortStop(
    val id: String?,
    val label: String,
    val description: String,
)

private fun isPersistentEffort(id: String?): Boolean {
    val key = id?.trim()?.lowercase(Locale.ROOT) ?: return false
    return key in setOf("persistent", "persist", "infinite", "infinity", "∞")
}

private fun stripInfinityGlyph(label: String): String =
    label.replace("∞", "").trim().ifEmpty { "持久深思" }

private fun resolveOptionLabel(opt: EffortOption): String {
    val raw = opt.label.trim()
    return if (raw.isEmpty() || raw.equals(opt.id.trim(), ignoreCase = true)) {
        effortDisplay(opt.id)
    } else {
        raw
    }
}

/**
 * Resolve structured [EffortOption] entries for the given agent and model.
 */
fun resolveEffortOptions(agent: AgentInfo?, modelId: String?): List<EffortOption> {
    val activeModel = agent?.model(modelId)
    val structured = activeModel?.effortOptions?.takeIf { it.isNotEmpty() }
    if (structured != null) return structured
    val rawList = (activeModel?.efforts ?: agent?.efforts).orEmpty()
    return rawList.map { id ->
        EffortOption(
            id = id,
            label = effortDisplay(id),
            description = effortDescription(id),
        )
    }
}

/**
 * 阶梯式思考强度滑块（对齐 PC v0.8.1 EffortSlider.tsx 与 iOS SwiftUI）：
 * - 支持水平拖拽实时吸附、轨道点击跳转、底部刻度点击切换；
 * - 跨越档位时触发轻触反馈 (TextHandleMove)；
 * - 顶部展示标签与当前值胶囊（persistent 模式突出显示 ∞），底部展示对应档位说明。
 */
@Composable
fun EffortSlider(
    options: List<EffortOption>,
    selectedEffort: String?,
    defaultEffort: String?,
    allowAuto: Boolean = false,
    compact: Boolean = false,
    enabled: Boolean = true,
    label: String = "思考强度",
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return

    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val stops = remember(options, allowAuto) {
        buildList {
            if (allowAuto) {
                add(
                    EffortStop(
                        id = null,
                        label = "自动",
                        description = effortDescription("auto"),
                    ),
                )
            }
            options
                .let { list -> if (allowAuto) list.filterNot { it.id.equals("auto", ignoreCase = true) } else list }
                .forEach { opt ->
                    add(
                        EffortStop(
                            id = opt.id,
                            label = resolveOptionLabel(opt),
                            description = opt.description?.takeIf(String::isNotBlank) ?: effortDescription(opt.id),
                        ),
                    )
                }
        }
    }
    if (stops.isEmpty()) return

    val count = stops.size
    val normalizedValue: String? = remember(stops, selectedEffort, defaultEffort, allowAuto) {
        if (allowAuto) {
            selectedEffort?.takeIf { id -> stops.any { it.id == id } }
        } else {
            selectedEffort?.takeIf { id -> stops.any { it.id == id } }
                ?: defaultEffort?.takeIf { id -> stops.any { it.id == id } }
                ?: stops.first().id
        }
    }
    val propActiveIndex = remember(stops, normalizedValue) {
        stops.indexOfFirst { it.id == normalizedValue }.coerceAtLeast(0)
    }

    var dragging by remember { mutableStateOf(false) }
    var dragIndex by remember(stops) { mutableStateOf<Int?>(null) }
    var optimisticIndex by remember(stops) { mutableStateOf<Int?>(null) }

    LaunchedEffect(selectedEffort, defaultEffort) {
        optimisticIndex = null
    }
    LaunchedEffect(optimisticIndex) {
        if (optimisticIndex != null) {
            delay(2500L)
            optimisticIndex = null
        }
    }

    val displayIndex = (dragIndex ?: optimisticIndex ?: propActiveIndex).coerceIn(0, stops.lastIndex)
    val displayStop = stops[displayIndex]
    val effectiveEffortId = displayStop.id ?: defaultEffort?.takeIf(String::isNotBlank) ?: options.firstOrNull()?.id
    val effectiveLabel = remember(effectiveEffortId, options) {
        if (effectiveEffortId == null) null
        else options.firstOrNull { it.id == effectiveEffortId }?.let(::resolveOptionLabel) ?: effortDisplay(effectiveEffortId)
    }
    val isPersistentDisplay = isPersistentEffort(displayStop.id) || (displayStop.id == null && isPersistentEffort(effectiveEffortId))
    val capsuleText = when {
        displayStop.id == null && effectiveLabel != null -> {
            val clean = if (isPersistentDisplay) stripInfinityGlyph(effectiveLabel) else effectiveLabel
            "自动（$clean）"
        }
        isPersistentDisplay -> stripInfinityGlyph(displayStop.label)
        else -> displayStop.label
    }
    val descriptionText = remember(displayStop, effectiveEffortId, options) {
        when {
            displayStop.id != null -> displayStop.description
            effectiveEffortId != null -> {
                options.firstOrNull { it.id == effectiveEffortId }?.description?.takeIf(String::isNotBlank)
                    ?: effortDescription(effectiveEffortId)
            }
            else -> effortDescription("auto")
        }
    }

    val thumbRadiusDp = if (compact) 7.dp else 8.dp
    val edgeInsetPx = with(density) { (thumbRadiusDp + 2.dp).toPx() }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }

    val latestStops by rememberUpdatedState(stops)
    val latestNormalizedValue by rememberUpdatedState(normalizedValue)
    val latestDisplayIndex by rememberUpdatedState(displayIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestEnabled by rememberUpdatedState(enabled)

    fun indexFromX(xPx: Float): Int {
        val total = latestStops.size
        if (total <= 1) return 0
        val usableWidth = (trackWidthPx - edgeInsetPx * 2f).coerceAtLeast(1f)
        val ratio = ((xPx - edgeInsetPx) / usableWidth).coerceIn(0f, 1f)
        return (ratio * (total - 1)).roundToInt().coerceIn(0, total - 1)
    }

    fun selectStopIndex(idx: Int) {
        if (!latestEnabled || latestStops.isEmpty()) return
        val clamped = idx.coerceIn(0, latestStops.lastIndex)
        if (clamped != latestDisplayIndex) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        optimisticIndex = clamped
        val nextId = latestStops[clamped].id
        if (nextId != latestNormalizedValue) {
            latestOnSelect(nextId)
        }
    }

    val targetFraction = if (count <= 1) 1f else displayIndex.toFloat() / (count - 1).toFloat()
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "effort_slider_fraction",
    )
    val visualFraction = if (dragging) targetFraction else animatedFraction
    val thumbScale by animateFloatAsState(
        targetValue = if (dragging) 1.14f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "effort_slider_thumb_scale",
    )
    val dense = count >= 6

    Column(
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.48f)
            .semantics {
                contentDescription = label
                stateDescription = if (isPersistentDisplay) "∞ $capsuleText" else capsuleText
            },
    ) {
        // 顶部标签 + 当前值胶囊
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = label,
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(c.card)
                    .border(0.5.dp, c.lineControl, RoundedCornerShape(7.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                if (isPersistentDisplay) {
                    Text(
                        text = "∞",
                        fontSize = if (compact) 12.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.link,
                    )
                }
                Text(
                    text = capsuleText,
                    fontSize = if (compact) 11.5.sp else 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = c.ink,
                    maxLines = 1,
                )
            }
        }

        // 可拖拽 + 可点选轨道
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 28.dp else 34.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat() }
                .pointerInput(enabled, count, compact) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        selectStopIndex(indexFromX(offset.x))
                    }
                }
                .pointerInput(enabled, count, compact) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            val idx = indexFromX(offset.x)
                            if (idx != latestDisplayIndex) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            dragIndex = idx
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val idx = indexFromX(change.position.x)
                            if (dragIndex != idx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                dragIndex = idx
                            }
                        },
                        onDragEnd = {
                            val finalIdx = dragIndex
                            dragging = false
                            dragIndex = null
                            if (finalIdx != null) {
                                optimisticIndex = finalIdx
                                val nextId = latestStops[finalIdx].id
                                if (nextId != latestNormalizedValue) {
                                    latestOnSelect(nextId)
                                }
                            }
                        },
                        onDragCancel = {
                            dragging = false
                            dragIndex = null
                        },
                    )
                },
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (compact) 28.dp else 34.dp),
            ) {
                val railHeight = 4.dp.toPx()
                val midY = size.height / 2f
                val startX = edgeInsetPx
                val endX = (size.width - edgeInsetPx).coerceAtLeast(startX + 1f)
                val usableW = endX - startX
                val thumbX = startX + usableW * visualFraction
                val corner = CornerRadius(railHeight / 2f, railHeight / 2f)

                // 底轨 + 0.5dp 细描边
                drawRoundRect(
                    color = c.subtle,
                    topLeft = Offset(startX, midY - railHeight / 2f),
                    size = Size(usableW, railHeight),
                    cornerRadius = corner,
                )
                drawRoundRect(
                    color = c.line,
                    topLeft = Offset(startX, midY - railHeight / 2f),
                    size = Size(usableW, railHeight),
                    cornerRadius = corner,
                    style = Stroke(width = 0.5.dp.toPx()),
                )

                // 已滑过段（克制墨色实轨）
                val fillW = (thumbX - startX).coerceAtLeast(0f)
                if (fillW > 0f) {
                    drawRoundRect(
                        color = c.ink,
                        topLeft = Offset(startX, midY - railHeight / 2f),
                        size = Size(fillW, railHeight),
                        cornerRadius = corner,
                    )
                }

                // 刻度圆点
                val dotRadius = 3.dp.toPx()
                val dotStroke = 1.4.dp.toPx()
                for (i in 0 until count) {
                    val stopFrac = if (count <= 1) 1f else i.toFloat() / (count - 1).toFloat()
                    val dotX = startX + usableW * stopFrac
                    val passed = i <= displayIndex
                    if (passed) {
                        drawCircle(color = c.ink, radius = dotRadius, center = Offset(dotX, midY))
                    } else {
                        drawCircle(color = c.card, radius = dotRadius, center = Offset(dotX, midY))
                        drawCircle(
                            color = c.lineControl,
                            radius = dotRadius,
                            center = Offset(dotX, midY),
                            style = Stroke(width = dotStroke),
                        )
                    }
                }

                // 滑块圆柄
                val thumbR = thumbRadiusDp.toPx() * thumbScale
                if (dragging) {
                    drawCircle(
                        color = c.link.copy(alpha = 0.16f),
                        radius = thumbR + 4.dp.toPx(),
                        center = Offset(thumbX, midY),
                    )
                }
                drawCircle(
                    color = c.card,
                    radius = thumbR,
                    center = Offset(thumbX, midY),
                )
                drawCircle(
                    color = c.ink,
                    radius = thumbR,
                    center = Offset(thumbX, midY),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }

        // 刻度文字标签行（可点选）
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            stops.forEachIndexed { idx, stop ->
                val isActive = idx == displayIndex
                val stopPersistent = isPersistentEffort(stop.id)
                val align = when {
                    count <= 1 -> Alignment.Center
                    idx == 0 -> Alignment.CenterStart
                    idx == count - 1 -> Alignment.CenterEnd
                    else -> Alignment.Center
                }
                val textAlign = when {
                    count <= 1 -> TextAlign.Center
                    idx == 0 -> TextAlign.Start
                    idx == count - 1 -> TextAlign.End
                    else -> TextAlign.Center
                }
                val shortLabel = when {
                    stopPersistent && (dense || compact) -> "∞"
                    stopPersistent -> "∞ ${stripInfinityGlyph(stop.label).take(2)}"
                    else -> stop.label
                }

                Box(
                    contentAlignment = align,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            enabled = enabled,
                            role = Role.Button,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            selectStopIndex(idx)
                        }
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = shortLabel,
                        fontSize = when {
                            dense && compact -> 10.sp
                            dense -> 10.5.sp
                            compact -> 11.sp
                            else -> 11.5.sp
                        },
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isActive) c.ink else c.ink3,
                        textAlign = textAlign,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 底部档位说明
        if (descriptionText.isNotBlank()) {
            Text(
                text = descriptionText,
                fontSize = if (compact) 11.sp else 11.5.sp,
                lineHeight = if (compact) 15.sp else 16.sp,
                color = c.ink3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
