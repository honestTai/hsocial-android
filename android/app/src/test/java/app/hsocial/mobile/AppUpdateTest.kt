package app.hsocial.mobile

import android.content.ContextWrapper
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.AppUpdateChecker.DownloadState
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.time.Instant
import kotlin.test.assertFailsWith

class AppUpdateTest {
    @Test fun versionThenBuildAndMandatoryPolicy() {
        assertEquals(0, AppVersionComparator.compare(" v0.2.0-beta.2", "0.2+build"))
        assertEquals(1, AppVersionComparator.compare("0.10.0", "0.2.9"))
        assertEquals(-1, AppVersionComparator.compare("0.2.0", "0.2.1"))
        val update = AppUpdateInfo("0.2.0", 17, minBuild = 15)
        assertTrue(update.isNewerThan("0.2.0", 16))
        assertFalse(update.isNewerThan("0.2.0", 17))
        assertFalse(update.isNewerThan("0.3.0", 1))
        assertTrue(update.isNewerThan("0.1.0", 99))
        assertFalse(update.isMandatory(15))
        assertTrue(update.isMandatory(14))
        assertTrue(update.copy(forceUpdate = true).isMandatory(16))
    }
    @Test fun androidFeedLinksAndSummary() {
        assertEquals("https://hsocial.app/android/latest.json", AppUpdateInfo.defaultFeedURL)
        for (host in listOf("hsocial.app", "dl.hsocial.app", "github.com")) {
            val url = "https://$host/android/release"
            assertEquals(url, AppUpdateInfo.trustedURL(url))
        }
        for (bad in listOf("https://hsocial.app.bad.test", "http://github.com", "https://a@github.com", "javascript:open()",
            "https://hsocial.app/a b", "https://testflight.apple.com", "https://github.com\\@evil.example")) {
            assertNull(AppUpdateInfo.trustedURL(bad))
            assertEquals(AppExternalLinks.githubReleasesURL, AppUpdateInfo("1", 1, downloadUrl = bad).resolvedDownloadURL)
        }
        val info = wireJson.decodeFromString<AppUpdateInfo>("""{"version":"1.1","build":21,"channel":"android","notes":"\n- 修复投屏\n- 新功能","extra":42}""")
        assertEquals("修复投屏", info.summaryLine)
        assertEquals("v1.1 (21)", info.displayVersion)
        assertEquals("1.1#21", info.versionKey)
        assertTrue(info.copy(notes = " \n ").summaryLine.isNotEmpty())
    }
    @Test fun checksThrottleSkipForceFailureAndClearOn404() = runBlocking {
        var calls = 0
        var response = 200 to """{"version":"1.0.0","build":21}"""
        var now = Instant.EPOCH
        var url = ""
        val client = testHttp { req -> calls++; url = req.url.toString(); response }
        val checker = AppUpdateChecker(currentVersion = "1.0", currentBuild = 20, client = client, clock = { now })
        assertTrue(checker.check() is AppUpdateChecker.ManualCheckOutcome.UpdateAvailable)
        assertEquals(AppUpdateInfo.defaultFeedURL, url)
        assertTrue(checker.shouldShowBanner)
        checker.skipCurrentUpdate()
        assertFalse(checker.shouldShowBanner)
        now = now.plusSeconds(1799)
        checker.check()
        assertEquals(1, calls)
        response = 200 to """{"version":"1.1","build":22,"minBuild":21}"""
        now = now.plusSeconds(1)
        checker.check()
        assertEquals(2, calls)
        checker.skipCurrentUpdate()
        assertTrue(checker.isMandatory && checker.shouldShowBanner)
        response = 503 to ""
        assertTrue(checker.check(force = true) is AppUpdateChecker.ManualCheckOutcome.Failed)
        assertTrue(checker.lastError!!.contains("503"))
        assertEquals(22, checker.available?.build)
        response = 404 to ""
        assertEquals(AppUpdateChecker.ManualCheckOutcome.UpToDate, checker.check(force = true))
        assertNull(checker.lastError)
        assertNull(checker.available)
        assertFalse(checker.state.value.isChecking)
        response = 200 to """{"version":"2.0","build":24,"channel":"testflight"}"""
        assertEquals(AppUpdateChecker.ManualCheckOutcome.UpToDate, checker.check(force = true))
    }

