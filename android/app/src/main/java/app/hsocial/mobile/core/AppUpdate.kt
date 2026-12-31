package app.hsocial.mobile.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import app.hsocial.mobile.BuildConfig
import app.hsocial.mobile.core.AppUpdateChecker.DownloadState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import okhttp3.*
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

enum class IssueFeedbackCategory(val label: String, val githubLabel: String, val titlePrefix: String) {
    Bug("Bug 反馈", "bug", "[Android Bug]"),
    Connection("连接与配对", "bug", "[Android 连接]"),
    Feature("功能建议", "enhancement", "[Android 建议]"),
}

object AppExternalLinks {
    const val githubRepoURL = "https://github.com/honestTai/hsocial"
    const val githubQuickStartURL = "$githubRepoURL#readme"
    const val githubIssuesURL = "$githubRepoURL/issues"
    const val githubNewIssueURL = "$githubRepoURL/issues/new"
    const val supportURL = "https://hsocial.app/support"
    const val privacyURL = "https://hsocial.app/privacy"
    const val githubReleasesURL = "https://github.com/honestTai/hsocial-android/releases/latest"

    /**
     * 生成脱敏环境诊断信息（严禁包含设备指纹、Noise 密钥、主机名、IP、中继 URL、Token 或聊天正文）。
     */
    fun diagnosticSummary(
        appVersion: String,
        osVersion: String,
        deviceModel: String,
        onlineHosts: Int,
        totalHosts: Int,
        transportSummary: String,
    ): String {
        val cleanModel = deviceModel.trim().ifEmpty { "Android" }.take(64)
        val cleanOs = osVersion.trim().ifEmpty { "Android" }.take(48)
        val cleanVer = appVersion.trim().ifEmpty { "unknown" }.take(32)
        val cleanTransport = transportSummary.trim().ifEmpty { "未连接" }.take(32)
        return buildString {
            appendLine("- 客户端：Android")
            appendLine("- App 版本：$cleanVer")
            appendLine("- 系统版本：$cleanOs")
            appendLine("- 机型：$cleanModel")
            append("- 设备连接：$onlineHosts/$totalHosts 台在线（$cleanTransport）")
        }
    }

    /**
     * 生成指向主仓库 `honestTai/hsocial/issues/new` 的预填链接（自动附带 `android` 标签与脱敏环境信息）。
     */
    fun issueReportURL(
        category: IssueFeedbackCategory,
        title: String,
        description: String,
        diagnostics: String,
    ): String {
        val trimmedTitle = title.trim().take(120)
        val fullTitle = if (trimmedTitle.isEmpty()) "${category.titlePrefix} " else "${category.titlePrefix} $trimmedTitle"
        val bodyDesc = description.trim().take(2000).ifEmpty { "（请在此描述遇到的问题或建议）" }
        val body = buildString {
            appendLine("### 问题描述")
            appendLine(bodyDesc)
            appendLine()
            if (category != IssueFeedbackCategory.Feature) {
                appendLine("### 复现步骤")
                appendLine("1. ")
                appendLine("2. ")
                appendLine()
            }
            appendLine("### 环境信息（已脱敏，不含密钥与主机地址）")
            append(diagnostics.trim().take(800))
        }
        val labels = "${category.githubLabel},android"
        return "$githubNewIssueURL?labels=${encodeQuery(labels)}&title=${encodeQuery(fullTitle)}&body=${encodeQuery(body)}"
    }

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}

