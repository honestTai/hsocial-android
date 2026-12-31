package app.hsocial.mobile.features.manage

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.AgentInfo
import app.hsocial.mobile.core.AgentsResponse
import app.hsocial.mobile.core.DoctorReport
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.LoginWindow
import app.hsocial.mobile.core.ManageClient
import app.hsocial.mobile.core.ManagePage
import app.hsocial.mobile.core.ManagedAccounts
import app.hsocial.mobile.core.ManagedGoogleEnvelope
import app.hsocial.mobile.core.ManagedMarket
import app.hsocial.mobile.core.ManagedPlugin
import app.hsocial.mobile.core.ManagedProjects
import app.hsocial.mobile.core.ManagedTools
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import app.hsocial.mobile.core.McpV2AgentCapability
import app.hsocial.mobile.core.McpV2Binding
import app.hsocial.mobile.core.McpV2CatalogCategory
import app.hsocial.mobile.core.McpV2InstanceView
import app.hsocial.mobile.core.McpV2Migration
import app.hsocial.mobile.core.McpV2Preview
import app.hsocial.mobile.core.McpV2RuntimeSnapshot
import app.hsocial.mobile.core.McpV2Scope
import app.hsocial.mobile.core.McpV2Snapshot
import app.hsocial.mobile.core.McpV2Template
import app.hsocial.mobile.core.OAuthLoopbackServer
import app.hsocial.mobile.core.RemoteError
import app.hsocial.mobile.core.remoteCode
import app.hsocial.mobile.core.ManagedUsage
import app.hsocial.mobile.core.ProjectFolder
import app.hsocial.mobile.core.UsageQuotas
import app.hsocial.mobile.core.UsageSessionItem
import app.hsocial.mobile.core.UsageSessionsResponse
import app.hsocial.mobile.core.WorkspaceAppDescriptor
import app.hsocial.mobile.core.WorkspaceAppsListResponse
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.AgentMarks
import app.hsocial.mobile.designsystem.BrandTile
import app.hsocial.mobile.designsystem.CardRow
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.Chevron
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.RemoteMarketIcon
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.wiki.WikiScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 电脑工作台管理总入口（1:1 复刻 iOS ManageView.swift）：
 * 覆盖全部 11 个管理页面：模型与供应商、智能体、共享记忆、额度与用量、MCP与技能、市场、平台账号、Google服务、项目与源码、项目文件夹、电脑设置。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageScreen(
    model: AppModel,
    hostId: String,
    page: ManagePage,
    folder: ManagePage.Folder? = null,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val target = model.targetInfo(hostId, null)
    val client = remember(hostId) { ManageClient(model, hostId) }
    val title = folder?.title ?: page.title

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = { Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = c.ink)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.desk),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                target == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("找不到这台电脑", color = c.ink3) }
                !target.usable -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                ) {
                    Text("${target.name} 离线", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text("重新连接后可以继续。", fontSize = 13.5.sp, color = c.ink3)
                }
                target.ceiling.rank < page.needs.rank -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.ink3, modifier = Modifier.size(34.dp))
                    Text("需要「${page.needs.label}」权限", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text("请在电脑的「配对与管理设备」中调整这台手机的授权级别。", fontSize = 13.sp, color = c.ink3)
                }
                else -> when (page) {
                    ManagePage.providers -> ProvidersPage(client)
                    ManagePage.agents -> AgentsPage(client)
                    ManagePage.memory -> MemoryPage(client)
                    ManagePage.wiki -> WikiScreen(model = model, hostId = target.hostId, viaHostId = target.viaHostId)
                    ManagePage.usage -> UsagePage(client)
                    ManagePage.tools -> ToolsPage(client, onNavigate)
                    ManagePage.market -> MarketPage(client, onNavigate)
                    ManagePage.accounts -> AccountsPage(client, onNavigate)
                    ManagePage.google -> GooglePage(client)
                    ManagePage.projects -> ProjectsPage(client, onNavigate)
                    ManagePage.folder -> FolderPage(client, folder ?: ManagePage.Folder("", "", ""), onNavigate)
                    ManagePage.settings -> SettingsPage(client)
                }
            }
        }
    }
}

// MARK: - 1. AgentsPage

@Composable
private fun AgentsPage(client: ManageClient) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<AgentsResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(client.hostId, tick) {
        loading = true
        error = null
        try {
            val res = client.call<AgentsResponse>("acp.agents")
            data = res
            client.target?.let { client.model.storeAgents(res, it) }
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && data == null, error = error.takeIf { data == null }, onRetry = { tick++ }) {
        val resp = data ?: return@ManageLoadedBox
        val installed = resp.installed
        val available = resp.agents.filterNot { it.installed }
        val updatable = installed.count { it.updateAvailable == true }
        val totalModels = installed.sumOf { it.models.size }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }
            item {
                Row(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp)) {
                    ManageStat("${installed.size}", "已安装", Modifier.weight(1f))
                    ManageStat("$updatable", "可更新", Modifier.weight(1f), highlight = updatable > 0)
                    ManageStat("$totalModels", "可用模型", Modifier.weight(1f))
                }
            }
            item {
                CardSection(title = "已安装") {
                    installed.forEachIndexed { idx, a ->
                        if (idx > 0) RowDivider(inset = 62.dp)
                        val chipLabel = if (a.id == resp.defaultAgent) "默认${a.installedVersion?.let { " · $it" }.orEmpty()}" else a.installedVersion ?: "已就绪"
                        CardRow(
                            title = a.name,
                            detail = a.capabilities?.summary,
                            chip = { StatusChip(chipLabel, tone = if (a.updateAvailable == true) StatusChipTone.Attention else StatusChipTone.Good) },
                            lead = { AgentMark(a.id, size = 26.dp) },
                            trail = {
                                val jobKey = "upd-${a.id}"
                                if (client.canEdit && client.busy == jobKey) {
                                    PillButton(text = "停止", solid = false, onClick = {
                                        scope.launch { runCatching { client.send("acp.cancelAgentJob", mapOf("agentId" to a.id.json)) } }
                                    })
                                } else if (client.canEdit && a.updateAvailable == true && a.supportsAutoUpdate != false) {
                                    PillButton(text = "更新", solid = true, enabled = client.busy == null, onClick = {
                                        scope.launch {
                                            if (client.run(jobKey, "已更新 ${a.name}") { client.send("acp.updateAgent", mapOf("agentId" to a.id.json), 120.0) }) tick++
                                        }
                                    })
                                }
                            },
                        )
                    }
                }
            }
            if (available.isNotEmpty()) {
                item {
                    CardSection(title = "可安装") {
                        available.forEachIndexed { idx, a ->
                            if (idx > 0) RowDivider(inset = 62.dp)
                            CardRow(
                                title = a.name,
                                detail = if (a.supportsAutoInstall == true) a.vendor else "需要在电脑上手动安装",
                                lead = { AgentMark(a.id, size = 26.dp) },
                                trail = {
                                    val jobKey = "inst-${a.id}"
                                    if (client.canEdit && client.busy == jobKey) {
                                        PillButton(text = "停止", solid = false, onClick = {
                                            scope.launch { runCatching { client.send("acp.cancelAgentJob", mapOf("agentId" to a.id.json)) } }
                                        })
                                    } else if (client.canEdit && a.supportsAutoInstall == true) {
                                        PillButton(text = "安装", solid = true, enabled = client.busy == null, onClick = {
                                            scope.launch {
                                                if (client.run(jobKey, "已安装 ${a.name}") { client.send("acp.installAgent", mapOf("agentId" to a.id.json), 180.0) }) tick++
                                            }
                                        })
                                    }
                                },
                            )
                        }
                    }
                }
            }
            item {
                CardSection(title = "更新") {
                    CardRow(
                        title = "自动更新",
                        trail = {
                            Switch(
                                checked = resp.agentSettings?.autoUpdateEnabled == true,
                                enabled = client.canEdit,
                                onCheckedChange = { on ->
                                    scope.launch {
                                        if (client.run("auto-upd") { client.send("acp.updateAgentSettings", mapOf("autoUpdateEnabled" to JSONValue.Bool(on))) }) tick++
                                    }
                                },
                            )
                        },
                    )
                    RowDivider(inset = 16.dp)
                    CardRow(
                        title = "检查更新",
                        onClick = if (client.canEdit && client.busy == null) ({
                            scope.launch {
                                if (client.run("chk-upd", "已完成检查") { client.send("acp.checkAgentUpdates", timeout = 60.0) }) tick++
                            }
                        }) else null,
                        trail = { Chevron() },
                    )
                }
            }
        }
    }
}

// MARK: - 2. UsagePage

