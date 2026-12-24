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
            val updated = data.toMutableMap()
            val ids = Json.parseToJsonElement(body).jsonArray.map {
                val id = it.jsonObject.required("id")
                val clear = collection.open(Json.parseToJsonElement(it.jsonObject.required("payload")).jsonObject)
                assertEquals(id, clear.text("id"))
                if (clear.flag("deleted")) updated.remove(id) else updated[id] = ZenRecord.decode(clear)
                id
            }
            data = updated
            posted++
            val last = "commit=true" in uri.rawQuery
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
        status = 429
        assertFailsWith<Backoff> { store.upload(Changes(data)) }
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
