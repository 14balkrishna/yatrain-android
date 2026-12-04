package com.yatrain.app.ui.screens.search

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
import com.yatrain.app.models.BetweenTrain
import com.yatrain.app.models.PNRStatus
import com.yatrain.app.models.SavedStationAlert
import com.yatrain.app.models.SavedTicket
import com.yatrain.app.models.SavedTrain
import com.yatrain.app.models.Station
import com.yatrain.app.models.Train
import com.yatrain.app.services.SavedDataRepository
import com.yatrain.app.services.StationAlertReceiver
import com.yatrain.app.services.TrainAPIService
import com.yatrain.app.ui.screens.track.LiveTrainEntry
import com.yatrain.app.ui.screens.track.StationInfo
import com.yatrain.app.ui.screens.track.TrainRef
import com.yatrain.app.ui.screens.track.allStationsForSearch
import com.yatrain.app.ui.screens.track.searchTrainsByName
import com.yatrain.app.i18n.MlKitTranslator
import com.yatrain.app.i18n.sanitized
import com.yatrain.app.i18n.withTranslatedNames
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class HomeTab { MUMBAI_LOCAL, TRAIN, TICKETS_PLUS }

// ── Curated popular trains (mirrors iOS list) ─────────────────────────────────

internal val curatedPopularTrains = listOf(
    PopularTrain("12951","Mumbai Rajdhani",       "Mumbai Central","New Delhi",       "",""),
    PopularTrain("12952","Mumbai Rajdhani",       "New Delhi",     "Mumbai Central",  "",""),
    PopularTrain("12259","Sealdah Duronto",       "Sealdah",       "New Delhi",       "",""),
    PopularTrain("12260","Sealdah Duronto",       "New Delhi",     "Sealdah",         "",""),
    PopularTrain("12009","Mumbai Shatabdi",       "Mumbai Central","Ahmedabad",       "",""),
    PopularTrain("12010","Mumbai Shatabdi",       "Ahmedabad",     "Mumbai Central",  "",""),
    PopularTrain("12301","Howrah Rajdhani",       "Howrah",        "New Delhi",       "",""),
    PopularTrain("12302","Howrah Rajdhani",       "New Delhi",     "Howrah",          "",""),
    PopularTrain("22229","Vande Bharat Express",  "New Delhi",     "Chhatarpur",      "",""),
    PopularTrain("22230","Vande Bharat Express",  "Chhatarpur",    "New Delhi",       "",""),
    PopularTrain("12001","Bhopal Shatabdi",       "New Delhi",     "Bhopal",          "",""),
    PopularTrain("12002","Bhopal Shatabdi",       "Bhopal",        "New Delhi",       "",""),
    PopularTrain("12431","Trivandrum Rajdhani",   "New Delhi",     "Trivandrum",      "",""),
    PopularTrain("12432","Trivandrum Rajdhani",   "Trivandrum",    "New Delhi",       "",""),
    PopularTrain("12621","Tamil Nadu SF Express", "Chennai",       "New Delhi",       "",""),
    PopularTrain("12622","Tamil Nadu SF Express", "New Delhi",     "Chennai",         "",""),
    PopularTrain("12627","Karnataka Express",     "Bengaluru",     "New Delhi",       "",""),
    PopularTrain("12628","Karnataka Express",     "New Delhi",     "Bengaluru",       "",""),
    PopularTrain("12025","Pune Shatabdi",         "New Delhi",     "Pune",            "",""),
    PopularTrain("12026","Pune Shatabdi",         "Pune",          "New Delhi",       "",""),
)

class SearchViewModel(app: Application) : AndroidViewModel(app) {

    private val api  = TrainAPIService()
    private val repo = SavedDataRepository.getInstance(app)

    private fun userId(): String = try {
        YatrainApplication.supabase.auth.currentUserOrNull()?.id ?: "guest"
    } catch (_: Exception) { "guest" }

    // ── Main search state ─────────────────────────────────────────────────────

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<List<Train>>(emptyList())
    val results: StateFlow<List<Train>> = _results.asStateFlow()

