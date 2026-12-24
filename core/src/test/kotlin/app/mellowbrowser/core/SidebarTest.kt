package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class SidebarTest {
    private val url = "https://example.com/hello"

    @Test fun tabsRememberTheirSpaceAndContainer() {
        val one = Sidebar.fresh().open(url)
        val two = one.createSpace("Work", "🖥", "builtin-2").open("https://work.example.org")
        assertEquals("builtin-2", two.active!!.container)
        assertEquals(one.active, two.switch(one.current).active)
        assertEquals(2, two.spaces.size)
        assertFalse(two.canRemove(two.current))
        assertEquals(two.current, two.reorder(two.current, -1).spaces.first().id)
        assertEquals(two, Json.decodeFromString<Sidebar>(Json.encodeToString(two)))
    }

    @Test fun foldersIndentCollapseAndKeepPinsSeparate() {
        val s = Sidebar.fresh().open(url).open("https://b.example").addFolder("Music")
        val music = s.pins().single().item
        val child = s.addFolder("Live", music.id)
        val live = child.pins().last().item
        val result = child.move(s.active!!.id, Shelf.PINNED, folder = live.id)
        assertEquals(listOf(0, 1, 2), result.pins().map { it.depth })
        assertEquals(listOf(url), result.normal.map { it.url })
        assertEquals(1, result.collapse(music.id).pins().size)
        assertEquals(3, result.collapse(music.id).pins(true).size)
        assertEquals(result, result.remove(music.id))
        assertEquals(result, result.remove(live.id))
        assertTrue(result.remove(s.active!!.id).canRemove(live.id))
    }

    @Test fun selectingAHiddenTabRevealsItsFolderAndSpace() {
        val home = Sidebar.fresh().addFolder("Outer")
        val nested = home.addFolder("Inner", home.pins().single().item.id)
        val outer = nested.pins().first().item.id
        val inner = nested.pins().last().item.id
        val opened = nested.open(url)
        val id = opened.active!!.id
        val hidden = opened.move(id, Shelf.PINNED, folder = inner).collapse(inner).collapse(outer)
            .createSpace("Work", null)
        val selected = hidden.select(id)
        assertEquals(home.current, selected.current)
        assertEquals(listOf(outer, inner, id), selected.pins().map { it.item.id })
    }

    @Test fun essentialNavigationDoesNotRewritePinIdentity() {
        val initial = Sidebar.fresh().open(url)
        val id = initial.active!!.id
        val pinned = initial.move(id, Shelf.ESSENTIAL)
        val other = pinned.createSpace("Side", "📚").select(id).navigate(id, "https://new.example", "New")
        assertEquals("https://new.example", other.page(other.active!!).url)
        assertEquals(pinned.active, other.active)
        assertEquals(listOf(id), other.layout.groups["default"].strings())
        assertNull(other.active!!.space)
        assertEquals(url, other.resetPin(id).page(other.active!!).url)
        assertTrue(other.pins().isEmpty())
        val unpinned = other.move(id, Shelf.TAB)
        assertEquals("https://new.example", unpinned.normal.single().url)
        assertTrue(unpinned.essentials.isEmpty())
        assertTrue(unpinned.remove(id).essentials.isEmpty())
    }

    @Test fun syncedSplitsStayTogetherAndUnknownValuesSurvive() {
        val s = Sidebar.fresh().open(url).open("https://other.example")
        val split = ZenRecord("a", "split", buildJsonObject {
            put("splitId", "a")
            put("tabs", s.normal.map { it.id }.reversed().array())
            put("workspaceUuid", s.current)
            put("gridType", "diagonal")
        })
        val space = s.space.patch("children" to listOf("a").array(), "future" to JsonPrimitive("new"))
        val grouped = s.copy(items = s.items + ("a" to split) + (space.id to space))
        assertEquals(s.normal.reversed(), grouped.normal)
        assertFalse(grouped.canRemove(grouped.active!!.id))
        assertEquals("new", grouped.addFolder("X").space.data.text("future"))
        assertEquals(split, ZenRecord.decode(split.wire()))
    }

    @Test fun invalidExplicitUrlsDoNotFallThroughToWebSearch() {
        for (input in listOf("https://user:pass@example.com/", "data:text/html,hi", "file:///tmp/file",
            "HTTP://", "javascript:void(0)", "https://example.com:90000")) assertNull(Address.resolve(input))
        assertEquals("https://localhost:3000", Address.resolve("localhost:3000"))
        assertEquals("https://duckduckgo.com/?q=site%3Aexample.com+words", Address.resolve("site:example.com words"))
    }

    @Test fun invalidWebUrlsCannotEnterTheBrowser() {
        for (url in listOf("javascript:alert(1)", "file:///tmp/x", "data:text/html,x",
            "https://a.com@b.com", "https://a.com\\@b.com", "https://", "about:config", "https://a.com:65536")) {
            assertNull(Address.web(url), url)
            assertNull(Sidebar.fresh().open(url).active)
        }
        assertEquals("https://example.com/hello%20there", Address.web("$url there"))
        assertEquals("https://example.com/hello", Address.typed("example.com/hello"))
        assertEquals("https://xn--bcher-kva.example", Address.typed("bücher.example"))
        assertEquals("https://duckduckgo.com/?q=two+words", Address.resolve("two words"))
        assertNull(Address.resolve("  "))
    }
}
