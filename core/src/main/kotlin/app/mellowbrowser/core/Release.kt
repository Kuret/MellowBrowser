package app.mellowbrowser.core

import java.io.InputStream
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class Release(val version: String, val size: Long, val sha256: String) {
    val name get() = "MellowBrowser-$version-arm64-v8a.apk"
    val url get() = "https://github.com/Kuret/MellowBrowser/releases/download/v$version/$name"

    fun message() = "Mellow Browser Android update v1\n$sha256  $name\n".toByteArray()

    fun verify(key: PublicKey, proof: ByteArray, stream: InputStream): Boolean {
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initVerify(key)
        signature.update(message())
        if (!signature.verify(proof)) return false
        val digest = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(64 * 1024)
        var read = 0L
        while (true) {
            val count = stream.read(block)
            if (count == -1) break
            read += count
            if (read > size) return false
            digest.update(block, 0, count)
        }
        return read == size && digest.digest().toHexString() == sha256
    }

    companion object {
        const val LATEST = "https://api.github.com/repos/Kuret/MellowBrowser/releases/latest"
        private val stable = Regex("""(?:0|[1-9][0-9]{0,7})(?:\.(?:0|[1-9][0-9]{0,7})){2}""")

        private fun newer(available: String, current: String): Boolean {
            require(stable.matches(current) && stable.matches(available))
            return available.split('.').zip(current.split('.')).map { (a, b) ->
                a.toInt().compareTo(b.toInt())
            }.firstOrNull { it != 0 } == 1
        }

        fun fromGitHub(body: String, installed: String): Release? {
            val data = Json.parseToJsonElement(body).jsonObject
            require(data["draft"] == JsonPrimitive(false) && data["prerelease"] == JsonPrimitive(false))
            val tag = requireNotNull(data.text("tag_name"))
            require(tag.startsWith("v"))
            val version = tag.drop(1)
            if (!newer(version, installed)) return null
            val assets = data.getValue("assets").jsonArray.map { it.jsonObject }
            val name = "MellowBrowser-$version-arm64-v8a.apk"
            val asset = assets.single { it.text("name") == name }
            val size = asset.getValue("size").jsonPrimitive.long
            val digest = asset.text("digest").orEmpty()
            require(size in 1..250L * 1024 * 1024 && digest.matches(Regex("sha256:[a-f0-9]{64}")))
            val release = Release(version, size, digest.removePrefix("sha256:"))
            // Do not follow download URLs supplied by a response or release notes.
            require(asset.text("browser_download_url") == release.url)
            require(assets.single { it.text("name") == "$name.sig" }.text("browser_download_url") == "${release.url}.sig")
            return release
        }
    }
}
