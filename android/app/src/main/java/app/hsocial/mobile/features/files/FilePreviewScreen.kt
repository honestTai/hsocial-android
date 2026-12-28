package app.hsocial.mobile.features.files

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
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
    data class Failed(val message: String) : FilePreviewState
}

/**
 * 原生多格式文件与报告预览页（1:1 复刻 iOS FilePreviewView.swift）：
 * 后台单遍解码 + 源码/预览切换 + 原件导出系统分享 + 退出自动清理临时文件。
 */
@Composable
fun FilePreviewScreen(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    target: String,
    displayName: String,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var state by remember(hostId, target) { mutableStateOf<FilePreviewState>(FilePreviewState.Loading) }
    var showRawSource by remember(hostId, target) { mutableStateOf(false) }
    var selectedSheetIndex by remember(hostId, target) { mutableIntStateOf(0) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var sharing by remember { mutableStateOf(false) }
    val tempDirs = remember { mutableListOf<File>() }

    val hostName = remember(hostId, viaHostId) { model.hostDisplayName(hostId, viaHostId) }

    DisposableEffect(Unit) {
        onDispose {
            val dirs = tempDirs.toList()
            tempDirs.clear()
            dirs.forEach { runCatching { it.deleteRecursively() } }
        }
    }

    LaunchedEffect(hostId, viaHostId, target, reloadTick) {
        state = FilePreviewState.Loading
        try {
            val payload = model.readRemoteFile(
                hostId = hostId,
                viaHostId = viaHostId,
                target = target,
                forceRefresh = reloadTick > 0,
                original = false,
            )
            val prepared = PreviewContentPreparer.prepare(hostId, target, payload, context.cacheDir)
            prepared.tempFile?.parentFile?.let { tempDirs.add(it) }
            state = FilePreviewState.Ready(prepared)
        } catch (e: Exception) {
            state = FilePreviewState.Failed(e.message ?: "无法读取文件")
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
                val orig = model.readRemoteFile(hostId, viaHostId, target, forceRefresh = false, original = true)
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
                val sub = if (ready != null) "$hostName · ${ready.meta.kindLabel} · ${ready.meta.sizeText}" else hostName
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
                        CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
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
