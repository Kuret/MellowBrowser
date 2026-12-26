package app.mellowbrowser.android

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun UpdatesSheet(model: BrowserModel, close: () -> Unit) {
    val update = model.updates
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) update.install()
        else model.notice("Allow installs from Mellow Browser to update the app")
    }
    LaunchedEffect(update.approval) {
        if (update.approval != null) update.openApproval(context)
    }
    Sheet("Browser updates", close) {
        Note("Installed · ${BuildConfig.VERSION_NAME}")
        if (!update.enabled) {
            Note("Automatic updates are available in the signed release.")
            return@Sheet
        }
        if (update.checked > 0) {
            val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(update.checked))
            Note("Last checked $stamp", Muted)
        }
        val release = update.offered
        if (release != null) {
            Note("Available · ${release.version} · ${release.size / (1024 * 1024)} MB", Peach)
            Option("What’s new", Glyph.Out) {
                model.open("$REPOSITORY/blob/v${release.version}/CHANGELOG.md")
            }
        }
        when (update.status) {
            UpdateStep.CHECKING -> Note("Checking GitHub Releases…")
            UpdateStep.DOWNLOADING -> {
                LinearProgressIndicator({ update.received.toFloat() / (release?.size ?: 1L) })
                Option("Pause download", Glyph.Close) { update.cancel() }
            }
            UpdateStep.VERIFYING -> Note("Checking the download and signing certificate…")
            UpdateStep.READY -> Primary("Install update") {
                if (context.packageManager.canRequestPackageInstalls()) update.install()
                else runCatching {
                    permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                }.onFailure { model.notice("Couldn’t open Android’s installation settings") }
            }
            UpdateStep.INSTALLING -> {
                if (update.approval != null) Primary("Continue installation") { update.openApproval(context) }
                else Note("Waiting for Android to finish installing…")
            }
            UpdateStep.AVAILABLE -> Primary("Download update", onClick = update::download)
            UpdateStep.IDLE -> Unit
        }
        update.note?.let { Note(it) }
        Option("Check for updates", Glyph.Reload, enabled = !update.busy, click = update::check)
        Line()
        SwitchOption("Check automatically", update.automatic,
            "Check GitHub Releases daily, even when Mellow is closed.") {
            update.configure(checks = it)
        }
        SwitchOption("Download automatically", update.downloads, "Use unmetered connections only, such as Wi-Fi.", update.automatic) {
            update.configure(download = it)
        }
        SwitchOption("Install automatically", update.automaticInstall,
            "Android may ask you to confirm an installation.", update.downloads) {
            update.configure(install = it)
        }
        BatteryUsageOption(update.automatic, model::notice)
    }
}
