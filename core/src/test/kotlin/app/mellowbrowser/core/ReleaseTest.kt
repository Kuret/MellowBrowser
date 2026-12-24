package app.mellowbrowser.core

import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import kotlin.test.*

class ReleaseTest {
    private val bytes = "signed app fixture".toByteArray()
    private val release = Release("1.10.0", bytes.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexString())
    private val metadata = """{"tag_name":"v1.10.0","draft":false,"prerelease":false,"assets":[
        {"name":"${release.name}","size":${release.size},"digest":"sha256:${release.sha256}","browser_download_url":"${release.url}"},
        {"name":"${release.name}.sig","browser_download_url":"${release.url}.sig"}]}"""

    @Test fun onlyOffersNewerStableArm64ReleasesFromThisRepository() {
        assertEquals(release, Release.fromGitHub(metadata, "1.9.9"))
        assertNull(Release.fromGitHub(metadata, "1.10.0"))
        assertNull(Release.fromGitHub(metadata, "2.0.0"))
        for ((key, replacement) in listOf(
            "github.com" to "github.invalid", "v1.10.0" to "v2.0.0-beta", "false" to "true",
            "arm64-v8a" to "x86_64", ".sig" to ".txt", "sha256:" to "unknown:",
        )) assertFails { Release.fromGitHub(metadata.replace(key, replacement), "1.0.0") }
    }

    @Test fun signatureBindsTheReleaseNameAndTheExactFile() {
        val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(key.private)
            update(release.message())
        }.sign()
        assertTrue(release.verify(key.public, signature, bytes.inputStream()))
        assertFalse(release.copy(version = "99.0.0").verify(key.public, signature, bytes.inputStream()))
        assertFalse(release.verify(key.public, signature, bytes.copyOf(5).inputStream()))
        assertFalse(release.verify(key.public, signature, (bytes + 0).inputStream()))
        assertFalse(release.verify(key.public, signature, bytes.reversedArray().inputStream()))
    }
}
