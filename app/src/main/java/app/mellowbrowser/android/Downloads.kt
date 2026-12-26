package app.mellowbrowser.android

import android.app.*
import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.text.format.Formatter
import android.webkit.URLUtil
import androidx.compose.runtime.*
import app.mellowbrowser.core.copyDownload
import app.mellowbrowser.core.safeFilename
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebResponse

private val mimeType = Regex("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+")
internal val WebResponse.mime get() = headers["Content-Type"]?.substringBefore(';')?.trim()
    ?.takeIf(mimeType::matches) ?: "application/octet-stream"
internal val WebResponse.filename get() = safeFilename(runCatching {
    URLUtil.guessFileName(uri, headers["Content-Disposition"], mime)
}.getOrDefault("download"))

internal enum class TransferState { RUNNING, SAVED, CANCELLED, FAILED }

private fun progressText(context: Context, bytes: Long, expected: Long?): String {
    val written = Formatter.formatShortFileSize(context, bytes)
    return if (expected == null) written else "$written of ${Formatter.formatShortFileSize(context, expected)}"
}

internal class Transfer(
    val name: String, val destination: Uri, val mime: String, val expected: Long?, val privateTab: Boolean,
) {
    val id = UUID.randomUUID().toString()
    var state by mutableStateOf(TransferState.RUNNING)
    var bytes by mutableLongStateOf(0L)
    val ratio get() = expected?.takeIf { it > 0 }?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) }

    fun progress(context: Context) = progressText(context, bytes, expected)
}

/** A transfer keeps the original response stream, including for authenticated and blob downloads. */
internal class Downloads(private val app: MellowBrowser) {
    val notificationKey = UUID.randomUUID().toString()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private class Work(val item: Transfer, val stream: InputStream) {
        val cancelled = AtomicBoolean()
        @Volatile var written = 0L
        var started = false
    }

    private val pending = mutableMapOf<String, Work>()
    private val progressScheduled = AtomicBoolean()
    private val rows = mutableStateListOf<Transfer>()
    val active get() = pending.values.map { it.item }
    var changed: (() -> Unit)? = null

    fun items(privateTab: Boolean) = rows.filter { it.privateTab == privateTab }
    fun clear(privateTab: Boolean) {
        rows.removeAll { it.privateTab == privateTab && it.state != TransferState.RUNNING }
    }
    fun forgetPrivate() { rows.removeAll { it.privateTab } }

    // Gecko cancels private streams when the last private session closes. A single
    // empty session lets us close Glance and clear its cookies even during a save.
    private val glanceStreams = mutableSetOf<InputStream>()
    var downloadSession: GeckoSession? = null
        private set

    fun holdGlance(response: WebResponse) {
        val stream = response.body ?: return
        if (downloadSession == null) {
            val settings = GeckoSessionSettings.Builder().usePrivateMode(true)
                .contextId("download-${UUID.randomUUID()}").allowJavascript(false).build()
            downloadSession = GeckoSession(settings).apply {
                open(app.runtime)
                setActive(false)
            }
        }
        glanceStreams.add(stream)
    }

    private fun releaseGlance(stream: InputStream) {
        if (!glanceStreams.remove(stream) || glanceStreams.isNotEmpty()) return
        downloadSession?.close()
        downloadSession = null
    }

    fun discard(response: WebResponse) {
        val stream = response.body ?: return
        releaseGlance(stream)
        stream.close()
    }

    fun begin(response: WebResponse, destination: Uri, privateTab: Boolean): Transfer? {
        val stream = response.body ?: return null
        if (destination.scheme != "content" || pending.size >= 8 ||
            pending.values.any { it.item.destination == destination }) {
            discard(response)
            return null
        }
        val length = if (response.headers["Content-Encoding"].orEmpty().lowercase() in listOf("", "identity")) {
            response.headers["Content-Length"]?.toLongOrNull()?.takeIf { it >= 0 }
        } else null
        val item = Transfer(response.filename, destination, response.mime, length, privateTab)
        val work = Work(item, stream)
        pending[item.id] = work
        rows.add(0, item)
        while (rows.size > 40) rows.removeAt(rows.indexOfLast { it.state != TransferState.RUNNING })
        try {
            app.startForegroundService(Intent(app, DownloadService::class.java))
        } catch (_: RuntimeException) {
            finish(work, TransferState.FAILED)
            scope.launch(Dispatchers.IO) { runCatching { stream.close() }; removePartial(destination) }
        }
        return item
    }

