package app.mellowbrowser.android

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.mellowbrowser.core.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class TabDeliveryTest {
    @get:Rule val ui = createComposeRule()
    private val page = Page("https://news.example/space", "Reading list")
    private val desktop = Recipient("other", "Studio browser")
    private val agent = object : TabTransport {
        var delivered: Pair<Recipient, Page>? = null
        var online = true
        var inbox = Inbox("local", listOf(ReceivedTab(desktop.name, page)))
        override fun recipients() = listOf(desktop)
        override fun inbox() = inbox
        override fun poll(): Inbox = if (online) inbox else throw IOException()
        override fun remove(item: ReceivedTab) = inbox.copy(tabs = inbox.tabs - item).also { inbox = it }
        override fun send(target: Recipient, page: Page) {
            if (!online) throw IOException()
            delivered = target to page
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var allowed = true
    private val transfer = TabDelivery(agent, scope) { allowed }

    @After fun stop() { scope.cancel() }

    @Test fun anOfflineAttemptIsNeverResentAutomatically() {
        agent.online = false
        ui.setContent { SendTabSheet(transfer, page) {} }
        ui.waitUntil(5000) { !transfer.busy && transfer.targets.isNotEmpty() }
        ui.onNodeWithText(desktop.name).performClick()
        ui.waitUntil(5000) { transfer.failed }
        assertNull(agent.delivered)
        agent.online = true
        ui.onNodeWithText("Refresh devices").performClick()
        ui.waitUntil(5000) { !transfer.busy }
        assertNull(agent.delivered)
        ui.onNodeWithText(desktop.name).performClick()
        ui.waitUntil(5000) { transfer.sent != null }
        assertEquals(desktop to page, agent.delivered)
        ui.runOnIdle {
            transfer.reset()
            allowed = false
            agent.delivered = null
            transfer.send(desktop, page)
            assertFalse(transfer.busy)
            assertNull(agent.delivered)
        }
    }

    @Test fun offlineInboxDoesNotOpenAnyTabsBeforeAUserAction() {
        agent.online = false
        var opened: String? = null
        ui.setContent { ReceivedTabsSheet(transfer, { opened = it }) {} }
        ui.waitUntil(5000) { !transfer.busy && transfer.failed }
        assertNull(opened)
        ui.onNodeWithText(page.title).performClick()
        assertEquals(page.url, opened)
        ui.onNodeWithContentDescription("Dismiss received tab").performClick()
        ui.waitUntil(5000) { !transfer.busy && transfer.received.isEmpty() }
        assertTrue(agent.inbox.tabs.isEmpty())
    }
}
