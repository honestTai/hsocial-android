package app.hsocial.mobile.core.relay

import app.hsocial.mobile.core.store.LanAddress
import java.io.*
import java.net.*
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LanSocket(val endpoint: LanAddress, val displayLabel: String = endpoint.raw) : Closeable {
    private val socket = Socket(Proxy.NO_PROXY)
    private val input by lazy { DataInputStream(socket.getInputStream().buffered()) }
    private val output by lazy { DataOutputStream(socket.getOutputStream().buffered()) }
    private val writer = Mutex()
    private val reader = Mutex()

    // Interrupting a thread does not unblock a Socket read. Close the descriptor on cancellation.
    private suspend fun <T> io(block: () -> T): T = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { close() }
        Dispatchers.IO.dispatch(cont.context) {
            if (cont.isActive)
                try {
                    cont.resumeWith(Result.success(block()))
                } catch (e: Exception) {
                    close()
                    cont.resumeWithException(e)
                }
        }
    }

    suspend fun connect(timeoutMs: Int = 5000): Int = io {
        val start = System.nanoTime()
        socket.tcpNoDelay = true
        socket.keepAlive = true
        socket.connect(InetSocketAddress(endpoint.host, endpoint.port), timeoutMs)
        maxOf(1, ((System.nanoTime() - start) / 1_000_000).toInt())
    }

    suspend fun receiveFrame(): ByteArray =
        reader.withLock {
            io {
                val size = input.readUnsignedShort()
                if (size == 0) throw ProtocolException("Empty LAN frame")
                ByteArray(size).also(input::readFully)
            }
        }

    suspend fun sendFrame(frame: ByteArray) =
        writer.withLock {
            require(frame.size in 1..65535)
            io {
                output.writeShort(frame.size)
                output.write(frame)
                output.flush()
            }
        }

    override fun close() {
        runCatching { socket.close() }
    }
}
