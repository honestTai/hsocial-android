package app.hsocial.mobile.features.files.renderers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.hsocial.mobile.core.PresentationSlide
import app.hsocial.mobile.core.RemoteFileMeta
import app.hsocial.mobile.core.RemoteFilePayload
import app.hsocial.mobile.core.XlsxSheetData
import app.hsocial.mobile.core.files.CSVDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64
import java.util.Locale
import java.util.UUID

sealed interface PreparedPreviewContent {
    data class Pptx(val slides: List<PresentationSlide>, val totalSlides: Int) : PreparedPreviewContent
    data class Spreadsheet(val sheets: List<XlsxSheetData>, val truncated: Boolean) : PreparedPreviewContent
    data class Markdown(val text: String) : PreparedPreviewContent
    data class Web(val html: String, val isSvg: Boolean) : PreparedPreviewContent
    data class Pdf(val file: File) : PreparedPreviewContent
    data class Image(val bitmap: Bitmap) : PreparedPreviewContent
    data class Document(val file: File, val mime: String) : PreparedPreviewContent
    data class RawText(val text: String) : PreparedPreviewContent
    data class Unsupported(val message: String) : PreparedPreviewContent
}

data class PreparedFilePreview(
    val revisionKey: String,
    val meta: RemoteFileMeta,
    val content: PreparedPreviewContent,
    val rawText: String?,
    val tempFile: File?,
) {
    val canToggleRawSource: Boolean
        get() = rawText != null && meta.kind in setOf("markdown", "csv", "html")
}

/**
 * 后台单遍解码与预处理引擎（1:1 复刻 iOS PreviewContentPreparer.swift）：
 * 保持 Base64 解码、CSV 解析、图像降采样与临时文件写入全在 IO/Default 线程完成。
 */
object PreviewContentPreparer {
    const val MAX_SPREADSHEET_ROWS = 500
    const val MAX_SPREADSHEET_COLUMNS = 64
    const val MAX_IMAGE_PIXEL_SIZE = 2400

    fun revisionKey(hostId: String, target: String, payload: RemoteFilePayload): String =
        "$hostId|$target|${payload.file.updatedAt}|${payload.file.size.toLong()}|${payload.encoding}"

    fun sanitizeFileName(name: String): String {
        val cleaned = name.replace("/", "_").replace("\\", "_").replace("\u0000", "").trim()
        return if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") "file.bin" else cleaned
    }

    fun wrapHtml(raw: String, isSvg: Boolean): String {
        if (isSvg) {
            return """
                <!doctype html>
                <html><head>
                <meta charset="utf-8"/>
                <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=5"/>
                <style>
                  html,body{margin:0;padding:16px;background:#ffffff;display:flex;justify-content:center;align-items:flex-start;min-height:100vh;box-sizing:border-box;}
                  svg{max-width:100%;height:auto;}
                </style>
                </head><body>$raw</body></html>
            """.trimIndent()
        }
        val prefix = raw.take(4096).lowercase(Locale.ROOT)
        if ("name=\"viewport\"" in prefix || "name='viewport'" in prefix) return raw
        val viewport = "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=4\"/>"
        val headIdx = prefix.indexOf("<head")
        if (headIdx >= 0) {
            val closeIdx = raw.indexOf('>', headIdx)
            if (closeIdx >= 0) {
                return raw.substring(0, closeIdx + 1) + viewport + raw.substring(closeIdx + 1)
            }
        }
        return "<!doctype html><html><head><meta charset=\"utf-8\"/>$viewport</head><body>$raw</body></html>"
    }

