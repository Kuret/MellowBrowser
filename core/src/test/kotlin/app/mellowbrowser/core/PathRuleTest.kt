package app.mellowbrowser.core

import kotlin.test.*

class PathRuleTest {
    private val source = Profile()
    private val domain = "example.org"
    private val space = Destination.space(source.sidebar.current)
    private fun rule(path: String, dest: Destination = Destination.glance, secure: Boolean = false) =
        LinkRule.create(domain, true, dest, path, secure)!!

    @Test fun exactHostThenExactPathThenLiteralCharactersThenTransport() {
        val rules = listOf(rule("", space), rule("/news/*"), rule("/news/*/archive", Destination.picker),
            rule("/news/sports/archive", space), rule("/news/*", Destination.picker, secure = true),
            LinkRule("blog.$domain", false, space))
        val profile = Profile.read(rules.fold(source) { current, r -> current.saveRule(r) }.encode())
        assertEquals(6, profile.routes.size)
        assertEquals(rules[0], profile.rule("https://$domain/news"))
        assertEquals(rules[1], profile.rule("http://$domain/news/"))
        assertEquals(rules[2], profile.rule("https://$domain/news/football/archive"))
        assertEquals(rules[3], profile.rule("https://$domain/news/sports/archive?lang=de#one"))
        assertEquals(rules[4], profile.rule("https://$domain/news/football"))
        assertEquals(rules[5], profile.rule("https://blog.$domain/news/football"))
        assertEquals(rules[2], profile.rule("https://m.blog.$domain/news/u/archive"))
        assertNull(profile.rule("https://evil$domain/news/u/archive"))
    }

    @Test fun wildcardAndQueryMatchingStayInsideTheirComponents() {
        val match = rule("/docs/*/ref?lang=*&id=*")
        val profile = source.saveRule(match)
        val address = "https://$domain/docs/it/ref?lang=nl&id=9#foo"
        assertEquals(match, profile.rule(address))
        assertEquals(space, profile.route(address, space)?.target)
        assertEquals(match, profile.rule(address))
        for (invalid in listOf("/docs/a/ref", "/docs/a/ref?lang=9", "/docs/a?url=/ref?lang=x&id=3",
            "/Docs/a/ref?lang=en&id=4", "/docs/a%2Fref?lang=en&id=3")) {
            assertNull(profile.rule("https://$domain$invalid"), invalid)
        }
        assertNull(source.saveRule(rule("/docs/*docs/")).rule("https://$domain/docs/"))
    }

    @Test fun patternValidationAndEditingKeepLegacyKeys() {
        for (invalid in listOf("https://user@site/", "//site/", "/p#frag", "/a**", "/%Q", "/a/../", "/".repeat(513))) {
            assertNull(LinkRule.create(domain, false, space, invalid))
        }
        val whole = rule("")
        val exact = rule("/café")
        val rules = source.saveRule(whole).saveRule(exact)
        assertEquals(setOf(domain, "example.org/caf%C3%A9"), rules.routes.keys)
        assertEquals(exact, rules.rule("https://$domain/café"))
        assertEquals(rules, rules.saveRule(whole, exact.key))
        assertEquals(setOf(domain, "example.org/a"), rules.saveRule(rule("/a"), exact.key).routes.keys)
    }
}
