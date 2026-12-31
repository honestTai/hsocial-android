package app.hsocial.mobile.designsystem

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val HsocialOrbitOrangeLight = Color(0xFFF2581B)
val HsocialOrbitOrangeDark = Color(0xFFF96B32)
val HsocialOrbitBlueLight = Color(0xFF2563EB)
val HsocialOrbitBlueDark = Color(0xFF60A5FA)
val HsocialSignalDotColor = Color(0xFFFF5A14)

/**
 * 五端统一外圈流光主色：
 * - 本机运行 / 通用加载：品牌暖橙（浅色 #F2581B / 暗色 #F96B32）
 * - 跨设备协作 / 远程节点运行：控制蓝（浅色 #2563EB / 暗色 #60A5FA）
 */
@Composable
fun hsocialOrbitColor(remote: Boolean = false): Color {
    val isDark = Theme.colors.isDark
    return if (remote) {
        if (isDark) HsocialOrbitBlueDark else HsocialOrbitBlueLight
    } else {
        if (isDark) HsocialOrbitOrangeDark else HsocialOrbitOrangeLight
    }
}

/**
 * Checks Android's system reduced-motion setting (`ANIMATOR_DURATION_SCALE == 0f`).
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * 矢量 hsocial 品牌徽标：标志性几何小写 `h` + 右上角品牌暖橙信号圆点（#FF5A14 / #F2581B）。
 *
 * - 当 [tileBackground] 非空且非透明时，渲染纯平圆角方形底块（r = size * 0.28，0 阴影）并居中绘出品牌徽标；
 * - 当 [tileBackground] 为空时，仅绘制矢量前景（适合直接嵌入 [LogoOrbitLoader]）；
 * - [simplified] = true 时渲染精简单色 `h` 印记，适配 ≤14dp 极小尺寸保持锐利清晰。
 */
@Composable
fun HsocialBrandMark(
    size: Dp = 20.dp,
    tileBackground: Color? = null,
    modifier: Modifier = Modifier,
    glyphColor: Color? = null,
    dotColor: Color? = null,
    simplified: Boolean = false,
) {
    val c = Theme.colors
    val hasTile = tileBackground != null && tileBackground != Color.Transparent
    val resolvedGlyph = glyphColor ?: when {
        hasTile -> if (tileBackground!!.luminance() < 0.45f) Color.White else Color(0xFF16161B)
        else -> c.ink
    }
    val resolvedDot = dotColor ?: HsocialSignalDotColor

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        if (hasTile) {
            val radius = minOf(w, h) * 0.28f
            drawRoundRect(
                color = tileBackground!!,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius),
            )
        }

        val inset = if (hasTile) minOf(w, h) * 0.14f else 0f
        val drawW = (w - inset * 2f).coerceAtLeast(1f)
        val drawH = (h - inset * 2f).coerceAtLeast(1f)

        if (simplified) {
            // 极小尺寸（≤14dp）居中简化单色几何 `h`，保证低像素密度下清晰可辨
            val sx = drawW / 24f
            val sy = drawH / 24f
            val ox = inset + 1.3f * sx
            val oy = inset
            val path = Path().apply {
                moveTo(ox + 4.2f * sx, oy + 2.8f * sy)
                lineTo(ox + 8.5f * sx, oy + 2.8f * sy)
                lineTo(ox + 8.5f * sx, oy + 10.4f * sy)
                cubicTo(
                    ox + 9.5f * sx, oy + 9.2f * sy,
                    ox + 11.1f * sx, oy + 8.5f * sy,
                    ox + 13.0f * sx, oy + 8.5f * sy,
                )
                cubicTo(
                    ox + 16.2f * sx, oy + 8.5f * sy,
                    ox + 18.4f * sx, oy + 10.6f * sy,
                    ox + 18.4f * sx, oy + 14.2f * sy,
                )
                lineTo(ox + 18.4f * sx, oy + 21.2f * sy)
                lineTo(ox + 14.1f * sx, oy + 21.2f * sy)
                lineTo(ox + 14.1f * sx, oy + 14.7f * sy)
                cubicTo(
                    ox + 14.1f * sx, oy + 12.9f * sy,
                    ox + 13.1f * sx, oy + 11.9f * sy,
                    ox + 11.5f * sx, oy + 11.9f * sy,
                )
                cubicTo(
                    ox + 9.7f * sx, oy + 11.9f * sy,
                    ox + 8.5f * sx, oy + 13.1f * sy,
                    ox + 8.5f * sx, oy + 15.0f * sy,
                )
                lineTo(ox + 8.5f * sx, oy + 21.2f * sy)
                lineTo(ox + 4.2f * sx, oy + 21.2f * sy)
                close()
            }
            drawPath(path = path, color = resolvedGlyph)
        } else {
            // 1:1 复刻 ic_launcher_foreground.xml 24×24 品牌几何路径：小写 h + 右上角信号橙点
            val sx = drawW / 24f
            val sy = drawH / 24f
            val ox = inset
            val oy = inset
            val hPath = Path().apply {
                moveTo(ox + 4.2f * sx, oy + 3.2f * sy)
                lineTo(ox + 8.1f * sx, oy + 3.2f * sy)
                lineTo(ox + 8.1f * sx, oy + 10.6f * sy)
                cubicTo(
                    ox + 9.0f * sx, oy + 9.5f * sy,
                    ox + 10.5f * sx, oy + 8.8f * sy,
                    ox + 12.2f * sx, oy + 8.8f * sy,
                )
                cubicTo(
                    ox + 15.2f * sx, oy + 8.8f * sy,
                    ox + 17.2f * sx, oy + 10.8f * sy,
                    ox + 17.2f * sx, oy + 14.1f * sy,
                )
                lineTo(ox + 17.2f * sx, oy + 20.8f * sy)
                lineTo(ox + 13.3f * sx, oy + 20.8f * sy)
                lineTo(ox + 13.3f * sx, oy + 14.6f * sy)
                cubicTo(
                    ox + 13.3f * sx, oy + 12.9f * sy,
                    ox + 12.4f * sx, oy + 12.0f * sy,
                    ox + 10.9f * sx, oy + 12.0f * sy,
                )
                cubicTo(
                    ox + 9.2f * sx, oy + 12.0f * sy,
                    ox + 8.1f * sx, oy + 13.1f * sy,
                    ox + 8.1f * sx, oy + 14.9f * sy,
                )
                lineTo(ox + 8.1f * sx, oy + 20.8f * sy)
                lineTo(ox + 4.2f * sx, oy + 20.8f * sy)
                close()
            }
            drawPath(path = hPath, color = resolvedGlyph)
            drawCircle(
                color = resolvedDot,
                radius = 2.6f * minOf(sx, sy),
                center = Offset(ox + 18.3f * sx, oy + 6.2f * sy),
            )
        }
    }
}