    @get:Rule val temp = TemporaryFolder()
    private val apk = byteArrayOf(0x50, 0x4b, 3, 4) + ByteArray(100_000) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val release = AppUpdateInfo("1.0.1", 23, downloadUrl = "https://dl.hsocial.app/app.apk",
        sha256 = hash, size = apk.size.toLong())

    private fun apkClient(reply: (Interceptor.Chain) -> Response) = OkHttpClient.Builder()
        .addInterceptor { reply(it) }.build()

    private fun Interceptor.Chain.respond(body: ResponseBody = apk.toResponseBody(), location: String? = null) =
        Response.Builder().request(request()).protocol(Protocol.HTTP_1_1).message("fixture")
            .code(if (location == null) 200 else 302).body(body)
            .apply { if (location != null) header("Location", location) }.build()

    @Test fun apkFeedFieldsAndActions() {
        val info = wireJson.decodeFromString<AppUpdateInfo>(
            """{"version":"1.0.1","build":23,"sha256":" ${hash.uppercase()} ","size":100004,"downloadUrl":"https://github.com/app.APK?x=1#download"}""")
        assertEquals(hash, info.normalizedSha256)
        assertEquals(release.size, info.size)
        assertTrue(info.supportsInAppApkDownload)
        assertEquals("立即下载更新", info.actionTitle)
        val legacy = wireJson.decodeFromString<AppUpdateInfo>("""{"version":"1","build":1}""")
        assertNull(legacy.size)
        assertNull(legacy.normalizedSha256)
        assertEquals("前往 GitHub 更新", legacy.actionTitle)
        assertEquals("下载更新", legacy.copy(downloadUrl = "https://hsocial.app/download").actionTitle)
        for (digest in listOf(null, "", "0".repeat(63), "g".repeat(64))) {
            val browserOnly = info.copy(sha256 = digest)
            assertFalse(browserOnly.supportsInAppApkDownload)
            assertEquals("下载更新", browserOnly.actionTitle)
            assertEquals(info.downloadUrl, browserOnly.resolvedDownloadURL)
        }
        for (url in listOf(null, "https://github.com/?name=a.apk", "https://objects.githubusercontent.com/a.apk",
            "https://evil.test/a.apk", "http://hsocial.app/a.apk", "https://a@github.com/a.apk")) {
            assertFalse(info.copy(downloadUrl = url).supportsInAppApkDownload)
        }
    }

    @Test fun verifiesReusesAndReplacesCacheOnlyWithMatchingDigest() = runBlocking {
        val dir = temp.newFolder()
        for (name in listOf("old.apk", "old.apk.part", "keep.txt")) dir.resolve(name).writeText("old")
        var calls = 0
        val checker = AppUpdateChecker(client = apkClient { calls++; it.respond() })
        val target = checker.downloadApk(dir, release.copy(sha256 = " ${hash.uppercase()} "))
        assertEquals(dir.resolve("hsocial-1.0.1-23.apk"), target)
        assertArrayEquals(apk, target.readBytes())
        assertEquals(setOf(target.name, "keep.txt"), dir.list()!!.toSet())
        dir.resolve("leftover.part").createNewFile()
        assertEquals(target, checker.downloadApk(dir, release))
        assertFalse(dir.resolve("leftover.part").exists())
        assertEquals(1, calls)
        target.writeBytes(apk.clone().apply { this[lastIndex]++ })
        checker.downloadApk(dir, release)
        assertEquals(2, calls)
        assertArrayEquals(apk, target.readBytes())
        assertFailsWith<IllegalArgumentException> { checker.downloadApk(dir, release.copy(sha256 = null)) }
        assertEquals(2, calls)
        checker.resetDownloadState()
        assertEquals(DownloadState.Idle, checker.state.value.downloadState)
    }

