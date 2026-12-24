package app.mellowbrowser.core

import kotlin.test.*

class PrivateBrowsingTest {
    @Test fun startFromAnAllowlistOfDisplayPreferences() {
        val prefs = Preferences(suggestKey = FOLLOW_ENGINE, engineKey = "g", syncMode = SyncMode.TWO_WAY,
            includeRegular = true, syncBookmarks = true, syncHistory = true, syncTabs = true,
            controls = Controls(sidebar = SwipeAction.HISTORY, shortcuts = mapOf(Shortcut.ADDRESS to "K")),
            protect = false, toolbar = BarAction.entries, extensionShortcuts = listOf("addon"), mod = MellowMod())
        val private = prefs.privateSession()
        with(private.preferences) {
            assertFalse(rememberHistory || autofill || syncBookmarks || syncHistory || syncTabs || includeRegular)
            assertFalse(askForSpace)
            assertEquals(prefs.controls, controls)
            assertTrue(protect)
            assertEquals(SyncMode.PAUSED, syncMode)
            assertEquals("g", engineKey)
            assertNull(suggestKey)
            assertNull(suggestionRequest(input("private search"), false))
            assertTrue(extensionShortcuts!!.isEmpty())
            assertFalse(BarAction.BOOKMARK in toolbar || BarAction.CLOSED in toolbar || BarAction.EXTENSIONS in toolbar)
        }
        assertNotEquals(private.sidebar.current, prefs.privateSession().sidebar.current)
        val page = Page("https://private.example")
        val opened = private.copy(sidebar = private.sidebar.open(page.url))
        assertTrue(opened.visit(page).history.isEmpty())
        assertTrue(opened.closeTab(opened.sidebar.active!!.id).closed.isEmpty())
        assertNull(opened.checkpoint)
    }
}
