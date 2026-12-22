package com.sfs.autopresensi

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object Scheduler {
    const val ACTION_CLASS = "com.sfs.autopresensi.ACTION_CLASS"
    const val ACTION_DAILY_SYNC = "com.sfs.autopresensi.ACTION_DAILY_SYNC"

    const val EXTRA_TYPE = "type"
    const val EXTRA_KEY = "key"
    const val EXTRA_DATE = "date"
    const val EXTRA_IDKELAS = "idkelas"
    const val EXTRA_ROOM = "room"

    const val TYPE_CLASS = "class"
    const val TYPE_SYNC = "sync"

    private const val REQ_DAILY_SYNC = 900001

    fun syncFromNetwork(context: Context, quiet: Boolean = false): String {
        val prefs = Prefs(context)
        val token = prefs.token
        val thnakademik = prefs.thnakademik
        if (token.isBlank()) return "Belum login"
        if (thnakademik.isBlank()) return "Tahun akademik kosong"

        val date = ScheduleLogic.today()
        return try {
            val items = ApiClient.fetchSchedule(token, thnakademik, date)
            val json = ScheduleLogic.toJson(items)
            val changed = json != prefs.lastScheduleJson || date != prefs.lastScheduleDate
            prefs.lastScheduleDate = date
            prefs.lastScheduleJson = json
            if (!quiet || changed) {
                prefs.log("Sinkron jadwal $date: ${items.size} kelas")
            }
            if (prefs.autoEnabled) {
                scheduleForToday(context, date, items)
                scheduleDailySync(context, date)
                ensurePeriodicSafetyNet(context)
            } else {
                cancelAll(context)
            }
            "Sinkron berhasil: ${items.size} kelas pada $date"
        } catch (e: Exception) {
            prefs.log("Sinkron gagal: ${e.message ?: e.javaClass.simpleName}")
            "Sinkron gagal: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun scheduleForToday(context: Context, date: String, items: List<ScheduleItem>) {
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        val keepCodes = HashSet<String>()
        val newScheduled = HashSet<String>()

        for (item in items) {
            val key = ScheduleLogic.classKey(date, item)
            if (item.attended || prefs.isSubmitted(key)) continue
            val triggerAt = ScheduleLogic.triggerAtMillis(date, item) ?: continue
            if (triggerAt <= now) continue

            val code = requestCodeFor(key)
            keepCodes.add(code.toString())
            newScheduled.add(key)

            val intent = Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION_CLASS
                putExtra(EXTRA_TYPE, TYPE_CLASS)
                putExtra(EXTRA_KEY, key)
                putExtra(EXTRA_DATE, date)
                putExtra(EXTRA_IDKELAS, item.idkelas.ifBlank { item.ridkelas })
                putExtra(EXTRA_ROOM, item.attendanceRoomId)
            }
            val pi = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(context, triggerAt, pi)
        }

        // Cancel alarms that are no longer part of today's schedule.
        val previous = prefs.scheduledKeys
        for (oldKey in previous - newScheduled) {
            cancelAlarm(context, requestCodeFor(oldKey), ACTION_CLASS)
        }
        prefs.scheduledKeys = newScheduled
    }

    fun scheduleDailySync(context: Context, today: String) {
        val nextDate = try {
            LocalDate.parse(today).plusDays(1)
        } catch (_: Exception) {
            return
        }
        val triggerAt = nextDate.atTime(LocalTime.of(0, 2))
            .atZone(ScheduleLogic.JAKARTA)
            .toInstant()
            .toEpochMilli()

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_DAILY_SYNC
            putExtra(EXTRA_TYPE, TYPE_SYNC)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_DAILY_SYNC,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(context, triggerAt, pi)
    }

    fun cancelAll(context: Context) {
        val prefs = Prefs(context)
        for (key in prefs.scheduledKeys) {
            cancelAlarm(context, requestCodeFor(key), ACTION_CLASS)
        }
        prefs.scheduledKeys = emptySet()
        cancelAlarm(context, REQ_DAILY_SYNC, ACTION_DAILY_SYNC)

        WorkManager.getInstance(context).cancelUniqueWork(AttendanceWorker.UNIQUE_PERIODIC)
    }

    fun ensurePeriodicSafetyNet(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            AttendanceWorker.UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun enqueueClassWork(
        context: Context,
        key: String,
        date: String,
        idkelas: String,
        room: String
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<AttendanceWorker>()
            .setInputData(
                workDataOf(
                    AttendanceWorker.INPUT_KEY to key,
                    AttendanceWorker.INPUT_DATE to date,
                    AttendanceWorker.INPUT_IDKELAS to idkelas,
                    AttendanceWorker.INPUT_ROOM to room
                )
            )
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("attendance-${requestCodeFor(key)}", ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueSyncNow(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE, request)
    }

    private fun setAlarm(context: Context, triggerAtMillis: Long, pi: PendingIntent) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun cancelAlarm(context: Context, requestCode: Int, action: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AlarmReceiver::class.java).apply { this.action = action },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) alarmManager.cancel(pi)
    }

    fun requestCodeFor(key: String): Int = key.hashCode() and 0x7fffffff
}
