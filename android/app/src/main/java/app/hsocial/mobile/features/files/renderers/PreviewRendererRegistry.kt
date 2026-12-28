package app.hsocial.mobile.features.files.renderers

import androidx.compose.runtime.Composable

/**
 * 可插拔文件预览渲染器注册表（1:1 复刻 iOS PreviewRendererRegistry.swift，9 个内置插件按优先级解析）。
 */
interface FilePreviewRendererPlugin {
    val id: String
    fun canRender(content: PreparedPreviewContent): Boolean

    @Composable
    fun Render(
        preview: PreparedFilePreview,
        selectedSheetIndex: Int,
        onSelectSheet: (Int) -> Unit,
        onShare: () -> Unit,
    )
}

class PreviewRendererRegistry(
    initialPlugins: List<FilePreviewRendererPlugin> = defaultPlugins(),
) {
    private val plugins = initialPlugins.toMutableList()

    fun register(plugin: FilePreviewRendererPlugin, priority: Boolean = true) {
        plugins.removeAll { it.id == plugin.id }
        if (priority) plugins.add(0, plugin) else plugins.add(plugin)
    }

    fun resolve(content: PreparedPreviewContent): FilePreviewRendererPlugin =
        plugins.firstOrNull { it.canRender(content) } ?: UnsupportedPreviewRenderer

    companion object {
        val shared = PreviewRendererRegistry()

        fun defaultPlugins(): List<FilePreviewRendererPlugin> = listOf(
            PptxPreviewRenderer,
            SpreadsheetPreviewRenderer,
            MarkdownPreviewRenderer,
            WebPreviewRenderer,
            PdfPreviewRenderer,
            DocumentPreviewRenderer,
            ImagePreviewRenderer,
            RawTextPreviewRenderer,
            UnsupportedPreviewRenderer,
        )
    }
}

object PptxPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "pptx"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Pptx

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Pptx
        PptxSlideListView(slides = c.slides, totalSlides = c.totalSlides)
    }
}

object SpreadsheetPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "spreadsheet"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Spreadsheet

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Spreadsheet
        NativeSpreadsheetView(
            sheets = c.sheets,
            truncated = c.truncated,
            selectedSheetIndex = selectedSheetIndex,
            onSelectSheet = onSelectSheet,
        )
    }
}

object MarkdownPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "markdown"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Markdown

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Markdown
        MarkdownArtifactPreviewView(text = c.text)
    }
}

object WebPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "web"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Web

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Web
        WebHtmlPreviewView(html = c.html, isSvg = c.isSvg, revisionKey = preview.revisionKey)
    }
}

object PdfPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "pdf"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Pdf

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Pdf
        NativePdfPreviewView(file = c.file, revisionKey = preview.revisionKey)
    }
}

object DocumentPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "quicklook"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Document

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Document
        DocumentOpenFallbackView(fileName = preview.meta.name, mime = c.mime, onShare = onShare)
    }
}

object ImagePreviewRenderer : FilePreviewRendererPlugin {
    override val id = "image"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Image

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.Image
        ZoomableImagePreviewView(bitmap = c.bitmap)
    }
}

object RawTextPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "raw_text"
    override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.RawText

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val c = preview.content as PreparedPreviewContent.RawText
        RawTextPreviewView(text = c.text)
    }
}

object UnsupportedPreviewRenderer : FilePreviewRendererPlugin {
    override val id = "unsupported"
    override fun canRender(content: PreparedPreviewContent) = true

    @Composable
    override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) {
        val msg = (preview.content as? PreparedPreviewContent.Unsupported)?.message
            ?: "此文件格式暂不支持内置预览"
        UnsupportedFileView(fileName = preview.meta.name, message = msg, onShare = onShare)
    }
}
