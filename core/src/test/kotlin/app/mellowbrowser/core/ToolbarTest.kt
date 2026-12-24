package app.mellowbrowser.core

import kotlin.test.*

class ToolbarTest {
    @Test fun defaultsFollowSidebarSideUntilCustomized() {
        val prefs = Preferences()
        assertEquals(BarAction.BACK, prefs.toolbarItems().first())
        assertEquals(BarAction.SIDEBAR, prefs.copy(rightSide = false).toolbarItems().first())
        val changed = prefs.toggleAction(BarAction.BACK).toggleAction(BarAction.RELOAD).shiftAction(BarAction.RELOAD, -1)
        assertFalse(BarAction.BACK in changed.toolbarItems())
        assertEquals(BarAction.RELOAD, changed.toolbarItems()[2])
        assertEquals(changed.toolbarItems(), changed.copy(rightSide = false).toolbarItems())
        assertEquals(changed, Profile.read(Profile(preferences = changed).encode()).preferences)
    }

    @Test fun smallWindowsKeepTheAddressAndMenu() {
        val all = Preferences(toolbar = BarAction.entries + BarAction.NEW)
        for (dp in listOf(160, 240, 320, 384, 720)) {
            val actions = all.toolbarForWidth(dp)
            assertEquals(actions.distinct(), actions)
            assertTrue(BarAction.ADDRESS in actions && BarAction.MENU in actions)
            assertTrue((actions.size - 1) * 48 <= dp - 112)
        }
        assertEquals(all, all.toggleAction(BarAction.MENU))
        assertEquals(all, all.toggleAction(BarAction.ADDRESS))
        assertEquals(listOf(BarAction.ADDRESS, BarAction.MENU), Preferences().toolbarForWidth(190))
    }
}
