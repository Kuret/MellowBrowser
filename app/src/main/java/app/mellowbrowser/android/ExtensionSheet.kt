package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import app.mellowbrowser.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ExtensionSheet(model: BrowserModel, close: () -> Unit) {
    val addons = model.addons
    val catalog = model.catalog
    var slug by remember { mutableStateOf("") }
    Sheet("Extensions", close) {
        if (addons.busy || catalog.busy) LinearProgressIndicator()
        if (catalog.error) Note("Couldn’t find this Android extension on Mozilla Add-ons.", Danger)
        fun review(input: String) {
            catalog.lookup(input) { if (model.panel == Panel.Extensions) model.panel = Panel.AddonDetails(it, catalog = false) }
        }
        if (addons.error) Note("Couldn’t complete that change. Check your connection and the extension’s Android compatibility.", Danger)
        val updates = model.addonUpdates
        SwitchOption("Automatic extension updates", updates.automatic,
            "Check enabled extensions daily while you use Mellow. Mellow asks before granting new permissions.") {
            updates.configure(it)
        }
        if (updates.running) Note("Checking for extension updates…", Muted)
        else if (updates.checked > 0) Note("Last checked · " +
            java.text.DateFormat.getDateTimeInstance().format(java.util.Date(updates.checked)), Muted)
        if (addons.actions().isNotEmpty()) Option("Sidebar shortcuts", Glyph.Grid) { model.panel = Panel.Shortcuts }
        for (item in addons.installed) {
            val meta = item.metaData
            val name = meta.name ?: item.id
            val button = addons.buttons[item.id]
            val hint = if (item.id in addons.postponed) "${meta.version} · Updates when the extension reloads" else meta.version
            Option(name, hint = hint, enabled = !addons.busy,
                leading = { ExtensionMark(item) }, trailing = {
                    Switch(meta.enabled, onCheckedChange = null, enabled = !addons.busy)
                }) { addons.setEnabled(item, !meta.enabled) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (meta.enabled && button != null) {
                    ActionIcon(Glyph.Out, "Open $name") { model.dismiss(); button.click() }
                }
                if (meta.enabled && !meta.optionsPageUrl.isNullOrBlank()) {
                    ActionIcon(Glyph.Settings, "$name settings") { model.dismiss(); addons.onOpenOptionsPage(item) }
                }
                ActionIcon(Glyph.Reload, "Update $name", enabled = !addons.busy && item.id !in addons.postponed) { addons.update(item) }
                ActionIcon(Glyph.Trash, "Remove $name", enabled = !addons.busy, color = Danger) {
                    model.panel = Panel.Confirm("Remove $name and its local data?", "Remove") {
                        addons.remove(item)
                        model.panel = Panel.Extensions
                    }
                }
            }
            Line()
        }
        if (addons.installed.none { it.id == "uBlock0@raymondhill.net" }) {
            Option("Install uBlock Origin", Glyph.Shield, "Optional ad and tracker blocking", enabled = !addons.busy) {
                review("ublock-origin")
            }
            Line()
        }
        Option("Browse Android extensions", Glyph.Grid, "Search Mozilla Add-ons and review permissions.") {
            model.panel = Panel.Catalog
        }
        Entry("Mozilla Add-ons link or short name", slug, limit = 512) { slug = it }
        Primary("Review extension", enabled = !addons.busy && !catalog.busy && slug.isNotBlank()) { review(slug) }
    }
}

internal fun Addons.actions() = installed.filter { it.metaData.enabled && it.id in buttons }.associateBy { it.id }

@Composable
internal fun ShortcutSheet(model: BrowserModel) {
    val actions = model.addons.actions()
    val available = actions.keys.toList()
    val prefs = model.prefs
    val shown = prefs.shortcutOrder(available)
    Sheet("Sidebar shortcuts", { model.panel = Panel.Extensions }) {
        Note("Hidden extensions still run. You can open them from Extensions.", Muted)
        for ((i, id) in (shown + (available - shown.toSet())).withIndex()) {
            val item = actions.getValue(id)
            val name = item.metaData.name ?: id
            val show = id in shown
            Option(name, leading = { ExtensionMark(item) }, trailing = {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    if (show) {
                        ActionIcon(Glyph.Up, "Move $name earlier", enabled = i > 0) {
                            model.configure(prefs.moveShortcut(available, id, -1))
                        }
                        ActionIcon(Glyph.Down, "Move $name later", enabled = i < shown.lastIndex) {
                            model.configure(prefs.moveShortcut(available, id, 1))
                        }
                    }
                    Switch(show, onCheckedChange = null)
                }
            }) { model.configure(prefs.shortcut(available, id, !show)) }
        }
        Option("Show all in the default order", Glyph.Reload, enabled = prefs.extensionShortcuts != null) {
            model.configure(prefs.copy(extensionShortcuts = null))
        }
    }
}

@Composable
internal fun PermissionSheet(prompt: ExtensionPrompt) {
    Sheet(prompt.name, { prompt.answer(false) }) {
        Note(if (prompt.update) "Allow this update to use the additional permissions below?"
            else "Allow this extension to use the following permissions?")
        for (permission in prompt.permissions) Note(permission, Muted)
        Primary("Allow") { prompt.answer(true) }
        Option("Cancel") { prompt.answer(false) }
    }
}
