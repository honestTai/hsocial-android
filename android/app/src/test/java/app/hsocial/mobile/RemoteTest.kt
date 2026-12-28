package app.hsocial.mobile

import app.hsocial.mobile.core.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RemoteTest {
    @Test
    fun delayedDecoderOutputUsesItsOwnSequence() {
        val acks = DesktopFrameAcks()
        val first = acks.submit(UInt.MAX_VALUE, 1000)
        val second = acks.submit(0u, 1000)
        assertTrue(second > first)
        assertNull(acks.decoded(999))
        assertEquals(0u, acks.decoded(second))
        assertNull(acks.decoded(second))
        assertEquals(UInt.MAX_VALUE, acks.decoded(first))
        assertTrue(acks.discard().isEmpty())
    }

    @Test
    fun stalledDecoderRetiresPendingFramesOnReset() {
        val acks = DesktopFrameAcks()
        val first = acks.submit(7u, 0)
        acks.submit(8u, 1000)
        assertFalse(acks.stalled(1_199_999))
        assertTrue(acks.stalled(1_200_000))
        assertEquals(listOf(7u, 8u), acks.discard())
        assertNull(acks.decoded(first))
        assertFalse(acks.stalled(2_000_000))
    }

    @Test
    fun bridgePacketAndBounds() {
        val raw = byteArrayOf(1, 1, 0, 0, 1, 2, 10, 0, 6, 118, 0, 4, 1, 100, 0, 51, 9, 8, 7)
        val packet = DesktopVideoPacket.parse(raw)!!
        assertTrue(packet.key)
        assertEquals(258u, packet.seq)
        assertEquals(2560, packet.width)
        assertEquals(1654, packet.height)
        assertContentEquals(raw, packet.encode())
        assertContentEquals(byteArrayOf(9, 8, 7), packet.data)
        assertNull(DesktopVideoPacket.parse(raw.copyOf(14)))
        assertNull(DesktopVideoPacket.parse(byteArrayOf()))
        val max = DesktopVideoPacket(false, UInt.MAX_VALUE, 1, 2, byteArrayOf(), byteArrayOf(1))
        assertEquals(UInt.MAX_VALUE, DesktopVideoPacket.parse(max.encode())?.seq)
    }

    @Test
    fun controlAndTerminalCodes() {
        val remote = RemoteDesktopStream()
        fun receive(json: String) =
            remote.receiveControl(
                DesktopVideoPacket.control(byteArrayOf(2) + json.encodeToByteArray())!!
            )
        var text = ""
        remote.onClipboard = { text = it }
        receive("""{"type":"clipboard","id":0,"text":"ignore"}""")
        assertEquals("", text)
        receive("""{"type":"clipboard","id":1,"text":"ok"}""")
        assertEquals("ok", text)
        receive("""{"type":"stats","rtt":12}""")
        assertEquals(12, remote.state.value.rtt)
        receive("""{"type":"ended","code":"offline"}""")
        assertIs<RemoteDesktopStream.Phase.Connecting>(remote.phase)
        receive("""{"type":"ended","code":"remote_disabled"}""")
        assertIs<RemoteDesktopStream.Phase.Ended>(remote.phase)
        assertEquals(listOf(1200L, 2500L, 4000L, 6000L), RemoteDesktopStream.deadlines)
    }

    @Test
    fun ownershipAndLegacyHosts() {
        val state =
            wireJson.decodeFromString<RemoteStatus>(
                """{"allowed":true,"terminals":[{"id":"t","name":"PTY","agent":true,"held":false}],"browsers":[{"id":"p","held":true,"sessionId":"s","url":"https://example.org/path"}],"computer":{"supported":true,"active":{"name":"a","held":false,"shared":true}}}"""
            )
        assertNull(state.desktop)
        assertFalse(state.terminals!!.single().writable)
        assertFalse(state.computer!!.active!!.writable)
        val page = state.browsers!!.single()
        assertTrue(page.writable)
        assertEquals("example.org", page.displayTitle)
        assertFalse(page.copy(held = false).writable)
        assertEquals(SystemStats(), wireJson.decodeFromString<SystemStats>("{}"))
        assertEquals(42, wireJson.decodeFromString<SystemStats>("""{"cpuPercent":42}""").cpuPercent)
    }

    @Test
    fun qualityAndChordOrder() {
        assertEquals(1000, RemoteQuality.auto.settings(true).maxDim)
        assertEquals(0.3, RemoteQuality.auto.settings(false).pause)
        assertEquals("KeyC", DesktopKeys.code('c'))
        assertEquals("Digit3", DesktopKeys.code('3'))
        assertNull(DesktopKeys.code('你'))
        assertEquals(
            listOf("MetaLeft+", "KeyC+", "KeyC-", "MetaLeft-"),
            DesktopKeys.chord(listOf("MetaLeft", "KeyC")).map {
                it["code"]!!.string + if (it["down"]?.bool == true) "+" else "-"
            },
        )
    }

    @Test
    fun queuePreservesInputOrder() = runTest {
        val q = RemoteQueue(this)
        val result = mutableListOf<Int>()
        q.add {
            delay(100)
            result.add(1)
        }
        q.add { result.add(2) }
        assertEquals(2, q.depth)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(1, 2), result)
        assertEquals(0, q.depth)
    }
}
