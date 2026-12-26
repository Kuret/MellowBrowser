package app.mellowbrowser.android

import android.os.Build
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PrivateWindow(content: @Composable () -> Unit) {
    val root = LocalView.current
    DisposableEffect(root) {
        val autofill = root.importantForAutofill
        root.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        val restoreCapture: () -> Unit = if (Build.VERSION.SDK_INT >= 30) {
            val capture = root.importantForContentCapture
            root.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            fun() { root.importantForContentCapture = capture }
        } else ({})
        onDispose {
            root.importantForAutofill = autofill
            restoreCapture()
        }
    }
    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
        InterceptPlatformTextInput(
            interceptor = remember {
                PlatformTextInputInterceptor { request, next ->
                    next.startInputMethod { info ->
                        request.createInputConnection(info).also {
                            info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        }
                    }
                }
            },
            content = content,
        )
    }
}

@Composable
internal fun PrivateBar(model: BrowserModel) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF372946)).heightIn(min = 44.dp)
        .padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(Glyph.Locked, Bright, 16.dp)
        OneLine("Private · ${model.privateCount}", Modifier.weight(1f).padding(start = 8.dp), Bright, 14.sp)
        TextButton(onClick = model::regularTabs) { OneLine("Regular tabs", color = Bright) }
        ActionIcon(Glyph.Close, "Close all private tabs", color = Bright, onClick = model::closePrivate)
    }
}

@Composable
internal fun PrivateMenu(model: BrowserModel, close: () -> Unit) {
    val tab = model.pool.active
    Sheet("Private browsing", close) {
        Note("Private tabs keep their cookies separate from regular tabs. Close all private tabs to clear those cookies. Downloads and links you share can stay on your device.", Muted)
        Option("New private tab", Glyph.Plus) { model.showFinder() }
        Option("Regular tabs", Glyph.RailRight, "Keep private tabs open") { model.regularTabs() }
        if (!model.drawer && !model.docked) Option("Show sidebar", Glyph.RailRight) {
            close()
            model.drawer = true
        }
        if (tab != null) {
            Line()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ActionIcon(Glyph.Back, "Back", enabled = tab.back, hold = { model.panel = Panel.TabHistory(tab) }) {
                    tab.session.goBack(); close()
                }
                ActionIcon(Glyph.Forward, "Forward", enabled = tab.forward) { tab.session.goForward(); close() }
                ActionIcon(if (tab.progress < 100) Glyph.Close else Glyph.Reload, if (tab.progress < 100) "Stop" else "Reload") {
                    tab.refresh(model.pool)
                    close()
                }
            }
            Option("Tab actions", Glyph.Terminal, tab.page.label) { model.panel = Panel.Actions(tab.id) }
            if (model.panes.capacity > 1 || (model.panes.view?.tabs?.size ?: 0) > 1) {
                Option("Split view", Glyph.Grid) { model.panel = Panel.Split }
            }
            Option("Reader mode", Glyph.Bookmark, enabled = !tab.failed) { model.panel = Panel.Reader(tab) }
            Option("Find in page", Glyph.Find, enabled = !tab.failed) { model.findInPage() }
            SwitchOption("Desktop site", tab.desktop, "For this private session.") { model.desktopSite(tab, it); close() }
            Option("Site settings", Glyph.Shield) { model.panel = Panel.Site }
        }
        Line()
        if (tab != null) DocumentActions(model, tab, close)
        OpenDocumentOption(model)
        Option("Downloads", Glyph.Down) { model.panel = Panel.Downloads }
        DefaultBrowserOption(model::notice)
        Option("Close all private tabs", Glyph.Trash, color = Danger) { model.closePrivate() }
    }
}
