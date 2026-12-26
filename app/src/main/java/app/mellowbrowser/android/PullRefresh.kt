package app.mellowbrowser.android

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** One drag, scoped to a single page. Gecko may answer after the finger has moved or lifted. */
internal class PagePull(
    val document: Any, private val slop: Float, private val threshold: Float, private val longPressMs: Long,
) {
    private class Drag(val x: Float, val y: Float) {
        var allowed = false
        var moved = false
        var progress = 0f
    }

    private var drag: Drag? = null
    var fraction by mutableFloatStateOf(0f)
        private set

    fun begin(x: Float, y: Float): (Boolean) -> Unit {
        cancel()
        val start = Drag(x, y)
        drag = start
        return decide@{ allowed ->
            if (drag !== start) return@decide
            if (!allowed) return@decide cancel()
            start.allowed = true
            fraction = start.progress
        }
    }

    fun move(x: Float, y: Float, elapsedMs: Long) {
        val start = drag ?: return
        val down = y - start.y
        val across = abs(x - start.x)
        if (!start.moved) {
            if (elapsedMs >= longPressMs) return cancel()
            if (maxOf(abs(down), across) <= slop) return
            start.moved = true
        }
        // A scroll towards the top or a sideways swipe can never turn into a reload.
        if (down < 0f || across > maxOf(slop, down * .8f)) return cancel()
        start.progress = ((down - slop) / threshold).coerceIn(0f, 1.3f)
        if (start.allowed) fraction = start.progress
    }

    fun release(): Boolean = (fraction >= 1f).also { cancel() }

    fun cancel() {
        drag = null
        fraction = 0f
    }
}

@Composable
internal fun RefreshablePage(
    model: BrowserModel, tab: LiveTab, autofill: Boolean, error: @Composable BoxScope.(retry: () -> Unit) -> Unit,
) {
    val config = LocalViewConfiguration.current
    val threshold = with(LocalDensity.current) { 112.dp.toPx() }
    val document = tab.document
    val pull = remember(document, config, threshold) {
        PagePull(document, config.touchSlop, threshold, config.longPressTimeoutMillis)
    }
    val retry = { if (tab.failed && tab.document === document) model.pool.retry(tab) }
    val touch = if (tab.failed) Modifier.retryPull(pull, retry) else Modifier
    Box(Modifier.fillMaxSize().clipToBounds().then(touch)) {
        if (tab.failed) error(retry) else WebSurface(tab.session, tab, autofill, pull)
        PullIndicator(pull, model.prefs.reduceMotion)
    }
}

// The error screen replaces GeckoView. Follow the same gesture without intercepting Try again.
private fun Modifier.retryPull(pull: PagePull, retry: () -> Unit) = pointerInput(pull) {
    awaitEachGesture {
        val down = awaitFirstDown()
        if (down.type != PointerType.Touch) return@awaitEachGesture
        pull.begin(down.position.x, down.position.y)(true)
        try {
            while (true) {
                val touch = awaitPointerEvent().changes.singleOrNull() ?: break
                if (touch.id != down.id || touch.isConsumed) break
                pull.move(touch.position.x, touch.position.y, touch.uptimeMillis - down.uptimeMillis)
                if (!touch.pressed) {
                    if (pull.release()) retry()
                    break
                }
            }
        } finally {
            pull.cancel()
        }
    }
}

@Composable
private fun BoxScope.PullIndicator(pull: PagePull, reduceMotion: Boolean) {
    val fraction = pull.fraction
    val shown by animateFloatAsState(fraction,
        if (reduceMotion || fraction > 0f) snap() else tween(150), label = "Refresh indicator")
    if (shown <= 0f) return
    val ready = fraction >= 1f
    val accent = LocalAppearance.current.accent
    Box(Modifier.align(Alignment.TopCenter).graphicsLayer {
        translationY = (if (reduceMotion) 12f else -40f + 64f * shown).dp.toPx()
        alpha = (shown * 2f).coerceAtMost(1f)
    }.size(40.dp).shadow(5.dp, CircleShape)
        .background(Paper, CircleShape).border(1.dp, if (ready) accent else Hairline, CircleShape),
        contentAlignment = Alignment.Center) {
        Box(Modifier.rotate(if (reduceMotion) 0f else 180f * (shown.coerceAtMost(1f) - 1f))) {
            Symbol(Glyph.Reload, if (ready) accent else Soft, 22.dp,
                if (ready) "Release to refresh" else "Pull to refresh")
        }
    }
}
