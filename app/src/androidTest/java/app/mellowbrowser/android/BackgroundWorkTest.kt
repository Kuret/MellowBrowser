package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundWorkTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
    private val manager = WorkManager.getInstance(app)

    private suspend fun active(name: String): List<WorkInfo> = withContext(Dispatchers.IO) {
        manager.getWorkInfosForUniqueWork(name).get(5, TimeUnit.SECONDS).filterNot { it.state.isFinished }
    }

    private suspend fun scheduled(name: String): WorkInfo = withTimeout(5_000) {
        while (active(name).isEmpty()) delay(20)
        active(name).single()
    }

    private suspend fun cancelled(name: String) = withTimeout(5_000) {
        while (active(name).isNotEmpty()) delay(20)
    }

    @Test fun syncPersistsAcrossRegistrationsAndStopsWhenSignedOut() = runBlocking {
        check(!MozillaAccount(app).connected())
        val name = BackgroundWork.SYNC
        try {
            withContext(Dispatchers.Main) { app.background.sync(true) }
            val initial = scheduled(name)
            assertEquals(NetworkType.CONNECTED, initial.constraints.requiredNetworkType)
            assertTrue(initial.constraints.requiresBatteryNotLow())
            assertEquals(TimeUnit.MINUTES.toMillis(15), initial.periodicityInfo?.repeatIntervalMillis)
            assertEquals(TimeUnit.MINUTES.toMillis(15), initial.initialDelayMillis)
            withContext(Dispatchers.Main) { BackgroundWork(app).sync(true) }
            assertEquals(initial.id, scheduled(name).id)
            val worker = TestListenableWorkerBuilder<SyncWorker>(app).build()
            assertEquals(ListenableWorker.Result.success(), worker.doWork())
            cancelled(name)
        } finally {
            withContext(Dispatchers.Main) { app.background.sync(false) }
        }
    }
}
