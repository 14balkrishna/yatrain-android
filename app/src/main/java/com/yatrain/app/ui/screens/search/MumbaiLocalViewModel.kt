package com.yatrain.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yatrain.app.i18n.MlKitTranslator
import com.yatrain.app.services.local.RailRadarBoard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

// Typed board subtitle — rendered by the UI with LocalStrings for i18n
sealed class MlBoardLabel {
    object PickStation : MlBoardLabel()
    data class Live(val stationName: String, val hhmm: String) : MlBoardLabel()
    data class Route(val fromName: String, val toName: String) : MlBoardLabel()
    data class Stale(val stationName: String) : MlBoardLabel()
    data class LoadError(val stationName: String) : MlBoardLabel()
}

class MumbaiLocalViewModel : ViewModel() {

    // ── Station selection ─────────────────────────────────────────────────────
    private val _fromQuery = MutableStateFlow("")
    val fromQuery: StateFlow<String> = _fromQuery.asStateFlow()

    private val _toQuery = MutableStateFlow("")
    val toQuery: StateFlow<String> = _toQuery.asStateFlow()

    private val _fromStation = MutableStateFlow<MlStation?>(null)
    val fromStation: StateFlow<MlStation?> = _fromStation.asStateFlow()

    private val _toStation = MutableStateFlow<MlStation?>(null)
    val toStation: StateFlow<MlStation?> = _toStation.asStateFlow()

    // ── Suggestions ───────────────────────────────────────────────────────────
    private val _fromSuggestions = MutableStateFlow<List<MlStation>>(emptyList())
    val fromSuggestions: StateFlow<List<MlStation>> = _fromSuggestions.asStateFlow()

    private val _toSuggestions = MutableStateFlow<List<MlStation>>(emptyList())
    val toSuggestions: StateFlow<List<MlStation>> = _toSuggestions.asStateFlow()

    // ── Departure board ───────────────────────────────────────────────────────
    private val _departures = MutableStateFlow<List<MlDeparture>>(emptyList())
    val departures: StateFlow<List<MlDeparture>> = _departures.asStateFlow()

    // ── Route planning (populated when both From + To are set) ────────────────
    private val _routeOptions = MutableStateFlow<List<MlRouteOption>>(emptyList())
    val routeOptions: StateFlow<List<MlRouteOption>> = _routeOptions.asStateFlow()

    private val _selectedRoute = MutableStateFlow<MlRouteOption?>(null)
    val selectedRoute: StateFlow<MlRouteOption?> = _selectedRoute.asStateFlow()

    fun selectRoute(route: MlRouteOption) { _selectedRoute.value = route }
    fun clearSelectedRoute()              { _selectedRoute.value = null  }

    // ── Live-train loading state ──────────────────────────────────────────────
    private val _isLoadingLive = MutableStateFlow(false)
    val isLoadingLive: StateFlow<Boolean> = _isLoadingLive.asStateFlow()

    // true while waiting for location permission grant / fix
    private val _awaitingLocation = MutableStateFlow(false)
    val awaitingLocation: StateFlow<Boolean> = _awaitingLocation.asStateFlow()

    private val _boardLabel = MutableStateFlow<MlBoardLabel>(MlBoardLabel.PickStation)
    val boardLabel: StateFlow<MlBoardLabel> = _boardLabel.asStateFlow()

    // Why the RailRadar board couldn't be loaded (null = fine)
    private val _boardError = MutableStateFlow<String?>(null)
    val boardError: StateFlow<String?> = _boardError.asStateFlow()
    private var boardJob: Job? = null
    private var boardStationCode: String? = null

    // ── Detail sheet selection ────────────────────────────────────────────────
    private val _selectedDeparture = MutableStateFlow<MlDeparture?>(null)
    val selectedDeparture: StateFlow<MlDeparture?> = _selectedDeparture.asStateFlow()

    fun selectDeparture(dep: MlDeparture) { _selectedDeparture.value = dep  }
    fun clearSelectedDeparture()          { _selectedDeparture.value = null }

    // ── Raw data for retranslation on language change ─────────────────────────
    private var rawDepartures: List<MlDeparture> = emptyList()
    private var rawRouteOptions: List<MlRouteOption> = emptyList()

    init {
        viewModelScope.launch {
            var prevTarget: String? = null
            MlKitTranslator.targetLangCode.collect { target ->
                if (prevTarget != null && target == null) retranslateAll()
                prevTarget = target
            }
        }
    }

    // ── From-field typing ────────────────────────────────────────────────────
    fun onFromQueryChange(q: String) {
        _fromQuery.value = q
        if (q.isNotBlank()) _fromStation.value = null
        _fromSuggestions.value = if (q.isBlank()) emptyList() else searchMlStations(q)
        refreshBoard()
    }

    fun onFromStationSelected(station: MlStation) {
        _fromStation.value = station
        _fromQuery.value   = station.name
        _fromSuggestions.value = emptyList()
        refreshBoard()
    }

    // ── To-field typing ──────────────────────────────────────────────────────
    fun onToQueryChange(q: String) {
        _toQuery.value = q
        _toStation.value = null
        _toSuggestions.value = searchMlStations(q)
        if (q.isBlank()) {
            _toSuggestions.value = emptyList()
            refreshBoard()
        }
    }

    fun onToStationSelected(station: MlStation) {
        _toStation.value = station
        _toQuery.value   = station.name
        _toSuggestions.value = emptyList()
        refreshBoard()
    }

    fun swapStations() {
        val f = _fromStation.value
        val t = _toStation.value
        _fromStation.value = t
        _toStation.value   = f
        _fromQuery.value   = t?.name ?: ""
        _toQuery.value     = f?.name ?: ""
        refreshBoard()
    }

