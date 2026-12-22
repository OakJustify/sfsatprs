package com.sfs.autopresensi

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class AutoSelectionActivity : AppCompatActivity() {
    private lateinit var prefs: Prefs
    private lateinit var adapter: AutoSelectionAdapter
    private lateinit var tvSummary: TextView
    private lateinit var tvEmpty: TextView
    private lateinit var tvSelectedSessions: TextView
    private lateinit var rcItems: RecyclerView
    private lateinit var etClassId: EditText
    private lateinit var selectedIdsContainer: LinearLayout
    private lateinit var dayChipContainer: LinearLayout

    private var selectedWeekday: Int = 1
    private var selectedDate: String = ScheduleLogic.today()
    private var scheduleDate: String = ScheduleLogic.today()
    private var currentItems: List<ScheduleItem> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_auto_selection)
        prefs = Prefs(this)
        selectedWeekday = LocalDate.now(ScheduleLogic.JAKARTA).dayOfWeek.value
        selectedDate = ScheduleLogic.today()
        scheduleDate = selectedDate

        tvSummary = findViewById(R.id.tvSummary)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvSelectedSessions = findViewById(R.id.tvSelectedSessions)
        rcItems = findViewById(R.id.rcSelection)
        etClassId = findViewById(R.id.etClassId)
        selectedIdsContainer = findViewById(R.id.selectedIdsContainer)
        dayChipContainer = findViewById(R.id.dayChipContainer)

        adapter = AutoSelectionAdapter(
            onToggleClassId = { item -> toggleClassId(item) },
            onToggleSession = { item, date -> toggleSession(item, date) }
        )
        rcItems.layoutManager = LinearLayoutManager(this)
        rcItems.adapter = adapter

        findViewById<Button>(R.id.btnAddClassId).setOnClickListener { addManualClassId() }
        findViewById<android.view.View>(R.id.btnSelectAll).setOnClickListener { selectAllForDay() }
        findViewById<android.view.View>(R.id.btnClearAll).setOnClickListener { clearAll() }
        findViewById<android.view.View>(R.id.btnBack).setOnClickListener { finish() }
        setupBottomNav(findViewById<BottomNavigationView>(R.id.bottomNavView_bar), R.id.nav_presensi)

        renderDayChips()
        renderSelectedIds()
        renderSummary()
        loadScheduleFor(selectedDate)
    }

    override fun onResume() {
        super.onResume()
        if (redirectToLoginIfNeeded(prefs)) return
        renderSelectedIds()
        renderSummary()
        adapter.submit(scheduleDate, currentItems)
    }

    private fun dateForWeekday(weekday: Int): String {
        val today = LocalDate.now(ScheduleLogic.JAKARTA)
        val delta = (weekday - today.dayOfWeek.value + 7) % 7
        return today.plusDays(delta.toLong()).format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    private fun renderDayChips() {
        dayChipContainer.removeAllViews()
        for (weekday in 1..7) {
            val selected = weekday == selectedWeekday
            val chip = TextView(this).apply {
                text = ScheduleLogic.weekdayLabel(weekday)
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(0, 8, 0, 8)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = 2
                    marginEnd = 2
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10f * resources.displayMetrics.density
                    setColor(
                        if (selected) ContextCompat.getColor(this@AutoSelectionActivity, R.color.colorBlue)
                        else ContextCompat.getColor(this@AutoSelectionActivity, R.color.colorBackground)
                    )
                }
                setTextColor(if (selected) Color.WHITE else ContextCompat.getColor(context, R.color.colorPrimary))
                setOnClickListener { selectWeekday(weekday) }
            }
            dayChipContainer.addView(chip)
        }
    }

    private fun selectWeekday(weekday: Int) {
        selectedWeekday = weekday
        selectedDate = dateForWeekday(weekday)
        scheduleDate = selectedDate
        currentItems = emptyList()
        adapter.submit(scheduleDate, currentItems)
        renderDayChips()
        loadScheduleFor(selectedDate)
    }

    private fun loadScheduleFor(date: String) {
        if (prefs.token.isBlank()) return
        tvEmpty.text = "Memuat jadwal..."
        tvEmpty.visibility = View.VISIBLE
        rcItems.visibility = View.GONE
        Async.run({ ApiClient.fetchSchedule(prefs.token, prefs.thnakademik, date) }) { result ->
            result.onSuccess { items ->
                if (selectedDate != date) return@onSuccess
                scheduleDate = date
                currentItems = ScheduleLogic.sortedByStartTime(items)
                adapter.submit(date, currentItems)
                rcItems.visibility = if (currentItems.isEmpty()) View.GONE else View.VISIBLE
                tvEmpty.visibility = if (currentItems.isEmpty()) View.VISIBLE else View.GONE
                if (currentItems.isEmpty()) {
                    tvEmpty.text = "Tidak ada jadwal pada ${ScheduleLogic.weekdayLabel(selectedWeekday)}"
                }
            }.onFailure { error ->
                if (handleAuthError(prefs, error)) return@onFailure
                if (selectedDate != date) return@onFailure
                scheduleDate = date
                currentItems = emptyList()
                adapter.submit(date, emptyList())
                rcItems.visibility = View.GONE
                tvEmpty.visibility = View.VISIBLE
                tvEmpty.text = "Gagal memuat jadwal: ${error.shortMessage()}"
            }
        }
    }

    private fun toggleClassId(item: ScheduleItem) {
        if (item.idkelas.isBlank()) return
        val ids = prefs.selectedClassIds
        prefs.selectedClassIds = if (item.idkelas in ids) ids - item.idkelas else ids + item.idkelas
        renderSelectedIds()
        renderSummary()
        adapter.submit(scheduleDate, currentItems)
        rescheduleIfAuto()
    }

    private fun toggleSession(item: ScheduleItem, date: String) {
        val session = ScheduleLogic.sessionKey(date, item) ?: return
        val sessions = prefs.selectedSessions
        prefs.selectedSessions = if (session in sessions) sessions - session else sessions + session
        renderSummary()
        adapter.submit(scheduleDate, currentItems)
        rescheduleIfAuto()
    }

    private fun addManualClassId() {
        val id = etClassId.text.toString().trim()
        if (id.isEmpty()) return
        prefs.selectedClassIds = prefs.selectedClassIds + id
        etClassId.setText("")
        renderSelectedIds()
        renderSummary()
        adapter.submit(scheduleDate, currentItems)
        rescheduleIfAuto()
    }

    private fun renderSelectedIds() {
        selectedIdsContainer.removeAllViews()
        for (id in prefs.selectedClassIds.sorted()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 2, 0, 2)
            }
            val label = TextView(this).apply {
                text = id
                textSize = 12f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setTextColor(ContextCompat.getColor(context, R.color.colorPrimary))
            }
            val remove = Button(this).apply {
                text = "Hapus"
                textSize = 11f
                minimumHeight = 0
                setPadding(8, 0, 8, 0)
                setOnClickListener {
                    prefs.selectedClassIds = prefs.selectedClassIds - id
                    renderSelectedIds()
                    renderSummary()
                    adapter.submit(scheduleDate, currentItems)
                    rescheduleIfAuto()
                }
            }
            row.addView(label)
            row.addView(remove)
            selectedIdsContainer.addView(row)
        }
    }

    private fun renderSelectedSessions() {
        val sessions = prefs.selectedSessions.sorted()
        tvSelectedSessions.text = if (sessions.isEmpty()) {
            "Belum ada sesi hari/jam dipilih"
        } else {
            "Sesi terpilih: " + sessions.joinToString(", ") { key ->
                val weekday = key.substringBefore('|').toIntOrNull() ?: 0
                val range = key.substringAfter('|', "")
                "${ScheduleLogic.weekdayLabel(weekday)} $range"
            }
        }
    }

    private fun renderSummary() {
        tvSummary.text = "ID kelas terpilih: ${prefs.selectedClassIds.size}  •  " +
            "Sesi hari/jam terpilih: ${prefs.selectedSessions.size}"
        renderSelectedSessions()
    }

    private fun selectAllForDay() {
        prefs.selectedSessions = prefs.selectedSessions + currentItems.mapNotNull { ScheduleLogic.sessionKey(scheduleDate, it) }
        renderSummary()
        adapter.submit(scheduleDate, currentItems)
        rescheduleIfAuto()
    }

    private fun rescheduleIfAuto() {
        if (!prefs.autoEnabled) return
        val today = ScheduleLogic.today()
        if (prefs.hasStoredScheduleFor(today)) {
            val items = ScheduleLogic.fromJson(prefs.lastScheduleJson)
            Scheduler.scheduleForToday(applicationContext, today, items)
            Scheduler.scheduleDailySync(applicationContext, today)
            Scheduler.ensurePeriodicSafetyNet(applicationContext)
        } else {
            Async.run({ Scheduler.syncFromNetwork(applicationContext) }) { }
        }
    }

    private fun clearAll() {
        prefs.selectedClassIds = emptySet()
        prefs.selectedSessions = emptySet()
        prefs.autoEnabled = false
        Scheduler.cancelAll(applicationContext)
        renderSelectedIds()
        renderSummary()
        adapter.submit(scheduleDate, currentItems)
    }
}