@Serializable
data class AppUpdateInfo(
    val version: String, val build: Int, val minBuild: Int? = null, val forceUpdate: Boolean? = null,
    val notes: String? = null, val downloadUrl: String? = null, val channel: String? = null, val publishedAt: String? = null,
    val sha256: String? = null, val size: Long? = null,
) {
    companion object {
        const val defaultFeedURL = "https://hsocial.app/android/latest.json"
        const val defaultDownloadURL = AppExternalLinks.githubReleasesURL
        private val allowedHTTPSHosts = setOf("hsocial.app", "dl.hsocial.app", "github.com")
        private val redirectHosts = allowedHTTPSHosts + setOf("objects.githubusercontent.com", "release-assets.githubusercontent.com")
        private val sha256Pattern = Regex("[0-9a-f]{64}")
        fun trustedURL(raw: String?): String? = trustedURL(raw, allowedHTTPSHosts)
        internal fun trustedRedirect(raw: String): String? = trustedURL(raw, redirectHosts)
        private fun trustedURL(raw: String?, hosts: Set<String>): String? {
            val text = raw?.trim()?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) } ?: return null
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            return text.takeIf { uri.scheme.equals("https", true) && uri.rawUserInfo == null && uri.host?.lowercase() in hosts &&
                (uri.port == -1 || uri.port in 1..65535) }
        }
    }
    val versionKey get() = "$version#$build"
    val displayVersion get() = "v$version ($build)"
    val normalizedSha256: String? get() = sha256?.trim()?.lowercase()?.takeIf(sha256Pattern::matches)
    val supportsInAppApkDownload: Boolean get() = normalizedSha256 != null && trustedURL(downloadUrl)?.let {
        URI(it).path?.endsWith(".apk", ignoreCase = true)
    } == true
    val actionTitle: String get() = when {
        supportsInAppApkDownload -> "立即下载更新"
        resolvedDownloadURL == defaultDownloadURL -> "前往 GitHub 更新"
        else -> "下载更新"
    }
    val summaryLine get() = notes.orEmpty().lineSequence().map(String::trim).firstOrNull(String::isNotEmpty)
        .orEmpty().replace(Regex("^[-*•#\\s]+"), "").ifEmpty { "包含问题修复与体验优化，建议尽快更新" }
    val resolvedDownloadURL get() = trustedURL(downloadUrl) ?: defaultDownloadURL
    fun isNewerThan(currentVersion: String, currentBuild: Int): Boolean {
        val cmp = AppVersionComparator.compare(version, currentVersion)
        return cmp > 0 || (cmp == 0 && build > currentBuild)
    }
    fun isMandatory(currentBuild: Int) = forceUpdate == true || (minBuild != null && currentBuild < minBuild)
}

object AppVersionComparator {
    fun parts(raw: String) = raw.trim().replaceFirst(Regex("^[vV]"), "").substringBefore('-').substringBefore('+')
        .split('.').filter(String::isNotEmpty).map { it.toIntOrNull() ?: 0 }
    fun compare(lhs: String, rhs: String): Int {
        val a = parts(lhs)
        val b = parts(rhs)
        for (i in 0 until maxOf(a.size, b.size)) {
            val cmp = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
            if (cmp != 0) return cmp
        }
        return 0
    }
}

internal class HttpReply(val code: Int, val text: String)

/** Consume and close the response on OkHttp's dispatcher, including on cancellation. */
internal suspend fun OkHttpClient.fetch(request: Request, seconds: Long): HttpReply = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    call.timeout().timeout(seconds, TimeUnit.SECONDS)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) {
            val reply = runCatching {
                response.use {
                    val body = it.body
                    if (body != null && body.source().request(1_048_577)) throw IOException("Response too large")
                    HttpReply(it.code, body?.string().orEmpty())
                }
            }
            cont.resumeWith(reply)
        }
    })
}

