// LiveAlerts.kt — Yatrain Android (port of iOS StationAlertStore live alerts +
// LiveAlertCoordinator + VoiceAlertSound + BoardStationStore)
//
//  • LiveStationAlerts — "alert me N minutes before the train reaches my station",
//    timed from the LIVE predicted arrival (not the timetable), re-timed on every
//    fresh status, removed once the train has passed. Fires a high-priority alarm
//    notification and SPEAKS it (TextToSpeech) in the app language — works with the
//    app closed.
//  • Background refresh (better than iOS): while any alert is pending, an exact alarm
//    re-reads the train's live status every 5 min (alert within 90 min) or 15 min and
//    re-times the alerts, so a delay moves the alert even when the app is closed.
//  • BoardStationStore — the commuter's own station per train (countdown + alerts).

package com.yatrain.app.services.live

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.yatrain.app.i18n.AppLanguagePrefs
import com.yatrain.app.i18n.IosStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.i18n.TrainNameL10n
import com.yatrain.app.services.favourites.TrainFavouritesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

data class LiveAlertEntry(
    val stationCode: String,
    val stationName: String,
    val trainNumber: String,
    val trainName: String,
    val leadMinutes: Int,
    val platform: String = "",
    /** When the alert is set to fire (epoch ms). */
    val fireAt: Long = 0,
    val fired: Boolean = false,
)

object LiveStationAlerts {
    private const val PREFS = "yatrain_live_alerts"
    private const val KEY = "alerts_v1"
    const val ACTION_FIRE = "com.yatrain.app.action.LIVE_ALERT_FIRE"
    const val ACTION_REFRESH = "com.yatrain.app.action.LIVE_REFRESH"
    const val CHANNEL_ID = "yatrain_live_alerts"
    val leadOptions = listOf(15, 30, 45, 60)

    private val gson = Gson()
    private val _alerts = MutableStateFlow<Map<String, LiveAlertEntry>>(emptyMap())
    val alerts: StateFlow<Map<String, LiveAlertEntry>> = _alerts.asStateFlow()
    private var loaded = false

    private fun key(train: String, code: String) = "${train}|${code.uppercase()}"

