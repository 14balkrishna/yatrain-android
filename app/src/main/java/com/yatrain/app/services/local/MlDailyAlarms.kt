package com.yatrain.app.services.local

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.yatrain.app.services.StationAlertReceiver
import java.util.Calendar

object MlDailyAlarms {

    const val ACTION_FIRE   = "com.yatrain.app.action.ML_DAILY_ALARM_FIRE"
    const val NOTIFICATION_ID = 7710
    private const val REQUEST_CODE = 7711
    private const val PREFS        = "yatrain_ml_daily_alarms"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Schedule (or update) the daily alarm and persist it for boot recovery. */
    fun set(context: Context, hour: Int, minute: Int, message: String) {
        prefs(context).edit()
            .putInt("hour", hour).putInt("minute", minute)
            .putString("message", message).putBoolean("enabled", true)
            .apply()
        scheduleNext(context, hour, minute, message)
    }

    fun cancel(context: Context) {
        prefs(context).edit().putBoolean("enabled", false).apply()
        (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
            .cancel(buildPendingIntent(context, 0, 0, ""))
    }

    fun rescheduleAfterBoot(context: Context) {
        val p = prefs(context)
        if (!p.getBoolean("enabled", false)) return
        val hour    = p.getInt("hour",    -1)
        val minute  = p.getInt("minute",  -1)
        val message = p.getString("message", "") ?: ""
        if (hour < 0 || message.isBlank()) return
        scheduleNext(context, hour, minute, message)
    }

    fun scheduleNext(context: Context, hour: Int, minute: Int, message: String) {
        val triggerMs = nextTriggerMs(hour, minute)
        val pi = buildPendingIntent(context, hour, minute, message)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            }
        } catch (_: SecurityException) {
            am.set(AlarmManager.RTC_WAKEUP, triggerMs, pi)
        }
    }

    private fun nextTriggerMs(hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE,      minute)
            set(Calendar.SECOND,      0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis

    private fun buildPendingIntent(context: Context, hour: Int, minute: Int, message: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, REQUEST_CODE,
            Intent(context, MlDailyAlarmReceiver::class.java).apply {
                action = ACTION_FIRE
                putExtra("hour",    hour)
                putExtra("minute",  minute)
                putExtra("message", message)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

class MlDailyAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> MlDailyAlarms.rescheduleAfterBoot(context)
            MlDailyAlarms.ACTION_FIRE    -> {
                val hour    = intent.getIntExtra("hour",    -1)
                val minute  = intent.getIntExtra("minute",  -1)
                val message = intent.getStringExtra("message") ?: return
                fireNotification(context, message)
                // Self-reschedule for tomorrow
                if (hour >= 0) MlDailyAlarms.scheduleNext(context, hour, minute, message)
            }
        }
    }

    private fun fireNotification(context: Context, message: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            nm.createNotificationChannel(
                NotificationChannel(StationAlertReceiver.CHANNEL_ID, "Station Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
                }
            )
        }
        val openIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentPi = openIntent?.let {
            PendingIntent.getActivity(context, 7712, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val n = NotificationCompat.Builder(context, StationAlertReceiver.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("🚂 Daily Train Reminder")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVibrate(longArrayOf(0, 400, 200, 400, 200, 400))
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            .setAutoCancel(true)
            .apply { contentPi?.let { setContentIntent(it) } }
            .build()
        try { nm.notify(MlDailyAlarms.NOTIFICATION_ID, n) } catch (_: SecurityException) {}
    }
}
