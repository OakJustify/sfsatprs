package com.sfs.autopresensi

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.switchmaterial.SwitchMaterial

class AkunActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var swAuto: SwitchMaterial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_akun)
        prefs = Prefs(this)

        swAuto = findViewById(R.id.swAutoAkun)
        bindAutoSwitch()
        bindRows()
        setupBottomNav(findViewById<BottomNavigationView>(R.id.bottomNavView_bar), R.id.nav_akun)
        refreshProfile()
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
        refreshProfile()
    }

    private fun bindAutoSwitch() {
        swAuto.bindSwitch(prefs.autoEnabled) { enabled ->
            if (enabled && !prefs.hasAutoSelection) {
                swAuto.bindSwitch(false) { bindAutoSwitch() }
                showToast("Pilih kelas atau hari/sesi terlebih dahulu")
                return@bindSwitch
            }
            setAutoEnabled(prefs, enabled, onDone = { showToast(it) })
        }
    }

    private fun bindRows() {
        bindClick(R.id.row_izin) { AppPermissions.request(this) }
        bindClick(R.id.row_select_classes) {
            startActivity(Intent(this, AutoSelectionActivity::class.java))
        }
        bindClick(R.id.row_sync) { syncSchedule(prefs, onDone = { showToast(it, long = true) }) }
        bindClick(R.id.row_log) { showLogsDialog(prefs) }
        bindClick(R.id.ll_logout) { confirmLogout() }
    }

    private fun bindClick(viewId: Int, action: () -> Unit) {
        findViewById<View>(viewId).setOnClickListener { action() }
    }

    private fun refreshProfile() {
        bindText(R.id.tv_nama_mahasiswa, prefs.nama)
        bindText(R.id.tv_nim_mahasiswa, prefs.nim)
        bindText(R.id.tv_prodi, prefs.prodi)
        bindText(R.id.tv_fakultas, prefs.fakultas)
        bindText(R.id.tv_thnakademik, prefs.thnakademik)
        findViewById<ImageView>(R.id.image_profile).loadAvatar(prefs.foto)
        bindAutoSwitch()
    }

    private fun bindText(viewId: Int, value: String) {
        findViewById<TextView>(viewId).text = value.ifBlank { "-" }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle("Logout")
            .setMessage("Keluar dari akun dan matikan auto presensi?")
            .setPositiveButton("Logout") { _, _ -> logout() }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun logout() {
        val token = prefs.token
        Scheduler.cancelAll(applicationContext)
        prefs.autoEnabled = false
        prefs.clearSession()
        if (token.isNotBlank()) {
            Async.run({ runCatching { ApiClient.logout(token) } }) { }
        }
        startActivity(Intent(this, LoginActivity::class.java))
        finish()
    }
}
