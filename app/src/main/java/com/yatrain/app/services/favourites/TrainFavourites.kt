// TrainFavourites.kt — Yatrain Android (port of iOS TrainFavourites.swift)
// Favourite trains (♡ on Train-tab results) and their recurring alerts.
//
//  • Stored on the device (SharedPreferences, JSON) so they survive relaunches.
//  • An alert fires `leadMinutes` before the train's SCHEDULED time at the chosen
//    station (boarding or destination); live data moves today's alert to the live time.
//  • Recurrences: daily / weekly / every 2 weeks / monthly, start & end dates, and
//    only on days the train runs. Unlike iOS (64 pending notifications), Android
//    schedules the NEXT occurrence of each alert with AlarmManager and chains the
//    following one when it fires (and after a reboot).
//  • Train times are Indian Railways times → all date maths in Asia/Kolkata.

package com.yatrain.app.services.favourites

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
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.yatrain.app.i18n.AppLanguagePrefs
import com.yatrain.app.i18n.IosStrings
import com.yatrain.app.i18n.StationNameL10n
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.UUID

data class FavouriteTrain(
    val number: String,
    val name: String,
    /** Station where the commuter boards (the search's From), and where they get off. */
    val fromCode: String,
    val fromName: String,
    val toCode: String,
    val toName: String,
    /** Scheduled "HH:mm" at fromCode / toCode. */
    val departure: String,
    val arrival: String,
    /** Mon…Sun; empty when unknown. */
    val runningDays: List<Boolean> = emptyList(),
    val addedAt: Long = System.currentTimeMillis(),
)

enum class AlertRecurrence(val key: String) { DAILY("daily"), WEEKLY("weekly"), BIWEEKLY("biweekly"), MONTHLY("monthly") }

data class TrainAlert(
    val id: String = UUID.randomUUID().toString(),
    val trainNumber: String,
    val recurrence: AlertRecurrence = AlertRecurrence.WEEKLY,
    /** Calendar weekdays as on iOS: 1 = Sunday … 7 = Saturday. */
    val weekdays: Set<Int> = emptySet(),
    /** Days of the month (1…31). */
    val monthDays: Set<Int> = emptySet(),
    /** ISO dates (Indian date). */
    val startDate: String = LocalDate.now(TrainFavouritesStore.IST).toString(),
    val endDate: String? = null,
    val leadMinutes: Int = 30,
    /** true → the destination's arrival time; false → the boarding station's departure. */
    val atDestination: Boolean = false,
    val enabled: Boolean = true,
)

object TrainFavouritesStore {
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    val leadOptions = listOf(5, 10, 15, 30)

    private const val PREFS = "yatrain_favourites"
    private const val FAV_KEY = "favourite_trains_v1"
    private const val ALERT_KEY = "train_alerts_v1"
    private const val SCHEDULED_KEY = "scheduled_ids"
    const val ACTION_FIRE = "com.yatrain.app.action.TRAIN_ALERT_FIRE"
    const val CHANNEL_ID = "yatrain_train_alerts"

    private val gson = Gson()
    private val _favourites = MutableStateFlow<List<FavouriteTrain>>(emptyList())
    private val _alerts = MutableStateFlow<List<TrainAlert>>(emptyList())
    val favourites: StateFlow<List<FavouriteTrain>> = _favourites.asStateFlow()
    val alerts: StateFlow<List<TrainAlert>> = _alerts.asStateFlow()

