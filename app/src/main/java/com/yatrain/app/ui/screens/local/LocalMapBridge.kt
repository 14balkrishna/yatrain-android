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
import com.yatrain.app.services.local.LocalTrainTracker
import com.yatrain.app.ui.screens.track.majorStations
import kotlinx.coroutines.CoroutineScope
import java.util.Locale

/**
 * The only channel between the Mumbai local map (assets/mumbai_local/index.html) and the app.
 * Exposed to JavaScript as `window.YatrainAndroid`. @JavascriptInterface methods run on a
 * WebView background thread, so anything touching views or permissions hops to the main thread.
 */
class LocalMapBridge(private val app: Context, scope: CoroutineScope) {

    private val main = Handler(Looper.getMainLooper())
    private val gson = Gson()
    @Volatile var webView: WebView? = null
    var requestLocationPermission: (() -> Unit)? = null
    var requestNotificationPermission: (() -> Unit)? = null
    var onSheetOpenChanged: ((Boolean) -> Unit)? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val tracker = LocalTrainTracker(
        scope = scope,
        onFix = { json -> js("window.Yatrain&&Yatrain.ingest($json)") },
        onStatus = { n, s, m -> js("window.Yatrain&&Yatrain.__trackingStatus(${q(n)},${q(s)},${q(m)})") }
    )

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

    // ── tickets: hand-off to the official UTS app (no public booking API exists) ──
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
        LocalArrivalAlarms.schedule(app, o["id"].asString, o["station"].asString, o["lead"].asInt, o["basis"].asString, o["trigger"].asLong)
    } catch (e: Exception) { "error: ${e.message}" }

    @JavascriptInterface fun cancelArrivalAlert() = LocalArrivalAlarms.cancel(app)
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

    // ── live tracking provider ──────────────────────────────────────────────
    @JavascriptInterface fun trackTrainNumber(number: String) = tracker.start(number)
    @JavascriptInterface fun stopTrackingTrain(number: String) = tracker.stop(number)
    @JavascriptInterface fun trackedTrains(): String = gson.toJson(tracker.tracked())

    // ── UI state ────────────────────────────────────────────────────────────
    @JavascriptInterface fun setSheetOpen(open: Boolean) { main.post { onSheetOpenChanged?.invoke(open) } }

    fun dispose() {
        tracker.stopAll()
        tts?.shutdown(); tts = null
        webView = null
    }

    companion object { const val UTS_PACKAGE = "com.cris.utsmobile" }
}
