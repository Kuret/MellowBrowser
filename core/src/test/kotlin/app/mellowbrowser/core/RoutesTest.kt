package app.mellowbrowser.core

import kotlin.test.*

class RoutesTest {
    private val two = Sidebar.fresh().createSpace("Work", null, "builtin-3").addFolder("Research")
    private val space = two.current
    private val folder = two.pins().first().item.id
    private val profile = Profile(sidebar = two.switch(two.spaces.first().id))
    private fun Profile.forSite(site: String, target: Destination, sub: Boolean = false) =
        saveRule(requireNotNull(LinkRule.create(site, sub, target)))

    @Test fun exactDomainsAndExplicitSubdomainsPreferTheMostSpecificRule() {
        val configured = profile
            .forSite("EXAMPLE.ORG.", Destination.space(space), true)
            .forSite("docs.example.org", Destination.glance, true)
            .forSite("help.docs.example.org", Destination.folder(folder))
        val rules = Profile.read(configured.encode())
        assertEquals(3, rules.routes.size)
        assertEquals(Destination.glance, rules.route("https://a.docs.example.org:444/a")?.target)
        assertEquals(Destination.folder(folder), rules.route("https://help.DOCS.example.org")?.target)
        assertEquals(Destination.glance, rules.route("https://beta.help.docs.example.org")?.target)
        assertEquals(Destination.space(space), rules.route("http://x.example.org")?.target)
        assertEquals(Destination.picker, rules.route("https://evilexample.org")?.target)
        assertNull(rules.route("https://example.org.attacker.test", inPage = true))
        assertNull(rules.route("https://example.org@elsewhere.test", Destination.glance))
        assertNull(rules.route("javascript:alert(1)"))
    }

    @Test fun invalidBareNamesCannotBroadenARule() {
        for (domain in listOf("localhost", "org", "*.example.org", "example.org/path", "example.org:555",
            "127.0.0.1", "[::1]", "name@host.org", "https://example.org")) {
            assertNull(LinkRule.create(domain, true, Destination.glance), domain)
        }
        val rules = profile.forSite("bücher.example", Destination.glance)
        assertEquals(Destination.glance, rules.route("https://xn--bcher-kva.example/a")?.target)
        assertNull(rules.rule("https://buсher.example"))
    }

    @Test fun aOneTimeChoiceOverridesRulesAndGlanceWithoutChangingEither() {
        val configured = profile.copy(preferences = Preferences(glanceFirst = true))
            .forSite("example.net", Destination.space(space))
        assertEquals(Destination.glance, configured.route("https://other.example")?.target)
        assertEquals(Destination.space(space), configured.route("https://example.net")?.target)
        val choice = configured.route("https://example.net", Destination.folder(folder))!!
        assertEquals(LinkReason.ONCE, choice.reason)
        val result = choice.target.open(configured.sidebar, "https://example.net")!!
        assertEquals(space, result.current)
        assertEquals(folder, result.active!!.folder)
        assertEquals("builtin-3", result.active!!.container)
        assertEquals(1, result.items.values.count { it.isTab })
        assertTrue(configured.sidebar.items.values.none { it.isTab })
        assertEquals(Destination.space(space), configured.rule("https://example.net")!!.destination)
    }

    @Test fun missingFoldersAndBouncedAppsAlwaysReturnToThePicker() {
        val url = "https://site.test/a"
        val rule = profile.forSite("site.test", Destination.folder(folder))
        val deleted = rule.copy(sidebar = two.remove(folder))
        assertEquals(LinkReason.MISSING, deleted.route(url)!!.reason)
        assertEquals(Destination.picker, deleted.route(url)!!.target)
        assertNull(Destination.folder(folder).open(deleted.sidebar, url))
        val installed = setOf("app.example")
        val app = profile.forSite("site.test", Destination.app("app.example"))
        assertEquals(Destination.picker, app.route(url)!!.target)
        assertEquals(Destination.app("app.example"), app.route(url, apps = installed)!!.target)
        assertEquals(Destination.picker, app.route("http://site.test", apps = installed)!!.target)
        assertEquals(LinkReason.BOUNCED, app.route(url, apps = installed, bounced = true)!!.reason)
        assertEquals(Destination.picker, app.route(url, apps = installed, bounced = true)!!.target)
    }

    @Test fun editingADomainCannotAccidentallyReplaceAnotherRule() {
        val p = profile.forSite("one.org", Destination.glance).forSite("two.org", Destination.picker)
        val collision = LinkRule("TWO.org", false, Destination.space(space))
        assertEquals(p, p.saveRule(collision, "one.org"))
        val moved = p.saveRule(collision.copy(domain = "three.org"), "one.org")
        assertEquals(setOf("two.org", "three.org"), moved.routes.keys)
        assertEquals(Destination.space(space), moved.routes["three.org"]?.destination)
    }
}
