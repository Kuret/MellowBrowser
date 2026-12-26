package app.mellowbrowser.android

import androidx.compose.runtime.*
import app.mellowbrowser.core.*
import kotlinx.coroutines.*
import mozilla.appservices.fxaclient.*

internal data class Recipient(val id: String, val name: String)

internal fun recipients(devices: List<Device>) = devices
    .filter { !it.isCurrentDevice && it.id.isNotBlank() && DeviceCapability.SEND_TAB in it.capabilities }
    .distinctBy { it.id }.sortedByDescending { it.lastAccessTime }.take(50)
    .map { Recipient(it.id, it.displayName.safeName(96).ifBlank { "Other device" }) }

internal fun receivedTabs(commands: List<IncomingDeviceCommand>) = commands.asReversed()
    .filterIsInstance<IncomingDeviceCommand.TabReceived>().flatMap { command ->
        val sender = command.sender?.displayName.orEmpty()
        command.payload.entries.filterNot { it.isPrivate }.map { ReceivedTab(sender, Page(it.url, it.title)) }
    }

internal interface TabTransport {
    fun recipients(): List<Recipient>
    fun inbox(): Inbox
    fun poll(): Inbox
    fun remove(item: ReceivedTab): Inbox
    fun send(target: Recipient, page: Page)
}

/** Account I/O stays on its worker. Commands never open a page or enter the sidebar automatically. */
internal class TabDelivery(
    private val account: TabTransport,
    private val scope: CoroutineScope,
    private val available: () -> Boolean,
) {
    var targets by mutableStateOf<List<Recipient>>(emptyList())
        private set
    var received by mutableStateOf<List<ReceivedTab>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var sent by mutableStateOf<Recipient?>(null)
        private set
    private var generation = 0
    private var listing = false
    private var job: Job? = null
    private var nextPoll = 0L

    private fun start(owner: CoroutineScope = scope, request: suspend () -> Unit) {
        if (!available() || busy) return
        busy = true
        failed = false
        val ticket = generation
        job = owner.launch {
            try { request() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (ticket == generation) failed = true }
            finally {
                if (ticket == generation) {
                    busy = false
                    if (listing) { listing = false; listDevices() }
                }
            }
        }
    }

    fun listDevices() {
        sent = null
        targets = emptyList()
        if (busy) { listing = true; return }
        val ticket = generation
        start {
            val result = withContext(Dispatchers.IO) { account.recipients() }
            if (ticket == generation && available()) targets = result
        }
    }

    fun refresh(automatic: Boolean = false, owner: CoroutineScope = scope) {
        if (busy || !available()) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (automatic && now < nextPoll) return
        nextPoll = now + 300_000L
        val ticket = generation
        start(owner) {
            val local = withContext(Dispatchers.IO) { account.inbox() }
            if (ticket != generation || !available()) return@start
            received = local.tabs
            val remote = withContext(Dispatchers.IO) { account.poll() }
            if (ticket == generation && available()) received = remote.tabs
        }
    }

    fun send(target: Recipient, page: Page) {
        if (target !in targets || sent != null || Address.web(page.url) == null) return
        val ticket = generation
        start {
            withContext(Dispatchers.IO) { account.send(target, page) }
            if (ticket == generation && available()) sent = target
        }
    }

    fun remove(item: ReceivedTab) {
        if (item !in received) return
        val ticket = generation
        start {
            val result = withContext(Dispatchers.IO) { account.remove(item) }
            if (ticket == generation) received = result.tabs
        }
    }

    fun reset() {
        generation++
        job?.cancel()
        nextPoll = 0L
        listing = false
        targets = emptyList()
        received = emptyList()
        failed = false
        busy = false
        sent = null
    }
}
