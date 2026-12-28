package app.hsocial.mobile.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.R
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * 视觉令牌（1:1 复刻 iOS Theme.swift：纯白/纯暗纸面、柔和控制蓝、提示橙仅用于待处理/运行、0.5dp 细线）。
 */
@Immutable
data class HsocialColors(
    val isDark: Boolean,
    // Grounds
    val app: Color,
    val canvas: Color,
    val desk: Color,
    val card: Color,
    val subtle: Color,
    val raised: Color,
    val codeBlock: Color,
    val composerTray: Color,
    val composerCard: Color,
    // Text
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val faint: Color,
    val icon: Color,
    val prose: Color,
    val workText: Color,
    // Hairlines
    val line: Color,
    val lineSubtle: Color,
    val lineControl: Color,
    val threadRail: Color,
    // Control blue / primary
    val link: Color,
    val primaryFill: Color,
    val primaryLabel: Color,
    val controlTint: Color,
    // Attention orange
    val orange: Color,
    val attentionDot: Color,
    val attentionText: Color,
    val attentionTint: Color,
    val attentionRing: Color,
    // Status
    val online: Color,
    val ok: Color,
    val okTint: Color,
    val successText: Color,
    val warning: Color,
    val warningTint: Color,
    val danger: Color,
    val dangerText: Color,
    val dangerTint: Color,
    val dangerBorder: Color,
    val violet: Color,
    // Dark fill
    val inkFill: Color,
    val onInkFill: Color,
    // Inline code
    val inlineCodeText: Color,
    val inlineCodeBg: Color,
) {
    companion object {
        val Light = HsocialColors(
            isDark = false,
            app = Color(0xFFFFFFFF),
            canvas = Color(0xFFFFFFFF),
            desk = Color(0xFFF6F6F7),
            card = Color(0xFFFFFFFF),
            subtle = Color(0xFFF4F4F5),
            raised = Color(0xFFFFFFFF),
            codeBlock = Color(0xFFF5F5F7),
            composerTray = Color(0xFFF4F4F4),
            composerCard = Color(0xFFFFFFFF),
            ink = Color(0xFF1F1F1F),
            ink2 = Color(0xFF5C5C5C),
            ink3 = Color(0xFF6E6E6E),
            faint = Color(0xFF9A9A9A),
            icon = Color(0xFF636363),
            prose = Color(0xFF1F1F1F),
            workText = Color(0xFF595959),
            line = Color(0xFF000000).copy(alpha = 0.10f),
            lineSubtle = Color(0xFF000000).copy(alpha = 0.06f),
            lineControl = Color(0xFF000000).copy(alpha = 0.14f),
            threadRail = Color(0xFF7FAFEF).copy(alpha = 0.55f),
            link = Color(0xFF0060E2),
            primaryFill = Color(0xFF1B1C1F).copy(alpha = 0.07f),
            primaryLabel = Color(0xFF1B1C1F),
            controlTint = Color(0xFF1B1C1F).copy(alpha = 0.05f),
            orange = Color(0xFFF2581B),
            attentionDot = Color(0xFFFA5615),
            attentionText = Color(0xFFC2410C),
            attentionTint = Color(0xFFFFF4EE),
            attentionRing = Color(0xFFFA5615).copy(alpha = 0.30f),
            online = Color(0xFF2FB26A),
            ok = Color(0xFF22A06B),
            okTint = Color(0xFFECF8F2),
            successText = Color(0xFF2E7550),
            warning = Color(0xFF936600),
            warningTint = Color(0xFFF9F4E6),
            danger = Color(0xFFDC3F3A),
            dangerText = Color(0xFFAC3B2D),
            dangerTint = Color(0xFFFAF3F2),
            dangerBorder = Color(0xFFF0DCD9),
            violet = Color(0xFF7A5CC0),
            inkFill = Color(0xFF1B1C1F),
            onInkFill = Color(0xFFFFFFFF),
            inlineCodeText = Color(0xFFA8431C),
            inlineCodeBg = Color(0xFFF2581B).copy(alpha = 0.10f),
        )

        val Dark = HsocialColors(
            isDark = true,
            app = Color(0xFF141416),
            canvas = Color(0xFF141416),
            desk = Color(0xFF0E0E10),
            card = Color(0xFF212124),
            subtle = Color(0xFF2A2A2D),
            raised = Color(0xFF333336),
            codeBlock = Color(0xFF1B1B1F),
            composerTray = Color(0xFF1D1D20),
            composerCard = Color(0xFF1B1B1E),
            ink = Color(0xFFE9E9EA),
            ink2 = Color(0xFFABABAD),
            ink3 = Color(0xFF98989B),
            faint = Color(0xFF77777A),
            icon = Color(0xFFA5A5A7),
            prose = Color(0xFFE2E2E5),
            workText = Color(0xFFA8A8AD),
            line = Color(0xFFFFFFFF).copy(alpha = 0.12f),
            lineSubtle = Color(0xFFFFFFFF).copy(alpha = 0.08f),
            lineControl = Color(0xFFFFFFFF).copy(alpha = 0.16f),
            threadRail = Color(0xFF7FAFEF).copy(alpha = 0.55f),
            link = Color(0xFF5B9AFF),
            primaryFill = Color(0xFFECECEE).copy(alpha = 0.12f),
            primaryLabel = Color(0xFFECECEE),
            controlTint = Color(0xFFECECEE).copy(alpha = 0.08f),
            orange = Color(0xFFF2581B),
            attentionDot = Color(0xFFFA6E28),
            attentionText = Color(0xFFFB8A55),
            attentionTint = Color(0xFF2E211B),
            attentionRing = Color(0xFFFA6E28).copy(alpha = 0.34f),
            online = Color(0xFF2FB26A),
            ok = Color(0xFF3FBF86),
            okTint = Color(0xFF172B22),
            successText = Color(0xFF6FBF8F),
            warning = Color(0xFFD9B463),
            warningTint = Color(0xFF2D281C),
            danger = Color(0xFFE5605A),
            dangerText = Color(0xFFEA8A7D),
            dangerTint = Color(0xFF2E1C1B),
            dangerBorder = Color(0xFF522926),
            violet = Color(0xFFA78DF0),
            inkFill = Color(0xFFECECEE),
            onInkFill = Color(0xFF141416),
            inlineCodeText = Color(0xFFFB9B6B),
            inlineCodeBg = Color(0xFFFA6E28).copy(alpha = 0.16f),
        )

        val chartSeries: List<Color> = listOf(
            Color(0xFF2A78D6),
            Color(0xFFEB6834),
            Color(0xFF1BAF7A),
            Color(0xFFEDA100),
            Color(0xFF7A5CC0),
            Color(0xFF7E8792),
        )
    }
}

