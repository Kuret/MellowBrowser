package app.mellowbrowser.core

import kotlin.test.*
import kotlinx.serialization.json.*

class SpaceLayoutTest {
    private val first = Sidebar.fresh().open("https://a.example")
    private val pair = first.open("https://b.example")
    private val a = first.active!!.id
    private val b = pair.active!!.id
    private val key = DividerKey(0, true, 2, 1)
    private val saved = Profile(pair).saveLayout(SpaceLayout(listOf(b, a)).resize(key, .64f))

    @Test fun layoutsTravelWithTheSpaceButNeverChangeZenRecords() {
        val other = saved.copy(sidebar = pair.createSpace("Work", null, null))
        assertEquals(SpaceLayout(), other.layout)
        val changed = other.saveLayout(other.layout.resize(key, .27f))
        val restored = Profile.read(changed.encode())
        assertEquals(.27f, restored.layout.positions[key])
        val home = restored.copy(sidebar = restored.sidebar.switch(pair.current))
        assertEquals(.64f, home.layout.positions[key])
        val view = home.layout.view(home.sidebar)!!
        assertEquals(listOf(b, a), view.tabs)
        assertEquals(listOf(b), view.visible(1))
        assertEquals(pair.items, saved.sidebar.items)
        assertTrue(saved.preferences.privateSession().layouts.isEmpty())
    }

    @Test fun removedTabsAndSpacesCannotBecomeStaleSplitTargets() {
        val trimmed = saved.copy(sidebar = pair.remove(a)).retainLayouts()
        assertTrue(trimmed.layout.tabs.isEmpty())
        assertEquals(listOf(b), trimmed.layout.view(trimmed.sidebar)?.tabs)
        assertTrue(saved.copy(sidebar = Sidebar.fresh()).retainLayouts().layouts.isEmpty())
        assertSame(saved.layout, saved.layout.resize(key, Float.NaN))
        val without = saved.saveLayout(SpaceLayout())
        assertEquals(Profile(pair), without)
        val previous = Json.parseToJsonElement(without.encode()).jsonObject - "layouts"
        assertEquals(SpaceLayout(), Profile.read(JsonObject(previous).toString()).layout)
    }
}
