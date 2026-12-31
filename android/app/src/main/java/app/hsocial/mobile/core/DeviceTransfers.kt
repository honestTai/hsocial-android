package app.hsocial.mobile.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.hsocial.mobile.core.crypto.hexLower
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLConnection
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption.*
import java.nio.file.StandardOpenOption.*
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

enum class TransferPurpose(val wire: String) {
    INBOX("inbox"),
    ATTACHMENT("attachment"),
}

@Serializable
data class InboxFile(
    val id: String,
    val name: String,
    val sha256: String,
    val size: Int,
    val sender: String? = null,
    val canRemove: Boolean? = null,
    val incoming: Boolean? = null,
    val purpose: String? = null,
    val createdAt: String? = null,
) {
    val isAttachment: Boolean get() = purpose == TransferPurpose.ATTACHMENT.wire
    val isIncoming: Boolean get() = !isAttachment && (incoming ?: (canRemove == false))

    val sizeText
        get() =
            when {
                size < 1000 -> "$size B"
                size < 1000000 -> "%.1f KB".format(size / 1000.0)
                else -> "%.1f MB".format(size / 1000000.0)
            }
}

@Serializable
data class VerifiedDownloadReceipt(
    val hostId: String,
    val fileId: String,
    val sha256: String,
    val size: Int,
    val verifiedAt: Long,
)

sealed interface InboxFileDeliveryState {
    data class Verified(val verifiedAtMs: Long) : InboxFileDeliveryState
    data class Paused(val downloadedBytes: Int, val totalBytes: Int) : InboxFileDeliveryState
    data object Pending : InboxFileDeliveryState
    data object Uploaded : InboxFileDeliveryState
    data object Attachment : InboxFileDeliveryState
}

private val retryableTransfers = setOf("offline", "timeout", "disconnected", "network")

