package com.sfs.autopresensi

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class Prefs(context: Context) {
    private val sp = context.applicationContext
        .getSharedPreferences("sfs_auto_prefs", Context.MODE_PRIVATE)

    var token: String
        get() = sp.getString("token", "") ?: ""
        set(value) = sp.edit().putString("token", value).apply()

    var nim: String
        get() = sp.getString("nim", "") ?: ""
        set(value) = sp.edit().putString("nim", value).apply()

    var nama: String
        get() = sp.getString("nama", "") ?: ""
        set(value) = sp.edit().putString("nama", value).apply()

    var username: String
        get() = sp.getString("username", "") ?: ""
        set(value) = sp.edit().putString("username", value).apply()

    var thnakademik: String
        get() = sp.getString("thnakademik", "") ?: ""
        set(value) = sp.edit().putString("thnakademik", value).apply()

    var autoEnabled: Boolean
        get() = sp.getBoolean("auto_enabled", false)
        set(value) = sp.edit().putBoolean("auto_enabled", value).apply()

    var lastScheduleDate: String
        get() = sp.getString("last_schedule_date", "") ?: ""
        set(value) = sp.edit().putString("last_schedule_date", value).apply()

    var lastScheduleJson: String
        get() = sp.getString("last_schedule_json", "") ?: ""
        set(value) = sp.edit().putString("last_schedule_json", value).apply()

    var submittedKeys: Set<String>
        get() = sp.getStringSet("submitted_keys", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("submitted_keys", value).apply()

    var scheduledKeys: Set<String>
        get() = sp.getStringSet("scheduled_keys", emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet("scheduled_keys", value).apply()

    fun markSubmitted(key: String) {
        submittedKeys = submittedKeys + key
    }

    fun isSubmitted(key: String): Boolean = submittedKeys.contains(key)

    fun log(message: String) {
        val fmt = SimpleDateFormat("dd-MM HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Jakarta")
        }
        val entry = "${fmt.format(Date())}  $message"
        val old = sp.getString("logs", "") ?: ""
        val lines = (sequenceOf(entry) + old.lineSequence())
            .filter { it.isNotBlank() }
            .take(120)
            .toList()
        sp.edit().putString("logs", lines.joinToString("\n")).apply()
    }

    fun logs(): String = sp.getString("logs", "") ?: ""

    fun clearSession() {
        sp.edit()
            .remove("token")
            .remove("nim")
            .remove("nama")
            .remove("username")
            .remove("thnakademik")
            .remove("last_schedule_json")
            .remove("last_schedule_date")
            .remove("scheduled_keys")
            .remove("submitted_keys")
            .apply()
    }
}
