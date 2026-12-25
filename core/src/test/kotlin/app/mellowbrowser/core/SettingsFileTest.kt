package app.mellowbrowser.core

import kotlin.test.*

class SettingsFileTest {
    private val source = Preferences(
        railWidth = 350, rightSide = false, reduceMotion = true, readerSize = 23,
        toolbar = listOf(BarAction.ADDRESS, BarAction.MENU), desktop = true, engineKey = "g",
        controls = Controls(sidebar = SwipeAction.HISTORY).assign(Shortcut.RELOAD, "Shift+B")!!,
        spaces = mapOf("confidential" to SpacePreferences(engine = "g")), extensionShortcuts = listOf("private@addon"),
        autofill = false, syncMode = SyncMode.TWO_WAY, syncTabs = true, protect = false, suggestKey = "b",
    )

    @Test fun onlyAllowedSettingsMoveAndOtherChoicesSurvive() {
        val json = SettingsFile.from(source).encode()
        for (excluded in listOf("confidential", "private@addon", "syncMode", "suggestKey", "protect", "autofill")) {
            assertFalse(excluded in json, excluded)
        }
        val target = Preferences(rememberHistory = false, archiveDays = 30)
        val file = SettingsFile.parse(json)!!
        assertEquals(SettingsFile.from(source), file)
        val imported = file.applyTo(target)
        assertEquals(file, SettingsFile.from(imported))
        assertEquals(target, imported.copy(rightSide = true, reduceMotion = false, readerSize = 19, railWidth = 260,
            controls = Controls(), toolbar = emptyList(), desktop = false, search = target.search, engineKey = null))
    }

    @Test fun customProvidersAndSecretUrlsDoNotLeaveTheDevice() {
        val engine = Engine("Restricted", "p", "https://restricted.example/token/{searchTerms}", "")
        val custom = source.copy(customEngines = listOf(engine), engineKey = "p")
        assertTrue(engine.valid)
        val text = SettingsFile.from(custom).encode()
        assertFalse("restricted" in text.lowercase())
        assertNull(SettingsFile.parse(text)!!.engine)
        assertEquals(source.defaultEngine, SettingsFile.parse(text)!!.applyTo(source).defaultEngine)
    }

    @Test fun olderSettingsKeepDisabledEdgesAndNewChoicesTravelTogether() {
        val old = SettingsFile.from(source.copy(controls = Controls(edge = false))).encode()
        assertFalse("edgeSide" in old)
        assertFalse("hideBottomToolbar" in old)
        val restored = SettingsFile.parse(old)!!.applyTo(Preferences())
        assertFalse(restored.controls.edge)
        assertFalse(restored.hideBottomToolbar)
        assertEquals(SidebarEdge.EITHER, restored.controls.edgeSide)
        for (edge in SidebarEdge.entries) {
            val next = restored.copy(hideBottomToolbar = true, controls = Controls(edgeSide = edge))
            val transferred = SettingsFile.parse(SettingsFile.from(next).encode())!!.applyTo(source)
            val private = next.privateSession().preferences
            val profile = Profile.read(Profile(preferences = next).encode()).preferences
            for (p in listOf(transferred, private, profile)) {
                assertTrue(p.hideBottomToolbar)
                assertEquals(edge != SidebarEdge.LEFT, p.controls.acceptsEdge(right = true))
                assertEquals(edge != SidebarEdge.RIGHT, p.controls.acceptsEdge(right = false))
            }
        }
        assertFalse(Controls(edge = false).acceptsEdge(right = false))
        assertFalse(Controls(edge = false).acceptsEdge(right = true))
    }

    @Test fun malformedOrUnsupportedFilesAreRejectedAsAWhole() {
        val text = SettingsFile.from(source).encode()
        for (invalid in listOf("{}", "[{", "[".repeat(8000), text.repeat(12), text.replaceFirst("1,", "2,"),
            text.replaceFirst("350", "900"), text.replaceFirst("Shift+B", "T"), text.replaceFirst("Shift+B", "Ctrl+C"),
            text.replaceFirst("{", "{\"syncMode\":\"TWO_WAY\","), text.replaceFirst("{", "{\"version\":1,"))) {
            assertNull(SettingsFile.parse(invalid))
        }
    }
}
