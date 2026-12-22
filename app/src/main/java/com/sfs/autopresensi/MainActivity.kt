package com.sfs.autopresensi

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var btnLogout: Button
    private lateinit var swAuto: Switch
    private lateinit var tvStatus: TextView
    private lateinit var tvPermission: TextView
    private lateinit var tvSchedule: TextView
    private lateinit var tvLogs: TextView

    private val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)

        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnLogout = findViewById(R.id.btnLogout)
        swAuto = findViewById(R.id.swAuto)
        tvStatus = findViewById(R.id.tvStatus)
        tvPermission = findViewById(R.id.tvPermission)
        tvSchedule = findViewById(R.id.tvSchedule)
        tvLogs = findViewById(R.id.tvLogs)

        etUsername.setText(prefs.username)
        swAuto.isChecked = prefs.autoEnabled

        btnLogin.setOnClickListener { doLogin() }
        btnLogout.setOnClickListener { doLogout() }

        swAuto.setOnCheckedChangeListener { _, checked ->
            prefs.autoEnabled = checked
            if (checked) {
                requestExactAlarmPermissionIfNeeded()
                executor.execute {
                    Scheduler.syncFromNetwork(applicationContext)
                    runOnUiThread { refreshUi() }
                }
            } else {
                Scheduler.cancelAll(applicationContext)
                prefs.log("Auto presensi dimatikan")
                refreshUi()
            }
        }

        findViewById<Button>(R.id.btnSync).setOnClickListener {
            if (prefs.token.isBlank()) {
                tvStatus.text = "Login terlebih dahulu"
                return@setOnClickListener
            }
            tvStatus.text = "Menyinkronkan..."
            executor.execute {
                val message = Scheduler.syncFromNetwork(applicationContext)
                runOnUiThread {
                    tvStatus.text = message
                    refreshUi()
                }
            }
        }

        findViewById<Button>(R.id.btnPermissions).setOnClickListener {
            requestNotificationPermission()
            requestExactAlarmPermissionIfNeeded()
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun doLogin() {
        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString()
        if (username.isBlank() || password.isBlank()) {
            tvStatus.text = "Username dan password wajib diisi"
            return
        }
        btnLogin.isEnabled = false
        tvStatus.text = "Login..."

        executor.execute {
            try {
                val session = ApiClient.login(username, password)
                prefs.token = session.token
                prefs.nim = session.nim
                prefs.nama = session.nama
                prefs.thnakademik = session.thnakademik
                prefs.username = username
                prefs.log("Login berhasil: ${session.nama} (${session.nim})")
                val message = Scheduler.syncFromNetwork(applicationContext)
                runOnUiThread {
                    btnLogin.isEnabled = true
                    etPassword.setText("")
                    tvStatus.text = "Login berhasil: ${session.nama}. $message"
                    refreshUi()
                }
            } catch (e: Exception) {
                prefs.log("Login gagal: ${e.message ?: e.javaClass.simpleName}")
                runOnUiThread {
                    btnLogin.isEnabled = true
                    tvStatus.text = "Login gagal: ${e.message ?: e.javaClass.simpleName}"
                    refreshUi()
                }
            }
        }
    }

    private fun doLogout() {
        Scheduler.cancelAll(applicationContext)
        prefs.autoEnabled = false
        prefs.clearSession()
        swAuto.isChecked = false
        prefs.log("Logout")
        refreshUi()
    }

    private fun refreshUi() {
        val loggedIn = prefs.token.isNotBlank()
        if (loggedIn) {
            tvStatus.text = "Login: ${prefs.nama} (${prefs.nim})\nTahun akademik: ${prefs.thnakademik}"
            btnLogout.visibility = android.view.View.VISIBLE
            btnLogin.text = "Login Ulang"
        } else {
            tvStatus.text = "Belum login"
            btnLogout.visibility = android.view.View.GONE
            btnLogin.text = "Login"
        }

        val exactOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else {
            true
        }
        val notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        tvPermission.text = "Notifikasi: ${if (notifOk) "diizinkan" else "belum diizinkan"}  •  Alarm tepat: ${if (exactOk) "diizinkan" else "belum diizinkan (pakai mode perkiraan)"}"

        val today = ScheduleLogic.today()
        val scheduleText = if (prefs.lastScheduleDate == today && prefs.lastScheduleJson.isNotBlank()) {
            val items = ScheduleLogic.fromJson(prefs.lastScheduleJson)
            if (items.isEmpty()) {
                "Tidak ada jadwal untuk $today"
            } else {
                items.sortedBy { ScheduleLogic.parseStartTime(it.jamperkuliahan) ?: java.time.LocalTime.MAX }
                    .joinToString("\n\n") { ScheduleLogic.displayLine(today, it, prefs) }
            }
        } else {
            "Belum ada data untuk $today. Login lalu sinkronkan."
        }
        tvSchedule.text = scheduleText

        val logs = prefs.logs()
        tvLogs.text = logs.ifBlank { "-" }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }

    private fun requestExactAlarmPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
            if (!alarmManager.canScheduleExactAlarms()) {
                try {
                    startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:$packageName")
                        }
                    )
                } catch (_: Exception) {
                    // Device without that settings screen; fall back to inexact alarms.
                }
            }
        }
    }
}
