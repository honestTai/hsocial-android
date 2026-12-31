package app.hsocial.mobile

import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.*
import app.hsocial.mobile.core.store.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import kotlin.random.Random

class NoiseAndInteropTest {
    @get:Rule val temp = TemporaryFolder()
    private val empty = ByteArray(0)
    private fun load(name: String) = checkNotNull(javaClass.getResourceAsStream("/$name.json"))
        .bufferedReader().use { Json.parseToJsonElement(it.readText()) }
    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.bytes(key: String) = text(key).hexToBytes()
    private fun JsonObject.key(key: String) = X25519PrivateKeyParameters(bytes(key), 0)
    private fun JsonObject.psk(key: String) = get(key)?.jsonArray?.single()?.jsonPrimitive?.content?.hexToBytes()
    private fun noiseError(reason: NoiseError.Reason, action: () -> Unit) {
        assertEquals(reason, assertThrows(NoiseError::class.java) { action() }.reason)
    }

    @Test fun everyCacophonyMessageInBothDirections() {
        val vectors = load("noise-vectors").jsonArray.map { it.jsonObject }
        assertEquals(setOf("Noise_IK_25519_ChaChaPoly_SHA256", "Noise_IKpsk1_25519_ChaChaPoly_SHA256"),
            vectors.map { it.text("protocol_name") }.toSet())
        for (v in vectors) {
            val initiator = NoiseHandshake(true, v.key("init_static"), v.bytes("init_remote_static"),
                v.psk("init_psks"), v.bytes("init_prologue"), v.key("init_ephemeral"))
            val responder = NoiseHandshake(false, v.key("resp_static"), psk = v.psk("resp_psks"),
                prologue = v.bytes("resp_prologue"), fixedE = v.key("resp_ephemeral"))
            val messages = v.getValue("messages").jsonArray.map { it.jsonObject }
            assertTrue(messages.size >= 6)
            val first = initiator.writeMessage1(messages[0].bytes("payload"))
            assertArrayEquals(messages[0].bytes("ciphertext"), first)
            assertArrayEquals(messages[0].bytes("payload"), responder.readMessage1(first))
            assertArrayEquals(initiator.s.generatePublicKey().encoded, responder.rs)
            val w = responder.writeMessage2(messages[1].bytes("payload"))
            assertArrayEquals(messages[1].bytes("ciphertext"), w.message)
            val r = initiator.readMessage2(w.message)
            assertArrayEquals(messages[1].bytes("payload"), r.payload)
            for (side in listOf(initiator, responder)) assertArrayEquals(v.bytes("handshake_hash"), side.handshakeHash)
            for ((i, m) in messages.drop(2).withIndex()) {
                val (tx, rx) = if (i % 2 == 0) r.send to w.recv else w.send to r.recv
                val ct = tx.encrypt(empty, m.bytes("payload"))
                assertArrayEquals(m.bytes("ciphertext"), ct)
                assertArrayEquals(m.bytes("payload"), rx.decrypt(empty, ct))
            }
            noiseError(NoiseError.Reason.outOfOrder) { initiator.writeMessage1() }
            noiseError(NoiseError.Reason.outOfOrder) { responder.writeMessage2() }
        }
    }

