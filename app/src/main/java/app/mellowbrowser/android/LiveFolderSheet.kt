package app.mellowbrowser.android

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.mellowbrowser.core.*
import java.net.InetAddress
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*

/** Only fetch after a user action. No Gecko cookies, account tokens or cross-origin redirects. */
internal fun readFeed(source: LiveSource.Feed): List<Page> {
    var url = URI(source.url)
    require(url.scheme.equals("https", true) && url.userInfo == null)
    val origin = requireNotNull(Address.origin(source.url))
    require(url.host.contains('.') && !url.host.endsWith(".local"))
    require(InetAddress.getAllByName(url.host).all {
        !it.isAnyLocalAddress && !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isSiteLocalAddress &&
            !it.isMulticastAddress && !(it.address.size == 16 && (it.address[0].toInt() and 0xfe) == 0xfc)
    })
    repeat(4) {
        val connection = url.toURL().openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.useCaches = false
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
            when (connection.responseCode) {
                301, 302, 303, 307, 308 -> {
                    url = url.resolve(requireNotNull(connection.getHeaderField("Location")))
                    require(Address.origin(url.toString()) == origin && url.userInfo == null)
                }
                200 -> {
                    val bytes = connection.inputStream.use { it.limited(FeedReader.LIMIT) }
                    return FeedReader.read(url.toString(), bytes)
                }
                else -> error("Feed unavailable")
            }
        } finally { connection.disconnect() }
    }
    error("Too many redirects")
}

/** The most recent entries can be reopened offline while this profile is in memory. */
internal class FeedCache(private val load: (LiveSource.Feed) -> List<Page> = ::readFeed) {
    private val cache = mutableStateMapOf<String, Pair<LiveSource.Feed, List<Page>>>()
    fun entries(id: String, source: LiveSource.Feed) = cache[id]?.takeIf { it.first == source }?.second
    suspend fun refresh(id: String, source: LiveSource.Feed) {
        val items = withContext(Dispatchers.IO) { load(source) }
        if (cache.size >= 12 && id !in cache) cache.remove(cache.keys.first())
        cache[id] = source to items
    }
    fun clear() = cache.clear()
}

@Composable
internal fun LiveFolderSheet(model: BrowserModel, id: String, close: () -> Unit, feeds: FeedCache = model.feeds) {
    val folder = model.sidebar.items[id]
    if (folder == null || !folder.live || model.privateMode || model.recovering || folder.space != model.sidebar.current) {
        LaunchedEffect(id) { close() }
        return
    }
    val source = remember(folder) { folder.liveSource() }
    Sheet(folder.label, close, scroll = false) {
        when (source) {
            null -> Note("Open this Live Folder in desktop Zen. Mellow can’t refresh its source.", Muted)
            is LiveSource.GitHub -> {
                Note("GitHub shows this folder’s results using the account signed in to this space.", Muted)
                Option("View on GitHub", Glyph.Globe, "Open the saved filters in this space.") {
                    val previous = model.sidebar.normal.firstOrNull {
                        it.url == source.url && it.id !in model.profile.temporaryTabs
                    }
                    if (previous == null) model.open(source.url)
                    else {
                        model.select(previous.id)
                        model.pool.active?.takeIf { it.id == previous.id && it.session.isOpen }?.session?.reload()
                    }
                }
            }
            is LiveSource.Feed -> key(id, source) {
                val items = feeds.entries(id, source)
                var failed by remember { mutableStateOf(false) }
                var loading by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                Option(if (items == null) "Load feed" else "Refresh feed", Glyph.Reload, Address.host(source.url),
                    enabled = !loading) {
                    if (loading) return@Option
                    failed = false
                    loading = true
                    scope.launch {
                        try {
                            feeds.refresh(id, source)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        } finally { loading = false }
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Note(if (items == null) "Couldn’t load the feed. Try again later."
                    else "Couldn’t refresh the feed. Showing the last results.", Danger)
                if (items.isNullOrEmpty()) {
                    if (items != null) Note("No articles in this feed.", Muted)
                } else LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                    items(items, key = { it.url }) { page ->
                        Option(page.label, Glyph.Globe, Address.host(page.url)) { model.open(page.url) }
                    }
                }
            }
        }
    }
}
