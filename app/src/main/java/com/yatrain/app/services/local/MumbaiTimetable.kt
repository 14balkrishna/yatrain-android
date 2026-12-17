package com.yatrain.app.services.local

import android.content.Context
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * The whole day's Mumbai local timetable, bundled with the app (assets/mumbai_timetable.json, built from
 * RailRadar's station timetables by the iOS repo's tools/build_local_timetable.py). The same file and logic
 * as iOS MumbaiTimetable.swift: every train, every stop, any day — so the board can show the full day,
 * earlier trains and other days without a request.
 *
 * Stop times are minutes from midnight of the day the train starts (over 1440 after midnight); -1 = none.
 * A service day runs 3 AM to 3 AM, so the 1:24 AM train belongs to the evening before.
 */
object MumbaiTimetable {
    class Stop(val code: String, val arr: Int, val dep: Int) {
        /** When the train leaves (or, at its last stop, arrives). */
        val time: Int get() = if (dep >= 0) dep else arr
    }
    class Train(val number: String, val name: String, val type: String, val days: Int,
                val src: String, val dst: String, val stops: List<Stop>) {
        /** Runs on [date] (bit 0 = Monday). */
        fun runsOn(date: LocalDate): Boolean = days == 0 || (days shr (date.dayOfWeek.value - 1)) and 1 == 1
        val runsOnLabels: List<String> get() =
            listOf("M", "T", "W", "Th", "F", "Sa", "Su").filterIndexed { i, _ -> (days shr i) and 1 == 1 }
    }
    class Book(val built: String, val names: Map<String, String>, val trains: List<Train>,
               val byNumber: Map<String, Train>, val at: Map<String, List<Pair<Train, Stop>>>)

    val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    /** A service day starts at 3 AM. */
    const val DAY_START_MINS = 180
    /** Days ahead the picker offers (today + 6). */
    const val MAX_DAYS = 7

    private var app: Context? = null
    fun init(ctx: Context) { app = ctx.applicationContext }

    @Volatile private var cached: Book? = null
    private val lock = Mutex()

    /** The bundled book, read once (about 1.2 MB). Null if it can't be read. */
    suspend fun book(): Book? = cached ?: lock.withLock {
        cached ?: withContext(Dispatchers.Default) { runCatching { load() }.getOrNull() }?.also { cached = it }
    }
    /** The book if it has been read already. */
    fun bookNow(): Book? = cached

    private fun load(): Book? {
        val ctx = app ?: return null
        val text = ctx.assets.open("mumbai_timetable.json").bufferedReader().use { it.readText() }
        val root = JsonParser.parseString(text).asJsonObject
        val names = root.getAsJsonObject("stations").entrySet().associate { it.key to it.value.asString }
        val trains = root.getAsJsonArray("trains").map { el ->
            val o = el.asJsonObject
            Train(o["n"].asString, o["name"]?.asString.orEmpty(), o["type"]?.asString.orEmpty(), o["days"]?.asInt ?: 127,
                o["src"]?.asString.orEmpty(), o["dst"]?.asString.orEmpty(),
                o.getAsJsonArray("stops").map { s -> val a = s.asJsonArray; 
                    // The source pads every halt to "arrive 22:30, leave 22:31". The railway's timetable
                    // (and m-Indicator) has one time per halt, the arrival: use it for both.
                    val arr = a[1].asInt; val dep = a[2].asInt
                    Stop(a[0].asString, arr, if (arr >= 0 && dep >= 0) arr else dep) })
        }
        val at = HashMap<String, MutableList<Pair<Train, Stop>>>()
        for (t in trains) for (s in t.stops) at.getOrPut(s.code) { mutableListOf() }.add(t to s)
        return Book(root["built"]?.asString.orEmpty(), names, trains, trains.associateBy { it.number }, at)
    }

    fun has(code: String): Boolean = bookNow()?.at?.containsKey(code.uppercase()) == true

    // ── Service days ─────────────────────────────────────────────────────────

