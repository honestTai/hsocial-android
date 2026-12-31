package app.hsocial.mobile.core.store

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.*
import app.hsocial.mobile.core.relay.OfficialRelayInfo
import kotlinx.coroutines.*
import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import java.io.File
import java.net.URI
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.*
import java.nio.file.attribute.PosixFilePermissions
import java.security.KeyStore
import java.security.MessageDigest
import java.util.WeakHashMap
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import kotlin.math.roundToLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))
// Non-POSIX JVM tests inherit their directory ACL. Never retry a failed POSIX write with weaker permissions.
private fun Path.privateAttributes() =
    if ("posix" in fileSystem.supportedFileAttributeViews() || System.getProperty("java.vm.name") == "Dalvik")
        arrayOf(ownerOnly) else emptyArray()

private fun Path.readPrivate(): ByteArray? = try {
    Files.newInputStream(this, LinkOption.NOFOLLOW_LINKS).use { it.readBytes() }
} catch (_: NoSuchFileException) { null }

private fun Path.writePrivate(bytes: ByteArray) {
    require(!Files.isSymbolicLink(this))
    Files.createDirectories(parent)
    val temp = Files.createTempFile(parent, ".hsocial-", ".tmp", *parent.privateAttributes())
    try {
        FileChannel.open(temp, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS).use { file ->
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) file.write(buffer)
            file.force(true)
        }
        Files.move(temp, this, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally { Files.deleteIfExists(temp) }
}

/** Pass an Android Context in the app. The directory-only constructor is for JVM tests. */
class SecureKeyStore private constructor(private val directory: File?, private val encrypted: Boolean) {
    constructor(context: Context) : this(context.filesDir, true)
    constructor(directory: File? = null) : this(directory, false) {
        require(directory == null || System.getProperty("java.vm.name") != "Dalvik")
    }
    private var memory: ByteArray? = null
    private val alias = "app.hsocial.mobile.device.static.v2"
    private fun wrappingKey(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create && !store.containsAlias(alias))
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec)
            generateKey()
        }
    }
    private fun wrap(raw: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey(true))
        check(cipher.iv.size == 12)
        return cipher.iv + cipher.doFinal(raw)
    }
    private fun unwrap(bytes: ByteArray): ByteArray {
        check(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey(false), GCMParameterSpec(128, bytes, 0, 12))
        return cipher.doFinal(bytes, 12, bytes.size - 12)
    }
    internal fun loadOrCreate(): X25519PrivateKeyParameters = synchronized(SecureKeyStore::class.java) {
        val dir = directory?.toPath()
        if (dir == null) {
            val raw = memory ?: X25519PrivateKeyParameters(SecureRandom()).encoded.also { memory = it }
            return@synchronized X25519PrivateKeyParameters(raw, 0)
        }
        require(!Files.isSymbolicLink(dir))
        Files.createDirectories(dir)
        val path = dir.resolve("device.static.v2")
        val options = setOf(StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
        FileChannel.open(dir.resolve("device.static.lock"), options, *dir.privateAttributes()).use { file ->
            file.lock().use {
                // Never replace an existing identity on I/O, Keystore or authentication errors.
                val raw = path.readPrivate()?.let { if (encrypted) unwrap(it) else it }
                if (raw != null) {
                    try {
                        check(raw.size == 32) { "设备身份文件异常" }
                        X25519PrivateKeyParameters(raw, 0)
                    } finally { raw.fill(0) }
                } else {
                    val key = X25519PrivateKeyParameters(SecureRandom())
                    val seed = key.encoded
                    try { path.writePrivate(if (encrypted) wrap(seed) else seed) } finally { seed.fill(0) }
                    key
                }
            }
        }
    }
}

