package app.hsocial.mobile.core

import app.hsocial.mobile.app.AppModel
import kotlin.math.*
import kotlinx.serialization.Serializable

@Serializable data class WikiVaultSummary(
    val id: String, val kind: String, val name: String, val projectId: String? = null,
    val path: String? = null, val pageCount: Int, val rawCount: Int, val exists: Boolean,
)
@Serializable data class WikiPageSummary(
    val slug: String, val title: String, val path: String, val tags: List<String>, val updatedAt: String,
    val excerpt: String, val links: List<String>, val backlinkCount: Int, val sessionId: String? = null,
    val agentId: String? = null, val version: String? = null, val redacted: Boolean = false,
)
@Serializable data class WikiTagCount(val tag: String, val count: Int)
@Serializable data class WikiPagesResp(val vaultId: String, val pages: List<WikiPageSummary>, val tags: List<WikiTagCount>)
@Serializable data class WikiHeadingItem(val level: Int, val text: String, val id: String)
@Serializable data class WikiLinkItem(val slug: String, val label: String, val exists: Boolean)
@Serializable data class WikiBacklinkItem(val slug: String, val title: String, val excerpt: String)
@Serializable data class WikiPageDetail(
    val vaultId: String, val slug: String, val title: String, val path: String, val content: String,
    val body: String, val tags: List<String>, val sources: List<String>, val updatedAt: String,
    val version: String? = null, val redacted: Boolean = false, val sessionId: String? = null,
    val agentId: String? = null, val headings: List<WikiHeadingItem>, val links: List<WikiLinkItem>,
    val backlinks: List<WikiBacklinkItem>,
)
@Serializable data class WikiSearchResult(
    val vaultId: String, val vaultName: String, val slug: String, val title: String,
    val tags: List<String>, val snippet: String, val score: Double, val updatedAt: String,
)
@Serializable data class WikiGraphNode(
    val id: String, val title: String = id, val tags: List<String> = emptyList(),
    val degree: Int = 0, val missing: Boolean = false,
)
@Serializable data class WikiGraphEdge(val source: String, val target: String)
@Serializable data class WikiGraphData(
    val vaultId: String = "global", val nodes: List<WikiGraphNode>, val edges: List<WikiGraphEdge>,
)
@Serializable data class WikiRawItem(val name: String, val relPath: String, val size: Long, val updatedAt: String, val ext: String)
@Serializable data class WikiRawReadResp(val vaultId: String, val name: String, val content: String, val redacted: Boolean = false)
@Serializable data class WikiSaveResult(val page: WikiPageDetail, val created: Boolean)
@Serializable data class WikiDeleteResult(val ok: Boolean, val slug: String)

class WikiClient internal constructor(private val rpc: TargetRpc) {
    constructor(model: AppModel, hostId: String, viaHostId: String? = null) : this(TargetRpc(model, hostId, viaHostId))

    private suspend inline fun <reified T> request(
        action: String, vaultId: String? = null, field: String? = null,
        params: MutableMap<String, JSONValue>.() -> Unit = {},
    ): T {
        val response = rpc.call("wiki.$action", buildMap { putString("vaultId", vaultId); params() })
        return (if (field == null) response else response[field] ?: throw RemoteError("response", "知识库响应不完整")).decode()
    }

    suspend fun listVaults(): List<WikiVaultSummary> = request("listVaults", field = "vaults")
    suspend fun listPages(vaultId: String = "global", tag: String? = null, query: String? = null): WikiPagesResp =
        request("listPages", vaultId) { putString("tag", tag); putString("query", query) }
    suspend fun readPage(vaultId: String, slug: String): WikiPageDetail =
        request("readPage", vaultId, "page") { put("slug", slug.json) }
    suspend fun search(query: String, vaultId: String? = null, limit: Int = 20): List<WikiSearchResult> =
        request("search", vaultId, "results") { put("query", query.json); put("limit", JSONValue.Number(limit)) }
    suspend fun graph(vaultId: String = "global"): WikiGraphData = request("graph", vaultId)
    suspend fun listRaw(vaultId: String = "global"): List<WikiRawItem> = request("listRaw", vaultId, "items")
    suspend fun readRaw(vaultId: String, name: String): WikiRawReadResp =
        request("readRaw", vaultId) { put("name", name.json) }