    private val _pnrResult = MutableStateFlow<PNRStatus?>(null)
    val pnrResult: StateFlow<PNRStatus?> = _pnrResult.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    // ── Route detail state ────────────────────────────────────────────────────

    private val _selectedTrain = MutableStateFlow<Train?>(null)
    val selectedTrain: StateFlow<Train?> = _selectedTrain.asStateFlow()

    private val _schedule = MutableStateFlow<List<Station>>(emptyList())
    val schedule: StateFlow<List<Station>> = _schedule.asStateFlow()

    private val _scheduleLoading = MutableStateFlow(false)
    val scheduleLoading: StateFlow<Boolean> = _scheduleLoading.asStateFlow()

    private val _currentStopIndex = MutableStateFlow(0)
    val currentStopIndex: StateFlow<Int> = _currentStopIndex.asStateFlow()

    // ── Coach-finder PNR (separate from main search) ──────────────────────────

    private val _coachPnrInput = MutableStateFlow("")
    val coachPnrInput: StateFlow<String> = _coachPnrInput.asStateFlow()

    private val _coachPnrResult = MutableStateFlow<PNRStatus?>(null)
    val coachPnrResult: StateFlow<PNRStatus?> = _coachPnrResult.asStateFlow()

    private val _coachPnrLoading = MutableStateFlow(false)
    val coachPnrLoading: StateFlow<Boolean> = _coachPnrLoading.asStateFlow()

    // ── Alert state ───────────────────────────────────────────────────────────

    private val _alertedStations = MutableStateFlow<Set<String>>(emptySet())
    val alertedStations: StateFlow<Set<String>> = _alertedStations.asStateFlow()

    private val _alertPickerStation = MutableStateFlow<Station?>(null)
    val alertPickerStation: StateFlow<Station?> = _alertPickerStation.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _isTicketSaved = MutableStateFlow(false)
    val isTicketSaved: StateFlow<Boolean> = _isTicketSaved.asStateFlow()

    private val _isTrainSaved = MutableStateFlow(false)
    val isTrainSaved: StateFlow<Boolean> = _isTrainSaved.asStateFlow()

    // ── Popular trains state ──────────────────────────────────────────────────

    private val _popularTrains = MutableStateFlow<List<PopularTrain>>(curatedPopularTrains)
    val popularTrains: StateFlow<List<PopularTrain>> = _popularTrains.asStateFlow()

    private val _popularLoading = MutableStateFlow(false)
    val popularLoading: StateFlow<Boolean> = _popularLoading.asStateFlow()

    // ── Station name search state ─────────────────────────────────────────────

    private val _stationSuggestions = MutableStateFlow<List<StationInfo>>(emptyList())
    val stationSuggestions: StateFlow<List<StationInfo>> = _stationSuggestions.asStateFlow()

    private val _trainNameSuggestions = MutableStateFlow<List<TrainRef>>(emptyList())
    val trainNameSuggestions: StateFlow<List<TrainRef>> = _trainNameSuggestions.asStateFlow()

    private val _selectedStation = MutableStateFlow<StationInfo?>(null)
    val selectedStation: StateFlow<StationInfo?> = _selectedStation.asStateFlow()

    private val _stationTrains = MutableStateFlow<List<LiveTrainEntry>>(emptyList())
    val stationTrains: StateFlow<List<LiveTrainEntry>> = _stationTrains.asStateFlow()

    private val _stationTrainsLoading = MutableStateFlow(false)
    val stationTrainsLoading: StateFlow<Boolean> = _stationTrainsLoading.asStateFlow()

    private var searchJob: Job? = null

    // ── Home tab (TRAIN = From/To search, TICKETS_PLUS = PNR/number lookup) ───────

    private val _homeTab = MutableStateFlow(HomeTab.MUMBAI_LOCAL)
    val homeTab: StateFlow<HomeTab> = _homeTab.asStateFlow()

    // ── Between-station search state (TRAIN tab) ──────────────────────────────

    private val _fromQuery = MutableStateFlow("")
    val fromQuery: StateFlow<String> = _fromQuery.asStateFlow()

