package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.services.*
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.*
import app.hsocial.mobile.core.relay.*
import app.hsocial.mobile.core.sessions.*
import app.hsocial.mobile.core.store.*
import app.hsocial.mobile.features.remote.RemoteShortcutCatalog
import java.io.*
import java.net.*
import java.time.Instant
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

internal const val sessionJson =
    """{"id":"s","title":"Test","agentId":"a","modelId":"m","createdAt":"0","updatedAt":"1","entries":[]}"""

class TransportAndShortcutTest {
    private fun detail(text: String) =
        wireJson
            .decodeFromString<SessionDetail>(sessionJson)
            .copy(
                entries =
                    listOf(SessionEntry("e", kind = EntryKind.assistant, at = "1", text = text))
            )

    private fun push(text: String, seq: Int, peer: String? = null) =
        SessionPush(peer, "A", seq, SessionPush.Projection.Detail(detail(text), true))

    @Test
    fun streamingWindowRejectsLateRpcAndDeletesBufferedText() = runTest {
        val host = testHost()
        val rt =
            HostRuntime(host, HostConnection(host, DeviceIdentity.loadOrCreate()), scope = this)
        rt.handlePush(push("h", 1))
        val ticket = rt.store.readBarrier(null)
        rt.handlePush(push("he", 2))
        rt.handlePush(push("hello", 3))
        rt.applySessionResponse(SessionResponse(detail("old"), false), null, "s", ticket)
        delay(54)
        assertEquals("h", rt.details["s"]?.entries?.single()?.text)
        delay(2)
        assertEquals("hello", rt.details["s"]?.entries?.single()?.text)
        rt.handlePush(push("hello!", 4))
        rt.deleteLocal(null, "s", "A", 5)
        delay(70)
        assertNull(rt.details["s"])
        assertTrue(rt.sessions.isEmpty())
    }

    @Test
    fun resumeReconcilesApprovalsAndRejectsInvalidPageAtomically() {
        val rt = AppModel(listOf(testHost())).runtimes.single()
        rt.handlePush(push("hello", 5))
        val detail =
            detail("hello world").let {
                it.copy(
                    entries =
                        it.entries +
                            SessionEntry(
                                "p",
                                kind = EntryKind.permission,
                                at = "2",
                                status = "pending",
                            )
                )
            }
        val event =
            JSONValue.Object(
                mapOf(
                    "sessionId" to "s".json,
                    "session" to JSONValue.from(detail),
                    "epoch" to "A".json,
                    "channel" to "acp:session".json,
                    "seq" to JSONValue.Number(6),
                )
            )
        val page =
            MobileResumeResponse(
                "A",
                6,
                7,
                hasMore = false,
                requiresSnapshot = false,
                events = listOf(event),
                pendingPermissions = emptyList(),
                pendingQuestions = emptyList(),
            )
        val ticket = rt.store.readBarrier(null)
        assertTrue(
            rt.applyResumeResponse(
                page.copy(events = listOf(event, JSONValue.Null)),
                null,
                "s",
                ticket,
            )
        )
        assertEquals(5, rt.store.cursor(null, "s")?.seq)
        assertFalse(rt.applyResumeResponse(page, null, "s", ticket))
        assertEquals(7, rt.store.cursor(null, "s")?.seq)
        assertEquals("resolved", rt.details["s"]?.entries?.last()?.status)
    }

    @Test
    fun nestedEventsPruneRevokedPeerData() {
        val rt = AppModel(listOf(testHost())).runtimes.single()
        rt.meshPeers = listOf(MeshPeerInfo("p", "peer", online = true))
        rt.handlePush(push("peer", 1, "p"))
        assertNotNull(rt.peerDetails["p"]?.get("s"))
        rt.meshPeers = emptyList()
        rt.handlePush(push("stale", 2, "p"))
        assertTrue(rt.peerDetails.isEmpty())
        assertNull(rt.store.cursor("p", "s"))
    }

    @Test
    fun subscriptionRestoresPreviousRoute() {
        val model = AppModel(listOf(testHost()))
        val rt = model.runtimes.single()
        val a = model.acquireSessionSubscription("hub", null, "a")
        val b = model.acquireSessionSubscription("p", "hub", "b")
        assertNull(rt.subscribedSessionId)
        assertEquals("p:b", rt.subscribedPeerKey)
        model.releaseSessionSubscription(b)
        assertEquals("a", rt.subscribedSessionId)
        model.releaseSessionSubscription(a)
        assertNull(rt.subscribedSessionId)
    }