class AppUpdateChecker(
    context: Context? = null,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val currentBuild: Int = BuildConfig.VERSION_CODE,
    private val client: OkHttpClient = OkHttpClient.Builder().followRedirects(false).build(),
    private val feedURL: String = AppUpdateInfo.defaultFeedURL,
    private val clock: () -> Instant = Instant::now,
) {
    sealed interface ManualCheckOutcome {
        data class UpdateAvailable(val info: AppUpdateInfo) : ManualCheckOutcome
        data object UpToDate : ManualCheckOutcome
        data class Failed(val message: String) : ManualCheckOutcome
    }
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : DownloadState
        data object Verifying : DownloadState
        data class ReadyToInstall(
            val apkPath: String,
            val versionKey: String,
            val expectedSha256: String,
            val sha256Verified: Boolean = true,
            val needsUnknownSourcesPermission: Boolean,
        ) : DownloadState {
            fun matches(info: AppUpdateInfo): Boolean =
                versionKey == info.versionKey && expectedSha256 == info.normalizedSha256
        }
        data class Failed(val message: String) : DownloadState
    }
    data class State(val available: AppUpdateInfo? = null, val isChecking: Boolean = false,
        val lastCheckedAt: Instant? = null, val lastError: String? = null, val skippedKey: String = "",
        val downloadState: DownloadState = DownloadState.Idle)
    private val prefs = context?.getSharedPreferences("hsocial", Context.MODE_PRIVATE)
    private val skipKey = "app.update.skipped"
    private val mutableState = MutableStateFlow(State(skippedKey = prefs?.getString(skipKey, "").orEmpty()))
    val state = mutableState.asStateFlow()
    private val lock = Mutex()
    private val downloadGuard = Any()
    private var activeDownload: Job? = null
    private var activeDownloadVersionKey: String? = null
    private var activeDownloadSha256: String? = null
    private val apkClient by lazy { client.newBuilder().followRedirects(false).followSslRedirects(false).build() }
    val available get() = state.value.available
    val isChecking get() = state.value.isChecking
    val lastCheckedAt get() = state.value.lastCheckedAt
    val lastError get() = state.value.lastError
    val skippedKey get() = state.value.skippedKey
    val currentDisplayVersion get() = if (currentBuild > 0) "$currentVersion ($currentBuild)" else currentVersion
    val isMandatory get() = available?.isMandatory(currentBuild) == true
    val shouldShowBanner get() = available?.let { it.isMandatory(currentBuild) || it.versionKey != skippedKey } == true
    private fun current() = available?.let { ManualCheckOutcome.UpdateAvailable(it) } ?: ManualCheckOutcome.UpToDate

    suspend fun check(force: Boolean = false): ManualCheckOutcome {
        if (!lock.tryLock()) return current()
        try {
            if (!force && lastCheckedAt?.plusSeconds(1800)?.isAfter(clock()) == true) return current()
            mutableState.update { it.copy(isChecking = true) }
            val request = Request.Builder().url(feedURL).header("Cache-Control", "no-cache")
                .header("User-Agent", "hsocial-android/$currentVersion ($currentBuild)").build()
            val reply = client.fetch(request, 8)
            val next = when (reply.code) {
                404 -> null
                in 200..299 -> wireJson.decodeFromString<AppUpdateInfo>(reply.text).takeIf {
                    it.channel?.lowercase() !in setOf("testflight", "appstore") && it.isNewerThan(currentVersion, currentBuild)
                }
                else -> {
                    val message = "检查更新失败（HTTP ${reply.code}）"
                    mutableState.update { it.copy(lastError = message) }
                    return ManualCheckOutcome.Failed(message)
                }
            }
            synchronized(downloadGuard) {
                val ready = state.value.downloadState as? DownloadState.ReadyToInstall
                val matches = next != null && (ready?.matches(next) ?: (
                    activeDownloadVersionKey == next.versionKey && activeDownloadSha256 == next.normalizedSha256))
                if (!matches) activeDownload?.cancel()
                mutableState.update {
                    it.copy(available = next, lastCheckedAt = clock(), lastError = null,
                        downloadState = if (matches) it.downloadState else DownloadState.Idle)
                }
            }
            return current()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            val message = "无法连接更新服务器，请检查网络"
            if (force) mutableState.update { it.copy(lastError = message) }
            return ManualCheckOutcome.Failed(message)
        } finally {
            mutableState.update { it.copy(isChecking = false) }
            lock.unlock()
        }
    }
    fun skipCurrentUpdate() {
        val info = available ?: return
        if (info.isMandatory(currentBuild)) return
        prefs?.edit()?.putString(skipKey, info.versionKey)?.apply()
        mutableState.update { it.copy(skippedKey = info.versionKey) }
    }

    private fun setDownloadState(next: DownloadState) {
        mutableState.update { it.copy(downloadState = next) }
    }

    suspend fun downloadApk(updatesDir: File, info: AppUpdateInfo): File = coroutineScope {
        // Track this child scope so cancelling a transfer never cancels the caller's other work.
        val job = coroutineContext.job
        synchronized(downloadGuard) {
            check(activeDownload == null) { "已有下载任务正在进行" }
            val latest = available
            check(lastCheckedAt == null || (latest != null && latest.versionKey == info.versionKey &&
                latest.normalizedSha256 == info.normalizedSha256)) { "更新版本已变化，请重新检查" }
            activeDownload = job
            activeDownloadVersionKey = info.versionKey
            activeDownloadSha256 = info.normalizedSha256
            setDownloadState(DownloadState.Idle)
        }
        try {
            val expected = requireNotNull(info.normalizedSha256) { "安装包 SHA-256 缺失或格式无效" }
            require(info.supportsInAppApkDownload) { "安装包下载地址无效" }
            require(info.size == null || info.size in 1..ApkTransfer.MAX_BYTES) { "安装包大小无效" }
            val transfer = ApkTransfer(apkClient, info, expected, job) { next ->
                synchronized(downloadGuard) {
                    job.ensureActive()
                    setDownloadState(next)
                }
            }
            val file = withContext(Dispatchers.IO) { transfer.download(updatesDir) }
            synchronized(downloadGuard) {
                job.ensureActive()
                setDownloadState(DownloadState.ReadyToInstall(file.absolutePath, info.versionKey, expected,
                    needsUnknownSourcesPermission = false))
            }
            file
        } catch (e: Exception) {
            synchronized(downloadGuard) {
                if (e is CancellationException || !job.isActive) {
                    setDownloadState(DownloadState.Idle)
                } else {
                    val message = when (e) {
                        is ApkDownloadException -> e.message
                        is IllegalArgumentException -> "安装包地址、大小或 SHA-256 格式无效"
                        else -> null
                    }
                    setDownloadState(DownloadState.Failed(message ?: "下载失败，请检查网络和存储空间"))
                }
            }
            job.ensureActive()
            throw e
        } finally {
            synchronized(downloadGuard) {
                activeDownload = null
                activeDownloadVersionKey = null
                activeDownloadSha256 = null
            }
        }
    }

    fun cancelDownload() {
        synchronized(downloadGuard) {
            activeDownload?.cancel()
            setDownloadState(DownloadState.Idle)
        }
    }

    fun resetDownloadState() = cancelDownload()

    suspend fun downloadAndInstall(context: Context, info: AppUpdateInfo? = available): Boolean {
        val targetInfo = info ?: return false
        val apkFile = try {
            downloadApk(File(context.cacheDir, "updates"), targetInfo)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            return false
        } catch (_: Exception) {
            return false
        }
        return withContext(Dispatchers.IO) {
            val ready = state.value.downloadState as? DownloadState.ReadyToInstall ?: return@withContext false
            if (ready.apkPath != apkFile.absolutePath || !ready.matches(targetInfo)) return@withContext false
            verifyAndInstall(context, ready, coroutineContext.job)
        }
    }

    private fun needsInstallPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()

    fun installReadyApk(context: Context, expectedInfo: AppUpdateInfo? = available): Boolean {
        val ready = synchronized(downloadGuard) {
            if (activeDownload != null) return false
            val current = state.value.downloadState as? DownloadState.ReadyToInstall ?: return false
            if (expectedInfo != null && !current.matches(expectedInfo)) {
                setDownloadState(DownloadState.Idle)
                return false
            }
            current
        }
        return verifyAndInstall(context, ready)
    }

    fun installDownloadedApk(context: Context, apkFile: File, expectedSha256: String, versionKey: String): Boolean {
        val expected = expectedSha256.trim().lowercase()
        val ready = synchronized(downloadGuard) {
            if (activeDownload != null) return false
            val current = state.value.downloadState as? DownloadState.ReadyToInstall
            if (current == null || current.apkPath != apkFile.absolutePath || current.versionKey != versionKey ||
                current.expectedSha256 != expected) {
                setDownloadState(DownloadState.Failed("安装包校验失败，请重新下载"))
                return false
            }
            current
        }
        return verifyAndInstall(context, ready)
    }

    private fun verifyAndInstall(context: Context, ready: DownloadState.ReadyToInstall, job: Job? = null): Boolean {
        val apkFile = File(ready.apkPath)
        // Keep the guard free during hashing so a new feed or cancellation can invalidate this attempt.
        val valid = try {
            ApkVerifier(ready.expectedSha256, job = job).verifyFile(apkFile)
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
        return synchronized(downloadGuard) {
            job?.ensureActive()
            if (activeDownload != null || state.value.downloadState !== ready) return false
            if (!valid || !Files.isRegularFile(apkFile.toPath(), NOFOLLOW_LINKS)) {
                setDownloadState(DownloadState.Failed("安装包校验失败，请重新下载"))
                return false
            }
            try {
                val needsPermission = needsInstallPermission(context)
                setDownloadState(ready.copy(needsUnknownSourcesPermission = needsPermission))
                if (needsPermission) {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    false
                } else {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }
            } catch (_: RuntimeException) {
                setDownloadState(DownloadState.Failed("无法打开系统安装程序，请尝试在浏览器中下载"))
                false
            }
        }
    }

    fun refreshInstallPermission(context: Context) {
        val ready = state.value.downloadState as? DownloadState.ReadyToInstall ?: return
        val refreshed = ready.copy(needsUnknownSourcesPermission = needsInstallPermission(context))
        mutableState.update { if (it.downloadState === ready) it.copy(downloadState = refreshed) else it }
    }

    fun openDownload(context: Context, info: AppUpdateInfo? = available) {
        val uri = Uri.parse(info?.resolvedDownloadURL ?: AppUpdateInfo.defaultDownloadURL)
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private class ApkDownloadException(message: String) : IOException(message)

/** Pure JVM transfer. Only verified, closed files are moved into the installer's path. */
private class ApkTransfer(
    private val client: OkHttpClient,
    private val info: AppUpdateInfo,
    expectedSha256: String,
    private val job: Job,
    private val report: (DownloadState) -> Unit,
) {
    companion object {
        const val MAX_BYTES = 256L * 1024 * 1024
        const val MAX_REDIRECTS = 3
        fun safeToken(value: String) = value.take(64).replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "update" }
    }

    private val verifier = ApkVerifier(expectedSha256, info.size, job, report)

    suspend fun download(updatesDir: File): File {
        val dir = Files.createDirectories(updatesDir.toPath())
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) throw ApkDownloadException("更新目录无效")
        val target = File(updatesDir, "hsocial-${safeToken(info.version)}-${info.build}.apk")
        val part = File(updatesDir, "${target.name}.part")
        for (entry in updatesDir.listFiles() ?: throw IOException()) {
            job.ensureActive()
            if (entry != target && (entry.extension == "apk" || entry.extension == "part") &&
                !Files.isDirectory(entry.toPath(), NOFOLLOW_LINKS)) Files.deleteIfExists(entry.toPath())
        }
        if (Files.isRegularFile(target.toPath(), NOFOLLOW_LINKS)) {
            report(DownloadState.Verifying)
            try {
                verifier.verifyFile(target)
                return target
            } catch (_: IOException) {
                // A truncated or corrupt cache must be replaced by a fresh download.
            }
        }
        job.ensureActive()
        if (Files.isDirectory(target.toPath(), NOFOLLOW_LINKS)) throw IOException()
        Files.deleteIfExists(target.toPath())
        report(DownloadState.Downloading(0, info.size ?: -1L))
        try {
            fetchApk(part)
            currentCoroutineContext().ensureActive()
            Files.move(part.toPath(), target.toPath(), ATOMIC_MOVE)
            return target
        } finally {
            Files.deleteIfExists(part.toPath())
        }
    }

    private suspend fun fetchApk(part: File) {
        var url = info.resolvedDownloadURL
        for (hop in 0..MAX_REDIRECTS) {
            currentCoroutineContext().ensureActive()
            val request = Request.Builder().url(url).header("Accept-Encoding", "identity").build()
            val call = client.newCall(request)
            // Already on Dispatchers.IO. Keep cancellation wired until the entire body is closed.
            val next = suspendCancellableCoroutine<String?> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                cont.resumeWith(runCatching {
                    call.execute().use { response ->
                        when (response.code) {
                            301, 302, 303, 307, 308 -> {
                                if (hop == MAX_REDIRECTS) throw ApkDownloadException("下载重定向次数过多")
                                redirect(url, response.header("Location"))
                            }
                            200 -> {
                                val body = response.body ?: throw ApkDownloadException("安装包内容为空")
                                Files.newOutputStream(part.toPath(), CREATE_NEW).use {
                                    verifier.verifyStream(body.byteStream(), it, body.contentLength())
                                }
                                null
                            }
                            else -> throw ApkDownloadException("下载失败（HTTP ${response.code}）")
                        }
                    }
                })
            }
            url = next ?: return
        }
    }

    private fun redirect(url: String, location: String?): String {
        val next = location?.takeIf { it.isNotBlank() }?.let {
            runCatching { URI(url).resolve(it).toString() }.getOrNull()
        }
        return next?.let(AppUpdateInfo::trustedRedirect) ?: throw ApkDownloadException("下载重定向地址不受信任")
    }
}