class DeviceIdentity(val staticKey: X25519PrivateKeyParameters, val keychainError: Exception? = null) {
    val deviceId = NoiseHandshake.deviceId(staticKey.generatePublicKey().encoded)
    companion object {
        private val inMemory by lazy { SecureKeyStore() }
        fun loadOrCreate(context: Context) = loadOrCreate(SecureKeyStore(context))
        fun loadOrCreate(store: SecureKeyStore = inMemory): DeviceIdentity = try {
            DeviceIdentity(store.loadOrCreate())
        } catch (e: Exception) { DeviceIdentity(X25519PrivateKeyParameters(SecureRandom()), e) }
        val modelIdentifier get() = Build.MODEL?.takeIf(String::isNotBlank) ?: "Android"
        val osDescription get() = "Android ${Build.VERSION.RELEASE.orEmpty()}".trim()
        fun deviceName(context: Context? = null) = context?.getSharedPreferences("hsocial", Context.MODE_PRIVATE)
            ?.getString("device.name", null)?.trim()?.takeIf(String::isNotEmpty) ?: modelIdentifier
    }
}

data class LanAddress(val raw: String, val host: String, val port: Int) {
    companion object {
        private val pattern = Regex("(?:\\[([a-z0-9.:_-]+)]|([a-z0-9._-]+)):(\\+?[0-9]+)")
        fun parse(input: String): LanAddress? {
            val text = input.trim()
            if (text.encodeToByteArray().size > 255) return null
            val parts = pattern.matchEntire(text.lowercase())?.groupValues ?: return null
            val host = parts[1].ifEmpty { parts[2] }
            val port = parts[3].toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return LanAddress(if (':' in host) "[$host]:$port" else "$host:$port", host, port)
        }
    }
}

class PairingLink(
    val hostStatic: ByteArray, val psk: ByteArray, val hostId: String, val expiresAt: Instant,
    val relays: List<String>, val addresses: List<String>, val hostName: String,
) {
    class ParseError(val reason: Reason) : Exception(reason.detail) {
        enum class Reason(val detail: String) {
            notPairing("这不是 hsocial 配对二维码或链接"), unsupportedVersion("配对链接版本不兼容，请更新 App"),
            invalid("配对信息不完整，请在电脑上重新生成"), expired("配对码已过期，请在电脑上重新生成")
        }
    }
    override fun equals(other: Any?) = other is PairingLink && hostStatic.contentEquals(other.hostStatic) &&
        psk.contentEquals(other.psk) && hostId == other.hostId && expiresAt == other.expiresAt &&
        relays == other.relays && addresses == other.addresses && hostName == other.hostName
    override fun hashCode() = hostId.hashCode()
    companion object {
        private fun invalid(): Nothing = throw ParseError(ParseError.Reason.invalid)
        fun parse(text: String, allowExpired: Boolean = false): PairingLink {
            val trimmed = text.trim()
            val prefix = trimmed.substringBefore('#').lowercase()
            if ('#' !in trimmed || !(prefix.startsWith("hsocial://pair") || prefix.endsWith("/pair"))) {
                throw ParseError(ParseError.Reason.notPairing)
            }
            val data = ByteBuffer.wrap(trimmed.substringAfter('#').base64URLToBytes() ?: invalid())
            fun need(n: Int): ByteArray {
                if (data.remaining() < n) invalid()
                return ByteArray(n).also { data.get(it) }
            }
            fun byte() = need(1)[0].toInt() and 255
            fun ascii(): String {
                val bytes = need(byte())
                if (bytes.any { it < 0 }) invalid()
                return bytes.decodeToString()
            }
            val version = byte()
            if (version !in 1..2) throw ParseError(ParseError.Reason.unsupportedVersion)
            val key = need(32)
            val psk = need(32)
            val id = Base32.encode(need(16))
            val expiry = Instant.ofEpochSecond(ByteBuffer.wrap(need(4)).int.toUInt().toLong())
            val count = byte()
            if (count > 4 || (version == 1 && count == 0)) invalid()
            val relays = List(count) { ShortPairingCode.normalizedRelayOrigin(ascii()) ?: invalid() }
            val n = if (version == 2) byte() else 0
            if (n > 8 || n + count == 0) invalid()
            val addresses = List(n) { LanAddress.parse(ascii())?.raw ?: invalid() }
            val nameBytes = need(byte())
            val name = runCatching { nameBytes.decodeToString(throwOnInvalidSequence = true) }.getOrDefault("")
            if (!allowExpired && expiry <= Instant.now()) throw ParseError(ParseError.Reason.expired)
            return PairingLink(key, psk, id, expiry, relays, addresses, name.ifEmpty { "我的电脑" })
        }
    }
}

