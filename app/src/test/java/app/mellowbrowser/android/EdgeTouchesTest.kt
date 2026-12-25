package app.mellowbrowser.android

import org.junit.Assert.*
import org.junit.Test

class EdgeTouchesTest {
    private val tracker = EdgeTouches()

    private fun start(x: Float) = tracker.down(x, 100f, 600, 24f, 30f)

    @Test fun onlyRecentCancelledTouchesAtEitherEdgeCanExplainABack() {
        start(10f)
        tracker.cancelled(120)
        assertEquals(false, tracker.take(150))
        assertNull(tracker.take(151))
        start(572f)
        tracker.move(510f, 110f, 10f)
        tracker.cancelled(200)
        assertEquals(true, tracker.take(620))
        start(500f)
        tracker.cancelled(640)
        assertNull(tracker.take(650))
        start(15f)
        tracker.cancelled(690)
        assertNull(tracker.take(2_000))
    }

    @Test fun scrollsTapsAndInterveningTouchesInvalidateTheHint() {
        start(3f)
        assertNull(tracker.take(25))
        start(590f)
        tracker.move(588f, 146f, 10f)
        tracker.cancelled(30)
        assertNull(tracker.take(35))
        start(16f)
        tracker.cancelled(40)
        start(240f)
        assertNull(tracker.take(47))
        start(8f)
        tracker.clear()
        tracker.cancelled(50)
        assertNull(tracker.take(55))
    }
}
