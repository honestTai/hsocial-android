package app.hsocial.mobile.features.manage

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.AgentLoginStatus
import app.hsocial.mobile.core.CcSwitchPreviewResponse
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.ManageClient
import app.hsocial.mobile.core.ManagedGoogleEnvelope
import app.hsocial.mobile.core.ManagedMemory
import app.hsocial.mobile.core.ManagedProviders
import app.hsocial.mobile.core.ProviderTestResult
import app.hsocial.mobile.core.ScheduleDateFormat
import app.hsocial.mobile.core.UsageQuotas
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.CardRow
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private val PROVIDER_AGENTS = listOf(
    "claude-code" to "Claude",
    "codex" to "Codex",
    "antigravity" to "Antigravity",
    "kimi" to "Kimi",
    "gemini" to "Gemini",
    "qwen" to "Qwen",
    "opencode" to "OpenCode",
)

private val LOGIN_AGENTS = listOf("claude-code", "codex", "kimi", "antigravity")

/**
 * 模型与供应商管理页（1:1 复刻 iOS ProvidersPage）。
 */
@Composable
fun ProvidersPage(client: ManageClient) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var selectedAgent by remember { mutableStateOf("claude-code") }
    var providers by remember { mutableStateOf<ManagedProviders?>(null) }
    var quotas by remember { mutableStateOf<UsageQuotas?>(null) }
    var logins by remember { mutableStateOf<Map<String, AgentLoginStatus>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }

    var showConnectSheet by remember { mutableStateOf(false) }
    var showCcSwitchSheet by remember { mutableStateOf(false) }
    var loginSheetAgent by remember { mutableStateOf<String?>(null) }
    var removeConfirm by remember { mutableStateOf<ManagedProviders.Item?>(null) }

    LaunchedEffect(client.hostId, reloadTick) {
        loading = true
        error = null
        try {
            providers = client.call<ManagedProviders>("providers.list")
            quotas = runCatching { client.call<UsageQuotas>("usage.quotas", timeout = 25.0) }.getOrNull()
            if (client.canEdit) {
                val map = mutableMapOf<String, AgentLoginStatus>()
                LOGIN_AGENTS.forEach { aid ->
                    runCatching { client.call<AgentLoginStatus>("agentLogin.status", mapOf("agentId" to aid.json)) }
                        .onSuccess { map[aid] = it }
                }
                logins = map
            }
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && providers == null, error = error.takeIf { providers == null }, onRetry = { reloadTick++ }) {
        val data = providers ?: return@ManageLoadedBox
        val slot = data.agents[selectedAgent]
        val login = logins[selectedAgent]
        val quotaProvider = quotas?.providers?.firstOrNull { it.agentId == selectedAgent }
        val isOfficial = slot == null || slot.current == "official"

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (!client.canEdit) {
                item { ManageReadonlyNotice() }
            }

            item {
                FilterTabs(
                    selection = selectedAgent,
                    items = PROVIDER_AGENTS,
                    onSelect = { selectedAgent = it },
                    horizontalPadding = 0.dp,
                )
            }

            // 1. 官方账号与额度
            item {
                CardSection(title = "官方账号与额度") {
                    CardRow(
                        title = login?.account?.takeIf(String::isNotBlank)
                            ?: if (login?.signedIn == true) "官方账号已登录" else "未检测到官方登录",
                        chip = if (isOfficial) ({ StatusChip("当前使用", tone = StatusChipTone.Good) }) else null,
                        lead = { AgentMark(selectedAgent, size = 24.dp) },
                        trail = {
                            if (client.canEdit && login?.supported == true) {
                                PillButton(
                                    text = if (login.signedIn == true) "切号" else "登录",
                                    solid = login.signedIn != true,
                                    onClick = { loginSheetAgent = selectedAgent },
                                )
                            }
                        },
                    )
                    val windows = quotaProvider?.windows.orEmpty().filter { it.usedPercent != null }
                    if (windows.isNotEmpty()) {
                        RowDivider(inset = 16.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                            windows.forEach { w ->
                                val used = (w.usedPercent ?: 0.0).coerceIn(0.0, 100.0)
                                val remain = (100.0 - used).toInt()
                                val low = remain <= 15
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text(w.label, fontSize = 13.sp, color = c.ink, modifier = Modifier.weight(1f))
                                        Text("剩余 $remain%", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = if (low) c.attentionText else c.ink2)
                                    }
                                    LinearProgressIndicator(
                                        progress = { (remain / 100f).coerceIn(0f, 1f) },
                                        color = if (low) c.attentionDot else c.ok,
                                        trackColor = c.subtle,
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    )
                                }
                            }
                        }
                    }
                    if (client.canEdit && slot != null && !isOfficial) {
                        RowDivider(inset = 16.dp)
                        Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            QuietButton(
                                onClick = {
                                    scope.launch {
                                        if (client.run("use-official", "已切回官方账号") {
                                                client.send("providers.use", mapOf("agentId" to selectedAgent.json, "id" to "official.json".removeSuffix(".json").json))
                                            }
                                        ) reloadTick++
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("切回官方账号") }
                        }
                    }
                }
            }

            // 2. API 中转与供应商
            item {
                CardSection(title = "API 中转与供应商") {
                    if (slot == null) {
                        Text("该智能体使用官方账号登录，无需配置第三方中转。", fontSize = 13.5.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                    } else {
                        if (!slot.unsaved.isNullOrBlank()) {
                            CardRow(
                                title = slot.unsavedBase ?: "检测到外部配置",
                                detail = slot.unsavedTail?.let { "Key •••$it" },
                                chip = { StatusChip("外部配置", tone = StatusChipTone.Attention) },
                                lead = { IconTile(Icons.Rounded.Key, c.orange, size = 34.dp) },
                                trail = {
                                    if (client.canEdit) {
                                        PillButton(text = "保存卡片", solid = true, onClick = {
                                            scope.launch {
                                                if (client.run("adopt", "已保存外部配置") {
                                                        client.send("providers.adopt", mapOf("agentId" to selectedAgent.json))
                                                    }
                                                ) reloadTick++
                                            }
                                        })
                                    }
                                },
                            )
                            RowDivider(inset = 16.dp)
                        }
                        if (slot.items.isEmpty()) {
                            Text("还没有添加第三方中转站", fontSize = 13.5.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                        } else {
                            slot.items.forEachIndexed { idx, item ->
                                if (idx > 0) RowDivider(inset = 16.dp)
                                val current = slot.current == item.id
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                                        if (current) StatusChip("当前使用", tone = StatusChipTone.Good)
                                    }
                                    val meta = listOfNotNull(item.base, item.keyTail?.let { "•••$it" }, item.modelSummary).joinToString(" · ")
                                    if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    item.note?.takeIf(String::isNotBlank)?.let { Text(it, fontSize = 12.5.sp, color = c.ink2) }
                                    if (client.canEdit) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (!current) {
                                                PillButton(text = "切换", solid = true, onClick = {
                                                    scope.launch {
                                                        if (client.run("use-${item.id}", "已切换到 ${item.name}") {
                                                                client.send("providers.use", mapOf("agentId" to selectedAgent.json, "id" to item.id.json))
                                                            }
                                                        ) reloadTick++
                                                    }
                                                })
                                            }
                                            QuietButton(onClick = {
                                                scope.launch {
                                                    client.run("test-${item.id}") {
                                                        val res = client.call<ProviderTestResult>("providers.test", mapOf("agentId" to selectedAgent.json, "id" to item.id.json))
                                                        val msg = when (res.status) {
                                                            "ok" -> "测速成功 · ${res.ms ?: 0} ms · ${res.models?.size ?: 0} 个模型"
                                                            "auth" -> "密钥鉴权失败（HTTP ${res.code ?: 401}）"
                                                            "reachable" -> "地址可达 · ${res.ms ?: 0} ms"
                                                            else -> "无法连接该中转站"
                                                        }
                                                        client.model.showToast("speedometer", msg, isError = res.status !in setOf("ok", "reachable"))
                                                    }
                                                }
                                            }) {
                                                Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(14.dp))
                                                Text("测速", fontSize = 12.5.sp, modifier = Modifier.padding(start = 4.dp))
                                            }
                                            QuietButton(onClick = { removeConfirm = item }) {
                                                Text("删除", fontSize = 12.5.sp, color = c.danger)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (client.canEdit) {
                            RowDivider(inset = 16.dp)
                            CardRow(
                                title = "连接新中转站",
                                onClick = { showConnectSheet = true },
                                lead = { IconTile(Icons.Rounded.Add, c.link, size = 34.dp) },
                            )
                        }
                    }
                }
            }

            if (data.ccSwitch == true && client.canEdit) {
                item {
                    CardSection(title = "从本机迁移") {
                        CardRow(
                            title = "从 CC Switch 预览并导入",
                            onClick = { showCcSwitchSheet = true },
                            lead = { IconTile(Icons.Rounded.Key, c.violet, size = 34.dp) },
                        )
                    }
                }
            }
        }
    }

    if (showConnectSheet) {
        ConnectProviderSheet(
            client = client,
            agentId = selectedAgent,
            onConnected = {
                showConnectSheet = false
                reloadTick++
            },
            onDismiss = { showConnectSheet = false },
        )
    }

    if (showCcSwitchSheet) {
        CcSwitchImportSheet(
            client = client,
            onImported = {
                showCcSwitchSheet = false
                reloadTick++
            },
            onDismiss = { showCcSwitchSheet = false },
        )
    }

    loginSheetAgent?.let { aid ->
        AgentOfficialLoginSheet(
            client = client,
            agentId = aid,
            onDone = {
                loginSheetAgent = null
                reloadTick++
            },
            onDismiss = { loginSheetAgent = null },
        )
    }

    removeConfirm?.let { item ->
        AlertDialog(
            onDismissRequest = { removeConfirm = null },
            title = { Text("删除供应商「${item.name}」？") },
            confirmButton = {
                TextButton(onClick = {
                    val target = item
                    removeConfirm = null
                    scope.launch {
                        if (client.run("rm-${target.id}", "已删除供应商") {
                                client.send("providers.remove", mapOf("agentId" to selectedAgent.json, "id" to target.id.json))
                            }
                        ) reloadTick++
                    }
                }) { Text("删除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { removeConfirm = null }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectProviderSheet(
    client: ManageClient,
    agentId: String,
    onConnected: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var baseUrl by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("连接中转站", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
            }
            OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, label = { Text("接口地址") }, placeholder = { Text("https://api.example.com/v1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = apiKey, onValueChange = { apiKey = it }, label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (agentId != "claude-code") {
                OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("默认模型（可选，留空自动探测）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            SolidPrimaryButton(
                enabled = baseUrl.isNotBlank() && apiKey.isNotBlank() && client.busy == null,
                onClick = {
                    scope.launch {
                        val ok = client.run("connect", "已连接并启用中转站") {
                            client.send(
                                "providers.connect",
                                buildMap {
                                    put("agentId", agentId.json)
                                    put("base", baseUrl.trim().json)
                                    put("apiKey", apiKey.trim().json)
                                    if (name.isNotBlank()) put("name", name.trim().json)
                                    if (model.isNotBlank()) put("model", model.trim().json)
                                },
                            )
                        }
                        if (ok) onConnected()
                    }
                },
                height = 46.dp,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("连接并启用") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CcSwitchImportSheet(
    client: ManageClient,
    onImported: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<CcSwitchPreviewResponse.Item>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val selected = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        items = runCatching { client.call<CcSwitchPreviewResponse>("providers.previewCcSwitch").items }.getOrDefault(emptyList())
        selected.addAll(items.filter { it.compatible && !it.imported }.map { it.id })
        loading = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("从 CC Switch 导入", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink) }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f, fill = false)) {
                    items(items, key = { it.id }) { item ->
                        val selectable = item.compatible && !item.imported
                        val on = item.id in selected
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 14.dp, padding = 12.dp)
                                .clickable(enabled = selectable) {
                                    if (on) selected.remove(item.id) else selected.add(item.id)
                                },
                        ) {
                            Icon(if (on) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank, contentDescription = null, tint = if (selectable) c.ink else c.faint)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                Text(listOfNotNull(item.agentId, item.base, item.keyTail?.let { "•••$it" }).joinToString(" · "), fontSize = 12.sp, color = c.ink3)
                            }
                            if (item.imported) StatusChip("已导入", tone = StatusChipTone.Good)
                            else if (!item.compatible) StatusChip("暂不兼容", tone = StatusChipTone.Neutral)
                        }
                    }
                }
                SolidPrimaryButton(
                    enabled = selected.isNotEmpty() && client.busy == null,
                    onClick = {
                        scope.launch {
                            val ok = client.run("import-cc", "已导入 ${selected.size} 项配置") {
                                client.send("providers.importCcSwitch", mapOf("ids" to JSONValue.Array(selected.map { it.json })))
                            }
                            if (ok) onImported()
                        }
                    },
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("导入 (${selected.size})") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentOfficialLoginSheet(
    client: ManageClient,
    agentId: String,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<AgentLoginStatus?>(null) }
    var pastedCode by remember { mutableStateOf("") }

    LaunchedEffect(agentId) {
        status = runCatching { client.call<AgentLoginStatus>("agentLogin.start", mapOf("agentId" to agentId.json)) }.getOrNull()
        while (isActive) {
            delay(2000)
            val next = runCatching { client.call<AgentLoginStatus>("agentLogin.status", mapOf("agentId" to agentId.json)) }.getOrNull()
            if (next != null) {
                status = next
                if (next.state == "done") {
                    onDone()
                    break
                }
                if (next.state != "waiting") break
            }
        }
    }

    DisposableEffect(agentId) {
        onDispose {
            if (status?.state == "waiting") {
                scope.launch { runCatching { client.send("agentLogin.cancel", mapOf("agentId" to agentId.json)) } }
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("官方登录 · $agentId", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }
            val st = status
            if (st == null) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink) }
            } else {
                st.code?.takeIf(String::isNotBlank)?.let { code ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 14.dp, padding = 14.dp),
                    ) {
                        Text(code, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = c.ink, modifier = Modifier.weight(1f))
                        QuietButton(onClick = {
                            clipboard.setText(AnnotatedString(code))
                            client.model.showToast("doc.on.doc", "已复制验证码")
                        }) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                            Text("复制验证码", modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }
                st.url?.takeIf(String::isNotBlank)?.let { url ->
                    SolidPrimaryButton(onClick = { uriHandler.openUri(url) }, height = 46.dp, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(17.dp))
                        Text("打开官方授权页面", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                if (st.paste == true) {
                    OutlinedTextField(
                        value = pastedCode,
                        onValueChange = { pastedCode = it },
                        label = { Text("粘贴授权后返回的一次性登录码") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SolidPrimaryButton(
                        enabled = pastedCode.isNotBlank(),
                        onClick = {
                            scope.launch {
                                client.run("submit-code", "已提交登录码") {
                                    client.send("agentLogin.submit", mapOf("agentId" to agentId.json, "code" to pastedCode.trim().json))
                                }
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("提交登录码") }
                }
                st.error?.let { Text(it, fontSize = 13.sp, color = c.danger) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 共享记忆管理页（1:1 复刻 iOS MemoryPage）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryPage(client: ManageClient) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<ManagedMemory?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var editingItem by remember { mutableStateOf<Pair<Boolean, ManagedMemory.Item?>?>(null) }
    var deleteConfirm by remember { mutableStateOf<ManagedMemory.Item?>(null) }

    LaunchedEffect(client.hostId, reloadTick) {
        loading = true
        error = null
        try {
            data = client.call<ManagedMemory>("memory.list")
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && data == null, error = error.takeIf { data == null }, onRetry = { reloadTick++ }) {
        val mem = data ?: return@ManageLoadedBox
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }
            item {
                Row(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp)) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Text("${mem.items.size}", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        Text("共享记忆", fontSize = 12.sp, color = c.ink3)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                        Text(if (mem.enabled) "已开启" else "已停用", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (mem.enabled) c.ok else c.ink3)
                        Text("注入状态", fontSize = 12.sp, color = c.ink3)
                    }
                }
            }
            item {
                CardSection {
                    CardRow(
                        title = "启用共享记忆",
                        detail = "新对话自动注入以下记忆条目",
                        lead = { IconTile(Icons.Rounded.Psychology, c.violet, size = 36.dp) },
                        trail = {
                            Switch(
                                checked = mem.enabled,
                                enabled = client.canEdit,
                                onCheckedChange = { on ->
                                    scope.launch {
                                        if (client.run("mem-toggle") { client.send("memory.enable", mapOf("enabled" to JSONValue.Bool(on))) }) reloadTick++
                                    }
                                },
                            )
                        },
                    )
                }
            }
            item {
                CardSection(
                    title = "已记住的内容",
                    trailing = {
                        if (client.canEdit) {
                            Text("新增记忆", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.link, modifier = Modifier.clickable { editingItem = true to null })
                        }
                    },
                ) {
                    if (mem.items.isEmpty()) {
                        Text("暂无共享记忆条目", fontSize = 13.5.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                    } else {
                        mem.items.forEachIndexed { idx, item ->
                            if (idx > 0) RowDivider(inset = 16.dp)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = client.canEdit) { editingItem = true to item }
                                    .padding(14.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                                    Text(item.text, fontSize = 14.5.sp, color = c.ink)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusChip(if (item.projectId.isNullOrBlank()) "全局生效" else "项目专属", tone = StatusChipTone.Neutral)
                                        Text(ScheduleDateFormat.timestamp(item.at), fontSize = 11.5.sp, color = c.ink3)
                                    }
                                }
                                if (client.canEdit) {
                                    IconButton(onClick = { deleteConfirm = item }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "删除", tint = c.danger, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingItem?.let { (_, existing) ->
        var text by remember(existing?.id) { mutableStateOf(existing?.text.orEmpty()) }
        ModalBottomSheet(onDismissRequest = { editingItem = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { editingItem = null }) { Text("取消", color = c.ink2) }
                    Text(if (existing == null) "新增共享记忆" else "编辑记忆", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = text.isNotBlank() && text.length <= 400 && client.busy == null,
                        onClick = {
                            scope.launch {
                                val ok = client.run("save-mem", "已保存共享记忆") {
                                    client.send(
                                        "memory.save",
                                        buildMap {
                                            existing?.id?.let { put("id", it.json) }
                                            put("text", text.trim().json)
                                        },
                                    )
                                }
                                if (ok) {
                                    editingItem = null
                                    reloadTick++
                                }
                            }
                        },
                    ) { Text("保存", fontWeight = FontWeight.SemiBold, color = c.link) }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 400) text = it },
                    placeholder = { Text("写下希望这台设备所有智能体记住的偏好或约定…") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${text.length}/400 · 请勿填写密钥、密码或 Cookie", fontSize = 12.sp, color = c.ink3)
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    deleteConfirm?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteConfirm = null },
            title = { Text("删除这条共享记忆？") },
            confirmButton = {
                TextButton(onClick = {
                    deleteConfirm = null
                    scope.launch {
                        if (client.run("del-mem", "已删除记忆") { client.send("memory.remove", mapOf("id" to item.id.json)) }) reloadTick++
                    }
                }) { Text("删除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { deleteConfirm = null }) { Text("取消") } },
        )
    }
}

/**
 * Google 服务授权页（1:1 复刻 iOS GooglePage）。
 */
@Composable
fun GooglePage(client: ManageClient) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<ManagedGoogleEnvelope.Status?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var confirmSignOut by remember { mutableStateOf(false) }

    LaunchedEffect(client.hostId, reloadTick) {
        loading = true
        error = null
        try {
            status = client.call<ManagedGoogleEnvelope>("google.status").google
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && status == null, error = error.takeIf { status == null }, onRetry = { reloadTick++ }) {
        val g = status ?: return@ManageLoadedBox
        val granted = g.services.count { it.granted }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }
            item {
                CardSection(title = "Google 账号") {
                    CardRow(
                        title = when {
                            g.expired == true -> "Google 授权已过期"
                            g.connected -> g.email?.ifBlank { null } ?: "已连接 Google 账号"
                            else -> "尚未连接 Google 账号"
                        },
                        chip = {
                            val (lbl, tone) = when {
                                g.expired == true -> "已过期" to StatusChipTone.Attention
                                g.connected -> "已连接" to StatusChipTone.Good
                                else -> "未连接" to StatusChipTone.Neutral
                            }
                            StatusChip(lbl, tone)
                        },
                        lead = { IconTile(Icons.Rounded.Email, c.link, size = 36.dp) },
                    )
                    if (g.connected && client.canEdit) {
                        RowDivider(inset = 16.dp)
                        Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            DangerTintButton(onClick = { confirmSignOut = true }, height = 42.dp, modifier = Modifier.fillMaxWidth()) {
                                Text("断开 Google 连接")
                            }
                        }
                    }
                }
            }
            item {
                CardSection(title = "官方 MCP 服务 ($granted/${g.services.size})") {
                    g.services.forEachIndexed { idx, svc ->
                        if (idx > 0) RowDivider(inset = 16.dp)
                        CardRow(
                            title = svc.name,
                            detail = svc.description,
                            trail = {
                                StatusChip(if (svc.granted) "已授权" else "未授权", tone = if (svc.granted) StatusChipTone.Good else StatusChipTone.Neutral)
                            },
                        )
                    }
                }
            }
        }
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("断开 Google 连接？") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    scope.launch {
                        if (client.run("google-signout", "已断开 Google 连接") { client.send("google.signOut") }) reloadTick++
                    }
                }) { Text("断开", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("取消") } },
        )
    }
}

@Composable
fun ManageReadonlyNotice() {
    val c = Theme.colors
    Text(
        text = "目前只能查看。要修改，请在电脑的设备页把这台手机设为「完全访问」。",
        fontSize = 12.5.sp,
        color = c.warning,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.warningTint).padding(12.dp),
    )
}

@Composable
fun ManageLoadedBox(
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    content: @Composable () -> Unit,
) {
    val c = Theme.colors
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
        }
        error != null -> Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            modifier = Modifier.fillMaxSize().padding(28.dp),
        ) {
            Text(error, fontSize = 14.sp, color = c.danger)
            SolidPrimaryButton(onClick = onRetry, height = 40.dp) { Text("重试") }
        }
        else -> content()
    }
}
