package app.mellowbrowser.android

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** The side of a temporary drawer is independent of the preferred side for buttons and docked mode. */
internal class SidebarMotion(initialRight: Boolean) {
    var right by mutableStateOf(initialRight)
    var fraction by mutableStateOf<Float?>(null)
        private set
    private var system = false

    fun preview(fromRight: Boolean, progress: Float, predictive: Boolean = false) {
        if (system && !predictive) return
        system = predictive
        right = fromRight
        fraction = progress.coerceIn(0f, 1f)
    }

    fun clear(predictive: Boolean = false) {
        if (system != predictive) return
        fraction = null
        system = false
    }
}

@Composable
internal fun SidebarMotion.openFraction(open: Boolean, reduceMotion: Boolean): Float {
    val progress = fraction
    val target = progress ?: if (open) 1f else 0f
    if (reduceMotion) return target
    return animateFloatAsState(
        targetValue = target,
        animationSpec = if (progress != null) snap() else tween(195, easing = FastOutSlowInEasing),
        label = "Sidebar",
    ).value
}

internal fun BrowserModel.acceptsSidebarEdge(right: Boolean) =
    if (drawer) prefs.controls.edge else prefs.controls.acceptsEdge(right) && (!docked || right != prefs.rightSide)

internal fun BrowserModel.commitSidebarEdge(right: Boolean) {
    if (!acceptsSidebarEdge(right)) return
    when {
        drawer -> pool.active?.takeIf { it.back }?.session?.goBack()
        docked -> configure(prefs.copy(rightSide = right))
        else -> openDrawer(right)
    }
}

internal fun Modifier.sidebarEdge(
    motion: SidebarMotion, model: BrowserModel, leftWidth: Float, rightWidth: Float, closingRight: Boolean? = null,
) = pointerInput(motion, leftWidth, rightWidth, closingRight, model.prefs.controls.edge, model.prefs.controls.edgeSide) {
    if (!model.prefs.controls.edge) return@pointerInput
    val closing = closingRight != null
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val drawerSide = model.drawerOnRight
        if (closing && closingRight != drawerSide) return@awaitEachGesture
        val navigating = !closing && drawerSide != null
        val right = closingRight ?: (down.position.x > size.width / 2f)
        if (!closing && !model.acceptsSidebarEdge(right)) return@awaitEachGesture
        val width = if (right) rightWidth else leftWidth
        val direction = if (right == closing) 1f else -1f
        val edge = if (direction > 0) down.position.x else size.width - down.position.x
        // Use the same screen edge for opening and Back. Only the inside gutter closes a drawer.
        if (width <= 0f || edge >= (if (closing) 8.dp else 36.dp).roundToPx()) return@awaitEachGesture
        var claimed = false
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed || model.drawerOnRight != drawerSide) break
                val delta = change.position - down.position
                val travel = delta.x * direction
                val duration = change.uptimeMillis - down.uptimeMillis
                if (!claimed) {
                    if (duration >= viewConfiguration.longPressTimeoutMillis ||
                        travel < -viewConfiguration.touchSlop ||
                        abs(delta.y) >= viewConfiguration.touchSlop && abs(delta.y) >= travel) break
                    // A fast flick can cross the threshold on UP. Claim it before a button sees a tap.
                    if (travel < viewConfiguration.touchSlop || travel < 1.4f * abs(delta.y)) {
                        if (!change.pressed) break
                        continue
                    }
                    claimed = true
                }
                change.consume()
                val distance = (travel / width).coerceIn(0f, 1f)
                if (!navigating) motion.preview(right, if (closing) 1f - distance else distance)
                if (!change.pressed) {
                    if (distance > .35f || (travel > 42.dp.toPx() && duration < 320)) {
                        if (closing) model.drawer = false else model.commitSidebarEdge(right)
                    }
                    break
                }
            }
        } finally {
            if (claimed && !navigating) motion.clear()
        }
    }
}

/** Tab selection belongs to a space. Keep the viewport, too, without retaining UI objects. */
internal class SidebarPositions {
    data class Saved(val index: Int, val offset: Int, val active: String?)
    val saved = mutableMapOf<String, Saved>()
}
