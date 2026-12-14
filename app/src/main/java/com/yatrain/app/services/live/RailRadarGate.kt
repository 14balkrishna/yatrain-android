package com.yatrain.app.services.live

import com.yatrain.app.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap

/**
 * Every RailRadar request goes through here, so the monthly quota is spent once per answer,
 * not once per screen. It:
 *  - shares answers: the same URL is answered from memory for a while (live feeds 90 s,
 *    timetables 6 h), and identical requests already on their way are joined, not repeated;
 *  - caps the whole app at [BUDGET] requests per rolling 10 minutes;
 *  - stops asking for 30 minutes after RailRadar says the quota is used up (HTTP 429).
 * Refused requests get status 429 with body "{}", which every caller already treats as
 * "no live data" (cards fall back to the timetable). Mirrors iOS's RailRadarGate.swift.
 * Blocking: call it from Dispatchers.IO.
 */
object RailRadarGate {
    data class Reply(val status: Int, val body: String, val remMin: String? = null, val remMonth: String? = null)

    private const val BASE = "https://api.railradar.in"
    private const val BUDGET = 40
    private const val WINDOW_MS = 10 * 60_000L
    private const val PAUSE_MS = 30 * 60_000L

    private val sent = ArrayDeque<Long>()
    @Volatile private var pausedUntil = 0L
    private val cache = ConcurrentHashMap<String, Pair<Long, Reply>>()     // url → (valid until, reply)
    private val inFlight = ConcurrentHashMap<String, CompletableFuture<Reply>>()

    private val REFUSED = Reply(429, "{}")

    /** False while no screen of the app is visible: screen refresh loops then skip their requests
     *  (background work such as arrival alerts still goes through). */
    @Volatile var onScreen = true

    private fun ttl(path: String) = if (path.substringBefore('?').endsWith("/live")) 90_000L else 6 * 3_600_000L

    /** GET [path] (e.g. "/v1/trains/12345/live") on api.railradar.in. */
    fun get(path: String): Reply {
        val now = System.currentTimeMillis()
        cache[path]?.let { (until, r) -> if (until > now) return r }
        inFlight[path]?.let { return runCatching { it.get() }.getOrDefault(Reply(0, "")) }
        if (now < pausedUntil) return REFUSED
        synchronized(sent) {
            while (sent.isNotEmpty() && now - sent.first() > WINDOW_MS) sent.removeFirst()
            if (sent.size >= BUDGET) return REFUSED
            sent.addLast(now)
        }
        val mine = CompletableFuture<Reply>()
        inFlight.putIfAbsent(path, mine)?.let { return runCatching { it.get() }.getOrDefault(Reply(0, "")) }
        val reply = try { fetch(path) } catch (_: Exception) { Reply(0, "") }
        if (BuildConfig.DEBUG) android.util.Log.d("RailRadarGate", "GET $path → ${reply.status} (${sent.size} in 10 min)")
        if (reply.status == 429) pausedUntil = System.currentTimeMillis() + PAUSE_MS
        if (reply.status in 200..299) {
            cache[path] = System.currentTimeMillis() + ttl(path) to reply
            if (cache.size > 400) { val t = System.currentTimeMillis(); cache.entries.removeIf { it.value.first < t } }
        }
        mine.complete(reply)
        inFlight.remove(path)
        return reply
    }

    private fun fetch(path: String): Reply {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
            c.setRequestProperty("Accept", "application/json")
            val status = c.responseCode
            val body = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Reply(status, body, c.getHeaderField("X-RateLimit-Remaining-Min"), c.getHeaderField("X-RateLimit-Remaining-Month"))
        } finally { c.disconnect() }
    }
}
