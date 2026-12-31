package app.hsocial.mobile.core

import app.hsocial.mobile.core.relay.detail
import kotlinx.serialization.Serializable

/** Only the metadata allowed by bridge/file-preview-error.mjs may cross the error boundary. */
@Serializable data class FilePreviewTooLargeInfo(val file: FileInfo, val downloadTarget: String) {
    @Serializable data class FileInfo(
        val id: String, val name: String, val relPath: String, val ext: String,
        val kind: String, val mime: String, val size: Long,
    )
    val canDownload get() = file.size <= TransferClient.maxSize

    companion object {
        private val root = Regex("""^(?:session-files/[\w-]{1,80}|project-exports/prj_[\w-]+|home-exports|workspace)/""")
        private val forbidden = Regex("""[\\:\p{Cc}\p{Cf}]""")
        private val extension = Regex("""(?:\.[\w-]{1,24})?""")
        private val kind = Regex("""[\w-]{1,32}""")
        private val mime = Regex("""[\w.+-]{1,40}/[\w.+-]{1,100}""")

        fun from(error: Throwable): FilePreviewTooLargeInfo? =
            (error as? RemoteError)?.takeIf { it.code == "too_large" }?.detail?.let(::parse)

        internal fun parse(detail: Map<String, JSONValue>): FilePreviewTooLargeInfo? {
            val raw = detail["file"] ?: return null
            val id = (raw["id"] as? JSONValue.Str)?.value ?: return null
            if (id.length > 2048 || detail["downloadTarget"] != id.json || !root.containsMatchIn(id) ||
                forbidden.containsMatchIn(id) || id.split('/').any { it.isEmpty() || it.startsWith('.') }) return null
            val name = id.substringAfterLast('/')
            if (raw["name"] != name.json) return null
            val ext = (raw["ext"] as? JSONValue.Str)?.value?.takeIf(extension::matches) ?: return null
            val type = (raw["kind"] as? JSONValue.Str)?.value?.takeIf(kind::matches) ?: return null
            val contentType = (raw["mime"] as? JSONValue.Str)?.value?.takeIf(mime::matches) ?: return null
            val size = (raw["size"] as? JSONValue.Number)?.value ?: return null
            if (size <= 8 * 1024 * 1024 || size > 9007199254740991.0 || size != size.toLong().toDouble()) return null
            val rel = if (id.startsWith("session-files/")) id.substringAfter('/').substringAfter('/') else id
            return FilePreviewTooLargeInfo(FileInfo(id, name, rel, ext, type, contentType, size.toLong()), id)
        }
    }
}

val Throwable.filePreviewTooLargeInfo: FilePreviewTooLargeInfo? get() = FilePreviewTooLargeInfo.from(this)

internal fun fileScopeParams(sessionId: String?, worktreePath: String?, projectId: String?): Map<String, JSONValue> = buildMap {
    putString("sessionId", sessionId)
    putString("worktreePath", worktreePath)
    putString("projectId", projectId)
}
