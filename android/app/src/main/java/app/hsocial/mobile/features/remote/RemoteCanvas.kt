package app.hsocial.mobile.features.remote

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * 遥控共享顶栏、接管条、键帽、空状态提示、文本输入栏与图像帧画布（1:1 复刻 iOS RemoteCanvas.swift）。
 */
@Composable
fun RemoteTopBar(
    title: String,
    subtitle: String,
    online: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val c = Theme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(Color(0xFF141416))
            .padding(horizontal = 8.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (online) c.online else c.faint))
                Text(subtitle, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun RemoteHoldBar(
    text: String,
    held: Boolean,
    busy: Boolean = false,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .background(c.attentionTint)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(c.attentionDot))
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = c.attentionText,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        PillButton(
            text = if (held) "交还" else "接管",
            solid = !held,
            enabled = !busy,
            onClick = onToggle,
        )
    }
}

@Composable
fun RemoteKey(
    label: String,
    active: Boolean = false,
    locked: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 38.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) c.inkFill else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = if (active) c.onInkFill else Color.White,
        )
        if (locked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .size(width = 14.dp, height = 2.5.dp)
                    .clip(CircleShape)
                    .background(c.orange),
            )
        }
    }
}

@Composable
fun RemoteModeMenu(
    mode: RemotePointerMode,
    onSelect: (RemotePointerMode) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .clickable { expanded = true }
                .padding(horizontal = 10.dp),
        ) {
            Icon(Icons.Rounded.TouchApp, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            Text(mode.label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            RemotePointerMode.entries.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label) },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}

@Composable
fun RemoteNotice(
    icon: ImageVector,
    title: String,
    detail: String? = null,
    actionTitle: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 24.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.ink3, modifier = Modifier.size(34.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, textAlign = TextAlign.Center)
        if (!detail.isNullOrBlank()) {
            Text(detail, fontSize = 13.5.sp, color = c.ink2, textAlign = TextAlign.Center, lineHeight = 19.sp)
        }
        if (actionTitle != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            SolidPrimaryButton(onClick = onAction, height = 42.dp) {
                Text(actionTitle)
            }
        }
    }
}

@Composable
fun RemoteTextBar(
    onSubmitText: (text: String, sendEnter: Boolean) -> Unit,
    onSendEnter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    var text by remember { mutableStateOf("") }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF1B1B1E))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (text.isEmpty()) {
                Text("输入要发送到电脑的文字…", fontSize = 14.sp, color = Color.White.copy(alpha = 0.45f))
            }
            BasicTextField(
                value = text,
                onValueChange = { next ->
                    if (next.endsWith("\n")) {
                        val trimmed = next.dropLast(1)
                        text = ""
                        if (trimmed.isNotEmpty()) onSubmitText(trimmed, true) else onSendEnter()
                    } else {
                        text = next
                    }
                },
                textStyle = TextStyle(fontSize = 14.sp, color = Color.White),
                cursorBrush = SolidColor(c.orange),
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        PillButton(
            text = "输入",
            solid = true,
            enabled = text.isNotEmpty(),
            onClick = {
                val payload = text.take(4000)
                text = ""
                onSubmitText(payload, false)
            },
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(onClick = onSendEnter),
        ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, contentDescription = "回车", tint = Color.White, modifier = Modifier.size(17.dp))
        }
    }
}

/**
 * 图像帧远程画布（用于 RemoteBrowserScreen）：支持 1x..6x 捏合缩放、平移、触控板/直接点按/滚动、点击波纹与 Minimap。
 */
