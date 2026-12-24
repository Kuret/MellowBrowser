package app.mellowbrowser.core

import kotlin.test.*

class SpacePreferencesTest {
    private val source = Sidebar.fresh().open("https://a.example/").createSpace("Work", null).open("https://b.example/")
    private val work = source.current
    private val rules = SpacePreferences(engine = "g", suggestions = false, rejectCookies = true,
        desktop = true, glance = true)
    private val base = Preferences(protect = true, suggestKey = "b").withSpace(work, rules)

    @Test fun inheritLaterChangesResetAndKeepOtherSpacesIndependent() {
        val profile = Profile.read(Profile(sidebar = source, preferences = base).encode())
        val effective = profile.tabPreferences(source.active!!.id)
        assertEquals(SearchEngine.GOOGLE.engine, effective.defaultEngine)
        assertEquals("b", base.suggestKey)
        assertNull(effective.suggestKey)
        assertTrue(effective.protect && effective.desktop && effective.glance.crossSite && effective.rejectCookies)
        assertFalse(base.copy(protect = false).forSpace(work).protect)
        assertSame(base, base.forSpace(source.spaces.first().id))
        assertEquals(Preferences(suggestKey = "b"), base.withSpace(work, null))
        assertTrue(base.privateSession().preferences.spaces.isEmpty())
    }

    @Test fun removingACustomEngineCannotSilentlyReassignAnOldSpaceOverride() {
        val engine = Engine("News", "news", "https://news.example/?q={searchTerms}")
        val prefs = base.saveEngine(engine)!!.withSpace(work, rules.copy(engine = "news"))
        assertEquals(engine, prefs.forSpace(work).defaultEngine)
        val moved = prefs.saveEngine(engine.copy(shortcut = "papers"), "news")!!
        assertEquals("papers", moved.spaces[work]!!.engine)
        val next = moved.forgetEngine("papers")
        assertNull(next.spaces[work]!!.engine)
        assertTrue(next.forSpace(work).desktop)
    }
}
