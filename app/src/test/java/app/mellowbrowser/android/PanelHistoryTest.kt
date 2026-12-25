package app.mellowbrowser.android

import org.junit.Assert.*
import org.junit.Test

class PanelHistoryTest {
    @Test fun childrenRestoreTheActualParentAndItsPosition() {
        val nav = PanelHistory()
        nav.show(Panel.Settings)
        val root = nav.current!!
        root.offsets["Settings"] = 173
        nav.show(Panel.Protection, nested = true)
        val protection = nav.current
        nav.show(Panel.Extensions, nested = true)
        nav.show(Panel.Catalog, nested = true)
        nav.show(Panel.Extensions)
        nav.back()
        assertSame(protection, nav.current)
        nav.back()
        assertSame(root, nav.current)
        assertEquals(173, nav.current!!.offsets["Settings"])
        nav.back()
        assertNull(nav.current)
    }

    @Test fun commandsReplaceThePathAndConfirmationsCanBeCancelled() {
        val nav = PanelHistory()
        nav.show(Panel.Menu)
        nav.show(Panel.Settings)
        nav.show(Panel.Confirm("Clear?", "Clear") { fail() })
        nav.back()
        assertEquals(Panel.Settings, nav.current!!.panel)
        nav.back()
        assertNull(nav.current)
        nav.show(Panel.Site)
        nav.show(Panel.RouteEditor("example.com"), nested = true)
        nav.back()
        assertEquals(Panel.Site, nav.current!!.panel)
        nav.show(Panel.Search, nested = true)
        nav.show(null)
        nav.back()
        assertNull(nav.current)
    }
}
