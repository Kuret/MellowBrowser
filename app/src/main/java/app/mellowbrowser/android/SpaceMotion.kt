package app.mellowbrowser.android

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import app.mellowbrowser.core.ZenRecord
import kotlin.math.*

/** Only the visible list and one neighbor move. No browser state changes until release. */
internal class SpaceMotion(current: String, spaces: List<String>, reverse: Boolean) {
    private val index = spaces.indexOf(current)
    private val next = if (reverse) -1 else 1
    private val leftSwipe = spaces.getOrNull(index + next)
    private val rightSwipe = spaces.getOrNull(index - next)
    private var width = 0f
    private var x by mutableFloatStateOf(0f)
    var neighbor by mutableStateOf<String?>(null)
        private set
    var release by mutableStateOf<Release?>(null)
        private set

    data class Release(val destination: String?)

    fun drag(distance: Float, span: Float) {
        if (span <= 0f || release != null) return
        width = span
        neighbor = when {
            distance < 0f -> leftSwipe
            distance > 0f -> rightSwipe
            else -> null
        }
        val bounded = distance.coerceIn(-span, span)
        x = if (neighbor == null) bounded * .16f else bounded
    }

    fun offset(incoming: Boolean) = (if (!incoming) x else x + if (x < 0) width else -width).roundToInt()

    fun finish(velocity: Float, density: Float) {
        val fling = abs(velocity) >= 650f * density
        val commit = if (fling) velocity * x > 0 && abs(x) > 18f * density
            else abs(x) >= min(width * .29f, 64f * density)
        release = Release(neighbor.takeIf { commit })
    }

    fun cancel() {
        if (release == null && x != 0f) release = Release(null)
    }

    suspend fun settle(snap: Boolean, commit: Boolean) {
        val end = if (commit) sign(x) * width else 0f
        if (!snap && end != x) {
            val duration = (110 + 105 * (abs(end - x) / width)).roundToInt()
            animate(x, end, animationSpec = tween(duration, easing = FastOutSlowInEasing)) { value, _ -> x = value }
        }
        x = 0f
        release = null
        neighbor = null
    }
}

@Composable
internal fun rememberSpaceMotion(
    current: String, spaces: List<ZenRecord>, reverse: Boolean, reduceMotion: Boolean,
    locked: (String) -> Boolean, select: (String) -> Unit,
): SpaceMotion {
    val order = remember(spaces) { spaces.map { it.id } }
    val motion = remember(current, order, reverse) { SpaceMotion(current, order, reverse) }
    val choose by rememberUpdatedState(select)
    val release = motion.release
    LaunchedEffect(motion, release) {
        if (release == null) return@LaunchedEffect
        val target = release.destination
        motion.settle(reduceMotion, target != null && !locked(target))
        if (target != null) choose(target)
    }
    return motion
}

internal fun Modifier.spaceOffset(motion: SpaceMotion?, incoming: Boolean = false) =
    if (motion == null) this else absoluteOffset { IntOffset(motion.offset(incoming), 0) }
