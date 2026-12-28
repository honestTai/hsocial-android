package app.hsocial.mobile.features.remote

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.RemoteDesktopStream
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * H.264 远程桌面低延迟视频画布（与 iOS DesktopCanvas.swift 保持一致）：
 * - 使用 TextureView 绑定 RemoteDesktopStream MediaCodec 硬解码 Surface，严格按 RemoteViewport 等比显示与 1x..6x 缩放平移；
 * - 统一手势状态机：单指轻点左键（支持单/双/三击）、双指轻点右键、长按不动松手右键、长按移动左键拖拽、双指捏合缩放、双指滚轮滚动、触控板光标加速度与边缘视口跟随；
 * - 暴露当前帧截图能力，避免 SurfaceView 裁切或 PixelCopy 机型差异。
 */
@Composable
fun DesktopCanvas(
    stream: RemoteDesktopStream,
    mode: RemotePointerMode,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onRegisterSnapshotProvider: ((() -> Bitmap?)?) -> Unit = {},
) {
    val c = Theme.colors
    val density = LocalDensity.current
    val streamState by stream.state.collectAsState()
    val contentSize = if (streamState.size.width > 0f && streamState.size.height > 0f) {
        streamState.size
    } else {
        Size(1920f, 1080f)
    }

    var viewport by remember { mutableStateOf(RemoteViewport(content = contentSize)) }
    var cursor by remember { mutableStateOf(Offset(contentSize.width * 0.5f, contentSize.height * 0.5f)) }
    var cursorPlaced by remember { mutableStateOf(false) }
    var ripple by remember { mutableStateOf<Offset?>(null) }
    val clickCounter = remember { ClickCounter() }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var activeSurface by remember { mutableStateOf<Surface?>(null) }

    val latestMode by rememberUpdatedState(mode)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestViewport by rememberUpdatedState(viewport)
    val latestCursor by rememberUpdatedState(cursor)

    LaunchedEffect(contentSize) {
        val changed = viewport.content != contentSize
        viewport = viewport.copy(content = contentSize).clamped()
        if (changed && !cursorPlaced) {
            cursor = Offset(contentSize.width * 0.5f, contentSize.height * 0.5f)
        } else {
            cursor = Offset(
                cursor.x.coerceIn(0f, contentSize.width),
                cursor.y.coerceIn(0f, contentSize.height),
            )
        }
    }

    DisposableEffect(stream) {
        stream.onCursor = { pt ->
            cursorPlaced = true
            cursor = pt
        }
        onRegisterSnapshotProvider {
            textureViewRef?.takeIf { it.isAvailable }?.bitmap
        }
        onDispose {
            onRegisterSnapshotProvider(null)
            stream.onCursor = null
            stream.attachSurface(null)
            activeSurface?.release()
            activeSurface = null
        }
    }

    LaunchedEffect(ripple) {
        if (ripple != null) {
            delay(350)
            ripple = null
        }
    }

    fun sendMove(remotePt: Offset) {
        val norm = latestViewport.normalized(remotePt)
        stream.input(
            listOf(
                JSONValue.Object(
                    mapOf(
                        "t" to "move".json,
                        "x" to JSONValue.Number(norm.x.toDouble()),
                        "y" to JSONValue.Number(norm.y.toDouble()),
                    ),
                ),
            ),
        )
    }

    fun sendButton(down: Boolean, remotePt: Offset, button: Int, clicks: Int = 1) {
        val norm = latestViewport.normalized(remotePt)
        val x = JSONValue.Number(norm.x.toDouble())
        val y = JSONValue.Number(norm.y.toDouble())
        stream.input(
            listOf(
                JSONValue.Object(mapOf("t" to "move".json, "x" to x, "y" to y)),
                JSONValue.Object(
                    mapOf(
                        "t" to (if (down) "down" else "up").json,
                        "x" to x,
                        "y" to y,
                        "button" to JSONValue.Number(button),
                        "clicks" to JSONValue.Number(clicks),
                    ),
                ),
            ),
        )
    }

    fun sendClick(remotePt: Offset, button: Int, clicks: Int) {
        val norm = latestViewport.normalized(remotePt)
        val x = JSONValue.Number(norm.x.toDouble())
        val y = JSONValue.Number(norm.y.toDouble())
        val btn = JSONValue.Number(button)
        val cnt = JSONValue.Number(clicks)
        stream.input(
            listOf(
                JSONValue.Object(mapOf("t" to "move".json, "x" to x, "y" to y)),
                JSONValue.Object(mapOf("t" to "down".json, "x" to x, "y" to y, "button" to btn, "clicks" to cnt)),
                JSONValue.Object(mapOf("t" to "up".json, "x" to x, "y" to y, "button" to btn, "clicks" to cnt)),
            ),
        )
    }

    fun sendWheel(dx: Float, dy: Float) {
        val k = 1f / latestViewport.scale.coerceAtLeast(0.2f)
        val scaledDx = (-dx * k).toDouble().coerceIn(-1600.0, 1600.0)
        val scaledDy = (-dy * k).toDouble().coerceIn(-1600.0, 1600.0)
        stream.input(
            listOf(
                JSONValue.Object(
                    mapOf(
                        "t" to "wheel".json,
                        "dx" to JSONValue.Number(scaledDx),
                        "dy" to JSONValue.Number(scaledDy),
                    ),
                ),
            ),
        )
    }

    fun resolveTarget(screenPos: Offset): Offset? =
        if (latestMode == RemotePointerMode.Trackpad) latestCursor else latestViewport.remotePoint(screenPos)

    fun moveTrackpadCursor(delta: Offset, speedPxPerSec: Float) {
        val vp = latestViewport
        val gain = (1f + (speedPxPerSec / 900f).coerceAtMost(1.6f)) / vp.scale.coerceAtLeast(0.25f)
        val next = Offset(
            (latestCursor.x + delta.x * gain).coerceIn(0f, vp.content.width),
            (latestCursor.y + delta.y * gain).coerceIn(0f, vp.content.height),
        )
        cursorPlaced = true
        cursor = next
        viewport = vp.follow(next)
        sendMove(next)
    }

    val touchSlopPx = with(density) { 8.dp.toPx() }
    val dragThresholdPx = with(density) { 6.dp.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clipToBounds()
            .alpha(if (enabled) 1f else 0.35f)
            .onSizeChanged { sz ->
                val nextVp = viewport.copy(container = Size(sz.width.toFloat(), sz.height.toFloat())).clamped()
                viewport = if (latestMode == RemotePointerMode.Trackpad) nextVp.follow(latestCursor) else nextVp
            }
            .pointerInput(stream) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    if (!latestEnabled) return@awaitEachGesture

                    val downTime = firstDown.uptimeMillis
                    val downPos = firstDown.position
                    var lastPos = downPos
                    var lastTime = downTime
                    var maxPointers = 1
                    var moved = false
                    var longPressed = false
                    var holdDragging = false
                    var holdStartPos = downPos
                    var pinching = false
                    var twoFingerScrolled = false
                    var cumulativeZoom = 1f

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val active = event.changes.filter { it.pressed }
                        val now = event.changes.firstOrNull()?.uptimeMillis ?: lastTime
                        if (active.size > maxPointers) maxPointers = active.size

                        // 检查是否达到长按阈值（单指 350ms 未显著移动）
                        if (!moved && !longPressed && maxPointers == 1 && active.size == 1 && now - downTime >= 350L) {
                            val pt = resolveTarget(active[0].position)
                            if (pt != null) {
                                longPressed = true
                                cursorPlaced = true
                                cursor = pt
                                holdStartPos = active[0].position
                            }
                        }

                        if (active.isEmpty()) {
                            // 全部手指抬起：处理单指轻点、双指轻点、长按右键或长按拖拽松手
                            if (holdDragging) {
                                sendButton(down = false, remotePt = latestCursor, button = 0)
                            } else if (longPressed) {
                                val pt = latestCursor
                                ripple = latestViewport.screenPoint(pt)
                                sendClick(pt, button = 1, clicks = 1)
                            } else if (!moved && !pinching && !twoFingerScrolled) {
                                if (maxPointers >= 2) {
                                    // 双指轻点 -> 右键（与 iOS rightTapped 一致）
                                    val pt = resolveTarget(downPos)
                                    if (pt != null) {
                                        cursorPlaced = true
                                        cursor = pt
                                        ripple = latestViewport.screenPoint(pt)
                                        sendClick(pt, button = 1, clicks = 1)
                                    }
                                } else {
                                    // 单指轻点 -> 左键（单击/双击/三击）
                                    val pt = resolveTarget(downPos)
                                    if (pt != null) {
                                        cursorPlaced = true
                                        cursor = pt
                                        val sp = latestViewport.screenPoint(pt)
                                        ripple = sp
                                        val clicks = clickCounter.register(sp)
                                        sendClick(pt, button = 0, clicks = clicks)
                                    }
                                }
                            }
                            break
                        }

                        if (active.size >= 2) {
                            // 多指手势：捏合缩放或双指滚轮
                            if (holdDragging) {
                                sendButton(down = false, remotePt = latestCursor, button = 0)
                                holdDragging = false
                            }
                            longPressed = false
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            if (panChange.getDistance() > 2f || abs(zoomChange - 1f) > 0.01f) {
                                moved = true
                            }
                            if (!pinching) {
                                cumulativeZoom *= zoomChange
                                if (abs(cumulativeZoom - 1f) > 0.09f) {
                                    pinching = true
                                }
                            }
                            if (pinching) {
                                if (abs(zoomChange - 1f) > 0.002f && centroid != Offset.Unspecified) {
                                    viewport = latestViewport.zoomed(zoomChange, centroid)
                                }
                            } else if (panChange != Offset.Zero) {
                                twoFingerScrolled = true
                                sendWheel(panChange.x, panChange.y)
                            }
                            event.changes.forEach { it.consume() }
                        } else {
                            // 单指移动
                            val change = active[0]
                            val pos = change.position
                            val delta = pos - lastPos
                            val dtSec = ((now - lastTime).coerceAtLeast(1L)) / 1000f
                            val distFromDown = hypot(pos.x - downPos.x, pos.y - downPos.y)

                            if (longPressed) {
                                if (!holdDragging && hypot(pos.x - holdStartPos.x, pos.y - holdStartPos.y) > dragThresholdPx) {
                                    holdDragging = true
                                    moved = true
                                    sendButton(down = true, remotePt = latestCursor, button = 0)
                                }
                                if (holdDragging && delta != Offset.Zero) {
                                    val nextPt = if (latestMode == RemotePointerMode.Trackpad) {
                                        val s = latestViewport.scale.coerceAtLeast(0.25f)
                                        Offset(
                                            (latestCursor.x + delta.x / s).coerceIn(0f, latestViewport.content.width),
                                            (latestCursor.y + delta.y / s).coerceIn(0f, latestViewport.content.height),
                                        )
                                    } else {
                                        val f = latestViewport.frame
                                        if (f.width > 0f && f.height > 0f) {
                                            Offset(
                                                (((pos.x - f.left) / f.width) * latestViewport.content.width).coerceIn(0f, latestViewport.content.width),
                                                (((pos.y - f.top) / f.height) * latestViewport.content.height).coerceIn(0f, latestViewport.content.height),
                                            )
                                        } else {
                                            latestCursor
                                        }
                                    }
                                    cursor = nextPt
                                    sendMove(nextPt)
                                }
                                change.consume()
                            } else if (!pinching && !twoFingerScrolled) {
                                if (!moved && distFromDown > touchSlopPx) {
                                    moved = true
                                }
                                if (moved && delta != Offset.Zero) {
                                    when (latestMode) {
                                        RemotePointerMode.Trackpad -> {
                                            val speed = delta.getDistance() / dtSec
                                            moveTrackpadCursor(delta, speed)
                                        }
                                        RemotePointerMode.Direct -> {
                                            if (latestViewport.zoom > 1.01f) {
                                                viewport = latestViewport.panned(delta)
                                            } else {
                                                latestViewport.remotePoint(pos)?.let { pt ->
                                                    cursor = pt
                                                    sendMove(pt)
                                                }
                                                sendWheel(delta.x, delta.y)
                                            }
                                        }
                                        RemotePointerMode.Scroll -> {
                                            sendWheel(delta.x, delta.y)
                                        }
                                    }
                                    change.consume()
                                }
                            } else if (twoFingerScrolled && delta != Offset.Zero) {
                                // 双指滚动抬起一根手指后继续滚动，避免突然跳变移动光标（与 iOS 一致）
                                sendWheel(delta.x, delta.y)
                                change.consume()
                            }

                            lastPos = pos
                            lastTime = now
                        }
                    }
                }
            },
    ) {
        val f = viewport.frame
        val videoModifier = if (f.width > 1f && f.height > 1f) {
            with(density) {
                Modifier
                    .offset { IntOffset(f.left.roundToInt(), f.top.roundToInt()) }
                    .size(width = f.width.toDp(), height = f.height.toDp())
            }
        } else {
            Modifier.fillMaxSize()
        }

        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    textureViewRef = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            activeSurface?.release()
                            val surface = Surface(st)
                            activeSurface = surface
                            stream.attachSurface(surface)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            stream.attachSurface(null)
                            activeSurface?.release()
                            activeSurface = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = videoModifier,
        )

        // 触控板箭头光标与点击波纹层
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (enabled && mode == RemotePointerMode.Trackpad) {
                val sp = viewport.screenPoint(cursor)
                val s = 1.dp.toPx()
                val pointerPath = Path().apply {
                    moveTo(sp.x, sp.y)
                    lineTo(sp.x, sp.y + 18f * s)
                    lineTo(sp.x + 4.5f * s, sp.y + 13.8f * s)
                    lineTo(sp.x + 8.5f * s, sp.y + 20.5f * s)
                    lineTo(sp.x + 11.2f * s, sp.y + 19.2f * s)
                    lineTo(sp.x + 7.2f * s, sp.y + 12.6f * s)
                    lineTo(sp.x + 13f * s, sp.y + 12.6f * s)
                    close()
                }
                drawPath(pointerPath, color = Color.Black.copy(alpha = 0.72f), style = Stroke(width = 2.6.dp.toPx()))
                drawPath(pointerPath, color = Color.White, style = Fill)
            }
            ripple?.let { rp ->
                drawCircle(color = c.orange, radius = 13.dp.toPx(), center = rp, style = Stroke(width = 2.dp.toPx()))
            }
        }

        // 放大倍率指示胶囊（点击一键复位 1x）
        if (viewport.zoom > 1.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .clickable { viewport = viewport.copy(zoom = 1f, pan = Offset.Zero).clamped() }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f× · 重置", viewport.zoom),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    color = Color.White,
                )
            }
        }
    }
}
