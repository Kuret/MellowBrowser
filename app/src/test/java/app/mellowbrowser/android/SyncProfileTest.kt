package app.mellowbrowser.android

import app.mellowbrowser.core.*
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SyncProfileTest {
    @Test fun openingDuringSyncSharesOneReadAndKeepsLaterWindowEdits() = runBlocking {
        var disk = Profile()
        var reads = 0
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        ProfileStore({
            reads++
            reading.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            disk
        }) { disk = it }.use { store ->
            val shared = SyncProfile(store)
            val worker = async(start = CoroutineStart.UNDISPATCHED) { shared.open() }
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            val opening = async(start = CoroutineStart.UNDISPATCHED) { shared.open() }
            assertFalse(opening.isCompleted)
            release.countDown()
            assertEquals(worker.await(), opening.await())
            val imported = disk.copy(sidebar = disk.sidebar.addFolder("Desktop"))
            shared.save(imported)
            assertEquals(imported, shared.open().profile)
            var notifications = 0
            shared.window = {
                notifications++
                shared.regular.value = it
                store.write(it)
            }
            shared.regular.value = imported.copy(sidebar = imported.sidebar.addFolder("Phone"))
            shared.save(shared.regular.value.copy(syncedAt = 1))
            shared.window = null
            shared.save(shared.regular.value.copy(syncedAt = 2))
            store.awaitSaved()
            assertEquals(1, reads)
            assertEquals(1, notifications)
            assertEquals(listOf("Desktop", "Phone"), disk.sidebar.pins().map { it.item.label })
            assertEquals(2L, disk.syncedAt)
        }
    }

    @Test fun headlessSaveDropsRemovedTemporaryTabIds() = runBlocking {
        val sidebar = Sidebar.fresh().open("https://example.org/")
        val original = Profile(sidebar, temporaryTabs = setOf(sidebar.active!!.id))
        var disk = original
        ProfileStore({ disk }) { disk = it }.use { store ->
            val shared = SyncProfile(store)
            shared.open()
            shared.save(original.copy(sidebar = Sidebar.fresh()))
            store.awaitSaved()
            assertTrue(disk.temporaryTabs.isEmpty())
            assertEquals(disk, shared.regular.value)
        }
    }

    @Test fun failedWorkerReadCannotSeedAnEmptyProfileOrPreventAnExplicitRetry() = runBlocking {
        val prior = Profile()
        var reads = 0
        ProfileStore({
            if (reads++ == 0) throw IOException()
            prior
        }) { error("Unexpected write") }.use { store ->
            val shared = SyncProfile(store)
            assertTrue(runCatching { shared.open() }.exceptionOrNull() is IOException)
            assertThrows(IllegalStateException::class.java) { shared.save(Profile()) }
            assertEquals(prior, shared.open().profile)
        }
    }
}
