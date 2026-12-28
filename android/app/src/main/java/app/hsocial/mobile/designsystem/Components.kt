package app.hsocial.mobile.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.R
import java.util.Locale

// 管理、遥控和个人页共用的组件（1:1 复刻 iOS DesignSystem/Components.swift）

@Composable
fun IconTile(
    icon: ImageVector,
    color: Color,
    size: Dp = 38.dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.29f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(color.copy(alpha = 0.13f), shape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(size * 0.50f),
        )
    }
}

private data class McpBrand(val key: String, val color: Long, val glyph: String)

private val MCP_BRANDS = listOf(
    McpBrand("context7", 0xFF0F766E, "C7"),
    McpBrand("memory", 0xFF7C3AED, "MG"),
    McpBrand("sequential", 0xFF0284C7, "ST"),
    McpBrand("playwright", 0xFF15803D, "PW"),
    McpBrand("cloudflare", 0xFFF97316, "CF"),
    McpBrand("notion", 0xFF111827, "N"),
    McpBrand("linear", 0xFF4F46E5, "LN"),
    McpBrand("sentry", 0xFF5B21B6, "SE"),
    McpBrand("stripe", 0xFF635BFF, "S"),
    McpBrand("vercel", 0xFF09090B, "▲"),
    McpBrand("figma", 0xFF0F172A, "FG"),
    McpBrand("supabase", 0xFF059669, "SB"),
    McpBrand("chrome", 0xFF2563EB, "CR"),
    McpBrand("github", 0xFF18181B, "GH"),
)

@Composable
fun BrandTile(
    id: String,
    name: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val key = id.lowercase(Locale.ROOT)
    val platformDrawable: Int? = when (key) {
        "x" -> R.drawable.platform_x
        "tiktok" -> R.drawable.platform_tiktok
        "youtube" -> R.drawable.platform_youtube
        else -> null
    }
    val (bgColor, glyph) = when {
        key == "x" -> Color(0xFF111113) to ""
        key == "tiktok" -> Color(0xFF11131C) to ""
        key == "youtube" -> Color(0xFFE8231B) to ""
        PlatformNames.map.containsKey(key) -> {
            val col = if (key == "douyin") Color(0xFF11131C) else PlatformNames.color(key)
            col to PlatformNames.name(key).take(1)
        }
        else -> {
            val hit = MCP_BRANDS.firstOrNull {
                key.contains(it.key) || name.lowercase(Locale.ROOT).contains(it.key)
            }
            if (hit != null) Color(hit.color) to hit.glyph
            else Color(0xFF52525B) to name.take(1).uppercase(Locale.ROOT)
        }
    }

    val shape = RoundedCornerShape(size * 0.27f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgColor, shape)
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape),
    ) {
        if (platformDrawable != null) {
            Image(
                painter = painterResource(platformDrawable),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(size)
                    .padding(size * 0.25f),
            )
        } else {
            Text(
                text = glyph,
                fontSize = (size.value * if (glyph.length > 1) 0.34f else 0.42f).sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
        }
    }
}

enum class StatusChipTone { Good, Attention, Neutral }

@Composable
fun StatusChip(
    text: String,
    tone: StatusChipTone = StatusChipTone.Neutral,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val fg = when (tone) {
        StatusChipTone.Good -> c.successText
        StatusChipTone.Attention -> c.attentionText
        StatusChipTone.Neutral -> c.ink3
    }
    val bg = when (tone) {
        StatusChipTone.Good -> c.okTint
        StatusChipTone.Attention -> c.attentionTint
        StatusChipTone.Neutral -> c.subtle
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(11.dp),
            )
        }
        Text(
            text = text,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CardSection(
    title: String? = null,
    note: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Theme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        if (title != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                )
                Spacer(Modifier.weight(1f))
                if (trailing != null) trailing()
            }
        }
        val shape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(c.card, shape)
                .border(0.5.dp, c.lineSubtle, shape),
            content = content,
        )
        if (!note.isNullOrBlank()) {
            Text(
                text = note,
                fontSize = 12.5.sp,
                color = c.ink3,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
fun CardRow(
    title: String,
    detail: String? = null,
    chip: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    lead: (@Composable () -> Unit)? = null,
    trail: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = Theme.colors
    val rowMod = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = rowMod
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (lead != null) lead()
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    fontSize = 12.5.sp,
                    color = c.ink3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (chip != null) chip()
        }
        if (trail != null) trail()
    }
}

@Composable
fun RowDivider(inset: Dp = 66.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = inset),
        thickness = 0.5.dp,
        color = Theme.colors.lineSubtle,
    )
}

@Composable
fun Chevron(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = Theme.colors.faint,
        modifier = modifier.size(18.dp),
    )
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    solid: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (solid) c.inkFill else c.subtle,
            contentColor = if (solid) c.onInkFill else c.ink,
            disabledContainerColor = (if (solid) c.inkFill else c.subtle).copy(alpha = 0.4f),
            disabledContentColor = (if (solid) c.onInkFill else c.ink).copy(alpha = 0.4f),
        ),
        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 32.dp)
            .height(34.dp)
            .alpha(if (enabled) 1f else 0.5f),
    ) {
        Text(
            text = text,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun <T> FilterTabs(
    selection: T,
    items: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
) {
    val c = Theme.colors
    val haptic = LocalHapticFeedback.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding),
    ) {
        items.forEach { (value, title) ->
            val on = value == selection
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(if (on) c.inkFill else c.card, CircleShape)
                    .border(
                        width = if (on) 0.dp else 0.5.dp,
                        color = if (on) Color.Transparent else c.line,
                        shape = CircleShape,
                    )
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(value)
                    }
                    .semantics { selected = on }
                    .padding(horizontal = 15.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 14.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (on) c.onInkFill else c.ink2,
                )
            }
        }
    }
}
