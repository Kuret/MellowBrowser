package app.mellowbrowser.core

import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.*

data class Addon(
    val id: String,
    val slug: String,
    val name: String,
    val authors: List<String>,
    val summary: String,
    val version: String,
    val minimum: String,
    val maximum: String,
    val recommended: Boolean,
    val permissions: List<String>,
    val optional: List<String>,
    val data: List<String>,
    val file: String,
)

data class CatalogPage(val entries: List<Addon>, val more: Boolean)

class AddonCatalog(private val transport: Transport, private val engine: String) {
    companion object {
        const val ORIGIN = "https://addons.mozilla.org"
        const val UBLOCK = "uBlock0@raymondhill.net"
        private val slugPattern = Regex("[a-zA-Z0-9._-]{1,120}")
        private val packagePath = Regex("/firefox/downloads/file/[0-9]+/[^/]+\\.xpi")
        private val versionPattern = Regex("[0-9]+(?:\\.[0-9]+){0,3}")

        fun slug(input: String): String {
            val value = input.trim().trimEnd('/')
            val name = if (value.startsWith("$ORIGIN/") && "/addon/" in value) {
                val path = URI(value).path
                require("/addon/" in path)
                path.substringAfter("/addon/").substringBefore('/')
            } else value
            require(slugPattern.matches(name) && name != "." && name != "..")
            return name
        }
    }

    private val appVersion = requireNotNull(versionPattern.find(engine)?.value)

    private fun get(endpoint: String): JsonObject {
        val url = URI("$ORIGIN/api/v5/addons/$endpoint")
        val response = transport.request(url, mapOf("Accept" to "application/json"), null)
        require(response.status == 200)
        return Json.parseToJsonElement(response.body).jsonObject
    }

    fun search(query: String, page: Int = 1): CatalogPage {
        require(page in 1..800 && query.length <= 180)
        val q = query.trim()
        val filter = if (q.isEmpty()) "&sort=recommended,users" else "&q=" + URLEncoder.encode(q, "UTF-8")
        val result = get("search/?app=android&appversion=$appVersion&type=extension&lang=en-US&page_size=12&page=$page$filter")
        val entries = result.getValue("results").jsonArray.mapNotNull { item ->
            runCatching { read(item.jsonObject) }.getOrNull()
        }.distinctBy { it.id }
        return CatalogPage(entries, page < 800 && !result.text("next").isNullOrEmpty())
    }

    fun lookup(input: String): Addon {
        val slug = slug(input)
        val item = read(get("addon/$slug/?lang=en-US"))
        if (slug == "ublock-origin") require(item.id == UBLOCK)
        return item
    }

    private fun JsonObject.localized(key: String): String {
        val values = get(key) as? JsonObject ?: return text(key).orEmpty()
        val language = text("default_locale") ?: "en-US"
        return values.text("en-US") ?: values.text(language) ?: values.values.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
    }

    private fun read(item: JsonObject): Addon {
        val version = item.getValue("current_version").jsonObject
        val compat = version.getValue("compatibility").jsonObject.getValue("android").jsonObject
        require(item.text("type") == "extension")
        val min = requireNotNull(compat.text("min"))
        val max = compat.text("max") ?: "*"
        val major = appVersion.substringBefore('.').toInt()
        require(min.takeWhile { it.isDigit() }.toInt() <= major)
        if (max != "*") require(max.takeWhile { it.isDigit() }.toInt() >= major)
        val file = version.getValue("file").jsonObject
        require(file.text("status") == "public")
        val url = URI(requireNotNull(file.text("url")))
        require(url.scheme == "https" && url.rawAuthority == "addons.mozilla.org" &&
            packagePath.matches(url.rawPath) && packagePath.matches(url.path) &&
            url.rawQuery == null && url.rawFragment == null)
        val id = requireNotNull(item.text("guid")).also { require(it.isNotBlank()) }
        val slug = slug(requireNotNull(item.text("slug")))
        if (slug == "ublock-origin") require(id == UBLOCK)
        return Addon(
            id, slug, item.localized("name").ifBlank { slug },
            item["authors"]?.jsonArray?.mapNotNull { it.jsonObject.text("name") }.orEmpty(),
            item.localized("summary"), requireNotNull(version.text("version")), min, max,
            (item["promoted"] as? JsonArray)?.any {
                it.jsonObject.text("category") == "recommended" && "android" in it.jsonObject["apps"].strings()
            } == true,
            (file["permissions"].strings() + file["host_permissions"].strings()).distinct(),
            (file["optional_permissions"].strings() + file["optional_data_collection_permissions"].strings()).distinct(),
            file["data_collection_permissions"].strings().filter { it != "none" },
            url.toASCIIString(),
        )
    }
}