    suspend fun savePage(
        vaultId: String, slug: String? = null, title: String, body: String, tags: List<String>? = null,
        sources: List<String>? = null, mode: String? = null, expectedVersion: String? = null,
    ): WikiSaveResult = request("savePage", vaultId) {
        putString("slug", slug)
        put("title", title.json)
        put("body", body.json)
        // Omitting metadata preserves existing values. An empty list explicitly clears them.
        tags?.let { put("tags", JSONValue.from(it)) }
        sources?.let { put("sources", JSONValue.from(it)) }
        putString("mode", mode)
        putString("expectedVersion", expectedVersion)
    }

    suspend fun deletePage(vaultId: String, slug: String, confirmed: Boolean, expectedVersion: String? = null): WikiDeleteResult =
        request("deletePage", vaultId) {
            put("slug", slug.json)
            put("confirmed", JSONValue.Bool(confirmed))
            putString("expectedVersion", expectedVersion)
        }

    suspend fun ingestRaw(vaultId: String, name: String, content: String): WikiRawItem =
        request("ingestRaw", vaultId, "item") { put("name", name.json); put("content", content.json) }
}

object WikiReferenceFormatter {
    fun formatReference(item: WikiSearchResult, body: String? = null): String =
        formatReference(item.vaultName, item.vaultId, item.title, item.slug, body?.ifEmpty { null } ?: item.snippet)

    fun formatReference(vaultName: String, vaultId: String, title: String, slug: String, body: String): String {
        val text = body.trim()
        val clipped = if (text.length > 2400) text.take(2400).trimEnd { it.isHighSurrogate() } + "\n…" else text
        return "[Wiki · $vaultName ($vaultId) / $title ($slug)]\n$clipped"
    }
}

object WikiQuickTrigger {
    private val pattern = Regex("""(?:^|\s)@wiki(?:\s([^\n]*))?$""", RegexOption.IGNORE_CASE)
    /** null means closed, an empty query opens recent pages. */
    fun detect(text: String): String? = pattern.find(text)?.groupValues?.get(1)
}

