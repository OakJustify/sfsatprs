package com.sfs.autopresensi

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.URL
import java.net.URLEncoder
import java.util.Collections

class ApiException(message: String, val httpCode: Int? = null) : Exception(message)

fun Throwable.isAuthError(): Boolean = this is ApiException && httpCode in setOf(401, 403)

data class HttpResult(val code: Int, val body: String)

object ApiClient {
    private const val BASE_URL = "https://api-sister.unej.ac.id/"
    private const val API_VERSION = "MasFana"

    // Hardcoded UNEJ coordinates from GeoLocationServices in the reference APK.
    private const val CAMPUS_LATITUDE = "-8.1621359"
    private const val CAMPUS_LONGITUDE = "113.7210177"

    // The reference app sends location as "longitude,latitude".
    private val CAMPUS_LOCATION = "$CAMPUS_LONGITUDE,$CAMPUS_LATITUDE"

    private const val ACCEPT_FULL_JSON = "application/vnd.yourapi.v1.full+json"
    private const val ACCEPT_JSON = "application/json"

    fun login(username: String, password: String): LoginSession {
        val payload = JSONObject()
            .put("username", username)
            .put("password", password)
            .toString()
        val root = send(
            path = "login",
            payload = payload,
            accept = ACCEPT_FULL_JSON,
            userAgent = "Android Login"
        )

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
            thnakademik = data.str("thnakademikaktif"),
            fakultas = data.str("namafakultas"),
            prodi = data.str("namaprogramstudi"),
            foto = data.str("foto")
        )
    }

    fun fetchSchedule(token: String, thnakademik: String, date: String): List<ScheduleItem> {
        val payload = JSONObject()
            .put("thnakademik", thnakademik)
            .put("tanggal", date)
            .toString()
        val root = send(
            path = "perkuliahan/kehadiranbytgl",
            payload = payload,
            accept = ACCEPT_JSON,
            userAgent = "Android KehadiranByTanggal",
            token = token
        )

        if (!root.optBoolean("success", true)) {
            throw ApiException(root.str("message").ifBlank { "Gagal mengambil jadwal" })
        }
        val data = decryptStreams(root) ?: return emptyList()
        val array = data.optJSONArray("data") ?: return emptyList()
        return (0 until array.length())
            .mapNotNull { array.optJSONObject(it) }
            .map { ScheduleItem.fromJson(it) }
    }

    fun submitAttendance(token: String, idruang: String): String {
        val payload = buildAttendancePayload(idruang, localIpAddress(), fetchPublicIp())
        val root = send(
            path = "perkuliahan/insertkehadiran",
            payload = payload,
            accept = ACCEPT_JSON,
            userAgent = "Android insertkehadiran",
            token = token
        )

        val failed = root.has("success") && !root.optBoolean("success", true)
        if (failed) throw ApiException(extractMessage(root))

        val message = decryptStreams(root)?.let { firstMessage(it) }.orEmpty()
        return message.ifBlank { root.str("message").ifBlank { "Presensi berhasil" } }
    }

    internal fun buildAttendancePayload(idruang: String, localIp: String, publicIp: String): String =
        JSONObject()
            .put("versi", API_VERSION)
            .put("idruang", idruang)
            .put("ipakses", localIp)
            .put("lokasi", CAMPUS_LOCATION)
            .put("stsjenisabsensi", "7")
            .put("ippublik", publicIp)
            .put("stsfake", "false")
            .toString()

    fun logout(token: String) {
        formPost(
            path = "login/logout",
            fields = emptyMap(),
            headers = mapOf(
                "Accept" to ACCEPT_FULL_JSON,
                "User-Agent" to "Android Logout",
                "Authorization" to "Bearer $token"
            )
        )
    }

    private fun send(
        path: String,
        payload: String,
        accept: String,
        userAgent: String,
        token: String? = null
    ): JSONObject {
        val headers = buildMap {
            put("Accept", accept)
            put("User-Agent", userAgent)
            if (!token.isNullOrBlank()) put("Authorization", "Bearer $token")
        }
        val result = formPost(path, mapOf("streams" to Crypto.encrypt(payload)), headers)
        if (result.code !in 200..299) {
            throw ApiException(extractError(result.body, result.code), result.code)
        }
        return JSONObject(result.body)
    }

    private fun decryptStreams(root: JSONObject): JSONObject? {
        val streams = root.str("streams")
        if (streams.isBlank()) return null
        return JSONObject(Crypto.decrypt(streams))
    }

    private fun firstMessage(data: JSONObject): String =
        data.str("messages").ifBlank { data.str("message") }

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
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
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
        fetchIpJson()?.let { return it }
        fetchIpPlainText()?.let { return it }
        throw ApiException("Tidak dapat mengambil IP publik")
    }

    private fun fetchIpJson(): String? {
        return runCatching {
            val json = httpGet("https://api.ipify.org/?format=json")
            JSONObject(json).str("ip").trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun fetchIpPlainText(): String? {
        return runCatching {
            httpGet("https://api.ipify.org").trim().takeIf { it.isNotBlank() && !it.contains("<") }
        }.getOrNull()
    }

    private fun localIpAddress(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
            val candidates = Collections.list(interfaces)
                .filter { it.isUp }
                .flatMap { networkInterface ->
                    Collections.list(networkInterface.inetAddresses)
                        .filterIsInstance<Inet4Address>()
                        .filter { !it.isLoopbackAddress }
                        .map { networkInterface.name to it.hostAddress.orEmpty() }
                }
            val preferred = candidates.firstOrNull { (name, _) ->
                name.startsWith("wlan") || name.startsWith("eth")
            } ?: candidates.firstOrNull()
            preferred?.second.orEmpty()
        }.getOrDefault("")
    }

    private fun extractError(body: String, code: Int): String {
        return runCatching {
            val root = JSONObject(body)
            decryptStreams(root)?.let { firstMessage(it) }.orEmpty().ifBlank {
                root.str("message").ifBlank { root.str("msg") }.ifBlank { "HTTP $code" }
            }
        }.getOrDefault("HTTP $code")
    }

    private fun extractMessage(root: JSONObject): String {
        return decryptStreams(root)?.let { firstMessage(it) }.orEmpty()
            .ifBlank { root.str("message") }
            .ifBlank { "Gagal memproses permintaan" }
    }
}
