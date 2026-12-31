package app.hsocial.mobile.features.sessions

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.PermissionMode
import app.hsocial.mobile.core.PromptAttempt
import app.hsocial.mobile.core.WikiQuickTrigger
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.GlassCircleButton
import app.hsocial.mobile.designsystem.IconTile
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.features.files.DeviceInboxSheet
import app.hsocial.mobile.features.files.FileDraftController
import app.hsocial.mobile.features.wiki.WikiQuickPickerSheet
import app.hsocial.mobile.features.wiki.applyWikiReferenceToDraft
import kotlinx.coroutines.launch

/**
 * 新对话页面（1:1 复刻 iOS NewSessionView.swift）：
 * 选择文件夹、Git 分支、智能体、模型与思考强度，发送首条消息时按 clientRequestId 幂等创建会话。
 */
@Composable
fun NewSessionScreen(
    model: AppModel,
    hostId: String,
    initialProjectId: String?,
    initialProjectName: String?,
    initialPrompt: String = "",
    onCreated: (viaHostId: String?, sessionId: String) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("hsocial", Context.MODE_PRIVATE) }
    val uiTick by model.uiTick.collectAsState()

    val target = model.targetInfo(hostId, null)
    val projects = model.projects[hostId].orEmpty()
    val agentsResp = target?.let { model.agentsResponse(it.hostId, it.viaHostId) }
    val installed = agentsResp?.installed.orEmpty()

    var projectId by remember(hostId, initialProjectId) { mutableStateOf(initialProjectId) }
    var prompt by remember { mutableStateOf(initialPrompt) }
    var selectedAgentId by remember(hostId) { mutableStateOf(prefs.getString("task.$hostId.agent", null).orEmpty()) }
    var selectedModelId by remember(hostId) { mutableStateOf(prefs.getString("task.$hostId.model", null).orEmpty()) }
    var selectedEffort by remember(hostId) { mutableStateOf(prefs.getString("task.$hostId.effort", null)) }
    var permissionMode by remember(hostId) {
        mutableStateOf(
            PermissionMode.from(prefs.getString("task.$hostId.permission", null)) ?: PermissionMode.confirmWrites,
        )
    }

    var loading by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var showFolderMenu by remember { mutableStateOf(false) }
    var showBranchPicker by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var showInboxPicker by remember { mutableStateOf(false) }
    var showWikiPicker by remember { mutableStateOf(false) }
    var wikiInitialQuery by remember { mutableStateOf("") }
    var dismissedWikiTrigger by remember { mutableStateOf<String?>(null) }
    var useWorktree by remember(hostId) { mutableStateOf(false) }
    var worktreeBranch by remember(hostId) { mutableStateOf("") }

    val attempt = remember { PromptAttempt() }
    val fileDraft = remember(hostId) { FileDraftController(model, scope, context) }
    LaunchedEffect(target?.id) { fileDraft.bindTarget(target) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && target != null) fileDraft.uploadUri(target, uri)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && target != null) fileDraft.uploadUri(target, uri)
    }

    val project = projects.firstOrNull { it.id == projectId }
    val folderName = project?.name ?: initialProjectName.takeIf { projectId != null }
    val canUseWorktree = project?.isGit == true && target?.hasFullAccess == true

    LaunchedEffect(canUseWorktree) {
        if (!canUseWorktree) {
            useWorktree = false
            worktreeBranch = ""
        }
    }

    LaunchedEffect(prompt, target?.usable) {
        val detected = WikiQuickTrigger.detect(prompt)
        if (detected == null) {
            dismissedWikiTrigger = null
        } else if (target?.usable == true && !showWikiPicker && dismissedWikiTrigger != prompt) {
            wikiInitialQuery = detected
            showWikiPicker = true
        }
    }

    LaunchedEffect(hostId, target?.usable, revision) {
        val t = target ?: return@LaunchedEffect
        if (!t.usable) return@LaunchedEffect
        loading = true
        try {
            model.ensureAgentsLoaded(t.hostId, t.viaHostId)
            model.loadProjects(t)
        } catch (_: Exception) {
        } finally {
            loading = false
        }
    }

    // 初始选中智能体与模型
    LaunchedEffect(installed, agentsResp?.defaultAgent, projectId) {
        if (installed.isEmpty()) return@LaunchedEffect
        if (selectedAgentId.isEmpty() || installed.none { it.id == selectedAgentId }) {
            val latestSameProject = target?.let { t ->
                model.sessions(t.hostId, t.viaHostId).firstOrNull { it.projectId == projectId }
            }
            val chosen = installed.firstOrNull { it.id == latestSameProject?.agentId }
                ?: installed.firstOrNull { it.id == agentsResp?.defaultAgent }
                ?: installed.first()
            selectedAgentId = chosen.id
            selectedModelId = chosen.defaultModel
            selectedEffort = chosen.defaultEffort
        }
        val activeAgent = installed.firstOrNull { it.id == selectedAgentId }
        if (activeAgent != null && (selectedModelId.isEmpty() || activeAgent.models.none { it.id == selectedModelId })) {
            selectedModelId = activeAgent.defaultModel
        }
    }

    // 权限模式不得高于目标主机上限
    val effectivePermission = target?.mobilePermission(permissionMode) ?: PermissionMode.readonly
    val activeAgent = installed.firstOrNull { it.id == selectedAgentId } ?: installed.firstOrNull()
    val modelDisplayName = activeAgent?.model(selectedModelId)?.name ?: selectedModelId.ifEmpty { "默认" }

    val issue: String? = when {
        target == null || !target.usable -> "设备离线，重新连接后可以发送。"
        !loading && installed.isEmpty() -> "请先在这台设备上安装并登录一个智能体。"
        projectId != null && project != null && project.exists == false -> "文件夹已移除或无法访问，请重新选择。"
        else -> null
    }

    fun send() {
        val t = target ?: return
        val agent = activeAgent ?: return
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() && fileDraft.attachmentIds.isEmpty()) return
        sending = true
        sendError = null
        scope.launch {
            try {
                val sid = if (useWorktree && canUseWorktree) {
                    val created = model.createSession(
                        hostId = t.hostId,
                        viaHostId = t.viaHostId,
                        title = trimmed.take(48).ifEmpty { "新对话" },
                        agentId = agent.id,
                        modelId = selectedModelId,
                        projectId = projectId,
                        effort = selectedEffort,
                        permissionMode = effectivePermission,
                        useWorktree = true,
                        worktreeBranch = worktreeBranch.trim().ifEmpty { null },
                    )
                    val followUpBase = buildMap<String, JSONValue> {
                        put("expectedHostId", t.hostId.json)
                        put("sessionId", created.id.json)
                        put("text", trimmed.ifEmpty { "请查看附件" }.json)
                        if (fileDraft.attachmentIds.isNotEmpty()) {
                            put("attachmentIds", JSONValue.Array(fileDraft.attachmentIds.map { it.json }))
                        }
                    }
                    runCatching { model.sendPrompt(t.hostId, t.viaHostId, attempt.prepare(followUpBase)) }
                        .onFailure { e ->
                            model.showToast("exclamationmark.triangle.fill", e.message ?: "首条消息发送失败，已进入新会话", true)
                        }
                    created.id
                } else {
                    val base = buildMap<String, JSONValue> {
                        put("expectedHostId", t.hostId.json)
                        put("agentId", agent.id.json)
                        if (selectedModelId.isNotEmpty()) put("modelId", selectedModelId.json)
                        selectedEffort?.takeIf(String::isNotBlank)?.let { put("effort", it.json) }
                        projectId?.takeIf(String::isNotBlank)?.let { put("projectId", it.json) }
                        put("permissionMode", effectivePermission.rawValue.json)
                        put("text", trimmed.ifEmpty { "请查看附件" }.json)
                        if (fileDraft.attachmentIds.isNotEmpty()) {
                            put("attachmentIds", JSONValue.Array(fileDraft.attachmentIds.map { it.json }))
                        }
                    }
                    val payload = attempt.prepare(base)
                    model.sendPrompt(t.hostId, t.viaHostId, payload)
                }
                prefs.edit()
                    .putString("task.$hostId.agent", agent.id)
                    .putString("task.$hostId.model", selectedModelId)
                    .putString("task.$hostId.effort", selectedEffort)
                    .putString("task.$hostId.permission", effectivePermission.rawValue)
                    .apply()
                onCreated(t.viaHostId, sid)
            } catch (e: Exception) {
                sendError = e.message ?: "发送失败"
            } finally {
                sending = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.desk)
            .imePadding(),
    ) {
        // 顶栏
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            GlassCircleButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                size = 42.dp,
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("新对话", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (target?.online == true) c.online else c.faint))
                    Text(
                        text = target?.let { "${it.name} · ${it.routeCaption}" } ?: "离线",
                        fontSize = 12.sp,
                        color = c.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            item {
                Text("想完成什么？", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = c.ink)
            }

            // 文件夹 + Git 分支胶囊
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(c.card)
                                .border(0.5.dp, c.line, CircleShape)
                                .clickable { showFolderMenu = true }
                                .padding(horizontal = 12.dp),
                        ) {
                            Icon(
                                imageVector = if (folderName == null) Icons.AutoMirrored.Rounded.Chat else Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (folderName == null) c.icon else Color(0xFF3DAAF5),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(folderName ?: "不使用文件夹", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(16.dp))
                        }
                        DropdownMenu(expanded = showFolderMenu, onDismissRequest = { showFolderMenu = false }) {
                            projects.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p.name) },
                                    enabled = p.exists != false,
                                    onClick = {
                                        showFolderMenu = false
                                        projectId = p.id
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("不使用文件夹") },
                                onClick = {
                                    showFolderMenu = false
                                    projectId = null
                                },
                            )
                        }
                    }

                    if (project?.isGit == true) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(c.card)
                                .border(0.5.dp, c.line, CircleShape)
                                .clickable { showBranchPicker = true }
                                .padding(horizontal = 12.dp),
                        ) {
                            Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(14.dp))
                            Text(project.branch ?: "HEAD", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink)
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
                        }
                    }
                }
            }

            // 隔离 Worktree 分支开关（仅 Git 项目 + FULL 权限）
            if (canUseWorktree) {
                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.card)
                            .border(0.5.dp, c.line, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink2, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("隔离 Worktree 分支", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                Text("在独立工作树目录开发，不干扰主分支工作区", fontSize = 12.sp, color = c.ink3)
                            }
                            Switch(checked = useWorktree, onCheckedChange = { useWorktree = it })
                        }
                        if (useWorktree) {
                            OutlinedTextField(
                                value = worktreeBranch,
                                onValueChange = { worktreeBranch = it },
                                label = { Text("分支名（可选）") },
                                placeholder = { Text("留空自动生成新分支") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (issue != null || sendError != null) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.warningTint)
                            .padding(14.dp),
                    ) {
                        Text(sendError ?: issue!!, fontSize = 13.5.sp, color = if (sendError != null) c.danger else c.warning)
                        if (target?.usable == true) {
                            QuietButton(onClick = { revision++ }) { Text("刷新") }
                        }
                    }
                }
            } else if (loading && installed.isEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SquareSpinner(size = 16.dp)
                        Text("正在读取设备上的智能体…", fontSize = 13.5.sp, color = c.ink3)
                    }
                }
            }

            if (project != null && project.shareExports != true && prompt.contains("PPT")) {
                item {
                    Text(
                        text = "项目导出暂未共享。要从手机查看文件，请在执行设备的「项目」中开启 exports/ 共享。",
                        fontSize = 12.5.sp,
                        color = c.ink3,
                    )
                }
            }

            // 智能体选择网格
            if (installed.isNotEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("智能体", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                        val rows = installed.chunked(if (installed.size <= 2) 2 else 3)
                        rows.forEach { rowAgents ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                rowAgents.forEach { a ->
                                    val selected = a.id == activeAgent?.id
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                                        modifier = Modifier
                                            .weight(1f)
                                            .defaultMinSize(minHeight = 86.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(c.card)
                                            .border(
                                                width = if (selected) 1.5.dp else 0.5.dp,
                                                color = if (selected) c.ink else c.line,
                                                shape = RoundedCornerShape(18.dp),
                                            )
                                            .clickable {
                                                selectedAgentId = a.id
                                                selectedModelId = a.defaultModel
                                                selectedEffort = a.defaultEffort
                                            }
                                            .padding(10.dp),
                                    ) {
                                        AgentMark(a.id, size = 28.dp)
                                        Text(a.name, fontSize = 13.5.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                repeat((if (installed.size <= 2) 2 else 3) - rowAgents.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            // 常用任务卡片
            if (prompt.isEmpty()) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("常用任务", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                        val starters = TaskStarter.entries.chunked(2)
                        starters.forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                pair.forEach { item ->
                                    val (icon, tint) = when (item) {
                                        TaskStarter.Review -> Icons.Rounded.Code to c.link
                                        TaskStarter.Debug -> Icons.Rounded.Build to c.orange
                                        TaskStarter.AccountAudit -> Icons.Rounded.BarChart to c.ok
                                        TaskStarter.Slides -> Icons.Rounded.Slideshow to c.violet
                                    }
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(c.card)
                                            .border(0.5.dp, c.line, RoundedCornerShape(18.dp))
                                            .clickable { prompt = item.prompt }
                                            .padding(14.dp),
                                    ) {
                                        IconTile(icon, tint, size = 34.dp)
                                        Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                        Text(item.summary, fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 底部输入区
        ComposerBar(
            text = prompt,
            onTextChange = { prompt = it },
            placeholder = "描述想完成的任务…",
            agentId = activeAgent?.id ?: "codex",
            modelName = modelDisplayName,
            effortLabel = selectedEffort,
            permissionMode = effectivePermission,
            allowedPermissions = target?.allowedPermissions ?: listOf(PermissionMode.readonly),
            target = target,
            projectName = folderName,
            showFooter = true,
            sending = sending,
            canSend = target?.usable == true && activeAgent != null && issue == null,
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
            onChangePermission = { permissionMode = it },
            onTapModel = {
                focusManager.clearFocus(force = true)
                keyboardController?.hide()
                showModelPicker = true
            },
            onSend = ::send,
        )
    }

    if (showBranchPicker && target != null && project != null) {
        BranchPickerSheet(
            target = target,
            projectId = project.id,
            projectName = project.name,
            onLoadBranches = { model.gitBranches(target, project.id) },
            onSwitchBranch = { st, kind, name ->
                model.gitSwitch(target, st, kind, name)
                revision++
            },
            onDismiss = { showBranchPicker = false },
        )
    }

    if (showModelPicker) {
        ModelPickerSheet(
            agent = activeAgent,
            installedAgents = installed,
            currentModelId = selectedModelId,
            currentEffort = selectedEffort,
            allowAgentSwitch = installed.size > 1,
            onSelectModel = { selectedModelId = it },
            onSelectEffort = { selectedEffort = it },
            onSelectAgent = { a ->
                selectedAgentId = a.id
                selectedModelId = a.defaultModel
                selectedEffort = a.defaultEffort
            },
            onDismiss = { showModelPicker = false },
        )
    }

    if (showInboxPicker && target != null) {
        DeviceInboxSheet(
            model = model,
            target = target,
            choose = { fileDraft.addExisting(it) },
            onDismiss = { showInboxPicker = false },
        )
    }

    if (showWikiPicker && target != null) {
        WikiQuickPickerSheet(
            model = model,
            hostId = target.hostId,
            viaHostId = target.viaHostId,
            initialQuery = wikiInitialQuery,
            onInsertReference = { formatted ->
                prompt = applyWikiReferenceToDraft(prompt, formatted)
                showWikiPicker = false
                dismissedWikiTrigger = null
            },
            onDismiss = {
                showWikiPicker = false
                dismissedWikiTrigger = prompt
            },
        )
    }
}
