package app.hsocial.mobile.features.plugins

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.AppRoute
import app.hsocial.mobile.core.JSONValue
import app.hsocial.mobile.core.ManageClient
import app.hsocial.mobile.core.ManagePage
import app.hsocial.mobile.core.ParsedPluginRPC
import app.hsocial.mobile.core.RemoteError
import app.hsocial.mobile.core.WorkspaceAppAsset
import app.hsocial.mobile.core.WorkspaceAppAssetCache
import app.hsocial.mobile.core.WorkspaceAppDescriptor
import app.hsocial.mobile.core.WorkspaceAppHostProtocol
import app.hsocial.mobile.core.WorkspaceAppsListResponse
import app.hsocial.mobile.core.json
import app.hsocial.mobile.core.relay.detail
import app.hsocial.mobile.core.remoteCode
import app.hsocial.mobile.designsystem.SolidPrimaryButton
import app.hsocial.mobile.designsystem.Theme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import kotlin.math.floor

private const val PLUGIN_CSP =
    "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https:; media-src 'self' blob: data:; connect-src 'none'; frame-src 'none'; object-src 'none';"
private const val ERROR_CSP = "default-src 'none'; style-src 'unsafe-inline';"

private fun escapeHtml(text: String): String = buildString(text.length + 16) {
    for (ch in text) {
        when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&#39;")
            else -> append(ch)
        }
    }
}

private data class PendingPluginConfirm(
    val title: String,
    val message: String,
    val onApprove: () -> Unit,
    val onCancel: () -> Unit,
)

