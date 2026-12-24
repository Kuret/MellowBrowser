package app.mellowbrowser.android

import app.mellowbrowser.core.*
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ProfileStoreTest {
    @Test fun reopeningWaitsForTheNewestSaveEvenWhenIntermediateEditsAreCoalesced() = runBlocking {
        val original = Profile()
        val disk = AtomicReference(original)
        val saving = CountDownLatch(1)
        val release = CountDownLatch(1)
        val saved = mutableListOf<Long>()
        ProfileStore(disk::get) { profile ->
            if (profile.syncedAt == 1L) {
                saving.countDown()
                check(release.await(5, TimeUnit.SECONDS))
            }
            disk.set(profile)
            saved += profile.syncedAt
        }.use { store ->
            store.write(original.copy(syncedAt = 1))
            try {
                assertTrue(saving.await(5, TimeUnit.SECONDS))
                store.write(original.copy(syncedAt = 2))
                val barrier = async(start = CoroutineStart.UNDISPATCHED) { store.awaitSaved() }
                store.write(original.copy(syncedAt = 3))
                val reopening = async(start = CoroutineStart.UNDISPATCHED) { store.read() }
                assertFalse(barrier.isCompleted)
                assertFalse(reopening.isCompleted)
                release.countDown()
                withTimeout(5_000) {
                    barrier.await()
                    assertEquals(3L, reopening.await().syncedAt)
                }
                assertEquals(listOf(1L, 3L), saved)
                assertFalse(store.failed)
            } finally { release.countDown() }
        }
    }

    @Test fun retryAlwaysPrefersAReadableProfileToASelectedBackup() = runBlocking {
        val original = Profile()
        var attempts = 0
        ProfileStore({
            if (attempts++ == 0) throw IOException()
            original
        }) { error("A readable profile must never be replaced") }.use { store ->
            assertEquals(OpenedProfile(original), store.open({ Profile() }) { true })
            assertEquals(OpenedProfile(original), store.open({ error("Unnecessary backup read") }) { true })
        }
    }

    @Test fun lockedOrBrokenBackupsNeverReplaceTheOriginal() = runBlocking {
        var unlocked = false
        ProfileStore({ throw IOException() }) { error("Unexpected write") }.use { store ->
            suspend fun rejected(backup: (suspend () -> Profile)?) {
                try {
                    store.open(backup) { unlocked }
                    fail("Opened an inaccessible backup")
                } catch (_: IOException) {}
            }
            rejected(null)
            rejected { error("Read a locked backup") }
            unlocked = true
            rejected { throw IOException() }
            rejected { unlocked = false; Profile() }
        }
    }

    @Test fun recoveryRequiresADurableReplacementAndReadBack() = runBlocking {
        var disk: Profile? = null
        var full = true
        val replacement = Profile()
        ProfileStore({ disk ?: throw IOException() }) {
            if (full) throw IOException()
            disk = it
        }.use { store ->
            try {
                store.open({ replacement }) { true }
                fail("Opened unsaved recovery")
            } catch (_: ProfileWriteFailure) {}
            assertNull(disk)
            try {
                store.open()
                fail("Retried with an unsaved recovery")
            } catch (_: IOException) {}
            full = false
            assertEquals(OpenedProfile(replacement, true), store.open({ replacement }) { true })
            assertEquals(replacement, disk)
            assertEquals(OpenedProfile(replacement), store.open())
            assertFalse(store.failed)
        }
    }

    @Test fun recoveryCannotClobberAnInterveningWrite() = runBlocking {
        var saved: Profile? = null
        val other = Profile()
        ProfileStore({ throw IOException() }) { saved = it }.use { store ->
            try {
                store.open({ store.write(other); Profile() }) { true }
                fail("Replaced an intervening edit")
            } catch (_: IllegalStateException) {}
            store.awaitSaved()
            assertEquals(other, saved)
        }
    }

    @Test fun failureStopsTheWaiterUntilAnotherCompleteSaveSucceeds() = runBlocking {
        val profile = Profile()
        val disk = AtomicReference(profile)
        ProfileStore(disk::get) { next ->
            if (next.syncedAt == 1L) throw IOException("Storage unavailable")
            disk.set(next)
        }.use { store ->
            store.write(profile.copy(syncedAt = 1))
            try {
                withTimeout(5_000) { store.awaitSaved() }
                fail("A failed write was acknowledged")
            } catch (_: ProfileWriteFailure) {}
            assertTrue(store.failed)
            assertEquals(1L, store.read().syncedAt)
            assertEquals(profile, disk.get())
            val latest = profile.copy(syncedAt = 2)
            store.write(latest)
            assertEquals(latest, withTimeout(5_000) { store.read() })
            assertFalse(store.failed)
        }
    }
}
