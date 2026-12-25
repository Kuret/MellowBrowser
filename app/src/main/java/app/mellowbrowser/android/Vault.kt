package app.mellowbrowser.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.mellowbrowser.core.Profile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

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

    // AtomicFile on older Android versions may leave only its backup after process death.
    private val backup = File(file.baseFile.path + ".bak")
    fun exists() = file.baseFile.exists() || backup.exists()
    val modified get() = if (backup.exists()) backup.lastModified() else file.baseFile.lastModified()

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
        check(file.baseFile.length() == 12L + content.size && !File(file.baseFile.path + ".new").exists())
    }

    @Synchronized
    fun saveAfter(value: String, previous: Long) {
        save(value)
        if (modified > previous) return
        // Some Android filesystems report a successful write but round the time
        // down to a whole second. Verify the timestamp used by the backup picker.
        check(file.baseFile.setLastModified(previous + 1))
        if (modified <= previous) {
            check(file.baseFile.setLastModified(previous + 1_000) && modified > previous)
        }
    }

    @Synchronized
    fun clear() = file.delete()
}

internal class ProfileWriteFailure : Exception()
internal data class OpenedProfile(val profile: Profile, val restored: Boolean = false)

/** One writer for the browser process. A newer full profile can satisfy an older waiter. */
internal class ProfileStore(private val load: () -> Profile, private val persist: (Profile) -> Unit) : AutoCloseable {
    constructor(context: Context) : this(Vault(context, "library"))
    private constructor(vault: Vault) : this(
        { vault.load()?.let(Profile::read) ?: Profile() },
        { vault.save(it.encode()) },
    )

    private data class Write(val generation: Long, val profile: Profile, val recovery: Boolean = false)
    private data class Receipt(val generation: Long, val failed: Boolean = false, val unsaved: Profile? = null)
    private val queue = Channel<Write>(Channel.CONFLATED)
    private val written = MutableStateFlow(Receipt(0))
    @Volatile private var submitted = 0L
    var failed by mutableStateOf(false)
        private set

    init {
        CoroutineScope(Dispatchers.IO).launch {
            for ((generation, profile, recovery) in queue) {
                try {
                    persist(profile)
                    failed = false
                } catch (_: Exception) {
                    failed = true
                }
                // A failed recovery must leave the original profile eligible for a retry.
                written.value = Receipt(generation, failed, if (failed && !recovery) profile else null)
            }
        }
    }

    private suspend fun receipt(): Receipt {
        val target = submitted
        return written.first { it.generation >= target }
    }

    // Recreating the window after a full disk must not replace newer edits with an older save.
    suspend fun read(): Profile = receipt().unsaved ?: load()

    fun write(next: Profile) = submit(next)

    @Synchronized
    private fun submit(next: Profile, recoverAt: Long? = null) {
        check(recoverAt == null || recoverAt == submitted)
        val generation = submitted + 1
        check(queue.trySend(Write(generation, next, recoverAt != null)).isSuccess)
        submitted = generation
    }

    suspend fun awaitSaved() {
        if (receipt().failed) throw ProfileWriteFailure()
    }

    /** Always prefer the original. Recovery is an explicit last resort after two failed reads. */
    suspend fun open(replacement: (suspend () -> Profile)? = null, allowed: () -> Boolean = { false }): OpenedProfile {
        val before = submitted
        suspend fun original() = withContext(Dispatchers.IO) { read() }
        try {
            return OpenedProfile(original())
        } catch (e: Exception) {
            if (e is CancellationException || replacement == null || !allowed()) throw e
        }
        val fallback = replacement()
        try {
            return OpenedProfile(original())
        } catch (e: Exception) {
            if (e is CancellationException || !allowed()) throw e
        }
        currentCoroutineContext().ensureActive()
        submit(fallback, recoverAt = before)
        awaitSaved()
        check(original() == fallback)
        return OpenedProfile(fallback, restored = true)
    }

    override fun close() { queue.close() }
}