/** Download, cache reuse and each install attempt use identical byte and digest checks. */
private class ApkVerifier(
    private val expectedSha256: String,
    private val size: Long? = null,
    private val job: Job? = null,
    private val report: (DownloadState) -> Unit = {},
) {
    private val zipHeader = byteArrayOf(0x50, 0x4b, 3, 4)

    fun verifyFile(file: File) {
        val path = file.toPath()
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) throw ApkDownloadException("安装包不是普通文件")
        Files.newInputStream(path, NOFOLLOW_LINKS).use { verifyStream(it, null, -1L) }
    }

    fun verifyStream(input: InputStream, output: OutputStream?, length: Long) {
        val total = size ?: length
        if (length > ApkTransfer.MAX_BYTES || (length >= 0 && length != total)) throw ApkDownloadException("安装包大小不符")
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var count = 0L
        var lastProgress = System.nanoTime()
        if (output != null) report(DownloadState.Downloading(0, total))
        while (true) {
            job?.ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            if (count + n > ApkTransfer.MAX_BYTES || (total >= 0 && count + n > total)) throw ApkDownloadException("安装包大小超出限制")
            if (count < zipHeader.size) {
                for (i in 0 until minOf(n, zipHeader.size - count.toInt())) {
                    if (buffer[i] != zipHeader[count.toInt() + i]) throw ApkDownloadException("安装包格式无效")
                }
            }
            output?.write(buffer, 0, n)
            digest.update(buffer, 0, n)
            count += n
            val now = System.nanoTime()
            if (output != null && now - lastProgress >= 100_000_000L) {
                report(DownloadState.Downloading(count, total))
                lastProgress = now
            }
        }
        if (output != null) {
            report(DownloadState.Downloading(count, if (total < 0) count else total))
            report(DownloadState.Verifying)
        }
        if (count < zipHeader.size || (total >= 0 && count != total)) throw ApkDownloadException("安装包大小不符")
        val expected = ByteArray(32) { expectedSha256.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        if (!MessageDigest.isEqual(expected, digest.digest())) throw ApkDownloadException("安装包 SHA-256 校验失败")
    }
}