class TransferReceiptStore(
    directory: File,
    cacheDirectory: File = directory,
    var onChanged: (() -> Unit)? = null,
) {
    private companion object {
        const val limit = 500
        const val ttl = 30 * 60 * 1000L
    }

    @Serializable
    private data class Snapshot(
        val verified: List<VerifiedDownloadReceipt> = emptyList(),
        val seenIncomingIds: Map<String, List<String>> = emptyMap(),
    )

    private val manifest = directory.toPath().resolve("transfer-receipts.json")
    private val partials = cacheDirectory.toPath().resolve("transfer-partials")
    private val active = mutableSetOf<Path>()
    private var snapshot = load()
    private var verifiedIndex = snapshot.verified.associateBy { Triple(it.hostId, it.fileId, it.sha256) }
    var revision by mutableIntStateOf(0)
        private set

    init { sweep() }

    private fun changed() {
        revision++
        onChanged?.invoke()
    }

    private fun prepare(dir: Path) {
        Files.createDirectories(dir)
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) throw IOException("无效的传输目录")
    }

    private fun load(): Snapshot {
        if (!Files.isDirectory(manifest.parent, NOFOLLOW_LINKS) || !Files.isRegularFile(manifest, NOFOLLOW_LINKS))
            return Snapshot()
        return runCatching {
            Files.newInputStream(manifest, READ, NOFOLLOW_LINKS).bufferedReader().use {
                wireJson.decodeFromString<Snapshot>(it.readText())
            }
        }.getOrDefault(Snapshot())
    }

    private fun save(next: Snapshot) {
        prepare(manifest.parent)
        if (Files.isSymbolicLink(manifest)) throw IOException("无效的传输回执文件")
        val temp = Files.createTempFile(manifest.parent, "receipts-", ".tmp")
        try {
            FileChannel.open(temp, WRITE, NOFOLLOW_LINKS).use { channel ->
                val data = ByteBuffer.wrap(wireJson.encodeToString(next).toByteArray())
                while (data.hasRemaining()) channel.write(data)
                channel.force(true)
            }
            Files.move(temp, manifest, ATOMIC_MOVE, REPLACE_EXISTING)
            snapshot = next
            verifiedIndex = next.verified.associateBy { Triple(it.hostId, it.fileId, it.sha256) }
            changed()
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun receipt(hostId: String, file: InboxFile) =
        verifiedIndex[Triple(hostId, file.id, file.sha256)]?.takeIf { it.size == file.size }

    @Synchronized fun isVerified(hostId: String, file: InboxFile): Boolean {
        revision // subscribe Compose readers
        return receipt(hostId, file) != null
    }

    @Synchronized fun markVerified(hostId: String, file: InboxFile) {
        val others = snapshot.verified.filterNot {
            it.hostId == hostId && it.fileId == file.id && it.sha256 == file.sha256
        }
        val entry = VerifiedDownloadReceipt(hostId, file.id, file.sha256, file.size, System.currentTimeMillis())
        save(snapshot.copy(verified = (others + entry).takeLast(limit)))
    }

    // Only consume IDs when a notification is requested. The bridge lists newest first.
    @Synchronized fun takeNewIncoming(hostId: String, files: List<InboxFile>): Int {
        val previous = snapshot.seenIncomingIds[hostId].orEmpty()
        val seen = previous.toMutableSet()
        val ids = files.filter { it.isIncoming && receipt(hostId, it) == null && seen.add(it.id) }.map { it.id }
        if (ids.isEmpty()) return 0
        val updated = snapshot.seenIncomingIds + (hostId to (previous + ids.asReversed()).takeLast(limit))
        try {
            save(snapshot.copy(seenIncomingIds = updated))
        } catch (_: IOException) { return 0 }
        return ids.size
    }

    internal fun partialPath(hostId: String, file: InboxFile): Path {
        val bytes = "$hostId:${file.id}:${file.sha256}".toByteArray()
        return partials.resolve(MessageDigest.getInstance("SHA-256").digest(bytes).hexLower + ".part")
    }

    private fun validSize(path: Path, max: Int): Int {
        val info = try {
            Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        } catch (_: IOException) { return 0 }
        if (info.isRegularFile && info.size() in 1L..max.toLong() &&
            System.currentTimeMillis() - info.lastModifiedTime().toMillis() < ttl) return info.size().toInt()
        runCatching { Files.deleteIfExists(path) }
        return 0
    }

    private fun hasCache() = Files.isDirectory(partials.parent, NOFOLLOW_LINKS) &&
        Files.isDirectory(partials, NOFOLLOW_LINKS)

    private fun sweep() {
        if (!hasCache()) return
        Files.newDirectoryStream(partials, "*.part").use { files ->
            for (path in files) if (path !in active) validSize(path, TransferClient.maxSize)
        }
    }

    @Synchronized fun partialBytes(hostId: String, file: InboxFile): Int {
        revision
        val path = partialPath(hostId, file)
        if (path in active || !hasCache()) return 0
        return validSize(path, file.size).takeIf { it < file.size } ?: 0
    }

    @Synchronized fun clearPartial(hostId: String, file: InboxFile) {
        val path = partialPath(hostId, file)
        if (path in active || !hasCache()) return
        if (runCatching { Files.deleteIfExists(path) }.getOrDefault(false)) changed()
    }

    @Synchronized fun deliveryState(hostId: String, file: InboxFile): InboxFileDeliveryState {
        revision
        receipt(hostId, file)?.let { return InboxFileDeliveryState.Verified(it.verifiedAt) }
        val size = partialBytes(hostId, file)
        if (size > 0) return InboxFileDeliveryState.Paused(size, file.size)
        if (file.isAttachment) return InboxFileDeliveryState.Attachment
        return if (file.isIncoming) InboxFileDeliveryState.Pending else InboxFileDeliveryState.Uploaded
    }

    @Synchronized internal fun begin(hostId: String, file: InboxFile): Pair<Path, Int> {
        prepare(partials.parent)
        prepare(partials)
        sweep()
        val path = partialPath(hostId, file)
        if (!active.add(path)) throw RemoteError("busy", "文件正在下载")
        val size = validSize(path, file.size)
        changed()
        return path to size
    }

    @Synchronized internal fun end(path: Path, pause: Boolean) {
        active.remove(path)
        if (hasCache()) {
            runCatching {
                if (pause && Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) > 0) {
                    Files.setAttribute(path, "basic:lastModifiedTime", FileTime.fromMillis(System.currentTimeMillis()), NOFOLLOW_LINKS)
                } else {
                    Files.deleteIfExists(path)
                    if (active.isEmpty()) Files.deleteIfExists(partials) // only if empty
                }
            }
        }
        changed()
    }
}

