package app.mellowbrowser.core

import kotlin.test.*

class TemporaryRulesTest {
    @Test fun listModesAreIndependentAndOnlyMatchAnExactDomain() {
        val rules = ContainerRules(TemporaryMode.ALLOWLIST)
            .listed("Example.ORG.", true).listed("bücher.example", true)
        assertFalse(rules.temporary("http://example.org:8080/a"))
        assertTrue(rules.temporary("https://badexample.org/"))
        assertTrue(rules.temporary("https://cdn.example.org/"))
        assertTrue(rules.temporary("https://example.org.evil/"))
        assertFalse(rules.temporary("https://xn--bcher-kva.example"))
        val blocked = rules.copy(mode = TemporaryMode.BLOCKLIST).listed("cdn.example.org", true)
        assertTrue(blocked.temporary("https://cdn.example.org/s"))
        assertFalse(blocked.temporary("https://example.org"))
        assertFalse(blocked.temporary("https://anything.example"))
        assertFalse(blocked.listed("cdn.example.org", false).temporary("https://cdn.example.org"))
        assertEquals(rules.allowed, blocked.allowed)
        assertFalse(blocked.copy(mode = TemporaryMode.OFF).temporary("https://cdn.example.org"))
        for (invalid in listOf("foo@example.org", "*.org", "https://example.org", "example.org/a", "", "a:b")) {
            assertEquals(blocked, blocked.listed(invalid, true))
        }
        val state = Profile(preferences = Preferences(containers = blocked))
        assertEquals(blocked, Profile.read(state.encode()).preferences.containers)
        assertEquals(TemporaryMode.OFF, state.preferences.privateSession().preferences.containers.mode)
    }

    @Test fun restoreExplicitTemporaryTabsWithoutWritingToZenRecords() {
        val state = Sidebar.fresh().open("https://example.org")
        val id = state.active!!.id
        val profile = Profile(sidebar = state, temporaryTabs = setOf(id))
        val saved = Profile.read(profile.encode())
        assertEquals(setOf(id), saved.temporaryTabs)
        assertFalse(saved.sidebar.items.getValue(id).data.toString().contains("temporary"))
        val closed = saved.closeTab(id)
        assertTrue(closed.temporaryTabs.isEmpty())
        assertTrue(closed.closed.single().temporary)
        val again = closed.reopen(closed.closed.single(), newIdentity = true)!!
        assertNotEquals(id, again.sidebar.active!!.id)
        assertEquals(setOf(again.sidebar.active!!.id), again.temporaryTabs)
        assertTrue(saved.copy(preferences = Preferences(rememberHistory = false)).closeTab(id).temporaryTabs.isEmpty())
    }
}
