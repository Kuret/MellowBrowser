package app.mellowbrowser.android

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import app.mellowbrowser.core.Release
import app.mellowbrowser.core.Reply
import app.mellowbrowser.core.Transport
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackgroundUpdateTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
    private val data = app.getSharedPreferences("test-updates", Context.MODE_PRIVATE)
    private val release = Release("1.1.1", 1024, "0".repeat(64))
    private val response = """{"tag_name":"v${release.version}","draft":false,"prerelease":false,
        "assets":[{"name":"${release.name}","size":${release.size},"digest":"sha256:${release.sha256}",
        "browser_download_url":"${release.url}"},{"name":"${release.name}.sig","browser_download_url":"${release.url}.sig"}]}"""
    private var requests = 0
    private var online = true
    private var unmetered = true
    private val source = Transport { uri, _, _ ->
        check(uri.toString() == Release.LATEST)
        requests++
        Reply(if (online) 200 else 503, response)
    }
    private val files = object : UpdateCache {
        var saved: Release? = null
        var downloads = 0
        var verified = 0
        var valid = true
        var hold: CompletableDeferred<Unit>? = null
        override fun clear(keep: Release?) { if (saved != keep) saved = null }
        override fun cached(release: Release) = saved == release
        override suspend fun download(release: Release, progress: (Long) -> Unit) {
            downloads++
            progress(512)
            hold?.await()
            saved = release
            progress(release.size)
        }
        override fun verified(release: Release): File {
            verified++
            check(valid && cached(release))
            return File(app.cacheDir, "unused-test-apk")
        }
    }

    private fun browser(installed: String = "1.1.0") =
        BrowserUpdates(app, source, files, data, installed) { unmetered }

    private suspend fun waitFor(condition: () -> Boolean) = withTimeout(5_000) {
        while (!condition()) delay(10)
    }

    @After fun reset() {
        val manager = WorkManager.getInstance(app)
        for (name in listOf(BackgroundWork.UPDATES, BackgroundWork.DOWNLOAD)) {
            manager.cancelUniqueWork(name).result.get(5, TimeUnit.SECONDS)
        }
        data.edit(commit = true) { clear() }
    }

    @Test fun cachedOfferIsReadyWhenTheWindowOpensWithoutAnotherNetworkRequest() = runBlocking(Dispatchers.Main) {
        val worker = browser()
        assertTrue(worker.backgroundCheck())
        assertEquals(UpdateStep.AVAILABLE, worker.status)
        assertTrue(data.getLong("checked", 0) > 0)
        val window = browser()
        assertEquals(worker.checked, window.checked)
        window.foreground()
        assertEquals(release, window.offered)
        assertTrue(window.backgroundCheck())
        assertEquals(1, requests)
        assertEquals(0, files.downloads)
        assertNull(browser(release.version).offered)
    }

    @Test fun transientFailureDoesNotConsumeTodaysCheck() = runBlocking(Dispatchers.Main) {
        val updates = browser()
        online = false
        assertFalse(updates.backgroundCheck())
        assertEquals(0L, updates.checked)
        assertEquals(0L, data.getLong("checked", 0))
        online = true
        updates.foreground()
        waitFor { updates.status == UpdateStep.AVAILABLE }
        assertEquals(2, requests)
        assertTrue(updates.backgroundCheck())
        assertEquals(2, requests)
    }

    @Test fun expiredOrFutureTimestampsDoNotSuppressChecks() = runBlocking(Dispatchers.Main) {
        val now = System.currentTimeMillis()
        for (last in listOf(now - 86_400_000, now + 60_000)) {
            data.edit { putLong("checked", last) }
            val updates = browser()
            assertTrue(updates.backgroundCheck())
            assertNotEquals(last, updates.checked)
        }
        assertEquals(2, requests)
    }

    @Test fun disabledChecksBlockBackgroundWorkButLeaveManualChecksAvailable() = runBlocking(Dispatchers.Main) {
        val updates = browser()
        updates.configure(checks = false)
        updates.foreground()
        assertTrue(updates.backgroundCheck())
        assertTrue(browser().backgroundDownload())
        assertEquals(0, requests)
        updates.check()
        waitFor { updates.status == UpdateStep.AVAILABLE }
        assertEquals(1, requests)
        assertEquals(0, files.downloads)
    }

    @Test fun returningFromPrivateBrowsingCatchesUpOnSkippedWork() = runBlocking(Dispatchers.Main) {
        val sync = app.acquireSync()
        val updates = browser()
        try {
            sync.suspendSync(true)
            updates.foreground()
            assertTrue(updates.backgroundCheck())
            assertEquals(0, requests)
            sync.suspendSync(false)
            updates.foreground()
            waitFor { updates.status == UpdateStep.AVAILABLE }
            assertEquals(1, requests)
            updates.configure(download = true)
            sync.suspendSync(true)
            assertTrue(updates.backgroundDownload())
            assertEquals(0, files.downloads)
            sync.suspendSync(false)
            updates.foreground()
            waitFor { updates.status == UpdateStep.READY }
            assertEquals(1, files.downloads)
        } finally {
            app.releaseSync(sync)
        }
    }

    @Test fun scheduledDownloadWaitsForUnmeteredAccessAndVerification() = runBlocking(Dispatchers.Main) {
        val updates = browser()
        updates.configure(download = true)
        unmetered = false
        assertTrue(updates.backgroundCheck())
        assertFalse(updates.backgroundDownload())
        assertEquals(0, files.downloads)
        assertEquals(UpdateStep.AVAILABLE, updates.status)
        unmetered = true
        assertTrue(updates.backgroundDownload())
        assertEquals(1, files.downloads)
        assertEquals(1, files.verified)
        assertEquals(UpdateStep.READY, updates.status)
        val window = browser()
        waitFor { window.status == UpdateStep.READY }
        assertEquals(2, files.verified)
        assertEquals(1, files.downloads)
        assertNull(window.approval)
    }

    @Test fun verificationFailuresCannotLeaveAnInstallableFile() = runBlocking(Dispatchers.Main) {
        val updates = browser()
        updates.configure(download = true)
        files.valid = false
        assertTrue(updates.backgroundCheck())
        assertTrue(updates.backgroundDownload())
        assertEquals(1, files.verified)
        assertEquals(UpdateStep.AVAILABLE, updates.status)
        assertNull(files.saved)
        assertNull(updates.approval)
    }

    @Test fun pausedDownloadStaysPausedAcrossAProcessRestartUntilResumed() = runBlocking(Dispatchers.Main) {
        val updates = browser()
        updates.configure(download = true)
        assertTrue(updates.backgroundCheck())
        files.hold = CompletableDeferred()
        val worker = launch { updates.backgroundDownload() }
        waitFor { updates.received > 0 }
        updates.cancel()
        worker.join()
        assertEquals(UpdateStep.AVAILABLE, updates.status)
        val restarted = browser()
        restarted.foreground()
        assertTrue(restarted.backgroundDownload())
        assertEquals(1, files.downloads)
        assertNull(files.saved)
        files.hold?.complete(Unit)
        restarted.download()
        waitFor { restarted.status == UpdateStep.READY }
        assertEquals(2, files.downloads)
    }

    @Test fun returningDuringDownloadDoesNotStartAnotherOne() = runBlocking(Dispatchers.Main) {
        val updates = browser()
        updates.configure(download = true)
        assertTrue(updates.backgroundCheck())
        files.hold = CompletableDeferred()
        val worker = launch { updates.backgroundDownload() }
        waitFor { updates.received > 0 }
        updates.foreground()
        updates.check()
        files.hold?.complete(Unit)
        worker.join()
        assertEquals(1, files.downloads)
        assertEquals(1, requests)
        assertEquals(UpdateStep.READY, updates.status)
    }
}
