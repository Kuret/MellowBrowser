package app.mellowbrowser.android

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.mellowbrowser.core.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserModelTest {
    @Test fun aHiddenWindowDefersOpeningSyncedPagesUntilResume() = runBlocking(Dispatchers.Main) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        val store = ViewModelStore()
        val worker = app.acquireSync()
        val initial = worker.profile.open().profile
        try {
            val model = ViewModelProvider.create(store,
                ViewModelProvider.AndroidViewModelFactory(app))[BrowserModel::class]
            withTimeout(15_000) { while (!model.ready) delay(50) }
            assertSame(worker, model.sync)
            model.foreground(true)
            model.foreground(false)
            val next = model.sidebar.open("https://desktop.invalid/")
            worker.profile.save(model.profile.copy(sidebar = next))
            assertEquals(next, model.sidebar)
            assertNotEquals(next.active!!.id, model.pool.active?.id)
            model.foreground(true)
            assertEquals(next.active!!.id, model.pool.active?.id)
            store.clear()
            assertNull(worker.profile.window)
            worker.profile.save(initial)
            app.store.awaitSaved()
            assertEquals(initial, withContext(Dispatchers.IO) { app.store.read() })
        } finally {
            store.clear()
            app.releaseSync(worker)
            app.store.write(initial)
            app.store.awaitSaved()
        }
    }

    @Test fun anUnpinDropOnlyRemovesTheSharedRecordAfterAValidConfirmation() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        val pinned = Sidebar.fresh().open("https://home.invalid/", container = "one")
        val id = pinned.active!!.id
        val sidebar = pinned.move(id, Shelf.PINNED).navigate(id, "https://local.invalid/", "Away")
            .copy(selected = emptyMap())
        val source = Profile(sidebar = sidebar, temporaryTabs = setOf(id),
            checkpoint = Checkpoint("v3", "test", sidebar.items, false, "1"))
        runBlocking {
            val original = app.store.read()
            try {
                app.store.write(source)
                app.store.awaitSaved()
                withContext(Dispatchers.Main) {
                    val store = ViewModelStore()
                    try {
                        val model = ViewModelProvider.create(store,
                            ViewModelProvider.AndroidViewModelFactory(app))[BrowserModel::class]
                        withTimeout(15_000) { while (!model.ready) delay(50) }
                        val drop = Drop(id, sidebar.current, Placement.REGULAR)
                        model.drop(drop)
                        val cancelled = model.panel as Panel.Confirm
                        assertEquals(sidebar, model.sidebar)
                        model.backPanel()
                        cancelled.action()
                        assertEquals(sidebar, model.sidebar)
                        model.drop(drop)
                        val stale = model.panel as Panel.Confirm
                        val edited = sidebar.rename(id, "Renamed during confirmation")
                        model.change(edited)
                        stale.action()
                        assertEquals(edited, model.sidebar)
                        model.drop(drop)
                        assertTrue(model.sidebar.removed.isEmpty())
                        (model.panel as Panel.Confirm).action()
                        val local = model.sidebar.normal.single()
                        assertNotEquals(id, local.id)
                        assertEquals("https://local.invalid/", local.url)
                        assertEquals("one", local.container)
                        assertEquals(setOf(id), model.sidebar.removed)
                        assertEquals(setOf(local.id), model.profile.temporaryTabs)
                        assertNull(model.sidebar.active)
                        assertNull(model.panel)
                        assertNull(model.undo)
                    } finally { store.clear() }
                }
            } finally {
                app.store.write(original)
                app.store.awaitSaved()
            }
        }
    }

    @Test fun staleNotificationsCannotSwitchOutOfAPrivateWindowOrOpenDownloads() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        runBlocking(Dispatchers.Main) {
            val store = ViewModelStore()
            try {
                val model = ViewModelProvider.create(store,
                    ViewModelProvider.AndroidViewModelFactory(app))[BrowserModel::class]
                model.receive(Intent(OPEN_DOWNLOADS).putExtra("key", "stale"))
                withTimeout(15_000) { while (!model.ready) delay(50) }
                assertNull(model.panel)
                model.privateTabs()
                model.dismiss()
                model.receive(Intent(WebAlerts.OPEN).putExtra("key", "expired"))
                model.receive(Intent(OPEN_PLAYER).putExtra("owner", "old"))
                model.receive(Intent(OPEN_DOWNLOADS))
                assertTrue(model.privateMode)
                assertNull(model.panel)
                model.receive(Intent(OPEN_DOWNLOADS).putExtra("key", app.downloads.notificationKey))
                assertEquals(Panel.Downloads, model.panel)
                model.closePrivate()
            } finally { store.clear() }
        }
    }

    @Test fun anOldSpacePickerCannotReopenOrConsumeANewerLink() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        runBlocking(Dispatchers.Main) {
            val store = ViewModelStore()
            try {
                val model = ViewModelProvider.create(store,
                    ViewModelProvider.AndroidViewModelFactory(app))[BrowserModel::class]
                withTimeout(15_000) { while (!model.ready) delay(50) }
                val start = model.profile
                model.change(start.sidebar.createSpace("Intent test", "T"))
                val owner = model.sidebar.current
                fun receive(path: String): Panel.PickSpace {
                    model.receive(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.invalid/$path")))
                    return model.panel as Panel.PickSpace
                }
                val older = receive("old")
                val sameAddress = receive("latest")
                val latest = receive("latest")
                assertNotEquals(sameAddress, latest)
                model.pickSpace(sameAddress, owner)
                model.pickSpace(older, owner)
                assertSame(latest, model.panel)
                model.pickSpace(latest, owner)
                model.pickSpace(latest, owner)
                assertNull(model.panel)
                val report = model.diagnosticText()
                assertFalse(report.contains("example.invalid"))
                assertFalse(report.contains("Intent test"))
                assertFalse(report.contains(owner))
                assertTrue(report.contains("GeckoView $ENGINE_VERSION"))
                assertEquals(1, model.sidebar.normal.size)
                assertEquals("https://example.invalid/latest", model.sidebar.active!!.url)
                model.change(start.sidebar)
            } finally {
                store.clear()
            }
        }
    }
}
