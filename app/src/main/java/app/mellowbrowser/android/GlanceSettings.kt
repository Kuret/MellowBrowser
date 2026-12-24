package app.mellowbrowser.android

import androidx.compose.runtime.Composable
import app.mellowbrowser.core.*

@Composable
internal fun GlanceSettings(model: BrowserModel, close: () -> Unit) {
    val prefs = model.prefs
    val value = prefs.glance
    fun save(next: GlanceOptions) { model.configure(model.prefs.copy(glance = next)) }
    Sheet("Glance controls", close) {
        SwitchOption("Links from other apps", prefs.glanceFirst, "Preview incoming links unless a rule matches.") {
            model.configure(model.prefs.copy(glanceFirst = it))
        }
        SwitchOption("Links to other sites", value.crossSite, "Preview links you tap on a page. Saved link rules take priority.") {
            save(value.copy(crossSite = it))
        }
        Section("Dismiss")
        SwitchOption("Tap outside the preview", value.tapOutside) { save(value.copy(tapOutside = it)) }
        SwitchOption("Swipe down on the title", value.swipeDown) { save(value.copy(swipeDown = it)) }
        SwitchOption("Return to the previous app", value.returnToSource, "When you close the last preview opened from another app.") {
            save(value.copy(returnToSource = it))
        }
        Section("Quick action")
        for ((action, title) in listOf(GlanceAction.TAB to "Open a new tab", GlanceAction.BACKGROUND to "Open in the background",
            GlanceAction.PIN to "Pin to this space")) {
            ChoiceLine(title, action == value.action) { save(value.copy(action = action)) }
        }
        Note("Keeping a preview reloads the page. Cookies from Glance stay in the preview.", Muted)
    }
}
