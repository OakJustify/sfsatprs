package com.sfs.autopresensi

import org.json.JSONObject
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Wire-compatible implementation of the encryption used by the SISTER API
 * (reverse-engineered from com.unej.sisterforstudent.config.secure.Encrypt/Decrypt).
 *
 * Payload format:
 *   plaintext -> base64 -> "s:<len>:<quoted base64>;" -> AES-256-CBC/PKCS5
 *   SecureData JSON {iv, value, mac} -> base64 (no wrap)
 */
object Crypto {
    // Base64 decode of Keys.databyte from the reference APK.
    private val key: ByteArray =
        decodeBase64("RFVtTTlaS0pkT3lmbnk3djNaZEo4WEszYUtKN3hSaEU=")

    fun encrypt(plaintext: String): String {
        val inner = encodeBase64(plaintext.toByteArray(Charsets.UTF_8))
        val serialized = "s:${inner.length}:\"$inner\";"

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(serialized.toByteArray(Charsets.UTF_8))

        val ivB64 = encodeBase64(iv)
        val valueB64 = encodeBase64(ciphertext)

        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        mac.update(ivB64.toByteArray(Charsets.UTF_8))
        val macBytes = mac.doFinal(valueB64.toByteArray(Charsets.UTF_8))
        val macHex = macBytes.joinToString("") {
            String.format(Locale.US, "%02x", it.toInt() and 0xff)
        }

        val json = JSONObject()
            .put("iv", ivB64)
            .put("value", valueB64)
            .put("mac", macHex)
            .toString()
        return encodeBase64(json.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(encoded: String): String {
        val outerJson = decodeBase64Text(encoded.replace("\\n", "").trim())
        val secureData = JSONObject(outerJson)
        val iv = decodeBase64(secureData.getString("iv"))
        val encryptedValue = decodeBase64(secureData.getString("value"))

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        val plainBytes = cipher.doFinal(encryptedValue)

        val innerBase64 = extractQuotedBase64(plainBytes)
        return decodeBase64Text(innerBase64)
    }

    private fun decodeBase64Text(value: String): String =
        String(decodeBase64(value), Charsets.UTF_8)

    private fun encodeBase64(bytes: ByteArray): String =
        Base64.getEncoder().encodeToString(bytes)

    private fun decodeBase64(value: String): ByteArray =
        Base64.getDecoder().decode(value.filterNot { it.isWhitespace() })

    private fun extractQuotedBase64(bytes: ByteArray): String {
        val openQuote = bytes.indexOf(QUOTE)
        require(openQuote >= 0) { "Unexpected decrypted payload format" }
        val closeQuote = (openQuote + 1 until bytes.size).firstOrNull { bytes[it] == QUOTE }
        val end = closeQuote ?: (bytes.size - 1)
        return String(bytes.copyOfRange(openQuote + 1, end), Charsets.US_ASCII)
    }

    private const val QUOTE: Byte = 0x22
}