object ShortPairingCode {
    const val alphabet = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val defaultRelay = ""
    private const val relayKey = "pairing.relay"
    private val http by lazy { OkHttpClient.Builder().followRedirects(false).build() }
    @Volatile private var memoryRelay = ""
    fun normalize(raw: String) = raw.uppercase().filterNot { it.isWhitespace() || it == '-' || it in '\u2010'..'\u2015' }
    fun isValid(raw: String) = normalize(raw).let { it.length == 8 && it.all { ch -> ch in alphabet } }
    fun formatted(raw: String) = normalize(raw).take(8).chunked(4).joinToString("-")
    fun normalizedRelayOrigin(raw: String): String? {
        val text = raw.trim()
        if (text.any { it == '#' || it == '?' || it.isWhitespace() }) return null
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (scheme !in setOf("http", "https") || uri.rawUserInfo != null || uri.rawPath !in setOf("", "/") || uri.port > 65535) return null
        return "$scheme://$host" + if (uri.port == -1) "" else ":${uri.port}"
    }
    // Catalog nodes are for code discovery only, never for KnownHost.effectiveRelays.
    class Routes(known: List<String>, official: List<OfficialRelayInfo>) {
        val active = official.filter { it.status == "active" }.mapNotNull { normalizedRelayOrigin(it.url) }
            .filter { it.startsWith("https://") }.distinct()
        val catalog = official.mapNotNull { normalizedRelayOrigin(it.url) }.toSet()
        private val custom = known.mapNotNull(::normalizedRelayOrigin).distinct().filterNot { it in catalog }
        val candidates get() = custom + active

        // Only automatic discovery may expand to the official pool.
        fun attempts(raw: String): List<String> {
            if (raw.isEmpty()) return candidates
            val origin = normalizedRelayOrigin(raw) ?: return emptyList()
            if (origin in catalog) return if (custom.isEmpty() && origin == active.firstOrNull()) active else emptyList()
            return listOf(origin)
        }
    }

    internal var routes: (() -> Routes)? = null

    private fun currentRoutes(context: Context? = null) =
        routes?.invoke() ?: Routes(listOf(savedPrivateRelay(context)), emptyList())

    fun savedDefaultRelay(context: Context? = null): String =
        currentRoutes(context).candidates.firstOrNull() ?: defaultRelay

    // Route construction supplies its own catalog to avoid reading routes recursively.
    fun isOfficialRelay(origin: String, catalog: Set<String>? = null): Boolean {
        val clean = normalizedRelayOrigin(origin) ?: return false
        val uri = URI(clean)
        if (uri.host == "relay.hsocial.app") return true
        val origins = catalog ?: routes?.invoke()?.catalog.orEmpty()
        if (clean in origins) return true
        if (uri.scheme != "https") return false
        return when (uri.port) {
            443 -> clean.removeSuffix(":443") in origins
            -1 -> "$clean:443" in origins
            else -> false
        }
    }

    internal fun savedPrivateRelay(context: Context? = null, catalog: Set<String>? = null): String {
        val prefs = context?.getSharedPreferences("hsocial", Context.MODE_PRIVATE)
        val raw = if (prefs == null) memoryRelay else prefs.getString(relayKey, null) ?: return defaultRelay
        val clean = normalizedRelayOrigin(raw)?.takeUnless { isOfficialRelay(it, catalog) }.orEmpty()
        if (clean != raw) {
            if (prefs == null) memoryRelay = clean else prefs.edit().putString(relayKey, clean).apply()
        }
        return clean
    }

