package app.mellowbrowser.android

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserModelTest {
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
