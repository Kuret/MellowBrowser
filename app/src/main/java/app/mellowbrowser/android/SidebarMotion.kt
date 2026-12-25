package app.mellowbrowser.android

import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Keep an in-progress gesture local. Only a completed swipe changes the browser model. */
internal class SidebarMotion {
    var fraction by mutableStateOf<Float?>(null)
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

internal fun Modifier.sidebarEdge(
    motion: SidebarMotion, model: BrowserModel, closing: Boolean, width: Float,
) = pointerInput(motion, closing, width, model.prefs.rightSide, model.prefs.controls.edge) {
    if (!model.prefs.controls.edge) return@pointerInput
    val right = model.prefs.rightSide
    val direction = if (right == closing) 1f else -1f
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (model.drawer != closing || width <= 0f) return@awaitEachGesture
        val edge = if (direction > 0) down.position.x else size.width - down.position.x
        // Only the inside gutter closes a drawer. Swiping across a row switches spaces.
        if (edge >= (if (closing) 8.dp else 36.dp).roundToPx()) return@awaitEachGesture
        var claimed = false
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed || model.drawer != closing) break
                val delta = change.position - down.position
                val travel = delta.x * direction
                val duration = change.uptimeMillis - down.uptimeMillis
                if (!claimed) {
                    if (duration >= viewConfiguration.longPressTimeoutMillis || !change.pressed ||
                        abs(delta.y) > viewConfiguration.touchSlop || travel < -viewConfiguration.touchSlop) break
                    if (travel < viewConfiguration.touchSlop) continue
                    claimed = true
                }
                change.consume()
                val distance = (travel / width).coerceIn(0f, 1f)
                motion.fraction = if (closing) 1f - distance else distance
                if (!change.pressed) {
                    if (distance > .35f || (travel > 42.dp.toPx() && duration < 320)) model.drawer = !closing
                    break
                }
            }
        } finally {
            if (claimed) motion.fraction = null
        }
    }
}

/** Tab selection belongs to a space. Keep the viewport, too, without retaining UI objects. */
internal class SidebarPositions {
    data class Saved(val index: Int, val offset: Int, val active: String?)
    val saved = mutableMapOf<String, Saved>()
}