    fun saveDefaultRelay(raw: String, context: Context? = null): String? {
        val clean = if (raw.isBlank()) "" else normalizedRelayOrigin(raw) ?: return null
        if (isOfficialRelay(clean)) return null
        if (context == null) memoryRelay = clean
        else context.getSharedPreferences("hsocial", Context.MODE_PRIVATE).edit().putString(relayKey, clean).apply()
        return clean
    }
    data class RelayProbeResult(val ok: Boolean, val origin: String, val latencyMs: Int?, val detail: String)
    class RedeemError(val reason: Reason, message: String = reason.detail) : Exception(message) {
        enum class Reason(val detail: String) {
            invalid("请输入 8 位配对码（如 K7M9-P4X2）"), notFound("配对码无效或已过期，请在电脑上重新生成"),
            rateLimited("尝试过于频繁，请稍后再试"), network("无法连接中继服务器")
        }
    }
    suspend fun probeRelay(rawOrigin: String, client: OkHttpClient = http): RelayProbeResult {
        val origin = normalizedRelayOrigin(rawOrigin) ?: return RelayProbeResult(false, "", null,
            "地址格式无效，请仅输入公开域名（如 https://relay.example.com），不要携带 # 密钥或路径")
        suspend fun get(path: String, timeout: Long) = client.fetch(
            Request.Builder().url(origin + path).cacheControl(CacheControl.FORCE_NETWORK).build(), timeout)
        return try {
            val start = System.nanoTime()
            val ping = get("/v1/ping", 5)
            val ms = maxOf(1, ((System.nanoTime() - start) / 1_000_000).toInt())
            if (ping.code !in 200..299) return RelayProbeResult(false, origin, ms, "中继响应异常（HTTP ${ping.code}）")
            val info = get("/v1", 4)
            val obj = runCatching { Json.parseToJsonElement(info.text).jsonObject }.getOrNull()
            if (info.code != 200 || obj?.get("relay") != JsonPrimitive("hsocial") || obj["protocol"] != JsonPrimitive(1)) {
                RelayProbeResult(false, origin, ms, "该地址不是兼容的零知识中继（/v1 协议校验未通过）")
            } else RelayProbeResult(true, origin, ms, "零知识中继可达（协议 v1 · $ms ms）")
        } catch (_: CancellationException) { RelayProbeResult(false, origin, null, "测速已取消") }
        catch (_: Exception) { RelayProbeResult(false, origin, null, "无法连接该中继，请检查域名、HTTPS 证书或网络") }
    }
    // One pairing action can iterate known origins in the same coroutine. Pin a custom
    // choice for that action, even when the caller retries after a failed HTTP request.
    private class PrivateAttempt(val fingerprint: ByteArray, val origin: String)
    private val privateAttempts = WeakHashMap<Job, PrivateAttempt>()

