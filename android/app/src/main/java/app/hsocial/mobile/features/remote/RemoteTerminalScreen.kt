package app.hsocial.mobile.features.remote

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.RemoteClient
import app.hsocial.mobile.core.RemoteOutput
import app.hsocial.mobile.core.RemoteTerminal
import app.hsocial.mobile.core.RemoteTerminalList
import app.hsocial.mobile.core.endsRemote
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.AgentMark
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 多标签远程 PTY 终端页面（1:1 复刻 iOS RemoteTerminalView.swift）：
 * 长轮询增量读取、ANSI 彩色渲染、智能体占用接管条、高频命令片段与特殊键帽栏。
 */
@Composable
fun RemoteTerminalScreen(
    model: AppModel,
    hostId: String,
    initialId: String? = null,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val client = remember(hostId) { RemoteClient(model, hostId) }
    val target = client.target

    var terminals by remember { mutableStateOf<List<RemoteTerminal>>(emptyList()) }
    var activeId by remember(initialId) { mutableStateOf(initialId) }
    var showNewMenu by remember { mutableStateOf(false) }
    var showTextBar by remember { mutableStateOf(false) }
    var ctrlSticky by remember { mutableStateOf(false) }
    var holdBusy by remember { mutableStateOf(false) }
    var closeConfirm by remember { mutableStateOf<RemoteTerminal?>(null) }
    var issue by remember { mutableStateOf<String?>(null) }
    var renderedLines by remember { mutableStateOf<List<AnnotatedString>>(emptyList()) }

    val emulator = remember(activeId) { AnsiTerminalEmulator() }
    val listState = rememberLazyListState()

    DisposableEffect(Unit) {
        model.darkPages += 1
        onDispose { model.darkPages = (model.darkPages - 1).coerceAtLeast(0) }
    }

    // 轮询终端列表（每 3 秒）
    LaunchedEffect(hostId) {
        while (isActive) {
            runCatching { client.call<RemoteTerminalList>("remote.terminal", "list").terminals }
                .onSuccess { list ->
                    terminals = list
                    if (activeId == null || list.none { it.id == activeId }) {
                        activeId = list.firstOrNull()?.id
                    }
                    issue = null
                }
                .onFailure { if (it.endsRemote) issue = it.message }
            delay(3000)
        }
    }

    // 活跃终端输出长轮询
    LaunchedEffect(hostId, activeId) {
        val tid = activeId ?: return@LaunchedEffect
        emulator.reset()
        renderedLines = emptyList()
        var cursor = 0
        while (isActive) {
            try {
                val out = client.call<RemoteOutput>(
                    method = "remote.terminal",
                    action = "read",
                    params = mapOf("id" to tid.json, "cursor" to JSONValue.Number(cursor), "waitMs" to JSONValue.Number(5000)),
                    timeout = 20.0,
                )
                if (out.reset) emulator.reset()
                if (out.output.isNotEmpty()) {
                    emulator.feed(out.output)
                    renderedLines = emulator.snapshotLines()
                }
                cursor = out.cursor
                if (out.exitCode != null && !out.more) {
                    break
                }
            } catch (e: Exception) {
                if (e.endsRemote) {
                    issue = e.message
                    break
                }
                delay(800)
            }
        }
    }

    LaunchedEffect(renderedLines.size) {
        if (renderedLines.isNotEmpty()) {
            listState.scrollToItem(renderedLines.lastIndex)
        }
    }

    val current = terminals.firstOrNull { it.id == activeId }

    fun sendInput(raw: String) {
        val tid = activeId ?: return
        val payload = if (ctrlSticky && raw.length == 1 && raw[0].lowercaseChar() in 'a'..'z') {
            ctrlSticky = false
            ((raw[0].lowercaseChar().code - 'a'.code) + 1).toChar().toString()
        } else {
            raw
        }
        scope.launch {
            runCatching {
                client.send("remote.terminal", "input", mapOf("id" to tid.json, "data" to payload.json))
            }
        }
    }

    fun openNewTerminal(projectId: String?) {
        scope.launch {
            runCatching {
                client.call<JSONValue>(
                    "remote.terminal",
                    "run",
                    buildMap { if (projectId != null) put("projectId", projectId.json) },
                )
            }.onSuccess { res ->
                val newId = res["id"]?.string ?: res["terminal"]?.get("id")?.string
                if (newId != null) activeId = newId
                runCatching { client.call<RemoteTerminalList>("remote.terminal", "list").terminals }
                    .onSuccess { terminals = it }
            }.onFailure { model.showToast("exclamationmark.triangle.fill", it.message ?: "新建终端失败", true) }
        }
    }

    val subtitle = listOfNotNull(
        target?.name,
        current?.projectName,
        target?.routeCaption,
        target?.latencyMs?.let { "$it ms" },
    ).joinToString(" · ")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF141416))
            .imePadding(),
    ) {
        RemoteTopBar(
            title = "终端",
            subtitle = subtitle.ifEmpty { hostId },
            online = target?.online == true,
            onBack = onBack,
            trailing = {
                Box {
                    IconButton(onClick = { showNewMenu = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "新建终端", tint = Color.White)
                    }
                    DropdownMenu(expanded = showNewMenu, onDismissRequest = { showNewMenu = false }) {
                        model.projects[hostId].orEmpty().filter { it.exists != false }.forEach { p ->
                            DropdownMenuItem(text = { Text(p.name) }, onClick = { showNewMenu = false; openNewTerminal(p.id) })
                        }
                        DropdownMenuItem(text = { Text("默认目录") }, onClick = { showNewMenu = false; openNewTerminal(null) })
                    }
                }
            },
        )

        // 标签条
        if (terminals.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1B1B1F))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                terminals.forEach { t ->
                    val active = t.id == activeId
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .widthIn(max = 156.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.06f))
                            .clickable { activeId = t.id }
                            .padding(horizontal = 9.dp),
                    ) {
                        if (t.agent && !t.agentId.isNullOrBlank()) AgentMark(t.agentId, size = 13.dp)
                        if (t.agent && !t.held && t.exitCode == null) {
                            Icon(Icons.Rounded.Lock, null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(11.dp))
                        }
                        Text(t.name, fontSize = 12.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (t.exitCode != null) Text("已结束", fontSize = 10.sp, color = Color.White.copy(alpha = 0.5f))
                        if (active && (!t.agent || t.held || t.exitCode != null)) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "关闭终端",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(14.dp).clickable {
                                    if (t.exitCode == null) closeConfirm = t
                                    else scope.launch { runCatching { client.send("remote.terminal", "close", mapOf("id" to t.id.json)) } }
                                },
                            )
                        }
                    }
                }
            }
        }

        // 智能体占用接管条
        if (current?.agent == true) {
            val agentLabel = current.agentId ?: "智能体"
            val holdText = when {
                current.exitCode != null -> "$agentLabel 的命令已结束"
                current.held -> "你正在操作 · $agentLabel 已停止读写"
                else -> "$agentLabel 正在使用 · 你在只读观看"
            }
            RemoteHoldBar(
                text = holdText,
                held = current.held,
                busy = holdBusy,
                onToggle = {
                    holdBusy = true
                    scope.launch {
                        try {
                            client.send("remote.terminal", if (current.held) "release" else "take", mapOf("id" to current.id.json))
                            runCatching { client.call<RemoteTerminalList>("remote.terminal", "list").terminals }.onSuccess { terminals = it }
                        } finally {
                            holdBusy = false
                        }
                    }
                },
            )
        }

        // 终端输出区域
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                issue != null -> RemoteNotice(Icons.Rounded.Terminal, "终端连接已断开", issue, modifier = Modifier.align(Alignment.Center))
                current == null -> RemoteNotice(
                    icon = Icons.Rounded.Terminal,
                    title = "还没有打开的终端",
                    detail = "点右上角「+」新建终端会话。",
                    actionTitle = "新建终端",
                    onAction = { openNewTerminal(null) },
                    modifier = Modifier.align(Alignment.Center),
                )
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(renderedLines) { line ->
                            Text(
                                text = line,
                                fontSize = 12.sp,
                                lineHeight = 16.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFE6E6E8),
                            )
                        }
                    }
                }
            }
        }

        // 底部快捷键与命令片段（仅可写时）
        if (current?.writable == true) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().background(Color(0xFF1B1B1E)).padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                // 常用命令片段行
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("git status", "git diff", "npm test", "npm run build", "ls -la").forEach { cmd ->
                        RemoteKey(label = cmd, onClick = { sendInput("$cmd\r") })
                    }
                    RemoteKey(label = "粘贴", onClick = {
                        val clip = clipboard.getText()?.text.orEmpty()
                        if (clip.isNotEmpty()) {
                            val payload = if (emulator.bracketedPasteMode) "\u001B[200~$clip\u001B[201~" else clip.replace("\n", " ")
                            sendInput(payload)
                        }
                    })
                }
                // 特殊键帽行
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    RemoteKey(label = "键盘", active = showTextBar, onClick = { showTextBar = !showTextBar })
                    RemoteKey(label = "⌃C", onClick = { sendInput("\u0003") })
                    RemoteKey(label = "esc", onClick = { sendInput("\u001B") })
                    RemoteKey(label = "tab", onClick = { sendInput("\t") })
                    RemoteKey(label = "ctrl", active = ctrlSticky, onClick = { ctrlSticky = !ctrlSticky })
                    val prefix = if (emulator.applicationCursorMode) "\u001BO" else "\u001B["
                    RemoteKey(label = "↑", onClick = { sendInput("${prefix}A") })
                    RemoteKey(label = "↓", onClick = { sendInput("${prefix}B") })
                    RemoteKey(label = "←", onClick = { sendInput("${prefix}D") })
                    RemoteKey(label = "→", onClick = { sendInput("${prefix}C") })
                    RemoteKey(label = "|", onClick = { sendInput("|") })
                    RemoteKey(label = "~", onClick = { sendInput("~") })
                    RemoteKey(label = "/", onClick = { sendInput("/") })
                    RemoteKey(label = "-", onClick = { sendInput("-") })
                    RemoteKey(label = "回车", onClick = { sendInput("\r") })
                }
            }
            if (showTextBar) {
                RemoteTextBar(
                    onSubmitText = { txt, enter -> sendInput(if (enter) "$txt\r" else txt) },
                    onSendEnter = { sendInput("\r") },
                )
            }
        }
    }

    closeConfirm?.let { t ->
        AlertDialog(
            onDismissRequest = { closeConfirm = null },
            title = { Text("关闭终端「${t.name}」？") },
            text = { Text("正在运行的进程会被终止。") },
            confirmButton = {
                TextButton(onClick = {
                    closeConfirm = null
                    scope.launch {
                        runCatching { client.send("remote.terminal", "close", mapOf("id" to t.id.json)) }
                        runCatching { client.call<RemoteTerminalList>("remote.terminal", "list").terminals }.onSuccess { terminals = it }
                    }
                }) { Text("关闭", color = c.danger) }
            },
            dismissButton = { TextButton(onClick = { closeConfirm = null }) { Text("取消") } },
        )
    }
}
