package com.yatrain.app.ui.screens.track

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yatrain.app.YatrainApplication
import io.github.jan.supabase.gotrue.auth
import com.yatrain.app.models.PNRStatus
import com.yatrain.app.models.SavedStationAlert
import com.yatrain.app.models.SavedTrain
import com.yatrain.app.models.Station
import com.yatrain.app.models.Train
import com.yatrain.app.ui.screens.track.allStationsForSearch
import com.yatrain.app.ui.screens.track.TrainRef
import com.yatrain.app.ui.screens.track.searchTrainsByName
import kotlinx.coroutines.withTimeoutOrNull
import com.yatrain.app.services.SavedDataRepository
import com.yatrain.app.services.StationAlertReceiver
import com.yatrain.app.services.TrainAPIService
import com.yatrain.app.i18n.MlKitTranslator
import com.yatrain.app.i18n.sanitized
import com.yatrain.app.i18n.withTranslatedNames
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class TrackViewModel(app: Application) : AndroidViewModel(app) {

    private val api  = TrainAPIService()
    private val repo = SavedDataRepository.getInstance(app)

    private fun userId(): String = try {
        YatrainApplication.supabase.auth.currentUserOrNull()?.id ?: "guest"
    } catch (_: Exception) { "guest" }

    // ── Search state ──────────────────────────────────────────────────────────

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _trainResult = MutableStateFlow<Train?>(null)
    val trainResult: StateFlow<Train?> = _trainResult.asStateFlow()

    private val _schedule = MutableStateFlow<List<Station>>(emptyList())
    val schedule: StateFlow<List<Station>> = _schedule.asStateFlow()

    // Index of the station the train is currently at / most recently departed from
    private val _currentStopIndex = MutableStateFlow(0)
    val currentStopIndex: StateFlow<Int> = _currentStopIndex.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // ── Location / nearby trains state ────────────────────────────────────────

    private val _detectedStation = MutableStateFlow<StationInfo?>(null)
    val detectedStation: StateFlow<StationInfo?> = _detectedStation.asStateFlow()

    private val _liveTrains = MutableStateFlow<List<LiveTrainEntry>>(emptyList())
    val liveTrains: StateFlow<List<LiveTrainEntry>> = _liveTrains.asStateFlow()

    private val _isLocating = MutableStateFlow(false)
    val isLocating: StateFlow<Boolean> = _isLocating.asStateFlow()

    private val _showingPopularTrains = MutableStateFlow(false)
    val showingPopularTrains: StateFlow<Boolean> = _showingPopularTrains.asStateFlow()

    private val _stationSuggestions = MutableStateFlow<List<StationInfo>>(emptyList())
    val stationSuggestions: StateFlow<List<StationInfo>> = _stationSuggestions.asStateFlow()

    private val _trainSuggestions = MutableStateFlow<List<TrainRef>>(emptyList())
    val trainSuggestions: StateFlow<List<TrainRef>> = _trainSuggestions.asStateFlow()

    // ── Alert state ───────────────────────────────────────────────────────────

    private val _alertedStations = MutableStateFlow<Set<String>>(emptySet())
    val alertedStations: StateFlow<Set<String>> = _alertedStations.asStateFlow()

    private val _mapStation = MutableStateFlow<Station?>(null)
    val mapStation: StateFlow<Station?> = _mapStation.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isTrainSaved = MutableStateFlow(false)
    val isTrainSaved: StateFlow<Boolean> = _isTrainSaved.asStateFlow()

    private val _pnrContext = MutableStateFlow<PNRStatus?>(null)
    val pnrContext: StateFlow<PNRStatus?> = _pnrContext.asStateFlow()

    fun setPNRContext(pnr: PNRStatus?) { _pnrContext.value = pnr?.sanitized() }

    // ── Raw (English) data for re-translation on language change ─────────────
    private var rawLiveTrains:  List<LiveTrainEntry> = emptyList()
    private var rawSchedule:    List<Station>        = emptyList()
    private var rawTrainResult: Train?               = null

    init {
        // Re-translate cached data whenever a language change completes (overlay dismisses)
        viewModelScope.launch {
            var prevTarget: String? = null
            MlKitTranslator.targetLangCode.collect { target ->
                if (prevTarget != null && target == null) retranslateAll()
                prevTarget = target
            }
        }
    }

    private suspend fun retranslateAll() {
        if (rawLiveTrains.isNotEmpty())
            _liveTrains.value = rawLiveTrains.withTranslatedNames()
        if (rawSchedule.isNotEmpty())
            _schedule.value = rawSchedule.withTranslatedNames()
        rawTrainResult?.let { t ->
            _trainResult.value = t.copy(
                name        = MlKitTranslator.translate(t.name.orEmpty()),
                source      = MlKitTranslator.translate(t.source.orEmpty()),
                destination = MlKitTranslator.translate(t.destination.orEmpty())
            )
        }
    }

    private var searchJob: Job? = null

    private fun isTrainNumber(q: String) = q.length in 4..5 && q.all { it.isDigit() }
    private fun isPNR(q: String)         = q.length == 10     && q.all { it.isDigit() }

    // Converts raw exceptions to user-friendly messages — never exposes internal hostnames
    private fun Throwable?.toUserMessage(fallback: String = "Something went wrong. Please try again."): String {
        if (this == null) return fallback
        val msg = message ?: ""
        return when {
            this is java.net.UnknownHostException ||
            msg.contains("Unable to resolve host", ignoreCase = true) ||
            msg.contains("No address associated", ignoreCase = true)  -> "No internet connection. Check your network and try again."
            this is java.net.SocketTimeoutException ||
            msg.contains("timeout", ignoreCase = true)                -> "Connection timed out. Please try again."
            this is java.io.IOException                               -> "Network error. Please check your connection."
            msg.isNotBlank()                                          -> msg
            else                                                      -> fallback
        }
    }

    // Set when the user has typed a valid 10-digit PNR — drives the PNR chip in the UI
    private val _pnrHintQuery = MutableStateFlow<String?>(null)
    val pnrHintQuery: StateFlow<String?> = _pnrHintQuery.asStateFlow()

    // Live delay and speed from RailRadar — 0 means on time / stopped
    private val _liveDelay = MutableStateFlow(0)
    val liveDelay: StateFlow<Int> = _liveDelay.asStateFlow()

    private val _liveSpeed = MutableStateFlow(0)
    val liveSpeed: StateFlow<Int> = _liveSpeed.asStateFlow()

    /** Whole route with live per-station data (RailRadar), or a timetable fallback. Same model as iOS. */
    private val _live = MutableStateFlow<com.yatrain.app.services.live.LiveTrain?>(null)
    val live: StateFlow<com.yatrain.app.services.live.LiveTrain?> = _live.asStateFlow()
    private var refreshJob: kotlinx.coroutines.Job? = null

    /** Apply a fresh live status: one delay for every card, re-time alerts. */
    private fun setLive(t: com.yatrain.app.services.live.LiveTrain) {
        _live.value = t
        if (com.yatrain.app.services.live.LiveRun.isLive(t.source)) {
            _liveDelay.value = com.yatrain.app.services.live.LiveRun.delay(t)
            _liveSpeed.value = t.speedKmph.coerceAtLeast(0)
            val cur = t.stations.firstOrNull { it.status == com.yatrain.app.services.live.StationStatus.CURRENT }?.code
            val idx = cur?.let { c -> _schedule.value.indexOfFirst { it.code.equals(c, true) } } ?: -1
            if (idx >= 0) _currentStopIndex.value = idx
            com.yatrain.app.services.live.LiveStationAlerts.apply(getApplication(), t)
        }
    }

    /** Re-read live data: every 60 s when the commuter's station is within 45 min, else every 5 min. */
    private fun startRefresh(trainNumber: String) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                val t = _live.value ?: continue
                val age = System.currentTimeMillis() - t.fetchedAt
                val mine = com.yatrain.app.services.live.BoardStationStore.station(trainNumber)
                    ?.let { c -> t.stations.firstOrNull { it.code.equals(c, true) } }
                val soon = mine?.let { com.yatrain.app.services.live.LiveRun.predictedArrival(it) }
                    ?.let { it - System.currentTimeMillis() < 45 * 60_000L } ?: false
                if (age >= (if (soon) 60_000L else 300_000L)) refreshLive()
            }
        }
    }

    /** Pull-to-refresh / timer: fetch the live route again. */
    fun refreshLive() {
        val no = _trainResult.value?.number ?: return
        viewModelScope.launch { com.yatrain.app.services.live.RailRadarLive.fetch(no)?.let { setLive(it) } }
    }

    // ── Location-based train loading ──────────────────────────────────────────

    /** Loads the curated popular-trains list into the live train table. */
    fun loadPopularTrains(entries: List<LiveTrainEntry>) {
        clearResult()
        _detectedStation.value = null
        _isLocating.value = false
        _showingPopularTrains.value = true
        val sorted = entries.sortedBy { sortKey(it) }
        rawLiveTrains = sorted
        viewModelScope.launch { _liveTrains.value = sorted.withTranslatedNames() }
    }

    /** Called from the screen once location permission is confirmed and a fix is available. */
    fun onLocationResult(lat: Double, lng: Double) {
        val station = nearestStation(lat, lng) ?: return
        _showingPopularTrains.value = false
        _isLocating.value = true       // set before detectedStation so the spinner never flashes "no trains"
        _detectedStation.value = station
        _liveTrains.value = emptyList()
        _error.value = null
        viewModelScope.launch {
            try {
                withTimeoutOrNull(40_000L) {
                    val r = api.getTrainsAtStation(station.code)
                    val trains = r.getOrNull()
                    if (trains != null) {
                        val mapped = trains.map { mapApiTrain(it) }
                        rawLiveTrains = mapped
                        _liveTrains.value = mapped.withTranslatedNames()
                    } else {
                        _error.value = r.exceptionOrNull().toUserMessage("Could not load trains. Check your connection.")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "Could not load trains. Check your connection."
            } finally {
                _isLocating.value = false
            }
        }
    }

    /** Call before tryGetLocation() so the spinner appears immediately.
     *  Auto-cancels the spinner after 20 s if no location fix arrives (Samsung / no-GPS). */
    fun startLocating() {
        _isLocating.value = true
        viewModelScope.launch {
            kotlinx.coroutines.delay(20_000L)
            // Only clear the spinner if still locating with no station found yet
            if (_isLocating.value && _detectedStation.value == null) {
                _isLocating.value = false
            }
        }
    }

    /** Called when the platform cannot provide a location fix (providers disabled / permission denied). */
    fun stopLocating() { _isLocating.value = false }

    /** Called by the "Live Trains" button — fetches fresh data from the API. */
    fun refreshLiveTrains() {
        val station = _detectedStation.value ?: return
        _error.value = null
        viewModelScope.launch {
            _isLocating.value = true
            try {
                withTimeoutOrNull(40_000L) {
                    val r = api.getTrainsAtStation(station.code)
                    val trains = r.getOrNull()
                    if (trains != null && trains.isNotEmpty()) {
                        val mapped = trains.map { mapApiTrain(it) }
                        rawLiveTrains = mapped
                        _liveTrains.value = mapped.withTranslatedNames()
                    } else if (trains == null) {
                        _error.value = r.exceptionOrNull().toUserMessage("Could not load trains. Check your connection.")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "Could not load trains. Check your connection."
            } finally {
                _isLocating.value = false
            }
        }
    }

    private fun mapApiTrain(t: com.yatrain.app.models.StationTrain): LiveTrainEntry {
        val dep = t.departure.orEmpty().replace(".", ":").ifBlank { "Last" }
        val arr = t.arrival.orEmpty().replace(".", ":").ifBlank { "First" }
        return LiveTrainEntry(
            number   = t.number.orEmpty(),  name     = t.name.orEmpty(),
            fromCode = "",                  fromName = t.source.orEmpty(),
            toCode   = "",                  toName   = t.destination.orEmpty(),
            arrival  = arr,                 departure = dep,
            platform = t.platform.orEmpty().ifBlank { "–" },
            delayMin = t.delayMinutes
        )
    }

    /**
     * Sort key: minutes since midnight.
     * Uses departure time for most trains; arrival time for terminators ("Last" departure);
     * trains that originate here ("First" arrival) sort by their departure.
     * Unresolvable times sort to the end.
     */
    private fun sortKey(entry: LiveTrainEntry): Int {
        val timeStr = when {
            entry.departure == "Last" -> entry.arrival
            else -> entry.departure
        }
        return parseMinutes(timeStr)
    }

    private fun parseMinutes(timeStr: String): Int {
        if (timeStr == "First" || timeStr == "Last" || timeStr.isBlank()) return Int.MAX_VALUE
        return try {
            val parts = timeStr.replace(".", ":").split(":")
            parts[0].trim().toInt() * 60 + parts[1].trim().toInt()
        } catch (_: Exception) { Int.MAX_VALUE }
    }

    // ── Search ────────────────────────────────────────────────────────────────

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
        searchJob?.cancel()
        val trimmed = newQuery.trim()

        if (trimmed.any { it.isLetter() }) {
            _pnrHintQuery.value = null
            val q = trimmed.lowercase()
            if (trimmed.length >= 2) {
                _stationSuggestions.value = allStationsForSearch.filter { s ->
                    s.name.lowercase().contains(q) ||
                    s.city.lowercase().contains(q) ||
                    s.code.lowercase().startsWith(q)
                }.take(5)
                _trainSuggestions.value = searchTrainsByName(trimmed)
            } else {
                _stationSuggestions.value = emptyList()
                _trainSuggestions.value = emptyList()
            }
            _trainResult.value = null; _schedule.value = emptyList(); _error.value = null
            return
        }

        _stationSuggestions.value = emptyList()
        _trainSuggestions.value = emptyList()

        if (isPNR(trimmed)) {
            _pnrHintQuery.value = trimmed
            _trainResult.value = null; _schedule.value = emptyList(); _error.value = null
        } else {
            _pnrHintQuery.value = null
            if (trimmed.length < 4) {
                _trainResult.value = null; _schedule.value = emptyList(); _error.value = null
            }
        }
    }

    fun onStationSelected(station: StationInfo) {
        searchJob?.cancel()
        _query.value = station.name
        _stationSuggestions.value = emptyList()
        _trainResult.value = null; _schedule.value = emptyList(); _error.value = null
        _showingPopularTrains.value = false
        _isLocating.value = true
        _detectedStation.value = station
        _liveTrains.value = emptyList()
        viewModelScope.launch {
            try {
                withTimeoutOrNull(40_000L) {
                    val r = api.getTrainsAtStation(station.code)
                    val trains = r.getOrNull()
                    if (trains != null && trains.isNotEmpty()) {
                        val mapped = trains.map { mapApiTrain(it) }
                        rawLiveTrains = mapped
                        _liveTrains.value = mapped.withTranslatedNames()
                    } else if (trains == null) {
                        _error.value = r.exceptionOrNull().toUserMessage("Could not load trains for ${station.name}.")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "Could not load trains for ${station.name}."
            } finally {
                _isLocating.value = false
            }
        }
    }

    fun onTrainSuggestionSelected(train: TrainRef) {
        searchJob?.cancel()
        _query.value = train.number
        _stationSuggestions.value = emptyList()
        _trainSuggestions.value = emptyList()
        _trainResult.value = null; _schedule.value = emptyList(); _error.value = null
        searchJob = viewModelScope.launch { fetch(train.number) }
    }

    fun search() {
        val trimmed = _query.value.trim()
        searchJob?.cancel()
        when {
            isPNR(trimmed)        -> searchJob = viewModelScope.launch { fetchPNR(trimmed) }
            trimmed.length >= 4   -> searchJob = viewModelScope.launch { fetch(trimmed) }
        }
    }

    /** Called when the user taps a row in the location-based live trains list. */
    fun onLiveTrainTapped(entry: LiveTrainEntry) {
        _query.value = entry.number
        searchJob?.cancel()
        searchJob = viewModelScope.launch { fetch(entry.number) }
    }

    private suspend fun fetch(trainNumber: String) {
        if (!isTrainNumber(trainNumber)) {
            _error.value = "Enter a 4–5 digit train number to track."; return
        }
        _isLoading.value = true; _error.value = null; _trainResult.value = null; _schedule.value = emptyList()
        _liveDelay.value = 0; _liveSpeed.value = 0
        try {
            val searchR = api.searchTrains(trainNumber)
            val firstTrain = searchR.getOrNull()?.firstOrNull()
            if (firstTrain != null) {
                rawTrainResult = firstTrain
                _trainResult.value = firstTrain.copy(
                    name        = MlKitTranslator.translate(firstTrain.name.orEmpty()),
                    source      = MlKitTranslator.translate(firstTrain.source.orEmpty()),
                    destination = MlKitTranslator.translate(firstTrain.destination.orEmpty())
                )
            } else {
                _error.value = searchR.exceptionOrNull().toUserMessage("Train \"$trainNumber\" not found.")
            }

            if (_trainResult.value != null) {
                // Fetch schedule and live status in parallel — live status failure is non-fatal
                coroutineScope {
                    val schedDeferred = async { api.getSchedule(trainNumber) }
                    val liveDeferred  = async { api.getLiveStatus(trainNumber) }

                    val ts   = schedDeferred.await().getOrNull()
                    val live = liveDeferred.await().getOrNull()

                    if (live != null) {
                        _liveDelay.value = live.delay.coerceAtLeast(0)
                        _liveSpeed.value = live.speed.coerceAtLeast(0)
                    }

                    if (ts != null) {
                        val raw = ts.route ?: emptyList()
                        rawSchedule = raw
                        val translated = raw.withTranslatedNames()
                        _schedule.value = translated
                        // Prefer live station code for accuracy; fall back to time-based heuristic
                        val liveCode = live?.currentStationCode.orEmpty()
                        val liveIdx  = if (liveCode.isNotBlank())
                            translated.indexOfFirst { it.code.equals(liveCode, ignoreCase = true) }
                        else -1
                        _currentStopIndex.value = if (liveIdx >= 0) liveIdx
                            else computeCurrentStop(translated, _liveDelay.value)
                    }
                }
                // Live route (per-station live times, stops vs. run-through) — else the timetable.
                val rr = com.yatrain.app.services.live.RailRadarLive.fetch(trainNumber)
                if (rr != null) setLive(rr.copy(name = rr.name.ifBlank { rawTrainResult?.name.orEmpty() }))
                else _live.value = com.yatrain.app.services.live.LiveRun.fromSchedule(
                    trainNumber, rawTrainResult?.name.orEmpty(), rawSchedule, _currentStopIndex.value, _liveDelay.value, _liveSpeed.value)
                startRefresh(trainNumber)
                _isTrainSaved.value = repo.isTrainSaved(userId(), trainNumber)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            _error.value = "Something went wrong. Please try again."
        } finally {
            _isLoading.value = false
        }
    }

    // Fetches a PNR, then chains into fetch() to load the full train+schedule view.
    private suspend fun fetchPNR(pnr: String) {
        _isLoading.value = true; _error.value = null
        _trainResult.value = null; _schedule.value = emptyList(); _pnrContext.value = null
        _pnrHintQuery.value = null

        val result  = api.getPNRStatus(pnr)
        val status  = result.getOrNull()
        if (status == null) {
            _error.value = result.exceptionOrNull().toUserMessage("PNR not found. Please check the number and try again.")
            _isLoading.value = false
            return
        }

        val sanitized = status.sanitized()
        _pnrContext.value = sanitized.withTranslatedNames()

        val trainNo = sanitized.trainNumber.trim().filter { it.isDigit() }
        if (trainNo.isBlank()) {
            _error.value = "Train number not available for this PNR"
            _isLoading.value = false
            return
        }

        // fetch() manages _isLoading — it will set it to true again (no-op) then false when done
        fetch(trainNo)
    }

    fun clearResult() {
        _query.value = ""; _trainResult.value = null; _schedule.value = emptyList()
        _error.value = null; _alertedStations.value = emptySet(); _currentStopIndex.value = 0
        _isTrainSaved.value = false; _pnrContext.value = null; _pnrHintQuery.value = null
        _stationSuggestions.value = emptyList(); _trainSuggestions.value = emptyList()
        _liveDelay.value = 0; _liveSpeed.value = 0
        _live.value = null; refreshJob?.cancel()
        rawTrainResult = null; rawSchedule = emptyList()
    }

    fun toggleSaveTrain() {
        val train = _trainResult.value ?: return
        val uid = userId()
        if (repo.isTrainSaved(uid, train.number)) {
            val record = repo.getTrains(uid).firstOrNull { it.trainNumber == train.number }
            if (record != null) repo.deleteTrain(uid, record.id)
            _isTrainSaved.value = false
            _snackbarMessage.value = "Train removed from saved"
        } else {
            repo.saveTrain(uid, SavedTrain(trainNumber = train.number, trainName = train.name, from = train.source, to = train.destination))
            _isTrainSaved.value = true
            _snackbarMessage.value = "Train saved to your watchlist"
        }
    }

    /** Finds current stop index. Uses live station code when available; otherwise computes from
     *  scheduled departure + delay offset so delayed trains aren't marked ahead of themselves. */
    private fun computeCurrentStop(stations: List<Station>, delayMin: Int = 0): Int {
        if (stations.isEmpty()) return 0
        val cal = java.util.Calendar.getInstance()
        val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        var best = 0
        for (i in stations.indices) {
            val dep = parseMinutes(stations[i].departure)
            if (dep == Int.MAX_VALUE) continue
            // Effective departure = scheduled + delay; train has departed if now >= effective dep
            if (dep + delayMin <= nowMin) best = i else break
        }
        return best
    }

    // ── Alert picker (bottom sheet) ───────────────────────────────────────────

    // Station for which the arrival-alert picker sheet is currently open
    private val _alertPickerStation = MutableStateFlow<Station?>(null)
    val alertPickerStation: StateFlow<Station?> = _alertPickerStation.asStateFlow()

    /** Bell tapped on a station that is NOT yet alerted → open the picker sheet. */
    fun showAlertPicker(station: Station) { _alertPickerStation.value = station }

    /** Close the picker without scheduling. */
    fun hideAlertPicker() { _alertPickerStation.value = null }

    /** Called when the user taps the already-lit bell → cancel the alarm. */
    fun cancelStationAlert(station: Station) {
        _alertedStations.value = _alertedStations.value - station.code
        _trainResult.value?.number?.let { com.yatrain.app.services.live.LiveStationAlerts.cancel(getApplication(), it, station.code) }
        cancelAlarmAndNotification(station)
        repo.deleteAlertByStation(userId(), station.code)
        _snackbarMessage.value = "Alert cancelled for ${station.name}"
    }

    /** Called from the picker sheet when user confirms a time. */
    fun setStationAlert(station: Station, minutesBefore: Int) {
        hideAlertPicker()
        _alertedStations.value = _alertedStations.value + station.code
        val arrivalTime = station.arrival.ifBlank { station.departure }
        // Live prediction when we have it (re-timed on every refresh, spoken), else the timetable.
        val liveT = _live.value
        val liveSt = liveT?.takeIf { com.yatrain.app.services.live.LiveRun.isLive(it.source) }
            ?.stations?.firstOrNull { it.code.equals(station.code, true) }
        if (liveT != null && liveSt != null) com.yatrain.app.services.live.LiveStationAlerts.schedule(getApplication(), liveT, liveSt, minutesBefore)
        else scheduleAlarm(station, minutesBefore)
        repo.saveAlert(userId(), SavedStationAlert(
            stationCode   = station.code,
            stationName   = station.name,
            trainNumber   = _trainResult.value?.number ?: "",
            trainName     = _trainResult.value?.name ?: "",
            eta           = arrivalTime,
            minutesBefore = minutesBefore,
            savedAt       = System.currentTimeMillis()
        ))
        _snackbarMessage.value = "🔔 Alert set — $minutesBefore min before ${station.name}"
    }

    // ── Station Alerts — implementation ──────────────────────────────────────

    private fun scheduleAlarm(station: Station, minutesBefore: Int) {
        val app: Application = getApplication()

        // 1. Ensure notification channel exists
        safeCreateChannel(app)

        // 2. Play a soft confirmation sound
        try {
            RingtoneManager.getRingtone(
                app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            )?.play()
        } catch (_: Exception) {}

        // 3. Schedule the alarm (crash-safe for API 31+ SCHEDULE_EXACT_ALARM)
        val arrivalTime = station.arrival.ifBlank { station.departure }
        val triggerMs   = arrivalTimeToMillis(arrivalTime, minutesBefore)

        if (triggerMs > System.currentTimeMillis()) {
            val intent = Intent(app, StationAlertReceiver::class.java).apply {
                putExtra(StationAlertReceiver.EXTRA_STATION_NAME,  station.name)
                putExtra(StationAlertReceiver.EXTRA_TRAIN_NAME,    _trainResult.value?.name ?: "Your train")
                putExtra(StationAlertReceiver.EXTRA_MINUTES_BEFORE, minutesBefore)
                putExtra(StationAlertReceiver.EXTRA_ETA,           arrivalTime)
            }
            val pi = PendingIntent.getBroadcast(
                app, station.code.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            try {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                        // API 31+: check canScheduleExactAlarms before calling setExact*
                        if (am.canScheduleExactAlarms()) {
                            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                        } else {
                            // Fall back to inexact but still wake-lock protected
                            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                        }
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                        am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                    }
                    else -> am.setExact(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                }
            } catch (_: SecurityException) {
                // Last-resort fallback — no permission granted at all
                am.set(AlarmManager.RTC_WAKEUP, triggerMs, pi)
            } catch (_: Exception) {}
        }

        // 4. Post an immediate "alert set" notification (best-effort — silently skipped if permission denied)
        postConfirmationNotification(app, station, minutesBefore, arrivalTime)
    }

    private fun cancelAlarmAndNotification(station: Station) {
        val app: Application = getApplication()
        try {
            val intent = Intent(app, StationAlertReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                app, station.code.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi)
        } catch (_: Exception) {}
        try { NotificationManagerCompat.from(app).cancel(station.code.hashCode()) } catch (_: Exception) {}
        try { NotificationManagerCompat.from(app).cancel("confirm_${station.code}".hashCode()) } catch (_: Exception) {}
    }

    private fun safeCreateChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(StationAlertReceiver.CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        StationAlertReceiver.CHANNEL_ID,
                        "Station Arrival Alerts",
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        enableVibration(true)
                        vibrationPattern = longArrayOf(0, 400, 200, 400)
                        setSound(
                            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                            android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                    }
                    nm.createNotificationChannel(ch)
                }
            } catch (_: Exception) {}
        }
    }

    private fun postConfirmationNotification(
        app: Application, station: Station, minutesBefore: Int, eta: String
    ) {
        try {
            val nm = NotificationManagerCompat.from(app)
            if (!nm.areNotificationsEnabled()) return
            val notification = NotificationCompat.Builder(app, StationAlertReceiver.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Arrival Alert 🔔")
                .setContentText("${station.name} is $minutesBefore minutes away. Train ${_trainResult.value?.number ?: ""} · ETA $eta")
                .setStyle(NotificationCompat.BigTextStyle()
                    .bigText("${station.name} is $minutesBefore minutes away.\nTrain ${_trainResult.value?.number ?: ""} · ETA $eta"))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify("confirm_${station.code}".hashCode(), notification)
        } catch (_: Exception) {}
    }

    /** Parse "HH:MM" arrival time, subtract minutesBefore, return epoch millis. */
    private fun arrivalTimeToMillis(rawTime: String, minutesBefore: Int): Long {
        return try {
            val norm  = rawTime.replace(".", ":").replace(",", ":")
            val parts = norm.split(":").map { it.trim().toInt() }
            val cal   = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, parts[0])
                set(java.util.Calendar.MINUTE, parts.getOrElse(1) { 0 })
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
                // If that time already passed today, aim for tomorrow
                if (timeInMillis < System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_YEAR, 1)
                add(java.util.Calendar.MINUTE, -minutesBefore)
            }
            cal.timeInMillis
        } catch (_: Exception) {
            System.currentTimeMillis() + 60_000L
        }
    }

    // ── Platform Map ──────────────────────────────────────────────────────────

    fun showMap(station: Station) { _mapStation.value = station }
    fun hideMap() { _mapStation.value = null }

    // ── Snackbar ──────────────────────────────────────────────────────────────

    fun clearSnackbar() { _snackbarMessage.value = null }
}
