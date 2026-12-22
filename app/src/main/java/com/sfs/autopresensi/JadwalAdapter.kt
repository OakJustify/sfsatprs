package com.sfs.autopresensi

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class JadwalAdapter(
    private val prefs: Prefs,
    private val onManualPresensi: (ScheduleItem) -> Unit
) : RecyclerView.Adapter<JadwalAdapter.Holder>() {

    private var date: String = ScheduleLogic.today()
    private var items: List<ScheduleItem> = emptyList()

    fun submit(newDate: String, newItems: List<ScheduleItem>) {
        date = newDate
        items = ScheduleLogic.sortedByStartTime(newItems)
        notifyDataSetChanged()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val tvHari: TextView = view.findViewById(R.id.tv_hari)
        val tvJam: TextView = view.findViewById(R.id.tv_jam)
        val tvKelas: TextView = view.findViewById(R.id.tv_kelas_jadwal)
        val tvMatakuliah: TextView = view.findViewById(R.id.tv_matakuliah)
        val tvRuang: TextView = view.findViewById(R.id.tv_ruang)
        val tvGedung: TextView = view.findViewById(R.id.tv_gedung)
        val tvWaktuPresensi: TextView = view.findViewById(R.id.tv_waktu_presensi)
        val tvJurnal: TextView = view.findViewById(R.id.tv_jurnal)
        val tvStatus: TextView = view.findViewById(R.id.tv_status)
        val imPresensi: ImageView = view.findViewById(R.id.im_presensi)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_jadwal_card, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        bindCourse(holder, item)
        bindRoom(holder, item)
        bindAttendance(holder, item)
    }

    private fun bindCourse(holder: Holder, item: ScheduleItem) {
        holder.tvHari.text = dayLabel()
        holder.tvJam.text = item.jamperkuliahan
        holder.tvKelas.text = shortClassLabel(item.namakelas)
        holder.tvMatakuliah.text = item.namamatakuliah
        holder.tvJurnal.text = journalLabel(item.jurnal)
    }

    private fun dayLabel(): String {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull() ?: return "Jadwal Kuliah"
        val format = DateTimeFormatter.ofPattern("EEEE, d MMM yyyy", Locale("id", "ID"))
        return parsed.format(format)
    }

    private fun bindRoom(holder: Holder, item: ScheduleItem) {
        val roomParts = item.namaruang.split("-")
        holder.tvRuang.text = roomParts.getOrNull(0)?.ifBlank { item.attendanceRoomId }
            ?: item.attendanceRoomId
        holder.tvGedung.text = when {
            roomParts.size >= 3 -> "${roomParts[1]} - ${roomParts[2]}"
            else -> item.namaruang.ifBlank { "-" }
        }
    }

    private fun bindAttendance(holder: Holder, item: ScheduleItem) {
        val start = ScheduleLogic.formatStartTime(item.jamperkuliahan)
        holder.tvWaktuPresensi.text = if (item.attended) {
            "Waktu Presensi ${formatTime(item.waktukehadiran)}"
        } else {
            "Belum presensi  •  mulai $start"
        }

        val key = ScheduleLogic.classKey(date, item)
        val status = when {
            item.attended -> AttendanceStatus("SUDAH PRESENSI", COLOR_ATTENDED)
            prefs.isSubmitted(key) -> AttendanceStatus("TERKIRIM OTOMATIS", COLOR_SUBMITTED)
            !prefs.autoEnabled -> AttendanceStatus("MENUNGGU PRESENSI MANUAL", COLOR_PENDING)
            prefs.isSelectedForAuto(date, item) -> AttendanceStatus("AUTO PRESENSI AKTIF SAAT MULAI", COLOR_PENDING)
            else -> AttendanceStatus("TIDAK DIPILIH UNTUK AUTO", COLOR_PENDING)
        }
        holder.tvStatus.text = status.label
        holder.tvStatus.setTextColor(status.color)

        holder.imPresensi.alpha = if (item.attended) 0.4f else 1f
        holder.imPresensi.isEnabled = !item.attended
        holder.imPresensi.setOnClickListener { onManualPresensi(item) }
        holder.itemView.setOnClickListener { onManualPresensi(item) }
    }

    override fun getItemCount(): Int = items.size

    private fun shortClassLabel(namakelas: String): String {
        val trimmed = namakelas.trim()
        if (trimmed.isEmpty()) return "-"
        val parts = trimmed.split(" ")
        return parts.last().take(4)
    }

    private fun journalLabel(jurnal: String): String {
        if (jurnal.isBlank() || jurnal == "null") return "Jurnal : -"
        return "Jurnal : $jurnal"
    }

    private fun formatTime(raw: String): String {
        return runCatching {
            val parsed = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).parse(raw)
            if (parsed == null) raw else SimpleDateFormat("HH:mm:ss", Locale.US).format(parsed)
        }.getOrDefault(raw)
    }

    private data class AttendanceStatus(val label: String, val color: Int)

    companion object {
        private val COLOR_ATTENDED = 0xff19c650.toInt()
        private val COLOR_SUBMITTED = 0xff1976d2.toInt()
        private val COLOR_PENDING = 0xff7f8c8d.toInt()
    }
}