@Composable
private fun UsagePage(client: ManageClient) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var range by remember { mutableStateOf("7d") }
    var summary by remember { mutableStateOf<ManagedUsage?>(null) }
    var quotas by remember { mutableStateOf<UsageQuotas?>(null) }
    var sessions by remember { mutableStateOf<List<UsageSessionItem>>(emptyList()) }
    var page by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(1) }
    var totalSessions by remember { mutableIntStateOf(0) }
    var rangeEpoch by remember { mutableIntStateOf(0) }
    var loadingMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(client.hostId, tick) {
        loading = true
        error = null
        try {
            summary = client.call<ManagedUsage>("usage.summary")
            quotas = runCatching { client.call<UsageQuotas>("usage.quotas", timeout = 25.0) }.getOrNull()
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    LaunchedEffect(client.hostId, range, tick) {
        val currentRange = range
        val epoch = ++rangeEpoch
        page = 1
        loadingMore = false
        runCatching {
            client.call<UsageSessionsResponse>(
                "usage.sessions",
                mapOf("range" to currentRange.json, "page" to JSONValue.Number(1), "pageSize" to JSONValue.Number(15)),
            )
        }.onSuccess {
            if (range == currentRange && rangeEpoch == epoch) {
                sessions = it.items
                totalPages = it.totalPages
                totalSessions = it.total
            }
        }
    }

    ManageLoadedBox(loading = loading && summary == null, error = error.takeIf { summary == null }, onRetry = { tick++ }) {
        val currentRange = summary?.ranges?.get(range)
        val bucket = currentRange?.bucket

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            // 官方额度余量
            val quotaProviders = quotas?.providers.orEmpty().filter { !it.windows.isNullOrEmpty() }
            if (quotaProviders.isNotEmpty()) {
                item {
                    CardSection(title = "官方额度余量") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(14.dp)) {
                            quotaProviders.forEach { p ->
                                Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                p.windows.orEmpty().filter { it.usedPercent != null }.forEach { w ->
                                    val remain = (100.0 - (w.usedPercent ?: 0.0)).toInt().coerceIn(0, 100)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(w.label, fontSize = 12.5.sp, color = c.ink2, modifier = Modifier.weight(1f))
                                        Text("剩余 $remain%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (remain <= 15) c.attentionText else c.ink)
                                    }
                                    LinearProgressIndicator(
                                        progress = { remain / 100f },
                                        color = if (remain <= 15) c.attentionDot else c.ok,
                                        trackColor = c.subtle,
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                FilterTabs(
                    selection = range,
                    items = listOf("1d" to "今天", "7d" to "7 天", "30d" to "30 天"),
                    onSelect = { range = it },
                    horizontalPadding = 0.dp,
                )
            }

            if (bucket != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 16.dp)) {
                        Text("总 Token", fontSize = 13.sp, color = c.ink3)
                        Text(Format.number(bucket.totalTokens), fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = c.ink)
                        val series = currentRange.series.orEmpty()
                        if (series.isNotEmpty()) {
                            val maxVal = series.maxOfOrNull { it.totalTokens ?: 0.0 }?.coerceAtLeast(1.0) ?: 1.0
                            Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
                                val count = series.size
                                val gap = 6.dp.toPx()
                                val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4f)
                                series.forEachIndexed { idx, pt ->
                                    val x = idx * (barW + gap)
                                    val byAgent = pt.byAgent.orEmpty()
                                    var yBottom = size.height
                                    if (byAgent.isNotEmpty()) {
                                        byAgent.entries.forEach { (aid, tokens) ->
                                            val h = ((tokens / maxVal) * size.height).toFloat().coerceAtLeast(0f)
                                            yBottom -= h
                                            drawRect(
                                                color = AgentMarks.chartColor(aid, c.isDark),
                                                topLeft = Offset(x, yBottom),
                                                size = Size(barW, h),
                                            )
                                        }
                                    } else {
                                        val h = (((pt.totalTokens ?: 0.0) / maxVal) * size.height).toFloat()
                                        drawRect(color = c.link, topLeft = Offset(x, size.height - h), size = Size(barW, h))
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            ManageStat(Format.number(bucket.inputTokens), "输入", Modifier.weight(1f))
                            ManageStat(Format.number(bucket.outputTokens), "输出", Modifier.weight(1f))
                            val cacheHit = if ((bucket.inputTokens ?: 0.0) > 0) "${(((bucket.cacheReadTokens ?: 0.0) / ((bucket.inputTokens ?: 0.0) + (bucket.cacheReadTokens ?: 0.0))) * 100).toInt()}%" else Format.number(bucket.requests)
                            ManageStat(cacheHit, if ((bucket.cacheReadTokens ?: 0.0) > 0) "缓存命中" else "请求", Modifier.weight(1f))
                        }
                    }
                }

                val byAgent = currentRange.byAgent.orEmpty()
                if (byAgent.isNotEmpty()) {
                    val tot = (bucket.totalTokens ?: 1.0).coerceAtLeast(1.0)
                    item {
                        CardSection(title = "智能体") {
                            byAgent.forEachIndexed { idx, a ->
                                if (idx > 0) RowDivider(inset = 54.dp)
                                val pct = (((a.totalTokens ?: 0.0) / tot) * 100).toInt()
                                CardRow(
                                    title = a.agentId,
                                    lead = { AgentMark(a.agentId, size = 22.dp) },
                                    trail = { Text("${Format.number(a.totalTokens)} · $pct%", fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.ink2) },
                                )
                            }
                        }
                    }
                }

                val byModel = currentRange.byModel.orEmpty()
                if (byModel.isNotEmpty()) {
                    item {
                        CardSection(title = "模型") {
                            byModel.take(12).forEachIndexed { idx, m ->
                                if (idx > 0) RowDivider(inset = 16.dp)
                                CardRow(
                                    title = m.model,
                                    detail = m.agentId,
                                    trail = { Text(Format.number(m.totalTokens), fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.ink2) },
                                )
                            }
                        }
                    }
                }
            }

            if (sessions.isNotEmpty()) {
                item {
                    CardSection(title = "会话账单明细 ($totalSessions)") {
                        sessions.forEachIndexed { idx, item ->
                            if (idx > 0) RowDivider(inset = 54.dp)
                            val detail = buildList {
                                item.model?.let { add(it) }
                                item.cacheHitRate?.let { add("缓存 ${(it * 100).toInt()}%") }
                            }.joinToString(" · ")
                            CardRow(
                                title = item.project?.takeIf(String::isNotBlank) ?: item.model ?: item.agentId,
                                detail = detail,
                                lead = { AgentMark(item.agentId, size = 22.dp) },
                                trail = { Text(Format.number(item.totalTokens), fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.ink) },
                            )
                        }
                        if (page < totalPages) {
                            RowDivider(inset = 16.dp)
                            Box(modifier = Modifier.fillMaxWidth().padding(10.dp), contentAlignment = Alignment.Center) {
                                QuietButton(
                                    enabled = !loadingMore,
                                    onClick = {
                                        val reqRange = range
                                        val reqEpoch = rangeEpoch
                                        val nextPage = page + 1
                                        loadingMore = true
                                        scope.launch {
                                            try {
                                                val res = client.call<UsageSessionsResponse>(
                                                    "usage.sessions",
                                                    mapOf("range" to reqRange.json, "page" to JSONValue.Number(nextPage), "pageSize" to JSONValue.Number(15)),
                                                )
                                                if (range == reqRange && rangeEpoch == reqEpoch) {
                                                    page = nextPage
                                                    sessions = sessions + res.items
                                                    totalPages = res.totalPages
                                                }
                                            } finally {
                                                if (rangeEpoch == reqEpoch) loadingMore = false
                                            }
                                        }
                                    },
                                ) { Text(if (loadingMore) "正在加载…" else "加载更多会话账单") }
                            }
                        }
                    }
                }
            }
        }
    }
}

// MARK: - 3. ToolsPage (MCP 控制中心 v2 / 技能 / 内置工具)

private fun chipTone(name: String): StatusChipTone = when (name) {
    "good" -> StatusChipTone.Good
    "attention" -> StatusChipTone.Attention
    else -> StatusChipTone.Neutral
}

private val DEFAULT_MCP_CATEGORIES = listOf(
    McpV2CatalogCategory("workspace", "办公协作", "Workspace", 1),
    McpV2CatalogCategory("developer", "开发代码", "Developer", 2),
    McpV2CatalogCategory("cloud", "云与支付", "Cloud & Pay", 3),
    McpV2CatalogCategory("database", "数据库", "Database", 4),
    McpV2CatalogCategory("search", "搜索采集", "Search & Web", 5),
    McpV2CatalogCategory("browser", "浏览器设计", "Browser & UI", 6),
    McpV2CatalogCategory("productivity", "效率与本地", "Productivity", 7),
)

private fun resolveMcpCategories(serverCategories: List<McpV2CatalogCategory>?): List<McpV2CatalogCategory> {
    if (serverCategories.isNullOrEmpty()) return DEFAULT_MCP_CATEGORIES
    val seen = mutableSetOf<String>()
    val out = mutableListOf<McpV2CatalogCategory>()
    for (raw in serverCategories) {
        val id = raw.id.trim().lowercase(Locale.ROOT)
        if (id.isEmpty() || !seen.add(id)) continue
        val fallback = DEFAULT_MCP_CATEGORIES.firstOrNull { it.id == id }
        out += McpV2CatalogCategory(
            id = id,
            name = raw.name.ifBlank { fallback?.name ?: id },
            enName = raw.enName ?: fallback?.enName,
            order = if (raw.order != 0) raw.order else (fallback?.order ?: 99),
        )
    }
    return out.sortedBy { it.order }
}

private fun normalizeMcpCategory(raw: String?, knownIds: Set<String>): String {
    val norm = raw.orEmpty().trim().lowercase(Locale.ROOT)
    if (norm in knownIds) return norm
    return when (norm) {
        "workspace", "docs" -> "workspace"
        "developer", "dev", "coding" -> "developer"
        "cloud", "payments" -> "cloud"
        "database", "db", "storage" -> "database"
        "search", "web", "crawl" -> "search"
        "browser", "design", "ui" -> "browser"
        else -> "productivity"
    }
}

private fun isTrustedMcpTemplate(tpl: McpV2Template): Boolean =
    tpl.trusted || tpl.origin.equals("builtin", true) || tpl.origin.equals("official", true)

@Composable
private fun McpAuthModeChip(authGroup: String, requiredKeyCount: Int = 0) {
    when (authGroup) {
        "oauth" -> StatusChip("OAuth 2.1", tone = StatusChipTone.Good)
        "api_key" -> StatusChip(
            if (requiredKeyCount > 0) "需密钥 ($requiredKeyCount)" else "需密钥",
            tone = StatusChipTone.Attention,
        )
        else -> StatusChip("即装即用", tone = StatusChipTone.Neutral)
    }
}

@Composable
private fun McpCatalogTemplateRow(
    tpl: McpV2Template,
    existing: List<McpV2InstanceView>,
    canEdit: Boolean,
    onManageExisting: (String) -> Unit,
    onAdd: () -> Unit,
) {
    CardRow(
        title = tpl.name,
        detail = tpl.description,
        chip = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                McpAuthModeChip(tpl.authGroup, tpl.requiredEnvKeys.size)
                if (existing.isNotEmpty()) {
                    StatusChip("已存在 (${existing.size})", tone = StatusChipTone.Good)
                }
            }
        },
        lead = { BrandTile(tpl.id, tpl.name, size = 38.dp) },
        trail = {
            if (existing.isNotEmpty()) {
                PillButton(text = "管理 / 共享", solid = false, onClick = { onManageExisting(existing.first().id) })
            } else if (canEdit) {
                PillButton(text = "接入", solid = true, onClick = onAdd)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolsPage(client: ManageClient, onNavigate: (AppRoute) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var snapshot by remember { mutableStateOf<McpV2Snapshot?>(null) }
    var runtime by remember { mutableStateOf<McpV2RuntimeSnapshot?>(null) }
    var googleStatus by remember { mutableStateOf<ManagedGoogleEnvelope.Status?>(null) }
    var legacyData by remember { mutableStateOf<ManagedTools?>(null) }
    var v2Unsupported by remember { mutableStateOf(false) }
    var agents by remember { mutableStateOf<List<AgentInfo>>(emptyList()) }
    var projects by remember { mutableStateOf<List<ManagedProjects.Project>>(emptyList()) }

    var tab by remember { mutableIntStateOf(0) } // 0=我的 MCP 1=Agent 分配 2=快捷接入 3=技能 4=内置
    var ownerFilter by remember { mutableStateOf("all") }
    var includeHidden by remember { mutableStateOf(false) }
    var authFilter by remember { mutableStateOf("all") } // all | oauth | instant | api_key
    var categoryFilter by remember { mutableStateOf("all") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    var editingInstanceId by remember { mutableStateOf<String?>(null) }
    var syncingInstance by remember { mutableStateOf<McpV2InstanceView?>(null) }
    var editingLegacyMcp by remember { mutableStateOf<ManagedPlugin?>(null) }
    var showAddV2 by remember { mutableStateOf(false) }
    var addPrefillTemplate by remember { mutableStateOf<McpV2Template?>(null) }
    var showAddLegacyMcp by remember { mutableStateOf(false) }
    var relinkRow by remember { mutableStateOf<McpV2Migration.PendingRow?>(null) }
    var readingSkill by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(client.hostId, tick, includeHidden) {
        loading = true
        error = null
        try {
            val v2Res = try {
                client.call<McpV2Snapshot>(
                    "mcp.list",
                    mapOf("includeHidden" to JSONValue.Bool(includeHidden)),
                )
            } catch (e: Exception) {
                val unsupported =
                    e.remoteCode in setOf("unsupported", "METHOD_NOT_FOUND", "unknown_method") ||
                        e.message.orEmpty().contains("未知 Bridge 方法")
                if (unsupported) {
                    v2Unsupported = true
                    null
                } else {
                    throw e
                }
            }
            if (v2Res != null) {
                v2Unsupported = false
                snapshot = v2Res
                runtime = runCatching { client.call<McpV2RuntimeSnapshot>("mcp.runtime") }.getOrNull()
                googleStatus = runCatching { client.call<ManagedGoogleEnvelope>("google.status").google }.getOrNull()
                legacyData = runCatching { client.call<ManagedTools>("plugins.list") }.getOrNull()
                agents = runCatching { client.call<AgentsResponse>("acp.agents").agents }.getOrDefault(emptyList())
                projects = runCatching { client.call<ManagedProjects>("projects.list").projects }.getOrDefault(emptyList())
            } else {
                legacyData = client.call<ManagedTools>("plugins.list")
            }
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    val agentNameMap = remember(agents) { agents.associate { it.id to it.name } }
    val allAgentIds = remember(snapshot, agents) {
        (snapshot?.agentCapabilities.orEmpty().map { it.agentId } + agents.map { it.id }).distinct()
    }
    val editingInstance = remember(snapshot, editingInstanceId) {
        editingInstanceId?.let { id -> snapshot?.items?.firstOrNull { it.id == id } }
    }

    ManageLoadedBox(
        loading = loading && snapshot == null && legacyData == null,
        error = error.takeIf { snapshot == null && legacyData == null },
        onRetry = { tick++ },
    ) {
        if (!v2Unsupported && snapshot != null) {
            val snap = snapshot!!
            val skills = legacyData?.skills.orEmpty()
            val builtins = legacyData?.plugins.orEmpty()
            val visibleItems = snap.items.filter { includeHidden || !it.policy.hidden }
            val filteredItems = when (ownerFilter) {
                "agent" -> visibleItems.filter { it.owner == "agent" }
                "hsocial" -> visibleItems.filter { it.owner == "hsocial" }
                "workspace" -> visibleItems.filter { it.owner == "workspace_app" || it.owner == "builtin" }
                else -> visibleItems
            }
            val attentionCount = visibleItems.count { it.needsAttention } + snap.migration.pending.size + snap.sourceErrors.size

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!client.canEdit) item { ManageReadonlyNotice() }

                item {
                    Row(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp)) {
                        ManageStat("${snap.summary.enabled}", "已启用 MCP", Modifier.weight(1f))
                        ManageStat("${skills.count { it.enabled == true }}", "可用技能", Modifier.weight(1f))
                        ManageStat("$attentionCount", "需要处理", Modifier.weight(1f), highlight = attentionCount > 0)
                    }
                }

                runtime?.let { rt ->
                    item {
                        CardSection(title = "运行态概览") {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                ManageStat("${rt.hub.connected}/${rt.hub.upstreams}", "Hub 已连接", Modifier.weight(1f))
                                ManageStat("${rt.hub.activeProcesses}", "活动进程", Modifier.weight(1f))
                                ManageStat(
                                    if (rt.watcherActive) "${rt.watchedDirs} 目录" else "未监听",
                                    "外部配置监听",
                                    Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                item {
                    FilterTabs(
                        selection = tab,
                        items = listOf(0 to "我的 MCP", 1 to "Agent 分配", 2 to "快捷接入", 3 to "技能", 4 to "内置"),
                        onSelect = { tab = it },
                        horizontalPadding = 0.dp,
                    )
                }

                when (tab) {
                    0 -> {
                        if (snap.migration.pending.isNotEmpty()) {
                            item {
                                CardSection(
                                    title = "旧版 MCP 迁移确认 (${snap.migration.pending.size})",
                                    note = "已检测到旧版 hsocial 导入的 MCP 副本，请确认是否改为引用现有配置或弃用副本。",
                                ) {
                                    snap.migration.pending.forEachIndexed { idx, row ->
                                        if (idx > 0) RowDivider(inset = 16.dp)
                                        val stateLabel = when (row.migrationState) {
                                            "matched" -> "已匹配到原生实例"
                                            "drifted" -> "配置发生偏移"
                                            "orphaned" -> "未找到原生来源"
                                            else -> row.migrationState
                                        }
                                        val matchedName = row.instanceId?.let { id -> snap.items.firstOrNull { it.id == id }?.name }
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(row.legacyId, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                                                StatusChip(stateLabel, tone = if (row.migrationState == "matched") StatusChipTone.Good else StatusChipTone.Attention)
                                            }
                                            if (matchedName != null) {
                                                Text("关联目标：$matchedName", fontSize = 12.sp, color = c.ink3)
                                            }
                                            if (client.canEdit) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                ) {
                                                    if (row.instanceId != null) {
                                                        PillButton(text = "确认共享", solid = true, enabled = client.busy == null, onClick = {
                                                            scope.launch {
                                                                val params = mapOf(
                                                                    "legacyId" to row.legacyId.json,
                                                                    "decision" to "share".json,
                                                                    "clientRequestId" to ManageClient.newClientRequestId().json,
                                                                )
                                                                if (client.run("mig-sh-${row.legacyId}", "已确认共享") { client.send("mcp.confirmMigration", params) }) tick++
                                                            }
                                                        })
                                                        PillButton(text = "仅保留原生", solid = false, enabled = client.busy == null, onClick = {
                                                            scope.launch {
                                                                val params = mapOf(
                                                                    "legacyId" to row.legacyId.json,
                                                                    "decision" to "keep_native".json,
                                                                    "clientRequestId" to ManageClient.newClientRequestId().json,
                                                                )
                                                                if (client.run("mig-nat-${row.legacyId}", "已保留原生") { client.send("mcp.confirmMigration", params) }) tick++
                                                            }
                                                        })
                                                    }
                                                    if (snap.items.isNotEmpty()) {
                                                        PillButton(text = "重关联", solid = false, enabled = client.busy == null, onClick = { relinkRow = row })
                                                    }
                                                    PillButton(text = "忽略旧项", solid = false, enabled = client.busy == null, onClick = {
                                                        scope.launch {
                                                            val params = mapOf(
                                                                "legacyId" to row.legacyId.json,
                                                                "decision" to "dismiss".json,
                                                                "clientRequestId" to ManageClient.newClientRequestId().json,
                                                            )
                                                            if (client.run("mig-dis-${row.legacyId}", "已忽略旧项") { client.send("mcp.confirmMigration", params) }) tick++
                                                        }
                                                    })
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (snap.sourceErrors.isNotEmpty()) {
                            item {
                                CardSection(title = "外部配置读取异常 (${snap.sourceErrors.size})") {
                                    snap.sourceErrors.forEachIndexed { idx, err ->
                                        if (idx > 0) RowDivider(inset = 16.dp)
                                        CardRow(
                                            title = err.label,
                                            detail = listOfNotNull(err.agentId?.let { agentNameMap[it] ?: it }, err.status).joinToString(" · "),
                                            lead = { Icon(Icons.Rounded.Warning, null, tint = c.attentionDot, modifier = Modifier.size(18.dp)) },
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            ) {
                                listOf("all" to "全部", "agent" to "Agent 原生", "hsocial" to "hsocial", "workspace" to "工作台").forEach { (key, label) ->
                                    PillButton(text = label, solid = ownerFilter == key, onClick = { ownerFilter = key })
                                }
                                if (snap.summary.hidden > 0 || includeHidden) {
                                    PillButton(
                                        text = if (includeHidden) "隐藏已忽略" else "显示隐藏 (${snap.summary.hidden})",
                                        solid = includeHidden,
                                        onClick = { includeHidden = !includeHidden },
                                    )
                                }
                            }
                        }

                        item {
                            CardSection(
                                title = "MCP 服务 (${filteredItems.size})",
                                trailing = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "刷新",
                                            fontSize = 13.sp,
                                            color = c.link,
                                            modifier = Modifier.clickable(enabled = client.busy == null) {
                                                scope.launch {
                                                    client.run("mcp-refresh", "已刷新外部配置") {
                                                        snapshot = client.call<McpV2Snapshot>(
                                                            "mcp.refresh",
                                                            mapOf("includeHidden" to JSONValue.Bool(includeHidden)),
                                                            65.0,
                                                        )
                                                    }
                                                }
                                            },
                                        )
                                        if (client.canEdit) {
                                            Text(
                                                "添加 MCP",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = c.link,
                                                modifier = Modifier.clickable {
                                                    addPrefillTemplate = null
                                                    showAddV2 = true
                                                },
                                            )
                                        }
                                    }
                                },
                            ) {
                                if (filteredItems.isEmpty()) {
                                    Text(
                                        "未发现匹配的 MCP 服务。你在 Claude / Codex / Gemini / Cursor 中已安装的 MCP 会自动只读发现，无需重复安装。",
                                        fontSize = 13.sp,
                                        color = c.ink3,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                } else {
                                    filteredItems.forEachIndexed { idx, inst ->
                                        if (idx > 0) RowDivider(inset = 64.dp)
                                        val (hText, hTone) = inst.healthBadge()
                                        val subtitle = buildList {
                                            add(inst.ownerLabel)
                                            add(inst.usageSummary)
                                            if (inst.policy.hidden) add("已隐藏")
                                        }.joinToString(" · ")
                                        val canInlineShare = client.canEdit && inst.owner == "agent" && inst.actions.canShare
                                        val canInlineSync = client.canEdit && inst.transport != "builtin"
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            CardRow(
                                                title = inst.name,
                                                detail = subtitle,
                                                chip = { StatusChip(hText, tone = chipTone(hTone)) },
                                                onClick = { editingInstanceId = inst.id },
                                                lead = { BrandTile(inst.id, inst.name, size = 38.dp) },
                                                trail = {
                                                    if (inst.actions.canToggle) {
                                                        Switch(
                                                            checked = inst.isEnabled,
                                                            enabled = client.canEdit && client.busy == null,
                                                            onCheckedChange = { on ->
                                                                scope.launch {
                                                                    val params = mapOf(
                                                                        "instanceId" to inst.id.json,
                                                                        "enabled" to JSONValue.Bool(on),
                                                                        "expectedRevision" to JSONValue.Number(inst.policy.revision),
                                                                        "clientRequestId" to ManageClient.newClientRequestId().json,
                                                                    )
                                                                    if (client.run("tog-${inst.id}") { client.send("mcp.setEnabled", params) }) tick++
                                                                }
                                                            },
                                                        )
                                                    } else {
                                                        Chevron()
                                                    }
                                                },
                                            )
                                            if (canInlineShare || canInlineSync) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(start = 64.dp, end = 14.dp, bottom = 10.dp),
                                                ) {
                                                    if (canInlineShare) {
                                                        val shared = inst.policy.shareWithOtherAgents
                                                        QuietButton(
                                                            enabled = client.busy == null,
                                                            height = 28.dp,
                                                            radius = 8.dp,
                                                            onClick = {
                                                                scope.launch {
                                                                    val next = !shared
                                                                    val doneMsg = if (next) "已共享给其他智能体" else "已取消跨智能体共享"
                                                                    if (client.run("insh-${inst.id}", doneMsg) {
                                                                            client.setMcpShare(
                                                                                instanceId = inst.id,
                                                                                expectedRevision = inst.policy.revision,
                                                                                shareWithOtherAgents = next,
                                                                                shareWithAllAgents = next,
                                                                            )
                                                                        }
                                                                    ) tick++
                                                                }
                                                            },
                                                        ) {
                                                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(13.dp))
                                                            Text(
                                                                if (shared) "已共享" else "共享",
                                                                fontSize = 11.5.sp,
                                                                modifier = Modifier.padding(start = 4.dp),
                                                            )
                                                        }
                                                    }
                                                    if (canInlineSync) {
                                                        QuietButton(
                                                            enabled = client.busy == null,
                                                            height = 28.dp,
                                                            radius = 8.dp,
                                                            onClick = { syncingInstance = inst },
                                                        ) {
                                                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(13.dp))
                                                            Text("同步", fontSize = 11.5.sp, modifier = Modifier.padding(start = 4.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        val caps = snap.agentCapabilities
                        if (caps.isEmpty()) {
                            item {
                                CardSection(title = "Agent 分配") {
                                    Text("未检测到支持 MCP 的本地智能体", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                                }
                            }
                        } else {
                            caps.forEach { cap ->
                                item(key = "agent-${cap.agentId}") {
                                    val agentTitle = agentNameMap[cap.agentId] ?: cap.agentId
                                    val capDesc = buildList {
                                        add(if (cap.supportsSessionMcp) "支持会话注入" else "不支持会话注入")
                                        if (cap.strictMcpConfig) add("严格隔离")
                                        if (cap.supportsNativeSuppression) add("可抑制原生")
                                    }.joinToString(" · ")
                                    CardSection(title = agentTitle, note = capDesc) {
                                        if (visibleItems.isEmpty()) {
                                            Text("暂无 MCP 服务", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                                        } else {
                                            visibleItems.forEachIndexed { idx, inst ->
                                                if (idx > 0) RowDivider(inset = 64.dp)
                                                val binding = inst.bindings.firstOrNull { it.agentId == cap.agentId }
                                                val (bText, bTone) = binding?.cellBadge(inst.owner) ?: ("未生效" to "neutral")
                                                val canQuickShare =
                                                    client.canEdit &&
                                                        binding?.mode == "unshared" &&
                                                        inst.owner == "agent" &&
                                                        inst.actions.canShare
                                                CardRow(
                                                    title = inst.name,
                                                    detail = binding?.reasonLabel ?: inst.ownerLabel,
                                                    chip = { StatusChip(bText, tone = chipTone(bTone)) },
                                                    onClick = { editingInstanceId = inst.id },
                                                    lead = { BrandTile(inst.id, inst.name, size = 34.dp) },
                                                    trail = {
                                                        if (canQuickShare) {
                                                            PillButton(text = "共享", solid = true, enabled = client.busy == null, onClick = {
                                                                scope.launch {
                                                                    val nextAgents =
                                                                        if (inst.policy.agents.mode == "none") McpV2Scope("include", listOf(cap.agentId))
                                                                        else inst.policy.agents
                                                                    val params = mapOf(
                                                                        "instanceId" to inst.id.json,
                                                                        "patch" to JSONValue.Object(
                                                                            mapOf(
                                                                                "shareWithOtherAgents" to JSONValue.Bool(true),
                                                                                "agents" to nextAgents.toJsonValue(),
                                                                            )
                                                                        ),
                                                                        "expectedRevision" to JSONValue.Number(inst.policy.revision),
                                                                        "clientRequestId" to ManageClient.newClientRequestId().json,
                                                                    )
                                                                    if (client.run("share-${inst.id}-${cap.agentId}", "已共享给 $agentTitle") { client.send("mcp.updatePolicy", params) }) tick++
                                                                }
                                                            })
                                                        } else {
                                                            Chevron()
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        val resolvedCategories = resolveMcpCategories(snap.categories)
                        val knownCategoryIds = resolvedCategories.map { it.id }.toSet()
                        val trustedAll = snap.catalog.filter(::isTrustedMcpTemplate)
                        val communityAll = snap.catalog.filterNot(::isTrustedMcpTemplate)

                        val inCategoryTrusted = if (categoryFilter == "all") trustedAll else trustedAll.filter {
                            normalizeMcpCategory(it.category, knownCategoryIds) == categoryFilter
                        }
                        val googleInCat = categoryFilter == "all" || categoryFilter == "workspace"
                        val allAuthCount = inCategoryTrusted.size + if (googleInCat) 1 else 0
                        val oauthCount = inCategoryTrusted.count { it.authGroup == "oauth" } + if (googleInCat) 1 else 0
                        val instantCount = inCategoryTrusted.count { it.authGroup == "instant" }
                        val apiKeyCount = inCategoryTrusted.count { it.authGroup == "api_key" }

                        val authMatchedTrusted = if (authFilter == "all") trustedAll else trustedAll.filter { it.authGroup == authFilter }
                        val showGoogleForAuth = authFilter == "all" || authFilter == "oauth"
                        val categoryCounts = buildMap<String, Int> {
                            for (tpl in authMatchedTrusted) {
                                val catId = normalizeMcpCategory(tpl.category, knownCategoryIds)
                                put(catId, (get(catId) ?: 0) + 1)
                            }
                            if (showGoogleForAuth) {
                                put("workspace", (get("workspace") ?: 0) + 1)
                            }
                        }

                        val filteredTrusted = authMatchedTrusted.filter {
                            categoryFilter == "all" || normalizeMcpCategory(it.category, knownCategoryIds) == categoryFilter
                        }
                        val filteredCommunity = communityAll.filter { tpl ->
                            (authFilter == "all" || tpl.authGroup == authFilter) &&
                                (categoryFilter == "all" || normalizeMcpCategory(tpl.category, knownCategoryIds) == categoryFilter)
                        }
                        val showGoogleCard = showGoogleForAuth && googleInCat

                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            ) {
                                listOf(
                                    "all" to "全部 ($allAuthCount)",
                                    "oauth" to "OAuth 授权 ($oauthCount)",
                                    "instant" to "即装即用 ($instantCount)",
                                    "api_key" to "需 API Key ($apiKeyCount)",
                                ).forEach { (key, label) ->
                                    PillButton(
                                        text = label,
                                        solid = authFilter == key,
                                        onClick = { authFilter = key },
                                    )
                                }
                            }
                        }

                        val visibleCategories = resolvedCategories.filter { (categoryCounts[it.id] ?: 0) > 0 }
                        if (visibleCategories.isNotEmpty()) {
                            item {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                ) {
                                    PillButton(
                                        text = "全部分类",
                                        solid = categoryFilter == "all",
                                        onClick = { categoryFilter = "all" },
                                    )
                                    visibleCategories.forEach { cat ->
                                        val cnt = categoryCounts[cat.id] ?: 0
                                        PillButton(
                                            text = "${cat.name} ($cnt)",
                                            solid = categoryFilter == cat.id,
                                            onClick = { categoryFilter = cat.id },
                                        )
                                    }
                                }
                            }
                        }

                        if (showGoogleCard) {
                            item {
                                val g = googleStatus
                                val totalSvcs = g?.services?.size?.takeIf { it > 0 } ?: 13
                                val grantedSvcs = g?.services?.count { it.granted } ?: 0
                                CardSection(title = "Google 办公与内容套件") {
                                    CardRow(
                                        title = "Google Workspace ($totalSvcs 项服务)",
                                        detail = "Gmail、日历、云端硬盘、文档、表格、幻灯片、Tasks、通讯录、Chat、表单、Meet、课堂与 YouTube。",
                                        chip = {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                StatusChip("OAuth 2.1", tone = StatusChipTone.Good)
                                                when {
                                                    g?.expired == true -> StatusChip("授权已过期", tone = StatusChipTone.Attention)
                                                    g?.connected == true -> StatusChip("已授权 $grantedSvcs/$totalSvcs", tone = StatusChipTone.Good)
                                                    else -> StatusChip("未连接", tone = StatusChipTone.Neutral)
                                                }
                                            }
                                        },
                                        onClick = { onNavigate(AppRoute.Manage(client.hostId, ManagePage.google)) },
                                        lead = {
                                            val tileShape = RoundedCornerShape(10.dp)
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(tileShape)
                                                    .background(Color(0xFF1A73E8), tileShape),
                                            ) {
                                                Text("G", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        },
                                        trail = {
                                            PillButton(
                                                text = if (g?.connected == true) "管理" else "连接",
                                                solid = g?.connected != true,
                                                onClick = { onNavigate(AppRoute.Manage(client.hostId, ManagePage.google)) },
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        item {
                            CardSection(
                                title = "官方可信目录 (${filteredTrusted.size})",
                                note = "仅用于尚未配置的 MCP。若电脑上任一 Agent 已经安装过对应服务，将直接跳转「管理 / 共享」，绝不重复安装。",
                            ) {
                                if (filteredTrusted.isEmpty()) {
                                    Text("当前筛选条件下暂无官方模板", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                                } else {
                                    filteredTrusted.forEachIndexed { idx, tpl ->
                                        if (idx > 0) RowDivider(inset = 64.dp)
                                        val existing = tpl.matchingInstances(snap.items)
                                        McpCatalogTemplateRow(
                                            tpl = tpl,
                                            existing = existing,
                                            canEdit = client.canEdit,
                                            onManageExisting = { editingInstanceId = it },
                                            onAdd = {
                                                addPrefillTemplate = tpl
                                                showAddV2 = true
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (filteredCommunity.isNotEmpty()) {
                            item {
                                CardSection(
                                    title = "社区目录 (${filteredCommunity.size})",
                                    note = "社区目录由第三方维护，接入前请确认来源与权限。",
                                ) {
                                    filteredCommunity.forEachIndexed { idx, tpl ->
                                        if (idx > 0) RowDivider(inset = 64.dp)
                                        val existing = tpl.matchingInstances(snap.items)
                                        McpCatalogTemplateRow(
                                            tpl = tpl,
                                            existing = existing,
                                            canEdit = client.canEdit,
                                            onManageExisting = { editingInstanceId = it },
                                            onAdd = {
                                                addPrefillTemplate = tpl
                                                showAddV2 = true
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        item {
                            CardSection(title = "技能 (${skills.size})") {
                                if (skills.isEmpty()) {
                                    Text("暂无技能", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                                } else {
                                    skills.forEachIndexed { idx, sk ->
                                        if (idx > 0) RowDivider(inset = 16.dp)
                                        CardRow(
                                            title = sk.name,
                                            detail = sk.description ?: sk.sourceLabel,
                                            onClick = {
                                                scope.launch {
                                                    runCatching { client.call<JSONValue>("skills.read", mapOf("id" to sk.id.json)) }
                                                        .onSuccess { res -> readingSkill = sk.name to (res["content"]?.string ?: res.toString()) }
                                                }
                                            },
                                            trail = {
                                                Switch(
                                                    checked = sk.enabled == true,
                                                    enabled = client.canEdit,
                                                    onCheckedChange = { on ->
                                                        scope.launch {
                                                            if (client.run("sk-${sk.id}") { client.send("skills.toggle", mapOf("id" to sk.id.json, "enabled" to JSONValue.Bool(on))) }) tick++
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

                    4 -> {
                        item {
                            CardSection(title = "内置工具 (${builtins.size})") {
                                if (builtins.isEmpty()) {
                                    Text("暂无内置工具", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                                } else {
                                    builtins.forEachIndexed { idx, p ->
                                        if (idx > 0) RowDivider(inset = 64.dp)
                                        CardRow(
                                            title = p.name,
                                            detail = p.description,
                                            lead = { BrandTile(p.id, p.name, size = 38.dp) },
                                            trail = {
                                                Switch(
                                                    checked = p.isOn,
                                                    enabled = client.canEdit,
                                                    onCheckedChange = { on ->
                                                        scope.launch {
                                                            if (client.run("bi-${p.id}") { client.send("plugins.toggle", mapOf("id" to p.id.json, "enabled" to JSONValue.Bool(on))) }) tick++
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
        } else {
            // Legacy host fallback (< MCP v2)
            val tools = legacyData ?: return@ManageLoadedBox
            val enabledMcp = tools.customPlugins.count { it.isOn }
            val enabledSkills = tools.skills.count { it.enabled == true }
            val attention = tools.customPlugins.count { it.needsAttention }
            val legacyTab = tab.coerceIn(0, 2)

            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
                if (!client.canEdit) item { ManageReadonlyNotice() }
                item {
                    Row(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp)) {
                        ManageStat("$enabledMcp", "已启用 MCP", Modifier.weight(1f))
                        ManageStat("$enabledSkills", "可用技能", Modifier.weight(1f))
                        ManageStat("$attention", "需要处理", Modifier.weight(1f), highlight = attention > 0)
                    }
                }
                item {
                    FilterTabs(selection = legacyTab, items = listOf(0 to "MCP", 1 to "技能", 2 to "内置工具"), onSelect = { tab = it }, horizontalPadding = 0.dp)
                }

                when (legacyTab) {
                    0 -> {
                        item {
                            CardSection(
                                title = "MCP 服务",
                                trailing = {
                                    if (client.canEdit) {
                                        Text("添加 MCP", fontSize = 13.5.sp, color = c.link, modifier = Modifier.clickable { showAddLegacyMcp = true })
                                    }
                                },
                            ) {
                                if (tools.customPlugins.isEmpty()) {
                                    Text("暂未添加自定义 MCP", fontSize = 13.5.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                                } else {
                                    tools.customPlugins.forEachIndexed { idx, p ->
                                        if (idx > 0) RowDivider(inset = 64.dp)
                                        val (statusLbl, tone) = when {
                                            !p.isOn -> "已关闭" to StatusChipTone.Neutral
                                            p.missingKeys.isNotEmpty() -> "待填写 ${p.missingKeys.size} 项密钥" to StatusChipTone.Attention
                                            p.lastCheck == null -> "未检查" to StatusChipTone.Neutral
                                            p.lastCheck.ok -> "已连接 · ${p.lastCheck.tools?.size ?: 0} 个工具" to StatusChipTone.Good
                                            else -> "连接失败" to StatusChipTone.Attention
                                        }
                                        CardRow(
                                            title = p.name,
                                            detail = p.description,
                                            chip = { StatusChip(statusLbl, tone) },
                                            onClick = { editingLegacyMcp = p },
                                            lead = { BrandTile(p.id, p.name, size = 38.dp) },
                                            trail = {
                                                Switch(
                                                    checked = p.isOn,
                                                    enabled = client.canEdit,
                                                    onCheckedChange = { on ->
                                                        scope.launch {
                                                            if (client.run("tog-${p.id}") { client.send("plugins.toggle", mapOf("id" to p.id.json, "enabled" to JSONValue.Bool(on))) }) tick++
                                                        }
                                                    },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (tools.importable.isNotEmpty() && client.canEdit) {
                            item {
                                CardSection(title = "从电脑导入") {
                                    tools.importable.forEachIndexed { idx, d ->
                                        if (idx > 0) RowDivider(inset = 64.dp)
                                        CardRow(
                                            title = d.name,
                                            lead = { BrandTile(d.id, d.name, size = 36.dp) },
                                            trail = {
                                                PillButton(text = "导入", solid = true, onClick = {
                                                    scope.launch {
                                                        if (client.run("imp-${d.id}", "已导入 ${d.name}") { client.send("plugins.importDiscovered", mapOf("id" to d.id.json)) }) tick++
                                                    }
                                                })
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            CardSection(title = "技能 (${tools.skills.size})") {
                                tools.skills.forEachIndexed { idx, sk ->
                                    if (idx > 0) RowDivider(inset = 16.dp)
                                    CardRow(
                                        title = sk.name,
                                        detail = sk.description ?: sk.sourceLabel,
                                        onClick = {
                                            scope.launch {
                                                runCatching { client.call<JSONValue>("skills.read", mapOf("id" to sk.id.json)) }
                                                    .onSuccess { res -> readingSkill = sk.name to (res["content"]?.string ?: res.toString()) }
                                            }
                                        },
                                        trail = {
                                            Switch(
                                                checked = sk.enabled == true,
                                                enabled = client.canEdit,
                                                onCheckedChange = { on ->
                                                    scope.launch {
                                                        if (client.run("sk-${sk.id}") { client.send("skills.toggle", mapOf("id" to sk.id.json, "enabled" to JSONValue.Bool(on))) }) tick++
                                                    }
                                                },
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        item {
                            CardSection(title = "内置工具 (${tools.plugins.size})") {
                                tools.plugins.forEachIndexed { idx, p ->
                                    if (idx > 0) RowDivider(inset = 64.dp)
                                    CardRow(
                                        title = p.name,
                                        detail = p.description,
                                        lead = { BrandTile(p.id, p.name, size = 38.dp) },
                                        trail = {
                                            Switch(
                                                checked = p.isOn,
                                                enabled = client.canEdit,
                                                onCheckedChange = { on ->
                                                    scope.launch {
                                                        if (client.run("bi-${p.id}") { client.send("plugins.toggle", mapOf("id" to p.id.json, "enabled" to JSONValue.Bool(on))) }) tick++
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
    }

    // MCP v2 实例管理抽屉
    editingInstance?.let { inst ->
        McpV2DetailSheet(
            client = client,
            instance = inst,
            agentIds = allAgentIds,
            agentNames = agentNameMap,
            projects = projects,
            onNavigate = onNavigate,
            onOpenSync = { syncingInstance = inst },
            onDismiss = { editingInstanceId = null },
            onMutated = { tick++ },
        )
    }

    // 跨设备无密钥 MCP 同步抽屉
    syncingInstance?.let { inst ->
        McpSyncSheet(
            client = client,
            instance = inst,
            onDismiss = { syncingInstance = null },
            onOpenTargetHost = { targetHostId ->
                onNavigate(AppRoute.Manage(targetHostId, ManagePage.tools))
            },
        )
    }

    // MCP v2 预览优先新增弹层
    if (showAddV2) {
        AddMcpV2Sheet(
            client = client,
            prefillTemplate = addPrefillTemplate,
            onDismiss = { showAddV2 = false; addPrefillTemplate = null },
            onOpenExisting = { existingId ->
                showAddV2 = false
                addPrefillTemplate = null
                editingInstanceId = existingId
            },
            onAdded = {
                showAddV2 = false
                addPrefillTemplate = null
                tick++
            },
        )
    }

    // 迁移重关联选择器
    relinkRow?.let { row ->
        val candidates = snapshot?.items.orEmpty()
        AlertDialog(
            onDismissRequest = { relinkRow = null },
            title = { Text("重关联旧项「${row.legacyId}」") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("选择要关联到的现有 MCP 实例：", fontSize = 12.5.sp, color = c.ink3)
                    candidates.forEach { cand ->
                        CardRow(
                            title = cand.name,
                            detail = "${cand.ownerLabel} · ${cand.transport}",
                            onClick = {
                                relinkRow = null
                                scope.launch {
                                    val params = mapOf(
                                        "legacyId" to row.legacyId.json,
                                        "decision" to "relink".json,
                                        "instanceId" to cand.id.json,
                                        "clientRequestId" to ManageClient.newClientRequestId().json,
                                    )
                                    if (client.run("mig-rel-${row.legacyId}", "已重关联到 ${cand.name}") { client.send("mcp.confirmMigration", params) }) tick++
                                }
                            },
                            trail = { Chevron() },
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { relinkRow = null }) { Text("取消") } },
        )
    }

    // Legacy MCP 详情弹层
    editingLegacyMcp?.let { mcp ->
        val envInputs = remember(mcp.id) { mutableMapOf<String, String>() }
        var envTick by remember(mcp.id) { mutableIntStateOf(0) }
        ModalBottomSheet(onDismissRequest = { editingLegacyMcp = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(mcp.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { editingLegacyMcp = null }) { Text("关闭", color = c.ink2) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietButton(onClick = {
                        scope.launch {
                            if (client.run("chk-${mcp.id}", "已完成连接检查") { client.send("mcp.check", mapOf("id" to mcp.id.json), 45.0) }) {
                                editingLegacyMcp = null
                                tick++
                            }
                        }
                    }) { Text("检查连接") }
                    if (client.canEdit) {
                        DangerTintButton(onClick = {
                            scope.launch {
                                if (client.run("rm-mcp-${mcp.id}", "已移除 MCP") { client.send("mcp.remove", mapOf("id" to mcp.id.json)) }) {
                                    editingLegacyMcp = null
                                    tick++
                                }
                            }
                        }, height = 34.dp) { Text("移除", fontSize = 13.sp) }
                    }
                }
                if (client.canEdit && !mcp.envKeys.isNullOrEmpty()) {
                    Text("密钥", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                    mcp.envKeys.forEach { key ->
                        val v = remember(envTick, key) { envInputs[key].orEmpty() }
                        OutlinedTextField(
                            value = v,
                            onValueChange = { envInputs[key] = it; envTick++ },
                            label = { Text(key) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    SolidPrimaryButton(onClick = {
                        scope.launch {
                            val envObj = envInputs.filterValues { it.isNotBlank() }.mapValues { it.value.json }
                            if (client.run("env-${mcp.id}", "已保存密钥") {
                                    client.send("mcp.update", mapOf("id" to mcp.id.json, "env" to JSONValue.Object(envObj)))
                                }
                            ) {
                                editingLegacyMcp = null
                                tick++
                            }
                        }
                    }, height = 42.dp, modifier = Modifier.fillMaxWidth()) { Text("保存密钥") }
                }
                mcp.lastCheck?.tools?.takeIf { it.isNotEmpty() }?.let { list ->
                    Text("工具 (${list.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                    list.take(20).forEach { t ->
                        Text("• ${t.name}" + t.description?.let { " — $it" }.orEmpty(), fontSize = 12.5.sp, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showAddLegacyMcp) {
        var config by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { showAddLegacyMcp = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("添加 MCP", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showAddLegacyMcp = false }) { Text("取消", color = c.ink2) }
                }
                OutlinedTextField(value = config, onValueChange = { config = it }, label = { Text("配置") }, placeholder = { Text("网址、npx 命令或 JSON 配置") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                QuietButton(onClick = { config = clipboard.getText()?.text.orEmpty() }) { Text("从剪贴板粘贴") }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SolidPrimaryButton(
                    enabled = config.isNotBlank() && client.busy == null,
                    onClick = {
                        scope.launch {
                            val ok = client.run("add-mcp", "已添加 MCP") {
                                client.send("mcp.add", buildMap { put("config", config.trim().json); if (name.isNotBlank()) put("name", name.trim().json) })
                            }
                            if (ok) { showAddLegacyMcp = false; tick++ }
                        }
                    },
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("添加") }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    readingSkill?.let { (title, content) ->
        ModalBottomSheet(onDismissRequest = { readingSkill = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { readingSkill = null }) { Text("完成", color = c.link) }
                }
                Text(content, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = c.ink, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.codeBlock).padding(12.dp))
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun McpV2DetailSheet(
    client: ManageClient,
    instance: McpV2InstanceView,
    agentIds: List<String>,
    agentNames: Map<String, String>,
    projects: List<ManagedProjects.Project>,
    onNavigate: (AppRoute) -> Unit,
    onOpenSync: () -> Unit,
    onDismiss: () -> Unit,
    onMutated: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val envDraft = remember(instance.id) { mutableMapOf<String, String>() }
    var envTick by remember(instance.id) { mutableIntStateOf(0) }
    var confirmRemove by remember { mutableStateOf(false) }

    var oauthBusy by remember(instance.id) { mutableStateOf(false) }
    var activeOAuthServer by remember(instance.id) { mutableStateOf<OAuthLoopbackServer?>(null) }
    var activeOAuthFlowId by remember(instance.id) { mutableStateOf<String?>(null) }
    var showCustomOAuth by remember(instance.id) { mutableStateOf(false) }
    var customClientId by remember(instance.id) { mutableStateOf("") }
    var customClientSecret by remember(instance.id) { mutableStateOf("") }
    var toolQuery by remember(instance.id) { mutableStateOf("") }

    DisposableEffect(instance.id) {
        onDispose {
            activeOAuthServer?.cancel()
            activeOAuthServer = null
        }
    }

    fun startOAuth(force: Boolean = false, clearCustomClient: Boolean = false) {
        if (oauthBusy || client.busy != null) return
        oauthBusy = true
        scope.launch {
            try {
                val ok = runMcpOAuthLoopbackFlow(
                    context = context,
                    client = client,
                    instanceId = instance.id,
                    expectedRevision = instance.policy.revision,
                    clientId = if (clearCustomClient) null else customClientId,
                    clientSecret = if (clearCustomClient) null else customClientSecret,
                    clearCustomClient = if (clearCustomClient) true else null,
                    force = if (force) true else null,
                    onServerReady = { server, fid ->
                        activeOAuthServer = server
                        activeOAuthFlowId = fid
                    },
                    onServerClosed = {
                        activeOAuthServer = null
                        activeOAuthFlowId = null
                    },
                )
                if (ok) {
                    customClientId = ""
                    customClientSecret = ""
                    client.model.showToast("checkmark.circle.fill", "已完成 ${instance.name} 的 OAuth 授权")
                    onMutated()
                }
            } catch (_: CancellationException) {
                // Cancelled by user or sheet closed
            } catch (e: Exception) {
                client.model.showToast("exclamationmark.triangle.fill", ManageClient.explain(e), isError = true)
            } finally {
                oauthBusy = false
            }
        }
    }

    fun openExternalUrl(raw: String) {
        val url = raw.trim()
        if (!url.startsWith("https://")) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            client.model.showToast("exclamationmark.triangle.fill", "无法打开浏览器链接", isError = true)
        }
    }

    fun patchPolicy(patch: Map<String, JSONValue>, doneMsg: String? = null) {
        scope.launch {
            val params = mapOf(
                "instanceId" to instance.id.json,
                "patch" to JSONValue.Object(patch),
                "expectedRevision" to JSONValue.Number(instance.policy.revision),
                "clientRequestId" to ManageClient.newClientRequestId().json,
            )
            if (client.run("pol-${instance.id}", doneMsg) { client.send("mcp.updatePolicy", params) }) {
                onMutated()
            }
        }
    }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(instance.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    val meta = listOfNotNull(instance.ownerLabel, instance.transport, instance.displayTarget).joinToString(" · ")
                    Text(meta, fontSize = 12.sp, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }

            val (hText, hTone) = instance.healthBadge()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusChip(hText, tone = chipTone(hTone))
                if (instance.policy.hidden) StatusChip("已隐藏", tone = StatusChipTone.Neutral, icon = Icons.Rounded.VisibilityOff)
            }
            instance.health.error?.takeIf { it.isNotBlank() }?.let { errMsg ->
                Text(errMsg, fontSize = 12.sp, color = c.danger)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            ) {
                if (instance.actions.canCheck) {
                    QuietButton(enabled = client.busy == null, onClick = {
                        scope.launch {
                            if (client.run("chk-${instance.id}", "已完成连接检查") {
                                    client.send(
                                        "mcp.check",
                                        mapOf(
                                            "instanceId" to instance.id.json,
                                            "clientRequestId" to ManageClient.newClientRequestId().json,
                                        ),
                                        65.0,
                                    )
                                }
                            ) onMutated()
                        }
                    }) { Text("检查连接") }
                }
                if (client.canEdit && instance.transport != "builtin") {
                    QuietButton(enabled = client.busy == null, onClick = onOpenSync) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("跨机同步", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                val docsUrl = instance.docsUrl?.trim()?.takeIf { it.startsWith("https://") }
                if (docsUrl != null) {
                    QuietButton(onClick = { openExternalUrl(docsUrl) }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text("官方文档", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                if (client.canEdit && instance.actions.canForget) {
                    QuietButton(enabled = client.busy == null, onClick = {
                        scope.launch {
                            val method = if (instance.policy.hidden) "mcp.unhide" else "mcp.forget"
                            val doneMsg = if (instance.policy.hidden) "已恢复显示" else "已从工作台隐藏（不改原文件）"
                            val params = mapOf(
                                "instanceId" to instance.id.json,
                                "expectedRevision" to JSONValue.Number(instance.policy.revision),
                                "clientRequestId" to ManageClient.newClientRequestId().json,
                            )
                            if (client.run("vis-${instance.id}", doneMsg) { client.send(method, params) }) {
                                if (!instance.policy.hidden) onDismiss()
                                onMutated()
                            }
                        }
                    }) { Text(if (instance.policy.hidden) "恢复显示" else "仅隐藏") }
                }
                if (instance.actions.canManageApp) {
                    QuietButton(onClick = {
                        onDismiss()
                        val pid = instance.pluginId
                        if (!pid.isNullOrBlank()) onNavigate(AppRoute.PluginApp(client.hostId, pid, instance.name))
                        else onNavigate(AppRoute.Manage(client.hostId, ManagePage.market))
                    }) { Text("管理应用") }
                }
                if (client.canEdit && instance.actions.canRemove) {
                    DangerTintButton(
                        enabled = client.busy == null,
                        onClick = { confirmRemove = true },
                        height = 34.dp,
                    ) { Text("删除", fontSize = 13.sp) }
                }
            }

            // OAuth 2.1 授权卡片
            val showOAuthCard = instance.id != "google" && (
                instance.actions.canOAuth ||
                    instance.authMode == "oauth" ||
                    instance.oauth?.supported == true
                )
            if (showOAuthCard) {
                val oauth = instance.oauth
                val rawState = oauth?.state ?: "none"
                val isAuthorized = rawState in setOf("connected", "authorized")
                val isSigningIn = oauthBusy || rawState == "signing_in"
                val (oaLabel, oaTone) = when {
                    isSigningIn -> "授权中…" to StatusChipTone.Neutral
                    rawState == "refreshing" -> "刷新授权中" to StatusChipTone.Neutral
                    isAuthorized -> "已授权" to StatusChipTone.Good
                    rawState == "expired" -> "授权已过期" to StatusChipTone.Attention
                    else -> "未授权" to StatusChipTone.Attention
                }
                CardSection(title = "OAuth 2.1 授权") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            StatusChip(oaLabel, tone = oaTone)
                            if (oauth?.hasCustomClient == true) {
                                StatusChip("自定义 Client", tone = StatusChipTone.Neutral)
                            }
                            Spacer(Modifier.weight(1f))
                            oauth?.expiresAt?.takeIf { it.isNotBlank() }?.let { exp ->
                                Text("有效至 ${exp.take(10)}", fontSize = 11.5.sp, color = c.ink3)
                            }
                        }

                        if (client.canEdit) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            ) {
                                if (isSigningIn) {
                                    QuietButton(onClick = {
                                        val fid = activeOAuthFlowId ?: oauth?.flowId
                                        activeOAuthServer?.cancel()
                                        if (!fid.isNullOrBlank()) {
                                            scope.launch {
                                                if (client.run("oa-cancel-${instance.id}", "已取消授权") {
                                                        client.cancelMcpOAuth(instance.id, fid)
                                                    }
                                                ) onMutated()
                                            }
                                        }
                                    }) { Text("取消授权") }
                                } else {
                                    PillButton(
                                        text = if (isAuthorized || rawState == "expired") "重新授权" else "连接并授权",
                                        solid = !isAuthorized,
                                        enabled = client.busy == null,
                                        onClick = { startOAuth(force = isAuthorized || rawState == "expired") },
                                    )
                                    if (isAuthorized || rawState == "expired") {
                                        DangerTintButton(
                                            enabled = client.busy == null,
                                            height = 34.dp,
                                            onClick = {
                                                scope.launch {
                                                    if (client.run("oa-out-${instance.id}", "已断开 OAuth 授权") {
                                                            client.signOutMcpOAuth(instance.id, instance.policy.revision)
                                                        }
                                                    ) onMutated()
                                                }
                                            },
                                        ) { Text("断开授权", fontSize = 13.sp) }
                                    }
                                }
                            }

                            // 折叠式自定义 Client ID / Secret
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showCustomOAuth = !showCustomOAuth }
                                    .padding(vertical = 4.dp),
                            ) {
                                Text(
                                    "自定义 Client ID / Secret（可选）",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = c.ink2,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = if (showCustomOAuth) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = c.ink3,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (showCustomOAuth) {
                                OutlinedTextField(
                                    value = customClientId,
                                    onValueChange = { customClientId = it },
                                    label = { Text("Client ID") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = customClientSecret,
                                    onValueChange = { customClientSecret = it },
                                    label = { Text("Client Secret（可选）") },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (oauth?.hasCustomClient == true) {
                                    QuietButton(
                                        enabled = !oauthBusy && client.busy == null,
                                        onClick = { startOAuth(force = true, clearCustomClient = true) },
                                    ) { Text("清除自定义 Client 并重新授权", fontSize = 12.sp) }
                                }
                            }
                        }
                    }
                }
            }

            if (client.canEdit && instance.actions.canEditPolicy) {
                CardSection(title = "运行模式") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                        val modes = buildList {
                            if (instance.owner == "agent") add("follow_native" to "跟随原生")
                            add("managed" to "统一托管")
                            add("disabled" to "停用")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            modes.forEach { (mKey, mLabel) ->
                                PillButton(
                                    text = mLabel,
                                    solid = instance.policy.mode == mKey,
                                    enabled = client.busy == null,
                                    onClick = { patchPolicy(mapOf("mode" to mKey.json)) },
                                )
                            }
                        }
                        if (instance.owner == "agent" && instance.actions.canShare) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("共享给其他 Agent", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                    Text("保持原配置只读，经由 McpHub 安全透传给其他智能体。", fontSize = 11.5.sp, color = c.ink3)
                                }
                                Switch(
                                    checked = instance.policy.shareWithOtherAgents,
                                    enabled = client.busy == null,
                                    onCheckedChange = { on ->
                                        scope.launch {
                                            val params = mapOf(
                                                "instanceId" to instance.id.json,
                                                "shareWithOtherAgents" to JSONValue.Bool(on),
                                                "expectedRevision" to JSONValue.Number(instance.policy.revision),
                                                "clientRequestId" to ManageClient.newClientRequestId().json,
                                            )
                                            if (client.run("sh-${instance.id}", if (on) "已开启跨 Agent 共享" else "已停止跨 Agent 共享") {
                                                    client.send("mcp.setShare", params)
                                                }
                                            ) onMutated()
                                        }
                                    },
                                )
                            }
                        }
                        if (instance.sources.size > 1) {
                            Text("优先配置来源", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                instance.sources.forEach { src ->
                                    val selected = (instance.policy.preferredSourceId ?: instance.sources.first().id) == src.id
                                    PillButton(
                                        text = src.label,
                                        solid = selected,
                                        enabled = client.busy == null,
                                        onClick = { patchPolicy(mapOf("preferredSourceId" to src.id.json)) },
                                    )
                                }
                            }
                        }
                    }
                }

                CardSection(title = "智能体范围 · ${instance.policy.agents.summary("agent")}") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(
                                text = "全部",
                                solid = instance.policy.agents.mode == "all",
                                enabled = client.busy == null,
                                onClick = { patchPolicy(mapOf("agents" to McpV2Scope.all.toJsonValue())) },
                            )
                            PillButton(
                                text = "禁止全部",
                                solid = instance.policy.agents.mode == "none",
                                enabled = client.busy == null,
                                onClick = { patchPolicy(mapOf("agents" to McpV2Scope.none.toJsonValue())) },
                            )
                        }
                        if (agentIds.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                agentIds.forEach { aid ->
                                    val inc = instance.policy.agents.includes(aid)
                                    PillButton(
                                        text = agentNames[aid] ?: aid,
                                        solid = inc,
                                        enabled = client.busy == null,
                                        onClick = {
                                            val next = instance.policy.agents.toggling(aid, agentIds)
                                            patchPolicy(mapOf("agents" to next.toJsonValue()))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                CardSection(title = "项目范围 · ${instance.policy.projects.summary("project")}") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(
                                text = "全部项目",
                                solid = instance.policy.projects.mode == "all",
                                enabled = client.busy == null,
                                onClick = { patchPolicy(mapOf("projects" to McpV2Scope.all.toJsonValue())) },
                            )
                            PillButton(
                                text = "禁止全部",
                                solid = instance.policy.projects.mode == "none",
                                enabled = client.busy == null,
                                onClick = { patchPolicy(mapOf("projects" to McpV2Scope.none.toJsonValue())) },
                            )
                        }
                        if (projects.isNotEmpty()) {
                            val allPids = projects.map { it.id }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                projects.forEach { proj ->
                                    val inc = instance.policy.projects.includes(proj.id)
                                    PillButton(
                                        text = proj.name,
                                        solid = inc,
                                        enabled = client.busy == null,
                                        onClick = {
                                            val next = instance.policy.projects.toggling(proj.id, allPids)
                                            patchPolicy(mapOf("projects" to next.toJsonValue()))
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (instance.policy.mode == "managed" || instance.policy.shareWithOtherAgents) {
                    CardSection(title = "进程隔离") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                            listOf("session" to "按会话（默认）", "project" to "按项目", "shared" to "全局复用").forEach { (k, label) ->
                                PillButton(
                                    text = label,
                                    solid = instance.policy.isolation == k,
                                    enabled = client.busy == null,
                                    onClick = { patchPolicy(mapOf("isolation" to k.json)) },
                                )
                            }
                        }
                    }
                }
            }

            if (client.canEdit && instance.actions.canEditCredentials) {
                val secretKeys = (instance.credentials.envKeys + instance.credentials.missingKeys).distinct()
                if (secretKeys.isNotEmpty()) {
                    CardSection(title = "凭据密钥（仅写入 hsocial）") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                            secretKeys.forEach { key ->
                                val cur = remember(envTick, key) { envDraft[key].orEmpty() }
                                OutlinedTextField(
                                    value = cur,
                                    onValueChange = { envDraft[key] = it; envTick++ },
                                    label = { Text(if (key in instance.credentials.missingKeys) "$key（必填）" else key) },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            SolidPrimaryButton(
                                enabled = client.busy == null && envDraft.values.any { it.isNotBlank() },
                                onClick = {
                                    scope.launch {
                                        val entries = envDraft.entries.filter { it.value.isNotBlank() }
                                        if (client.run("sec-${instance.id}", "已安全保存密钥") {
                                                var currentRev = instance.policy.revision
                                                for ((k, v) in entries) {
                                                    val updated = client.call<McpV2InstanceView>(
                                                        "mcp.setSecret",
                                                        mapOf(
                                                            "instanceId" to instance.id.json,
                                                            "key" to k.json,
                                                            "value" to v.json,
                                                            "target" to "env".json,
                                                            "expectedRevision" to JSONValue.Number(currentRev),
                                                            "clientRequestId" to ManageClient.newClientRequestId().json,
                                                        ),
                                                    )
                                                    currentRev = updated.policy.revision
                                                }
                                            }
                                        ) {
                                            envDraft.clear()
                                            envTick++
                                            onMutated()
                                        }
                                    }
                                },
                                height = 42.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("保存密钥") }
                        }
                    }
                }
            }

            if (instance.health.tools.isNotEmpty()) {
                val hasExternalBinding = instance.bindings.any { it.mode == "native" }
                val qTool = toolQuery.trim().lowercase(Locale.ROOT)
                val filteredTools = if (qTool.isEmpty()) instance.health.tools else instance.health.tools.filter { t ->
                    t.name.lowercase(Locale.ROOT).contains(qTool) ||
                        t.description.orEmpty().lowercase(Locale.ROOT).contains(qTool)
                }
                val titleText = if (qTool.isNotEmpty()) {
                    "工具权限 (${filteredTools.size}/${instance.health.tools.size})"
                } else {
                    "工具权限 (${instance.health.tools.size})"
                }
                CardSection(
                    title = titleText,
                    note = if (hasExternalBinding) "工具禁用仅对经由 hsocial McpHub 托管的会话强制生效；原生直连的 Agent 仍按自身配置运行。" else null,
                ) {
                    if (instance.health.tools.size > 6) {
                        Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            OutlinedTextField(
                                value = toolQuery,
                                onValueChange = { toolQuery = it },
                                placeholder = { Text("搜索工具名称或描述…", fontSize = 13.sp) },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                trailingIcon = if (toolQuery.isNotEmpty()) ({
                                    IconButton(onClick = { toolQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "清除", modifier = Modifier.size(16.dp))
                                    }
                                }) else null,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        RowDivider(inset = 16.dp)
                    }
                    if (filteredTools.isEmpty()) {
                        Text("没有匹配的工具", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                    } else {
                        filteredTools.take(80).forEachIndexed { idx, tool ->
                            if (idx > 0) RowDivider(inset = 16.dp)
                            val isDisabled = tool.name in instance.policy.disabledTools
                            CardRow(
                                title = tool.name,
                                detail = tool.description,
                                trail = {
                                    if (client.canEdit && instance.actions.canEditPolicy) {
                                        Switch(
                                            checked = !isDisabled,
                                            enabled = client.busy == null,
                                            onCheckedChange = { enabled ->
                                                val next = if (enabled) instance.policy.disabledTools.filterNot { it == tool.name }
                                                else (instance.policy.disabledTools + tool.name).distinct()
                                                patchPolicy(mapOf("disabledTools" to JSONValue.Array(next.map { it.json })))
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("删除 ${instance.name}？") },
            text = { Text("仅删除 hsocial 自己保存的 MCP 配置，不会修改任何外部 Agent 的配置文件。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    scope.launch {
                        val params = mapOf(
                            "instanceId" to instance.id.json,
                            "expectedRevision" to JSONValue.Number(instance.policy.revision),
                            "clientRequestId" to ManageClient.newClientRequestId().json,
                        )
                        if (client.run("rm-${instance.id}", "已删除 ${instance.name}") { client.send("mcp.remove", params) }) {
                            onDismiss()
                            onMutated()
                        }
                    }
                }) { Text("确认删除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMcpV2Sheet(
    client: ManageClient,
    prefillTemplate: McpV2Template?,
    onDismiss: () -> Unit,
    onOpenExisting: (String) -> Unit,
    onAdded: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var rawInput by remember(prefillTemplate?.id) { mutableStateOf("") }
    var name by remember(prefillTemplate?.id) { mutableStateOf(prefillTemplate?.name.orEmpty()) }
    val envInputs = remember(prefillTemplate?.id) { mutableMapOf<String, String>() }
    var envTick by remember(prefillTemplate?.id) { mutableIntStateOf(0) }
    var preview by remember(prefillTemplate?.id) { mutableStateOf<McpV2Preview?>(null) }
    var previewError by remember(prefillTemplate?.id) { mutableStateOf<String?>(null) }
    var previewLoading by remember(prefillTemplate?.id) { mutableStateOf(false) }

    fun buildPayload(forAdd: Boolean, forceNew: Boolean = false): Map<String, JSONValue> = buildMap {
        if (prefillTemplate != null) {
            put("catalogId", prefillTemplate.id.json)
        } else if (rawInput.isNotBlank()) {
            put("rawInput", rawInput.trim().json)
        }
        if (name.isNotBlank()) put("name", name.trim().json)
        val envObj = envInputs.filterValues { it.isNotBlank() }.mapValues { it.value.json }
        if (envObj.isNotEmpty()) put("env", JSONValue.Object(envObj))
        if (forAdd) {
            put("confirm", JSONValue.Bool(true))
            if (forceNew) put("forceNew", JSONValue.Bool(true))
            put("clientRequestId", ManageClient.newClientRequestId().json)
        }
    }

    suspend fun runPreview() {
        previewLoading = true
        previewError = null
        try {
            preview = client.call<McpV2Preview>("mcp.previewAdd", buildPayload(forAdd = false))
        } catch (e: Exception) {
            previewError = ManageClient.explain(e)
            preview = null
        } finally {
            previewLoading = false
        }
    }

    LaunchedEffect(prefillTemplate?.id) {
        if (prefillTemplate != null) runPreview()
    }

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
                Text(
                    prefillTemplate?.let { "快捷接入 ${it.name}" } ?: "新增 MCP 服务",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = c.ink,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
            }

            if (prefillTemplate == null) {
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it; preview = null },
                    label = { Text("配置（URL / npx 命令 / JSON）") },
                    placeholder = { Text("https://... 或 npx -y ... 或 JSON") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuietButton(onClick = { rawInput = clipboard.getText()?.text.orEmpty(); preview = null }) { Text("从剪贴板粘贴") }
                    QuietButton(
                        enabled = rawInput.isNotBlank() && !previewLoading,
                        onClick = { scope.launch { runPreview() } },
                    ) { Text(if (previewLoading) "检测中…" else "先解析去重") }
                }
            } else {
                prefillTemplate.description?.let { Text(it, fontSize = 12.5.sp, color = c.ink3) }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("名称（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            val requiredKeys = (prefillTemplate?.requiredEnvKeys.orEmpty() + preview?.parsed?.credentials?.missingKeys.orEmpty()).distinct()
            if (requiredKeys.isNotEmpty()) {
                Text("所需密钥（仅写入 hsocial）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                requiredKeys.forEach { key ->
                    val cur = remember(envTick, key) { envInputs[key].orEmpty() }
                    OutlinedTextField(
                        value = cur,
                        onValueChange = { envInputs[key] = it; envTick++ },
                        label = { Text(key) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            previewError?.let { Text(it, fontSize = 12.5.sp, color = c.danger) }

            preview?.let { p ->
                CardSection(title = "解析预览 · ${p.parsed.transport}") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Text(p.parsed.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        p.parsed.displayTarget?.let { Text(it, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink3) }
                        p.warnings.forEach { w ->
                            val label = when (w) {
                                "needs_config" -> "缺少必填密钥或环境变量"
                                "missing_dependency" -> "本地可执行程序或脚本路径不存在"
                                else -> w
                            }
                            Text("注意：$label", fontSize = 12.sp, color = c.attentionText)
                        }
                        if (p.existingInstances.isNotEmpty()) {
                            Text(
                                "电脑上已存在同源 MCP，推荐直接管理或共享，无需重复添加：",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = c.attentionText,
                            )
                            p.existingInstances.forEach { ex ->
                                CardRow(
                                    title = ex.name,
                                    detail = "${ex.ownerLabel} · ${ex.usageSummary}",
                                    trail = {
                                        PillButton(text = "去管理 / 共享", solid = true, onClick = { onOpenExisting(ex.id) })
                                    },
                                )
                            }
                        }
                    }
                }
            }

            SolidPrimaryButton(
                enabled = client.busy == null && !previewLoading && (prefillTemplate != null || rawInput.isNotBlank()),
                onClick = {
                    scope.launch {
                        if (preview == null) {
                            runPreview()
                            if (preview == null || preview?.existingInstances?.isNotEmpty() == true) return@launch
                        }
                        val hasExisting = preview?.existingInstances?.isNotEmpty() == true
                        val ok = client.run("add-mcp-v2", "已添加 MCP") {
                            client.send("mcp.add", buildPayload(forAdd = true, forceNew = hasExisting))
                        }
                        if (ok) onAdded()
                    }
                },
                height = 46.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        preview == null -> "解析并检查重复"
                        preview?.existingInstances?.isNotEmpty() == true -> "仍要单独添加副本"
                        else -> "确认添加到 hsocial"
                    }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// MARK: - 4. MarketPage (纯自营市场：工作台应用 + 平台插件)

@Composable
private fun MarketPage(client: ManageClient, onNavigate: (AppRoute) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var market by remember { mutableStateOf<ManagedMarket?>(null) }
    var installedApps by remember { mutableStateOf<List<WorkspaceAppDescriptor>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) } // 0=全部 1=工作台 2=平台
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var uninstallTarget by remember { mutableStateOf<ManagedMarket.Item?>(null) }

    LaunchedEffect(client.hostId, tick) {
        loading = true
        error = null
        try {
            market = client.call<ManagedMarket>("marketplace.status")
            installedApps = runCatching { client.call<WorkspaceAppsListResponse>("workspaceApps.list").apps }.getOrDefault(emptyList())
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && market == null, error = error.takeIf { market == null }, onRetry = { tick++ }) {
        val mk = market ?: return@ManageLoadedBox
        val q = query.trim().lowercase(Locale.ROOT)
        val descriptorById = remember(installedApps) { installedApps.associateBy { it.id } }
        val workspaceApps = mk.workspaceApps.filter { q.isEmpty() || it.name.lowercase(Locale.ROOT).contains(q) || it.description.orEmpty().lowercase(Locale.ROOT).contains(q) || it.id.lowercase(Locale.ROOT).contains(q) }
        val platforms = mk.platforms.filter { q.isEmpty() || it.name.lowercase(Locale.ROOT).contains(q) || it.description.orEmpty().lowercase(Locale.ROOT).contains(q) }
        val allUpdatable = (mk.platforms + mk.workspaceApps).filter { it.updateAvailable == true && it.installed == true }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }
            item {
                CardSection {
                    CardRow(
                        title = "第三方 MCP 已迁至「MCP 与技能」",
                        detail = "直接只读发现电脑上已装 MCP，按 Agent/项目共享与管控，无需在市场重复安装。",
                        onClick = { onNavigate(AppRoute.Manage(client.hostId, ManagePage.tools)) },
                        trail = { PillButton(text = "去管理", solid = false, onClick = { onNavigate(AppRoute.Manage(client.hostId, ManagePage.tools)) }) },
                    )
                }
            }
            item {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("搜索自营应用与平台插件") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            item {
                FilterTabs(selection = filter, items = listOf(0 to "全部", 1 to "工作台", 2 to "平台"), onSelect = { filter = it }, horizontalPadding = 0.dp)
            }
            item {
                CardSection {
                    CardRow(
                        title = "自动更新官方插件",
                        trail = {
                            Switch(
                                checked = mk.autoUpdatePlugins == true,
                                enabled = client.canEdit,
                                onCheckedChange = { on ->
                                    scope.launch {
                                        if (client.run("mk-auto") { client.send("marketplace.setAutoUpdate", mapOf("enabled" to JSONValue.Bool(on))) }) tick++
                                    }
                                },
                            )
                        },
                    )
                    if (client.canEdit) {
                        RowDivider(inset = 16.dp)
                        CardRow(
                            title = "刷新市场目录",
                            detail = mk.registryName,
                            onClick = if (client.busy == null) ({
                                scope.launch {
                                    client.run("mk-refresh", "已刷新市场") {
                                        market = client.call<ManagedMarket>("marketplace.refresh", timeout = 45.0)
                                    }
                                }
                            }) else null,
                            trail = { Icon(Icons.Rounded.Refresh, contentDescription = "刷新市场", tint = c.link, modifier = Modifier.size(18.dp)) },
                        )
                    }
                    val updCount = mk.updatablePluginCount ?: allUpdatable.size
                    if (updCount > 0 && client.canEdit) {
                        RowDivider(inset = 16.dp)
                        CardRow(
                            title = "发现 $updCount 个插件更新",
                            trail = {
                                PillButton(text = "全部更新", solid = true, onClick = {
                                    scope.launch {
                                        if (client.run("upd-all", "已完成全部更新") {
                                                allUpdatable.forEach { p ->
                                                    client.send("marketplace.update", mapOf("id" to p.id.json), 60.0)
                                                }
                                            }
                                        ) tick++
                                    }
                                })
                            },
                        )
                    }
                }
            }

            if ((filter == 0 || filter == 1) && workspaceApps.isNotEmpty()) {
                item {
                    CardSection(title = "工作台插件 (${workspaceApps.size})") {
                        workspaceApps.forEachIndexed { idx, item ->
                            if (idx > 0) RowDivider(inset = 74.dp)
                            val desc = descriptorById[item.id]
                            val isEnabled = desc?.enabled ?: (item.enabled == true)
                            val isInstalled = item.installed == true || desc != null
                            val canOpen = (desc?.enabled == true && desc.hasUI) || (isInstalled && isEnabled && item.hasUI)
                            CardRow(
                                title = item.name,
                                detail = item.description,
                                lead = {
                                    RemoteMarketIcon(url = item.safeIconUrl, size = 48.dp) {
                                        BrandTile(item.id, item.name, size = 48.dp)
                                    }
                                },
                                trail = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (canOpen) {
                                            PillButton(text = "打开", solid = false, onClick = {
                                                onNavigate(AppRoute.PluginApp(client.hostId, item.id, desc?.displayName ?: item.name))
                                            })
                                        }
                                        when {
                                            item.updateAvailable == true && client.canEdit -> PillButton(text = "更新", solid = true, onClick = {
                                                scope.launch { if (client.run("u-${item.id}", "已更新 ${item.name}") { client.send("marketplace.update", mapOf("id" to item.id.json), 60.0) }) tick++ }
                                            })
                                            !isInstalled && client.canEdit -> PillButton(text = "安装", solid = true, onClick = {
                                                scope.launch { if (client.run("i-${item.id}", "已安装 ${item.name}") { client.send("marketplace.install", mapOf("id" to item.id.json), 60.0) }) tick++ }
                                            })
                                            isInstalled && client.canEdit -> {
                                                var appMenu by remember(item.id) { mutableStateOf(false) }
                                                Box {
                                                    IconButton(onClick = { appMenu = true }, modifier = Modifier.size(32.dp)) {
                                                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "操作", tint = c.ink3, modifier = Modifier.size(18.dp))
                                                    }
                                                    DropdownMenu(expanded = appMenu, onDismissRequest = { appMenu = false }) {
                                                        DropdownMenuItem(
                                                            text = { Text(if (isEnabled) "停用插件" else "启用插件") },
                                                            onClick = {
                                                                appMenu = false
                                                                scope.launch {
                                                                    if (client.run("wtog-${item.id}", if (isEnabled) "已停用 ${item.name}" else "已启用 ${item.name}") {
                                                                            client.send("workspaceApps.setEnabled", mapOf("pluginId" to item.id.json, "enabled" to JSONValue.Bool(!isEnabled)))
                                                                        }
                                                                    ) tick++
                                                                }
                                                            },
                                                        )
                                                        DropdownMenuItem(
                                                            text = { Text("卸载插件", color = c.danger) },
                                                            onClick = {
                                                                appMenu = false
                                                                uninstallTarget = item
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                            isInstalled && !canOpen -> StatusChip(if (isEnabled) "已启用" else "已停用", tone = if (isEnabled) StatusChipTone.Good else StatusChipTone.Neutral)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }

            if ((filter == 0 || filter == 2) && platforms.isNotEmpty()) {
                item {
                    CardSection(title = "平台插件 (${platforms.size})") {
                        platforms.forEachIndexed { idx, item ->
                            if (idx > 0) RowDivider(inset = 74.dp)
                            CardRow(
                                title = item.name,
                                detail = item.description,
                                lead = {
                                    RemoteMarketIcon(url = item.safeIconUrl, size = 48.dp) {
                                        BrandTile(item.id, item.name, size = 48.dp)
                                    }
                                },
                                trail = {
                                    when {
                                        item.builtin == true -> StatusChip("内置", tone = StatusChipTone.Neutral)
                                        item.updateAvailable == true && client.canEdit -> PillButton(text = "更新", solid = true, onClick = {
                                            scope.launch { if (client.run("u-${item.id}", "已更新 ${item.name}") { client.send("marketplace.update", mapOf("id" to item.id.json), 60.0) }) tick++ }
                                        })
                                        item.installed != true && client.canEdit -> PillButton(text = "安装", solid = true, onClick = {
                                            scope.launch { if (client.run("i-${item.id}", "已安装 ${item.name}") { client.send("marketplace.install", mapOf("id" to item.id.json), 60.0) }) tick++ }
                                        })
                                        item.installed == true && client.canEdit -> {
                                            var pluginMenu by remember(item.id) { mutableStateOf(false) }
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                StatusChip(if (item.enabled == true) "已启用" else "已停用", tone = if (item.enabled == true) StatusChipTone.Good else StatusChipTone.Neutral)
                                                Box {
                                                    IconButton(onClick = { pluginMenu = true }, modifier = Modifier.size(32.dp)) {
                                                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "操作", tint = c.ink3, modifier = Modifier.size(18.dp))
                                                    }
                                                    DropdownMenu(expanded = pluginMenu, onDismissRequest = { pluginMenu = false }) {
                                                        DropdownMenuItem(
                                                            text = { Text(if (item.enabled == true) "停用插件" else "启用插件") },
                                                            onClick = {
                                                                pluginMenu = false
                                                                scope.launch {
                                                                    if (client.run("tog-${item.id}", "已更新") {
                                                                            client.send("marketplace.togglePlatform", mapOf("id" to item.id.json, "enabled" to JSONValue.Bool(item.enabled != true)))
                                                                        }
                                                                    ) tick++
                                                                }
                                                            },
                                                        )
                                                        DropdownMenuItem(
                                                            text = { Text("卸载插件", color = c.danger) },
                                                            onClick = {
                                                                pluginMenu = false
                                                                uninstallTarget = item
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        item.installed == true -> StatusChip(if (item.enabled == true) "已启用" else "已停用", tone = if (item.enabled == true) StatusChipTone.Good else StatusChipTone.Neutral)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    uninstallTarget?.let { targetPlugin ->
        AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            title = { Text("卸载 ${targetPlugin.name}？") },
            text = { Text("卸载后将移除该平台插件，可随时从市场重新安装。") },
            confirmButton = {
                TextButton(onClick = {
                    uninstallTarget = null
                    scope.launch {
                        if (client.run("uninst-${targetPlugin.id}", "已卸载 ${targetPlugin.name}") {
                                client.send("marketplace.uninstall", mapOf("id" to targetPlugin.id.json), 60.0)
                            }
                        ) tick++
                    }
                }) { Text("卸载", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { uninstallTarget = null }) { Text("取消") } },
        )
    }
}

// MARK: - 5. AccountsPage

@Composable
private fun AccountsPage(client: ManageClient, onNavigate: (AppRoute) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<ManagedAccounts?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var editingAccount by remember { mutableStateOf<ManagedAccounts.Account?>(null) }
    var accountLabelDraft by remember { mutableStateOf("") }
    val pendingLogin: LoginWindow? = ManageClient.loginWindows[client.hostId]

    LaunchedEffect(client.hostId, tick) {
        loading = true
        error = null
        try {
            data = client.call<ManagedAccounts>("auth.overview")
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && data == null, error = error.takeIf { data == null }, onRetry = { tick++ }) {
        val overview = data ?: return@ManageLoadedBox
        val allAccounts = overview.platforms.flatMap { it.accounts }
        val healthy = allAccounts.count { it.status == "healthy" }
        val attention = allAccounts.count { it.status in setOf("warning", "expired") }

        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }
            item {
                Row(modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp)) {
                    ManageStat("${allAccounts.size}", "已登录账号", Modifier.weight(1f))
                    ManageStat("$healthy", "状态正常", Modifier.weight(1f))
                    ManageStat("$attention", "需要处理", Modifier.weight(1f), highlight = attention > 0)
                }
            }
            if (pendingLogin != null && client.canEdit) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp)) {
                        Text("正在登录 ${pendingLogin.platform}", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SolidPrimaryButton(onClick = {
                                scope.launch {
                                    if (client.run("cap", "已保存登录账号") {
                                            client.send("browser.captureOneClick", mapOf("platform" to pendingLogin.platform.json, "sessionId" to pendingLogin.sessionId.json))
                                        }
                                    ) tick++
                                }
                            }, height = 38.dp) { Text("我已登录，保存账号", fontSize = 12.5.sp) }
                            QuietButton(onClick = { onNavigate(AppRoute.RemoteScreen(client.hostId)) }) { Text("遥控登录窗口", fontSize = 12.5.sp) }
                            QuietButton(onClick = {
                                scope.launch { client.run("cls") { client.send("browser.close", mapOf("sessionId" to pendingLogin.sessionId.json)) } }
                            }) { Text("取消", fontSize = 12.5.sp) }
                        }
                    }
                }
            }

            overview.platforms.forEach { plat ->
                item(key = plat.id) {
                    var addMenu by remember { mutableStateOf(false) }
                    CardSection(
                        title = plat.name,
                        trailing = {
                            if (client.canEdit && client.target?.headless != true) {
                                Box {
                                    Text("添加", fontSize = 13.5.sp, color = c.link, modifier = Modifier.clickable { addMenu = true })
                                    DropdownMenu(expanded = addMenu, onDismissRequest = { addMenu = false }) {
                                        if (plat.supportsChromeCapture != false) {
                                            DropdownMenuItem(text = { Text("从电脑的 Chrome 同步登录") }, onClick = {
                                                addMenu = false
                                                scope.launch {
                                                    if (client.run("sync-${plat.id}", "已同步登录") { client.send("browser.captureOneClick", mapOf("platform" to plat.platformId.json)) }) tick++
                                                }
                                            })
                                        }
                                        DropdownMenuItem(text = { Text("在电脑上打开登录窗口") }, onClick = {
                                            addMenu = false
                                            scope.launch {
                                                client.run("launch-${plat.id}") { client.call<LoginWindow>("browser.launchSubAccount", mapOf("platform" to plat.platformId.json)) }
                                            }
                                        })
                                    }
                                }
                            }
                        },
                    ) {
                        if (plat.accounts.isEmpty()) {
                            Text("暂未登录账号", fontSize = 13.sp, color = c.ink3, modifier = Modifier.padding(14.dp))
                        } else {
                            plat.accounts.forEachIndexed { idx, acc ->
                                if (idx > 0) RowDivider(inset = 64.dp)
                                var rowMenu by remember { mutableStateOf(false) }
                                CardRow(
                                    title = acc.display,
                                    detail = acc.statusText + if (acc.current == true) " · 当前账号" else "",
                                    lead = { BrandTile(plat.platformId, plat.name, size = 36.dp) },
                                    trail = {
                                        Box {
                                            IconButton(onClick = { rowMenu = true }) { Icon(Icons.Rounded.MoreHoriz, null, tint = c.ink3) }
                                            DropdownMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                                                DropdownMenuItem(text = { Text("用它开始对话") }, onClick = {
                                                    rowMenu = false
                                                    onNavigate(AppRoute.NewSession(client.hostId, null, null, "使用 ${plat.name} 账号「${acc.display}」复盘近期数据"))
                                                })
                                                DropdownMenuItem(text = { Text("检查登录") }, onClick = {
                                                    rowMenu = false
                                                    scope.launch { if (client.run("st-${acc.id}", "已完成状态检查") { client.send("auth.status", mapOf("platform" to acc.platform.json, "account" to acc.account.json)) }) tick++ }
                                                })
                                                if (client.canEdit) {
                                                    DropdownMenuItem(text = { Text("修改备注") }, onClick = {
                                                        rowMenu = false
                                                        accountLabelDraft = acc.label.orEmpty()
                                                        editingAccount = acc
                                                    })
                                                }
                                                if (client.canEdit && acc.current != true) {
                                                    DropdownMenuItem(text = { Text("设为当前账号") }, onClick = {
                                                        rowMenu = false
                                                        scope.launch { if (client.run("use-${acc.id}", "已切换当前账号") { client.send("auth.use", mapOf("platform" to acc.platform.json, "account" to acc.account.json)) }) tick++ }
                                                    })
                                                }
                                                if (client.canEdit) {
                                                    DropdownMenuItem(text = { Text("退出登录", color = c.danger) }, onClick = {
                                                        rowMenu = false
                                                        scope.launch { if (client.run("out-${acc.id}", "已退出登录") { client.send("auth.logout", mapOf("platform" to acc.platform.json, "account" to acc.account.json)) }) tick++ }
                                                    })
                                                }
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
    }

    editingAccount?.let { acc ->
        AlertDialog(
            onDismissRequest = { editingAccount = null },
            title = { Text("修改账号备注") },
            text = {
                OutlinedTextField(
                    value = accountLabelDraft,
                    onValueChange = { accountLabelDraft = it },
                    placeholder = { Text("输入备注名（留空恢复默认）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val label = accountLabelDraft.trim()
                    editingAccount = null
                    scope.launch {
                        val params = buildMap<String, JSONValue> {
                            put("platform", acc.platform.json)
                            put("account", acc.account.json)
                            put("label", label.json)
                            acc.endpoint?.let { put("endpoint", it.json) }
                        }
                        if (client.run("meta-${acc.id}", "已保存") { client.send("auth.updateMeta", params) }) tick++
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingAccount = null }) { Text("取消") } },
        )
    }
}

// MARK: - 6. ProjectsPage & FolderPage

@Composable
private fun ProjectsPage(client: ManageClient, onNavigate: (AppRoute) -> Unit) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<ManagedProjects?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addPath by remember { mutableStateOf("") }
    var removeProjectTarget by remember { mutableStateOf<ManagedProjects.Project?>(null) }

    LaunchedEffect(client.hostId, tick) {
        loading = true
        error = null
        try {
            data = client.call<ManagedProjects>("projects.list")
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && data == null, error = error.takeIf { data == null }, onRetry = { tick++ }) {
        val list = data?.projects.orEmpty()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
            if (client.canEdit) {
                item {
                    SolidPrimaryButton(onClick = { showAddDialog = true }, height = 42.dp, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(17.dp))
                        Text("添加项目路径", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            items(list, key = { it.id }) { p ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable {
                            onNavigate(AppRoute.Manage(client.hostId, ManagePage.folder, ManagePage.Folder(p.id, p.name, "")))
                        },
                    ) {
                        Icon(Icons.Rounded.Folder, null, tint = Color(0xFF3DAAF5), modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            p.path?.let { Text(it, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        }
                        Chevron()
                    }
                    if (p.isGit == true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("共享 Git 改动", fontSize = 13.5.sp, color = c.ink2, modifier = Modifier.weight(1f))
                            Switch(checked = p.shareGit == true, enabled = client.canEdit, onCheckedChange = { on ->
                                scope.launch { if (client.run("sg-${p.id}") { client.send("projects.shareGit", mapOf("projectId" to p.id.json, "enabled" to JSONValue.Bool(on))) }) tick++ }
                            })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("共享交付文件 (exports/)", fontSize = 13.5.sp, color = c.ink2, modifier = Modifier.weight(1f))
                        Switch(checked = p.shareExports == true, enabled = client.canEdit, onCheckedChange = { on ->
                            scope.launch { if (client.run("se-${p.id}") { client.send("projects.shareExports", mapOf("projectId" to p.id.json, "enabled" to JSONValue.Bool(on))) }) tick++ }
                        })
                    }
                    if (client.canEdit) {
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { removeProjectTarget = p }) {
                                Text("从工作台移除", fontSize = 12.5.sp, color = c.danger)
                            }
                        }
                    }
                }
            }
        }
    }

    removeProjectTarget?.let { proj ->
        AlertDialog(
            onDismissRequest = { removeProjectTarget = null },
            title = { Text("移除项目「${proj.name}」？") },
            text = { Text("仅从工作台列表移除，不会删除电脑硬盘上的源码文件。") },
            confirmButton = {
                TextButton(onClick = {
                    removeProjectTarget = null
                    scope.launch {
                        if (client.run("rm-prj-${proj.id}", "已移除") {
                                client.send("projects.remove", mapOf("id" to proj.id.json))
                                client.target?.let { client.model.loadProjects(it) }
                            }
                        ) tick++
                    }
                }) { Text("移除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { removeProjectTarget = null }) { Text("取消") } },
        )
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("添加项目") },
            text = { OutlinedTextField(value = addPath, onValueChange = { addPath = it }, placeholder = { Text("/Users/.../project") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = addPath.isNotBlank(), onClick = {
                    val path = addPath.trim()
                    showAddDialog = false
                    addPath = ""
                    scope.launch {
                        if (client.run("add-prj", "已添加项目") {
                                client.send("projects.add", mapOf("path" to path.json))
                                client.target?.let { client.model.loadProjects(it) }
                            }
                        ) tick++
                    }
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun FolderPage(client: ManageClient, folder: ManagePage.Folder, onNavigate: (AppRoute) -> Unit) {
    val c = Theme.colors
    var data by remember { mutableStateOf<ProjectFolder?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(client.hostId, folder, tick) {
        loading = true
        error = null
        try {
            data = client.call<ProjectFolder>("projects.files", mapOf("projectId" to folder.projectId.json, "relDir" to folder.dir.json))
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && data == null, error = error.takeIf { data == null }, onRetry = { tick++ }) {
        val entries = data?.entries.orEmpty()
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            if (folder.dir.isNotBlank()) {
                item { Text("/${folder.dir}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink3) }
            }
            items(entries, key = { it.relPath }) { e ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .surfaceCard(radius = 12.dp, padding = 12.dp)
                        .clickable {
                            if (e.isDir) {
                                onNavigate(AppRoute.Manage(client.hostId, ManagePage.folder, ManagePage.Folder(folder.projectId, folder.name, e.relPath)))
                            } else {
                                onNavigate(AppRoute.File(client.hostId, client.target?.viaHostId, "project-files/${folder.projectId}/${e.relPath}", e.name))
                            }
                        },
                ) {
                    Icon(
                        imageVector = if (e.isDir) Icons.Rounded.Folder else Icons.Rounded.Description,
                        contentDescription = null,
                        tint = if (e.isDir) Color(0xFF3DAAF5) else c.ink3,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(e.name, fontSize = 14.sp, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (e.isDir) Chevron()
                    else e.size?.let { Text(Format.byteCount(it.toLong()), fontSize = 11.5.sp, color = c.ink3) }
                }
            }
        }
    }
}

// MARK: - 7. SettingsPage

@Composable
private fun SettingsPage(client: ManageClient) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    var instructions by remember { mutableStateOf("") }
    var instructionsLoaded by remember { mutableStateOf(false) }
    var instructionsDirty by remember { mutableStateOf(false) }
    var configMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var newKey by remember { mutableStateOf("") }
    var newVal by remember { mutableStateOf("") }
    var registryUrl by remember { mutableStateOf("") }
    var doctor by remember { mutableStateOf<DoctorReport?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }

    LaunchedEffect(client.hostId, tick) {
        loading = true
        error = null
        try {
            val cfg = client.call<JSONValue>("config.list")
            configMap = cfg["values"]?.`object`.orEmpty().mapValues { it.value.string.orEmpty() }
            val mk = runCatching { client.call<ManagedMarket>("marketplace.status") }.getOrNull()
            registryUrl = mk?.customRegistryUrl.orEmpty()
            if (client.canEdit) {
                val ins = runCatching { client.call<JSONValue>("workspace.instructions", mapOf("action" to "get".json)) }.getOrNull()
                if (ins != null) {
                    if (!instructionsDirty) {
                        instructions = ins["content"]?.string ?: ins["instructions"]?.string.orEmpty()
                    }
                    instructionsLoaded = true
                }
            }
        } catch (e: Exception) {
            error = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    ManageLoadedBox(loading = loading && configMap.isEmpty() && instructions.isEmpty(), error = error, onRetry = { tick++ }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            if (!client.canEdit) item { ManageReadonlyNotice() }

            item {
                CardSection(title = "个人指令") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        OutlinedTextField(
                            value = instructions,
                            onValueChange = {
                                if (it.length <= 6000) {
                                    instructions = it
                                    instructionsDirty = true
                                }
                            },
                            enabled = client.canEdit && (instructionsLoaded || instructionsDirty),
                            minLines = 3,
                            maxLines = 8,
                            placeholder = { Text(if (instructionsLoaded || !client.canEdit) "所有智能体共享的全局指令…" else "未能读取当前指令，请重试后再编辑") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${instructions.length}/6000", fontSize = 11.5.sp, color = c.ink3, modifier = Modifier.weight(1f))
                            if (client.canEdit) {
                                PillButton(
                                    text = "保存",
                                    solid = true,
                                    enabled = instructionsLoaded || instructionsDirty,
                                    onClick = {
                                        scope.launch {
                                            if (client.run("save-ins", "已保存个人指令") {
                                                    client.send("workspace.instructions", mapOf("action" to "save".json, "content" to instructions.json))
                                                }
                                            ) {
                                                instructionsDirty = false
                                                instructionsLoaded = true
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item {
                CardSection(title = "网络代理与配置") {
                    configMap.entries.forEachIndexed { idx, (k, v) ->
                        if (idx > 0) RowDivider(inset = 16.dp)
                        CardRow(
                            title = k,
                            detail = v,
                            trail = {
                                if (client.canEdit) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            if (client.run("unset-$k", "已移除 $k") { client.send("config.unset", mapOf("key" to k.json)) }) tick++
                                        }
                                    }) { Icon(Icons.Rounded.Delete, null, tint = c.danger, modifier = Modifier.size(18.dp)) }
                                }
                            },
                        )
                    }
                    if (client.canEdit) {
                        if (configMap.isNotEmpty()) RowDivider(inset = 16.dp)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                            OutlinedTextField(value = newKey, onValueChange = { newKey = it }, placeholder = { Text("配置键（如 proxy.global）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = newVal, onValueChange = { newVal = it }, placeholder = { Text("配置值") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            QuietButton(enabled = newKey.isNotBlank(), onClick = {
                                scope.launch {
                                    if (client.run("set-cfg", "已写入配置") { client.send("config.set", mapOf("key" to newKey.trim().json, "value" to newVal.trim().json)) }) {
                                        newKey = ""
                                        newVal = ""
                                        tick++
                                    }
                                }
                            }) { Text("保存配置项") }
                        }
                    }
                }
            }

            item {
                CardSection(title = "市场来源") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        OutlinedTextField(value = registryUrl, onValueChange = { registryUrl = it }, enabled = client.canEdit, placeholder = { Text("留空使用官方市场") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (client.canEdit) {
                            QuietButton(onClick = {
                                scope.launch {
                                    client.run("set-reg", "已更新市场来源") { client.send("marketplace.setRegistry", mapOf("url" to registryUrl.trim().json)) }
                                }
                            }) { Text("保存") }
                        }
                    }
                }
            }

            item {
                CardSection(title = "环境检查") {
                    doctor?.checks.orEmpty().forEachIndexed { idx, chk ->
                        if (idx > 0) RowDivider(inset = 16.dp)
                        CardRow(
                            title = chk.name,
                            detail = chk.message,
                            lead = {
                                Icon(if (chk.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error, null, tint = if (chk.ok) c.ok else c.danger, modifier = Modifier.size(18.dp))
                            },
                        )
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                        SolidPrimaryButton(
                            enabled = client.busy == null,
                            onClick = {
                                scope.launch {
                                    client.run("doctor") { doctor = client.call<DoctorReport>("doctor.run", timeout = 45.0) }
                                }
                            },
                            height = 42.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (doctor == null) "开始检查" else "重新检查") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManageStat(value: String, label: String, modifier: Modifier = Modifier, highlight: Boolean = false) {
    val c = Theme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = if (highlight) c.attentionText else c.ink)
        Text(label, fontSize = 12.sp, color = c.ink3)
    }
}
