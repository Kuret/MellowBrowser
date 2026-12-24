package app.mellowbrowser.core

import java.net.URI
import kotlinx.serialization.json.*
import kotlin.test.*

class SyncCryptoTest {
    private val keys = RecordKeys(ByteArray(32) { 23 }, ByteArray(32) { 17 })

    @Test fun compatibleWithNodeCryptoStorageEnvelope() {
        val envelope = buildJsonObject {
            put("IV", "VVVVVVVVVVVVVVVVVVVVVQ==")
            put("ciphertext", "VvlE/9lkiGcVW6lIdzLzNm4xr4mRp6NBsEAkSLFanEhPIieQMC0o1acH+kIy4T2w8qkpdZ7s0h9yuQ01+JSlRw==")
            put("hmac", "db329d4fe93eefa77954dc3565248708241b8584b062bb96dbfb501652b2ffc3")
        }
        assertEquals("📱", keys.open(envelope)["data"]!!.jsonObject.text("title"))
        val edited = JsonObject(envelope + ("hmac" to JsonPrimitive("0".repeat(64))))
        assertFailsWith<IllegalArgumentException> { keys.open(edited) }
        val fresh = keys.seal(keys.open(envelope))
        assertEquals(keys.open(envelope), keys.open(fresh))
        assertNotEquals(fresh["IV"], envelope["IV"])
    }

    @Test fun matchesHapiHawkIncludingQueryPortAndPostHash() {
        val signer = Hawk("abc", "just-a-test")
        val endpoint = URI("https://store.example:8443/1.5/12/storage/spaces?full=1&offset=aa%2B1")
        val expected = """Hawk id="abc", ts="1700100000", nonce="TzYGJg", """
        assertEquals(expected + "mac=\"27Okf5LpF30efDefKnaZKWXTE6/SttpDOdyWIb51EKA=\"",
            signer.authorize(endpoint, null, 1700100000, "TzYGJg"))
        val post = signer.authorize(endpoint, """[{"msg":"Hallo"}]""", 1700100000, "TzYGJg")
        assertContains(post, "hash=\"pKxyCkYMnWTl0Oonr7oinRrSBzidsrK8YhcZCotifVg=\"")
        assertContains(post, "mac=\"vM03up+R2aqFaRKiqY2SLUOIZW+OA/HW+W4HKuMrk74=\"")
        assertFails { signer.authorize(URI("http://store.example"), null) }
    }
}
