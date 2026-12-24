package app.mellowbrowser.core

import kotlin.test.*

class ReceivedTabTest {
    @Test fun inboxIsBoundedDeduplicatedAndScopedToTheRegisteredDevice() {
        val old = Inbox("first").add((0..120).map { ReceivedTab("Zen", Page("https://a.example/$it")) })
        assertEquals(100, old.tabs.size)
        val new = old.add(listOf(
            ReceivedTab("Zen", Page("https://a.example/3", "Revised")),
            ReceivedTab("Zen", Page("javascript:alert(1)")),
            ReceivedTab("Zen", Page("file:///data")),
            ReceivedTab("Work\u202E", Page("https://work.example", "hello\nworld")),
        ))
        assertEquals("Revised", new.tabs[0].page.title)
        assertEquals(ReceivedTab("Work", Page("https://work.example", "helloworld")), new.tabs[1])
        assertEquals(1, new.tabs.count { it.page.url.endsWith("/3") })
        assertEquals(new, Inbox.read("first", new.encode()))
        assertTrue(Inbox.read("other", new.encode()).tabs.isEmpty())
    }
}
