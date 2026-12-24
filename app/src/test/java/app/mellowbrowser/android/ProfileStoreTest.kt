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
