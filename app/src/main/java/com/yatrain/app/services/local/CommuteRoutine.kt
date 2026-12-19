package com.yatrain.app.services.local

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.yatrain.app.i18n.AppLanguagePrefs
import com.yatrain.app.i18n.IosStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.services.favourites.TrainFavouritesStore
import com.yatrain.app.ui.screens.search.MlStation
import com.yatrain.app.ui.screens.search.mumbaiLocalStations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * Learns your routine, as iOS (CommuteRoutine.swift), on the phone only. Every FROM → TO looked up is noted,
 * and every train opened or followed on it.
 *  • Several usual trips: each route's look-ups are grouped by time of day; a group seen on 3+ days is a usual.
 *  • Recent counts more: a trip weighs half as much every 14 days, so a new route takes over in about a week
 *    and an old one fades out.
 *  • Days: Mon–Fri when 3+ of them were seen, else the days seen; Saturday if seen; Sunday if seen twice.
 *  • The usual train: opened on 2+ days near that time, else a saved one.
 *  • Which one now: due soonest today; the one starting at the station you are at first.
 *  • Only travelled one way? The way back is suggested (no reminder).
 *  • Corrections ("Not my usual", "Change time") beat anything learned.
 * Reminder: 15 min before, on travel days only, not when the trip was already looked up that day; when the
 * usual train is known its live delay and platform are checked first and the reminder says so.
 */
object CommuteRoutine {
    data class Usual(
        val fromCode: String, val fromName: String, val toCode: String, val toName: String,
        /** Minutes after midnight (Indian time). */
        val minute: Int,
        val days: Set<DayOfWeek>,
        val trainNumber: String?, val trainTime: String?,
        /** Inferred way back: offered, never reminded. */
        val suggested: Boolean,
        val score: Double,
    ) {
        val id get() = "$fromCode|$fromName>$toCode|$toName@${minute / 30}"
    }

    private data class Trip(val fc: String, val fn: String, val tc: String, val tn: String, val at: Long)
    private data class Tap(val fc: String, val fn: String, val tc: String, val tn: String, val n: String, val dep: String, val at: Long)
    private data class Fix(val fc: String, val tc: String, val minute: Int, val hide: Boolean, val setMinute: Int?)

    private const val PREFS = "yatrain_routine_v1"
    private const val CHANNEL = "routine"
    const val ACTION_FIRE = "com.yatrain.app.action.ROUTINE_FIRE"
    private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    private val _usuals = MutableStateFlow<List<Usual>>(emptyList())
    val usuals: StateFlow<List<Usual>> = _usuals
    private var trips = mutableListOf<Trip>()
    private var taps = mutableListOf<Tap>()
    private var fixes = mutableListOf<Fix>()
    private var app: Context? = null

    fun init(c: Context) {
        app = c.applicationContext
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        trips = arr(p.getString("trips", "[]")) { Trip(it.getString("fc"), it.getString("fn"), it.getString("tc"), it.getString("tn"), it.getLong("at")) }
        taps = arr(p.getString("taps", "[]")) { Tap(it.getString("fc"), it.getString("fn"), it.getString("tc"), it.getString("tn"), it.getString("n"), it.getString("dep"), it.getLong("at")) }
        fixes = arr(p.getString("fixes", "[]")) { Fix(it.getString("fc"), it.getString("tc"), it.getInt("m"), it.getBoolean("hide"), if (it.has("set")) it.getInt("set") else null) }
        _usuals.value = find()
    }

    private fun <T> arr(raw: String?, f: (JSONObject) -> T): MutableList<T> = runCatching {
        val a = JSONArray(raw ?: "[]"); MutableList(a.length()) { f(a.getJSONObject(it)) }
    }.getOrDefault(mutableListOf())

    // ── Learning ──

    /** A route was looked up. */
    fun record(from: MlStation, to: MlStation) {
        val c = app ?: return
        if (from.code.equals(to.code, true) && from.name == to.name) return
        val now = System.currentTimeMillis()
        // The same trip again within 90 min is the same journey.
        trips.lastOrNull { it.fc == from.code && it.tc == to.code }?.let { if (now - it.at < 90 * 60_000L) return }
        trips.add(Trip(from.code, from.name, to.code, to.name, now))
        trips = trips.filter { now - it.at < 60 * 86_400_000L }.takeLast(300).toMutableList()
        relearn(c)
    }

