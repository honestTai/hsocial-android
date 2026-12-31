package app.hsocial.mobile.features.manage

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import app.hsocial.mobile.designsystem.SquareSpinner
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
import androidx.compose.ui.platform.LocalContext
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
import app.hsocial.mobile.core.ManagedGoogle
import app.hsocial.mobile.core.ManagedGoogleEnvelope
import app.hsocial.mobile.core.ManagedMemory
import app.hsocial.mobile.core.ManagedProviders
import app.hsocial.mobile.core.OAuthLoopbackServer
import app.hsocial.mobile.core.ProviderTestResult
import app.hsocial.mobile.core.RemoteError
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
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import java.net.URI
import kotlinx.coroutines.CancellationException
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

private val SYNCABLE_PROVIDER_AGENTS = listOf(
    "claude-code" to "Claude Code",
    "codex" to "Codex",
    "kimi" to "Kimi Code",
    "gemini" to "Gemini CLI",
    "qwen" to "Qwen Code",
    "opencode" to "OpenCode",
)

private val GOOGLE_SERVICE_GROUPS = listOf(
    "workspace" to "核心办公套件",
    "workspace_extra" to "扩展协作",
    "media" to "媒体与内容",
)

private val LOGIN_AGENTS = listOf("claude-code", "codex", "kimi", "antigravity")