    fun decodeDownsampledBitmap(bytes: ByteArray, maxPixelSize: Int = MAX_IMAGE_PIXEL_SIZE): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null
        var sample = 1
        while (maxOf(w / sample, h / sample) > maxPixelSize) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    suspend fun prepare(
        hostId: String,
        target: String,
        payload: RemoteFilePayload,
        cacheDir: File?,
    ): PreparedFilePreview = withContext(Dispatchers.IO) {
        val rev = revisionKey(hostId, target, payload)
        val binary = payload.base64?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
        val isStructured = payload.encoding == "pptx" || payload.encoding == "xlsx"

        val tempFile: File? = if (!isStructured && cacheDir != null) {
            val dir = File(cacheDir, "hsocial-preview-${UUID.randomUUID()}").apply { mkdirs() }
            val out = File(dir, sanitizeFileName(payload.file.name))
            try {
                when {
                    binary != null -> out.writeBytes(binary)
                    payload.text != null -> out.writeText(payload.text, Charsets.UTF_8)
                }
                if (out.exists()) out else null
            } catch (_: Throwable) {
                dir.deleteRecursively()
                null
            }
        } else {
            null
        }

        val content: PreparedPreviewContent = when {
            payload.encoding == "pptx" -> {
                val slides = payload.slides.orEmpty()
                PreparedPreviewContent.Pptx(slides, payload.totalSlides ?: slides.size)
            }
            payload.encoding == "xlsx" -> {
                var truncated = payload.truncated == true
                val capped = payload.sheets.orEmpty().map { sheet ->
                    val rows = sheet.rows.take(MAX_SPREADSHEET_ROWS).map { row ->
                        if (row.size > MAX_SPREADSHEET_COLUMNS) {
                            truncated = true
                            row.take(MAX_SPREADSHEET_COLUMNS)
                        } else {
                            row
                        }
                    }
                    if (sheet.rows.size > MAX_SPREADSHEET_ROWS || sheet.truncated == true) truncated = true
                    sheet.copy(rows = rows, truncated = truncated)
                }
                PreparedPreviewContent.Spreadsheet(capped, truncated)
            }
            payload.file.kind == "csv" && payload.text != null -> {
                val isTsv = payload.file.ext.equals("tsv", ignoreCase = true)
                val decoded = CSVDecoder.decode(
                    text = payload.text,
                    delimiter = if (isTsv) '\t' else ',',
                    maxRows = MAX_SPREADSHEET_ROWS,
                    maxColumns = MAX_SPREADSHEET_COLUMNS,
                )
                val sheet = XlsxSheetData(
                    name = payload.file.name,
                    rows = decoded.rows,
                    totalRows = decoded.rows.size,
                    truncated = decoded.truncated,
                )
                PreparedPreviewContent.Spreadsheet(listOf(sheet), decoded.truncated)
            }
            payload.file.kind == "markdown" && payload.text != null -> {
                PreparedPreviewContent.Markdown(payload.text)
            }
            payload.file.kind == "html" && payload.text != null -> {
                PreparedPreviewContent.Web(wrapHtml(payload.text, isSvg = false), isSvg = false)
            }
            payload.file.kind == "svg" && payload.text != null -> {
                PreparedPreviewContent.Web(wrapHtml(payload.text, isSvg = true), isSvg = true)
            }
            payload.file.kind == "pdf" && tempFile != null -> {
                PreparedPreviewContent.Pdf(tempFile)
            }
            payload.file.kind == "docx" && tempFile != null -> {
                PreparedPreviewContent.Document(tempFile, payload.file.mime)
            }
            payload.file.kind == "image" && binary != null -> {
                val bmp = decodeDownsampledBitmap(binary)
                if (bmp != null) PreparedPreviewContent.Image(bmp)
                else PreparedPreviewContent.Unsupported("无法解码该图片格式")
            }
            payload.text != null -> {
                PreparedPreviewContent.RawText(payload.text)
            }
            else -> {
                PreparedPreviewContent.Unsupported("此文件格式暂不支持内置预览，可点击右上角保存或使用其他应用打开。")
            }
        }

        PreparedFilePreview(
            revisionKey = rev,
            meta = payload.file,
            content = content,
            rawText = payload.text,
            tempFile = tempFile,
        )
    }
}
