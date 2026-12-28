package app.hsocial.mobile.features.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.RemoteBrowserList
import app.hsocial.mobile.core.RemoteBrowserPage
import app.hsocial.mobile.core.RemoteClient
import app.hsocial.mobile.core.RemoteFrame
import app.hsocial.mobile.core.RemotePageRef
import app.hsocial.mobile.core.RemoteQuality
import app.hsocial.mobile.core.endsRemote
import app.hsocial.mobile.core.json
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

/**
 * 远程工作台隔离浏览器页面（1:1 复刻 iOS RemoteBrowserView.swift + RemoteFeed）。
 */
@Composable
fun RemoteBrowserScreen(
    model: AppModel,
    hostId: String,
    initialId: String? = null,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val scope = rememberCoroutineScope()
    val client = remember(hostId) { RemoteClient(model, hostId) }
    val target = client.target

    var pages by remember { mutableStateOf<List<RemoteBrowserPage>>(emptyList()) }
    var pageId by remember(initialId) { mutableStateOf(initialId) }
    var frame by remember { mutableStateOf<RemoteFrame?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var address by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf(RemoteQuality.auto) }
    var mode by remember { mutableStateOf(RemotePointerMode.Direct) }
    var showTextBar by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var holdBusy by remember { mutableStateOf(false) }
    var nudgeTick by remember { mutableIntStateOf(0) }
    var issue by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        model.darkPages += 1
        onDispose { model.darkPages = (model.darkPages - 1).coerceAtLeast(0) }
    }

    LaunchedEffect(hostId) {
        runCatching { client.call<RemoteBrowserList>("remote.browser", "list").browsers }
            .onSuccess { list ->
                pages = list
                if (pageId == null) pageId = list.firstOrNull()?.id
            }
    }

    // 帧轮询（1:1 复刻 RemoteFeed）
    LaunchedEffect(hostId, pageId, quality, nudgeTick) {
        var lastFrameId: String? = null
        var failures = 0
        while (isActive) {
            if (client.target?.usable != true) {
                delay(500)
                continue
            }
            val preset = quality.settings(model.isRelayed(client.target))
            try {
                val next = client.call<RemoteFrame>(
                    method = "remote.browser",
                    action = "frame",
                    params = buildMap {
                        pageId?.let { put("id", it.json) }
                        put("maxDim", JSONValue.Number(preset.maxDim))
                        put("quality", JSONValue.Number(preset.quality))
                        lastFrameId?.let { put("frameId", it.json) }
                    },
                )
                failures = 0
                issue = null
                frame = next
                if (next.id != null) pageId = next.id
                if (!next.url.isNullOrBlank() && address.isEmpty()) address = next.url
                if (!next.image.isNullOrBlank()) {
                    val decoded = withContext(Dispatchers.Default) {
                        runCatching {
                            val bytes = Base64.getDecoder().decode(next.image)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    }
                    if (decoded != null) {
                        bitmap = decoded
                        lastFrameId = next.frameId
                    }
                }
                val pauseSec = if (next.image == null) maxOf(preset.pause, 0.6) else preset.pause
                delay((pauseSec * 1000).toLong())
            } catch (e: Exception) {
                failures++
                if (e.endsRemote) {
                    issue = e.message
                    break
                }
                if (failures >= 3) issue = e.message
                delay(minOf(8000L, failures * 1500L))
            }
        }
    }

    val page = pages.firstOrNull { it.id == pageId }
    val writable = page?.writable != false

    fun navTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val url = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("localhost") || trimmed.startsWith("127.") -> "http://$trimmed"
            else -> "https://$trimmed"
        }
        address = url
        scope.launch {
            runCatching {
                client.call<RemotePageRef>(
                    "remote.browser",
                    "navigate",
                    buildMap {
                        pageId?.let { put("id", it.json) }
                        put("url", url.json)
                    },
                )
            }.onSuccess { ref ->
                ref.id?.let { pageId = it }
                nudgeTick++
            }
        }
    }

    fun sendBrowserAction(action: String, extra: Map<String, JSONValue> = emptyMap()) {
        scope.launch {
            runCatching {
                client.sendResult(
                    "remote.browser",
                    action,
                    buildMap {
                        pageId?.let { put("id", it.json) }
                        putAll(extra)
                    },
                )
            }.onSuccess { res ->
                val nextId = res?.get("id")?.string ?: res?.get("page")?.get("id")?.string
                if (!nextId.isNullOrBlank() && action != "close") {
                    pageId = nextId
                }
                nudgeTick++
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .imePadding(),
    ) {
        RemoteTopBar(
            title = page?.projectName ?: page?.sessionTitle ?: "浏览器",
            subtitle = "${target?.name ?: hostId} · ${target?.routeCaption ?: "离线"}",
            online = target?.online == true,
            onBack = onBack,
            trailing = {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Rounded.MoreHoriz, contentDescription = "菜单", tint = Color.White)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        RemoteQuality.entries.forEach { q ->
                            DropdownMenuItem(
                                text = { Text("画质：${if (q == quality) "✓ " else ""}${q.rawValue}") },
                                onClick = { showMenu = false; quality = q },
                            )
                        }
                        if (pageId != null) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("关闭网页", color = c.danger) },
                                onClick = {
                                    showMenu = false
                                    sendBrowserAction("close")
                                    onBack()
                                },
                            )
                        }
                    }
                }
            },
        )

        if (page?.sessionId != null) {
            RemoteHoldBar(
                text = if (page.held) "你已接管浏览器 · 智能体已暂停操作" else "智能体正在使用 · 你在只读观看",
                held = page.held,
                busy = holdBusy,
                onToggle = {
                    holdBusy = true
                    scope.launch {
                        try {
                            client.send("remote.browser", if (page.held) "release" else "take", mapOf("id" to page.id.json))
                            runCatching { client.call<RemoteBrowserList>("remote.browser", "list").browsers }.onSuccess { pages = it }
                        } finally {
                            holdBusy = false
                        }
                    }
                },
            )
        }

        // 地址栏
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1B1B1F))
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            IconButton(enabled = writable, onClick = { sendBrowserAction("back") }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "后退", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            IconButton(enabled = writable, onClick = { sendBrowserAction("forward") }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "前进", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (address.isEmpty()) Text("输入网址并前往…", fontSize = 13.sp, color = Color.White.copy(alpha = 0.45f))
                BasicTextField(
                    value = address,
                    onValueChange = { address = it },
                    enabled = writable,
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp, color = Color.White),
                    cursorBrush = SolidColor(c.orange),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { navTo(address) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            IconButton(enabled = writable, onClick = { sendBrowserAction("reload") }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        // 多标签条
        val tabs = frame?.tabs.orEmpty()
        if (tabs.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF141416))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                tabs.forEach { t ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .widthIn(max = 150.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (t.active == true) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
                            .clickable(enabled = writable) { sendBrowserAction("switchTab", mapOf("targetId" to t.targetId.json)) }
                            .padding(horizontal = 8.dp),
                    ) {
                        Text(t.title?.ifBlank { null } ?: t.url ?: "标签页", fontSize = 11.5.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (t.active == true && writable) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭标签", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(13.dp).clickable {
                                sendBrowserAction("closeTab", mapOf("targetId" to t.targetId.json))
                            })
                        }
                    }
                }
            }
        }

        // 画面区
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (issue != null && bitmap == null) {
                RemoteNotice(Icons.Rounded.Public, "无法连接浏览器", issue, modifier = Modifier.align(Alignment.Center))
            } else {
                RemoteCanvas(
                    bitmap = bitmap,
                    contentWidth = (frame?.width ?: bitmap?.width?.toDouble() ?: 1280.0).toFloat(),
                    contentHeight = (frame?.height ?: bitmap?.height?.toDouble() ?: 800.0).toFloat(),
                    mode = mode,
                    enabled = writable,
                    onClick = { x, y, button, clicks ->
                        sendBrowserAction(
                            "click_at",
                            mapOf(
                                "x" to JSONValue.Number(x.toDouble()),
                                "y" to JSONValue.Number(y.toDouble()),
                                "button" to button.json,
                                "clicks" to JSONValue.Number(clicks),
                            ),
                        )
                    },
                    onScroll = { dx, dy ->
                        sendBrowserAction(
                            "scroll",
                            mapOf("dx" to JSONValue.Number(dx.toDouble()), "dy" to JSONValue.Number(dy.toDouble())),
                        )
                    },
                )
            }
        }

        // 底部控制条
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1B1B1E))
                .alpha(if (writable) 1f else 0.5f)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            RemoteModeMenu(mode = mode, onSelect = { mode = it })
            RemoteKey(label = "键盘", active = showTextBar, onClick = { if (writable) showTextBar = !showTextBar })
            RemoteKey(label = "esc", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "Escape".json)) })
            RemoteKey(label = "tab", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "Tab".json)) })
            RemoteKey(label = "退格", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "Backspace".json)) })
            RemoteKey(label = "回车", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "Enter".json)) })
            RemoteKey(label = "←", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "ArrowLeft".json)) })
            RemoteKey(label = "↑", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "ArrowUp".json)) })
            RemoteKey(label = "↓", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "ArrowDown".json)) })
            RemoteKey(label = "→", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "ArrowRight".json)) })
            RemoteKey(label = "上页", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "PageUp".json)) })
            RemoteKey(label = "下页", onClick = { if (writable) sendBrowserAction("key", mapOf("key" to "PageDown".json)) })
        }

        if (showTextBar && writable) {
            RemoteTextBar(
                onSubmitText = { txt, enter ->
                    sendBrowserAction("insert", mapOf("text" to txt.take(4000).json))
                    if (enter) sendBrowserAction("key", mapOf("key" to "Enter".json))
                },
                onSendEnter = { sendBrowserAction("key", mapOf("key" to "Enter".json)) },
            )
        }
    }
}
