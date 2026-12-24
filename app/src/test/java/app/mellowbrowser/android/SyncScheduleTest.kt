package app.mellowbrowser.android

import app.mellowbrowser.core.*
import org.junit.Assert.*
import org.junit.Test

class SyncScheduleTest {
    private val now = 1_000_000L
    private val profile = Profile(checkpoint = Checkpoint("zen", "account", emptyMap(), false, "1"))

    @Test fun noIdleTimerWithoutAnActiveSyncableWindow() {
        for (connected in listOf(false, true)) for (foreground in listOf(false, true)) {
            for (suspended in listOf(false, true)) for (mode in SyncMode.entries) {
                val state = profile.copy(preferences = Preferences(syncMode = mode))
                val wait = state.nextSyncDelay(now, connected, foreground, suspended, true)
                assertEquals(connected && foreground && !suspended && mode != SyncMode.PAUSED, wait != null)
            }
        }
        assertNull(Profile().nextSyncDelay(now, true, true, false, false))
    }

    @Test fun resumeChecksStaleStateWithoutIgnoringServerBackoff() {
        fun Profile.waitFor(resumed: Boolean = true) = nextSyncDelay(now, true, true, false, resumed)
        assertEquals(0L, profile.waitFor())
        assertEquals(300_000L, profile.copy(syncedAt = now - 20_000).waitFor())
        assertEquals(300_000L, profile.waitFor(false))
        assertEquals(720_000L, profile.copy(retryAfter = now + 720_000).waitFor(false))
        assertEquals(21_000L, profile.copy(retryAfter = now + 21_000).waitFor())
    }
}
