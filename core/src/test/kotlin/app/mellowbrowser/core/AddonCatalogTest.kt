package app.mellowbrowser.core

import kotlin.test.*

class AddonCatalogTest {
    private val item = """{
        "guid":"fixture@example.org","type":"extension","slug":"reading-helper",
        "name":{"en-US":"Reading Helper"},"summary":{"en-US":"Test page layout."},
        "authors":[{"name":"Sample publisher"}],
        "promoted":[{"category":"recommended","apps":["android"]}],
        "current_version":{"compatibility":{"android":{"min":"128.0","max":"*"}},"version":"2.1",
          "file":{"url":"https://addons.mozilla.org/firefox/downloads/file/131/sample.xpi","status":"public",
             "permissions":["tabs","storage"],"host_permissions":["https://example.org/*"],
             "data_collection_permissions":["none"],"optional_permissions":["geolocation"]}}
        }"""

    private fun catalog(payload: String) = AddonCatalog(Transport { _, _, _ -> Reply(200, payload) }, "162.0")

    @Test fun lookupAcceptsANameOrMozillaListing() {
        val listing = "https://addons.mozilla.org/en-US/android/addon/reading-helper/?src=search"
        assertEquals("reading-helper", AddonCatalog.slug(listing))
        val addon = catalog(item).lookup(listing)
        assertEquals("Reading Helper", addon.name)
        assertEquals(listOf("Sample publisher"), addon.authors)
        assertEquals(listOf("tabs", "storage", "https://example.org/*"), addon.permissions)
        assertEquals(listOf("geolocation"), addon.optional)
        assertTrue(addon.data.isEmpty())
        assertTrue(addon.recommended)
        assertFails { catalog(item).lookup("ublock-origin") }
    }

    @Test fun searchIsEncodedAndPaginationCannotSelectAnotherHost() {
        val service = AddonCatalog(Transport { uri, _, _ ->
            assertEquals("addons.mozilla.org", uri.host)
            assertTrue(uri.rawQuery.contains("app=android&appversion=162.0"))
            assertTrue(uri.rawQuery.contains("q=colors+%26+tabs"))
            assertTrue(uri.rawQuery.contains("page=2"))
            Reply(200, """{"next":"https://different.example/","results":[$item,$item,{"type":"theme"}]}""")
        }, "162.0")
        assertEquals(1, service.search("colors & tabs", 2).entries.size)
        assertTrue(service.search("colors & tabs", 2).more)
    }

    @Test fun rejectUntrustedPackagesAndIncompatibleBuilds() {
        for (invalid in listOf(
            item.replace("android", "firefox"), item.replace("128.0", "180.0"),
            item.replace("\"*\"", "\"120.*\""), item.replace("public", "private"),
            item.replace("https:", "http:"), item.replace("mozilla.org/", "mozilla.org@elsewhere.org/"),
            item.replace("mozilla.org/", "mozilla.org:9090/"), item.replace("sample.xpi", "..%2fother.xpi"),
            item.replace("extension", "theme"),
        )) {
            assertFails { catalog(invalid).lookup("reading-helper") }
        }
        for (slug in listOf("https://addons.mozilla.org.example/addon/a", "file:///test.xpi", "../test", ".")) {
            assertFails { AddonCatalog.slug(slug) }
        }
    }
}
