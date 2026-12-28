@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.*
import app.hsocial.mobile.core.relay.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RPCDispatcherTest {
    private fun reply(json: String, type: RPCProjection): Result<Any> =
        (IncomingMessage.decode(
                """{"type":"response","id":"42","result":$json}""".encodeToByteArray(),
                mapOf(42 to type),
                true,
            ) as IncomingMessage.Reply)
            .result

    @Test
    fun projectionsAndUnknownIds() {
        assertEquals(
            "s",
            (reply("""{"session":$sessionJson}""", RPCProjection.session).getOrThrow()
                    as SessionResponse)
                .session
                ?.id,
        )
        assertIs<MobileSessionsResponse>(
            reply("""{"sessions":[]}""", RPCProjection.sessions).getOrThrow()
        )
        assertTrue(reply("{}", RPCProjection.file).isFailure)
        assertEquals(JSONValue.Null, reply("null", RPCProjection.raw).getOrThrow())
        assertEquals(
            IncomingMessage.Ignored,
            IncomingMessage.decode(
                """{"type":"response","id":5}""".encodeToByteArray(),
                emptyMap(),
                true,
            ),
        )
    }

    @Test
    fun errorsOnlyFailTheirOwnCall() {
        val m =
            IncomingMessage.decode(
                """{"type":"error","id":3,"error":{"code":"restricted","message":"no"}}"""
                    .encodeToByteArray(),
                mapOf(3 to RPCProjection.raw),
                true,
            )
        assertEquals(
            "restricted",
            ((m as IncomingMessage.Reply).result.exceptionOrNull() as RemoteError).code,
        )
    }

    @Test
    fun typedPeerAndRawCompatibility() {
        val bytes =
            """{"type":"event","event":{"channel":"peer:event","hostId":"p","event":{"channel":"acp:session","seq":8,"session":$sessionJson}}}"""
                .encodeToByteArray()
        val push = (IncomingMessage.decode(bytes, emptyMap(), true) as IncomingMessage.Event).push
        assertEquals("p", push.peer)
        assertEquals(8, push.seq)
        assertIs<IncomingMessage.Control>(IncomingMessage.decode(bytes, emptyMap(), false))
    }

    @Test
    fun compressedJsonThenFragmentedStream() {
        val key = ByteArray(32) { it.toByte() }
        val tx = SecureChannel(NoiseCipherState(key), NoiseCipherState())
        val rx = FrameReceiver(SecureChannel.Receiver(NoiseCipherState(key)))
        val bytes = ByteArray(140000) { 123 }
        val json = JSONValue.Object(mapOf("type" to "hello".json, "body" to "a".repeat(5000).json))
        val frames = tx.sealJSON(json) + tx.sealBytes(7u, bytes)
        val received = frames.mapNotNull { rx.receive(it, emptyMap(), true) }
        assertEquals(2, received.size)
        assertEquals(json, (received.first() as IncomingMessage.Control).value)
        assertContentEquals(bytes, (received.last() as IncomingMessage.Bytes).data)
    }

    @Test
    fun timeoutCancellationAndDisconnectReleaseAllWaiters() = runTest {
        val d = RPCDispatcher()
        val calls =
            List(4) { i ->
                async(start = CoroutineStart.UNDISPATCHED) {
                    runCatching { d.wait(i, RPCProjection.raw, 60.0) }
                }
            }
        val timers = calls.indices.map { d.timer(it)!! }
        d.finish(0, Result.success(JSONValue.Null))
        d.finish(1, Result.failure(RemoteError("error", "no")))
        calls[2].cancelAndJoin()
        d.failAll(RemoteError("offline", "lost"))
        assertTrue(calls[0].await().isSuccess)
        assertTrue(calls[1].await().isFailure)
        assertTrue(calls[3].await().isFailure)
        assertTrue(timers.all { it.isCancelled })
        assertTrue(d.isEmpty && d.projections.isEmpty())
        assertEquals(
            "timeout",
            assertFailsWith<RemoteError> { d.wait(5, RPCProjection.raw, 0.01) }.code,
        )
        assertEquals(10L, testScheduler.currentTime)
    }

    @Test
    fun immediateResponseAndSendFailure() = runTest {
        val d = RPCDispatcher()
        assertEquals("ok", d.wait(1, RPCProjection.raw, 1.0) { d.finish(1, Result.success("ok")) })
        assertFailsWith<IllegalStateException> {
            d.wait(2, RPCProjection.raw, 1.0) { error("send") }
        }
        assertTrue(d.isEmpty)
    }

    @Test fun confirmationDetailIsWhitelisted() {
        val body = """{"type":"error","id":3,"error":{"code":"CONFIRM_REQUIRED","message":"confirm","detail":{"platform":"x","resource":"post","action":"add","summary":"publish","confirmToken":"fixture","private":"ignored"}}}"""
        val reply = IncomingMessage.decode(body.encodeToByteArray(), mapOf(3 to RPCProjection.raw), false) as IncomingMessage.Reply
        val error = assertIs<RemoteRPCException>(reply.result.exceptionOrNull())
        assertEquals("CONFIRM_REQUIRED", error.remoteCode)
        assertEquals("confirm", error.message)
        assertEquals(mapOf("platform" to "x".json, "resource" to "post".json, "action" to "add".json,
            "summary" to "publish".json, "confirmToken" to "fixture".json), error.detail)
        assertNull(RemoteRPCException("timeout", "timeout").detail)
        assertNull(RemoteRPCException("restricted", "no", error.detail).detail)
        assertNull(RemoteRPCException("CONFIRM_REQUIRED", "confirm", mapOf("confirmToken" to JSONValue.Null)).detail)
    }
}
