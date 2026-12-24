package app.mellowbrowser.core

import kotlin.test.*

class ExtensionShortcutsTest {
    @Test fun reorderAndHideActionsWithoutEnablingDisabledExtensions() {
        val buttons = listOf("uBlock", "Reader", "Privacy")
        val edited = Preferences().moveShortcut(buttons, "Privacy", -1)
        assertEquals(listOf("uBlock", "Privacy", "Reader"), edited.shortcutOrder(buttons))
        val disabled = buttons - "Privacy"
        val swapped = edited.moveShortcut(disabled, "Reader", -1)
        assertEquals(listOf("Reader", "uBlock"), swapped.shortcutOrder(disabled))
        assertEquals(listOf("Reader", "Privacy", "uBlock"), swapped.shortcutOrder(buttons))
        val empty = buttons.fold(swapped) { prefs, name -> prefs.shortcut(buttons, name, false) }
        val restored = Profile.read(Profile(preferences = empty).encode()).preferences
        assertTrue(restored.shortcutOrder(buttons).isEmpty())
        assertEquals(listOf("Reader"), restored.shortcut(buttons, "Reader", true).shortcutOrder(buttons))
        assertEquals(buttons, restored.copy(extensionShortcuts = null).shortcutOrder(buttons))
    }
}
