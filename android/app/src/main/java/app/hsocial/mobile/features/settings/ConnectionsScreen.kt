package app.hsocial.mobile.features.settings

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.SystemStats
import app.hsocial.mobile.core.relay.OfficialRelayInfo
import app.hsocial.mobile.core.store.KnownHost
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 电脑与连接诊断页（1:1 复刻 iOS ConnectionsView.swift）：
 * 每 4 秒轮询所有在线设备的 system.stats（CPU/内存/负载），展示延迟测速与设备重连/移除管理。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsScreen(
    model: AppModel,
    onAddComputer: () -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("hsocial", Context.MODE_PRIVATE) }
    val uiTick by model.uiTick.collectAsState()
    val officialRelays by model.officialRelays.collectAsState()
    val isRefreshingRelays by model.isRefreshingOfficialRelays.collectAsState()

    val targets = model.controlTargets
    var selectedHostId by remember { mutableStateOf(prefs.getString("connections.host", null)) }
    val statsByHost = remember { mutableStateMapOf<String, SystemStats>() }
    var hostToRemove by remember { mutableStateOf<KnownHost?>(null) }

    val activeTarget = targets.firstOrNull { it.hostId == selectedHostId } ?: targets.firstOrNull { it.online } ?: targets.firstOrNull()

    fun formatTransportLabel(origin: String?, fallback: String): String {
        if (!origin.isNullOrBlank()) {
            val info = model.relayLabel(origin)
            if (info != null) {
                return when {
                    !info.second -> info.first
                    info.first == "免费中继" -> "官方免费中继"
                    else -> "官方免费 · ${info.first}"
                }
            }
        }
        return fallback
    }

    // 每 4 秒轮询在线设备的 CPU / 内存 / 负载
    LaunchedEffect(targets.map { it.hostId to it.online }) {
        while (isActive) {
            targets.filter { it.online }.forEach { t ->
                launch {
                    runCatching {
                        val s = model.callTarget<SystemStats>(t.hostId, t.viaHostId, "system.stats", timeout = 5.0)
                        statsByHost[t.hostId] = s
                    }
                }
            }
            delay(4000)
        }
    }

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = { Text("电脑与连接", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = c.ink)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            model.runtimes.filter { it.isConnected }.forEach { rt ->
                                launch { rt.connection.measureLatency() }
                            }
                        }
                        model.probeOfficialRelays()
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "测速刷新", tint = c.ink)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // 1. 当前选中设备状态卡
            if (activeTarget != null) {
                item(key = "status_card_$uiTick") {
                    val rt = model.runtime(activeTarget.hostId)
                    val stats = statsByHost[activeTarget.hostId]
                    val otherOnline = targets.count { it.online && it.hostId != activeTarget.hostId }
                    val hasRelay = rt?.host?.effectiveRelays?.isNotEmpty() == true
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 20.dp, padding = 16.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(if (activeTarget.online) c.online else c.faint))
                            Text(
                                text = when {
                                    activeTarget.online -> "已连接"
                                    otherOnline > 0 -> "${activeTarget.name} 离线"
                                    else -> "现在不能远程"
                                },
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                            )
                            if (activeTarget.online || otherOnline == 0) {
                                Text(activeTarget.name, fontSize = 13.5.sp, color = c.ink3, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1.5f, fill = false))
                            }
                        }
                        val routeLine = if (activeTarget.online) {
                            val transport = rt?.connection?.activeTransport
                            val base = activeTarget.viaHostName?.let { "经 $it 转发" }
                                ?: formatTransportLabel(transport?.relayOrigin, transport?.displayLabel ?: activeTarget.routeCaption)
                            val ms = activeTarget.latencyMs?.let { " · $it ms" }.orEmpty()
                            "$base$ms"
                        } else {
                            val detail = when {
                                activeTarget.isProxied -> activeTarget.routeCaption
                                rt?.state?.isTerminal == true -> rt.state.shortLabel
                                hasRelay -> "正在自动重试"
                                else -> "连上同一个 Wi-Fi 就会自动恢复"
                            }
                            if (otherOnline > 0) "其他 $otherOnline 台电脑在线 · $detail" else detail
                        }
                        Text(routeLine, fontSize = 13.5.sp, color = c.ink2)

                        if (activeTarget.online && stats != null) {
                            val parts = buildList {
                                stats.cpuPercent?.let { add("CPU $it%") }
                                if (stats.memUsedMB != null && stats.totalMemMB != null && stats.totalMemMB > 0) {
                                    val usedG = stats.memUsedMB / 1024.0
                                    val totalG = stats.totalMemMB / 1024.0
                                    val pct = stats.memPercent?.let { " ($it%)" }.orEmpty()
                                    add(String.format(Locale.US, "内存 %.1f GB / %.0f GB%s", usedG, totalG, pct))
                                } else {
                                    stats.memPercent?.let { add("内存 $it%") }
                                }
                                stats.loadAvg?.firstOrNull()?.let { add(String.format(Locale.US, "负载 %.2f", it)) }
                            }
                            if (parts.isNotEmpty()) {
                                Text(parts.joinToString(" · "), fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                            }
                        }
                    }
                }
            }

            // 2. 我的电脑列表
            item(key = "devices_$uiTick") {
                CardSection(title = "我的电脑 ${targets.size}") {
                    if (targets.isEmpty()) {
                        Text("还没有配对任何设备", fontSize = 14.sp, color = c.ink3, modifier = Modifier.padding(16.dp))
                    } else {
                        targets.forEachIndexed { idx, t ->
                            if (idx > 0) RowDivider(inset = 54.dp)
                            val rt = model.runtime(t.hostId)
                            val stats = statsByHost[t.hostId]
                            val isSelected = activeTarget?.hostId == t.hostId
                            var showMenu by remember { mutableStateOf(false) }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedHostId = t.hostId
                                        prefs.edit().putString("connections.host", t.hostId).apply()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                HostGlyph(t.platform, size = 20.dp, tint = if (t.online) c.ink else c.faint)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(t.name, fontSize = 15.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (isSelected) StatusChip("当前", tone = StatusChipTone.Good)
                                    }
                                    val caption = if (!t.online) {
                                        when {
                                            t.isProxied -> t.routeCaption
                                            rt?.host?.wasRemoved == true -> "这台手机已被电脑移除"
                                            rt != null -> rt.state.shortLabel
                                            else -> t.routeCaption
                                        }
                                    } else {
                                        buildList {
                                            val transport = rt?.connection?.activeTransport
                                            add(
                                                if (t.viaHostName != null) {
                                                    t.routeCaption
                                                } else {
                                                    formatTransportLabel(transport?.relayOrigin, transport?.displayLabel ?: t.routeCaption)
                                                },
                                            )
                                            t.latencyMs?.let { add("$it ms") }
                                            add(t.ceiling.shortLabel)
                                            if (rt != null) add(if (rt.remoteControl) "可遥控" else "未允许遥控")
                                            stats?.cpuPercent?.let { add("CPU $it%") }
                                            stats?.memPercent?.let { add("内存 $it%") }
                                        }.joinToString(" · ")
                                    }
                                    Text(caption, fontSize = 12.sp, color = c.ink3, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }

                                Box {
                                    IconButton(onClick = { showMenu = true }) {
                                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "更多操作", tint = c.ink3)
                                    }
                                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                        if (rt != null) {
                                            if (!rt.isConnected && !rt.host.wasRemoved) {
                                                DropdownMenuItem(
                                                    text = { Text("重新连接") },
                                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                                    onClick = {
                                                        showMenu = false
                                                        rt.connection.reconnectNow()
                                                    },
                                                )
                                            }
                                            val introducer = rt.host.introducedBy
                                            if (introducer != null) {
                                                val hubName = model.hostDisplayName(introducer)
                                                DropdownMenuItem(
                                                    text = { Text("由「$hubName」自动互联，在那台电脑上管理", fontSize = 12.5.sp) },
                                                    enabled = false,
                                                    onClick = {},
                                                )
                                            } else {
                                                DropdownMenuItem(
                                                    text = { Text("移除这台电脑", color = c.danger) },
                                                    leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = c.danger) },
                                                    onClick = {
                                                        showMenu = false
                                                        hostToRemove = rt.host
                                                    },
                                                )
                                            }
                                        } else {
                                            DropdownMenuItem(
                                                text = { Text("由 ${t.viaHostName ?: "转发主机"} 转发，在那台电脑上管理", fontSize = 12.5.sp) },
                                                enabled = false,
                                                onClick = {},
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2.5 官方免费中继目录（同步总后台上架列表）
            item(key = "official_relays") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    ) {
                        Text("官方免费中继", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                        TextButton(
                            enabled = !isRefreshingRelays,
                            onClick = {
                                scope.launch {
                                    model.refreshOfficialRelays(force = true).join()
                                    model.probeOfficialRelays()
                                }
                            },
                        ) {
                            Text(if (isRefreshingRelays) "测速中…" else "刷新测速", fontSize = 12.5.sp, color = c.ink2)
                        }
                    }
                    CardSection {
                        if (officialRelays.isEmpty()) {
                            Text(
                                "自动同步中 · 局域网与自建中继不受影响",
                                fontSize = 13.5.sp,
                                color = c.ink3,
                                modifier = Modifier.padding(16.dp),
                            )
                        } else {
                            officialRelays.forEachIndexed { idx, relay ->
                                if (idx > 0) RowDivider(inset = 16.dp)
                                OfficialRelayRow(relay)
                            }
                        }
                    }
                    Text(
                        "优先局域网直连，跨网优先自建私有中继；官方免费中继支持对话、审批、终端与文件传输（不含远程桌面）。",
                        fontSize = 12.sp,
                        color = c.ink3,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            // 3. 底部添加按钮
            item {
                SolidPrimaryButton(
                    onClick = onAddComputer,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("扫码或输入 8 位短码添加")
                }
            }
        }
    }

    hostToRemove?.let { host ->
        AlertDialog(
            onDismissRequest = { hostToRemove = null },
            title = { Text("移除「${host.name}」？") },
            text = { Text("移除后需要重新扫码或输入短码配对。由它自动互联的设备也会一起移除。") },
            confirmButton = {
                TextButton(onClick = {
                    model.removeHost(host.hostId)
                    hostToRemove = null
                }) { Text("移除", color = c.danger) }
            },
            dismissButton = {
                TextButton(onClick = { hostToRemove = null }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfficialRelayRow(relay: OfficialRelayInfo) {
    val c = Theme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                relay.name, modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium,
                color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val ms = relay.measuredLatencyMs
            val offline = relay.healthStatus == "offline"
            Text(
                text = ms?.let { "$it ms" } ?: if (offline) "离线" else "就绪",
                fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                fontFamily = if (ms != null) FontFamily.Monospace else FontFamily.Default,
                color = when {
                    ms != null -> if (ms < 80) c.online else c.ink2
                    offline -> c.danger
                    else -> c.ink3
                },
            )
        }
        if (relay.region.isNotBlank() || !relay.allowRemoteDesktop || relay.status == "draining") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (relay.region.isNotBlank()) StatusChip(relay.region)
                if (!relay.allowRemoteDesktop) StatusChip("不含远程桌面")
                if (relay.status == "draining") StatusChip("维护中", tone = StatusChipTone.Attention)
            }
        }
        val rate = if (relay.maxBpsPerHost > 0) {
            val mb = relay.maxBpsPerHost / (1024.0 * 1024.0)
            val formatted = if (mb % 1.0 == 0.0) mb.toInt().toString() else String.format(Locale.US, "%.1f", mb)
            "限速 $formatted MB/s"
        } else null
        val note = relay.note.ifBlank { "Noise IK 端到端加密 · 仅盲转密文" }
        Text(listOfNotNull(rate, note).joinToString(" · "), fontSize = 12.sp, color = c.ink3)
    }
}
