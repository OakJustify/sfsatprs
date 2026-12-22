package com.sfs.autopresensi

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class Prefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("sfs_auto_prefs", Context.MODE_PRIVATE)

    private fun string(key: String): String = sp.getString(key, "") ?: ""
    private fun putString(key: String, value: String) = sp.edit().putString(key, value).apply()

    var token: String
        get() = string("token")
        set(value) = putString("token", value)

    var nim: String
        get() = string("nim")
        set(value) = putString("nim", value)

    var nama: String
        get() = string("nama")
        set(value) = putString("nama", value)

    var username: String
        get() = string("username")
        set(value) = putString("username", value)

    var thnakademik: String
        get() = string("thnakademik")
        set(value) = putString("thnakademik", value)

    var fakultas: String
        get() = string("fakultas")
        set(value) = putString("fakultas", value)

    var prodi: String
        get() = string("prodi")
        set(value) = putString("prodi", value)

    var foto: String
        get() = string("foto")
        set(value) = putString("foto", value)

    var autoEnabled: Boolean
        get() = sp.getBoolean("auto_enabled", false)
        set(value) = sp.edit().putBoolean("auto_enabled", value).apply()

    var lastScheduleDate: String
        get() = string("last_schedule_date")
        set(value) = putString("last_schedule_date", value)

    var lastScheduleJson: String
        get() = string("last_schedule_json")
        set(value) = putString("last_schedule_json", value)

    var submittedKeys: Set<String>
        get() = sp.getStringSet("submitted_keys", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("submitted_keys", value).apply()

    var scheduledKeys: Set<String>
        get() = sp.getStringSet("scheduled_keys", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("scheduled_keys", value).apply()

    var selectedClassIds: Set<String>
        get() = sp.getStringSet("selected_class_ids", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("selected_class_ids", value).apply()

    var selectedSessions: Set<String>
        get() = sp.getStringSet("selected_sessions", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("selected_sessions", value).apply()

    val hasAutoSelection: Boolean
        get() = selectedClassIds.isNotEmpty() || selectedSessions.isNotEmpty()

    fun isSelectedForAuto(date: String, item: ScheduleItem): Boolean =
        ScheduleLogic.isSelectedForAuto(date, item, selectedClassIds, selectedSessions)

    fun markSubmitted(key: String) {
        synchronized(lock) {
            val today = ScheduleLogic.today()
            submittedKeys = (submittedKeys + key)
                .filter { it.substringBefore('|') >= today }
                .toSet()
        }
    }

    fun isSubmitted(key: String): Boolean = key in submittedKeys

    fun hasStoredScheduleFor(date: String): Boolean =
        lastScheduleDate == date && lastScheduleJson.isNotBlank()

    fun saveSession(session: LoginSession, username: String) {
        sp.edit()
            .putString("token", session.token)
            .putString("nim", session.nim)
            .putString("nama", session.nama)
            .putString("thnakademik", session.thnakademik)
            .putString("fakultas", session.fakultas)
            .putString("prodi", session.prodi)
            .putString("foto", session.foto)
            .putString("username", username)
            .apply()
    }

    fun log(message: String) {
        synchronized(lock) {
            val format = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Asia/Jakarta")
            }
            val entry = "${format.format(Date())}  $message"
            val lines = (sequenceOf(entry) + logs().lineSequence())
                .filter { it.isNotBlank() }
                .take(120)
                .toList()
            putString("logs", lines.joinToString("\n"))
        }
    }

    fun logs(): String = string("logs")

    fun clearSession() {
        synchronized(lock) {
            sp.edit()
                .remove("token")
                .remove("nim")
                .remove("nama")
                .remove("username")
                .remove("thnakademik")
                .remove("fakultas")
                .remove("prodi")
                .remove("foto")
                .remove("last_schedule_json")
                .remove("last_schedule_date")
                .remove("scheduled_keys")
                .remove("submitted_keys")
                .remove("selected_class_ids")
                .remove("selected_sessions")
                .remove("logs")
                .apply()
        }
    }

    companion object {
        private val lock = Any()
    }
}
