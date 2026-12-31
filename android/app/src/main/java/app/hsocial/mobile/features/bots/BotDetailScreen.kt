package app.hsocial.mobile.features.bots

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.BotSummary
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.PermissionMode
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.conversation.SelectableTextSheet
import app.hsocial.mobile.features.files.DeviceInboxSheet
import app.hsocial.mobile.features.files.FileDraftController
import app.hsocial.mobile.features.sessions.ModelPickerSheet
import kotlinx.coroutines.launch

private enum class BotInspectorSheet(val title: String) {
    Tasks("任务台账"),
    Drafts("草稿审批"),
    Routines("定时任务"),
    Memory("长期记忆"),
    Config("人设护栏"),
}

/**
 * 个人助理详情与持续对话页（1:1 复刻 iOS BotDetailView.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotDetailScreen(
    model: AppModel,
    hostId: String,
    initialViaHostId: String?,
    botId: String,
    isRootTab: Boolean = false,
    onNavigate: (AppRoute) -> Unit,
    onOpenAllAssistants: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val c = Theme.colors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()

    val item = model.botItem(hostId, initialViaHostId, botId)
    val bot = item?.bot
    val viaHostId = item?.viaHostId ?: initialViaHostId
    val target = model.targetInfo(hostId, viaHostId)
    val usable = model.isTargetUsable(hostId, viaHostId)
    val snapshot = model.botsSnapshot(hostId, viaHostId)
    val serverAgents = model.agentsResponse(hostId, viaHostId)?.installed.orEmpty()

    var ensuredSessionId by remember(hostId, botId) { mutableStateOf(bot?.mainSessionId) }
    val mainSessionId = bot?.mainSessionId ?: ensuredSessionId
    val mainDetail = mainSessionId?.let { model.sessionDetail(hostId, viaHostId, it) }
    val mainDigest = mainSessionId?.let { model.sessionDigest(hostId, viaHostId, it) }
    val isMainRunning = bot?.mainRunning == true || mainDigest?.running == true

    LaunchedEffect(hostId, botId, usable) {
        if (!usable) return@LaunchedEffect
        model.ensureAgentsLoaded(hostId, viaHostId)
        val sid = bot?.mainSessionId ?: runCatching { model.ensureBotMainSession(hostId, viaHostId, botId) }.getOrNull()
        if (sid != null) {
            ensuredSessionId = sid
            model.loadSession(hostId, viaHostId, sid)
        }
    }

    DisposableEffect(hostId, viaHostId, mainSessionId) {
        val lease = mainSessionId?.let { model.acquireSessionSubscription(hostId, viaHostId, it) }
        onDispose { if (lease != null) model.releaseSessionSubscription(lease) }
    }

    var text by remember(botId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var resettingChat by remember { mutableStateOf(false) }
    var scrollToken by remember(botId) { mutableIntStateOf(0) }
    var showSwitchMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showInboxPicker by remember { mutableStateOf(false) }
    var showBaseSheet by remember { mutableStateOf(false) }
    var showHandoffSheet by remember { mutableStateOf(false) }
    var activeInspector by remember { mutableStateOf<BotInspectorSheet?>(null) }
    var selectableText by remember { mutableStateOf<String?>(null) }

    val fileDraft = remember(botId) { FileDraftController(model, scope, context) }
    LaunchedEffect(target?.id) { fileDraft.bindTarget(target) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && target != null) fileDraft.uploadUri(target, uri)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && target != null) fileDraft.uploadUri(target, uri)
    }

    if (bot == null) {
        Box(Modifier.fillMaxSize().background(c.canvas), contentAlignment = Alignment.Center) {
            Text("正在加载助理…", color = c.ink3)
        }
        return
    }

    val botPendingDrafts = snapshot?.drafts.orEmpty().filter { it.botId == bot.id && it.status == "pending" }
    val siblingBots = snapshot?.bots.orEmpty().filter { it.id != bot.id }
    val needsAccount = snapshot?.baseNeedsAccount(bot, serverAgents) == true
    val needsGoogle = bot.needs.orEmpty().any { it.kind == "google" }
    val baseLabel = if (bot.baseIsAuto) "自动" else model.modelName(hostId, viaHostId, bot.agentId, bot.modelId)

    fun sendBotMessage(overrideText: String? = null) {
        val content = (overrideText ?: text).trim()
        if (content.isEmpty() && fileDraft.attachmentIds.isEmpty()) return
        sending = true
        scope.launch {
            try {
                model.sendBotChat(
                    hostId = hostId,
                    viaHostId = viaHostId,
                    botId = bot.id,
                    text = content.ifEmpty { "请查看附件" },
                    attachmentIds = fileDraft.attachmentIds,
                    targetHostId = "local",
                    background = false,
                )
                if (overrideText == null) text = ""
                fileDraft.clear()
                scrollToken++
            } catch (e: Exception) {
                model.showToast("exclamationmark.triangle.fill", e.message ?: "发送失败", true)
            } finally {
                sending = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.canvas)
            .imePadding(),
    ) {
        // 顶部栏
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (!isRootTab) {
                GlassCircleButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    size = 40.dp,
                    onClick = onBack,
                )
            } else {
                Spacer(Modifier.size(40.dp))
            }

            Box(modifier = Modifier.weight(1f)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showSwitchMenu = true }
                        .padding(vertical = 2.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(bot.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (usable) c.online else c.faint))
                        Text(
                            text = if (usable) "一直在线 · ${target?.name ?: hostId}" else "离线",
                            fontSize = 11.5.sp,
                            color = c.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                DropdownMenu(expanded = showSwitchMenu, onDismissRequest = { showSwitchMenu = false }) {
                    model.allBots.forEach { other ->
                        DropdownMenuItem(
                            text = { Text("${other.bot.name} · ${other.hostName}") },
                            trailingIcon = if (other.hostId == hostId && other.bot.id == bot.id) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            onClick = {
                                showSwitchMenu = false
                                model.rememberOpenedBot(other.hostId, other.bot.id)
                                if (!isRootTab) onNavigate(AppRoute.Bot(other.hostId, other.viaHostId, other.bot.id))
                            },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("管理服务器定时任务") },
                        onClick = { showSwitchMenu = false; onNavigate(AppRoute.Schedules(hostId)) },
                    )
                    DropdownMenuItem(
                        text = { Text("全部助理与模板") },
                        onClick = { showSwitchMenu = false; onOpenAllAssistants() },
                    )
                }
            }

            Box {
                GlassCircleButton(
                    icon = Icons.Rounded.MoreHoriz,
                    contentDescription = "助理菜单",
                    size = 40.dp,
                    badgeCount = botPendingDrafts.size,
                    onClick = { showMoreMenu = true },
                )
                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                    DropdownMenuItem(text = { Text("任务台账 (${bot.workLedger.size})") }, onClick = { showMoreMenu = false; activeInspector = BotInspectorSheet.Tasks })
                    DropdownMenuItem(text = { Text("草稿审批 (${botPendingDrafts.size})") }, onClick = { showMoreMenu = false; activeInspector = BotInspectorSheet.Drafts })
                    if (!bot.routines.isNullOrEmpty()) {
                        DropdownMenuItem(text = { Text("定时任务 (${bot.routines.size})") }, onClick = { showMoreMenu = false; activeInspector = BotInspectorSheet.Routines })
                    }
                    DropdownMenuItem(text = { Text("长期记忆 (${bot.memory.size})") }, onClick = { showMoreMenu = false; activeInspector = BotInspectorSheet.Memory })
                    DropdownMenuItem(
                        text = { Text("底座：$baseLabel") },
                        enabled = serverAgents.isNotEmpty(),
                        onClick = { showMoreMenu = false; showBaseSheet = true },
                    )
                    DropdownMenuItem(text = { Text("人设与护栏") }, onClick = { showMoreMenu = false; activeInspector = BotInspectorSheet.Config })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("管理服务器定时任务") }, onClick = { showMoreMenu = false; onNavigate(AppRoute.Schedules(hostId)) })
                    DropdownMenuItem(text = { Text("全部助理与模板") }, onClick = { showMoreMenu = false; onOpenAllAssistants() })
                    DropdownMenuItem(
                        text = { Text("开启新对话（保留记忆）") },
                        enabled = !resettingChat && !isMainRunning && usable,
                        onClick = {
                            showMoreMenu = false
                            resettingChat = true
                            scope.launch {
                                try {
                                    val sid = model.resetBotMainChat(hostId, viaHostId, bot.id)
                                    ensuredSessionId = sid
                                    model.loadSession(hostId, viaHostId, sid)
                                } finally {
                                    resettingChat = false
                                }
                            }
                        },
                    )
                    if (siblingBots.isNotEmpty()) {
                        DropdownMenuItem(text = { Text("委派工单给其他分身") }, onClick = { showMoreMenu = false; showHandoffSheet = true })
                    }
                    DropdownMenuItem(
                        text = { Text(if (bot.enabled) "暂停助理" else "启用助理") },
                        onClick = { showMoreMenu = false; scope.launch { model.toggleBot(hostId, viaHostId, bot.id, !bot.enabled) } },
                    )
                    if (bot.circuitBreaker.tripped) {
                        DropdownMenuItem(
                            text = { Text("解除风控熔断") },
                            onClick = { showMoreMenu = false; scope.launch { model.resetBotBreaker(hostId, viaHostId, bot.id) } },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("移除助理", color = c.danger) },
                        onClick = {
                            showMoreMenu = false
                            scope.launch {
                                if (model.deleteBot(hostId, viaHostId, bot.id) && !isRootTab) onBack()
                            }
                        },
                    )
                }
            }
        }

        // 风控熔断横幅
        if (bot.circuitBreaker.tripped) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.dangerTint)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.danger, modifier = Modifier.size(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("已触发风控熔断", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.dangerText)
                    bot.circuitBreaker.reason?.let { Text(it, fontSize = 12.sp, color = c.dangerText) }
                }
                QuietButton(onClick = { scope.launch { model.resetBotBreaker(hostId, viaHostId, bot.id) } }) { Text("解除") }
            }
        }

        // 助理通知条
        bot.lastNotice?.let { notice ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.subtle)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(notice.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(notice.summary, fontSize = 12.sp, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                notice.sessionId?.let { sid ->
                    Text(
                        text = "查看",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.link,
                        modifier = Modifier.clickable {
                            val (h, v) = model.resolveLedgerRoute(hostId, viaHostId, notice.targetHostId ?: "local")
                            onNavigate(AppRoute.Session(h, v, sid))
                        },
                    )
                }
                IconButton(onClick = { scope.launch { model.clearBotNotice(hostId, viaHostId, bot.id) } }, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = c.ink3, modifier = Modifier.size(14.dp))
                }
            }
        }

        // 主聊天时间线
        BotChatTimeline(
            conversationKey = "$hostId:${bot.id}:$mainSessionId",
            bot = bot,
            entries = mainDetail?.entries.orEmpty(),
            running = isMainRunning,
            needsAccount = needsAccount,
            needsAccountAgentName = model.agentName(hostId, viaHostId, bot.agentId),
            needsGoogle = needsGoogle,
            pendingDrafts = botPendingDrafts,
            scrollToBottomToken = scrollToken,
            onRefresh = {
                model.refreshBotsForTarget(hostId, viaHostId)
                mainSessionId?.let { model.loadSession(hostId, viaHostId, it) }
            },
            onTapBackground = { focusManager.clearFocus() },
            onQuickPrompt = { sendBotMessage(it) },
            onOpenArtifact = { link -> onNavigate(AppRoute.File(hostId, viaHostId, link.path, link.name)) },
            onSelectText = { selectableText = it },
            onRespondPermission = { entry, decision ->
                mainSessionId?.let { sid ->
                    scope.launch { model.respondPermission(hostId, viaHostId, sid, entry, decision) }
                }
            },
            onResolveDraft = { draft, decision, edited ->
                model.resolveBotDraftError(hostId, viaHostId, draft.id, decision, edited, draft.isEmail)
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        // 底部输入栏
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (fileDraft.pills.isNotEmpty() || fileDraft.progress != null || fileDraft.error != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    fileDraft.pills.forEach { p ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(CircleShape).background(c.subtle).padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(p.name, fontSize = 12.sp, color = c.ink, maxLines = 1, modifier = Modifier.widthIn(max = 120.dp))
                            Icon(Icons.Rounded.Close, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp).clickable { fileDraft.remove(p.id) })
                        }
                    }
                }
                fileDraft.progress?.let { LinearProgressIndicator(progress = { it }, modifier = Modifier.fillMaxWidth(), color = c.orange) }
                fileDraft.error?.let { Text(it, fontSize = 12.sp, color = c.danger) }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.composerCard)
                    .border(0.5.dp, c.line, RoundedCornerShape(24.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(c.subtle).clickable { showPlusMenu = true },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "添加附件", tint = c.ink, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = showPlusMenu, onDismissRequest = { showPlusMenu = false }) {
                        val canAttach = usable && fileDraft.progress == null && fileDraft.pills.size < 6
                        DropdownMenuItem(text = { Text("添加文件") }, leadingIcon = { Icon(Icons.Rounded.Description, null) }, enabled = canAttach && target?.canConfirmWrites == true, onClick = { showPlusMenu = false; filePicker.launch(arrayOf("*/*")) })
                        DropdownMenuItem(text = { Text("从相册选择") }, leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) }, enabled = canAttach && target?.canConfirmWrites == true, onClick = { showPlusMenu = false; photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        DropdownMenuItem(text = { Text("从设备收件箱选择") }, leadingIcon = { Icon(Icons.Rounded.Inbox, null) }, enabled = canAttach, onClick = { showPlusMenu = false; showInboxPicker = true })
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    if (text.isEmpty()) Text("想让我做什么？", fontSize = 15.sp, color = c.faint)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        textStyle = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, color = c.ink),
                        cursorBrush = SolidColor(c.orange),
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // 底座切换胶囊
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(30.dp)
                        .clip(CircleShape)
                        .background(c.subtle)
                        .clickable(enabled = serverAgents.isNotEmpty()) { showBaseSheet = true }
                        .padding(horizontal = 9.dp),
                ) {
                    if (!bot.baseIsAuto) AgentMark(bot.agentId, size = 14.dp)
                    Text(baseLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 84.dp))
                }

                if (isMainRunning && mainSessionId != null && text.isBlank()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c.inkFill)
                            .clickable { scope.launch { model.cancel(hostId, viaHostId, mainSessionId) } },
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "停止", tint = c.onInkFill, modifier = Modifier.size(16.dp))
                    }
                } else {
                    val canSend = usable && !sending && (text.isNotBlank() || fileDraft.pills.isNotEmpty())
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (canSend) c.orange else c.subtle)
                            .clickable(enabled = canSend) {
                                focusManager.clearFocus()
                                sendBotMessage()
                            },
                    ) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "发送", tint = if (canSend) Color.White else c.faint, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    // Inspector 弹层（任务台账 / 草稿审批 / 定时任务 / 长期记忆 / 人设护栏）
    activeInspector?.let { sheet ->
        BotInspectorModal(
            sheet = sheet,
            model = model,
            hostId = hostId,
            viaHostId = viaHostId,
            bot = bot,
            pendingDrafts = botPendingDrafts,
            onNavigate = {
                activeInspector = null
                onNavigate(it)
            },
            onDismiss = { activeInspector = null },
        )
    }

    if (showBaseSheet) {
        AssistantBaseModal(
            model = model,
            hostId = hostId,
            viaHostId = viaHostId,
            bot = bot,
            serverAgents = serverAgents,
            signedOut = { aid -> snapshot?.signedOut(aid) == true },
            onDismiss = { showBaseSheet = false },
        )
    }

    if (showHandoffSheet && siblingBots.isNotEmpty()) {
        BotHandoffSheet(
            siblings = siblingBots,
            onSubmit = { toHandle, promptText ->
                scope.launch {
                    model.handoffBot(hostId, viaHostId, bot.id, toHandle, promptText)
                    showHandoffSheet = false
                }
            },
            onDismiss = { showHandoffSheet = false },
        )
    }

    if (showInboxPicker && target != null) {
        DeviceInboxSheet(model = model, target = target, choose = { fileDraft.addExisting(it) }, onDismiss = { showInboxPicker = false })
    }

    selectableText?.let { SelectableTextSheet(text = it, onDismiss = { selectableText = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotInspectorModal(
    sheet: BotInspectorSheet,
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    bot: BotSummary,
    pendingDrafts: List<app.hsocial.mobile.core.BotDraftApproval>,
    onNavigate: (AppRoute) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(sheet.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
            }

            when (sheet) {
                BotInspectorSheet.Tasks -> {
                    if (bot.workLedger.isEmpty()) {
                        Text("暂无后台 / 跨机 / 定时任务记录", fontSize = 14.sp, color = c.ink3, modifier = Modifier.padding(vertical = 24.dp))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.weight(1f, fill = false)) {
                            items(bot.workLedger, key = { it.id }) { row ->
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusChip(row.statusLabel, tone = if (row.status == "done") StatusChipTone.Good else if (row.status in setOf("running", "waiting_approval")) StatusChipTone.Attention else StatusChipTone.Neutral)
                                        Text(row.targetHostName, fontSize = 12.sp, color = c.ink3, modifier = Modifier.weight(1f))
                                        Text(Format.relative(row.updatedAt), fontSize = 11.5.sp, color = c.ink3)
                                    }
                                    Text(row.prompt, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (row.summary.isNotBlank()) Text(row.summary, fontSize = 12.5.sp, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                        row.sessionId?.let { sid ->
                                            QuietButton(onClick = {
                                                val (h, v) = model.resolveLedgerRoute(hostId, viaHostId, row.targetHostId)
                                                onNavigate(AppRoute.Session(h, v, sid))
                                            }) { Text("打开执行对话", fontSize = 12.sp) }
                                        }
                                        row.artifacts.orEmpty().forEach { art ->
                                            QuietButton(onClick = {
                                                val (h, v) = model.resolveLedgerRoute(hostId, viaHostId, row.targetHostId)
                                                onNavigate(AppRoute.File(h, v, art, art.substringAfterLast('/')))
                                            }) { Text(art.substringAfterLast('/'), fontSize = 12.sp) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                BotInspectorSheet.Drafts -> {
                    if (pendingDrafts.isEmpty()) {
                        Text("当前没有待审批草稿", fontSize = 14.sp, color = c.ink3, modifier = Modifier.padding(vertical = 24.dp))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.weight(1f, fill = false)) {
                            items(pendingDrafts, key = { it.id }) { d ->
                                InlineBotDraftCard(draft = d) { draft, decision, edited ->
                                    model.resolveBotDraftError(hostId, viaHostId, draft.id, decision, edited, draft.isEmail)
                                }
                            }
                        }
                    }
                }

                BotInspectorSheet.Routines -> {
                    val routines = bot.routines.orEmpty()
                    if (routines.isEmpty()) {
                        Text("暂无定时任务", fontSize = 14.sp, color = c.ink3, modifier = Modifier.padding(vertical = 24.dp))
                    } else {
                        routines.forEach { r ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().surfaceCard(radius = 14.dp, padding = 12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(r.title, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                    Text(r.scheduleText, fontSize = 12.sp, color = c.ink3)
                                }
                                Switch(checked = r.enabled, onCheckedChange = { on -> scope.launch { model.toggleBotRoutine(hostId, viaHostId, bot.id, r.id, on) } })
                                IconButton(onClick = { scope.launch { model.deleteBotRoutine(hostId, viaHostId, bot.id, r.id) } }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = c.danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                BotInspectorSheet.Memory -> {
                    var category by remember { mutableStateOf("fact") }
                    var memInput by remember { mutableStateOf("") }
                    Text("聊天中直接说“记住…”也会自动沉淀到这里。", fontSize = 12.5.sp, color = c.ink3)
                    FilterTabs(
                        selection = category,
                        items = listOf("style" to "风格", "rule" to "规则", "lead" to "线索", "fact" to "事实"),
                        onSelect = { category = it },
                        horizontalPadding = 0.dp,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = memInput,
                            onValueChange = { memInput = it },
                            placeholder = { Text("输入一条长期记忆…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        SolidPrimaryButton(
                            enabled = memInput.isNotBlank(),
                            onClick = {
                                val t = memInput.trim()
                                memInput = ""
                                scope.launch { model.addBotMemory(hostId, viaHostId, bot.id, t, category) }
                            },
                            height = 48.dp,
                        ) { Text("写入") }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.weight(1f, fill = false)) {
                        items(bot.memory, key = { it.id }) { m ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().surfaceCard(radius = 14.dp, padding = 12.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                                    StatusChip(m.categoryLabel, tone = StatusChipTone.Neutral)
                                    Text(m.text, fontSize = 14.sp, color = c.ink)
                                }
                                IconButton(onClick = { scope.launch { model.deleteBotMemory(hostId, viaHostId, bot.id, m.id) } }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = c.danger, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                BotInspectorSheet.Config -> {
                    var name by remember(bot.id) { mutableStateOf(bot.name) }
                    var desc by remember(bot.id) { mutableStateOf(bot.description) }
                    var roleMd by remember(bot.id) { mutableStateOf(bot.roleMarkdown) }
                    var perm by remember(bot.id) { mutableStateOf(PermissionMode.from(bot.permissionCeiling) ?: PermissionMode.confirmWrites) }
                    var maxHour by remember(bot.id) { mutableIntStateOf(bot.rateLimits.maxActionsPerHour) }
                    var maxDay by remember(bot.id) { mutableIntStateOf(bot.rateLimits.maxActionsPerDay) }
                    var saving by remember { mutableStateOf(false) }

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.weight(1f, fill = false)) {
                        item { OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                        item { OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("职责说明") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                        item {
                            FilterTabs(
                                selection = perm,
                                items = PermissionMode.entries.map { it to it.label },
                                onSelect = { perm = it },
                                horizontalPadding = 0.dp,
                            )
                        }
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("每小时上限：$maxHour 次", fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f))
                                QuietButton(onClick = { maxHour = (maxHour - 5).coerceAtLeast(1) }) { Text("-") }
                                QuietButton(onClick = { maxHour = (maxHour + 5).coerceAtMost(200) }) { Text("+") }
                            }
                        }
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("每日上限：$maxDay 次", fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f))
                                QuietButton(onClick = { maxDay = (maxDay - 10).coerceAtLeast(1) }) { Text("-") }
                                QuietButton(onClick = { maxDay = (maxDay + 10).coerceAtMost(1000) }) { Text("+") }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = roleMd,
                                onValueChange = { roleMd = it },
                                label = { Text("角色指令 (ROLE.md)") },
                                minLines = 5,
                                maxLines = 10,
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = c.ink),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        item {
                            SolidPrimaryButton(
                                enabled = !saving && name.isNotBlank(),
                                onClick = {
                                    saving = true
                                    scope.launch {
                                        try {
                                            model.saveBot(
                                                hostId,
                                                viaHostId,
                                                mapOf(
                                                    "id" to bot.id.json,
                                                    "handle" to bot.handle.json,
                                                    "name" to name.trim().json,
                                                    "description" to desc.trim().json,
                                                    "roleMarkdown" to roleMd.json,
                                                    "permissionCeiling" to perm.rawValue.json,
                                                    "rateLimits" to JSONValue.Object(
                                                        mapOf(
                                                            "maxActionsPerHour" to JSONValue.Number(maxHour),
                                                            "maxActionsPerDay" to JSONValue.Number(maxDay),
                                                            "cooldownSec" to JSONValue.Number(bot.rateLimits.cooldownSec),
                                                        ),
                                                    ),
                                                ),
                                            )
                                            onDismiss()
                                        } finally {
                                            saving = false
                                        }
                                    }
                                },
                                height = 46.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(if (saving) "保存中…" else "保存人设与护栏") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistantBaseModal(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    bot: BotSummary,
    serverAgents: List<app.hsocial.mobile.core.AgentInfo>,
    signedOut: (String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var auto by remember(bot.id) { mutableStateOf(bot.baseIsAuto) }
    var agentId by remember(bot.id) { mutableStateOf(bot.agentId) }
    var modelId by remember(bot.id) { mutableStateOf(bot.modelId) }
    var effort by remember(bot.id) { mutableStateOf(bot.effort) }
    var showModelDetail by remember { mutableStateOf(false) }

    fun persist(nextAuto: Boolean, nextAgent: String, nextModel: String, nextEffort: String?) {
        auto = nextAuto
        agentId = nextAgent
        modelId = nextModel
        effort = nextEffort
        scope.launch {
            model.saveBot(
                hostId = hostId,
                viaHostId = viaHostId,
                params = buildMap {
                    put("id", bot.id.json)
                    put("agentAuto", JSONValue.Bool(nextAuto))
                    put("agentId", nextAgent.json)
                    put("modelId", nextModel.json)
                    nextEffort?.let { put("effort", it.json) }
                },
                toast = "底座已更新",
            )
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("底座", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (auto) c.primaryFill else c.card)
                    .clickable { persist(true, agentId, modelId, effort) }
                    .padding(12.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.ink, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("自动", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text("用服务器上有账号、有额度的那个", fontSize = 12.sp, color = c.ink3)
                }
                if (auto) Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(18.dp))
            }

            serverAgents.forEach { a ->
                val selected = !auto && agentId == a.id
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) c.primaryFill else c.card)
                        .clickable { persist(false, a.id, a.defaultModel, a.defaultEffort) }
                        .padding(12.dp),
                ) {
                    AgentMark(a.id, size = 22.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(a.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.ink)
                        if (signedOut(a.id)) Text("还没有账号，在电脑上配置", fontSize = 12.sp, color = c.warning)
                    }
                    if (selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(18.dp))
                }
            }

            if (!auto) {
                QuietButton(onClick = { showModelDetail = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("选择具体模型与思考强度（当前：${model.modelName(hostId, viaHostId, agentId, modelId)}）")
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showModelDetail) {
        val currentAgent = serverAgents.firstOrNull { it.id == agentId }
        ModelPickerSheet(
            agent = currentAgent,
            installedAgents = serverAgents,
            currentModelId = modelId,
            currentEffort = effort,
            allowAgentSwitch = false,
            onSelectModel = { mid -> persist(false, agentId, mid, effort) },
            onSelectEffort = { eff -> persist(false, agentId, modelId, eff) },
            onSelectAgent = {},
            onDismiss = { showModelDetail = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotHandoffSheet(
    siblings: List<BotSummary>,
    onSubmit: (toHandle: String, prompt: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var chosenHandle by remember { mutableStateOf(siblings.first().handle) }
    var prompt by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
                Text("委派工单", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(enabled = prompt.isNotBlank(), onClick = { onSubmit(chosenHandle, prompt.trim()) }) {
                    Text("确认", fontWeight = FontWeight.SemiBold, color = c.link)
                }
            }
            siblings.forEach { sib ->
                val selected = sib.handle == chosenHandle
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.card)
                        .clickable { chosenHandle = sib.handle }
                        .padding(12.dp),
                ) {
                    Icon(if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked, contentDescription = null, tint = if (selected) c.ink else c.ink3)
                    Column {
                        Text(sib.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                        Text("@${sib.handle}", fontSize = 12.sp, color = c.ink3)
                    }
                }
            }
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("任务内容") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
