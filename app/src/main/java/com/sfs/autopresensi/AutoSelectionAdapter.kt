package com.sfs.autopresensi

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AutoSelectionAdapter(
    private val onToggleClassId: (ScheduleItem) -> Unit,
    private val onToggleSession: (ScheduleItem, String) -> Unit
) : RecyclerView.Adapter<AutoSelectionAdapter.Holder>() {

    private var date: String = ScheduleLogic.today()
    private var items: List<ScheduleItem> = emptyList()

    fun submit(newDate: String, newItems: List<ScheduleItem>) {
        date = newDate
        items = newItems
        notifyDataSetChanged()
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val cbClassId: CheckBox = view.findViewById(R.id.cbClassId)
        val cbSession: CheckBox = view.findViewById(R.id.cbSession)
        val title: TextView = view.findViewById(R.id.tvCourse)
        val detail: TextView = view.findViewById(R.id.tvDetail)
        val id: TextView = view.findViewById(R.id.tvClassId)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_auto_selection, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val prefs = Prefs(holder.itemView.context)
        val session = ScheduleLogic.sessionKey(date, item)
        holder.title.text = item.namamatakuliah
        holder.detail.text = "${item.jamperkuliahan}  •  ${item.namaruang}"
        holder.id.text = "ID: ${item.idkelas.ifBlank { "-" }}  •  Sesi: ${session ?: "-"}"

        holder.cbClassId.setOnCheckedChangeListener(null)
        holder.cbClassId.isChecked = item.idkelas.isNotBlank() && item.idkelas in prefs.selectedClassIds
        holder.cbClassId.isEnabled = item.idkelas.isNotBlank()
        holder.cbClassId.setOnCheckedChangeListener { _, _ -> onToggleClassId(item) }

        val hasSession = session != null
        holder.cbSession.setOnCheckedChangeListener(null)
        holder.cbSession.isChecked = hasSession && session in prefs.selectedSessions
        holder.cbSession.isEnabled = hasSession
        holder.cbSession.setOnCheckedChangeListener { _, _ -> if (hasSession) onToggleSession(item, date) }
    }

    override fun getItemCount(): Int = items.size
}
