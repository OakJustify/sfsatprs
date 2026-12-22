package com.sfs.autopresensi

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object ScheduleLogic {
    val JAKARTA: ZoneId = ZoneId.of("Asia/Jakarta")
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun today(): String = LocalDate.now(JAKARTA).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun parseStartTime(jamperkuliahan: String): LocalTime? {
        val cleaned = jamperkuliahan.replace("WIB", "", ignoreCase = true).trim()
        val startPart = cleaned.split("-", limit = 2).firstOrNull()?.trim() ?: return null
        val match = Regex("(\\d{1,2})[:.](\\d{2})").find(startPart) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }

    fun classKey(date: String, item: ScheduleItem): String {
        val time = parseStartTime(item.jamperkuliahan)?.format(TIME_FORMAT)
            ?: item.jamperkuliahan.trim()
        val classId = item.idkelas.ifBlank { item.ridkelas }
        return "$date|$classId|${item.attendanceRoomId}|$time"
    }

    fun triggerAtMillis(date: String, item: ScheduleItem): Long? {
        val start = parseStartTime(item.jamperkuliahan) ?: return null
        return try {
            LocalDate.parse(date).atTime(start).atZone(JAKARTA).toInstant().toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }

    fun toJson(items: List<ScheduleItem>): String {
        val array = JSONArray()
        items.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    fun fromJson(json: String): List<ScheduleItem> {
        if (json.isBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            val result = ArrayList<ScheduleItem>(array.length())
            for (i in 0 until array.length()) {
                array.optJSONObject(i)?.let { result.add(ScheduleItem.fromJson(it)) }
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun displayLine(date: String, item: ScheduleItem, prefs: Prefs): String {
        val start = parseStartTime(item.jamperkuliahan)?.format(TIME_FORMAT) ?: item.jamperkuliahan
        val key = classKey(date, item)
        val status = when {
            item.attended -> "SUDAH PRESENSI"
            prefs.isSubmitted(key) -> "TERKIRIM"
            else -> "MENUNGGU"
        }
        val room = item.namaruang.ifBlank { item.attendanceRoomId }
        return "• $start  ${item.namamatakuliah}\n  Kelas: ${item.namakelas}\n  Ruang: $room (id ${item.attendanceRoomId})\n  Status: $status"
    }
}
