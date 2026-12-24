package app.mellowbrowser.core

import kotlinx.serialization.json.*
import kotlin.test.*

class ZenThemeTest {
    @Test fun createCustomGradientAndRemoveItAgain() {
        val state = Sidebar.fresh()
        val blank = ZenTheme.from(state.space)!!
        val custom = ZenTheme(listOf(0x003366, 0xD631E1, 0xCC2222), .63f)
        val edited = state.applyTheme(state.current, blank, custom)
        val wire = ZenRecord.decode(edited.space.wire())
        assertEquals(custom, ZenTheme.from(wire))
        assertEquals("#003366", wire.data["theme"]!!.jsonObject["gradientColors"]!!.jsonArray.first().jsonObject.text("c"))
        assertEquals(custom.stops, SpaceColors.from(wire).rgb)
        assertSame(edited, edited.applyTheme(edited.current, blank, ZenTheme(listOf(2), .5f)))
        assertEquals(blank, ZenTheme.from(edited.applyTheme(edited.current, custom, blank).space))
    }

    @Test fun retainTexturePositionsAndFieldsThePhoneDoesNotOwn() {
        val theme = Json.parseToJsonElement("""{"type":"gradient","gradientColors":[
            {"c":[4,5,6],"algorithm":"legacy","position":{"x":11,"y":12},"isPrimary":false},
            {"c":"#eeff11","isCustom":true,"isPrimary":true,"extra":42}],
            "texture":0.95,"textureType":"dots","unknown":{"abc":1},"opacity":0.25}""").jsonObject
        val space = Sidebar.fresh().space.patch("theme" to theme)
        val draft = ZenTheme.from(space)!!
        assertEquals(listOf(0x040506, 0xeeff11), draft.stops)
        val revised = draft.copy(stops = listOf(0x040506, 0x123456)).applyTo(space)
        val data = revised.data["theme"]!!.jsonObject
        assertEquals(theme - "gradientColors", data - "gradientColors")
        val colors = data["gradientColors"]!!.jsonArray
        assertEquals(theme["gradientColors"]!!.jsonArray.first(), colors.first())
        assertEquals(JsonPrimitive(42), colors[1].jsonObject["extra"])
        assertTrue(colors[1].jsonObject.flag("isPrimary"))
        assertEquals("#123456", colors[1].jsonObject.text("c"))
    }

    @Test fun refuseUnknownFormatsAndOutOfRangeColors() {
        val space = Sidebar.fresh().space
        assertNull(ZenTheme.from(space.patch("theme" to Json.parseToJsonElement("""{"type":"wallpaper","colors":[]}"""))))
        assertNull(ZenTheme.from(space.patch("theme" to Json.parseToJsonElement("""{"colors":["pink"]}"""))))
        for (invalid in listOf("FF", "#0f00000", "#gfffff", "00+000", "red")) assertNull(ZenTheme.parse(invalid))
        assertEquals(0x00cc88, ZenTheme.parse(" #00Cc88 "))
        assertFails { ZenTheme(emptyList(), Float.NaN) }
        assertFails { ZenTheme(List(4) { 0xFFFFFF }, .5f) }
    }
}