/**
 * 通用工作台插件宿主页面（1:1 对齐 iOS PluginAppHostView.swift 与桌面端 PluginAppHost.tsx）。
 * 任何符合 manifest v1 规范的 workspace-app 均可免改动运行。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginAppHostScreen(
    model: AppModel,
    hostId: String,
    pluginId: String,
    initialTitle: String?,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val c = Theme.colors
    val target = model.targetInfo(hostId, null)
    val client = remember(hostId) { ManageClient(model, hostId) }

    var appDescriptor by remember(hostId, pluginId) { mutableStateOf<WorkspaceAppDescriptor?>(null) }
    var loading by remember(hostId, pluginId) { mutableStateOf(true) }
    var loadError by remember(hostId, pluginId) { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var badgeCount by remember(hostId, pluginId) { mutableStateOf<Int?>(null) }
    val confirmQueue = remember(hostId, pluginId) { mutableStateListOf<PendingPluginConfirm>() }

    fun cancelAllConfirms() {
        val snapshot = confirmQueue.toList()
        confirmQueue.clear()
        snapshot.forEach { it.onCancel() }
    }

    DisposableEffect(hostId, pluginId) {
        onDispose { cancelAllConfirms() }
    }

    val navTitle = appDescriptor?.displayName ?: initialTitle ?: pluginId

    LaunchedEffect(hostId, pluginId, reloadNonce, target?.usable) {
        if (target?.usable != true) return@LaunchedEffect
        loading = true
        loadError = null
        try {
            val res = client.call<WorkspaceAppsListResponse>("workspaceApps.list")
            val found = res.apps.firstOrNull { it.id == pluginId }
            if (found != null) {
                appDescriptor = found
            } else {
                appDescriptor = null
                loadError = "这台电脑上未找到工作台插件「$pluginId」。"
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (appDescriptor == null) loadError = ManageClient.explain(e)
        } finally {
            loading = false
        }
    }

    confirmQueue.firstOrNull()?.let { confirm ->
        AlertDialog(
            onDismissRequest = {
                confirmQueue.remove(confirm)
                confirm.onCancel()
            },
            title = { Text(confirm.title, fontWeight = FontWeight.SemiBold) },
            text = { Text(confirm.message) },
            dismissButton = {
                TextButton(onClick = {
                    confirmQueue.remove(confirm)
                    confirm.onCancel()
                }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmQueue.remove(confirm)
                    confirm.onApprove()
                }) { Text("确认并执行", color = c.danger, fontWeight = FontWeight.SemiBold) }
            },
        )
    }

    Scaffold(
        containerColor = c.desk,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = navTitle,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val badge = badgeCount
                        if (badge != null && badge > 0) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .background(c.attentionDot, CircleShape)
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            ) {
                                Text(badge.toString(), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = c.ink)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        cancelAllConfirms()
                        WorkspaceAppAssetCache.invalidate(hostId, pluginId)
                        reloadNonce++
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新插件", tint = c.ink)
                    }
                    IconButton(onClick = { onNavigate(AppRoute.Manage(hostId, ManagePage.market)) }) {
                        Icon(Icons.Rounded.Apps, contentDescription = "插件市场", tint = c.ink)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.desk),
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                target == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("找不到这台电脑", color = c.ink3)
                }
                !target.usable -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                ) {
                    Icon(Icons.Rounded.WifiOff, contentDescription = null, tint = c.ink3, modifier = Modifier.size(34.dp))
                    Text("${target.name} 离线", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text("重新连接后可以继续使用插件。", fontSize = 13.5.sp, color = c.ink3)
                }
                loading && appDescriptor == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp, color = c.attentionDot)
                    Text("正在加载「$navTitle」…", fontSize = 13.5.sp, color = c.ink3)
                }
                loadError != null && appDescriptor == null -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    modifier = Modifier.fillMaxSize().padding(28.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = c.danger, modifier = Modifier.size(34.dp))
                    Text("无法加载插件", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(loadError.orEmpty(), fontSize = 13.sp, color = c.ink3)
                    SolidPrimaryButton(onClick = {
                        cancelAllConfirms()
                        WorkspaceAppAssetCache.invalidate(hostId, pluginId)
                        reloadNonce++
                    }) { Text("重试") }
                }
                appDescriptor != null -> {
                    val app = appDescriptor!!
                    when {
                        !app.enabled -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                            modifier = Modifier.fillMaxSize().padding(28.dp),
                        ) {
                            Icon(Icons.Rounded.Extension, contentDescription = null, tint = c.ink3, modifier = Modifier.size(34.dp))
                            Text("插件已停用", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                            Text("请先在「市场」中启用「${app.displayName}」。", fontSize = 13.5.sp, color = c.ink3)
                            SolidPrimaryButton(onClick = {
                                onNavigate(AppRoute.Manage(hostId, ManagePage.market))
                            }) { Text("前往市场") }
                        }
                        !app.hasUI -> Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                            Text("此插件仅提供技能、MCP 或后台能力，无界面视图。", fontSize = 13.5.sp, color = c.ink3)
                        }
                        else -> {
                            // P1-07: Recreate WebView + bridge + scope cleanly per host/plugin/version/entry/reload
                            // so stale RPC replies or callbacks from a previous document can never cross over.
                            val instanceKey = "${client.hostId}:${app.id}:${app.version}:${app.ui?.entry.orEmpty()}:$reloadNonce"
                            key(instanceKey) {
                                PluginWebViewHost(
                                    client = client,
                                    app = app,
                                    isDark = c.isDark,
                                    onSetBadge = { badgeCount = it },
                                    onToast = { isError, title, detail ->
                                        val text = if (!detail.isNullOrBlank()) "$title：$detail" else title
                                        model.showToast(
                                            if (isError) "exclamationmark.triangle.fill" else "checkmark.circle.fill",
                                            text,
                                            isError,
                                        )
                                    },
                                    onOpenAccounts = { onNavigate(AppRoute.Manage(hostId, ManagePage.accounts)) },
                                    onOpenSchedules = { onNavigate(AppRoute.Schedules(hostId)) },
                                    onLaunchAgent = { prompt ->
                                        onNavigate(AppRoute.NewSession(hostId = hostId, projectId = null, projectName = null, prompt = prompt))
                                    },
                                    onRequestConfirm = { title, message, approve, cancel ->
                                        if (confirmQueue.size >= 8) {
                                            cancel()
                                        } else {
                                            confirmQueue.add(PendingPluginConfirm(title, message, approve, cancel))
                                        }
                                    },
                                    onClearConfirms = ::cancelAllConfirms,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PluginWebViewHost(
    client: ManageClient,
    app: WorkspaceAppDescriptor,
    isDark: Boolean,
    onSetBadge: (Int?) -> Unit,
    onToast: (Boolean, String, String?) -> Unit,
    onOpenAccounts: () -> Unit,
    onOpenSchedules: () -> Unit,
    onLaunchAgent: (String) -> Unit,
    onRequestConfirm: (String, String, () -> Unit, () -> Unit) -> Unit,
    onClearConfirms: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestIsDark by rememberUpdatedState(isDark)
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val pageReadyRef = remember { mutableStateOf(false) }
    val disposedRef = remember { mutableStateOf(false) }

    val entry = app.ui?.entry.orEmpty()
    val entryUrl = WorkspaceAppHostProtocol.entryUrl(app.id, entry)
    val expectedOriginPrefix = "https://${WorkspaceAppHostProtocol.VIRTUAL_HOST}/${app.id}/"

    fun isCurrentPluginDocument(wv: WebView?): Boolean {
        if (disposedRef.value || wv == null) return false
        val currentUrl = wv.url ?: return false
        return currentUrl.startsWith(expectedOriginPrefix, ignoreCase = true)
    }

    fun sendToWeb(payload: Map<String, JSONValue>) {
        val wv = webViewRef.value ?: return
        if (disposedRef.value) return
        val jsonText = JSONValue.Object(payload).encodeToByteArray().decodeToString()
        val js = "window.__hsocialHostReceive && window.__hsocialHostReceive($jsonText);"
        wv.post {
            if (isCurrentPluginDocument(wv)) {
                wv.evaluateJavascript(js, null)
            }
        }
    }

    fun pushTheme(dark: Boolean) {
        sendToWeb(
            mapOf(
                "jsonrpc" to "2.0".json,
                "method" to "host:theme".json,
                "params" to JSONValue.Object(
                    mapOf(
                        "ready" to JSONValue.Bool(true),
                        "theme" to (if (dark) "dark" else "light").json,
                        "lang" to "zh-CN".json,
                        "hostPlatform" to "android".json,
                        "tokens" to JSONValue.Object(WorkspaceAppHostProtocol.themeTokens(dark)),
                    ),
                ),
            ),
        )
    }

    fun replyResult(id: JSONValue?, result: JSONValue) {
        if (id == null) return
        sendToWeb(mapOf("jsonrpc" to "2.0".json, "id" to id, "result" to result))
    }

    fun replyError(id: JSONValue?, code: String, message: String) {
        if (id == null) return
        sendToWeb(
            mapOf(
                "jsonrpc" to "2.0".json,
                "id" to id,
                "error" to JSONValue.Object(mapOf("code" to code.json, "message" to message.json)),
            ),
        )
    }

    fun forwardBridgeCall(req: ParsedPluginRPC, dark: Boolean, confirmToken: String?) {
        scope.launch {
            if (disposedRef.value) return@launch
            val callParams = req.params.toMutableMap()
            if (confirmToken != null) {
                callParams["confirm"] = JSONValue.Bool(true)
                if (confirmToken.isNotEmpty()) callParams["confirmToken"] = confirmToken.json
            }
            try {
                val raw = client.call<JSONValue>(
                    method = "workspaceApps.call",
                    params = mapOf(
                        "pluginId" to app.id.json,
                        "method" to req.method.json,
                        "params" to JSONValue.Object(callParams),
                    ),
                    timeout = WorkspaceAppHostProtocol.callTimeout(req.method),
                )
                if (disposedRef.value) return@launch
                if (req.method == "plugin.getRuntime" && raw is JSONValue.Object) {
                    val merged = raw.values.toMutableMap()
                    merged["theme"] = (if (dark) "dark" else "light").json
                    merged["lang"] = "zh-CN".json
                    merged["hostPlatform"] = "android".json
                    replyResult(req.id, JSONValue.Object(merged))
                } else {
                    replyResult(req.id, raw)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (disposedRef.value) return@launch
                if (confirmToken == null && e.remoteCode == "CONFIRM_REQUIRED") {
                    val detailMap = (e as? RemoteError)?.detail
                    val serverToken = detailMap?.get("confirmToken")?.string.orEmpty()
                    val serverSummary = detailMap?.get("summary")?.string?.takeIf { it.isNotBlank() }
                    val summary = serverSummary ?: WorkspaceAppHostProtocol.summarizeConfirmAction(req.method, req.params)
                    val detail = e.message.orEmpty()
                    val msg = if (detail.isBlank() || detail == summary) summary else "$summary\n$detail"
                    onRequestConfirm(
                        "确认插件「${app.displayName}」的写入操作",
                        msg,
                        { forwardBridgeCall(req, dark, confirmToken = serverToken) },
                        { replyError(req.id, "USER_CANCELLED", "用户取消了写入操作") },
                    )
                } else {
                    val code = e.remoteCode.takeIf { it.isNotBlank() } ?: "RPC_ERROR"
                    replyError(req.id, code, ManageClient.explain(e))
                }
            }
        }
    }

    fun handleIncomingFromJS(rawJson: String) {
        // P1-05: Verify active WebView document belongs to the expected plugin virtual origin.
        if (!isCurrentPluginDocument(webViewRef.value)) return
        val req = WorkspaceAppHostProtocol.parsePluginRPC(rawJson) ?: return
        if (req.method in WorkspaceAppHostProtocol.hostUIMethods) {
            val perm = WorkspaceAppHostProtocol.uiMethodPermissions[req.method]
            if (perm != null && !WorkspaceAppHostProtocol.hasPermission(app, perm)) {
                replyError(req.id, "PERMISSION_DENIED", "插件「${app.id}」缺少权限 $perm")
                return
            }
            when (req.method) {
                "ui.setBadge" -> {
                    val raw = req.params["value"] ?: req.params["count"]
                    if (raw == null || raw is JSONValue.Null) {
                        onSetBadge(null)
                    } else {
                        val d = raw.double
                        if (d == null || !d.isFinite()) {
                            replyError(req.id, "INVALID_PARAMS", "badge value must be a finite number")
                            return
                        }
                        val n = floor(d).coerceIn(0.0, 999.0).toInt()
                        onSetBadge(if (n > 0) n else null)
                    }
                    replyResult(req.id, JSONValue.Object(mapOf("ok" to JSONValue.Bool(true))))
                }
                "ui.toast" -> {
                    val isError = req.params["type"]?.string == "error"
                    val title = req.params["title"]?.string?.trim()?.take(140)?.takeIf { it.isNotEmpty() } ?: app.displayName
                    val detail = req.params["detail"]?.string?.trim()?.take(280)?.takeIf { it.isNotEmpty() }
                    onToast(isError, title, detail)
                    replyResult(req.id, JSONValue.Object(mapOf("ok" to JSONValue.Bool(true))))
                }
                "platforms.capture" -> {
                    onOpenAccounts()
                    replyResult(req.id, JSONValue.Object(mapOf("ok" to JSONValue.Bool(true))))
                }
                "schedules.openInHost" -> {
                    onOpenSchedules()
                    replyResult(req.id, JSONValue.Object(mapOf("ok" to JSONValue.Bool(true))))
                }
                "agents.launchSession" -> {
                    val prompt = req.params["prompt"]?.string?.trim().orEmpty()
                    if (prompt.isEmpty()) {
                        replyError(req.id, "INVALID_PARAMS", "prompt is required")
                    } else {
                        onLaunchAgent(prompt)
                        replyResult(req.id, JSONValue.Object(mapOf("ok" to JSONValue.Bool(true))))
                    }
                }
            }
            return
        }
        // P0-02: Strip untrusted client-supplied approval fields on initial call.
        val cleanParams = req.params.filterKeys { it != "confirm" && it != "confirmToken" }
        forwardBridgeCall(req.copy(params = cleanParams), latestIsDark, confirmToken = null)
    }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun postMessage(rawJson: String) {
                scope.launch(Dispatchers.Main) { handleIncomingFromJS(rawJson) }
            }
        }
    }

    LaunchedEffect(isDark) {
        if (pageReadyRef.value) pushTheme(isDark)
    }

    DisposableEffect(Unit) {
        onDispose {
            disposedRef.value = true
            onClearConfirms()
            webViewRef.value?.apply {
                removeJavascriptInterface("__hsocialAndroid")
                stopLoading()
                destroy()
            }
            webViewRef.value = null
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    mediaPlaybackRequiresUserGesture = false
                    useWideViewPort = true
                    loadWithOverviewMode = true
                }
                addJavascriptInterface(bridge, "__hsocialAndroid")
                webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): WebResourceResponse? {
                        val reqUrl = request?.url ?: return WebResourceResponse(
                            "text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)),
                        )
                        if (!reqUrl.host.equals(WorkspaceAppHostProtocol.VIRTUAL_HOST, ignoreCase = true)) {
                            // Block non-virtual main/subframe document navigations; allow only passive HTTPS images/media allowed by CSP.
                            val isHttps = reqUrl.scheme.equals("https", ignoreCase = true)
                            if (request.isForMainFrame || !isHttps) {
                                return WebResourceResponse(
                                    "text/plain", "utf-8", 403, "Forbidden",
                                    mapOf("Cache-Control" to "private, no-store"),
                                    ByteArrayInputStream(ByteArray(0)),
                                )
                            }
                            return null
                        }
                        val relPath = WorkspaceAppHostProtocol.normalizeAssetPath(
                            reqUrl.scheme,
                            reqUrl.host,
                            reqUrl.path,
                            app.id,
                            entry,
                        ) ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

                        val cached = WorkspaceAppAssetCache.get(client.hostId, app.id, app.version, relPath)
                        val (rawBytes, rawMime) = if (cached != null) {
                            cached.bytes to cached.mimeType
                        } else {
                            val asset = runCatching {
                                runBlocking(Dispatchers.IO) {
                                    withContext(Dispatchers.IO) {
                                        client.call<WorkspaceAppAsset>(
                                            method = "workspaceApps.readAsset",
                                            params = mapOf("pluginId" to app.id.json, "path" to relPath.json),
                                            timeout = 25.0,
                                        )
                                    }
                                }
                            }.getOrElse { err ->
                                val msg = ManageClient.explain(err)
                                val safeMsg = escapeHtml(msg)
                                val htmlErr = if (relPath == entry) {
                                    "<!doctype html><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><body style=\"font-family:sans-serif;padding:24px;color:#666;text-align:center\"><h3 style=\"color:#222\">插件资源加载失败</h3><p>$safeMsg</p></body>"
                                } else msg
                                return WebResourceResponse(
                                    if (relPath == entry) "text/html" else "text/plain",
                                    "utf-8",
                                    502,
                                    "Bad Gateway",
                                    mapOf(
                                        "Cache-Control" to "private, no-store",
                                        "X-Content-Type-Options" to "nosniff",
                                        "Content-Security-Policy" to ERROR_CSP,
                                    ),
                                    ByteArrayInputStream(htmlErr.encodeToByteArray()),
                                )
                            }
                            val verified = WorkspaceAppHostProtocol.verifyAsset(asset, app.id, app.version, relPath)
                                ?: return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    502,
                                    "Bad Gateway",
                                    mapOf("Cache-Control" to "private, no-store", "Content-Security-Policy" to ERROR_CSP),
                                    ByteArrayInputStream("Asset integrity check failed".encodeToByteArray()),
                                )
                            WorkspaceAppAssetCache.put(client.hostId, app.id, app.version, relPath, verified, asset.mimeType)
                            verified to asset.mimeType
                        }

                        val pureMime = rawMime.substringBefore(';').trim().ifEmpty { "application/octet-stream" }
                        val isText = pureMime.startsWith("text/") || pureMime.contains("javascript") || pureMime.contains("json") || pureMime.contains("svg")
                        val finalBytes = if (relPath == entry && pureMime == "text/html") {
                            WorkspaceAppHostProtocol.injectNativeBootstrap(rawBytes.decodeToString()).encodeToByteArray()
                        } else rawBytes

                        val headers = buildMap {
                            put("Cache-Control", "private, no-store")
                            put("X-Content-Type-Options", "nosniff")
                            put("Referrer-Policy", "no-referrer")
                            if (relPath == entry || pureMime == "text/html" || pureMime.contains("svg")) {
                                put("Content-Security-Policy", PLUGIN_CSP)
                            }
                        }
                        return WebResourceResponse(
                            pureMime,
                            if (isText) "utf-8" else null,
                            200,
                            "OK",
                            headers,
                            ByteArrayInputStream(finalBytes),
                        )
                    }

                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                        val url = request?.url ?: return true
                        val scheme = url.scheme?.lowercase().orEmpty()
                        if (request.isForMainFrame &&
                            scheme == "https" &&
                            url.host.equals(WorkspaceAppHostProtocol.VIRTUAL_HOST, ignoreCase = true) &&
                            url.path?.startsWith("/${app.id}/", ignoreCase = true) == true
                        ) {
                            return false
                        }
                        // P1-05: Only open external browser links on explicit user tap in main frame.
                        if (request.isForMainFrame && request.hasGesture() && (scheme == "http" || scheme == "https")) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString())))
                            }
                        }
                        return true
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        if (!isCurrentPluginDocument(view)) return
                        pageReadyRef.value = true
                        pushTheme(latestIsDark)
                        sendToWeb(
                            mapOf(
                                "jsonrpc" to "2.0".json,
                                "method" to "host:ready".json,
                                "params" to JSONValue.Object(
                                    mapOf("pluginId" to app.id.json, "version" to app.version.json),
                                ),
                            ),
                        )
                    }
                }
                webViewRef.value = this
                loadUrl(entryUrl)
            }
        },
    )
}
