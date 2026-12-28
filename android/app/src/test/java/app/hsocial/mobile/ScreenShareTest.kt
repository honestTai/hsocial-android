package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.store.DeviceIdentity
import kotlin.test.*
import kotlinx.coroutines.*
import org.junit.Test

class ScreenShareTest {
    @Test
    fun avccRoundTripWithThreeAndFourByteStartCodes() {
        val input = byteArrayOf(0, 0, 0, 1, 103, 100, 0, 31, 0, 0, 1, 104, 42)
        val nal = Avc.units(input)
        assertEquals(2, nal.size)
        val config = Avc.config(nal[0], nal[1])
        val params = Avc.parameters(config)
        assertContentEquals(byteArrayOf(0, 0, 0, 1, 103, 100, 0, 31), params[0])
        assertContentEquals(byteArrayOf(0, 0, 0, 1, 104, 42), params[1])
        assertContentEquals(params[0] + params[1], Avc.annexB(Avc.avcc(nal)))
        assertContentEquals(params[1], Avc.annexB(byteArrayOf(0, 2, 104, 42), 2))
    }

    @Test
    fun malformedLengthsAreRejected() {
        assertFailsWith<IllegalArgumentException> { Avc.annexB(byteArrayOf(0, 0, 0, 9, 1)) }
        assertFailsWith<IllegalArgumentException> { Avc.annexB(byteArrayOf(0, 0, 0, 0)) }
        assertFailsWith<IllegalArgumentException> { Avc.parameters(byteArrayOf(1, 2, 3)) }
    }

    @Test
    fun cumulativeAckAndAdaptation() {
        val w = AckWindow()
        repeat(5) { w.next(1000) }
        assertTrue(w.full)
        assertEquals(6000000, w.ack(6u, 2000, 6000000, 6000000))
        assertTrue(w.full)
        assertEquals(4200000, w.ack(3u, 2000, 6000000, 6000000))
        assertFalse(w.full)
        assertEquals(4200000, w.ack(2u, 4400, 4200000, 6000000))
        val seq = w.next(6000)
        assertEquals(5040000, w.ack(seq, 6050, 4200000, 6000000))
        repeat(5) { w.next(7000) }
        w.reset()
        assertFalse(w.full)
    }

    @Test
    fun qualityLimits() {
        assertEquals(ScreenEncoder.Limits(1920, 12000000), ScreenEncoder.limits("sharp"))
        assertEquals(ScreenEncoder.Limits(1080, 1800000), ScreenEncoder.limits("smooth"))
        assertEquals(ScreenEncoder.Limits(1600, 6000000), ScreenEncoder.limits(null))
        val (w, h) = ScreenEncoder.alignedDimensions(1080, 2340, 1600)
        assertEquals(0, w % 16)
        assertEquals(0, h % 16)
        assertTrue(w in 16..1600 && h in 16..1600)
    }

    @Test
    fun dedicatedScreenConnectionStartsAcknowledgesAndEnds() = runBlocking {
        withTimeout(8000) {
            TestBridge().use { bridge ->
                val stopped = CompletableDeferred<String>()
                val ops = mutableListOf<String>()
                val fake =
                    object : ScreenEncoding {
                        override fun start(quality: String?, send: (ByteArray) -> Unit) {
                            ops.add("start:$quality")
                            send(
                                DesktopVideoPacket(true, 1u, 8, 8, byteArrayOf(), byteArrayOf(42))
                                    .encode()
                            )
                        }

                        override fun stop() {
                            ops.add("stop")
                        }

                        override fun handle(op: String, seq: UInt, quality: String?) {
                            ops.add("$op:$seq")
                        }
                    }
                val link =
                    ScreenShareLink(bridge.host, DeviceIdentity.loadOrCreate(), fake) {
                        stopped.complete(it)
                    }
                val test =
                    async(Dispatchers.IO) {
                        bridge.accept {
                            assertEquals("screen", hello["purpose"]?.string)
                            welcome()
                            val req = request()
                            assertEquals("screen.share", req["method"]?.string)
                            json("""{"type":"response","id":${req["id"]?.int},"result":{}}""")
                            val id = req["params"]?.get("streamId")!!.int!!.toUInt()
                            sendBytes(
                                id,
                                """{"op":"start","quality":"smooth"}""".encodeToByteArray(),
                            )
                            assertEquals(1u, DesktopVideoPacket.parse(binary().data)?.seq)
                            for (op in listOf("ack", "keyframe", "stop")) sendBytes(
                                id,
                                """{"op":"$op","seq":1}""".encodeToByteArray(),
                            )
                            stopped.await()
                        }
                    }
                try {
                    link.start()
                    test.await()
                    assertTrue(stopped.await().contains("结束"))
                    assertTrue(
                        ops.containsAll(listOf("start:smooth", "ack:1", "keyframe:1", "stop"))
                    )
                } finally {
                    link.stop()
                }
            }
        }
    }
}