    /** A train was opened or followed on a route. */
    fun noteTrain(from: MlStation, to: MlStation, number: String, time: String) {
        val c = app ?: return
        if (number.isBlank() || (from.code == to.code && from.name == to.name)) return
        val now = System.currentTimeMillis()
        val today = LocalDate.now(IST)
        if (taps.any { it.n == number && it.fc == from.code && it.tc == to.code && day(it.at) == today }) return
        taps.add(Tap(from.code, from.name, to.code, to.name, number, time, now))
        taps = taps.filter { now - it.at < 60 * 86_400_000L }.takeLast(300).toMutableList()
        relearn(c)
    }

    // ── Corrections ──

    fun hide(u: Usual) = fix(Fix(u.fromCode, u.toCode, u.minute, true, null), u)
    fun setTime(u: Usual, minute: Int) = fix(Fix(u.fromCode, u.toCode, minute, false, minute), u)
    private fun fix(f: Fix, u: Usual) {
        val c = app ?: return
        fixes.removeAll { it.fc == u.fromCode && it.tc == u.toCode && abs(it.minute - u.minute) <= 90 }
        fixes.add(f); relearn(c)
    }

    /** "Forget my routine": everything learned goes. */
    fun forget() {
        val c = app ?: return
        trips.clear(); taps.clear(); fixes.clear(); relearn(c)
    }

    // ── Which one now ──

    private fun nowMinute() = ZonedDateTime.now(IST).let { it.hour * 60 + it.minute }

    /** In the order to show now: due soonest today first; the one starting at [near] ahead of the rest. */
    fun ordered(list: List<Usual> = _usuals.value, near: MlStation? = null): List<Usual> {
        val today = ZonedDateTime.now(IST).dayOfWeek
        val nowMin = nowMinute()
        fun cost(u: Usual): Double {
            val delta = u.minute - nowMin
            var c = if (delta in -60..180) abs(delta).toDouble() else 1000.0 + ((delta + 1440) % 1440)
            if (today !in u.days && !u.suggested) c += 3000
            if (u.suggested) c += 200
            if (near != null && u.fromCode == near.code) c -= 800
            return c
        }
        return list.sortedBy(::cost)
    }

    /** Is [u] the trip to offer right now (1 h before to 3 h after its time, today)? */
    fun isNow(u: Usual, near: MlStation? = null): Boolean {
        val delta = u.minute - nowMinute()
        val today = ZonedDateTime.now(IST).dayOfWeek
        return (near?.code == u.fromCode || delta in -60..180) && (today in u.days || u.suggested)
    }

    fun stations(u: Usual): Pair<MlStation, MlStation>? {
        fun st(code: String, name: String) = mumbaiLocalStations.firstOrNull { it.code == code && it.name == name }
            ?: mumbaiLocalStations.firstOrNull { it.code == code }
        val f = st(u.fromCode, u.fromName) ?: return null
        val t = st(u.toCode, u.toName) ?: return null
        return f to t
    }

    /** "8:10 AM" */
    fun clock(minute: Int): String {
        val h = minute / 60 % 24; val m = minute % 60
        return "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
    }

