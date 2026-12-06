package com.yatrain.app.services.live

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Train alerts must ring on time. Android 12+ only allows exact alarms once the user has
 * turned on "Alarms & reminders" for the app (Android 14 no longer grants it by default).
 * Without it we use a ±5-minute window (inexact alarms can otherwise slip by an hour).
 */
object ExactAlarms {
    fun canExact(c: Context): Boolean {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    fun set(c: Context, atMs: Long, pi: PendingIntent) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            else am.setWindow(AlarmManager.RTC_WAKEUP, maxOf(System.currentTimeMillis(), atMs - 5 * 60_000L), 10 * 60_000L, pi)
        } catch (_: SecurityException) {
            am.setWindow(AlarmManager.RTC_WAKEUP, maxOf(System.currentTimeMillis(), atMs - 5 * 60_000L), 10 * 60_000L, pi)
        }
    }

    private var asked = false

    /** Once per app session: open the "Alarms & reminders" switch for this app when it's off. */
    fun askIfNeeded(c: Context) {
        if (asked || canExact(c) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        asked = true
        runCatching {
            c.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${c.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