    @Test fun invalidMetadataIsRejectedBeforeStartingNetwork() = runBlocking {
        val checker = AppUpdateChecker(client = apkClient { fail("unexpected request"); it.respond() })
        val dir = temp.newFolder()
        for (info in listOf(release.copy(sha256 = null), release.copy(sha256 = ""), release.copy(sha256 = "z".repeat(64)),
            release.copy(size = 0), release.copy(size = 268435457), release.copy(downloadUrl = "https://evil.test/a.apk"))) {
            assertFailsWith<IllegalArgumentException> { checker.downloadApk(dir, info) }
            assertTrue(checker.state.value.downloadState is DownloadState.Failed)
        }
        assertTrue(dir.list()!!.isEmpty())
    }

    @Test fun rejectsDigestSizeMagicAndOversizedResponsesWithoutLeavingFiles() = runBlocking {
        val dir = temp.newFolder()
        for ((info, body) in listOf(
            release.copy(sha256 = "0".repeat(64)) to apk.toResponseBody(),
            release.copy(size = release.size!! + 1) to apk.toResponseBody(),
            release.copy(size = 10) to apk.inputStream().source().buffer().asResponseBody(),
            release.copy(size = null) to "PK00not an apk".toResponseBody(),
            release.copy(size = null) to "PK".toResponseBody(),
            release.copy(size = null) to apk.inputStream().source().buffer().asResponseBody(contentLength = 268435457),
        )) {
            val checker = AppUpdateChecker(client = apkClient { it.respond(body) })
            assertFailsWith<IOException> { checker.downloadApk(dir, info) }
            assertTrue(checker.state.value.downloadState is DownloadState.Failed)
            assertTrue(dir.list()!!.isEmpty())
        }
    }

    @Test fun followsOnlyTrustedHttpsRedirectsUpToThreeHops() = runBlocking {
        val dir = temp.newFolder()
        for (location in listOf("http://github.com/a", "https://github.com.evil.test/a", "https://u@github.com/a",
            "//evil.test/a", "https://@github.com/a", "/loop")) {
            var calls = 0
            val checker = AppUpdateChecker(client = apkClient { calls++; it.respond(location = location) })
            assertFailsWith<IOException> { checker.downloadApk(dir, release) }
            assertEquals(if (location == "/loop") 4 else 1, calls)
            assertTrue(dir.list()!!.isEmpty())
        }
        val locations = listOf("/new.apk", "https://objects.githubusercontent.com/a",
            "https://release-assets.githubusercontent.com/b?sig=fixture")
        var calls = 0
        val checker = AppUpdateChecker(client = apkClient { it.respond(location = locations.getOrNull(calls++)) })
        assertArrayEquals(apk, checker.downloadApk(dir, release).readBytes())
        assertEquals(4, calls)
    }

    @Test fun progressIncludesFinalByteCountBeforeVerificationAndReady() = runBlocking {
        val dir = temp.newFolder()
        val checker = AppUpdateChecker(client = apkClient { it.respond(apk.inputStream().source().buffer().asResponseBody()) })
        val events = mutableListOf<DownloadState>()
        val collector = launch(Dispatchers.Unconfined) { checker.state.collect { events += it.downloadState } }
        val info = release.copy(version = "../../bad/name", size = null)
        val file = try {
            checker.downloadApk(dir, info)
        } finally {
            collector.cancelAndJoin()
        }
        assertEquals(dir, file.parentFile)
        assertEquals(listOf(DownloadState.Downloading(apk.size.toLong(), apk.size.toLong()), DownloadState.Verifying,
            DownloadState.ReadyToInstall(file.absolutePath, info.versionKey, hash, needsUnknownSourcesPermission = false)), events.takeLast(3))
    }

