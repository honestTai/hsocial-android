package app.hsocial.mobile.features.wiki

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SubdirectoryArrowLeft
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.WikiPageDetail
import app.hsocial.mobile.core.WikiPageSummary
import app.hsocial.mobile.core.WikiRawItem
import app.hsocial.mobile.core.WikiRawReadResp
import app.hsocial.mobile.core.WikiSearchResult
import app.hsocial.mobile.core.WikiTagCount
import app.hsocial.mobile.core.WikiVaultSummary
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.MarkdownText
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class WikiSectionTab(val label: String) {
    Pages("词条"),
    Raw("原稿收件箱"),
}

private data class EditorDraftState(
    val editing: WikiPageDetail?,
    val initialSlug: String = "",
    val initialTitle: String = "",
)

/**
 * 知识库 Wiki 页面：多库切换、全文搜索、标签筛选、Markdown 词条详情（[[wikilink]] / 反向链接 / 标题大纲）、
 * 新建/编辑/二次确认删除、原稿收件箱（查看 + 纯文本投递）与 60fps 实时关系图谱。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiScreen(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val target = model.targetInfo(hostId, viaHostId)
    val canEdit = target?.usable == true && target.canConfirmWrites
    val client = remember(hostId, viaHostId) { model.wikiClient(hostId, viaHostId) }

    var vaults by remember(hostId) { mutableStateOf<List<WikiVaultSummary>>(emptyList()) }
    var activeVaultId by remember(hostId) { mutableStateOf("global") }
    var section by remember(hostId) { mutableStateOf(WikiSectionTab.Pages) }

    var loadingVaults by remember(hostId) { mutableStateOf(true) }
    var loadingList by remember(hostId) { mutableStateOf(false) }
    var error by remember(hostId) { mutableStateOf<String?>(null) }
    var reloadTick by remember(hostId) { mutableIntStateOf(0) }

    var pages by remember(hostId) { mutableStateOf<List<WikiPageSummary>>(emptyList()) }
    var tags by remember(hostId) { mutableStateOf<List<WikiTagCount>>(emptyList()) }
    var selectedTag by remember(hostId) { mutableStateOf<String?>(null) }
    var query by remember(hostId) { mutableStateOf("") }
    var searchResults by remember(hostId) { mutableStateOf<List<WikiSearchResult>?>(null) }
    var searching by remember(hostId) { mutableStateOf(false) }

    var rawItems by remember(hostId) { mutableStateOf<List<WikiRawItem>>(emptyList()) }
    var openedRaw by remember(hostId) { mutableStateOf<WikiRawReadResp?>(null) }
    var loadingRawName by remember(hostId) { mutableStateOf<String?>(null) }
    var showIngestDialog by remember(hostId) { mutableStateOf(false) }

    var activeDetail by remember(hostId) { mutableStateOf<WikiPageDetail?>(null) }
    var loadingDetail by remember(hostId) { mutableStateOf(false) }
    var detailError by remember(hostId) { mutableStateOf<String?>(null) }

    var editorDraft by remember(hostId) { mutableStateOf<EditorDraftState?>(null) }
    var deleteTarget by remember(hostId) { mutableStateOf<WikiPageDetail?>(null) }
    var deleting by remember(hostId) { mutableStateOf(false) }
    var showGraphSheet by remember(hostId) { mutableStateOf(false) }

    val activeVault = vaults.firstOrNull { it.id == activeVaultId } ?: vaults.firstOrNull()

    fun openPage(vaultId: String, slug: String) {
        activeVaultId = vaultId
        loadingDetail = true
        detailError = null
        scope.launch {
            try {
                activeDetail = client.readPage(vaultId, slug)
            } catch (e: Exception) {
                detailError = e.message ?: "读取词条失败"
                model.showToast("exclamationmark.triangle.fill", detailError!!, true)
            } finally {
                loadingDetail = false
            }
        }
    }

    // Intercept back press while reading a page detail to return to the list.
    BackHandler(enabled = activeDetail != null) {
        activeDetail = null
        detailError = null
    }

    // Load vaults
    LaunchedEffect(hostId, viaHostId, reloadTick) {
        loadingVaults = true
        error = null
        try {
            val loaded = client.listVaults()
            vaults = loaded
            if (loaded.isNotEmpty() && loaded.none { it.id == activeVaultId }) {
                activeVaultId = loaded.firstOrNull { it.id == "global" }?.id ?: loaded.first().id
            }
        } catch (e: Exception) {
            error = e.message ?: "无法读取知识库列表"
        } finally {
            loadingVaults = false
        }
    }

    // Load pages or raw inbox for selected vault
    LaunchedEffect(hostId, viaHostId, activeVaultId, section, selectedTag, reloadTick) {
        if (vaults.isEmpty() && loadingVaults) return@LaunchedEffect
        loadingList = true
        error = null
        try {
            when (section) {
                WikiSectionTab.Pages -> {
                    val resp = client.listPages(vaultId = activeVaultId, tag = selectedTag)
                    pages = resp.pages
                    tags = resp.tags
                }
                WikiSectionTab.Raw -> {
                    rawItems = client.listRaw(vaultId = activeVaultId)
                }
            }
        } catch (e: Exception) {
            error = e.message ?: "加载知识库内容失败"
        } finally {
            loadingList = false
        }
    }

    // Debounced full-text search
    LaunchedEffect(hostId, viaHostId, activeVaultId, query) {
        val q = query.trim()
        if (q.isEmpty()) {
            searchResults = null
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(260L)
        try {
            searchResults = client.search(query = q, vaultId = activeVaultId, limit = 30)
        } catch (e: Exception) {
            model.showToast("exclamationmark.triangle.fill", e.message ?: "搜索失败", true)
        } finally {
            searching = false
        }
    }

    val detail = activeDetail
    if (detail != null) {
        WikiPageDetailView(
            detail = detail,
            vaultName = activeVault?.name ?: detail.vaultId,
            canEdit = canEdit,
            loading = loadingDetail,
            onBack = { activeDetail = null },
            onOpenGraph = { showGraphSheet = true },
            onEdit = { editorDraft = EditorDraftState(editing = detail) },
            onDelete = { deleteTarget = detail },
            onOpenLink = { slug, label, exists ->
                if (exists) {
                    openPage(detail.vaultId, slug)
                } else if (canEdit) {
                    editorDraft = EditorDraftState(editing = null, initialSlug = slug, initialTitle = label.ifBlank { slug })
                } else {
                    model.showToast("info.circle", "该词条尚未创建（当前为只读权限）")
                }
            },
            onOpenBacklink = { slug -> openPage(detail.vaultId, slug) },
        )
    } else {
        Column(modifier = Modifier.fillMaxSize().background(c.desk)) {
            // Vault selector + Graph / New actions
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    vaults.forEach { vault ->
                        val active = vault.id == activeVaultId
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(if (active) c.inkFill else c.card)
                                .border(
                                    width = if (active) 0.dp else 0.5.dp,
                                    color = if (active) c.inkFill else c.line,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    if (activeVaultId != vault.id) {
                                        activeVaultId = vault.id
                                        selectedTag = null
                                        query = ""
                                    }
                                }
                                .padding(horizontal = 12.dp),
                        ) {
                            Text(
                                text = vault.name,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) c.onInkFill else c.ink,
                                maxLines = 1,
                            )
                            Text(
                                text = "${vault.pageCount}",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (active) c.onInkFill.copy(alpha = 0.72f) else c.ink3,
                            )
                        }
                    }
                }

                // Graph button
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(c.card)
                        .border(0.5.dp, c.line, CircleShape)
                        .clickable { showGraphSheet = true }
                        .padding(horizontal = 11.dp),
                ) {
                    Icon(Icons.Rounded.Hub, contentDescription = "关系图谱", tint = c.ink, modifier = Modifier.size(15.dp))
                    Text("图谱", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                }

                // Create button
                if (canEdit) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c.inkFill)
                            .clickable {
                                if (section == WikiSectionTab.Raw) {
                                    showIngestDialog = true
                                } else {
                                    editorDraft = EditorDraftState(editing = null)
                                }
                            },
                    ) {
                        Icon(
                            imageVector = if (section == WikiSectionTab.Raw) Icons.Rounded.UploadFile else Icons.Rounded.Add,
                            contentDescription = if (section == WikiSectionTab.Raw) "投递原稿" else "新建词条",
                            tint = c.onInkFill,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            // Section switcher (Pages / Raw Inbox)
            FilterTabs(
                selection = section,
                items = listOf(
                    WikiSectionTab.Pages to "词条（${activeVault?.pageCount ?: pages.size}）",
                    WikiSectionTab.Raw to "原稿收件箱（${activeVault?.rawCount ?: rawItems.size}）",
                ),
                onSelect = { section = it },
                modifier = Modifier.padding(bottom = 8.dp),
            )

            if (section == WikiSectionTab.Pages) {
                // Search bar
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索词条标题、正文或标签…", fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searching) {
                            SquareSpinner(size = 15.dp)
                        } else if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清除搜索", tint = c.ink3, modifier = Modifier.size(17.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                )

                // Tag filter pills
                if (tags.isNotEmpty() && query.isBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        TagFilterPill(
                            label = "全部标签",
                            count = null,
                            selected = selectedTag == null,
                            onClick = { selectedTag = null },
                        )
                        tags.forEach { t ->
                            TagFilterPill(
                                label = "#${t.tag}",
                                count = t.count,
                                selected = selectedTag == t.tag,
                                onClick = { selectedTag = if (selectedTag == t.tag) null else t.tag },
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.height(6.dp))
                }
            }

            // Content body
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    (loadingVaults || loadingList) && pages.isEmpty() && rawItems.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SquareSpinner(size = 24.dp)
                                Text("正在读取知识库…", fontSize = 13.sp, color = c.ink3)
                            }
                        }
                    }

                    error != null && pages.isEmpty() && rawItems.isEmpty() -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            modifier = Modifier.fillMaxSize().padding(28.dp),
                        ) {
                            Text(error!!, fontSize = 14.sp, color = c.danger)
                            QuietButton(onClick = { reloadTick++ }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("重试")
                            }
                        }
                    }

                    section == WikiSectionTab.Pages -> {
                        val activeSearch = searchResults
                        if (query.isNotBlank() && activeSearch != null) {
                            if (activeSearch.isEmpty()) {
                                EmptyWikiState(
                                    title = "没有找到匹配的词条",
                                    subtitle = "试试换一个关键词，或直接新建词条。",
                                    actionLabel = if (canEdit) "新建「${query.trim()}」" else null,
                                    onAction = if (canEdit) {
                                        { editorDraft = EditorDraftState(editing = null, initialTitle = query.trim()) }
                                    } else null,
                                )
                            } else {
                                LazyColumn(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(activeSearch, key = { "${it.vaultId}:${it.slug}" }) { hit ->
                                        WikiSearchCard(
                                            item = hit,
                                            onClick = { openPage(hit.vaultId, hit.slug) },
                                        )
                                    }
                                    item { Spacer(Modifier.height(20.dp)) }
                                }
                            }
                        } else if (pages.isEmpty()) {
                            EmptyWikiState(
                                title = if (selectedTag != null) "标签 #$selectedTag 下暂无词条" else "这个知识库还没有词条",
                                subtitle = "记录项目架构、业务约定或工作流知识，跨智能体与设备自动同步。",
                                actionLabel = if (canEdit) "新建第一篇词条" else null,
                                onAction = if (canEdit) {
                                    { editorDraft = EditorDraftState(editing = null) }
                                } else null,
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(pages, key = { it.slug }) { page ->
                                    WikiPageCard(
                                        page = page,
                                        onClick = { openPage(activeVaultId, page.slug) },
                                    )
                                }
                                item { Spacer(Modifier.height(20.dp)) }
                            }
                        }
                    }

                    else -> {
                        // Raw Inbox tab
                        if (rawItems.isEmpty()) {
                            EmptyWikiState(
                                title = "原稿收件箱为空",
                                subtitle = "可以将零散笔记、会议纪要或外部文稿先投递到原稿箱，再交由智能体整理入库。",
                                actionLabel = if (canEdit) "投递纯文本原稿" else null,
                                onAction = if (canEdit) {
                                    { showIngestDialog = true }
                                } else null,
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(rawItems, key = { it.relPath }) { raw ->
                                    val isReading = loadingRawName == raw.name
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .surfaceCard(radius = 16.dp, padding = 14.dp)
                                            .clickable(enabled = !isReading) {
                                                loadingRawName = raw.name
                                                scope.launch {
                                                    try {
                                                        openedRaw = client.readRaw(activeVaultId, raw.name)
                                                    } catch (e: Exception) {
                                                        model.showToast("exclamationmark.triangle.fill", e.message ?: "读取原稿失败", true)
                                                    } finally {
                                                        loadingRawName = null
                                                    }
                                                }
                                            },
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(c.subtle),
                                        ) {
                                            if (isReading) {
                                                SquareSpinner(size = 16.dp)
                                            } else {
                                                Icon(Icons.Rounded.Description, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                            Text(raw.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = "${Format.byteCount(raw.size)} · ${Format.relative(raw.updatedAt)}",
                                                fontSize = 12.sp,
                                                color = c.ink3,
                                            )
                                        }
                                        if (raw.ext.isNotBlank()) {
                                            StatusChip(raw.ext.removePrefix(".").uppercase(), tone = StatusChipTone.Neutral)
                                        }
                                    }
                                }
                                item { Spacer(Modifier.height(20.dp)) }
                            }
                        }
                    }
                }

                if (loadingDetail) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(c.desk.copy(alpha = 0.65f)),
                    ) {
                        SquareSpinner(size = 24.dp)
                    }
                }
            }
        }
    }

    // 60fps Live Graph Sheet
    if (showGraphSheet) {
        WikiLiveGraphSheet(
            client = client,
            vaultId = activeDetail?.vaultId ?: activeVaultId,
            vaultName = activeVault?.name ?: activeVaultId,
            activeSlug = activeDetail?.slug,
            canCreateMissing = canEdit,
            onOpenPage = { slug, missing ->
                showGraphSheet = false
                if (missing) {
                    if (canEdit) {
                        editorDraft = EditorDraftState(editing = null, initialSlug = slug, initialTitle = slug)
                    } else {
                        model.showToast("info.circle", "该词条尚未创建")
                    }
                } else {
                    openPage(activeDetail?.vaultId ?: activeVaultId, slug)
                }
            },
            onDismiss = { showGraphSheet = false },
        )
    }

    // Create / Edit Page Sheet
    val draftState = editorDraft
    if (draftState != null) {
        WikiPageEditorSheet(
            initial = draftState,
            vaultName = activeVault?.name ?: activeVaultId,
            onSave = { slug, title, body, parsedTags ->
                val result = client.savePage(
                    vaultId = draftState.editing?.vaultId ?: activeVaultId,
                    slug = draftState.editing?.slug ?: slug.trim().ifEmpty { null },
                    title = title.trim(),
                    body = body,
                    tags = parsedTags,
                    expectedVersion = draftState.editing?.version,
                )
                activeDetail = result.page
                editorDraft = null
                reloadTick++
                model.showToast("checkmark.circle.fill", if (result.created) "已创建词条" else "已保存词条")
            },
            onDismiss = { editorDraft = null },
        )
    }

    // Delete Confirmation Dialog
    val toDelete = deleteTarget
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { if (!deleting) deleteTarget = null },
            title = { Text("删除词条「${toDelete.title}」？") },
            text = { Text("该操作会永久移除此词条，引用它的页面将显示失效链接。") },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleting = true
                        scope.launch {
                            try {
                                client.deletePage(
                                    vaultId = toDelete.vaultId,
                                    slug = toDelete.slug,
                                    confirmed = true,
                                    expectedVersion = toDelete.version,
                                )
                                deleteTarget = null
                                activeDetail = null
                                reloadTick++
                                model.showToast("trash", "已删除词条")
                            } catch (e: Exception) {
                                model.showToast("exclamationmark.triangle.fill", e.message ?: "删除失败", true)
                            } finally {
                                deleting = false
                            }
                        }
                    },
                ) {
                    Text(if (deleting) "删除中…" else "确认删除", color = c.danger)
                }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { deleteTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    // Raw Content Reader Sheet
    val rawDoc = openedRaw
    if (rawDoc != null) {
        WikiRawReaderSheet(
            raw = rawDoc,
            onCopy = {
                model.showToast("doc.on.doc", "已复制原稿内容")
            },
            onDismiss = { openedRaw = null },
        )
    }

    // Ingest Raw Plain-Text Dialog
    if (showIngestDialog) {
        WikiIngestRawSheet(
            vaultName = activeVault?.name ?: activeVaultId,
            onIngest = { name, content ->
                client.ingestRaw(activeVaultId, name.trim(), content)
                showIngestDialog = false
                reloadTick++
                model.showToast("checkmark.circle.fill", "已投递到原稿收件箱")
            },
            onDismiss = { showIngestDialog = false },
        )
    }
}

@Composable
private fun TagFilterPill(
    label: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(29.dp)
            .clip(CircleShape)
            .background(if (selected) c.inkFill else c.card)
            .border(0.5.dp, if (selected) c.inkFill else c.line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) c.onInkFill else c.ink2,
        )
        if (count != null) {
            Text(
                text = "$count",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = if (selected) c.onInkFill.copy(alpha = 0.72f) else c.faint,
            )
        }
    }
}

@Composable
private fun WikiPageCard(
    page: WikiPageSummary,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .surfaceCard(radius = 16.dp, padding = 14.dp)
            .clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = page.title.ifBlank { page.slug },
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (page.backlinkCount > 0) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(c.subtle)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Icon(Icons.Rounded.SubdirectoryArrowLeft, contentDescription = null, tint = c.ink3, modifier = Modifier.size(11.dp))
                    Text("${page.backlinkCount}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                }
            }
        }
        if (page.excerpt.isNotBlank()) {
            Text(
                text = page.excerpt.trim(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = c.ink2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            page.tags.take(3).forEach { tag ->
                Text(
                    text = "#$tag",
                    fontSize = 11.5.sp,
                    color = if (tag == "sync-conflict") c.attentionText else c.ink3,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (tag == "sync-conflict") c.attentionTint else c.subtle)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(Format.relative(page.updatedAt), fontSize = 11.5.sp, color = c.faint)
        }
    }
}

@Composable
private fun WikiSearchCard(
    item: WikiSearchResult,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .surfaceCard(radius = 16.dp, padding = 14.dp)
            .clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = item.title.ifBlank { item.slug },
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            StatusChip(item.vaultName, tone = StatusChipTone.Neutral)
        }
        if (item.snippet.isNotBlank()) {
            Text(
                text = item.snippet.trim(),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = c.ink2,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item.tags.take(3).forEach { tag ->
                Text("#$tag", fontSize = 11.5.sp, color = c.ink3)
            }
            Spacer(Modifier.weight(1f))
            Text(Format.relative(item.updatedAt), fontSize = 11.5.sp, color = c.faint)
        }
    }
}

@Composable
private fun WikiPageDetailView(
    detail: WikiPageDetail,
    vaultName: String,
    canEdit: Boolean,
    loading: Boolean,
    onBack: () -> Unit,
    onOpenGraph: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLink: (slug: String, label: String, exists: Boolean) -> Unit,
    onOpenBacklink: (slug: String) -> Unit,
) {
    val c = Theme.colors
    val scrollState = rememberScrollState()
    var showOutline by remember(detail.slug) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().background(c.canvas)) {
        // Detail action bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(c.desk)
                .padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            TextButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = c.ink, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("列表", fontSize = 13.5.sp, color = c.ink)
            }
            Spacer(Modifier.weight(1f))
            if (loading) {
                SquareSpinner(size = 15.dp)
            }
            if (detail.headings.isNotEmpty()) {
                QuietButton(onClick = { showOutline = !showOutline }, height = 32.dp) {
                    Text(if (showOutline) "收起大纲" else "大纲 (${detail.headings.size})", fontSize = 12.sp)
                }
            }
            IconButton(onClick = onOpenGraph, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Hub, contentDescription = "关系图谱", tint = c.ink2, modifier = Modifier.size(18.dp))
            }
            if (canEdit) {
                IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "编辑词条", tint = c.ink, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "删除词条", tint = c.danger, modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            // Header metadata
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(detail.title.ifBlank { detail.slug }, fontSize = 23.sp, fontWeight = FontWeight.Bold, color = c.ink, lineHeight = 30.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    StatusChip(vaultName, tone = StatusChipTone.Neutral)
                    Text(detail.slug, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                    Text("· ${Format.relative(detail.updatedAt)}", fontSize = 12.sp, color = c.ink3)
                    if (detail.redacted) {
                        StatusChip("已脱敏", tone = StatusChipTone.Attention)
                    }
                }
                if (detail.tags.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        detail.tags.forEach { tag ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (tag == "sync-conflict") c.attentionTint else c.subtle)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Icon(Icons.Rounded.Tag, contentDescription = null, tint = if (tag == "sync-conflict") c.attentionText else c.ink3, modifier = Modifier.size(11.dp))
                                Text(tag, fontSize = 12.sp, color = if (tag == "sync-conflict") c.attentionText else c.ink2)
                            }
                        }
                    }
                }
            }

            // Collapsible Headings Outline
            if (showOutline && detail.headings.isNotEmpty()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.desk)
                        .border(0.5.dp, c.line, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                ) {
                    Text("标题大纲", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                    detail.headings.forEach { h ->
                        val indent = ((h.level - 1).coerceIn(0, 4) * 12).dp
                        Text(
                            text = h.text,
                            fontSize = if (h.level <= 2) 13.5.sp else 12.5.sp,
                            fontWeight = if (h.level <= 2) FontWeight.Medium else FontWeight.Normal,
                            color = c.ink2,
                            modifier = Modifier.padding(start = indent),
                        )
                    }
                }
            }

            // Main Markdown body
            if (detail.body.isNotBlank()) {
                MarkdownText(text = detail.body)
            } else {
                Text("暂无正文内容", fontSize = 14.sp, color = c.ink3)
            }

            // Outgoing [[wikilink]] section
            if (detail.links.isNotEmpty()) {
                HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Link, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
                        Text("引用词条（${detail.links.size}）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        detail.links.forEach { link ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (link.exists) c.subtle else c.desk)
                                    .border(
                                        width = 0.5.dp,
                                        color = if (link.exists) c.line else c.attentionRing,
                                        shape = RoundedCornerShape(9.dp),
                                    )
                                    .clickable { onOpenLink(link.slug, link.label, link.exists) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "[[${link.label.ifBlank { link.slug }}]]",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (link.exists) c.ink else c.attentionText,
                                )
                                if (!link.exists) {
                                    Text("未建", fontSize = 10.5.sp, color = c.attentionText)
                                }
                            }
                        }
                    }
                }
            }

            // Backlinks section
            if (detail.backlinks.isNotEmpty()) {
                HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SubdirectoryArrowLeft, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
                        Text("反向链接（${detail.backlinks.size}）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                    }
                    detail.backlinks.forEach { bl ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.desk)
                                .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                                .clickable { onOpenBacklink(bl.slug) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(bl.title.ifBlank { bl.slug }, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                            if (bl.excerpt.isNotBlank()) {
                                Text(bl.excerpt.trim(), fontSize = 12.5.sp, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun EmptyWikiState(
    title: String,
    subtitle: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().padding(32.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = c.faint, modifier = Modifier.size(34.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Text(subtitle, fontSize = 13.sp, color = c.ink3, lineHeight = 19.sp)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            PillButton(text = actionLabel, solid = true, onClick = onAction)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WikiPageEditorSheet(
    initial: EditorDraftState,
    vaultName: String,
    onSave: suspend (slug: String, title: String, body: String, tags: List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    var title by remember(initial) { mutableStateOf(initial.editing?.title ?: initial.initialTitle) }
    var slug by remember(initial) { mutableStateOf(initial.editing?.slug ?: initial.initialSlug) }
    var tagsText by remember(initial) { mutableStateOf(initial.editing?.tags.orEmpty().joinToString(", ")) }
    var body by remember(initial) { mutableStateOf(initial.editing?.body.orEmpty()) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(enabled = !saving, onClick = onDismiss) { Text("取消", color = c.ink2) }
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text(if (initial.editing != null) "编辑词条" else "新建词条", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(vaultName, fontSize = 11.5.sp, color = c.ink3)
                }
                TextButton(
                    enabled = !saving && title.trim().isNotEmpty(),
                    onClick = {
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                val parsedTags = tagsText.split(",", "，", " ")
                                    .map { it.trim().removePrefix("#") }
                                    .filter(String::isNotEmpty)
                                    .distinct()
                                onSave(slug, title, body, parsedTags)
                            } catch (e: Exception) {
                                error = e.message ?: "保存失败"
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) {
                    if (saving) SquareSpinner(size = 15.dp) else Text("保存", fontWeight = FontWeight.SemiBold, color = c.link)
                }
            }

            if (!error.isNullOrBlank()) {
                Text(error!!, fontSize = 13.sp, color = c.danger)
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("词条标题") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (initial.editing == null) {
                OutlinedTextField(
                    value = slug,
                    onValueChange = { slug = it },
                    label = { Text("Slug（可选，留空自动生成）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text("标签（逗号分隔）") },
                placeholder = { Text("architecture, workflow") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text("Markdown 正文（支持 [[wikilink]]）") },
                minLines = 8,
                maxLines = 18,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WikiRawReaderSheet(
    raw: WikiRawReadResp,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.82f).dp

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(raw.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (raw.redacted) Text("部分敏感信息已自动脱敏", fontSize = 11.5.sp, color = c.attentionText)
                }
                IconButton(onClick = {
                    clipboard.setText(AnnotatedString(raw.content))
                    onCopy()
                }) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = "复制", tint = c.ink2, modifier = Modifier.size(18.dp))
                }
                TextButton(onClick = onDismiss) { Text("关闭", color = c.link) }
            }
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.card)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp))
                    .padding(14.dp),
            ) {
                if (raw.name.endsWith(".md", ignoreCase = true)) {
                    MarkdownText(text = raw.content)
                } else {
                    Text(raw.content, fontSize = 13.5.sp, lineHeight = 20.sp, fontFamily = FontFamily.Monospace, color = c.ink)
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WikiIngestRawSheet(
    vaultName: String,
    onIngest: suspend (name: String, content: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("投递原稿 · $vaultName", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(enabled = !saving, onClick = onDismiss) { Text("取消", color = c.ink2) }
            }
            if (!error.isNullOrBlank()) {
                Text(error!!, fontSize = 13.sp, color = c.danger)
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("文件名") },
                placeholder = { Text("例如：meeting-notes.md") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                label = { Text("原稿纯文本内容") },
                minLines = 6,
                maxLines = 14,
                modifier = Modifier.fillMaxWidth(),
            )
            SolidPrimaryButton(
                onClick = {
                    val cleanName = name.trim().ifEmpty { "note-${System.currentTimeMillis() % 10000}.md" }
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            onIngest(cleanName, content)
                        } catch (e: Exception) {
                            error = e.message ?: "投递失败"
                        } finally {
                            saving = false
                        }
                    }
                },
                enabled = !saving && content.trim().isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (saving) {
                    SquareSpinner(size = 16.dp, tint = c.onInkFill)
                    Spacer(Modifier.width(8.dp))
                }
                Text("投递到原稿收件箱")
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}
