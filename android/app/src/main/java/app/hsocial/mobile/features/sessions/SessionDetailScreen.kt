package app.hsocial.mobile.features.sessions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.CollabMeta
import app.hsocial.mobile.core.CollabTargetRef
import app.hsocial.mobile.core.EntryKind
import app.hsocial.mobile.core.GitBranchesState
import app.hsocial.mobile.core.GitChangesSummary
import app.hsocial.mobile.core.GitDiffPayload
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.PermissionMode
import app.hsocial.mobile.core.PromptAttempt
import app.hsocial.mobile.core.SessionDetail
import app.hsocial.mobile.core.SessionEntry
import app.hsocial.mobile.core.WikiQuickTrigger
import app.hsocial.mobile.core.effortDisplay
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.LogoOrbitLoader
import app.hsocial.mobile.designsystem.MarkdownText
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.hsocialOrbitColor
import app.hsocial.mobile.designsystem.surfaceCard
import app.hsocial.mobile.features.conversation.ArtifactLink
import app.hsocial.mobile.features.conversation.BotPresentationCache
import app.hsocial.mobile.features.conversation.ConversationScrollContainer
import app.hsocial.mobile.features.conversation.ConversationWindowState
import app.hsocial.mobile.features.conversation.SelectableTextSheet
import app.hsocial.mobile.features.conversation.SessionTurn
import app.hsocial.mobile.features.conversation.ThreadBlock
import app.hsocial.mobile.features.files.DeviceInboxSheet
import app.hsocial.mobile.features.files.FileDraftController
import app.hsocial.mobile.features.wiki.WikiQuickPickerSheet
import app.hsocial.mobile.features.wiki.applyWikiReferenceToDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64
import java.util.Locale