    /** Today's service date: the calendar date of (now − 3 h) in Mumbai. */
    fun todayServiceDate(nowMs: Long = System.currentTimeMillis()): LocalDate =
        java.time.Instant.ofEpochMilli(nowMs).atZone(IST).minusMinutes(DAY_START_MINS.toLong()).toLocalDate()

    /** The service date [ms] falls in. */
    fun serviceDateOf(ms: Long): LocalDate = todayServiceDate(ms)

    /** Epoch ms of clock time [mins] (any value; taken mod 1440) within service day [date]. */
    fun atMs(date: LocalDate, mins: Int): Long {
        val clock = ((mins % 1440) + 1440) % 1440
        val sd = (clock - DAY_START_MINS + 1440) % 1440
        return date.atStartOfDay(IST).plusMinutes((DAY_START_MINS + sd).toLong()).toInstant().toEpochMilli()
    }

    /** The calendar date the train started on, for a stop at [mins] that falls at [ms]. */
    private fun startDate(ms: Long, mins: Int): LocalDate =
        java.time.Instant.ofEpochMilli(ms).atZone(IST).toLocalDate().minusDays((mins / 1440).toLong())

    fun hhmm(m: Int): String { val c = ((m % 1440) + 1440) % 1440; return "%02d:%02d".format(c / 60, c % 60) }

    /** Suburban EMUs (5-digit 9xxxx), as the rest of the local board. */
    fun isLocal(t: Train): Boolean = t.number.length == 5 && t.number.startsWith("9") && t.number.all(Char::isDigit)

    // ── Station board ───────────────────────────────────────────────────────

    class Departure(val train: Train, val stop: Stop, val atMs: Long)

    /** Every local leaving one of [codes] on service day [date], in time order. Trains ending there are left out. */
    suspend fun departures(codes: List<String>, date: LocalDate): List<Departure>? {
        val b = book() ?: return null
        val up = codes.map { it.uppercase() }.distinct()
        if (up.none { b.at.containsKey(it) }) return null
        val seen = HashSet<String>()
        return up.flatMap { code ->
            b.at[code].orEmpty().mapNotNull { (t, s) ->
                if (s.dep < 0 || !isLocal(t) || t.dst.uppercase() in up) return@mapNotNull null
                val ms = atMs(date, s.dep)
                if (!t.runsOn(startDate(ms, s.dep))) return@mapNotNull null
                Departure(t, s, ms)
            }
        }.sortedWith(compareBy({ it.atMs }, { it.train.number })).filter { seen.add(it.train.number) }
    }

    // ── Between two stations ────────────────────────────────────────────────

    /** Locals calling at one of [from] and later at one of [to], as the between-stations lookup gives them. */
    suspend fun between(from: List<String>, to: List<String>): List<com.yatrain.app.models.BetweenTrain> {
        val b = book() ?: return emptyList()
        val f = from.map { it.uppercase() }.toSet(); val t = to.map { it.uppercase() }.toSet()
        val out = mutableListOf<com.yatrain.app.models.BetweenTrain>()
        for ((code, list) in b.at) {
            if (code !in f) continue
            for ((train, s) in list) {
                if (s.dep < 0 || !isLocal(train)) continue
                val i = train.stops.indexOf(s)
                val end = train.stops.drop(i + 1).firstOrNull { it.code.uppercase() in t } ?: continue
                out += com.yatrain.app.models.BetweenTrain(
                    number = train.number, name = train.name,
                    source = b.names[s.code] ?: s.code, sourceCode = s.code,
                    destination = b.names[end.code] ?: end.code, destinationCode = end.code,
                    departureTime = hhmm(s.dep), arrivalTime = hhmm(end.time),
                    runsOn = train.runsOnLabels,
                    terminus = b.names[train.dst] ?: train.dst)
            }
        }
        return out.distinctBy { it.number }
    }

