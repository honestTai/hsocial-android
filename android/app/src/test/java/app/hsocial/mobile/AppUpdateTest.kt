package app.hsocial.mobile

import app.hsocial.mobile.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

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
