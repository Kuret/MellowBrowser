package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class AppearanceTest {
    private val sample = Sidebar.fresh()

    @Test fun syncedGradientsAreReadWithoutMutatingDesktopData() {
        val theme = Json.parseToJsonElement("""{"type":"gradient","gradientColors":[
            {"c":"#f2b","isCustom":true},{"c":[120,40,200],"isPrimary":true,"algorithm":"future"},
            {"c":"rgb(244, 22, 38)"},{"c":"#01ab92"},{"c":[256,0,0]}],"opacity":0.65,"textureType":"velvet"}""")
        val space = sample.space.patch("theme" to theme)
        val sidebar = sample.copy(items = sample.items + (space.id to space))
        val profile = Profile(sidebar).let { it.copy(preferences = it.preferences.withTint(space.id, Tint.FOREST)) }
        assertEquals(SpaceColors(Tint.FOREST.stops), profile.preferences.colors(space))
        assertEquals(SpaceColors(), profile.preferences.withTint(space.id, Tint.NEUTRAL).colors(space))
        val desktop = profile.preferences.withTint(space.id, Tint.DESKTOP)
        assertTrue(desktop.tints.isEmpty())
        assertEquals(SpaceColors(listOf(0x7828c8, 0xff22bb, 0xf41626, 0x01ab92), .65f), desktop.colors(space))
        assertEquals(sidebar.items, Profile.read(profile.encode()).sidebar.items)
        assertEquals(theme, sidebar.editSpace(space.id, "Personal", "🏠", null).space.data["theme"])
    }

    @Test fun missingOrUnusableColorDataFallsBackToNeutral() {
        assertEquals(SpaceColors(), SpaceColors.from(sample.space))
        fun colors(data: String) = SpaceColors.from(sample.space.patch("theme" to Json.parseToJsonElement(data)))
        assertTrue(colors("""{"gradientColors":[null,{"c":"url(https://example.net)"},{"c":[0,0,-1]},{"c":"#12"}]}""").rgb.isEmpty())
        assertEquals(SpaceColors(listOf(0xb6a8f0, 0xf6d3be), 1f), colors("""{"opacity":4,"colors":["#B6A8F0","#F6D3BE"]}"""))
    }

    @Test fun mobilePresetsAreStrictlyVersionedAndBounded() {
        for ((_, mod) in MellowMod.presets) assertEquals(mod, MellowMod.parse(mod.share()))
        for (invalid in listOf(
            "{}", "[]", "false", "{", """{"version":1,"url":"https://example.org"}""",
            """{"version":2}""", """{"version":1,"tileHeight":30}""",
            """{"version":1,"tabSize":72}""", """{"version":1,"tabSize":"16"}""",
            """{"version":1,"controlsLeft":1}""", "[".repeat(500),
        )) assertNull(MellowMod.parse(invalid))
    }
}
