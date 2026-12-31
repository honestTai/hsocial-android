package app.hsocial.mobile.features.remote

import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DesktopAccessDisabled
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.MoreHoriz
import app.hsocial.mobile.designsystem.SquareSpinner
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.DesktopKeys
import app.hsocial.mobile.core.DesktopQuality
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.RemoteClient
import app.hsocial.mobile.core.RemoteDesktopStream
import app.hsocial.mobile.core.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 全屏远程桌面控制页（与 iOS RemoteScreenView.swift 保持多端一致）：
 * - 横竖屏自适应（竖屏顶栏 & 横屏右上角胶囊均可完整打开「更多」菜单）；
 * - 持久化操作方式与画质设置、断线或切后台自动停止语音输入；
 * - 双向剪贴板校验、MediaStore 现代截图保存、悬浮快捷栏与粘滞修饰键联动。
 */
@Composable
fun RemoteScreenScreen(
    model: AppModel,
    hostId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val prefs = remember { context.getSharedPreferences("hsocial", Context.MODE_PRIVATE) }

    val client = remember(hostId) { RemoteClient(model, hostId) }
    val stream = remember(hostId) { RemoteDesktopStream() }
    val voice = remember(hostId) { RemoteVoiceInput(context) }
    val streamState by stream.state.collectAsState()

    val target = client.target
    val platform = target?.platform ?: "darwin"
    val isWin = RemoteShortcutAction.isWindows(platform)

    var pointerMode by remember {
        mutableStateOf(
            when (prefs.getString("remote.desktop.mode", null)) {
                RemotePointerMode.Direct.name -> RemotePointerMode.Direct
                else -> RemotePointerMode.Trackpad
            },
        )
    }
    var showKeyboardBar by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var runToken by remember { mutableIntStateOf(0) }
    var canvasSnapshotProvider by remember { mutableStateOf<(() -> Bitmap?)?>(null) }
    val modifiers = remember { mutableStateMapOf<String, ModifierKeyState>() }

    // 恢复上次画质偏好（与 iOS AppStorage("remote.desktop.quality") 一致）
    LaunchedEffect(stream) {
        val savedQuality = prefs.getString("remote.desktop.quality", null)
        DesktopQuality.entries.firstOrNull { it.name == savedQuality }?.let { stream.quality = it }
    }

    // 标记深色遥控页（用于 MainActivity 解锁横屏 + 屏幕常亮 + 强制深色）
    DisposableEffect(Unit) {
        model.darkPages += 1
        stream.onClipboard = { text ->
            if (text.isEmpty()) {
                model.showToast("doc.on.clipboard", "电脑剪贴板里没有文字")
            } else {
                clipboard.setText(AnnotatedString(text))
                model.showToast("doc.on.clipboard.fill", "已复制到手机")
            }
        }
        onDispose {
            voice.cancel()
            stream.onClipboard = null
            stream.stop()
            model.darkPages = (model.darkPages - 1).coerceAtLeast(0)
        }
    }

    // 断线或切后台时立即终止语音采集（与 iOS scenePhase / stream.phase 保持一致）
    LaunchedEffect(streamState.phase) {
        if (streamState.phase !is RemoteDesktopStream.Phase.Live) {
            voice.cancel()
        }
    }
    DisposableEffect(lifecycleOwner, voice) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                voice.cancel()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hostId, runToken) {
        stream.run(client)
    }

    fun selectPointerMode(next: RemotePointerMode) {
        pointerMode = next
        prefs.edit().putString("remote.desktop.mode", next.name).apply()
    }

    fun selectQuality(next: DesktopQuality) {
        stream.quality = next
        prefs.edit().putString("remote.desktop.quality", next.name).apply()
    }

    fun activeModifierCodes(): List<String> = modifiers.filterValues { it != ModifierKeyState.Off }.keys.toList()

    fun consumeOnceModifiers() {
        val toClear = modifiers.filterValues { it == ModifierKeyState.Once }.keys.toList()
        toClear.forEach { modifiers[it] = ModifierKeyState.Off }
    }

    fun sendKey(code: String) {
        val mods = activeModifierCodes()
        stream.input(DesktopKeys.chord(mods + code))
        consumeOnceModifiers()
    }

    fun triggerShortcut(action: RemoteShortcutAction) {
        val codes = action.keyCodes(platform)
        if (codes.isEmpty()) return
        val mods = activeModifierCodes()
        if (mods.isNotEmpty() && codes.size == 1) {
            sendKey(codes[0])
        } else {
            stream.input(DesktopKeys.chord(codes))
            consumeOnceModifiers()
        }
    }

    fun sendText(raw: String, submitEnter: Boolean) {
        val chunks = RemoteTextChunker.prepareForRemoteInput(raw, stripNewlines = true)
        if (chunks.isEmpty()) return
        scope.launch {
            chunks.forEach { chunk ->
                stream.input(listOf(JSONValue.Object(mapOf("t" to "text".json, "text" to chunk.json))))
                delay(16)
            }
            if (submitEnter) {
                stream.input(DesktopKeys.chord(listOf("Enter")))
            }
        }
    }

    fun copyFromRemote() {
        scope.launch {
            // Windows 被控端会将 MetaLeft 映射为 Ctrl（见 desktop/native/README.md），与五端保持一致
            stream.input(DesktopKeys.chord(listOf("MetaLeft", "KeyC")))
            delay(300)
            stream.clipboard(null)
        }
    }

    fun pasteToRemote() {
        val txt = clipboard.getText()?.text.orEmpty()
        if (txt.isEmpty()) {
            model.showToast("doc.on.clipboard", "剪贴板里没有文字")
            return
        }
        if (txt.length > 100_000) {
            model.showToast("doc.on.clipboard", "内容太长，请用「互传」发送文件", true)
            return
        }
        stream.clipboard(txt)
        stream.input(DesktopKeys.chord(listOf("MetaLeft", "KeyV")))
    }

    fun saveSnapshot() {
        scope.launch {
            val bmp = canvasSnapshotProvider?.invoke() ?: stream.snapshot()
            if (bmp == null) {
                model.showToast("exclamationmark.triangle.fill", "当前无法截屏", true)
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                try {
                    saveBitmapToGallery(context, bmp)
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
            if (saved) {
                model.showToast("checkmark.circle.fill", "截图已存到相册")
            } else {
                model.showToast("exclamationmark.triangle.fill", "保存截图失败，请检查存储权限", true)
            }
        }
    }

    val live = streamState.phase is RemoteDesktopStream.Phase.Live
    val subtitle = buildList {
        target?.routeCaption?.let { add(it) }
        streamState.rtt?.let { add("$it ms") }
    }.joinToString(" · ")

    @Composable
    fun MenuAnchorButton(buttonSize: Int = 44, iconSize: Int = 22) {
        Box {
            IconButton(onClick = { showMenu = true }, modifier = Modifier.size(buttonSize.dp)) {
                Icon(Icons.Rounded.MoreHoriz, contentDescription = "更多", tint = Color.White, modifier = Modifier.size(iconSize.dp))
            }
            RemoteScreenMenu(
                expanded = showMenu,
                onDismiss = { showMenu = false },
                live = live,
                pointerMode = pointerMode,
                onSelectPointer = ::selectPointerMode,
                stream = stream,
                displays = streamState.displays,
                currentDisplay = streamState.display,
                quality = streamState.quality,
                onSelectQuality = ::selectQuality,
                isWin = isWin,
                onCopyFromRemote = ::copyFromRemote,
                onPasteToRemote = ::pasteToRemote,
                onSnapshot = ::saveSnapshot,
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .imePadding(),
    ) {
        if (!isLandscape) {
            RemoteTopBar(
                title = target?.name ?: hostId,
                subtitle = subtitle.ifEmpty { "连接中" },
                online = target?.online == true,
                onBack = onBack,
                trailing = {
                    IconButton(onClick = { showKeyboardBar = !showKeyboardBar }, enabled = live) {
                        Icon(
                            Icons.Rounded.Keyboard,
                            contentDescription = "键盘",
                            tint = if (showKeyboardBar) Color(0xFFF2581B) else Color.White.copy(alpha = if (live) 1f else 0.4f),
                        )
                    }
                    MenuAnchorButton(buttonSize = 44, iconSize = 22)
                },
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            DesktopCanvas(
                stream = stream,
                mode = pointerMode,
                enabled = live,
                onRegisterSnapshotProvider = { canvasSnapshotProvider = it },
            )

            // 横屏右上角悬浮控制胶囊（包含完整菜单挂载）
            if (isLandscape) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(CircleShape)
                        .background(Color(0x8C000000))
                        .padding(horizontal = 4.dp),
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { showKeyboardBar = !showKeyboardBar }, enabled = live, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Keyboard,
                            contentDescription = "键盘",
                            tint = if (showKeyboardBar) Color(0xFFF2581B) else Color.White.copy(alpha = if (live) 1f else 0.4f),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    MenuAnchorButton(buttonSize = 36, iconSize = 18)
                }
            }

            when (val phase = streamState.phase) {
                is RemoteDesktopStream.Phase.Connecting -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.align(Alignment.Center),
                    ) {
                        SquareSpinner(size = 28.dp, remote = true, backgroundColor = Color(0xFF16161B))
                        if (phase.message.isNotBlank()) {
                            Text(phase.message, color = Color.White.copy(alpha = 0.85f), fontSize = 13.5.sp)
                        }
                    }
                }
                is RemoteDesktopStream.Phase.Ended -> {
                    val blocked = model.isRemoteDesktopBlockedByFreeRelay(hostId) || phase.message.contains("官方免费中继")
                    RemoteNotice(
                        icon = Icons.Rounded.DesktopAccessDisabled,
                        title = if (blocked) "官方免费中继不支持远程桌面" else "远程桌面已结束",
                        detail = phase.message,
                        actionTitle = if (blocked) "重新检测连接" else "重新连接",
                        onAction = { runToken++ },
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                RemoteDesktopStream.Phase.Live -> {
                    RemoteFloatingShortcutBar(
                        hostId = hostId,
                        platform = platform,
                        modifierStates = modifiers,
                        voice = voice,
                        onToggleModifier = { code ->
                            modifiers[code] = when (modifiers[code] ?: ModifierKeyState.Off) {
                                ModifierKeyState.Off -> ModifierKeyState.Once
                                ModifierKeyState.Once -> ModifierKeyState.Locked
                                ModifierKeyState.Locked -> ModifierKeyState.Off
                            }
                        },
                        onTriggerShortcut = ::triggerShortcut,
                        onKeyPress = ::sendKey,
                        onSendVoiceText = ::sendText,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }

        if (showKeyboardBar && live) {
            RemoteTextBar(
                onSubmitText = { txt, enter -> sendText(txt, enter) },
                onSendEnter = { sendKey("Enter") },
            )
        }
    }
}

@Composable
private fun RemoteScreenMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    live: Boolean,
    pointerMode: RemotePointerMode,
    onSelectPointer: (RemotePointerMode) -> Unit,
    stream: RemoteDesktopStream,
    displays: List<app.hsocial.mobile.core.DesktopDisplay>,
    currentDisplay: Int?,
    quality: DesktopQuality,
    onSelectQuality: (DesktopQuality) -> Unit,
    isWin: Boolean,
    onCopyFromRemote: () -> Unit,
    onPasteToRemote: () -> Unit,
    onSnapshot: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("操控：${if (pointerMode == RemotePointerMode.Trackpad) "✓ " else ""}触控板") },
            onClick = { onDismiss(); onSelectPointer(RemotePointerMode.Trackpad) },
        )
        DropdownMenuItem(
            text = { Text("操控：${if (pointerMode == RemotePointerMode.Direct) "✓ " else ""}直接点按") },
            onClick = { onDismiss(); onSelectPointer(RemotePointerMode.Direct) },
        )
        if (displays.size > 1) {
            HorizontalDivider()
            displays.forEachIndexed { idx, d ->
                val name = d.name.ifBlank { "显示器 ${idx + 1}" }
                DropdownMenuItem(
                    text = { Text("${if (d.id == currentDisplay) "✓ " else ""}显示器：$name") },
                    onClick = { onDismiss(); stream.select(d.id) },
                )
            }
        }
        HorizontalDivider()
        // Windows 电脑将 Meta 映射为 Ctrl、Control 映射为 Win（见桌面端 native/README.md，五端统一）
        val shortcuts = if (isWin) {
            listOf(
                "切换窗口 (Alt+Tab)" to listOf("AltLeft", "Tab"),
                "开始菜单" to listOf("ControlLeft"),
                "任务视图 (Win+Tab)" to listOf("ControlLeft", "Tab"),
                "显示桌面 (Win+D)" to listOf("ControlLeft", "KeyD"),
                "切换输入法 (Win+空格)" to listOf("ControlLeft", "Space"),
                "全选 (Ctrl+A)" to listOf("MetaLeft", "KeyA"),
                "撤销 (Ctrl+Z)" to listOf("MetaLeft", "KeyZ"),
                "关闭窗口 (Alt+F4)" to listOf("AltLeft", "F4"),
            )
        } else {
            listOf(
                "切换应用 (⌘Tab)" to listOf("MetaLeft", "Tab"),
                "聚焦搜索 (⌘空格)" to listOf("MetaLeft", "Space"),
                "调度中心 (⌃↑)" to listOf("ControlLeft", "ArrowUp"),
                "切换输入法 (⌃空格)" to listOf("ControlLeft", "Space"),
                "全选 (⌘A)" to listOf("MetaLeft", "KeyA"),
                "撤销 (⌘Z)" to listOf("MetaLeft", "KeyZ"),
                "关闭窗口 (⌘W)" to listOf("MetaLeft", "KeyW"),
                "锁定屏幕 (⌃⌘Q)" to listOf("ControlLeft", "MetaLeft", "KeyQ"),
            )
        }
        shortcuts.forEach { (label, codes) ->
            DropdownMenuItem(
                text = { Text(label) },
                enabled = live,
                onClick = { onDismiss(); stream.input(DesktopKeys.chord(codes)) },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("复制选中内容到手机") },
            enabled = live,
            onClick = { onDismiss(); onCopyFromRemote() },
        )
        DropdownMenuItem(
            text = { Text("粘贴手机剪贴板") },
            enabled = live,
            onClick = { onDismiss(); onPasteToRemote() },
        )
        DropdownMenuItem(
            text = { Text("存截图") },
            enabled = live,
            onClick = { onDismiss(); onSnapshot() },
        )
        HorizontalDivider()
        DesktopQuality.entries.forEach { q ->
            DropdownMenuItem(
                text = { Text("画质：${if (q == quality) "✓ " else ""}${q.label}") },
                onClick = { onDismiss(); onSelectQuality(q) },
            )
        }
    }
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean {
    val resolver = context.contentResolver
    val fileName = "hsocial-remote-${System.currentTimeMillis()}.png"
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hsocial")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    return try {
        val written = resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } == true
        if (!written) {
            resolver.delete(uri, null, null)
            false
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, publish, null, null)
            }
            true
        }
    } catch (_: Throwable) {
        runCatching { resolver.delete(uri, null, null) }
        false
    }
}
