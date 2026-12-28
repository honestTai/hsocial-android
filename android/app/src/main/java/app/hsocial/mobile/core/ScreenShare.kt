package app.hsocial.mobile.core

import android.content.Context
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.store.*
import kotlinx.coroutines.*

interface ScreenEncoding {
    fun start(quality: String?, send: (ByteArray) -> Unit)

    fun stop()

    fun handle(op: String, seq: UInt, quality: String?)
}

class ScreenShareLink(
    host: KnownHost,
    identity: DeviceIdentity,
    private val encoder: ScreenEncoding,
    context: Context? = null,
    private val onEnd: (String) -> Unit,
) {
    val connection = HostConnection(host, identity, purpose = "screen", context = context)
    private val name = host.name
    private val scope = CoroutineScope(SupervisorJob() + uiDispatcher)
    private var stream: HostStream? = null
    private var watched = false
    private var ended = false

    fun start(patience: Double = 30.0) {
        connection.onConnected = { share() }
        connection.start()
        scope.launch {
            var idle = 0
            while (isActive) {
                delay(1000)
                (connection.state as? ConnectionState.Closing)?.let {
                    end(it.message)
                    return@launch
                }
                idle = if (watched) 0 else idle + 1
                if (idle >= patience) end("连不上「$name」，或它没有打开画面。请确认电脑上的 hsocial 已打开。")
            }
        }
    }

    fun stop() {
        if (ended) return
        ended = true
        scope.cancel()
        stream?.close()
        stream = null
        connection.suspend()
    }

    private fun end(message: String) {
        if (!ended) {
            stop()
            onEnd(message)
        }
    }

    private fun share() {
        val opened =
            connection.openStream(::receive) {
                watched = false
                stream = null
                encoder.stop()
            } ?: return
        stream = opened
        scope.launch {
            try {
                connection.callRaw(
                    "screen.share",
                    mapOf(
                        "streamId" to JSONValue.Number(opened.id.toLong()),
                        "expectedHostId" to connection.host.hostId.json,
                    ),
                )
            } catch (e: RemoteError) {
                if (stream === opened && e.code in setOf("restricted", "unsupported", "METHOD_NOT_FOUND", "unknown_method"))
                    end("「$name」不能接收投屏，请先更新电脑上的 hsocial。")
            }
        }
    }

    private fun receive(bytes: ByteArray) {
        val m = runCatching { JSONValue.decodeFromByteArray(bytes) }.getOrNull() ?: return
        val quality = m["quality"]?.string
        when (val op = m["op"]?.string ?: return) {
            "start" -> {
                val opened = stream ?: return
                watched = true
                encoder.start(quality) { packet -> scope.launch { opened.send(packet) } }
            }
            "stop" -> end("电脑上已关闭画面，投屏结束。")
            else -> encoder.handle(op, m["seq"]?.string?.toUIntOrNull() ?: 0u, quality)
        }
    }
}
