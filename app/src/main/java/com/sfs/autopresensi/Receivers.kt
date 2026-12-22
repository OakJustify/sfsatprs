package com.sfs.autopresensi

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Prefs(context).autoEnabled) return

        when (intent.getStringExtra(Scheduler.EXTRA_TYPE)) {
            Scheduler.TYPE_CLASS -> handleClassAlarm(context, intent)
            Scheduler.TYPE_SYNC -> Scheduler.enqueueSyncNow(context)
        }
    }

    private fun handleClassAlarm(context: Context, intent: Intent) {
        val key = intent.getStringExtra(Scheduler.EXTRA_KEY) ?: return
        val date = intent.getStringExtra(Scheduler.EXTRA_DATE) ?: ScheduleLogic.today()
        val idkelas = intent.getStringExtra(Scheduler.EXTRA_IDKELAS).orEmpty()
        val room = intent.getStringExtra(Scheduler.EXTRA_ROOM).orEmpty()
        Scheduler.enqueueClassWork(context, key, date, idkelas, room)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        if (!prefs.autoEnabled || prefs.token.isBlank()) return

        val today = ScheduleLogic.today()
        if (prefs.hasStoredScheduleFor(today)) {
            val items = ScheduleLogic.fromJson(prefs.lastScheduleJson)
            Scheduler.scheduleForToday(context, today, items)
            Scheduler.scheduleDailySync(context, today)
        } else {
            Scheduler.enqueueSyncNow(context)
        }
        Scheduler.ensurePeriodicSafetyNet(context)
    }
}
