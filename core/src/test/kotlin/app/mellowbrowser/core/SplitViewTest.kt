package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class SplitViewTest {
    @Test fun selectingAndReorderingMembersPreservesTheDesktopGroup() {
        val first = Sidebar.fresh().open("https://a.example")
        val second = first.open("https://b.example")
        val third = second.open("https://c.example")
        val a = first.active!!.id
        val b = second.active!!.id
        val c = third.active!!.id
        val split = ZenRecord("both", "split", buildJsonObject {
            put("tabs", listOf(a, b, b, "unknown").array())
            put("gridType", "diagonal")
        })
        val s = third.copy(items = third.items + (split.id to split)).select(b)
        val view = s.splitView()!!
        assertEquals(listOf(a, b), view.tabs)
        assertEquals(listOf(b), view.visible(1))
        assertEquals(listOf(b), s.splitView(useDesktop = false)!!.tabs)
        val next = view.beside(c, b, true)
        assertEquals(listOf(a, c, b), next.tabs)
        assertEquals(c, next.focus)
        assertEquals(listOf(a, c), next.visible(2))
        val moved = next.swap(a, c)
        assertEquals(listOf(c, a, b), moved.tabs)
        assertEquals(a, moved.without(c).focus)
        assertEquals(listOf(c, a, b), s.select(c).splitView(moved.tabs)!!.tabs)
        assertEquals(split, s.items[split.id])
    }

    @Test fun onlyTabsAvailableInTheCurrentSpaceMayBeShown() {
        val home = Sidebar.fresh().open("https://a.example")
        val work = home.createSpace("Work", null, null).open("https://b.example")
        val b = work.active!!.id
        val unsafe = listOf(home.active!!.id, "missing", b, b, home.current)
        assertEquals(listOf(b), work.splitView(unsafe)!!.tabs)
        assertNull(work.createSpace("Empty", null, null).splitView(unsafe))
    }
}