    suspend fun redeem(code: String, relayOrigin: String = "", client: OkHttpClient = http): PairingLink {
        if (!isValid(code)) throw RedeemError(RedeemError.Reason.invalid)
        val routes = currentRoutes()
        val candidates = routes.attempts(relayOrigin)
        val job = currentCoroutineContext()[Job]
        if (job != null) {
            val fingerprint = MessageDigest.getInstance("SHA-256").digest(normalize(code).encodeToByteArray())
            synchronized(privateAttempts) {
                val previous = privateAttempts[job]
                val origin = candidates.singleOrNull()
                if (previous != null && previous.fingerprint.contentEquals(fingerprint) && origin != previous.origin)
                    throw RedeemError(RedeemError.Reason.notFound)
                if (relayOrigin.isNotEmpty() && origin != null && origin !in routes.catalog)
                    privateAttempts[job] = PrivateAttempt(fingerprint, origin)
            }
        }
        var lastError: Exception = RedeemError(RedeemError.Reason.notFound)
        for (origin in candidates) {
            currentCoroutineContext().ensureActive()
            try {
                return redeemOnce(code, origin, client)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is RedeemError && e.reason == RedeemError.Reason.rateLimited) throw e
                lastError = e
            }
        }
        throw lastError
    }

    private suspend fun redeemOnce(code: String, relayOrigin: String, client: OkHttpClient): PairingLink {
        val base = normalizedRelayOrigin(relayOrigin) ?: throw RedeemError(RedeemError.Reason.network,
            "请先填写有效的自建中继服务器地址（如 https://你的域名）")
        val body = wireJson.encodeToString(mapOf("code" to normalize(code))).toRequestBody("application/json".toMediaType())
        val response = try {
            client.fetch(Request.Builder().url("$base/v1/pair-codes/redeem").post(body).build(), 8)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { throw RedeemError(RedeemError.Reason.network) }
        return when (response.code) {
            200 -> {
                val link = runCatching { Json.parseToJsonElement(response.text).jsonObject["link"]?.jsonPrimitive?.content }.getOrNull()
                PairingLink.parse(link ?: throw RedeemError(RedeemError.Reason.invalid))
            }
            404 -> throw RedeemError(RedeemError.Reason.notFound)
            429 -> throw RedeemError(RedeemError.Reason.rateLimited)
            else -> throw RedeemError(RedeemError.Reason.invalid)
        }
    }
}

private object PublicKeyData : KSerializer<ByteArray> {
    override val descriptor = PrimitiveSerialDescriptor("PublicKeyData", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): ByteArray = Base64.getDecoder().decode(decoder.decodeString())
    override fun serialize(encoder: Encoder, value: ByteArray) = encoder.encodeString(Base64.getEncoder().encodeToString(value))
}

// Foundation's default Codable Date epoch is 2001-01-01 UTC.
private object HostDate : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("HostDate", PrimitiveKind.DOUBLE)
    override fun deserialize(decoder: Decoder): Instant = Instant.ofEpochMilli(((decoder.decodeDouble() + 978307200) * 1000).roundToLong())
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeDouble(value.toEpochMilli() / 1000.0 - 978307200)
}

@Serializable
data class KnownHost(
    val hostId: String,
    @Serializable(with = PublicKeyData::class) val hostStatic: ByteArray,
    var relays: List<String> = emptyList(),
    var addresses: List<String> = emptyList(),
    var name: String,
    var platform: String = "darwin",
    var version: String = "",
    var headless: Boolean = false,
    @Serializable(with = HostDate::class) val pairedAt: Instant = Instant.ofEpochMilli(System.currentTimeMillis()),
    @Serializable(with = HostDate::class) var lastConnectedAt: Instant? = null,
    var wasRemoved: Boolean = false,
    var relayPolicy: RelayPolicy = RelayPolicy.followHost,
    var customRelayOrigin: String? = null,
    var introducedBy: String? = null,
) {
    @Serializable enum class RelayPolicy(val label: String) {
        followHost("跟随主机"), lanOnly("仅局域网"), custom("自定义中继"), relayOnly("仅中继")
    }
    init {
        relays = relays.mapNotNull(ShortPairingCode::normalizedRelayOrigin)
        relayPolicy = RelayPolicy.followHost
        customRelayOrigin = customRelayOrigin?.let(ShortPairingCode::normalizedRelayOrigin)
        headless = headless || platform.equals("linux", true)
    }
    val id get() = hostId
    val effectiveRelays get() = (relays + listOfNotNull(customRelayOrigin)).mapNotNull(ShortPairingCode::normalizedRelayOrigin).distinct()
    val isLinuxNode get() = platform.equals("linux", true)
    val platformDisplayName get() = when (platform.lowercase()) {
        "darwin", "macos" -> "macOS"
        "win32", "windows" -> "Windows"
        "linux" -> if (headless) "Linux 无头节点" else "Linux"
        else -> platform.ifEmpty { "未知系统" }
    }
    override fun equals(other: Any?) = other is KnownHost && hostStatic.contentEquals(other.hostStatic) &&
        hostId == other.hostId && relays == other.relays && addresses == other.addresses && name == other.name &&
        platform == other.platform && version == other.version && headless == other.headless && pairedAt == other.pairedAt &&
        lastConnectedAt == other.lastConnectedAt && wasRemoved == other.wasRemoved && relayPolicy == other.relayPolicy &&
        customRelayOrigin == other.customRelayOrigin && introducedBy == other.introducedBy
    override fun hashCode() = hostId.hashCode()
    companion object {
        fun introduced(hub: KnownHost, peers: List<MeshPeerInfo>, known: Set<String>): List<KnownHost> {
            if (hub.introducedBy != null || hub.wasRemoved) return emptyList()
            return peers.mapNotNull { peer ->
                if (peer.revoked == true || peer.hostId in known) return@mapNotNull null
                val route = peer.direct ?: return@mapNotNull null
                val key = route.hostStatic.base64URLToBytes()?.takeIf { it.size == 32 } ?: return@mapNotNull null
                KnownHost(peer.hostId, key, route.relays.orEmpty(), route.addresses.orEmpty().mapNotNull { LanAddress.parse(it)?.raw },
                    peer.name, peer.safePlatform, peer.version.orEmpty(), peer.headless ?: false, introducedBy = hub.hostId)
            }
        }
    }
}

