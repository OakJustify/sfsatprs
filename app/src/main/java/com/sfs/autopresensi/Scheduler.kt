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

    private const val REQUEST_DAILY_SYNC = 900001
    private const val SYNC_SUCCESS_PREFIX = "Sinkron berhasil"

    fun isSyncSuccess(message: String): Boolean = message.startsWith(SYNC_SUCCESS_PREFIX)

    fun syncFromNetwork(context: Context, quiet: Boolean = false): String {
        val prefs = Prefs(context)
        if (prefs.token.isBlank()) return "Belum login"
        if (prefs.thnakademik.isBlank()) return "Tahun akademik kosong"

        val date = ScheduleLogic.today()
        return try {
            val items = ApiClient.fetchSchedule(prefs.token, prefs.thnakademik, date)
            saveSchedule(prefs, date, items, quiet)
            updateScheduling(context, prefs, date, items)
            "$SYNC_SUCCESS_PREFIX: ${items.size} kelas pada $date"
        } catch (e: Exception) {
            if (handleAuthFailure(context, prefs, e)) return "Sesi login berakhir, silakan login ulang"
            val message = "Sinkron gagal: ${e.shortMessage()}"
            if (!quiet) prefs.log(message)
            message
        }
    }

    private fun saveSchedule(prefs: Prefs, date: String, items: List<ScheduleItem>, quiet: Boolean) {
        val json = ScheduleLogic.toJson(items)
        val changed = json != prefs.lastScheduleJson || date != prefs.lastScheduleDate
        prefs.lastScheduleDate = date
        prefs.lastScheduleJson = json
        if (!quiet || changed) prefs.log("Sinkron jadwal $date: ${items.size} kelas")
    }

    private fun updateScheduling(context: Context, prefs: Prefs, date: String, items: List<ScheduleItem>) {
        if (!prefs.autoEnabled) {
            cancelAll(context)
            return
        }
        scheduleForToday(context, date, items)
        scheduleDailySync(context, date)
        ensurePeriodicSafetyNet(context)
    }

    fun scheduleForToday(context: Context, date: String, items: List<ScheduleItem>) {
        val prefs = Prefs(context)
        val now = System.currentTimeMillis()
        val scheduledKeys = items
            .mapNotNull { item -> futureClassAlarm(date, item, prefs, now) }
            .map { (item, key, triggerAt) ->
                scheduleClassAlarm(context, date, item, key, triggerAt)
                key
            }
            .toSet()

        val staleKeys = prefs.scheduledKeys - scheduledKeys
        staleKeys.forEach { cancelAlarm(context, requestCodeFor(it), ACTION_CLASS) }
        prefs.scheduledKeys = scheduledKeys
    }

    private fun futureClassAlarm(
        date: String,
        item: ScheduleItem,
        prefs: Prefs,
        now: Long
    ): Triple<ScheduleItem, String, Long>? {
        val key = ScheduleLogic.classKey(date, item)
        if (item.attended || prefs.isSubmitted(key)) return null
        if (!prefs.isSelectedForAuto(date, item)) return null
        val triggerAt = ScheduleLogic.triggerAtMillis(date, item) ?: return null
        if (triggerAt <= now) return null
        return Triple(item, key, triggerAt)
    }

    private fun scheduleClassAlarm(
        context: Context,
        date: String,
        item: ScheduleItem,
        key: String,
        triggerAt: Long
    ) {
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
            requestCodeFor(key),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(context, triggerAt, pi)
    }

    fun scheduleDailySync(context: Context, today: String) {
        val nextDate = runCatching { LocalDate.parse(today).plusDays(1) }.getOrNull() ?: return
        val triggerAt = nextDate
            .atTime(LocalTime.of(0, 2))
            .atZone(ScheduleLogic.JAKARTA)
            .toInstant()
            .toEpochMilli()

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_DAILY_SYNC
            putExtra(EXTRA_TYPE, TYPE_SYNC)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQUEST_DAILY_SYNC,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(context, triggerAt, pi)
    }

    fun cancelAll(context: Context) {
        val prefs = Prefs(context)
        prefs.scheduledKeys.forEach { cancelAlarm(context, requestCodeFor(it), ACTION_CLASS) }
        prefs.scheduledKeys = emptySet()
        cancelAlarm(context, REQUEST_DAILY_SYNC, ACTION_DAILY_SYNC)
        WorkManager.getInstance(context).cancelUniqueWork(AttendanceWorker.UNIQUE_PERIODIC)
        WorkManager.getInstance(context).cancelAllWorkByTag(AttendanceWorker.TAG_ATTENDANCE_WORK)
    }

    fun ensurePeriodicSafetyNet(context: Context) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraints())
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
        val request = OneTimeWorkRequestBuilder<AttendanceWorker>()
            .addTag(AttendanceWorker.TAG_ATTENDANCE_WORK)
            .setInputData(
                workDataOf(
                    AttendanceWorker.INPUT_KEY to key,
                    AttendanceWorker.INPUT_DATE to date,
                    AttendanceWorker.INPUT_IDKELAS to idkelas,
                    AttendanceWorker.INPUT_ROOM to room
                )
            )
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("attendance-${requestCodeFor(key)}", ExistingWorkPolicy.KEEP, request)
    }

    fun enqueueSyncNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE, request)
    }

    private fun networkConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private fun setAlarm(context: Context, triggerAtMillis: Long, pi: PendingIntent) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            val canScheduleExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                alarmManager.canScheduleExactAlarms()
            if (canScheduleExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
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
        ) ?: return
        alarmManager.cancel(pi)
    }

    fun requestCodeFor(key: String): Int = key.hashCode() and 0x7fffffff
}
