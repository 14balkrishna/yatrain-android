package com.yatrain.app.services.local

import com.google.gson.JsonObject
import com.yatrain.app.models.LiveStatus
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pure conversion helpers between Yatrain's existing live-status API and the
 * Mumbai local map's tracking-fix format. No Android dependencies, so unit-testable.
 */
object LocalLiveFeed {

    private val IST: ZoneId = ZoneId.of("Asia/Kolkata")
    private val LOCAL_FORMATS = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm",
        "dd-MM-yyyy HH:mm:ss", "dd-MM-yyyy HH:mm", "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm"
    ).map { DateTimeFormatter.ofPattern(it) }

    /**
     * Parses the provider's "last updated" value.
     * Returns (epochMillis, fromSource). When the value can't be parsed, the fetch time is
     * returned with fromSource = false so the UI can say the source timestamp is unknown
     * instead of presenting fetch time as the train's update time.
     * Timestamps in the future (clock skew) are clamped to the fetch time.
     */
    fun parseTimestamp(raw: String?, fetchedAtMs: Long): Pair<Long, Boolean> {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return fetchedAtMs to false
        val parsed: Long? = s.toLongOrNull()?.let { if (it < 100_000_000_000L) it * 1000 else it }
            ?: runCatching { Instant.parse(s).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: LOCAL_FORMATS.firstNotNullOfOrNull { f ->
                runCatching { LocalDateTime.parse(s, f).atZone(IST).toInstant().toEpochMilli() }.getOrNull()
            }
        return if (parsed == null) fetchedAtMs to false else minOf(parsed, fetchedAtMs) to true
    }

    /** Converts one live-status response into the JSON fix the map's `Yatrain.ingest()` accepts. */
    fun toFixJson(s: LiveStatus, requestedNumber: String, fetchedAtMs: Long): String {
        val (ts, fromSource) = parseTimestamp(s.lastUpdated, fetchedAtMs)
        val code = s.currentStationCode.trim()
        val idx = if (code.isEmpty()) -1 else s.stations.indexOfFirst { it.code?.equals(code, ignoreCase = true) == true }
        val next = if (idx >= 0) s.stations.getOrNull(idx + 1) else null
        return JsonObject().apply {
            addProperty("trainNumber", s.trainNumber.ifBlank { requestedNumber })
            addProperty("name", s.trainName)
            addProperty("currentStation", s.currentStationName.ifBlank { code })
            next?.name?.takeIf { it.isNotBlank() }?.let { addProperty("nextStation", it) }
            addProperty("progress", 0)                       // provider reports a station, not a position between stations
            if (s.speed > 0) addProperty("speed", s.speed)
            s.stations.lastOrNull()?.name?.takeIf { it.isNotBlank() }?.let { addProperty("destination", it) }
            addProperty("timestamp", ts)
            addProperty("tsSource", if (fromSource) "source" else "fetch")
            addProperty("provider", "RailRadar")
        }.toString()
    }

    /** Spoken / notification text for an arrival alarm. */
    fun announcement(station: String, leadMinutes: Int): String =
        if (leadMinutes <= 0) "Attention! You have reached $station station. Please alight now."
        else "Attention! Your destination, $station Station, is approaching. Please prepare to alight."
}
