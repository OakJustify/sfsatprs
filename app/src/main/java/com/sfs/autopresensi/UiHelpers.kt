package com.sfs.autopresensi

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.switchmaterial.SwitchMaterial

/** Shared UI helpers used across activities. */

fun ImageView.loadAvatar(encodedPhoto: String) {
    val bitmap = if (encodedPhoto.isBlank()) {
        null
    } else {
        runCatching {
            val raw = encodedPhoto.substringAfter(",", encodedPhoto)
            val bytes = Base64.decode(raw, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
    if (bitmap == null) {
        setImageResource(R.drawable.ic_profile)
    } else {
        setImageBitmap(bitmap)
    }
}

fun AppCompatActivity.showLogsDialog(prefs: Prefs) {
    AlertDialog.Builder(this)
        .setTitle("Log Aktivitas")
        .setMessage(prefs.logs().ifBlank { "-" })
        .setPositiveButton("Tutup", null)
        .show()
}

fun AppCompatActivity.showToast(message: String, long: Boolean = false) {
    Toast.makeText(this, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

fun SwitchMaterial.bindSwitch(checked: Boolean, onChanged: (Boolean) -> Unit) {
    setOnCheckedChangeListener(null)
    isChecked = checked
    setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
}

/** Returns true when the activity should stop because the user was redirected to login. */
fun AppCompatActivity.redirectToLoginIfNeeded(prefs: Prefs): Boolean {
    if (prefs.token.isNotBlank()) return false
    startActivity(Intent(this, LoginActivity::class.java))
    finish()
    return true
}

/** Clears session and scheduling when the server rejects the token. */
fun handleAuthFailure(context: Context, prefs: Prefs, error: Throwable): Boolean {
    if (!error.isAuthError()) return false
    prefs.autoEnabled = false
    prefs.clearSession()
    prefs.log("Sesi login berakhir, silakan login ulang")
    Scheduler.cancelAll(context)
    return true
}

fun AppCompatActivity.handleAuthError(prefs: Prefs, error: Throwable): Boolean {
    if (!handleAuthFailure(applicationContext, prefs, error)) return false
    startActivity(Intent(this, LoginActivity::class.java))
    finish()
    return true
}

fun AppCompatActivity.setupBottomNav(nav: BottomNavigationView, currentItemId: Int) {
    nav.selectedItemId = currentItemId
    nav.setOnItemSelectedListener { item ->
        item.itemId == currentItemId || navigateToTab(item.itemId)
    }
}

private fun AppCompatActivity.navigateToTab(itemId: Int): Boolean {
    val destination = when (itemId) {
        R.id.nav_home -> MainActivity::class.java
        R.id.nav_presensi -> PresensiActivity::class.java
        R.id.nav_akun -> AkunActivity::class.java
        else -> return false
    }
    startActivity(Intent(this, destination))
    if (this is MainActivity) return false
    finish()
    return true
}

/** Runs a schedule sync in the background and reports the result on the UI thread. */
fun AppCompatActivity.syncSchedule(
    prefs: Prefs,
    onStart: (String) -> Unit = {},
    onDone: (String) -> Unit
) {
    if (prefs.token.isBlank()) {
        onDone("Login terlebih dahulu")
        return
    }
    onStart("Menyinkronkan jadwal...")
    Async.run({ Scheduler.syncFromNetwork(applicationContext) }) { result ->
        val message = result.getOrElse { "Sinkron gagal: ${it.shortMessage()}" }
        if (redirectToLoginIfNeeded(prefs)) return@run
        onDone(message)
    }
}

/** Applies the auto-attendance switch: enabling requests permissions and syncs the schedule. */
fun AppCompatActivity.setAutoEnabled(
    prefs: Prefs,
    enabled: Boolean,
    onStart: (String) -> Unit = {},
    onDone: (String) -> Unit
) {
    if (enabled && !prefs.hasAutoSelection) {
        prefs.autoEnabled = false
        onDone("Pilih minimal satu kelas atau hari/sesi terlebih dahulu")
        return
    }
    prefs.autoEnabled = enabled
    if (!enabled) {
        Scheduler.cancelAll(applicationContext)
        prefs.log("Auto presensi dimatikan")
        onDone("Auto presensi dimatikan")
        return
    }
    AppPermissions.request(this)
    syncSchedule(prefs, onStart, onDone)
}

/** Handles the shared manual-submit flow for both the schedule list and the presensi screen. */
object AttendanceSubmitter {
    fun submit(
        prefs: Prefs,
        date: String,
        item: ScheduleItem,
        onDone: (Result<String>) -> Unit
    ) {
        if (prefs.token.isBlank()) {
            onDone(Result.failure(ApiException("Belum login")))
            return
        }
        Async.run({ ApiClient.submitAttendance(prefs.token, item.attendanceRoomId) }) { result ->
            result.onSuccess { message ->
                prefs.markSubmitted(ScheduleLogic.classKey(date, item))
                prefs.log("Presensi manual ${item.namamatakuliah}: $message")
            }.onFailure { error ->
                prefs.log("Presensi manual gagal: ${error.shortMessage()}")
            }
            onDone(result)
        }
    }
}
