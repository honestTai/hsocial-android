package app.hsocial.mobile.core

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLDecoder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

data class OAuthCallbackPayload(val state: String, val code: String?, val error: String? = null) {
    override fun toString() = "OAuthCallbackPayload(received=${code != null})"
}

private fun URI.oauthParams(): Map<String, String> = buildMap {
    fun decode(value: String) = URLDecoder.decode(value, "UTF-8").also {
        require(it.none(Char::isISOControl))
    }
    for (pair in rawQuery.orEmpty().split('&')) {
        val key = decode(pair.substringBefore('='))
        require(key.isNotBlank() && key !in this)
        put(key, decode(pair.substringAfter('=', "")))
    }
}

fun parseOAuthCallbackRequest(raw: String, expectedPath: String? = null): OAuthCallbackPayload? {
    val parts = raw.lineSequence().first().split(' ')
    if (parts.size != 3 || parts[0] != "GET" || parts[2] !in setOf("HTTP/1.0", "HTTP/1.1")) return null
    return runCatching {
        val uri = URI(parts[1])
        require(!uri.isAbsolute && uri.rawAuthority == null && uri.rawFragment == null)
        require(parts[1].substringBefore('?') in setOf("/", "/oauth/callback"))
        require(expectedPath == null || uri.rawPath == expectedPath)
        val params = uri.oauthParams()
        val state = params.getValue("state").also { require(it.isNotBlank()) }
        val code = params["code"]
        val error = params["error"]
        require((code == null) != (error == null) && !(code ?: error).isNullOrBlank())
        OAuthCallbackPayload(state, code, error)
    }.getOrNull()
}

class OAuthLoopbackServer : AutoCloseable {
    private var listener: ServerSocket? = null
    private var active: Socket? = null
    private var redirect: String? = null
    private var state: String? = null
    private var waiting = false

    @Synchronized
    fun start(path: String = "/oauth/callback"): String {
        require(path == "/" || path == "/oauth/callback")
        check(listener == null)
        val socket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        listener = socket
        return ("http://127.0.0.1:${socket.localPort}" + path.removeSuffix("/")).also { redirect = it }
    }

    @Synchronized
    fun bindAuthorizationUrl(url: String) {
        check(listener != null && state == null)
        // Don't let URI parser exceptions (which include their input) escape to UI or logs.
        state = runCatching {
            val uri = URI(url)
            require(uri.host != null && uri.rawUserInfo == null && uri.rawFragment == null)
            require(uri.scheme == "https" || (uri.scheme == "http" && uri.host == "127.0.0.1"))
            val params = uri.oauthParams()
            require(params["redirect_uri"] == redirect && params["code_challenge_method"] == "S256")
            require(params["code_challenge"].orEmpty().matches(Regex("[A-Za-z0-9_-]{43}")))
            require(params.keys.none { Regex("token|secret|password|cookie|api.?key|verifier", RegexOption.IGNORE_CASE).containsMatchIn(it) })
            params.getValue("state").also { require(it.isNotBlank()) }
        }.getOrNull() ?: throw IllegalArgumentException("授权地址与本机回调不匹配")
    }

    suspend fun awaitCallback(timeoutMs: Long = 600_000L): OAuthCallbackPayload = withContext(Dispatchers.IO) {
        val (server, expected, path) = synchronized(this@OAuthLoopbackServer) {
            check(!waiting)
            val bound = checkNotNull(state) { "请先绑定授权地址" }
            waiting = true
            Triple(checkNotNull(listener), bound, URI(redirect).path.ifEmpty { "/" })
        }
        try {
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { closeServer(server) }
                try {
                    continuation.resume(receive(server, expected, path, timeoutMs))
                } catch (e: Exception) {
                    continuation.resumeWithException(e)
                }
            }
        } finally {
            closeServer(server)
        }
    }

    private fun receive(server: ServerSocket, expected: String, path: String, timeout: Long): OAuthCallbackPayload {
        val start = System.nanoTime()
        fun remaining(): Int {
            val left = timeout - (System.nanoTime() - start) / 1_000_000L
            if (left <= 0) throw SocketTimeoutException("授权等待超时")
            return left.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
        while (true) {
            server.soTimeout = remaining()
            server.accept().use { client ->
                synchronized(this) {
                    check(listener === server)
                    active = client
                }
                val request = runCatching {
                    val input = client.getInputStream().buffered()
                    val raw = StringBuilder()
                    while (raw.length < 16384) {
                        client.soTimeout = minOf(remaining(), 2000)
                        val byte = input.read()
                        if (byte < 0) break
                        raw.append(byte.toChar())
                        if (byte == 10 && (raw.endsWith("\r\n\r\n") || raw.endsWith("\n\n"))) break
                    }
                    require(raw.length < 16384)
                    val hosts = raw.lines().drop(1).filter { it.startsWith("Host:", true) }
                    require(hosts.single().substringAfter(':').trim() == "127.0.0.1:${server.localPort}")
                    parseOAuthCallbackRequest(raw.toString(), path)?.takeIf { it.state == expected }
                }.getOrNull()
                val success = request?.code != null
                val message = if (success) "已收到授权，请返回 hsocial。<br>Authorization received. Return to hsocial."
                    else "授权未完成，请返回 hsocial。<br>Authorization incomplete. Return to hsocial."
                val body = "<!doctype html><meta charset=utf-8><title>hsocial</title><p>$message</p>".encodeToByteArray()
                val status = if (success) "200 OK" else "400 Bad Request"
                val headers = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\n" +
                    "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'\r\n" +
                    "Connection: close\r\nContent-Length: ${body.size}\r\n\r\n"
                runCatching { client.getOutputStream().write(headers.encodeToByteArray() + body) }
                if (request != null) return request
            }
        }
    }

    @Synchronized
    private fun closeServer(server: ServerSocket?) {
        if (server !== listener) return
        runCatching { server?.close() }
        runCatching { active?.close() }
        active = null
        listener = null
        state = null
        redirect = null
        waiting = false
    }

    @Synchronized fun cancel() = closeServer(listener)
    override fun close() = cancel()
}
