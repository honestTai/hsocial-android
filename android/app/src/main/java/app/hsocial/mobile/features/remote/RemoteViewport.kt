package app.hsocial.mobile.features.remote

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class RemotePointerMode(val label: String) {
    Trackpad("触控板"),
    Direct("直接点按"),
    Scroll("滚动"),
}

/**
 * 远程画面视口几何计算（1:1 复刻 iOS DesktopCanvas / RemoteCanvas 的 RemoteViewport）：
 * 负责等比适配、1x..6x 缩放、边界钳制、触控板光标跟随和坐标双向映射。
 */
data class RemoteViewport(
    val container: Size = Size.Zero,
    val content: Size = Size(1280f, 800f),
    val zoom: Float = 1f,
    val pan: Offset = Offset.Zero,
) {
    val fittedSize: Size
        get() {
            if (container.width <= 0f || container.height <= 0f || content.width <= 0f || content.height <= 0f) {
                return Size.Zero
            }
            val scale = min(container.width / content.width, container.height / content.height)
            return Size(content.width * scale, content.height * scale)
        }

    val scaledSize: Size
        get() = Size(fittedSize.width * zoom, fittedSize.height * zoom)

    val frame: Rect
        get() {
            val s = scaledSize
            val left = (container.width - s.width) * 0.5f + pan.x
            val top = (container.height - s.height) * 0.5f + pan.y
            return Rect(left, top, left + s.width, top + s.height)
        }

    val scale: Float
        get() = if (content.width > 0f) scaledSize.width / content.width else 1f

    fun clamped(): RemoteViewport {
        val z = zoom.coerceIn(1f, 6f)
        val fit = fittedSize
        val sw = fit.width * z
        val sh = fit.height * z
        val maxX = max(0f, (sw - container.width) * 0.5f)
        val maxY = max(0f, (sh - container.height) * 0.5f)
        return copy(
            zoom = z,
            pan = Offset(
                x = pan.x.coerceIn(-maxX, maxX),
                y = pan.y.coerceIn(-maxY, maxY),
            ),
        )
    }

    /** 屏幕坐标转远程内容坐标；点击黑边（letterbox）返回 null。 */
    fun remotePoint(screenPoint: Offset): Offset? {
        val f = frame
        if (f.width <= 0f || f.height <= 0f) return null
        if (screenPoint.x < f.left || screenPoint.x > f.right || screenPoint.y < f.top || screenPoint.y > f.bottom) {
            return null
        }
        val rx = ((screenPoint.x - f.left) / f.width) * content.width
        val ry = ((screenPoint.y - f.top) / f.height) * content.height
        return Offset(rx.coerceIn(0f, content.width), ry.coerceIn(0f, content.height))
    }

    /** 远程内容坐标转屏幕坐标。 */
    fun screenPoint(remotePoint: Offset): Offset {
        val f = frame
        val sx = f.left + (remotePoint.x / max(content.width, 1f)) * f.width
        val sy = f.top + (remotePoint.y / max(content.height, 1f)) * f.height
        return Offset(sx, sy)
    }

    fun normalized(remotePoint: Offset): Offset = Offset(
        x = (remotePoint.x / max(content.width, 1f)).coerceIn(0f, 1f),
        y = (remotePoint.y / max(content.height, 1f)).coerceIn(0f, 1f),
    )

    fun zoomed(factor: Float, focusScreen: Offset): RemoteViewport {
        val nextZoom = (zoom * factor).coerceIn(1f, 6f)
        if (abs(nextZoom - zoom) < 0.001f) return this
        val ratio = nextZoom / zoom
        val center = Offset(container.width * 0.5f, container.height * 0.5f)
        val dx = focusScreen.x - center.x - pan.x
        val dy = focusScreen.y - center.y - pan.y
        val nextPan = Offset(
            x = pan.x - dx * (ratio - 1f),
            y = pan.y - dy * (ratio - 1f),
        )
        return copy(zoom = nextZoom, pan = nextPan).clamped()
    }

    fun panned(delta: Offset): RemoteViewport = copy(pan = pan + delta).clamped()

    /** 触控板光标靠近边缘时自动微调视口跟随。 */
    fun follow(remoteCursor: Offset, marginPx: Float = 36f): RemoteViewport {
        if (zoom <= 1.01f) return this
        val sp = screenPoint(remoteCursor)
        var dx = 0f
        var dy = 0f
        if (sp.x < marginPx) dx = marginPx - sp.x
        else if (sp.x > container.width - marginPx) dx = (container.width - marginPx) - sp.x
        if (sp.y < marginPx) dy = marginPx - sp.y
        else if (sp.y > container.height - marginPx) dy = (container.height - marginPx) - sp.y
        if (dx == 0f && dy == 0f) return this
        return panned(Offset(dx, dy))
    }

    /** Minimap 中当前可视区域相对完整画面的归一化矩形。 */
    val visibleNormalizedRect: Rect
        get() {
            val f = frame
            if (f.width <= 0f || f.height <= 0f) return Rect(0f, 0f, 1f, 1f)
            val l = ((0f - f.left) / f.width).coerceIn(0f, 1f)
            val t = ((0f - f.top) / f.height).coerceIn(0f, 1f)
            val r = ((container.width - f.left) / f.width).coerceIn(0f, 1f)
            val b = ((container.height - f.top) / f.height).coerceIn(0f, 1f)
            return Rect(l, t, max(l, r), max(t, b))
        }
}

/** 连续点击计数（400ms & 28px 阈值，识别单击/双击/三击）。 */
class ClickCounter(
    private val timeoutMs: Long = 400L,
    private val maxDistancePx: Float = 28f,
) {
    private var lastAtMs: Long = 0L
    private var lastPos: Offset = Offset.Zero
    private var clicks: Int = 0

    fun register(pos: Offset, nowMs: Long = System.currentTimeMillis()): Int {
        val dist = hypot(pos.x - lastPos.x, pos.y - lastPos.y)
        clicks = if (nowMs - lastAtMs <= timeoutMs && dist <= maxDistancePx) {
            min(3, clicks + 1)
        } else {
            1
        }
        lastAtMs = nowMs
        lastPos = pos
        return clicks
    }
}