    private val _toQuery = MutableStateFlow("")
    val toQuery: StateFlow<String> = _toQuery.asStateFlow()

    private val _fromStation = MutableStateFlow<StationInfo?>(null)
    val fromStation: StateFlow<StationInfo?> = _fromStation.asStateFlow()

    private val _toStation = MutableStateFlow<StationInfo?>(null)
    val toStation: StateFlow<StationInfo?> = _toStation.asStateFlow()

    private val _fromSuggestions = MutableStateFlow<List<StationInfo>>(emptyList())
    val fromSuggestions: StateFlow<List<StationInfo>> = _fromSuggestions.asStateFlow()

    private val _toSuggestions = MutableStateFlow<List<StationInfo>>(emptyList())
    val toSuggestions: StateFlow<List<StationInfo>> = _toSuggestions.asStateFlow()

    private val _betweenResults = MutableStateFlow<List<BetweenTrain>>(emptyList())
    val betweenResults: StateFlow<List<BetweenTrain>> = _betweenResults.asStateFlow()

    private val _betweenLoading = MutableStateFlow(false)
    val betweenLoading: StateFlow<Boolean> = _betweenLoading.asStateFlow()

    private val _betweenError = MutableStateFlow<String?>(null)
    val betweenError: StateFlow<String?> = _betweenError.asStateFlow()

    private var fromSearchJob: Job? = null
    private var toSearchJob: Job? = null

    // ── Raw (English) data for re-translation on language change ─────────────
    private var rawResults:        List<Train>        = emptyList()
    private var rawSchedule:       List<Station>      = emptyList()
    private var rawStationTrains:  List<LiveTrainEntry> = emptyList()
    private var rawBetweenResults: List<BetweenTrain> = emptyList()
    private var rawPnrResult:      PNRStatus?         = null

    init {
        viewModelScope.launch {
            var prevTarget: String? = null
            MlKitTranslator.targetLangCode.collect { target ->
                if (prevTarget != null && target == null) retranslateAll()
                prevTarget = target
            }
        }
        // Translate the static popular-trains list on startup if a non-English language is active
        viewModelScope.launch {
            if (!MlKitTranslator.isEnglish)
                _popularTrains.value = curatedPopularTrains.withTranslatedNames()
        }
    }

    private suspend fun retranslateAll() {
        if (rawResults.isNotEmpty())
            _results.value = rawResults.withTranslatedNames()
        if (rawSchedule.isNotEmpty())
            _schedule.value = rawSchedule.withTranslatedNames()
        if (rawStationTrains.isNotEmpty())
            _stationTrains.value = rawStationTrains.withTranslatedNames()
        if (rawBetweenResults.isNotEmpty())
            _betweenResults.value = rawBetweenResults.withTranslatedNames()
        rawPnrResult?.let { _pnrResult.value = it.withTranslatedNames() }
        _popularTrains.value = curatedPopularTrains.withTranslatedNames()
    }

    private fun isPNR(q: String)         = q.length == 10 && q.all { it.isDigit() }
    private fun isTrainNumber(q: String) = q.length in 4..5 && q.all { it.isDigit() }

    private fun Throwable?.toUserMessage(fallback: String = "Something went wrong. Please try again."): String {
        if (this == null) return fallback
        val msg = message ?: ""
        return when {
            this is java.net.UnknownHostException ||
            msg.contains("Unable to resolve host", ignoreCase = true) -> "No internet connection. Check your network and try again."
            this is java.net.SocketTimeoutException ||
            msg.contains("timeout", ignoreCase = true)                -> "Connection timed out. Please try again."
            this is java.io.IOException                               -> "Network error. Please check your connection."
            msg.isNotBlank()                                          -> msg
            else                                                      -> fallback
        }
    }

    // Popular trains use the static curated list only — no auto-refresh on load

    // ── Main search ───────────────────────────────────────────────────────────

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
        searchJob?.cancel()

        // Clear any active station selection when user edits the query
        if (_selectedStation.value != null) {
            _selectedStation.value = null
            _stationTrains.value = emptyList()
        }

