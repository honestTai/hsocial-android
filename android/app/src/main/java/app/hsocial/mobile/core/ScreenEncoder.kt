package app.hsocial.mobile.core

import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.os.*
import android.view.Surface
import java.nio.ByteBuffer

internal class AckWindow {
    private val sent = linkedMapOf<UInt, Long>()
    private var seq = 0u
    private var changed = 0L
    val full
        get() = sent.size >= 5

    fun reset() {
        sent.clear()
    }

    fun recoverIfStalled(now: Long): Boolean {
        if (!full || now - sent.values.last() < 2000) return false
        reset()
        return true
    }

    fun next(now: Long): UInt {
        check(!full)
        seq++
        sent[seq] = now
        return seq
    }

    fun ack(value: UInt, now: Long, bitrate: Int, top: Int): Int {
        val delay = now - (sent[value] ?: return bitrate)
        val iterator = sent.keys.iterator()
        while (iterator.hasNext()) {
            val key = iterator.next()
            iterator.remove()
            if (key == value) break
        }
        val next =
            when {
                delay > 400 && now - changed > 1000 -> maxOf(600000, bitrate * 7 / 10)
                delay < 150 && now - changed > 3000 -> minOf(top, bitrate * 12 / 10)
                else -> bitrate
            }
        if (next != bitrate) changed = now
        return next
    }
}

/**
 * A projection owns one virtual display. Reconfiguration swaps its surface without reusing user
 * consent.
 */