/** World coordinates in pixels, dt in seconds. Rendering never feeds ambient offsets back into physics. */
class WikiGraphSimulation(
    graph: WikiGraphData?, activeSlug: String? = null, compact: Boolean = false, bloom: Boolean = true,
    seed: Int = 0, previousNodes: Map<String, Node> = emptyMap(),
) {
    class Node internal constructor(
        val data: WikiGraphNode, x: Double, y: Double, vx: Double, vy: Double,
        val phase: Double, val clusterIdx: Int,
    ) {
        val id = data.id
        val title = data.title
        val tags = data.tags
        val missing = data.missing
        val degree = data.degree.coerceAtLeast(0)
        val radius = if (missing) 5.4 else (5.6 + sqrt(degree.toDouble()) * 1.95).coerceIn(5.8, 13.5)
        var x = x
            internal set
        var y = y
            internal set
        var vx = vx
            internal set
        var vy = vy
            internal set
        var fx: Double? = null
            internal set
        var fy: Double? = null
            internal set

        internal fun impulse(dx: Double, dy: Double) {
            if (fx != null) return
            vx += dx
            vy += dy
        }
    }

    data class Bounds(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
        val width get() = maxX - minX
        val height get() = maxY - minY
    }

    private fun hash(text: String): Int = text.fold(2166136261u) { h, c -> (h xor c.code.toUInt()) * 16777619u }.toInt()
    private fun hashMod(text: String, n: Int) = (hash(text).toUInt() % n.toUInt()).toInt()
    private fun Double.safe() = if (isFinite()) coerceIn(-1e9, 1e9) else 0.0

    private val sorted = graph?.nodes.orEmpty().distinctBy { it.id }.sortedWith(
        compareByDescending<WikiGraphNode> { it.id == activeSlug }.thenByDescending { it.degree }.thenBy { it.id }
    )
    private val count = sorted.size
    val linkDistance = when {
        count == 0 -> if (compact) 76.0 else 128.0
        compact -> (122 - sqrt(count.toDouble()) * 4.5).coerceIn(78.0, 118.0)
        count <= 18 -> 215.0
        count <= 50 -> 170.0
        else -> 128.0
    }
    val repulsion = if (count == 0) (if (compact) 1900.0 else 5400.0) else
        linkDistance * linkDistance * (if (compact) 1.15 else if (count <= 24) 1.85 else 1.35)
    val gravity = if (count == 0) 0.036 else if (compact) 0.026 else 0.014
    val alphaDecay = if (count == 0) 0.024 else if (compact) 0.026 else 0.018
    var alpha = if (count == 0) 0.0 else if (bloom) 1.0 else 0.35
        private set
    var alphaTarget = 0.0
        private set
    var time = 0.0
        private set
    private val cutoff = max(linkDistance * 3.4, 340.0)
    private val spread = (if (bloom) 0.34 else 0.95) * linkDistance * sqrt(count * 0.72)
    val nodes = sorted.mapIndexed { i, data ->
        val key = "${data.id}:$seed"
        val angle = i * PI * (3 - sqrt(5.0)) + (hashMod(key, 360) / 360.0 - 0.5) * 0.25 + seed * 0.7
        val r = if (i == 0 && count > 1) (if (bloom) 4.0 else 0.0) else spread * sqrt((i + 0.6) / count)
        val v = if (bloom) 1.4 else 0.0
        val tag = data.tags.firstOrNull { it != "sync-conflict" }
        val prev = previousNodes[data.id]
        Node(data, prev?.x?.safe() ?: (cos(angle) * r), prev?.y?.safe() ?: (sin(angle) * r),
            prev?.let { it.vx.safe() * 0.3 } ?: (cos(angle) * v), prev?.let { it.vy.safe() * 0.3 } ?: (sin(angle) * v),
            hashMod(key, 628) / 100.0, if (data.missing || tag.isNullOrEmpty()) -1 else hashMod(tag.lowercase(), 6))
    }
    val nodeById = nodes.associateBy { it.id }
    val edges = graph?.edges.orEmpty().filter { it.source != it.target && it.source in nodeById && it.target in nodeById }
    val neighborsById: Map<String, Set<String>> = nodeById.keys.associateWith { mutableSetOf<String>() }.also { map ->
        for ((a, b) in edges) {
            map.getValue(a).add(b)
            map.getValue(b).add(a)
        }
    }
    private val springs = edges.map { nodeById.getValue(it.source) to nodeById.getValue(it.target) }

    init {
        if (count > 0) {
            relax(if (bloom) 28 else 110)
            if (bloom) reheat(0.78)
        }
    }

    fun reheat(amount: Double = 1.0) {
        if (count > 0 && amount.isFinite()) alpha = max(alpha, amount.coerceIn(0.0, 1.0))
    }

    fun beginDrag(id: String, x: Double, y: Double) {
        val node = nodeById[id] ?: return
        if (!x.isFinite() || !y.isFinite()) return
        node.fx = node.x
        node.fy = node.y
        alphaTarget = 0.28
        reheat(0.42)
        drag(id, x, y)
    }

    fun drag(id: String, x: Double, y: Double) {
        val n = nodeById[id] ?: return
        if (!x.isFinite() || !y.isFinite()) return
        if (n.fx == null) return beginDrag(id, x, y)
        val dx = (x.safe() - n.fx!!).coerceIn(-linkDistance, linkDistance)
        val dy = (y.safe() - n.fy!!).coerceIn(-linkDistance, linkDistance)
        n.fx = x.safe()
        n.fy = y.safe()
        // Give each neighbor a single impulse at its shortest distance, including in cyclic graphs.
        val first = neighborsById.getValue(id)
        val seen = first.toMutableSet().apply { add(id) }
        for (near in first) {
            nodeById.getValue(near).impulse(dx * 0.18, dy * 0.18)
            for (far in neighborsById.getValue(near)) if (seen.add(far))
                nodeById.getValue(far).impulse(dx * 0.06, dy * 0.06)
        }
        reheat(0.35)
    }

    fun endDrag(id: String) {
        val n = nodeById[id] ?: return
        n.x = n.fx ?: return
        n.y = n.fy ?: n.y
        n.fx = null
        n.fy = null
        if (nodes.none { it.fx != null }) alphaTarget = 0.0
    }

    fun bounds(): Bounds {
        if (nodes.isEmpty()) return Bounds(0.0, 0.0, 0.0, 0.0)
        return Bounds(nodes.minOf { it.x - it.radius }, nodes.minOf { it.y - it.radius },
            nodes.maxOf { it.x + it.radius }, nodes.maxOf { it.y + it.radius })
    }

    fun relax(steps: Int) { repeat(steps.coerceAtLeast(0)) { advance(1.0 / 60) } }
    fun step(dt: Double = 1.0 / 60) {
        val seconds = if (dt.isFinite()) dt.coerceIn(0.004, 0.04) else 1.0 / 60
        time += seconds
        advance(seconds)
    }

    private fun advance(dt: Double) {
        alpha += (alphaTarget - alpha) * min(1.0, alphaDecay * dt * 60)
        if (alpha < 0.002 && alphaTarget == 0.0) {
            alpha = 0.0
            return
        }
        if (count > 90) repelGrid() else {
            for (i in nodes.indices) for (j in i + 1 until count) repel(nodes[i], nodes[j])
        }
        for ((a, b) in springs) {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val distance = hypot(dx, dy).let { if (it == 0.0) 0.01 else it }
            val scale = (distance - (linkDistance + (a.radius + b.radius) * 1.15)) * 0.044 * alpha / distance
            a.impulse(dx * scale, dy * scale)
            b.impulse(-dx * scale, -dy * scale)
        }
        for (n in nodes) {
            val fx = n.fx
            val fy = n.fy
            if (fx != null && fy != null) {
                n.vx = (fx - n.x) * 0.45
                n.vy = (fy - n.y) * 0.45
                n.x = fx
                n.y = fy
                continue
            }
            val pull = gravity * (1 + min(n.degree, 8) * 0.06) * alpha
            n.vx = (n.vx - n.x * pull) * 0.84
            n.vy = (n.vy - n.y * pull) * 0.84
            val speed = hypot(n.vx, n.vy)
            if (speed > 28) {
                n.vx *= 28 / speed
                n.vy *= 28 / speed
            }
            n.x += n.vx
            n.y += n.vy
        }
    }

    private fun repelGrid() {
        val cells = HashMap<Pair<Int, Int>, MutableList<Node>>()
        for (n in nodes) {
            val x = floor(n.x / cutoff).toInt()
            val y = floor(n.y / cutoff).toInt()
            for (gx in x - 1..x + 1) for (gy in y - 1..y + 1) {
                for (other in cells[gx to gy] ?: continue) repel(other, n)
            }
            cells.getOrPut(x to y) { mutableListOf() }.add(n)
        }
    }

    private fun repel(a: Node, b: Node) {
        var dx = a.x - b.x
        var dy = a.y - b.y
        var d2 = dx * dx + dy * dy
        if (d2 > cutoff * cutoff) return
        if (d2 < 0.01) {
            dx = (if (a.phase == b.phase) 0.37 else a.phase - b.phase) * 0.5
            dy = 0.41
            d2 = dx * dx + dy * dy
        }
        val d = sqrt(d2)
        val gap = a.radius + b.radius + linkDistance * 0.48
        val collision = if (d < gap) (gap - d) / gap * 3.6 else 0.0
        val scale = (min(repulsion / (d2 + 120), 22.0) + collision) * alpha / d
        a.impulse(dx * scale, dy * scale)
        b.impulse(-dx * scale, -dy * scale)
    }
}