    @Test
    fun crossOsShortcutsAndQueueReply() {
        val action = RemoteShortcutCatalog.byId("interrupt")!!
        assertEquals(listOf("ControlLeft", "KeyC"), action.keyCodes("darwin"))
        assertEquals(listOf("MetaLeft", "KeyC"), action.keyCodes("win32"))
        val reply =
            wireJson.decodeFromString<QueueActionResponse>(
                """{"ok":true,"action":"steer","promoted":true,"reason":"steerer_deferred"}"""
            )
        assertEquals(true, reply.promoted)
        assertEquals("steerer_deferred", reply.reason)
    }

    @Test
    fun rawSocketBoundsAndReadCancellation() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val socket = LanSocket(LanAddress.parse("127.0.0.1:${server.localPort}")!!)
            socket.connect()
            server.accept().use { peer ->
                peer.soTimeout = 3000
                assertFailsWith<IllegalArgumentException> { socket.sendFrame(byteArrayOf()) }
                assertFailsWith<IllegalArgumentException> { socket.sendFrame(ByteArray(65536)) }
                socket.sendFrame(byteArrayOf(42))
                assertEquals(1, DataInputStream(peer.getInputStream()).readUnsignedShort())
                assertEquals(42, peer.getInputStream().read())
                peer.getOutputStream().write(byteArrayOf(0, 2, 1, 2))
                assertContentEquals(byteArrayOf(1, 2), socket.receiveFrame())
                val read = launch(start = CoroutineStart.UNDISPATCHED) { socket.receiveFrame() }
                withTimeout(1000) { read.cancelAndJoin() }
                assertEquals(-1, peer.getInputStream().read())
            }
        }
    }

    @Test
    fun encryptedPairingRpcAndStreamOverLoopback() = runBlocking {
        withTimeout(8000) {
            TestBridge().use { server ->
                val psk = ByteArray(32) { 7 }
                val host = server.host
                val link =
                    PairingLink(
                        host.hostStatic,
                        psk,
                        host.id,
                        Instant.now().plusSeconds(120),
                        emptyList(),
                        host.addresses,
                        host.name,
                    )
                val conn = HostConnection(host, DeviceIdentity.loadOrCreate(), link)
                val ready = CompletableDeferred<Unit>()
                val sent = CompletableDeferred<Unit>()
                val client =
                    async(Dispatchers.IO) {
                        server.accept(psk = psk) {
                            assertEquals("hello", hello["type"]?.string)
                            assertEquals(1, hello["v"]?.int)
                            assertNull(hello["purpose"])
                            json("""{"type":"confirming","expiresAt":2000000000000}""")
                            val confirming =
                                conn.stateFlow.first {
                                    it is ConnectionState.Confirming &&
                                        it.expiresAt.toEpochMilli() == 2000000000000
                                } as ConnectionState.Confirming
                            assertEquals(code, confirming.code)
                            assertEquals(6, code.length)
                            welcome()
                            val request = request()
                            assertEquals("mobile.peers.call", request["method"]?.string)
                            assertEquals("peer", request["params"]?.get("hostId")?.string)
                            assertEquals(35000, request["params"]?.get("timeoutMs")?.int)
                            json(
                                """{"type":"response","id":${request["id"]?.int},"result":{"ok":true}}"""
                            )
                            val body = binary()
                            assertEquals(0x80000001u, body.streamId)
                            assertContentEquals(byteArrayOf(7, 8), body.data)
                            sendBytes(1u, byteArrayOf(4, 5))
                            ready.await()
                            json("""{"type":"closing","reason":"removed"}""")
                            sent.complete(Unit)
                        }
                    }
                try {
                    conn.start()
                    conn.stateFlow.first { it.isConnected }
                    val closed = CompletableDeferred<Unit>()
                    val received = CompletableDeferred<ByteArray>()
                    val rt = HostRuntime(host, conn)
                    assertTrue(rt.callPeer<OkResponse>("peer", "test").ok)
                    withContext(uiDispatcher) {
                        val stream =
                            conn.openStream({ received.complete(it) }, { closed.complete(Unit) })!!
                        stream.send(byteArrayOf(7, 8))
                    }
                    assertContentEquals(byteArrayOf(4, 5), received.await())
                    ready.complete(Unit)
                    sent.await()
                    conn.stateFlow.first { it.isTerminal }
                    closed.await()
                    assertTrue(conn.host.wasRemoved)
                    client.await()
                } finally {
                    conn.suspend()
                }
            }
        }
    }

    @Test
    fun failedLanFallsBackToWebsocketRelayAndEncryptedEvents() = runBlocking {
        withTimeout(8000) {
            TestBridge().use { server ->
                val port = ServerSocket(0).use { it.localPort }
                val host =
                    server.host.copy(
                        addresses = listOf("127.0.0.1:$port"),
                        relays = listOf(server.origin),
                    )
                val conn = HostConnection(host, DeviceIdentity.loadOrCreate())
                val event = CompletableDeferred<String>()
                val done = CompletableDeferred<Unit>()
                conn.onEvent = { event.complete(it["channel"]!!.string!!) }
                val bridge =
                    async(Dispatchers.IO) {
                        server.accept(relay = true) {
                            assertEquals("hello", hello["type"]?.string)
                            welcome()
                            json("""{"type":"event","event":{"channel":"agents:changed"}}""")
                            done.await()
                        }
                    }
                try {
                    conn.start()
                    assertEquals("agents:changed", event.await())
                    assertEquals(server.origin, conn.activeTransport?.relayOrigin)
                    done.complete(Unit)
                    bridge.await()
                } finally {
                    conn.suspend()
                }
            }
        }
    }

    @Test
    fun disconnectFailsPendingAndStartsFreshGeneration() = runBlocking {
        withTimeout(8000) {
            TestBridge().use { server ->
                val conn = HostConnection(server.host, DeviceIdentity.loadOrCreate())
                val release = CompletableDeferred<Unit>()
                val bridge =
                    async(Dispatchers.IO) {
                        server.accept {
                            welcome()
                            assertEquals("first", request()["method"]?.string)
                        }
                        server.accept {
                            welcome()
                            val next = request()
                            assertEquals("second", next["method"]?.string)
                            json("""{"type":"response","id":${next["id"]?.int},"result":42}""")
                            release.await()
                        }
                    }
                try {
                    conn.start()
                    conn.stateFlow.first { it.isConnected }
                    val gen = conn.generation
                    assertEquals(
                        "offline",
                        assertFailsWith<RemoteError> { conn.callRaw("first") }.code,
                    )
                    conn.stateFlow.first { it.isConnected && conn.generation != gen }
                    assertEquals(42, conn.callRaw("second").int)
                    release.complete(Unit)
                    bridge.await()
                } finally {
                    withContext(NonCancellable + uiDispatcher) { conn.suspend() }
                }
            }
        }
    }

    @Test
    fun bootstrapAndFailedApprovalRefreshNeverSubmitStalePermission() = runBlocking {
        withTimeout(8000) {
            TestBridge().use { server ->
                val model = AppModel(listOf(server.host))
                val release = CompletableDeferred<Unit>()
                val bootstrap = CompletableDeferred<Unit>()
                val bridge =
                    async(Dispatchers.IO) {
                        server.accept {
                            json(
                                """{"type":"welcome","protocol":1,"host":{"name":"PC","hostId":"hub","platform":"linux","version":"1"},"device":{"deviceId":"test","name":"Phone","grant":"full"}}"""
                            )
                            val results =
                                mutableMapOf(
                                    "mobile.sessions" to
                                        """{"sessions":[{"id":"s","title":"Test","agentId":"a","modelId":"m","createdAt":"0","updatedAt":"1","running":true,"line":"approval","tone":"waiting","pending":[{"id":"p","at":"1","command":"git status"}]}]}""",
                                    "acp.agents" to """{"agents":[],"defaultAgent":""}""",
                                    "bots.list" to """{"bots":[],"drafts":[]}""",
                                    "transfers.list" to """{"version":1,"chunkBytes":65536,"hash":"sha256","files":[]}""",
                                    "mobile.files.list" to """{"files":[]}""",
                                    "mobile.peers.list" to """{"peers":[]}""",
                                    "schedules.list" to
                                        """{"settings":{"maxConcurrent":1,"pausedAll":false},"counts":{"total":0,"enabled":0,"running":0,"attention":0},"jobs":[]}""",
                                )
                            while (results.isNotEmpty()) {
                                val req = request()
                                val result = assertNotNull(results.remove(req["method"]?.string))
                                json(
                                    """{"type":"response","id":${req["id"]?.int},"result":$result}"""
                                )
                            }
                            bootstrap.complete(Unit)
                            val refresh = request()
                            assertEquals("mobile.sessions", refresh["method"]?.string)
                            json(
                                """{"type":"error","id":${refresh["id"]?.int},"error":{"code":"timeout","message":"failed"}}"""
                            )
                            val next = request()
                            assertEquals("doctor", next["method"]?.string)
                            assertEquals("hub", next["params"]?.get("expectedHostId")?.string)
                            json(
                                """{"type":"response","id":${next["id"]?.int},"result":{"ok":true}}"""
                            )
                            release.await()
                        }
                    }
                try {
                    withContext(uiDispatcher) { model.connectAll() }
                    bootstrap.await()
                    assertEquals(
                        "p",
                        model.allPendingItemsFlow.first { it.isNotEmpty() }.single().permission.id,
                    )
                    withContext(uiDispatcher) {
                        model.respondFromLiveActivity("hub", "s", "p", "allow_once")
                        assertTrue(model.answeredItems.isEmpty())
                        val client = ManageClient(model, "hub")
                        assertTrue(client.canEdit)
                        assertTrue(
                            client
                                .call<OkResponse>("doctor", mapOf("expectedHostId" to "wrong".json))
                                .ok
                        )
                    }
                    release.complete(Unit)
                    bridge.await()
                } finally {
                    withContext(NonCancellable + uiDispatcher) { model.suspendAll() }
                }
            }
        }
    }
}

