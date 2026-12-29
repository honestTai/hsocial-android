package app.hsocial.mobile.features.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.InboxFile
import app.hsocial.mobile.core.InboxFileDeliveryState
import app.hsocial.mobile.core.TransferClient
import app.hsocial.mobile.core.TransferPurpose
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.files.renderers.shareFileViaSystemSheet
import app.hsocial.mobile.features.sessions.AttachedFilePill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * 跨会话与助理共享的附件草稿上传控制器（1:1 复刻 iOS FileDraft）。
 */
class FileDraftController(
    private val model: AppModel,
    private val scope: CoroutineScope,
    private val context: Context,
) {
    val files = mutableStateListOf<InboxFile>()
    var progress by mutableStateOf<Float?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var activeJob: Job? = null
    private var retryAction: (() -> Unit)? = null
    private var boundTargetId: String? = null

    val pills: List<AttachedFilePill>
        get() = files.map { AttachedFilePill(it.id, it.name) }

    val attachmentIds: List<String>
        get() = files.map { it.id }

    fun bindTarget(target: ControlTarget?) {
        if (boundTargetId != target?.id) {
            boundTargetId = target?.id
            clear()
        }
    }

    fun addExisting(file: InboxFile) {
        if (files.size >= 6 || files.any { it.id == file.id }) return
        files.add(file)
    }

    fun remove(id: String) {
        files.removeAll { it.id == id }
    }

    fun clear() {
        cancel()
        files.clear()
        error = null
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        progress = null
    }

    fun retry() {
        retryAction?.invoke()
    }

    fun uploadUri(target: ControlTarget, uri: Uri, attachToDraft: Boolean = true, onUploaded: ((InboxFile) -> Unit)? = null) {
        if (attachToDraft && files.size >= 6) {
            error = "单条消息最多附加 6 个文件"
            return
        }
        val reqId = UUID.randomUUID().toString()
        fun run() {
            activeJob?.cancel()
            error = null
            progress = 0.01f
            retryAction = { run() }
            activeJob = scope.launch {
                var tempFile: File? = null
                try {
                    tempFile = copyUriToTempFile(context, uri)
                    val uploaded = model.transfers(target).upload(
                        file = tempFile,
                        requestId = reqId,
                        purpose = if (attachToDraft) TransferPurpose.ATTACHMENT else TransferPurpose.INBOX,
                    ) { p ->
                        progress = p.toFloat().coerceIn(0f, 1f)
                    }
                    if (attachToDraft) addExisting(uploaded)
                    progress = null
                    retryAction = null
                    onUploaded?.invoke(uploaded)
                } catch (e: CancellationException) {
                    progress = null
                } catch (e: Exception) {
                    progress = null
                    error = e.message ?: "上传失败"
                } finally {
                    tempFile?.parentFile?.deleteRecursively()
                }
            }
        }
        run()
    }
}

private suspend fun copyUriToTempFile(context: Context, uri: Uri): File = withContext(Dispatchers.IO) {
    val name = resolveDisplayName(context, uri)
    val safeName = if (TransferClient.safeFilename(name)) name else "upload-${System.currentTimeMillis()}.bin"
    val dir = File(context.cacheDir, "hsocial-upload-${UUID.randomUUID()}").apply { mkdirs() }
    val out = File(dir, safeName)
    context.contentResolver.openInputStream(uri)?.use { input ->
        out.outputStream().use { output -> input.copyTo(output) }
    } ?: throw IllegalStateException("无法读取所选文件")
    out
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val n = cursor.getString(idx)
                if (!n.isNullOrBlank()) return n
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank) ?: "file.bin"
}

