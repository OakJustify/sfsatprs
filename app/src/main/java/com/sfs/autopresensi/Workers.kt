package com.sfs.autopresensi

import android.app.Notification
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
        if (!prefs.autoEnabled) return Result.success()
        val token = prefs.token
        val thnakademik = prefs.thnakademik
        if (token.isBlank() || thnakademik.isBlank()) {
            return skip(prefs, "Auto presensi batal: belum login")
        }

        val key = inputData.getString(INPUT_KEY).orEmpty()
        if (key.isBlank()) return Result.success()
        if (prefs.isSubmitted(key)) return skip(prefs, "Lewati presensi (sudah terkirim): $key")

        val date = inputData.getString(INPUT_DATE) ?: ScheduleLogic.today()
        if (date != ScheduleLogic.today()) {
            return skip(prefs, "Lewati presensi: jadwal sudah lewat ($date)")
        }
        val idkelas = inputData.getString(INPUT_IDKELAS).orEmpty()
        val fallbackRoom = inputData.getString(INPUT_ROOM).orEmpty()

        return try {
            val items = ApiClient.fetchSchedule(token, thnakademik, date)
            prefs.lastScheduleDate = date
            prefs.lastScheduleJson = ScheduleLogic.toJson(items)

            val match = ScheduleLogic.findMatchingClass(items, date, key, idkelas, fallbackRoom)
            if (match == null) return skip(prefs, "Lewati presensi: kelas tidak ditemukan di jadwal ($idkelas)")
            if (match.attended) return skip(prefs, "Lewati presensi: sudah presensi (${match.namamatakuliah})")
            if (!prefs.isSelectedForAuto(date, match)) {
                return skip(prefs, "Lewati presensi: kelas tidak dipilih untuk auto (${match.namamatakuliah})")
            }

            val roomId = match.attendanceRoomId.ifBlank { fallbackRoom }
            if (roomId.isBlank()) {
                val message = "id ruang kosong untuk ${match.namamatakuliah}"
                prefs.log("Gagal presensi: $message")
                notify(applicationContext, "SFS AutoPresensi", message)
                return Result.success()
            }

            val message = ApiClient.submitAttendance(token, roomId)
            prefs.markSubmitted(key)
            prefs.log("Presensi ${match.namamatakuliah}: $message")
            notify(applicationContext, "Presensi ${match.namamatakuliah}", message)
            Result.success()
        } catch (e: Exception) {
            handleFailure(prefs, e)
        }
    }

    private fun skip(prefs: Prefs, message: String): Result {
        prefs.log(message)
        return Result.success()
    }

    private fun handleFailure(prefs: Prefs, error: Exception): Result {
        if (handleAuthFailure(applicationContext, prefs, error)) {
            notify(applicationContext, "Sesi berakhir", "Silakan login ulang")
            return Result.failure()
        }
        if (runAttemptCount < MAX_ATTEMPTS) {
            prefs.log("Presensi gagal (${error.shortMessage()}); akan dicoba lagi")
            return Result.retry()
        }
        prefs.log("Presensi gagal (${error.shortMessage()}); batas percobaan habis")
        notify(applicationContext, "SFS AutoPresensi Gagal", error.shortMessage())
        return Result.failure()
    }

    companion object {
        const val UNIQUE_PERIODIC = "sfs-periodic-sync"
        const val TAG_ATTENDANCE_WORK = "attendance-work"
        const val INPUT_KEY = "key"
        const val INPUT_DATE = "date"
        const val INPUT_IDKELAS = "idkelas"
        const val INPUT_ROOM = "room"

        private const val MAX_ATTEMPTS = 3
        private const val CHANNEL_ID = "sfs_auto_attendance"

        fun notify(context: Context, title: String, text: String) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!canPostNotifications(manager)) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "SFS AutoPresensi", NotificationManager.IMPORTANCE_DEFAULT)
            )

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()
            runCatching {
                manager.notify((System.currentTimeMillis() and 0xffff).toInt(), notification)
            }
        }

        private fun canPostNotifications(manager: NotificationManager): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
            return manager.areNotificationsEnabled()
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
        if (!prefs.hasAutoSelection) {
            prefs.autoEnabled = false
            Scheduler.cancelAll(applicationContext)
            return Result.success()
        }
        val today = ScheduleLogic.today()
        rescheduleStoredAlarms(prefs, today)

        val result = Scheduler.syncFromNetwork(applicationContext, quiet = true)
        if (prefs.token.isBlank() || !prefs.autoEnabled) return Result.success()
        return if (Scheduler.isSyncSuccess(result)) Result.success() else Result.retry()
    }

    private fun rescheduleStoredAlarms(prefs: Prefs, today: String) {
        val hasStoredToday = prefs.lastScheduleDate == today && prefs.lastScheduleJson.isNotBlank()
        if (!hasStoredToday) return
        val items = ScheduleLogic.fromJson(prefs.lastScheduleJson)
        Scheduler.scheduleForToday(applicationContext, today, items)
        Scheduler.scheduleDailySync(applicationContext, today)
    }
}
