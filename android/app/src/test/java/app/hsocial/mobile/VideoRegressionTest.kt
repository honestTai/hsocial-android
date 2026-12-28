package app.hsocial.mobile

import app.hsocial.mobile.core.*
import kotlin.test.*
import org.junit.Test

class VideoRegressionTest {
    private fun packet(n: Int, key: Boolean = false) = DesktopVideoPacket(
        key, n.toUInt(), 1920, 1080, if (key) byteArrayOf(1, 2) else byteArrayOf(), byteArrayOf(1),
    )

    @Test fun overloadRetiresDiscardedFramesAndWaitsForIdr() {
        val queue = DesktopFrameQueue(2)
        val discarded = mutableListOf<UInt>()
        fun send(n: Int, key: Boolean = false) = queue.offer(packet(n, key)) { discarded.add(it) }
        assertTrue(send(1, true))
        assertTrue(send(2))
        assertFalse(send(3))
        assertFalse(send(4))
        assertTrue(send(5, true))
        assertEquals(listOf(1u, 2u, 3u, 4u), discarded)
        assertEquals(5u, queue.frames.tryReceive().getOrThrow().seq)
        assertTrue(queue.frames.tryReceive().isFailure)
    }

    @Test fun keyframeAtCapacityReplacesQueuedFramesImmediately() {
        val queue = DesktopFrameQueue(1)
        val discarded = mutableListOf<UInt>()
        queue.offer(packet(1, true)) { discarded.add(it) }
        assertTrue(queue.offer(packet(2, true)) { discarded.add(it) })
        assertEquals(listOf(1u), discarded)
        assertEquals(2u, queue.frames.tryReceive().getOrThrow().seq)
    }

    @Test fun lostWindowRecoversOnlyAfterTimeoutAndIgnoresOldAcks() {
        val window = AckWindow()
        repeat(5) { window.next(1000L + it) }
        assertFalse(window.recoverIfStalled(3003))
        assertTrue(window.recoverIfStalled(3004))
        assertFalse(window.full)
        repeat(5) { window.next(4000) }
        window.ack(5u, 4100, 6000000, 6000000)
        assertTrue(window.full)
        window.ack(6u, 4200, 6000000, 6000000)
        assertFalse(window.recoverIfStalled(7000))
    }

    @Test fun unsupportedLegacyDesktopDoesNotRetryForever() {
        val stream = RemoteDesktopStream()
        stream.receiveControl(JSONValue.from(mapOf("type" to "ended".json, "code" to "unknown_method".json)))
        assertIs<RemoteDesktopStream.Phase.Ended>(stream.phase)
    }
}
