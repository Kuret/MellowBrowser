package app.mellowbrowser.android

import org.junit.Assert.*
import org.junit.Test

class SpaceMotionTest {
    private val spaces = listOf("home", "work", "reading")

    @Test fun listAndNeighborTravelTheSameDistance() {
        val swipe = SpaceMotion("work", spaces, false)
        swipe.drag(-100f, 600f)
        assertEquals(-100, swipe.offset(false))
        assertEquals(500, swipe.offset(true))
        assertEquals("reading", swipe.neighbor)
        swipe.drag(212f, 600f)
        assertEquals(212, swipe.offset(false))
        assertEquals(-388, swipe.offset(true))
        assertEquals("home", swipe.neighbor)
        swipe.finish(0f, 2f)
        assertEquals("home", swipe.release?.destination)
    }

    @Test fun edgesResistInsteadOfWrappingAround() {
        val swipe = SpaceMotion("home", spaces, false)
        swipe.drag(200f, 600f)
        assertTrue(swipe.offset(false) in 1..50)
        assertNull(swipe.neighbor)
        swipe.finish(2500f, 2f)
        assertNull(swipe.release?.destination)
    }

    @Test fun onlyDeliberateSwipesAndFlicksCommit() {
        fun end(dx: Float, velocity: Float, reverse: Boolean = false): String? {
            val swipe = SpaceMotion("work", spaces, reverse)
            swipe.drag(dx, 600f)
            swipe.finish(velocity, 2f)
            return swipe.release?.destination
        }
        assertNull(end(80f, 0f))
        assertNull(end(25f, 2500f))
        assertEquals("home", end(80f, 1800f))
        assertEquals("reading", end(80f, 1800f, reverse = true))
        assertNull(end(-380f, 2500f))
        val swipe = SpaceMotion("work", spaces, false)
        swipe.drag(430f, 600f)
        swipe.cancel()
        assertNull(swipe.release!!.destination)
    }
}
