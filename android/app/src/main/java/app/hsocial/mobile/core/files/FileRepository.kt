package app.hsocial.mobile.core.files

import app.hsocial.mobile.core.RemoteFilePayload
import app.hsocial.mobile.core.infrastructure.*
import kotlinx.coroutines.*

data class FileRequest(
    val hostId: String,
    val viaHostId: String? = null,
    val target: String,
    val original: Boolean = false,
    val sessionId: String? = null,
    val worktreePath: String? = null,
    val projectId: String? = null,
)

private val String?.bytes
    get() = this?.encodeToByteArray()?.size ?: 0
val RemoteFilePayload.estimatedBytes: Int
    get() =
        512 +
            text.bytes +
            base64.bytes +
            sheets.orEmpty().sumOf { sheet ->
                sheet.rows.sumOf { row -> 32 + row.sumOf { 24 + it.bytes } }
            } +
            slides.orEmpty().sumOf { slide ->
                64 + slide.title.bytes + slide.notes.bytes + slide.bullets.sumOf { 24 + it.bytes }
            }

class FileRepository(limit: Int = 24, budget: Int = 24 * 1024 * 1024) {
    private data class Flight(val key: FileRequest, val force: Boolean, val revision: Double?)

    private data class Cached(val revision: Double?, val payload: RemoteFilePayload)

    private val requests = RequestCoalescer<Flight, RemoteFilePayload>()
    private val cache = BoundedLRU<FileRequest, Cached>(limit, budget)
    private val latest = mutableMapOf<FileRequest, Any>()

    suspend fun read(
        key: FileRequest,
        force: Boolean = false,
        revision: Double? = null,
        fetch: suspend () -> RemoteFilePayload,
    ): RemoteFilePayload {
        val context = currentCoroutineContext()
        context.ensureActive()
        val ticket = Any()
        val flight = synchronized(cache) {
            if (!force)
                cache[key]?.let {
                    if (revision == null || it.revision == revision) return it.payload
                }
            requests.acquire(Flight(key, force, revision), context, operation = {
                val payload = fetch()
                val cost = payload.estimatedBytes
                currentCoroutineContext().ensureActive()
                synchronized(cache) {
                    if (latest[key] === ticket) cache.put(Cached(revision, payload), key, cost)
                }
                payload
            }) { task ->
                latest[key] = ticket
                task.invokeOnCompletion { synchronized(cache) { latest.remove(key, ticket) } }
            }
        }
        return flight.await()
    }

    fun invalidate(hostId: String? = null) {
        fun matches(key: FileRequest) =
            hostId == null || key.hostId == hostId || key.viaHostId == hostId
        val detached = synchronized(cache) {
            cache.keys.filter(::matches).forEach(cache::remove)
            latest.keys.removeAll(::matches)
            requests.detach { matches(it.key) }
        }
        detached.forEach { it.cancel() }
    }

    fun releaseUnusedMemory() = synchronized(cache) { cache.trim(purge = true) }
}
