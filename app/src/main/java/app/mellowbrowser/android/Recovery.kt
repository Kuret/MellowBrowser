package app.mellowbrowser.android

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import app.mellowbrowser.core.*
import org.mozilla.geckoview.WebExtension

internal const val RECOVER = "app.mellowbrowser.android.RECOVER"

internal var Context.recoveryRequested: Boolean
    get() = getSharedPreferences("launch", Context.MODE_PRIVATE).getBoolean("recovery", false)
    set(value) {
        getSharedPreferences("launch", Context.MODE_PRIVATE).edit(commit = true) { putBoolean("recovery", value) }
    }

/** The launcher shortcut can reach this screen without initializing Gecko or opening the profile. */
class RecoveryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MellowTheme {
                Box(Modifier.fillMaxSize().background(Ink).safeDrawingPadding(), Alignment.Center) {
                    Column(Modifier.widthIn(max = 440.dp).padding(20.dp)) {
                        MellowMark(72.dp)
                        OneLine("Recovery mode", color = Bright)
                        Note("Start with a blank tab and the default appearance. Mellow Browser will pause sync and disable installed extensions. Your saved tabs stay on this device.")
                        Primary("Start recovery mode") {
                            recoveryRequested = true
                            startActivity(Intent(this@RecoveryActivity, MainActivity::class.java).setAction(RECOVER))
                            finish()
                        }
                        Option("Cancel") { finish() }
                    }
                }
            }
        }
    }
}

internal fun Preferences.defaultAppearance() = copy(rightSide = true, reduceMotion = false, toolbar = emptyList(), railWidth = 260,
    wideSidebar = WideSidebar.OPEN, hideBottomToolbar = false, extensionShortcuts = null, separateEssentials = true,
    tints = emptyMap(), mod = MellowMod())

@Composable
internal fun RecoveryPane(model: BrowserModel) {
    val tab = model.pool.active
    val original = model.preserved
    var keepOff by remember { mutableStateOf(emptySet<String>()) }
    var reset by remember { mutableStateOf(false) }
    val entries = remember(original) { original?.sidebar?.items?.values.orEmpty().filter {
        it.isTab && Address.web(it.url) != null
    } }
    Column(Modifier.fillMaxSize().safeDrawingPadding().background(Ink)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Symbol(Glyph.Shield, Peach)
            OneLine("Recovery mode", Modifier.padding(start = 10.dp).weight(1f), Bright)
            if (tab != null) ActionIcon(Glyph.Close, "Close preview", onClick = model::closeRecoveryPreview)
        }
        when {
            model.recoveryBusy -> LinearProgressIndicator(Modifier.fillMaxWidth())
            tab != null -> {
                BackHandler { model.closeRecoveryPreview() }
                Note(Address.host(tab.page.url), Muted)
                if (tab.failed) Note("Couldn’t load this page.", Danger)
                else WebSurface(tab.session, tab, false)
            }
            else -> {
                LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp)) {
                    item {
                        Note("Sync is paused. Previews open without saved cookies or navigation history.")
                        if (model.recoveryFailed) {
                            Note("Couldn’t disable every extension. Previews are unavailable.", Danger)
                            Option("Retry", Glyph.Reload, click = model::enterRecovery)
                        }
                        SwitchOption("Reset appearance on exit", reset) { reset = it }
                    }
                    val disabled = model.addons.installed.filter {
                        it.metaData.disabledFlags and WebExtension.DisabledFlags.APP != 0
                    }
                    if (disabled.isNotEmpty()) item { Section("Keep disabled after recovery") }
                    items(disabled, key = { it.id }) { item ->
                        SwitchOption(item.metaData.name ?: item.id, item.id in keepOff) {
                            keepOff = if (it) keepOff + item.id else keepOff - item.id
                        }
                    }
                    if (entries.isNotEmpty()) item { Section("Preview a saved tab") }
                    items(entries, key = { it.id }) { item ->
                        val page = original!!.sidebar.page(item)
                        Option(page.label, Glyph.Globe, Address.host(page.url), enabled = !model.recoveryFailed) {
                            model.open(page.url)
                        }
                    }
                }
                Line()
                Primary("Return to previous session") { model.exitRecovery(keepOff, reset, blank = false) }
                Option("Leave recovery with a blank tab", Glyph.Plus, "Keep all tabs in the sidebar.") {
                    model.exitRecovery(keepOff, reset, blank = true)
                }
            }
        }
    }
}
