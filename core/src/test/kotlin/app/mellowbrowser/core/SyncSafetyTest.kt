package app.mellowbrowser.core

import kotlin.test.*

class SyncSafetyTest {
    private val source = (1..200).fold(Sidebar.fresh()) { s, i -> s.open("https://example.org/$i") }
    private fun remote(s: Sidebar) = RemoteSidebar("v3", s.items, emptySet(), "1")
    private val first = Reconcile.plan(Sidebar.fresh(), null, remote(source), "test", true)
    private fun plan(local: Sidebar, desktop: Sidebar = source) =
        Reconcile.plan(local, first.beforeUpload, remote(desktop), "test", true)

    @Test fun previousProfileDefaultsToDownloadOnly() {
        val content = Profile().encode().replace("\"syncMode\":\"DOWNLOAD\",", "")
        assertFalse(content.contains("syncMode"))
        assertEquals(SyncMode.DOWNLOAD, Profile.read(content).preferences.syncMode)
    }

    @Test fun absoluteLimitAppliesEvenToLargeSidebarsInEitherDirection() {
        val removed = source.normal.take(26)
        val local = removed.fold(first.sidebar) { s, entry -> s.remove(entry.id) }
        val out = assertFailsWith<SyncBlocked> { plan(local) }
        assertEquals(SyncBlocked.Reason.DELETIONS, out.reason)
        assertEquals(removed.toSet(), out.outgoing.toSet())
        assertTrue(out.incoming.isEmpty())
        val incoming = assertFailsWith<SyncBlocked> { plan(first.sidebar, local) }
        assertEquals(removed.toSet(), incoming.incoming.toSet())
        val allowed = removed.take(25).fold(first.sidebar) { s, entry -> s.remove(entry.id) }
        assertEquals(25, plan(allowed).pending().removed.size)
    }

    @Test fun downloadingKeepsLocalChangesPendingUntilAcknowledged() {
        val tab = source.normal.first()
        val local = first.sidebar.remove(tab.id).addFolder("Phone")
        val desktop = source.addFolder("Computer")
        val pending = plan(local, desktop)
        val preview = pending.pending()
        assertEquals("Phone", preview.added.single().label)
        assertEquals(tab, preview.removed.single())
        assertEquals("space", preview.edited.single().kind)
        val downloaded = pending.applyTo(Profile(), false, 1)
        assertEquals(desktop.items, downloaded.checkpoint!!.records)
        assertEquals(setOf(tab.id), downloaded.sidebar.removed)
        assertEquals(setOf("Phone", "Computer"), downloaded.sidebar.pins().map { it.item.label }.toSet())
        val next = Reconcile.plan(downloaded.sidebar, downloaded.checkpoint, remote(desktop), "test", true)
        assertEquals(preview, next.pending())
        val sent = next.applyTo(downloaded, true, 2)
        assertTrue(sent.sidebar.removed.isEmpty())
        assertFalse(sent.checkpoint!!.records.containsKey(tab.id))
        assertEquals(0, Reconcile.plan(sent.sidebar, sent.checkpoint, remote(sent.sidebar), "test", true).changes.size)
    }
}
