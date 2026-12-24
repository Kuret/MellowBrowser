package app.mellowbrowser.android

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.biometric.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json

/** This is a local UI lock, separate from the profile, recovery snapshots and sync. */
internal class SpaceLocks(
    context: Context,
    private val scope: CoroutineScope,
    private val changed: () -> Unit,
    private val notice: (String) -> Unit,
) {
    class Request(val proceed: () -> Unit)

    private val storage = Vault(context, "space-locks")
    var spaces by mutableStateOf(emptySet<String>())
        private set
    private var granted by mutableStateOf(false)
    var pending by mutableStateOf<Request?>(null)
        private set
    var writing by mutableStateOf(false)
        private set
    val enabled get() = spaces.isNotEmpty()
    val restricted get() = enabled && !granted
    val secure get() = enabled || writing || pending != null

    suspend fun load() {
        spaces = withContext(Dispatchers.IO) {
            storage.load()?.let { Json.decodeFromString<Set<String>>(it) } ?: emptySet()
        }
        granted = false
    }

    fun request(proceed: () -> Unit = {}) {
        if (pending == null && !writing) pending = Request(proceed)
    }

    fun finish(ticket: Request, verified: Boolean) {
        if (ticket !== pending) return
        pending = null
        if (!verified) return
        granted = true
        changed()
        ticket.proceed()
    }

    fun unavailable(ticket: Request) {
        if (pending !== ticket) return
        finish(ticket, false)
        notice("Check biometric access in Android settings and try again.")
    }

    fun lock() {
        pending = null
        val refresh = granted && enabled
        granted = false
        if (refresh) changed()
    }

    fun set(space: String, protected: Boolean) {
        if ((space in spaces) == protected) return
        request {
            val next = if (protected) spaces + space else spaces - space
            writing = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val encoded = Json.encodeToString(next)
                        storage.save(encoded)
                        check(storage.load() == encoded)
                    }
                    spaces = next
                    changed()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A partially successful write must never expose an unprotected space.
                    if (protected) spaces = next
                    granted = false
                    changed()
                    notice("Couldn’t save the space lock. Try again before leaving Mellow.")
                } finally {
                    writing = false
                }
            }
        }
    }
}

/** An interrupted or late result can only complete the request that launched the prompt. */
internal class UnlockPrompt(private val activity: ComponentActivity, private val locks: () -> SpaceLocks) {
    private var active: SpaceLocks.Request? = null
    private val launcher = activity.registerForAuthenticationResult { result ->
        val ticket = active
        active = null
        if (ticket != null) locks().finish(ticket, result is AuthenticationResult.Success)
    }

    fun show(ticket: SpaceLocks.Request) {
        val state = locks()
        if (state.pending !== ticket) return
        if (active != null || !available(activity)) {
            state.unavailable(ticket)
            return
        }
        active = ticket
        try {
            launcher.launch(AuthenticationRequest.biometricRequest("Unlock Mellow Browser") {
                setMinStrength(AuthenticationRequest.Biometric.Strength.Class3())
            })
        } catch (_: Exception) {
            active = null
            state.unavailable(ticket)
        }
    }

    fun cancel() {
        if (active != null) launcher.cancel()
    }

    companion object {
        fun available(context: Context) = BiometricManager.from(context)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }
}
