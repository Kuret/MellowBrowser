package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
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
        for (item in addons.installed) {
            val meta = item.metaData
            val name = meta.name ?: item.id
            val button = addons.buttons[item.id]
            Option(name, hint = meta.version, enabled = !addons.busy,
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
                ActionIcon(Glyph.Reload, "Update $name", enabled = !addons.busy) { addons.update(item) }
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

@Composable
internal fun PermissionSheet(prompt: ExtensionPrompt) {
    Sheet(prompt.name, { prompt.answer(false) }) {
        Note("Allow this extension to use the following permissions?")
        for (permission in prompt.permissions) Note(permission, Muted)
        Primary("Allow") { prompt.answer(true) }
        Option("Cancel") { prompt.answer(false) }
    }
}
