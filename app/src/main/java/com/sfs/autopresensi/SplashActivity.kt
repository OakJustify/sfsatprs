package com.sfs.autopresensi

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity

/** Branded splash screen mirroring the reference app's blue loading screen. */
class SplashActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash_screen)
        handler.postDelayed({ openNextScreen() }, SPLASH_DELAY_MS)
    }

    private fun openNextScreen() {
        val hasSession = Prefs(this).token.isNotBlank()
        val destination = if (hasSession) MainActivity::class.java else LoginActivity::class.java
        startActivity(Intent(this, destination))
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val SPLASH_DELAY_MS = 1500L
    }
}
