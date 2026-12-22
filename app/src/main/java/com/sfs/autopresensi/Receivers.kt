package com.sfs.autopresensi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (!prefs.autoEnabled) return

        val type = intent.getStringExtra(Scheduler.EXTRA_TYPE) ?: return
        when (type) {
            Scheduler.TYPE_CLASS -> {
                val key = intent.getStringExtra(Scheduler.EXTRA_KEY) ?: return
                val date = intent.getStringExtra(Scheduler.EXTRA_DATE) ?: ScheduleLogic.today()
                val idkelas = intent.getStringExtra(Scheduler.EXTRA_IDKELAS) ?: ""
                val room = intent.getStringExtra(Scheduler.EXTRA_ROOM) ?: ""
                Scheduler.enqueueClassWork(context, key, date, idkelas, room)
            }
            Scheduler.TYPE_SYNC -> {
                Scheduler.enqueueSyncNow(context)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (!prefs.autoEnabled || prefs.token.isBlank()) return

        if (prefs.lastScheduleDate == ScheduleLogic.today() && prefs.lastScheduleJson.isNotBlank()) {
            val items = ScheduleLogic.fromJson(prefs.lastScheduleJson)
            Scheduler.scheduleForToday(context, prefs.lastScheduleDate, items)
            Scheduler.scheduleDailySync(context, prefs.lastScheduleDate)
        }
        Scheduler.ensurePeriodicSafetyNet(context)
        if (prefs.lastScheduleDate != ScheduleLogic.today()) {
            Scheduler.enqueueSyncNow(context)
        }
    }
}
