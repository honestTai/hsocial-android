package app.hsocial.mobile.designsystem

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object RemoteMarketIconCache {
    private const val MAX_CACHE_ENTRIES = 64
    private const val MAX_ICON_BYTES = 2 * 1024 * 1024 // 2 MB hard cap
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 8_000

    private val cache = object : LruCache<String, ImageBitmap>(MAX_CACHE_ENTRIES) {}

    fun get(url: String): ImageBitmap? = synchronized(cache) { cache.get(url) }

    fun put(url: String, bitmap: ImageBitmap) = synchronized(cache) { cache.put(url, bitmap) }

    fun isSafeHttpsIconUrl(raw: String): Boolean {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return false
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.rawUserInfo != null) return false
        if (uri.port == 0 || uri.port > 65535) return false
        if (!host.contains('.') || host == "localhost" || host.endsWith(".local")) return false
        return true
    }

    suspend fun fetch(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!isSafeHttpsIconUrl(url)) return@withContext null
        get(url)?.let { return@withContext it }

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as? HttpURLConnection) ?: return@withContext null
            conn.instanceFollowRedirects = false
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "image/png,image/webp,image/jpeg,image/*;q=0.8")

            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val contentLength = conn.contentLengthLong
            if (contentLength > MAX_ICON_BYTES) return@withContext null

            val bytes = conn.inputStream.use { readBounded(it, MAX_ICON_BYTES) } ?: return@withContext null
            val decoded: Bitmap = bytes.inputStream().use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return@withContext null

            val imageBitmap = decoded.asImageBitmap()
            put(url, imageBitmap)
            imageBitmap
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/**
 * 市场远程插件图标组件：
 * 通过 Dispatchers.IO + HttpURLConnection + BitmapFactory.decodeStream 异步加载 HTTPS 图标并做内存 LruCache 缓存，
 * 加载中或失败时优雅回退至 fallback()，成功后使用圆角裁切与 0.5dp 细边框呈现。
 */
@Composable
fun RemoteMarketIcon(
    url: String?,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
) {
    val c = Theme.colors
    val cleanUrl = url?.trim()?.takeIf { it.isNotEmpty() }
    var loaded by remember(cleanUrl) {
        mutableStateOf(cleanUrl?.let { RemoteMarketIconCache.get(it) })
    }

    LaunchedEffect(cleanUrl) {
        if (cleanUrl == null) {
            loaded = null
            return@LaunchedEffect
        }
        if (loaded == null) {
            loaded = RemoteMarketIconCache.fetch(cleanUrl)
        }
    }

    val shape = RoundedCornerShape(size * 0.27f)
    val bitmap = loaded
    if (bitmap != null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .clip(shape)
                .border(0.5.dp, c.lineSubtle, shape),
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier.size(size),
        ) {
            fallback()
        }
    }
}
