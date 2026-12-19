package com.yatrain.app.services.local

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.yatrain.app.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * Next train on the home / lock screen, as iOS (YatrainWidgets + TrainLiveActivityManager).
 *  • The widget: the app saves the next trains of the route on screen (already in the commuter's language);
 *    the widget only reads them. The first train counts down by itself, and an alarm at its departure
 *    moves the list on, so it stays right with no network.
 *  • Follow on lock screen: an ongoing notification for one train, counting down to its departure.
 */
object NextTrainWidget {
    data class Train(val departs: Long, val time: String, val detail: String, val late: String)
    data class Snapshot(val title: String, val trains: List<Train>, val emptyText: String)

    private const val PREFS = "yatrain_next_trains_v1"
    private var lastSaved: String? = null

    fun save(c: Context, s: Snapshot) {
        val o = JSONObject().put("title", s.title).put("empty", s.emptyText).put("trains", JSONArray().apply {
            s.trains.forEach { put(JSONObject().put("d", it.departs).put("t", it.time).put("x", it.detail).put("l", it.late)) }
        })
        val json = o.toString()
        if (json == lastSaved) return
        lastSaved = json
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("s", json).apply()
        refresh(c)
    }

    fun load(c: Context): Snapshot? = runCatching {
        val o = JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("s", null) ?: return null)
        val a = o.getJSONArray("trains")
        Snapshot(o.getString("title"), List(a.length()) { i -> a.getJSONObject(i).let {
            Train(it.getLong("d"), it.getString("t"), it.getString("x"), it.getString("l")) } }, o.optString("empty"))
    }.getOrNull()

    /** Redraw every placed widget. */
    fun refresh(c: Context) {
        val m = AppWidgetManager.getInstance(c)
        val ids = m.getAppWidgetIds(ComponentName(c, NextTrainWidgetProvider::class.java))
        if (ids.isNotEmpty()) NextTrainWidgetProvider.draw(c, m, ids)
    }

    // ── Follow on lock screen ──
    private const val CHANNEL = "follow_train"
    private const val NOTE_ID = 7740
    var following: String? = null
        private set

    /** Posts (or updates) the ongoing notification for [number]: a countdown to [departs]. */
    fun follow(c: Context, number: String, title: String, route: String, departs: Long, status: String) {
        following = number
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Follow a train", NotificationManager.IMPORTANCE_LOW)
            .apply { lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC })
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentTitle(route)
            .setContentText("$title · $status")
            .setWhen(departs).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setTimeoutAfter(maxOf(60_000L, departs - System.currentTimeMillis() + 10 * 60_000L))
            .apply { open?.let { setContentIntent(PendingIntent.getActivity(c, NOTE_ID, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) } }
            .build()
        try { nm.notify(NOTE_ID, n) } catch (_: SecurityException) {}
    }

    fun stop(c: Context) {
        following = null
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTE_ID)
    }
}

class NextTrainWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = draw(c, m, ids)

    companion object {
        private const val ACTION_ROLL = "com.yatrain.app.action.NEXT_TRAIN_ROLL"

        fun draw(c: Context, m: AppWidgetManager, ids: IntArray) {
            val s = NextTrainWidget.load(c)
            val now = System.currentTimeMillis()
            val next = s?.trains?.filter { it.departs > now }.orEmpty()
            val v = RemoteViews(c.packageName, R.layout.widget_next_train)
            v.setTextViewText(R.id.w_title, s?.title ?: "Yatrain")
            val first = next.firstOrNull()
            if (first == null) {
                v.setTextViewText(R.id.w_time1, "")
                v.setViewVisibility(R.id.w_count1, View.GONE)
                v.setTextViewText(R.id.w_detail1, s?.emptyText?.ifBlank { null } ?: "Open Yatrain to choose your trip")
            } else {
                v.setTextViewText(R.id.w_time1, first.time)
                v.setViewVisibility(R.id.w_count1, View.VISIBLE)
                v.setChronometer(R.id.w_count1, SystemClock.elapsedRealtime() + (first.departs - now), null, true)
                v.setChronometerCountDown(R.id.w_count1, true)
                v.setTextViewText(R.id.w_detail1, listOf(first.detail, first.late).filter { it.isNotBlank() }.joinToString(" · "))
            }
            fun line(t: NextTrainWidget.Train?) = t?.let { listOf(it.time, it.detail, it.late).filter { x -> x.isNotBlank() }.joinToString(" · ") } ?: ""
            v.setTextViewText(R.id.w_row2, line(next.getOrNull(1)))
            v.setTextViewText(R.id.w_row3, line(next.getOrNull(2)))
            c.packageManager.getLaunchIntentForPackage(c.packageName)?.let {
                v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(c, 7741, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            m.updateAppWidget(ids, v)
            // When the first train leaves, the list moves on.
            first?.let {
                val pi = PendingIntent.getBroadcast(c, 7742, Intent(c, NextTrainWidgetProvider::class.java).setAction(ACTION_ROLL),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                com.yatrain.app.services.live.ExactAlarms.set(c, it.departs + 5_000, pi)
            }
        }
    }

    override fun onReceive(c: Context, intent: Intent) {
        super.onReceive(c, intent)
        if (intent.action == ACTION_ROLL) NextTrainWidget.refresh(c)
    }
}