/**
 * Local bridge fixture for the TCP and WebSocket wire formats, using a fresh responder identity.
 */
internal class TestBridge : Closeable {
    private val listener =
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 5000 }
    private val identity = DeviceIdentity.loadOrCreate(SecureKeyStore())
    val origin = "http://127.0.0.1:${listener.localPort}"
    val host =
        KnownHost(
            "hub",
            identity.staticKey.generatePublicKey().encoded,
            addresses = listOf("127.0.0.1:${listener.localPort}"),
            name = "test",
        )

    override fun close() = listener.close()

    suspend fun accept(
        psk: ByteArray? = null,
        relay: Boolean = false,
        work: suspend Peer.() -> Unit,
    ) {
        listener.accept().use { socket ->
            socket.soTimeout = 5000
            Peer(socket, relay, NoiseHandshake(false, identity.staticKey, psk = psk)).work()
        }
    }

    class Peer(socket: Socket, private val relay: Boolean, hs: NoiseHandshake) {
        private val input = DataInputStream(socket.getInputStream().buffered())
        private val output = DataOutputStream(socket.getOutputStream().buffered())
        private val secure: SecureChannel
        val hello: JSONValue
        val code: String

        init {
            if (relay) upgrade()
            hs.readMessage1(frame())
            val keys = hs.writeMessage2()
            write(keys.message)
            code = NoiseHandshake.pairingCode(hs.handshakeHash)
            secure = SecureChannel(keys.send, keys.recv)
            hello = secure.receive(frame())!!
        }

        private fun line() = buildString {
            while (true) {
                val c = input.readUnsignedByte().toChar()
                if (c == '\n') break
                if (c != '\r') append(c)
            }
        }

        private fun upgrade() {
            assertEquals("GET /v1/hosts/hub/connect HTTP/1.1", line())
            val headers =
                generateSequence { line().takeIf { it.isNotEmpty() } }
                    .associate {
                        it.substringBefore(':').lowercase() to it.substringAfter(':').trim()
                    }
            val nonce =
                headers.getValue("sec-websocket-key") + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
            val accept =
                java.util.Base64.getEncoder()
                    .encodeToString(
                        java.security.MessageDigest.getInstance("SHA-1")
                            .digest(nonce.encodeToByteArray())
                    )
            output.writeBytes(
                "HTTP/1.1 101 Switching Protocols\r\nConnection: Upgrade\r\nUpgrade: websocket\r\nSec-WebSocket-Accept: $accept\r\n\r\n"
            )
            output.flush()
            assertEquals("""{"type":"connect","features":["drain"]}""", frame().decodeToString())
            write("ping".encodeToByteArray(), true)
            assertEquals("pong", frame().decodeToString())
            write("""{"type":"joined"}""".encodeToByteArray(), true)
        }

        private fun frame(): ByteArray {
            if (!relay) return ByteArray(input.readUnsignedShort()).also(input::readFully)
            input.readUnsignedByte()
            val length = input.readUnsignedByte() and 127
            val n = if (length == 126) input.readUnsignedShort() else length
            val mask = ByteArray(4).also(input::readFully)
            return ByteArray(n) { (input.readByte().toInt() xor mask[it % 4].toInt()).toByte() }
        }

        private fun write(data: ByteArray, text: Boolean = false) {
            if (relay) {
                output.writeByte(if (text) 129 else 130)
                if (data.size < 126) output.writeByte(data.size)
                else {
                    output.writeByte(126)
                    output.writeShort(data.size)
                }
            } else output.writeShort(data.size)
            output.write(data)
            output.flush()
        }

        fun welcome() =
            json(
                """{"type":"welcome","protocol":1,"host":{"name":"PC","hostId":"hub","platform":"linux","version":"1"},"screenShare":true}"""
            )

        fun json(body: String) {
            secure.sealJSON(JSONValue.decodeFromByteArray(body.encodeToByteArray())).forEach {
                write(it)
            }
        }

        fun sendBytes(id: UInt, data: ByteArray) {
            secure.sealBytes(id, data).forEach { write(it) }
        }

        fun request(): JSONValue {
            while (true) {
                val msg = secure.receive(frame()) ?: continue
                if (msg["type"]?.string == "ping") json("""{"type":"pong"}""") else return msg
            }
        }

        fun binary(): SecureChannel.Receiver.Body.Bytes {
            while (true) when (val body = secure.receiver.open(frame())) {
                is SecureChannel.Receiver.Body.Bytes -> return body
                is SecureChannel.Receiver.Body.Json -> json("""{"type":"pong"}""")
                null -> continue
            }
        }
    }
}
