package com.yatrain.app.ui.screens.local

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yatrain.app.BuildConfig
import com.yatrain.app.services.local.LocalArrivalAlarms
import com.yatrain.app.ui.screens.search.MlStation
import com.yatrain.app.ui.screens.search.calculateMlFare
import com.yatrain.app.ui.screens.search.mumbaiLocalStations
import com.yatrain.app.ui.screens.track.majorStations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * The only channel between the Mumbai local map (assets/mumbai_local/index.html) and the app.
 * Exposed to JavaScript as `window.YatrainAndroid`. @JavascriptInterface methods run on a
 * WebView background thread, so anything touching views or permissions hops to the main thread.
 */
class LocalMapBridge(private val app: Context, private val scope: CoroutineScope) {

    private val main = Handler(Looper.getMainLooper())
    private val gson = Gson()
    @Volatile var webView: WebView? = null
    var requestLocationPermission: (() -> Unit)? = null
    var requestNotificationPermission: (() -> Unit)? = null
    var onSheetOpenChanged: ((Boolean) -> Unit)? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false


    private fun q(s: String) = gson.toJson(s)
    fun js(code: String) { main.post { webView?.evaluateJavascript(code, null) } }

    // ── app info ────────────────────────────────────────────────────────────
    @JavascriptInterface fun isDebugBuild(): Boolean = BuildConfig.DEBUG

    /** Offline fallback coordinates: Mumbai-region entries from the app's existing StationData. */
    @JavascriptInterface fun stationCoords(): String = JsonArray().apply {
        majorStations.filter { it.lat in 18.7..20.1 && it.lng in 72.6..73.6 }.forEach { s ->
            add(JsonObject().apply { addProperty("name", s.name); addProperty("code", s.code); addProperty("lat", s.lat); addProperty("lng", s.lng) })
        }
    }.toString()

    // ── fares: calculate and return fare JSON for the given station names ──────
    /**
     * Called from the WebView's fare provider. Receives station display names as used in the
     * HTML map (e.g. "Sanpada", "Dockyard Road") and returns a JSON array of fare entries
     * in the format FareService expects:
     * [{type, fare, currency, source}, …] for sj2/rt2/m2/q2/sj1/rt1/m1/q1/ac/rac/mac/qac
     */
    @JavascriptInterface fun computeFare(fromName: String, toName: String): String {
        val from = findMlStation(fromName) ?: return "[]"
        val to   = findMlStation(toName)   ?: return "[]"
        val fare = calculateMlFare(from, to) ?: return "[]"
        val km   = "%.1f".format(fare.distanceKm)
        val lineInfo = if (from.line == to.line) from.line.displayName
                       else "${from.line.displayName} → ${to.line.displayName} (cross-line)"
        val cidco = if (fare.isCidco) " · CIDCO zone" else ""
        val source = "Indian Railways suburban fare 2024–25 · $km km · $lineInfo$cidco"
        val entries = listOf(
            "sj2" to fare.second.single,  "rt2" to fare.second.ret,
            "m2"  to fare.second.monthly, "q2"  to fare.second.quarterly,
            "sj1" to fare.first.single,   "rt1" to fare.first.ret,
            "m1"  to fare.first.monthly,  "q1"  to fare.first.quarterly,
            "ac"  to fare.ac.single,      "rac" to fare.ac.ret,
            "mac" to fare.ac.monthly,     "qac" to fare.ac.quarterly
        )
        return gson.toJson(entries.map { (type, amount) ->
            mapOf("type" to type, "fare" to amount, "currency" to "₹", "source" to source)
        })
    }

    private fun findMlStation(displayName: String): MlStation? {
        val n = displayName.trim().lowercase()
        return mumbaiLocalStations.firstOrNull { it.name.lowercase() == n }
            ?: mumbaiLocalStations.firstOrNull {
                it.name.lowercase().replace(" ", "") == n.replace(" ", "")
            }
            ?: mumbaiLocalStations.firstOrNull {
                n.contains(it.name.lowercase()) || it.name.lowercase().contains(n)
            }
    }

    // ── tickets: hand-off to RailOne (replaced legacy UTS; no public booking API exists) ──
    @JavascriptInterface fun openUts(): Boolean {
        main.post {
            val launch = app.packageManager.getLaunchIntentForPackage(UTS_PACKAGE)
            val intents = listOfNotNull(launch, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$UTS_PACKAGE")),
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$UTS_PACKAGE")))
            for (i in intents) { try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break } catch (_: ActivityNotFoundException) {} }
        }
        return true
    }

    // ── voice ───────────────────────────────────────────────────────────────
    @JavascriptInterface fun speak(text: String) {
        main.post {
            val t = tts
            if (t != null && ttsReady) { t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yatrain-map"); return@post }
            tts = TextToSpeech(app) { status ->
                main.post { if (status == TextToSpeech.SUCCESS) { ttsReady = true; tts?.language = Locale.forLanguageTag("en-IN"); tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "yatrain-map") } }
            }
        }
    }