val LocalHsocialColors = staticCompositionLocalOf { HsocialColors.Light }

object Theme {
    val colors: HsocialColors
        @Composable
        @ReadOnlyComposable
        get() = LocalHsocialColors.current

    val chartSeries: List<Color> = HsocialColors.chartSeries
}

@Composable
fun HsocialTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) HsocialColors.Dark else HsocialColors.Light
    val materialScheme = if (darkTheme) {
        darkColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInkFill,
            secondary = colors.link,
            background = colors.desk,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            surfaceVariant = colors.subtle,
            onSurfaceVariant = colors.ink2,
            outline = colors.line,
            error = colors.danger,
            onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = colors.ink,
            onPrimary = colors.onInkFill,
            secondary = colors.link,
            background = colors.desk,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            surfaceVariant = colors.subtle,
            onSurfaceVariant = colors.ink2,
            outline = colors.line,
            error = colors.danger,
            onError = Color.White,
        )
    }

    CompositionLocalProvider(LocalHsocialColors provides colors) {
        MaterialTheme(
            colorScheme = materialScheme,
            content = content,
        )
    }
}

// MARK: - Surface & Glass Modifiers

@Composable
fun Modifier.surfaceCard(
    radius: Dp = 18.dp,
    padding: Dp = 14.dp,
): Modifier {
    val c = Theme.colors
    val shape = RoundedCornerShape(radius)
    return this
        .clip(shape)
        .background(c.card, shape)
        .border(0.5.dp, c.line, shape)
        .padding(padding)
}

