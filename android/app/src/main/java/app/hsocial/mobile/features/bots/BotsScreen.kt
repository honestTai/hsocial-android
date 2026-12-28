package app.hsocial.mobile.features.bots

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.PermissionMode
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.Chevron
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.launch

/**
 * 底部「助理」Tab 根页面（1:1 复刻 iOS BotsView.swift）：
 * 直接进入主助理持续对话；无助理时自动从模板创建或展示 5 种空态，并支持全部助理列表与自定义创建弹层。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotsScreen(
    model: AppModel,
    onNavigate: (AppRoute) -> Unit,
    onOpenInbox: () -> Unit,
    onAddComputer: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()

    var autoCreating by remember { mutableStateOf(false) }
    var autoCreateFailed by remember { mutableStateOf(false) }
    var showAllSheet by remember { mutableStateOf(false) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }

    val mainBot = model.mainAssistant
    val assistantServers = model.assistantServers
    val createHost = model.preferredAutoCreateBotHost

    LaunchedEffect(model.allBots.size, model.allOnlineHostsLoadedBots, createHost?.hostId, autoCreateFailed) {
        if (model.allBots.isEmpty() && !autoCreating && !autoCreateFailed && model.allOnlineHostsLoadedBots && createHost != null) {
            autoCreating = true
            try {
                val created = model.createBotFromTemplate(createHost.hostId, createHost.viaHostId, "assistant")
                if (created != null) {
                    model.rememberOpenedBot(createHost.hostId, created.id)
                } else {
                    autoCreateFailed = true
                }
            } finally {
                autoCreating = false
            }
        }
    }

    if (mainBot != null) {
        BotDetailScreen(
            model = model,
            hostId = mainBot.hostId,
            initialViaHostId = mainBot.viaHostId,
            botId = mainBot.bot.id,
            isRootTab = true,
            onNavigate = onNavigate,
            onOpenAllAssistants = { showAllSheet = true },
        )
    } else {
        Column(modifier = Modifier.fillMaxSize().background(c.desk)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 20.dp, end = 16.dp),
            ) {
                Text("助理", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = c.ink)
                Spacer(Modifier.weight(1f))
                if (assistantServers.isNotEmpty()) {
                    GlassCircleButton(
                        icon = Icons.Rounded.MoreHoriz,
                        contentDescription = "全部助理",
                        size = 40.dp,
                        onClick = { showAllSheet = true },
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    if (!refreshing) {
                        refreshing = true
                        autoCreateFailed = false
                        scope.launch {
                            try {
                                model.refreshAll()
                            } finally {
                                refreshing = false
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        when {
                            model.hosts.isEmpty() -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .surfaceCard(radius = 16.dp, padding = 14.dp)
                                        .clickable(onClick = onAddComputer),
                                ) {
                                    IconTile(Icons.Rounded.QrCodeScanner, c.primaryLabel, size = 38.dp)
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                        Text("先配对电脑或云服务器", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                        Text("助理住在云服务器上，扫码连上就能用", fontSize = 12.5.sp, color = c.ink3)
                                    }
                                    Chevron()
                                }
                            }

                            model.anyConnected && assistantServers.isEmpty() -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 16.dp),
                                ) {
                                    IconTile(Icons.Rounded.Dns, c.violet, size = 42.dp)
                                    Text("助理住在云服务器上", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                    Text("在电脑上打开「助理」，点「添加服务器」。装好后这里会自动出现。", fontSize = 14.sp, lineHeight = 20.sp, color = c.ink2)
                                }
                            }

                            autoCreating || (assistantServers.any { it.usable } && !model.allOnlineHostsLoadedBots) -> {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 18.dp),
                                ) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink, modifier = Modifier.size(20.dp))
                                    Text(if (autoCreating) "正在准备你的助理…" else "正在加载助理…", fontSize = 15.sp, color = c.ink)
                                }
                            }

                            !assistantServers.any { it.usable } -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 16.dp),
                                ) {
                                    Text("现在连不上服务器", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                    Text("连上以后就能继续和助理对话。", fontSize = 14.sp, color = c.ink2)
                                    SolidPrimaryButton(onClick = { model.reconnectAll() }, height = 42.dp) { Text("重连") }
                                }
                            }

                            else -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 16.dp),
                                ) {
                                    val msg = if (createHost == null) {
                                        "这台手机对服务器只有查看权限，创建助理需要写入确认权限"
                                    } else {
                                        "未能自动创建默认助理"
                                    }
                                    Text(msg, fontSize = 14.5.sp, color = c.ink2, lineHeight = 20.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (createHost != null) {
                                            SolidPrimaryButton(onClick = { autoCreateFailed = false }, height = 40.dp) { Text("重试") }
                                        }
                                        SecondaryRingButton(onClick = { showAllSheet = true }, height = 40.dp) { Text("浏览模板") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAllSheet) {
        AssistantsListSheet(
            model = model,
            onSelectBot = { hostId, viaHostId, botId ->
                model.rememberOpenedBot(hostId, botId)
                showAllSheet = false
            },
            onOpenInbox = {
                showAllSheet = false
                onOpenInbox()
            },
            onCreateCustom = {
                showAllSheet = false
                showCreateSheet = true
            },
            onDismiss = { showAllSheet = false },
        )
    }

    if (showCreateSheet) {
        CreateCustomBotSheet(
            model = model,
            onCreated = { hostId, botId ->
                model.rememberOpenedBot(hostId, botId)
                showCreateSheet = false
            },
            onDismiss = { showCreateSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistantsListSheet(
    model: AppModel,
    onSelectBot: (hostId: String, viaHostId: String?, botId: String) -> Unit,
    onOpenInbox: () -> Unit,
    onCreateCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val creationHosts = model.assistantServers.filter { it.usable && it.canConfirmWrites }
    var chosenHostId by remember(creationHosts) { mutableStateOf(creationHosts.firstOrNull()?.hostId) }
    var showHostMenu by remember { mutableStateOf(false) }
    var creatingTemplateId by remember { mutableStateOf<String?>(null) }

    val selectedCreateHost = creationHosts.firstOrNull { it.hostId == chosenHostId } ?: creationHosts.firstOrNull()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
                Text("全部助理", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(enabled = selectedCreateHost != null, onClick = onCreateCustom) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("新建", color = if (selectedCreateHost != null) c.link else c.faint)
                }
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            ) {
                // 待审批草稿横向滑动区
                if (model.allPendingDrafts.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(c.attentionDot))
                                Text("待审批草稿 (${model.allPendingDrafts.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                Spacer(Modifier.weight(1f))
                                Text("全部", fontSize = 13.sp, color = c.link, modifier = Modifier.clickable(onClick = onOpenInbox))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                model.allPendingDrafts.forEach { d ->
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.width(286.dp).surfaceCard(radius = 16.dp, padding = 12.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("${d.draft.botName} · ${d.draft.actionLabel}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText, modifier = Modifier.weight(1f))
                                            Text(Format.relative(d.draft.createdAt), fontSize = 11.sp, color = c.ink3)
                                        }
                                        Text(d.draft.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(d.draft.content, fontSize = 12.5.sp, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            SolidPrimaryButton(
                                                onClick = { scope.launch { model.resolveBotDraft(d.hostId, d.viaHostId, d.draft.id, "approve", isEmail = d.draft.isEmail) } },
                                                height = 34.dp,
                                                modifier = Modifier.weight(1f),
                                            ) { Text(if (d.draft.isEmail) "发送" else "批准", fontSize = 12.5.sp) }
                                            SecondaryRingButton(
                                                onClick = { scope.launch { model.resolveBotDraft(d.hostId, d.viaHostId, d.draft.id, "reject", isEmail = d.draft.isEmail) } },
                                                height = 34.dp,
                                                modifier = Modifier.weight(1f),
                                            ) { Text(if (d.draft.isEmail) "不发" else "驳回", fontSize = 12.5.sp) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 我的助理
                if (model.allBots.isNotEmpty()) {
                    item { Text("我的助理 (${model.allBots.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }
                    items(model.allBots, key = { it.id }) { item ->
                        val isCurrent = model.mainAssistant?.id == item.id
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 16.dp, padding = 12.dp)
                                .clickable { onSelectBot(item.hostId, item.viaHostId, item.bot.id) },
                        ) {
                            IconTile(Icons.Rounded.AutoAwesome, Color(item.bot.accentColorHex.toLong() or 0xFF000000), size = 40.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(item.bot.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                    if (isCurrent) StatusChip("当前", tone = StatusChipTone.Good)
                                    when {
                                        item.bot.circuitBreaker.tripped -> StatusChip("风控熔断", tone = StatusChipTone.Attention)
                                        !item.bot.enabled -> StatusChip("已暂停", tone = StatusChipTone.Neutral)
                                        item.bot.mainRunning == true -> StatusChip("执行中", tone = StatusChipTone.Attention)
                                    }
                                }
                                Text(item.bot.description.ifBlank { "自定义个人助理" }, fontSize = 12.5.sp, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    HostGlyph(item.hostPlatform, size = 11.dp, tint = c.ink3)
                                    Text("${item.hostName} · 今日 ${item.bot.stats.todayRuns}/${item.bot.rateLimits.maxActionsPerDay}", fontSize = 11.5.sp, color = c.ink3)
                                }
                            }
                            Chevron()
                        }
                    }
                }

                // 模板区
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (model.allBots.isEmpty()) "从模板创建" else "更多模板", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink3, modifier = Modifier.weight(1f))
                        if (creationHosts.size > 1) {
                            Box {
                                QuietButton(onClick = { showHostMenu = true }) {
                                    Text(selectedCreateHost?.name ?: "服务器离线，请重选", fontSize = 12.sp)
                                }
                                DropdownMenu(expanded = showHostMenu, onDismissRequest = { showHostMenu = false }) {
                                    creationHosts.forEach { h ->
                                        DropdownMenuItem(text = { Text(h.name) }, onClick = { showHostMenu = false; chosenHostId = h.hostId })
                                    }
                                }
                            }
                        }
                    }
                }
                items(model.botTemplates, key = { it.id }) { tpl ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp),
                    ) {
                        IconTile(Icons.Rounded.AutoAwesome, Color(tpl.accentColorHex.toLong() or 0xFF000000), size = 38.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                            Text(tpl.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text(tpl.description, fontSize = 12.5.sp, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        PillButton(
                            text = if (creatingTemplateId == tpl.id) "创建中" else "创建",
                            solid = true,
                            enabled = selectedCreateHost != null && creatingTemplateId == null,
                            onClick = {
                                val target = selectedCreateHost ?: return@PillButton
                                creatingTemplateId = tpl.id
                                scope.launch {
                                    try {
                                        val created = model.createBotFromTemplate(target.hostId, target.viaHostId, tpl.id)
                                        if (created != null) onSelectBot(target.hostId, target.viaHostId, created.id)
                                    } finally {
                                        creatingTemplateId = null
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateCustomBotSheet(
    model: AppModel,
    onCreated: (hostId: String, botId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val usableTargets = model.assistantServers.filter { it.usable && it.canConfirmWrites }
    var hostId by remember { mutableStateOf(usableTargets.firstOrNull()?.hostId) }
    var name by remember { mutableStateOf("") }
    var handle by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var perm by remember { mutableStateOf(PermissionMode.confirmWrites) }
    var roleMd by remember { mutableStateOf("# 角色职责\n\n你是一名可靠的个人助理，帮助我高效整理信息、追踪待办并推进任务。") }
    var saving by remember { mutableStateOf(false) }

    val selectedHost = usableTargets.firstOrNull { it.hostId == hostId }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
                Text("新建个人助理", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(
                    enabled = !saving && name.isNotBlank() && selectedHost != null,
                    onClick = {
                        val t = selectedHost ?: return@TextButton
                        saving = true
                        scope.launch {
                            try {
                                val agentId = model.agentsResponse(t.hostId, t.viaHostId)?.defaultAgent ?: "codex"
                                val created = model.saveBot(
                                    hostId = t.hostId,
                                    viaHostId = t.viaHostId,
                                    params = mapOf(
                                        "name" to name.trim().json,
                                        "handle" to handle.trim().ifEmpty { name.trim() }.json,
                                        "description" to desc.trim().json,
                                        "roleMarkdown" to roleMd.json,
                                        "permissionCeiling" to perm.rawValue.json,
                                        "agentId" to agentId.json,
                                    ),
                                )
                                if (created != null) onCreated(t.hostId, created.id)
                            } finally {
                                saving = false
                            }
                        }
                    },
                ) { Text(if (saving) "创建中…" else "创建", fontWeight = FontWeight.SemiBold, color = c.link) }
            }

            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称，如 内容编辑") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = handle, onValueChange = { handle = it }, label = { Text("代号，如 xhs-writer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("一句话职责说明") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            if (usableTargets.size > 1) {
                FilterTabs(
                    selection = hostId,
                    items = usableTargets.map { it.hostId to it.name },
                    onSelect = { hostId = it },
                    horizontalPadding = 0.dp,
                )
            }

            val allowedPerms = PermissionMode.entries.filter { it != PermissionMode.full || selectedHost?.hasFullAccess == true }
            FilterTabs(
                selection = perm,
                items = allowedPerms.map { it to it.label },
                onSelect = { perm = it },
                horizontalPadding = 0.dp,
            )

            OutlinedTextField(
                value = roleMd,
                onValueChange = { roleMd = it },
                label = { Text("角色指令") },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
