package app.mellowbrowser.core

import java.net.URLDecoder
import kotlinx.serialization.json.*
import kotlin.test.*

class LiveFolderTest {
    private val feed = "https://news.example/atom/feed.xml"
    private fun folder(config: String) = ZenRecord.folder("News", "space", null)
        .patch("live" to Json.parseToJsonElement(config))
    private fun read(input: String) = FeedReader.read(feed, input.toByteArray())

    @Test fun feedConfigIsReadOnlyAndNeverBecomesASidebarChild() {
        val rss = folder("""{"type":"rss","state":{"url":"$feed","maxItems":50,"other":2}}""")
        val wire = rss.wire()
        assertEquals(LiveSource.Feed(feed), rss.liveSource())
        assertEquals(wire, rss.wire())
        assertTrue(rss.children.isEmpty())
        for (invalid in listOf("file:///data", "javascript:alert(1)", "http://example.org", "https://localhost")) {
            assertNull(folder("""{"type":"rss","state":{"url":"$invalid"}}""").liveSource())
        }
        assertNull(folder("""{"type":"future","state":{"url":"$feed"}}""").liveSource())
    }

    @Test fun githubUsesTheRealWebsiteAndCannotBeRedirectedByConfig() {
        val config = """{"type":"github","state":{"url":"https://bad.example","type":"pull-requests",
            "options":{"authorMe":true,"assignedMe":false,"includeDrafts":false,
            "reviewRequested":true,"repoExcludes":["org/repo"]}}}"""
        val path = URLDecoder.decode(folder(config).liveSource()!!.url, "UTF-8")
        assertEquals("https://github.com/pulls?q=is:pr is:open archived:false sort:updated-desc " +
            "draft:false -repo:org/repo (author:@me OR user-review-requested:@me)", path)
        assertNull(folder(config.replace("org/repo", "org/repo OR filter")).liveSource())
        assertNull(folder(config.replace("true", "false")).liveSource())
    }

    @Test fun parseRssAndAtomWithoutMarkupOrScriptNavigation() {
        val result = read("""<rss><channel>
            <item><title>A &amp; B</title><link>https://example.org/a</link></item>
            <item><link>https://example.org/a</link></item>
            <item><link>javascript:alert(1)</link></item>
            <item><link>file:///local</link></item>
            <item><link>../b</link></item>
        </channel></rss>""")
        assertEquals(listOf(Page("https://example.org/a", "A & B"), Page("https://news.example/b")), result)
        val atom = read("""<feed xmlns="http://www.w3.org/2005/Atom"><entry>
          <title>New <b>story</b></title><link rel="self" href="/ignore"/>
          <link rel="alternate" href="/article"/></entry></feed>""")
        assertEquals(listOf(Page("https://news.example/article", "New story")), atom)
    }

    @Test fun rejectUnexpectedXmlAndBoundAllResults() {
        assertFails { read("""<!DOCTYPE rss [<!ENTITY file SYSTEM "file:///missing">]><rss>&file;</rss>""") }
        assertFails { read("<rss>" + "<item>".repeat(100)) }
        assertFails { read("<html/>") }
        assertFails { read("x".repeat(FeedReader.LIMIT + 1)) }
        val items = (0..120).joinToString("") { "<item><link>/$it</link></item>" }
        assertEquals(100, read("<rss>$items</rss>").size)
    }
}
