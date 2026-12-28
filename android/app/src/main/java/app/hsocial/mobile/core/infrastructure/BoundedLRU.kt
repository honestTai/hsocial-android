package app.hsocial.mobile.core.infrastructure

/** Access order runs from the first eviction candidate to the newest entry. */
class BoundedLRU<Key, Value>(val limit: Int, val budget: Int) {
    private data class Entry<V>(val value: V, val cost: Int)
    private val entries = LinkedHashMap<Key, Entry<Value>>(16, 0.75f, true)
    private var bytes = 0L
    val cost get() = bytes
    val count get() = entries.size
    val keys get() = entries.keys.toList()

    operator fun get(key: Key): Value? = entries[key]?.value
    fun remove(key: Key) { bytes -= entries.remove(key)?.cost ?: 0 }
    fun put(value: Value, key: Key, cost: Int, protecting: Set<Key> = emptySet()) {
        remove(key)
        val entry = Entry(value, cost.coerceAtLeast(0))
        entries[key] = entry
        bytes += entry.cost
        trim(protecting)
    }
    fun trim(protecting: Set<Key> = emptySet(), purge: Boolean = false) {
        val iterator = entries.iterator()
        while ((purge || count > limit || bytes > budget) && iterator.hasNext()) {
            val (key, entry) = iterator.next()
            if (key !in protecting) {
                bytes -= entry.cost
                iterator.remove()
            }
        }
    }
}