class KnownHostStore(directory: File) {
    constructor(context: Context) : this(context.filesDir)
    private val path = directory.toPath().resolve("hsocial/known-hosts.json")
    @Serializable private data class Envelope(val version: Int, val hosts: List<KnownHost>)
    private val format = Json(wireJson) { encodeDefaults = true }
    // The application loads and saves through different instances. Serialize migration and
    // replacement with the same process and file locks, including the validation of old data.
    private fun <T> transaction(work: () -> T): T = synchronized(KnownHostStore::class.java) {
        val dir = path.parent
        require(!Files.isSymbolicLink(dir.parent) && !Files.isSymbolicLink(dir))
        Files.createDirectories(dir)
        val options = setOf(StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
        FileChannel.open(dir.resolve("known-hosts.lock"), options, *dir.privateAttributes()).use { channel ->
            channel.lock().use { work() }
        }
    }

    private fun validate(hosts: List<KnownHost>) {
        val ids = mutableSetOf<String>()
        require(hosts.all { it.hostId.isNotBlank() && ids.add(it.hostId) && it.hostStatic.size == 32 })
    }

    private fun decode(raw: String): List<KnownHost> {
        val envelope = format.decodeFromString<Envelope>(raw)
        require(envelope.version == 1)
        return envelope.hosts.also(::validate)
    }

    fun load(): List<KnownHost> = try {
        transaction {
            val raw = path.readPrivate()?.decodeToString(throwOnInvalidSequence = true)
                ?: return@transaction emptyList()
            val hosts = decode(raw)
            val records = format.parseToJsonElement(raw).jsonObject.getValue("hosts").jsonArray
            if (records.zip(hosts).any { (record, host) ->
                val obj = record.jsonObject
                obj["relays"]?.let { it != format.encodeToJsonElement(host.relays) } == true ||
                    obj["customRelayOrigin"]?.jsonPrimitive?.contentOrNull != host.customRelayOrigin ||
                    obj["relayPolicy"]?.jsonPrimitive?.contentOrNull?.let { it != host.relayPolicy.name } == true
            }) runCatching { write(hosts) }
            hosts
        }
    } catch (_: Exception) { emptyList() }

    fun save(hosts: List<KnownHost>) = transaction {
        // An unreadable or newer file is not an empty list. Never replace it after a failed load.
        path.readPrivate()?.let { decode(it.decodeToString(throwOnInvalidSequence = true)) }
        write(hosts)
    }

    private fun write(hosts: List<KnownHost>) {
        validate(hosts)
        path.writePrivate(format.encodeToString(Envelope(1, hosts.map { it.copy() })).encodeToByteArray())
    }
}
