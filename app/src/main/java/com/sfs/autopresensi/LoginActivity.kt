package com.sfs.autopresensi

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Blue login screen modeled on the reference app's activity_login.xml. */
class LoginActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var tvShowHide: TextView
    private lateinit var tvStatus: TextView
    private var passwordVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        prefs = Prefs(this)

        bindViews()
        populateSavedUsername()
        bindPasswordToggle()
        bindExternalLinks()
        btnLogin.setOnClickListener { login() }
    }

    private fun bindViews() {
        etUsername = findViewById(R.id.et_username)
        etPassword = findViewById(R.id.et_password)
        btnLogin = findViewById(R.id.button_login)
        tvShowHide = findViewById(R.id.tv_show_hide)
        tvStatus = findViewById(R.id.tv_status)
        findViewById<TextView>(R.id.tv_versi).text =
            "v${BuildConfigHelper.versionName}  •  SFS AutoPresensi"
    }

    private fun populateSavedUsername() {
        etUsername.setText(prefs.username)
        if (prefs.username.isBlank()) etUsername.requestFocus()
    }

    private fun bindPasswordToggle() {
        tvShowHide.setOnClickListener {
            passwordVisible = !passwordVisible
            val variation = if (passwordVisible) {
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            etPassword.inputType = InputType.TYPE_CLASS_TEXT or variation
            etPassword.setSelection(etPassword.text.length)
            tvShowHide.text = if (passwordVisible) "HIDE" else "SHOW"
        }
    }

    private fun bindExternalLinks() {
        val openSister = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://sister.unej.ac.id/"))) }
        findViewById<ImageView>(R.id.im_qr_login).setOnClickListener { openSister() }
        findViewById<TextView>(R.id.tv_lupa_password).setOnClickListener { openSister() }
    }

    private fun login() {
        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString()
        if (username.isBlank() || password.isBlank()) {
            showStatus("Username dan password wajib diisi")
            return
        }
        setLoading(true, "Sedang Login...")
        Async.run({ ApiClient.login(username, password) }) { result ->
            setLoading(false)
            result
                .onSuccess { session -> onLoginSuccess(session, username) }
                .onFailure { onLoginFailure(it) }
        }
    }

    private fun onLoginSuccess(session: LoginSession, username: String) {
        prefs.saveSession(session, username)
        prefs.log("Login berhasil: ${session.nama} (${session.nim})")
        etPassword.setText("")
        startActivity(Intent(this, MainActivity::class.java))
        finish()
        Async.run({ Scheduler.syncFromNetwork(applicationContext) }) { }
    }

    private fun onLoginFailure(error: Throwable) {
        prefs.log("Login gagal: ${error.shortMessage()}")
        showStatus("Login gagal: ${error.shortMessage()}")
    }

    private fun setLoading(loading: Boolean, message: String = "") {
        btnLogin.isEnabled = !loading
        if (loading) showStatus(message)
    }

    private fun showStatus(message: String) {
        tvStatus.visibility = android.view.View.VISIBLE
        tvStatus.text = message
    }
}
