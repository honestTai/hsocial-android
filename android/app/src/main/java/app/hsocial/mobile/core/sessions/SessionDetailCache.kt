package app.hsocial.mobile.core.sessions

import androidx.compose.runtime.mutableStateMapOf
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.SessionDetail
import app.hsocial.mobile.core.infrastructure.BoundedLRU

private val String?.bytes get() = this?.encodeToByteArray()?.size ?: 0
private val JSONValue.estimatedBytes: Int get() = when (this) {
    is JSONValue.Str -> 24 + value.bytes
    is JSONValue.Array -> 32 + values.sumOf { it.estimatedBytes }
    is JSONValue.Object -> 64 + values.entries.sumOf { it.key.bytes + 32 + it.value.estimatedBytes }
    else -> 16
}

val SessionDetail.estimatedBytes: Int get() {
    // Keep the 64-bit Swift SessionEntry stride so both clients trim at the same cost.
    var size = 512 + entries.size * 224
    for (entry in entries) {
        size += entry.text.bytes + entry.output.bytes + entry.command.bytes + entry.message.bytes
        size += entry.answers.orEmpty().values.sumOf { it.estimatedBytes }
        for (q in entry.questions.orEmpty()) {
            size += q.prompt.bytes + q.choices.sumOf { it.label.bytes + it.description.bytes }
        }
    }
    size += queuedPrompts.orEmpty().sumOf { it.text.bytes }
    size += artifacts.orEmpty().sumOf { it.title.bytes + it.relPath.bytes }
    return size + (plan?.estimatedBytes ?: 0) + (usage?.estimatedBytes ?: 0)
}

/** Direct and forwarded sessions have separate budgets shared across all hubs. */
class SessionDetailCache(limit: Int = 20, budget: Int = 16 * 1024 * 1024) {
    data class Key(val hub: String, val peer: String? = null, val id: String)
    class Bucket {
        val direct = mutableStateMapOf<String, SessionDetail>()
        val peers = mutableStateMapOf<String, MutableMap<String, SessionDetail>>()
    }
    private val buckets = mutableMapOf<String, Bucket>()
    private val pinned = mutableSetOf<Key>()
    private val budgets = List(2) { BoundedLRU<Key, Boolean>(limit, budget) }
    private fun budget(key: Key) = budgets[if (key.peer == null) 0 else 1]
    fun bucket(hub: String) = buckets.getOrPut(hub, ::Bucket)
    fun pin(hub: String, direct: String? = null, peerKey: String? = null) {
        pinned.removeAll { it.hub == hub }
        if (direct != null) pinned.add(Key(hub, null, direct))
        val parts = peerKey?.split(':', limit = 2)
        if (parts?.size == 2 && parts.all { it.isNotEmpty() }) pinned.add(Key(hub, parts[0], parts[1]))
        trim()
    }
    operator fun get(key: Key): SessionDetail? {
        budget(key)[key]
        val slot = bucket(key.hub)
        return if (key.peer != null) slot.peers[key.peer]?.get(key.id) else slot.direct[key.id]
    }
    fun put(detail: SessionDetail, key: Key) {
        val lru = budget(key)
        val before = lru.keys
        lru.put(true, key, detail.estimatedBytes, pinned)
        val survivors = clearEvicted(before, lru)
        if (key !in survivors) return
        val slot = bucket(key.hub)
        if (key.peer != null) slot.peers.getOrPut(key.peer) { mutableStateMapOf() }[key.id] = detail
        else slot.direct[key.id] = detail
    }
    fun remove(key: Key) {
        budget(key).remove(key)
        val slot = buckets[key.hub] ?: return
        if (key.peer != null) {
            val entries = slot.peers[key.peer] ?: return
            entries.remove(key.id)
            if (entries.isEmpty()) slot.peers.remove(key.peer)
        } else slot.direct.remove(key.id)
    }
    fun drop(hub: String, peer: String? = null) {
        fun matches(key: Key) = key.hub == hub && (peer == null || key.peer == peer)
        pinned.removeAll(::matches)
        budgets.flatMap { it.keys }.filter(::matches).forEach(::remove)
        if (peer == null) buckets.remove(hub)
    }
    fun trim(purge: Boolean = false) {
        for (lru in budgets) {
            val before = lru.keys
            lru.trim(pinned, purge)
            clearEvicted(before, lru)
        }
    }
    private fun clearEvicted(before: List<Key>, lru: BoundedLRU<Key, Boolean>): Set<Key> {
        val survivors = lru.keys.toSet()
        before.filterNot { it in survivors }.forEach(::remove)
        return survivors
    }
}
