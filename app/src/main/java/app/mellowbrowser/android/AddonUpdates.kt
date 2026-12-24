package app.mellowbrowser.android

import android.content.Context
import androidx.compose.runtime.*
import androidx.core.content.edit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Recheck on foreground use, without a background service or a wakeup alarm. */
internal class AddonUpdates(
    context: Context, private val addons: Addons, private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val saved = context.getSharedPreferences("extension-updates", Context.MODE_PRIVATE)
    private var allowed by mutableStateOf(false)
    private var task: Job? = null
    var automatic by mutableStateOf(saved.getBoolean("automatic", true))
        private set
    var checked by mutableLongStateOf(saved.getLong("checked", 0))
        private set
    var running by mutableStateOf(false)
        private set
    var count by mutableIntStateOf(0)
        private set

    fun configure(enabled: Boolean) {
        automatic = enabled
        saved.edit { putBoolean("automatic", automatic) }
        foreground(allowed)
    }

    fun foreground(active: Boolean) {
        allowed = active
        if (!allowed || !automatic || task?.isActive == true) return
        val now = clock()
        if (checked > 0 && now - checked in 0 until 86_400_000L) return
        task = scope.launch {
            snapshotFlow { !addons.busy || !allowed || !automatic }.first { it }
            if (!automatic || !allowed || addons.installed.isEmpty()) return@launch
            running = true
            try {
                count = addons.checkUpdates { allowed && automatic }
                if (!allowed || !automatic || addons.error) return@launch
                checked = clock()
                saved.edit { putLong("checked", checked) }
            } finally { running = false }
        }
    }
}