class ScreenEncoder(
    private val projection: MediaProjection,
    private var width: Int,
    private var height: Int,
    private val density: Int,
    private val onError: () -> Unit,
) : ScreenEncoding {
    data class Limits(val size: Int, val bitrate: Int)

    companion object {
        fun limits(quality: String?) =
            when (quality) {
                "sharp" -> Limits(1920, 12000000)
                "smooth" -> Limits(1080, 1800000)
                else -> Limits(1600, 6000000)
            }

        /** 按 16 像素对齐编码宽高，兼容各厂商硬件 AVC 编码器（最小 16×16）。 */
        fun alignedDimensions(width: Int, height: Int, maxSide: Int): Pair<Int, Int> {
            val safeW = maxOf(16, width)
            val safeH = maxOf(16, height)
            val scale = minOf(1.0, maxSide.toDouble() / maxOf(safeW, safeH))
            val alignedW = maxOf(16, (safeW * scale).toInt() and -16)
            val alignedH = maxOf(16, (safeH * scale).toInt() and -16)
            return alignedW to alignedH
        }
    }

    private val thread = HandlerThread("hsocial-avc").apply { start() }
    private val handler = Handler(thread.looper)
    private var display: VirtualDisplay? = null
    private var codec: MediaCodec? = null
    private var surface: Surface? = null
    private var send: ((ByteArray) -> Unit)? = null
    private var preset = limits(null)
    private var bitrate = preset.bitrate
    private val window = AckWindow()
    private var needKey = true
    private var config = byteArrayOf()
    private var w = 0
    private var h = 0
    private var stalledWindows = 0
    private val checkWindow = Runnable {
        if (send != null && window.recoverIfStalled(SystemClock.elapsedRealtime())) {
            // A desktop viewer may disappear while the encrypted connection stays healthy.
            needKey = true
            if (++stalledWindows >= 3) onError()
            else runCatching { requestKey() }.onFailure { onError() }
        }
    }

    private fun execute(work: () -> Unit) {
        handler.post {
            try {
                work()
            } catch (_: Exception) {
                onError()
            }
        }
    }

    override fun start(quality: String?, send: (ByteArray) -> Unit) = execute {
        this.send = send
        preset = limits(quality)
        configure()
    }

    fun resize(width: Int, height: Int) = execute {
        if (width > 0 && height > 0 && (this.width != width || this.height != height)) {
            this.width = width
            this.height = height
            if (send != null) configure()
        }
    }

    private fun detach() {
        handler.removeCallbacks(checkWindow)
        stalledWindows = 0
        runCatching { display?.surface = null }
        runCatching { codec?.release() }
        codec = null
        runCatching { surface?.release() }
        surface = null
        window.reset()
        needKey = true
        config = byteArrayOf()
    }

    override fun stop() = execute {
        send = null
        detach()
    }

    fun release() = execute {
        send = null
        detach()
        runCatching { display?.release() }
        display = null
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
    }

    private fun requestKey() {
        codec?.setParameters(
            Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }
        )
    }

    override fun handle(op: String, seq: UInt, quality: String?) = execute {
        when (op) {
            "ack" -> {
                val wasFull = window.full
                val next = window.ack(seq, SystemClock.elapsedRealtime(), bitrate, preset.bitrate)
                if (wasFull && !window.full) {
                    handler.removeCallbacks(checkWindow)
                    stalledWindows = 0
                }
                if (next != bitrate) {
                    bitrate = next
                    codec?.setParameters(
                        Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, next) }
                    )
                }
                if (needKey && !window.full) requestKey()
            }
            "keyframe" -> {
                handler.removeCallbacks(checkWindow)
                stalledWindows = 0
                window.reset()
                needKey = true
                requestKey()
            }
            "configure" ->
                if (quality != null && limits(quality) != preset && send != null) {
                    preset = limits(quality)
                    configure()
                }
        }
    }

    private fun configure(fallback: Boolean = false) {
        detach()
        val effectiveLimits = if (fallback) Limits(1280, 2000000) else preset
        val (alignedW, alignedH) = alignedDimensions(width, height, effectiveLimits.size)
        w = alignedW
        h = alignedH
        bitrate = effectiveLimits.bitrate
        val format =
            MediaFormat.createVideoFormat("video/avc", w, h).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 250000)
                if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
            }
        val encoder = MediaCodec.createEncoderByType("video/avc")
        codec = encoder
        try {
            encoder.setCallback(callback, handler)
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = encoder.createInputSurface()
            encoder.start()
        } catch (e: Exception) {
            if (!fallback) {
                configure(fallback = true)
                return
            }
            throw e
        }
        val existing = display
        if (existing == null)
            display =
                checkNotNull(projection.createVirtualDisplay(
                    "hsocial",
                    w,
                    h,
                    density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    surface,
                    null,
                    handler,
                ))
        else {
            existing.resize(w, h, density)
            existing.surface = surface
        }
        send?.invoke(
            byteArrayOf(2) +
                """{"type":"info","display":1,"width":$width,"height":$height,"displays":[],"rotation":0}"""
                    .encodeToByteArray()
        )
    }

    private fun ByteBuffer.bytes() = ByteArray(remaining()).also { get(it) }

    private fun configuration(units: List<ByteArray>) {
        val sps = units.firstOrNull { (it[0].toInt() and 31) == 7 } ?: return
        val pps = units.firstOrNull { (it[0].toInt() and 31) == 8 } ?: return
        config = Avc.config(sps, pps)
    }

    private val callback =
        object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(c: MediaCodec, index: Int) = Unit

            override fun onError(c: MediaCodec, e: MediaCodec.CodecException) {
                if (codec === c) onError.invoke()
            }

            override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) {
                if (codec !== c) return
                try {
                    configuration(
                        listOf("csd-0", "csd-1").flatMap {
                            f.getByteBuffer(it)?.let { b -> Avc.units(b.bytes()) }.orEmpty()
                        }
                    )
                } catch (_: Exception) {
                    onError.invoke()
                }
            }

            override fun onOutputBufferAvailable(
                c: MediaCodec,
                index: Int,
                info: MediaCodec.BufferInfo,
            ) {
                if (codec !== c) return
                try {
                    if (info.size == 0) return
                    val units = Avc.units(c.getOutputBuffer(index)!!.bytes())
                    configuration(units)
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) return
                    val key = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                    // A dropped reference frame invalidates following deltas until the next IDR.
                    if (window.full) {
                        needKey = true
                        return
                    }
                    if ((needKey && !key) || config.isEmpty()) {
                        requestKey()
                        return
                    }
                    needKey = false
                    val seq = window.next(SystemClock.elapsedRealtime())
                    if (window.full) handler.postDelayed(checkWindow, 2000)
                    send?.invoke(
                        DesktopVideoPacket(
                                key,
                                seq,
                                w,
                                h,
                                if (key) config else byteArrayOf(),
                                Avc.avcc(units),
                            )
                            .encode()
                    )
                } catch (_: Exception) {
                    onError.invoke()
                } finally {
                    runCatching { c.releaseOutputBuffer(index, false) }.onFailure { onError.invoke() }
                }
            }
        }
}