    fun load(c: Context) {
        if (loaded) return
        runCatching {
            gson.fromJson<Map<String, LiveAlertEntry>>(
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null),
                object : TypeToken<Map<String, LiveAlertEntry>>() {}.type)
        }.getOrNull()?.let { _alerts.value = it }
        loaded = true
    }

    private fun persist(c: Context) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, gson.toJson(_alerts.value)).apply()

    fun entry(train: String, code: String): LiveAlertEntry? = _alerts.value[key(train, code)]

    /** Schedules (or re-times) an approach alert from the live prediction for [station]. */
    fun schedule(c: Context, train: LiveTrain, station: LiveStation, lead: Int) {
        load(c)
        val arrival = LiveRun.predictedArrival(station) ?: return
        val now = System.currentTimeMillis()
        val fire = maxOf(arrival - lead * 60_000L, now + 10_000)      // already inside the window → now
        val e = LiveAlertEntry(station.code.uppercase(), station.name, train.number, train.name.ifBlank { train.number },
            lead, station.platform, fire)
        _alerts.value = _alerts.value + (key(train.number, station.code) to e)
        persist(c)
        setAlarm(c, e)
        scheduleRefresh(c)
        ExactAlarms.askIfNeeded(c)
    }

    fun cancel(c: Context, trainNumber: String, code: String) {
        load(c)
        val k = key(trainNumber, code)
        _alerts.value[k]?.let { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending(c, it)) }
        _alerts.value = _alerts.value - k
        persist(c)
    }

    /** Fresh live status: move pending alerts to the new prediction; drop passed stations. */
    fun retime(c: Context, train: LiveTrain) {
        load(c)
        val now = System.currentTimeMillis()
        var changed = false
        for ((k, e) in _alerts.value.filterValues { it.trainNumber == train.number && !it.fired }) {
            val st = train.stations.firstOrNull { it.code.equals(e.stationCode, true) } ?: continue
            if (st.status == StationStatus.PASSED) {
                cancel(c, e.trainNumber, e.stationCode); changed = true; continue
            }
            val arrival = LiveRun.predictedArrival(st) ?: continue
            val fire = maxOf(arrival - e.leadMinutes * 60_000L, now + 10_000)
            if (kotlin.math.abs(fire - e.fireAt) < 60_000) continue
            val ne = e.copy(fireAt = fire, platform = st.platform.ifBlank { e.platform })
            _alerts.value = _alerts.value + (k to ne)
            setAlarm(c, ne); changed = true
        }
        if (changed) persist(c)
    }

    fun watchedTrains(c: Context): Set<String> {
        load(c); TrainFavouritesStore.load(c)
        val s = _alerts.value.values.filter { !it.fired }.map { it.trainNumber }.toMutableSet()
        val soon = java.time.ZonedDateTime.now(LiveRun.IST).plusHours(4)
        for (a in TrainFavouritesStore.alerts.value.filter { it.enabled }) {
            val t = TrainFavouritesStore.favourite(a.trainNumber) ?: continue
            val f = TrainFavouritesStore.nextFire(a, t) ?: continue
            if (f.isBefore(soon)) s += a.trainNumber
        }
        return s
    }

    /** Apply one fresh status everywhere (station alerts + favourite alerts). */
    fun apply(c: Context, train: LiveTrain) {
        if (!LiveRun.isLive(train.source)) return
        retime(c, train)
        TrainFavouritesStore.applyLive(c, train.number) { code ->
            val st = train.stations.firstOrNull { it.code.equals(code, true) } ?: return@applyLive null
            if (st.status == StationStatus.PASSED) return@applyLive null
            val at = LiveRun.predictedArrival(st) ?: return@applyLive null
            Triple(at, maxOf(st.delayMinutes, train.delayMinutes), st.platform)
        }
    }

    // ── Alarms ──
    private fun pending(c: Context, e: LiveAlertEntry): PendingIntent =
        PendingIntent.getBroadcast(c, ("la" + e.trainNumber + e.stationCode).hashCode(),
            Intent(c, LiveAlertReceiver::class.java).setAction(ACTION_FIRE)
                .putExtra("train", e.trainNumber).putExtra("code", e.stationCode),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun exact(c: Context, at: Long, pi: PendingIntent) = ExactAlarms.set(c, at, pi)

    private fun setAlarm(c: Context, e: LiveAlertEntry) = exact(c, e.fireAt, pending(c, e))

    /** After a reboot / app update: alarms are gone, re-arm every pending alert. */
    fun rearm(c: Context) {
        load(c)
        val now = System.currentTimeMillis()
        _alerts.value.values.filter { !it.fired && it.fireAt > now - 60_000 }.forEach { setAlarm(c, it.copy(fireAt = maxOf(it.fireAt, now + 5_000))) }
    }

    /** Background live refresh while any alert needs re-timing (the app can be closed). */
    fun scheduleRefresh(c: Context) {
        val watched = watchedTrains(c)
        val pi = PendingIntent.getBroadcast(c, 7720, Intent(c, LiveAlertReceiver::class.java).setAction(ACTION_REFRESH),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (watched.isEmpty()) { (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi); return }
        val soonest = _alerts.value.values.filter { !it.fired }.minOfOrNull { it.fireAt } ?: Long.MAX_VALUE
        val gap = if (soonest - System.currentTimeMillis() < 90 * 60_000L) 5 else 15
        exact(c, System.currentTimeMillis() + gap * 60_000L, pi)
    }

    suspend fun refreshWatched(c: Context) {
        for (no in watchedTrains(c)) RailRadarLive.fetch(no)?.let { apply(c, it) }
    }

    // ── Firing: notification + voice ──
    fun fire(c: Context, train: String, code: String, done: () -> Unit) {
        load(c)
        val k = key(train, code)
        val e = _alerts.value[k] ?: return done()
        _alerts.value = _alerts.value + (k to e.copy(fired = true)); persist(c)
        val lang = AppLanguagePrefs.get(c)
        val station = StationNameL10n.name(StationNameL10n.display(e.stationName), lang, e.stationCode)
        val trainName = TrainNameL10n.name(e.trainName, lang)
        val mins = maxOf(1, ((e.fireAt + e.leadMinutes * 60_000L - System.currentTimeMillis()) / 60_000L).toInt())
        val title = IosStrings.f("live.n.title", lang, trainName, station)
        var body = IosStrings.f("live.n.body", lang, trainName, station, mins)
        if (e.platform.isNotBlank() && e.platform != "—") body += " · " + IosStrings.f("live.platform", lang, e.platform)

        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Train approaching", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true); vibrationPattern = longArrayOf(0, 500, 250, 500, 250, 500)
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), attrs)
            })
        }
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP); putExtra("open_train", train)
        }
        val n = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .apply { open?.let { setContentIntent(PendingIntent.getActivity(c, k.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)) } }
            .build()
        try { nm.notify(k.hashCode(), n) } catch (_: SecurityException) {}

        // Speak it after the alarm tone. English sentence when no voice for the app language.
        val english = IosStrings.f("live.n.body", "en", e.trainName, StationNameL10n.display(e.stationName), mins)
        Voice.speak(c, lang, body, english, done)
    }
}

