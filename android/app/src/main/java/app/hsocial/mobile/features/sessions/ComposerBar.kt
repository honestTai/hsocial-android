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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.core.AgentInfo
import app.hsocial.mobile.core.ControlTarget
import app.hsocial.mobile.core.PermissionMode
import app.hsocial.mobile.core.effortDisplay
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.EffortSlider
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SquareSpinner
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.resolveEffortOptions

enum class TaskStarter(
    val title: String,
    val summary: String,
    val prompt: String,
) {
    Review(
        title = "审查代码",
        summary = "按风险列出改动问题",
        prompt = "检查当前 Git 改动，按高/中/低风险列出潜在 Bug、安全隐患与缺失的测试。",
    ),
    Debug(
        title = "修复并验证",
        summary = "复现、修复、补测试",
        prompt = "帮我定位并修复以下问题，先复现再修改，最后补充单元测试并验证通过：",
    ),
    AccountAudit(
        title = "账号复盘",
        summary = "近 7 天表现与选题",
        prompt = "帮我复盘最近 7 天的账号数据表现，总结高互动内容规律并给出下周选题建议。",
    ),
    Slides(
        title = "制作 PPT",
        summary = "可编辑的汇报文稿",
        prompt = "帮我整理一份结构清晰的汇报 PPT 并保存到 exports/ 目录，用反引号标出导出相对路径：",
    ),
}

data class AttachedFilePill(
    val id: String,
    val name: String,
)

/**
 * 统一悬浮输入区（1:1 复刻 iOS ComposerView.swift，供 SessionDetailScreen 与 NewSessionScreen 共用）。
 */
