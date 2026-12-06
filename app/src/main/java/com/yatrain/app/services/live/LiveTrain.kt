// LiveTrain.kt — Yatrain Android (port of iOS RailRadar live parsing + LiveRun helpers)
//
//  • RailRadarLive.fetch — GET https://api.railradar.in/v1/trains/{no}/live: the train's
//    whole route with per-station status, scheduled/expected times, delay, platform,
//    distance and isHalt (stop vs. pass-through). Same fields iOS reads.
//  • LiveRun — running status, next halt, ONE delay figure for every card, predicted
//    times and countdown formatting. Derived only from the latest live data (never a
//    simulated timer).

package com.yatrain.app.services.live

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yatrain.app.BuildConfig
import com.yatrain.app.models.Station
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

enum class StationStatus { PASSED, CURRENT, UPCOMING }

data class LiveStation(
    val code: String,
    val name: String,
    val scheduledArrival: String,   // "HH:mm" or "—"
    val expectedArrival: String,
    val scheduledDeparture: String,
    val delayMinutes: Int,
    val platform: String,
    val haltMinutes: Int,
    val distanceKm: Double,
    val status: StationStatus,
    /** null = unknown (treated as a stop); false = the train runs through without stopping. */
    val isStop: Boolean? = null,
    /** Filled in from the Mumbai network (a fast local's skipped station) — no live data. */
    val synthetic: Boolean = false,
)

data class LiveTrain(
    val number: String,
    val name: String,
    val stations: List<LiveStation>,
    val delayMinutes: Int,
    val speedKmph: Int,
    /** "railradar-live" for real tracking, "schedule" for timetable-derived positions. */
    val source: String,
    val fetchedAt: Long = System.currentTimeMillis(),
) {
    val progressPercent: Int get() {
        val total = stations.lastOrNull()?.distanceKm ?: 0.0
        val cur = stations.firstOrNull { it.status == StationStatus.CURRENT }?.distanceKm ?: 0.0
        return if (total > 0) ((cur / total) * 100).toInt().coerceIn(0, 100) else 0
    }
}

enum class RunStatus { NOT_STARTED, RUNNING, DELAYED, STOPPED, COMPLETED }

object LiveRun {
    val IST: ZoneId = ZoneId.of("Asia/Kolkata")

    fun isLive(source: String): Boolean {
        val s = source.lowercase()
        return s.isNotEmpty() && "schedule" !in s && s !in setOf("mock", "pnr-synthetic", "pnr-error", "pnr-live")
    }

    /** The next station the train actually stops at (skips stations it runs through). */
    fun nextHalt(t: LiveTrain): LiveStation? {
        val ci = t.stations.indexOfFirst { it.status == StationStatus.CURRENT }
        if (ci < 0) return t.stations.firstOrNull { it.status == StationStatus.UPCOMING && it.isStop != false }
        return t.stations.drop(ci + 1).firstOrNull { it.isStop != false }
    }

    /** One delay for every card: next halt's live delay, else current station's, else train-level. */
    fun delay(t: LiveTrain): Int {
        nextHalt(t)?.let { if (it.delayMinutes > 0) return it.delayMinutes }
        t.stations.firstOrNull { it.status == StationStatus.CURRENT }?.let { if (it.delayMinutes > 0) return it.delayMinutes }
        return maxOf(0, t.delayMinutes)
    }

    fun status(t: LiveTrain, live: Boolean): RunStatus {
        val st = t.stations
        val last = st.lastOrNull() ?: return RunStatus.NOT_STARTED
        if (last.status == StationStatus.PASSED || last.status == StationStatus.CURRENT) return RunStatus.COMPLETED
        val first = st.first()
        if (first.status == StationStatus.UPCOMING || (first.status == StationStatus.CURRENT && t.speedKmph == 0 && t.progressPercent == 0))
            return RunStatus.NOT_STARTED
        if (live && t.speedKmph == 0 && st.any { it.status == StationStatus.CURRENT && it.isStop == false }) return RunStatus.STOPPED
        return if (delay(t) >= 5) RunStatus.DELAYED else RunStatus.RUNNING
    }

    /** "HH:mm" (IST) → the matching moment nearest now: up to 6 h back, else ahead (epoch ms). */
    fun date(hhmm: String, now: ZonedDateTime = ZonedDateTime.now(IST)): Long? {
        val p = hhmm.trim().split(":")
        if (p.size < 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].take(2).toIntOrNull() ?: return null
        var d = now.toLocalDate().atStartOfDay(IST).plusHours((h % 24).toLong()).plusMinutes(m.toLong())
        if (h >= 24) d = d.plusDays(1)
        if (d.isBefore(now.minusHours(6))) d = d.plusDays(1)
        return d.toInstant().toEpochMilli()
    }

    /** Live predicted arrival at a station (expected, else scheduled). */
    fun predictedArrival(s: LiveStation): Long? = date(s.expectedArrival) ?: date(s.scheduledArrival) ?: date(s.scheduledDeparture)

