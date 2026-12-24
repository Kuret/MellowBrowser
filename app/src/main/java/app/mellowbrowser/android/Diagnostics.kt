package app.mellowbrowser.android

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import app.mellowbrowser.core.SyncMode

internal const val ENGINE_VERSION = org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION

/** Keep only the most recent local durations, with no tab identifiers or page information. */
internal class Metrics {
    var startup by mutableLongStateOf(-1L)
        private set
    var firstPaint by mutableLongStateOf(-1L)
        private set
    var switch by mutableLongStateOf(-1L)
        private set

    fun ready() {
        if (startup < 0) startup = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
    }

    fun painted(started: Long) {
        if (firstPaint < 0 && started > 0) firstPaint = SystemClock.elapsedRealtime() - started
    }

    fun switched(started: Long) {
        switch = SystemClock.elapsedRealtime() - started
    }
}

internal fun BrowserModel.diagnosticText(): String = buildString {
    fun timing(value: Long) = if (value >= 0) "$value ms" else "No sample"
    appendLine("Mellow Browser ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    appendLine("Android API ${Build.VERSION.SDK_INT} · GeckoView $ENGINE_VERSION")
    appendLine("Profile · " + if (storageError) "Save failed" else "OK")
    if (!privateMode) appendLine("Live tabs · ${pool.liveCount} · Target ${pool.limit}")
    appendLine("Startup · ${timing(metrics.startup)}")
    appendLine("First page paint · ${timing(metrics.firstPaint)}")
    appendLine("Last tab switch · ${timing(metrics.switch)}")
    appendLine("Zen Sync · " + when {
        recovering -> "Recovery mode"
        sync.suspended -> "Paused"
        !sync.connected -> "Disconnected"
        sync.busy -> "Syncing"
        prefs.syncMode == SyncMode.PAUSED -> "Paused"
        prefs.syncMode == SyncMode.DOWNLOAD -> "Download only"
        else -> "Two-way sync"
    })
    sync.problem?.let { appendLine("Sync issue · ${it.explanation()}") }
    sync.blocked?.let { appendLine("Removals held · ${it.outgoing.size} on this device · ${it.incoming.size} from other devices") }
    if (sync.library.problem) appendLine("Firefox Sync needs attention")
    appendLine("Extensions · ${addons.installed.count { it.metaData.enabled }} enabled · ${addons.installed.size} installed")
    if (addons.error) appendLine("Last extension change failed")
    addons.updateIssue?.let { appendLine("Extension update · $it") }
    appendLine("Built-in ad filter · " + when (pool.protection.applied) {
        true -> "On"
        false -> "Off"
        null -> if (pool.protection.available == false) "Unavailable" else "Starting"
    })
}.trim()

@Composable
internal fun Diagnostics(model: BrowserModel, close: () -> Unit) {
    val context = LocalContext.current
    val report = model.diagnosticText()
    Sheet("Diagnostics", close) {
        Note("This report stays on your device. Review it before sharing.", Muted)
        Note(report, Bright)
        Option("Copy report", Glyph.Copy) {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Diagnostics", report))
        }
        Option("Zen Sync", Glyph.Sync) { model.panel = Panel.Sync }
        Option("Extensions", Glyph.Addon) { model.panel = Panel.Extensions }
    }
}
