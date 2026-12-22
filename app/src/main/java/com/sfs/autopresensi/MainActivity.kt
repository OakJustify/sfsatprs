package com.sfs.autopresensi

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var scheduleAdapter: JadwalAdapter
    private lateinit var rcJadwal: RecyclerView
    private lateinit var tvNoData: TextView
    private lateinit var tvLabelTanggal: TextView
    private lateinit var tvLastSync: TextView
    private lateinit var dayStrip: LinearLayout

    private var selectedDate: String = ScheduleLogic.today()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        selectedDate = ScheduleLogic.today()

        bindHeader()
        bindMenu()
        bindCalendar()
        bindSchedule()
        bindSyncButton()
        bindInfoButton()
        setupBottomNav(findViewById<BottomNavigationView>(R.id.bottomNavView_bar), R.id.nav_home)
        refreshHeader()
        renderDayStrip()
        loadScheduleFor(selectedDate, useCache = true)
    }

    override fun onResume() {
        super.onResume()
        if (redirectToLoginIfNeeded(prefs)) return
        refreshHeader()
        if (selectedDate == ScheduleLogic.today()) {
            loadScheduleFor(selectedDate, useCache = true)
        }
    }

    private fun bindHeader() {
        findViewById<View>(R.id.im_scan).setOnClickListener {
            startActivity(Intent(this, PresensiActivity::class.java))
        }
    }

    private fun refreshHeader() {
        findViewById<TextView>(R.id.tv_nama).text = prefs.nama.ifBlank { "-" }
        findViewById<TextView>(R.id.tv_nim).text = prefs.nim.ifBlank { "-" }
        findViewById<ImageView>(R.id.imageView6).loadAvatar(prefs.foto)
    }

    private fun bindMenu() {
        val entries = listOf(
            MenuEntry("Presensi", R.drawable.ic_kehadiran, "presensi"),
            MenuEntry("Jadwal", R.drawable.ic_jadwal, "jadwal"),
            MenuEntry("Sinkron", R.drawable.ic_refresh, "sinkron"),
            MenuEntry("Akun", R.drawable.ic_akun, "akun")
        )
        val rcMenu = findViewById<RecyclerView>(R.id.rc_menu)
        rcMenu.layoutManager = GridLayoutManager(this, 4)
        rcMenu.setHasFixedSize(true)
        rcMenu.adapter = MenuAdapter(entries, ::onMenuClick)
    }

    private fun onMenuClick(entry: MenuEntry) {
        when (entry.action) {
            "presensi" -> startActivity(Intent(this, PresensiActivity::class.java))
            "jadwal" -> showTodaySchedule()
            "sinkron" -> loadScheduleFor(ScheduleLogic.today(), useCache = false, forceRefresh = true)
            "akun" -> startActivity(Intent(this, AkunActivity::class.java))
        }
    }

    private fun showTodaySchedule() {
        selectedDate = ScheduleLogic.today()
        renderDayStrip()
        loadScheduleFor(selectedDate, useCache = false)
    }

    private fun bindCalendar() {
        tvLabelTanggal = findViewById(R.id.label_tanggal)
        dayStrip = findViewById(R.id.dayStrip)
        findViewById<View>(R.id.tv_kalender).setOnClickListener {
            showToast("Kalender akademik tersedia di aplikasi SISTER")
        }
    }

    private fun renderDayStrip() {
        dayStrip.removeAllViews()
        val today = LocalDate.now(ScheduleLogic.JAKARTA)
        val selected = runCatching { LocalDate.parse(selectedDate) }.getOrDefault(today)

        (-3L..3L).forEach { offset ->
            val date = selected.plusDays(offset)
            dayStrip.addView(createDayCell(date, selected, today))
        }

        val labelFormat = DateTimeFormatter.ofPattern("MMMM, yyyy", Locale("id", "ID"))
        tvLabelTanggal.text = selected.format(labelFormat)
    }

    private fun createDayCell(date: LocalDate, selected: LocalDate, today: LocalDate): LinearLayout {
        val isSelected = date == selected
        val isToday = date == today
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(4, 8, 4, 8)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 2
                marginEnd = 2
            }
            background = dayCellBackground(isSelected, isToday)
            addView(dayNameView(date, isSelected))
            addView(dayNumberView(date, isSelected))
            setOnClickListener { selectDate(date) }
        }
        return cell
    }

    private fun dayCellBackground(selected: Boolean, today: Boolean): GradientDrawable {
        val color = when {
            selected -> ContextCompat.getColor(this, R.color.colorBlue)
            today -> ContextCompat.getColor(this, R.color.day_today_background)
            else -> Color.TRANSPARENT
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * resources.displayMetrics.density
            setColor(color)
        }
    }

    private fun dayNameView(date: LocalDate, selected: Boolean): TextView =
        TextView(this).apply {
            text = ScheduleLogic.shortDayName(date.dayOfWeek)
            textSize = 11f
            isSingleLine = true
            gravity = Gravity.CENTER
            setTextColor(if (selected) Color.WHITE else ContextCompat.getColor(context, R.color.colorPrimary))
        }

    private fun dayNumberView(date: LocalDate, selected: Boolean): TextView =
        TextView(this).apply {
            text = date.dayOfMonth.toString()
            textSize = 16f
            isSingleLine = true
            gravity = Gravity.CENTER
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(if (selected) Color.WHITE else ContextCompat.getColor(context, R.color.colorBlue))
        }

    private fun selectDate(date: LocalDate) {
        selectedDate = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        renderDayStrip()
        loadScheduleFor(selectedDate, useCache = selectedDate == ScheduleLogic.today())
    }

    private fun bindSchedule() {
        rcJadwal = findViewById(R.id.rc_jadwal_sekarang)
        tvNoData = findViewById(R.id.tv_no_data)
        tvLastSync = findViewById(R.id.tv_last_sync)
        scheduleAdapter = JadwalAdapter(prefs) { confirmManualPresensi(it) }
        rcJadwal.layoutManager = LinearLayoutManager(this)
        rcJadwal.setHasFixedSize(false)
        rcJadwal.adapter = scheduleAdapter
    }

    private fun bindSyncButton() {
        findViewById<View>(R.id.tv_lihat_jadwal).setOnClickListener {
            loadScheduleFor(selectedDate, useCache = false, forceRefresh = true)
        }
    }

    private fun bindInfoButton() {
        findViewById<View>(R.id.im_notif).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Info SFS AutoPresensi")
                .setMessage(buildInfoMessage())
                .setPositiveButton("Tutup", null)
                .show()
        }
    }

    private fun buildInfoMessage(): String {
        val autoStatus = if (prefs.autoEnabled) "AKTIF" else "NONAKTIF"
        return buildString {
            appendLine("Login: ${prefs.nama.ifBlank { "-" }} (${prefs.nim.ifBlank { "-" }})")
            appendLine("Tahun akademik: ${prefs.thnakademik.ifBlank { "-" }}")
            appendLine("Auto presensi: $autoStatus")
            appendLine()
            append("Log:\n")
            append(prefs.logs().ifBlank { "-" })
        }
    }

    private fun loadScheduleFor(date: String, useCache: Boolean, forceRefresh: Boolean = false) {
        val today = ScheduleLogic.today()
        if (useCache && date == today && prefs.hasStoredScheduleFor(today)) {
            val cached = ScheduleLogic.fromJson(prefs.lastScheduleJson)
            scheduleTodayIfEnabled(date, cached)
            showSchedule(cached)
            return
        }
        if (prefs.token.isBlank()) return

        tvLastSync.text = "Memuat jadwal..."
        Async.run({ ApiClient.fetchSchedule(prefs.token, prefs.thnakademik, date) }) { result ->
            result
                .onSuccess { items ->
                    if (date == today) persistTodaySchedule(date, items)
                    if (forceRefresh) prefs.log("Sinkron manual $date: ${items.size} kelas")
                    if (selectedDate == date) showSchedule(items)
                }
                .onFailure { error ->
                    if (handleAuthError(prefs, error)) return@onFailure
                    if (selectedDate == date) {
                        tvLastSync.text = "Gagal memuat jadwal: ${error.shortMessage()}"
                    }
                }
        }
    }

    private fun persistTodaySchedule(date: String, items: List<ScheduleItem>) {
        prefs.lastScheduleDate = date
        prefs.lastScheduleJson = ScheduleLogic.toJson(items)
        scheduleTodayIfEnabled(date, items)
    }

    private fun scheduleTodayIfEnabled(date: String, items: List<ScheduleItem>) {
        if (!prefs.autoEnabled) return
        Scheduler.scheduleForToday(applicationContext, date, items)
        Scheduler.scheduleDailySync(applicationContext, date)
        Scheduler.ensurePeriodicSafetyNet(applicationContext)
    }

    private fun showSchedule(items: List<ScheduleItem>) {
        scheduleAdapter.submit(selectedDate, items)
        tvNoData.isVisible = items.isEmpty()
        rcJadwal.isVisible = items.isNotEmpty()

        val now = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())
        val autoStatus = if (prefs.autoEnabled) "AKTIF" else "NONAKTIF"
        tvLastSync.text = "Terakhir sinkron $now  •  Auto presensi: $autoStatus"
    }

    private fun confirmManualPresensi(item: ScheduleItem) {
        val key = ScheduleLogic.classKey(selectedDate, item)
        if (item.attended) {
            showToast("${item.namamatakuliah} sudah presensi")
            return
        }
        if (prefs.isSubmitted(key)) {
            showToast("Presensi ${item.namamatakuliah} sudah terkirim")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Presensi ${item.namamatakuliah}")
            .setMessage("Kirim presensi sekarang untuk kelas ini? (ruang ${item.attendanceRoomId})")
            .setPositiveButton("Ya, Kirim") { _, _ -> submitManualPresensi(item) }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun submitManualPresensi(item: ScheduleItem) {
        showToast("Mengirim presensi...")
        AttendanceSubmitter.submit(prefs, selectedDate, item) { result ->
            result
                .onSuccess { message ->
                    showToast(message, long = true)
                    loadScheduleFor(selectedDate, useCache = false, forceRefresh = true)
                }
                .onFailure { error ->
                    if (!handleAuthError(prefs, error)) {
                        showToast("Gagal: ${error.shortMessage()}", long = true)
                    }
                }
        }
    }
}
