package app.mellowbrowser.android

import app.mellowbrowser.core.Reply
import app.mellowbrowser.core.Transport
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal object Https : Transport {
    override fun request(url: URI, headers: Map<String, String>, body: String?): Reply {
        require(url.scheme == "https" && url.rawUserInfo == null)
        val conn = url.toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.connectTimeout = 12_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("User-Agent", "MellowBrowser/${BuildConfig.VERSION_NAME} (Android)")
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
