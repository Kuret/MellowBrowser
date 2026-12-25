package app.mellowbrowser.android

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import app.mellowbrowser.core.*
import kotlin.math.roundToInt

internal data class Viewport(val area: AreaDp, val openHeight: Int, val fold: Fold?, val origin: Offset) {
    val safe = fold?.regions(area)?.maxBy { it.area } ?: area

    fun drawer(right: Boolean, width: Int): AreaDp {
        val region = if (fold?.vertical == true) {
            val sides = fold.regions(area)
            (if (right) sides.last() else sides.first()).takeIf { it.width >= 180 } ?: safe
        } else safe
        val w = width.coerceIn(BrowserLayout.widths).coerceAtMost((region.width * .92f).toInt())
        return region.copy(x = if (right) region.right - w else region.x, width = w)
    }
}

internal val LocalViewport = staticCompositionLocalOf<Viewport?> { null }

@Composable
internal fun BrowserViewport(content: @Composable BoxScope.() -> Unit) {
    val activity = LocalActivity.current as MainActivity
    val hinge by produceState<FoldingFeature?>(null, activity) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
                value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull {
                    it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL
                }
            }
        }
    }
    val density = LocalDensity.current
    var offset by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { offset = it.positionInWindow() }) {
        val feature = hinge
        val fold = if (feature == null) null else with(density) {
            val rect = feature.bounds
            if (feature.orientation == FoldingFeature.Orientation.VERTICAL)
                Fold(true, (rect.left - offset.x).toDp().value.roundToInt(), (rect.right - offset.x).toDp().value.roundToInt())
            else Fold(false, (rect.top - offset.y).toDp().value.roundToInt(), (rect.bottom - offset.y).toDp().value.roundToInt())
        }
        val screen = AreaDp(0, 0, maxWidth.value.roundToInt(), maxHeight.value.roundToInt())
        val keyboard = with(density) {
            (WindowInsets.ime.getBottom(density) - WindowInsets.navigationBars.getBottom(density))
                .coerceAtLeast(0).toDp().value.roundToInt()
        }
        CompositionLocalProvider(LocalViewport provides Viewport(screen, screen.height + keyboard, fold, offset)) { content() }
    }
}

internal fun Modifier.area(box: AreaDp) =
    absoluteOffset(box.x.dp, box.y.dp).size(box.width.dp, box.height.dp)

@Composable
internal fun SafeOverlay(content: @Composable BoxScope.() -> Unit) {
    val viewport = LocalViewport.current
    val bounds = if (viewport == null || viewport.safe == viewport.area) Modifier.fillMaxSize()
        else Modifier.area(viewport.safe)
    Box(bounds, content = content)
}
