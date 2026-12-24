package app.mellowbrowser.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.*
import java.io.File
import kotlinx.coroutines.runBlocking
import mozilla.appservices.sync15.EngineChoicesModel
import mozilla.appservices.syncmanager.SyncEngineSelection
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirefoxLibraryTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val page = Page("https://example.org/article", "Reading")
    private val prefs = Preferences(syncBookmarks = true, syncHistory = true, syncTabs = true)

    @Test fun noEngineIsEnabledImplicitlyOrChangesOtherDevices() {
        assertTrue(Preferences().firefoxEngines().isEmpty())
        val account = SyncCredentials("https://example.invalid", "one", "fake", "fake")
        val params = firefoxParams(account, "local", prefs.copy(syncHistory = false), "")
        assertEquals(listOf("bookmarks", "tabs"), (params.engines as SyncEngineSelection.Some).engines)
        assertTrue((params.engineChoicesModel as EngineChoicesModel.Account).enabledChanges.isEmpty())
    }

    @Test fun readsAndWritesRealPlacesRecordsOffline() {
        val root = File(context.noBackupFilesDir, "test-places")
        try {
            FirefoxStore(root).use { store ->
                store.register(prefs, Sidebar.fresh().open(page.url))
                store.visit(page)
                store.addBookmark(page)
                store.addBookmark(page)
                assertEquals(page, store.read(prefs).history.single())
                assertEquals(page, store.read(prefs).bookmarks.single().page)
                assertEquals(LibrarySnapshot(), store.read(Preferences()))
            }
            FirefoxStore(root).use { store ->
                val saved = store.read(prefs).bookmarks.single()
                store.removeBookmark(saved.copy(page = Page("https://other.invalid")))
                assertEquals(saved, store.read(prefs).bookmarks.single())
                store.removeBookmark(saved)
                store.forget(page)
                assertEquals(LibrarySnapshot(), store.read(prefs))
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun mismatchedAccountsCannotReopenAPreviousLibrary() = runBlocking {
        val subject = FirefoxLibrary(context)
        try {
            subject.edit("one", prefs, false) { it.addBookmark(page) }
            assertEquals(1, subject.snapshot.bookmarks.size)
            subject.edit("two", prefs, false) { it.addBookmark(Page("https://other.invalid")) }
            assertTrue(subject.problem)
            subject.disconnect()
            subject.load("two", prefs)
            assertFalse(subject.problem)
            assertEquals(LibrarySnapshot(), subject.snapshot)
        } finally {
            subject.disconnect()
        }
    }
}
