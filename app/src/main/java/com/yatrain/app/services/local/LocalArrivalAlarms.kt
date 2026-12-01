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
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import com.yatrain.app.services.StationAlertReceiver
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * ArrivalAlertService (native half). The map computes the trigger time from tracking or a
 * journey estimate and calls [schedule] whenever that estimate moves, so the alarm still
 * fires when the app is minimised or the WebView is paused. One active alert at a time
 * (same request code), and [claim] guarantees an alert fires once, whichever side fires first.
 */
object LocalArrivalAlarms {
    const val ACTION_FIRE    = "com.yatrain.app.action.LOCAL_ARRIVAL_ALARM"
    const val ACTION_DISMISS = "com.yatrain.app.action.LOCAL_ARRIVAL_DISMISS"
    const val EXTRA_ID = "id"; const val EXTRA_STATION = "station"; const val EXTRA_LEAD = "lead"; const val EXTRA_BASIS = "basis"
    const val EXTRA_OPEN_TAB = "yatrain_open_tab"
    const val NOTIFICATION_ID = 7703
    private const val REQ_FIRE = 7701
    private const val PREFS = "yatrain_local_alerts"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun firePending(c: Context, id: String, station: String, lead: Int, basis: String): PendingIntent =
        PendingIntent.getBroadcast(c, REQ_FIRE, Intent(c, LocalArrivalReceiver::class.java).apply {
            action = ACTION_FIRE
            putExtra(EXTRA_ID, id); putExtra(EXTRA_STATION, station); putExtra(EXTRA_LEAD, lead); putExtra(EXTRA_BASIS, basis)
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** @return "exact", "inexact" (Android may delay it) or "past" (trigger already passed). */
    fun schedule(c: Context, id: String, station: String, lead: Int, basis: String, triggerAtMs: Long): String {
        val p = prefs(c)
        if (p.getString("active_id", null) != id) {                 // new alert: forget fired flags of older ones
            p.edit().apply { p.all.keys.filter { it.startsWith("fired_") && it != "fired_$id" }.forEach { remove(it) } }.apply()
        }
        p.edit().putString("active_id", id).putString("station", station).putInt("lead", lead)
            .putString("basis", basis).putLong("trigger", triggerAtMs).apply()
        if (triggerAtMs < System.currentTimeMillis() - 60_000) return "past"
        val pi = firePending(c, id, station, lead, basis)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi); "inexact"
            } else { am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi); "exact" }
        } catch (_: SecurityException) { am.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi); "inexact" }
    }

    fun cancel(c: Context) {
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(firePending(c, "", "", 0, ""))
        prefs(c).edit().remove("active_id").remove("trigger").apply()
    }

    fun isActive(c: Context, id: String) = prefs(c).getString("active_id", null) == id

    /** Returns true exactly once per alert id: the caller that gets true sounds the alarm. */
    @Synchronized
    fun claim(c: Context, id: String): Boolean {
        val p = prefs(c)
        if (p.getBoolean("fired_$id", false)) return false
        p.edit().putBoolean("fired_$id", true).commit()
        return true
    }

    fun rescheduleAfterBoot(c: Context) {
        val p = prefs(c)
        val id = p.getString("active_id", null) ?: return
        val trigger = p.getLong("trigger", 0)
        if (trigger > System.currentTimeMillis() && !p.getBoolean("fired_$id", false))
            schedule(c, id, p.getString("station", "") ?: "", p.getInt("lead", 0), p.getString("basis", "") ?: "", trigger)
    }
}

class LocalArrivalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> LocalArrivalAlarms.rescheduleAfterBoot(context)
            LocalArrivalAlarms.ACTION_DISMISS -> LocalArrivalNotifier.dismiss(context)
            LocalArrivalAlarms.ACTION_FIRE -> {
                val id = intent.getStringExtra(LocalArrivalAlarms.EXTRA_ID) ?: return
                if (!LocalArrivalAlarms.isActive(context, id) || !LocalArrivalAlarms.claim(context, id)) return
                val station = intent.getStringExtra(LocalArrivalAlarms.EXTRA_STATION).orEmpty().ifBlank { return }
                val lead = intent.getIntExtra(LocalArrivalAlarms.EXTRA_LEAD, 0)
                val basis = intent.getStringExtra(LocalArrivalAlarms.EXTRA_BASIS).orEmpty()
                val text = LocalLiveFeed.announcement(station, lead)
                LocalArrivalNotifier.post(context, station, text, basis)
                val pending = goAsync()
                LocalArrivalNotifier.speak(context.applicationContext, text) { pending.finish() }
            }
        }
    }
}

object LocalArrivalNotifier {
    fun post(c: Context, station: String, text: String, basis: String) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {            // same channel as the existing station alerts
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            nm.createNotificationChannel(NotificationChannel(StationAlertReceiver.CHANNEL_ID, "Station Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
            })
        }
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            putExtra(LocalArrivalAlarms.EXTRA_OPEN_TAB, "LOCAL"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentPi = open?.let { PendingIntent.getActivity(c, 7702, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        val dismissPi = PendingIntent.getBroadcast(c, 7704, Intent(c, LocalArrivalReceiver::class.java).setAction(LocalArrivalAlarms.ACTION_DISMISS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val note = if (basis == "train") "Based on the train's last tracked position." else "Estimated from journey time. Check the station boards."
        val n = NotificationCompat.Builder(c, StationAlertReceiver.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("🔔 $station")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\n$note"))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVibrate(longArrayOf(0, 400, 200, 400, 200, 400))
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            .setAutoCancel(true)
            .apply { contentPi?.let { setContentIntent(it) } }
            .addAction(0, "Dismiss", dismissPi)
            .build()
        try { nm.notify(LocalArrivalAlarms.NOTIFICATION_ID, n) } catch (_: SecurityException) {}
    }

    fun dismiss(c: Context) = (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(LocalArrivalAlarms.NOTIFICATION_ID)

    /** Speaks [text] once on the alarm audio stream, then releases the engine. Always calls [done] (max ~9 s). */
    fun speak(c: Context, text: String, done: () -> Unit) {
        val main = Handler(Looper.getMainLooper())
        val ref = AtomicReference<TextToSpeech?>()
        val finished = AtomicBoolean(false)
        val finish = Runnable { if (finished.compareAndSet(false, true)) { ref.get()?.shutdown(); done() } }
        main.postDelayed(finish, 9_000)
        ref.set(TextToSpeech(c) { status ->
            main.post {
                val tts = ref.get()
                if (status != TextToSpeech.SUCCESS || tts == null) { finish.run(); return@post }
                tts.language = Locale.forLanguageTag("en-IN")
                tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { main.post(finish) }
                    @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) { main.post(finish) }
                })
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "yatrain-arrival")
            }
        })
    }
}
