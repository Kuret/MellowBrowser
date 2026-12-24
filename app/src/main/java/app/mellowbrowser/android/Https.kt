package app.mellowbrowser.android

import app.mellowbrowser.core.Reply
import app.mellowbrowser.core.Transport
import mozilla.components.concept.fetch.Client
import mozilla.components.concept.fetch.MutableHeaders
import mozilla.components.concept.fetch.Request
import mozilla.components.concept.fetch.Response
import mozilla.components.lib.fetch.httpurlconnection.HttpURLConnectionClient
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection

private const val AGENT = "MellowBrowser/${BuildConfig.VERSION_NAME} (Android)"

/** Identify the app on requests made by Mozilla's account and sync libraries. */
internal class AccountTransport : Client() {
    private val http = HttpURLConnectionClient()

    override fun fetch(request: Request): Response {
        val headers = MutableHeaders(request.headers?.toList().orEmpty())
        val original = headers["User-Agent"]
        headers.set("User-Agent", if (original.isNullOrBlank()) AGENT else "$AGENT $original")
        return http.fetch(request.copy(headers = headers, useCaches = false))
    }
}

internal object Https : Transport {
    override fun request(url: URI, headers: Map<String, String>, body: String?): Reply {
        require(url.scheme == "https" && url.rawUserInfo == null)
        val conn = url.toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = 12_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("User-Agent", AGENT)
            headers.forEach { (key, value) -> conn.setRequestProperty(key, value) }
            if (body != null) {
                val bytes = body.toByteArray()
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { it.write(bytes) }
            }
            val code = conn.responseCode
            val data = if (code in 200..299) conn.inputStream.use { it.limited(24 * 1024 * 1024).decodeToString() } else ""
            val responseHeaders = conn.headerFields.entries.mapNotNull { (name, values) ->
                if (name == null || values.isEmpty()) null else name to values.first()
            }.toMap()
            return Reply(code, data, responseHeaders)
        } finally {
            conn.disconnect()
        }
    }
}

internal fun InputStream.limited(max: Int): ByteArray {
    val result = ByteArrayOutputStream()
    val block = ByteArray(8192)
    while (true) {
        val count = read(block)
        if (count < 0) break
        require(result.size() + count <= max)
        result.write(block, 0, count)
    }
    return result.toByteArray()
}
