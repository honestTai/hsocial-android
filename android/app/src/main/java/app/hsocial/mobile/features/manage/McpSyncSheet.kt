package app.hsocial.mobile.features.manage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.ManageClient
import app.hsocial.mobile.core.McpV2InstanceView
import app.hsocial.mobile.core.McpV2Snapshot
import app.hsocial.mobile.core.McpV2SyncPeerResult
import app.hsocial.mobile.core.OAuthLoopbackServer
import app.hsocial.mobile.core.RemoteError
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 统一的 MCP OAuth 2.1 本机回环授权流程（支持本机/远端实例代办授权）。
 */
internal suspend fun runMcpOAuthLoopbackFlow(
    context: Context,
    client: ManageClient,
    instanceId: String,
    expectedRevision: Int,
    clientId: String? = null,
    clientSecret: String? = null,
    clearCustomClient: Boolean? = null,
    force: Boolean? = null,
    onServerReady: (OAuthLoopbackServer, String?) -> Unit = { _, _ -> },
    onServerClosed: () -> Unit = {},
): Boolean {
    val server = OAuthLoopbackServer()
    var activeFlowId: String? = null
    try {
        val redirectUri = server.start("/oauth/callback")
        val started = client.beginMcpOAuth(
            instanceId = instanceId,
            expectedRevision = expectedRevision,
            redirectUri = redirectUri,
            clientId = clientId?.trim()?.takeIf { it.isNotEmpty() },
            clientSecret = clientSecret?.trim()?.takeIf { it.isNotEmpty() },
            clearCustomClient = clearCustomClient,
            force = force,
        )
        if (started.status == "authorized") {
            return true
        }
        val authUrl = started.url?.takeIf { it.isNotBlank() }
            ?: throw RemoteError("invalid_result", "未收到有效的 OAuth 授权地址")
        val flowId = started.flowId?.takeIf { it.isNotBlank() }
            ?: throw RemoteError("invalid_result", "未收到有效的 OAuth 流程编号")
        activeFlowId = flowId
        server.bindAuthorizationUrl(authUrl)
        onServerReady(server, flowId)

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)

        val callback = server.awaitCallback()
        if (!callback.error.isNullOrBlank()) {
            throw RemoteError("oauth_error", "授权未完成：${callback.error}")
        }
        client.finishMcpOAuth(
            instanceId = instanceId,
            expectedRevision = expectedRevision,
            flowId = flowId,
            state = callback.state,
            code = callback.code,
        )
        activeFlowId = null
        return true
    } catch (e: CancellationException) {
        activeFlowId?.let { fid ->
            withContext(NonCancellable) {
                runCatching { client.cancelMcpOAuth(instanceId, fid) }
            }
        }
        throw e
    } catch (e: Exception) {
        activeFlowId?.let { fid ->
            withContext(NonCancellable) {
                runCatching { client.cancelMcpOAuth(instanceId, fid) }
            }
        }
        throw e
    } finally {
        server.close()
        onServerClosed()
    }
}

private fun syncResultBadge(rec: McpV2SyncPeerResult): Pair<String, StatusChipTone> = when (rec.status) {
    "synced" -> "已同步" to StatusChipTone.Good
    "updated" -> "已更新" to StatusChipTone.Good
    "already_exists" -> "已存在" to StatusChipTone.Neutral
    "needs_auth" -> "待 OAuth" to StatusChipTone.Attention
    "needs_config" -> {
        val label = if (rec.missingKeys.isNotEmpty()) "待填 ${rec.missingKeys.size} 项密钥" else "待填密钥"
        label to StatusChipTone.Attention
    }
    "unsupported" -> "暂不支持" to StatusChipTone.Neutral
    else -> "失败" to StatusChipTone.Attention
}

