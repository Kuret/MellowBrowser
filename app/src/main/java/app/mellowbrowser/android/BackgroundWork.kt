package app.mellowbrowser.android

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** WorkManager persists only a schedule. Account and tab data stay in the encrypted profile. */
internal class BackgroundWork(private val context: Context) {
    private val manager get() = WorkManager.getInstance(context)
    private var syncEnabled: Boolean? = null

    fun sync(enabled: Boolean) {
        if (syncEnabled == enabled) return
        periodic<SyncWorker>(SYNC, enabled, 15, TimeUnit.MINUTES)
        syncEnabled = enabled
    }

    private inline fun <reified T : CoroutineWorker> periodic(
        name: String, enabled: Boolean, interval: Long, unit: TimeUnit,
    ) {
        if (!enabled) {
            manager.cancelUniqueWork(name)
            return
        }
        val request = PeriodicWorkRequestBuilder<T>(interval, unit)
            .setInitialDelay(interval, unit)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true).build())
            .build()
        // Opening the browser repeatedly must not push the next run into the future.
        manager.enqueueUniquePeriodicWork(name, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    companion object {
        const val SYNC = "mellow.zen-sync"
    }
}

internal class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = withContext(Dispatchers.Main.immediate) {
        val app = applicationContext as MellowBrowser
        if (app.backgroundSuspended) return@withContext Result.success()
        val sync = app.acquireSync()
        try {
            sync.inBackground()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // An unreadable profile needs foreground recovery. Never replace it from a worker.
            Result.failure()
        } finally {
            app.releaseSync(sync)
        }
    }
}
