package com.sfs.autopresensi

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.Worker
import androidx.work.WorkerParameters

class AttendanceWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        val token = prefs.token
        val thnakademik = prefs.thnakademik
        if (token.isBlank() || thnakademik.isBlank()) {
            prefs.log("Auto presensi batal: belum login")
            return Result.success()
        }

        val key = inputData.getString(INPUT_KEY) ?: ""
        val date = inputData.getString(INPUT_DATE) ?: ScheduleLogic.today()
        val idkelas = inputData.getString(INPUT_IDKELAS) ?: ""
        var room = inputData.getString(INPUT_ROOM) ?: ""

        if (key.isBlank()) return Result.success()
        if (prefs.isSubmitted(key)) {
            prefs.log("Lewati presensi (sudah terkirim): $key")
            return Result.success()
        }

        return try {
            // Re-fetch today's schedule so we submit the latest room id and skip already-attended classes.
            val items = ApiClient.fetchSchedule(token, thnakademik, date)
            prefs.lastScheduleDate = date
            prefs.lastScheduleJson = ScheduleLogic.toJson(items)

            val match = items.firstOrNull { item ->
                ScheduleLogic.classKey(date, item) == key ||
                    (idkelas.isNotBlank() && (item.idkelas == idkelas || item.ridkelas == idkelas))
            }

            if (match == null) {
                prefs.log("Lewati presensi: kelas tidak ditemukan di jadwal ($idkelas)")
                return Result.success()
            }
            if (match.attended) {
                prefs.log("Lewati presensi: sudah presensi (${match.namamatakuliah})")
                return Result.success()
            }
            if (match.attendanceRoomId.isNotBlank()) room = match.attendanceRoomId
            if (room.isBlank()) {
                prefs.log("Gagal presensi: id ruang kosong (${match.namamatakuliah})")
                notify(applicationContext, "Auto Presensi", "id ruang kosong untuk ${match.namamatakuliah}")
                return Result.success()
            }

            val message = ApiClient.submitAttendance(token, room)
            prefs.markSubmitted(key)
            prefs.log("Presensi ${match.namamatakuliah}: $message")
            notify(applicationContext, "Presensi ${match.namamatakuliah}", message)
            Result.success()
        } catch (e: Exception) {
            prefs.log("Presensi gagal (${e.message ?: e.javaClass.simpleName}); akan dicoba lagi")
            if (runAttemptCount < 3) Result.retry() else {
                notify(applicationContext, "Auto Presensi Gagal", e.message ?: "Terjadi kesalahan")
                Result.failure()
            }
        }
    }

    companion object {
        const val UNIQUE_PERIODIC = "sfs-periodic-sync"
        const val INPUT_KEY = "key"
        const val INPUT_DATE = "date"
        const val INPUT_IDKELAS = "idkelas"
        const val INPUT_ROOM = "room"

        private const val CHANNEL_ID = "sfs_auto_attendance"

        fun notify(context: Context, title: String, text: String) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (!nm.areNotificationsEnabled()) return
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Auto Presensi",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = android.app.Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(android.app.Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify((System.currentTimeMillis() and 0xffff).toInt(), notification)
            } catch (_: SecurityException) {
                // Notification permission revoked between check and notify.
            }
        }
    }
}

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (!prefs.autoEnabled || prefs.token.isBlank()) return Result.success()
        val date = ScheduleLogic.today()

        // Reschedule known alarms immediately, then refresh the schedule from the API so last-minute
        // changes and already-attended state are picked up.
        if (prefs.lastScheduleDate == date && prefs.lastScheduleJson.isNotBlank()) {
            val items = ScheduleLogic.fromJson(prefs.lastScheduleJson)
            Scheduler.scheduleForToday(applicationContext, date, items)
            Scheduler.scheduleDailySync(applicationContext, date)
        }

        val result = Scheduler.syncFromNetwork(applicationContext, quiet = true)
        return if (result.startsWith("Sinkron berhasil")) Result.success() else Result.retry()
    }
}