/**
 * 跨设备无密钥 MCP 同步 Sheet（对齐 PC McpSyncModal.tsx）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun McpSyncSheet(
    client: ManageClient,
    instance: McpV2InstanceView,
    onDismiss: () -> Unit,
    onOpenTargetHost: ((hostId: String) -> Unit)? = null,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val targets = remember(client.model.controlTargets, client.hostId) {
        client.model.controlTargets
            .filter { it.hostId != client.hostId && it.online && it.usable }
            .distinctBy { it.hostId }
    }
    val selectableIds = remember(targets) {
        targets.filter { it.hasFullAccess }.map { it.hostId }
    }

    val selectedIds = remember(instance.id) { mutableStateListOf<String>() }
    var includePolicy by remember(instance.id) { mutableStateOf(true) }
    var includeDisabledTools by remember(instance.id) { mutableStateOf(true) }
    var syncing by remember(instance.id) { mutableStateOf(false) }
    var results by remember(instance.id) { mutableStateOf<List<McpV2SyncPeerResult>?>(null) }
    var remoteOAuthBusyHostId by remember(instance.id) { mutableStateOf<String?>(null) }
    var activeOAuthServer by remember(instance.id) { mutableStateOf<OAuthLoopbackServer?>(null) }

    LaunchedEffect(instance.id, selectableIds) {
        selectedIds.clear()
        selectedIds.addAll(selectableIds)
    }

    DisposableEffect(instance.id) {
        onDispose {
            activeOAuthServer?.cancel()
            activeOAuthServer = null
        }
    }

    val resultByHost = remember(results) {
        results.orEmpty().associateBy { it.hostId }
    }
    val sourceHostName = client.target?.name ?: client.hostId
    val allSelected = targets.isNotEmpty() && selectedIds.size == targets.size

    fun startRemoteOAuth(rec: McpV2SyncPeerResult) {
        val targetInstanceId = rec.targetInstanceId?.takeIf { it.isNotBlank() } ?: return
        if (remoteOAuthBusyHostId != null) return
        remoteOAuthBusyHostId = rec.hostId
        scope.launch {
            try {
                val peerClient = ManageClient(client.model, rec.hostId)
                val peerSnap = runCatching { peerClient.call<McpV2Snapshot>("mcp.list") }.getOrNull()
                val rev = peerSnap?.items?.firstOrNull { it.id == targetInstanceId }?.policy?.revision ?: 0
                val ok = runMcpOAuthLoopbackFlow(
                    context = context,
                    client = peerClient,
                    instanceId = targetInstanceId,
                    expectedRevision = rev,
                    onServerReady = { server, _ -> activeOAuthServer = server },
                    onServerClosed = { activeOAuthServer = null },
                )
                if (ok) {
                    results = results?.map { row ->
                        if (row.hostId == rec.hostId) {
                            row.copy(ok = true, status = "synced", canRemoteOAuth = false, error = null)
                        } else {
                            row
                        }
                    }
                    client.model.showToast("checkmark.circle.fill", "已完成 ${rec.hostName} 的 OAuth 授权")
                }
            } catch (_: CancellationException) {
                // User cancelled or sheet dismissed
            } catch (e: Exception) {
                client.model.showToast("exclamationmark.triangle.fill", ManageClient.explain(e), isError = true)
            } finally {
                remoteOAuthBusyHostId = null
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
                    Text(
                        "同步「${instance.name}」到其他设备",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "来源设备：$sourceHostName",
                        fontSize = 12.sp,
                        color = c.ink3,
                    )
                }
                TextButton(onClick = onDismiss) { Text("关闭", color = c.ink2) }
            }

            // 零密钥安全说明条（克制中性纸面风格）
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.subtle)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VerifiedUser,
                    contentDescription = null,
                    tint = c.ink3,
                    modifier = Modifier.padding(top = 1.dp).size(15.dp),
                )
                Text(
                    "仅同步服务定义与策略，绝不跨设备传输 API Key、Bearer Token 或 OAuth 令牌。同步后可直接在下方为目标设备代办 OAuth 授权。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = c.ink2,
                )
            }

            if (targets.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.card)
                        .border(0.5.dp, c.lineSubtle, RoundedCornerShape(16.dp))
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                ) {
                    Icon(Icons.Rounded.Laptop, contentDescription = null, tint = c.ink3, modifier = Modifier.size(22.dp))
                    Text("当前没有其他在线的配对设备", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    Text(
                        "在「设备」页配对并上线 Mac、Windows 或 Linux 服务器后即可跨机同步 MCP。",
                        fontSize = 12.sp,
                        color = c.ink3,
                    )
                }
            } else {
                CardSection(
                    title = "选择目标设备 (${selectedIds.size}/${targets.size})",
                    trailing = {
                        Text(
                            if (allSelected) "取消全选" else "全选",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.link,
                            modifier = Modifier.clickable(enabled = !syncing) {
                                if (allSelected) {
                                    selectedIds.clear()
                                } else {
                                    selectedIds.clear()
                                    selectedIds.addAll(targets.map { it.hostId })
                                }
                            },
                        )
                    },
                ) {
                    targets.forEachIndexed { idx, target ->
                        if (idx > 0) RowDivider(inset = 16.dp)
                        val checked = target.hostId in selectedIds
                        val rec = resultByHost[target.hostId]
                        val isAuthBusy = remoteOAuthBusyHostId == target.hostId

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !syncing) {
                                    if (checked) selectedIds.remove(target.hostId) else selectedIds.add(target.hostId)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                    contentDescription = null,
                                    tint = if (checked) c.ink else c.faint,
                                    modifier = Modifier.size(20.dp),
                                )
                                HostGlyph(platform = target.platform, size = 16.dp, tint = c.ink2)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        target.name,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = c.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = buildList {
                                        add(if (target.headless) "无头服务器" else target.platform)
                                        if (target.routeCaption.isNotBlank()) add(target.routeCaption)
                                        if (!target.hasFullAccess) add("未授完全访问")
                                    }.joinToString(" · ")
                                    Text(sub, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (rec != null) {
                                    val (badgeText, badgeTone) = syncResultBadge(rec)
                                    StatusChip(badgeText, tone = badgeTone)
                                }
                            }

                            if (rec != null) {
                                if (!rec.ok && !rec.error.isNullOrBlank()) {
                                    Text(
                                        rec.error,
                                        fontSize = 12.sp,
                                        color = c.danger,
                                        modifier = Modifier.padding(start = 30.dp),
                                    )
                                }
                                val showOAuthBtn = rec.status == "needs_auth" && rec.canRemoteOAuth && !rec.targetInstanceId.isNullOrBlank()
                                val showOpenBtn = rec.ok && onOpenTargetHost != null
                                if (showOAuthBtn || showOpenBtn) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 30.dp),
                                    ) {
                                        if (showOAuthBtn) {
                                            PillButton(
                                                text = if (isAuthBusy) "授权中…" else "代办远端 OAuth",
                                                solid = true,
                                                enabled = !isAuthBusy && remoteOAuthBusyHostId == null && !syncing,
                                                onClick = { startRemoteOAuth(rec) },
                                            )
                                            if (isAuthBusy) {
                                                QuietButton(onClick = { activeOAuthServer?.cancel() }) {
                                                    Text("取消", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                        if (showOpenBtn) {
                                            QuietButton(onClick = {
                                                onDismiss()
                                                onOpenTargetHost?.invoke(rec.hostId)
                                            }) {
                                                Text("去查看", fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                CardSection(title = "同步选项") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("同步策略与范围", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                            Text("包含运行模式、隔离级别与智能体/项目范围", fontSize = 12.sp, color = c.ink3)
                        }
                        Switch(
                            checked = includePolicy,
                            enabled = !syncing,
                            onCheckedChange = { includePolicy = it },
                        )
                    }
                    RowDivider(inset = 16.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("同步已关闭的工具开关", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                            Text("在目标设备上保留相同的工具禁用列表", fontSize = 12.sp, color = c.ink3)
                        }
                        Switch(
                            checked = includeDisabledTools,
                            enabled = !syncing,
                            onCheckedChange = { includeDisabledTools = it },
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (results != null) {
                        QuietButton(
                            onClick = onDismiss,
                            height = 46.dp,
                            radius = 15.dp,
                        ) {
                            Text("完成", fontSize = 14.sp)
                        }
                    }
                    SolidPrimaryButton(
                        enabled = !syncing && selectedIds.isNotEmpty() && remoteOAuthBusyHostId == null,
                        onClick = {
                            val targetIds = selectedIds.toList()
                            syncing = true
                            scope.launch {
                                try {
                                    val peerResults = client.syncMcp(
                                        instanceId = instance.id,
                                        includePolicy = includePolicy,
                                        includeDisabledTools = includeDisabledTools,
                                        targetHostIds = targetIds,
                                    )
                                    results = peerResults
                                    val okCount = peerResults.count { it.ok }
                                    val failCount = peerResults.size - okCount
                                    client.model.showToast(
                                        if (failCount == 0) "checkmark.circle.fill" else "exclamationmark.triangle.fill",
                                        if (failCount == 0) "已同步到 $okCount 台设备" else "同步完成：成功 $okCount 台，失败 $failCount 台",
                                        isError = failCount > 0 && okCount == 0,
                                    )
                                } catch (_: CancellationException) {
                                    // Cancelled
                                } catch (e: Exception) {
                                    client.model.showToast("exclamationmark.triangle.fill", ManageClient.explain(e), isError = true)
                                } finally {
                                    syncing = false
                                }
                            }
                        },
                        height = 46.dp,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            when {
                                syncing -> "正在同步…"
                                results != null -> "重新同步"
                                else -> "同步到 ${selectedIds.size} 台设备"
                            }
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
