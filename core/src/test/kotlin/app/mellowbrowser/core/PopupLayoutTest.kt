package app.mellowbrowser.core

import kotlin.test.*

class PopupLayoutTest {
    private val wide = AreaDp(0, 0, 1240, 840)

    @Test fun actionsFollowTheirAnchorOnEitherSide() {
        val left = AreaDp(40, 100, 48, 36)
        val right = AreaDp(1150, 120, 48, 36)
        val a = popupBounds(wide, null, left, false, true)
        val b = popupBounds(wide, null, right, true, true)
        assertEquals(left.right + 8, a.x)
        assertEquals(left.y, a.y)
        assertEquals(right.x - 8, b.right)
        assertEquals(right.y, b.y)
        assertEquals(wide, popupBounds(wide, null, left, false, false))
    }

    @Test fun croppedOrHingedWindowsNeverLoseThePopup() {
        val phone = AreaDp(0, 0, 375, 775)
        val stale = AreaDp(1250, 860, 48, 40)
        assertEquals(phone, popupBounds(phone, null, stale, true, true))
        val hinge = Fold(true, 390, 410)
        val right = popupBounds(wide, hinge, stale, true, true)
        assertTrue(right.right <= wide.right && right.bottom <= wide.bottom && right.x >= hinge.end)
        assertEquals(386, popupBounds(wide, hinge, AreaDp(17, 100, 46, 40), false, true).width)
    }
}
