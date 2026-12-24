package app.mellowbrowser.android

import app.mellowbrowser.core.Profile
import app.mellowbrowser.core.SyncMode

/** At most one foreground refresh. A null delay means there is no timer to wake up. */
internal fun Profile.nextSyncDelay(
    now: Long, connected: Boolean, foreground: Boolean, suspended: Boolean, resumed: Boolean,
): Long? {
    if (!foreground || !connected || suspended || preferences.syncMode == SyncMode.PAUSED || checkpoint == null) return null
    val refresh = if (resumed && now - syncedAt > 60_000L) 0L else 300_000L
    return maxOf(refresh, retryAfter - now)
}
