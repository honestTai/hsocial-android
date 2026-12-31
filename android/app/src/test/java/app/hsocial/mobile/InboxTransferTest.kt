package app.hsocial.mobile

import app.hsocial.mobile.app.AppModel
import app.hsocial.mobile.core.*
import app.hsocial.mobile.core.crypto.hexLower
import app.hsocial.mobile.core.relay.uiDispatcher
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class InboxTransferTest {
    @get:Rule val tmp = TemporaryFolder()
    private val sha = MessageDigest.getInstance("SHA-256").digest("ab".toByteArray()).hexLower
    private val file = InboxFile("f", "report.txt", sha, 2, canRemove = false)
    private val store by lazy { TransferReceiptStore(tmp.root) }

    private fun seed(text: String) = store.partialPath("hub", file).also {
        Files.createDirectories(it.parent)
        Files.write(it, text.toByteArray())
    }

    @Test fun resumeAfterRetryExhaustion() = runTest {
        val offsets = mutableListOf<Int>()
        var online = false
        var revisions = 0
        store.onChanged = { revisions++ }
        val client = TransferClient("hub", tmp.root) { _, args ->
            val offset = args.getValue("offset").double!!.toInt()
            offsets.add(offset)
            if (offset == 1 && !online) throw RemoteError("offline", "offline")
            JSONValue.Object(mapOf("offset" to JSONValue.Number(offset + 1), "data" to (if (offset == 0) "YQ==" else "Yg==").json))
        }
        assertEquals("offline", assertFailsWith<RemoteError> { client.download(file, store) }.code)
        assertEquals(listOf(0, 1, 1, 1), offsets)
        assertEquals(InboxFileDeliveryState.Paused(1, 2), store.deliveryState("hub", file))
        assertTrue(revisions > 0)
        assertEquals(revisions, store.revision)
        offsets.clear()
        online = true
        val progress = mutableListOf<Double>()
        val dest = client.download(file, TransferReceiptStore(tmp.root)) { progress.add(it) }
        assertEquals("ab", dest.readText())
        assertEquals(listOf(1), offsets)
        assertEquals(listOf(0.5, 1.0), progress)
        val restored = TransferReceiptStore(tmp.root)
        assertTrue(restored.isVerified("hub", file))
        assertFalse(restored.isVerified("other", file))
        assertFalse(Files.exists(restored.partialPath("hub", file)))
    }

    @Test fun tamperedPrefixAndCompletePartAreAlwaysHashed() = runTest {
        var reads = 0
        val client = TransferClient("hub", tmp.root) { _, args ->
            assertEquals(1, args["offset"]?.int)
            reads++
            JSONValue.Object(mapOf("offset" to JSONValue.Number(2), "data" to "Yg==".json))
        }
        for (text in listOf("x", "xb")) {
            val part = seed(text)
            assertEquals("transfer", assertFailsWith<RemoteError> { client.download(file, store) }.code)
            assertFalse(Files.exists(part))
            assertFalse(store.isVerified("hub", file))
        }
        seed("ab")
        assertEquals(0, store.partialBytes("hub", file))
        val progress = mutableListOf<Double>()
        client.download(file, store) { progress.add(it) }
        assertEquals(listOf(1.0), progress)
        assertEquals(1, reads)
        assertTrue(store.isVerified("hub", file))
    }

    @Test fun cancellationAndRevocationDiscardPartial() = runTest {
        for (cancel in listOf(true, false)) {
            val part = seed("a")
            val client = TransferClient("hub", tmp.root) { _, _ ->
                if (cancel) throw CancellationException()
                throw RemoteError("restricted", "removed")
            }
            if (cancel) assertFailsWith<CancellationException> { client.download(file, store) }
            else assertFailsWith<RemoteError> { client.download(file, store) }
            assertFalse(Files.exists(part))
            assertEquals(InboxFileDeliveryState.Pending, store.deliveryState("hub", file))
        }
    }

    @Test fun expiryAndOversizeNeverReuseBytes() {
        val part = seed("a")
        Files.setLastModifiedTime(part, FileTime.fromMillis(System.currentTimeMillis() - 1801000))
        assertEquals(0, TransferReceiptStore(tmp.root).partialBytes("hub", file))
        assertFalse(Files.exists(part))
        seed("abc")
        assertEquals(0, store.partialBytes("hub", file))
    }

    @Test fun symlinkNeverReusesBytes() = runTest {
        val part = store.partialPath("hub", file)
        Files.createDirectories(part.parent)
        val outside = tmp.newFile("outside").apply { writeText("x") }
        createTestSymlink(part, outside.toPath())
        val client = TransferClient("hub", tmp.root) { _, args ->
            assertEquals(0, args["offset"]?.int)
            JSONValue.Object(mapOf("offset" to JSONValue.Number(2), "data" to "YWI=".json))
        }
        assertEquals("ab", client.download(file, store).readText())
        assertEquals("x", outside.readText())
    }

    @Test fun seenLimitAndReceiptIdentity() {
        val rows = (0..500).map { file.copy(id = "id-$it") }
        assertEquals(501, store.takeNewIncoming("hub", rows + rows.first()))
        assertEquals(0, TransferReceiptStore(tmp.root).takeNewIncoming("hub", listOf(rows.first())))
        assertEquals(1, TransferReceiptStore(tmp.root).takeNewIncoming("hub", listOf(rows.last())))
        store.markVerified("hub", file)
        assertEquals(0, store.takeNewIncoming("hub", listOf(file)))
        val replaced = file.copy(sha256 = "changed")
        assertFalse(store.isVerified("hub", replaced))
        assertEquals(1, store.takeNewIncoming("hub", listOf(replaced)))
    }

    @Test fun reconnectAndEventsDeduplicatePendingInbox() = runBlocking {
        withTimeout(15000) {
            TestBridge().use { server ->
                val model = AppModel(listOf(server.host), transferReceipts = store)
                val rt = model.runtimes.single()
                val updates = Channel<Boolean>(Channel.UNLIMITED)
                val update = rt.onInboxUpdated
                rt.onInboxUpdated = { files, notify ->
                    update?.invoke(files, notify)
                    updates.trySend(notify)
                }
                val rows = """[{"id":"f","name":"report.txt","sha256":"$sha","size":2,"canRemove":false},{"id":"own","name":"a","sha256":"b","size":1,"incoming":false,"canRemove":false},{"id":"chat","name":"photo.png","sha256":"e","size":1,"incoming":true,"purpose":"attachment","canRemove":true},{"id":"second","name":"s","sha256":"c","size":1,"incoming":true,"purpose":"inbox","canRemove":true}]"""
                val firstList = CompletableDeferred<Unit>()
                val proceed = Channel<Unit>(Channel.UNLIMITED)
                val bridge = async(Dispatchers.IO) {
                    repeat(2) { round ->
                        server.accept {
                            if (round == 0) json("""{"type":"welcome","protocol":1,"host":{"hostId":"hub","name":"PC","platform":"linux","version":"1"},"inbox":{"total":5,"incoming":4}}""")
                            else welcome()
                            fun respondUntilList(files: String) {
                                while (true) {
                                    val req = request()
                                    val method = req["method"]?.string
                                    val result = when (method) {
                                        "mobile.sessions" -> """{"sessions":[]}"""
                                        "transfers.list" -> {
                                            assertEquals("hub", req["params"]?.get("expectedHostId")?.string)
                                            """{"version":1,"chunkBytes":65536,"hash":"sha256","files":$files}"""
                                        }
                                        else -> "{}"
                                    }
                                    json("""{"type":"response","id":${req["id"]?.int},"result":$result}""")
                                    if (method == "transfers.list") return
                                }
                            }
                            if (round == 0) {
                                request().also { req ->
                                    assertEquals("mobile.sessions", req["method"]?.string)
                                    firstList.complete(Unit)
                                    proceed.receive()
                                    json("""{"type":"response","id":${req["id"]?.int},"result":{"sessions":[]}}""")
                                }
                            }
                            val fresh = """{"id":"new","name":"new","sha256":"d","size":1,"incoming":true}"""
                            respondUntilList(if (round == 0) rows else "[$fresh,${rows.drop(1)}")
                            if (round == 0) {
                                proceed.receive()
                                json("""{"type":"event","event":{"channel":"transfers:changed","added":true}}""")
                                respondUntilList(rows)
                            } else respondUntilList("[]")
                            proceed.receive()
                        }
                    }
                }
                try {
                    withContext(uiDispatcher) {
                        model.connectAll()
                        firstList.await()
                        assertEquals(4, model.totalPendingInboxCount)
                        proceed.send(Unit)
                        assertTrue(updates.receive())
                        assertEquals(2, model.totalPendingInboxCount)
                        val toast = assertNotNull(model.toast)
                        assertTrue(toast.text.contains("2 个新文件"))
                        assertEquals(InboxFileDeliveryState.Pending, model.inboxDeliveryState("hub", file))
                        val own = rt.inboxFiles.first { it.id == "own" }
                        assertEquals(InboxFileDeliveryState.Uploaded, model.inboxDeliveryState("hub", own))
                        val chat = rt.inboxFiles.first { it.id == "chat" }
                        assertTrue(chat.isAttachment)
                        assertFalse(chat.isIncoming)
                        assertEquals(InboxFileDeliveryState.Attachment, model.inboxDeliveryState("hub", chat))
                        seed("a")
                        assertEquals(InboxFileDeliveryState.Paused(1, 2), model.inboxDeliveryState("hub", file))
                        model.clearPausedDownload("hub", file)
                        assertEquals(InboxFileDeliveryState.Pending, model.inboxDeliveryState("hub", file))
                        store.markVerified("hub", file)
                        assertIs<InboxFileDeliveryState.Verified>(model.inboxDeliveryState("hub", file))
                        assertEquals(1, model.pendingInboxCount("hub"))
                        proceed.send(Unit)
                        assertTrue(updates.receive())
                        assertEquals(toast.id, model.toast?.id)
                        proceed.send(Unit)
                        assertTrue(updates.receive())
                        assertNull(rt.inboxSummary)
                        assertEquals(3, rt.inboxRevision)
                        assertEquals(2, model.totalPendingInboxCount)
                        assertTrue(model.toast?.text?.contains("1 个新文件") == true)
                        assertEquals(0, TransferReceiptStore(tmp.root).takeNewIncoming("hub", rt.inboxFiles))
                        assertEquals(3, TransferReceiptStore(tmp.root).takeNewIncoming("other", rt.inboxFiles))
                        model.refreshInbox("hub")
                        assertEquals(0, model.totalPendingInboxCount)
                        proceed.send(Unit)
                    }
                    bridge.await()
                } finally {
                    withContext(NonCancellable + uiDispatcher) { model.suspendAll() }
                }
            }
        }
    }
}
