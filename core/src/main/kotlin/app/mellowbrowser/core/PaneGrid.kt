package app.mellowbrowser.core

import kotlin.math.*

/** Window-local dp, after system insets and browser controls. */
data class AreaDp(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right get() = x + width
    val bottom get() = y + height
    fun contains(px: Int, py: Int) = px in x until right && py in y until bottom
    fun inset(dx: Int, dy: Int) = AreaDp(x + dx, y + dy, (width - 2*dx).coerceAtLeast(0), (height - 2*dy).coerceAtLeast(0))
    val area get() = width.toLong() * height
}

data class Fold(val vertical: Boolean, val start: Int, val end: Int) {
    /** Include a gutter for a crease even if WindowManager reports a zero-width hinge. */
    fun regions(window: AreaDp): List<AreaDp> {
        val a = if (vertical) window.x else window.y
        val b = if (vertical) window.right else window.bottom
        if (end < a || start > b || end < start) return listOf(window)
        val before = (start - 4).coerceIn(a, b)
        val after = (end + 4).coerceIn(a, b)
        val left = if (vertical) window.copy(width = before - a) else window.copy(height = before - a)
        val right = if (vertical) window.copy(x = after, width = b - after) else window.copy(y = after, height = b - after)
        return listOf(left, right).filter { it.area > 0 }.ifEmpty { listOf(window) }
    }
}

@kotlinx.serialization.Serializable
data class DividerKey(val part: Int, val vertical: Boolean, val count: Int, val index: Int)

data class PaneDivider(
    val key: DividerKey,
    val bounds: AreaDp,
    val range: IntRange,
    val position: Int,
    val length: Int,
) {
    fun ratio(delta: Int): Float = (position + delta).coerceIn(range).toFloat() / length
}

data class PaneGrid(val cells: List<AreaDp>, val dividers: List<PaneDivider>, val capacity: Int) {
    companion object {
        const val GUTTER = 12

        /** Capacity depends on the window and budget. Never silently drop the focused page. */
        fun layout(window: AreaDp, requested: Int, budget: Int, fold: Fold? = null,
                   positions: Map<DividerKey, Float> = emptyMap(), fontScale: Float = 1f): PaneGrid {
            val minWidth = (292 * fontScale.coerceIn(1f, 1.28f)).roundToInt()
            val minHeight = (256 * fontScale.coerceIn(1f, 1.22f)).roundToInt()
            val regions = fold?.regions(window) ?: listOf(window)
            val largest = regions.maxBy { it.area }
            fun columns(box: AreaDp) = (box.width + GUTTER) / (minWidth + GUTTER)
            fun rows(box: AreaDp) = (box.height + GUTTER) / (minHeight + GUTTER)
            fun limit(box: AreaDp) = columns(box) * rows(box)
            val wide = (window.width >= 596 && window.height >= 312) || regions.size > 1
            val capacity = if (wide) regions.sumOf(::limit).coerceIn(1, budget.coerceAtLeast(1)) else 1
            val count = requested.coerceIn(1, capacity)
            if (count < 2) return PaneGrid(listOf(largest), emptyList(), capacity)
            val cells = mutableListOf<AreaDp>()
            val dividers = mutableListOf<PaneDivider>()
            var left = count
            for ((part, box) in regions.withIndex()) {
                if (left == 0) break
                val other = regions.drop(part + 1).sumOf(::limit)
                val n = if (other == 0) left else ((left + 1) / 2).coerceIn((left - other).coerceAtLeast(0), limit(box))
                if (n == 0) continue
                left -= n
                if (n == 1) {
                    cells.add(box)
                    continue
                }
                // Prefer two columns over stacked pages when both are legible.
                val cols = if (n == 2 && columns(box) >= 2) 2 else
                    (1..min(columns(box), n)).filter { (n + it - 1) / it <= rows(box) }.minBy { c ->
                        val r = (n + c - 1) / c
                        val aspect = (box.width.toDouble() / c) / (box.height.toDouble() / r)
                        abs(ln(aspect / 1.15)) + .3 * (c * r - n)
                    }
                val rowCount = (n + cols - 1) / cols
                fun tracks(vertical: Boolean, total: Int, spans: List<IntRange> = emptyList()): List<IntRange> {
                    val length = if (vertical) box.width else box.height
                    val minimum = if (vertical) minWidth else minHeight
                    val stride = minimum + GUTTER
                    val result = mutableListOf<IntRange>()
                    var start = 0
                    for (i in 1 until total) {
                        val key = DividerKey(part, vertical, total, i)
                        val wanted = positions[key]?.takeIf { it.isFinite() }?.let { (it * length).roundToInt() }
                            ?: (((length + GUTTER) * i) / total - GUTTER / 2)
                        val range = (start + minimum + GUTTER / 2)..(length - (total - i)*stride + GUTTER / 2)
                        val center = wanted.coerceIn(range)
                        val end = center - GUTTER / 2
                        if (vertical) {
                            for (span in spans) {
                                val divider = AreaDp(box.x + end, box.y + span.first, GUTTER, span.last + 1 - span.first)
                                dividers.add(PaneDivider(key, divider, range, center, length))
                            }
                        } else {
                            val divider = AreaDp(box.x, box.y + end, box.width, GUTTER)
                            dividers.add(PaneDivider(key, divider, range, center, length))
                        }
                        result.add(start until end)
                        start = end + GUTTER
                    }
                    result.add(start until length)
                    return result
                }
                val ys = tracks(false, rowCount)
                val lastCount = n - cols * (rowCount - 1)
                val columnSets = hashMapOf<Int, List<IntRange>>()
                for ((i, y) in ys.withIndex()) {
                    val number = if (i == rowCount - 1) lastCount else cols
                    val xs = columnSets.getOrPut(number) {
                        val spans = when {
                            lastCount == cols -> ys
                            number == cols -> ys.dropLast(1)
                            else -> listOf(y)
                        }
                        tracks(true, number, spans)
                    }
                    for (x in xs) {
                        cells.add(AreaDp(box.x + x.first, box.y + y.first, x.last - x.first + 1, y.last - y.first + 1))
                    }
                }
            }
            return PaneGrid(cells, dividers, capacity)
        }
    }
}