    fun cancel(id: String) {
        val work = pending[id] ?: return
        if (!work.cancelled.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) { runCatching { work.stream.close() } }
        if (!work.started) launch(work)
    }

    fun startPending() = pending.values.toList().filterNot { it.started }.forEach(::launch)
    fun cancelAll() = pending.keys.toList().forEach(::cancel)

    private fun removePartial(destination: Uri) {
        // Only a new document returned by CREATE_DOCUMENT is eligible for cleanup.
        runCatching {
            if (DocumentsContract.isDocumentUri(app, destination)) {
                DocumentsContract.deleteDocument(app.contentResolver, destination)
            }
        }
    }

    // Sample all transfers together, including the last chunk before a network pause.
    private fun progress(work: Work, bytes: Long) {
        work.written = bytes
        if (!progressScheduled.compareAndSet(false, true)) return
        scope.launch {
            delay(350)
            progressScheduled.set(false)
            if (pending.isEmpty()) return@launch
            pending.values.forEach { it.item.bytes = it.written }
            changed?.invoke()
        }
    }

    private fun launch(work: Work) {
        val item = work.item
        work.started = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    work.stream.use { stream ->
                        check(!work.cancelled.get())
                        val size = checkNotNull(app.contentResolver.openOutputStream(item.destination, "w")).use { out ->
                            copyDownload(stream, out, item.expected) { bytes ->
                                check(!work.cancelled.get())
                                progress(work, bytes)
                            }
                        }
                        check(!work.cancelled.get())
                        size
                    }
                } catch (_: Exception) {
                    removePartial(item.destination)
                    null
                }
            }
            if (result != null) item.bytes = result
            finish(work, when {
                result != null -> TransferState.SAVED
                work.cancelled.get() -> TransferState.CANCELLED
                else -> TransferState.FAILED
            })
        }
    }

    private fun finish(work: Work, state: TransferState) {
        pending.remove(work.item.id)
        releaseGlance(work.stream)
        work.item.state = state
        changed?.invoke()
    }
}

/** Only an explicit save starts this service. A dead Gecko stream cannot be restarted by URL. */
class DownloadService : Service() {
    private val downloads get() = (application as MellowBrowser).downloads
    private val notificationId = 2050

    internal companion object {
        const val CHANNEL = "browser-downloads"
    }

    override fun onBind(intent: Intent?): Nothing? = null

    private fun totalSize(active: List<Transfer>): Long? {
        var total = 0L
        for (item in active) {
            val size = item.expected ?: return null
            if (size > Long.MAX_VALUE - total) return null
            total += size
        }
        return total
    }

    private fun card(): Notification {
        val active = downloads.active
        val one = active.singleOrNull()
        val open = Intent(this, MainActivity::class.java).setAction(OPEN_DOWNLOADS)
            .putExtra("key", downloads.notificationKey)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        // Show only amounts, never filenames, URLs or the source window.
        val written = active.sumOf { it.bytes }
        val expected = totalSize(active)
        val percent = expected?.takeIf { it > 0 }?.let { (written * 100.0 / it).toInt().coerceIn(0, 100) }
        val card = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setContentTitle(if (active.size > 1) "Downloading ${active.size} files" else "Downloading file")
            .setContentText(progressText(this, written, expected))
            .setContentIntent(PendingIntent.getActivity(this, 0, open, flags))
            .setOnlyAlertOnce(true).setOngoing(true).setVisibility(Notification.VISIBILITY_SECRET)
            .setProgress(100, percent ?: 0, percent == null)
        if (percent != null) card.setSubText("$percent%")
        if (Build.VERSION.SDK_INT >= 31) {
            card.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        if (one != null) {
            val cancel = Intent(this, CancelDownload::class.java).setAction(one.id)
            card.addAction(Notification.Action.Builder(null, "Cancel", PendingIntent.getBroadcast(this, 0, cancel, flags)).build())
        }
        return card.build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        try {
            startForeground(notificationId, card())
            if (downloads.active.isEmpty()) stopSelf(startId) else {
                downloads.changed = {
                    if (downloads.active.isEmpty()) stopSelf(startId)
                    else if (manager.areNotificationsEnabled()) runCatching { manager.notify(notificationId, card()) }
                }
                downloads.startPending()
            }
        } catch (_: RuntimeException) {
            downloads.cancelAll()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        downloads.cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        downloads.changed = null
        super.onDestroy()
    }
}

internal const val OPEN_DOWNLOADS = "app.mellowbrowser.android.DOWNLOADS"

class CancelDownload : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.action?.let { (context.applicationContext as MellowBrowser).downloads.cancel(it) }
    }
}