        val trimmed = newQuery.trim()

        if (trimmed.isEmpty()) {
            _results.value = emptyList()
            _pnrResult.value = null
            _error.value = null
            _stationSuggestions.value = emptyList()
            _trainNameSuggestions.value = emptyList()
            return
        }

        // Letter-based query → station + train name typeahead
        if (trimmed.any { it.isLetter() }) {
            val q = trimmed.lowercase()
            if (trimmed.length >= 2) {
                _stationSuggestions.value = allStationsForSearch.filter { s ->
                    s.name.lowercase().contains(q) ||
                    s.city.lowercase().contains(q) ||
                    s.code.lowercase().startsWith(q)
                }.take(5)
                _trainNameSuggestions.value = searchTrainsByName(trimmed)
            } else {
                _stationSuggestions.value = emptyList()
                _trainNameSuggestions.value = emptyList()
            }
            _results.value = emptyList()
            _pnrResult.value = null
            _error.value = null

            // Fire live station autocomplete after 300ms debounce
            if (trimmed.length >= 2) {
                searchJob?.cancel()
                searchJob = viewModelScope.launch {
                    delay(300)
                    api.autocompleteStation(trimmed).onSuccess { list ->
                        if (list.isNotEmpty() && _selectedStation.value == null) {
                            _stationSuggestions.value = list.map { r ->
                                val local = allStationsForSearch.firstOrNull {
                                    it.code.equals(r.code, ignoreCase = true)
                                }
                                StationInfo(r.code.orEmpty(), r.name.orEmpty(), local?.city ?: "", local?.lat ?: 0.0, local?.lng ?: 0.0)
                            }.take(5)
                        }
                    }
                }
            }
            return
        }