class TransferClient(
    val hostId: String,
    private val directory: File? = null,
    val invoke: suspend (String, Map<String, JSONValue>) -> JSONValue,
) {
    companion object {
        const val chunkSize = 65536
        const val maxSize = 64 * 1024 * 1024

        fun safeFilename(name: String) =
            name.lowercase() !in setOf(".", "..", "", ".part") && name.none { it in "/\\\u0000" }
    }

    private fun invalid(): Nothing = throw RemoteError("transfer", "文件校验失败，请重新传输")

    private suspend fun call(op: String, vararg args: Pair<String, JSONValue>) =
        invoke("transfers.$op", mapOf(*args, "expectedHostId" to hostId.json))

    suspend fun list(): List<InboxFile> {
        val r = call("list")
        if (
            r["version"]?.double != 1.0 ||
                r["hash"]?.string != "sha256" ||
                r["chunkBytes"]?.double != chunkSize.toDouble() ||
                r["files"] == null
        )
            throw RemoteError("unsupported", "设备的传输协议不兼容，请更新客户端")
        return r["files"]!!.decode()
    }

    suspend fun remove(file: InboxFile) {
        call("remove", "id" to file.id.json, "confirmed" to JSONValue.Bool(true))
    }

    suspend fun original(
        target: String, sessionId: String? = null, worktreePath: String? = null, projectId: String? = null,
    ): InboxFile = invoke("transfers.openExport", fileScopeParams(sessionId, worktreePath, projectId) + mapOf(
        "target" to target.json, "expectedHostId" to hostId.json,
    )).decode()

    suspend fun openExportTransfer(
        target: String, sessionId: String? = null, worktreePath: String? = null, projectId: String? = null,
        progress: (Double) -> Unit = {},
    ): File {
        val handle = original(target, sessionId, worktreePath, projectId)
        // The bridge issues a fresh random export id on every open. Bind only the partial file
        // to a stable scope. Each read and the verified receipt still use the new authorized id.
        val scope = wireJson.encodeToString(listOf(target, sessionId, worktreePath, projectId))
        val key = MessageDigest.getInstance("SHA-256").digest(scope.toByteArray()).hexLower
        return downloadVerified(handle, handle.copy(id = "export-scope-$key"), null, progress)
    }

    suspend fun cancel(id: String) {
        call("cancel", "id" to id.json)
    }

    private suspend fun <T> retry(block: suspend () -> T): T {
        var retries = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                return block()
            } catch (e: RemoteError) {
                if (retries >= 2 || e.code.lowercase() !in retryableTransfers) throw e
                delay(800L * ++retries)
            }
        }
    }

    private fun reporter(total: Int, progress: (Double) -> Unit): (Int) -> Unit {
        var last = 0L
        return { pos ->
            val now = System.nanoTime()
            if (total <= 3 * chunkSize || pos == total || last == 0L || now - last >= 60_000_000) {
                last = now
                progress(pos.toDouble() / total.coerceAtLeast(1))
            }
        }
    }

    suspend fun upload(
        file: File,
        requestId: String,
        purpose: TransferPurpose = TransferPurpose.INBOX,
        progress: (Double) -> Unit = {},
    ): InboxFile {
        if (!safeFilename(file.name)) invalid()
        val handle = RandomAccessFile(file, "r")
        var pending: String? = null
        try {
            val size = handle.length()
            if (size > maxSize) throw RemoteError("too_large", "单个文件上限 64 MiB")
            val report = reporter(size.toInt(), progress)
            val sha =
                withContext(Dispatchers.IO) {
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteArray(chunkSize)
                    while (handle.filePointer < size) {
                        ensureActive()
                        val n = handle.read(buffer)
                        if (n <= 0) invalid()
                        digest.update(buffer, 0, n)
                    }
                    digest.digest().hexLower
                }
            val mime =
                URLConnection.guessContentTypeFromName(file.name) ?: "application/octet-stream"
            // After an uncertain write, begin again with the same request ID to obtain the
            // committed offset.
            return retry {
                val begin =
                    call(
                        "begin",
                        "name" to file.name.json,
                        "size" to JSONValue.Number(size),
                        "mime" to mime.json,
                        "sha256" to sha.json,
                        "requestId" to requestId.json,
                        "purpose" to purpose.wire.json,
                    )
                val id = begin["id"]?.string ?: invalid()
                val offset = begin["offset"]?.double ?: invalid()
                var pos = offset.toLong()
                if (
                    offset != pos.toDouble() ||
                        pos !in 0..size ||
                        begin["chunkBytes"]?.double != chunkSize.toDouble()
                )
                    invalid()
                pending = id
                handle.seek(pos)
                while (pos < size) {
                    val encoded =
                        withContext(Dispatchers.IO) {
                            Base64.getEncoder()
                                .encodeToString(
                                    ByteArray(minOf(chunkSize, (size - pos).toInt()))
                                        .also(handle::readFully)
                                )
                        }
                    val ack =
                        call(
                            "write",
                            "id" to id.json,
                            "offset" to JSONValue.Number(pos),
                            "data" to encoded.json,
                        )
                    pos = handle.filePointer
                    if (ack["offset"]?.double != pos.toDouble()) invalid()
                    report(pos.toInt())
                }
                currentCoroutineContext().ensureActive()
                val result = call("finish", "id" to id.json).decode<InboxFile>()
                if (result.id != id || result.size.toLong() != size || result.sha256 != sha)
                    invalid()
                result
            }
        } catch (e: CancellationException) {
            pending?.let { id ->
                withContext(NonCancellable) {
                    withTimeoutOrNull(2000) { runCatching { this@TransferClient.cancel(id) } }
                }
            }
            throw e
        } finally {
            handle.close()
        }
    }

    internal var defaultReceipts: TransferReceiptStore? = null
    private val standaloneReceipts by lazy {
        TransferReceiptStore(directory ?: Files.createTempDirectory("transfers-").toFile())
    }

    // Preserve positional calls that pass a callback as the second argument.
    suspend fun download(file: InboxFile, progress: (Double) -> Unit): File = download(file, null, progress)

    suspend fun download(
        file: InboxFile,
        receiptStore: TransferReceiptStore? = null,
        progress: (Double) -> Unit = {},
    ): File = downloadVerified(file, file, receiptStore, progress)

    private suspend fun downloadVerified(
        file: InboxFile, partial: InboxFile, receiptStore: TransferReceiptStore?, progress: (Double) -> Unit,
    ): File {
        val store = receiptStore ?: defaultReceipts ?: standaloneReceipts
        val (part, start) = store.begin(hostId, partial)
        var dir: File? = null
        var pause = false
        try {
            currentCoroutineContext().ensureActive()
            if (file.size !in 0..maxSize || !safeFilename(file.name)) invalid()
            val report = reporter(file.size, progress)
            val options = mutableSetOf<OpenOption>(READ, WRITE, NOFOLLOW_LINKS)
            if (start == 0) options.add(CREATE_NEW)
            FileChannel.open(part, options).use { channel ->
                val info = Files.readAttributes(part, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                if (!info.isRegularFile || channel.size() != start.toLong()) invalid()
                channel.position(start.toLong())
                var pos = start
                if (pos > 0) report(pos)
                while (pos < file.size) {
                    val chunk = retry {
                        call("read", "id" to file.id.json, "offset" to JSONValue.Number(pos))
                    }
                    currentCoroutineContext().ensureActive()
                    val raw = chunk["data"]?.string ?: invalid()
                    if (raw.length > 87384) invalid()
                    val bytes = try {
                        Base64.getDecoder().decode(raw)
                    } catch (_: IllegalArgumentException) { invalid() }
                    pos += bytes.size
                    if (bytes.size !in 1..chunkSize || pos > file.size ||
                        chunk["offset"]?.double != pos.toDouble() ||
                        (chunk["eof"] != null && chunk["eof"]?.bool != (pos == file.size))) invalid()
                    withContext(Dispatchers.IO) {
                        val data = ByteBuffer.wrap(bytes)
                        while (data.hasRemaining()) channel.write(data)
                    }
                    report(pos)
                }
                // Re-read even a complete cache hit. The prefix may have changed while offline.
                withContext(Dispatchers.IO) {
                    channel.position(0)
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buffer = ByteBuffer.allocate(chunkSize)
                    while (channel.read(buffer) != -1) {
                        ensureActive()
                        if (channel.position() > file.size) invalid()
                        buffer.flip()
                        digest.update(buffer)
                        buffer.clear()
                    }
                    if (channel.position() != file.size.toLong() || digest.digest().hexLower != file.sha256) invalid()
                    channel.force(true)
                }
                currentCoroutineContext().ensureActive()
                val current = Files.readAttributes(part, BasicFileAttributes::class.java, NOFOLLOW_LINKS)
                if (!current.isRegularFile || current.fileKey() != info.fileKey()) invalid()
                dir = Files.createTempDirectory(directory?.toPath() ?: part.parent.parent, "transfer-").toFile()
                val dest = File(dir, file.name)
                Files.move(part, dest.toPath(), ATOMIC_MOVE)
                store.markVerified(hostId, file)
                return dest
            }
        } catch (e: Throwable) {
            pause = currentCoroutineContext().isActive && e is RemoteError && e.code.lowercase() in retryableTransfers
            dir?.deleteRecursively()
            throw e
        } finally {
            store.end(part, pause)
        }
    }
}
