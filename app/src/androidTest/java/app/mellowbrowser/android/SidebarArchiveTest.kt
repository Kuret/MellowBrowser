package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SidebarArchiveTest {
    @Test fun repeatedImportsRetainTheOriginalAndRejectRecycledSlots() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val archive = SidebarArchive(context, "repeated-import-")
        archive.clear()
        val local = Sidebar.fresh().addFolder("Before sign-in")
        val desktop = Sidebar.fresh().open("https://example.org/")
        try {
            archive.remember(local, beforeImport = true)
            val old = archive.list().single()
            archive.remember(desktop, beforeImport = true)
            val saved = archive.list()
            repeat(10) { archive.remember(desktop, beforeImport = true) }
            assertEquals(saved, archive.list())
            assertEquals(2, saved.size)
            assertEquals(desktop, archive.read(saved.single { it.slot == 0 }))
            assertEquals(local, archive.read(saved.single { it.slot != 0 }))
            assertThrows(IllegalStateException::class.java) { archive.read(old) }
            val recycled = saved.single { it.slot != 0 }
            repeat(5) { archive.remember(desktop.addFolder("Example $it")) }
            assertThrows(IllegalStateException::class.java) { archive.read(recycled) }
        } finally { archive.clear() }
    }

    @Test fun aRestoredSidebarStaysLocalAfterRestartUntilAFreshImport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val archive = SidebarArchive(context, "paused-import-")
        val vault = Vault(context, "paused-profile")
        val state = Profile(
            preferences = Preferences(syncMode = SyncMode.TWO_WAY, syncTabs = true),
            checkpoint = Checkpoint("v3", "account", emptyMap(), false, "1"),
            syncedAt = 1234, history = listOf(Page("https://example.org/", "Example")),
        )
        val original = Sidebar.fresh().addFolder("Local copy").copy(removed = setOf("old"))
        try {
            archive.clear()
            archive.remember(original)
            val restored = state.restoreSidebar(archive.read(archive.list().single()), connected = true)
            vault.save(restored.encode())
            val opened = Profile.read(checkNotNull(vault.load()))
            assertEquals(original.items, opened.sidebar.items)
            assertTrue(opened.sidebar.removed.isEmpty())
            assertEquals(state.history, opened.history)
            assertNull(opened.checkpoint)
            assertEquals(0L, opened.syncedAt)
            assertEquals(SyncMode.PAUSED, opened.preferences.syncMode)
            assertNull(opened.nextSyncDelay(9_000, connected = true, foreground = true, suspended = false, resumed = true))
            val next = Reconcile.plan(opened.sidebar, opened.checkpoint,
                RemoteSidebar("v3", state.sidebar.items, emptySet(), "2"), "account", false)
            assertEquals(0, next.outgoing(opened.preferences.syncMode).size)
            assertEquals(SyncMode.DOWNLOAD, state.restoreSidebar(original, connected = false).preferences.syncMode)
        } finally {
            vault.clear()
            archive.clear()
        }
    }

    @Test fun rapidCopiesStayOrderedAcrossRestartAndClockChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefix = "clock-change-"
        val archive = SidebarArchive(context, prefix)
        val first = Sidebar.fresh().addFolder("Local copy")
        try {
            archive.clear()
            archive.remember(first)
            // Put the latest copy ahead of the clock so every save must advance it.
            val future = (System.currentTimeMillis() / 1_000 + 60) * 1_000
            assertTrue(context.noBackupFilesDir.resolve("${prefix}sidebar-1.gcm").setLastModified(future))
            val old = archive.list().single()
            repeat(7) { archive.remember(first.addFolder("copy $it")) }
            val reopened = SidebarArchive(context, prefix)
            val newest = reopened.list()
            assertTrue(newest.zipWithNext().all { (later, earlier) -> later.at > earlier.at })
            assertEquals((6 downTo 2).map { "copy $it" },
                newest.map { reopened.read(it).pins().last().item.label })
            assertThrows(IllegalStateException::class.java) { reopened.read(old) }
            val selected = newest.single { it.slot == 1 }
            reopened.clear()
            reopened.remember(first)
            assertTrue(reopened.list().single().at > selected.at)
            assertThrows(IllegalStateException::class.java) { reopened.read(selected) }
        } finally { archive.clear() }
    }

    @Test fun rotatedCopiesAreEncryptedAndIndependentOfTheOriginalImport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val archive = SidebarArchive(context, "test-")
        archive.clear()
        val first = Sidebar.fresh().addFolder("Saved on this device")
        try {
            archive.remember(first, beforeImport = true)
            repeat(8) { i -> archive.remember(first.addFolder("copy $i")) }
            val saved = archive.list()
            assertEquals(6, saved.size)
            assertEquals(first, archive.read(saved.single { it.slot == 0 }))
            assertEquals((3..7).map { "copy $it" }.toSet(), saved.filter { it.slot != 0 }.map {
                archive.read(it).pins().last().item.label
            }.toSet())
            assertFalse(context.noBackupFilesDir.resolve("test-sidebar-1.gcm").readText().contains("Saved on"))
        } finally {
            archive.clear()
        }
        assertTrue(archive.list().isEmpty())
    }
}