        _stationSuggestions.value = emptyList()
        _trainNameSuggestions.value = emptyList()
        if (trimmed.length < 4) {
            _results.value = emptyList(); _pnrResult.value = null; _error.value = null
        }
        // No auto-search on keystroke — search fires only on explicit search() call
    }

    fun search() {
        val trimmed = _query.value.trim()
        // Letter-containing query or active station mode — never run train/PNR lookup
        if (trimmed.any { it.isLetter() } || _stationSuggestions.value.isNotEmpty() || _selectedStation.value != null) return
        if (trimmed.length >= 4) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch {
                try {
                    _isLoading.value = true; _error.value = null
                    doSearch(trimmed)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _error.value = "Something went wrong. Please try again."
                } finally {
                    _isLoading.value = false
                }
            }
        }
    }

    private suspend fun doSearch(trimmed: String) {
        when {
            isPNR(trimmed) -> {
                _results.value = emptyList()
                _isTicketSaved.value = false
                val pnrR = withTimeoutOrNull(30_000L) { api.getPNRStatus(trimmed) }
                    ?: run { _error.value = "Connection timed out. Please try again."; return }
                val pnr = pnrR.getOrNull()
                if (pnr != null) {
                    rawPnrResult = pnr.sanitized()
                    _pnrResult.value = rawPnrResult!!.withTranslatedNames()
                    _isTicketSaved.value = repo.isTicketSaved(userId(), pnr.pnrNumber)
                } else {
                    _error.value = pnrR.exceptionOrNull().toUserMessage("PNR not found — check the number and try again.")
                }
            }
            isTrainNumber(trimmed) -> {
                _pnrResult.value = null
                val trainR = withTimeoutOrNull(30_000L) { api.searchTrains(trimmed) }
                    ?: run { _error.value = "Connection timed out. Please try again."; return }
                val trains = trainR.getOrNull()
                if (trains != null) {
                    rawResults = trains
                    val translated = trains.withTranslatedNames()
                    _results.value = translated
                    translated.firstOrNull()?.let { loadScheduleFor(it) }
                } else {
                    _error.value = trainR.exceptionOrNull().toUserMessage("Train \"$trimmed\" not found.")
                }
            }
            else -> {
                _pnrResult.value = null; _results.value = emptyList()
                _error.value = "Enter a 4–5 digit train number or 10-digit PNR number."
            }
        }
    }

    // ── Coach-finder PNR lookup ───────────────────────────────────────────────

    fun onCoachPnrChange(pnr: String) {
        _coachPnrInput.value = pnr
        if (pnr.isEmpty()) { _coachPnrResult.value = null; return }
        if (pnr.length == 10 && pnr.all { it.isDigit() }) {
            viewModelScope.launch { fetchCoachPnr(pnr) }
        }
    }

    fun searchCoachPnr() {
        val pnr = _coachPnrInput.value
        if (pnr.length == 10 && pnr.all { it.isDigit() }) {
            viewModelScope.launch { fetchCoachPnr(pnr) }
        }
    }

    private suspend fun fetchCoachPnr(pnr: String) {
        _coachPnrLoading.value = true
        withTimeoutOrNull(30_000L) {
            api.getPNRStatus(pnr)
                .onSuccess { _coachPnrResult.value = it.sanitized() }
                .onFailure { _coachPnrResult.value = null }
        } ?: run { _coachPnrResult.value = null }
        _coachPnrLoading.value = false
    }

    // ── Station search ────────────────────────────────────────────────────────

    fun onStationSelected(station: StationInfo) {
        searchJob?.cancel()
        _query.value = station.name
        _stationSuggestions.value = emptyList()
        _selectedStation.value = station
        _pnrResult.value = null
        _results.value = emptyList()
        _error.value = null
        _stationTrains.value = emptyList()

        viewModelScope.launch {
            _stationTrainsLoading.value = true
            try {
                withTimeoutOrNull(50_000L) {
                    val r = api.getTrainsAtStation(station.code)
                    val trains = r.getOrNull()
                    if (trains != null) {
                        val mapped = trains.map { t ->
                            val dep = t.departure.orEmpty().replace(".", ":").ifBlank { "Last" }
                            val arr = t.arrival.orEmpty().replace(".", ":").ifBlank { "First" }
                            LiveTrainEntry(
                                number    = t.number.orEmpty(),
                                name      = t.name.orEmpty(),
                                fromCode  = "",
                                fromName  = t.source.orEmpty(),
                                toCode    = "",
                                toName    = t.destination.orEmpty(),
                                arrival   = arr,
                                departure = dep,
                                platform  = t.platform.orEmpty().ifBlank { "–" },
                                delayMin  = t.delayMinutes
                            )
                        }
                        rawStationTrains = mapped
                        _stationTrains.value = mapped.withTranslatedNames()
                    } else {
                        _error.value = r.exceptionOrNull().toUserMessage("Could not load trains for ${station.name}.")
                    }
                } ?: run { _error.value = "Connection timed out. Please try again." }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "Could not load trains for ${station.name}."
            } finally {
                _stationTrainsLoading.value = false
            }
        }
    }

    fun onTrainNameSelected(train: TrainRef) {
        searchJob?.cancel()
        _query.value = train.number
        _stationSuggestions.value = emptyList()
        _trainNameSuggestions.value = emptyList()
        _selectedStation.value = null
        _stationTrains.value = emptyList()
        _pnrResult.value = null
        _error.value = null
        searchJob = viewModelScope.launch {
            try {
                _isLoading.value = true
                doSearch(train.number)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _error.value = "Something went wrong. Please try again."
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun clearStationSelection() {
        _selectedStation.value = null
        _stationTrains.value = emptyList()
        _stationSuggestions.value = emptyList()
        _trainNameSuggestions.value = emptyList()
        _query.value = ""
        _results.value = emptyList()
        _pnrResult.value = null
        _error.value = null
    }

    // ── Route detail ──────────────────────────────────────────────────────────

    fun onTrainCardTapped(train: Train) {
        _selectedTrain.value = train
        _isTrainSaved.value = repo.isTrainSaved(userId(), train.number)
        viewModelScope.launch { loadScheduleFor(train) }
    }

    fun toggleSaveTrain() {
        val train = _selectedTrain.value ?: return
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

    private suspend fun loadScheduleFor(train: Train) {
        _scheduleLoading.value = true
        try {
            withTimeoutOrNull(30_000L) {
                val r  = api.getSchedule(train.number)
                val ts = r.getOrNull()
                if (ts != null) {
                    rawSchedule = ts.route ?: emptyList()
                    val translated = rawSchedule.withTranslatedNames()
                    _schedule.value         = translated
                    _currentStopIndex.value = computeCurrentStop(translated)
                    _selectedTrain.value    = train
                } else {
                    _schedule.value = emptyList()
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            _schedule.value = emptyList()
        } finally {
            _scheduleLoading.value = false
        }
    }

    fun clearSelection() {
        _selectedTrain.value = null
        _schedule.value = emptyList()
        _currentStopIndex.value = 0
        _alertedStations.value = emptySet()
        _isTrainSaved.value = false
    }

    // ── Alert picker ──────────────────────────────────────────────────────────

    fun showAlertPicker(station: Station)  { _alertPickerStation.value = station }
    fun hideAlertPicker()                  { _alertPickerStation.value = null }

    fun cancelStationAlert(station: Station) {
        _alertedStations.value = _alertedStations.value - station.code
        cancelAlarmAndNotification(station)
        repo.deleteAlertByStation(userId(), station.code)
        _snackbarMessage.value = "Alert cancelled for ${station.name}"
    }

    fun setStationAlert(station: Station, minutesBefore: Int) {
        hideAlertPicker()
        _alertedStations.value = _alertedStations.value + station.code
        val arrivalTime = station.arrival.ifBlank { station.departure }
        scheduleAlarm(station, minutesBefore)
        repo.saveAlert(userId(), SavedStationAlert(
            stationCode   = station.code,
            stationName   = station.name,
            trainNumber   = _selectedTrain.value?.number ?: "",
            trainName     = _selectedTrain.value?.name ?: "",
            eta           = arrivalTime,
            minutesBefore = minutesBefore,
            savedAt       = System.currentTimeMillis()
        ))
        _snackbarMessage.value = "🔔 Alert set — $minutesBefore min before ${station.name}"
    }

    fun clearSnackbar() { _snackbarMessage.value = null }

    fun saveTicket() {
        val pnr = _pnrResult.value ?: return
        val uid = userId()
        if (!repo.isTicketSaved(uid, pnr.pnrNumber)) {
            repo.saveTicket(uid, SavedTicket(
                pnrNumber     = pnr.pnrNumber,
                trainNumber   = pnr.trainNumber,
                trainName     = pnr.trainName,
                from          = pnr.from,
                to            = pnr.to,
                currentStatus = pnr.currentStatus,
                coach         = pnr.coach,
                berth         = pnr.berth
            ))
            _isTicketSaved.value = true
            _snackbarMessage.value = "Ticket saved"
        } else {
            _snackbarMessage.value = "Already saved"
        }
    }

    // ── Alarm scheduling (crash-safe for API 31+) ─────────────────────────────

    private fun scheduleAlarm(station: Station, minutesBefore: Int) {
        val app: Application = getApplication()
        safeCreateChannel(app)
        try {
            RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play()
        } catch (_: Exception) {}

        val arrivalTime = station.arrival.ifBlank { station.departure }
        val triggerMs   = arrivalTimeToMillis(arrivalTime, minutesBefore)

        if (triggerMs > System.currentTimeMillis()) {
            val intent = Intent(app, StationAlertReceiver::class.java).apply {
                putExtra(StationAlertReceiver.EXTRA_STATION_NAME,   station.name)
                putExtra(StationAlertReceiver.EXTRA_TRAIN_NAME,     _selectedTrain.value?.name ?: "Your train")
                putExtra(StationAlertReceiver.EXTRA_MINUTES_BEFORE, minutesBefore)
                putExtra(StationAlertReceiver.EXTRA_ETA,            arrivalTime)
            }
            val pi = PendingIntent.getBroadcast(
                app, station.code.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val am = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            try {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                    else -> am.setExact(AlarmManager.RTC_WAKEUP, triggerMs, pi)
                }
            } catch (_: SecurityException) { am.set(AlarmManager.RTC_WAKEUP, triggerMs, pi) }
            catch (_: Exception) {}
        }
        postConfirmationNotification(app, station, minutesBefore, arrivalTime)
    }

    private fun cancelAlarmAndNotification(station: Station) {
        val app: Application = getApplication()
        try {
            val pi = PendingIntent.getBroadcast(app, station.code.hashCode(),
                Intent(app, StationAlertReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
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
                    nm.createNotificationChannel(NotificationChannel(
                        StationAlertReceiver.CHANNEL_ID, "Station Arrival Alerts", NotificationManager.IMPORTANCE_HIGH
                    ).apply { enableVibration(true); vibrationPattern = longArrayOf(0, 400, 200, 400) })
                }
            } catch (_: Exception) {}
        }
    }

    private fun postConfirmationNotification(app: Application, station: Station, minutesBefore: Int, eta: String) {
        try {
            val nm = NotificationManagerCompat.from(app)
            if (!nm.areNotificationsEnabled()) return
            nm.notify("confirm_${station.code}".hashCode(),
                NotificationCompat.Builder(app, StationAlertReceiver.CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Arrival Alert 🔔")
                    .setContentText("${station.name} is $minutesBefore min away. Train ${_selectedTrain.value?.number ?: ""} · ETA $eta")
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true)
                    .build())
        } catch (_: Exception) {}
    }

    private fun arrivalTimeToMillis(rawTime: String, minutesBefore: Int): Long {
        return try {
            val norm  = rawTime.replace(".", ":").replace(",", ":")
            val parts = norm.split(":").map { it.trim().toInt() }
            val cal   = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, parts[0])
                set(java.util.Calendar.MINUTE, parts.getOrElse(1) { 0 })
                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                if (timeInMillis < System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_YEAR, 1)
                add(java.util.Calendar.MINUTE, -minutesBefore)
            }
            cal.timeInMillis
        } catch (_: Exception) { System.currentTimeMillis() + 60_000L }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun computeCurrentStop(stations: List<Station>): Int {
        if (stations.isEmpty()) return 0
        val cal   = java.util.Calendar.getInstance()
        val nowMin = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        var best  = 0
        for (i in stations.indices) {
            val dep = parseMinutes(stations[i].departure)
            if (dep == Int.MAX_VALUE) continue
            if (dep <= nowMin) best = i else break
        }
        return best
    }

    private fun parseMinutes(timeStr: String): Int {
        if (timeStr.isBlank() || timeStr == "First" || timeStr == "Last") return Int.MAX_VALUE
        return try {
            val parts = timeStr.replace(".", ":").split(":")
            parts[0].trim().toInt() * 60 + parts[1].trim().toInt()
        } catch (_: Exception) { Int.MAX_VALUE }
    }

    // ── Home tab & between-station functions ──────────────────────────────────

    fun setHomeTab(tab: HomeTab) { _homeTab.value = tab }

    fun onFromQueryChange(q: String) {
        _fromQuery.value = q
        _fromStation.value = null
        if (q.length < 2) { _fromSuggestions.value = emptyList(); return }
        val lq = q.lowercase()
        _fromSuggestions.value = allStationsForSearch.filter { s ->
            s.name.lowercase().contains(lq) || s.city.lowercase().contains(lq) || s.code.lowercase().startsWith(lq)
        }.take(5)
        fromSearchJob?.cancel()
        fromSearchJob = viewModelScope.launch {
            delay(300)
            api.autocompleteStation(q).onSuccess { list ->
                if (list.isNotEmpty()) _fromSuggestions.value = list.map { r ->
                    val local = allStationsForSearch.firstOrNull { it.code.equals(r.code, ignoreCase = true) }
                    StationInfo(r.code.orEmpty(), r.name.orEmpty(), local?.city ?: "", local?.lat ?: 0.0, local?.lng ?: 0.0)
                }.take(5)
            }
        }
    }

    fun onToQueryChange(q: String) {
        _toQuery.value = q
        _toStation.value = null
        if (q.length < 2) { _toSuggestions.value = emptyList(); return }
        val lq = q.lowercase()
        _toSuggestions.value = allStationsForSearch.filter { s ->
            s.name.lowercase().contains(lq) || s.city.lowercase().contains(lq) || s.code.lowercase().startsWith(lq)
        }.take(5)
        toSearchJob?.cancel()
        toSearchJob = viewModelScope.launch {
            delay(300)
            api.autocompleteStation(q).onSuccess { list ->
                if (list.isNotEmpty()) _toSuggestions.value = list.map { r ->
                    val local = allStationsForSearch.firstOrNull { it.code.equals(r.code, ignoreCase = true) }
                    StationInfo(r.code.orEmpty(), r.name.orEmpty(), local?.city ?: "", local?.lat ?: 0.0, local?.lng ?: 0.0)
                }.take(5)
            }
        }
    }

    fun onFromStationSelected(station: StationInfo) {
        _fromStation.value = station
        _fromQuery.value   = station.name
        _fromSuggestions.value = emptyList()
    }

    fun onToStationSelected(station: StationInfo) {
        _toStation.value = station
        _toQuery.value   = station.name
        _toSuggestions.value = emptyList()
    }

    fun swapStations() {
        val tmpStation = _fromStation.value; val tmpQuery = _fromQuery.value
        _fromStation.value = _toStation.value; _fromQuery.value = _toQuery.value
        _toStation.value   = tmpStation;       _toQuery.value   = tmpQuery
    }

    private fun resolveStation(query: String): StationInfo? {
        val q = query.trim()
        if (q.isEmpty()) return null
        return allStationsForSearch.firstOrNull { it.code.equals(q, ignoreCase = true) }
            ?: allStationsForSearch.firstOrNull { it.name.equals(q, ignoreCase = true) }
            ?: allStationsForSearch.firstOrNull { it.name.lowercase().startsWith(q.lowercase()) }
            ?: allStationsForSearch.firstOrNull { it.name.lowercase().contains(q.lowercase()) }
    }

    fun searchBetween() {
        val from = _fromStation.value
            ?: _fromSuggestions.value.firstOrNull()
            ?: resolveStation(_fromQuery.value)
            ?: run { _betweenError.value = "Station not found: \"${_fromQuery.value}\""; return }
        val to   = _toStation.value
            ?: _toSuggestions.value.firstOrNull()
            ?: resolveStation(_toQuery.value)
            ?: run { _betweenError.value = "Station not found: \"${_toQuery.value}\""; return }
        // Confirm resolved stations into state so the results header shows correct names
        _fromStation.value = from; _fromQuery.value = from.name
        _toStation.value   = to;   _toQuery.value   = to.name
        _fromSuggestions.value = emptyList(); _toSuggestions.value = emptyList()
        viewModelScope.launch {
            _betweenLoading.value = true
            _betweenError.value   = null
            try {
                withTimeoutOrNull(30_000L) {
                    val result = api.getBetweenTrains(from.code, to.code)
                    val trains = result.getOrNull()
                    if (trains != null) {
                        rawBetweenResults = trains
                        _betweenResults.value = trains.withTranslatedNames()
                        if (trains.isEmpty()) _betweenError.value = "No trains found between ${from.name} and ${to.name}"
                    } else {
                        _betweenError.value = result.exceptionOrNull().toUserMessage("Could not load trains")
                    }
                } ?: run { _betweenError.value = "Connection timed out. Please try again." }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _betweenError.value = "Could not load trains. Please try again."
            } finally {
                _betweenLoading.value = false
            }
        }
    }

    fun clearBetweenResults() {
        _betweenResults.value = emptyList()
        _betweenError.value   = null
        _betweenLoading.value = false
    }

    fun onBetweenTrainTapped(train: BetweenTrain) {
        onTrainCardTapped(com.yatrain.app.models.Train(
            number          = train.number,
            name            = train.name,
            source          = train.source,
            sourceCode      = train.sourceCode,
            destination     = train.destination,
            destinationCode = train.destinationCode,
            departureTime   = train.departureTime,
            arrivalTime     = train.arrivalTime,
            duration        = train.duration
        ))
    }
}