    /** Live re-timings for today's occurrence (alert id → fire time + body), see [applyLive]. */
    private val liveOverrides = mutableMapOf<String, Pair<Long, String>>()
    private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        runCatching {
            gson.fromJson<List<FavouriteTrain>>(p.getString(FAV_KEY, null), object : TypeToken<List<FavouriteTrain>>() {}.type)
        }.getOrNull()?.let { _favourites.value = it }
        runCatching {
            gson.fromJson<List<TrainAlert>>(p.getString(ALERT_KEY, null), object : TypeToken<List<TrainAlert>>() {}.type)
        }.getOrNull()?.let { _alerts.value = it }
        loaded = true
    }

    private fun persist(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(FAV_KEY, gson.toJson(_favourites.value))
            .putString(ALERT_KEY, gson.toJson(_alerts.value))
            .apply()
    }

    // ── Favourites ──────────────────────────────────────────────────────────────
    fun isFavourite(number: String) = _favourites.value.any { it.number == number }
    fun favourite(number: String) = _favourites.value.firstOrNull { it.number == number }
    fun alertsFor(number: String) = _alerts.value.filter { it.trainNumber == number }

    fun addFavourite(c: Context, f: FavouriteTrain) {
        load(c); if (isFavourite(f.number)) return
        _favourites.value = listOf(f) + _favourites.value
        persist(c)
    }

    /** Removes the train and all of its alerts. */
    fun removeFavourite(c: Context, number: String) {
        _favourites.value = _favourites.value.filterNot { it.number == number }
        _alerts.value = _alerts.value.filterNot { it.trainNumber == number }
        persist(c); reschedule(c)
    }

    // ── Alerts ──────────────────────────────────────────────────────────────────
    fun upsert(c: Context, a: TrainAlert) {
        val list = _alerts.value.toMutableList()
        val i = list.indexOfFirst { it.id == a.id }
        if (i >= 0) list[i] = a else list += a
        _alerts.value = list
        persist(c); reschedule(c)
    }

    fun delete(c: Context, id: String) {
        _alerts.value = _alerts.value.filterNot { it.id == id }
        persist(c); reschedule(c)
    }

    fun setEnabled(c: Context, id: String, on: Boolean) {
        _alerts.value = _alerts.value.map { if (it.id == id) it.copy(enabled = on) else it }
        persist(c); reschedule(c)
    }

    // ── Occurrences ─────────────────────────────────────────────────────────────
    /** "16:16", or a 12-hour "4:16P" / "4:16 PM" (older saves stored the card's 12-hour text). */
    fun minutes(hhmm: String): Int? {
        val t = hhmm.trim().uppercase()
        val p = t.replace(".", ":").split(":")
        if (p.size < 2) return null
        var h = p[0].trim().toIntOrNull() ?: return null
        val m = p[1].take(2).toIntOrNull() ?: return null
        val suffix = p[1].drop(2).trim()
        if (suffix.startsWith("P") && h % 12 != 0) h += 12
        if (suffix.startsWith("A") && h == 12) h = 0
        return (h % 24) * 60 + m
    }

    /** iOS weekday numbering (1 = Sunday … 7 = Saturday). */
    private fun iosWeekday(d: LocalDate) = d.dayOfWeek.value % 7 + 1

    /** Journey days (IST) on which this alert applies, from [from] for [days] days. */
    fun journeyDays(a: TrainAlert, train: FavouriteTrain?, from: LocalDate, days: Int = 45): List<LocalDate> {
        val start = LocalDate.parse(a.startDate)
        val first = if (from.isAfter(start)) from else start
        val last = a.endDate?.let { LocalDate.parse(it) }
        val anchorWeek = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        val out = mutableListOf<LocalDate>()
        for (i in 0 until days) {
            val d = first.plusDays(i.toLong())
            if (last != null && d.isAfter(last)) break
            val wd = iosWeekday(d)
            val ok = when (a.recurrence) {
                AlertRecurrence.DAILY -> true
                AlertRecurrence.WEEKLY -> wd in a.weekdays
                AlertRecurrence.BIWEEKLY -> {
                    val wk = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
                    wd in a.weekdays && ChronoUnit.WEEKS.between(anchorWeek, wk) % 2 == 0L
                }
                AlertRecurrence.MONTHLY -> d.dayOfMonth in a.monthDays
            }
            if (!ok) continue
            // Skip days the train doesn't run (running days are Mon…Sun).
            val rd = train?.runningDays
            if (rd != null && rd.size == 7 && !rd[d.dayOfWeek.value - 1]) continue
            out += d
        }
        return out
    }

    fun fireTime(a: TrainAlert, train: FavouriteTrain, day: LocalDate): ZonedDateTime? {
        val m = minutes(if (a.atDestination) train.arrival else train.departure) ?: return null
        return day.atStartOfDay(IST).plusMinutes((m - a.leadMinutes).toLong())
    }

    fun nextFire(a: TrainAlert, train: FavouriteTrain, now: ZonedDateTime = ZonedDateTime.now(IST)): ZonedDateTime? {
        for (d in journeyDays(a, train, now.toLocalDate().minusDays(1), 400)) {
            val f = fireTime(a, train, d) ?: continue
            if (f.isAfter(now)) return f
        }
        return null
    }

    // ── Scheduling (one AlarmManager alarm per enabled alert: its next occurrence) ──
    fun reschedule(c: Context) {
        load(c)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val before = p.getStringSet(SCHEDULED_KEY, emptySet()) ?: emptySet()
        val now = ZonedDateTime.now(IST)
        val scheduled = mutableSetOf<String>()
        liveOverrides.entries.removeAll { it.value.first < System.currentTimeMillis() }
        for (a in _alerts.value.filter { it.enabled }) {
            val t = favourite(a.trainNumber) ?: continue
            val next = nextFire(a, t, now.plusSeconds(30)) ?: continue
            val at = liveOverrides[a.id]?.first ?: next.toInstant().toEpochMilli()
            setAlarm(c, am, a.id, at)
            scheduled += a.id
        }
        for (gone in before - scheduled) am.cancel(pending(c, gone))
        p.edit().putStringSet(SCHEDULED_KEY, scheduled).apply()
    }

    private fun pending(c: Context, alertId: String): PendingIntent =
        PendingIntent.getBroadcast(
            c, alertId.hashCode(),
            Intent(c, TrainAlertReceiver::class.java).setAction(ACTION_FIRE).putExtra("alertId", alertId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    @Suppress("UNUSED_PARAMETER")
    private fun setAlarm(c: Context, am: AlarmManager, alertId: String, atMs: Long) =
        com.yatrain.app.services.live.ExactAlarms.set(c, atMs, pending(c, alertId))

    /** Live data: move today's alert for this train to the live time at the chosen station. */
    fun applyLive(c: Context, trainNumber: String, liveAtStation: (code: String) -> Triple<Long, Int, String>?) {
        load(c)
        val fav = favourite(trainNumber) ?: return
        val lang = AppLanguagePrefs.get(c)
        var changed = false
        for (a in _alerts.value.filter { it.enabled && it.trainNumber == trainNumber }) {
            val code = (if (a.atDestination) fav.toCode else fav.fromCode).uppercase()
            val (liveMs, delay, platform) = liveAtStation(code) ?: continue
            val schedMin = minutes(if (a.atDestination) fav.arrival else fav.departure) ?: continue
            val sched = LocalDate.now(IST).atStartOfDay(IST).plusMinutes(schedMin.toLong()).toInstant().toEpochMilli()
            headsUp(c, a, fav, sched, liveMs, delay, platform)
            if (kotlin.math.abs(liveMs - sched) < 60_000) continue                // on time: nothing to move
            val fire = liveMs - a.leadMinutes * 60_000L
            if (fire < System.currentTimeMillis() + 30_000) continue
            val station = StationNameL10n.name(StationNameL10n.display(if (a.atDestination) fav.toName else fav.fromName), lang)
            val hhmm = java.time.Instant.ofEpochMilli(liveMs).atZone(IST).toLocalTime().toString().take(5)
            liveOverrides[a.id] = fire to IosStrings.f("fav.n.live", lang, station, hhmm, delay, a.leadMinutes)
            changed = true
        }
        if (changed) reschedule(c)
    }

    // ── Heads-up: tell the commuter the moment their saved train changes (as iOS) ──
    /** Within 3 h of today's trip: notify at once when the train turns late (5+ min), gets 10+ min later
     *  than last told, or its platform at the commuter's station changes. Each change is told once. */
    private fun headsUp(c: Context, a: TrainAlert, fav: FavouriteTrain, sched: Long, liveMs: Long, delay: Int, platform: String) {
        val now = System.currentTimeMillis()
        if (sched - now > 3 * 3_600_000L || liveMs < now - 10 * 60_000L) return
        val day = java.time.Instant.ofEpochMilli(sched).atZone(IST).toLocalDate().toString()
        val key = "${a.id}-$day"
        val prefs = c.getSharedPreferences("yatrain_train_headsup_v1", Context.MODE_PRIVATE)
        val told = prefs.getInt("$key.delay", 0)
        val oldPf = prefs.getString("$key.pf", "") ?: ""
        val pf = platform.trim().replace("—", "")
        val lang = AppLanguagePrefs.get(c)
        val station = StationNameL10n.name(StationNameL10n.display(if (a.atDestination) fav.toName else fav.fromName), lang)
        val hhmm = java.time.Instant.ofEpochMilli(liveMs).atZone(IST).toLocalTime()
            .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
        val bodies = mutableListOf<String>()
        val ed = prefs.edit()
        // Only this trip's day is kept, so the file stays small.
        prefs.all.keys.filter { !it.contains(day) }.forEach { ed.remove(it) }
        if (delay >= 5 && (told == 0 || delay >= told + 10)) {
            bodies += IosStrings.f("fav.h.late", lang, fav.number, delay, hhmm, station); ed.putInt("$key.delay", delay)
        }
        if (pf.isNotEmpty()) {
            if (oldPf.isNotEmpty() && oldPf != pf) bodies += IosStrings.f("fav.h.platform", lang, fav.number, pf, station)
            ed.putString("$key.pf", pf)
        }
        ed.apply()
        if (bodies.isEmpty()) return
        val title = if (fav.name.isBlank()) IosStrings.f("fav.n.title_no_name", lang, fav.number)
                    else IosStrings.f("fav.n.title", lang, fav.name, fav.number)
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(NotificationChannel(HEADSUP_CHANNEL, "Train changes", NotificationManager.IMPORTANCE_HIGH))
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP); putExtra("open_train", fav.number)
        }
        val body = bodies.joinToString("\n")
        val n = NotificationCompat.Builder(c, HEADSUP_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .apply { open?.let { setContentIntent(PendingIntent.getActivity(c, key.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) } }
            .build()
        try { nm.notify(("th$key$now").hashCode(), n) } catch (_: SecurityException) {}
    }
    private const val HEADSUP_CHANNEL = "train_changes"

    // ── Notification ────────────────────────────────────────────────────────────
    fun notify(c: Context, alertId: String) {
        load(c)
        val a = _alerts.value.firstOrNull { it.id == alertId && it.enabled } ?: return
        val t = favourite(a.trainNumber) ?: return
        val lang = AppLanguagePrefs.get(c)
        val title = if (t.name.isBlank()) IosStrings.f("fav.n.title_no_name", lang, t.number)
                    else IosStrings.f("fav.n.title", lang, t.name, t.number)
        val station = StationNameL10n.name(StationNameL10n.display(if (a.atDestination) t.toName else t.fromName), lang,
            if (a.atDestination) t.toCode else t.fromCode)
        val body = liveOverrides.remove(a.id)?.second
            ?: IosStrings.f(if (a.atDestination) "fav.n.body_arr" else "fav.n.body_dep", lang,
                station, if (a.atDestination) t.arrival else t.departure, a.leadMinutes)

        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Train alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
            })
        }
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra("open_train", t.number)
        }
        val n = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .apply { open?.let { setContentIntent(PendingIntent.getActivity(c, a.id.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) } }
            .build()
        try { nm.notify(a.id.hashCode(), n) } catch (_: SecurityException) {}
    }
}

/** Fires a favourite-train alert, then chains that alert's next occurrence. */
class TrainAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            TrainFavouritesStore.ACTION_FIRE -> {
                intent.getStringExtra("alertId")?.let { TrainFavouritesStore.notify(context, it) }
                TrainFavouritesStore.reschedule(context)
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> TrainFavouritesStore.reschedule(context)
        }
    }
}
