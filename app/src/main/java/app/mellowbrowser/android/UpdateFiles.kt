package app.mellowbrowser.android

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import app.mellowbrowser.core.Release
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

internal const val SIGNING_CERT = "92c25b7291659b10cc3e6beef1cadce118a034783a073efa4844b56013c67fad"

internal interface UpdateCache {
    fun clear(keep: Release? = null)
    fun cached(release: Release): Boolean
    suspend fun download(release: Release, progress: (Long) -> Unit)
    fun verified(release: Release): File
}

internal class UpdateFiles(private val context: Context) : UpdateCache {
    private val directory get() = File(context.cacheDir, "updates").apply { mkdirs() }
    private fun file(release: Release) = File(directory, release.name)

    override fun clear(keep: Release?) {
        directory.listFiles()?.filter { keep == null || it.name !in listOf(keep.name, keep.name + ".sig") }
            ?.forEach { it.delete() }
    }

    private fun connection(address: String, offset: Long): HttpsURLConnection {
        var uri = URI(address)
        repeat(4) {
            require(uri.scheme == "https" && uri.rawUserInfo == null && uri.port in listOf(-1, 443) &&
                uri.host in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com"))
            val connection = uri.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.readTimeout = 30_000
                connection.connectTimeout = 15_000
                connection.setRequestProperty("User-Agent", "MellowBrowser/${BuildConfig.VERSION_NAME}")
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) connection.setRequestProperty("Range", "bytes=$offset-")
                when (connection.responseCode) {
                    200, 206 -> return connection
                    301, 302, 303, 307, 308 -> uri = uri.resolve(connection.getHeaderField("Location"))
                    else -> throw IOException()
                }
            } catch (e: Exception) {
                connection.disconnect()
                throw e
            }
            connection.disconnect()
        }
        throw IOException()
    }

    override fun cached(release: Release): Boolean = file(release).length() == release.size &&
        File(directory, release.name + ".sig").length() == 512L

    override suspend fun download(release: Release, progress: (Long) -> Unit) {
        clear(release)
        val proof = connection("${release.url}.sig", 0)
        try {
            val bytes = proof.inputStream.use { it.limited(512) }
            require(bytes.size == 512)
            File(directory, release.name + ".sig").writeBytes(bytes)
        } finally { proof.disconnect() }
        val target = file(release)
        if (target.length() > release.size) target.delete()
        if (target.length() == release.size) return
        val response = connection(release.url, target.length())
        try {
            val resume = response.responseCode == 206
            var received = if (resume) target.length() else 0
            if (resume) require(response.getHeaderField("Content-Range")?.startsWith("bytes $received-") == true)
            response.inputStream.use { input ->
                java.io.FileOutputStream(target, resume).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var reported = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size == -1) break
                        received += size
                        require(received <= release.size)
                        output.write(buffer, 0, size)
                        if (received - reported >= 512 * 1024) {
                            progress(received)
                            reported = received
                        }
                    }
                    output.fd.sync()
                }
            }
            if (received != release.size) throw IOException()
        } finally { response.disconnect() }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.signer(): ByteArray {
        val signers = if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures
        return checkNotNull(signers?.singleOrNull()).toByteArray()
    }

    /** Authenticate the bytes before asking Android to parse the archive or launch an installer. */
    @Suppress("DEPRECATION")
    override fun verified(release: Release): File {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(context.packageName, flags).signer()
        require(MessageDigest.getInstance("SHA-256").digest(installed).toHexString() == SIGNING_CERT)
        val key = CertificateFactory.getInstance("X.509").generateCertificate(installed.inputStream()).publicKey
        val target = file(release)
        require(cached(release))
        val proof = File(directory, release.name + ".sig").readBytes()
        require(target.inputStream().use { release.verify(key, proof, it) })
        val archive = checkNotNull(pm.getPackageArchiveInfo(target.absolutePath, flags))
        val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong()
        require(archive.packageName == context.packageName && archive.versionName == release.version &&
            code > BuildConfig.VERSION_CODE && archive.signer().contentEquals(installed))
        return target
    }
}
