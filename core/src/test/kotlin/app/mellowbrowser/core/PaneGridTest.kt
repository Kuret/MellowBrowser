package app.mellowbrowser.core

import kotlin.test.*
import kotlin.random.Random

class PaneGridTest {
    private fun AreaDp.overlaps(other: AreaDp) =
        x < other.right && other.x < right && y < other.bottom && other.y < bottom

    @Test fun smallWindowsAndPressureUseOnePageWithoutFixingATabletLimit() {
        val phone = AreaDp(0, 0, 390, 870)
        val inner = AreaDp(0, 0, 736, 760)
        val tablet = AreaDp(76, 0, 1260, 840)
        assertEquals(1, PaneGrid.layout(phone, 3, 10).capacity)
        assertEquals(1, PaneGrid.layout(tablet, 4, 1).capacity)
        assertEquals(2, PaneGrid.layout(inner, 2, 4).cells.size)
        assertEquals(4, PaneGrid.layout(inner, 5, 6).capacity)
        assertEquals(8, PaneGrid.layout(tablet, 9, 8).cells.size)
        assertEquals(12, PaneGrid.layout(tablet, 22, 12).cells.size)
        assertEquals(1, PaneGrid.layout(inner.copy(width = 600, height = 440), 2, 5, fontScale = 1.8f).capacity)
    }

    @Test fun bothHingeOrientationsKeepControlsAndDividersClear() {
        val bounds = AreaDp(12, 8, 1180, 1092)
        for (vertical in listOf(true, false)) {
            val fold = Fold(vertical, 502, 528)
            val split = PaneGrid.layout(bounds, 2, 6, fold)
            assertEquals(fold.regions(bounds), split.cells)
            assertTrue(split.dividers.isEmpty())
            val single = PaneGrid.layout(bounds, 1, 6, fold)
            assertEquals(split.cells.last(), single.cells.single())
        }
    }

    @Test fun dragsClampBeforeOneSideDisappears() {
        val bounds = AreaDp(0, 0, 940, 580)
        val grid = PaneGrid.layout(bounds, 2, 4)
        val bar = grid.dividers.single()
        assertTrue(bar.key.vertical)
        val wider = PaneGrid.layout(bounds, 2, 4, positions = mapOf(bar.key to bar.ratio(80)))
        assertEquals(grid.cells.first().width + 80, wider.cells.first().width)
        val end = PaneGrid.layout(bounds, 2, 4, positions = mapOf(bar.key to bar.ratio(999)))
        assertEquals(292, end.cells.last().width)
    }

    @Test fun gridAlwaysFitsAroundFoldOrKeyboardForVariousPageCountsAndDrags() {
        val random = Random(31)
        repeat(4000) {
            val win = AreaDp(10, 5, random.nextInt(240, 2400), random.nextInt(116, 1640))
            val fold = when (random.nextInt(4)) {
                0 -> Fold(true, win.width * 4 / 10, win.width * 4 / 10 + 16)
                1 -> Fold(false, win.height / 2, win.height / 2)
                else -> null
            }
            val regions = fold?.regions(win) ?: listOf(win)
            val count = random.nextInt(1, 17)
            val scale = random.nextDouble(.9, 1.6).toFloat()
            val grid = PaneGrid.layout(win, count, 12, fold, fontScale = scale)
            val moves = grid.dividers.associate { it.key to it.ratio(random.nextInt(-500, 500)) }
            val moved = PaneGrid.layout(win, count, 12, fold, moves, scale)
            assertEquals(minOf(count, grid.capacity), moved.cells.size)
            val parts = moved.cells + moved.dividers.map { it.bounds }
            for ((i, part) in parts.withIndex()) {
                assertTrue(part.area > 0)
                assertTrue(regions.any { part.x >= it.x && part.y >= it.y && part.right <= it.right && part.bottom <= it.bottom })
                assertFalse(parts.drop(i + 1).any { it.overlaps(part) })
            }
        }
    }
}
