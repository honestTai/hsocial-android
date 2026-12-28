package app.hsocial.mobile.features.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.launch
import java.util.Locale

private enum class KindFilter(val label: String) {
    All("全部"),
    Docs("报告/文档"),
    Sheets("表格"),
    Web("网页/图表"),
    Images("图片");

    fun matches(kind: String): Boolean = when (this) {
        All -> true
        Docs -> kind in setOf("markdown", "pdf", "docx", "pptx", "text", "json")
        Sheets -> kind in setOf("xlsx", "csv")
        Web -> kind in setOf("html", "svg")
        Images -> kind == "image"
    }
}

/**
 * 跨设备报告与导出文件列表页（1:1 复刻 iOS ReportsFilesView.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsFilesScreen(
    model: AppModel,
    initialHostId: String? = null,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()

    var query by remember { mutableStateOf("") }
    var selectedHostId by remember(initialHostId) { mutableStateOf(initialHostId) }
    var kindFilter by remember { mutableStateOf(KindFilter.All) }
    var showTransferMenu by remember { mutableStateOf(false) }
    var transferTarget by remember { mutableStateOf<ControlTarget?>(null) }

    val targets = model.controlTargets
    val allFiles = model.allFiles
    val receiptRev = model.transferReceipts.revision
    val totalPendingInbox = remember(uiTick, receiptRev) { model.totalPendingInboxCount }

    val countByHost = remember(allFiles, uiTick) {
        allFiles.groupingBy { it.hostId }.eachCount()
    }
    val deviceOptions = remember(targets, countByHost) {
        targets.filter { (countByHost[it.hostId] ?: 0) > 0 || it.online }
    }

    val filtered = remember(allFiles, selectedHostId, kindFilter, query, uiTick) {
        val q = query.trim().lowercase(Locale.ROOT)
        allFiles.filter { item ->
            (selectedHostId == null || item.hostId == selectedHostId) &&
                kindFilter.matches(item.file.kind) &&
                (q.isEmpty() ||
                    item.file.name.lowercase(Locale.ROOT).contains(q) ||
                    item.hostName.lowercase(Locale.ROOT).contains(q) ||
                    item.file.projectName.orEmpty().lowercase(Locale.ROOT).contains(q))
        }
    }

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = { Text("文件", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = c.ink)
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { showTransferMenu = true }) {
                            Box {
                                Icon(Icons.Rounded.SwapVert, contentDescription = "文件互传", tint = c.ink)
                                if (totalPendingInbox > 0) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(c.orange),
                                    )
                                }
                            }
                        }
                        DropdownMenu(expanded = showTransferMenu, onDismissRequest = { showTransferMenu = false }) {
                            targets.forEach { t ->
                                val pending = model.pendingInboxCount(t.hostId)
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (pending > 0) "${t.name} · $pending 待下载"
                                            else "${t.name} · ${t.routeCaption}",
                                        )
                                    },
                                    enabled = t.usable,
                                    onClick = {
                                        showTransferMenu = false
                                        transferTarget = t
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { scope.launch { model.refreshAllFiles() } }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = c.ink)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.desk),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 6.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("文件与报告", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = c.ink)
                    Text("查看设备导出，传输文件或保存原件。", fontSize = 13.sp, color = c.ink3)
                }
            }

            if (targets.isNotEmpty()) {
                item {
                    val pendingTargets = targets.filter { it.usable && model.pendingInboxCount(it.hostId) > 0 }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.card)
                            .border(0.5.dp, c.line, RoundedCornerShape(16.dp))
                            .clickable {
                                if (pendingTargets.size == 1) transferTarget = pendingTargets.first()
                                else showTransferMenu = true
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        IconTile(
                            icon = Icons.Rounded.SwapVert,
                            color = if (totalPendingInbox > 0) c.orange else c.ok,
                            size = 38.dp,
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("文件互传", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text(
                                if (totalPendingInbox > 0) "$totalPendingInbox 个新文件待下载，点击查看收件箱"
                                else "选择设备，收发手机和电脑上的文件",
                                fontSize = 12.5.sp,
                                color = c.ink3,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (totalPendingInbox > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(c.orange)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text("$totalPendingInbox", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索文件名、项目或设备") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (deviceOptions.size > 1) {
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    ) {
                        val allOn = selectedHostId == null
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(if (allOn) c.inkFill else c.card)
                                .border(0.5.dp, if (allOn) Color.Transparent else c.line, CircleShape)
                                .clickable { selectedHostId = null }
                                .padding(horizontal = 12.dp),
                        ) {
                            Text("全部设备", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (allOn) c.onInkFill else c.ink2)
                        }
                        deviceOptions.forEach { t ->
                            val on = selectedHostId == t.hostId
                            val cnt = countByHost[t.hostId] ?: 0
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(if (on) c.inkFill else c.card)
                                    .border(0.5.dp, if (on) Color.Transparent else c.line, CircleShape)
                                    .clickable { selectedHostId = t.hostId }
                                    .padding(horizontal = 11.dp),
                            ) {
                                HostGlyph(t.platform, size = 12.dp, tint = if (on) c.onInkFill else c.ink3)
                                Text("${t.name} ($cnt)", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (on) c.onInkFill else c.ink2)
                            }
                        }
                    }
                }
            }

            item {
                FilterTabs(
                    selection = kindFilter,
                    items = KindFilter.entries.map { it to it.label },
                    onSelect = { kindFilter = it },
                    horizontalPadding = 0.dp,
                )
            }

            item {
                Text("导出文件 ${filtered.size}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.padding(top = 4.dp))
            }

            if (filtered.isEmpty()) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = c.faint, modifier = Modifier.size(38.dp))
                        Text("暂无可预览的文件或报告", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        Text("在执行电脑的「项目」中开启 exports/ 共享后，Agent 生成的报告和产物会自动显示在这里。", fontSize = 13.sp, color = c.ink3, textAlign = TextAlign.Center, lineHeight = 19.sp)
                    }
                }
            } else {
                itemsIndexed(filtered, key = { _, item -> item.id }) { idx, item ->
                    val isFirst = idx == 0
                    val isLast = idx == filtered.lastIndex
                    val shape = RoundedCornerShape(
                        topStart = if (isFirst) 20.dp else 0.dp,
                        topEnd = if (isFirst) 20.dp else 0.dp,
                        bottomStart = if (isLast) 20.dp else 0.dp,
                        bottomEnd = if (isLast) 20.dp else 0.dp,
                    )
                    val (icon, tint) = when (item.file.kind) {
                        "xlsx", "csv" -> Icons.Rounded.TableChart to c.ok
                        "html", "svg" -> Icons.Rounded.Language to c.link
                        "image" -> Icons.Rounded.Image to c.violet
                        else -> Icons.Rounded.Description to c.orange
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(c.card),
                    ) {
                        if (!isFirst) HorizontalDivider(modifier = Modifier.padding(start = 66.dp), thickness = 0.5.dp, color = c.lineSubtle)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNavigate(AppRoute.File(item.hostId, item.viaHostId, item.file.relPath, item.file.name)) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            IconTile(icon, tint, size = 38.dp)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                val title = item.file.projectName?.takeIf(String::isNotBlank)?.let { "$it / ${item.file.name}" } ?: item.file.name
                                Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${item.file.kindLabel} · ${item.file.sizeText}", fontSize = 12.sp, color = c.ink3)
                                    val hostTag = if (item.viaHostId != null) "${item.hostName} · 跨机" else item.hostName
                                    Text("· $hostTag", fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Text(Format.relative(item.file.updatedAt), fontSize = 11.5.sp, color = c.ink3)
                        }
                    }
                }
            }
        }
    }

    transferTarget?.let { t ->
        DeviceInboxSheet(model = model, target = t, onDismiss = { transferTarget = null })
    }
}
