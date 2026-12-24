package app.mellowbrowser.core

import kotlin.test.*

class TabOrderTest {
    @Test fun stepsWrapWithinOneSpaceAndSkipFolders() {
        val one = Sidebar.fresh().open("https://a.example")
        val pinned = one.move(one.active!!.id, Shelf.PINNED)
        val two = pinned.open("https://b.example")
        val three = two.open("https://c.example")
        val other = three.createSpace("Elsewhere", null, null).open("https://d.example")
        assertNull(other.adjacentTab(true, false))
        val back = other.switch(one.current)
        assertEquals(one.active!!.id, back.adjacentTab(true, true))
        assertEquals(two.active!!.id, back.adjacentTab(false, true))
        assertEquals(three.active!!.id, back.select(one.active!!.id).adjacentTab(false, false))
        assertNull(Sidebar.fresh().adjacentTab(false, true))
    }
}
