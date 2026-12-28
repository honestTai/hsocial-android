package app.hsocial.mobile.features.schedules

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.PermissionMode
import app.hsocial.mobile.core.ScheduleDateFormat
import app.hsocial.mobile.core.ScheduleJob
import app.hsocial.mobile.core.SchedulePreviewResponse
import app.hsocial.mobile.core.ScheduleRunRecord
import app.hsocial.mobile.core.ScheduleVisualDraft
import app.hsocial.mobile.core.ScheduleVisualFrequency
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.CardSection
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.PillButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.RowDivider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * 跨设备定时任务中心（1:1 复刻 iOS DeviceSchedulesView.swift）：
 * 支持设备切换、节点总开关与并发数设置、任务启停/试跑/停止/熔断恢复、运行记录详情与完整可视化编辑器。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSchedulesScreen(
    model: AppModel,
    initialHostId: String,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()

    var currentHostId by remember(initialHostId) { mutableStateOf(initialHostId) }
    var showDeviceMenu by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableIntStateOf(0) }

    var detailJob by remember { mutableStateOf<ScheduleJob?>(null) }
    var editorJob by remember { mutableStateOf<Pair<Boolean, ScheduleJob?>?>(null) } // pair(open, existing)
    var jobToDelete by remember { mutableStateOf<ScheduleJob?>(null) }

    val target = model.targetInfo(currentHostId, null)
    val snap = target?.let { model.schedulesSnapshot(it) }
    val canCreateOrEdit = target?.usable == true && target.canConfirmWrites

    LaunchedEffect(currentHostId, target?.usable, reloadTick) {
        val t = target ?: return@LaunchedEffect
        if (!t.usable) return@LaunchedEffect
        loading = true
        error = null
        try {
            model.reloadSchedulesForTarget(t.hostId, t.viaHostId)
            model.ensureAgentsLoaded(t.hostId, t.viaHostId)
        } catch (e: Exception) {
            error = e.message ?: "无法读取定时任务"
        } finally {
            loading = false
        }
    }

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = {
                    Box {
                        Column(modifier = Modifier.clickable { showDeviceMenu = true }) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("定时任务", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if (target?.online == true) c.online else c.faint))
                                Text(target?.name ?: currentHostId, fontSize = 11.5.sp, color = c.ink3)
                            }
                        }
                        DropdownMenu(expanded = showDeviceMenu, onDismissRequest = { showDeviceMenu = false }) {
                            model.controlTargets.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text("${t.name} · ${t.routeCaption}") },
                                    onClick = {
                                        showDeviceMenu = false
                                        currentHostId = t.hostId
                                    },
                                )
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = c.ink)
                    }
                },
                actions = {
                    IconButton(
                        enabled = canCreateOrEdit,
                        onClick = { editorJob = true to null },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "新建定时", tint = if (canCreateOrEdit) c.ink else c.faint)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.desk),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                target == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("找不到这台设备", color = c.ink3)
                }
                !target.usable -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("${target.name} 离线", fontSize = 15.sp, color = c.ink3)
                }
                loading && snap == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
                    Text("正在读取 ${target.name} 的定时任务…", fontSize = 13.5.sp, color = c.ink3)
                }
                error != null && snap == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                ) {
                    Text(error!!, color = c.danger, fontSize = 14.sp)
                    SolidPrimaryButton(onClick = { reloadTick++ }, height = 40.dp) { Text("重试") }
                }
                snap != null -> {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = {
                            if (!refreshing) {
                                refreshing = true
                                scope.launch {
                                    try {
                                        model.reloadSchedulesForTarget(target.hostId, target.viaHostId)
                                    } finally {
                                        refreshing = false
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            // 概览指标
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp),
                                ) {
                                    ScheduleMetric("${snap.counts.enabled}", "已启用", Modifier.weight(1f))
                                    ScheduleMetric("${snap.settings.maxConcurrent}", "并发上限", Modifier.weight(1f))
                                    ScheduleMetric("${snap.counts.attention}", "待关注", Modifier.weight(1f), attention = snap.counts.attention > 0)
                                }
                            }

                            if (!target.canConfirmWrites) {
                                item {
                                    Text(
                                        text = "当前为只读权限，仅可查看。如需新建或开关定时，请在电脑的设备页调整为「写入确认」或「完全访问」。",
                                        fontSize = 12.5.sp,
                                        color = c.warning,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.warningTint).padding(12.dp),
                                    )
                                }
                            }

                            // 节点调度设置
                            item {
                                CardSection(
                                    title = "节点调度",
                                    note = if (target.headless) "7×24 云端节点全天候按时执行调度。" else "桌面端设备在休眠唤醒后将按漏触策略补跑或跳过。",
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                    ) {
                                        Text("启用此设备调度", fontSize = 15.sp, color = c.ink, modifier = Modifier.weight(1f))
                                        Switch(
                                            checked = !snap.settings.pausedAll,
                                            enabled = target.hasFullAccess,
                                            onCheckedChange = { on ->
                                                scope.launch { runCatching { model.setScheduleSettings(target.hostId, target.viaHostId, pausedAll = !on) } }
                                            },
                                        )
                                    }
                                    if (target.hasFullAccess) {
                                        RowDivider(inset = 16.dp)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                                        ) {
                                            Text("最大并发任务数", fontSize = 15.sp, color = c.ink, modifier = Modifier.weight(1f))
                                            QuietButton(onClick = {
                                                val next = (snap.settings.maxConcurrent - 1).coerceAtLeast(1)
                                                scope.launch { runCatching { model.setScheduleSettings(target.hostId, target.viaHostId, maxConcurrent = next) } }
                                            }) { Text("-") }
                                            Text("${snap.settings.maxConcurrent}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = c.ink)
                                            QuietButton(onClick = {
                                                val next = (snap.settings.maxConcurrent + 1).coerceAtMost(10)
                                                scope.launch { runCatching { model.setScheduleSettings(target.hostId, target.viaHostId, maxConcurrent = next) } }
                                            }) { Text("+") }
                                        }
                                    }
                                }
                            }

                            // 任务列表
                            item {
                                Text("${target.name} 的定时任务 (${snap.jobs.size})", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            }

                            if (snap.jobs.isEmpty()) {
                                item {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 24.dp),
                                    ) {
                                        Icon(Icons.Rounded.EventRepeat, contentDescription = null, tint = c.faint, modifier = Modifier.size(34.dp))
                                        Text("还没有定时任务", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                        if (canCreateOrEdit) {
                                            PillButton(text = "新建定时任务", solid = true, onClick = { editorJob = true to null })
                                        }
                                    }
                                }
                            } else {
                                items(snap.jobs, key = { it.id }) { job ->
                                    ScheduleJobCard(
                                        job = job,
                                        target = target,
                                        onOpenDetail = { detailJob = job },
                                        onToggle = { on -> scope.launch { runCatching { model.toggleSchedule(target.hostId, target.viaHostId, job.id, on) } } },
                                        onTrigger = {
                                            scope.launch {
                                                runCatching { model.triggerSchedule(target.hostId, target.viaHostId, job.id) }
                                                    .onSuccess { model.showToast("play.circle.fill", if (it.launched == true) "已触发「${job.name}」" else "任务已排队或跳过") }
                                            }
                                        },
                                        onCancelRun = { scope.launch { runCatching { model.cancelScheduleRun(target.hostId, target.viaHostId, job.id) } } },
                                        onResetBreaker = { scope.launch { runCatching { model.resetScheduleBreaker(target.hostId, target.viaHostId, job.id, true) } } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeDetail = detailJob
    if (activeDetail != null && target != null) {
        ScheduleJobDetailSheet(
            model = model,
            target = target,
            job = activeDetail,
            onEdit = {
                detailJob = null
                editorJob = true to activeDetail
            },
            onDelete = {
                detailJob = null
                jobToDelete = activeDetail
            },
            onNavigate = {
                detailJob = null
                onNavigate(it)
            },
            onDismiss = { detailJob = null },
        )
    }

    val activeEditor = editorJob
    if (activeEditor != null && activeEditor.first && target != null) {
        ScheduleEditorSheet(
            model = model,
            target = target,
            existing = activeEditor.second,
            onDismiss = { editorJob = null },
        )
    }

    jobToDelete?.let { job ->
        AlertDialog(
            onDismissRequest = { jobToDelete = null },
            title = { Text("删除定时「${job.name}」？") },
            confirmButton = {
                TextButton(onClick = {
                    val t = target
                    jobToDelete = null
                    if (t != null) scope.launch { runCatching { model.deleteSchedule(t.hostId, t.viaHostId, job.id) } }
                }) { Text("删除", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { jobToDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun ScheduleMetric(value: String, label: String, modifier: Modifier = Modifier, attention: Boolean = false) {
    val c = Theme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = modifier) {
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = if (attention) c.attentionText else c.ink)
        Text(label, fontSize = 12.sp, color = c.ink3)
    }
}

@Composable
private fun ScheduleJobCard(
    job: ScheduleJob,
    target: ControlTarget,
    onOpenDetail: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onTrigger: () -> Unit,
    onCancelRun: () -> Unit,
    onResetBreaker: () -> Unit,
) {
    val c = Theme.colors
    val canMutate = job.canMutate(target)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .surfaceCard(radius = 18.dp, padding = 14.dp)
            .clickable(onClick = onOpenDetail),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(job.name, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (job.isAiCreated) StatusChip("AI 创建", tone = StatusChipTone.Neutral)
                    if (job.isCircuitTripped) StatusChip("已熔断", tone = StatusChipTone.Attention)
                    if (job.isRunning) StatusChip("运行中", tone = StatusChipTone.Attention)
                    if (job.isZeroTokenShell) StatusChip("零 Token", tone = StatusChipTone.Good)
                }
                Text("${job.scheduleText ?: job.trigger.expr ?: "定时"} · ${job.executorBadge}", fontSize = 12.5.sp, color = c.ink3)
                job.state?.lastSummary?.takeIf(String::isNotBlank)?.let {
                    Text(it, fontSize = 12.5.sp, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Switch(checked = job.enabled, enabled = canMutate, onCheckedChange = onToggle)
        }

        HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val nextText = when {
                job.isCircuitTripped -> "已熔断暂停"
                !job.enabled -> "已暂停"
                else -> "下次：${ScheduleDateFormat.nextLabel(job.state?.nextRunAt)}"
            }
            Text(nextText, fontSize = 12.sp, color = c.ink3, modifier = Modifier.weight(1f))
            if (canMutate) {
                when {
                    job.isCircuitTripped -> QuietButton(onClick = onResetBreaker) {
                        Icon(Icons.Rounded.RestartAlt, null, modifier = Modifier.size(14.dp))
                        Text("恢复熔断", fontSize = 12.sp)
                    }
                    job.isRunning -> QuietButton(onClick = onCancelRun) {
                        Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(14.dp))
                        Text("停止", fontSize = 12.sp)
                    }
                    else -> QuietButton(onClick = onTrigger) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(14.dp))
                        Text("立即试跑", fontSize = 12.sp)
                    }
                }
            }
            QuietButton(onClick = onOpenDetail) { Text("详情", fontSize = 12.sp) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleJobDetailSheet(
    model: AppModel,
    target: ControlTarget,
    job: ScheduleJob,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onNavigate: (AppRoute) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var runs by remember(job.id) { mutableStateOf<List<ScheduleRunRecord>>(emptyList()) }
    var loadingRuns by remember(job.id) { mutableStateOf(true) }

    LaunchedEffect(job.id) {
        loadingRuns = true
        runs = runCatching { model.listScheduleRuns(target.hostId, target.viaHostId, job.id, 25).runs }.getOrDefault(emptyList())
        loadingRuns = false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("定时详情", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp)) {
                    Text(job.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    job.description?.takeIf(String::isNotBlank)?.let { Text(it, fontSize = 13.sp, color = c.ink2) }
                    Text("归属设备：${target.name}", fontSize = 13.sp, color = c.ink2)
                    Text("触发计划：${job.scheduleText ?: job.trigger.expr ?: "-"}", fontSize = 13.sp, color = c.ink2)
                    Text("执行方式：${job.executorBadge}", fontSize = 13.sp, color = c.ink2)
                    Text("下次执行：${ScheduleDateFormat.nextLabel(job.state?.nextRunAt)}", fontSize = 13.sp, color = c.ink2)
                    Text(
                        text = "累计统计：总 ${job.state?.totalRuns ?: 0} · 成功 ${job.state?.succeededRuns ?: 0} · 失败 ${job.state?.failedRuns ?: 0}",
                        fontSize = 12.5.sp,
                        color = c.ink3,
                    )
                }
            }
            if (job.isCircuitTripped) {
                item {
                    Text(
                        text = "熔断原因：${job.state?.circuitReason ?: "连续失败次数达到上限"}",
                        fontSize = 13.sp,
                        color = c.danger,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.dangerTint).padding(12.dp),
                    )
                }
            }
            item { Text("最近运行记录 (${runs.size})", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }
            if (loadingRuns) {
                item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink) } }
            } else if (runs.isEmpty()) {
                item { Text("暂无运行记录", fontSize = 13.5.sp, color = c.ink3) }
            } else {
                items(runs, key = { it.id }) { run ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 14.dp, padding = 12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusChip(run.statusLabel, tone = if (run.status == "succeeded") StatusChipTone.Good else if (run.status in setOf("failed", "timed_out")) StatusChipTone.Attention else StatusChipTone.Neutral)
                            if (run.escalated == true) StatusChip("AI 诊断", tone = StatusChipTone.Attention)
                            Spacer(Modifier.weight(1f))
                            Text(ScheduleDateFormat.timestamp(run.startedAt), fontSize = 11.5.sp, color = c.ink3)
                        }
                        val body = run.error?.takeIf(String::isNotBlank) ?: run.summary.orEmpty()
                        if (body.isNotBlank()) Text(body, fontSize = 13.sp, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("耗时 ${ScheduleDateFormat.duration(run.durationMs)}", fontSize = 11.5.sp, color = c.ink3)
                            Text("${run.tokens ?: 0} Token", fontSize = 11.5.sp, color = c.ink3)
                            Spacer(Modifier.weight(1f))
                            run.sessionId?.let { sid ->
                                Text("打开对话", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.link, modifier = Modifier.clickable { onNavigate(AppRoute.Session(target.hostId, target.viaHostId, sid)) })
                            }
                        }
                        if (!run.artifacts.isNullOrEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                run.artifacts.forEach { art ->
                                    QuietButton(onClick = { onNavigate(AppRoute.File(target.hostId, target.viaHostId, art, art.substringAfterLast('/'))) }) {
                                        Text(art.substringAfterLast('/'), fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (job.canMutate(target)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                        SolidPrimaryButton(onClick = onEdit, height = 44.dp, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(16.dp))
                            Text("编辑配置", modifier = Modifier.padding(start = 5.dp))
                        }
                        DangerTintButton(onClick = onDelete, height = 44.dp, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Delete, null, modifier = Modifier.size(16.dp))
                            Text("删除定时", modifier = Modifier.padding(start = 5.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleEditorSheet(
    model: AppModel,
    target: ControlTarget,
    existing: ScheduleJob?,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var draft by remember { mutableStateOf(existing?.let { ScheduleVisualDraft.from(it.trigger) } ?: ScheduleVisualDraft()) }
    var execKind by remember { mutableStateOf(existing?.executor?.kind ?: "agent_session") }
    var agentId by remember { mutableStateOf(existing?.executor?.agentId.orEmpty()) }
    var prompt by remember { mutableStateOf(existing?.executor?.prompt.orEmpty()) }
    var sessionPolicy by remember { mutableStateOf(existing?.executor?.sessionPolicy ?: "isolated") }
    var shellCmd by remember { mutableStateOf(existing?.executor?.command.orEmpty()) }
    var enableEscalate by remember { mutableStateOf(existing?.executor?.escalate != null) }
    var escalateRegex by remember { mutableStateOf(existing?.executor?.escalate?.matchRegex.orEmpty()) }
    var escalatePrompt by remember { mutableStateOf(existing?.executor?.escalate?.agentPrompt ?: "检测到定时巡检异常，请分析输出并给出定位建议。") }
    var botId by remember { mutableStateOf(existing?.executor?.botId.orEmpty()) }
    var permissionMode by remember { mutableStateOf(PermissionMode.from(existing?.permissionMode) ?: PermissionMode.confirmWrites) }
    var misfire by remember { mutableStateOf(existing?.policy?.misfire ?: "catch_up_window") }
    var overlap by remember { mutableStateOf(existing?.policy?.overlap ?: "skip") }
    var notifyOn by remember { mutableStateOf(existing?.policy?.notifyOn ?: "attention") }
    var preview by remember { mutableStateOf<SchedulePreviewResponse?>(null) }
    var saving by remember { mutableStateOf(false) }

    val installedAgents = model.agentsResponse(target.hostId, target.viaHostId)?.installed.orEmpty()
    val hostBots = model.botsSnapshot(target.hostId, target.viaHostId)?.bots.orEmpty()

    LaunchedEffect(draft) {
        delay(260)
        if (!draft.isActiveWindowValid) return@LaunchedEffect
        preview = runCatching { model.previewSchedule(target.hostId, target.viaHostId, draft.toTriggerJSON(), 3) }.getOrNull()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onDismiss) { Text("取消", color = c.ink2) }
                    Text(if (existing == null) "新建定时 · ${target.name}" else "编辑定时", fontSize = 16.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = !saving && name.isNotBlank() && draft.isActiveWindowValid,
                        onClick = {
                            saving = true
                            scope.launch {
                                try {
                                    val executorMap = buildMap<String, JSONValue> {
                                        put("kind", execKind.json)
                                        when (execKind) {
                                            "shell_command" -> {
                                                put("command", shellCmd.trim().json)
                                                if (enableEscalate) {
                                                    put(
                                                        "escalate",
                                                        JSONValue.Object(
                                                            buildMap {
                                                                put("onNonZeroExit", JSONValue.Bool(true))
                                                                if (escalateRegex.isNotBlank()) put("matchRegex", escalateRegex.trim().json)
                                                                put("agentPrompt", escalatePrompt.trim().json)
                                                            },
                                                        ),
                                                    )
                                                }
                                            }
                                            "bot_task" -> {
                                                put("botId", botId.ifBlank { hostBots.firstOrNull()?.id.orEmpty() }.json)
                                                put("prompt", prompt.trim().json)
                                            }
                                            else -> {
                                                put("prompt", prompt.trim().json)
                                                put("sessionPolicy", sessionPolicy.json)
                                                if (agentId.isNotBlank()) {
                                                    put("agentId", agentId.json)
                                                    put("agentAuto", JSONValue.Bool(false))
                                                } else {
                                                    put("agentAuto", JSONValue.Bool(true))
                                                }
                                            }
                                        }
                                    }
                                    val jobMap = buildMap<String, JSONValue> {
                                        existing?.id?.let { put("id", it.json) }
                                        put("name", name.trim().json)
                                        put("enabled", JSONValue.Bool(existing?.enabled ?: true))
                                        put("trigger", JSONValue.Object(draft.toTriggerJSON()))
                                        put("executor", JSONValue.Object(executorMap))
                                        put("permissionMode", permissionMode.rawValue.json)
                                        put(
                                            "policy",
                                            JSONValue.Object(
                                                mapOf(
                                                    "misfire" to misfire.json,
                                                    "overlap" to overlap.json,
                                                    "notifyOn" to notifyOn.json,
                                                ),
                                            ),
                                        )
                                    }
                                    model.saveSchedule(target.hostId, target.viaHostId, jobMap)
                                    model.showToast("checkmark.circle.fill", "已保存定时任务")
                                    onDismiss()
                                } catch (e: Exception) {
                                    model.showToast("exclamationmark.triangle.fill", e.message ?: "保存失败", true)
                                } finally {
                                    saving = false
                                }
                            }
                        },
                    ) { Text(if (saving) "保存中…" else "保存", fontWeight = FontWeight.SemiBold, color = c.link) }
                }
            }

            if (existing == null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("一键场景模板", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            QuietButton(onClick = {
                                name = "每日简报"
                                draft = ScheduleVisualDraft(frequency = ScheduleVisualFrequency.daily, hour = 8, minute = 30)
                                execKind = "agent_session"
                                prompt = "汇总今日 {{date}} 重点事项、未合并改动与待办，生成简明晨报。"
                            }) { Text("每日简报") }
                            QuietButton(onClick = {
                                name = "代码巡检"
                                draft = ScheduleVisualDraft(frequency = ScheduleVisualFrequency.weekly, hour = 9, minute = 0, weekdays = (1..5).toSet())
                                execKind = "agent_session"
                                prompt = "检查最近提交的代码质量、测试覆盖和潜在回归风险。"
                            }) { Text("代码巡检") }
                            if (target.hasFullAccess) {
                                QuietButton(onClick = {
                                    name = "零 Token 探活"
                                    draft = ScheduleVisualDraft(frequency = ScheduleVisualFrequency.interval, everyMinutes = 15, useActiveWindow = true)
                                    execKind = "shell_command"
                                    shellCmd = "curl -fsS https://example.com/health"
                                    enableEscalate = true
                                }) { Text("零 Token 探活") }
                            }
                            QuietButton(onClick = {
                                name = "单次提醒"
                                draft = ScheduleVisualDraft(frequency = ScheduleVisualFrequency.once, onceDate = Instant.now().plusSeconds(3600))
                                execKind = "agent_session"
                                prompt = "1 小时后检查构建状态并汇报。"
                            }) { Text("单次提醒") }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        HostGlyph(target.platform, size = 16.dp, tint = c.ink)
                        Text(target.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                        StatusChip(if (target.headless) "24/7 云端节点" else "本机唤醒执行", tone = StatusChipTone.Neutral)
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = { Text("给定时任务起个名字，例如：每日 PR 巡检") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp)) {
                    Text("触发时间", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    FilterTabs(
                        selection = draft.frequency,
                        items = ScheduleVisualFrequency.entries.map { it to it.rawValue },
                        onSelect = { draft = draft.copy(frequency = it) },
                        horizontalPadding = 0.dp,
                    )

                    when (draft.frequency) {
                        ScheduleVisualFrequency.daily, ScheduleVisualFrequency.weekly, ScheduleVisualFrequency.monthly -> {
                            if (draft.frequency == ScheduleVisualFrequency.weekly) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(1 to "一", 2 to "二", 3 to "三", 4 to "四", 5 to "五", 6 to "六", 0 to "日").forEach { (d, lbl) ->
                                        val on = d in draft.weekdays
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(if (on) c.inkFill else c.subtle)
                                                .clickable {
                                                    val next = if (on) draft.weekdays - d else draft.weekdays + d
                                                    draft = draft.copy(weekdays = next.ifEmpty { setOf(d) })
                                                },
                                        ) { Text(lbl, fontSize = 12.5.sp, color = if (on) c.onInkFill else c.ink) }
                                    }
                                }
                            }
                            if (draft.frequency == ScheduleVisualFrequency.monthly) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("每月第 ${draft.monthDay} 号", fontSize = 14.sp, color = c.ink, modifier = Modifier.weight(1f))
                                    QuietButton(onClick = { draft = draft.copy(monthDay = (draft.monthDay - 1).coerceAtLeast(1)) }) { Text("-") }
                                    QuietButton(onClick = { draft = draft.copy(monthDay = (draft.monthDay + 1).coerceAtMost(31)) }) { Text("+") }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("触发时刻：${"%02d:%02d".format(draft.hour, draft.minute)}", fontSize = 14.sp, fontFamily = FontFamily.Monospace, color = c.ink, modifier = Modifier.weight(1f))
                                QuietButton(onClick = { draft = draft.copy(hour = (draft.hour + 1) % 24) }) { Text("时 +1") }
                                QuietButton(onClick = { draft = draft.copy(minute = (draft.minute + 15) % 60) }) { Text("分 +15") }
                            }
                        }

                        ScheduleVisualFrequency.interval -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(15 to "15分钟", 30 to "30分钟", 60 to "1小时", 240 to "4小时").forEach { (mins, lbl) ->
                                    QuietButton(onClick = { draft = draft.copy(everyMinutes = mins) }) { Text(lbl, fontSize = 12.sp) }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("每隔 ${draft.everyMinutes} 分钟", fontSize = 14.sp, color = c.ink, modifier = Modifier.weight(1f))
                                QuietButton(onClick = { draft = draft.copy(everyMinutes = (draft.everyMinutes - 5).coerceAtLeast(1)) }) { Text("-5") }
                                QuietButton(onClick = { draft = draft.copy(everyMinutes = (draft.everyMinutes + 5).coerceAtMost(1440)) }) { Text("+5") }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("仅在活跃时段触发", fontSize = 14.sp, color = c.ink, modifier = Modifier.weight(1f))
                                Switch(checked = draft.useActiveWindow, onCheckedChange = { draft = draft.copy(useActiveWindow = it) })
                            }
                            if (draft.useActiveWindow) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("${"%02d:%02d".format(draft.windowStartHour, draft.windowStartMinute)} ~ ${"%02d:%02d".format(draft.windowEndHour, draft.windowEndMinute)}", fontFamily = FontFamily.Monospace, color = c.ink, modifier = Modifier.weight(1f))
                                    QuietButton(onClick = { draft = draft.copy(windowStartHour = (draft.windowStartHour + 1) % 23) }) { Text("起+1h") }
                                    QuietButton(onClick = { draft = draft.copy(windowEndHour = ((draft.windowEndHour + 1).coerceIn(1, 23))) }) { Text("止+1h") }
                                }
                                if (!draft.isActiveWindowValid) {
                                    Text("结束时间必须晚于开始时间（暂不支持跨午夜窗口）", fontSize = 12.sp, color = c.danger)
                                }
                            }
                        }

                        ScheduleVisualFrequency.once -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("时间：${ScheduleDateFormat.timestamp(draft.onceDate.toString())}", fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f))
                                QuietButton(onClick = { draft = draft.copy(onceDate = draft.onceDate.plusSeconds(1800)) }) { Text("+30m") }
                                QuietButton(onClick = { draft = draft.copy(onceDate = draft.onceDate.plusSeconds(3600)) }) { Text("+1h") }
                            }
                        }

                        ScheduleVisualFrequency.cron -> {
                            OutlinedTextField(
                                value = draft.cronExpr,
                                onValueChange = { draft = draft.copy(cronExpr = it) },
                                placeholder = { Text("5 段 Cron，例如：0 9 * * 1-5") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    preview?.let { p ->
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.subtle).padding(10.dp),
                        ) {
                            Text(p.scheduleText ?: "即将触发预览", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            p.runs.take(3).forEach { r ->
                                Text("• ${r.localText}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                            }
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp)) {
                    Text("执行内容", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    val execOptions = buildList {
                        add("agent_session" to "智能体")
                        add("shell_command" to "Shell 零 Token")
                        if (hostBots.isNotEmpty()) add("bot_task" to "云端助理")
                    }
                    FilterTabs(selection = execKind, items = execOptions, onSelect = { execKind = it }, horizontalPadding = 0.dp)

                    when (execKind) {
                        "shell_command" -> {
                            if (!target.hasFullAccess) {
                                Text("零 Token Shell 定时任务需要电脑授予「完全访问」权限。", fontSize = 12.sp, color = c.warning)
                            }
                            OutlinedTextField(value = shellCmd, onValueChange = { shellCmd = it }, label = { Text("Shell 命令") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("失败或命中异常时自动唤醒 AI 诊断", fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f))
                                Switch(checked = enableEscalate, onCheckedChange = { enableEscalate = it })
                            }
                            if (enableEscalate) {
                                OutlinedTextField(value = escalateRegex, onValueChange = { escalateRegex = it }, label = { Text("异常匹配正则（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(value = escalatePrompt, onValueChange = { escalatePrompt = it }, label = { Text("AI 诊断指令") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        "bot_task" -> {
                            FilterTabs(selection = botId.ifBlank { hostBots.firstOrNull()?.id.orEmpty() }, items = hostBots.map { it.id to it.name }, onSelect = { botId = it }, horizontalPadding = 0.dp)
                            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("给助理的定时指令") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                        }
                        else -> {
                            FilterTabs(
                                selection = agentId,
                                items = listOf("" to "自动挑选") + installedAgents.map { it.id to it.name },
                                onSelect = { agentId = it },
                                horizontalPadding = 0.dp,
                            )
                            OutlinedTextField(value = prompt, onValueChange = { prompt = it }, label = { Text("执行指令") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                listOf("{{date}}", "{{host.name}}", "{{last_run.summary}}").forEach { v ->
                                    QuietButton(onClick = { prompt += v }) { Text(v, fontSize = 11.5.sp) }
                                }
                            }
                            FilterTabs(
                                selection = sessionPolicy,
                                items = listOf("isolated" to "每次新建独立对话", "reuse_dedicated" to "持续复用同一专用对话"),
                                onSelect = { sessionPolicy = it },
                                horizontalPadding = 0.dp,
                            )
                        }
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp)) {
                    Text("权限与策略", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    FilterTabs(
                        selection = permissionMode,
                        items = target.allowedPermissions.map { it to it.label },
                        onSelect = { permissionMode = it },
                        horizontalPadding = 0.dp,
                    )
                    Text("设备睡眠错过时", fontSize = 12.5.sp, color = c.ink3)
                    FilterTabs(
                        selection = misfire,
                        items = listOf("catch_up_window" to "窗口内补跑", "skip" to "直接跳过", "run_once" to "总是补跑"),
                        onSelect = { misfire = it },
                        horizontalPadding = 0.dp,
                    )
                    Text("上次未结束时", fontSize = 12.5.sp, color = c.ink3)
                    FilterTabs(
                        selection = overlap,
                        items = listOf("skip" to "跳过本次", "queue" to "排队等待", "cancel_previous" to "终止旧运行"),
                        onSelect = { overlap = it },
                        horizontalPadding = 0.dp,
                    )
                    Text("结果通知", fontSize = 12.5.sp, color = c.ink3)
                    FilterTabs(
                        selection = notifyOn,
                        items = listOf("attention" to "仅异常或产出", "always" to "每次完成", "never" to "静默"),
                        onSelect = { notifyOn = it },
                        horizontalPadding = 0.dp,
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}
