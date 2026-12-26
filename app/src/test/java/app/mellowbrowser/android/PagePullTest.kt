package app.mellowbrowser.android

import org.junit.Assert.*
import org.junit.Test

class PagePullTest {
    private val pull = PagePull(Any(), slop = 8f, threshold = 100f, longPressMs = 500)

    @Test fun delayedPermissionCatchesUpWithTheFingerThenReleasesOnce() {
        val decide = pull.begin(50f, 20f)
        pull.move(49f, 78f, 60)
        assertEquals(0f, pull.fraction)
        decide(true)
        assertEquals(.5f, pull.fraction)
        pull.move(48f, 128f, 100)
        assertEquals(1f, pull.fraction)
        assertTrue(pull.release())
        assertEquals(0f, pull.fraction)
        assertFalse(pull.release())
    }

    @Test fun unconfirmedAndRejectedPullsDoNothing() {
        val late = pull.begin(0f, 0f)
        pull.move(0f, 200f, 100)
        assertFalse(pull.release())
        late(true)
        assertEquals(0f, pull.fraction)
        val veto = pull.begin(0f, 0f)
        pull.move(0f, 200f, 100)
        veto(false)
        assertFalse(pull.release())
    }

    @Test fun repliesFromPreviousTouchesCannotApproveOrCancelANewPull() {
        val old = pull.begin(0f, 0f)
        val older = pull.begin(0f, 0f)
        val current = pull.begin(0f, 0f)
        pull.move(0f, 180f, 120)
        old(true)
        assertEquals(0f, pull.fraction)
        current(true)
        older(false)
        assertTrue(pull.release())
    }

    @Test fun reversingOrCancellingBeforeReleaseDisarmsTheGesture() {
        pull.begin(10f, 10f)(true)
        pull.move(10f, 150f, 200)
        pull.move(10f, 117f, 400)
        assertFalse(pull.release())
        pull.begin(10f, 10f)(true)
        pull.move(10f, 150f, 200)
        pull.cancel()
        assertEquals(0f, pull.fraction)
        assertFalse(pull.release())
    }

    @Test fun scrollsSidewaysSwipesAndLongPressesCannotTurnIntoAPull() {
        fun rejected(x: Float, y: Float, elapsedMs: Long) {
            val decide = pull.begin(0f, 0f)
            pull.move(x, y, elapsedMs)
            decide(true)
            pull.move(0f, 200f, 750)
            assertFalse(pull.release())
        }
        rejected(0f, -10f, 25)
        rejected(24f, 2f, 25)
        rejected(-60f, 60f, 50)
        rejected(0f, 10f, 500)
    }
}
