package app.mellowbrowser.core

/** Keep an action popup near its launcher without crossing a separating hinge. */
fun popupBounds(window: AreaDp, fold: Fold?, anchor: AreaDp?, right: Boolean, action: Boolean): AreaDp {
    val regions = fold?.regions(window) ?: listOf(window)
    val button = anchor?.takeIf { it.area > 0 }
    val screen = regions.firstOrNull {
        button != null && it.contains(button.x + button.width/2, button.y + button.height/2)
    } ?: regions.maxBy { it.area }
    if (!action || screen.width < 600 || screen.height < 370) return screen
    val space = screen.inset(12, 12)
    val width = minOf(space.width, 420)
    val height = minOf(space.height, 620)
    val x = when {
        button == null -> if (right) space.right - width else space.x
        right -> button.x - width - 8
        else -> button.right + 8
    }.coerceIn(space.x, space.right - width)
    val level = if (button == null) space.y else when {
        x + width <= button.x || x >= button.right -> button.y
        space.bottom - button.bottom >= 250 -> button.bottom + 8
        else -> button.y - height - 8
    }
    val y = level.coerceIn(space.y, space.bottom - minOf(height, 240))
    return AreaDp(x, y, width, minOf(height, space.bottom - y))
}
