package app.hsocial.mobile.features.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.NorthEast
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.RemoteOriginRef
import app.hsocial.mobile.core.SessionDigest
import app.hsocial.mobile.core.SessionTone
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import java.util.Locale

private enum class SubagentFilter(val label: String) {
    All("全部"),
    Active("进行中"),
    Done("已完成"),
}

/**
 * 会话内子智能体导航与汇入条（1:1 复刻 iOS SessionSubagentBar.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionSubagentBar(
    currentSessionId: String,
    currentRole: String?,
    parentSession: SessionDigest?,
    siblingSessions: List<SessionDigest>,
    childSessions: List<SessionDigest>,
    remoteOrigin: RemoteOriginRef? = null,
    canJumpToRemoteOrigin: Boolean = false,
    onJumpToRemoteOrigin: (() -> Unit)? = null,
    remoteLinkedSessions: List<RemoteLinkedSession> = emptyList(),
    onOpenRemoteSession: ((String, String?, String) -> Unit)? = null,
    workflowNodeCount: Int = 0,
    onOpenWorkflow: (() -> Unit)? = null,
    canReportToParent: Boolean,
    reporting: Boolean,
    onOpenSession: (String) -> Unit,
    onReportToParent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (parentSession == null && remoteOrigin == null && childSessions.isEmpty() && remoteLinkedSessions.isEmpty() && workflowNodeCount <= 0) return
    val c = Theme.colors
    var showAllSheet by remember { mutableStateOf(false) }
    var showSiblingsMenu by remember { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(c.desk)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (parentSession == null && remoteOrigin != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (canJumpToRemoteOrigin) c.card else c.subtle)
                    .border(
                        0.6.dp,
                        if (canJumpToRemoteOrigin) c.line else c.lineSubtle,
                        RoundedCornerShape(8.dp),
                    )
                    .then(
                        if (canJumpToRemoteOrigin && onJumpToRemoteOrigin != null) {
                            Modifier.clickable { onJumpToRemoteOrigin() }
                        } else Modifier,
                    )
                    .padding(horizontal = 10.dp),
            ) {
                if (canJumpToRemoteOrigin) {
                    Icon(Icons.Rounded.NorthWest, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                }
                Icon(
                    platformDeviceIcon(remoteOrigin.platform, remoteOrigin.headless),
                    contentDescription = null,
                    tint = c.ink2,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = if (!remoteOrigin.sessionTitle.isNullOrBlank()) {
                        "来自 ${remoteOrigin.hostName} · ${remoteOrigin.sessionTitle}"
                    } else {
                        "来自 ${remoteOrigin.hostName}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (canJumpToRemoteOrigin) c.ink else c.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 260.dp),
                )
            }
        }

        if (parentSession != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(30.dp)
                        .clip(CircleShape)
                        .background(c.card)
                        .border(0.5.dp, c.line, CircleShape)
                        .clickable { onOpenSession(parentSession.id) }
                        .padding(horizontal = 10.dp),
                ) {
                    Icon(Icons.Rounded.NorthWest, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                    Text(
                        text = "父会话：${parentSession.title.ifBlank { "主对话" }}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp),
                    )
                }

                if (!currentRole.isNullOrBlank()) {
                    Text(
                        text = currentRole,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.primaryLabel,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(c.primaryFill)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                if (siblingSessions.size > 1) {
                    Box {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(c.subtle)
                                .clickable { showSiblingsMenu = true }
                                .padding(horizontal = 9.dp),
                        ) {
                            Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink2, modifier = Modifier.size(13.dp))
                            Text("${siblingSessions.size}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink2)
                        }
                        DropdownMenu(expanded = showSiblingsMenu, onDismissRequest = { showSiblingsMenu = false }) {
                            siblingSessions.forEach { sib ->
                                val label = listOfNotNull(sib.delegateRole?.takeIf(String::isNotBlank), sib.title.ifBlank { "未命名" })
                                    .joinToString(" · ")
                                DropdownMenuItem(
                                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    trailingIcon = if (sib.id == currentSessionId) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        showSiblingsMenu = false
                                        if (sib.id != currentSessionId) onOpenSession(sib.id)
                                    },
                                )
                            }
                        }
                    }
                }

                if (canReportToParent) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(30.dp)
                            .clip(CircleShape)
                            .background(c.attentionTint)
                            .border(0.5.dp, c.attentionRing, CircleShape)
                            .clickable(enabled = !reporting, onClick = onReportToParent)
                            .padding(horizontal = 10.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, tint = c.attentionText, modifier = Modifier.size(13.dp))
                        Text(if (reporting) "汇入中…" else "汇入父会话", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
                    }
                }
            }
        }

        if (childSessions.isNotEmpty()) {
            val waitingCount = childSessions.count { it.needsYou }
            val runningCount = childSessions.count { it.running && !it.needsYou }
            val prioritized = remember(childSessions) {
                childSessions.sortedWith(
                    compareBy<SessionDigest>(
                        { if (it.needsYou) 0 else if (it.running) 1 else if (it.tone == SessionTone.failed) 2 else 3 },
                    ).thenByDescending { it.updatedAt },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.card)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                    .clickable { showAllSheet = true }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(14.dp))
                Text("子智能体 · ${childSessions.size} 个", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                when {
                    waitingCount > 0 -> StatusChip("$waitingCount 待处理", tone = StatusChipTone.Attention)
                    runningCount > 0 -> Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(c.attentionTint)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        SquareSpinner(size = 12.dp)
                        Text("$runningCount 运行中", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.attentionText)
                    }
                    else -> StatusChip("全部完成", tone = StatusChipTone.Good)
                }
                Spacer(Modifier.weight(1f))
                if (onOpenWorkflow != null) {
                    WorkflowTopologyCompactButton(
                        count = workflowNodeCount.takeIf { it > childSessions.size },
                        onClick = onOpenWorkflow,
                    )
                }
                Text("全部", fontSize = 12.sp, color = c.ink3)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(15.dp))
            }

            val hasActive = waitingCount > 0 || runningCount > 0
            if (hasActive || childSessions.size <= 3) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    prioritized.take(3).forEach { child ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(c.card)
                                .border(0.5.dp, if (child.needsYou) c.attentionRing else c.line, CircleShape)
                                .clickable { onOpenSession(child.id) }
                                .padding(horizontal = 9.dp),
                        ) {
                            AgentMark(child.agentId, size = 14.dp)
                            Text(
                                text = child.delegateRole?.takeIf(String::isNotBlank) ?: child.title.ifBlank { "子任务" },
                                fontSize = 12.sp,
                                color = c.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp),
                            )
                            SubagentStatusGlyph(child)
                        }
                    }
                    if (childSessions.size > 3) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(c.subtle)
                                .clickable { showAllSheet = true }
                                .padding(horizontal = 10.dp),
                        ) {
                            Text("+${childSessions.size - 3} 全部", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = c.ink2)
                        }
                    }
                }
            }
        }

        if (childSessions.isEmpty() && workflowNodeCount > 0 && onOpenWorkflow != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.card)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                    .clickable(onClick = onOpenWorkflow)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(14.dp))
                Text("协作节点 · $workflowNodeCount 个", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                WorkflowTopologyCompactButton(count = null, onClick = onOpenWorkflow)
            }
        }

        if (remoteLinkedSessions.isNotEmpty() && onOpenRemoteSession != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                remoteLinkedSessions.forEach { rs ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(c.card)
                            .border(0.6.dp, if (rs.waiting) c.lineControl else c.line, RoundedCornerShape(8.dp))
                            .clickable { onOpenRemoteSession(rs.hostId, rs.viaHostId, rs.sessionId) }
                            .padding(horizontal = 9.dp),
                    ) {
                        when {
                            rs.waiting -> Box(Modifier.size(6.dp).clip(CircleShape).background(c.attentionDot))
                            rs.running -> SquareSpinner(size = 12.dp, remote = true)
                            rs.failed -> Icon(Icons.Rounded.Error, contentDescription = null, tint = c.danger, modifier = Modifier.size(12.dp))
                            else -> Icon(platformDeviceIcon(rs.platform, rs.headless), contentDescription = null, tint = c.ink3, modifier = Modifier.size(12.dp))
                        }
                        Text(rs.hostName, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 84.dp))
                        AgentMark(rs.agentId, size = 13.dp)
                        Text(
                            text = rs.role?.takeIf(String::isNotBlank) ?: rs.title,
                            fontSize = 12.sp,
                            color = c.ink2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                        if (!rs.waiting && !rs.running && !rs.failed) {
                            Icon(Icons.Rounded.NorthEast, contentDescription = null, tint = c.ink3, modifier = Modifier.size(11.5.dp))
                        }
                    }
                }
            }
        }
    }

    if (showAllSheet) {
        SubagentListSheet(
            children = childSessions,
            onOpen = { sid ->
                showAllSheet = false
                onOpenSession(sid)
            },
            onDismiss = { showAllSheet = false },
        )
    }
}

@Composable
private fun WorkflowTopologyCompactButton(
    count: Int?,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(25.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(c.subtle)
            .border(0.5.dp, c.lineControl, RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.link, modifier = Modifier.size(12.dp))
        Text(
            text = if (count != null) "拓扑 · $count" else "拓扑",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = c.link,
        )
    }
}

@Composable
private fun SubagentStatusGlyph(session: SessionDigest) {
    val c = Theme.colors
    when {
        session.needsYou -> Box(Modifier.size(7.dp).clip(CircleShape).background(c.attentionDot))
        session.running -> SquareSpinner(size = 12.dp)
        session.tone == SessionTone.failed -> Icon(Icons.Rounded.Error, contentDescription = null, tint = c.danger, modifier = Modifier.size(13.dp))
        else -> Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.ok, modifier = Modifier.size(13.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubagentListSheet(
    children: List<SessionDigest>,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var filter by remember { mutableStateOf(SubagentFilter.All) }
    var query by remember { mutableStateOf("") }

    val filtered = remember(children, filter, query) {
        val q = query.trim().lowercase(Locale.ROOT)
        children.filter { s ->
            val matchFilter = when (filter) {
                SubagentFilter.All -> true
                SubagentFilter.Active -> s.running || s.needsYou
                SubagentFilter.Done -> !s.running && !s.needsYou
            }
            val matchQuery = q.isEmpty() ||
                s.title.lowercase(Locale.ROOT).contains(q) ||
                s.delegateRole.orEmpty().lowercase(Locale.ROOT).contains(q)
            matchFilter && matchQuery
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("子智能体 · ${children.size} 个", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
            }

            FilterTabs(
                selection = filter,
                items = SubagentFilter.entries.map { it to it.label },
                onSelect = { filter = it },
                horizontalPadding = 0.dp,
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("搜索标题或角色") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (filtered.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text("没有匹配的子智能体", fontSize = 14.sp, color = c.ink3)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                ) {
                    items(filtered, key = { it.id }) { child ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(c.card)
                                .clickable { onOpen(child.id) }
                                .padding(12.dp),
                        ) {
                            AgentMark(child.agentId, size = 22.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (!child.delegateRole.isNullOrBlank()) {
                                        StatusChip(child.delegateRole!!, tone = StatusChipTone.Neutral)
                                    }
                                    Text(child.title.ifBlank { "未命名对话" }, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (child.line.isNotBlank()) {
                                    Text(child.line, fontSize = 12.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SubagentStatusGlyph(child)
                                Text(Format.relative(child.updatedAt), fontSize = 11.5.sp, color = c.ink3)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}
