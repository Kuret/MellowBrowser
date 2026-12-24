package app.mellowbrowser.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import app.mellowbrowser.core.Profile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Single-device secrets. Store neither the key nor OAuth state in Android backups. */
internal class Vault(context: Context, private val name: String) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "$name.gcm"))
    private val alias = "mellow.browser.$name"
    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    fun exists() = file.baseFile.exists()
    val modified get() = file.baseFile.lastModified()

    @Synchronized
    fun load(): String? {
        if (!exists()) return null
        val bytes = file.readFully()
        require(bytes.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(alias.toByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString(throwOnInvalidSequence = true)
    }

    @Synchronized
    fun save(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(alias.toByteArray())
        val content = cipher.doFinal(value.toByteArray())
        require(cipher.iv.size == 12)
        val out = file.startWrite()
        try {
            out.write(cipher.iv)
            out.write(content)
            file.finishWrite(out)
        } catch (e: Throwable) {
            file.failWrite(out)
            throw e
        }
    }

    @Synchronized
    fun clear() = file.delete()
}

internal class ProfileStore(context: Context, onFailure: () -> Unit) {
    private val main = Vault(context, "library")
    val backup = Vault(context, "before-sync")
    private val queue = Channel<Profile>(Channel.CONFLATED)

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        for (next in queue) {
            try {
                main.save(next.encode())
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onFailure() }
            }
        }
    }

    fun read() = main.load()?.let(Profile::read) ?: Profile()
    fun write(next: Profile) { queue.trySend(next) }
    fun finish() { queue.close() }
}
