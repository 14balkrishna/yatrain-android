package com.yatrain.app.services.local

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yatrain.app.BuildConfig
import com.yatrain.app.ui.screens.search.MlDeparture
import com.yatrain.app.ui.screens.search.MlLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Real Mumbai local departures from RailRadar's live station board
 * (GET https://api.railradar.in/v1/stations/{code}/live). Field names follow RailRadar's docs:
 * train{number,name,type,source,destination}, stop{departure,arrival,platform?}, live{type,expectedDepartureTime,platform,delayMinutes}.
 * RailRadar gives no coach count, and no explicit fast/slow flag: fast/slow is read from the train's name/type when stated,
 * and falls back to platform number for Western line trains (platforms 3 & 4 are physically on the fast tracks).
 */
object RailRadarBoard {

    class BoardException(message: String) : Exception(message)

    private const val BASE = "https://api.railradar.in"
    private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    private val LOCAL_TYPE = Regex("EMU|SUBURBAN|LOCAL", RegexOption.IGNORE_CASE)
    private val FAST = Regex("\\bFAST\\b", RegexOption.IGNORE_CASE)
    private val SLOW = Regex("\\bSLOW\\b", RegexOption.IGNORE_CASE)
    private val AC = Regex("\\bAC\\b", RegexOption.IGNORE_CASE)

    /** Departures for an app station (MlStation.code), soonest first. Throws [BoardException] with a user-readable reason. */
    suspend fun fetch(appStationCode: String, line: MlLine, nowMs: Long = System.currentTimeMillis()): List<MlDeparture> =
        withContext(Dispatchers.IO) {
            val codes = RailRadarCodes.forAppStation[appStationCode]
                ?: throw BoardException("Live departures aren't available for this station")
            val out = mutableListOf<MlDeparture>()
            var lastError: String? = null
            for (code in codes) {
                try { out += parse(get("/v1/stations/$code/live?hours=2"), line, nowMs).filter { it.destinationCode !in codes } }   // trains ending here aren't departures
                catch (e: BoardException) { lastError = e.message }
            }
            if (out.isEmpty() && lastError != null) throw BoardException(lastError)
            out.distinctBy { it.trainNumber }.sortedBy { it.expectedAtMs ?: Long.MAX_VALUE }
        }

    /**
     * Timetabled local trains that stop at a FROM code and then a TO code
     * (GET /v1/trains/between/{from}/{to}). Unlike the IRCTC listing this is boarding-station exact, so
     * Dadar → Karjat returns the Dadar-boarding Karjat locals rather than Kalyan shuttles. Every code
     * combination is queried (Dadar is DR on Central and DDR on Western). Empty if RailRadar has nothing.
     */
    suspend fun between(fromCodes: List<String>, toCodes: List<String>): List<com.yatrain.app.models.BetweenTrain> =
        withContext(Dispatchers.IO) {
            val days = mapOf("mon" to "M", "tue" to "T", "wed" to "W", "thu" to "Th", "fri" to "F", "sat" to "Sa", "sun" to "Su")
            val out = mutableListOf<com.yatrain.app.models.BetweenTrain>()
            for (f in fromCodes.distinct()) for (t in toCodes.distinct()) {
                if (f == t) continue
                val body = runCatching { get("/v1/trains/between/$f/$t") }.getOrNull() ?: continue
                val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull() ?: continue
                val trains = root.obj("data")?.get("trains")?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
                for (el in trains) {
                    val e = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                    val train = e.obj("train") ?: continue
                    val from = e.obj("from") ?: continue; val to = e.obj("to") ?: continue
                    val number = train.str("number") ?: continue
                    val name = train.str("name").orEmpty()
                    val type = train.str("type").orEmpty()
                    if (!LOCAL_TYPE.containsMatchIn(type) && !LOCAL_TYPE.containsMatchIn(name)) continue
                    val dep = from.str("departure") ?: continue
                    val arr = to.str("arrival").orEmpty()
                    val runDays = train.get("runDays")?.takeIf { it.isJsonArray }?.asJsonArray
                        ?.mapNotNull { d -> d.takeIf { it.isJsonPrimitive }?.asString?.lowercase()?.let(days::get) }.orEmpty()
                    // "Mumbai CSMT - Karjat Local" → "Karjat"
                    val terminus = name.substringAfterLast(" - ", "").replace(Regex("\\s+(AC\\s+)?(Fast\\s+|Slow\\s+)?Local$", RegexOption.IGNORE_CASE), "").trim()
                    out += com.yatrain.app.models.BetweenTrain(
                        number = number, name = name,
                        source = from.str("name").orEmpty(), sourceCode = from.str("code") ?: f,
                        destination = to.str("name").orEmpty(), destinationCode = to.str("code") ?: t,
                        departureTime = dep.take(5), arrivalTime = arr.take(5),
                        duration = e.int("duration")?.toString().orEmpty(),
                        runsOn = runDays,
                        terminus = terminus.ifBlank { to.str("name").orEmpty() }
                    )
                }
            }
            out.distinctBy { it.number + it.departureTime }
        }

    /** Parses a live-board response body. Public for unit tests. */
    fun parse(body: String, line: MlLine, nowMs: Long): List<MlDeparture> {
        val root = runCatching { JsonParser.parseString(body).asJsonObject }.getOrNull()
            ?: throw BoardException("Live departures couldn't be read — try again")
        if (root.bool("success") == false) throw BoardException("Live departures are unavailable right now")
        val trains = root.obj("data")?.get("trains")?.takeIf { it.isJsonArray }?.asJsonArray ?: return emptyList()
        val list = mutableListOf<MlDeparture>()
        for (el in trains) {
            val e = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val train = e.obj("train") ?: continue
            val stop = e.obj("stop"); val live = e.obj("live")
            val number = train.str("number") ?: continue
            val name = train.str("name").orEmpty()
            val type = train.str("type").orEmpty()
            if (!LOCAL_TYPE.containsMatchIn(type) && !LOCAL_TYPE.containsMatchIn(name)) continue      // locals only
            val liveType = live?.str("type")
            val sched = stop?.str("departure") ?: stop?.str("arrival")                             // "HH:MM" (scheduled)
            val schedMins = sched?.let(::hhmmToMins) ?: continue                                       // origin/terminating rows without times are skipped
            val delay = live?.int("delayMinutes")
            val expectedMs = (live?.str("expectedDepartureTime") ?: live?.str("expectedArrivalTime"))
                ?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
            // already gone: departed, or expected more than a minute ago
            if (liveType == "departed" || (expectedMs != null && expectedMs < nowMs - 60_000)) continue
            val destCode = train.str("destination") ?: train.obj("destination")?.str("code")
            val platform = live?.str("platform") ?: stop?.str("platform")
            val label = "$name $type"
            list += MlDeparture(
                destination = RailRadarCodes.nameOf(destCode),
                destinationCode = destCode.orEmpty(),
                departureMins = schedMins,
                platform = platform?.takeWhile { it.isDigit() }?.toIntOrNull() ?: 0,
                line = line,
                trainNumber = number,
                trainName = name.ifBlank { null },
                delayMinutes = delay,
                expectedAtMs = expectedMs ?: schedToEpoch(schedMins, delay ?: 0, nowMs),
                isFast = when {
                    FAST.containsMatchIn(label) -> true
                    SLOW.containsMatchIn(label) -> false
                    line == MlLine.WESTERN -> when (platform?.takeWhile { it.isDigit() }?.toIntOrNull()) {
                        3, 4 -> true   // Western fast tracks (physically separate)
                        1, 2 -> false  // Western slow tracks
                        else -> null
                    }
                    else -> null
                },
                isAc = AC.containsMatchIn(label),
                platformText = platform?.ifBlank { null }
            )
        }
        return list
    }

    private fun get(path: String): String {
        val c = try { URL(BASE + path).openConnection() as HttpURLConnection }
                catch (e: Exception) { throw BoardException("Can't load live departures — check your connection") }
        try {
            c.connectTimeout = 15_000; c.readTimeout = 20_000
            c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
            c.setRequestProperty("Accept", "application/json")
            val status = try { c.responseCode } catch (e: Exception) { throw BoardException("Can't load live departures — check your connection") }
            val body = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            when (status) {
                in 200..299 -> return body
                401 -> throw BoardException("Live departures are unavailable right now")
                403 -> throw BoardException("Live departures are unavailable right now")
                429 -> throw BoardException("Too many requests — try again in a minute")
                else -> throw BoardException("Live departures are unavailable right now")
            }
        } finally { c.disconnect() }
    }

    private fun hhmmToMins(s: String): Int? {
        val p = s.split(":"); if (p.size < 2) return null
        val h = p[0].toIntOrNull() ?: return null; val m = p[1].take(2).toIntOrNull() ?: return null
        return (h % 24) * 60 + m
    }

    /** Scheduled HH:MM today (or the nearest day) + delay, in epoch ms. */
    private fun schedToEpoch(schedMins: Int, delay: Int, nowMs: Long): Long {
        val now = java.time.Instant.ofEpochMilli(nowMs).atZone(IST)
        var t = now.toLocalDate().atStartOfDay(IST).plusMinutes(schedMins.toLong())
        if (t.isBefore(now.minusHours(12))) t = t.plusDays(1) else if (t.isAfter(now.plusHours(12))) t = t.minusDays(1)
        return t.plusMinutes(delay.toLong()).toInstant().toEpochMilli()
    }

    private fun JsonObject.obj(k: String) = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.str(k: String) = get(k)?.takeIf { it.isJsonPrimitive }?.asString
    private fun JsonObject.int(k: String) = get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
    private fun JsonObject.bool(k: String) = get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() }
}
