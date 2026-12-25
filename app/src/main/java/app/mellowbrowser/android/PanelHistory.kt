package app.mellowbrowser.android

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A browser command starts a new path. A child screen returns to the exact page that opened it. */
internal class PanelHistory {
    class Entry(val panel: Panel, val parent: Entry?) {
        val offsets = mutableMapOf<String, Int>()
    }

    var current by mutableStateOf<Entry?>(null)
        private set

    fun show(panel: Panel?, nested: Boolean = false) {
        current = when {
            panel == null -> null
            panel == current?.panel -> current
            else -> generateSequence(current) { it.parent }.firstOrNull { it.panel == panel }
                ?: Entry(panel, if (nested || panel is Panel.Confirm) current else null)
        }
    }

    fun back() {
        current = current?.parent
    }
}