/**
 * 五端唯一「Logo 外圈 Loading」基础容器（零阴影扁平化）：
 * - 静止态（[loading] = false）：纯平圆角方形容器（r = size * 0.28，1dp 细边框，0 阴影，0 动画分配），居中展示 [content]；
 * - 运行/加载态（[loading] = true）：在完全同心的圆角方形外轮廓上渲染 1.25s 顺时针匀速流光
 *   （SweepGradient + Offscreen / BlendMode.Clear 透明镂空外环，0 发光模糊、0 阴影；系统减弱动效时静态定格）。
 */
@Composable
fun LogoOrbitLoader(
    size: Dp = 28.dp,
    loading: Boolean = false,
    tint: Color = hsocialOrbitColor(remote = false),
    cornerRadius: Dp = (size * 0.28f).coerceAtLeast(3.dp),
    strokeWidth: Dp = (size * 0.095f).coerceIn(1.5.dp, 2.5.dp),
    backgroundColor: Color = Theme.colors.card,
    modifier: Modifier = Modifier,
    secondaryTint: Color? = null,
    borderColor: Color = Theme.colors.line,
    borderWidth: Dp = 1.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size),
    ) {
        // 底层纯平圆角方形容器 + 居中图标（Logo / AgentMark / Tool）
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .matchParentSize()
                .clip(shape)
                .then(
                    if (backgroundColor != Color.Transparent) {
                        Modifier.background(backgroundColor, shape)
                    } else {
                        Modifier
                    },
                )
                .then(
                    if (!loading) {
                        Modifier.border(borderWidth, borderColor, shape)
                    } else {
                        Modifier
                    },
                ),
            content = content,
        )

        // 同心圆角方形外圈流光（仅 loading=true 时挂载，零发光模糊、零阴影）
        if (loading) {
            OrbitRingOverlay(
                tint = tint,
                secondaryTint = secondaryTint,
                cornerRadius = cornerRadius,
                strokeWidth = strokeWidth,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun OrbitRingOverlay(
    tint: Color,
    secondaryTint: Color?,
    cornerRadius: Dp,
    strokeWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val angle = if (reducedMotion) {
        36f
    } else {
        val transition = rememberInfiniteTransition(label = "logo_orbit_loader")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "logo_orbit_angle",
        )
        animated
    }

    val accentEnd = secondaryTint ?: tint
    val trackColor = tint.copy(alpha = 0.18f)

    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        val w = this.size.width
        val h = this.size.height
        val strokePx = strokeWidth.toPx().coerceAtMost(minOf(w, h) * 0.40f)
        val outerR = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.46f)
        val innerR = (outerR - strokePx * 0.78f).coerceAtLeast(0.8f)

        val outerPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = Rect(Offset.Zero, Size(w, h)),
                    cornerRadius = CornerRadius(outerR, outerR),
                ),
            )
        }

        clipPath(outerPath) {
            // 同心静止轨道底色
            drawRect(color = trackColor)

            if (reducedMotion) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(tint.copy(alpha = 0.88f), accentEnd.copy(alpha = 0.36f)),
                        start = Offset.Zero,
                        end = Offset(w, h),
                    ),
                )
            } else {
                // 顺时针匀速扫光（1.25s linear infinite）
                rotate(degrees = angle) {
                    drawRect(
                        brush = Brush.sweepGradient(
                            0.00f to Color.Transparent,
                            0.46f to Color.Transparent,
                            0.68f to tint.copy(alpha = 0.42f),
                            0.86f to tint,
                            0.96f to accentEnd,
                            1.00f to Color.Transparent,
                        ),
                        topLeft = Offset(-w * 0.6f, -h * 0.6f),
                        size = Size(w * 2.2f, h * 2.2f),
                    )
                }
            }
        }

        // 透明镂空内芯，完整透出下层 Logo / AgentMark / Tool 图标
        val innerW = (w - strokePx * 2f).coerceAtLeast(0f)
        val innerH = (h - strokePx * 2f).coerceAtLeast(0f)
        if (innerW > 0f && innerH > 0f) {
            drawRoundRect(
                color = Color.Black,
                topLeft = Offset(strokePx, strokePx),
                size = Size(innerW, innerH),
                cornerRadius = CornerRadius(innerR, innerR),
                blendMode = BlendMode.Clear,
            )
        }
    }
}