private fun urlOrigin(raw: String?): String? {
    val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val uri = runCatching { URI(clean) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    if (scheme != "http" && scheme != "https") return null
    val host = uri.host?.lowercase() ?: return null
    val portPart = if (uri.port > 0) ":${uri.port}" else ""
    return "$scheme://$host$portPart"
}

private fun buildProviderPayload(
    item: ManagedProviders.Item,
    name: String = item.name,
    base: String = item.base.orEmpty(),
    key: String = "",
    note: String = item.note.orEmpty(),
    models: JSONValue? = item.models,
    modelList: List<String>? = item.modelList,
    confirmKeyReuse: Boolean = false,
    confirmKeyReuseOrigin: String? = null,
): Map<String, JSONValue> = buildMap {
    put("id", item.id.json)
    put("name", name.trim().json)
    put("base", base.trim().json)
    put("key", key.trim().json)
    put("note", note.trim().json)
    item.source?.takeIf { it.isNotBlank() }?.let { put("source", it.json) }
    item.web?.takeIf { it.isNotBlank() }?.let { put("web", it.json) }
    item.icon?.takeIf { it.isNotBlank() }?.let { put("icon", it.json) }
    item.protocol?.takeIf { it.isNotBlank() }?.let { put("protocol", it.json) }
    item.keyField?.takeIf { it.isNotBlank() }?.let { put("keyField", it.json) }
    if (models != null) put("models", models)
    if (modelList != null) put("modelList", JSONValue.from(modelList))
    if (confirmKeyReuse && !confirmKeyReuseOrigin.isNullOrBlank()) {
        put("confirmKeyReuse", JSONValue.Bool(true))
        put("confirmKeyReuseOrigin", confirmKeyReuseOrigin.json)
    }
}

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
    var editingProvider by remember { mutableStateOf<ManagedProviders.Item?>(null) }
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
                                val currentModel = if (selectedAgent != "claude-code") item.models?.string?.trim().orEmpty() else ""
                                val quickModels = if (selectedAgent != "claude-code") {
                                    (listOfNotNull(currentModel.takeIf { it.isNotBlank() }) +
                                        item.modelList.orEmpty().map(String::trim).filter(String::isNotBlank)).distinct()
                                } else {
                                    emptyList()
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                                        if (current) StatusChip("当前使用", tone = StatusChipTone.Good)
                                    }
                                    val meta = listOfNotNull(item.base, item.keyTail?.let { "•••$it" }, item.modelSummary).joinToString(" · ")
                                    if (meta.isNotBlank()) Text(meta, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    item.note?.takeIf(String::isNotBlank)?.let { Text(it, fontSize = 12.5.sp, color = c.ink2) }

                                    if (quickModels.isNotEmpty()) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        ) {
                                            quickModels.forEach { modelId ->
                                                val isActiveModel = modelId == currentModel
                                                val canTap = client.canEdit && client.busy == null && (!isActiveModel || !current)
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(if (isActiveModel) c.inkFill else c.subtle, CircleShape)
                                                        .border(
                                                            width = if (isActiveModel) 0.dp else 0.5.dp,
                                                            color = if (isActiveModel) c.inkFill else c.lineSubtle,
                                                            shape = CircleShape,
                                                        )
                                                        .clickable(enabled = canTap) {
                                                            scope.launch {
                                                                val payload = buildProviderPayload(
                                                                    item = item,
                                                                    models = modelId.json,
                                                                    modelList = quickModels,
                                                                )
                                                                client.run("qmod-${item.id}-$modelId", "已切换默认模型为 $modelId") {
                                                                    providers = client.applyProvider(selectedAgent, payload)
                                                                }
                                                            }
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                                ) {
                                                    Text(
                                                        text = modelId,
                                                        fontSize = 11.5.sp,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = if (isActiveModel) FontWeight.SemiBold else FontWeight.Normal,
                                                        color = if (isActiveModel) c.onInkFill else c.ink2,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (client.canEdit) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                        ) {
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
                                            QuietButton(
                                                enabled = client.busy == null,
                                                onClick = { editingProvider = item },
                                            ) {
                                                Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(14.dp))
                                                Text("配置与同步", fontSize = 12.5.sp, modifier = Modifier.padding(start = 4.dp))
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

    editingProvider?.let { item ->
        EditProviderSheet(
            client = client,
            agentId = selectedAgent,
            item = item,
            onSaved = { updated ->
                providers = updated
                editingProvider = null
            },
            onDismiss = { editingProvider = null },
        )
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
private fun EditProviderSheet(
    client: ManageClient,
    agentId: String,
    item: ManagedProviders.Item,
    onSaved: (ManagedProviders) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val isClaude = agentId == "claude-code"

    var name by remember(item.id) { mutableStateOf(item.name) }
    var baseUrl by remember(item.id) { mutableStateOf(item.base.orEmpty()) }
    var apiKey by remember(item.id) { mutableStateOf("") }
    var note by remember(item.id) { mutableStateOf(item.note.orEmpty()) }
    var confirmKeyReuse by remember(item.id) { mutableStateOf(false) }

    // Claude 三角色映射
    var sonnetModel by remember(item.id) { mutableStateOf(item.models?.get("sonnet")?.string.orEmpty()) }
    var opusModel by remember(item.id) { mutableStateOf(item.models?.get("opus")?.string.orEmpty()) }
    var haikuModel by remember(item.id) { mutableStateOf(item.models?.get("haiku")?.string.orEmpty()) }

    // 非 Claude 多模型列表与默认模型
    val initialDefaultModel = remember(item.id) { item.models?.string?.trim().orEmpty() }
    val modelList = remember(item.id) {
        mutableStateListOf<String>().apply {
            val seed = (listOfNotNull(initialDefaultModel.takeIf { it.isNotBlank() }) +
                item.modelList.orEmpty().map(String::trim).filter(String::isNotBlank)).distinct()
            addAll(seed)
        }
    }
    var defaultModel by remember(item.id) { mutableStateOf(initialDefaultModel.ifBlank { modelList.firstOrNull().orEmpty() }) }
    var newModelInput by remember(item.id) { mutableStateOf("") }

    // 同步到本机其他智能体
    val otherAgents = remember(agentId) { SYNCABLE_PROVIDER_AGENTS.filter { it.first != agentId } }
    val syncTargets = remember(item.id) { mutableStateListOf<String>() }
    var activateSyncTargets by remember(item.id) { mutableStateOf(false) }

    val origOrigin = remember(item.id) { urlOrigin(item.base) }
    val nextOrigin = urlOrigin(baseUrl)
    val hasSavedKey = !item.keyTail.isNullOrBlank()
    val isHttpDowngrade = hasSavedKey && apiKey.isBlank() &&
        origOrigin?.startsWith("https://") == true &&
        nextOrigin?.startsWith("http://") == true
    val needsCrossOriginConfirm = hasSavedKey && apiKey.isBlank() &&
        origOrigin != null && nextOrigin != null && origOrigin != nextOrigin && !isHttpDowngrade

    LaunchedEffect(nextOrigin) {
        confirmKeyReuse = false
    }

    fun addModelFromInput() {
        val clean = newModelInput.trim()
        if (clean.isEmpty()) return
        if (clean !in modelList) modelList.add(clean)
        if (defaultModel.isBlank()) defaultModel = clean
        newModelInput = ""
    }

    fun submit(apply: Boolean) {
        val cleanBase = baseUrl.trim()
        if (cleanBase.isEmpty()) return
        val modelsValue: JSONValue = if (isClaude) {
            JSONValue.Object(
                buildMap {
                    put("sonnet", sonnetModel.trim().json)
                    put("opus", opusModel.trim().json)
                    put("haiku", haikuModel.trim().json)
                }
            )
        } else {
            val effDefault = defaultModel.trim().ifBlank { modelList.firstOrNull().orEmpty() }
            effDefault.json
        }
        val finalModelList: List<String> = if (isClaude) {
            listOf(sonnetModel, opusModel, haikuModel).map(String::trim).filter(String::isNotBlank).distinct()
        } else {
            val effDefault = defaultModel.trim()
            (listOfNotNull(effDefault.takeIf { it.isNotBlank() }) + modelList.map(String::trim).filter(String::isNotBlank)).distinct()
        }
        val payload = buildProviderPayload(
            item = item,
            name = name.ifBlank { item.name },
            base = cleanBase,
            key = apiKey,
            note = note,
            models = modelsValue,
            modelList = finalModelList,
            confirmKeyReuse = needsCrossOriginConfirm && confirmKeyReuse,
            confirmKeyReuseOrigin = nextOrigin,
        )
        val targets = syncTargets.toList()
        scope.launch {
            var latest: ManagedProviders? = null
            var syncedCount = 0
            val ok = client.run("edit-prov-${item.id}") {
                val res = if (apply) client.applyProvider(agentId, payload) else client.saveProvider(agentId, payload)
                latest = res
                val savedId = res.savedId?.takeIf { it.isNotBlank() } ?: item.id
                if (targets.isNotEmpty()) {
                    val synced = client.syncProviderToAgents(
                        agentId = agentId,
                        id = savedId,
                        targetAgentIds = targets,
                        activate = activateSyncTargets,
                    )
                    latest = synced
                    syncedCount = synced.syncedAgents?.size ?: targets.size
                }
            }
            if (ok && latest != null) {
                val msg = when {
                    syncedCount > 0 -> "已保存并同步到 $syncedCount 个其他智能体"
                    apply -> "已保存并启用 ${name.ifBlank { item.name }}"
                    else -> "已保存供应商配置"
                }
                client.model.showToast("checkmark.circle.fill", msg)
                onSaved(latest!!)
            }
        }
    }

    val canSubmit = baseUrl.isNotBlank() &&
        client.busy == null &&
        !isHttpDowngrade &&
        (!needsCrossOriginConfirm || confirmKeyReuse)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("配置与同步 · ${item.name}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
            }

            CardSection(title = "基础连接信息") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("接口地址") },
                        placeholder = { Text("https://api.example.com/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("新 API Key（可选）") },
                        placeholder = { Text(item.keyTail?.let { "当前 ••••$it，留空保留原 Key" } ?: "留空保留原 Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (isHttpDowngrade) {
                        Text("地址从 HTTPS 降级为 HTTP 时必须重新填写 API Key，避免密钥明文外泄。", fontSize = 12.sp, color = c.danger)
                    } else if (needsCrossOriginConfirm) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(c.subtle)
                                .clickable { confirmKeyReuse = !confirmKeyReuse }
                                .padding(10.dp),
                        ) {
                            Icon(
                                imageVector = if (confirmKeyReuse) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (confirmKeyReuse) c.ink else c.faint,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                "确认将已保存的密钥复用到新域名（$nextOrigin）",
                                fontSize = 12.sp,
                                color = c.ink2,
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text("备注（可选）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (isClaude) {
                CardSection(title = "Claude 三角色模型映射") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = sonnetModel,
                            onValueChange = { sonnetModel = it },
                            label = { Text("Sonnet 映射模型") },
                            placeholder = { Text("例如 claude-sonnet-4-5") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = opusModel,
                            onValueChange = { opusModel = it },
                            label = { Text("Opus 映射模型") },
                            placeholder = { Text("例如 claude-opus-4-1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = haikuModel,
                            onValueChange = { haikuModel = it },
                            label = { Text("Haiku 映射模型") },
                            placeholder = { Text("例如 claude-haiku-4-5") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                CardSection(
                    title = "多模型列表 (${modelList.size})",
                    note = "点选任意模型可设为默认，卡片上支持一键快切。",
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        if (modelList.isEmpty()) {
                            Text("暂未配置模型，可在下方添加。", fontSize = 12.5.sp, color = c.ink3)
                        } else {
                            modelList.forEachIndexed { idx, m ->
                                if (idx > 0) RowDivider(inset = 0.dp)
                                val isDef = m == defaultModel
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                ) {
                                    Text(
                                        m,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (isDef) FontWeight.SemiBold else FontWeight.Normal,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (isDef) {
                                        StatusChip("默认", tone = StatusChipTone.Good)
                                    } else {
                                        QuietButton(
                                            height = 28.dp,
                                            radius = 8.dp,
                                            onClick = { defaultModel = m },
                                        ) { Text("设为默认", fontSize = 11.5.sp) }
                                    }
                                    IconButton(
                                        onClick = {
                                            modelList.remove(m)
                                            if (defaultModel == m) defaultModel = modelList.firstOrNull().orEmpty()
                                        },
                                        modifier = Modifier.size(28.dp),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "移除", tint = c.ink3, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedTextField(
                                value = newModelInput,
                                onValueChange = { newModelInput = it },
                                placeholder = { Text("添加模型 ID…", fontSize = 13.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            PillButton(
                                text = "添加",
                                solid = true,
                                enabled = newModelInput.isNotBlank(),
                                onClick = ::addModelFromInput,
                            )
                        }
                    }
                }
            }

            if (otherAgents.isNotEmpty()) {
                CardSection(
                    title = "同步到本机其他智能体",
                    note = "自动适配接口地址并复用本机安全保存的密钥，不回传明文。",
                ) {
                    otherAgents.forEachIndexed { idx, (aid, label) ->
                        if (idx > 0) RowDivider(inset = 16.dp)
                        val checked = aid in syncTargets
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) syncTargets.remove(aid) else syncTargets.add(aid)
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                        ) {
                            Icon(
                                imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (checked) c.ink else c.faint,
                                modifier = Modifier.size(20.dp),
                            )
                            AgentMark(aid, size = 20.dp)
                            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink, modifier = Modifier.weight(1f))
                        }
                    }
                    if (syncTargets.isNotEmpty()) {
                        RowDivider(inset = 16.dp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("同步后立即启用", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                Text("同时切换所选智能体当前生效的供应商", fontSize = 12.sp, color = c.ink3)
                            }
                            Switch(
                                checked = activateSyncTargets,
                                onCheckedChange = { activateSyncTargets = it },
                            )
                        }
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                SecondaryRingButton(
                    enabled = canSubmit,
                    onClick = { submit(apply = false) },
                    height = 46.dp,
                    modifier = Modifier.weight(1f),
                ) { Text("仅保存") }
                SolidPrimaryButton(
                    enabled = canSubmit,
                    onClick = { submit(apply = true) },
                    height = 46.dp,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (syncTargets.isNotEmpty()) "保存并同步 (${syncTargets.size})" else "保存并启用")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("从 CC Switch 导入", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { SquareSpinner(size = 22.dp) }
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

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("官方登录 · $agentId", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }
            val st = status
            if (st == null) {
                Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) { SquareSpinner(size = 22.dp) }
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
        ModalBottomSheet(onDismissRequest = { editingItem = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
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
 * Google 服务授权页（13 项 Google Workspace / 扩展协作 / 媒体与内容 + OAuth 2.1 回环授权）。
 */
@Composable
fun GooglePage(client: ManageClient) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<ManagedGoogleEnvelope.Status?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableIntStateOf(0) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var oauthBusy by remember { mutableStateOf(false) }
    var activeServer by remember { mutableStateOf<OAuthLoopbackServer?>(null) }

    DisposableEffect(client.hostId) {
        onDispose {
            activeServer?.cancel()
            activeServer = null
        }
    }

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

    fun isServiceEnabled(g: ManagedGoogleEnvelope.Status, svc: ManagedGoogle.Service): Boolean =
        svc.enabled ?: g.enabledServiceIds?.contains(svc.id) ?: true

    fun startGoogleOAuth(serviceIds: List<String>?) {
        if (oauthBusy || client.busy != null) return
        oauthBusy = true
        scope.launch {
            val server = OAuthLoopbackServer()
            try {
                val redirectUri = server.start("/")
                val authUrl = client.beginGoogleOAuth(redirectUri, serviceIds)
                server.bindAuthorizationUrl(authUrl)
                activeServer = server

                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)

                val callback = server.awaitCallback()
                if (!callback.error.isNullOrBlank()) {
                    throw RemoteError("oauth_error", "Google 授权未完成：${callback.error}")
                }
                val env = client.finishGoogleOAuth(callback.state, callback.code)
                status = env.google
                client.model.showToast("checkmark.circle.fill", "已完成 Google 账号授权")
            } catch (_: CancellationException) {
                // User cancelled or navigated away
            } catch (e: Exception) {
                client.model.showToast("exclamationmark.triangle.fill", ManageClient.explain(e), isError = true)
            } finally {
                server.close()
                activeServer = null
                oauthBusy = false
            }
        }
    }

    ManageLoadedBox(loading = loading && status == null, error = error.takeIf { status == null }, onRetry = { reloadTick++ }) {
        val g = status ?: return@ManageLoadedBox
        val grantedCount = g.services.count { it.granted }
        val enabledIds = g.services.filter { isServiceEnabled(g, it) }.map { it.id }
        val ungrantedEnabled = g.services.filter { isServiceEnabled(g, it) && !it.granted }
        val allUngranted = g.services.filter { !it.granted }
        val isSigningIn = oauthBusy || g.signingIn == true

        val servicesByGroup = g.services.groupBy { svc ->
            svc.group?.takeIf { it.isNotBlank() }
                ?: if (svc.kind.equals("rest", ignoreCase = true)) "workspace_extra" else "workspace"
        }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }

            item {
                CardSection(title = "Google 账号 · 已授权 $grantedCount/${g.services.size} 项服务") {
                    CardRow(
                        title = when {
                            g.expired == true -> "Google 授权已过期"
                            g.connected -> g.email?.ifBlank { null } ?: "已连接 Google 账号"
                            else -> "尚未连接 Google 账号"
                        },
                        detail = if (!g.available) "当前设备未配置可用的 Google OAuth 客户端" else "单次 OAuth 2.1 授权即可供全部智能体共享使用",
                        chip = {
                            val (lbl, tone) = when {
                                isSigningIn -> "授权中…" to StatusChipTone.Neutral
                                g.expired == true -> "已过期" to StatusChipTone.Attention
                                g.connected -> "已连接" to StatusChipTone.Good
                                else -> "未连接" to StatusChipTone.Neutral
                            }
                            StatusChip(lbl, tone)
                        },
                        lead = { IconTile(Icons.Rounded.Email, c.link, size = 36.dp) },
                    )
                    if (client.canEdit && g.available) {
                        RowDivider(inset = 16.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            if (isSigningIn) {
                                Text("请在系统浏览器中完成 Google 登录并同意权限，完成后将自动返回。", fontSize = 12.sp, color = c.ink3)
                                QuietButton(
                                    onClick = {
                                        activeServer?.cancel()
                                        scope.launch {
                                            runCatching { client.send("google.cancel") }
                                            reloadTick++
                                        }
                                    },
                                    height = 40.dp,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("取消授权") }
                            } else {
                                if (!g.connected || g.expired == true) {
                                    SolidPrimaryButton(
                                        enabled = client.busy == null,
                                        onClick = { startGoogleOAuth(enabledIds.takeIf { it.isNotEmpty() }) },
                                        height = 44.dp,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(if (g.expired == true) "重新连接 Google 账号" else "连接 Google 账号")
                                    }
                                    if (g.services.isNotEmpty() && enabledIds.size < g.services.size) {
                                        SecondaryRingButton(
                                            enabled = client.busy == null,
                                            onClick = { startGoogleOAuth(g.services.map { it.id }) },
                                            height = 42.dp,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("一键授权全部服务 (${g.services.size})") }
                                    }
                                } else {
                                    if (ungrantedEnabled.isNotEmpty()) {
                                        SolidPrimaryButton(
                                            enabled = client.busy == null,
                                            onClick = {
                                                val targetIds = g.services
                                                    .filter { isServiceEnabled(g, it) || it.granted }
                                                    .map { it.id }
                                                startGoogleOAuth(targetIds)
                                            },
                                            height = 44.dp,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("授权新增的 ${ungrantedEnabled.size} 项服务") }
                                    }
                                    if (allUngranted.isNotEmpty()) {
                                        SecondaryRingButton(
                                            enabled = client.busy == null,
                                            onClick = { startGoogleOAuth(g.services.map { it.id }) },
                                            height = 42.dp,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) { Text("一键授权全部服务 (${g.services.size})") }
                                    }
                                }
                            }
                        }
                    }
                    if (g.connected && client.canEdit) {
                        RowDivider(inset = 16.dp)
                        Box(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                            DangerTintButton(
                                enabled = !isSigningIn && client.busy == null,
                                onClick = { confirmSignOut = true },
                                height = 42.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("断开 Google 连接")
                            }
                        }
                    }
                }
            }

            GOOGLE_SERVICE_GROUPS.forEach { (groupKey, groupTitle) ->
                val groupServices = servicesByGroup[groupKey].orEmpty()
                if (groupServices.isNotEmpty()) {
                    val groupGranted = groupServices.count { it.granted }
                    item(key = "google-grp-$groupKey") {
                        CardSection(title = "$groupTitle ($groupGranted/${groupServices.size})") {
                            groupServices.forEachIndexed { idx, svc ->
                                if (idx > 0) RowDivider(inset = 16.dp)
                                val enabled = isServiceEnabled(g, svc)
                                val isRest = svc.kind.equals("rest", ignoreCase = true)
                                val (authLabel, authTone) = when {
                                    svc.granted -> "已授权" to StatusChipTone.Good
                                    enabled -> "待授权" to StatusChipTone.Attention
                                    else -> "未授权" to StatusChipTone.Neutral
                                }
                                CardRow(
                                    title = svc.name,
                                    detail = svc.description,
                                    chip = {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            StatusChip(if (isRest) "REST" else "MCP", tone = StatusChipTone.Neutral)
                                            StatusChip(authLabel, tone = authTone)
                                        }
                                    },
                                    trail = {
                                        Switch(
                                            checked = enabled,
                                            enabled = client.canEdit && client.busy == null && !isSigningIn,
                                            onCheckedChange = { on ->
                                                val nextIds = if (on) {
                                                    (enabledIds + svc.id).distinct()
                                                } else {
                                                    enabledIds.filterNot { it == svc.id }
                                                }
                                                scope.launch {
                                                    client.run("gsvc-${svc.id}") {
                                                        status = client.setGoogleServices(nextIds).google
                                                    }
                                                }
                                            },
                                        )
                                    },
                                )
                            }
                        }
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
            SquareSpinner(size = 24.dp)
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
