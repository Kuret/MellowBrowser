package app.mellowbrowser.android

import androidx.compose.ui.geometry.Offset
import app.mellowbrowser.core.*
import org.junit.Assert.*
import org.junit.Test

class DrawerBoundsTest {
    @Test fun eitherDrawerStaysClearOfASeparatingHinge() {
        val frame = Viewport(AreaDp(0, 0, 976, 760), 760, Fold(true, 370, 395), Offset.Zero)
        val left = frame.drawer(false, 380)
        val right = frame.drawer(true, 380)
        assertEquals(0, left.x)
        assertTrue(left.right < 370)
        assertTrue(right.x > 395)
        assertEquals(976, right.right)
        assertEquals(380, right.width)
        val tabletop = frame.copy(fold = Fold(false, 330, 350))
        for (edge in listOf(false, true)) {
            val drawer = tabletop.drawer(edge, 240)
            assertTrue(drawer.y >= 350)
            assertEquals(760, drawer.bottom)
        }
    }
}
