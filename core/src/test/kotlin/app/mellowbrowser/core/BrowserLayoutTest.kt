package app.mellowbrowser.core

import kotlin.test.*

class BrowserLayoutTest {
    private val regular = Preferences()

    @Test fun hidingTheToolbarReclaimsThePageExceptDuringFindOrWithoutGestures() {
        for (width in listOf(348, 950)) {
            val hidden = regular.copy(hideBottomToolbar = true, wideSidebar = WideSidebar.HIDDEN)
            val layout = BrowserLayout.measure(width, 763, hidden)
            assertNull(layout.sidebar)
            assertNull(layout.toolbar)
            assertEquals(AreaDp(0, 0, width, 763), layout.grid.cells.single())
            val search = BrowserLayout.measure(width, 763, hidden, find = true)
            assertEquals(BrowserLayout.BAR, search.toolbar!!.height)
            assertEquals(763 - BrowserLayout.BAR, search.grid.cells.single().height)
            val manual = hidden.copy(controls = Controls(edge = false))
            assertNotNull(BrowserLayout.measure(width, 763, manual).toolbar)
            assertNull(BrowserLayout.measure(width, 763, manual, fullscreen = true).toolbar)
        }
    }

    @Test fun collapseIsTemporaryWhileASecondPaneNeedsSpace() {
        val single = BrowserLayout.measure(740, 670, regular, 1, 4)
        assertEquals(260, single.sidebar?.width)
        assertTrue(single.sidebar!!.x > 0)
        assertNull(single.toolbar)
        val split = BrowserLayout.measure(740, 670, regular, 2, 4)
        assertNotNull(split.rail)
        assertNotNull(split.toolbar)
        assertNull(split.sidebar)
        assertEquals(2, split.grid.cells.size)
        val cover = BrowserLayout.measure(376, 790, regular, 2, 4)
        assertNull(cover.sidebar)
        assertNull(cover.rail)
        assertEquals(1, cover.grid.cells.size)
        assertNotNull(cover.toolbar)
    }

    @Test fun settingsSurviveSerializationAndShorterWindows() {
        val settings = regular.copy(rightSide = false, railWidth = 375)
        val saved = Profile.read(Profile(preferences = settings.copy(wideSidebar = WideSidebar.RAIL)).encode())
        val rail = BrowserLayout.measure(1220, 360, saved.preferences, openHeight = 760)
        assertEquals(0, rail.rail!!.x)
        val side = BrowserLayout.measure(1220, 760, settings, pages = 2, budget = 5)
        assertEquals(375, side.sidebar!!.width)
        assertEquals(side.sidebar.right, side.handle!!.x)
        assertEquals(side.handle.right, side.grid.cells.first().x)
        val full = BrowserLayout.measure(1220, 760, settings, 3, 5, fullscreen = true)
        assertNull(full.sidebar)
        assertNull(full.toolbar)
        assertEquals(AreaDp(0, 0, 1220, 760), full.grid.cells.single())
    }

    @Test fun separatingHingesGetSeparateSurfaces() {
        for (vertical in listOf(true, false)) {
            val fold = Fold(vertical, 474, 496)
            val one = BrowserLayout.measure(970, 970, regular, 1, 4, fold)
            val regions = fold.regions(AreaDp(0, 0, 970, 970))
            assertEquals(regions.first(), one.grid.cells.single())
            assertEquals(regions.last(), one.sidebar)
            val pair = BrowserLayout.measure(970, 970, regular, 2, 4, fold)
            assertNull(pair.sidebar)
            assertEquals(2, pair.grid.cells.size)
            val bar = pair.toolbar!!
            assertTrue(if (vertical) bar.right <= 474 || bar.x >= 496 else bar.y >= 496)
        }
    }
}
