package com.sfs.autopresensi

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

object AppPermissions {
    private const val NOTIFICATION_PERMISSION_REQUEST = 1001

    fun notificationGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun exactAlarmGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun summary(context: Context): String {
        val notif = permissionLabel(notificationGranted(context), "belum diizinkan")
        val alarm = permissionLabel(exactAlarmGranted(context), "belum diizinkan (mode perkiraan)")
        return "Notifikasi: $notif  •  Alarm tepat: $alarm"
    }

    private fun permissionLabel(granted: Boolean, deniedLabel: String): String =
        if (granted) "diizinkan" else deniedLabel

    fun request(activity: Activity) {
        val needsNotification = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !notificationGranted(activity)
        if (needsNotification) {
            activity.requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST
            )
            return
        }
        openExactAlarmSettings(activity)
    }

    /** Call from the activity after onRequestPermissionsResult to continue the permission flow. */
    fun onPermissionResult(activity: Activity) {
        openExactAlarmSettings(activity)
    }

    private fun openExactAlarmSettings(activity: Activity) {
        val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !exactAlarmGranted(activity)
        if (!needsPermission) return
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${activity.packageName}")
        }
        runCatching { activity.startActivity(intent) }
    }
}
