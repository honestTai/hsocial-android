package app.hsocial.mobile.core.crypto

import app.hsocial.mobile.core.JSONValue
import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class NoiseError(val reason: Reason) : Exception(reason.detail) {
    enum class Reason(val detail: String) {
        badKey("密钥长度无效"), invalidDH("密钥协商失败"), shortMessage("收到的加密消息不完整"),
        nonceExhausted("加密计数器已耗尽，请重连"), outOfOrder("握手顺序错误"),
        badFrame("数据帧校验失败"), messageTooLarge("消息超过体积限制"), compressionFailed("消息解压失败")
    }
}

private fun checkNoise(valid: Boolean, reason: NoiseError.Reason) { if (!valid) throw NoiseError(reason) }
private val empty = ByteArray(0)
private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
val ByteArray.base64URL: String get() = Base64.getUrlEncoder().withoutPadding().encodeToString(this)
fun String.base64URLToBytes(): ByteArray? = try {
    Base64.getDecoder().decode(replace('-', '+').replace('_', '/'))
} catch (_: IllegalArgumentException) { null }
private const val hex = "0123456789abcdef"
val ByteArray.hexLower get() = buildString(size * 2) {
    for (b in this@hexLower) { append(hex[b.toInt() shr 4 and 15]); append(hex[b.toInt() and 15]) }
}
fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0)
    return ByteArray(length / 2) { (this[it * 2].digitToInt(16) * 16 + this[it * 2 + 1].digitToInt(16)).toByte() }
}

object Base32 {
    private const val alphabet = "abcdefghijklmnopqrstuvwxyz234567"
    fun encode(data: ByteArray) = buildString {
        var bits = 0
        var value = 0
        for (byte in data) {
            value = (value shl 8) or (byte.toInt() and 255)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                append(alphabet[value ushr bits and 31])
            }
        }
        if (bits > 0) append(alphabet[value shl (5 - bits) and 31])
    }
}

class NoiseCipherState(key: ByteArray? = null) {
    private var secret = key?.copyOf()
    private var nonce = 0L
    val hasKey get() = secret != null
    init { checkNoise(key == null || key.size == 32, NoiseError.Reason.badKey) }

    private fun crypt(encrypt: Boolean, n: Long, ad: ByteArray, input: ByteArray): ByteArray {
        val iv = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN).putLong(4, n).array()
        val cipher = ChaCha20Poly1305()
        cipher.init(encrypt, AEADParameters(KeyParameter(secret!!), 128, iv, ad))
        val out = ByteArray(cipher.getOutputSize(input.size))
        try {
            val written = cipher.processBytes(input, 0, input.size, out, 0)
            cipher.doFinal(out, written)
        } catch (_: InvalidCipherTextException) {
            throw NoiseError(NoiseError.Reason.badFrame)
        }
        return out
    }

    @Synchronized fun encrypt(ad: ByteArray, plaintext: ByteArray): ByteArray {
        if (!hasKey) return plaintext.copyOf()
        checkNoise(nonce != -1L, NoiseError.Reason.nonceExhausted)
        return crypt(true, nonce, ad, plaintext).also { nonce++ }
    }

    @Synchronized fun decrypt(ad: ByteArray, ciphertext: ByteArray): ByteArray {
        if (!hasKey) return ciphertext.copyOf()
        checkNoise(nonce != -1L, NoiseError.Reason.nonceExhausted)
        checkNoise(ciphertext.size >= 16, NoiseError.Reason.shortMessage)
        // Consume before authentication. A failed channel must be disconnected.
        return crypt(false, nonce++, ad, ciphertext)
    }

    @Synchronized fun rekey() {
        if (hasKey) secret = crypt(true, -1L, empty, ByteArray(32)).copyOf(32)
    }
}

private class SymmetricState(name: String) {
    var hash = name.encodeToByteArray().let { if (it.size <= 32) it.copyOf(32) else sha256(it) }
        private set
    private var chainingKey = hash
    private var cipher = NoiseCipherState()

