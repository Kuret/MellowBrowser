package app.mellowbrowser.core

import kotlin.test.*

class SearchTest {
    private val custom = Engine("Docs", "doc", "https://docs.example/search/{searchTerms}",
        "https://terms.example/complete?q={searchTerms}")
    private val configured = Preferences().saveEngine(custom)!!.copy(engineKey = "doc")

    @Test fun templateValidationRejectsHostSubstitutionCredentialsAndUnknownSchemes() {
        for (engine in standardEngines + custom) assertTrue(engine.valid)
        for (bad in listOf(
            "https://{searchTerms}.example/path", "http://example.org/?q={searchTerms}",
            "https://example.org/?q={searchTerms}&second={searchTerms}", "https://a:b@example.org/?q={searchTerms}",
            "javascript:alert('{searchTerms}')", "https://example.org/{searchTerms}#fragment", "https://example.com/",
        )) assertFalse(Engine.validTemplate(bad), bad)
        assertNull(configured.saveEngine(custom.copy(shortcut = "g")))
        assertNull(configured.saveEngine(custom.copy(shortcut = "two words")))
        assertNull(configured.saveEngine(custom.copy(suggestions = "https://bad.example/not-a-template")))
        assertNull(configured.saveEngine(custom))
    }

    @Test fun oneOffEnginesAndShortcutsPreserveTheDefaultAndAddressHandling() {
        assertEquals("https://docs.example/search/a%20b%2Fc%3F%26", configured.input("a b/c?&").resolve())
        assertEquals("https://www.google.com/search?q=two+words", configured.input("!g two words").resolve())
        assertEquals("https://www.google.com/search?q=two+words", configured.input("@G two words").resolve())
        assertEquals("https://kagi.com/search?q=two+words", configured.input("two words", "k").resolve())
        assertEquals(custom, configured.defaultEngine)
        assertEquals("https://example.org", configured.input("example.org", "g").resolve())
        assertNull(configured.input("https://user:secret@example.net").resolve())
        assertNull(configured.input("javascript:alert(1)", "g").resolve())
        assertEquals(SearchEngine.GOOGLE.engine, Preferences(search = SearchEngine.GOOGLE).defaultEngine)
        assertEquals(configured, Profile.read(Profile(preferences = configured).encode()).preferences)
        val edited = configured.copy(suggestKey = "doc").saveEngine(custom.copy(shortcut = "docs"), "doc")!!
        assertEquals("docs", edited.engineKey)
        assertEquals("docs", edited.suggestKey)
        assertNull(edited.forgetEngine("docs").suggestKey)
        assertEquals(SearchEngine.DUCK.engine, edited.forgetEngine("docs").defaultEngine)
    }

    @Test fun suggestionsRemainExplicitAndNeverReceiveUrlsOrPrivateSearches() {
        val input = configured.input("some query")
        assertNull(configured.suggestionRequest(input, false))
        val same = configured.copy(suggestKey = FOLLOW_ENGINE)
        assertNull(same.suggestionRequest(input, true))
        for (text in listOf("two.words", "foo:bar", "local/private", "laptop:9000", "www", "localhost",
            "m@example.org", "https://example.org", "file:///s", "http", "123456", "ab", "a".repeat(34))) {
            assertNull(same.suggestionRequest(configured.input(text), false), text)
        }
        assertEquals("https://terms.example/complete?q=some+query", same.suggestionRequest(input, false)?.url)
        assertNull(same.suggestionRequest(configured.input("!k some query"), false))
        val separate = same.copy(suggestKey = "d")
        assertEquals("DuckDuckGo", separate.suggestionRequest(input, false)?.label)
        assertEquals("https://docs.example/search/some%20query", input.resolve())
    }

    @Test fun malformedOrStaleSuggestionsAreDropped() {
        val request = SuggestRequest("https://terms.example/", "Docs", "android")
        assertTrue(request.parse("not json").isEmpty())
        assertTrue(request.parse("""["old",["another"]]""").isEmpty())
        assertTrue(request.parse("[".repeat(5000)).isEmpty())
        assertEquals(listOf("android studio", "android auto"), request.parse(
            """["android",["android","android studio",null,42,"","android auto","android auto","\\u0000"]]""".replace("\\\\u", "\\u")))
    }
}