@Composable
fun Modifier.glassShape(
    shape: Shape,
    border: Color? = null,
    borderWidth: Dp = 0.5.dp,
): Modifier {
    val c = Theme.colors
    val bg = if (c.isDark) c.raised.copy(alpha = 0.92f) else c.card.copy(alpha = 0.94f)
    return this
        .shadow(elevation = if (c.isDark) 4.dp else 6.dp, shape = shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.10f))
        .clip(shape)
        .background(bg, shape)
        .border(borderWidth, border ?: c.lineControl, shape)
}

@Composable
fun Modifier.glassCapsule(
    border: Color? = null,
    borderWidth: Dp = 0.5.dp,
): Modifier = glassShape(CircleShape, border, borderWidth)

@Composable
fun Modifier.glassRounded(
    radius: Dp,
    border: Color? = null,
    borderWidth: Dp = 0.5.dp,
): Modifier = glassShape(RoundedCornerShape(radius), border, borderWidth)

// MARK: - Button Styles（墨色主按钮 + 浅底按钮 + 白环次按钮 + 危险按钮 + 轻按钮）

@Composable
fun SolidPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    radius: Dp = 15.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = height),
        shape = RoundedCornerShape(radius),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.inkFill,
            contentColor = c.onInkFill,
            disabledContainerColor = c.inkFill.copy(alpha = 0.35f),
            disabledContentColor = c.onInkFill.copy(alpha = 0.65f),
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        content = content,
    )
}

@Composable
fun PrimaryTintButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    radius: Dp = 15.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = height),
        shape = RoundedCornerShape(radius),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.primaryFill,
            contentColor = c.primaryLabel,
            disabledContainerColor = c.primaryFill.copy(alpha = 0.5f),
            disabledContentColor = c.primaryLabel.copy(alpha = 0.4f),
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        content = content,
    )
}

@Composable
fun SecondaryRingButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    radius: Dp = 15.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = height),
        shape = RoundedCornerShape(radius),
        border = BorderStroke(0.5.dp, c.lineControl),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.card,
            contentColor = c.ink,
            disabledContainerColor = c.card.copy(alpha = 0.6f),
            disabledContentColor = c.faint,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        content = content,
    )
}

@Composable
fun DangerTintButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 46.dp,
    radius: Dp = 15.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    Button(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onClick()
        },
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = height),
        shape = RoundedCornerShape(radius),
        border = BorderStroke(0.5.dp, c.dangerBorder),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.dangerTint,
            contentColor = c.danger,
            disabledContainerColor = c.dangerTint.copy(alpha = 0.5f),
            disabledContentColor = c.danger.copy(alpha = 0.4f),
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        content = content,
    )
}

@Composable
fun QuietButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 34.dp,
    radius: Dp = 10.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Theme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = height),
        shape = RoundedCornerShape(radius),
        colors = ButtonDefaults.buttonColors(
            containerColor = c.subtle,
            contentColor = c.ink,
            disabledContainerColor = c.subtle.copy(alpha = 0.5f),
            disabledContentColor = c.faint,
        ),
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        content = content,
    )
}

// MARK: - Branded Micro-Components

object AgentMarks {
    fun drawableRes(agentId: String): Int? = when (agentId.lowercase(Locale.ROOT)) {
        "claude", "claude-code" -> R.drawable.agent_claude_code
        "antigravity", "agy" -> R.drawable.agent_antigravity
        "codex" -> R.drawable.agent_codex
        "kimi" -> R.drawable.agent_kimi
        "gemini" -> R.drawable.agent_gemini
        "opencode" -> R.drawable.agent_opencode
        "qwen" -> R.drawable.agent_qwen
        else -> null
    }

    fun chartColor(id: String, isDark: Boolean): Color = when (id.lowercase(Locale.ROOT)) {
        "codex" -> if (isDark) Color(0xFF338CED) else Color(0xFF257DE0)
        "claude-code", "claude" -> if (isDark) Color(0xFFE76624) else Color(0xFFF47230)
        "antigravity", "agy" -> if (isDark) Color(0xFF00A888) else Color(0xFF00B894)
        "kimi" -> if (isDark) Color(0xFFD28E05) else Color(0xFFF2A600)
        "gemini" -> if (isDark) Color(0xFFE24D8B) else Color(0xFFEE7FAC)
        "opencode" -> if (isDark) Color(0xFF0AAC23) else Color(0xFF008A17)
        "qwen" -> if (isDark) Color(0xFF9887EF) else Color(0xFF6A4CE2)
        else -> if (isDark) HsocialColors.Dark.faint else HsocialColors.Light.faint
    }