    private fun hmac(key: ByteArray, data: ByteArray) = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(data)
    }
    private fun hkdf(input: ByteArray, count: Int): List<ByteArray> {
        val temp = hmac(chainingKey, input)
        var previous = empty
        return List(count) { i -> hmac(temp, previous + (i + 1).toByte()).also { previous = it } }
    }
    fun mixHash(data: ByteArray) { hash = sha256(hash + data) }
    fun mixKey(input: ByteArray) {
        val (ck, key) = hkdf(input, 2)
        chainingKey = ck
        cipher = NoiseCipherState(key)
    }
    fun mixKeyAndHash(input: ByteArray) {
        val (ck, h, key) = hkdf(input, 3)
        chainingKey = ck
        mixHash(h)
        cipher = NoiseCipherState(key)
    }
    fun seal(data: ByteArray) = cipher.encrypt(hash, data).also(::mixHash)
    fun open(data: ByteArray) = cipher.decrypt(hash, data).also { mixHash(data) }
    fun split() = hkdf(empty, 2).map(::NoiseCipherState)
}

/** IK and IKpsk1. fixedE is exclusively for deterministic interoperability fixtures. */
class NoiseHandshake(
    val initiator: Boolean,
    val s: X25519PrivateKeyParameters,
    rs: ByteArray? = null,
    psk: ByteArray? = null,
    prologue: ByteArray = defaultPrologue,
    private val fixedE: X25519PrivateKeyParameters? = null,
) {
    companion object {
        val defaultPrologue get() = "hsocial-channel/1".encodeToByteArray()
        val pairCodeLabel get() = "hsocial-pair-code/1".encodeToByteArray()
        fun pairingCode(handshakeHash: ByteArray): String {
            val value = ByteBuffer.wrap(sha256(pairCodeLabel + handshakeHash)).int.toUInt()
            return (value % 1_000_000u).toString().padStart(6, '0')
        }
        fun deviceId(publicKey: ByteArray) = sha256(publicKey).copyOf(16).hexLower
    }
    private val psk = psk?.copyOf()
    private var remoteStatic = rs?.copyOf()
    val rs get() = remoteStatic?.copyOf()
    private lateinit var ephemeral: X25519PrivateKeyParameters
    private lateinit var remoteEphemeral: ByteArray
    private var step = 0
    private val state = SymmetricState(if (psk == null) "Noise_IK_25519_ChaChaPoly_SHA256" else "Noise_IKpsk1_25519_ChaChaPoly_SHA256")
    val handshakeHash get() = state.hash.copyOf()
    init {
        checkNoise(psk == null || psk.size == 32, NoiseError.Reason.badKey)
        checkNoise(!initiator || rs?.size == 32, NoiseError.Reason.badKey)
        state.mixHash(prologue)
        state.mixHash(if (initiator) rs!! else s.generatePublicKey().encoded)
    }

    private fun dh(key: X25519PrivateKeyParameters, pub: ByteArray) {
        checkNoise(pub.size == 32, NoiseError.Reason.badKey)
        val secret = ByteArray(32)
        try {
            key.generateSecret(X25519PublicKeyParameters(pub, 0), secret, 0)
            checkNoise(secret.any { it != 0.toByte() }, NoiseError.Reason.invalidDH)
            state.mixKey(secret)
        } catch (_: IllegalStateException) { throw NoiseError(NoiseError.Reason.invalidDH) }
        finally { secret.fill(0) }
    }
    private fun mixEphemeral(pub: ByteArray) {
        state.mixHash(pub)
        if (psk != null) state.mixKey(pub)
    }
    private fun writeE(): ByteArray {
        ephemeral = fixedE ?: X25519PrivateKeyParameters(SecureRandom())
        return ephemeral.generatePublicKey().encoded.also(::mixEphemeral)
    }
    private fun readE(message: ByteArray) {
        checkNoise(message.size >= 32, NoiseError.Reason.shortMessage)
        remoteEphemeral = message.copyOf(32).also(::mixEphemeral)
    }
    fun writeMessage1(payload: ByteArray = empty): ByteArray {
        checkNoise(initiator && step == 0, NoiseError.Reason.outOfOrder)
        val pub = writeE()
        dh(ephemeral, remoteStatic!!)
        val encryptedStatic = state.seal(s.generatePublicKey().encoded)
        dh(s, remoteStatic!!)
        psk?.let(state::mixKeyAndHash)
        return (pub + encryptedStatic + state.seal(payload)).also { step = 1 }
    }
    fun readMessage1(message: ByteArray): ByteArray {
        checkNoise(!initiator && step == 0, NoiseError.Reason.outOfOrder)
        readE(message)
        dh(s, remoteEphemeral)
        checkNoise(message.size >= 80, NoiseError.Reason.shortMessage)
        remoteStatic = state.open(message.copyOfRange(32, 80))
        dh(s, remoteStatic!!)
        psk?.let(state::mixKeyAndHash)
        return state.open(message.copyOfRange(80, message.size)).also { step = 1 }
    }
    class Written(val message: ByteArray, val send: NoiseCipherState, val recv: NoiseCipherState)
    class Received(val payload: ByteArray, val send: NoiseCipherState, val recv: NoiseCipherState)
    fun writeMessage2(payload: ByteArray = empty): Written {
        checkNoise(!initiator && step == 1, NoiseError.Reason.outOfOrder)
        val pub = writeE()
        dh(ephemeral, remoteEphemeral)
        dh(ephemeral, remoteStatic!!)
        val message = pub + state.seal(payload)
        val (c1, c2) = state.split()
        step = 2
        return Written(message, c2, c1)
    }
    fun readMessage2(message: ByteArray): Received {
        checkNoise(initiator && step == 1, NoiseError.Reason.outOfOrder)
        readE(message)
        dh(ephemeral, remoteEphemeral)
        dh(s, remoteEphemeral)
        val payload = state.open(message.copyOfRange(32, message.size))
        val (c1, c2) = state.split()
        step = 2
        return Received(payload, c1, c2)
    }
}

