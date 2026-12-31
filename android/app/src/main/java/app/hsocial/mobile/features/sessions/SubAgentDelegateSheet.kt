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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Warning
import app.hsocial.mobile.designsystem.SquareSpinner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.AgentInfo
import app.hsocial.mobile.core.SessionDetail
import app.hsocial.mobile.core.sessions.DelegateSubAgentsResult
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.EffortSlider
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.resolveEffortOptions
import kotlinx.coroutines.launch

/**
 * 子智能体并行委派弹层（对齐 PC v0.8.1 SubAgentDelegateComposer）：
 * 支持并行副本选择（×1 / ×2 / ×3）、Agent 芯片、模型下拉、EffortSlider、
 * 角色标签输入、多行任务输入、附带父会话最新回复上下文开关，提交调用 model.delegateSubAgents。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubAgentDelegateSheet(
    model: AppModel,
    hostId: String,
    viaHostId: String?,
    parentSession: SessionDetail,
    installedAgents: List<AgentInfo>,
    hasLatestReply: Boolean,
    onDelegated: (DelegateSubAgentsResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(hostId, viaHostId) {
        model.ensureAgentsLoaded(hostId, viaHostId)
    }

    var copies by remember(parentSession.id) { mutableIntStateOf(1) }
    var selectedAgentId by remember(parentSession.id) {
        mutableStateOf(
            installedAgents.firstOrNull { it.id == parentSession.agentId }?.id
                ?: installedAgents.firstOrNull()?.id
                ?: parentSession.agentId,
        )
    }
    var selectedModelId by remember(parentSession.id) {
        mutableStateOf(
            if (selectedAgentId == parentSession.agentId && parentSession.modelId.isNotBlank()) {
                parentSession.modelId
            } else {
                installedAgents.firstOrNull { it.id == selectedAgentId }?.defaultModel.orEmpty()
            },
        )
    }
    var selectedEffort by remember(parentSession.id) {
        mutableStateOf(
            if (selectedAgentId == parentSession.agentId) {
                parentSession.effort
            } else {
                installedAgents.firstOrNull { it.id == selectedAgentId }?.defaultEffort
            },
        )
    }
    var roleText by remember(parentSession.id) { mutableStateOf("") }
    var promptText by remember(parentSession.id) { mutableStateOf("") }
    var includeLastContext by remember(parentSession.id) { mutableStateOf(hasLatestReply) }
    var showModelMenu by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // 异步拉取到智能体列表时同步默认选中
    LaunchedEffect(installedAgents) {
        if (installedAgents.isEmpty()) return@LaunchedEffect
        val match = installedAgents.firstOrNull { it.id == selectedAgentId }
        if (match == null) {
            val chosen = installedAgents.firstOrNull { it.id == parentSession.agentId } ?: installedAgents.first()
            selectedAgentId = chosen.id
            selectedModelId = if (chosen.id == parentSession.agentId && parentSession.modelId.isNotBlank()) {
                parentSession.modelId
            } else {
                chosen.defaultModel
            }
            selectedEffort = if (chosen.id == parentSession.agentId) {
                parentSession.effort
            } else {
                chosen.model(selectedModelId)?.defaultEffort ?: chosen.defaultEffort
            }
        } else if (selectedModelId.isBlank() || match.models.none { it.id == selectedModelId }) {
            selectedModelId = match.defaultModel
        }
    }

    val activeAgent = installedAgents.firstOrNull { it.id == selectedAgentId } ?: installedAgents.firstOrNull()
    val activeModel = activeAgent?.model(selectedModelId)
    val effortOptions = remember(activeAgent, selectedModelId) {
        resolveEffortOptions(activeAgent, selectedModelId)
    }
    val modelDisplayName = activeModel?.name ?: selectedModelId.ifBlank { "默认模型" }
    val canSubmit = promptText.trim().isNotEmpty() && !submitting

    fun submit() {
        val trimmed = promptText.trim()
        if (trimmed.isEmpty() || submitting) return
        submitting = true
        errorText = null
        scope.launch {
            try {
                val res = model.delegateSubAgents(
                    hostId = hostId,
                    viaHostId = viaHostId,
                    parentSessionId = parentSession.id,
                    copies = copies,
                    agentId = selectedAgentId.takeIf(String::isNotBlank),
                    modelId = selectedModelId.takeIf(String::isNotBlank),
                    effort = selectedEffort?.takeIf(String::isNotBlank),
                    delegateRole = roleText.trim().takeIf(String::isNotBlank),
                    prompt = trimmed,
                    includeLastContext = includeLastContext && hasLatestReply,
                )
                if (res.created.isNotEmpty()) {
                    val msg = when {
                        res.failedCount > 0 -> "已启动 ${res.created.size} 个子智能体，${res.failedCount} 个失败"
                        res.created.size > 1 -> "已并行派发 ${res.created.size} 个子智能体"
                        else -> "已派发子智能体开始执行"
                    }
                    model.showToast("checkmark.circle.fill", msg)
                    onDelegated(res)
                } else {
                    errorText = res.firstError ?: "无法创建子会话，请检查设备连接与权限"
                }
            } catch (e: Exception) {
                errorText = e.message ?: "委派失败"
            } finally {
                submitting = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!submitting) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            // 标题栏
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.orange, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("委派子智能体", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(
                        text = "从「${parentSession.title.ifBlank { "当前对话" }}」派生独立并行子会话",
                        fontSize = 12.sp,
                        color = c.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(enabled = !submitting, onClick = onDismiss) {
                    Text("取消", color = c.ink2)
                }
            }

            // 错误提示条
            if (!errorText.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.dangerTint)
                        .border(0.5.dp, c.dangerBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = c.danger, modifier = Modifier.size(15.dp))
                    Text(errorText!!, fontSize = 12.5.sp, color = c.dangerText, modifier = Modifier.weight(1f))
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "关闭错误",
                        tint = c.dangerText,
                        modifier = Modifier
                            .size(15.dp)
                            .clickable { errorText = null },
                    )
                }
            }

            // 并行副本选择（×1 / ×2 / ×3）
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.card)
                    .border(0.5.dp, c.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("并行副本", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    Text("同时启动多路子会话对比或分工", fontSize = 11.5.sp, color = c.ink3)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(c.subtle)
                        .padding(3.dp),
                ) {
                    listOf(1, 2, 3).forEach { n ->
                        val active = copies == n
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(28.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) c.inkFill else Color.Transparent)
                                .clickable(enabled = !submitting) {
                                    if (copies != n) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        copies = n
                                    }
                                }
                                .padding(horizontal = 11.dp),
                        ) {
                            Text(
                                text = "×$n",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) c.onInkFill else c.ink2,
                            )
                        }
                    }
                }
            }

            // Agent 芯片选择
            if (installedAgents.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("执行智能体", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        installedAgents.forEach { agent ->
                            val active = agent.id == activeAgent?.id
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(if (active) c.primaryFill else c.card)
                                    .border(
                                        width = if (active) 1.dp else 0.5.dp,
                                        color = if (active) c.ink else c.line,
                                        shape = CircleShape,
                                    )
                                    .clickable(enabled = !submitting) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedAgentId = agent.id
                                        selectedModelId = agent.defaultModel
                                        val nextOptions = resolveEffortOptions(agent, agent.defaultModel)
                                        selectedEffort = if (nextOptions.isNotEmpty()) {
                                            agent.model(agent.defaultModel)?.defaultEffort ?: agent.defaultEffort
                                        } else {
                                            null
                                        }
                                    }
                                    .padding(horizontal = 11.dp),
                            ) {
                                AgentMark(agent.id, size = 16.dp)
                                Text(
                                    text = agent.name,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = c.ink,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            // 模型下拉选择
            val availableModels = activeAgent?.models.orEmpty()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("模型", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
                Box(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.card)
                            .border(0.5.dp, c.line, RoundedCornerShape(12.dp))
                            .clickable(enabled = !submitting && availableModels.isNotEmpty()) { showModelMenu = true }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        AgentMark(activeAgent?.id ?: selectedAgentId, size = 16.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(modelDisplayName, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            activeModel?.description?.takeIf(String::isNotBlank)?.let { desc ->
                                Text(desc, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (availableModels.isNotEmpty()) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = c.ink3, modifier = Modifier.size(18.dp))
                        }
                    }
                    DropdownMenu(
                        expanded = showModelMenu,
                        onDismissRequest = { showModelMenu = false },
                    ) {
                        availableModels.forEach { m ->
                            val isCurrent = m.id == selectedModelId
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(m.name, fontSize = 14.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal)
                                        m.description?.takeIf(String::isNotBlank)?.let { desc ->
                                            Text(desc, fontSize = 11.5.sp, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                },
                                trailingIcon = if (isCurrent) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null, tint = c.ok, modifier = Modifier.size(16.dp)) }
                                } else {
                                    null
                                },
                                onClick = {
                                    showModelMenu = false
                                    selectedModelId = m.id
                                    val nextOptions = resolveEffortOptions(activeAgent, m.id)
                                    if (selectedEffort != null && nextOptions.none { it.id == selectedEffort }) {
                                        selectedEffort = m.defaultEffort ?: activeAgent?.defaultEffort
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // 思考强度阶梯滑块
            if (effortOptions.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.card)
                        .border(0.5.dp, c.line, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    EffortSlider(
                        options = effortOptions,
                        selectedEffort = selectedEffort,
                        defaultEffort = activeModel?.defaultEffort ?: activeAgent?.defaultEffort,
                        allowAuto = true,
                        compact = true,
                        enabled = !submitting,
                        label = "思考强度",
                        onSelect = { selectedEffort = it },
                    )
                }
            }

            // 角色标签输入
            OutlinedTextField(
                value = roleText,
                onValueChange = { roleText = it },
                enabled = !submitting,
                label = { Text("角色标签（可选）") },
                placeholder = { Text("例如：代码审查员、测试工程师") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // 多行任务输入
            OutlinedTextField(
                value = promptText,
                onValueChange = {
                    if (errorText != null) errorText = null
                    promptText = it
                },
                enabled = !submitting,
                label = { Text("委派任务指令") },
                placeholder = { Text("描述要交给子智能体并行执行的具体任务…") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )

            // 附带父会话最新回复上下文开关
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.card)
                    .border(0.5.dp, c.line, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("附带父会话最新回复上下文", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                    Text(
                        text = if (hasLatestReply) "自动附上主会话最新结论作为参考输入" else "当前会话尚无助手回复可附带",
                        fontSize = 11.5.sp,
                        color = c.ink3,
                    )
                }
                Switch(
                    checked = includeLastContext && hasLatestReply,
                    enabled = hasLatestReply && !submitting,
                    onCheckedChange = { includeLastContext = it },
                )
            }

            // 提交按钮
            SolidPrimaryButton(
                onClick = ::submit,
                enabled = canSubmit,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (submitting) {
                    SquareSpinner(
                        size = 16.dp,
                        tint = c.onInkFill,
                    )
                    Text("正在派发…", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                } else {
                    Text(
                        text = if (copies > 1) "并行派发 ×$copies 个子智能体" else "派发子智能体",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}