@Composable
fun RemoteCanvas(
    bitmap: Bitmap?,
    contentWidth: Float,
    contentHeight: Float,
    mode: RemotePointerMode,
    enabled: Boolean,
    onClick: (x: Float, y: Float, button: String, clicks: Int) -> Unit,
    onScroll: (dx: Float, dy: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    var viewport by remember { mutableStateOf(RemoteViewport(content = Size(contentWidth.coerceAtLeast(1f), contentHeight.coerceAtLeast(1f)))) }
    var cursor by remember { mutableStateOf(Offset(contentWidth * 0.5f, contentHeight * 0.5f)) }
    var ripple by remember { mutableStateOf<Offset?>(null) }
    var minimapBright by remember { mutableStateOf(false) }

    LaunchedEffect(contentWidth, contentHeight) {
        if (contentWidth > 0f && contentHeight > 0f) {
            viewport = viewport.copy(content = Size(contentWidth, contentHeight)).clamped()
            cursor = Offset(cursor.x.coerceIn(0f, contentWidth), cursor.y.coerceIn(0f, contentHeight))
        }
    }

    LaunchedEffect(ripple) {
        if (ripple != null) {
            delay(350)
            ripple = null
        }
    }

    LaunchedEffect(minimapBright) {
        if (minimapBright) {
            delay(1500)
            minimapBright = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { sz ->
                viewport = viewport.copy(container = Size(sz.width.toFloat(), sz.height.toFloat())).clamped()
            }
            .pointerInput(mode, enabled, contentWidth, contentHeight) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onTap = { pos ->
                        val pt = if (mode == RemotePointerMode.Trackpad) cursor else viewport.remotePoint(pos)
                        if (pt != null) {
                            cursor = pt
                            ripple = viewport.screenPoint(pt)
                            onClick(pt.x, pt.y, "left", 1)
                        }
                    },
                    onDoubleTap = { pos ->
                        val pt = if (mode == RemotePointerMode.Trackpad) cursor else viewport.remotePoint(pos)
                        if (pt != null) {
                            cursor = pt
                            ripple = viewport.screenPoint(pt)
                            onClick(pt.x, pt.y, "left", 2)
                        }
                    },
                    onLongPress = { pos ->
                        val pt = if (mode == RemotePointerMode.Trackpad) cursor else viewport.remotePoint(pos)
                        if (pt != null) {
                            cursor = pt
                            ripple = viewport.screenPoint(pt)
                            onClick(pt.x, pt.y, "right", 1)
                        }
                    },
                )
            }
            .pointerInput(mode, enabled) {
                if (!enabled) return@pointerInput
                detectTransformGestures { centroid, pan, zoom, _ ->
                    if (kotlin.math.abs(zoom - 1f) > 0.02f) {
                        viewport = viewport.zoomed(zoom, centroid)
                        minimapBright = true
                    } else if (pan != Offset.Zero) {
                        when (mode) {
                            RemotePointerMode.Scroll -> onScroll(-pan.x, -pan.y)
                            RemotePointerMode.Trackpad -> {
                                val s = viewport.scale.coerceAtLeast(0.25f)
                                val next = Offset(
                                    (cursor.x + pan.x / s).coerceIn(0f, viewport.content.width),
                                    (cursor.y + pan.y / s).coerceIn(0f, viewport.content.height),
                                )
                                cursor = next
                                viewport = viewport.follow(next)
                            }
                            RemotePointerMode.Direct -> {
                                if (viewport.zoom > 1.01f) {
                                    viewport = viewport.panned(pan)
                                    minimapBright = true
                                } else {
                                    onScroll(-pan.x, -pan.y)
                                }
                            }
                        }
                    }
                }
            },
    ) {
        if (bitmap != null) {
            val f = viewport.frame
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "远程画面",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
            // 光标与点击波纹层
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (mode == RemotePointerMode.Trackpad) {
                    val sp = viewport.screenPoint(cursor)
                    drawCircle(color = Color.Black.copy(alpha = 0.5f), radius = 8.dp.toPx(), center = sp)
                    drawCircle(color = Color.White, radius = 6.dp.toPx(), center = sp)
                }
                ripple?.let { rp ->
                    drawCircle(
                        color = c.orange,
                        radius = 13.dp.toPx(),
                        center = rp,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
                // Minimap when zoomed
                if (viewport.zoom > 1.01f && f.width > 0f) {
                    val mw = 92.dp.toPx()
                    val ratio = (viewport.content.height / viewport.content.width.coerceAtLeast(1f)).coerceIn(0.4f, 1.3f)
                    val mh = (mw * ratio).coerceAtMost(120.dp.toPx())
                    val left = size.width - mw - 12.dp.toPx()
                    val top = size.height - mh - 12.dp.toPx()
                    val alpha = if (minimapBright) 0.92f else 0.35f
                    drawRect(color = Color.Black.copy(alpha = 0.65f * alpha), topLeft = Offset(left, top), size = Size(mw, mh))
                    val norm = viewport.visibleNormalizedRect
                    drawRect(
                        color = c.orange.copy(alpha = alpha),
                        topLeft = Offset(left + norm.left * mw, top + norm.top * mh),
                        size = Size(norm.width * mw, norm.height * mh),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
            }
            if (viewport.zoom > 1.01f) {
                Text(
                    text = String.format(Locale.US, "%.1f×", viewport.zoom),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}
