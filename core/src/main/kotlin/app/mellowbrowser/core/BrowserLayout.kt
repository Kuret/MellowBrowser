package app.mellowbrowser.core

enum class WideSidebar { OPEN, RAIL, HIDDEN }

/** The sidebar may temporarily shrink to keep both web pages readable. */
data class BrowserLayout(
    val wide: Boolean,
    val sidebar: AreaDp?,
    val handle: AreaDp?,
    val rail: AreaDp?,
    val toolbar: AreaDp?,
    val grid: PaneGrid,
    val capacity: Int,
) {
    companion object {
        const val BAR = 56
        const val RAIL = 52
        const val RESIZE = 12
        val widths = 220..380

        fun measure(width: Int, height: Int, prefs: Preferences, pages: Int = 1, budget: Int = 1,
                    fold: Fold? = null, fullscreen: Boolean = false, find: Boolean = false,
                    openHeight: Int = height, fontScale: Float = 1f,
                    positions: Map<DividerKey, Float> = emptyMap()): BrowserLayout {
            val root = AreaDp(0, 0, width, height)
            val regions = fold?.regions(root) ?: listOf(root)
            val wide = width >= 660 && openHeight >= 370
            val right = prefs.rightSide
            val mode = prefs.wideSidebar
            // Keep navigation reachable when edge gestures are off. Find has its own controls.
            val hideBar = prefs.hideBottomToolbar && prefs.controls.edge && !find
            val bar = if (hideBar) 0 else minOf(BAR, height)
            val usable = root.copy(height = height - bar)
            fun grid(available: AreaDp, count: Int = pages) =
                PaneGrid.layout(available, count, budget, fold, positions, fontScale)
            val full = grid(usable)
            val desired = if (fullscreen) 1 else minOf(pages, full.capacity)
            var sidebar: AreaDp? = null
            var handle: AreaDp? = null
            var rail: AreaDp? = null
            var canvas = root
            fun remaining(w: Int) = root.copy(x = if (right) 0 else w, width = width - w)
            fun taken(w: Int) = root.copy(x = if (right) width - w else 0, width = w)
            if (wide && !fullscreen && mode != WideSidebar.HIDDEN) {
                val w = prefs.railWidth.coerceIn(widths).coerceAtMost(width - 320 - RESIZE)
                val expanded = remaining(w + RESIZE)
                val enough = grid(if (find) expanded.copy(height = usable.height) else expanded).capacity >= desired
                when {
                    regions.size == 2 && desired == 1 && mode == WideSidebar.OPEN -> {
                        val far = if (fold?.vertical == true && !right) regions.first() else regions.last()
                        if (far.width >= widths.first && far.height >= 228) {
                            canvas = regions.first { it !== far }
                            sidebar = far
                        }
                    }
                    regions.size == 2 -> Unit
                    mode == WideSidebar.OPEN && enough -> {
                        sidebar = taken(w)
                        handle = AreaDp(if (right) width - w - RESIZE else w, 0, RESIZE, height)
                        canvas = expanded
                    }
                    grid(remaining(RAIL).copy(height = usable.height)).capacity >= desired -> {
                        rail = taken(RAIL)
                        canvas = remaining(RAIL)
                    }
                }
            }
            val bottom = !fullscreen && !hideBar && (find || sidebar == null)
            val body = if (bottom) canvas.copy(height = (canvas.height - bar).coerceAtLeast(0)) else canvas
            val grid = grid(body, if (fullscreen) 1 else pages)
            val toolbar = if (bottom) {
                val safe = (fold?.regions(canvas) ?: listOf(canvas)).filter { it.height >= bar }
                    .maxWithOrNull(compareBy<AreaDp> { it.bottom }.thenBy { it.width }) ?: canvas
                safe.copy(y = (safe.bottom - bar).coerceAtLeast(safe.y), height = minOf(bar, safe.height))
            } else null
            return BrowserLayout(wide, sidebar, handle, rail, toolbar, grid, maxOf(grid.capacity, full.capacity))
        }
    }
}
