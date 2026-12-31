package app.hsocial.mobile.features.remote

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.hsocial.mobile.designsystem.DangerTintButton
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import java.util.UUID

enum class ModifierKeyState { Off, Once, Locked }

/**
 * 远程桌面底部悬浮快捷指令栏（1:1 复刻 iOS RemoteShortcutBar.swift）：
 * 支持折叠胶囊、平台自适应热键、粘滞/锁定修饰键抽屉、方向键、离线语音输入横幅与自定义快捷指令编辑器。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteFloatingShortcutBar(
    hostId: String,
    platform: String,
    modifierStates: Map<String, ModifierKeyState>,
    voice: RemoteVoiceInput,
    onToggleModifier: (String) -> Unit,
    onTriggerShortcut: (RemoteShortcutAction) -> Unit,
    onKeyPress: (String) -> Unit,
    onSendVoiceText: (text: String, submitEnter: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val c = Theme.colors
    var profile by remember(hostId) { mutableStateOf(RemoteShortcutStore.load(hostId, context)) }
    var showDrawer by remember { mutableStateOf(false) }
    var showCustomize by remember { mutableStateOf(false) }
    val voiceState by voice.state.collectAsState()
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voice.start()
        } else {
            voice.reportPermissionDenied()
        }
    }

    fun onVoiceButtonClick() {
        if (voiceState.isActive) {
            voice.stop()
            return
        }
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            voice.start()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun updateProfile(next: RemoteShortcutProfile) {
        profile = next
        RemoteShortcutStore.save(next, hostId, context)
    }

    val hasActiveModifiers = modifierStates.values.any { it != ModifierKeyState.Off }

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        // 语音预览横幅
        if (voiceState.isActive || voiceState.transcript.isNotEmpty() || voiceState.errorMessage != null) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xE6141416))
                    .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val dotColor = when {
                        voiceState.errorMessage != null -> c.orange
                        voiceState.phase == RemoteVoicePhase.Listening -> c.danger
                        voiceState.phase == RemoteVoicePhase.Authorizing -> c.warning
                        else -> c.ok
                    }
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                    Text(
                        text = voiceState.errorMessage
                            ?: voiceState.transcript.ifBlank {
                                if (voiceState.phase == RemoteVoicePhase.Authorizing) "正在请求离线语音权限…" else "正在聆听…"
                            },
                        fontSize = 13.5.sp,
                        color = Color.White,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { voice.cancel() }) {
                        Text("取消", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    if (voiceState.canSendTranscript) {
                        QuietButton(onClick = {
                            voice.consumeTranscript()?.let { onSendVoiceText(it, false) }
                        }) {
                            Text("仅填入", fontSize = 12.5.sp)
                        }
                        SolidPrimaryButton(
                            onClick = {
                                voice.consumeTranscript()?.let { onSendVoiceText(it, true) }
                            },
                            height = 34.dp,
                            radius = 10.dp,
                        ) {
                            Text("填入并回车", fontSize = 12.5.sp)
                        }
                    }
                }
            }
        }

        // 修饰键 + 方向键抽屉
        if (!profile.collapsed && showDrawer) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xD9141416))
                    .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                listOf("MetaLeft", "AltLeft", "ControlLeft", "ShiftLeft").forEach { code ->
                    val st = modifierStates[code] ?: ModifierKeyState.Off
                    RemoteKey(
                        label = RemoteModifierPresentation.label(code, platform),
                        active = st != ModifierKeyState.Off,
                        locked = st == ModifierKeyState.Locked,
                        onClick = { onToggleModifier(code) },
                    )
                }
                Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.18f)))
                RemoteKey(label = "←", onClick = { onKeyPress("ArrowLeft") })
                RemoteKey(label = "↑", onClick = { onKeyPress("ArrowUp") })
                RemoteKey(label = "↓", onClick = { onKeyPress("ArrowDown") })
                RemoteKey(label = "→", onClick = { onKeyPress("ArrowRight") })
            }
        }

        // 主悬浮栏或折叠胶囊
        if (profile.collapsed) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8000000))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable { updateProfile(profile.copy(collapsed = false)) }
                    .padding(horizontal = 12.dp),
            ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text("快捷栏", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color.White)
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xCC141416))
                    .border(0.5.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                ) {
                    profile.resolvedPinned.forEach { action ->
                        val isInterrupt = action.id == "interrupt"
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 36.dp, minHeight = 34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isInterrupt) c.danger.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f))
                                .clickable { onTriggerShortcut(action) }
                                .padding(horizontal = 9.dp),
                        ) {
                            when (action.icon) {
                                "return" -> Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, contentDescription = action.title, tint = Color.White, modifier = Modifier.size(16.dp))
                                "backspace" -> Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = action.title, tint = Color.White, modifier = Modifier.size(16.dp))
                                else -> Text(
                                    text = action.badge(platform),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isInterrupt) Color(0xFFFF8A80) else Color.White,
                                )
                            }
                        }
                    }
                }

                Box(Modifier.width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.18f)))

                // 离线语音按钮
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (voiceState.isActive) c.danger else Color.White.copy(alpha = 0.10f))
                        .clickable { onVoiceButtonClick() },
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = "语音输入", tint = Color.White, modifier = Modifier.size(17.dp))
                }

                // 修饰键/方向键抽屉开关
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (showDrawer || hasActiveModifiers) c.orange else Color.White.copy(alpha = 0.10f))
                        .clickable { showDrawer = !showDrawer },
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = "修饰键与方向键", tint = Color.White, modifier = Modifier.size(17.dp))
                }

                // 自定义
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable { showCustomize = true },
                ) {
                    Icon(Icons.Rounded.MoreHoriz, contentDescription = "自定义快捷栏", tint = Color.White, modifier = Modifier.size(17.dp))
                }

                // 折叠
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { updateProfile(profile.copy(collapsed = true)) },
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "折叠快捷栏", tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    if (showCustomize) {
        RemoteShortcutCustomizeSheet(
            platform = platform,
            profile = profile,
            onSave = { updateProfile(it) },
            onDismiss = { showCustomize = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteShortcutCustomizeSheet(
    platform: String,
    profile: RemoteShortcutProfile,
    onSave: (RemoteShortcutProfile) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    var label by remember { mutableStateOf("") }
    var useMeta by remember { mutableStateOf(true) }
    var useCtrl by remember { mutableStateOf(false) }
    var useAlt by remember { mutableStateOf(false) }
    var useShift by remember { mutableStateOf(false) }
    var keyIndex by remember { mutableStateOf(0) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.desk,
        tonalElevation = 0.dp,
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("自定义快捷指令栏", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("完成", color = c.link) }
                }
            }

            item { Text("已置顶（${profile.resolvedPinned.size}）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }

            items(profile.resolvedPinned, key = { it.id }) { action ->
                val idx = profile.pinnedIds.indexOf(action.id)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.card)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(action.badge(platform), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.defaultMinSize(minWidth = 42.dp))
                    Text(action.title, fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (idx > 0) {
                        IconButton(onClick = {
                            val list = profile.pinnedIds.toMutableList()
                            val moved = list.removeAt(idx)
                            list.add(idx - 1, moved)
                            onSave(profile.copy(pinnedIds = list))
                        }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "上移", tint = c.ink3, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (idx < profile.pinnedIds.lastIndex) {
                        IconButton(onClick = {
                            val list = profile.pinnedIds.toMutableList()
                            val moved = list.removeAt(idx)
                            list.add(idx + 1, moved)
                            onSave(profile.copy(pinnedIds = list))
                        }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "下移", tint = c.ink3, modifier = Modifier.size(16.dp))
                        }
                    }
                    if (profile.pinnedIds.size > 1) {
                        IconButton(onClick = {
                            onSave(profile.copy(pinnedIds = profile.pinnedIds.filterNot { it == action.id }))
                        }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "移除", tint = c.danger, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            val unpinned = profile.allActions.filterNot { it.id in profile.pinnedIds }
            if (unpinned.isNotEmpty()) {
                item { Text("可添加的内置指令", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.ink3) }
                items(unpinned, key = { "add_${it.id}" }) { action ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(c.card)
                            .clickable { onSave(profile.copy(pinnedIds = profile.pinnedIds + action.id)) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(action.badge(platform), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.defaultMinSize(minWidth = 42.dp))
                        Text(action.title, fontSize = 13.5.sp, color = c.ink, modifier = Modifier.weight(1f))
                        Icon(Icons.Rounded.Add, contentDescription = "添加", tint = c.link, modifier = Modifier.size(18.dp))
                    }
                }
            }

            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.card)
                        .padding(14.dp),
                ) {
                    Text("新建自定义组合键", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    OutlinedTextField(
                        value = label,
                        onValueChange = { if (it.length <= 8) label = it },
                        label = { Text("短标签（最多 8 字）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        ModifierChip(RemoteModifierPresentation.label("MetaLeft", platform), useMeta) { useMeta = !useMeta }
                        ModifierChip(RemoteModifierPresentation.label("ControlLeft", platform), useCtrl) { useCtrl = !useCtrl }
                        ModifierChip(RemoteModifierPresentation.label("AltLeft", platform), useAlt) { useAlt = !useAlt }
                        ModifierChip(RemoteModifierPresentation.label("ShiftLeft", platform), useShift) { useShift = !useShift }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        RemoteShortcutCatalog.customKeyChoices.forEachIndexed { idx, (keyLabel, _) ->
                            ModifierChip(keyLabel, keyIndex == idx) { keyIndex = idx }
                        }
                    }
                    SolidPrimaryButton(
                        onClick = {
                            val (kLabel, kCode) = RemoteShortcutCatalog.customKeyChoices[keyIndex]
                            val codes = buildList {
                                if (useMeta) add("MetaLeft")
                                if (useCtrl) add("ControlLeft")
                                if (useAlt) add("AltLeft")
                                if (useShift) add("ShiftLeft")
                                add(kCode)
                            }
                            val badge = label.trim().ifEmpty {
                                codes.joinToString("+") { code ->
                                    when (code) {
                                        "MetaLeft", "ControlLeft", "AltLeft", "ShiftLeft" ->
                                            RemoteModifierPresentation.label(code, platform)
                                        else -> kLabel
                                    }
                                }
                            }
                            val action = RemoteShortcutAction(
                                id = "custom_${UUID.randomUUID().toString().take(8)}",
                                title = badge,
                                macBadge = badge,
                                winBadge = badge,
                                macCodes = codes,
                                winCodes = codes,
                                isCustom = true,
                            )
                            onSave(
                                profile.copy(
                                    pinnedIds = profile.pinnedIds + action.id,
                                    customActions = profile.customActions + action,
                                ),
                            )
                            label = ""
                        },
                        height = 42.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("添加到快捷栏")
                    }
                }
            }

            item {
                DangerTintButton(
                    onClick = { onSave(RemoteShortcutProfile.Default) },
                    height = 42.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("恢复默认快捷指令栏")
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ModifierChip(text: String, active: Boolean, onClick: () -> Unit) {
    val c = Theme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(if (active) c.inkFill else c.subtle)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
    ) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (active) c.onInkFill else c.ink)
    }
}
