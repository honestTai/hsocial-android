package app.hsocial.mobile.features.home

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.MarkdownText
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard

private enum class DemoApprovalState { Pending, Approved, Rejected }
private enum class DemoTab(val label: String) {
    Sessions("对话与审批"),
    Schedules("助理与定时"),
    Overview("连接与开源"),
}

private data class DemoMessage(
    val isUser: Boolean,
    val title: String,
    val tag: String?,
    val body: String,
)

/**
 * 本地免配对交互演示工作台（1:1 复刻 iOS DemoWorkbenchView.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoWorkbenchScreen(
    onClose: () -> Unit,
    onStartPairing: () -> Unit,
) {
    val c = Theme.colors
    val uriHandler = LocalUriHandler.current

    var selectedDevice by remember { mutableIntStateOf(0) } // 0 = MacBook Pro, 1 = Linux 云节点
    var selectedTab by remember { mutableStateOf(DemoTab.Sessions) }
    var showDiff by remember { mutableStateOf(false) }
    var approvalState by remember { mutableStateOf(DemoApprovalState.Pending) }
    var showArtifactSheet by remember { mutableStateOf(false) }
    var emailSent by remember { mutableStateOf(false) }
    var dailyBriefEnabled by remember { mutableStateOf(true) }
    var healthCheckEnabled by remember { mutableStateOf(true) }
    var promptText by remember { mutableStateOf("") }
    val customMessages = remember { mutableStateListOf<DemoMessage>() }

    val projectName = if (selectedDevice == 0) "hsocial-app" else "ops-monitor"
    val branchName = if (selectedDevice == 0) "feat/release-v1" else "main"

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = { Text("体验演示工作台", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink) },
                navigationIcon = {
                    TextButton(onClick = onClose) { Text("关闭", color = c.ink2) }
                },
                actions = {
                    TextButton(onClick = {
                        onClose()
                        onStartPairing()
                    }) {
                        Text("去配对", fontWeight = FontWeight.SemiBold, color = c.link)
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
                bottom = innerPadding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .surfaceCard(radius = 16.dp, padding = 14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.orange, modifier = Modifier.size(18.dp))
                        Text("本地交互演示模式（Interactive Demo）", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    }
                    Text(
                        text = "以下为内置沙箱数据，无需配对即可体验审批、会话、助理与文件预览。连接你自己的电脑请前往 GitHub 安装免费开源桌面端。",
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = c.ink2,
                    )
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    DemoDeviceCard(
                        selected = selectedDevice == 0,
                        icon = Icons.Rounded.LaptopMac,
                        title = "MacBook Pro",
                        subtitle = "局域网直连 · 2 ms",
                        onClick = { selectedDevice = 0 },
                        modifier = Modifier.weight(1f),
                    )
                    DemoDeviceCard(
                        selected = selectedDevice == 1,
                        icon = Icons.Rounded.Dns,
                        title = "Linux 云节点",
                        subtitle = "自建中继 · 28 ms",
                        onClick = { selectedDevice = 1 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item {
                FilterTabs(
                    selection = selectedTab,
                    items = DemoTab.entries.map { it to it.label },
                    onSelect = { selectedTab = it },
                    horizontalPadding = 0.dp,
                )
            }

            when (selectedTab) {
                DemoTab.Sessions -> {
                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Folder, contentDescription = null, tint = Color(0xFF3DAAF5), modifier = Modifier.size(16.dp))
                                Text(projectName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(c.subtle)
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = c.ink3, modifier = Modifier.size(11.dp))
                                    Text(branchName, fontSize = 11.5.sp, color = c.ink2)
                                }
                                Spacer(Modifier.weight(1f))
                                StatusChip("写入确认", tone = StatusChipTone.Good)
                            }

                            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)

                            DemoBubble(
                                DemoMessage(
                                    isUser = true,
                                    title = "你",
                                    tag = null,
                                    body = if (selectedDevice == 0) {
                                        "帮我复核当前分支的重连逻辑改动，跑完单测后生成一份发版验证报告。"
                                    } else {
                                        "检查 Linux 节点昨晚的监控日志，定位重连峰值原因并补齐单元测试。"
                                    },
                                ),
                            )

                            DemoBubble(
                                DemoMessage(
                                    isUser = false,
                                    title = "AI 智能体",
                                    tag = "已完成代码分析 · 2 处文件变更",
                                    body = "已修复退避上限与抖动边界条件，并新增了并发断线恢复用例。接下来需要你的单次审批来运行完整测试套件并生成发版报告。",
                                ),
                            )

                            QuietButton(
                                onClick = { showDiff = !showDiff },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = if (showDiff) "收起 Git 改动预览" else "查看示例 Git 改动（+18 / -6）",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }

                            if (showDiff) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(c.codeBlock)
                                        .border(0.5.dp, c.lineSubtle, RoundedCornerShape(12.dp))
                                        .padding(10.dp),
                                ) {
                                    Text("src/reconnect/scheduler.ts", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace, color = c.ink2)
                                    Text("@@ -42,6 +42,10 @@ export function nextDelay(attempt: number)", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = c.link)
                                    Text("- return Math.min(30_000, attempt * 1000);", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.danger)
                                    Text("+ const base = Math.min(15_000, 500 * Math.pow(2, attempt - 1));", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ok)
                                    Text("+ return Math.round(base * (0.85 + Math.random() * 0.3));", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ok)
                                }
                            }

                            customMessages.forEach { msg -> DemoBubble(msg) }
                        }
                    }

                    item {
                        val borderColor = when (approvalState) {
                            DemoApprovalState.Pending -> c.attentionDot
                            DemoApprovalState.Approved -> c.ok
                            DemoApprovalState.Rejected -> c.dangerBorder
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.card)
                                .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = when (approvalState) {
                                        DemoApprovalState.Pending -> Icons.Rounded.Shield
                                        DemoApprovalState.Approved -> Icons.Rounded.CheckCircle
                                        DemoApprovalState.Rejected -> Icons.Rounded.Lock
                                    },
                                    contentDescription = null,
                                    tint = when (approvalState) {
                                        DemoApprovalState.Pending -> c.attentionDot
                                        DemoApprovalState.Approved -> c.ok
                                        DemoApprovalState.Rejected -> c.danger
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = when (approvalState) {
                                        DemoApprovalState.Pending -> "等待你的单次审批"
                                        DemoApprovalState.Approved -> "已允许执行（106/106 测试通过）"
                                        DemoApprovalState.Rejected -> "已拒绝本次命令"
                                    },
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = c.ink,
                                )
                            }

                            Text(
                                text = "命令：npm test && node scripts/release-notes.mjs",
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = c.ink,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(c.codeBlock)
                                    .padding(10.dp),
                            )

                            if (approvalState == DemoApprovalState.Pending) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    DangerTintButton(
                                        onClick = { approvalState = DemoApprovalState.Rejected },
                                        height = 42.dp,
                                        modifier = Modifier.weight(1f),
                                    ) { Text("拒绝") }
                                    SolidPrimaryButton(
                                        onClick = { approvalState = DemoApprovalState.Approved },
                                        height = 42.dp,
                                        modifier = Modifier.weight(1.3f),
                                    ) { Text("允许本次") }
                                }
                            } else {
                                if (approvalState == DemoApprovalState.Approved) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(c.okTint)
                                            .clickable { showArtifactSheet = true }
                                            .padding(12.dp),
                                    ) {
                                        Icon(Icons.Rounded.Description, contentDescription = null, tint = c.ok, modifier = Modifier.size(20.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("exports/release-checklist.md", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                            Text("点击预览生成的发版报告产物", fontSize = 12.sp, color = c.ink2)
                                        }
                                    }
                                }
                                QuietButton(onClick = { approvalState = DemoApprovalState.Pending }) {
                                    Text("重置审批示例")
                                }
                            }
                        }
                    }

                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            Text("试试在演示会话中发一句指令", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                listOf(
                                    "总结本次改动的测试覆盖率",
                                    "列出还没合并的 Git 文件",
                                    "生成一页发版摘要",
                                ).forEach { chip ->
                                    QuietButton(onClick = { promptText = chip }) {
                                        Text(chip, fontSize = 12.5.sp)
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(c.subtle)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    if (promptText.isEmpty()) {
                                        Text("输入任意示例追问…", fontSize = 14.sp, color = c.faint)
                                    }
                                    BasicTextField(
                                        value = promptText,
                                        onValueChange = { promptText = it },
                                        textStyle = TextStyle(fontSize = 14.sp, color = c.ink),
                                        cursorBrush = SolidColor(c.ink),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(if (promptText.isNotBlank()) c.orange else c.lineControl)
                                        .clickable(enabled = promptText.isNotBlank()) {
                                            val text = promptText.trim()
                                            promptText = ""
                                            customMessages.add(DemoMessage(true, "你", null, text))
                                            customMessages.add(
                                                DemoMessage(
                                                    isUser = false,
                                                    title = "AI 智能体（演示）",
                                                    tag = "沙箱回复",
                                                    body = "已收到「$text」。配对真实电脑或 Linux 节点后，指令会在你的本机环境安全执行并实时回传完整日志与产物。",
                                                ),
                                            )
                                        },
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "发送", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }

                DemoTab.Schedules -> {
                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.violet, modifier = Modifier.size(18.dp))
                                Text("7×24 云端个人助理（示例）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            }
                            Text("待确认周报邮件草稿", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                            Text(
                                "收件人：team@example.com\n主题：本周版本推进与稳定性巡检汇总\n正文：本周完成断线退避修复与多节点并发测试，零 P0 故障。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = c.ink2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.subtle)
                                    .padding(12.dp),
                            )
                            if (emailSent) {
                                StatusChip("已模拟确认发送（仅本地演示，未发真实邮件）", tone = StatusChipTone.Good)
                            } else {
                                SolidPrimaryButton(onClick = { emailSent = true }, height = 42.dp, modifier = Modifier.fillMaxWidth()) {
                                    Text("模拟确认发送")
                                }
                            }
                        }
                    }

                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            Text("跨设备定时任务（示例）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("每日早间研发简报", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                    Text("Cron 0 9 * * 1-5 · Linux 云节点", fontSize = 12.sp, color = c.ink3)
                                }
                                Switch(checked = dailyBriefEnabled, onCheckedChange = { dailyBriefEnabled = it })
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("服务健康巡检（零 Token 检测，异常再唤醒 AI）", fontSize = 14.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
                                    Text("每 30 分钟 · MacBook Pro", fontSize = 12.sp, color = c.ink3)
                                }
                                Switch(checked = healthCheckEnabled, onCheckedChange = { healthCheckEnabled = it })
                            }
                        }
                    }
                }

                DemoTab.Overview -> {
                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            Text("端到端安全架构", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            SecurityRow(Icons.Rounded.Lock, "Noise IK 端到端加密", "所有对话、命令与文件均在本地设备间加密，中继仅透传分桶密文。")
                            SecurityRow(Icons.Rounded.VerifiedUser, "三级设备授权", "只读分析 / 写入确认 / 完全访问，权限仅由电脑端授予并随时可撤回。")
                            SecurityRow(Icons.Rounded.GppGood, "完全开源免费（AGPL-3.0）", "代码透明可审计，支持 macOS、Windows 与 7×24 Linux 无头服务器。")
                        }
                    }

                    item {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            Text("连接你自己的电脑", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            SecondaryRingButton(
                                onClick = { uriHandler.openUri("https://github.com/honestTai/hsocial") },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("前往 GitHub 获取开源电脑端")
                            }
                            SolidPrimaryButton(
                                onClick = {
                                    onClose()
                                    onStartPairing()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("我已安装电脑端，立即扫码配对")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showArtifactSheet) {
        ModalBottomSheet(
            onDismissRequest = { showArtifactSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = c.desk,
            tonalElevation = 0.dp,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("产物预览", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showArtifactSheet = false }) { Text("完成", color = c.link) }
                }
                MarkdownText(
                    text = """
                        # 发版验证报告（示例产物）

                        - **分支**：`$branchName`
                        - **测试通过**：`106 / 106`
                        - **核心修复**：断线重连退避上限收敛至 15 秒并加入随机抖动

                        | 检查项 | 状态 | 说明 |
                        | --- | --- | --- |
                        | Noise IK 互通向量 | 通过 | 零字节偏差 |
                        | 局域网直连切换 | 通过 | 350ms 竞速优先 |
                        | 分块文件 SHA-256 | 通过 | 64 KiB 断点续传 |
                    """.trimIndent(),
                    selectable = true,
                )
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun DemoDeviceCard(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Theme.colors
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = c.card,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(if (selected) 1.5.dp else 0.5.dp, if (selected) c.ink else c.line),
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(12.dp)) {
            Icon(icon, contentDescription = null, tint = if (selected) c.ink else c.ink3, modifier = Modifier.size(20.dp))
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            Text(subtitle, fontSize = 11.5.sp, color = c.ink3)
        }
    }
}

@Composable
private fun DemoBubble(msg: DemoMessage) {
    val c = Theme.colors
    Column(
        horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(msg.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = c.ink3)
            if (!msg.tag.isNullOrBlank()) {
                StatusChip(msg.tag, tone = StatusChipTone.Neutral)
            }
        }
        Text(
            text = msg.body,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = c.prose,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(if (msg.isUser) c.subtle else c.codeBlock)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun SecurityRow(icon: ImageVector, title: String, detail: String) {
    val c = Theme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = c.ok, modifier = Modifier.size(18.dp).padding(top = 2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            Text(detail, fontSize = 12.5.sp, lineHeight = 18.sp, color = c.ink2)
        }
    }
}