    @Test fun nodeInteropHandshakeFramesAndEveryPairingLink() {
        val v = load("interop-vectors").jsonObject
        val key = v.key("iniStaticSeed")
        val client = NoiseHandshake(true, key, v.bytes("respStaticPub"), v.bytes("psk"), fixedE = v.key("iniEphSeed"))
        assertEquals(v.text("deviceId"), NoiseHandshake.deviceId(key.generatePublicKey().encoded))
        assertArrayEquals(v.bytes("msg1"), client.writeMessage1())
        val result = client.readMessage2(v.bytes("msg2"))
        assertArrayEquals(empty, result.payload)
        assertEquals(v.text("handshakeHash"), client.handshakeHash.hexLower)
        assertEquals(v.text("pairCode"), NoiseHandshake.pairingCode(client.handshakeHash))
        val channel = SecureChannel(result.send, result.recv)
        val small = checkNotNull(channel.receive(v.bytes("h2cSmallFrame")))
        assertEquals("welcome", small["type"]?.string)
        assertEquals(true, small["ok"]?.bool)
        assertEquals("你好 hsocial", small["msg"]?.string)
        val big = checkNotNull(channel.receive(v.bytes("h2cDeflateFrame")))
        assertEquals("response", big["type"]?.string)
        assertEquals(1, big["id"]?.int)
        assertEquals(v.text("bigText"), big["result"]?.get("text")?.string)
        val routes = mapOf(
            "link" to (listOf("https://relay.example.com", "http://127.0.0.1:18640") to emptyList()),
            "linkV2LanOnly" to (emptyList<String>() to listOf("192.168.1.25:18642", "100.64.0.9:18642")),
            "linkV2Both" to (listOf("https://my-relay.example.com") to listOf("192.168.1.25:18642")),
        )
        assertEquals(routes.keys, v.keys.filter { it.startsWith("link") }.toSet())
        for ((name, route) in routes) {
            val link = PairingLink.parse(v.text(name), true)
            assertEquals(v.text("hostId"), link.hostId)
            assertArrayEquals(v.bytes("respStaticPub"), link.hostStatic)
            assertTrue(link.psk.contentEquals(v.bytes("psk")))
            assertEquals(Instant.ofEpochMilli(1900000000000), link.expiresAt)
            assertEquals("工作室 MacBook Pro", link.hostName)
            assertEquals(route.first, link.relays)
            assertEquals(route.second, link.addresses)
        }
    }

    @Test fun multiFrameDeflateBinaryStreamAndTimedRekey() {
        val a = X25519PrivateKeyParameters(java.security.SecureRandom())
        val b = X25519PrivateKeyParameters(java.security.SecureRandom())
        val ini = NoiseHandshake(true, a, b.generatePublicKey().encoded)
        val resp = NoiseHandshake(false, b)
        resp.readMessage1(ini.writeMessage1())
        val w = resp.writeMessage2()
        val r = ini.readMessage2(w.message)
        var time = 0L
        val client = SecureChannel(r.send, r.recv) { time }
        val server = SecureChannel(w.send, w.recv)
        val bytes = Random(12).nextBytes(220 * 1024)
        val value = JSONValue.from(mapOf("blob" to bytes.base64URL))
        val frames = client.sealJSON(value)
        assertTrue(frames.size >= 4)
        assertTrue(frames.all { it.size <= 65535 })
        assertEquals(65535, frames.first().size)
        frames.dropLast(1).forEach { assertNull(server.receive(it)) }
        assertEquals(value, server.receive(frames.last()))
        time = 3600_000_000_000L
        var deliveries = 0
        server.onBytes = { id, data ->
            deliveries++
            assertEquals(0xf1234567u, id)
            assertArrayEquals(bytes, data)
        }
        client.sealBytes(0xf1234567u, bytes).forEach { assertNull(server.receive(it)) }
        assertEquals(1, deliveries)
        val after = client.sealJSON(JSONValue.Bool(true)).single()
        assertEquals(272, after.size)
        assertEquals(JSONValue.Bool(true), server.receive(after))
    }

    @Test fun authenticatedHeaderBucketsCompressionCutoffAndNetworkByteOrder() {
        val key = ByteArray(32) { 4 }
        var now = 0L
        val ch = SecureChannel(NoiseCipherState(key), NoiseCipherState()) { now }
        val rx = NoiseCipherState(key)
        for (n in listOf(1022, 1023)) {
            val raw = rx.decrypt(empty, ch.sealJSON(JSONValue.Str("x".repeat(n))).single())
            assertEquals(if (n == 1022) 0 else 1, raw.first().toInt())
            assertEquals(if (n == 1022) 2048 else 256, raw.size)
        }
        now = 3600_000_000_000L
        val packet = rx.decrypt(empty, ch.sealBytes(0x89abcdefu, byteArrayOf(7)).single())
        assertEquals("42000589abcdef07", packet.copyOf(8).hexLower)
        assertTrue(packet.drop(8).all { it.toInt() == 0 })
        rx.rekey()
        assertEquals(2, rx.decrypt(empty, ch.sealBytes(1u, empty).single())[0].toInt())
        val source = ByteArray(50_000) { 1 }
        val compressed = checkNotNull(SecureChannel.deflateRaw(source))
        assertNull(SecureChannel.inflateRaw(compressed, source.size - 1))
        assertNull(SecureChannel.inflateRaw(compressed.copyOf(compressed.size - 2), source.size))
        assertArrayEquals(source, SecureChannel.inflateRaw(compressed, source.size))
    }

