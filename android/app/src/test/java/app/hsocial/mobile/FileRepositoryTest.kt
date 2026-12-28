@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.app.services.attachmentId
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.hexLower
import app.hsocial.mobile.core.files.*
import app.hsocial.mobile.core.infrastructure.RequestLimiter
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileRepositoryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = FileRequest("p", "hub", "exports/x")

    private fun payload(text: String) =
        RemoteFilePayload(
            file =
                RemoteFileMeta(
                    "id",
                    "x",
                    relPath = "exports/x",
                    ext = "txt",
                    kind = "text",
                    mime = "text/plain",
                    size = 1.0,
                    updatedAt = "1",
                ),
            encoding = "utf8",
            text = text,
        )

    @Test
    fun singleFlightAndOriginalGrantIsolation() = runTest {
        val model = AppModel(listOf(testHost()))
        val rt = model.runtime("hub")!!
        rt.grant = "full"
        val repo = model.fileRepository
        var count = 0
        suspend fun fetch(): RemoteFilePayload {
            count++
            delay(10)
            return payload(count.toString())
        }
        val reads = List(12) { async { repo.read(key, fetch = ::fetch) } }
        assertTrue(reads.awaitAll().all { it.text == "1" })
        repo.read(key, true, fetch = ::fetch)
        assertEquals("2", repo.read(key, fetch = ::fetch).text)
        rt.grant = "readonly"
        repo.read(key, fetch = ::fetch)
        repo.read(key.copy(original = true), fetch = ::fetch)
        model.releaseUnusedMemory()
        repo.read(key, fetch = ::fetch)
        assertEquals(5, count)
    }

    @Test
    fun staleRevisionCannotOverwriteNewerRead() = runTest {
        val repo = FileRepository()
        val old = async {
            repo.read(key, revision = 1.0) {
                delay(90)
                payload("old")
            }
        }
        delay(10)
        repo.read(key, revision = 2.0) { payload("fresh") }
        assertEquals("old", old.await().text)
        assertEquals("fresh", repo.read(key, revision = 2.0) { error("lost revision") }.text)
        assertEquals("changed", repo.read(key, revision = 3.0) { payload("changed") }.text)
    }

    @Test
    fun invalidationRejectsInFlightAndLargePayload() = runTest {
        val repo = FileRepository(2, 600)
        assertFailsWith<CancellationException> {
            repo.read(key) {
                repo.invalidate("p")
                payload("late")
            }
        }
        repo.read(key) { payload("x".repeat(100)) }
        assertEquals("fresh", repo.read(key) { payload("fresh") }.text)
        repo.releaseUnusedMemory()
        assertEquals("new", repo.read(key) { payload("new") }.text)
    }

    @Test
    fun concurrentCatalogRefreshLimit() = runTest {
        val limiter = RequestLimiter(4)
        var active = 0
        var peak = 0
        List(20) {
                async {
                    limiter.run {
                        active++
                        peak = maxOf(peak, active)
                        delay(10)
                        active--
                    }
                }
            }
            .awaitAll()
        assertEquals(4, peak)
    }

    @Test
    fun canonicalAttachmentAndSafeNames() {
        val id = "ft_12345678-abcd-abcd-abcd-0123456789ab"
        assertEquals(id, RemoteFileMeta.attachmentId("attachment/$id"))
        assertNull(RemoteFileMeta.attachmentId("attachment/${id.uppercase()}"))
        for (bad in listOf("", ".", "..", ".PART", "../x", "x\\y", "a\u0000b")) assertFalse(
            TransferClient.safeFilename(bad)
        )
        assertTrue(TransferClient.safeFilename("文档 1.csv"))
    }

    @Test
    fun lostWriteAcknowledgementResumesAndVerifiedDownloadRetriesSameOffset() = runTest {
        val data = ByteArray(65537) { it.toByte() }
        val source = tmp.newFile("report.csv").apply { writeBytes(data) }
        val sha = MessageDigest.getInstance("SHA-256").digest(data).hexLower
        val file = InboxFile("f", source.name, sha, data.size)
        var saved = 0
        var begins = 0
        var reads = 0
        val client =
            TransferClient("hub", tmp.root) { method, args ->
                assertEquals("hub", args["expectedHostId"]?.string)
                when (method) {
                    "transfers.begin" -> {
                        begins++
                        assertEquals(sha, args["sha256"]?.string)
                        assertEquals("req", args["requestId"]?.string)
                        JSONValue.Object(
                            mapOf(
                                "id" to "f".json,
                                "chunkBytes" to JSONValue.Number(65536),
                                "offset" to JSONValue.Number(saved),
                            )
                        )
                    }
                    "transfers.write" -> {
                        assertEquals(saved, args["offset"]?.int)
                        saved += Base64.getDecoder().decode(args.getValue("data").string).size
                        if (saved == 65536) throw RemoteError("timeout", "timeout")
                        JSONValue.Object(mapOf("offset" to JSONValue.Number(saved)))
                    }
                    "transfers.finish" -> JSONValue.from(file)
                    "transfers.read" -> {
                        val offset = args.getValue("offset").int!!
                        if (++reads <= 2) {
                            assertEquals(0, offset)
                            throw RemoteError("offline", "offline")
                        }
                        val end = minOf(offset + 65536, data.size)
                        JSONValue.Object(
                            mapOf(
                                "offset" to JSONValue.Number(end),
                                "data" to
                                    Base64.getEncoder()
                                        .encodeToString(data.copyOfRange(offset, end))
                                        .json,
                            )
                        )
                    }
                    else -> error(method)
                }
            }
        assertEquals(file, client.upload(source, "req"))
        assertEquals(2, begins)
        assertContentEquals(data, client.download(file).readBytes())
        assertEquals(4, reads)
        assertEquals(3200L, testScheduler.currentTime)
    }

    @Test
    fun corruptDownloadAndOversizeNeverPublish() = runTest {
        val client =
            TransferClient("hub", tmp.root) { _, _ ->
                JSONValue.Object(mapOf("data" to "YQ==".json, "offset" to JSONValue.Number(1)))
            }
        val file = InboxFile("f", "report", "bad", 1)
        assertFailsWith<RemoteError> { client.download(file) }
        assertFailsWith<RemoteError> {
            client.download(file.copy(size = TransferClient.maxSize + 1))
        }
        assertTrue(tmp.root.listFiles()!!.isEmpty())
    }

    @Test
    fun cancellationNotifiesRemoteAndDoesNotFinish() = runTest {
        val file = tmp.newFile("cancel.txt").apply { writeText("abc") }
        val writing = CompletableDeferred<Unit>()
        val operations = mutableListOf<String>()
        val client =
            TransferClient("hub", tmp.root) { op, args ->
                operations.add(op)
                when (op) {
                    "transfers.begin" ->
                        JSONValue.Object(
                            mapOf(
                                "id" to "job".json,
                                "offset" to JSONValue.Number(0),
                                "chunkBytes" to JSONValue.Number(65536),
                            )
                        )
                    "transfers.write" -> {
                        writing.complete(Unit)
                        awaitCancellation()
                    }
                    "transfers.cancel" -> {
                        assertEquals("job", args["id"]?.string)
                        JSONValue.Null
                    }
                    else -> error(op)
                }
            }
        val upload = launch { client.upload(file, "request") }
        writing.await()
        upload.cancelAndJoin()
        assertEquals(listOf("transfers.begin", "transfers.write", "transfers.cancel"), operations)
    }

    @Test
    fun transferProtocolAndExplicitRemoval() = runTest {
        val f = InboxFile("id", "file", "hash", 1)
        val client =
            TransferClient("hub") { method, args ->
                assertEquals("hub", args["expectedHostId"]?.string)
                when (method) {
                    "transfers.list" ->
                        JSONValue.Object(
                            mapOf(
                                "version" to JSONValue.Number(1),
                                "hash" to "sha256".json,
                                "chunkBytes" to JSONValue.Number(65536),
                                "files" to JSONValue.from(listOf(f)),
                            )
                        )
                    "transfers.openExport" -> {
                        assertEquals("exports/file", args["target"]?.string)
                        JSONValue.from(f)
                    }
                    "transfers.remove" -> {
                        assertEquals(true, args["confirmed"]?.bool)
                        JSONValue.Null
                    }
                    else -> error(method)
                }
            }
        assertEquals(f, client.list().single())
        assertEquals(f, client.original("exports/file"))
        client.remove(f)
        assertEquals(
            "unsupported",
            assertFailsWith<RemoteError> { TransferClient("a") { _, _ -> JSONValue.Null }.list() }
                .code,
        )
    }
}
