package com.sfs.autopresensi

import android.util.Base64
import org.json.JSONObject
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
        Base64.decode("RFVtTTlaS0pkT3lmbnk3djNaZEo4WEszYUtKN3hSaEU=", Base64.DEFAULT)

    fun encrypt(plaintext: String): String {
        val inner = Base64.encodeToString(plaintext.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val serialized = "s:${inner.length}:\"$inner\";"

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(serialized.toByteArray(Charsets.UTF_8))

        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val valueB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)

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
        return Base64.encodeToString(json.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String {
        val clean = encoded.replace("\\n", "").trim()
        val outer = String(Base64.decode(clean, Base64.DEFAULT), Charsets.UTF_8)
        val obj = JSONObject(outer)
        val iv = Base64.decode(obj.getString("iv"), Base64.DEFAULT)
        val value = Base64.decode(obj.getString("value"), Base64.DEFAULT)

        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        val plain = cipher.doFinal(value)

        val quote = plain.indexOf(0x22.toByte())
        require(quote >= 0) { "Unexpected decrypted payload format" }
        var closeQuote = -1
        for (i in quote + 1 until plain.size) {
            if (plain[i] == 0x22.toByte()) {
                closeQuote = i
                break
            }
        }
        val end = if (closeQuote > quote) closeQuote else plain.size - 1
        val inner = String(plain.copyOfRange(quote + 1, end), Charsets.US_ASCII)
        return String(Base64.decode(inner, Base64.DEFAULT), Charsets.UTF_8)
    }
}
