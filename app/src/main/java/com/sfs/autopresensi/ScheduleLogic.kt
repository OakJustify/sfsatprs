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
    private val START_TIME_PATTERN = Regex("(\\d{1,2})[:.](\\d{2})")

    fun today(): String = LocalDate.now(JAKARTA).format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun parseStartTime(jamperkuliahan: String): LocalTime? {
        val startPart = jamperkuliahan
            .replace("WIB", "", ignoreCase = true)
            .trim()
            .split("-", limit = 2)
            .firstOrNull()
            ?.trim()
            ?: return null

        val match = START_TIME_PATTERN.find(startPart) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
    }

    fun formatStartTime(jamperkuliahan: String): String =
        parseStartTime(jamperkuliahan)?.format(TIME_FORMAT) ?: jamperkuliahan

    fun classKey(date: String, item: ScheduleItem): String {
        val classId = item.idkelas.ifBlank { item.ridkelas }
        val time = parseStartTime(item.jamperkuliahan)?.format(TIME_FORMAT) ?: item.jamperkuliahan.trim()
        return "$date|$classId|${item.attendanceRoomId}|$time"
    }

    fun triggerAtMillis(date: String, item: ScheduleItem): Long? {
        val start = parseStartTime(item.jamperkuliahan) ?: return null
        return runCatching {
            LocalDate.parse(date).atTime(start).atZone(JAKARTA).toInstant().toEpochMilli()
        }.getOrNull()
    }

    fun toJson(items: List<ScheduleItem>): String {
        val array = JSONArray()
        items.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    fun fromJson(json: String): List<ScheduleItem> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length())
                .mapNotNull { array.optJSONObject(it) }
                .map { ScheduleItem.fromJson(it) }
        }.getOrDefault(emptyList())
    }

    fun sortedByStartTime(items: List<ScheduleItem>): List<ScheduleItem> =
        items.sortedBy { parseStartTime(it.jamperkuliahan) ?: LocalTime.MAX }

    fun shortDayName(dayOfWeek: java.time.DayOfWeek): String = when (dayOfWeek) {
        java.time.DayOfWeek.MONDAY -> "Sen"
        java.time.DayOfWeek.TUESDAY -> "Sel"
        java.time.DayOfWeek.WEDNESDAY -> "Rab"
        java.time.DayOfWeek.THURSDAY -> "Kam"
        java.time.DayOfWeek.FRIDAY -> "Jum"
        java.time.DayOfWeek.SATURDAY -> "Sab"
        java.time.DayOfWeek.SUNDAY -> "Min"
    }

    fun isPending(date: String, item: ScheduleItem, prefs: Prefs): Boolean =
        !item.attended && !prefs.isSubmitted(classKey(date, item))

    fun findMatchingClass(
        items: List<ScheduleItem>,
        date: String,
        key: String,
        idkelas: String,
        room: String
    ): ScheduleItem? {
        val exact = items.firstOrNull { classKey(date, it) == key }
        if (exact != null) return exact
        if (idkelas.isBlank() || room.isBlank()) return null
        val sameClassAndRoom = items.filter {
            (it.idkelas == idkelas || it.ridkelas == idkelas) && it.attendanceRoomId == room
        }
        return sameClassAndRoom.singleOrNull()
    }

    fun firstPendingClass(
        items: List<ScheduleItem>,
        date: String,
        prefs: Prefs,
        notBeforeMillis: Long
    ): ScheduleItem? = firstPendingClass(items, date, prefs.submittedKeys, notBeforeMillis)

    fun firstPendingClass(
        items: List<ScheduleItem>,
        date: String,
        submittedKeys: Set<String>,
        notBeforeMillis: Long
    ): ScheduleItem? = sortedByStartTime(items).firstOrNull { item ->
        if (item.attended || classKey(date, item) in submittedKeys) return@firstOrNull false
        val startAt = triggerAtMillis(date, item) ?: return@firstOrNull false
        startAt >= notBeforeMillis
    }
}