/** Short-lived TextToSpeech for one announcement (works from a broadcast via goAsync). */
object Voice {
    fun speak(c: Context, lang: String, text: String, fallbackEnglish: String, done: () -> Unit) {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(c.applicationContext) { status ->
            val t = tts ?: return@TextToSpeech done()
            if (status != TextToSpeech.SUCCESS) { t.shutdown(); return@TextToSpeech done() }
            val loc = Locale(lang, "IN")
            val native = lang != "en" && t.isLanguageAvailable(loc) >= TextToSpeech.LANG_AVAILABLE
            t.language = if (native) loc else Locale("en", "IN")
            t.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            t.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { t.shutdown(); done() }
                @Deprecated("Deprecated in Java") override fun onError(id: String?) { t.shutdown(); done() }
            })
            t.setSpeechRate(0.92f)
            t.speak(if (native || lang == "en") text else fallbackEnglish, TextToSpeech.QUEUE_FLUSH, null, "yatrain-alert")
        }
    }
}

class LiveAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        when (intent.action) {
            LiveStationAlerts.ACTION_FIRE -> {
                val train = intent.getStringExtra("train").orEmpty()
                val code = intent.getStringExtra("code").orEmpty()
                var finished = false
                val finish = { if (!finished) { finished = true; LiveStationAlerts.scheduleRefresh(context); pending.finish() } }
                scope.launch {
                    LiveStationAlerts.fire(context, train, code) { finish() }
                    kotlinx.coroutines.delay(25_000); finish()          // never hold the broadcast longer
                }
            }
            LiveStationAlerts.ACTION_REFRESH -> scope.launch {
                withTimeoutOrNull(25_000) { LiveStationAlerts.refreshWatched(context) }
                LiveStationAlerts.scheduleRefresh(context); pending.finish()
            }
            else -> scope.launch {     // boot / app update: re-arm pending alerts and the refresh
                LiveStationAlerts.rearm(context)
                LiveStationAlerts.scheduleRefresh(context); pending.finish()
            }
        }
    }
}

/** The commuter's station per train (countdown + alerts), as on iOS. */
object BoardStationStore {
    private const val PREFS = "yatrain_board_station"
    private val _byTrain = MutableStateFlow<Map<String, String>>(emptyMap())
    val byTrain: StateFlow<Map<String, String>> = _byTrain.asStateFlow()
    private var loaded = false
    fun load(c: Context) {
        if (loaded) return
        _byTrain.value = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()
        loaded = true
    }
    fun station(train: String): String? = _byTrain.value[train]
    fun set(c: Context, train: String, code: String?) {
        load(c)
        _byTrain.value = if (code == null) _byTrain.value - train else _byTrain.value + (train to code)
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { if (code == null) remove(train) else putString(train, code) }.apply()
    }
}
