package com.sfs.autopresensi

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiClientTest {
    @Test
    fun attendancePayloadMatchesReferenceFields() {
        val payload = JSONObject(ApiClient.buildAttendancePayload("R-101", "10.0.0.7", "203.0.113.9"))

        assertEquals("MasFana", payload.getString("versi"))
        assertEquals("R-101", payload.getString("idruang"))
        assertEquals("10.0.0.7", payload.getString("ipakses"))
        assertEquals("113.7210177,-8.1621359", payload.getString("lokasi"))
        assertEquals("7", payload.getString("stsjenisabsensi"))
        assertEquals("203.0.113.9", payload.getString("ippublik"))
        assertEquals("false", payload.getString("stsfake"))
    }

    @Test
    fun authErrorsAreRecognizedByStatusCode() {
        assertTrue(ApiException("expired", 401).isAuthError())
        assertFalse(ApiException("forbidden", 403).isAuthError())
        assertFalse(ApiException("server error", 500).isAuthError())
        assertFalse(ApiException("no status").isAuthError())
    }
}
