package app.mellowbrowser.android

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PanePoolTest {
    @Test fun trimOnlyReclaimsPanesThatAreNoLongerOnScreen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as MellowBrowser
        TestSite { "<title>$it</title>" }.use { site ->
            runBlocking(Dispatchers.Main) {
                val store = ViewModelStore()
                val model = ViewModelProvider.create(store,
                    ViewModelProvider.AndroidViewModelFactory(app))[BrowserModel::class]
                withTimeout(15_000) { while (!model.ready) delay(50) }
                val start = model.profile
                val pool = model.pool
                try {
                    model.open(site.origin + "/left")
                    val a = pool.active!!.id
                    model.open(site.origin + "/right")
                    val b = pool.active!!.id
                    pool.display(model.sidebar, listOf(a, b))
                    val left = pool.visibleTabs.getValue(a)
                    val right = pool.visibleTabs.getValue(b)
                    withTimeout(20_000) { while (left.page.title != "/left" || right.page.title != "/right") delay(50) }
                    model.select(a)
                    assertSame(left, pool.active)
                    assertSame(left.session, pool.prompts.owner)
                    pool.trim(1)
                    delay(600)
                    assertTrue(left.session.isOpen && right.session.isOpen)
                    model.select(b)
                    assertSame(right, pool.active)
                    pool.display(model.sidebar, listOf(b))
                    pool.trim(1)
                    withTimeout(5_000) { while (left.session.isOpen) delay(50) }
                    assertTrue(right.session.isOpen)
                    assertEquals(setOf(b), pool.visibleTabs.keys)
                } finally {
                    model.change(start.sidebar)
                    model.forget()
                    store.clear()
                }
            }
        }
    }
}
