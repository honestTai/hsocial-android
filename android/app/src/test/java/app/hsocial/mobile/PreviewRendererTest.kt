package app.hsocial.mobile

import app.hsocial.mobile.core.RemoteFileMeta
import app.hsocial.mobile.core.RemoteFilePayload
import app.hsocial.mobile.features.files.renderers.FilePreviewRendererPlugin
import app.hsocial.mobile.features.files.renderers.PreparedFilePreview
import app.hsocial.mobile.features.files.renderers.PreparedPreviewContent
import app.hsocial.mobile.features.files.renderers.PreviewContentPreparer
import app.hsocial.mobile.features.files.renderers.PreviewRendererRegistry
import androidx.compose.runtime.Composable
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewRendererTest {
    @Test
    fun registryResolvesBuiltinAndSupportsPriorityOverride() {
        val registry = PreviewRendererRegistry()
        val md = PreparedPreviewContent.Markdown("# Hello")
        assertEquals("markdown", registry.resolve(md).id)

        val custom = object : FilePreviewRendererPlugin {
            override val id = "custom_md"
            override fun canRender(content: PreparedPreviewContent) = content is PreparedPreviewContent.Markdown
            @Composable override fun Render(preview: PreparedFilePreview, selectedSheetIndex: Int, onSelectSheet: (Int) -> Unit, onShare: () -> Unit) = Unit
        }
        registry.register(custom, priority = true)
        assertEquals("custom_md", registry.resolve(md).id)
    }

    @Test
    fun wrapHtmlInjectsViewportAndHandlesSvg() {
        val plain = "<html><head><title>T</title></head><body>Hi</body></html>"
        val wrapped = PreviewContentPreparer.wrapHtml(plain, isSvg = false)
        assertTrue(wrapped.contains("name=\"viewport\""))

        val existing = "<html><head><meta name=\"viewport\" content=\"width=device-width\"></head><body>Hi</body></html>"
        assertEquals(existing, PreviewContentPreparer.wrapHtml(existing, isSvg = false))

        val svg = PreviewContentPreparer.wrapHtml("<svg></svg>", isSvg = true)
        assertTrue(svg.contains("max-width:100%"))
        assertTrue(svg.contains("<svg></svg>"))
    }

    @Test
    fun preparerAppliesCsv500RowBudget() = runBlocking {
        val csv = buildString {
            append("a,b,c\n")
            for (i in 1..650) append("$i,val$i,ok\n")
        }
        val meta = RemoteFileMeta(
            id = "f1",
            name = "big.csv",
            relPath = "exports/big.csv",
            ext = "csv",
            kind = "csv",
            mime = "text/csv",
            size = csv.length.toDouble(),
            updatedAt = "2026-12-27T00:00:00Z",
        )
        val payload = RemoteFilePayload(file = meta, encoding = "utf8", text = csv)
        val prepared = PreviewContentPreparer.prepare("h1", "exports/big.csv", payload, cacheDir = null)
        val sheet = prepared.content as PreparedPreviewContent.Spreadsheet
        assertTrue(sheet.truncated)
        assertEquals(500, sheet.sheets.first().rows.size)
        assertTrue(prepared.canToggleRawSource)
    }
}
