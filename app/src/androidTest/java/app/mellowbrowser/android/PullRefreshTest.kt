package app.mellowbrowser.android

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PullRefreshTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val model get() = ui.activity.model

    private fun pull(page: Rect) {
        val start = Offset(page.center.x, page.top + page.height * .2f)
        ui.onRoot().performTouchInput { down(start) }
        ui.onRoot().performTouchInput {
            repeat(5) { moveBy(Offset(0f, page.height * .09f), 30) }
        }
    }

    private fun release() = ui.onRoot().performTouchInput { up() }

    private fun awaitThreshold() {
        ui.waitUntil(3_000) {
            ui.onAllNodesWithContentDescription("Release to refresh").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun pullFromTheTopReloadsTheCurrentPageOnlyOnRelease() {
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val visits = AtomicInteger()
        TestSite { path ->
            if (path == "/feed") """<meta name="viewport" content="width=device-width">
                <title>Feed ${visits.incrementAndGet()}</title><body style="height:500vh">Feed</body>""" else ""
        }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/feed"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Feed 1" }
                pull(model.panes.bounds.getValue(tab.id))
                awaitThreshold()
                assertEquals(1, visits.get())
                release()
                ui.waitUntil(12_000) { tab.progress == 100 && tab.page.title == "Feed 2" }
                ui.onNodeWithContentDescription("Release to refresh").assertDoesNotExist()
                assertEquals(2, visits.get())
                assertFalse(tab.back)
                assertSame(tab, model.pool.active)
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }

    @Test fun pullToRetryWhenAPageBecomesAvailableAgain() {
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val unavailable = AtomicBoolean(true)
        TestSite(redirect = { path -> path.takeIf { it == "/story" && unavailable.get() } }) {
            "<title>Story available</title>"
        }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/story"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.failed }
                ui.onNodeWithText("Try again").assertIsDisplayed()
                unavailable.set(false)
                pull(model.panes.bounds.getValue(tab.id))
                awaitThreshold()
                assertTrue(tab.failed)
                release()
                ui.waitUntil(15_000) { !tab.failed && tab.progress == 100 && tab.page.title == "Story available" }
                assertSame(tab, model.pool.active)
                ui.onNodeWithText("Try again").assertDoesNotExist()
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }

    @Test fun draggingThePageOrANestedListToTheTopDoesNotRefresh() {
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val visits = AtomicInteger()
        TestSite { path ->
            if (path == "/story" || path == "/list") """<!doctype html>
                <meta name="viewport" content="width=device-width">
                <title>Story ${visits.incrementAndGet()}</title><body style="margin:0">
                <div id="list"><div style="height:600vh">Story</div></div><script>
                const nested = location.pathname == "/list";
                const list = document.getElementById("list");
                if (nested) list.style = "height:100vh;overflow-y:auto";
                const scroller = nested ? list : document.scrollingElement;
                (nested ? list : document).onscroll = () => document.title = scroller.scrollTop ? "Scrolled" : "At top";
                window.onload = () => scroller.scrollTo(0, 60);
                </script>""" else ""
        }.use { site ->
            try {
                listOf("/story", "/list").forEachIndexed { index, path ->
                    val tab = ui.runOnIdle { model.open(site.origin + path); model.pool.active!! }
                    ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Scrolled" }
                    pull(model.panes.bounds.getValue(tab.id))
                    ui.waitUntil(5_000) { tab.page.title == "At top" }
                    ui.onNodeWithContentDescription("Release to refresh").assertDoesNotExist()
                    release()
                    assertEquals(index + 1, visits.get())
                }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }

    @Test fun retractingThePullOrAddingASecondFingerCancelsRefresh() {
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val visits = AtomicInteger()
        TestSite { path ->
            if (path == "/map") """<meta name="viewport" content="width=device-width">
                <title>Map ${visits.incrementAndGet()}</title><body>Map</body>""" else ""
        }.use { site ->
            try {
                val tab = ui.runOnIdle { model.open(site.origin + "/map"); model.pool.active!! }
                ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Map 1" }
                val page = model.panes.bounds.getValue(tab.id)
                pull(page)
                awaitThreshold()
                ui.onRoot().performTouchInput { moveBy(Offset(0f, -page.height * .4f), 150) }
                ui.onNodeWithContentDescription("Release to refresh").assertDoesNotExist()
                release()
                pull(page)
                awaitThreshold()
                ui.onRoot().performTouchInput {
                    down(1, page.center)
                    up(1)
                    moveBy(Offset(0f, page.height * .05f), 40)
                }
                ui.onNodeWithContentDescription("Release to refresh").assertDoesNotExist()
                release()
                pull(page)
                awaitThreshold()
                assertEquals(1, visits.get())
                release()
                ui.waitUntil(12_000) { tab.progress == 100 && tab.page.title == "Map 2" }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }

    @Test fun pagesCanHandleTheGestureOrDisableOverscroll() {
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val visits = AtomicInteger()
        TestSite { path ->
            if (path in listOf("/map", "/list", "/editor")) """<meta name="viewport" content="width=device-width">
                ${if (path == "/list") "<style>html { overscroll-behavior-y: contain }</style>" else ""}
                <body style="height:400vh">Pull down<script>
                document.addEventListener("touchstart", e => {
                    if (location.pathname == "/map") e.preventDefault();
                    document.title = "Touched";
                }, {passive:false});
                if (location.pathname == "/editor")
                    document.addEventListener("touchmove", e => e.preventDefault(), {passive:false});
                for (let type of ["touchend", "touchcancel"])
                    document.addEventListener(type, () => document.title = "Released", {passive:true});
                // Allow Gecko to publish the hit region for the new document's touch listeners.
                let since = null;
                function ready(now) {
                    if (document.hidden || document.elementFromPoint(innerWidth / 2, innerHeight / 5) !== document.body)
                        since = null;
                    else if (since === null) since = now;
                    else if (now - since >= 350) { document.title = "Ready ${visits.incrementAndGet()}"; return; }
                    requestAnimationFrame(ready);
                }
                requestAnimationFrame(ready);
                </script>""" else ""
        }.use { site ->
            try {
                listOf("/map", "/list", "/editor").forEachIndexed { index, path ->
                    val tab = ui.runOnIdle { model.open(site.origin + path); model.pool.active!! }
                    ui.waitUntil(15_000) { tab.progress == 100 && tab.firstPaintMs >= 0 && tab.page.title == "Ready ${index + 1}" }
                    pull(model.panes.bounds.getValue(tab.id))
                    ui.waitUntil(5_000) { tab.page.title in setOf("Touched", "Released") }
                    ui.onNodeWithContentDescription("Release to refresh").assertDoesNotExist()
                    release()
                    ui.waitUntil(5_000) { tab.page.title == "Released" }
                    assertEquals(index + 1, visits.get())
                }
            } finally { ui.runOnIdle { model.dismiss(); model.change(original); model.forget() } }
        }
    }

    @Test fun shortPagesInGlanceAndPrivateTabsOnlyRefreshTheirOwnSession() {
        ui.waitUntil(20_000) { model.ready }
        val original = model.sidebar
        val visits = AtomicInteger()
        TestSite { path ->
            if (path == "/short") """<meta name="viewport" content="width=device-width">
                <body>Today’s weather<script>requestAnimationFrame(() => requestAnimationFrame(() =>
                    document.title = "Weather ${visits.incrementAndGet()}"))</script>""" else ""
        }.use { site ->
            fun loaded(tab: LiveTab, count: Int) {
                ui.waitUntil(15_000) { tab.progress == 100 && tab.page.title == "Weather $count" }
            }
            try {
                val url = site.origin + "/short"
                val preview = ui.runOnIdle { model.glances.show(url); model.glances.current!! }
                loaded(preview, 1)
                pull(ui.onRoot().fetchSemanticsNode().boundsInRoot)
                awaitThreshold()
                release()
                loaded(preview, 2)
                assertSame(preview, model.glances.current)
                assertEquals(original, model.sidebar)
                val tab = ui.runOnIdle {
                    model.glances.clear()
                    model.privateTabs(url = url)
                    model.pool.active!!
                }
                loaded(tab, 3)
                pull(model.panes.bounds.getValue(tab.id))
                awaitThreshold()
                release()
                loaded(tab, 4)
                assertTrue(model.privateMode)
                assertSame(tab, model.pool.active)
                ui.runOnIdle { model.closePrivate() }
                assertEquals(original, model.sidebar)
            } finally { ui.runOnIdle { model.glances.clear(); model.closePrivate(); model.dismiss() } }
        }
    }
}
