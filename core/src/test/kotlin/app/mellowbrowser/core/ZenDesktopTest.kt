package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

// Synthetic sidebar projected by desktop Zen's v3 model at 77ebce8eda35.
// The fixture contains records only, with no user profile or desktop code.
class ZenDesktopTest {
    private val raw = checkNotNull(javaClass.getResource("/zen-v3.json")).readText()
    private val data = Json.parseToJsonElement(raw).jsonArray
    private val records = data.map { ZenRecord.decode(it.jsonObject) }.associateBy { it.id }
    private val remote = RemoteSidebar("desktop/v3", records, emptySet(), "1.25")

    private fun start(regular: Boolean) = Reconcile.plan(Sidebar.fresh(), null, remote, "test", regular)

    @Test fun importingDesktopProjectionPreservesEveryRecord() {
        val first = start(true)
        assertEquals(0, first.changes.size)
        val profile = Profile(sidebar = first.sidebar, preferences = Preferences(includeRegular = true),
            checkpoint = first.beforeUpload)
        val restored = Profile.read(profile.encode())
        val s = restored.sidebar
        assertEquals(data, JsonArray(s.items.values.map { it.wire() }))
        assertEquals(listOf("Home", "Studio"), s.spaces.map { it.label })
        assertEquals(listOf("welcome", "guides", "train", "bus"), s.pins().map { it.item.id })
        assertEquals(listOf("welcome", "guides", "cities", "map", "train", "bus"),
            s.pins(true).map { it.item.id })
        assertEquals("today", s.normal.single().id)
        assertTrue(s.isSplitMember("train"))
        assertEquals("builtin-2", s.spaces.last().container)
        assertEquals("builtin-2", s.items.getValue("music").container)
        assertEquals(0, Reconcile.plan(s, restored.checkpoint, remote, "test", true).changes.size)
    }

    @Test fun switchingSpacesShowsTheCurrentContainerWithoutChangingTheLayout() {
        val home = start(false).sidebar
        val studio = home.switch(home.spaces.last().id)
        assertEquals("home-mail", home.visibleEssentials(true).single().id)
        assertEquals("office-calendar", studio.visibleEssentials(true).single().id)
        assertEquals(listOf("home-mail", "office-calendar"), studio.visibleEssentials(false).map { it.id })
        assertEquals(2, studio.select("home-mail").visibleEssentials(true).size)
        assertEquals(home.layout, studio.layout)
    }

    @Test fun phoneSpaceEditsLeaveTheDesktopThemeAndHiddenTabsIntact() {
        val first = start(false)
        val home = first.sidebar.current
        val changed = first.sidebar.open("https://local.example/").editSpace(home, "Reading", "📚", null)
            .reorder(home, 1)
        val changes = Reconcile.plan(changed, first.beforeUpload, remote, "test", false).changes
        assertEquals(setOf(home, "layout"), changes.upserts.keys)
        assertTrue(changes.deletions.isEmpty())
        val space = changes.upserts.getValue(home)
        assertEquals(records.getValue(home).data["theme"], space.data["theme"])
        assertEquals(listOf("welcome", "guides", "routes", "today"), space.children)
        assertEquals(changed.spaces.map { it.id }, changes.upserts.getValue("layout").data["spaces"].strings())
        assertFalse("local.example" in changes.toString())
    }

    @Test fun desktopAppliesMobileDropsInsideNestedFolders() {
        val first = start(false)
        val home = first.sidebar.current
        val changed = first.sidebar.editSpace(home, "Reading", "📚", null)
            .drop(Drop(home, first.sidebar.spaces.last().id, Placement.AFTER))
            .drop(Drop("welcome", "map", Placement.BEFORE))
        val changes = Reconcile.plan(changed, first.beforeUpload, remote, "test", false).changes
        assertEquals(setOf(home, "layout", "welcome", "cities"), changes.upserts.keys)
        assertEquals(listOf("welcome", "map"), changes.upserts.getValue("cities").children)
        assertEquals(listOf("guides", "routes", "today"), changes.upserts.getValue(home).children)
        // The optional desktop module test passes these records to Zen's actual applier.
        java.io.File("build/zen-apply.json").writeText(
            JsonArray(changes.upserts.values.map { it.wire() }).toString(),
        )
        val records = remote.records + changes.upserts
        val confirmed = first.beforeUpload.copy(records = records)
        val theme = ZenTheme(listOf(0x003366, 0xD18E8F), .58f)
        val grouped = changed.shareSplit(listOf("welcome", "map"), false)
            .applyTheme(home, ZenTheme.from(changed.space)!!, theme)
        val second = Reconcile.plan(grouped, confirmed, remote.copy(records = records), "test", false).changes
        assertEquals(setOf(home, "cities", grouped.zenSplit("map")!!.id), second.upserts.keys)
        java.io.File("build/zen-edits.json").writeText(
            JsonArray(second.upserts.values.map { it.wire() }).toString(),
        )
    }
}