/**
 * 通用 hsocial「Logo 外圈 Loading」加载器：
 * 直接代理至 [LogoOrbitLoader] + 内嵌 [HsocialBrandMark]（≤14dp 自动简化为单色 `h` 印记）。
 *
 * - 默认配色：本机 / 通用加载 = 品牌暖橙（浅色 #F2581B / 暗色 #F96B32）；
 * - 跨设备 / 远程节点加载：[remote] = true 时使用控制蓝（浅色 #2563EB / 暗色 #60A5FA）；
 * - 按钮对比度自适应：当 [tint] 为 `Color.White`（如橙色发送按钮内）或 `Theme.colors.onInkFill`（墨色主按钮内）时自动保持清晰对比。
 */
@Composable
fun SquareSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = hsocialOrbitColor(remote = false),
    secondaryTint: Color? = null,
    cornerRadius: Dp = (size * 0.28f).coerceAtLeast(2.5.dp),
    strokeWidth: Dp = (size * 0.11f).coerceIn(1.5.dp, 2.4.dp),
    backgroundColor: Color? = null,
    remote: Boolean = false,
) {
    val c = Theme.colors
    val isMini = size <= 14.dp
    val isExplicitWhite = tint == Color.White && !remote && backgroundColor == null
    val isOnInkFill = !isExplicitWhite && tint == c.onInkFill && !remote && backgroundColor == null

    val resolvedRing = when {
        remote -> hsocialOrbitColor(remote = true)
        isOnInkFill -> hsocialOrbitColor(remote = false)
        else -> tint
    }

    val resolvedBg = backgroundColor ?: when {
        isExplicitWhite || isOnInkFill || isMini -> Color.Transparent
        else -> c.card
    }

    val resolvedGlyph = when {
        isExplicitWhite -> Color.White
        isOnInkFill -> c.onInkFill
        isMini -> resolvedRing
        resolvedBg != Color.Transparent && resolvedBg.luminance() < 0.45f -> Color.White
        else -> c.ink
    }

    val resolvedDot = if (isExplicitWhite) Color.White else HsocialSignalDotColor

    LogoOrbitLoader(
        size = size,
        loading = true,
        tint = resolvedRing,
        cornerRadius = cornerRadius,
        strokeWidth = strokeWidth,
        backgroundColor = resolvedBg,
        secondaryTint = secondaryTint,
        modifier = modifier,
    ) {
        HsocialBrandMark(
            size = if (isMini) size * 0.56f else size * 0.62f,
            tileBackground = null,
            glyphColor = resolvedGlyph,
            dotColor = resolvedDot,
            simplified = isMini || isExplicitWhite,
        )
    }
}
