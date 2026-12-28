package app.hsocial.mobile.core.relay

import android.content.Context
import app.hsocial.mobile.BuildConfig
import app.hsocial.mobile.core.fetch
import app.hsocial.mobile.core.store.ShortPairingCode
import app.hsocial.mobile.core.wireJson
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class OfficialRelayInfo(
    val id: String,
    val name: String = id,
    val enName: String = "",
    val region: String = "",
    val countryCode: String = "",
    val url: String,
    val tier: String = "free",
    val providerName: String = "",
    val authMode: String = "ticket",
    val status: String,
    val isDefault: Boolean = false,
    val priority: Int = 100,
    val maxHosts: Int = 0,
    val note: String = "",
    val enNote: String = "",
    val liveHosts: Int = 0,
    val loadPercent: Int = 0,
    val loadLevel: String = "unknown",
    val healthStatus: String = "unknown",
    val measuredLatencyMs: Int? = null,
    val maxBpsPerHost: Long = 0L,
    val allowRemoteDesktop: Boolean = false,
)

class OfficialRelayCatalogClient internal constructor(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit,
    private val client: OkHttpClient = http,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private constructor(prefs: android.content.SharedPreferences) : this(
        { prefs.getString(it, null) },
        { key, value -> prefs.edit().putString(key, value).apply() },
    )

    constructor(context: Context) : this(context.getSharedPreferences("hsocial_relay_catalog", Context.MODE_PRIVATE))

    @Serializable private data class Catalog(val ok: Boolean, val relays: List<JsonElement>)
    @Serializable private data class Github(val ok: Boolean, val data: Stats)
    @Serializable private data class Stats(val stars: Int)
    @Serializable private data class Cached<T>(val timestamp: Long, val value: T)

    companion object {
        private const val INSTALL_KEY = "hsocial.anonymous.install_id"
        private const val CATALOG_KEY = "catalog"
        private const val STARS_KEY = "github.stars"
        private const val TTL = 6 * 60 * 60 * 1000L
        private val http by lazy { OkHttpClient.Builder().followRedirects(false).build() }

        fun decodeCatalog(text: String): List<OfficialRelayInfo> {
            val response = wireJson.decodeFromString<Catalog>(text)
            require(response.ok)
            return response.relays.mapNotNull { row ->
                val relay = runCatching { wireJson.decodeFromJsonElement<OfficialRelayInfo>(row) }.getOrNull()
                    ?: return@mapNotNull null
                if (relay.id.isBlank()) return@mapNotNull null
                val origin = ShortPairingCode.normalizedRelayOrigin(relay.url) ?: return@mapNotNull null
                if (!origin.startsWith("https://")) return@mapNotNull null
                relay.copy(url = origin, measuredLatencyMs = null)
            }.distinctBy { it.url }
        }
    }

    val installHash: String by lazy {
        val id = synchronized(Companion) {
            read(INSTALL_KEY)?.takeIf { runCatching { UUID.fromString(it) }.isSuccess }
                ?: UUID.randomUUID().toString().also { write(INSTALL_KEY, it) }
        }
        MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }

    private inline fun <reified T> cached(key: String): Cached<T>? = runCatching {
        read(key)?.let { wireJson.decodeFromString<Cached<T>>(it) }
    }.getOrNull()

    val cachedRelays get() = cached<List<OfficialRelayInfo>>(CATALOG_KEY)?.value
    val cachedStarCount get() = cached<Int>(STARS_KEY)?.value

    private suspend inline fun <reified T> refresh(key: String, force: Boolean, load: () -> T): T? {
        val cached = cached<T>(key)
        if (!force && cached != null && now() - cached.timestamp in 0 until TTL) return cached.value
        return try {
            val value = load()
            write(key, wireJson.encodeToString(Cached(now(), value)))
            value
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            cached?.value
        }
    }

    private suspend fun get(request: Request.Builder): String {
        val response = client.fetch(request.cacheControl(CacheControl.FORCE_NETWORK).build(), 6)
        check(response.code in 200..299)
        return response.text
    }

    suspend fun fetchCatalog(force: Boolean = false, relayMode: String): List<OfficialRelayInfo> = withContext(Dispatchers.IO) {
        refresh(CATALOG_KEY, force) {
            val request = Request.Builder().url("https://hsocial.app/api/relays/catalog")
                .header("X-Hsocial-Install", installHash)
                .header("X-Hsocial-Platform", "android")
                .header("X-Hsocial-Version", BuildConfig.VERSION_NAME)
                .header("X-Hsocial-Relay-Mode", relayMode)
            decodeCatalog(get(request))
        }.orEmpty()
    }

    suspend fun fetchGithubStarCount(force: Boolean = false): Int? = withContext(Dispatchers.IO) {
        refresh(STARS_KEY, force) {
            val response = wireJson.decodeFromString<Github>(get(Request.Builder().url("https://hsocial.app/api/public/github")))
            require(response.ok && response.data.stars >= 0)
            response.data.stars
        }
    }

    private suspend fun timedGet(url: String): Int? = try {
        val start = System.nanoTime()
        get(Request.Builder().url(url))
        maxOf(1, ((System.nanoTime() - start) / 1_000_000).toInt())
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun measureLatencies(relays: List<OfficialRelayInfo>, live: Map<String, Int> = emptyMap()) = coroutineScope {
        relays.map { relay ->
            async(Dispatchers.IO) {
                val origin = ShortPairingCode.normalizedRelayOrigin(relay.url)
                val ms = live[relay.url]?.takeIf { it > 0 } ?: origin?.takeIf { it.startsWith("https://") }?.let {
                    val cold = timedGet("$it/healthz") ?: return@let null
                    timedGet("$it/v1/ping") ?: cold
                }
                relay.copy(measuredLatencyMs = ms)
            }
        }.awaitAll()
    }
}