    // ── arrival alarms ──────────────────────────────────────────────────────
    @JavascriptInterface fun scheduleArrivalAlert(json: String): String = try {
        val o = JsonParser.parseString(json).asJsonObject
        LocalArrivalAlarms.schedule(app, o["id"].asString, o["station"].asString, o["lead"].asInt, o["basis"].asString, o["trigger"].asLong,
            o["kind"]?.asString ?: "alight", o["train"]?.asString ?: "")
    } catch (e: Exception) { "error: ${e.message}" }

    @JavascriptInterface fun cancelArrivalAlert(kind: String) = LocalArrivalAlarms.cancel(app, kind.ifBlank { "alight" })
    @JavascriptInterface fun claimAlertFire(id: String): Boolean = LocalArrivalAlarms.claim(app, id)
    @JavascriptInterface fun notificationsAllowed(): Boolean = NotificationManagerCompat.from(app).areNotificationsEnabled()
    @JavascriptInterface fun requestNotifications() { main.post { requestNotificationPermission?.invoke() ?: onNotificationPermissionResult(notificationsAllowed()) } }
    fun onNotificationPermissionResult(granted: Boolean) = js("window.Yatrain&&Yatrain.__notifPermission($granted)")

    // ── location (native, so it works regardless of WebView geolocation support) ──
    @JavascriptInterface fun requestLocation() {
        main.post { if (hasLocationPermission()) fetchLocation() else requestLocationPermission?.invoke() ?: locationError("Location permission unavailable") }
    }
    fun onLocationPermissionResult(granted: Boolean) { if (granted) fetchLocation() else locationError("Location permission denied") }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(app, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun fetchLocation() {
        val lm = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        if (providers.isEmpty()) { if (last != null) deliver(last) else locationError("Location services are turned off"); return }
        var done = false
        val timeout = Runnable { if (!done) { done = true; if (last != null) deliver(last) else locationError("Could not get a location fix") } }
        main.postDelayed(timeout, 12_000)
        val finish: (Location?) -> Unit = { loc -> if (!done) { done = true; main.removeCallbacks(timeout); (loc ?: last)?.let { deliver(it) } ?: locationError("Could not get a location fix") } }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) lm.getCurrentLocation(providers.first(), null, app.mainExecutor) { finish(it) }
            else @Suppress("DEPRECATION") lm.requestSingleUpdate(providers.first(), object : LocationListener {
                override fun onLocationChanged(location: Location) = finish(location)
                @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {}
            }, Looper.getMainLooper())
        } catch (_: SecurityException) { finish(null) }
    }
    private fun deliver(l: Location) = js("window.Yatrain&&Yatrain.__onNativeLocation(${l.latitude},${l.longitude},${l.accuracy},null)")
    private fun locationError(msg: String) = js("window.Yatrain&&Yatrain.__onNativeLocation(null,null,null,${q(msg)})")

    // ── live data: RailRadar v1 API (https://api.railradar.in) ───────────────
    /**
     * Performs one GET for the map and answers via `Yatrain.__rr(id, status, body, remMin, remMonth)`.
     * The key stays in native code (BuildConfig.RAILRADAR_KEY); only /v1/ paths on api.railradar.in
     * are allowed. Separate from TrainAPIService, so the rest of Yatrain is unaffected.
     */
    @JavascriptInterface fun railradarRequest(id: String, path: String) {
        if (!RR_PATH.matches(path)) { js("window.Yatrain&&Yatrain.__rr(${q(id)},400,${q("{\"success\":false,\"error\":{\"code\":\"BAD_PATH\"}}")},null,null)"); return }
        scope.launch(Dispatchers.IO) {
            var status = 0; var body = ""; var remMin: String? = null; var remMonth: String? = null
            try {
                val c = URL(RR_BASE + path).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000; c.readTimeout = 20_000
                c.setRequestProperty("Authorization", "Bearer ${BuildConfig.RAILRADAR_KEY}")
                c.setRequestProperty("Accept", "application/json")
                status = c.responseCode
                body = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
                remMin = c.getHeaderField("X-RateLimit-Remaining-Min"); remMonth = c.getHeaderField("X-RateLimit-Remaining-Month")
                c.disconnect()
            } catch (_: Exception) { status = 0 }
            js("window.Yatrain&&Yatrain.__rr(${q(id)},$status,${q(body)},${remMin?.let(::q) ?: "null"},${remMonth?.let(::q) ?: "null"})")
        }
    }

    // ── UI state ────────────────────────────────────────────────────────────
    @JavascriptInterface fun setSheetOpen(open: Boolean) { main.post { onSheetOpenChanged?.invoke(open) } }

    fun dispose() {
        tts?.shutdown(); tts = null
        webView = null
    }

    companion object {
        const val UTS_PACKAGE = "org.cris.aikyam"
        private const val RR_BASE = "https://api.railradar.in"
        private val RR_PATH = Regex("^/v1/[A-Za-z0-9/_\\-]+(\\?[A-Za-z0-9=&_.%\\-]*)?$")
    }
}
