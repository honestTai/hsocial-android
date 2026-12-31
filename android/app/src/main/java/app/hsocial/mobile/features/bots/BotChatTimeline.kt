package app.hsocial.mobile.features.bots

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import app.hsocial.mobile.core.BotDraftApproval
import app.hsocial.mobile.core.BotSummary
import app.hsocial.mobile.core.EntryKind
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.MarkdownText
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.HsocialBrandMark
import app.hsocial.mobile.designsystem.LogoOrbitLoader
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.conversation.ArtifactLink
import app.hsocial.mobile.features.conversation.ArtifactLinkExtractor
import app.hsocial.mobile.features.conversation.BotPresentationCache
import app.hsocial.mobile.features.conversation.ConversationScrollContainer
import app.hsocial.mobile.features.conversation.ConversationWindowState

/**
 * 助理主对话时间线与内联草稿审批卡（1:1 复刻 iOS BotChatTimelineView.swift）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BotChatTimeline(
    conversationKey: String,
    bot: BotSummary,
    entries: List<SessionEntry>,
    running: Boolean,
    needsAccount: Boolean,
    needsAccountAgentName: String,
    needsGoogle: Boolean,
    pendingDrafts: List<BotDraftApproval>,
    scrollToBottomToken: Int,
    onRefresh: suspend () -> Unit,
    onTapBackground: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    onOpenArtifact: (ArtifactLink) -> Unit,
    onSelectText: (String) -> Unit,
    onRespondPermission: (SessionEntry, String) -> Unit,
    onResolveDraft: suspend (draft: BotDraftApproval, decision: String, editedContent: String?) -> String?,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    val window = remember(conversationKey) { ConversationWindowState(pageSize = 30) }
    var restoreReq by remember(conversationKey) { mutableStateOf<Pair<Int, String>?>(null) }

    val visibleEntries = remember(entries) {
        entries.filter {
            it.kind == EntryKind.user ||
                it.kind == EntryKind.assistant ||
                it.kind == EntryKind.permission ||
                it.kind == EntryKind.error
        }
    }
    val runningToolTitle = remember(entries) {
        entries.lastOrNull { it.kind == EntryKind.tool && it.status == "running" }?.title
    }
    val slice = remember(visibleEntries, window.anchorItemId) {
        window.lockInitialAnchorIfNeeded(visibleEntries) { it.id }
        window.slice(visibleEntries, idSelector = { it.id })
    }
    val signature = remember(visibleEntries, running, pendingDrafts.size) {
        "${visibleEntries.size}:${visibleEntries.lastOrNull()?.id}:${visibleEntries.lastOrNull()?.text?.length}:$running:${pendingDrafts.size}"
    }

    ConversationScrollContainer(
        conversationKey = conversationKey,
        hasContent = slice.displayed.isNotEmpty() || pendingDrafts.isNotEmpty(),
        contentSignature = signature,
        scrollToBottomToken = scrollToBottomToken,
        restoreTopAnchorRequest = restoreReq,
        onTapBackground = onTapBackground,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        if (slice.hiddenCount > 0) {
            item(key = "bot_load_earlier") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QuietButton(onClick = {
                        val preserved = window.expandEarlier(visibleEntries, idSelector = { it.id }, step = 40)
                        if (preserved != null) restoreReq = ((restoreReq?.first ?: 0) + 1) to preserved
                    }) {
                        Text("显示更早的 ${slice.hiddenCount} 条记录", fontSize = 12.5.sp)
                    }
                }
            }
        }

        if (slice.displayed.isEmpty() && !running) {
            item(key = "bot_welcome") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 8.dp),
                ) {
                    IconTile(Icons.Rounded.AutoAwesome, Color(bot.accentColorHex.toLong() or 0xFF000000), size = 54.dp)
                    Text("嗨，我是${bot.name}", fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(
                        text = "想到什么直接说。邮件、日程、查资料、写代码、做文档，都可以。",
                        fontSize = 14.sp,
                        color = c.ink2,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.size(4.dp))
                    listOf(
                        "看今天的邮件，告诉我哪些要回",
                        "查三家云服务器的价格，做成表格",
                        "把这份会议记录整理成待办",
                    ).forEach { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.card)
                                .border(0.5.dp, c.line, RoundedCornerShape(14.dp))
                                .clickable { onQuickPrompt(suggestion) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(suggestion, fontSize = 14.sp, color = c.ink)
                        }
                    }
                }
            }
        }

        items(slice.displayed, key = { it.id }) { entry ->
            when (entry.kind) {
                EntryKind.user -> {
                    val raw = BotPresentationCache.userDisplayText(entry.text.orEmpty())
                    var menu by remember(entry.id) { mutableStateOf(false) }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        entry.attachments.orEmpty().forEach { att ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(c.subtle)
                                    .clickable { onOpenArtifact(ArtifactLink("attachment/${att.id}", att.name)) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, tint = c.link, modifier = Modifier.size(14.dp))
                                Text(att.name, fontSize = 12.5.sp, color = c.ink)
                            }
                        }
                        if (raw.isNotEmpty()) {
                            Box {
                                Text(
                                    text = raw,
                                    fontSize = 15.sp,
                                    lineHeight = 21.sp,
                                    color = c.ink,
                                    modifier = Modifier
                                        .padding(start = 40.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(c.subtle)
                                        .combinedClickable(onClick = {}, onLongClick = { menu = true })
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("复制内容") },
                                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                        onClick = { menu = false; clipboard.setText(AnnotatedString(raw)) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("自由选择文字") },
                                        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                        onClick = { menu = false; onSelectText(raw) },
                                    )
                                }
                            }
                        }
                    }
                }

                EntryKind.assistant -> {
                    val display = BotPresentationCache.assistantDisplayText(entry.text.orEmpty())
                    val links = remember(entry.id, entry.text, entry.streaming) {
                        if (entry.streaming == true) emptyList()
                        else ArtifactLinkExtractor.extract(display)
                    }
                    var menu by remember(entry.id) { mutableStateOf(false) }
                    if (display.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = { menu = true })) {
                                MarkdownText(text = display, isStreaming = entry.streaming == true)
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("复制全文") },
                                        leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                        onClick = { menu = false; clipboard.setText(AnnotatedString(display)) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("自由选择文字") },
                                        leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                        onClick = { menu = false; onSelectText(display) },
                                    )
                                }
                            }
                            links.forEach { link ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(c.subtle)
                                        .clickable { onOpenArtifact(link) }
                                        .padding(horizontal = 11.dp, vertical = 8.dp),
                                ) {
                                    Icon(Icons.Rounded.Description, contentDescription = null, tint = c.link, modifier = Modifier.size(16.dp))
                                    Text(link.name, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                EntryKind.permission -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.card)
                            .border(0.8.dp, if (entry.status == "pending") c.attentionDot else c.line, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PanTool, contentDescription = null, tint = c.attentionDot, modifier = Modifier.size(16.dp))
                            Text("请求确认操作", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        }
                        if (!entry.command.isNullOrBlank()) {
                            Text(
                                text = entry.command,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = c.ink,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.codeBlock).padding(9.dp),
                            )
                        }
                        when {
                            entry.status == "pending" && entry.localOnly == true ->
                                Text("请在执行电脑上确认", fontSize = 12.5.sp, color = c.warning)
                            entry.status == "pending" -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    SecondaryRingButton(onClick = { onRespondPermission(entry, "reject") }, height = 38.dp, modifier = Modifier.weight(1f)) { Text("拒绝") }
                                    SolidPrimaryButton(onClick = { onRespondPermission(entry, "allow_once") }, height = 38.dp, modifier = Modifier.weight(1.2f)) { Text("允许一次") }
                                }
                            }
                            entry.status == "approved" || entry.status == "allowed" ->
                                StatusChip("已授权执行", tone = StatusChipTone.Good)
                            else ->
                                StatusChip("已拒绝 / 已取消", tone = StatusChipTone.Neutral)
                        }
                    }
                }

                EntryKind.error -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.dangerTint)
                            .padding(12.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.danger, modifier = Modifier.size(16.dp))
                        Text(entry.text.orEmpty().ifBlank { "执行出错" }, fontSize = 13.5.sp, color = c.dangerText)
                    }
                }

                else -> Unit
            }
        }

        if (running) {
            item(key = "bot_streaming") {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    LogoOrbitLoader(
                        size = 24.dp,
                        loading = true,
                        backgroundColor = c.card,
                    ) {
                        if (bot.agentId.isNotBlank()) {
                            AgentMark(agentId = bot.agentId, size = 14.dp)
                        } else {
                            HsocialBrandMark(size = 14.dp)
                        }
                    }
                    Text(
                        text = if (!runningToolTitle.isNullOrBlank()) "正在执行：$runningToolTitle…" else "思考中…",
                        fontSize = 13.sp,
                        color = c.ink3,
                    )
                }
            }
        }

        if (needsAccount) {
            item(key = "bot_needs_account") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = c.attentionDot, modifier = Modifier.size(18.dp))
                        Text("还差一步：给底座配一个账号", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    }
                    Text("服务器上的 $needsAccountAgentName 还没有账号，在电脑的「助理」页点「去设置」，填一个 API Key 就能用。", fontSize = 13.sp, color = c.ink2, lineHeight = 19.sp)
                }
            }
        }

        if (needsGoogle) {
            item(key = "bot_needs_google") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Email, contentDescription = null, tint = c.link, modifier = Modifier.size(18.dp))
                        Text("Gmail 和日历", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    }
                    Text("登录一次，以后都能用。请在电脑上点登录。", fontSize = 13.sp, color = c.ink2)
                }
            }
        }

        items(pendingDrafts, key = { "draft_${it.id}" }) { draft ->
            InlineBotDraftCard(draft = draft, onResolve = onResolveDraft)
        }
    }
}

@Composable
fun InlineBotDraftCard(
    draft: BotDraftApproval,
    onResolve: suspend (draft: BotDraftApproval, decision: String, editedContent: String?) -> String?,
) {
    val c = Theme.colors
    var editing by remember(draft.id) { mutableStateOf(false) }
    var editedText by remember(draft.id) { mutableStateOf(draft.content) }
    var busy by remember(draft.id) { mutableStateOf(false) }
    var errorMsg by remember(draft.id) { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    fun submit(decision: String) {
        busy = true
        errorMsg = null
        scope.launch {
            try {
                val edited = editedText.takeIf { it != draft.content }
                errorMsg = onResolve(draft, decision, edited)
            } finally {
                busy = false
            }
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.card)
            .border(1.dp, c.attentionRing, RoundedCornerShape(18.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(if (draft.isEmail) "发送邮件" else "待审批草稿", tone = StatusChipTone.Attention)
            Text(draft.title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            TextButton(onClick = { editing = !editing }) {
                Text(if (editing) "完成" else if (draft.isEmail) "修改" else "微调", fontSize = 13.sp, color = c.link)
            }
        }

        if (draft.isEmail && draft.email != null) {
            draft.email.to?.takeIf { it.isNotEmpty() }?.let {
                Text("收件人：${it.joinToString(", ")}", fontSize = 12.5.sp, color = c.ink2)
            }
            draft.email.cc?.takeIf { it.isNotEmpty() }?.let {
                Text("抄送：${it.joinToString(", ")}", fontSize = 12.5.sp, color = c.ink3)
            }
        }

        if (editing) {
            OutlinedTextField(
                value = editedText,
                onValueChange = { editedText = it },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = editedText,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                color = c.prose,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.subtle)
                    .padding(11.dp),
            )
        }

        if (!errorMsg.isNullOrBlank()) {
            Text(errorMsg!!, fontSize = 12.5.sp, color = c.danger)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            DangerTintButton(enabled = !busy, onClick = { submit("reject") }, height = 40.dp, modifier = Modifier.weight(1f)) {
                Text(if (draft.isEmail) "不发" else "驳回")
            }
            SolidPrimaryButton(enabled = !busy, onClick = { submit("approve") }, height = 40.dp, modifier = Modifier.weight(1.3f)) {
                Text(if (draft.isEmail) "发送" else "批准通过")
            }
        }
    }
}