class SecureChannel(
    private val send: NoiseCipherState,
    recv: NoiseCipherState,
    private val nowNanos: () -> Long = System::nanoTime,
) {
    companion object {
        const val maxFrame = 65535 - 16
        const val maxPayload = maxFrame - 3
        const val maxMessage = 32 * 1024 * 1024
        private const val JSON = 0
        private const val DEFLATE = 1
        private const val BYTES = 2
        private const val REKEY = 0x40
        private const val MORE = 0x80
        private const val rekeyBytes = 1L shl 30
        private const val rekeyNanos = 3600_000_000_000L

        internal fun rekeyDue(last: Boolean, sent: Long, elapsedNanos: Long) =
            last && (sent >= rekeyBytes || elapsedNanos >= rekeyNanos)

        private fun bucket(size: Int): Int {
            var b = 256
            while (b < size) b *= 2
            return minOf(b, maxFrame)
        }
        private inline fun transform(limit: Int, done: () -> Boolean, read: (ByteArray) -> Int): ByteArray? {
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (!done()) {
                val n = read(buf)
                if (n > limit - out.size() || (n == 0 && !done())) return null
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
        fun deflateRaw(input: ByteArray): ByteArray? {
            if (input.isEmpty()) return empty
            val codec = Deflater(Deflater.DEFAULT_COMPRESSION, true)
            return try {
                codec.setInput(input)
                codec.finish()
                transform(input.size + 64, codec::finished, codec::deflate)
            } finally { codec.end() }
        }
        fun inflateRaw(input: ByteArray, maxOutput: Int): ByteArray? {
            if (input.isEmpty()) return empty
            val codec = Inflater(true)
            return try {
                codec.setInput(input)
                transform(maxOutput, codec::finished, codec::inflate)
            } catch (_: DataFormatException) { null } finally { codec.end() }
        }
    }

    val receiver = Receiver(recv)
    var onBytes: ((UInt, ByteArray) -> Unit)? = null
    private var sentBytes = 0L
    private var keyAt = nowNanos()

    fun sealJSON(value: JSONValue): List<ByteArray> {
        val raw = value.encodeToByteArray()
        checkNoise(raw.size <= maxMessage, NoiseError.Reason.messageTooLarge)
        if (raw.size > 1024) {
            val compressed = deflateRaw(raw)
            if (compressed != null && compressed.size < raw.size) return sealBody(DEFLATE, compressed)
        }
        return sealBody(JSON, raw)
    }
    fun sealBytes(streamId: UInt, data: ByteArray): List<ByteArray> {
        checkNoise(data.size <= maxMessage - 4, NoiseError.Reason.messageTooLarge)
        return sealBody(BYTES, ByteBuffer.allocate(4 + data.size).putInt(streamId.toInt()).put(data).array())
    }
    @Synchronized private fun sealBody(kind: Int, body: ByteArray): List<ByteArray> = buildList {
        var offset = 0
        do {
            val length = minOf(maxPayload, body.size - offset)
            val last = offset + length == body.size
            val due = rekeyDue(last, sentBytes, nowNanos() - keyAt)
            val flags = kind or (if (last) 0 else MORE) or (if (due) REKEY else 0)
            val frame = ByteBuffer.allocate(bucket(length + 3)).put(flags.toByte()).putShort(length.toShort())
                .put(body, offset, length).array()
            val ciphertext = send.encrypt(empty, frame)
            add(ciphertext)
            sentBytes += ciphertext.size
            if (due) {
                send.rekey()
                sentBytes = 0
                keyAt = nowNanos()
            }
            offset += length
        } while (offset < body.size)
    }
    fun receive(ciphertext: ByteArray): JSONValue? = when (val body = receiver.open(ciphertext)) {
        is Receiver.Body.Bytes -> { onBytes?.invoke(body.streamId, body.data); null }
        is Receiver.Body.Json -> JSONValue.decodeFromByteArray(body.data)
        null -> null
    }

    class Receiver(private val recv: NoiseCipherState) {
        sealed interface Body {
            class Json(val data: ByteArray) : Body
            class Bytes(val streamId: UInt, val data: ByteArray) : Body
        }
        private var pending = ByteArrayOutputStream()
        private var pendingKind: Int? = null
        @Synchronized fun open(ciphertext: ByteArray): Body? {
            val frame = recv.decrypt(empty, ciphertext)
            checkNoise(frame.size in 3..maxFrame, NoiseError.Reason.badFrame)
            val flags = frame[0].toInt() and 255
            val kind = flags and 3
            val length = (frame[1].toInt() and 255) * 256 + (frame[2].toInt() and 255)
            checkNoise(flags and 0x3c == 0 && kind != 3 && length + 3 <= frame.size, NoiseError.Reason.badFrame)
            for (i in (length + 3) until frame.size) checkNoise(frame[i].toInt() == 0, NoiseError.Reason.badFrame)
            if (flags and REKEY != 0) recv.rekey()
            checkNoise(pendingKind == null || pendingKind == kind, NoiseError.Reason.badFrame)
            checkNoise(pending.size() + length <= maxMessage, NoiseError.Reason.messageTooLarge)
            pendingKind = kind
            pending.write(frame, 3, length)
            if (flags and MORE != 0) return null
            val data = pending.toByteArray()
            pending = ByteArrayOutputStream()
            pendingKind = null
            return when (kind) {
                BYTES -> {
                    checkNoise(data.size >= 4, NoiseError.Reason.badFrame)
                    Body.Bytes(ByteBuffer.wrap(data).int.toUInt(), data.copyOfRange(4, data.size))
                }
                DEFLATE -> Body.Json(inflateRaw(data, maxMessage) ?: throw NoiseError(NoiseError.Reason.compressionFailed))
                else -> Body.Json(data)
            }
        }
    }
}
