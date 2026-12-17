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

/**
 * Where a train is right now, from RailRadar's per-train live feed (GET /v1/trains/{no}/live →
 * data.currentLocation). Shared by every train card. RailRadar is asked only for trains due within
 * 45 min, at most every 3 min per train; other cards are placed from the timetable. Requests are
 * de-duplicated and at most [PARALLEL] run at once.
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
    private const val LIVE_AHEAD_MS = 45 * 60_000L
    /** When RailRadar may be asked about a train again / when to retry a failed timetable lookup. */
    private val liveNext = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val estimateNext = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val PARALLEL = 4

    private val _positions = MutableStateFlow<Map<String, Position>>(emptyMap())
    val positions: StateFlow<Map<String, Position>> = _positions

    /** One halt of a live run: due and expected (actual or predicted) times, epoch ms, and platform. */
    data class LiveHalt(
        val code: String, val name: String,
        val schedArr: Long?, val schedDep: Long?, val expArr: Long?, val expDep: Long?,
        val platform: String,
    )
    /** A train's live run, halts only — from the same /live call as the position (no extra request). */
    data class LiveRun(val halts: List<LiveHalt>, val delay: Int, val fetchedAt: Long)

    private val _runs = MutableStateFlow<Map<String, LiveRun>>(emptyMap())
    val runs: StateFlow<Map<String, LiveRun>> = _runs

    private val gate = Semaphore(PARALLEL)
    private val inFlight = mutableSetOf<String>()

    /**
     * Fetch [no] unless a fresh result is cached or a request for it is already running.
     * With [atCodes]/[atMs] (the card's station and its scheduled departure there), a train the
     * live feed can't place is placed from its timetable instead of "live location not available".
     */
    suspend fun refresh(no: String, atCodes: List<String> = emptyList(), atMs: Long? = null) {
        if (!RailRadarGate.onScreen) return                     // app in the background: cards aren't seen
        val now = System.currentTimeMillis()
        val cached = _positions.value[no]
        if (cached != null && now - cached.fetchedAt < 60_000L) return
        synchronized(inFlight) { if (!inFlight.add(no)) return }
        try {
            // RailRadar's quota is monthly: ask it only for trains due within 45 min, and per train
            // no more than every 3 min while running (10 min otherwise). Everything else is placed
            // from the timetable, which costs no RailRadar request.
            val soon = atMs == null || atMs - now <= LIVE_AHEAD_MS
            val liveDue = soon && now >= (liveNext[no] ?: 0L)
            if (!liveDue && cached != null && !cached.estimated && cached.state != State.UNKNOWN) return   // live report still fresh
            val p = gate.withPermit {
                var p: Position? = null
                if (liveDue) {
                    p = fetch(no)
                    liveNext[no] = System.currentTimeMillis() + when (p?.state) {
                        State.RUNNING -> 3 * 60_000L
                        State.COMPLETED -> 30 * 60_000L
                        else -> 10 * 60_000L
                    }
                }
                if (p == null && atMs != null && now >= (estimateNext[no] ?: 0L)) {
                    p = estimate(no, atCodes, atMs)
                    if (p == null) estimateNext[no] = System.currentTimeMillis() + 5 * 60_000L
                }
                p
            }
            // Nothing known is cached as UNKNOWN, so the card says the live location isn't available
            // instead of "Finding…" forever.
                ?: Position(cached?.trainName.orEmpty(), "", "", State.UNKNOWN, System.currentTimeMillis())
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
            val r = RailRadarGate.get("/v1/trains/$no/live")
            run {
                if (r.status !in 200..299) return@runCatching null
                val root = JsonParser.parseString(r.body).asJsonObject
                val d = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: root
                parseRun(d)?.let { _runs.value = _runs.value + (no to it) }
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
            }
        }.getOrNull()
    }

    /** The halts of data.route with their scheduled and actual/predicted times and platforms. */
    private fun parseRun(d: JsonObject): LiveRun? = runCatching {
        val route = d.get("route")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        fun JsonObject.t(k: String): Long? = s(k).takeIf { it.isNotBlank() }?.let {
            runCatching { java.time.OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull()
        }
        val halts = route.mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject }
            .filter { r -> r.get("isHalt")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: true }
            .map { r ->
                LiveHalt(r.s("stationCode").uppercase(), r.s("stationName"),
                    r.t("scheduledArrival"), r.t("scheduledDeparture"), r.t("actualArrival"), r.t("actualDeparture"),
                    r.s("platform"))
            }
        if (halts.size < 2) return null
        LiveRun(halts, d.get("delayMinutes")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0, System.currentTimeMillis())
    }.onFailure { if (BuildConfig.DEBUG) android.util.Log.d("TrainPositions", "run: $it") }.getOrNull()

    private fun JsonObject.s(k: String): String =
        get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
}
