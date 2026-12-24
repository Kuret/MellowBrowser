package app.mellowbrowser.android

import app.mellowbrowser.core.*
import kotlinx.coroutines.*

/** Only durable local state can authorize a write to desktop Zen. */
internal class SidebarExchange(
    private val read: () -> Profile,
    private val save: (Profile) -> Unit,
    private val awaitSaved: suspend () -> Unit,
    private val remember: (Sidebar, Boolean) -> Unit,
) {
    suspend fun apply(
        prior: Checkpoint?, remote: RemoteSidebar, account: String, review: Boolean,
        checkActive: () -> Unit, upload: (Changes, () -> Unit) -> Unit,
    ): Plan {
        checkActive()
        val state = read()
        if (prior != null && state.checkpoint != prior) throw SyncBlocked(SyncBlocked.Reason.RACE)
        val plan = withContext(Dispatchers.Default) {
            Reconcile.plan(state.sidebar, prior, remote, account, state.preferences.includeRegular)
        }
        val outgoing = plan.outgoing(state.preferences.syncMode, preview = review || prior == null)
        withContext(Dispatchers.IO) {
            if (prior == null) {
                remember(state.sidebar, true)
            } else if (plan.sidebar.items != state.sidebar.items || outgoing.size > 0) {
                if (plan.changes.deletions.isNotEmpty()) {
                    val last = Reconcile.plan(state.sidebar, null, RemoteSidebar(prior.engine,
                        prior.records, emptySet(), "0"), prior.account, prior.includeRegular)
                    remember(last.sidebar, false)
                }
                remember(state.sidebar, false)
            }
        }
        checkActive()
        val local = read()
        if (local.sidebar != state.sidebar || local.checkpoint != state.checkpoint ||
            local.preferences.syncMode != state.preferences.syncMode ||
            local.preferences.includeRegular != state.preferences.includeRegular) throw SyncBlocked(SyncBlocked.Reason.RACE)
        val prefs = if (prior == null) local.preferences.copy(syncMode = SyncMode.DOWNLOAD) else local.preferences
        val next = if (outgoing.size > 0) plan.stageUpload(local)
            else plan.applyTo(local.copy(preferences = prefs), false, System.currentTimeMillis())
        save(next)
        awaitSaved()
        checkActive()
        val live = read()
        if ((outgoing.size > 0 || review) && (live.sidebar != next.sidebar || live.checkpoint != next.checkpoint ||
                live.preferences.syncMode != prefs.syncMode)) throw SyncBlocked(SyncBlocked.Reason.RACE)
        if (outgoing.size > 0) {
            withContext(Dispatchers.IO) {
                upload(outgoing) { ensureActive(); checkActive() }
            }
            // Once the server accepted the batch, keep the receipt even if the user
            // has since switched to a private window. read() always tracks the regular profile.
            save(plan.acknowledge(read(), System.currentTimeMillis()))
            awaitSaved()
        }
        return plan
    }
}