    val chartOrder = listOf("codex", "claude-code", "antigravity", "kimi", "gemini", "opencode", "qwen")
}

@Composable
fun AgentMark(
    agentId: String,
    size: Dp = 17.dp,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val res = AgentMarks.drawableRes(agentId)
    if (res != null) {
        Image(
            painter = painterResource(res),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size),
        )
    } else {
        val shape = RoundedCornerShape(size * 0.23f)
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .padding(size * 0.08f)
                .clip(shape)
                .background(c.attentionDot.copy(alpha = 0.14f), shape)
                .border(maxOf(1.dp, size * 0.07f), c.attentionDot, shape),
        ) {
            Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = null,
                tint = c.attentionDot,
                modifier = Modifier.size(size * 0.54f),
            )
        }
    }
}

@Composable
fun AgentDisc(
    agentId: String,
    size: Dp = 30.dp,
    waiting: Boolean = false,
    running: Boolean = false,
    failed: Boolean = false,
    cutoutColor: Color = Theme.colors.app,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Box(modifier = modifier.size(size)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(c.card, CircleShape)
                .border(0.5.dp, c.line, CircleShape),
        ) {
            AgentMark(agentId = agentId, size = size * 0.56f)
        }
        if (waiting) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(c.attentionDot, CircleShape)
                    .border(2.dp, cutoutColor, CircleShape),
            )
        } else if (failed) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 3.dp, y = (-3).dp)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(cutoutColor, CircleShape),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Error,
                    contentDescription = null,
                    tint = c.danger,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
        if (running && !waiting) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 5.dp, y = 3.dp)
                    .height(13.dp)
                    .clip(CircleShape)
                    .background(c.card, CircleShape)
                    .border(0.5.dp, c.line, CircleShape)
                    .padding(horizontal = 4.dp),
            ) {
                TypingDots(dotSize = 3.dp)
            }
        }
    }
}

@Composable
fun TypingDots(
    dotSize: Dp = 3.4.dp,
    color: Color = Theme.colors.orange,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        repeat(3) { i ->
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = 550,
                        delayMillis = i * 160,
                        easing = FastOutSlowInEasing,
                    ),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot_$i",
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .scale(0.82f + 0.26f * phase)
                    .alpha(0.28f + 0.72f * phase)
                    .clip(CircleShape)
                    .background(color),
            )
        }
    }
}

