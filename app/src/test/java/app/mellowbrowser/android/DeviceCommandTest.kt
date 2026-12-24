package app.mellowbrowser.android

import app.mellowbrowser.core.*
import mozilla.appservices.fxaclient.*
import mozilla.appservices.sync15.DeviceType
import org.junit.*
import org.junit.Assert.*

class DeviceCommandTest {
    private fun device(id: String, local: Boolean = false, enabled: Boolean = true) = Device(
        id, "Desktop $id", DeviceType.DESKTOP, if (enabled) listOf(DeviceCapability.SEND_TAB) else emptyList(),
        null, false, local, 200L)

    @Test fun listOnlyOtherDevicesThatCanReceiveTabs() {
        val targets = recipients(listOf(device("a", local = true), device("b"), device("c", enabled = false), device("b")))
        assertEquals(listOf(Recipient("b", "Desktop b")), targets)
    }

    @Test fun privateCommandsAndNonWebPagesDoNotReachTheInbox() {
        val payload = SendTabPayload(listOf(TabHistoryEntry("Public", "https://news.example/", false),
            TabHistoryEntry("Private", "https://private.example/", true),
            TabHistoryEntry("Invalid", "data:text/html,Hello", false)), "flow", "stream")
        val incoming = receivedTabs(listOf(IncomingDeviceCommand.TabReceived(device("b"), payload)))
        val inbox = Inbox("local").add(incoming)
        assertEquals(listOf(ReceivedTab("Desktop b", Page("https://news.example/", "Public"))), inbox.tabs)
    }
}
