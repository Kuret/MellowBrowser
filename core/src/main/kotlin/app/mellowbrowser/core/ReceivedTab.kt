package app.mellowbrowser.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class ReceivedTab(val sender: String, val page: Page)

@Serializable
data class Inbox(val device: String, val tabs: List<ReceivedTab> = emptyList()) {
    fun add(incoming: List<ReceivedTab>): Inbox {
        val safe = (incoming.asSequence() + tabs.asSequence()).mapNotNull { item ->
            val url = Address.web(item.page.url) ?: return@mapNotNull null
            val sender = item.sender.safeName(96)
            ReceivedTab(sender, Page(url, item.page.title.safeName(240)))
        }.distinctBy { it.sender to it.page.url }.take(100).toList()
        return copy(tabs = safe)
    }

    fun encode() = Json.encodeToString(this)

    companion object {
        fun read(device: String, content: String?): Inbox {
            require(device.isNotBlank())
            val stored = content?.let { Json.decodeFromString<Inbox>(it) }
            return if (stored?.device == device) stored.add(emptyList()) else Inbox(device)
        }
    }
}

fun String.safeName(limit: Int) = filterNot {
    it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069'
}.trim().take(limit)
