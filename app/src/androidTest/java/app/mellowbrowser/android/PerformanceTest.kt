package app.mellowbrowser.android

import android.util.Log
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PerformanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun localPaintAndWarmSwitches() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        TestSite { path ->
            "<title>$path</title><body><h1>Test page</h1><p>Ready to read</p></body>"
        }.use { site ->
            try {
                fun load(index: Int): LiveTab {
                    val path = "/page-$index"
                    val tab = ui.runOnIdle {
                        model.open(site.origin + path)
                        model.pool.active!!
                    }
                    ui.waitUntil(15_000) {
                        ui.runOnUiThread { tab.page.title == path && tab.progress == 100 && tab.firstPaintMs >= 0 }
                    }
                    if (index > 0) Log.i("MellowMetrics", "firstPagePaintMs=${tab.firstPaintMs}")
                    return tab
                }

                load(0) // Warm the engine. Each measured page gets a new session and URL.
                val tabs = (1..5).map(::load).takeLast(2)
                for (i in 0 until 8) {
                    val target = tabs[i % 2]
                    ui.runOnIdle {
                        assertTrue("The tab was unloaded", target.session.isOpen)
                        model.select(target.id)
                        assertTrue(model.switchStarted > 0)
                    }
                    ui.waitUntil(10_000) {
                        ui.runOnUiThread { model.pool.active === target && model.switchStarted == 0L }
                    }
                    ui.runOnIdle {
                        assertTrue(model.metrics.switch >= 0)
                        Log.i("MellowMetrics", "tabSwitchMs=${model.metrics.switch}")
                    }
                }
            } finally {
                ui.runOnIdle { model.dismiss(); model.change(original); model.forget() }
            }
        }
    }
}
