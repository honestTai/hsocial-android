package app.hsocial.mobile.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.hsocial.mobile.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable
import okhttp3.*
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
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
) {
    companion object {
        const val defaultFeedURL = "https://hsocial.app/android/latest.json"
        const val defaultDownloadURL = AppExternalLinks.githubReleasesURL
        private val allowedHTTPSHosts = setOf("hsocial.app", "dl.hsocial.app", "github.com")
        fun trustedURL(raw: String?): String? {
            val text = raw?.trim()?.takeIf { it.isNotEmpty() && it.none(Char::isWhitespace) } ?: return null
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            return text.takeIf { uri.scheme.equals("https", true) && uri.rawUserInfo == null && uri.host?.lowercase() in allowedHTTPSHosts }
        }
    }
    val versionKey get() = "$version#$build"
    val displayVersion get() = "v$version ($build)"
    val actionTitle get() = if (resolvedDownloadURL == defaultDownloadURL) "前往 GitHub 更新" else "下载更新"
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
    data class State(val available: AppUpdateInfo? = null, val isChecking: Boolean = false,
        val lastCheckedAt: Instant? = null, val lastError: String? = null, val skippedKey: String = "")
    private val prefs = context?.getSharedPreferences("hsocial", Context.MODE_PRIVATE)
    private val skipKey = "app.update.skipped"
    private val mutableState = MutableStateFlow(State(skippedKey = prefs?.getString(skipKey, "").orEmpty()))
    val state = mutableState.asStateFlow()
    private val lock = Mutex()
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
            mutableState.update { it.copy(available = next, lastCheckedAt = clock(), lastError = null) }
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
    fun openDownload(context: Context, info: AppUpdateInfo? = available) {
        val uri = Uri.parse(info?.resolvedDownloadURL ?: AppUpdateInfo.defaultDownloadURL)
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
