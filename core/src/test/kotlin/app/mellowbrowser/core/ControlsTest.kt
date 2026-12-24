package app.mellowbrowser.core

import kotlin.test.*

class ControlsTest {
    @Test fun defaultsAndConflicts() {
        val initial = Controls()
        assertTrue(initial.valid())
        assertEquals(Shortcut.REOPEN, initial.command("Shift+T"))
        assertNull(initial.assign(Shortcut.ADDRESS, "T"))
        assertNull(initial.assign(Shortcut.ADDRESS, "Shift+T"))
        val changed = initial.assign(Shortcut.NEW_TAB, "")!!.assign(Shortcut.NEXT_TAB, "T")!!
        assertEquals(Shortcut.NEXT_TAB, changed.command("T"))
        assertEquals(Shortcut.NEXT_TAB, changed.conflict(Shortcut.RELOAD, "T"))
        assertNull(changed.command(""))
        assertTrue(changed.valid())
        assertEquals(initial, changed.assign(Shortcut.NEXT_TAB, "")!!.assign(Shortcut.NEW_TAB, "T"))
    }

    @Test fun rejectInvalidOrAmbiguousBindings() {
        val conflict = Controls(shortcuts = mapOf(Shortcut.NEXT_TAB to "T"))
        assertFalse(conflict.valid())
        assertNull(conflict.command("T"))
        for (invalid in listOf("Ctrl+K", "A", "Shift+V", "XY", "Shift+Shift+P", "🍏", "ß", " C")) {
            assertNull(Controls().assign(Shortcut.NEW_TAB, invalid))
        }
        assertEquals(Shortcut.NEXT_SPACE, Controls().assign(Shortcut.NEXT_SPACE, "Shift+3")!!.command("Shift+3"))
    }
}