    fun scheduled(s: LiveStation): String = listOf(s.scheduledArrival, s.scheduledDeparture).firstOrNull { date(it) != null } ?: "—"

    fun mmss(secs: Long): String {
        val s = maxOf(0L, secs)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
    }

    /** Timetable fallback: the Amitesh schedule with positions derived from the current stop. */
    fun fromSchedule(number: String, name: String, schedule: List<Station>, currentIndex: Int, delay: Int, speed: Int): LiveTrain =
        LiveTrain(number, name, schedule.mapIndexed { i, s ->
            LiveStation(
                code = s.code, name = s.name,
                scheduledArrival = s.arrival.ifBlank { "—" }, expectedArrival = s.arrival.ifBlank { "—" },
                scheduledDeparture = s.departure.ifBlank { "—" }, delayMinutes = if (i >= currentIndex) delay else 0,
                platform = s.platform, haltMinutes = s.halt, distanceKm = s.distance.toDoubleOrNull() ?: 0.0,
                status = when { i < currentIndex -> StationStatus.PASSED; i == currentIndex -> StationStatus.CURRENT; else -> StationStatus.UPCOMING },
            )
        }, delay, speed, "schedule")
}

object RailRadarLive {
    private const val BASE = "https://api.railradar.in/v1"

    suspend fun fetch(no: String): LiveTrain? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$BASE/trains/$no/live").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 15_000
                c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
                c.setRequestProperty("Accept", "application/json")
                if (c.responseCode !in 200..299) return@runCatching null
                parse(no, c.inputStream.bufferedReader().use { it.readText() })
            } finally { c.disconnect() }
        }.getOrNull()
    }

    /** GET /v1/stations/{code}/live?hours=4 → train number → (platform, live delay or null). */
    suspend fun board(code: String): Map<String, Pair<String, Int?>> = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$BASE/stations/$code/live?hours=4").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 15_000
                c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
                c.setRequestProperty("Accept", "application/json")
                if (c.responseCode !in 200..299) return@runCatching emptyMap()
                val root = JsonParser.parseString(c.inputStream.bufferedReader().use { it.readText() }).asJsonObject
                val d = root.obj("data") ?: root
                val out = mutableMapOf<String, Pair<String, Int?>>()
                d.arr("trains")?.forEach { el ->
                    val row = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
                    val t = row.obj("train") ?: JsonObject(); val stop = row.obj("stop") ?: JsonObject(); val live = row.obj("live") ?: JsonObject()
                    val no = t.str("number", "trainNumber"); if (no.isEmpty()) return@forEach
                    val pf = live.str("platform").ifEmpty { stop.str("platform") }
                    val delay = live.get("delayMinutes")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
                    out[no] = pf to delay
                }
                out
            } finally { c.disconnect() }
        }.getOrDefault(emptyMap())
    }

    /** GET /v1/stations/{code}/trains — every train halting at the station (timetable), as iOS's fallback. */
    suspend fun stationTrains(code: String): List<com.yatrain.app.models.StationTrain> = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$BASE/stations/$code/trains").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 15_000
                c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
                c.setRequestProperty("Accept", "application/json")
                if (c.responseCode !in 200..299) return@runCatching emptyList()
                val root = JsonParser.parseString(c.inputStream.bufferedReader().use { it.readText() }).asJsonObject
                val d = root.obj("data") ?: root
                d.arr("trains")?.mapNotNull { el ->
                    val row = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val t = row.obj("train") ?: row; val stop = row.obj("stop") ?: row
                    val no = t.str("number", "trainNumber", "trainNo"); if (no.isEmpty()) return@mapNotNull null
                    val src = t.obj("source") ?: JsonObject(); val dst = t.obj("destination") ?: JsonObject()
                    val dep = clean(stop.str("departure", "scheduledDeparture", "std")).takeIf { it != "—" } ?: ""
                    val arr = clean(stop.str("arrival", "scheduledArrival", "sta")).takeIf { it != "—" } ?: ""
                    com.yatrain.app.models.StationTrain(
                        number = no, name = t.str("name", "trainName"), type = t.str("type", "trainType"),
                        source = src.str("name", "stationName"), destination = dst.str("name", "stationName"),
                        departure = dep, arrival = arr, platform = stop.str("platform", "platformNumber"),
                        originatesHere = src.str("code", "stationCode").equals(code, true),
                        terminatesHere = dst.str("code", "stationCode").equals(code, true))
                } ?: emptyList()
            } finally { c.disconnect() }
        }.getOrDefault(emptyList())
    }

    fun parse(no: String, body: String): LiveTrain? {
        val json = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: return null
        if (json.bool("success") == false) return null
        val d = json.obj("data") ?: json
        val live = d.obj("liveData") ?: JsonObject()
        val route = d.arr("route") ?: d.arr("schedule") ?: d.arr("stations") ?: d.arr("trainRoute") ?: return null
        if (route.size() == 0) return null

        val currentCode = live.str("currentStationCode", "currentStation", "currentStnCode")
        val delayGlobal = live.int("delayMinutes", "delay", "overallDelay")
        val lastPassedIdx = live.int("currentStationIndex", "lastStationIndex", "stationIndex")

        var stations = route.mapIndexedNotNull { idx, el ->
            val raw = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapIndexedNotNull null
            val stn = raw.obj("station") ?: raw
            val sched = raw.obj("schedule") ?: raw
            val code = stn.str("stationCode", "code", "stnCode", "StationCode")
            val schArr = sched.str("scheduledArrival", "schArrival", "arrival", "ArrivalTime", "sta")
            val schDep = sched.str("scheduledDeparture", "schDeparture", "departure", "DepartureTime", "std")
            val actArr = sched.str("actualArrival", "expectedArrival", "eta")
            val dly = sched.int("delayMinutes", "delay", "delayArrival", "delayInArrival")
            val dep = raw.bool("hasDeparted") ?: sched.bool("hasDeparted") ?: false
            val arr = raw.bool("hasArrived") ?: sched.bool("hasArrived") ?: false
            val status = when {
                currentCode.isNotEmpty() && code.equals(currentCode, ignoreCase = true) -> StationStatus.CURRENT
                dep -> StationStatus.PASSED
                arr -> StationStatus.CURRENT
                lastPassedIdx > 0 && idx < lastPassedIdx -> StationStatus.PASSED
                lastPassedIdx > 0 && idx == lastPassedIdx -> StationStatus.CURRENT
                else -> StationStatus.UPCOMING
            }
            val km = raw.dbl("distance", "distanceFromSource", "km").takeIf { it > 0 } ?: stn.dbl("distance", "distanceFromSource", "km")
            LiveStation(
                code = code, name = stn.str("stationName", "name", "StationName", "stnName"),
                scheduledArrival = clean(schArr), expectedArrival = clean(actArr.ifEmpty { schArr }),
                scheduledDeparture = clean(schDep), delayMinutes = if (dly > 0) dly else delayGlobal,
                platform = sched.str("platform", "platformNumber", "pfNo", "expectedPlatform"),
                haltMinutes = sched.int("haltMinutes", "halt", "haltTime"), distanceKm = km, status = status,
                isStop = raw.bool("isHalt") ?: sched.bool("isHalt") ?: stn.bool("isHalt"),
            )
        }
        stations = normalise(stations)
        if (stations.isEmpty()) return null
        return LiveTrain(no, d.str("trainName", "name", "TrainName"), stations, delayGlobal,
            live.int("speed", "currentSpeed", "speedKmph"), "railradar-live")
    }

    /** Exactly one CURRENT station (as iOS). */
    private fun normalise(s: List<LiveStation>): List<LiveStation> {
        val cur = s.indices.filter { s[it].status == StationStatus.CURRENT }
        if (cur.size == 1) return s
        if (cur.size > 1) {
            val keep = cur.first()
            return s.mapIndexed { i, st -> if (i in cur && i != keep) st.copy(status = if (i < keep) StationStatus.PASSED else StationStatus.UPCOMING) else st }
        }
        val lastPassed = s.indexOfLast { it.status == StationStatus.PASSED }
        val target = when { lastPassed < 0 -> 0; lastPassed + 1 < s.size -> lastPassed + 1; else -> lastPassed }
        return s.mapIndexed { i, st -> if (i == target) st.copy(status = StationStatus.CURRENT) else st }
    }

    /** Placeholders → "—"; ISO timestamps → "HH:mm" in IST. */
    private fun clean(s: String): String {
        val t = listOf("--", "Source", "Destination").fold(s) { acc, p -> acc.replace(p, "—") }
        if ('T' in t && t.length >= 16) {
            runCatching { return OffsetDateTime.parse(t).atZoneSameInstant(LiveRun.IST).toLocalTime().toString().take(5) }
        }
        return t.ifBlank { "—" }
    }

    // ── tolerant JSON helpers ──
    private fun JsonObject.obj(k: String) = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.arr(k: String): JsonArray? = get(k)?.takeIf { it.isJsonArray }?.asJsonArray
    private fun JsonObject.bool(k: String): Boolean? = get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }
    private fun JsonObject.str(vararg keys: String): String {
        for (k in keys) { val e: JsonElement = get(k) ?: continue; if (e.isJsonPrimitive) return e.asString }
        return ""
    }
    private fun JsonObject.int(vararg keys: String): Int {
        for (k in keys) { val e = get(k) ?: continue; if (e.isJsonPrimitive) runCatching { return e.asDouble.toInt() } }
        return 0
    }
    private fun JsonObject.dbl(vararg keys: String): Double {
        for (k in keys) { val e = get(k) ?: continue; if (e.isJsonPrimitive) runCatching { return e.asDouble } }
        return 0.0
    }
}

/** Today's date in India (for alert ids / day keys). */
fun istToday(): LocalDate = LocalDate.now(LiveRun.IST)
