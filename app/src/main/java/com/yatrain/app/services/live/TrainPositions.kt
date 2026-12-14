package com.yatrain.app.services.live

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yatrain.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Where a train is right now, from RailRadar's per-train live feed (GET /v1/trains/{no}/live →
 * data.currentLocation). Shared by every train card: results are cached for [TTL_MS], requests for
 * the same train are de-duplicated and at most [PARALLEL] run at once, so a long list stays cheap.
 */
object TrainPositions {
    enum class State { RUNNING, NOT_STARTED, COMPLETED, UNKNOWN }

    data class Position(
        val trainName: String,     // RailRadar's full name, e.g. "Thane - Vashi Local"
        val stationName: String,
        val stationCode: String,
        val state: State,
        val fetchedAt: Long,
        /** Worked out from the timetable (no live feed), not a live report. */
        val estimated: Boolean = false
    )

    private const val BASE = "https://api.railradar.in/v1"
    private const val TTL_MS = 90_000L
    private const val PARALLEL = 4

    private val _positions = MutableStateFlow<Map<String, Position>>(emptyMap())
    val positions: StateFlow<Map<String, Position>> = _positions

    private val gate = Semaphore(PARALLEL)
    private val inFlight = mutableSetOf<String>()

    /**
     * Fetch [no] unless a fresh result is cached or a request for it is already running.
     * With [atCodes]/[atMs] (the card's station and its scheduled departure there), a train the
     * live feed can't place is placed from its timetable instead of "live location not available".
     */
    suspend fun refresh(no: String, atCodes: List<String> = emptyList(), atMs: Long? = null) {
        val cached = _positions.value[no]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < TTL_MS) return
        synchronized(inFlight) { if (!inFlight.add(no)) return }
        try {
            // A failed lookup (quota, network, no position) is cached as UNKNOWN too, so the card
            // says the live location isn't available instead of "Finding…" forever, and the feed
            // isn't asked again for this train until the cache expires.
            val p = gate.withPermit { fetch(no) ?: atMs?.let { estimate(no, atCodes, it) } }
                // When a timetable estimate was possible but failed, ask again in ~20 s rather than 90.
                ?: Position(cached?.trainName.orEmpty(), "", "", State.UNKNOWN,
                            System.currentTimeMillis() - if (atMs != null) TTL_MS - 20_000L else 0L)
            _positions.value = _positions.value + (no to p)
        } finally {
            synchronized(inFlight) { inFlight.remove(no) }
        }
    }

    private val api by lazy { com.yatrain.app.services.TrainAPIService() }
    /** Timetables don't change during the day: kept 12 h, so a card asks once, not every minute. */
    private val schedules = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, com.yatrain.app.models.TrainSchedule>>()

    /** Where the timetable puts [no] now, for the run due at one of [codes] at [atMs]. */
    private suspend fun estimate(no: String, codes: List<String>, atMs: Long): Position? {
        val now = System.currentTimeMillis()
        val sched = schedules[no]?.takeIf { now - it.first < 12 * 3_600_000L }?.second
            ?: (api.getSchedule(no).getOrNull()
                // The backup feed refuses bursts: one more try after a pause.
                ?: run { kotlinx.coroutines.delay(1_500); api.getSchedule(no).getOrNull() })
                ?.also { schedules[no] = now to it } ?: return null
        val st = sched.route.takeIf { it.isNotEmpty() } ?: return null
        val baseDay = st.first().day.toIntOrNull() ?: 1
        fun mins(t: String, day: String): Int? {
            val p = t.replace(".", ":").split(":"); if (p.size < 2) return null
            val h = p[0].trim().toIntOrNull() ?: return null; val m = p[1].take(2).toIntOrNull() ?: return null
            return h * 60 + m + 1440 * ((day.toIntOrNull() ?: baseDay) - baseDay)
        }
        val arr = st.map { mins(it.arrival, it.day) ?: mins(it.departure, it.day) }
        val dep = st.map { mins(it.departure, it.day) ?: mins(it.arrival, it.day) }
        val want = codes.map { it.uppercase() }.toSet()
        val ai = st.indexOfFirst { it.code.uppercase() in want }.takeIf { it >= 0 } ?: return null
        val anchor = dep[ai] ?: arr[ai] ?: return null
        fun at(m: Int?) = m?.let { atMs + (it - anchor) * 60_000L }
        val name = sched.trainName
        val start = at(dep.first())
        if (start != null && now < start)
            return Position(name, st[0].name, st[0].code, State.NOT_STARTED, now, estimated = true)
        var i = 0
        st.indices.forEach { k -> at(arr[k])?.let { if (it <= now) i = k } }
        return Position(name, st[i].name, st[i].code, if (i == st.lastIndex) State.COMPLETED else State.RUNNING, now, estimated = true)
    }

    private suspend fun fetch(no: String): Position? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$BASE/trains/$no/live").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8_000; c.readTimeout = 10_000
                c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
                c.setRequestProperty("Accept", "application/json")
                if (c.responseCode !in 200..299) return@runCatching null
                val root = JsonParser.parseString(c.inputStream.bufferedReader().use { it.readText() }).asJsonObject
                val d = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
                val loc = d.get("currentLocation")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@runCatching null
                val name = loc.s("stationName")
                if (name.isBlank()) return@runCatching null
                var state = when (d.s("status").lowercase()) {
                    "not-started", "not_started", "notstarted", "scheduled" -> State.NOT_STARTED
                    "completed", "arrived", "terminated" -> State.COMPLETED
                    else -> State.RUNNING
                }
                // "Not started" past its scheduled start with no tracking = RailRadar has lost the train
                // (its delay is only a prediction): don't claim it is still at its origin.
                if (state == State.NOT_STARTED) {
                    val first = d.get("route")?.takeIf { it.isJsonArray }?.asJsonArray?.firstOrNull()
                        ?.takeIf { it.isJsonObject }?.asJsonObject
                    val startMs = first?.s("scheduledDeparture")?.let {
                        runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
                    }
                    if (startMs != null && System.currentTimeMillis() > startMs + 5 * 60_000L) state = State.UNKNOWN
                }
                Position(d.s("trainName"), name, loc.s("stationCode"), state, System.currentTimeMillis())
            } finally { c.disconnect() }
        }.getOrNull()
    }

    private fun JsonObject.s(k: String): String =
        get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
}
