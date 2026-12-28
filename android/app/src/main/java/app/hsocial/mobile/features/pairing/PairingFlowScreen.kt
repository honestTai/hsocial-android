package app.hsocial.mobile.features.pairing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.PairingInputMode
import app.hsocial.mobile.core.relay.ConnectionState
import app.hsocial.mobile.core.relay.HostConnection
import app.hsocial.mobile.core.store.DeviceIdentity
import app.hsocial.mobile.core.store.PairingLink
import app.hsocial.mobile.core.store.ShortPairingCode
import app.hsocial.mobile.designsystem.FilterTabs
import app.hsocial.mobile.designsystem.HostGlyph
import app.hsocial.mobile.designsystem.PairCodeDigits
import app.hsocial.mobile.designsystem.QuietButton
import app.hsocial.mobile.designsystem.SecondaryRingButton
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.StatusChip
import app.hsocial.mobile.designsystem.StatusChipTone
import app.hsocial.mobile.designsystem.Theme
import app.hsocial.mobile.designsystem.surfaceCard
import kotlinx.coroutines.launch

/**
 * 添加电脑 / Linux 服务器完整配对流程（1:1 复刻 iOS PairingFlowView.swift）：
 * Step 1: 扫码（CameraX + 离线 ZXing）/ 8 位短码 + 中继测速 / 配对链接粘贴
 * Step 2: Noise IKpsk1 握手 + 6 位确认码核对 + 局域网排查建议
 * Step 3: 配对成功确认 + 本机名称同步
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingFlowScreen(
    model: AppModel,
    initialLink: PairingLink? = null,
    initialMode: PairingInputMode? = null,
    onDismiss: () -> Unit,
) {
    val c = Theme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(initialMode ?: PairingInputMode.Scan) }
    var shortCode by remember { mutableStateOf("") }
    var relayInput by remember { mutableStateOf(ShortPairingCode.savedPrivateRelay(context)) }
    var showRelayField by remember { mutableStateOf(false) }
    var probing by remember { mutableStateOf(false) }
    var probeResult by remember { mutableStateOf<ShortPairingCode.RelayProbeResult?>(null) }
    var redeeming by remember { mutableStateOf(false) }
    var linkText by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }

    var activeLink by remember { mutableStateOf(initialLink) }
    var connection by remember { mutableStateOf<HostConnection?>(null) }
    var pairedSuccess by remember { mutableStateOf(false) }
    var persistError by remember { mutableStateOf<String?>(null) }
    var editedDeviceName by remember { mutableStateOf(DeviceIdentity.deviceName(context)) }

    fun beginPairing(link: PairingLink) {
        inputError = null
        persistError = null
        pairedSuccess = false
        connection?.suspend()
        activeLink = link
        val conn = model.makePairingConnection(link)
        connection = conn
        conn.start()
    }

    LaunchedEffect(initialLink) {
        if (initialLink != null && connection == null) {
            beginPairing(initialLink)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!pairedSuccess) {
                connection?.suspend()
            }
        }
    }

    val conn = connection
    val connState by (conn?.stateFlow?.collectAsState() ?: remember { mutableStateOf<ConnectionState>(ConnectionState.Idle) })

    LaunchedEffect(connState, conn) {
        if (conn != null && connState.isConnected && !pairedSuccess) {
            try {
                model.adoptPaired(conn)
                pairedSuccess = true
            } catch (e: Exception) {
                persistError = e.message ?: "未能保存设备"
            }
        }
    }

    val officialRelays by model.officialRelays.collectAsState()
    val knownRelays = remember(model.hosts, officialRelays) { model.shortCodeRelayOrigins }
    LaunchedEffect(officialRelays) {
        // A legacy default can be identified as official after a cold catalog fetch.
        if (ShortPairingCode.isOfficialRelay(relayInput)) {
            relayInput = ""
            probeResult = null
        }
    }

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = when {
                            pairedSuccess -> "配对完成"
                            conn != null -> "核对确认码"
                            else -> "添加设备"
                        },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = c.ink,
                    )
                },
                navigationIcon = {
                    if (!pairedSuccess) {
                        IconButton(onClick = {
                            connection?.suspend()
                            onDismiss()
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = c.ink)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.desk),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                // Step 3: 配对成功
                pairedSuccess && conn != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    ) {
                        Box(contentAlignment = Alignment.BottomEnd) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(c.card)
                                    .border(0.5.dp, c.line, RoundedCornerShape(22.dp)),
                            ) {
                                HostGlyph(conn.host.platform, size = 34.dp, tint = c.ink)
                            }
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = c.ok,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(c.desk),
                            )
                        }
                        Text("${conn.host.name} 已添加", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        val ver = conn.host.version.takeIf(String::isNotEmpty)?.let { " · v$it" }.orEmpty()
                        Text("${conn.host.platformDisplayName}$ver · 端到端加密", fontSize = 13.5.sp, color = c.ink2)
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = c.ok, modifier = Modifier.size(16.dp))
                            Text("连接与权限说明", fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        }
                        Text(
                            text = "同局域网或 Tailscale 下优先 Noise 端到端直连，不可达时自动回落至你配置的私有中继。默认权限由电脑端控制，手机端最高锁定「写入确认」权限（可在电脑端按需调整）。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = c.ink2,
                        )
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp),
                    ) {
                        Text("在目标主机上显示的本机名称", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = c.ink3)
                        OutlinedTextField(
                            value = editedDeviceName,
                            onValueChange = { editedDeviceName = it },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    SolidPrimaryButton(
                        onClick = {
                            val trimmed = editedDeviceName.trim()
                            if (trimmed.isNotEmpty() && trimmed != DeviceIdentity.deviceName(context)) {
                                model.renameThisDevice(trimmed)
                            }
                            onDismiss()
                        },
                        height = 50.dp,
                        radius = 16.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("开始使用", fontSize = 16.sp)
                    }
                }

                // 初始深链启动过渡态：避免首帧误挂载扫码视图并意外弹出相机权限
                activeLink != null && conn == null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink)
                        Text("正在连接 ${activeLink!!.hostName}…", fontSize = 15.sp, color = c.ink2)
                    }
                }

                // Step 2: 连接中 / 核对 6 位确认码 / 失败
                conn != null && activeLink != null -> {
                    val link = activeLink!!
                    val isFailed = connState is ConnectionState.Closing ||
                        connState is ConnectionState.Unreachable ||
                        connState is ConnectionState.HostOffline ||
                        persistError != null

                    if (isFailed) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(44.dp))
                            Text(
                                text = persistError ?: connState.shortLabel,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                            )
                            Text(
                                text = persistError ?: conn.detailStatusLabel,
                                fontSize = 14.sp,
                                color = c.ink2,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth().surfaceCard(radius = 16.dp, padding = 14.dp),
                        ) {
                            Text("快速排查建议", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text("• 确认手机与电脑处于同一 Wi-Fi / Tailscale 局域网", fontSize = 13.sp, color = c.ink2)
                            Text("• Windows 防火墙需放行 18642 端口（或重新生成配对码）", fontSize = 13.sp, color = c.ink2)
                            Text("• 若开启了 Clash / Mihomo TUN 虚拟网卡，请将局域网段加入绕过列表", fontSize = 13.sp, color = c.ink2)
                        }

                        SolidPrimaryButton(
                            onClick = { beginPairing(link) },
                            height = 48.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("重试连接")
                        }
                        SecondaryRingButton(
                            onClick = {
                                conn.suspend()
                                connection = null
                                activeLink = null
                            },
                            height = 46.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("重新扫码或输入")
                        }
                        QuietButton(
                            onClick = {
                                conn.suspend()
                                onDismiss()
                            },
                            height = 42.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("关闭") }
                    } else {
                        val confirmingCode = (connState as? ConnectionState.Confirming)?.code
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            HostGlyph(conn.host.platform, size = 34.dp, tint = c.ink)
                            Text(
                                text = if (confirmingCode != null) "在目标主机上核对并允许" else "正在连接 ${link.hostName}…",
                                fontSize = 21.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = c.ink,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "只有当电脑弹窗或 Linux 终端中的 6 位数字与这里完全一致时，才放行配对。",
                                fontSize = 13.5.sp,
                                color = c.ink2,
                                textAlign = TextAlign.Center,
                                lineHeight = 19.sp,
                            )
                        }

                        PairCodeDigits(code = confirmingCode, fontSize = 40.sp)

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.dp, color = c.ink, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (confirmingCode != null) "等待 ${link.hostName} 确认…" else "正在进行 Noise 端到端握手…",
                                fontSize = 13.5.sp,
                                color = c.ink2,
                            )
                        }

                        conn.waitingHint?.takeIf(String::isNotBlank)?.let { hint ->
                            Text(
                                text = hint,
                                fontSize = 12.5.sp,
                                color = c.warning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(c.warningTint)
                                    .padding(12.dp),
                            )
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp),
                        ) {
                            FactRow("这台设备", DeviceIdentity.deviceName(context))
                            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                            val transportDesc = when (val t = conn.activeTransport) {
                                null -> conn.dialingHint?.let { "正在尝试 $it" } ?: "正在尝试局域网与中继…"
                                else -> when {
                                    t.isLan -> "局域网直连（${t.routeLabel}）"
                                    t.relayOrigin?.let { ShortPairingCode.isOfficialRelay(it) } == true -> "官方免费中继（仅转发密文）"
                                    else -> "私有中继（仅转发密文）"
                                }
                            }
                            FactRow("连接方式", transportDesc)
                            HorizontalDivider(thickness = 0.5.dp, color = c.lineSubtle)
                            FactRow("端到端加密", "Noise IKpsk1 · ChaChaPoly")
                        }

                        SecondaryRingButton(
                            onClick = {
                                conn.suspend()
                                onDismiss()
                            },
                            height = 46.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("取消") }
                    }
                }

                // Step 1: 输入配对方式
                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("添加电脑或 Linux 服务器", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = c.ink)
                        Text(
                            text = "扫描桌面端或服务器终端的二维码，或使用 8 位短码、配对链接完成端到端加密配对。",
                            fontSize = 13.5.sp,
                            color = c.ink2,
                            lineHeight = 19.sp,
                        )
                    }

                    FilterTabs(
                        selection = mode,
                        items = PairingInputMode.entries.map { it to it.label },
                        onSelect = {
                            mode = it
                            inputError = null
                        },
                        horizontalPadding = 0.dp,
                    )

                    when (mode) {
                        PairingInputMode.Scan -> {
                            QrScannerView(
                                onScanned = { raw ->
                                    try {
                                        beginPairing(PairingLink.parse(raw))
                                    } catch (e: Exception) {
                                        inputError = e.message ?: "二维码无效"
                                    }
                                },
                                onInvalidCode = {
                                    inputError = "这不是 hsocial 配对二维码"
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(320.dp),
                            )
                            Text(
                                text = "对准电脑或终端上的二维码，自动识别",
                                fontSize = 13.sp,
                                color = c.ink3,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        PairingInputMode.Code -> {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp),
                            ) {
                                OutlinedTextField(
                                    value = shortCode,
                                    onValueChange = {
                                        shortCode = ShortPairingCode.formatted(it)
                                        inputError = null
                                    },
                                    label = { Text("8 位短码") },
                                    placeholder = { Text("K7M9-P4X2") },
                                    singleLine = true,
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        fontSize = 22.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 2.sp,
                                        color = c.ink,
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )

                                val needsRelay = showRelayField || (knownRelays.isEmpty() && shortCode.isNotEmpty())
                                if (needsRelay) {
                                    OutlinedTextField(
                                        value = relayInput,
                                        onValueChange = {
                                            relayInput = it
                                            showRelayField = true
                                            probeResult = null
                                        },
                                        label = { Text("自建中继地址") },
                                        placeholder = { Text("https://relay.example.com") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        QuietButton(
                                            enabled = !probing && relayInput.isNotBlank(),
                                            onClick = {
                                                probing = true
                                                scope.launch {
                                                    val res = ShortPairingCode.probeRelay(relayInput)
                                                    probeResult = res
                                                    if (res.ok) ShortPairingCode.saveDefaultRelay(res.origin, context)
                                                    probing = false
                                                }
                                            },
                                        ) {
                                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (probing) "测速中…" else "测试连通性")
                                        }
                                        probeResult?.let { res ->
                                            StatusChip(
                                                text = if (res.ok) "${res.latencyMs ?: 1} ms" else "不可达",
                                                tone = if (res.ok) StatusChipTone.Good else StatusChipTone.Attention,
                                            )
                                        }
                                    }
                                    probeResult?.let { res ->
                                        Text(res.detail, fontSize = 12.sp, color = if (res.ok) c.successText else c.danger)
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Text("将通过已配置中继兑换短码", fontSize = 12.5.sp, color = c.ink3, modifier = Modifier.weight(1f))
                                        Text("自定义中继", fontSize = 12.5.sp, color = c.link, modifier = Modifier.clickable { showRelayField = true })
                                    }
                                }

                                SolidPrimaryButton(
                                    enabled = ShortPairingCode.isValid(shortCode) && !redeeming,
                                    onClick = {
                                        val candidates = if (needsRelay) {
                                            listOfNotNull(ShortPairingCode.normalizedRelayOrigin(relayInput))
                                        } else knownRelays
                                        if (candidates.isEmpty()) {
                                            showRelayField = true
                                            inputError = "请先填写有效的自建中继服务器地址（如 https://你的域名）"
                                            return@SolidPrimaryButton
                                        }
                                        redeeming = true
                                        inputError = null
                                        scope.launch {
                                            var lastErr: Exception? = null
                                            var parsed: PairingLink? = null
                                            for (origin in candidates) {
                                                try {
                                                    parsed = ShortPairingCode.redeem(shortCode, origin)
                                                    if (!ShortPairingCode.isOfficialRelay(origin)) {
                                                        ShortPairingCode.saveDefaultRelay(origin, context)
                                                    }
                                                    break
                                                } catch (e: Exception) {
                                                    lastErr = e
                                                }
                                            }
                                            redeeming = false
                                            if (parsed != null) beginPairing(parsed)
                                            else inputError = lastErr?.message ?: "配对码兑换失败"
                                        }
                                    },
                                    height = 48.dp,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(if (redeeming) "正在校验短码…" else "继续")
                                }
                            }
                        }

                        PairingInputMode.Link -> {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth().surfaceCard(radius = 18.dp, padding = 14.dp),
                            ) {
                                OutlinedTextField(
                                    value = linkText,
                                    onValueChange = {
                                        linkText = it
                                        inputError = null
                                    },
                                    label = { Text("配对链接") },
                                    placeholder = { Text("hsocial://pair#…") },
                                    minLines = 3,
                                    maxLines = 6,
                                    textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = c.ink),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    SecondaryRingButton(
                                        onClick = {
                                            val clip = clipboard.getText()?.text.orEmpty().trim()
                                            if (clip.isEmpty()) {
                                                inputError = "剪贴板为空"
                                            } else {
                                                linkText = clip
                                                try {
                                                    beginPairing(PairingLink.parse(clip))
                                                } catch (e: Exception) {
                                                    inputError = e.message ?: "链接无效"
                                                }
                                            }
                                        },
                                        height = 44.dp,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("从剪贴板粘贴")
                                    }
                                    SolidPrimaryButton(
                                        enabled = linkText.isNotBlank(),
                                        onClick = {
                                            try {
                                                beginPairing(PairingLink.parse(linkText))
                                            } catch (e: Exception) {
                                                inputError = e.message ?: "链接无效"
                                            }
                                        },
                                        height = 44.dp,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("连接")
                                    }
                                }
                            }
                        }
                    }

                    if (!inputError.isNullOrBlank()) {
                        Text(
                            text = inputError!!,
                            fontSize = 13.sp,
                            color = c.danger,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.dangerTint)
                                .border(0.5.dp, c.dangerBorder, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FactRow(label: String, value: String) {
    val c = Theme.colors
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, fontSize = 13.5.sp, color = c.ink3)
        Spacer(Modifier.weight(1f))
        Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = c.ink)
    }
}
