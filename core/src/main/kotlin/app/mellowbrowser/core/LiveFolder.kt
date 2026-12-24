package app.mellowbrowser.core

import java.io.StringReader
import java.net.URI
import java.net.URLEncoder
import javax.xml.parsers.SAXParserFactory
import kotlinx.serialization.json.*
import org.xml.sax.*
import org.xml.sax.helpers.DefaultHandler

/** Sync only carries config. Entries belong to a local view, never to the folder's children. */
sealed class LiveSource(open val url: String) {
    data class Feed(override val url: String) : LiveSource(url)
    data class GitHub(override val url: String) : LiveSource(url)
}

private val repository = Regex("[a-zA-Z0-9][a-zA-Z0-9.-]{0,80}/[a-zA-Z0-9_.-]{1,100}")

fun ZenRecord.liveSource(): LiveSource? {
    if (kind != "folder") return null
    val config = data["live"] as? JsonObject ?: return null
    val state = config["state"] as? JsonObject ?: return null
    return when (config.text("type")) {
        "rss" -> {
            val url = Address.web(state.text("url") ?: return null) ?: return null
            val domain = Address.domain(url) ?: return null
            if (!url.startsWith("https://", true) || domain == "localhost" || domain.endsWith(".localhost")) return null
            LiveSource.Feed(url)
        }
        "github" -> {
            val pulls = when (state.text("type")) {
                "pull-requests" -> true
                "issues" -> false
                else -> return null
            }
            val options = state["options"] as? JsonObject ?: JsonObject(emptyMap())
            val selectors = buildList {
                if (options.flag("authorMe")) add("author:@me")
                if (options["assignedMe"] != JsonPrimitive(false)) add("assignee:@me")
                if (options.flag("reviewRequested") && pulls) add("user-review-requested:@me")
            }
            if (selectors.isEmpty()) return null
            val excluded = options["repoExcludes"].strings()
            if (excluded.size > 50 || !excluded.all(repository::matches)) return null
            val query = buildList {
                add(if (pulls) "is:pr" else "is:issue")
                add("is:open archived:false sort:updated-desc")
                if (pulls && options["includeDrafts"] == JsonPrimitive(false)) add("draft:false")
                addAll(excluded.map { "-repo:$it" })
                add(selectors.joinToString(" OR ", "(", ")"))
            }.joinToString(" ")
            val path = if (pulls) "pulls" else "issues"
            val link = "https://github.com/$path?q=" + URLEncoder.encode(query, "UTF-8")
            Address.web(link)?.let(LiveSource::GitHub)
        }
        else -> null
    }
}

object FeedReader {
    const val LIMIT = 1024 * 1024

    /** Decode once as UTF-8 before parsing so an encoding declaration cannot bypass the DTD check. */
    fun read(source: String, bytes: ByteArray): List<Page> {
        require(bytes.size in 1..LIMIT)
        val feed = URI(requireNotNull(Address.web(source)))
        val xml = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml && '\u0000' !in xml)
        val parser = SAXParserFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
        }.newSAXParser().xmlReader
        val links = linkedMapOf<String, Page>()
        var depth = 0
        var root = ""
        var item = -1
        var field = ""
        var title = ""
        var url = ""
        val text = StringBuilder()
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
                throw SAXException("External entity")
            override fun startElement(uri: String, name: String, qualified: String, attributes: Attributes) {
                val element = name.lowercase()
                require(++depth <= 48)
                if (depth == 1) {
                    root = element
                    require(root in listOf("rss", "rdf", "feed"))
                }
                if (item < 0 && (element == "entry" && root == "feed" || element == "item" && root != "feed")) {
                    item = depth
                    title = ""
                    url = ""
                } else if (item >= 0 && depth == item + 1) {
                    field = element
                    text.clear()
                    if (field == "link" && attributes.getValue("rel") in listOf(null, "alternate") && url.isBlank()) {
                        url = attributes.getValue("href").orEmpty().trim()
                    }
                }
            }

            override fun characters(chars: CharArray, start: Int, length: Int) {
                if ((field == "title" || field == "link") && text.length < 8192) {
                    text.append(chars, start, minOf(length, 8192 - text.length))
                }
            }

            override fun endElement(uri: String, name: String, qualified: String) {
                if (item >= 0 && depth == item + 1) {
                    if (field == "title") title = text.toString().trim().take(240)
                    if (field == "link" && url.isBlank()) url = text.toString().trim()
                    field = ""
                }
                if (depth == item) {
                    val destination = url.takeIf { it.isNotBlank() && it.length < 8192 }
                        ?.let { runCatching { Address.web(feed.resolve(it).toString()) }.getOrNull() }
                    if (destination != null && links.size < 100) {
                        links.putIfAbsent(destination, Page(destination, title))
                    }
                    item = -1
                }
                --depth
            }
        }
        parser.contentHandler = handler
        parser.errorHandler = handler
        parser.entityResolver = handler
        parser.parse(InputSource(StringReader(xml)))
        return links.values.toList()
    }
}
