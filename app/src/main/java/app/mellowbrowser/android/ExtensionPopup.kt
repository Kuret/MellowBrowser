package app.mellowbrowser.android

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.mellowbrowser.core.*
import kotlin.math.roundToInt

@Composable
internal fun ExtensionPopup(model: BrowserModel, popup: ExtensionPage) {
    val addons = model.addons
    val viewport = requireNotNull(LocalViewport.current)
    val d = LocalDensity.current.density
    val anchor = addons.anchors[popup.id]?.let {
        AreaDp(((it.left - viewport.origin.x) / d).roundToInt(), ((it.top - viewport.origin.y) / d).roundToInt(),
            (it.width / d).roundToInt(), (it.height / d).roundToInt())
    }
    val bounds = popupBounds(viewport.area, viewport.fold, anchor, model.prefs.rightSide, popup.action)
    val floating = bounds.width < viewport.safe.width && bounds != viewport.safe && viewport.safe.width >= 600
    val host = LocalView.current
    DisposableEffect(popup, host) {
        val previous = host.findFocus()
        onDispose {
            previous?.post {
                if (previous.isAttachedToWindow && addons.popup == null) previous.requestFocus()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(.48f))
            .clickable(interactionSource = null, indication = null, onClickLabel = "Close popup", onClick = addons::closePopup))
        Surface(Modifier.area(bounds).semantics { paneTitle = popup.title; contentDescription = "Extension popup" },
            color = Paper, shape = if (floating) SmallCorner else RectangleShape,
            shadowElevation = if (floating) 18.dp else 0.dp,
            border = if (floating) BorderStroke(1.dp, Hairline) else null) {
            Column {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    ActionIcon(Glyph.Close, "Close", onClick = addons::closePopup)
                    OneLine(popup.title, Modifier.padding(horizontal = 8.dp), Bright)
                }
                // A resize only moves this surface. Keep Gecko's view, focus and document intact.
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        PageView(context).also { view ->
                            view.bind(popup.session, null, false)
                            view.post { if (view.isAttachedToWindow) view.requestFocus() }
                        }
                    },
                    onRelease = PageView::unbind,
                )
            }
        }
    }
}
