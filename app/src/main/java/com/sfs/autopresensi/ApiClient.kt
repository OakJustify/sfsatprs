package com.sfs.autopresensi

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.net.URLEncoder
import java.util.Collections

class ApiException(message: String) : Exception(message)

data class HttpResult(val code: Int, val body: String)

object ApiClient {
    const val BASE_URL = "https://api-sister.unej.ac.id/"
    const val API_VERSION = "MasFana"

    // Hardcoded UNEJ coordinates from GeoLocationServices in the reference APK (latitude, longitude).
    const val CAMPUS_LATITUDE = "-8.1621359"
    const val CAMPUS_LONGITUDE = "113.7210177"

    // The reference app sends location as "longitude,latitude".
    val CAMPUS_LOCATION = "$CAMPUS_LONGITUDE,$CAMPUS_LATITUDE"

    fun login(username: String, password: String): LoginSession {
        val payload = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        val result = formPost(
            path = "login",
            fields = mapOf("streams" to Crypto.encrypt(payload)),
            headers = mapOf(
                "Accept" to "application/vnd.yourapi.v1.full+json",
                "User-Agent" to "Android Login"
            )
        )
        if (result.code !in 200..299) throw ApiException(extractError(result.body, result.code))

        val root = JSONObject(result.body)
        if (!root.optBoolean("success", false)) {
            throw ApiException(root.str("message").ifBlank { "Login gagal" })
        }

        val streams = root.str("streams")
        if (streams.isBlank()) throw ApiException("Respons login tidak berisi data")
        val data = JSONObject(Crypto.decrypt(streams))
        val token = data.str("token")
        if (token.isBlank()) throw ApiException("Token login tidak ditemukan")

        return LoginSession(
            token = token,
            nim = data.str("nim"),
            nama = data.str("nama"),
            thnakademik = data.str("thnakademikaktif")
        )
    }

    fun fetchSchedule(token: String, thnakademik: String, date: String): List<ScheduleItem> {
        val payload = JSONObject()
            .put("thnakademik", thnakademik)
            .put("tanggal", date)
            .toString()
        val result = formPost(
            path = "perkuliahan/kehadiranbytgl",
            fields = mapOf("streams" to Crypto.encrypt(payload)),
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "Android KehadiranByTanggal",
                "Authorization" to "Bearer $token"
            )
        )
        if (result.code !in 200..299) throw ApiException(extractError(result.body, result.code))

        val root = JSONObject(result.body)
        if (!root.optBoolean("success", true)) {
            throw ApiException(root.str("message").ifBlank { "Gagal mengambil jadwal" })
        }

        val streams = root.str("streams")
        if (streams.isBlank()) return emptyList()
        val data = JSONObject(Crypto.decrypt(streams))
        val array: JSONArray = data.optJSONArray("data") ?: return emptyList()
        val items = ArrayList<ScheduleItem>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            items.add(ScheduleItem.fromJson(obj))
        }
        return items
    }

    fun submitAttendance(token: String, idruang: String): String {
        val payload = JSONObject()
            .put("versi", API_VERSION)
            .put("idruang", idruang)
            .put("ipakses", localIpAddress())
            .put("lokasi", CAMPUS_LOCATION)
            .put("stsjenisabsensi", "7")
            .put("ippublik", fetchPublicIp())
            .put("stsfake", "false")
            .toString()

        val result = formPost(
            path = "perkuliahan/insertkehadiran",
            fields = mapOf("streams" to Crypto.encrypt(payload)),
            headers = mapOf(
                "Accept" to "application/json",
                "User-Agent" to "Android insertkehadiran",
                "Authorization" to "Bearer $token"
            )
        )
        if (result.code !in 200..299) throw ApiException(extractError(result.body, result.code))

        val root = JSONObject(result.body)
        if (root.has("success") && !root.optBoolean("success", true)) {
            throw ApiException(extractError(result.body, result.code))
        }

        val streams = root.str("streams")
        if (streams.isNotBlank()) {
            val data = JSONObject(Crypto.decrypt(streams))
            val msg = data.str("messages").ifBlank { data.str("message") }
            if (msg.isNotBlank()) return msg
        }
        return root.str("message").ifBlank { "Presensi berhasil" }
    }

    private fun formPost(path: String, fields: Map<String, String>, headers: Map<String, String>): HttpResult {
        val conn = URL(BASE_URL + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.useCaches = false
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
            headers.forEach { (key, value) -> conn.setRequestProperty(key, value) }

            val body = fields.entries.joinToString("&") { (key, value) ->
                "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
            }.toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(body) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return HttpResult(code, text)
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(url: String, timeoutMs: Int = 10_000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.useCaches = false
            conn.setRequestProperty("User-Agent", "SFS-AutoPresensi")
            val code = conn.responseCode
            if (code !in 200..299) throw ApiException("HTTP $code")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchPublicIp(): String {
        val json = try {
            httpGet("https://api.ipify.org/?format=json")
        } catch (_: Exception) {
            null
        }
        if (json != null) {
            try {
                val ip = JSONObject(json).str("ip").trim()
                if (ip.isNotBlank()) return ip
            } catch (_: Exception) {
                // Fall through to plain-text endpoint.
            }
        }
        try {
            val ip = httpGet("https://api.ipify.org").trim()
            if (ip.isNotBlank() && !ip.contains("<")) return ip
        } catch (_: Exception) {
            // Ignore and report below.
        }
        throw ApiException("Tidak dapat mengambil IP publik")
    }

    private fun localIpAddress(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
            for (ni in Collections.list(interfaces)) {
                if (!ni.isUp) continue
                for (address in Collections.list(ni.inetAddresses)) {
                    if (!address.isLoopbackAddress && address is Inet4Address) {
                        return address.hostAddress ?: ""
                    }
                }
            }
            ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractError(body: String, code: Int): String {
        return try {
            val root = JSONObject(body)
            val streams = root.str("streams")
            if (streams.isNotBlank()) {
                val data = JSONObject(Crypto.decrypt(streams))
                val msg = data.str("messages").ifBlank { data.str("message") }
                if (msg.isNotBlank()) return msg
            }
            root.str("message")
                .ifBlank { root.str("msg") }
                .ifBlank { "HTTP $code" }
        } catch (_: Exception) {
            "HTTP $code"
        }
    }
}
