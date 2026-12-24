package app.mellowbrowser.core

import kotlin.test.*

class FinderTest {
    private val shared = "https://github.com/"
    private val home = Sidebar.fresh().open(shared)
    private val work = home.createSpace("Studio", null, "builtin-2").addFolder("Research")
    private val folder = work.pins().first().item
    private val second = work.open(shared)
    private val pinned = second.move(second.active!!.id, Shelf.PINNED, folder = folder.id)
        .rename(second.active!!.id, "Café guide").collapse(folder.id).switch(home.current)
    private val local = Profile(sidebar = pinned, preferences = Preferences(syncTabs = true),
        history = listOf(Page(shared, "An old copy"), Page("https://example.net", "GitHub news")))

    @Test fun matchingRecordsRemainDistinctAndTabSelectionRevealsItsFolder() {
        val index = FinderIndex(local)
        val hits = index.search("github")
        assertEquals(3, hits.size)
        assertEquals(home.active!!.id, hits[0].tabId)
        assertEquals(second.active!!.id, hits[1].tabId)
        assertEquals("Studio › Research › builtin-2", hits[1].context)
        assertEquals(3, hits.distinctBy { it.key }.size)
        val hit = index.search("research cafe").single()
        val chosen = pinned.select(hit.tabId!!)
        assertEquals(work.current, chosen.current)
        assertFalse(folder.id in chosen.collapsed)
        assertEquals(chosen.active!!.id, hit.tabId)
        assertEquals(hit, index.search("CAFE").first())
        assertEquals(hit, index.search("giude").single())
    }

    @Test fun aPinKeepsItsNameAndHomeAddressWhileVisitingAnotherSite() {
        val id = second.active!!.id
        val visit = pinned.navigate(id, "https://reading.example.org/", "Other site")
        val index = FinderIndex(local.copy(sidebar = visit))
        val hit = index.search("cafe guide").single()
        assertEquals(id, hit.tabId)
        assertEquals("Café guide", hit.page.title)
        assertEquals(hit, index.search("reading").single())
        assertEquals(hit, index.search("other site").single())
        assertEquals("https://reading.example.org/", hit.page.url)
        assertEquals(2, index.search("github.com").size)
    }

    @Test fun fuzzyMatchingToleratesCommonEditsButExactHitsWin() {
        val index = FinderIndex(local.copy(bookmarks = listOf(Page("https://githbu.org", "Githbu"))))
        assertTrue(index.search("githbu").first().bookmark)
        for (q in listOf("githbu", "gthub", "giithub", "githob")) {
            assertEquals(2, index.search(q).count { it.tabId != null }, q)
        }
        assertTrue(index.search("no such website").isEmpty())
    }

    @Test fun firefoxContributesOnlyRemoteTabsMissingFromTheSidebar() {
        val remote = listOf(RemotePage("Desktop Zen", Page(shared.dropLast(1))),
            RemotePage("Desktop Zen", Page("https://other.example/", "Remote only")))
        val index = FinderIndex(local, remote)
        assertEquals(2, index.search("github").count { it.tabId != null })
        assertEquals("Remote only", index.search("desktop zen").single().page.title)
        assertEquals("Desktop Zen", index.search("other.example").single().remoteDevice)
        assertTrue(FinderIndex(local.copy(preferences = Preferences()), remote).search("remote only").isEmpty())
    }
}