@Composable
fun ComposerBar(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    agentId: String,
    modelName: String,
    effortLabel: String?,
    permissionMode: PermissionMode,
    allowedPermissions: List<PermissionMode>,
    target: ControlTarget?,
    projectName: String? = null,
    showFooter: Boolean = false,
    running: Boolean = false,
    sending: Boolean = false,
    canSend: Boolean = true,
    attachments: List<AttachedFilePill> = emptyList(),
    uploadProgress: Float? = null,
    uploadError: String? = null,
    onRemoveAttachment: (String) -> Unit = {},
    onCancelUpload: () -> Unit = {},
    onRetryUpload: () -> Unit = {},
    onPickFile: (() -> Unit)? = null,
    onPickPhoto: (() -> Unit)? = null,
    onOpenInbox: (() -> Unit)? = null,
    onPickWiki: (() -> Unit)? = null,
    onDelegateSubAgent: (() -> Unit)? = null,
    onChangePermission: (PermissionMode) -> Unit,
    onTapModel: () -> Unit,
    onSend: () -> Unit,
    onStop: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var showPermMenu by remember { mutableStateOf(false) }
    var confirmFullAccess by remember { mutableStateOf(false) }

    val hasText = text.trim().isNotEmpty() || attachments.isNotEmpty()
    val needsWriteHint = permissionMode == PermissionMode.readonly && (
        text.contains("PPT") || text.contains("exports/") || text.contains("修复")
        )

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(c.composerCard)
                .border(
                    width = if (focused) 1.dp else 0.5.dp,
                    color = if (focused) c.attentionRing else c.line,
                    shape = RoundedCornerShape(24.dp),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            // 附件列表 / 上传进度 / 上传报错
            if (attachments.isNotEmpty() || uploadProgress != null || uploadError != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (attachments.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            attachments.forEach { file ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(c.subtle)
                                        .padding(horizontal = 9.dp, vertical = 5.dp),
                                ) {
                                    Icon(Icons.Rounded.Description, contentDescription = null, tint = c.ink3, modifier = Modifier.size(13.dp))
                                    Text(file.name, fontSize = 12.sp, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 140.dp))
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "移除附件",
                                        tint = c.ink3,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onRemoveAttachment(file.id) },
                                    )
                                }
                            }
                        }
                    }
                    if (uploadProgress != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LinearProgressIndicator(progress = { uploadProgress.coerceIn(0f, 1f) }, modifier = Modifier.weight(1f), color = c.orange)
                            Text("${(uploadProgress * 100).toInt()}%", fontSize = 11.5.sp, color = c.ink3)
                            Text("取消", fontSize = 12.sp, color = c.danger, modifier = Modifier.clickable(onClick = onCancelUpload))
                        }
                    }
                    if (!uploadError.isNullOrBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(uploadError, fontSize = 12.sp, color = c.danger, modifier = Modifier.weight(1f))
                            Text("重试", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.link, modifier = Modifier.clickable(onClick = onRetryUpload))
                        }
                    }
                }
            }

            // 只读权限写入提醒
            if (needsWriteHint) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.warningTint)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = if (text.contains("PPT") || text.contains("exports/")) "保存 PPT 需要写入权限。" else "修改代码需要写入权限。",
                        fontSize = 12.sp,
                        color = c.warning,
                        modifier = Modifier.weight(1f),
                    )
                    if (PermissionMode.confirmWrites in allowedPermissions) {
                        Text(
                            text = "切换为写入确认",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.link,
                            modifier = Modifier.clickable { onChangePermission(PermissionMode.confirmWrites) },
                        )
                    }
                }
            }

            // 多行输入框
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                if (text.isEmpty()) {
                    Text(placeholder, fontSize = 15.5.sp, color = c.faint)
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    textStyle = TextStyle(fontSize = 15.5.sp, lineHeight = 22.sp, color = c.ink),
                    cursorBrush = SolidColor(c.orange),
                    maxLines = 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                )
            }

            // 底部控制行
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // + 菜单（附件 + 模板）
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c.subtle)
                            .clickable { showPlusMenu = true },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "添加文件或插入指令", tint = c.ink, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = showPlusMenu, onDismissRequest = { showPlusMenu = false }) {
                        val canAttach = target?.usable == true && uploadProgress == null && attachments.size < 6
                        if (target != null) {
                            if (onPickFile != null) {
                                DropdownMenuItem(
                                    text = { Text("添加文件") },
                                    leadingIcon = { Icon(Icons.Rounded.Description, contentDescription = null) },
                                    enabled = canAttach && target.canConfirmWrites,
                                    onClick = { showPlusMenu = false; onPickFile() },
                                )
                            }
                            if (onPickPhoto != null) {
                                DropdownMenuItem(
                                    text = { Text("从相册选择") },
                                    leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                                    enabled = canAttach && target.canConfirmWrites,
                                    onClick = { showPlusMenu = false; onPickPhoto() },
                                )
                            }
                            if (onOpenInbox != null) {
                                DropdownMenuItem(
                                    text = { Text("从设备收件箱选择") },
                                    leadingIcon = { Icon(Icons.Rounded.Inbox, contentDescription = null) },
                                    enabled = canAttach,
                                    onClick = { showPlusMenu = false; onOpenInbox() },
                                )
                            }
                            if (onPickWiki != null) {
                                DropdownMenuItem(
                                    text = { Text("引用 Wiki 词条") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                                    enabled = target.usable,
                                    onClick = {
                                        showPlusMenu = false
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                        onPickWiki()
                                    },
                                )
                            }
                            HorizontalDivider()
                        }
                        if (onDelegateSubAgent != null) {
                            DropdownMenuItem(
                                text = { Text("委派子智能体并行执行…") },
                                leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null) },
                                enabled = target?.usable == true,
                                onClick = { showPlusMenu = false; onDelegateSubAgent() },
                            )
                            HorizontalDivider()
                        }
                        DropdownMenuItem(
                            text = { Text("总结当前进展") },
                            onClick = {
                                showPlusMenu = false
                                onTextChange("总结当前进展并给出下一步建议")
                            },
                        )
                        TaskStarter.entries.forEach { starter ->
                            DropdownMenuItem(
                                text = { Text(starter.title) },
                                onClick = {
                                    showPlusMenu = false
                                    onTextChange(starter.prompt)
                                },
                            )
                        }
                    }
                }

                // 权限模式按钮
                Box {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c.subtle)
                            .clickable { showPermMenu = true },
                    ) {
                        Icon(
                            imageVector = when (permissionMode) {
                                PermissionMode.readonly -> Icons.Rounded.Lock
                                PermissionMode.confirmWrites -> Icons.Rounded.VerifiedUser
                                PermissionMode.full -> Icons.Rounded.Bolt
                            },
                            contentDescription = permissionMode.label,
                            tint = when (permissionMode) {
                                PermissionMode.readonly -> c.ink3
                                PermissionMode.confirmWrites -> c.ok
                                PermissionMode.full -> c.orange
                            },
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    DropdownMenu(expanded = showPermMenu, onDismissRequest = { showPermMenu = false }) {
                        allowedPermissions.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label) },
                                trailingIcon = if (mode == permissionMode) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else {
                                    null
                                },
                                onClick = {
                                    showPermMenu = false
                                    if (mode == PermissionMode.full && permissionMode != PermissionMode.full) {
                                        confirmFullAccess = true
                                    } else {
                                        onChangePermission(mode)
                                    }
                                },
                            )
                        }
                        if (PermissionMode.full !in allowedPermissions) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("更高权限需在电脑的设备页开启", fontSize = 12.sp, color = c.ink3) },
                                enabled = false,
                                onClick = {},
                            )
                        }
                    }
                }

                if (focused) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c.subtle)
                            .clickable { focusManager.clearFocus() },
                    ) {
                        Icon(Icons.Rounded.KeyboardHide, contentDescription = "收起键盘", tint = c.ink2, modifier = Modifier.size(16.dp))
                    }
                }

                // 模型与思考强度胶囊：独占中间全部弹性空间，短文案紧贴、超长才靠右侧优雅省略
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(c.subtle)
                            .clickable {
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                                onTapModel()
                            }
                            .padding(horizontal = 9.dp),
                    ) {
                        AgentMark(agentId, size = 15.dp)
                        val eff = effortLabel?.takeIf(String::isNotBlank)?.let(::effortDisplay)
                        val label = if (eff != null) "$modelName · $eff" else modelName
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(15.dp))
                    }
                }

                // 运行中且有草稿时，同时显示停止按钮与发送按钮
                if (running && hasText && onStop != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(c.inkFill)
                            .clickable(onClick = onStop),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "停止", tint = c.onInkFill, modifier = Modifier.size(16.dp))
                    }
                }

                // 主操作按钮：停止 或 发送
                if (running && !hasText && onStop != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(c.inkFill)
                            .clickable(onClick = onStop),
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = "停止", tint = c.onInkFill, modifier = Modifier.size(17.dp))
                    }
                } else {
                    val sendEnabled = canSend && hasText && !sending
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (sendEnabled) c.orange else c.subtle)
                            .clickable(enabled = sendEnabled) {
                                focusManager.clearFocus()
                                onSend()
                            },
                    ) {
                        if (sending) {
                            SquareSpinner(size = 16.dp, tint = Color.White, strokeWidth = 1.8.dp)
                        } else {
                            Icon(
                                Icons.Rounded.ArrowUpward,
                                contentDescription = "发送",
                                tint = if (sendEnabled) Color.White else c.faint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        if (showFooter && !focused && target != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            ) {
                HostGlyph(target.platform, size = 12.dp, tint = c.ink3)
                Text(target.name, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!projectName.isNullOrBlank()) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(0xFF3DAAF5), modifier = Modifier.size(12.dp))
                    Text(projectName, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (target.online) c.online else c.faint))
                val statusText = when {
                    !target.online -> "离线"
                    target.latencyMs != null -> "${target.latencyMs} ms"
                    else -> "已连接"
                }
                Text(statusText, fontSize = 11.5.sp, color = c.ink3)
            }
        }
    }

    if (confirmFullAccess) {
        AlertDialog(
            onDismissRequest = { confirmFullAccess = false },
            title = { Text("在这个对话中使用完全访问？") },
            text = { Text("智能体会直接修改文件和运行命令，不再逐条询问。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmFullAccess = false
                    onChangePermission(PermissionMode.full)
                }) { Text("使用完全访问") }
            },
            dismissButton = {
                TextButton(onClick = { confirmFullAccess = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 模型与思考强度选择弹层（1:1 复刻 iOS ModelPickerPopover / ModelPickerSheet）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPickerSheet(
    agent: AgentInfo?,
    installedAgents: List<AgentInfo>,
    currentModelId: String,
    currentEffort: String?,
    allowAgentSwitch: Boolean,
    switchNote: String? = null,
    onSelectModel: (String) -> Unit,
    onSelectEffort: (String) -> Unit,
    onSelectAgent: (AgentInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp
    var showAllModels by remember(agent?.id) { mutableStateOf(false) }
    var pickingAgent by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    LaunchedEffect(allowAgentSwitch) {
        if (!allowAgentSwitch) pickingAgent = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        dragHandle = { BottomSheetDefaults.DragHandle(color = c.lineControl) },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (pickingAgent) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("选择智能体", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { pickingAgent = false }) { Text("返回模型", color = c.link) }
                }
                installedAgents.forEach { item ->
                    val active = item.id == agent?.id
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) c.primaryFill else c.card)
                            .border(0.5.dp, if (active) c.ink else c.lineSubtle, RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectAgent(item)
                                pickingAgent = false
                            }
                            .padding(12.dp),
                    ) {
                        AgentMark(item.id, size = 22.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            val cap = item.capabilities?.summary.orEmpty()
                            if (cap.isNotEmpty()) Text(cap, fontSize = 11.5.sp, color = c.ink3)
                        }
                        if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(agent?.name ?: "模型与思考强度", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        val cap = agent?.capabilities?.summary.orEmpty()
                        if (cap.isNotEmpty()) Text(cap, fontSize = 11.5.sp, color = c.ink3)
                    }
                    if (allowAgentSwitch && installedAgents.size > 1) {
                        QuietButton(onClick = { pickingAgent = true }) {
                            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text("换智能体…", fontSize = 12.5.sp, modifier = Modifier.padding(start = 4.dp))
                        }
                    }
                }

                if (!switchNote.isNullOrBlank()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.subtle)
                            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        SquareSpinner(size = 12.dp)
                        Text(switchNote, fontSize = 12.sp, color = c.ink2)
                    }
                }

                val models = agent?.models.orEmpty()
                val visibleModels = remember(models, currentModelId, showAllModels) {
                    if (showAllModels || models.size <= 4) models
                    else {
                        val top = models.take(4).toMutableList()
                        val cur = models.firstOrNull { it.id == currentModelId }
                        if (cur != null && top.none { it.id == cur.id }) {
                            top[top.lastIndex] = cur
                        }
                        top
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    visibleModels.forEach { m ->
                        val active = m.id == currentModelId
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (active) c.primaryFill else c.card)
                                .border(0.5.dp, if (active) c.ink else c.lineSubtle, RoundedCornerShape(14.dp))
                                .clickable { onSelectModel(m.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.name, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                if (!m.description.isNullOrBlank()) {
                                    Text(m.description, fontSize = 12.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (!showAllModels && models.size > visibleModels.size) {
                        TextButton(onClick = { showAllModels = true }) {
                            Text("更多模型（+${models.size - visibleModels.size}）", color = c.link)
                        }
                    }
                }

                val activeModel = agent?.model(currentModelId)
                val effortOptions = remember(activeModel, agent) {
                    resolveEffortOptions(agent, currentModelId)
                }
                if (effortOptions.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.card)
                            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        EffortSlider(
                            options = effortOptions,
                            selectedEffort = currentEffort,
                            defaultEffort = activeModel?.defaultEffort ?: agent?.defaultEffort,
                            allowAuto = false,
                            compact = false,
                            enabled = true,
                            label = "思考强度",
                            onSelect = { next -> if (next != null) onSelectEffort(next) },
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(activeModel?.name ?: "默认模型", fontSize = 12.5.sp, color = c.ink3, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("完成", fontWeight = FontWeight.SemiBold, color = c.link) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