@Composable
fun HostGlyph(
    platform: String,
    size: Dp = 13.dp,
    tint: Color = Theme.colors.ink3,
    modifier: Modifier = Modifier,
) {
    val icon: ImageVector = when (platform.lowercase(Locale.ROOT)) {
        "darwin", "macos" -> Icons.Rounded.LaptopMac
        "win32", "windows" -> Icons.Rounded.DesktopWindows
        "linux" -> Icons.Rounded.Dns
        else -> Icons.Rounded.Computer
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}

@Composable
fun ComputerPill(
    name: String,
    platform: String,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .widthIn(max = 136.dp)
            .clip(CircleShape)
            .background(c.subtle, CircleShape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        HostGlyph(platform = platform, size = 11.dp, tint = c.ink3)
        Text(
            text = name,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = c.ink3,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    badgeCount: Int = 0,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .glassCapsule()
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = c.ink,
                modifier = Modifier.size(size * 0.44f),
            )
        }
        if (badgeCount > 0) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 5.dp, y = (-4).dp)
                    .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                    .clip(CircleShape)
                    .background(c.attentionDot, CircleShape)
                    .border(1.5.dp, c.app, CircleShape)
                    .padding(horizontal = 5.dp),
            ) {
                Text(
                    text = if (badgeCount > 99) "99+" else "$badgeCount",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
fun PairCodeDigits(
    code: String?,
    fontSize: TextUnit = 40.sp,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val valid = code?.takeIf { it.length == 6 }
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(c.subtle)
            .padding(vertical = 18.dp),
    ) {
        if (valid != null) {
            Text(
                text = valid.substring(0, 3),
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp,
                color = c.ink,
            )
            Text(
                text = valid.substring(3, 6),
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp,
                color = c.ink,
            )
        } else {
            Text(
                text = "---",
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = c.faint,
            )
            Text(
                text = "---",
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = c.faint,
            )
        }
    }
}

data class ToastMessage(
    val text: String,
    val isError: Boolean = false,
    val id: Long = System.nanoTime(),
)

@Composable
fun ToastBanner(
    toast: ToastMessage,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Surface(
        shape = CircleShape,
        color = c.raised,
        border = BorderStroke(0.5.dp, c.lineControl),
        shadowElevation = 8.dp,
        modifier = modifier,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = if (toast.isError) Icons.Rounded.Error else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = if (toast.isError) c.danger else c.ok,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = toast.text,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// MARK: - Format Helpers

object Format {
    private val dateCache = ConcurrentHashMap<String, Instant>()
    private val monthDayFormatter = DateTimeFormatter.ofPattern("M月d日", Locale.CHINA)
    private val monthDayTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)

    fun parseInstant(raw: String?): Instant? {
        if (raw.isNullOrBlank()) return null
        dateCache[raw]?.let { return it }
        val parsed = runCatching { Instant.parse(raw) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(raw).toInstant() }.getOrNull()
        if (parsed != null) {
            if (dateCache.size > 512) dateCache.clear()
            dateCache[raw] = parsed
        }
        return parsed
    }

    fun relative(raw: String?): String {
        val inst = parseInstant(raw) ?: return ""
        return relativeInstant(inst)
    }

    fun relativeInstant(instant: Instant): String {
        val sec = maxOf(0L, Instant.now().epochSecond - instant.epochSecond)
        return when {
            sec < 45 -> "刚刚"
            sec < 3600 -> "${sec / 60} 分钟前"
            sec < 86400 -> "${sec / 3600} 小时前"
            sec < 86400 * 7 -> "${sec / 86400} 天前"
            else -> instant.atZone(ZoneId.systemDefault()).format(monthDayFormatter)
        }
    }

    fun time(raw: String?): String {
        val inst = parseInstant(raw) ?: return "—"
        return inst.atZone(ZoneId.systemDefault()).format(monthDayTimeFormatter)
    }

    fun greeting(hostName: String? = null): String {
        if (!hostName.isNullOrBlank()) return "在 $hostName 上"
        val hour = ZonedDateTime.now().hour
        return when (hour) {
            in 5 until 12 -> "早上好"
            in 12 until 18 -> "下午好"
            in 18 until 23 -> "晚上好"
            else -> "夜深了"
        }
    }

    fun number(n: Double?): String {
        if (n == null) return "—"
        return when {
            n >= 100_000_000.0 -> String.format(Locale.US, "%.1f亿", n / 100_000_000.0)
            n >= 10_000.0 -> String.format(Locale.US, "%.1f万", n / 10_000.0)
            else -> n.toLong().toString()
        }
    }

    fun byteCount(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}

object PlatformNames {
    val map: Map<String, String> = mapOf(
        "xhs" to "小红书",
        "douyin" to "抖音",
        "tiktok" to "TikTok",
        "bilibili" to "B 站",
        "kuaishou" to "快手",
        "weibo" to "微博",
        "xianyu" to "闲鱼",
        "taobao" to "淘宝",
        "jd" to "京东",
        "x" to "X",
        "youtube" to "YouTube",
        "12306" to "12306",
        "jimeng" to "即梦",
        "maoyan" to "猫眼",
        "mteam" to "M-Team",
        "discord" to "Discord",
        "juejin" to "掘金",
        "zhihu" to "知乎",
        "qq" to "QQ",
        "all" to "全平台",
    )

    fun name(id: String): String = map[id] ?: id

    fun color(id: String, isDark: Boolean = false): Color = when (id) {
        "xhs" -> Color(0xFFFF2442)
        "douyin" -> if (isDark) Color(0xFFE5E5EA) else Color(0xFF1F1F1F)
        "bilibili" -> Color(0xFFFB7299)
        "weibo" -> Color(0xFFE6162D)
        "zhihu" -> Color(0xFF0066FF)
        "juejin" -> Color(0xFF1E80FF)
        "x" -> if (isDark) Color(0xFFE5E5EA) else Color(0xFF111111)
        "youtube" -> Color(0xFFFF0000)
        else -> Color(0xFFF2581B)
    }
}
