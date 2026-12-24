package app.mellowbrowser.core

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.*

private val random = SecureRandom()
private fun randomBytes(count: Int) = ByteArray(count).also(random::nextBytes)
private fun ByteArray.base64() = Base64.getEncoder().encodeToString(this)
private fun mac(key: ByteArray, value: String): ByteArray =
    Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(value.toByteArray())

internal fun JsonObject.required(name: String) = requireNotNull(text(name)?.takeIf(String::isNotBlank))

/** Mozilla Sync storage format 5. Use the already derived oldsync scoped key. */
internal class RecordKeys(private val encryption: ByteArray, private val authentication: ByteArray) {
    init { require(encryption.size == 32 && authentication.size == 32) }

    companion object {
        fun scoped(encoded: String): RecordKeys {
            val bytes = Base64.getUrlDecoder().decode(encoded)
            require(bytes.size == 64)
            return RecordKeys(bytes.copyOfRange(0, 32), bytes.copyOfRange(32, 64))
        }
    }

    private fun cipher(mode: Int, iv: ByteArray) = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(mode, SecretKeySpec(encryption, "AES"), IvParameterSpec(iv))
    }

    fun open(value: JsonObject): JsonObject {
        val content = value.required("ciphertext")
        val tag = value.required("hmac")
        require(tag.length == 64)
        val actual = ByteArray(32) { i -> tag.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
        require(MessageDigest.isEqual(actual, mac(authentication, content)))
        val iv = Base64.getDecoder().decode(value.required("IV"))
        require(iv.size == 16)
        val plaintext = cipher(Cipher.DECRYPT_MODE, iv).doFinal(Base64.getDecoder().decode(content))
        return Json.parseToJsonElement(plaintext.decodeToString(throwOnInvalidSequence = true)).jsonObject
    }

    fun seal(record: JsonObject): JsonObject {
        val iv = randomBytes(16)
        val ciphertext = cipher(Cipher.ENCRYPT_MODE, iv).doFinal(record.toString().toByteArray()).base64()
        return buildJsonObject {
            put("IV", iv.base64())
            put("ciphertext", ciphertext)
            put("hmac", mac(authentication, ciphertext).joinToString("") {
                (it.toInt() and 255).toString(16).padStart(2, '0')
            })
        }
    }

    fun forSpaces(keyRecord: JsonObject): RecordKeys {
        val keys = open(keyRecord)
        val pair = (keys["collections"] as? JsonObject)?.get("spaces") ?: keys["default"]
        require(pair is JsonArray && pair.size == 2)
        return RecordKeys(Base64.getDecoder().decode(pair[0].jsonPrimitive.content),
            Base64.getDecoder().decode(pair[1].jsonPrimitive.content))
    }
}

/** Short-lived storage credentials, scoped to the endpoint returned by the token server. */
internal class Hawk(private val id: String, key: String) {
    private val secret = key.toByteArray()

    init { require(id.isNotBlank() && id.all { it.code in 33..126 && it !in "\"\\" } && secret.isNotEmpty()) }

    fun authorize(
        uri: URI,
        body: String?,
        seconds: Long = System.currentTimeMillis() / 1000,
        nonce: String = randomBytes(9).base64(),
    ): String {
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.fragment == null)
        val path = uri.rawPath + (uri.rawQuery?.let { "?$it" } ?: "")
        val port = if (uri.port < 0) 443 else uri.port
        val verb = if (body == null) "GET" else "POST"
        val hash = body?.let {
            MessageDigest.getInstance("SHA-256").digest("hawk.1.payload\napplication/json\n$it\n".toByteArray()).base64()
        }
        val fields = listOf("hawk.1.header", seconds, nonce, verb, path, uri.host.lowercase(), port, hash.orEmpty(), "")
        val signature = mac(secret, fields.joinToString("\n", postfix = "\n")).base64()
        val payload = hash?.let { ", hash=\"$it\"" }.orEmpty()
        return "Hawk id=\"$id\", ts=\"$seconds\", nonce=\"$nonce\"$payload, mac=\"$signature\""
    }
}
