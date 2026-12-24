package app.mellowbrowser.core

import kotlin.test.*

// Synthetic profile encoded by v0.5.0 with two-way sync already on and an offline rename.
class ProfileUpgradeTest {
    private val saved = javaClass.getResourceAsStream("/profile-v0.5.0.json")!!.bufferedReader().use { it.readText() }

    @Test fun anExistingProfileKeepsItsActiveTemporaryTabRulesAndLibrary() {
        val profile = Profile.read(saved)
        val sidebar = profile.sidebar
        assertEquals(profile, Profile.read(profile.encode()))
        assertEquals(2, sidebar.spaces.size)
        assertEquals("Test projects", sidebar.space.label)
        assertEquals("https://example.net/private-container", sidebar.active?.url)
        assertEquals(setOf(sidebar.active!!.id), profile.temporaryTabs)
        assertEquals("https://example.net/closed", profile.closed.single().page.url)
        assertEquals("Saved", profile.bookmarks.single().title)
        assertEquals("Previous", profile.history.single().title)
        assertEquals(true, profile.site("https://example.net/").desktop)
        assertFalse(profile.preferences.rightSide)
        assertTrue(profile.preferences.rejectCookies)
        assertEquals(listOf(BarAction.ADDRESS, BarAction.SIDEBAR, BarAction.RELOAD, BarAction.MENU),
            profile.preferences.toolbarItems())
        val folder = sidebar.pins().first { it.item.kind == "folder" }.item.id
        assertEquals(Destination.folder(folder), profile.route("https://www.example.com/news")?.target)
        assertTrue(profile.layouts.isEmpty())
        assertFalse(profile.preferences.archiveLocalTabs)
    }

    @Test fun theFirstSyncAfterUpgradeSendsOnlyTheOfflineRename() {
        val profile = Profile.read(saved)
        val prefs = profile.preferences
        assertEquals(SyncMode.TWO_WAY, prefs.syncMode)
        assertFalse(prefs.includeRegular)
        assertTrue(prefs.syncTabs)
        val checkpoint = assertNotNull(profile.checkpoint)
        assertTrue(checkpoint.unconfirmedDeletes.isEmpty())
        val remote = RemoteSidebar(checkpoint.engine, checkpoint.records, emptySet(), "28.00")
        val plan = Reconcile.plan(profile.sidebar, checkpoint, remote, checkpoint.account, prefs.includeRegular)
        val changes = plan.outgoing(prefs.syncMode)
        assertTrue(changes.deletions.isEmpty())
        val edited = changes.upserts.values.single()
        assertEquals("Offline change", edited.label)
        assertEquals("https://example.org/", edited.url)
        assertEquals("https://example.org/travel", plan.sidebar.page(edited).url)
        val applied = plan.acknowledge(Profile.read(plan.stageUpload(profile).encode()), 42)
        val next = remote.copy(records = remote.records + changes.upserts, modified = "42.00")
        assertEquals(0, Reconcile.plan(applied.sidebar, applied.checkpoint, next, checkpoint.account, false).changes.size)
    }
}
