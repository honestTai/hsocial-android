package app.hsocial.mobile.features.inbox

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.designsystem.AgentDisc
import app.hsocial.mobile.designsystem.ComputerPill
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.Format
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 全局「待你处理」审批弹层（1:1 复刻 iOS RequestSheet.swift）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequestSheet(
    model: AppModel,
    onJumpToSession: (hostId: String, viaHostId: String?, sessionId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val items = model.allPendingItems
    var index by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    val safeIndex = if (items.isEmpty()) 0 else index.coerceIn(0, items.lastIndex)

    LaunchedEffect(items.isEmpty()) {
        if (items.isEmpty()) {
            delay(500)
            onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("待你处理", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
            }

            if (items.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = c.ok, modifier = Modifier.size(44.dp))
                    Text("已全部处理", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                }
            } else {
                val current = items[safeIndex]
                val target = model.targetInfo(current.hostId, current.viaHostId)
                val usable = model.isTargetUsable(current.hostId, current.viaHostId)
                val canConfirm = usable && target?.canConfirmWrites == true

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AgentDisc(agentId = current.agentId, size = 34.dp, waiting = true, cutoutColor = c.desk)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(current.sessionTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Format.relative(current.permission.at), fontSize = 12.sp, color = c.ink3)
                    }
                    ComputerPill(name = current.hostName, platform = current.hostPlatform)
                    if (items.size > 1) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(c.subtle)
                                .padding(horizontal = 4.dp),
                        ) {
                            IconButton(
                                enabled = safeIndex > 0,
                                onClick = { index = (safeIndex - 1).coerceAtLeast(0) },
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一项", modifier = Modifier.size(16.dp))
                            }
                            Text("${safeIndex + 1}/${items.size}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = c.ink2)
                            IconButton(
                                enabled = safeIndex < items.lastIndex,
                                onClick = { index = (safeIndex + 1).coerceAtMost(items.lastIndex) },
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "下一项", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (current.isDestructive) Icons.Rounded.Warning else Icons.Rounded.PanTool,
                        contentDescription = null,
                        tint = if (current.isDestructive) c.danger else c.attentionDot,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        text = if (current.isQuestion) "智能体在等你回答" else current.permission.approvalTitle,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.ink,
                    )
                    if (current.isDestructive) {
                        StatusChip("高风险", tone = StatusChipTone.Attention)
                    }
                }

                SelectionContainer {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.codeBlock)
                            .border(0.5.dp, c.lineSubtle, RoundedCornerShape(14.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        Text(
                            text = current.commandHeadline,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.Monospace,
                            color = c.ink,
                        )
                    }
                }

                if (current.isQuestion) {
                    SolidPrimaryButton(
                        onClick = { onJumpToSession(current.hostId, current.viaHostId, current.sessionId) },
                        height = 50.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("去回答", fontSize = 15.5.sp) }
                } else {
                    SolidPrimaryButton(
                        enabled = !busy && canConfirm,
                        onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    model.respondPermission(current, "allow_once")
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        height = 50.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("允许这次操作", fontSize = 15.5.sp) }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        DangerTintButton(
                            enabled = !busy && usable,
                            onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        model.respondPermission(current, "reject")
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            height = 44.dp,
                            modifier = Modifier.weight(1f),
                        ) { Text("拒绝") }

                        if (current.permission.onceOnly != true && canConfirm) {
                            SecondaryRingButton(
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            model.respondPermission(current, "allow_always")
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                height = 44.dp,
                                modifier = Modifier.weight(1.4f),
                            ) { Text("本对话始终允许") }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onJumpToSession(current.hostId, current.viaHostId, current.sessionId) }
                            .padding(vertical = 8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, tint = c.link, modifier = Modifier.size(15.dp))
                        Text("进入对话查看完整上下文", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.link)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