    /** Stop names of train [number] from the first of [from] to [to] (or its end); null if it isn't bundled. */
    fun stopNames(number: String, from: List<String>, to: String? = null): List<String>? {
        val b = bookNow() ?: return null
        val t = b.byNumber[number] ?: return null
        val f = from.map { it.uppercase() }.toSet()
        val i = t.stops.indexOfFirst { it.code.uppercase() in f }.takeIf { it >= 0 } ?: return null
        val j = to?.let { c -> t.stops.indexOfFirst { it.code.equals(c, true) }.takeIf { it > i } } ?: t.stops.lastIndex
        return t.stops.subList(i, j + 1).map { b.names[it.code] ?: it.code }
    }

    /** The bundled train by number (its every halt, origin to terminus), if the book has been read. */
    fun train(number: String): Train? = bookNow()?.byNumber?.get(number)

    fun name(code: String): String = bookNow()?.names?.get(code) ?: code

    /** Timetable minutes (after the start day's midnight) the train leaves [from] and reaches [to]. */
    fun times(number: String, from: String, to: String): Pair<Int, Int>? {
        val t = train(number) ?: return null
        val i = t.stops.indexOfFirst { it.code.equals(from, true) }.takeIf { it >= 0 } ?: return null
        val j = t.stops.indices.firstOrNull { it > i && t.stops[it].code.equals(to, true) } ?: return null
        val a = t.stops[i]; val b = t.stops[j]
        return (if (a.dep >= 0) a.dep else a.arr) to (if (b.arr >= 0) b.arr else b.dep)
    }

    /** Halts the train makes after [from] up to and including [to]. */
    fun hops(number: String, from: String, to: String): Int? {
        val t = train(number) ?: return null
        val i = t.stops.indexOfFirst { it.code.equals(from, true) }.takeIf { it >= 0 } ?: return null
        val j = t.stops.indices.firstOrNull { it > i && t.stops[it].code.equals(to, true) } ?: return null
        return j - i
    }

    /** Midnight (epoch ms, IST) of the day a run starts, from one departure: it leaves [code] at [atMs]. */
    fun startMidnight(number: String, code: String, atMs: Long): Long {
        val s = train(number)?.stops?.firstOrNull { it.code.equals(code, true) }
        val m = s?.let { if (it.dep >= 0) it.dep else it.arr } ?: 0
        // Snap to a midnight: [atMs] is only known to the minute.
        return java.time.Instant.ofEpochMilli(atMs - m * 60_000L + 6 * 3_600_000L).atZone(IST)
            .toLocalDate().atStartOfDay(IST).toInstant().toEpochMilli()
    }

    // ── Fast / slow, from the stops themselves ──────────────────────────────

    private val routeCodes: List<List<String>> by lazy {
        MumbaiLocalNetwork.routes.map { r -> r.stops.mapNotNull { MumbaiLocalNetwork.station(it)?.codes?.get(r.line) } }
    }
    private val sfCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /**
     * true = fast (two of its stops in a row aren't neighbours on any line: it ran past the stations between),
     * false = slow (every hop is to the next station); the same on any day, without the live platform. Hop by
     * hop, so a Central train isn't judged against the Harbour stations it shares a few codes with. As iOS.
     */
    fun isFast(number: String): Boolean? {
        sfCache[number]?.let { return when (it) { "F" -> true; "S" -> false; else -> null } }
        val t = bookNow()?.byNumber?.get(number) ?: return null
        var seen = false; var skips = false
        for ((a, b) in t.stops.zipWithNext()) {
            val gaps = routeCodes.mapNotNull { r ->
                val i = r.indexOf(a.code); val j = r.indexOf(b.code)
                if (i < 0 || j < 0) null else kotlin.math.abs(i - j)
            }
            if (gaps.isEmpty()) continue
            seen = true
            if (1 !in gaps) { skips = true; break }
        }
        val v = if (!seen) "?" else if (skips) "F" else "S"
        sfCache[number] = v
        return when (v) { "F" -> true; "S" -> false; else -> null }
    }
}