    @Test fun rekeyOnlyOnFinalFrameAtEitherThreshold() {
        val gib = 1L shl 30
        val hour = 3_600_000_000_000L
        assertFalse(SecureChannel.rekeyDue(false, gib, hour))
        assertFalse(SecureChannel.rekeyDue(true, gib - 1, hour - 1))
        assertTrue(SecureChannel.rekeyDue(true, gib, 0))
        assertTrue(SecureChannel.rekeyDue(true, 0, hour))
    }

    @Test fun receiverLimitsAccumulatedBodyAcrossFragments() {
        val receiver = SecureChannel.Receiver(NoiseCipherState())
        val frame = ByteArray(3 + 32768).apply { this[0] = 0x80.toByte(); this[1] = 0x80.toByte() }
        repeat(SecureChannel.maxMessage / 32768) { assertNull(receiver.open(frame)) }
        noiseError(NoiseError.Reason.messageTooLarge) { receiver.open(byteArrayOf(0, 0, 1, 1)) }
    }

    @Test fun tamperConsumesNonceAndInvalidFramesAreRejected() {
        val key = ByteArray(32) { 7 }
        val client = SecureChannel(NoiseCipherState(key), NoiseCipherState())
        val server = SecureChannel(NoiseCipherState(), NoiseCipherState(key))
        val valid = client.sealJSON(JSONValue.Bool(true)).single()
        val bad = valid.copyOf().apply { this[10] = (this[10].toInt() xor 1).toByte() }
        noiseError(NoiseError.Reason.badFrame) { server.receive(bad) }
        noiseError(NoiseError.Reason.badFrame) { server.receive(valid) }
        noiseError(NoiseError.Reason.shortMessage) { server.receive(ByteArray(15)) }
        noiseError(NoiseError.Reason.badKey) { NoiseCipherState(ByteArray(31)) }
        noiseError(NoiseError.Reason.invalidDH) { NoiseHandshake(true, X25519PrivateKeyParameters(key, 0), ByteArray(32)).writeMessage1() }
        for (hex in listOf("0000", "030000", "040000", "00000201", "00000001", "020003000000")) {
            noiseError(NoiseError.Reason.badFrame) { SecureChannel.Receiver(NoiseCipherState()).open(hex.hexToBytes()) }
        }
        val receiver = SecureChannel.Receiver(NoiseCipherState())
        assertNull(receiver.open("80000101".hexToBytes()))
        noiseError(NoiseError.Reason.badFrame) { receiver.open("01000101".hexToBytes()) }
        noiseError(NoiseError.Reason.messageTooLarge) { client.sealBytes(1u, ByteArray(SecureChannel.maxMessage - 3)) }
    }

    @Test fun invalidPairingAndShortCodeRules() {
        val raw = load("interop-vectors").jsonObject.text("link").substringAfter('#').base64URLToBytes()!!
        fun parse(bytes: ByteArray) = PairingLink.parse("hsocial://pair#${bytes.base64URL}")
        fun fails(reason: PairingLink.ParseError.Reason, block: () -> Unit) {
            assertEquals(reason, assertThrows(PairingLink.ParseError::class.java) { block() }.reason)
        }
        fails(PairingLink.ParseError.Reason.notPairing) { PairingLink.parse("https://example.org/") }
        fails(PairingLink.ParseError.Reason.unsupportedVersion) { parse(byteArrayOf(3)) }
        fails(PairingLink.ParseError.Reason.invalid) { parse(raw.copyOf(raw.size - 1)) }
        fails(PairingLink.ParseError.Reason.invalid) { parse(raw.copyOf().apply { this[85] = 5 }) }
        fails(PairingLink.ParseError.Reason.expired) { parse(raw.copyOf().apply { fill(0, 81, 85) }) }
        assertEquals("K7M9P4X2", ShortPairingCode.normalize(" k7m9—p4x2 "))
        assertTrue(ShortPairingCode.isValid("K7M9-P4X2"))
        assertFalse(ShortPairingCode.isValid("0000-1111"))
        assertEquals("K7M9-P4X2", ShortPairingCode.formatted("k7m9p4x2more"))
        assertEquals("[fe80::1]:18642", LanAddress.parse(" [FE80::1]:18642 ")?.raw)
        for (addr in listOf("host:0", "host:65536", "no port", "::1:123", "host/path:80")) assertNull(LanAddress.parse(addr))
        assertEquals("https://relay.example.com", ShortPairingCode.saveDefaultRelay("https://Relay.Example.com/"))
        for (url in listOf("https://a#x", "https://a?", "https://user@a", "https://a/path", "ws://a", "http://a b")) {
            assertNull(ShortPairingCode.saveDefaultRelay(url))
        }
        assertEquals("https://relay.example.com", ShortPairingCode.savedDefaultRelay())
        ShortPairingCode.saveDefaultRelay("")
    }