    @Test fun interruptedResponseLeavesNoPartsAndAllowsRetry() = runBlocking {
        val dir = temp.newFolder()
        var calls = 0
        val checker = AppUpdateChecker(client = apkClient { chain ->
            if (++calls == 1) {
                val stream = object : java.io.ByteArrayInputStream(apk) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (pos > 0) throw IOException("private request details")
                        return super.read(b, off, minOf(16, len))
                    }
                }
                chain.respond(stream.source().buffer().asResponseBody())
            } else chain.respond()
        })
        assertFailsWith<IOException> { checker.downloadApk(dir, release) }
        val failed = checker.state.value.downloadState as DownloadState.Failed
        assertFalse(failed.message.contains("private request details"))
        assertTrue(dir.list()!!.isEmpty())
        val file = checker.downloadApk(dir, release)
        assertEquals(DownloadState.ReadyToInstall(file.absolutePath, release.versionKey, hash, needsUnknownSourcesPermission = false), checker.state.value.downloadState)
    }

    @Test fun checkInvalidatesOnlyStaleReleases() = runBlocking {
        for (next in listOf(release.copy(version = "1.0.2"), release.copy(build = 24),
            release.copy(sha256 = "0".repeat(64)), release.copy(sha256 = null), null)) {
            var feed: AppUpdateInfo? = release
            val checker = AppUpdateChecker(currentVersion = "1.0.0", currentBuild = 22, client = apkClient { chain ->
                if (chain.request().url.encodedPath.endsWith(".apk")) chain.respond()
                else chain.respond(wireJson.encodeToString(AppUpdateInfo.serializer(), feed ?: release).toResponseBody())
                    .newBuilder().code(if (feed == null) 404 else 200).build()
            })
            checker.check()
            checker.downloadApk(temp.newFolder(), checker.available!!)
            val ready = checker.state.value.downloadState as DownloadState.ReadyToInstall
            feed = release.copy(sha256 = hash.uppercase(), notes = "changed")
            checker.check(force = true)
            assertEquals(ready, checker.state.value.downloadState)
            feed = next
            checker.check(force = true)
            assertEquals(next, checker.available)
            assertEquals(DownloadState.Idle, checker.state.value.downloadState)
        }
    }

    @Test fun installRejectsTamperedBytesBeforeOpeningInstaller() = runBlocking {
        val checker = AppUpdateChecker(client = apkClient { it.respond() })
        val file = checker.downloadApk(temp.newFolder(), release)
        file.writeBytes(apk.clone().apply { this[lastIndex]++ })
        assertFalse(checker.installReadyApk(ContextWrapper(null)))
        assertEquals(DownloadState.Failed("安装包校验失败，请重新下载"), checker.state.value.downloadState)
    }

    @Test fun installRejectsDifferentExpectedReleaseAndNonRegularFile() = runBlocking {
        val checker = AppUpdateChecker(client = apkClient { it.respond() })
        val dir = temp.newFolder()
        for (wrong in listOf(release.copy(build = 24), release.copy(sha256 = null), release.copy(sha256 = "a".repeat(64)))) {
            checker.downloadApk(dir, release)
            assertFalse(checker.installReadyApk(ContextWrapper(null), wrong))
            assertEquals(DownloadState.Idle, checker.state.value.downloadState)
        }
        val file = checker.downloadApk(dir, release)
        assertTrue(file.renameTo(dir.resolve("original")))
        assertTrue(file.mkdir())
        assertFalse(checker.installDownloadedApk(ContextWrapper(null), file, hash, release.versionKey))
        assertEquals(DownloadState.Failed("安装包校验失败，请重新下载"), checker.state.value.downloadState)
    }

    @Test fun directInstallRechecksBytesAndDigestBinding() = runBlocking {
        val checker = AppUpdateChecker(client = apkClient { it.respond() })
        val dir = temp.newFolder()
        val file = checker.downloadApk(dir, release)
        val tampered = apk.clone().apply { this[lastIndex]++ }
        file.writeBytes(tampered)
        val changedHash = MessageDigest.getInstance("SHA-256").digest(tampered).joinToString("") { "%02x".format(it) }
        assertFalse(checker.installDownloadedApk(ContextWrapper(null), file, changedHash, release.versionKey))
        assertEquals(DownloadState.Failed("安装包校验失败，请重新下载"), checker.state.value.downloadState)
        checker.downloadApk(dir, release)
        file.writeBytes(tampered)
        assertFalse(checker.installDownloadedApk(ContextWrapper(null), file, hash, release.versionKey))
        assertEquals(DownloadState.Failed("安装包校验失败，请重新下载"), checker.state.value.downloadState)
    }

    @Test fun publishScriptRequiresDigestOrLocalApk() {
        val script = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { it.resolve("tools/publish-android-version.mjs") }.first { it.isFile }
        fun dryRun(vararg args: String): Pair<Int, String> {
            val process = ProcessBuilder("node", script.absolutePath, "--dry-run", "--version", release.version,
                "--build", release.build.toString(), "--download-url", release.downloadUrl!!, *args)
                .redirectErrorStream(true).start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            return process.waitFor() to text
        }
        val missing = dryRun()
        assertNotEquals(0, missing.first)
        assertTrue(missing.second.contains("--sha256"))
        assertNotEquals(0, dryRun("--sha256", "z".repeat(64)).first)
        val file = temp.newFile("release.apk").apply { writeBytes(apk) }
        assertNotEquals(0, dryRun("--apk", file.path, "--sha256", "0".repeat(64)).first)
        for ((code, text) in listOf(dryRun("--sha256", hash.uppercase()), dryRun("--apk", file.path))) {
            assertEquals(text, 0, code)
            val info = wireJson.decodeFromString<AppUpdateInfo>(text)
            assertEquals(hash, info.sha256)
            assertTrue(info.supportsInAppApkDownload)
        }
    }

    @Test fun cancellingDuringReadStopsCallAndCleansPartialFile() = runBlocking {
        for (cancelVia in listOf("checker", "caller", "version", "digest", "removed")) {
            val dir = temp.newFolder()
            val started = CompletableDeferred<Unit>()
            val checker = AppUpdateChecker(currentVersion = "1.0.0", currentBuild = 22, client = apkClient { chain ->
                if (chain.request().url.encodedPath.endsWith(".json")) {
                    val next = if (cancelVia == "digest") release.copy(sha256 = "a".repeat(64)) else release.copy(build = 24)
                    return@apkClient chain.respond(wireJson.encodeToString(AppUpdateInfo.serializer(), next).toResponseBody())
                        .newBuilder().code(if (cancelVia == "removed") 404 else 200).build()
                }
                val stream = object : InputStream() {
                    var first = true
                    override fun read() = error("expected buffered reads")
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (first) {
                            first = false
                            apk.copyInto(b, off, 0, 8)
                            return 8
                        }
                        started.complete(Unit)
                        val deadline = System.nanoTime() + 5_000_000_000L
                        while (!chain.call().isCanceled() && System.nanoTime() < deadline) Thread.sleep(5)
                        throw IOException("interrupted")
                    }
                }
                chain.respond(stream.source().buffer().asResponseBody())
            })
            val job = async { checker.downloadApk(dir, release) }
            withTimeout(3000) { started.await() }
            assertTrue(dir.list()!!.any { it.endsWith(".part") })
            assertTrue(checker.state.value.downloadState is DownloadState.Downloading)
            assertFailsWith<IllegalStateException> { checker.downloadApk(dir, release) }
            when (cancelVia) {
                "checker" -> checker.cancelDownload()
                "caller" -> job.cancel()
                else -> checker.check(force = true)
            }
            withTimeout(3000) { assertFailsWith<CancellationException> { job.await() }; job.join() }
            assertEquals(DownloadState.Idle, checker.state.value.downloadState)
            assertTrue(dir.list()!!.isEmpty())
        }
    }

    @Test fun issueReportUrlAndSanitizedDiagnostics() {
        val diag = AppExternalLinks.diagnosticSummary(
            appVersion = "0.2.0 (17)",
            osVersion = "Android 15 (API 35)",
            deviceModel = "Google Pixel 6",
            onlineHosts = 1,
            totalHosts = 2,
            transportSummary = "局域网直连",
        )
        assertTrue(diag.contains("Android"))
        assertTrue(diag.contains("0.2.0 (17)"))
        assertTrue(diag.contains("1/2 台在线"))
        val url = AppExternalLinks.issueReportURL(
            category = IssueFeedbackCategory.Bug,
            title = "测试崩溃",
            description = "点击后闪退",
            diagnostics = diag,
        )
        assertTrue(url.startsWith("https://github.com/honestTai/hsocial/issues/new?"))
        assertTrue(url.contains("labels=bug%2Candroid"))
        assertTrue(url.contains("title=%5BAndroid%20Bug%5D%20"))
        assertTrue(url.contains("body="))
        assertFalse(url.contains("+"))
        val featUrl = AppExternalLinks.issueReportURL(
            category = IssueFeedbackCategory.Feature,
            title = "",
            description = "",
            diagnostics = diag,
        )
        assertTrue(featUrl.contains("labels=enhancement%2Candroid"))
    }
}