    fun clearToStation() {
        _toStation.value = null
        _toQuery.value   = ""
        _toSuggestions.value = emptyList()
        _routeOptions.value  = emptyList()
        rawRouteOptions      = emptyList()
        refreshBoard()
    }

    // ── Live Trains button ────────────────────────────────────────────────────

    fun startLiveTrains() {
        _awaitingLocation.value = true
        _isLoadingLive.value    = true
    }

    fun stopAwaitingLocation() {
        _awaitingLocation.value = false
        _isLoadingLive.value    = false
    }

    fun onLocationResult(lat: Double, lng: Double) {
        val nearest = nearestMlStation(lat, lng) ?: return
        _fromStation.value = nearest
        _fromSuggestions.value = emptyList()
        _awaitingLocation.value = false
        refreshBoard(isLive = true)
    }

    // ── Board calculation ─────────────────────────────────────────────────────

    private fun refreshBoard(isLive: Boolean = false) {
        val from = _fromStation.value ?: return
        val to   = _toStation.value
        viewModelScope.launch {
            _isLoadingLive.value = isLive
            if (isLive) delay(600)
            val nowMins = currentDayMinutes()

            if (to != null) {
                val rawRoutes = findRoutes(from, to, nowMins)
                rawRouteOptions = rawRoutes
                _routeOptions.value = rawRoutes.withTranslatedRouteNames()
                _departures.value   = emptyList()
                _boardLabel.value   = MlBoardLabel.Route(from.name, to.name)
            } else {
                _routeOptions.value = emptyList()
                loadBoard(from)
                return@launch
            }
            _isLoadingLive.value = false
        }
    }

    private fun loadBoard(from: MlStation) {
        boardJob?.cancel()
        if (boardStationCode != from.code) {
            rawDepartures = emptyList()
            _departures.value = emptyList()
            _boardError.value = null
        }
        boardStationCode = from.code
        boardJob = viewModelScope.launch {
            // Seed with offline timetable immediately — fast/slow trains are always correct here
            if (_departures.value.isEmpty()) {
                val gen = generateDepartures(from.code, null, currentDayMinutes(), maxResults = 14)
                if (gen.isNotEmpty()) {
                    rawDepartures = gen
                    _departures.value = gen.withTranslatedNames()
                    _boardLabel.value = MlBoardLabel.Stale(from.name)
                }
            }
            _isLoadingLive.value = _departures.value.isEmpty()
            try {
                val rawDeps = RailRadarBoard.fetch(from.code, from.line).take(14)
                rawDepartures = rawDeps
                _departures.value = rawDeps.withTranslatedNames()
                _boardError.value = null
                val t = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Kolkata"))
                _boardLabel.value = MlBoardLabel.Live(from.name, "%02d:%02d".format(t.hour, t.minute))
            } catch (e: RailRadarBoard.BoardException) {
                _boardError.value = e.message
                _boardLabel.value = if (_departures.value.isEmpty())
                    MlBoardLabel.LoadError(from.name) else MlBoardLabel.Stale(from.name)
            } finally {
                _isLoadingLive.value = false
            }
        }
    }

    fun refreshIfNeeded() {
        if (_fromStation.value != null) refreshBoard()
    }

    private suspend fun retranslateAll() {
        if (rawDepartures.isNotEmpty()) _departures.value = rawDepartures.withTranslatedNames()
        if (rawRouteOptions.isNotEmpty()) _routeOptions.value = rawRouteOptions.withTranslatedRouteNames()
    }
}

// ── ML Kit translation helpers (kept here to avoid circular package dependency) ──

private suspend fun List<MlDeparture>.withTranslatedNames(): List<MlDeparture> {
    if (MlKitTranslator.isEnglish) return this
    return try {
        coroutineScope {
            map { dep ->
                async { dep.copy(destination = MlKitTranslator.translate(dep.destination)) }
            }.awaitAll()
        }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { this }
}

private suspend fun List<MlRouteOption>.withTranslatedRouteNames(): List<MlRouteOption> {
    if (MlKitTranslator.isEnglish) return this
    return try {
        coroutineScope {
            map { route ->
                async {
                    // Collect all unique names and translate in one pass
                    val names = linkedSetOf(route.from.name, route.to.name)
                    route.segments.forEach { seg ->
                        when (seg) {
                            is MlRouteSegment.Train -> { names.add(seg.leg.fromName); names.add(seg.leg.toName) }
                            is MlRouteSegment.Walk  -> { names.add(seg.info.fromName); names.add(seg.info.toName) }
                        }
                    }
                    val tx = names.associateWith { MlKitTranslator.translate(it) }
                    route.copy(
                        from = route.from.copy(name = tx[route.from.name] ?: route.from.name),
                        to   = route.to.copy(name   = tx[route.to.name]   ?: route.to.name),
                        segments = route.segments.map { seg ->
                            when (seg) {
                                is MlRouteSegment.Train -> MlRouteSegment.Train(seg.leg.copy(
                                    fromName = tx[seg.leg.fromName] ?: seg.leg.fromName,
                                    toName   = tx[seg.leg.toName]   ?: seg.leg.toName
                                ))
                                is MlRouteSegment.Walk -> MlRouteSegment.Walk(seg.info.copy(
                                    fromName = tx[seg.info.fromName] ?: seg.info.fromName,
                                    toName   = tx[seg.info.toName]   ?: seg.info.toName
                                ))
                            }
                        }
                    )
                }
            }.awaitAll()
        }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { this }
}
