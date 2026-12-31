package app.hsocial.mobile.features.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.WikiPageSummary
import app.hsocial.mobile.core.WikiReferenceFormatter
import app.hsocial.mobile.core.WikiSearchResult
import app.hsocial.mobile.core.WikiVaultSummary
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val trailingWikiTriggerRegex = Regex("""(?:^|\s)@wiki(?:\s[^\n]*)?$""", RegexOption.IGNORE_CASE)

/**
 * Replaces a trailing `@wiki ...` trigger in [currentText] with the formatted Wiki reference,
 * or appends it cleanly on a new line when triggered from the `+` menu.
 */
fun applyWikiReferenceToDraft(currentText: String, formattedReference: String): String {
    val match = trailingWikiTriggerRegex.find(currentText)
    val prefix = if (match != null) {
        currentText.substring(0, match.range.first).trimEnd()
    } else {
        currentText.trimEnd()
    }
    return if (prefix.isEmpty()) {
        "$formattedReference\n"
    } else {
        "$prefix\n\n$formattedReference\n"
    }
}

private data class QuickWikiItem(
    val vaultId: String,
    val vaultName: String,
    val slug: String,
    val title: String,
    val snippet: String,
    val tags: List<String>,
    val updatedAt: String,
)

/**
 * 会话底栏 `+` 菜单与 `@wiki` 快捷引用选择器：
 * 选中词条后自动调用 `readPage` 并使用 `WikiReferenceFormatter.formatReference(...)` 插入输入框。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiQuickPickerSheet(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    initialQuery: String = "",
    onInsertReference: (formattedReference: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val client = remember(hostId, viaHostId) { model.wikiClient(hostId, viaHostId) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp

    var vaults by remember(hostId) { mutableStateOf<List<WikiVaultSummary>>(emptyList()) }
    var selectedVaultId by remember(hostId) { mutableStateOf<String?>(null) } // null = all vaults
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var items by remember(hostId) { mutableStateOf<List<QuickWikiItem>>(emptyList()) }
    var loading by remember(hostId) { mutableStateOf(true) }
    var insertingKey by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hostId, viaHostId) {
        runCatching { client.listVaults() }
            .onSuccess { list -> vaults = list }
            .onFailure { error = it.message ?: "无法读取知识库" }
    }

    LaunchedEffect(hostId, viaHostId, selectedVaultId, query, vaults) {
        loading = true
        error = null
        val q = query.trim()
        if (q.isNotEmpty()) delay(220L)
        try {
            items = if (q.isNotEmpty()) {
                client.search(query = q, vaultId = selectedVaultId, limit = 24).map { r: WikiSearchResult ->
                    QuickWikiItem(
                        vaultId = r.vaultId,
                        vaultName = r.vaultName,
                        slug = r.slug,
                        title = r.title,
                        snippet = r.snippet,
                        tags = r.tags,
                        updatedAt = r.updatedAt,
                    )
                }
            } else {
                val targetVaultId = selectedVaultId ?: vaults.firstOrNull { it.id == "global" }?.id ?: vaults.firstOrNull()?.id ?: "global"
                val vName = vaults.firstOrNull { it.id == targetVaultId }?.name ?: targetVaultId
                client.listPages(vaultId = targetVaultId).pages.map { p: WikiPageSummary ->
                    QuickWikiItem(
                        vaultId = targetVaultId,
                        vaultName = vName,
                        slug = p.slug,
                        title = p.title,
                        snippet = p.excerpt,
                        tags = p.tags,
                        updatedAt = p.updatedAt,
                    )
                }
            }
        } catch (e: Exception) {
            error = e.message ?: "加载词条失败"
        } finally {
            loading = false
        }
    }

    fun pick(item: QuickWikiItem) {
        val key = "${item.vaultId}:${item.slug}"
        if (insertingKey != null) return
        insertingKey = key
        scope.launch {
            try {
                val detail = client.readPage(item.vaultId, item.slug)
                val formatted = WikiReferenceFormatter.formatReference(
                    vaultName = item.vaultName,
                    vaultId = item.vaultId,
                    title = detail.title.ifBlank { item.title },
                    slug = detail.slug,
                    body = detail.body.ifBlank { item.snippet },
                )
                onInsertReference(formatted)
            } catch (_: Exception) {
                val fallback = WikiReferenceFormatter.formatReference(
                    vaultName = item.vaultName,
                    vaultId = item.vaultId,
                    title = item.title,
                    slug = item.slug,
                    body = item.snippet,
                )
                onInsertReference(fallback)
            } finally {
                insertingKey = null
            }
        }
    }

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
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
                Text("引用 Wiki 词条", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f).padding(start = 8.dp))
                TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索词条标题或正文…", fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "清除", tint = c.ink3, modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            if (vaults.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    VaultFilterChip(label = "全部库", selected = selectedVaultId == null) { selectedVaultId = null }
                    vaults.forEach { v ->
                        VaultFilterChip(label = v.name, selected = selectedVaultId == v.id) { selectedVaultId = v.id }
                    }
                }
            }

            when {
                loading && items.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        SquareSpinner(size = 22.dp)
                    }
                }
                error != null && items.isEmpty() -> {
                    Text(error!!, fontSize = 13.5.sp, color = c.danger, modifier = Modifier.padding(vertical = 16.dp))
                }
                items.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        Text("没有找到可引用的词条", fontSize = 13.5.sp, color = c.ink3)
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                    ) {
                        items(items, key = { "${it.vaultId}:${it.slug}" }) { item ->
                            val key = "${item.vaultId}:${item.slug}"
                            val busy = insertingKey == key
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.card)
                                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp))
                                    .clickable(enabled = insertingKey == null) { pick(item) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = item.title.ifBlank { item.slug },
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = c.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        StatusChip(item.vaultName, tone = StatusChipTone.Neutral)
                                    }
                                    if (item.snippet.isNotBlank()) {
                                        Text(item.snippet.trim(), fontSize = 12.sp, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                if (busy) {
                                    SquareSpinner(size = 16.dp)
                                } else {
                                    Text(Format.relative(item.updatedAt), fontSize = 11.sp, color = c.faint)
                                }
                            }
                        }
                        item { Spacer(Modifier.height(14.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(30.dp)
            .clip(CircleShape)
            .background(if (selected) c.inkFill else c.card)
            .border(0.5.dp, if (selected) c.inkFill else c.line, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) c.onInkFill else c.ink2,
        )
    }
}
