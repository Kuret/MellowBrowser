package app.mellowbrowser.android

import app.mellowbrowser.core.*
import org.junit.Assert.*
import org.junit.Test

class TabContainersTest {
    private var count = 0
    private val removed = mutableListOf<TemporaryContext>()
    private val store = TabContainers({ TemporaryContext("test-${++count}") }) { removed += it }
    private val url = "https://example.org/a"
    private val rules = ContainerRules(TemporaryMode.ALLOWLIST, allowed = setOf("login.example"))
    private val state = Profile(preferences = Preferences(containers = rules))

    @Test fun shareOnlyRelatedTabsAndRetireAfterTheLastReference() {
        val parent = state.sidebar.open(url)
        val a = parent.active!!.id
        val popup = parent.open(url)
        val b = popup.active!!.id
        val unrelated = popup.open(url)
        val c = unrelated.active!!.id
        store.configure(state)
        val first = store.acquire(a, url)!!
        assertSame(first, store.acquire(a, url))
        assertSame(first, store.acquire(b, url, a))
        assertNotEquals(first, store.acquire(c, url))
        store.retain(unrelated.remove(a))
        assertTrue(removed.isEmpty())
        assertSame(first, store.acquire(b, url))
        store.retain(unrelated.remove(a).remove(b))
        assertEquals(listOf(first), removed)
        store.close()
        assertEquals(2, removed.size)
        assertEquals(2, count)
    }

    @Test fun returnToPersistentStorageOnlyForTheIntendedDomain() {
        store.configure(state)
        store.keepForVisit("tab", url)
        assertNull(store.acquire("tab", url))
        assertNull(store.acquire("child", url, "tab"))
        assertTrue(store.wantsTemporary("tab", "https://other.example/"))
        assertFalse(store.wantsTemporary("tab", "https://login.example/"))
        store.navigated("tab", "https://login.example/")
        val jar = store.acquire("tab", url)!!
        assertNull(store.acquire("tab", "https://login.example/"))
        assertEquals(listOf(jar), removed)
        store.configure(state.copy(temporaryTabs = setOf("tab")))
        store.keepForVisit("tab", "https://login.example/")
        assertNotNull(store.acquire("tab", "https://login.example/"))
        store.close()
        assertEquals(2, removed.size)
    }
}
