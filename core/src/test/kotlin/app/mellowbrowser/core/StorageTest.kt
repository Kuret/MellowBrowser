package app.mellowbrowser.core

import java.net.URI
import java.util.Base64
import kotlin.test.*
import kotlinx.serialization.json.*

class StorageTest {
    private val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(64) { it.toByte() })
    private val account = SyncCredentials("https://tokens.example/", "kid", "access", secret)
    private val pair = List(2) { ByteArray(32) { n -> (n + 11).toByte() } }
    private val collection = RecordKeys(pair[0], pair[1])
    private var data = Sidebar.fresh().open("https://example.com").items
    private var version = 3
    private var secondStamp = "1.25"
    private var status = 200
    private var posted = 0
    private var staging: Records? = null

    private val server = Transport { uri, headers, body -> handle(uri, headers, body) }
    private fun handle(uri: URI, headers: Map<String, String>, body: String?): Reply {
        if (uri.host == "tokens.example") {
            assertEquals("/1.0/sync/1.5", uri.path)
            assertEquals("Bearer access", headers["Authorization"])
            assertEquals("kid", headers["X-KeyID"])
            return Reply(200, """{"id":"ticket","key":"hawk","api_endpoint":"https://storage.example/1.5/42"}""")
        }
        assertEquals("storage.example", uri.host)
        assertTrue(headers.getValue("Authorization").startsWith("Hawk "))
        assertFalse("X-KeyID" in headers)
        if (body != null) {
            assertEquals("1.25", headers["X-If-Unmodified-Since"])
            assertContains(uri.rawQuery, "batch=")
            assertFalse("example.com" in body)
            if (status != 200) return Reply(status, "")
            val updated = if (uri.rawQuery.startsWith("batch=true")) {
                assertTrue(headers.getValue("X-Weave-Total-Records").toInt() >= 1)
                assertTrue(headers.getValue("X-Weave-Total-Bytes").toLong() >= 1)
                data.toMutableMap()
            } else {
                assertTrue(uri.rawQuery.startsWith("batch=code%3D1"))
                checkNotNull(staging).toMutableMap()
            }
            val ids = Json.parseToJsonElement(body).jsonArray.map {
                val id = it.jsonObject.required("id")
                val clear = collection.open(Json.parseToJsonElement(it.jsonObject.required("payload")).jsonObject)
                assertEquals(id, clear.text("id"))
                if (clear.flag("deleted")) updated.remove(id) else updated[id] = ZenRecord.decode(clear)
                id
            }
            posted++
            val last = "commit=true" in uri.rawQuery
            if (last) {
                data = updated
                staging = null
            } else staging = updated
            return Reply(if (last) 200 else 202, buildJsonObject {
                put("success", ids.array())
                putJsonObject("failed") {}
                if (!last) put("batch", "code=1")
            }.toString())
        }
        return when (uri.path.removePrefix("/1.5/42/storage/")) {
            "meta/global" -> Reply(200, buildJsonObject {
                put("payload", """{"storageVersion":5,"syncID":"g","engines":{"spaces":{"syncID":"s","version":$version}}}""")
            }.toString())
            "crypto/keys" -> {
                if (headers["X-If-Modified-Since"] == "1.00") return Reply(304, "")
                val root = RecordKeys.scoped(secret)
                val value = root.seal(buildJsonObject {
                    putJsonObject("collections") {
                        put("spaces", pair.map { Base64.getEncoder().encodeToString(it) }.array())
                    }
                })
                Reply(200, buildJsonObject { put("payload", value.toString()) }.toString(),
                    mapOf("X-Last-Modified" to "1.00"))
            }
            "spaces" -> {
                if (headers["X-If-Modified-Since"] == "1.25") return Reply(304, "")
                val second = uri.rawQuery.endsWith("&offset=more%2B%2F")
                val stamps = if (second) {
                    assertEquals("1.25", headers["X-If-Unmodified-Since"])
                    mapOf("x-last-modified" to secondStamp)
                } else mapOf("X-Last-Modified" to "1.25", "X-Weave-Next-Offset" to "more+/")
                val page = if (second) data.values.drop(1) else data.values.take(1)
                Reply(200, buildJsonArray {
                    for (record in page) addJsonObject {
                        put("id", record.id)
                        put("payload", collection.seal(record.wire()).toString())
                    }
                }.toString(), stamps)
            }
            else -> error("Unexpected API path")
        }
    }

    @Test fun encryptedDownloadEditUploadAndNextPassAreIdempotent() {
        val store = Storage.connect(server, account)
        val remote = store.download(null)
        assertEquals(data, remote.records)
        val state = Reconcile.plan(Sidebar.fresh(), null, remote, "kid", true)
        val deleted = state.sidebar.normal.single().id
        val changed = state.sidebar.remove(deleted).open("https://new.example.com")
        val plan = Reconcile.plan(changed, state.beforeUpload, store.download(state.beforeUpload), "kid", true)
        store.upload(plan.changes)
        assertEquals(changed.items, data)
        assertEquals(1, posted)
        assertEquals(0, Reconcile.plan(changed, plan.confirmed(0), store.download(null), "kid", true).changes.size)
    }

    @Test fun previewAndPausedModesCannotUploadToTheDisposableAccount() {
        val store = Storage.connect(server, account)
        val remote = store.download(null)
        val first = Reconcile.plan(Sidebar.fresh(), null, remote, "kid", true)
        val edited = first.sidebar.addFolder("Local change")
        val plan = Reconcile.plan(edited, first.beforeUpload, remote, "kid", true)
        for (mode in SyncMode.entries) store.upload(plan.outgoing(mode, preview = true))
        store.upload(plan.outgoing(SyncMode.DOWNLOAD))
        store.upload(plan.outgoing(SyncMode.PAUSED))
        assertEquals(0, posted)
        assertEquals(remote.records, data)
        store.upload(plan.outgoing(SyncMode.TWO_WAY))
        assertEquals(1, posted)
        assertEquals(edited.items, data)
    }

    @Test fun checksModifiedTimeAcrossPages() {
        secondStamp = "1.26"
        assertEquals(SyncBlocked.Reason.RACE,
            assertFailsWith<SyncBlocked> { Storage.connect(server, account).download(null) }.reason)
        assertEquals(0, posted)
    }

    @Test fun unsupportedDesktopVersionBlocksSync() {
        version = 4
        assertEquals(SyncBlocked.Reason.VERSION,
            assertFailsWith<SyncBlocked> { Storage.connect(server, account).download(null) }.reason)
        assertEquals(0, posted)
    }

    @Test fun oldLayoutCannotOverwriteRacingDesktop() {
        val store = Storage.connect(server, account)
        store.download(null)
        status = 412
        assertEquals(SyncBlocked.Reason.RACE, assertFailsWith<SyncBlocked> { store.upload(Changes(data)) }.reason)
        store.download(null)
        status = 429
        assertFailsWith<Backoff> { store.upload(Changes(data)) }
        assertEquals(0, posted)
    }

    @Test fun interruptedBatchDoesNotPublishHalfASidebar() {
        val original = data
        val store = Storage.connect(server, account)
        val first = Reconcile.plan(Sidebar.fresh(), null, store.download(null), "kid", true)
        val edits = (1..145).fold(first.sidebar) { s, index -> s.addFolder("Offline $index") }
        val plan = Reconcile.plan(edits, first.beforeUpload, store.download(first.beforeUpload), "kid", true)
        val profile = Profile(preferences = Preferences(syncMode = SyncMode.TWO_WAY, includeRegular = true))
        val recovered = Profile.read(plan.stageUpload(profile).encode())
        assertFailsWith<java.io.IOException> {
            store.upload(plan.changes) {
                if (posted > 0) throw java.io.IOException("Interrupted before commit")
            }
        }
        assertEquals(1, posted)
        assertEquals(original, data)
        assertFailsWith<IllegalArgumentException> { store.upload(plan.changes) }
        val retry = Reconcile.plan(recovered.sidebar, recovered.checkpoint, store.download(recovered.checkpoint), "kid", true)
        store.upload(retry.changes)
        assertEquals(edits.items, data)
        assertEquals(3, posted)
    }

    @Test fun commitWithLostResponseDoesNotDuplicateChangesOnRetry() {
        val unreliable = Transport { uri, headers, body ->
            val response = handle(uri, headers, body)
            if (body != null) throw java.io.IOException("Response lost")
            response
        }
        val store = Storage.connect(unreliable, account)
        val original = Reconcile.plan(Sidebar.fresh(), null, store.download(null), "kid", true)
        val edits = original.sidebar.remove(original.sidebar.normal.single().id).addFolder("Saved")
        val plan = Reconcile.plan(edits, original.beforeUpload, store.download(null), "kid", true)
        val staged = plan.stageUpload(Profile(preferences = Preferences(syncMode = SyncMode.TWO_WAY)))
        assertFailsWith<java.io.IOException> { store.upload(plan.changes) }
        val recovered = Profile.read(staged.encode())
        val retry = Storage.connect(server, account)
        val refreshed = Reconcile.plan(recovered.sidebar, recovered.checkpoint,
            retry.download(recovered.checkpoint), "kid", true)
        assertEquals(0, refreshed.changes.size)
        assertEquals(edits.items, refreshed.sidebar.items)
        assertTrue(refreshed.sidebar.removed.isEmpty())
        assertEquals(1, posted)
    }

    @Test fun aPartialOrMalformedReceiptNeverConfirmsTheBatch() {
        for (invalid in listOf("""{"success":[],"failed":{}}""",
            """{"success":[],"failed":{"x":"invalid"}}""", """{"success":["layout"],"failed":false}""")) {
            val transport = Transport { uri, headers, body ->
                if (body == null) handle(uri, headers, body) else Reply(200, invalid)
            }
            val store = Storage.connect(transport, account)
            store.download(null)
            val layout = data.getValue("layout")
            assertEquals(SyncBlocked.Reason.DAMAGED, assertFailsWith<SyncBlocked> {
                store.upload(Changes(mapOf(layout.id to layout)))
            }.reason)
        }
    }

    @Test fun missingKeyTimestampAllowsReadingButPreventsWritingWithUncheckedKeys() {
        val transport = Transport { uri, headers, body ->
            val reply = handle(uri, headers, body)
            if (uri.path.endsWith("crypto/keys")) Reply(200, reply.body) else reply
        }
        val store = Storage.connect(transport, account)
        assertEquals(data, store.download(null).records)
        assertEquals(SyncBlocked.Reason.DAMAGED, assertFailsWith<SyncBlocked> {
            store.upload(Changes(data))
        }.reason)
        assertEquals(0, posted)
    }

    @Test fun aLargeUploadUsesAPaginatedBatch() {
        val store = Storage.connect(server, account)
        store.download(null)
        val space = data.values.single { it.kind == "space" }
        val fresh = (1..150).map { ZenRecord.tab("https://example.com/$it", space.id, null) }
        store.upload(Changes(fresh.associateBy { it.id }))
        assertEquals(2, posted)
        assertTrue(data.values.containsAll(fresh))
    }
}
