package app.mellowbrowser.core

import app.mellowbrowser.core.SyncBlocked.Reason
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.*

class SyncCredentials(
    val tokenServer: String,
    val keyId: String,
    val accessToken: String,
    val scopedKey: String,
)

class Reply(val status: Int, val body: String, private val headers: Map<String, String> = emptyMap()) {
    operator fun get(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
    fun obj() = Json.parseToJsonElement(body).jsonObject
}

fun interface Transport {
    fun request(url: URI, headers: Map<String, String>, body: String?): Reply
}

class Backoff(val seconds: Long) : Exception()

/**
 * A single Sync 1.5 transaction. The token server receives the access token.
 * The storage node only gets Hawk-authenticated requests and encrypted BSOs.
 */
class Storage private constructor(
    private val http: Transport,
    private val node: String,
    private val hawk: Hawk,
    private val root: RecordKeys,
) {
    private lateinit var keys: RecordKeys
    private var modified: String? = null
    private var epoch: String? = null
    private var cryptoStamp: String? = null

    companion object {
        private const val TOKEN_PATH = "/1.0/sync/1.5"
        private const val MAX_RECORDS = 20_000
        private val timestamp = Regex("[0-9]{1,14}(\\.[0-9]{1,6})?")
        private fun query(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        fun connect(http: Transport, account: SyncCredentials): Storage {
            val base = account.tokenServer.trimEnd('/')
            val url = URI(if (base.endsWith(TOKEN_PATH)) base else base + TOKEN_PATH)
            require(url.scheme == "https" && url.host != null && url.userInfo == null && url.query == null && url.fragment == null)
            val reply = http.request(url, mapOf(
                "Authorization" to "Bearer ${account.accessToken}",
                "X-KeyID" to account.keyId,
                "Accept" to "application/json",
            ), null).checked()
            val token = reply.obj()
            val endpoint = URI(token.required("api_endpoint"))
            require(endpoint.scheme == "https" && endpoint.host != null && endpoint.rawUserInfo == null &&
                endpoint.rawQuery == null && endpoint.fragment == null)
            return Storage(http, endpoint.toASCIIString().trimEnd('/'),
                Hawk(token.required("id"), token.required("key")), RecordKeys.scoped(account.scopedKey))
        }

        private fun Reply.checked(vararg extra: Int): Reply {
            val wait = listOfNotNull(this["X-Weave-Backoff"], this["Retry-After"])
                .mapNotNull { it.toLongOrNull() }.maxOrNull() ?: 0L
            if (wait > 0 || status == 429 || status == 503) throw Backoff(wait.coerceAtLeast(60))
            if (status == 200 || status in extra) return this
            throw SyncBlocked(when (status) {
                401, 403 -> Reason.AUTH
                404 -> Reason.SETUP
                409, 412 -> Reason.RACE
                else -> Reason.NETWORK
            })
        }
    }

    private fun send(path: String, headers: Map<String, String> = emptyMap(), body: String? = null): Reply {
        val uri = URI("$node/storage/$path")
        val request = buildMap {
            put("Accept", "application/json")
            put("Authorization", hawk.authorize(uri, body))
            if (body != null) put("Content-Type", "application/json")
            putAll(headers)
        }
        return http.request(uri, request, body)
    }

    private fun metadata(): String {
        val global = Json.parseToJsonElement(send("meta/global").checked().obj().required("payload")).jsonObject
        val engine = (global["engines"] as? JsonObject)?.get("spaces") as? JsonObject
            ?: throw SyncBlocked(Reason.SETUP)
        if (global.text("storageVersion") != "5" || engine.text("version") != "3") throw SyncBlocked(Reason.VERSION)
        if ("spaces" in global["declined"].strings()) throw SyncBlocked(Reason.SETUP)
        return global.required("syncID") + "/" + engine.required("syncID")
    }

    fun download(previous: Checkpoint?): RemoteSidebar {
        modified = null
        val generation = metadata()
        if (previous != null && generation != previous.engine) throw SyncBlocked(Reason.RESET)
        val crypto = send("crypto/keys").checked()
        cryptoStamp = crypto["X-Last-Modified"]?.takeIf(timestamp::matches)
        keys = root.forSpaces(Json.parseToJsonElement(crypto.obj().required("payload")).jsonObject)

        val records = linkedMapOf<String, ZenRecord>()
        val deleted = hashSetOf<String>()
        val offsets = hashSetOf<String>()
        var stamp: String? = null
        var offset: String? = null
        do {
            val cursor = offset?.let { "&offset=${query(it)}" }.orEmpty()
            val condition = when {
                stamp != null -> mapOf("X-If-Unmodified-Since" to stamp)
                previous?.modified != null && previous.heldDeletes.isEmpty() ->
                    mapOf("X-If-Modified-Since" to previous.modified)
                else -> emptyMap()
            }
            val page = send("spaces?full=1&limit=250$cursor", condition).checked(304)
            if (page.status == 304) {
                require(offset == null && previous?.modified != null && "X-If-Modified-Since" in condition)
                records.putAll(previous.records)
                stamp = previous.modified
                break
            }
            val current = page["X-Last-Modified"]?.takeIf(timestamp::matches)
                ?: throw SyncBlocked(Reason.DAMAGED)
            if (stamp != null && stamp != current) throw SyncBlocked(Reason.RACE)
            stamp = current
            for (record in Json.parseToJsonElement(page.body).jsonArray) {
                val bso = record.jsonObject
                val id = bso.required("id")
                require(id !in records && id !in deleted && records.size + deleted.size < MAX_RECORDS)
                val raw = keys.open(Json.parseToJsonElement(bso.required("payload")).jsonObject)
                require(raw.text("id") == id)
                if (raw.flag("deleted")) deleted.add(id) else records[id] = ZenRecord.decode(raw)
            }
            offset = page["X-Weave-Next-Offset"]?.takeUnless { it.isBlank() }
            if (offset != null) require(offsets.add(offset) && offsets.size <= MAX_RECORDS)
        } while (offset != null)
        epoch = generation
        modified = stamp
        return RemoteSidebar(generation, records, deleted, requireNotNull(stamp))
    }

    fun upload(changes: Changes, beforeWrite: () -> Unit = {}) {
        if (changes.size == 0) return
        val guard = requireNotNull(modified)
        modified = null // Even a lost response may have committed the batch. A retry must download again.
        require("layout" !in changes.deletions && changes.deletions.intersect(changes.upserts.keys).isEmpty())
        // Don't write under stale encryption keys or a newly reset desktop collection.
        if (metadata() != epoch) throw SyncBlocked(Reason.RESET)
        val stamp = cryptoStamp ?: throw SyncBlocked(Reason.DAMAGED)
        val check = send("crypto/keys", mapOf("X-If-Modified-Since" to stamp)).checked(304)
        if (check.status != 304 && check["X-Last-Modified"] != stamp) throw SyncBlocked(Reason.RACE)

        data class Envelope(val id: String, val body: String)
        var payloadBytes = 0L
        val encoded = (changes.upserts.keys + changes.deletions).map { id ->
            val value = changes.upserts[id]?.wire() ?: buildJsonObject { put("id", id); put("deleted", true) }
            require(value.text("id") == id && id.length in 1..64 && id.all { it.code in 32..126 })
            val payload = keys.seal(value).toString()
            payloadBytes += payload.length // ASCII envelope containing base64 and hex.
            val body = buildJsonObject {
                put("id", id)
                put("payload", payload)
            }.toString()
            require(body.length + 2 <= 1_900_000)
            Envelope(id, body)
        }
        val chunks = mutableListOf<MutableList<Envelope>>()
        var bytes = 0
        for (record in encoded) {
            if (chunks.isEmpty() || chunks.last().size >= 100 || bytes + record.body.length + 2 > 1_900_000) {
                chunks.add(mutableListOf())
                bytes = 0
            }
            chunks.last().add(record)
            bytes += record.body.length + 1
        }
        var batch = "true"
        for ((index, chunk) in chunks.withIndex()) {
            val last = index == chunks.lastIndex
            val commit = if (last) "&commit=true" else ""
            val headers = buildMap {
                put("X-If-Unmodified-Since", guard)
                if (index == 0) {
                    put("X-Weave-Total-Records", encoded.size.toString())
                    put("X-Weave-Total-Bytes", payloadBytes.toString())
                }
            }
            beforeWrite()
            val response = send("spaces?batch=${query(batch)}$commit", headers,
                chunk.joinToString(",", "[", "]") { it.body }).checked(202)
            val receipt = response.obj()
            val accepted = receipt["success"].strings().toSet()
            val failed = receipt["failed"]
            if (failed !is JsonObject || failed.isNotEmpty() || chunk.any { it.id !in accepted }) {
                throw SyncBlocked(Reason.DAMAGED)
            }
            if (!last) {
                require(response.status == 202)
                batch = receipt.required("batch").also { require(it.length <= 1_024) }
            } else require(response.status == 200)
        }
    }
}
