package com.sfs.autopresensi

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.switchmaterial.SwitchMaterial

class PresensiActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var swAuto: SwitchMaterial
    private lateinit var tvPermission: TextView
    private lateinit var tvLogs: TextView
    private lateinit var tvAutoStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_presensi)
        prefs = Prefs(this)

        bindViews()
        bindAutoSwitch()
        bindButtons()
        setupBottomNav(findViewById<BottomNavigationView>(R.id.bottomNavView_bar), R.id.nav_presensi)
        refreshUi()
    }


    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        AppPermissions.onPermissionResult(this)
    }

    override fun onResume() {
        super.onResume()
        if (redirectToLoginIfNeeded(prefs)) return
        refreshUi()
    }

    private fun bindViews() {
        swAuto = findViewById(R.id.swAuto)
        tvPermission = findViewById(R.id.tvPermission)
        tvLogs = findViewById(R.id.tvLogs)
        tvAutoStatus = findViewById(R.id.tvAutoStatus)
    }

    private fun bindAutoSwitch() {
        swAuto.bindSwitch(prefs.autoEnabled) { enabled -> applyAutoSwitch(enabled) }
    }

    private fun applyAutoSwitch(enabled: Boolean) {
        if (enabled && !prefs.hasAutoSelection) {
            swAuto.bindSwitch(false) { applyAutoSwitch(it) }
            showToast("Pilih kelas atau hari/sesi terlebih dahulu")
            return
        }
        setAutoEnabled(
            prefs = prefs,
            enabled = enabled,
            onStart = { tvAutoStatus.text = it },
            onDone = {
                tvAutoStatus.text = it
                refreshUi()
            }
        )
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.btnSync).setOnClickListener {
            syncSchedule(prefs, onStart = { tvAutoStatus.text = it }) {
                tvAutoStatus.text = it
                refreshUi()
            }
        }
        findViewById<Button>(R.id.btnPermissions).setOnClickListener { AppPermissions.request(this) }
        findViewById<Button>(R.id.btnSelectClasses).setOnClickListener {
            startActivity(Intent(this, AutoSelectionActivity::class.java))
        }
        findViewById<View>(R.id.fb_qr_code).setOnClickListener { confirmNearestPendingClass() }
        findViewById<View>(R.id.file_qr_code).setOnClickListener { showLogsDialog(prefs) }
        findViewById<View>(R.id.im_log_offline).setOnClickListener { showLogsDialog(prefs) }
    }

    private fun refreshUi() {
        swAuto.bindSwitch(prefs.autoEnabled) { enabled -> applyAutoSwitch(enabled) }
        tvPermission.text = AppPermissions.summary(this)
        val state = if (prefs.autoEnabled) "Aktif" else "Nonaktif"
        val selection = "${prefs.selectedClassIds.size} ID kelas • ${prefs.selectedSessions.size} hari/sesi"
        tvAutoStatus.text = "$state • $selection • presensi otomatis saat jam mulai kelas"
        tvLogs.text = prefs.logs().lineSequence().take(5).joinToString("\n").ifBlank { "-" }
    }

    private fun confirmNearestPendingClass() {
        val date = ScheduleLogic.today()
        val items = if (prefs.hasStoredScheduleFor(date)) {
            ScheduleLogic.fromJson(prefs.lastScheduleJson)
        } else {
            emptyList()
        }
        val graceMillis = 15 * 60 * 1000L
        val target = ScheduleLogic.firstPendingClass(
            items = items,
            date = date,
            prefs = prefs,
            notBeforeMillis = System.currentTimeMillis() - graceMillis
        )
        if (target == null) {
            showToast("Tidak ada kelas yang perlu dipresensi hari ini")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Presensi ${target.namamatakuliah}")
            .setMessage("Kirim presensi sekarang untuk ${target.namamatakuliah} (ruang ${target.attendanceRoomId})?")
            .setPositiveButton("Ya, Kirim") { _, _ -> submitManualPresensi(date, target) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun submitManualPresensi(date: String, item: ScheduleItem) {
        AttendanceSubmitter.submit(prefs, date, item) { result ->
            result
                .onSuccess { showToast(it, long = true) }
                .onFailure { error ->
                    if (!handleAuthError(prefs, error)) showToast("Gagal: ${error.shortMessage()}")
                }
            refreshUi()
        }
    }
}
