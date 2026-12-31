package app.hsocial.mobile.features.inbox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.NeedsYouItem
import app.hsocial.mobile.core.SessionTone
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.ComputerPill
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.PrimaryTintButton
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.glassCapsule
import app.hsocial.mobile.designsystem.glassRounded
import kotlinx.coroutines.launch

private enum class InboxMode(val label: String) {
    Open("待处理"),
    Running("运行中"),
    Done("已完成"),
}

private enum class OpenFilter(val label: String) {
    All("全部"),
    Destructive("高风险"),
    Regular("其他操作"),
}

/**
 * 待处理 / 运行中 / 已完成收件箱页面（1:1 复刻 iOS InboxView.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    model: AppModel,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()
    var mode by remember { mutableStateOf(InboxMode.Open) }
    var filter by remember { mutableStateOf(OpenFilter.All) }
    var selecting by remember { mutableStateOf(false) }
    val chosenIds = remember { mutableStateListOf<String>() }
    var busyIds by remember { mutableStateOf(setOf<String>()) }
    var refreshing by remember { mutableStateOf(false) }

    val allPending = model.scopedPendingItems
    val allDrafts = model.scopedPendingDrafts
    val destructiveCount = allPending.count { it.isDestructive }
    val regularCount = allPending.count { !it.isDestructive }

    val filteredPending = remember(allPending, filter) {
        when (filter) {
            OpenFilter.All -> allPending
            OpenFilter.Destructive -> allPending.filter { it.isDestructive }
            OpenFilter.Regular -> allPending.filter { !it.isDestructive }
        }
    }
    val showDrafts = filter != OpenFilter.Destructive
    val canSelect = mode == InboxMode.Open && allPending.any { !it.isQuestion }

    val runningSessions = remember(model.scopedControlTargets, uiTick) {
        model.scopedControlTargets.flatMap { target ->
            model.sessions(target.hostId, target.viaHostId)
                .filter { it.running }
                .map { target to it }
        }
    }

    val scopedAnswered = remember(model.answeredItems, model.scopeHostId) {
        model.answeredItems.filter { model.scopeHostId == null || it.hostId == model.scopeHostId }
    }

    Box(modifier = Modifier.fillMaxSize().background(c.desk)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部栏
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                GlassCircleButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    size = 42.dp,
                    onClick = onBack,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("待处理", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(
                        text = "${allPending.size + allDrafts.size} 待你处理 · ${model.scopedRunningCount} 运行中",
                        fontSize = 12.sp,
                        color = c.ink3,
                    )
                }
                if (canSelect) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(34.dp)
                            .glassCapsule()
                            .clickable {
                                selecting = !selecting
                                if (!selecting) chosenIds.clear()
                            }
                            .padding(horizontal = 14.dp),
                    ) {
                        Text(if (selecting) "取消" else "选择", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    }
                }
            }

            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    if (!refreshing) {
                        refreshing = true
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
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (mode) {
                        InboxMode.Open -> {
                            item {
                                val tabs = buildList {
                                    add(OpenFilter.All to "全部 ${allPending.size + allDrafts.size}")
                                    if (destructiveCount > 0) add(OpenFilter.Destructive to "高风险 $destructiveCount")
                                    if (regularCount > 0) add(OpenFilter.Regular to "其他操作 $regularCount")
                                }
                                FilterTabs(
                                    selection = filter,
                                    items = tabs,
                                    onSelect = { filter = it },
                                    horizontalPadding = 0.dp,
                                )
                            }

                            if (filteredPending.isEmpty() && (!showDrafts || allDrafts.isEmpty())) {
                                item {
                                    InboxEmptyState(
                                        icon = Icons.Rounded.Verified,
                                        title = "全部处理完了",
                                        detail = "已连接的设备上没有等待确认的操作或草稿。",
                                    )
                                }
                            } else {
                                if (showDrafts && allDrafts.isNotEmpty()) {
                                    item {
                                        Text("助理草稿 (${allDrafts.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                                    }
                                    items(allDrafts, key = { it.id }) { item ->
                                        val isBusy = item.id in busyIds
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(c.card)
                                                .border(0.5.dp, c.line, RoundedCornerShape(20.dp))
                                                .padding(14.dp),
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text("@${item.draft.botHandle}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.violet)
                                                Text(item.draft.title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                Text(Format.relative(item.draft.createdAt), fontSize = 11.5.sp, color = c.ink3)
                                            }
                                            Text(item.draft.content, fontSize = 13.5.sp, lineHeight = 19.sp, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                SolidPrimaryButton(
                                                    enabled = !isBusy,
                                                    onClick = {
                                                        busyIds = busyIds + item.id
                                                        scope.launch {
                                                            try {
                                                                model.resolveBotDraft(item.hostId, item.viaHostId, item.draft.id, "approve", isEmail = item.draft.isEmail)
                                                            } finally {
                                                                busyIds = busyIds - item.id
                                                            }
                                                        }
                                                    },
                                                    height = 38.dp,
                                                    radius = 12.dp,
                                                ) { Text(if (item.draft.isEmail) "发送" else "批准草稿", fontSize = 13.sp) }
                                                SecondaryRingButton(
                                                    enabled = !isBusy,
                                                    onClick = {
                                                        busyIds = busyIds + item.id
                                                        scope.launch {
                                                            try {
                                                                model.resolveBotDraft(item.hostId, item.viaHostId, item.draft.id, "reject", isEmail = item.draft.isEmail)
                                                            } finally {
                                                                busyIds = busyIds - item.id
                                                            }
                                                        }
                                                    },
                                                    height = 38.dp,
                                                    radius = 12.dp,
                                                ) { Text("驳回", fontSize = 13.sp) }
                                                Spacer(Modifier.weight(1f))
                                                ComputerPill(item.hostName, item.hostPlatform)
                                            }
                                        }
                                    }
                                }

                                if (filteredPending.isNotEmpty()) {
                                    item {
                                        Text("操作确认 (${filteredPending.size})", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                                    }
                                    items(filteredPending, key = { it.id }) { item ->
                                        val isBusy = item.id in busyIds
                                        val selected = item.id in chosenIds
                                        val usable = model.isTargetUsable(item.hostId, item.viaHostId)
                                        val canConfirm = usable && model.targetInfo(item.hostId, item.viaHostId)?.canConfirmWrites == true

                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(c.card)
                                                .border(
                                                    width = if (selected) 1.5.dp else 0.5.dp,
                                                    color = if (selected) c.ink else c.line,
                                                    shape = RoundedCornerShape(20.dp),
                                                )
                                                .clickable {
                                                    if (selecting) {
                                                        if (!item.isQuestion) {
                                                            if (selected) chosenIds.remove(item.id) else chosenIds.add(item.id)
                                                        }
                                                    } else {
                                                        onNavigate(AppRoute.Session(item.hostId, item.viaHostId, item.sessionId))
                                                    }
                                                }
                                                .padding(14.dp),
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                if (selecting && !item.isQuestion) {
                                                    Icon(
                                                        imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                        contentDescription = null,
                                                        tint = if (selected) c.ink else c.ink3,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                }
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(c.subtle),
                                                ) {
                                                    AgentMark(item.agentId, size = 22.dp)
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(item.sessionTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("${item.hostName} · ${Format.relative(item.permission.at)}", fontSize = 12.sp, color = c.ink3)
                                                }
                                                val chipText = when {
                                                    item.isQuestion -> "等你回答"
                                                    item.isDestructive -> "高风险"
                                                    item.permission.onceOnly == true -> "仅限本次"
                                                    else -> "待确认"
                                                }
                                                StatusChip(chipText, tone = StatusChipTone.Attention)
                                            }

                                            if (item.isQuestion) {
                                                Text(item.commandHeadline, fontSize = 14.sp, color = c.ink)
                                            } else {
                                                Text(
                                                    text = item.commandHeadline,
                                                    fontSize = 12.5.sp,
                                                    lineHeight = 18.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = c.ink,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(c.codeBlock)
                                                        .padding(10.dp),
                                                )
                                            }

                                            if (!selecting) {
                                                if (item.isQuestion) {
                                                    SolidPrimaryButton(
                                                        onClick = { onNavigate(AppRoute.Session(item.hostId, item.viaHostId, item.sessionId)) },
                                                        height = 42.dp,
                                                        modifier = Modifier.fillMaxWidth(),
                                                    ) { Text("去回答") }
                                                } else {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                                        SecondaryRingButton(
                                                            enabled = !isBusy && usable,
                                                            onClick = {
                                                                busyIds = busyIds + item.id
                                                                scope.launch {
                                                                    try {
                                                                        model.respondPermission(item, "reject")
                                                                    } finally {
                                                                        busyIds = busyIds - item.id
                                                                    }
                                                                }
                                                            },
                                                            height = 42.dp,
                                                            modifier = Modifier.weight(1f),
                                                        ) { Text("拒绝") }
                                                        SolidPrimaryButton(
                                                            enabled = !isBusy && canConfirm,
                                                            onClick = {
                                                                busyIds = busyIds + item.id
                                                                scope.launch {
                                                                    try {
                                                                        model.respondPermission(item, "allow_once")
                                                                    } finally {
                                                                        busyIds = busyIds - item.id
                                                                    }
                                                                }
                                                            },
                                                            height = 42.dp,
                                                            modifier = Modifier.weight(1.3f),
                                                        ) { Text("允许一次") }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        InboxMode.Running -> {
                            if (runningSessions.isEmpty()) {
                                item {
                                    InboxEmptyState(
                                        icon = Icons.Rounded.Bolt,
                                        title = "当前没有运行中的任务",
                                        detail = "在「个人助理」或「设备与对话」发起任务后，可在这里查看进度。",
                                    )
                                }
                            } else {
                                item {
                                    CardSection {
                                        runningSessions.forEachIndexed { idx, (target, s) ->
                                            if (idx > 0) RowDivider(inset = 62.dp)
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onNavigate(AppRoute.Session(target.hostId, target.viaHostId, s.id)) }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                            ) {
                                                AgentDisc(s.agentId, size = 30.dp, waiting = s.needsYou, running = s.running, failed = s.tone == SessionTone.failed, remote = target.isProxied, cutoutColor = c.card)
                                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Text(s.title.ifBlank { "未命名对话" }, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                        Text(Format.relative(s.updatedAt), fontSize = 11.5.sp, color = c.ink3)
                                                    }
                                                    val sub = when {
                                                        s.openQuestions > 0 -> "等你回答"
                                                        s.pending.isNotEmpty() -> "待审批 · ${s.pending.first().command}"
                                                        s.running -> "运行中 · ${s.line.ifBlank { model.agentName(target.hostId, target.viaHostId, s.agentId) }}"
                                                        else -> "${model.agentName(target.hostId, target.viaHostId, s.agentId)} · ${model.modelName(target.hostId, target.viaHostId, s.agentId, s.modelId)}"
                                                    }
                                                    Text(sub, fontSize = 12.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                ComputerPill(target.name, target.platform)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        InboxMode.Done -> {
                            if (scopedAnswered.isEmpty()) {
                                item {
                                    InboxEmptyState(
                                        icon = Icons.Rounded.Schedule,
                                        title = "还没有审批记录",
                                        detail = "你在手机上允许或拒绝的操作会记录在这里。",
                                    )
                                }
                            } else {
                                item {
                                    CardSection {
                                        scopedAnswered.forEachIndexed { idx, item ->
                                            if (idx > 0) RowDivider(inset = 62.dp)
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onNavigate(AppRoute.Session(item.hostId, item.viaHostId, item.sessionId)) }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                            ) {
                                                AgentDisc(item.agentId, size = 30.dp, cutoutColor = c.card)
                                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Text(item.command, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                        Text(Format.relativeInstant(item.answeredAt), fontSize = 11.5.sp, color = c.ink3)
                                                    }
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                                        Text(item.outcomeLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (item.approved) c.ok else c.danger)
                                                        Text("${item.sessionTitle} · ${item.hostName}", fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            }
        }

        // 底部悬浮切换栏或批量操作栏
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            if (selecting && mode == InboxMode.Open) {
                val chosenItems: List<NeedsYouItem> = allPending.filter { it.id in chosenIds && !it.isQuestion }
                val canBatchAllow = chosenItems.isNotEmpty() && chosenItems.all {
                    model.isTargetUsable(it.hostId, it.viaHostId) && model.targetInfo(it.hostId, it.viaHostId)?.canConfirmWrites == true
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassRounded(28.dp)
                        .padding(10.dp),
                ) {
                    SecondaryRingButton(
                        enabled = chosenItems.isNotEmpty(),
                        onClick = {
                            scope.launch {
                                chosenItems.forEach { model.respondPermission(it, "reject") }
                                chosenIds.clear()
                                selecting = false
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                    ) { Text("全部拒绝 (${chosenItems.size})", fontSize = 13.5.sp) }

                    PrimaryTintButton(
                        enabled = canBatchAllow,
                        onClick = {
                            scope.launch {
                                chosenItems.forEach { model.respondPermission(it, "allow_once") }
                                chosenIds.clear()
                                selecting = false
                            }
                        },
                        height = 44.dp,
                        modifier = Modifier.weight(1.2f),
                    ) { Text("全部允许一次 (${chosenItems.size})", fontSize = 13.5.sp) }
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .glassCapsule()
                        .padding(4.dp),
                ) {
                    InboxMode.entries.forEach { item ->
                        val active = item == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (active) c.inkFill else Color.Transparent)
                                .clickable {
                                    mode = item
                                    if (item != InboxMode.Open) {
                                        selecting = false
                                        chosenIds.clear()
                                    }
                                }
                                .padding(horizontal = 18.dp),
                        ) {
                            Text(
                                text = item.label,
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (active) c.onInkFill else c.ink2,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InboxEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
) {
    val c = Theme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 56.dp, horizontal = 24.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.faint, modifier = Modifier.size(38.dp))
        Text(title, fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
        Text(detail, fontSize = 13.5.sp, color = c.ink3, textAlign = TextAlign.Center, lineHeight = 19.sp)
    }
}
