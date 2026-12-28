package app.hsocial.mobile

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.hsocial.mobile.features.remote.RemoteModifierPresentation
import app.hsocial.mobile.features.remote.RemoteShortcutCatalog
import app.hsocial.mobile.features.remote.RemoteTextChunker
import app.hsocial.mobile.features.remote.RemoteViewport
import app.hsocial.mobile.features.remote.RemoteVoiceInput
import app.hsocial.mobile.features.remote.RemoteVoicePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteShortcutTest {
    @Test
    fun modifierPresentationAdaptsMacAndWindows() {
        assertEquals("⌘", RemoteModifierPresentation.label("MetaLeft", "darwin"))
        assertEquals("Ctrl", RemoteModifierPresentation.label("MetaLeft", "win32"))
        assertEquals("⌃", RemoteModifierPresentation.label("ControlLeft", "darwin"))
        assertEquals("Win", RemoteModifierPresentation.label("ControlLeft", "windows"))
        assertEquals("⌥", RemoteModifierPresentation.label("AltLeft", "macos"))
        assertEquals("Alt", RemoteModifierPresentation.label("AltLeft", "win32"))

        val sw = RemoteShortcutCatalog.byId("switchWindow")!!
        assertEquals("⌘`", sw.badge("darwin"))
        assertEquals("Alt⎋", sw.badge("win32"))
    }

    @Test
    fun textChunkerPreservesGraphemeClustersAndStripsNewlines() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val input = "echo hello\n" + family.repeat(12) + "\r\nls -la"
        val chunks = RemoteTextChunker.prepareForRemoteInput(input, maxScalars = 36, maxUTF8Bytes = 128, stripNewlines = true)
        assertTrue(chunks.size > 1)
        chunks.forEach { chunk ->
            assertFalse(chunk.contains('\n'))
            assertFalse(chunk.contains('\r'))
            assertTrue(chunk.codePointCount(0, chunk.length) <= 36)
            assertTrue(chunk.toByteArray(Charsets.UTF_8).size <= 128)
        }
        assertEquals("echo hello " + family.repeat(12) + " ls -la", chunks.joinToString(""))
    }

    @Test
    fun voiceInputCancelClearsStateAndBlocksSending() {
        val voice = RemoteVoiceInput(context = null)
        voice.setTestStateForVerification(
            phase = RemoteVoicePhase.Listening,
            transcript = "npm test",
            errorMessage = null,
        )
        assertTrue(voice.current.canSendTranscript)

        voice.setTestStateForVerification(
            phase = RemoteVoicePhase.Idle,
            transcript = "partial",
            errorMessage = "权限不足",
        )
        assertFalse(voice.current.canSendTranscript)
        assertNull(voice.consumeTranscript())

        voice.cancel()
        assertEquals(RemoteVoicePhase.Idle, voice.current.phase)
        assertEquals("", voice.current.transcript)
        assertNull(voice.current.errorMessage)
        assertFalse(voice.current.canSendTranscript)

        voice.reportPermissionDenied()
        assertEquals(RemoteVoicePhase.Idle, voice.current.phase)
        assertTrue(voice.current.errorMessage?.contains("麦克风") == true)
        assertFalse(voice.current.canSendTranscript)

        voice.start()
        assertEquals(RemoteVoicePhase.Idle, voice.current.phase)
        assertTrue(voice.current.errorMessage?.contains("离线") == true)
        assertFalse(voice.current.canSendTranscript)
    }

    @Test
    fun remoteViewportPreservesAspectRatioZoomAndBounds() {
        val vp = RemoteViewport(
            container = Size(1080f, 2400f),
            content = Size(1920f, 1080f),
        )
        // 16:9 画面在竖屏中应严格等比居中（宽 1080，高 607.5），不拉伸变形
        assertEquals(1080f, vp.frame.width, 0.5f)
        assertEquals(607.5f, vp.frame.height, 0.5f)
        assertNull(vp.remotePoint(Offset(540f, 100f))) // 点击黑边应返回 null
        val center = vp.remotePoint(Offset(540f, 1200f))!!
        assertEquals(960f, center.x, 1f)
        assertEquals(540f, center.y, 1f)

        val zoomed = vp.zoomed(2f, Offset(540f, 1200f))
        assertEquals(2f, zoomed.zoom, 0.01f)
        assertEquals(2160f, zoomed.frame.width, 1f)
        assertEquals(1215f, zoomed.frame.height, 1f)
    }
}
