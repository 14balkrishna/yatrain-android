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
        val fetchedAt: Long
    )

    private const val BASE = "https://api.railradar.in/v1"
    private const val TTL_MS = 90_000L
    private const val PARALLEL = 4

    private val _positions = MutableStateFlow<Map<String, Position>>(emptyMap())
    val positions: StateFlow<Map<String, Position>> = _positions

    private val gate = Semaphore(PARALLEL)
    private val inFlight = mutableSetOf<String>()

    /** Fetch [no] unless a fresh result is cached or a request for it is already running. */
    suspend fun refresh(no: String) {
        val cached = _positions.value[no]
        if (cached != null && System.currentTimeMillis() - cached.fetchedAt < TTL_MS) return
        synchronized(inFlight) { if (!inFlight.add(no)) return }
        try {
            val p = gate.withPermit { fetch(no) } ?: return
            _positions.value = _positions.value + (no to p)
        } finally {
            synchronized(inFlight) { inFlight.remove(no) }
        }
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
