package app.hsocial.mobile.features.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.FilePreviewTooLargeInfo
import app.hsocial.mobile.core.TransferClient
import app.hsocial.mobile.core.filePreviewTooLargeInfo
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.files.renderers.PreparedFilePreview
import app.hsocial.mobile.features.files.renderers.PreviewContentPreparer
import app.hsocial.mobile.features.files.renderers.PreviewRendererRegistry
import app.hsocial.mobile.features.files.renderers.RawTextPreviewView
import app.hsocial.mobile.features.files.renderers.shareFileViaSystemSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Base64
import java.util.UUID

private sealed interface FilePreviewState {
    data object Loading : FilePreviewState
    data class Ready(val preview: PreparedFilePreview) : FilePreviewState
    data class TooLarge(val info: FilePreviewTooLargeInfo) : FilePreviewState
    data class Failed(val message: String) : FilePreviewState
}

/**
 * 原生多格式文件与报告预览页：
 * 后台单遍解码 + 源码/预览切换 + 原件导出系统分享 + >8MB 超限下载引导（openExportTransfer）+ 作用域透传。
 */
@Composable
fun FilePreviewScreen(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    target: String,
    displayName: String,
    sessionId: String? = null,
    worktreePath: String? = null,
    projectId: String? = null,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember(hostId, target, sessionId, worktreePath, projectId) {
        mutableStateOf<FilePreviewState>(FilePreviewState.Loading)
    }
    var showRawSource by remember(hostId, target) { mutableStateOf(false) }
    var selectedSheetIndex by remember(hostId, target) { mutableIntStateOf(0) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var sharing by remember { mutableStateOf(false) }
    var downloadingLarge by remember(hostId, target) { mutableStateOf(false) }
    var downloadProgress by remember(hostId, target) { mutableFloatStateOf(0f) }
    var downloadError by remember(hostId, target) { mutableStateOf<String?>(null) }
    var downloadedFile by remember(hostId, target) { mutableStateOf<File?>(null) }
    val tempDirs = remember { mutableListOf<File>() }

    val hostName = remember(hostId, viaHostId) { model.hostDisplayName(hostId, viaHostId) }

    DisposableEffect(Unit) {
        onDispose {
            val dirs = tempDirs.toList()
            tempDirs.clear()
            dirs.forEach { runCatching { it.deleteRecursively() } }
        }
    }

    LaunchedEffect(hostId, viaHostId, target, sessionId, worktreePath, projectId, reloadTick) {
        state = FilePreviewState.Loading
        downloadError = null
        try {
            val payload = model.readRemoteFile(
                hostId = hostId,
                viaHostId = viaHostId,
                target = target,
                forceRefresh = reloadTick > 0,
                original = false,
                sessionId = sessionId,
                worktreePath = worktreePath,
                projectId = projectId,
            )
            val prepared = PreviewContentPreparer.prepare(hostId, target, payload, context.cacheDir)
            prepared.tempFile?.parentFile?.let { tempDirs.add(it) }
            state = FilePreviewState.Ready(prepared)
        } catch (e: Exception) {
            val tooLarge = e.filePreviewTooLargeInfo
            state = if (tooLarge != null) {
                FilePreviewState.TooLarge(tooLarge)
            } else {
                FilePreviewState.Failed(e.message ?: "无法读取文件")
            }
        }
    }

    fun triggerShare(preview: PreparedFilePreview) {
        if (sharing) return
        val existing = preview.tempFile?.takeIf { it.exists() }
        if (existing != null) {
            shareFileViaSystemSheet(context, existing, preview.meta.mime)
            return
        }
        sharing = true
        scope.launch {
            try {
                val orig = model.readRemoteFile(
                    hostId = hostId,
                    viaHostId = viaHostId,
                    target = target,
                    forceRefresh = false,
                    original = true,
                    sessionId = sessionId,
                    worktreePath = worktreePath,
                    projectId = projectId,
                )
                val saved = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "hsocial-share-${UUID.randomUUID()}").apply { mkdirs() }
                    tempDirs.add(dir)
                    val out = File(dir, PreviewContentPreparer.sanitizeFileName(orig.file.name))
                    val raw = orig.base64?.let { Base64.getDecoder().decode(it) }
                        ?: orig.text?.toByteArray(Charsets.UTF_8)
                        ?: throw IllegalStateException("原文件内容为空")
                    out.writeBytes(raw)
                    out
                }
                shareFileViaSystemSheet(context, saved, orig.file.mime)
            } catch (e: Exception) {
                model.showToast("exclamationmark.triangle.fill", e.message ?: "下载原件失败", true)
            } finally {
                sharing = false
            }
        }
    }

    fun triggerLargeDownload(info: FilePreviewTooLargeInfo) {
        if (downloadingLarge) return
        val cached = downloadedFile?.takeIf { it.exists() }
        if (cached != null) {
            shareFileViaSystemSheet(context, cached, info.file.mime)
            return
        }
        downloadingLarge = true
        downloadProgress = 0f
        downloadError = null
        scope.launch {
            try {
                val file = model.openExportTransfer(
                    hostId = hostId,
                    viaHostId = viaHostId,
                    target = info.downloadTarget,
                    sessionId = sessionId,
                    worktreePath = worktreePath,
                    projectId = projectId,
                    progress = { p -> downloadProgress = p.toFloat().coerceIn(0f, 1f) },
                )
                downloadedFile = file
                downloadProgress = 1f
                shareFileViaSystemSheet(context, file, info.file.mime)
            } catch (e: Exception) {
                downloadError = e.message ?: "下载文件失败"
                model.showToast("exclamationmark.triangle.fill", downloadError!!, true)
            } finally {
                downloadingLarge = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(c.app)) {
        // 顶栏
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            GlassCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                size = 40.dp,
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(displayName, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val ready = (state as? FilePreviewState.Ready)?.preview
                val tooLarge = (state as? FilePreviewState.TooLarge)?.info
                val sub = when {
                    ready != null -> "$hostName · ${ready.meta.kindLabel} · ${ready.meta.sizeText}"
                    tooLarge != null -> "$hostName · ${Format.byteCount(tooLarge.file.size)}"
                    else -> hostName
                }
                Text(sub, fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            val ready = (state as? FilePreviewState.Ready)?.preview
            if (ready != null && ready.canToggleRawSource) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(c.subtle)
                        .clickable { showRawSource = !showRawSource }
                        .padding(horizontal = 12.dp),
                ) {
                    Text(if (showRawSource) "预览" else "源码", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                }
            }
            if (ready != null) {
                GlassCircleButton(
                    icon = Icons.Rounded.Share,
                    contentDescription = "分享或保存原件",
                    size = 40.dp,
                    onClick = { triggerShare(ready) },
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (val st = state) {
                FilePreviewState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SquareSpinner(size = 24.dp)
                    }
                }
                is FilePreviewState.TooLarge -> {
                    val info = st.info
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize().background(c.desk).padding(20.dp),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 20.dp, padding = 22.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.subtle)
                                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp)),
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, tint = c.ink, modifier = Modifier.size(26.dp))
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("超过 8 MB 预览上限", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                Text(
                                    text = info.file.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.ink2,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${Format.byteCount(info.file.size)} · ${info.file.mime}",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = c.ink3,
                                )
                            }

                            if (info.canDownload) {
                                Text(
                                    text = "为保证连接流畅，超过 8 MB 的文件暂不在线展开预览。你可以直接加密下载到本地并保存或分享。",
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = c.ink3,
                                    textAlign = TextAlign.Center,
                                )

                                if (downloadingLarge || downloadProgress > 0f) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                        LinearProgressIndicator(
                                            progress = { downloadProgress.coerceIn(0f, 1f) },
                                            color = c.orange,
                                            trackColor = c.subtle,
                                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                                        )
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            Text(
                                                text = if (downloadedFile != null) "已下载到本地缓存" else "正在加密传输…",
                                                fontSize = 12.sp,
                                                color = c.ink3,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                text = "${(downloadProgress * 100).toInt()}%",
                                                fontSize = 12.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = c.ink2,
                                            )
                                        }
                                    }
                                }

                                if (!downloadError.isNullOrBlank()) {
                                    Text(downloadError!!, fontSize = 12.5.sp, color = c.danger, textAlign = TextAlign.Center)
                                }

                                SolidPrimaryButton(
                                    onClick = { triggerLargeDownload(info) },
                                    enabled = !downloadingLarge,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (downloadingLarge) {
                                        SquareSpinner(size = 16.dp, tint = c.onInkFill)
                                        Spacer(Modifier.width(8.dp))
                                        Text("下载中 ${(downloadProgress * 100).toInt()}%")
                                    } else {
                                        Icon(
                                            imageVector = if (downloadedFile != null) Icons.Rounded.Share else Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (downloadedFile != null) "打开 / 分享已下载文件" else "下载并保存 / 分享")
                                    }
                                }
                            } else {
                                Text(
                                    text = "该文件超过移动端单次直传上限（${Format.byteCount(TransferClient.maxSize.toLong())}），请在执行设备上直接查看。",
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = c.warning,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                is FilePreviewState.Failed -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(38.dp))
                        Text(st.message, fontSize = 14.5.sp, color = c.ink2, textAlign = TextAlign.Center)
                        SolidPrimaryButton(onClick = { reloadTick++ }, height = 42.dp) {
                            Text("重试")
                        }
                    }
                }
                is FilePreviewState.Ready -> {
                    if (showRawSource && st.preview.rawText != null) {
                        RawTextPreviewView(text = st.preview.rawText)
                    } else {
                        val plugin = remember(st.preview.revisionKey) {
                            PreviewRendererRegistry.shared.resolve(st.preview.content)
                        }
                        plugin.Render(
                            preview = st.preview,
                            selectedSheetIndex = selectedSheetIndex,
                            onSelectSheet = { selectedSheetIndex = it },
                            onShare = { triggerShare(st.preview) },
                        )
                    }
                }
            }
        }
    }
}
