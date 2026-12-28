package app.hsocial.mobile.core.infrastructure

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** A caller can stop waiting without cancelling a request shared by other callers. */
class RequestCoalescer<Key, Value> {
    private val flights = mutableMapOf<Key, Deferred<Value>>()

    suspend fun run(key: Key, operation: suspend () -> Value): Value {
        return acquire(key, currentCoroutineContext(), operation).await()
    }

    // Reserve now, start on await. Callers can register cache ownership atomically without
    // running the actual I/O (or an unconfined continuation) inside their lock.
    internal fun acquire(
        key: Key,
        context: kotlin.coroutines.CoroutineContext,
        operation: suspend () -> Value,
        onCreate: (Deferred<Value>) -> Unit = {},
    ): Deferred<Value> = synchronized(flights) {
        flights[key] ?: CoroutineScope(context.minusKey(Job)).async(start = CoroutineStart.LAZY) {
            ensureActive()
            val value = operation()
            ensureActive()
            value
        }.also { task ->
            flights[key] = task
            task.invokeOnCompletion { synchronized(flights) { flights.remove(key, task) } }
            onCreate(task)
        }
    }

    internal fun detach(matches: (Key) -> Boolean) = synchronized(flights) {
        flights.keys.filter(matches).mapNotNull { flights.remove(it) }
    }

    fun cancel(matches: (Key) -> Boolean) = detach(matches).forEach { it.cancel() }
}

class RequestLimiter(limit: Int) {
    private val permits = Semaphore(limit)
    suspend fun <T> run(operation: suspend () -> T): T = permits.withPermit {
        currentCoroutineContext().ensureActive()
        operation()
    }
}
