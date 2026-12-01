package com.yatrain.app.services.local

import com.google.gson.JsonParser
import com.yatrain.app.models.LiveStatus
import com.yatrain.app.models.Station
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LocalLiveFeedTest {

    private val now = 1_800_000_000_000L

    @Test fun `iso timestamp is taken from the source`() {
        val (ts, fromSource) = LocalLiveFeed.parseTimestamp("2026-12-01T03:00:00Z", now)
        assertTrue(fromSource); assertEquals(1_796_094_000_000L, ts)
    }

    @Test fun `local IST timestamp is interpreted in Asia-Kolkata`() {
        val (ts, fromSource) = LocalLiveFeed.parseTimestamp("2026-12-01 08:30:00", now)
        val expected = LocalDateTime.of(2026, 12, 1, 8, 30).atZone(ZoneId.of("Asia/Kolkata")).toInstant().toEpochMilli()
        assertTrue(fromSource); assertEquals(expected, ts)
    }

    @Test fun `epoch seconds and millis both parse`() {
        assertEquals(1_700_000_000_000L, LocalLiveFeed.parseTimestamp("1700000000", now).first)
        assertEquals(1_700_000_000_123L, LocalLiveFeed.parseTimestamp("1700000000123", now).first)
    }

    @Test fun `unparsable or blank timestamp falls back to fetch time and is flagged`() {
        assertEquals(now to false, LocalLiveFeed.parseTimestamp("5 mins ago", now))
        assertEquals(now to false, LocalLiveFeed.parseTimestamp("", now))
        assertEquals(now to false, LocalLiveFeed.parseTimestamp(null, now))
    }

    @Test fun `future timestamps are clamped to fetch time`() {
        val (ts, fromSource) = LocalLiveFeed.parseTimestamp((now + 3_600_000).toString(), now)
        assertTrue(fromSource); assertEquals(now, ts)
    }

    @Test fun `live status becomes a station-based fix with next station and destination`() {
        val s = LiveStatus(trainNumber = "90001", trainName = "Virar Fast", currentStationCode = "DDR", currentStationName = "Dadar",
            speed = 42, lastUpdated = "2026-12-01T03:00:00Z",
            stations = listOf(Station(code = "CCG", name = "Churchgate"), Station(code = "DDR", name = "Dadar"), Station(code = "BA", name = "Bandra"), Station(code = "VR", name = "Virar")))
        val o = JsonParser.parseString(LocalLiveFeed.toFixJson(s, "90001", now)).asJsonObject
        assertEquals("Dadar", o["currentStation"].asString)
        assertEquals("Bandra", o["nextStation"].asString)
        assertEquals("Virar", o["destination"].asString)
        assertEquals("source", o["tsSource"].asString)
        assertEquals(42, o["speed"].asInt)
        assertEquals(0, o["progress"].asInt)
    }

    @Test fun `missing station list still yields a fix without inventing a next station`() {
        val s = LiveStatus(trainNumber = "", currentStationName = "Thane", lastUpdated = "garbage")
        val o = JsonParser.parseString(LocalLiveFeed.toFixJson(s, "95123", now)).asJsonObject
        assertEquals("95123", o["trainNumber"].asString)
        assertFalse(o.has("nextStation")); assertFalse(o.has("destination")); assertFalse(o.has("speed"))
        assertEquals("fetch", o["tsSource"].asString)
    }

    @Test fun `announcement wording matches lead time`() {
        assertEquals("Attention! Your destination, Vashi Station, is approaching. Please prepare to alight.", LocalLiveFeed.announcement("Vashi", 10))
        assertEquals("Attention! You have reached Vashi station. Please alight now.", LocalLiveFeed.announcement("Vashi", 0))
    }

    @Test fun `tracker emits fixes, reports errors and rejects invalid numbers`() = runBlocking {
        val fixes = mutableListOf<String>(); val states = mutableListOf<String>()
        val tracker = LocalTrainTracker(this, fetch = { n ->
            if (n == "90001") Result.success(LiveStatus(trainNumber = n, currentStationName = "Dadar")) else Result.failure(RuntimeException("HTTP 404"))
        }, pollMs = 60_000, now = { now }, onFix = { fixes += it }, onStatus = { n, st, m -> states += "$n:$st:$m" })
        tracker.start("90001"); tracker.start("11111"); tracker.start("!!")
        delay(100)
        assertEquals(1, fixes.size)
        assertTrue(states.contains("90001:ok:"))
        assertTrue(states.any { it.startsWith("11111:error:Live status unavailable (HTTP 404)") })
        assertTrue(states.contains("!!:error:Enter a valid train number"))
        assertEquals(listOf("11111", "90001"), tracker.tracked())
        tracker.stopAll()
        assertTrue(tracker.tracked().isEmpty())
    }
}