/**
 * 双向文件互传与收件箱弹层（1:1 复刻 iOS DeviceInboxView.swift）：
 * - choose != null 时为附件选择模式；
 * - choose == null 时为互传管理模式（发送文件、下载保存、删除、下载共享原件）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceInboxSheet(
    model: AppModel,
    target: ControlTarget,
    choose: ((InboxFile) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val draft = remember(target.id) { FileDraftController(model, scope, context) }

    var inboxFiles by remember(target.id) { mutableStateOf<List<InboxFile>>(emptyList()) }
    var loading by remember(target.id) { mutableStateOf(true) }
    var issue by remember(target.id) { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf<Triple<String, String, Float>?>(null) }
    var activeDownloadJob by remember { mutableStateOf<Job?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    val uiTick by model.uiTick.collectAsState()
    val receiptRev = model.transferReceipts.revision
    val inboxRevision = model.runtime(target.viaHostId ?: target.hostId)?.inboxRevision ?: 0
    val sharedExports = remember(model.allFiles, target.hostId) {
        model.allFiles.filter { it.hostId == target.hostId }
    }
    val transferFiles = remember(inboxFiles) { inboxFiles.filterNot { it.isAttachment } }
    val attachmentFiles = remember(inboxFiles) { inboxFiles.filter { it.isAttachment } }
    val statusSummary = remember(transferFiles, target.hostId, receiptRev, uiTick) {
        var pending = 0
        var verified = 0
        for (file in transferFiles) {
            when (model.inboxDeliveryState(target.hostId, file)) {
                is InboxFileDeliveryState.Pending, is InboxFileDeliveryState.Paused -> pending++
                is InboxFileDeliveryState.Verified -> verified++
                is InboxFileDeliveryState.Uploaded, is InboxFileDeliveryState.Attachment -> Unit
            }
        }
        buildList {
            if (pending > 0) add("待保存 $pending")
            if (verified > 0) add("已保存 $verified")
        }.joinToString(" · ")
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            draft.uploadUri(target, uri, attachToDraft = false) {
                model.showToast("checkmark.circle.fill", "已发送到 ${target.name}")
                reloadTick++
            }
        }
    }

    LaunchedEffect(target.id, reloadTick, inboxRevision) {
        loading = true
        issue = null
        try {
            inboxFiles = model.transfers(target).list()
            if (target.viaHostId == null) {
                launch { model.refreshInbox(target.hostId) }
            }
        } catch (e: Exception) {
            issue = e.message ?: "无法读取收件箱"
        } finally {
            loading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (draft.progress == null && downloadProgress == null) {
                draft.cancel()
                onDismiss()
            }
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = {
                    draft.cancel()
                    activeDownloadJob?.cancel()
                    activeDownloadJob = null
                    downloadProgress = null
                    onDismiss()
                }) { Text("关闭", color = c.ink2) }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(if (choose != null) "选择收件箱附件" else "文件互传", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text("${target.name} · ${target.routeCaption}", fontSize = 11.5.sp, color = c.ink3)
                }
                TextButton(onClick = { reloadTick++ }) { Text("刷新", color = c.link) }
            }

            if (choose == null && target.canConfirmWrites) {
                SolidPrimaryButton(
                    enabled = target.usable && draft.progress == null,
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("发送文件到此设备")
                }
                val totalSpoolBytes = remember(inboxFiles) { inboxFiles.sumOf { it.size.toLong() } }
                val spoolUsage = remember(totalSpoolBytes) {
                    val mib = totalSpoolBytes / (1024.0 * 1024.0)
                    val used = when {
                        totalSpoolBytes <= 0L -> "0"
                        mib < 0.1 -> "0.1"
                        mib >= 100.0 -> "${mib.toInt()}"
                        else -> "%.1f".format(mib)
                    }
                    "暂存空间 $used / 512 MiB"
                }
                Text("单文件上限 64 MiB · $spoolUsage", fontSize = 11.5.sp, color = c.ink3)
            }

            draft.progress?.let { p ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.weight(1f), color = c.orange)
                    Text("上传 ${(p * 100).toInt()}%", fontSize = 12.sp, color = c.ink3)
                    Text("取消", fontSize = 12.sp, color = c.danger, modifier = Modifier.clickable { draft.cancel() })
                }
            }
            draft.error?.let { err ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(err, fontSize = 12.5.sp, color = c.danger, modifier = Modifier.weight(1f))
                    Text("重试", fontSize = 12.5.sp, color = c.link, modifier = Modifier.clickable { draft.retry() })
                }
            }
            downloadProgress?.let { (_, name, p) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.weight(1f), color = c.link)
                    Text("下载 $name ${(p * 100).toInt()}%", fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "取消",
                        fontSize = 12.sp,
                        color = c.danger,
                        modifier = Modifier.clickable {
                            activeDownloadJob?.cancel()
                            activeDownloadJob = null
                            downloadProgress = null
                        },
                    )
                }
            }
            issue?.let { Text(it, fontSize = 13.sp, color = c.danger) }

            val onClickFile: (InboxFile, InboxFileDeliveryState) -> Unit = { file, delivery ->
                if (choose != null) {
                    choose(file)
                    onDismiss()
                } else {
                    activeDownloadJob = scope.launch {
                        val initialProgress = when (delivery) {
                            is InboxFileDeliveryState.Paused ->
                                if (delivery.totalBytes > 0) delivery.downloadedBytes.toFloat() / delivery.totalBytes else 0.02f
                            else -> 0.02f
                        }
                        downloadProgress = Triple(file.id, file.name, initialProgress)
                        try {
                            val local = model.transfers(target).download(
                                file = file,
                                receiptStore = model.transferReceipts,
                            ) { p ->
                                downloadProgress = Triple(file.id, file.name, p.toFloat())
                            }
                            downloadProgress = null
                            activeDownloadJob = null
                            shareFileViaSystemSheet(context, local)
                        } catch (_: CancellationException) {
                            downloadProgress = null
                            activeDownloadJob = null
                        } catch (e: Exception) {
                            downloadProgress = null
                            activeDownloadJob = null
                            model.showToast("exclamationmark.triangle.fill", e.message ?: "下载失败", true)
                        }
                    }
                }
            }
            val onRemoveFile: (InboxFile) -> Unit = { file ->
                scope.launch {
                    runCatching { model.transfers(target).remove(file) }
                        .onSuccess { reloadTick++ }
                        .onFailure { model.showToast("trash", it.message ?: "删除失败", true) }
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("收件箱 (${transferFiles.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                        Spacer(Modifier.weight(1f))
                        if (choose == null && statusSummary.isNotEmpty()) {
                            Text(statusSummary, fontSize = 11.5.sp, color = c.ink3)
                        }
                    }
                }
                if (loading && inboxFiles.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
                        }
                    }
                } else if (transferFiles.isEmpty()) {
                    item {
                        Text("暂无跨设备互传文件", fontSize = 13.5.sp, color = c.ink3, modifier = Modifier.padding(vertical = 12.dp))
                    }
                } else {
                    items(transferFiles, key = { it.id }) { file ->
                        val delivery = remember(file, target.hostId, receiptRev, uiTick) {
                            model.inboxDeliveryState(target.hostId, file)
                        }
                        InboxFileRowCard(
                            file = file,
                            delivery = delivery,
                            activeDownload = downloadProgress?.takeIf { it.first == file.id },
                            busy = downloadProgress != null,
                            pickerMode = choose != null,
                            canRemove = target.canConfirmWrites && file.canRemove == true,
                            onClick = { onClickFile(file, delivery) },
                            onClearPaused = { model.clearPausedDownload(target.hostId, file) },
                            onRemove = { onRemoveFile(file) },
                        )
                    }
                }

                if (attachmentFiles.isNotEmpty()) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            Text("聊天附件 (${attachmentFiles.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                            Spacer(Modifier.weight(1f))
                            if (choose == null) {
                                Text("不计入互传提醒", fontSize = 11.5.sp, color = c.ink3)
                            }
                        }
                    }
                    items(attachmentFiles, key = { "att_${it.id}" }) { file ->
                        val delivery = remember(file, target.hostId, receiptRev, uiTick) {
                            model.inboxDeliveryState(target.hostId, file)
                        }
                        InboxFileRowCard(
                            file = file,
                            delivery = delivery,
                            activeDownload = downloadProgress?.takeIf { it.first == file.id },
                            busy = downloadProgress != null,
                            pickerMode = choose != null,
                            canRemove = target.canConfirmWrites && file.canRemove == true,
                            onClick = { onClickFile(file, delivery) },
                            onClearPaused = { model.clearPausedDownload(target.hostId, file) },
                            onRemove = { onRemoveFile(file) },
                        )
                    }
                }

                if (choose == null && sharedExports.isNotEmpty()) {
                    item { Text("下载共享原件 (${sharedExports.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(top = 8.dp)) }
                    items(sharedExports.take(30), key = { "exp_${it.id}" }) { exp ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.card)
                                .clickable(enabled = downloadProgress == null) {
                                    activeDownloadJob = scope.launch {
                                        downloadProgress = Triple("exp_${exp.id}", exp.file.name, 0.02f)
                                        try {
                                            val client = model.transfers(target)
                                            val handle = client.original(exp.file.relPath)
                                            val local = client.download(handle) { p ->
                                                downloadProgress = Triple("exp_${exp.id}", exp.file.name, p.toFloat())
                                            }
                                            downloadProgress = null
                                            activeDownloadJob = null
                                            shareFileViaSystemSheet(context, local, exp.file.mime)
                                        } catch (_: CancellationException) {
                                            downloadProgress = null
                                            activeDownloadJob = null
                                        } catch (e: Exception) {
                                            downloadProgress = null
                                            activeDownloadJob = null
                                            model.showToast("exclamationmark.triangle.fill", e.message ?: "下载原件失败", true)
                                        }
                                    }
                                }
                                .padding(12.dp),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = c.ok, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exp.file.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${exp.file.kindLabel} · ${exp.file.sizeText}", fontSize = 12.sp, color = c.ink3)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxFileRowCard(
    file: InboxFile,
    delivery: InboxFileDeliveryState,
    activeDownload: Triple<String, String, Float>?,
    busy: Boolean,
    pickerMode: Boolean,
    canRemove: Boolean,
    onClick: () -> Unit,
    onClearPaused: () -> Unit,
    onRemove: () -> Unit,
) {
    val c = Theme.colors
    val isDownloading = activeDownload != null
    val subtitle = when {
        isDownloading -> "${file.sizeText} · 正在分块下载并校验 SHA-256（${(activeDownload.third * 100).toInt()}%）"
        delivery is InboxFileDeliveryState.Verified -> {
            val whenText = Format.relativeInstant(Instant.ofEpochMilli(delivery.verifiedAtMs))
            if (whenText.isEmpty()) "${file.sizeText} · SHA-256 已校验" else "${file.sizeText} · ${whenText}已校验"
        }
        delivery is InboxFileDeliveryState.Paused ->
            "已接收 ${formatByteSize(delivery.downloadedBytes)} / ${file.sizeText} · 点击续传"
        delivery is InboxFileDeliveryState.Pending && !file.sender.isNullOrBlank() ->
            "${file.sizeText} · 来自 ${file.sender}"
        delivery is InboxFileDeliveryState.Attachment && !file.sender.isNullOrBlank() ->
            "${file.sizeText} · ${file.sender}"
        else -> file.sizeText
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(c.card)
            .clickable(enabled = !busy, onClick = onClick)
            .padding(12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            FileTypeIconBadge(name = file.name)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        file.name,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!pickerMode) {
                        InboxStatusPill(
                            delivery = delivery,
                            downloadingProgress = activeDownload?.third,
                        )
                    }
                }
                Text(subtitle, fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!pickerMode && delivery is InboxFileDeliveryState.Paused && !isDownloading) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "续传", tint = c.orange, modifier = Modifier.size(20.dp))
                IconButton(
                    onClick = onClearPaused,
                    modifier = Modifier.size(30.dp),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "放弃断点", tint = c.ink3, modifier = Modifier.size(16.dp))
                }
            } else if (!pickerMode && delivery is InboxFileDeliveryState.Pending && !isDownloading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.desk)
                        .border(0.75.dp, c.line, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text("保存", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink)
                }
            } else if (!pickerMode && canRemove) {
                IconButton(onClick = onRemove) {
                    Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = c.danger, modifier = Modifier.size(18.dp))
                }
            } else if (!pickerMode) {
                Icon(Icons.Rounded.Download, contentDescription = "保存", tint = if (delivery is InboxFileDeliveryState.Verified) c.ink3 else c.link, modifier = Modifier.size(18.dp))
            }
        }
        if (!pickerMode && delivery is InboxFileDeliveryState.Paused && delivery.totalBytes > 0 && !isDownloading) {
            LinearProgressIndicator(
                progress = { delivery.downloadedBytes.toFloat() / delivery.totalBytes },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = c.orange,
                trackColor = c.subtle,
            )
        }
    }
}

@Composable
private fun FileTypeIconBadge(name: String) {
    val ext = name.substringAfterLast('.', "").lowercase()
    val (bg, icon, textBadge) = when (ext) {
        "png", "jpg", "jpeg", "webp", "gif", "heic", "heif", "bmp", "svg", "avif" ->
            Triple(Color(0xFF3B82F6), Icons.Rounded.Image, null)
        "pdf" -> Triple(Color(0xFFEF4444), null, "PDF")
        "xlsx", "xls", "csv", "tsv", "numbers", "ods" ->
            Triple(Color(0xFF16A34A), Icons.Rounded.TableChart, null)
        "zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar", "dmg" ->
            Triple(Color(0xFF71717A), null, "ZIP")
        "mp4", "mov", "webm", "mkv", "avi", "m4v" ->
            Triple(Color(0xFF2563EB), null, "MP4")
        "mp3", "wav", "m4a", "flac", "ogg", "aac", "opus" ->
            Triple(Color(0xFF7C3AED), null, "MP3")
        "ts", "tsx", "js", "jsx", "py", "rs", "go", "swift", "kt", "json", "yaml", "yml", "md", "html", "css", "sh" ->
            Triple(Color(0xFFD97706), null, "</>")
        else -> Triple(Color(0xFF64748B), Icons.Rounded.Description, null)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg),
    ) {
        if (textBadge != null) {
            Text(textBadge, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun InboxStatusPill(
    delivery: InboxFileDeliveryState,
    downloadingProgress: Float?,
) {
    val c = Theme.colors
    val (label, fg, bg) = when {
        downloadingProgress != null -> Triple("下载中 ${(downloadingProgress * 100).toInt()}%", c.link, c.link.copy(alpha = 0.12f))
        delivery is InboxFileDeliveryState.Verified -> Triple("已保存 · 已校验", c.ok, c.ok.copy(alpha = 0.12f))
        delivery is InboxFileDeliveryState.Paused -> {
            val pct = if (delivery.totalBytes > 0) ((delivery.downloadedBytes.toDouble() / delivery.totalBytes) * 100).toInt() else 0
            Triple("断点暂停 · $pct%", c.orange, c.orange.copy(alpha = 0.14f))
        }
        delivery is InboxFileDeliveryState.Pending -> Triple("待保存", c.link, c.link.copy(alpha = 0.12f))
        delivery is InboxFileDeliveryState.Attachment -> Triple("聊天附件", c.ink3, c.subtle)
        else -> Triple("我发送的", c.ink3, c.subtle)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(label, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
    }
}

private fun formatByteSize(bytes: Int): String = when {
    bytes < 1000 -> "$bytes B"
    bytes < 1_000_000 -> "%.1f KB".format(bytes / 1000.0)
    else -> "%.1f MB".format(bytes / 1_000_000.0)
}
