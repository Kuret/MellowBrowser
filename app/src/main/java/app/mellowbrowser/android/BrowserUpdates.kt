package app.mellowbrowser.android

import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.os.Build
import androidx.compose.runtime.*
import androidx.core.content.edit
import app.mellowbrowser.core.Release
import java.io.File
import java.net.URI
import kotlinx.coroutines.*

internal enum class UpdateStep { IDLE, CHECKING, AVAILABLE, DOWNLOADING, VERIFYING, READY, INSTALLING }

internal class BrowserUpdates(private val app: MellowBrowser) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val files = UpdateFiles(app)
    private val data = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val current = BuildConfig.VERSION_NAME.substringBefore('-')
    private var job: Job? = null
    var offered by mutableStateOf<Release?>(null)
        private set
    var status by mutableStateOf(UpdateStep.IDLE)
        private set
    var received by mutableLongStateOf(0L)
        private set
    var note by mutableStateOf<String?>(null)
        private set
    var approval by mutableStateOf<Intent?>(null)
        private set
    val enabled = BuildConfig.APPLICATION_ID == "app.mellowbrowser.android"
    var automatic by mutableStateOf(data.getBoolean("checks", true))
        private set
    var downloads by mutableStateOf(data.getBoolean("download", false))
        private set
    var automaticInstall by mutableStateOf(data.getBoolean("install", false))
        private set
    val busy get() = status in setOf(UpdateStep.CHECKING, UpdateStep.DOWNLOADING, UpdateStep.VERIFYING, UpdateStep.INSTALLING)

    init {
        if (enabled) {
            val cached = runCatching { Release.fromGitHub(data.getString("latest", null)!!, current) }.getOrNull()
            offered = cached
            status = if (cached != null) UpdateStep.AVAILABLE else UpdateStep.IDLE
            if (cached == null) scope.launch(Dispatchers.IO) { files.clear() }
            else if (files.cached(cached)) task { verify(cached) }
        }
    }

    fun configure(checks: Boolean = automatic, download: Boolean = downloads, install: Boolean = automaticInstall) {
        automatic = checks
        downloads = checks && download
        automaticInstall = downloads && install
        data.edit {
            putBoolean("checks", automatic)
            putBoolean("download", downloads)
            putBoolean("install", automaticInstall)
        }
        if (!downloads && status == UpdateStep.DOWNLOADING) cancel()
    }

    fun foreground() {
        if (!enabled || !automatic || busy) return
        val elapsed = System.currentTimeMillis() - data.getLong("checked", 0)
        if (elapsed < 0 || elapsed > 24 * 60 * 60 * 1000L) check()
        else if (status == UpdateStep.AVAILABLE && downloads && unmetered() && note == null) download()
    }

    private fun unmetered() = !app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private fun task(block: suspend () -> Unit) {
        if (job?.isActive == true || !enabled) return
        note = null
        job = scope.launch {
            try { block() }
            catch (e: Exception) {
                when {
                    e is CancellationException -> note = "Download paused. You can resume it later."
                    status == UpdateStep.VERIFYING || e is IllegalArgumentException -> {
                        withContext(Dispatchers.IO) { files.clear() }
                        note = "Couldn’t verify this release. The download was discarded."
                    }
                    status == UpdateStep.INSTALLING -> note = "Android couldn’t start the installation. Try again."
                    else -> note = "Couldn’t reach GitHub. Check your connection and try again."
                }
                status = if (offered == null) UpdateStep.IDLE else UpdateStep.AVAILABLE
            }
        }
    }

    fun check() {
        if (busy) return
        task {
            status = UpdateStep.CHECKING
            data.edit { putLong("checked", System.currentTimeMillis()) }
            val body = withContext(Dispatchers.IO) {
                val response = Https.request(URI(Release.LATEST), mapOf("Accept" to "application/vnd.github+json"), null)
                if (response.status != 200 || response.body.length > 512 * 1024) throw java.io.IOException()
                response.body
            }
            val release = Release.fromGitHub(body, current)
            data.edit { putString("latest", body) }
            offered = release
            if (release == null) {
                status = UpdateStep.IDLE
                note = "Mellow Browser is up to date."
                withContext(Dispatchers.IO) { files.clear() }
            } else {
                status = UpdateStep.AVAILABLE
                if (files.cached(release)) verify(release)
                else if (downloads && unmetered()) fetch(release)
            }
        }
    }

    fun download() {
        val release = offered ?: return
        if (!busy) task { fetch(release) }
    }

    private suspend fun fetch(release: Release) {
        received = 0
        status = UpdateStep.DOWNLOADING
        withContext(Dispatchers.IO) { files.download(release) { received = it } }
        verify(release)
        if (automaticInstall && app.packageManager.canRequestPackageInstalls()) install(release, true)
    }

    private suspend fun verify(release: Release): File {
        status = UpdateStep.VERIFYING
        val file = withContext(Dispatchers.IO) { files.verified(release) }
        status = UpdateStep.READY
        return file
    }

    fun cancel() {
        if (status == UpdateStep.DOWNLOADING) job?.cancel()
    }

    fun install() {
        val release = offered ?: return
        if (status == UpdateStep.READY) task { install(release, false) }
    }

    private suspend fun install(release: Release, automatic: Boolean) {
        val file = verify(release)
        status = UpdateStep.INSTALLING
        withContext(Dispatchers.IO) {
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(app.packageName)
            params.setSize(release.size)
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(
                if (automatic) PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED
                else PackageInstaller.SessionParams.USER_ACTION_REQUIRED,
            )
            val id = installer.createSession(params)
            try {
                installer.openSession(id).use { session ->
                    session.openWrite("base.apk", 0L, release.size).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val result = Intent(app, UpdateStatus::class.java).setAction("${app.packageName}.UPDATE.$id")
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val callback = PendingIntent.getBroadcast(app, id, result, flags)
                    data.edit(commit = true) { putInt("session", id) }
                    session.commit(callback.intentSender)
                }
            } catch (e: Exception) {
                runCatching { installer.abandonSession(id) }
                throw e
            }
        }
    }

    @Suppress("DEPRECATION")
    fun result(intent: Intent) {
        val id = data.getInt("session", -1)
        if (id < 0 || intent.action != "${app.packageName}.UPDATE.$id" ||
            intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != id) return
        val result = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (result == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            approval = intent.getParcelableExtra(Intent.EXTRA_INTENT)
            if (approval != null) return
        }
        data.edit { remove("session") }
        approval = null
        status = if (offered != null && result != PackageInstaller.STATUS_SUCCESS) UpdateStep.READY else UpdateStep.IDLE
        note = when (result) {
            PackageInstaller.STATUS_SUCCESS -> null
            PackageInstaller.STATUS_FAILURE_ABORTED -> "Installation cancelled."
            else -> "Android couldn’t install the update. You can try again."
        }
    }

    fun openApproval(context: Context) {
        val intent = approval ?: return
        approval = null
        runCatching { context.startActivity(intent) }.onFailure {
            note = "Android couldn’t open the installer."
            status = UpdateStep.READY
        }
    }
}

class UpdateStatus : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as MellowBrowser).updates.result(intent)
    }
}
