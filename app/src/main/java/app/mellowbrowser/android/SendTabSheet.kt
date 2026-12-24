package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*

internal fun BrowserModel.canSendTab(id: String) = !privateMode && !recovering && sync.canDeliver &&
    id !in profile.temporaryTabs && sidebar.items[id]?.let { it.isTab && Address.web(sidebar.page(it).url) != null } == true

@Composable
internal fun SendTabSheet(delivery: TabDelivery, page: Page, close: () -> Unit) {
    LaunchedEffect(delivery, page) { delivery.listDevices() }
    Sheet("Send tab to device", close) {
        Note(page.label, Bright)
        Note(page.url, Muted)
        Line()
        val sent = delivery.sent
        when {
            sent != null -> {
                Note("Sent to ${sent.name}. Offline devices can receive the tab when they reconnect.")
                Primary("Done", onClick = close)
            }
            delivery.busy -> LinearProgressIndicator(Modifier.fillMaxWidth())
            delivery.failed -> {
                Note("Couldn’t confirm delivery. Check your connection and the other device before trying again.", Danger)
                Option("Refresh devices", Glyph.Reload) { delivery.listDevices() }
            }
            delivery.targets.isEmpty() -> {
                Note("No other devices can receive tabs. Sign in to the same Mozilla account on another device.", Muted)
                Option("Refresh devices", Glyph.Reload) { delivery.listDevices() }
            }
            else -> {
                Note("Choose a device to send this title and address.", Muted)
                for (target in delivery.targets) {
                    Option(target.name, Glyph.Terminal) { delivery.send(target, page) }
                }
            }
        }
    }
}

@Composable
internal fun ReceivedTabsSheet(delivery: TabDelivery, open: (String) -> Unit, close: () -> Unit) {
    LaunchedEffect(delivery) { delivery.refresh() }
    Sheet("Received tabs", close, scroll = false) {
        Option("Check for tabs", Glyph.Reload, "Mellow also checks during sync while you browse.", enabled = !delivery.busy) {
            delivery.refresh()
        }
        if (delivery.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (delivery.failed) Note("Couldn’t update received tabs. Try again when you’re online.", Danger)
        if (!delivery.busy && delivery.received.isEmpty()) Note("Tabs sent to this device will appear here.", Muted)
        LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
            items(delivery.received) { item ->
                val sender = item.sender.ifBlank { "Other device" }
                Option(item.page.label, Glyph.Globe, "${Address.host(item.page.url)} · $sender", trailing = {
                    ActionIcon(Glyph.Close, "Dismiss received tab", enabled = !delivery.busy) { delivery.remove(item) }
                }) { open(item.page.url) }
            }
        }
    }
}
