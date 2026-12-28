package app.hsocial.mobile.features.files.renderers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import app.hsocial.mobile.core.PresentationSlide
import app.hsocial.mobile.core.XlsxSheetData
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.MarkdownText
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 原生多格式预览视图集合（1:1 复刻 iOS NativePreviewViews.swift）：
 * Markdown / PPTX / RawText / Spreadsheet / WebView(HTML+SVG) / PdfRenderer / ZoomableImage / Document / Share。
 */
@Composable
fun MarkdownArtifactPreviewView(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        MarkdownText(text = text, lazy = true, selectable = true)
    }
}

@Composable
fun PptxSlideListView(slides: List<PresentationSlide>, totalSlides: Int) {
    val c = Theme.colors
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text(
                text = "幻灯片文字预览 · ${slides.size} / $totalSlides 页",
                fontSize = 12.5.sp,
                color = c.ink3,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        items(slides, key = { it.index }) { slide ->
            var expandNotes by remember(slide.index) { mutableStateOf(false) }
            SelectionContainer {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .surfaceCard(radius = 18.dp, padding = 14.dp),
                ) {
                    Text(
                        text = "${slide.index}. ${slide.title}",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.ink,
                    )
                    slide.bullets.forEach { bullet ->
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("•", color = c.ink3, fontWeight = FontWeight.Bold)
                            Text(bullet, fontSize = 14.5.sp, lineHeight = 20.sp, color = c.prose, modifier = Modifier.weight(1f))
                        }
                    }
                    val notes = slide.notes?.trim().orEmpty()
                    if (notes.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                        val collapsed = notes.length > 220 && !expandNotes
                        Text(
                            text = if (collapsed) notes.take(220) + "…" else notes,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = c.ink2,
                        )
                        if (notes.length > 220) {
                            TextButton(onClick = { expandNotes = !expandNotes }, contentPadding = PaddingValues(0.dp)) {
                                Text(if (expandNotes) "收起演讲备注" else "展开演讲备注", fontSize = 12.5.sp, color = c.link)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RawTextPreviewView(text: String) {
    val c = Theme.colors
    SelectionContainer {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(c.codeBlock)
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            Text(
                text = text,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace,
                color = c.ink,
            )
        }
    }
}

@Composable
fun NativeSpreadsheetView(
    sheets: List<XlsxSheetData>,
    truncated: Boolean,
    selectedSheetIndex: Int,
    onSelectSheet: (Int) -> Unit,
) {
    val c = Theme.colors
    val safeIndex = selectedSheetIndex.coerceIn(0, maxOf(0, sheets.lastIndex))
    val active = sheets.getOrNull(safeIndex)
    val hScroll = rememberScrollState()

    Column(modifier = Modifier.fillMaxSize()) {
        if (sheets.size > 1) {
            FilterTabs(
                selection = safeIndex,
                items = sheets.mapIndexed { idx, s -> idx to s.name },
                onSelect = onSelectSheet,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        if (active == null || active.rows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("当前工作表为空", fontSize = 14.sp, color = c.ink3)
            }
            return
        }
        val colCount = active.rows.maxOfOrNull { it.size } ?: 0
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(active.rows) { rowIdx, row ->
                val isHeader = rowIdx == 0
                val rowBg = when {
                    isHeader -> c.subtle
                    rowIdx % 2 == 0 -> c.card
                    else -> c.desk
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(rowBg)
                        .horizontalScroll(hScroll),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(36.dp)
                            .height(42.dp)
                            .border(0.5.dp, c.lineSubtle),
                    ) {
                        Text(
                            text = if (isHeader) "#" else "$rowIdx",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = c.faint,
                        )
                    }
                    for (col in 0 until colCount) {
                        val cell = row.getOrNull(col).orEmpty()
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .width(148.dp)
                                .height(42.dp)
                                .border(0.5.dp, c.lineSubtle)
                                .padding(horizontal = 8.dp),
                        ) {
                            Text(
                                text = cell,
                                fontSize = 12.5.sp,
                                fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isHeader) c.ink else c.prose,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (truncated) {
                item {
                    Text(
                        text = "为保持流畅仅预览前 ${PreviewContentPreparer.MAX_SPREADSHEET_ROWS} 行 × ${PreviewContentPreparer.MAX_SPREADSHEET_COLUMNS} 列，完整内容请分享保存原件。",
                        fontSize = 12.sp,
                        color = c.ink3,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebHtmlPreviewView(html: String, isSvg: Boolean, revisionKey: String) {
    var loadedRevision by remember { mutableStateOf("") }
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = !isSvg
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                settings.allowUniversalAccessFromFileURLs = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val uri = request?.url ?: return false
                        if (uri.scheme == "http" || uri.scheme == "https") {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                            return true
                        }
                        return false
                    }
                }
            }
        },
        update = { webView ->
            if (loadedRevision != revisionKey) {
                loadedRevision = revisionKey
                webView.loadDataWithBaseURL("https://hsocial.local/", html, "text/html", "utf-8", null)
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

private class LazyPdfDocument(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) {
    val pageCount: Int = renderer.pageCount
    private val mutex = Mutex()
    @Volatile
    private var closed = false

    suspend fun renderPage(index: Int): Pair<Bitmap, Float>? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (closed || index !in 0 until pageCount) return@withLock null
            renderer.openPage(index).use { page ->
                val rawW = page.width.coerceAtLeast(1)
                val rawH = page.height.coerceAtLeast(1)
                val scale = minOf(2f, 1400f / rawW, 2000f / rawH).coerceAtLeast(0.5f)
                val w = (rawW * scale).toInt().coerceAtLeast(1)
                val h = (rawH * scale).toInt().coerceAtLeast(1)
                // 使用 RGB_565 节省 50% 显存，搭配有界分页缓存彻底避免多页 PDF OOM
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp to (rawW.toFloat() / rawH.toFloat())
            }
        }
    }

    suspend fun closeAsync() {
        mutex.withLock {
            if (closed) return@withLock
            closed = true
            runCatching { renderer.close() }
            runCatching { pfd.close() }
        }
    }

    fun closeBlocking() {
        closed = true
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }
}

@Composable
fun NativePdfPreviewView(file: File, revisionKey: String) {
    val c = Theme.colors
    var doc by remember(revisionKey) { mutableStateOf<LazyPdfDocument?>(null) }
    var error by remember(revisionKey) { mutableStateOf<String?>(null) }
    val pageCache = remember(revisionKey) { mutableStateMapOf<Int, Bitmap>() }
    val pageRatios = remember(revisionKey) { mutableStateMapOf<Int, Float>() }
    val accessOrder = remember(revisionKey) { ArrayDeque<Int>() }
    val maxCachedPages = 6

    LaunchedEffect(revisionKey) {
        doc = null
        error = null
        pageCache.clear()
        pageRatios.clear()
        accessOrder.clear()
        try {
            doc = withContext(Dispatchers.IO) {
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    LazyPdfDocument(pfd, PdfRenderer(pfd))
                } catch (t: Throwable) {
                    runCatching { pfd.close() }
                    throw t
                }
            }
        } catch (e: Throwable) {
            error = e.message ?: "无法渲染 PDF 文档"
        }
    }

    DisposableEffect(revisionKey) {
        onDispose {
            val toClose = doc
            doc = null
            pageCache.clear()
            accessOrder.clear()
            toClose?.closeBlocking()
        }
    }

    when {
        error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(error!!, color = c.danger, fontSize = 14.sp)
        }
        doc == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
        }
        else -> {
            val activeDoc = doc!!
            if (activeDoc.pageCount <= 0) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("PDF 文档为空", color = c.ink3, fontSize = 14.sp)
                }
                return
            }
            LazyColumn(
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(count = activeDoc.pageCount, key = { it }) { idx ->
                    val bmp = pageCache[idx]
                    val ratio = pageRatios[idx] ?: 0.707f

                    LaunchedEffect(revisionKey, idx, bmp == null) {
                        if (bmp != null) return@LaunchedEffect
                        val rendered = runCatching { activeDoc.renderPage(idx) }.getOrNull() ?: return@LaunchedEffect
                        val (bitmap, aspect) = rendered
                        pageRatios[idx] = aspect
                        pageCache[idx] = bitmap
                        accessOrder.remove(idx)
                        accessOrder.addLast(idx)
                        while (accessOrder.size > maxCachedPages) {
                            val oldest = accessOrder.removeFirst()
                            if (oldest != idx) {
                                pageCache.remove(oldest)
                            }
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "第 ${idx + 1} 页",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(0.5.dp, c.line, RoundedCornerShape(10.dp)),
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(ratio)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .border(0.5.dp, c.line, RoundedCornerShape(10.dp)),
                            ) {
                                CircularProgressIndicator(strokeWidth = 1.8.dp, color = c.ink3, modifier = Modifier.size(22.dp))
                            }
                        }
                        Text("${idx + 1} / ${activeDoc.pageCount}", fontSize = 11.sp, color = c.ink3, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ZoomableImagePreviewView(bitmap: Bitmap) {
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(Theme.colors.desk)
            .pointerInput(bitmap) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.6f
                        }
                    },
                )
            }
            .pointerInput(bitmap) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    offset = if (nextScale <= 1.01f) Offset.Zero else offset + pan
                }
            },
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "图片预览",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                ),
        )
    }
}

@Composable
fun DocumentOpenFallbackView(fileName: String, mime: String, onShare: () -> Unit) {
    UnsupportedFileView(
        fileName = fileName,
        message = "已就绪（$mime）。点击下方使用系统应用打开或保存原件。",
        onShare = onShare,
    )
}

@Composable
fun UnsupportedFileView(fileName: String, message: String, onShare: () -> Unit) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
    ) {
        Icon(Icons.Rounded.Description, contentDescription = null, tint = c.ink3, modifier = Modifier.size(44.dp))
        Text(fileName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, textAlign = TextAlign.Center)
        Text(message, fontSize = 13.5.sp, color = c.ink2, textAlign = TextAlign.Center, lineHeight = 20.sp)
        Spacer(Modifier.height(6.dp))
        SolidPrimaryButton(onClick = onShare, height = 44.dp) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("分享 / 打开方式")
        }
    }
}

fun shareFileViaSystemSheet(context: Context, file: File, mime: String = "*/*") {
    val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime.ifBlank { "*/*" }
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(
        Intent.createChooser(intent, "分享或保存文件").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}