    @Test fun relayProbeChecksProtocolAndRedeemUsesNormalizedCode() = runBlocking {
        val link = load("interop-vectors").jsonObject.text("linkV2Both")
        var status = 200
        var protocol = "1"
        var posted = false
        val http = testHttp { req ->
            when (req.url.encodedPath) {
                "/v1/ping" -> 204 to ""
                "/v1" -> 200 to """{"relay":"hsocial","protocol":$protocol}"""
                "/v1/pair-codes/redeem" -> {
                    val b = Buffer()
                    req.body!!.writeTo(b)
                    posted = req.method == "POST" && b.readUtf8() == """{"code":"K7M9P4X2"}"""
                    status to """{"link":"$link"}"""
                }
                else -> 400 to ""
            }
        }
        val base = "https://relay.example.com"
        assertTrue(ShortPairingCode.probeRelay(base, http).ok)
        protocol = "\"1\""
        assertFalse(ShortPairingCode.probeRelay(base, http).ok)
        assertEquals(PairingLink.parse(link), ShortPairingCode.redeem("k7m9-p4x2", base, http))
        assertTrue(posted)
        for ((code, reason) in listOf(404 to ShortPairingCode.RedeemError.Reason.notFound, 429 to ShortPairingCode.RedeemError.Reason.rateLimited)) {
            status = code
            val e = runCatching { ShortPairingCode.redeem("k7m9-p4x2", base, http) }.exceptionOrNull()
            assertEquals(reason, (e as ShortPairingCode.RedeemError).reason)
        }
    }

    @Test fun identityPersistencePermissionsAndReadFailureIsolation() {
        val memory = SecureKeyStore()
        assertEquals(DeviceIdentity.loadOrCreate(memory).deviceId, DeviceIdentity.loadOrCreate(memory).deviceId)
        val dir = temp.newFolder()
        fun load() = DeviceIdentity.loadOrCreate(SecureKeyStore(dir))
        val initial = load()
        assertNull(initial.keychainError)
        assertEquals(initial.deviceId, load().deviceId)
        val file = dir.resolve("device.static.v2").toPath()
        assertEquals(32L, Files.size(file))
        if ("posix" in file.fileSystem.supportedFileAttributeViews())
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)))
        Files.write(file, byteArrayOf(1))
        assertNotNull(load().keychainError)
        assertEquals(1L, Files.size(file))
    }

    @Test fun symlinkCannotReplaceDeviceIdentity() {
        val dir = temp.newFolder()
        fun load() = DeviceIdentity.loadOrCreate(SecureKeyStore(dir))
        val file = dir.resolve("device.static.v2").toPath()
        val moved = Files.write(file.resolveSibling("saved"), ByteArray(32) { 1 })
        createTestSymlink(file, moved)
        assertNotNull(load().keychainError)
        assertTrue(Files.isSymbolicLink(file))
        assertArrayEquals(ByteArray(32) { 1 }, Files.readAllBytes(moved))
    }
}

internal fun testHttp(reply: (Request) -> Pair<Int, String>): OkHttpClient = OkHttpClient.Builder().addInterceptor {
    val (code, body) = reply(it.request())
    Response.Builder().request(it.request()).code(code).message("fixture").protocol(Protocol.HTTP_1_1)
        .body(body.toResponseBody()).build()
}.build()
