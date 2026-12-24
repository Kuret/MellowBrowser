package app.mellowbrowser.core

import kotlin.test.*

class SiteSettingsTest {
    @Test fun siteChoicesAreLocalAndExact() {
        val profile = Profile()
        val rules = profile.withSite("MÜNCHEN.example.", SiteSettings(protection = false, desktop = true))
        assertEquals(profile.sidebar, rules.sidebar)
        assertEquals(rules, Profile.read(rules.encode()))
        assertEquals(false, rules.site("https://xn--mnchen-3ya.example:8080/a").protection)
        assertEquals(true, rules.site("https://münchen.example/").desktop)
        assertEquals(SiteSettings(), rules.site("https://www.münchen.example"))
        assertEquals(profile, rules.withSite("münchen.example", SiteSettings()))
    }

    @Test fun unsafeOrAmbiguousHostsCannotCreateRules() {
        for (host in listOf("https://example.org", "user@example.org", "*.example.org", "/evil", "a:123",
            "x.org/#", "a\\b.com", "a%2ecom", "example.org?x")) assertNull(Address.siteKey(host), host)
        assertEquals("[::1]", Address.siteKey("[::1]"))
    }

    @Test fun permissionsKeepSchemeAndNonstandardPortsSeparate() {
        assertEquals("https://example.org", Address.origin("HTTPS://EXAMPLE.ORG:443/name"))
        assertEquals("http://example.org:443", Address.origin("http://example.org:443/name"))
        assertEquals("http://[::1]:8000", Address.origin("http://[::1]:8000/"))
        assertNull(Address.origin("https://a.org@b.org"))
    }
}