/**
 * 完整会话详情页（1:1 复刻 iOS SessionDetailView.swift）：
 * 顶栏菜单 + 上下文用量环 + 更多菜单 + 搜索条 + 子智能体导航条 + 计划步骤条 + AI 定时回执条
 * + 防跳动分页时间线 + 折叠工作流组 + 内联图片与产物链接 + Git 改动卡
 * + 底部审批 Dock / 问题回答卡 / 等待子智能体条 / 排队插队条 / 悬浮输入栏。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionDetailScreen(
    model: AppModel,
    hostId: String,
    initialViaHostId: String?,
    sessionId: String,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val uiTick by model.uiTick.collectAsState()

    val target = model.targetInfo(hostId, initialViaHostId)
    val viaHostId = target?.viaHostId ?: initialViaHostId
    val usable = model.isTargetUsable(hostId, viaHostId)

    val detail = model.sessionDetail(hostId, viaHostId, sessionId)
    val digest = model.sessionDigest(hostId, viaHostId, sessionId)
    val loading = model.sessionLoading(hostId, viaHostId, sessionId)
    val errorText = model.sessionError(hostId, viaHostId, sessionId)

    val running = digest?.running == true
    val agentsResp = model.agentsResponse(hostId, viaHostId)
    val installedAgents = agentsResp?.installed.orEmpty()
    val agentId = detail?.agentId ?: digest?.agentId ?: "codex"
    val modelId = detail?.modelId ?: digest?.modelId.orEmpty()
    val effort = detail?.effort ?: digest?.effort
    val activeAgent = installedAgents.firstOrNull { it.id == agentId }
    val agentName = model.agentName(hostId, viaHostId, agentId)
    val modelDisplayName = model.modelName(hostId, viaHostId, agentId, modelId)
    val permissionMode = target?.mobilePermission(detail?.permissionMode ?: digest?.permissionMode) ?: PermissionMode.readonly

    // 订阅管理
    DisposableEffect(hostId, viaHostId, sessionId) {
        val lease = model.acquireSessionSubscription(hostId, viaHostId, sessionId)
        onDispose { model.releaseSessionSubscription(lease) }
    }

    LaunchedEffect(hostId, viaHostId, sessionId, usable) {
        if (usable) {
            model.loadSession(hostId, viaHostId, sessionId)
            model.ensureAgentsLoaded(hostId, viaHostId)
        }
    }

    // Git 分支与改动摘要（透传隔离 worktreePath）
    val projectId = detail?.projectId ?: digest?.projectId
    val worktreePath = detail?.worktreePath ?: digest?.worktreePath
    val worktreeBranch = detail?.worktreeBranch ?: digest?.worktreeBranch
    val worktreeRemoved = detail?.worktreeRemoved == true || digest?.worktreeRemoved == true
    val activeWorktreePath = worktreePath?.takeIf { !worktreeRemoved }

    var branchState by remember(hostId, projectId, activeWorktreePath) { mutableStateOf<GitBranchesState?>(null) }
    var changesSummary by remember(hostId, projectId, activeWorktreePath) { mutableStateOf<GitChangesSummary?>(null) }
    var gitRev by remember { mutableIntStateOf(0) }

    LaunchedEffect(hostId, projectId, activeWorktreePath, usable, running, gitRev) {
        val t = target ?: return@LaunchedEffect
        val pid = projectId ?: return@LaunchedEffect
        if (!t.usable) return@LaunchedEffect
        runCatching {
            val br = model.gitBranches(t, pid, summaryOnly = true, worktreePath = activeWorktreePath)
            branchState = br
            if (!running && br.shareGit == true && t.canConfirmWrites && (activeWorktreePath == null || t.hasFullAccess)) {
                changesSummary = model.reviewChanges<GitChangesSummary>(t, pid, worktreePath = activeWorktreePath)
            }
        }
    }

    // 交互状态
    var draft by remember(sessionId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var replyInstead by remember(sessionId) { mutableStateOf(false) }
    var showTitleMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showContextMenu by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var planExpanded by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showBranches by remember { mutableStateOf(false) }
    var showChanges by remember { mutableStateOf(false) }
    var showFilesSheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showInboxPicker by remember { mutableStateOf(false) }
    var showWikiPicker by remember { mutableStateOf(false) }
    var wikiInitialQuery by remember { mutableStateOf("") }
    var dismissedWikiTrigger by remember(sessionId) { mutableStateOf<String?>(null) }
    var showRemoveWorktree by remember { mutableStateOf(false) }
    var showWorkflowTopology by remember(sessionId) { mutableStateOf(false) }

    fun openModelPicker() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        showModelPicker = true
    }

    LaunchedEffect(draft, usable) {
        val detected = WikiQuickTrigger.detect(draft)
        if (detected == null) {
            dismissedWikiTrigger = null
        } else if (usable && !showWikiPicker && dismissedWikiTrigger != draft) {
            wikiInitialQuery = detected
            showWikiPicker = true
        }
    }
    var workflowInitialNodeKey by remember(sessionId) { mutableStateOf<String?>(null) }
    var showDelegateSheet by remember(sessionId) { mutableStateOf(false) }
    var confirmFullAccess by remember { mutableStateOf(false) }
    var selectableText by remember { mutableStateOf<String?>(null) }
    var scrollToBottomToken by remember(sessionId) { mutableIntStateOf(0) }
    var restoreAnchorReq by remember(sessionId) { mutableStateOf<Pair<Int, String>?>(null) }
    var reportingParent by remember { mutableStateOf(false) }
    var cancellingWatch by remember { mutableStateOf(false) }
    var answeringQuestion by remember { mutableStateOf(false) }
    var approvalBusy by remember { mutableStateOf(false) }

    val attempt = remember(sessionId) { PromptAttempt() }
    val window = remember(sessionId) { ConversationWindowState(pageSize = 8) }
    val fileDraft = remember(sessionId) { FileDraftController(model, scope, context) }
    LaunchedEffect(target?.id) { fileDraft.bindTarget(target) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && target != null) fileDraft.uploadUri(target, uri)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && target != null) fileDraft.uploadUri(target, uri)
    }

    val entries = detail?.entries.orEmpty()
    val pendingPermissions = detail?.pendingPermissions.orEmpty()
    val pendingQuestions = detail?.pendingQuestions.orEmpty()
    val hasLocalOnlyPending = entries.any { it.kind == EntryKind.permission && it.status == "pending" && it.localOnly == true }
    val needsAnswer = pendingPermissions.isNotEmpty() || pendingQuestions.isNotEmpty()

    LaunchedEffect(needsAnswer) {
        if (!needsAnswer) replyInstead = false
    }

    val turns = remember(entries, detail?.artifacts, projectId, sessionId, target?.hasFullAccess, searchQuery) {
        SessionTurn.build(
            entries = entries,
            structuredArtifacts = detail?.artifacts.orEmpty(),
            projectId = projectId,
            sessionId = sessionId,
            fullAccess = target?.hasFullAccess == true,
            search = searchQuery,
        )
    }

    val requiredPendingTurnId = turns.firstOrNull { it.hasPending }?.id
    val slice = remember(turns, window.anchorItemId, requiredPendingTurnId) {
        window.lockInitialAnchorIfNeeded(turns) { it.id }
        window.slice(turns, idSelector = { it.id }, keepingVisible = requiredPendingTurnId)
    }
    val contentSignature = remember(entries, running, detail?.retry) {
        "${entries.size}:${entries.lastOrNull()?.id}:${entries.lastOrNull()?.text?.length}:${entries.lastOrNull()?.status}:$running"
    }

    val parentSession = model.parentSession(hostId, viaHostId, detail?.parentSessionId ?: digest?.parentSessionId)
    val remoteOrigin = detail?.remoteOrigin ?: digest?.remoteOrigin

    fun resolvePeerRoute(rawHostId: String?): Pair<String, String?>? {
        val raw = rawHostId?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (raw == "local" || raw == hostId) return hostId to viaHostId
        val direct = model.targetInfo(raw, null)
        if (direct != null && direct.viaHostId == null) return direct.hostId to null
        val hubId = viaHostId ?: hostId
        val via = model.targetInfo(raw, hubId)
        if (via != null) return via.hostId to via.viaHostId
        val any = model.targetInfo(raw, null)
        if (any != null) return any.hostId to any.viaHostId
        return null
    }

    fun resolveCollabSnapshot(collab: CollabMeta): ResolvedCollabSnapshot {
        val route = if (collab.isDevice) resolvePeerRoute(collab.targetHost?.hostId) else (hostId to viaHostId)
        val list = route?.let { (h, v) -> model.sessions(h, v) }.orEmpty()
        val matched = when {
            !collab.targetSessionId.isNullOrBlank() -> list.firstOrNull { it.id == collab.targetSessionId }
            collab.isDevice && collab.action == "start_session" -> list.firstOrNull { it.remoteOrigin?.collabId == collab.id }
            else -> null
        }
        val resolvedSid = collab.targetSessionId ?: matched?.id
        val resolvedTitle = collab.targetTitle ?: matched?.title
        val resolvedAgent = collab.targetAgentId ?: matched?.agentId
        val liveRunning = collab.isRunning || matched?.running == true
        var canJump = false
        var jumpLabel: String? = null
        if (route != null) {
            when {
                collab.isSessionAction && !resolvedSid.isNullOrBlank() -> {
                    canJump = true
                    jumpLabel = if (collab.isDevice) {
                        if (liveRunning) "实时观看" else "前往查看"
                    } else {
                        if (liveRunning) "实时查看" else "查看子会话"
                    }
                }
                collab.action == "schedule" -> {
                    canJump = true
                    jumpLabel = "查看定时"
                }
                collab.action == "send_attachment" -> {
                    canJump = true
                    jumpLabel = "查看文件"
                }
            }
        }
        return ResolvedCollabSnapshot(
            targetHostId = route?.first,
            targetViaHostId = route?.second,
            sessionId = resolvedSid,
            title = resolvedTitle,
            agentId = resolvedAgent,
            liveRunning = liveRunning,
            canJump = canJump,
            jumpLabel = jumpLabel,
        )
    }

    fun jumpToCollab(collab: CollabMeta) {
        val snap = resolveCollabSnapshot(collab)
        val targetHostId = snap.targetHostId ?: return
        when {
            collab.isSessionAction && !snap.sessionId.isNullOrBlank() -> {
                if (!(targetHostId == hostId && snap.sessionId == sessionId)) {
                    onNavigate(AppRoute.Session(targetHostId, snap.targetViaHostId, snap.sessionId))
                }
            }
            collab.action == "schedule" -> onNavigate(AppRoute.Schedules(targetHostId))
            collab.action == "send_attachment" -> onNavigate(AppRoute.Files(targetHostId))
        }
    }

    val remoteOriginRoute = remoteOrigin?.sessionId?.takeIf(String::isNotBlank)?.let { sid ->
        resolvePeerRoute(remoteOrigin.hostId)?.let { (h, v) -> Triple(h, v, sid) }
    }

    val activeRunningCollabs = if (running) {
        val seen = LinkedHashMap<String, CollabMeta>()
        detail?.collabs.orEmpty().filter { it.isRunning }.forEach { seen[it.id] = it }
        detail?.entries.orEmpty().asReversed().takeWhile { it.kind != EntryKind.user }.forEach { e ->
            val cm = e.collab
            if (e.kind == EntryKind.tool && cm != null && cm.isRunning && cm.id !in seen) seen[cm.id] = cm
        }
        seen.values.toList()
    } else emptyList()

    val leadRunningCollab = activeRunningCollabs.lastOrNull { it.isDevice } ?: activeRunningCollabs.lastOrNull()

    val remoteLinkedSessions = run {
        val byKey = LinkedHashMap<String, RemoteLinkedSession>()
        detail?.collabs.orEmpty().filter { it.isDevice && it.isSessionAction && it.action != "stop_session" }.forEach { cm ->
            val snap = resolveCollabSnapshot(cm)
            val th = snap.targetHostId ?: return@forEach
            val tsid = snap.sessionId ?: return@forEach
            if (th == hostId) return@forEach
            val td = model.sessionDigest(th, snap.targetViaHostId, tsid)
            val item = RemoteLinkedSession(
                hostId = th,
                viaHostId = snap.targetViaHostId,
                hostName = cm.targetHost?.hostName ?: model.targetInfo(th, snap.targetViaHostId)?.name ?: th,
                platform = cm.targetHost?.platform,
                headless = cm.targetHost?.headless,
                sessionId = tsid,
                title = snap.title ?: td?.title ?: cm.role ?: tsid,
                agentId = snap.agentId ?: td?.agentId ?: "codex",
                role = cm.role ?: td?.delegateRole,
                running = snap.liveRunning,
                waiting = td?.needsYou == true,
                failed = cm.isError || td?.tone?.name == "failed",
                updatedAt = td?.updatedAt ?: cm.finishedAt ?: cm.startedAt,
            )
            val prev = byKey[item.id]
            if (prev == null || item.running || item.updatedAt >= prev.updatedAt) byKey[item.id] = item
        }
        byKey.values.sortedWith(
            compareBy<RemoteLinkedSession>({ if (it.waiting) 0 else if (it.running) 1 else if (it.failed) 2 else 3 })
                .thenByDescending { it.updatedAt },
        )
    }

    val collabSnapshots = buildMap<String, ResolvedCollabSnapshot> {
        detail?.collabs.orEmpty().forEach { put(it.id, resolveCollabSnapshot(it)) }
        detail?.entries.orEmpty().forEach { e ->
            val cm = e.collab
            if (e.kind == EntryKind.tool && cm != null && cm.id !in this) {
                put(cm.id, resolveCollabSnapshot(cm))
            }
        }
    }
    val childSessions = model.childSessions(hostId, viaHostId, sessionId)
    val siblingSessions = parentSession?.let { model.childSessions(hostId, viaHostId, it.id) }.orEmpty()
    val workflowGraph = remember(uiTick, hostId, viaHostId, detail, running) {
        detail?.let { model.workflowGraph(hostId, viaHostId, it, running) }
    }
    val workflowNodeCount = workflowGraph?.workers?.size ?: 0
    val lastAssistantSummary = entries.lastOrNull { it.kind == EntryKind.assistant && !it.text.isNullOrBlank() }?.text
    val canReportToParent = parentSession != null && !running && !lastAssistantSummary.isNullOrBlank() && usable

    val deviceFiles = model.deviceFiles(hostId)
    val aiReceipt = model.aiScheduleReceipt(hostId, sessionId)
    val otherPending = model.otherPendingCount(excludingSessionId = sessionId, hostId = hostId)

    fun sendFollowUp() {
        val t = target ?: return
        val trimmed = draft.trim()
        val sentAttachmentIds = fileDraft.attachmentIds.toList()
        if (trimmed.isEmpty() && sentAttachmentIds.isEmpty()) return
        val submittedText = trimmed.ifEmpty { "请查看附件" }
        sending = true
        scope.launch {
            try {
                val base = buildMap<String, JSONValue> {
                    put("expectedHostId", t.hostId.json)
                    put("sessionId", sessionId.json)
                    put("text", submittedText.json)
                    if (sentAttachmentIds.isNotEmpty()) {
                        put("attachmentIds", JSONValue.Array(sentAttachmentIds.map { it.json }))
                    }
                }
                val res = model.sendPromptResult(hostId, viaHostId, attempt.prepare(base))
                // 仅当草稿未被用户在等待回执期间修改时才清空，且仅移除本次已提交的附件（与 iOS 一致）
                if (draft.trim() == trimmed) {
                    draft = ""
                }
                sentAttachmentIds.forEach { fileDraft.remove(it) }
                scrollToBottomToken++
                when {
                    res.steered == true -> model.showToast("bolt.fill", "已实时补充给当前回合")
                    res.queued == true -> {
                        val reasonMsg = when (res.queueReason) {
                            "permission_mismatch" -> "手机授权低于当前回合，已加入队列"
                            "pending_approval" -> "当前回合等待审批，已加入队列"
                            "steerer_deferred" -> "当前回合暂未接收引导，已排入队列"
                            else -> "已加入等待队列"
                        }
                        model.showToast("clock", reasonMsg)
                    }
                }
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            GlassCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                size = 40.dp,
                badgeCount = otherPending,
                onClick = onBack,
            )

            // 居中标题与下拉菜单
            Box(modifier = Modifier.weight(1f)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showTitleMenu = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = detail?.title?.ifBlank { null } ?: digest?.title?.ifBlank { null } ?: "对话",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        val dotColor = when {
                            usable -> c.online
                            target?.online == true -> c.danger
                            else -> c.attentionDot
                        }
                        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                        val branchPart = branchState?.display?.let { " · $it" }.orEmpty()
                        Text(
                            text = (target?.let { "${it.name} · ${it.routeCaption}" } ?: "离线") + branchPart,
                            fontSize = 11.5.sp,
                            color = c.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                DropdownMenu(expanded = showTitleMenu, onDismissRequest = { showTitleMenu = false }) {
                    if (branchState != null && projectId != null) {
                        DropdownMenuItem(
                            text = { Text("查看 Git 改动") },
                            leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                            onClick = { showTitleMenu = false; showChanges = true },
                        )
                        DropdownMenuItem(
                            text = { Text("切换分支 · ${branchState!!.display}") },
                            leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null) },
                            onClick = { showTitleMenu = false; showBranches = true },
                        )
                        HorizontalDivider()
                    }
                    (target?.allowedPermissions ?: listOf(PermissionMode.readonly)).forEach { mode ->
                        DropdownMenuItem(
                            text = { Text("权限：${mode.label}") },
                            trailingIcon = if (mode == permissionMode) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else {
                                null
                            },
                            onClick = {
                                showTitleMenu = false
                                if (mode == PermissionMode.full && permissionMode != PermissionMode.full) {
                                    confirmFullAccess = true
                                } else {
                                    scope.launch { model.updateSession(hostId, viaHostId, sessionId, permissionMode = mode) }
                                }
                            },
                        )
                    }
                    if (deviceFiles.isNotEmpty()) {
                        HorizontalDivider()
                        deviceFiles.take(5).forEach { f ->
                            DropdownMenuItem(
                                text = { Text(f.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                onClick = {
                                    showTitleMenu = false
                                    onNavigate(AppRoute.File(f.hostId, f.viaHostId, f.file.relPath, f.file.name, sessionId = sessionId, worktreePath = activeWorktreePath, projectId = projectId))
                                },
                            )
                        }
                    }
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("删除对话", color = c.danger) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = c.danger) },
                        onClick = {
                            showTitleMenu = false
                            scope.launch {
                                if (model.deleteSession(hostId, viaHostId, sessionId)) onBack()
                            }
                        },
                    )
                }
            }

            // 上下文进度环
            detail?.contextFraction?.let { frac ->
                val pct = (frac * 100).toInt().coerceIn(0, 100)
                val ringColor = if (frac > 0.85) c.attentionDot else c.ink
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { showContextMenu = true },
                    ) {
                        Canvas(modifier = Modifier.size(28.dp)) {
                            drawCircle(color = c.line, style = Stroke(width = 2.5.dp.toPx()))
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = 360f * frac.toFloat(),
                                useCenter = false,
                                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                        Text("$pct", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = ringColor)
                    }
                    DropdownMenu(expanded = showContextMenu, onDismissRequest = { showContextMenu = false }) {
                        DropdownMenuItem(text = { Text("上下文已用 $pct%", fontSize = 12.sp, color = c.ink3) }, enabled = false, onClick = {})
                        DropdownMenuItem(
                            text = { Text("压缩上下文") },
                            leadingIcon = { Icon(Icons.Rounded.Compress, contentDescription = null) },
                            enabled = !running && usable && target?.canConfirmWrites == true,
                            onClick = {
                                showContextMenu = false
                                scope.launch { model.compactSession(hostId, viaHostId, sessionId) }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("切换模型") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                            onClick = { showContextMenu = false; openModelPicker() },
                        )
                    }
                }
            }

            // 更多按钮菜单
            Box {
                GlassCircleButton(
                    icon = Icons.Rounded.MoreHoriz,
                    contentDescription = "更多",
                    size = 40.dp,
                    onClick = { showMoreMenu = true },
                )
                DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                    if (detail != null && workflowNodeCount > 0) {
                        DropdownMenuItem(
                            text = { Text("工作流拓扑（$workflowNodeCount 节点）") },
                            leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null) },
                            onClick = {
                                showMoreMenu = false
                                workflowInitialNodeKey = null
                                showWorkflowTopology = true
                            },
                        )
                    }
                    if (detail != null) {
                        DropdownMenuItem(
                            text = { Text("委派子智能体并行执行…") },
                            leadingIcon = { Icon(Icons.Rounded.Hub, contentDescription = null) },
                            enabled = usable,
                            onClick = {
                                showMoreMenu = false
                                showDelegateSheet = true
                            },
                        )
                        HorizontalDivider()
                    }
                    DropdownMenuItem(
                        text = { Text("文件（${if (deviceFiles.isEmpty()) "无" else "${deviceFiles.size}"}）") },
                        leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                        onClick = { showMoreMenu = false; showFilesSheet = true },
                    )
                    DropdownMenuItem(
                        text = { Text("本机定时任务（${model.scheduleCounts(hostId)?.enabled ?: 0} 启用）") },
                        leadingIcon = { Icon(Icons.Rounded.EventRepeat, contentDescription = null) },
                        onClick = { showMoreMenu = false; onNavigate(AppRoute.Schedules(hostId)) },
                    )
                    DropdownMenuItem(
                        text = { Text("请求与审批（${pendingPermissions.size}）") },
                        leadingIcon = { Icon(Icons.Rounded.PanTool, contentDescription = null) },
                        onClick = {
                            showMoreMenu = false
                            if (pendingPermissions.isNotEmpty()) replyInstead = false else onNavigate(AppRoute.Inbox)
                        },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("模型与思考强度") },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                        onClick = { showMoreMenu = false; openModelPicker() },
                    )
                    if (detail != null && !running) {
                        DropdownMenuItem(
                            text = { Text("压缩上下文") },
                            leadingIcon = { Icon(Icons.Rounded.Compress, contentDescription = null) },
                            enabled = usable && target?.canConfirmWrites == true,
                            onClick = {
                                showMoreMenu = false
                                scope.launch { model.compactSession(hostId, viaHostId, sessionId) }
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("在对话中查找") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        onClick = { showMoreMenu = false; showSearch = !showSearch },
                    )
                    DropdownMenuItem(
                        text = { Text("对话信息") },
                        leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                        onClick = { showMoreMenu = false; showInfoSheet = true },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text("删除对话", color = c.danger) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = c.danger) },
                        onClick = {
                            showMoreMenu = false
                            scope.launch {
                                if (model.deleteSession(hostId, viaHostId, sessionId)) onBack()
                            }
                        },
                    )
                }
            }
        }

        // 隔离 Worktree 紧凑横幅
        if (worktreePath != null) {
            WorktreeBanner(
                branchLabel = worktreeBranch ?: worktreePath.substringAfterLast('/'),
                removed = worktreeRemoved,
                canRemove = !worktreeRemoved && target?.usable == true && target.hasFullAccess && projectId != null,
                onRemoveClick = { showRemoveWorktree = true },
            )
        }

        // 内联搜索栏
        if (showSearch) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("在当前对话中搜索内容…", fontSize = 13.5.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    searchQuery = ""
                    showSearch = false
                }) { Text("取消", color = c.ink2) }
            }
        }

        // 子智能体与跨设备协作导航条
        SessionSubagentBar(
            currentSessionId = sessionId,
            currentRole = detail?.delegateRole ?: digest?.delegateRole,
            parentSession = parentSession,
            siblingSessions = siblingSessions,
            childSessions = childSessions,
            remoteOrigin = remoteOrigin,
            canJumpToRemoteOrigin = remoteOriginRoute != null,
            onJumpToRemoteOrigin = remoteOriginRoute?.let { (h, v, sid) ->
                { onNavigate(AppRoute.Session(h, v, sid)) }
            },
            remoteLinkedSessions = remoteLinkedSessions,
            onOpenRemoteSession = { th, tv, tsid -> onNavigate(AppRoute.Session(th, tv, tsid)) },
            workflowNodeCount = workflowNodeCount,
            onOpenWorkflow = if (detail != null && workflowNodeCount > 0) {
                {
                    workflowInitialNodeKey = null
                    showWorkflowTopology = true
                }
            } else null,
            canReportToParent = canReportToParent,
            reporting = reportingParent,
            onOpenSession = { sid -> onNavigate(AppRoute.Session(hostId, viaHostId, sid)) },
            onReportToParent = {
                val parent = parentSession ?: return@SessionSubagentBar
                val summary = lastAssistantSummary ?: return@SessionSubagentBar
                reportingParent = true
                scope.launch {
                    try {
                        val ok = model.reportToParentSession(
                            hostId = hostId,
                            viaHostId = viaHostId,
                            parentSessionId = parent.id,
                            childTitle = detail?.title ?: digest?.title ?: "子任务",
                            summaryText = summary,
                        )
                        if (ok) onNavigate(AppRoute.Session(hostId, viaHostId, parent.id))
                    } finally {
                        reportingParent = false
                    }
                }
            },
        )

        // 可折叠计划步骤条
        val planSteps = detail?.planSteps.orEmpty()
        if (planSteps.isNotEmpty()) {
            val done = planSteps.count { it.status == "completed" }
            val currentStep = planSteps.firstOrNull { it.status == "in_progress" }?.content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(c.desk)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.card)
                    .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp)),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { planExpanded = !planExpanded }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = if (done == planSteps.size) c.ok else c.orange, modifier = Modifier.size(16.dp))
                    Text(
                        text = "已完成 $done/${planSteps.size} 步骤" + if (!planExpanded && currentStep != null) " · $currentStep" else "",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(if (planExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
                }
                if (planExpanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    ) {
                        planSteps.forEach { step ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                                Icon(
                                    imageVector = when (step.status) {
                                        "completed" -> Icons.Rounded.CheckCircle
                                        "in_progress" -> Icons.Rounded.RadioButtonChecked
                                        else -> Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = when (step.status) {
                                        "completed" -> c.ok
                                        "in_progress" -> c.orange
                                        else -> c.faint
                                    },
                                    modifier = Modifier.size(15.dp).padding(top = 2.dp),
                                )
                                Text(
                                    text = step.content,
                                    fontSize = 13.sp,
                                    color = if (step.status == "completed") c.ink3 else c.ink,
                                    textDecoration = if (step.status == "completed") TextDecoration.LineThrough else TextDecoration.None,
                                )
                            }
                        }
                    }
                }
            }
        }

        // AI 创建定时任务实时回执横幅
        if (aiReceipt != null && target != null) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.attentionTint)
                    .border(0.5.dp, c.attentionRing, RoundedCornerShape(14.dp))
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.EventRepeat, contentDescription = null, tint = c.attentionText, modifier = Modifier.size(16.dp))
                    Text(aiReceipt.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StatusChip("AI 已创建", tone = StatusChipTone.Attention)
                    Switch(
                        checked = aiReceipt.enabled,
                        enabled = aiReceipt.canMutate(target),
                        onCheckedChange = { on ->
                            scope.launch { runCatching { model.toggleSchedule(hostId, viaHostId, aiReceipt.jobId, on) } }
                        },
                    )
                    IconButton(onClick = { model.dismissAiScheduleReceipt(hostId, sessionId) }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = c.ink3, modifier = Modifier.size(15.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${target.name} · ${aiReceipt.scheduleText}", fontSize = 12.sp, color = c.ink2, modifier = Modifier.weight(1f))
                    Text(
                        text = "立即试跑",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.link,
                        modifier = Modifier.clickable {
                            scope.launch {
                                runCatching { model.triggerSchedule(hostId, viaHostId, aiReceipt.jobId) }.onSuccess { r ->
                                    val msg = when {
                                        r.launched == true -> "已启动「${aiReceipt.name}」"
                                        r.queued == true -> "「${aiReceipt.name}」已加入等待队列"
                                        else -> "上一轮仍在运行，本次已跳过"
                                    }
                                    model.showToast("play.circle.fill", msg)
                                }
                            }
                        },
                    )
                    Text(
                        text = "查看本机定时 ›",
                        fontSize = 12.sp,
                        color = c.ink3,
                        modifier = Modifier.clickable { onNavigate(AppRoute.Schedules(hostId)) },
                    )
                }
            }
        }

        // 主聊天时间线
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                detail == null && loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SquareSpinner(size = 26.dp, remote = viaHostId != null)
                    }
                }
                detail == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.ink3, modifier = Modifier.size(34.dp))
                        Text(errorText ?: if (usable) "未找到该对话" else "设备未连接，无法加载对话内容", fontSize = 14.5.sp, color = c.ink2)
                        if (usable) {
                            SolidPrimaryButton(onClick = { scope.launch { model.loadSession(hostId, viaHostId, sessionId) } }, height = 40.dp) {
                                Text("重试")
                            }
                        }
                    }
                }
                else -> {
                    ConversationScrollContainer(
                        conversationKey = "$hostId:$sessionId",
                        hasContent = slice.displayed.isNotEmpty(),
                        contentSignature = contentSignature,
                        scrollToBottomToken = scrollToBottomToken,
                        restoreTopAnchorRequest = restoreAnchorReq,
                        onTapBackground = { focusManager.clearFocus() },
                        onRefresh = { model.loadSession(hostId, viaHostId, sessionId) },
                    ) {
                        if (slice.hiddenCount > 0) {
                            item(key = "load_earlier") {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    QuietButton(onClick = {
                                        val preserved = window.expandEarlier(turns, idSelector = { it.id })
                                        if (preserved != null) {
                                            restoreAnchorReq = ((restoreAnchorReq?.first ?: 0) + 1) to preserved
                                        }
                                    }) {
                                        Text("显示更早的 ${slice.hiddenCount} 轮对话", fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }

                        items(slice.displayed, key = { it.id }) { turn ->
                            SessionTurnView(
                                model = model,
                                hostId = hostId,
                                viaHostId = viaHostId,
                                turn = turn,
                                collabSnapshots = collabSnapshots,
                                onSelectText = { selectableText = it },
                                onOpenFile = { link ->
                                    onNavigate(
                                        AppRoute.File(
                                            hostId = hostId,
                                            viaHostId = viaHostId,
                                            target = link.path,
                                            name = link.name,
                                            sessionId = sessionId,
                                            worktreePath = activeWorktreePath,
                                            projectId = projectId,
                                        ),
                                    )
                                },
                                onJumpCollab = { cm -> jumpToCollab(cm) },
                                onOpenWatchTarget = { wt ->
                                    val route = wt.hostId?.takeIf { it.isNotBlank() && it != "local" && it != hostId }?.let { resolvePeerRoute(it) }
                                    if (route != null) onNavigate(AppRoute.Session(route.first, route.second, wt.sessionId))
                                    else onNavigate(AppRoute.Session(hostId, viaHostId, wt.sessionId))
                                },
                            )
                        }

                        val summary = changesSummary
                        if (!running && searchQuery.isEmpty() && summary != null && summary.changedFiles.isNotEmpty()) {
                            item(key = "git_changes_card") {
                                val adds = summary.changedFiles.sumOf { it.additions ?: 0 }
                                val dels = summary.changedFiles.sumOf { it.deletions ?: 0 }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 12.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("${summary.changedFiles.size}${if (summary.limited) "+" else ""} 个文件有改动", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                        DiffCountBadge(adds, dels)
                                        Spacer(Modifier.weight(1f))
                                        QuietButton(onClick = { showChanges = true }) { Text("审查", fontSize = 12.5.sp) }
                                    }
                                    summary.changedFiles.take(3).forEach { f ->
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(f.path, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            DiffCountBadge(f.additions, f.deletions)
                                        }
                                    }
                                }
                            }
                        }

                        val lastBlock = turns.lastOrNull()?.blocks?.lastOrNull()
                        if (running && !needsAnswer && (detail.retry != null || lastBlock?.showsActivity != true) && searchQuery.isEmpty()) {
                            item(key = "running_indicator") {
                                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    LogoOrbitLoader(
                                        size = 24.dp,
                                        loading = true,
                                        tint = hsocialOrbitColor(remote = viaHostId != null),
                                        backgroundColor = c.card,
                                    ) {
                                        AgentMark(agentId = agentId, size = 14.dp)
                                    }
                                    Text(detail.retry?.label ?: "思考中…", fontSize = 13.sp, color = c.ink3)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 仅限本机确认提示
        if (hasLocalOnlyPending) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(c.warningTint)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.DesktopWindows, contentDescription = null, tint = c.warning, modifier = Modifier.size(16.dp))
                Text("此操作需要在执行电脑上确认", fontSize = 12.5.sp, color = c.warning)
            }
        }

        // 底部区域：审批 Dock / 问题卡 / 输入区
        when {
            pendingPermissions.isNotEmpty() && !replyInstead -> {
                ApprovalDockView(
                    entries = pendingPermissions,
                    agentName = agentName,
                    place = detail?.projectName,
                    canConfirm = usable && target?.canConfirmWrites == true,
                    busy = approvalBusy,
                    onDecide = { entry, decision ->
                        approvalBusy = true
                        scope.launch {
                            try {
                                model.respondPermission(hostId, viaHostId, sessionId, entry, decision)
                            } finally {
                                approvalBusy = false
                            }
                        }
                    },
                    onReplyInstead = { replyInstead = true },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            pendingQuestions.isNotEmpty() && !replyInstead -> {
                QuestionCard(
                    entry = pendingQuestions.first(),
                    submitting = answeringQuestion,
                    onSubmit = { answers ->
                        answeringQuestion = true
                        scope.launch {
                            try {
                                model.answerQuestion(hostId, viaHostId, sessionId, pendingQuestions.first().id, answers)
                            } finally {
                                answeringQuestion = false
                            }
                        }
                    },
                    onReplyInstead = { replyInstead = true },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            else -> {
                // 实时跨设备 / 多智能体协作状态条
                leadRunningCollab?.let { lead ->
                    CollabLiveDock(
                        collab = lead,
                        parallelCount = activeRunningCollabs.size,
                        snapshot = collabSnapshots[lead.id],
                        onJump = { jumpToCollab(lead) },
                    )
                }

                // 等待子智能体横幅
                detail?.watch?.let { watch ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.subtle)
                            .padding(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("等待子智能体结束后自动继续", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.ink, modifier = Modifier.weight(1f))
                            Text(
                                text = if (cancellingWatch) "取消中…" else "取消等待",
                                fontSize = 12.sp,
                                color = c.danger,
                                modifier = Modifier.clickable(enabled = !cancellingWatch) {
                                    cancellingWatch = true
                                    scope.launch {
                                        try {
                                            model.cancelWatch(hostId, viaHostId, sessionId)
                                        } finally {
                                            cancellingWatch = false
                                        }
                                    }
                                },
                            )
                        }
                        if (watch.sessions.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                watch.sessions.forEach { ws ->
                                    Text(
                                        text = ws.title.ifBlank { ws.id },
                                        fontSize = 12.sp,
                                        color = c.link,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(c.card)
                                            .clickable { onNavigate(AppRoute.Session(hostId, viaHostId, ws.id)) }
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 排队消息条
                val queued = detail?.queuedPrompts.orEmpty()
                if (queued.isNotEmpty()) {
                    val supportsSteer = activeAgent?.capabilities?.steering == "supported"
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        queued.forEachIndexed { idx, q ->
                            var showQueueMenu by remember(q.id) { mutableStateOf(false) }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.subtle)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                            ) {
                                Text("#${idx + 1}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ink3)
                                Text(q.text, fontSize = 13.sp, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                val primaryAction = if (supportsSteer && !needsAnswer) "steer" else "interrupt"
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(c.attentionTint)
                                        .clickable { scope.launch { model.queueAction(hostId, viaHostId, sessionId, q.id, primaryAction) } }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = c.attentionText, modifier = Modifier.size(12.dp))
                                    Text(if (primaryAction == "steer") "插队" else "先跑", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
                                }
                                if (idx > 0 || (supportsSteer && !needsAnswer)) {
                                    Box {
                                        Icon(
                                            Icons.Rounded.MoreHoriz,
                                            contentDescription = "更多队列操作",
                                            tint = c.ink3,
                                            modifier = Modifier.size(20.dp).clickable { showQueueMenu = true },
                                        )
                                        DropdownMenu(expanded = showQueueMenu, onDismissRequest = { showQueueMenu = false }) {
                                            DropdownMenuItem(
                                                text = { Text("立即插队引导当前回合") },
                                                onClick = { showQueueMenu = false; scope.launch { model.queueAction(hostId, viaHostId, sessionId, q.id, "steer") } },
                                            )
                                            if (idx > 0) {
                                                DropdownMenuItem(
                                                    text = { Text("置顶到队首（不打断当前）") },
                                                    onClick = { showQueueMenu = false; scope.launch { model.queueAction(hostId, viaHostId, sessionId, q.id, "front") } },
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = { Text("中断当前并立即执行", color = c.danger) },
                                                onClick = { showQueueMenu = false; scope.launch { model.queueAction(hostId, viaHostId, sessionId, q.id, "interrupt") } },
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "撤回",
                                    fontSize = 12.sp,
                                    color = c.ink3,
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            if (model.dequeuePrompt(hostId, viaHostId, sessionId, q.id) && draft.isEmpty()) {
                                                draft = q.text
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }

                // 返回审批提示条
                if (needsAnswer && replyInstead) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.attentionTint)
                            .clickable { replyInstead = false }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(c.attentionDot))
                        Text(if (pendingQuestions.isNotEmpty()) "智能体在等你回答" else "智能体在等你批准", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.attentionText, modifier = Modifier.weight(1f))
                        Text("查看", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.attentionText)
                    }
                }

                val liveFollowup = activeAgent?.capabilities?.steering == "supported"
                ComposerBar(
                    text = draft,
                    onTextChange = { draft = it },
                    placeholder = when {
                        running && liveFollowup -> "追问或补充资料…"
                        running -> "追加指令（会自动排队）"
                        else -> "继续对话…"
                    },
                    agentId = agentId,
                    modelName = modelDisplayName,
                    effortLabel = effort,
                    permissionMode = permissionMode,
                    allowedPermissions = target?.allowedPermissions ?: listOf(PermissionMode.readonly),
                    target = target,
                    projectName = detail?.projectName ?: digest?.projectName,
                    running = running,
                    sending = sending,
                    canSend = usable,
                    attachments = fileDraft.pills,
                    uploadProgress = fileDraft.progress,
                    uploadError = fileDraft.error,
                    onRemoveAttachment = { fileDraft.remove(it) },
                    onCancelUpload = { fileDraft.cancel() },
                    onRetryUpload = { fileDraft.retry() },
                    onPickFile = { filePicker.launch(arrayOf("*/*")) },
                    onPickPhoto = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onOpenInbox = { showInboxPicker = true },
                    onPickWiki = {
                        wikiInitialQuery = ""
                        showWikiPicker = true
                    },
                    onDelegateSubAgent = if (detail != null) {
                        { showDelegateSheet = true }
                    } else null,
                    onChangePermission = { mode ->
                        scope.launch { model.updateSession(hostId, viaHostId, sessionId, permissionMode = mode) }
                    },
                    onTapModel = ::openModelPicker,
                    onSend = ::sendFollowUp,
                    onStop = { scope.launch { model.cancel(hostId, viaHostId, sessionId) } },
                )
            }
        }
    }

    // 弹层集合
    if (showModelPicker) {
        ModelPickerSheet(
            agent = activeAgent,
            installedAgents = installedAgents,
            currentModelId = modelId,
            currentEffort = effort,
            allowAgentSwitch = !running && installedAgents.size > 1,
            switchNote = if (running) "任务结束后可以切换智能体" else null,
            onSelectModel = { mid -> scope.launch { model.updateSession(hostId, viaHostId, sessionId, modelId = mid) } },
            onSelectEffort = { eff -> scope.launch { model.updateSession(hostId, viaHostId, sessionId, effort = eff) } },
            onSelectAgent = { a -> scope.launch { model.updateSession(hostId, viaHostId, sessionId, agentId = a.id, modelId = a.defaultModel, effort = a.defaultEffort) } },
            onDismiss = { showModelPicker = false },
        )
    }

    if (showBranches && target != null && projectId != null) {
        BranchPickerSheet(
            target = target,
            projectId = projectId,
            projectName = detail?.projectName ?: digest?.projectName ?: "项目",
            worktreePath = activeWorktreePath,
            onLoadBranches = { model.gitBranches(target, projectId, worktreePath = activeWorktreePath) },
            onSwitchBranch = { st, kind, name ->
                model.gitSwitch(target, st, kind, name, worktreePath = activeWorktreePath)
                gitRev++
            },
            onDismiss = { showBranches = false },
        )
    }

    if (showChanges && target != null && projectId != null) {
        GitReviewSheet(
            target = target,
            projectId = projectId,
            shared = branchState?.shareGit == true,
            model = model,
            worktreePath = activeWorktreePath,
            onLoadSummary = { model.reviewChanges(target, projectId, worktreePath = activeWorktreePath) },
            onLoadPatch = { rel, staged -> model.reviewChanges<GitDiffPayload>(target, projectId, rel, staged, worktreePath = activeWorktreePath) },
            onMutated = { gitRev++ },
            onDismiss = { showChanges = false },
        )
    }

    if (showRemoveWorktree && target != null && projectId != null && worktreePath != null && !worktreeRemoved) {
        RemoveWorktreeDialog(
            branchName = worktreeBranch ?: worktreePath.substringAfterLast('/'),
            worktreePath = worktreePath,
            onRemove = { deleteBranch, force, confirmDeliverablesLoss ->
                model.gitWorktreeClient(hostId, viaHostId).removeWorktree(
                    projectId = projectId,
                    worktreePath = worktreePath,
                    confirmed = true,
                    deleteBranch = deleteBranch,
                    force = force,
                    confirmDeliverablesLoss = confirmDeliverablesLoss,
                )
                showRemoveWorktree = false
                gitRev++
                model.loadSession(hostId, viaHostId, sessionId)
                model.showToast("trash", "已安全移除 Worktree")
            },
            onDismiss = { showRemoveWorktree = false },
        )
    }

    if (showWikiPicker && target != null) {
        WikiQuickPickerSheet(
            model = model,
            hostId = hostId,
            viaHostId = viaHostId,
            initialQuery = wikiInitialQuery,
            onInsertReference = { formatted ->
                draft = applyWikiReferenceToDraft(draft, formatted)
                showWikiPicker = false
                dismissedWikiTrigger = null
            },
            onDismiss = {
                showWikiPicker = false
                dismissedWikiTrigger = draft
            },
        )
    }

    if (showFilesSheet) {
        ModalBottomSheet(onDismissRequest = { showFilesSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("该设备产出文件", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showFilesSheet = false }) { Text("完成", color = c.link) }
                }
                if (deviceFiles.isEmpty()) {
                    Text("暂无导出文件", fontSize = 14.sp, color = c.ink3, modifier = Modifier.padding(vertical = 24.dp))
                } else {
                    deviceFiles.take(30).forEach { f ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.card)
                                .clickable {
                                    showFilesSheet = false
                                    onNavigate(
                                        AppRoute.File(
                                            hostId = f.hostId,
                                            viaHostId = f.viaHostId,
                                            target = f.file.relPath,
                                            name = f.file.name,
                                            sessionId = sessionId,
                                            worktreePath = activeWorktreePath,
                                            projectId = projectId,
                                        ),
                                    )
                                }
                                .padding(12.dp),
                        ) {
                            Icon(Icons.Rounded.Description, contentDescription = null, tint = c.link, modifier = Modifier.size(20.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(f.file.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${f.file.kindLabel} · ${f.file.sizeText}", fontSize = 12.sp, color = c.ink3)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showInfoSheet) {
        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = c.desk, tonalElevation = 0.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("对话信息", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showInfoSheet = false }) { Text("完成", color = c.link) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp)) {
                    SessionInfoRow("对话标题", detail?.title ?: digest?.title ?: "未命名")
                    SessionInfoRow("执行设备", target?.name ?: hostId)
                    SessionInfoRow("连接方式", target?.routeCaption ?: "离线")
                    SessionInfoRow("项目", detail?.projectName ?: digest?.projectName ?: "无")
                    SessionInfoRow("智能体", agentName)
                    SessionInfoRow("模型", modelDisplayName)
                    SessionInfoRow("思考强度", effort?.takeIf(String::isNotBlank)?.let(::effortDisplay) ?: "默认")
                    SessionInfoRow("手机执行权限", permissionMode.label)
                    SessionInfoRow("消息条数", "${entries.size}")
                    SessionInfoRow("对话 ID", sessionId)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showInboxPicker && target != null) {
        DeviceInboxSheet(model = model, target = target, choose = { fileDraft.addExisting(it) }, onDismiss = { showInboxPicker = false })
    }

    if (showWorkflowTopology && detail != null) {
        WorkflowTopologySheet(
            model = model,
            hostId = hostId,
            viaHostId = viaHostId,
            session = detail,
            parentRunning = running,
            initialNodeKey = workflowInitialNodeKey,
            onOpenFullSession = { th, tv, tsid ->
                showWorkflowTopology = false
                if (!(th == hostId && tsid == sessionId)) {
                    onNavigate(AppRoute.Session(th, tv, tsid))
                }
            },
            onDelegateSubAgent = if (usable) {
                {
                    showWorkflowTopology = false
                    showDelegateSheet = true
                }
            } else null,
            onDismiss = { showWorkflowTopology = false },
        )
    }

    if (showDelegateSheet && detail != null) {
        SubAgentDelegateSheet(
            model = model,
            hostId = hostId,
            viaHostId = viaHostId,
            parentSession = detail,
            installedAgents = installedAgents,
            hasLatestReply = !lastAssistantSummary.isNullOrBlank(),
            onDelegated = { result ->
                showDelegateSheet = false
                val firstCreatedId = result.createdSessionIds.firstOrNull()
                workflowInitialNodeKey = firstCreatedId?.let { "$hostId:$it" }
                showWorkflowTopology = true
            },
            onDismiss = { showDelegateSheet = false },
        )
    }

    selectableText?.let { txt ->
        SelectableTextSheet(text = txt, onDismiss = { selectableText = null })
    }

    if (confirmFullAccess) {
        AlertDialog(
            onDismissRequest = { confirmFullAccess = false },
            title = { Text("在这个对话中使用完全访问？") },
            text = { Text("智能体会直接修改文件和运行命令，不再逐条询问。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmFullAccess = false
                    scope.launch { model.updateSession(hostId, viaHostId, sessionId, permissionMode = PermissionMode.full) }
                }) { Text("使用完全访问") }
            },
            dismissButton = { TextButton(onClick = { confirmFullAccess = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SessionInfoRow(label: String, value: String) {
    val c = Theme.colors
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, fontSize = 13.sp, color = c.ink3)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SessionTurnView(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    turn: SessionTurn,
    collabSnapshots: Map<String, ResolvedCollabSnapshot>,
    onSelectText: (String) -> Unit,
    onOpenFile: (ArtifactLink) -> Unit,
    onJumpCollab: (CollabMeta) -> Unit,
    onOpenWatchTarget: (CollabTargetRef) -> Unit,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        val rendered = remember(turn.blocks) {
            val out = ArrayList<Any>(turn.blocks.size)
            val richBuf = ArrayList<SessionEntry>()
            fun flushRich() {
                if (richBuf.isNotEmpty()) {
                    out.add(richBuf.toList())
                    richBuf.clear()
                }
            }
            for (b in turn.blocks) {
                if (b is ThreadBlock.Collab && b.entry.collab?.isRichAction == true) {
                    richBuf.add(b.entry)
                } else {
                    flushRich()
                    out.add(b)
                }
            }
            flushRich()
            out
        }
        rendered.forEach { item ->
            if (item is List<*>) {
                @Suppress("UNCHECKED_CAST")
                CollabRelayGroup(
                    entries = item as List<SessionEntry>,
                    collabSnapshots = collabSnapshots,
                    onJump = onJumpCollab,
                    onOpenWatchTarget = onOpenWatchTarget,
                )
                return@forEach
            }
            when (val block = item as ThreadBlock) {
                is ThreadBlock.User -> {
                    val e = block.entry
                    val autoLabel = when (e.auto) {
                        "background" -> "后台任务有新消息，自动继续"
                        "update" -> "版本已更新，自动继续之前的任务"
                        else -> null
                    }
                    if (autoLabel != null) {
                        Text(autoLabel, fontSize = 12.sp, color = c.ink3, modifier = Modifier.fillMaxWidth())
                    } else {
                        val raw = BotPresentationCache.userDisplayText(e.text.orEmpty())
                        var showMenu by remember(e.id) { mutableStateOf(false) }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            e.attachments.orEmpty().forEach { att ->
                                val link = ArtifactLink("attachment/${att.id}", att.name)
                                ArtifactRowButton(link = link, onClick = { onOpenFile(link) })
                            }
                            if (raw.isNotEmpty()) {
                                Box {
                                    Text(
                                        text = raw,
                                        fontSize = 15.sp,
                                        lineHeight = 21.sp,
                                        color = c.ink,
                                        modifier = Modifier
                                            .padding(start = 44.dp)
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(c.subtle)
                                            .combinedClickable(onClick = {}, onLongClick = { showMenu = true })
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                    )
                                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("复制内容") },
                                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                            onClick = { showMenu = false; clipboard.setText(AnnotatedString(raw)) },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("自由选择文字") },
                                            leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                            onClick = { showMenu = false; onSelectText(raw) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is ThreadBlock.Assistant -> {
                    val e = block.entry
                    val display = BotPresentationCache.assistantDisplayText(e.text.orEmpty())
                    var showMenu by remember(e.id) { mutableStateOf(false) }
                    if (display.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(onClick = {}, onLongClick = { showMenu = true }),
                        ) {
                            MarkdownText(text = display, isStreaming = e.streaming == true)
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("复制全文") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = { showMenu = false; clipboard.setText(AnnotatedString(display)) },
                                )
                                DropdownMenuItem(
                                    text = { Text("自由选择文字") },
                                    leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null) },
                                    onClick = { showMenu = false; onSelectText(display) },
                                )
                            }
                        }
                    }
                }

                is ThreadBlock.Error -> {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.dangerTint)
                            .border(0.5.dp, c.dangerBorder, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.danger, modifier = Modifier.size(16.dp))
                        Text(block.entry.text?.ifBlank { null } ?: "出错了", fontSize = 13.5.sp, color = c.dangerText)
                    }
                }

                is ThreadBlock.Work -> {
                    WorkGroupView(entries = block.entries)
                }

                is ThreadBlock.Collab -> {
                    val collab = block.entry.collab
                    if (collab != null) {
                        if (collab.isRichAction) {
                            CollabRelayGroup(
                                entries = listOf(block.entry),
                                collabSnapshots = collabSnapshots,
                                onJump = onJumpCollab,
                                onOpenWatchTarget = onOpenWatchTarget,
                            )
                        } else {
                            CollabProbePill(collab = collab)
                        }
                    }
                }

                is ThreadBlock.AnsweredPermission -> {
                    val allowed = block.entry.status == "approved" || block.entry.status == "allowed"
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.subtle)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        StatusChip(if (allowed) "已允许" else "已拒绝", tone = if (allowed) StatusChipTone.Good else StatusChipTone.Attention)
                        Text(block.entry.command.orEmpty(), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                is ThreadBlock.AnsweredQuestion -> {
                    AnsweredQuestionView(entry = block.entry)
                }
            }
        }

        // 产物链接与内联图片
        turn.artifacts.forEach { link ->
            if (link.isImage) {
                InlineRemoteImage(model = model, hostId = hostId, viaHostId = viaHostId, link = link, onClick = { onOpenFile(link) })
            } else {
                ArtifactRowButton(link = link, onClick = { onOpenFile(link) })
            }
        }
    }
}

@Composable
private fun WorkGroupView(entries: List<SessionEntry>) {
    val c = Theme.colors
    var expanded by remember { mutableStateOf(false) }
    val tools = remember(entries) { entries.filter { it.kind == EntryKind.tool } }
    val runningTools = remember(tools) { tools.filter { it.status == "running" } }
    val failedCount = remember(tools) { tools.count { it.status == "failed" || it.status == "error" } }
    val totalDurationMs = remember(tools) { tools.sumOf { it.durationMs ?: 0.0 } }
    val summary = when {
        tools.isEmpty() -> "已思考 · ${entries.size} 步"
        runningTools.isNotEmpty() -> "正在处理 · ${tools.size} 步"
        totalDurationMs >= 1000.0 -> String.format(Locale.US, "已执行 %d 步 · %.1fs", tools.size, totalDurationMs / 1000.0)
        else -> "已执行 ${tools.size} 步"
    }
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.card)
            .border(0.6.dp, c.line, shape),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 11.dp, vertical = 9.dp),
        ) {
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight, contentDescription = null, tint = c.faint, modifier = Modifier.size(15.dp))
            if (tools.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    tools.take(3).forEach { t ->
                        val rt = remember(t.title, t.command) { ToolRuntimeKind.detect(t.title, t.command) }
                        ToolRuntimeTile(
                            runtime = rt,
                            loading = t.status == "running",
                            failed = t.status == "failed" || t.status == "error",
                            size = 20.dp,
                        )
                    }
                }
            }
            Text(summary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            when {
                runningTools.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (tools.isEmpty()) SquareSpinner(size = 12.dp)
                    Text("${runningTools.size} 项执行中", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.attentionText)
                }
                failedCount > 0 -> Text("$failedCount 失败", fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = c.danger)
                else -> Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(15.dp).clip(CircleShape).background(c.okTint),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(10.dp))
                }
            }
        }

        // 折叠态始终露出正在运行的步骤，展开态展示全部步骤
        val visible = if (expanded) entries else runningTools
        visible.forEach { e ->
            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
            when (e.kind) {
                EntryKind.thought, EntryKind.assistant -> {
                    Text(
                        text = e.text.orEmpty(),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = c.ink3,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                EntryKind.tool -> {
                    val rt = remember(e.title, e.command) { ToolRuntimeKind.detect(e.title, e.command) }
                    val isRunning = e.status == "running"
                    val isFailed = e.status == "failed" || e.status == "error"
                    val label = e.command?.takeIf(String::isNotBlank) ?: e.title ?: "工具调用"
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ToolRuntimeTile(runtime = rt, loading = isRunning, failed = isFailed, size = 22.dp)
                                Text(rt.verbLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (isFailed) c.danger else c.ink)
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isFailed) c.dangerText else c.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(c.subtle)
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                                when {
                                    isRunning -> Text("执行中", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.attentionText)
                                    isFailed -> Text("失败", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = c.danger)
                                    else -> {
                                        e.durationMs?.takeIf { it >= 500.0 }?.let { ms ->
                                            Text(String.format(Locale.US, "%.1fs", ms / 1000.0), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = c.faint)
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.size(14.dp).clip(CircleShape).background(c.okTint),
                                        ) {
                                            Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(9.5.dp))
                                        }
                                    }
                                }
                            }
                            if (expanded) {
                                if (!e.command.isNullOrBlank()) {
                                    Text(
                                        text = "$ ${e.command}",
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = c.ink2,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(c.codeBlock)
                                            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(8.dp))
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                                if (!e.output.isNullOrBlank()) {
                                    Text(
                                        text = e.output,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (isFailed) c.dangerText else c.ink3,
                                        maxLines = 6,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(c.codeBlock)
                                            .padding(8.dp),
                                    )
                                }
                            }
                        }
                        if (isRunning) {
                            SubtleBottomShimmer(color = rt.ringColorA, modifier = Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun ArtifactRowButton(link: ArtifactLink, onClick: () -> Unit) {
    val c = Theme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.subtle)
            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
    ) {
        Icon(Icons.Rounded.Description, contentDescription = null, tint = c.link, modifier = Modifier.size(16.dp))
        Text(link.name, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp))
        Icon(Icons.Rounded.Visibility, contentDescription = "预览", tint = c.ink3, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun InlineRemoteImage(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    link: ArtifactLink,
    onClick: () -> Unit,
) {
    val c = Theme.colors
    var bitmap by remember(hostId, link.path) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(hostId, link.path) {
        runCatching {
            val payload = model.readRemoteFile(hostId, viaHostId, link.path)
            val bytes = payload.base64?.let { Base64.getDecoder().decode(it) } ?: return@runCatching
            bitmap = withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = link.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .border(0.5.dp, c.line, RoundedCornerShape(14.dp))
                .clickable(onClick = onClick),
        )
    } else {
        ArtifactRowButton(link = link, onClick = onClick)
    }
}

@Composable
private fun ApprovalDockView(
    entries: List<SessionEntry>,
    agentName: String,
    place: String?,
    canConfirm: Boolean,
    busy: Boolean,
    onDecide: (SessionEntry, String) -> Unit,
    onReplyInstead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    var index by remember { mutableIntStateOf(0) }
    val safeIndex = index.coerceIn(0, entries.lastIndex)
    val current = entries[safeIndex]

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(c.card)
            .border(1.dp, c.attentionDot, RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.PanTool, contentDescription = null, tint = c.attentionDot, modifier = Modifier.size(18.dp))
            Text(
                text = if (current.onceOnly == true) "请确认本次操作" else "$agentName 想执行一项操作",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = c.ink,
                modifier = Modifier.weight(1f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(c.subtle)
                    .clickable(onClick = onReplyInstead)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Rounded.Keyboard, contentDescription = null, tint = c.ink2, modifier = Modifier.size(13.dp))
                Text("改为回复", fontSize = 11.5.sp, color = c.ink2)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 150.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.codeBlock)
                .verticalScroll(rememberScrollState())
                .padding(10.dp),
        ) {
            Text(current.command.orEmpty().ifBlank { "确认执行此操作" }, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace, color = c.ink)
        }

        if (!place.isNullOrBlank()) {
            Text("在 $place 中执行", fontSize = 12.sp, color = c.ink3)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryRingButton(
                enabled = !busy,
                onClick = { onDecide(current, "reject") },
                height = 44.dp,
                modifier = Modifier.weight(1f),
            ) { Text("拒绝") }
            SolidPrimaryButton(
                enabled = !busy && canConfirm,
                onClick = { onDecide(current, "allow_once") },
                height = 44.dp,
                modifier = Modifier.weight(1.3f),
            ) { Text("允许本次") }
        }

        if (current.onceOnly != true && canConfirm) {
            TextButton(
                enabled = !busy,
                onClick = { onDecide(current, "allow_always") },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("本对话内同类操作都允许", fontSize = 13.sp, color = c.ink2)
            }
        }

        if (entries.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), modifier = Modifier.fillMaxWidth()) {
                entries.indices.forEach { i ->
                    Box(
                        modifier = Modifier
                            .size(width = if (i == safeIndex) 16.dp else 7.dp, height = 7.dp)
                            .clip(CircleShape)
                            .background(if (i == safeIndex) c.attentionDot else c.lineControl)
                            .clickable { index = i },
                    )
                }
            }
        }
    }
}
