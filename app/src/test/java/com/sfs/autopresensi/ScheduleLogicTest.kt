package com.sfs.autopresensi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class ScheduleLogicTest {

    private fun item(
        idkelas: String = "K1",
        ridruang: String = "R1",
        idruang: String = "IR1",
        jam: String = "07:30-09:10 WIB",
        waktu: String = ""
    ) = ScheduleItem(
        idkelas = idkelas,
        ridkelas = "RK1",
        idruang = idruang,
        ridruang = ridruang,
        namakelas = "A",
        namamatakuliah = "Algoritma",
        namaruang = "R1-Gedung",
        jamperkuliahan = jam,
        tglperkuliahan = "2026-12-22",
        tglabsen = "",
        waktukehadiran = waktu,
        jurnal = "",
        linkmmp = "",
        kelompokkegiatanmatakuliah = ""
    )

    @Test
    fun parsesStartTimeFormats() {
        assertEquals(LocalTime.of(7, 30), ScheduleLogic.parseStartTime("07:30-09:10 WIB"))
        assertEquals(LocalTime.of(13, 0), ScheduleLogic.parseStartTime("13:00 - 14:40"))
        assertEquals(LocalTime.of(8, 5), ScheduleLogic.parseStartTime("08.05-09.45 WIB"))
        assertNull(ScheduleLogic.parseStartTime(""))
        assertNull(ScheduleLogic.parseStartTime("tidak ada jam"))
    }

    @Test
    fun triggerTimeIsJakartaTime() {
        val trigger = ScheduleLogic.triggerAtMillis("2026-12-22", item())
        val expected = java.time.LocalDate.parse("2026-12-22")
            .atTime(7, 30)
            .atZone(ScheduleLogic.JAKARTA)
            .toInstant()
            .toEpochMilli()
        assertEquals(expected, trigger)
    }

    @Test
    fun classKeyUsesDateClassRoomAndStartTime() {
        val a = item()
        val b = item(idruang = "OTHER") // ridruang wins, so same key
        assertEquals(ScheduleLogic.classKey("2026-12-22", a), ScheduleLogic.classKey("2026-12-22", b))
        val c = item(ridruang = "R2")
        assertTrue(ScheduleLogic.classKey("2026-12-22", a) != ScheduleLogic.classKey("2026-12-22", c))
    }

    @Test
    fun attendanceRoomIdFallsBackToIdRuang() {
        assertEquals("R1", item().attendanceRoomId)
        assertEquals("IR1", item(ridruang = "").attendanceRoomId)
    }

    @Test
    fun attendedFlagDetectsPresent() {
        assertTrue(item(waktu = "07:31:00.000").attended)
        assertTrue(!item(waktu = "").attended)
        assertTrue(!item(waktu = "null").attended)
    }

    @Test
    fun scheduleJsonRoundTrip() {
        val list = listOf(item(), item(idkelas = "K2", ridruang = "R2", jam = "09:30-11:10 WIB"))
        val restored = ScheduleLogic.fromJson(ScheduleLogic.toJson(list))
        assertEquals(2, restored.size)
        assertEquals("K1", restored[0].idkelas)
        assertEquals("R2", restored[1].attendanceRoomId)
        assertEquals(list[1].jamperkuliahan, restored[1].jamperkuliahan)
        assertNotNull(ScheduleLogic.triggerAtMillis("2026-12-22", restored[1]))
    }

    @Test
    fun rejectsOutOfRangeStartTime() {
        assertNull(ScheduleLogic.parseStartTime("25:00-26:00 WIB"))
        assertNull(ScheduleLogic.parseStartTime("07:99-09:00 WIB"))
        assertEquals("07:30", ScheduleLogic.formatStartTime("07:30 - 09:10 WIB"))
    }

    @Test
    fun classMatchUsesExactKeyFirstAndRejectsAmbiguousFallback() {
        val morning = item(idkelas = "K1", ridruang = "R1", jam = "07:30-09:10 WIB")
        val afternoon = item(idkelas = "K1", ridruang = "R2", jam = "13:00-14:40 WIB")
        val items = listOf(morning, afternoon)

        val morningKey = ScheduleLogic.classKey("2026-12-22", morning)
        assertEquals(morning, ScheduleLogic.findMatchingClass(items, "2026-12-22", morningKey, "K1", "R1"))

        // Key no longer matches and the room does not match either: refuse to guess.
        assertNull(ScheduleLogic.findMatchingClass(items, "2026-12-22", "other-key", "K1", "R3"))

        // Single class-id fallback must also match the room, otherwise it is rejected.
        assertEquals(morning, ScheduleLogic.findMatchingClass(listOf(morning), "2026-12-22", "other-key", "K1", "R1"))
        assertNull(ScheduleLogic.findMatchingClass(listOf(morning), "2026-12-22", "other-key", "K1", "R2"))
    }

    @Test
    fun firstPendingClassSkipsPastMalformedAndSubmittedRows() {
        val malformed = item(idkelas = "BAD", ridruang = "R9", jam = "TBA")
        val past = item(idkelas = "K1", ridruang = "R1", jam = "07:30-09:10 WIB")
        val next = item(idkelas = "K2", ridruang = "R2", jam = "13:00-14:40 WIB")
        val date = "2026-12-22"
        val now = ScheduleLogic.triggerAtMillis(date, past)!! + 20 * 60_000L

        val result = ScheduleLogic.firstPendingClass(
            items = listOf(malformed, past, next),
            date = date,
            submittedKeys = emptySet(),
            notBeforeMillis = now - 15 * 60_000L
        )
        assertEquals("K2", result?.idkelas)
        assertNull(
            ScheduleLogic.firstPendingClass(
                items = listOf(next),
                date = date,
                submittedKeys = setOf(ScheduleLogic.classKey(date, next)),
                notBeforeMillis = 0L
            )
        )
    }

    @Test
    fun parseTimeRangeAndSessionKey() {
        assertEquals(LocalTime.of(7, 30), ScheduleLogic.parseTimeRange("07:30-09:10 WIB")?.first)
        assertEquals(LocalTime.of(9, 10), ScheduleLogic.parseTimeRange("07:30-09:10 WIB")?.second)
        assertEquals("07:30-09:10", ScheduleLogic.timeRangeKey("07:30 - 09:10 WIB"))
        assertNull(ScheduleLogic.timeRangeKey("07:30"))
        // 2026-12-22 is a Tuesday (2).
        assertEquals(2, ScheduleLogic.weekdayOfDate("2026-12-22"))
        assertEquals("2|07:30-09:10", ScheduleLogic.sessionKey("2026-12-22", item()))
    }

    @Test
    fun selectionByClassIdOrDaySession() {
        val date = "2026-12-22"
        val morning = item(idkelas = "K1", ridruang = "R1", jam = "08:50-10:30 WIB")
        val afternoon = item(idkelas = "K1", ridruang = "R2", jam = "15:10-17:00 WIB")

        // Empty selection disables auto attendance for every class.
        assertTrue(!ScheduleLogic.isSelectedForAuto(date, morning, emptySet(), emptySet()))

        // Method 1: idkelas matches both sessions of the class.
        assertTrue(ScheduleLogic.isSelectedForAuto(date, morning, setOf("K1"), emptySet()))
        assertTrue(ScheduleLogic.isSelectedForAuto(date, afternoon, setOf("K1"), emptySet()))

        // Method 2: weekday + session matches only the chosen time slot.
        val morningSession = ScheduleLogic.sessionKey(date, morning)!!
        val selectedSessions = setOf(morningSession)
        assertTrue(ScheduleLogic.isSelectedForAuto(date, morning, emptySet(), selectedSessions))
        assertTrue(!ScheduleLogic.isSelectedForAuto(date, afternoon, emptySet(), selectedSessions))

        // A different weekday with the same time range does not match.
        assertTrue(!ScheduleLogic.isSelectedForAuto("2026-12-23", morning, emptySet(), selectedSessions))
    }

    @Test
    fun unselectedClassesAreNotAutoEligible() {
        val date = "2026-12-22"
        val selected = item(idkelas = "K1", ridruang = "R1", jam = "08:50-10:30 WIB")
        val other = item(idkelas = "K2", ridruang = "R2", jam = "15:10-17:00 WIB")
        val selectedIds = setOf("K1")

        assertTrue(ScheduleLogic.isSelectedForAuto(date, selected, selectedIds, emptySet()))
        assertTrue(!ScheduleLogic.isSelectedForAuto(date, other, selectedIds, emptySet()))
        assertTrue(!ScheduleLogic.isSelectedForAuto(date, other, emptySet(), emptySet()))
    }
}