    /** "Weekdays", "Mon–Sat", "Every day" or "Mon, Wed, Fri" in the app's language. */
    fun daysText(days: Set<DayOfWeek>, lang: String): String {
        val wk = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        return when {
            days == wk -> IosStrings.t("routine.days_weekdays", lang)
            days == wk + DayOfWeek.SATURDAY -> IosStrings.t("routine.days_mon_sat", lang)
            days.size == 7 -> IosStrings.t("routine.days_daily", lang)
            else -> DayOfWeek.entries.filter { it in days }.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale(lang)) }
        }
    }

    fun hhmm(s: String): Int? = s.replace(".", ":").split(":").let { p ->
        val h = p.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.take(2)?.toIntOrNull() ?: return null
        (h % 24) * 60 + m
    }

    // ── The learning itself ──

    private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(IST).toLocalDate()
    private fun minuteOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(IST).let { it.hour * 60 + it.minute }

    private fun relearn(c: Context) {
        save(c)
        val u = find()
        if (u != _usuals.value) _usuals.value = u
        schedule(c)
    }

    private fun find(): List<Usual> {
        val now = System.currentTimeMillis()
        fun weight(at: Long) = 0.5.pow((now - at) / 86_400_000.0 / 14)
        val out = mutableListOf<Usual>()
        for ((_, list) in trips.groupBy { it.fc + "|" + it.fn + ">" + it.tc + "|" + it.tn }) {
            val first = list.first()
            // Group by time of day: a new group 60+ min after the group's start.
            val clusters = mutableListOf<MutableList<Trip>>()
            for (t in list.sortedBy { minuteOf(it.at) }) {
                val g = clusters.lastOrNull()
                if (g != null && minuteOf(t.at) - minuteOf(g.first().at) <= 60) g.add(t) else clusters.add(mutableListOf(t))
            }
            for (cl in clusters) {
                val score = cl.sumOf { weight(it.at) }
                if (cl.map { day(it.at) }.toSet().size < 3 || score < 1.2) continue
                val mins = cl.map { minuteOf(it.at) }.sorted()
                var minute = mins[mins.size / 2]
                val fx = fixes.firstOrNull { it.fc == first.fc && it.tc == first.tc && abs(it.minute - minute) <= 90 }
                if (fx != null) { if (fx.hide) continue; fx.setMinute?.let { minute = it } }
                // Days travelled.
                val seen = cl.map { Instant.ofEpochMilli(it.at).atZone(IST).dayOfWeek }
                val weekdaysSeen = seen.filter { it != DayOfWeek.SATURDAY && it != DayOfWeek.SUNDAY }.toSet()
                val days = mutableSetOf<DayOfWeek>()
                if (weekdaysSeen.size >= 3) days += listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
                else days += weekdaysSeen
                if (DayOfWeek.SATURDAY in seen) days += DayOfWeek.SATURDAY
                if (cl.filter { Instant.ofEpochMilli(it.at).atZone(IST).dayOfWeek == DayOfWeek.SUNDAY }.map { day(it.at) }.toSet().size >= 2) days += DayOfWeek.SUNDAY
                // The usual train.
                val near = taps.filter { it.fc == first.fc && it.tc == first.tc && abs((hhmm(it.dep) ?: -999) - minute) <= 75 }
                var train: Pair<String, String>? = near.groupBy { it.n }
                    .filter { (_, v) -> v.map { day(it.at) }.toSet().size >= 2 }
                    .maxWithOrNull(compareBy({ it.value.size }, { it.value.last().at }))
                    ?.let { it.key to it.value.last().dep }
                if (train == null) train = TrainFavouritesStore.favourites.value.firstOrNull { f ->
                    f.fromCode.equals(first.fc, true) && f.toCode.equals(first.tc, true) && abs((hhmm(f.departure) ?: -999) - minute) <= 75
                }?.let { it.number to it.departure }
                out += Usual(first.fc, first.fn, first.tc, first.tn, minute,
                    days.ifEmpty { DayOfWeek.entries.filter { it != DayOfWeek.SUNDAY }.toSet() },
                    train?.first, train?.second, false, score)
            }
        }
        val top = out.sortedByDescending { it.score }.take(4).toMutableList()
        // Only ever travelled one way: suggest the way back.
        for (u in top.toList()) {
            if (top.size >= 4 || top.any { it.fromCode == u.toCode && it.toCode == u.fromCode }) continue
            val back = if (u.minute < 14 * 60) 18 * 60 else 8 * 60 + 30
            if (fixes.any { it.fc == u.toCode && it.tc == u.fromCode && it.hide && abs(it.minute - back) <= 90 }) continue
            top += Usual(u.toCode, u.toName, u.fromCode, u.fromName, back, u.days, null, null, true, 0.0)
        }
        return top
    }

    private fun save(c: Context) {
        val t = JSONArray(); trips.forEach { t.put(JSONObject().put("fc", it.fc).put("fn", it.fn).put("tc", it.tc).put("tn", it.tn).put("at", it.at)) }
        val p = JSONArray(); taps.forEach { p.put(JSONObject().put("fc", it.fc).put("fn", it.fn).put("tc", it.tc).put("tn", it.tn).put("n", it.n).put("dep", it.dep).put("at", it.at)) }
        val f = JSONArray(); fixes.forEach { x -> f.put(JSONObject().put("fc", x.fc).put("tc", x.tc).put("m", x.minute).put("hide", x.hide).apply { x.setMinute?.let { put("set", it) } }) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("trips", t.toString()).putString("taps", p.toString()).putString("fixes", f.toString()).apply()
    }

    // ── Reminder ──

    private fun pending(c: Context) = PendingIntent.getBroadcast(c, 7730, Intent(c, RoutineReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun reminderMinute(u: Usual) = (u.trainTime?.let(::hhmm) ?: u.minute) - 15

    private fun lookedUp(u: Usual, on: LocalDate, before: Long) = trips.any {
        it.fc == u.fromCode && it.tc == u.toCode && day(it.at) == on && it.at < before && minuteOf(it.at) >= u.minute - 180
    }

    /** The next reminder over all usual trips: (time, trip). */
    private fun next(): Pair<ZonedDateTime, Usual>? {
        val now = ZonedDateTime.now(IST)
        return _usuals.value.filter { !it.suggested }.flatMap { u ->
            (0..7).mapNotNull { i ->
                val d = now.toLocalDate().plusDays(i.toLong())
                if (d.dayOfWeek !in u.days) return@mapNotNull null
                val at = d.atStartOfDay(IST).plusMinutes(reminderMinute(u).toLong())
                if (!at.isAfter(now.plusSeconds(30)) || lookedUp(u, d, at.toInstant().toEpochMilli())) null else at to u
            }
        }.minByOrNull { it.first }
    }

    fun schedule(c: Context) {
        val am = c.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val n = next() ?: run { am.cancel(pending(c)); return }
        com.yatrain.app.services.live.ExactAlarms.set(c, n.first.toInstant().toEpochMilli(), pending(c))
    }

    /** The reminder is due: the trip due now (not already looked up today), with its train's live status. */
    suspend fun fire(c: Context) {
        val now = ZonedDateTime.now(IST)
        val nowMin = now.hour * 60 + now.minute
        val u = _usuals.value.filter { !it.suggested && now.dayOfWeek in it.days }
            .minByOrNull { abs(reminderMinute(it) - nowMin) }
            ?.takeIf { abs(reminderMinute(it) - nowMin) <= 10 } ?: return
        if (lookedUp(u, now.toLocalDate(), System.currentTimeMillis())) return
        val lang = AppLanguagePrefs.get(c)
        val from = StationNameL10n.name(u.fromName, lang); val to = StationNameL10n.name(u.toName, lang)
        val body = if (u.trainNumber != null && u.trainTime != null) {
            val time = clock(hhmm(u.trainTime) ?: u.minute)
            // The usual train, live at FROM: delay and platform.
            val live = withTimeoutOrNull(12_000) { com.yatrain.app.services.live.RailRadarLive.board(u.fromCode) }?.get(u.trainNumber)
            val delay = live?.second
            val pf = live?.first?.takeIf { it.isNotBlank() }?.let { " " + IosStrings.f("bw.pf", lang, it) + "." } ?: ""
            when {
                delay != null && delay >= 2 -> IosStrings.f("routine.n.late", lang, time, u.trainNumber, delay.toString()) + pf
                delay != null -> IosStrings.f("routine.n.ontime", lang, time, u.trainNumber) + pf
                else -> IosStrings.f("routine.n.train", lang, time, u.trainNumber, to, from)
            }
        } else IosStrings.f("routine.n.body", lang, from, to, clock(u.minute))
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Your usual train", NotificationManager.IMPORTANCE_HIGH))
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(IosStrings.f("routine.n.title", lang)).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .apply { open?.let { setContentIntent(PendingIntent.getActivity(c, 7731, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) } }
            .build()
        try { nm.notify(7732, n) } catch (_: SecurityException) {}
    }
}

/** Fires the usual-trip reminder and sets the next one; re-arms after a reboot or app update. */
class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        CommuteRoutine.init(context)
        if (intent.action != CommuteRoutine.ACTION_FIRE) { CommuteRoutine.schedule(context); return }
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { CommuteRoutine.fire(context) } finally {
                CommuteRoutine.schedule(context)
                done.finish()
            }
        }
    }
}
