package app.hsocial.mobile.features.conversation

import app.hsocial.mobile.core.RemoteFileMeta
import app.hsocial.mobile.core.SessionArtifact
import java.util.Locale

data class ArtifactLink(
    val path: String,
    val name: String,
    val kind: String? = null,
) {
    val id get() = path
    val ext get() = path.substringAfterLast('.', "").lowercase(Locale.ROOT)
    val isImage: Boolean
        get() {
            if (kind == "image") return true
            return ext in IMAGE_EXTS && (
                path.startsWith("attachment/") ||
                    path.startsWith("exports/") ||
                    path.startsWith("project-exports/") ||
                    path.startsWith("workspace/exports/")
                )
        }

    companion object {
        private val IMAGE_EXTS = setOf("png", "jpg", "jpeg", "webp", "gif", "avif", "bmp", "ico")
    }
}

/**
 * 从回复文本与结构化产物元数据中提取可预览文件链接（1:1 复刻 iOS ArtifactLinksView.swift）：
 * 忽略代码围栏内部内容，最多提取 12 条并按目标路径去重。
 */
object ArtifactLinkExtractor {
    private val cacheLock = Any()
    private val cache = object : LinkedHashMap<String, List<ArtifactLink>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ArtifactLink>>?): Boolean = size > 256
    }

    private val backtickPath = Regex("""`((?:exports|project-exports|workspace/exports)/[^`\n]+?\.[a-zA-Z0-9]{1,8})`""")
    private val plainPath = Regex("""(?<![\w/])((?:exports|project-exports|workspace/exports)/[\w\u4E00-\u9FA5 .\-()/]+?\.(?:md|markdown|html|htm|pdf|pptx|docx|xlsx|csv|tsv|svg|png|jpg|jpeg|webp|gif|json|txt))""", RegexOption.IGNORE_CASE)

    fun clearCache() {
        synchronized(cacheLock) { cache.clear() }
    }

    fun extract(
        text: String,
        structured: List<SessionArtifact> = emptyList(),
        projectId: String? = null,
        sessionId: String? = null,
        fullAccess: Boolean = false,
    ): List<ArtifactLink> {
        val out = ArrayList<ArtifactLink>()
        val seen = HashSet<String>()

        fun add(rawPath: String, title: String? = null, kind: String? = null) {
            if (out.size >= 12) return
            val target = RemoteFileMeta.target(rawPath.trim(), projectId, sessionId, fullAccess)
            if (target.isEmpty() || !seen.add(target)) return
            val display = title?.trim()?.takeIf { it.isNotEmpty() } ?: target.substringAfterLast('/')
            out.add(ArtifactLink(path = target, name = display, kind = kind))
        }

        structured.forEach { art -> add(art.relPath, art.title, art.kind) }

        if (text.isNotEmpty()) {
            val extracted = extractFromTextCached(text)
            extracted.forEach { link -> add(link.path, link.name, link.kind) }
        }
        return out
    }

    private fun extractFromTextCached(text: String): List<ArtifactLink> {
        synchronized(cacheLock) { cache[text]?.let { return it } }
        val stripped = stripFencedCodeBlocks(text)
        val found = ArrayList<ArtifactLink>()
        val seen = HashSet<String>()
        for (match in backtickPath.findAll(stripped)) {
            val p = match.groupValues[1].trim()
            if (seen.add(p)) found.add(ArtifactLink(p, p.substringAfterLast('/')))
            if (found.size >= 12) break
        }
        if (found.size < 12) {
            for (match in plainPath.findAll(stripped)) {
                val p = match.groupValues[1].trim()
                if (seen.add(p)) found.add(ArtifactLink(p, p.substringAfterLast('/')))
                if (found.size >= 12) break
            }
        }
        synchronized(cacheLock) { cache[text] = found }
        return found
    }

    private fun stripFencedCodeBlocks(text: String): String {
        val sb = StringBuilder(text.length)
        var inFence = false
        for (line in text.lineSequence()) {
            if (line.trim().startsWith("```")) {
                inFence = !inFence
                continue
            }
            if (!inFence) {
                sb.append(line).append('\n')
            }
        }
        return sb.toString()
    }
}
