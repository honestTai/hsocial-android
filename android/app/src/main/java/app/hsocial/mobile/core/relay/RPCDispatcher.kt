package app.hsocial.mobile.core.relay

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.SecureChannel
import app.hsocial.mobile.core.sessions.MobileResumeResponse
import app.hsocial.mobile.core.crypto.SecureChannel.Receiver.Body
import kotlin.reflect.KClass
import kotlinx.coroutines.*

// RemoteError is the existing final exception used by Throwable.remoteCode. Keep its identity
// and attach structured data without including it in the exception message or stack trace.
typealias RemoteRPCException = RemoteError

private class RpcDetail(val fields: Map<String, JSONValue>) : Throwable(null, null, false, false)
private val confirmationFields = setOf("platform", "resource", "action", "summary", "confirmToken")

val RemoteRPCException.detail: Map<String, JSONValue>?
    get() = (cause as? RpcDetail)?.fields

fun RemoteRPCException(code: String, message: String, detail: Map<String, JSONValue>?): RemoteRPCException =
    RemoteError(code, message).apply {
        if (detail == null) return@apply
        val fields = when (code) {
            "CONFIRM_REQUIRED" -> detail.filter { (key, value) -> key in confirmationFields && value is JSONValue.Str }
            "too_large" -> FilePreviewTooLargeInfo.parse(detail)?.let { JSONValue.from(it).`object` }
            else -> null
        }
        if (!fields.isNullOrEmpty()) initCause(RpcDetail(fields))
    }

enum class RPCProjection {
    sessions,
    resume,
    session,
    file,
    files,
    raw;

    companion object {
        fun of(type: KClass<*>) =
            when (type) {
                MobileSessionsResponse::class -> sessions
                MobileResumeResponse::class -> resume
                SessionResponse::class -> session
                RemoteFilePayload::class -> file
                RemoteFilesResponse::class -> files
                else -> raw
            }
    }
}

data class SessionPush(
    val peer: String?,
    val epoch: String?,
    val seq: Int?,
    val projection: Projection,
) {
    sealed interface Projection {
        data class Detail(val detail: SessionDetail, val running: Boolean) : Projection

        data class Digest(val digest: SessionDigest) : Projection

        data class Deleted(val id: String) : Projection
    }

    companion object {
        fun decode(value: JSONValue): SessionPush? {
            val nested = value["channel"]?.string == "peer:event"
            val peer = if (nested) value["hostId"]?.string ?: return null else null
            val event = if (nested) value["event"] ?: return null else value
            val projection =
                when (event["channel"]?.string) {
                    "acp:session" -> {
                        val detail = event["session"]?.decode<SessionDetail>() ?: return null
                        if (event["sessionId"]?.string?.let { it != detail.id } == true) return null
                        Projection.Detail(detail, event["running"]?.bool == true)
                    }
                    "acp:session:digest" ->
                        Projection.Digest(event["session"]?.decode() ?: return null)
                    "acp:session:deleted" ->
                        Projection.Deleted(event["sessionId"]?.string ?: return null)
                    else -> return null
                }
            val number = event["seq"]?.double
            val seq = number?.toInt()
            if (number != seq?.toDouble()) return null
            return SessionPush(peer, event["epoch"]?.string, seq, projection)
        }
    }
}

sealed interface IncomingMessage {
    data class Control(val value: JSONValue) : IncomingMessage

    data class Event(val push: SessionPush) : IncomingMessage

    class Bytes(val id: UInt, val data: ByteArray) : IncomingMessage

    data class Reply(val id: Int, val result: Result<Any>) : IncomingMessage

    data object Ignored : IncomingMessage

    companion object {
        fun decode(
            data: ByteArray,
            projections: Map<Int, RPCProjection>,
            typedEvents: Boolean,
        ): IncomingMessage {
            val msg = JSONValue.decodeFromByteArray(data)
            val type = msg["type"]?.string
            if (typedEvents && type == "event") {
                runCatching { msg["event"]?.let(SessionPush::decode) }
                    .getOrNull()
                    ?.let {
                        return Event(it)
                    }
            }
            if (type != "response" && type != "error") return Control(msg)
            val id = msg["id"]?.string?.toIntOrNull() ?: return Ignored
            val projection = projections[id] ?: return Ignored
            return Reply(
                id,
                runCatching<Any> {
                    if (type == "error") {
                        val error = msg["error"]
                        throw RemoteRPCException(
                            error?.get("code")?.string ?: "error",
                            error?.get("message")?.string ?: "请求失败",
                            error?.get("detail")?.`object`,
                        )
                    }
                    val result = msg["result"] ?: JSONValue.Null
                    when (projection) {
                        RPCProjection.session -> result.decode<SessionResponse>()
                        RPCProjection.resume -> result.decode<MobileResumeResponse>()
                        RPCProjection.sessions -> result.decode<MobileSessionsResponse>()
                        RPCProjection.file -> result.decode<RemoteFilePayload>()
                        RPCProjection.files -> result.decode<RemoteFilesResponse>()
                        RPCProjection.raw -> result
                    }
                },
            )
        }
    }
}

class FrameReceiver(private val receiver: SecureChannel.Receiver) {
    @Synchronized
    fun receive(
        frame: ByteArray,
        projections: Map<Int, RPCProjection>,
        typedEvents: Boolean,
    ): IncomingMessage? =
        when (val body = receiver.open(frame)) {
            is Body.Bytes -> IncomingMessage.Bytes(body.streamId, body.data)
            is Body.Json -> IncomingMessage.decode(body.data, projections, typedEvents)
            null -> null
        }
}

class RPCDispatcher {
    private class Entry(
        val projection: RPCProjection,
        val timer: Job,
        val reply: CompletableDeferred<Any>,
    )

    private val pending = mutableMapOf<Int, Entry>()
    val projections
        get() = synchronized(pending) { pending.mapValues { it.value.projection } }

    val isEmpty
        get() = synchronized(pending) { pending.isEmpty() }

    fun timer(id: Int) = synchronized(pending) { pending[id]?.timer }

    // Register before enqueueing the request so even a synchronous reply cannot be lost.
    suspend fun wait(
        id: Int,
        projection: RPCProjection,
        timeout: Double,
        send: () -> Unit = {},
    ): Any = coroutineScope {
        ensureActive()
        if (!timeout.isFinite() || timeout <= 0.0) throw RemoteError("timeout", "电脑响应超时")
        val reply = CompletableDeferred<Any>()
        val timer =
            launch(start = CoroutineStart.LAZY) {
                delay((timeout * 1000).toLong().coerceAtLeast(1))
                val expired = synchronized(pending) {
                    if (pending[id]?.reply === reply) pending.remove(id) else null
                }
                expired?.reply?.completeExceptionally(RemoteError("timeout", "电脑响应超时"))
            }
        val entry = Entry(projection, timer, reply)
        synchronized(pending) {
            check(id !in pending)
            pending[id] = entry
        }
        try {
            timer.start()
            send()
            reply.await()
        } finally {
            synchronized(pending) { pending.remove(id, entry) }
            timer.cancel()
            reply.cancel()
        }
    }

    fun finish(id: Int, result: Result<Any>) {
        val entry = synchronized(pending) { pending.remove(id) } ?: return
        entry.timer.cancel()
        result.fold(entry.reply::complete, entry.reply::completeExceptionally)
    }

    fun failAll(error: Throwable) {
        val detached = synchronized(pending) { pending.values.toList().also { pending.clear() } }
        for (entry in detached) {
            entry.timer.cancel()
            entry.reply.completeExceptionally(error)
        }
    }
}
