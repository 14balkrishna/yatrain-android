package com.yatrain.app.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yatrain.app.i18n.MlKitTranslator
import com.yatrain.app.services.local.RailRadarBoard
import com.yatrain.app.services.local.MumbaiLocalNetwork
import com.yatrain.app.services.local.MumbaiTimetable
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
    /** Real timetable rebuilt from between-stations lookups (no live data). */
    data class Timetable(val stationName: String) : MlBoardLabel()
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
        fromIsAuto = false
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

    /** [refined]: a fresh fix after the cached one, which must not undo a station picked meanwhile. */
    fun onLocationResult(lat: Double, lng: Double, refined: Boolean = false) {
        CommuterLocation.fix.value = lat to lng
        val nearest = nearestMlStation(lat, lng) ?: return
        if (refined && (!fromIsAuto || _fromStation.value?.code == nearest.code)) return
        fromIsAuto = true
        _fromStation.value = nearest
        _fromQuery.value = nearest.name          // FROM shows the detected station (as iOS)
        _fromSuggestions.value = emptyList()
        _awaitingLocation.value = false
        refreshBoard(isLive = true)
    }

    /** Learns your routine: the usual trip in one tap. */
    /** A usual trip from My Trains: its route on the board. */
    fun useTrip(f: MlStation, t: MlStation) {
        _myTrainsOnly.value = false
        fromIsAuto = false
        _fromStation.value = f; _fromQuery.value = f.name
        _toStation.value = t; _toQuery.value = t.name
        _fromSuggestions.value = emptyList(); _toSuggestions.value = emptyList()
        refreshBoard()
    }

    // ── Board calculation ─────────────────────────────────────────────────────

    private fun refreshBoard(isLive: Boolean = false) {
        val from = _fromStation.value ?: return
        // Learns your routine: the trip is noted (on the phone only).
        _toStation.value?.let { com.yatrain.app.services.local.CommuteRoutine.record(from, it) }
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
                loadBetween(from, to)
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
        // The whole service day from the bundled timetable (any day), with the live board laid over today.
        if (com.yatrain.app.services.local.RailRadarCodes.forAppStation[from.code] != null) {
            val day = serviceDate(); val today = day == MumbaiTimetable.todayServiceDate()
            boardJob = viewModelScope.launch {
                val tt = timetableDay(from, day)
                if (tt == null) { legacyBoard(from); return@launch }
                rawDepartures = tt
                _departures.value = tt.withTranslatedNames()
                _boardError.value = null
                _boardLabel.value = MlBoardLabel.Timetable(from.name)
                _isLoadingLive.value = false
                if (!today) return@launch
                val live = try { RailRadarBoard.fetch(from.code, from.line) } catch (_: RailRadarBoard.BoardException) { return@launch }
                val merged = mergeLive(tt, live)
                rawDepartures = merged
                _departures.value = merged.withTranslatedNames()
                val t = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Kolkata"))
                _boardLabel.value = MlBoardLabel.Live(from.name, "%02d:%02d".format(t.hour, t.minute))
            }
            return
        }
        boardJob = viewModelScope.launch { legacyBoard(from) }
    }

    /** Every local leaving [from] on service day [day], from the bundled timetable; null if it has none. */
    private suspend fun timetableDay(from: MlStation, day: java.time.LocalDate): List<MlDeparture>? {
        val codes = com.yatrain.app.services.local.RailRadarCodes.forAppStation[from.code] ?: return null
        val deps = MumbaiTimetable.departures(codes, day) ?: return null
        val fast = Regex("\\bFAST\\b", RegexOption.IGNORE_CASE); val slow = Regex("\\bSLOW\\b", RegexOption.IGNORE_CASE)
        val ac = Regex("\\bAC\\b", RegexOption.IGNORE_CASE)
        val names = MumbaiTimetable.bookNow()?.names.orEmpty()
        return deps.map { d ->
            val t = d.train
            MlDeparture(
                destination = com.yatrain.app.services.local.RailRadarCodes.nameOf(t.dst).takeIf { it != t.dst } ?: names[t.dst] ?: t.dst,
                destinationCode = t.dst, departureMins = d.stop.dep % 1440, platform = 0, line = from.line,
                trainNumber = t.number, trainName = t.name.ifBlank { null }, expectedAtMs = d.atMs, scheduledAtMs = d.atMs,
                isFast = when { fast.containsMatchIn(t.name) -> true; slow.containsMatchIn(t.name) -> false
                    else -> MumbaiTimetable.isFast(t.number) },
                isAc = ac.containsMatchIn(t.name))
        }
    }

    /**
     * Today's timetable with the live board laid over it: live platform, delay and expected time where the
     * train is on the board. A train due in the next 2 h but missing from a board that looks complete isn't
     * running today (Sunday timetable, mega block, cancelled), as iOS.
     */
    private fun mergeLive(tt: List<MlDeparture>, live: List<MlDeparture>): List<MlDeparture> {
        val liveBy = live.filter { it.trainNumber != null }.associateBy { it.trainNumber!! }
        val now = System.currentTimeMillis()
        val due = tt.filter { d -> d.expectedAtMs?.let { (it - now) / 60_000 in 0..114 } == true }.mapNotNull { it.trainNumber }.toSet()
        val complete = due.isNotEmpty() && due.count { it in liveBy } * 2 >= due.size
        val known = tt.mapNotNull { it.trainNumber }.toSet()
        val out = tt.mapNotNull { d ->
            val lv = d.trainNumber?.let { liveBy[it] }
            when {
                lv != null -> lv.copy(departureMins = d.departureMins, isFast = lv.isFast ?: d.isFast, isAc = lv.isAc || d.isAc,
                    expectedAtMs = lv.expectedAtMs ?: d.expectedAtMs, scheduledAtMs = d.scheduledAtMs)
                complete && d.trainNumber in due -> null
                else -> d
            }
        }
        // In timetable order (the time each card shows); a late train stays with the coming ones until it leaves.
        val day = MumbaiTimetable.todayServiceDate()
        val extra = live.filter { it.trainNumber !in known }.map { it.copy(scheduledAtMs = MumbaiTimetable.atMs(day, it.departureMins)) }
        return (out + extra).sortedWith(compareBy({ it.scheduledAtMs ?: it.expectedAtMs ?: Long.MAX_VALUE }, { it.trainNumber }))
    }

    /** The board without a bundled timetable: the live board, else the backup and generated ones. */
    private suspend fun legacyBoard(from: MlStation) {
        // A picked (future) time: the timetable for then — the live board only covers the next 2 h.
        _pickedTime.value?.let { ms ->
            val gen = generateDepartures(from.code, null, minsOf(ms), maxResults = 200)
            rawDepartures = gen
            _departures.value = gen.withTranslatedNames()
            _boardLabel.value = MlBoardLabel.Stale(from.name)
            _isLoadingLive.value = false
            return
        }
        run {
            // Seed with offline timetable immediately — fast/slow trains are always correct here
            if (_departures.value.isEmpty()) {
                val gen = generateDepartures(from.code, null, currentDayMinutes(), maxResults = 200)
                if (gen.isNotEmpty()) {
                    rawDepartures = gen
                    _departures.value = gen.withTranslatedNames()
                    _boardLabel.value = MlBoardLabel.Stale(from.name)
                }
            }
            _isLoadingLive.value = _departures.value.isEmpty()
            try {
                val rawDeps = RailRadarBoard.fetch(from.code, from.line)
                rawDepartures = rawDeps
                _departures.value = rawDeps.withTranslatedNames()
                _boardError.value = null
                val t = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Kolkata"))
                _boardLabel.value = MlBoardLabel.Live(from.name, "%02d:%02d".format(t.hour, t.minute))
            } catch (e: RailRadarBoard.BoardException) {
                // RailRadar unavailable (e.g. monthly quota used up): the real timetable from
                // between-stations lookups, as iOS does, before falling back to the generated one.
                val tt = timetableBoard(from)
                if (tt.isNotEmpty()) {
                    rawDepartures = tt
                    _departures.value = tt.withTranslatedNames()
                    _boardError.value = null
                    _boardLabel.value = MlBoardLabel.Timetable(from.name)
                } else {
                    _boardError.value = e.message
                    _boardLabel.value = if (_departures.value.isEmpty())
                        MlBoardLabel.LoadError(from.name) else MlBoardLabel.Stale(from.name)
                }
            } finally {
                _isLoadingLive.value = false
            }
        }
    }

    /** Locals leaving [from] in the next 3 hours, from the backup feed's between-stations answers. */
    private suspend fun timetableBoard(from: MlStation): List<MlDeparture> {
        val codes = com.yatrain.app.services.local.RailRadarCodes.forAppStation[from.code] ?: return emptyList()
        val ist = java.time.ZoneId.of("Asia/Kolkata")
        val now = java.time.ZonedDateTime.now(ist)
        val nowMins = now.hour * 60 + now.minute
        val fast = Regex("\\bFAST\\b", RegexOption.IGNORE_CASE); val slow = Regex("\\bSLOW\\b", RegexOption.IGNORE_CASE)
        val ac = Regex("\\bAC\\b", RegexOption.IGNORE_CASE)
        return codes.flatMap { code ->
            val probes = com.yatrain.app.services.local.MumbaiLocalNetwork.boardProbeCodes(code)
            if (probes.isEmpty()) emptyList() else api.stationBoardViaBetween(code, probes)
        }.distinctBy { it.number }.mapNotNull { b ->
            val n = b.number.trim()
            if (n.length != 5 || !n.startsWith("9") || !n.all(Char::isDigit)) return@mapNotNull null   // suburban EMUs only
            if (b.destinationCode.uppercase() in codes) return@mapNotNull null                          // ends here
            val dep = hhmm(b.departureTime) ?: return@mapNotNull null
            val ahead = (dep - nowMins + 1440) % 1440
            if (ahead > 180 || !com.yatrain.app.services.runsNext(b.runsOn, b.departureTime)) return@mapNotNull null
            MlDeparture(
                destination = com.yatrain.app.services.local.RailRadarCodes.nameOf(b.destinationCode)
                    .takeIf { it != b.destinationCode } ?: b.destination,
                destinationCode = b.destinationCode,
                departureMins = dep, platform = 0, line = from.line,
                trainNumber = n, trainName = b.name.ifBlank { null },
                expectedAtMs = now.plusMinutes(ahead.toLong()).withSecond(0).withNano(0).toInstant().toEpochMilli(),
                isFast = when { fast.containsMatchIn(b.name) -> true; slow.containsMatchIn(b.name) -> false; else -> null },
                isAc = ac.containsMatchIn(b.name)
            )
        }.sortedBy { it.expectedAtMs }
    }

    // ══ iOS parity: find trains between stations, time chip, sort, fast/slow, list view, refresh ══

    /** From follows the commuter's location until they pick a station themselves. */
    var fromIsAuto = false
        private set

    private val api = com.yatrain.app.services.TrainAPIService()
    private val _betweenAll = MutableStateFlow<List<LocalTrainRow>>(emptyList())
    private val _betweenRows = MutableStateFlow<List<LocalTrainRow>>(emptyList())
    /** Route mode: every local between FROM and TO in the window (after sort + filter). */
    val betweenRows: StateFlow<List<LocalTrainRow>> = _betweenRows.asStateFlow()
    private val _betweenLoading = MutableStateFlow(false)
    val betweenLoading: StateFlow<Boolean> = _betweenLoading.asStateFlow()
    private val _sort = MutableStateFlow(BwSort.NEXT)
    val sort: StateFlow<BwSort> = _sort.asStateFlow()
    private val _speed = MutableStateFlow(BwSpeed.ALL)
    val speed: StateFlow<BwSpeed> = _speed.asStateFlow()
    /** Fast/slow kinds present in the current results (filter chips shown only for these). */
    private val _speedsPresent = MutableStateFlow<Set<BwSpeed>>(emptySet())
    val speedsPresent: StateFlow<Set<BwSpeed>> = _speedsPresent.asStateFlow()
    /** AC-only filter toggle — independent of speed filter. */
    private val _acOnly = MutableStateFlow(false)
    val acOnly: StateFlow<Boolean> = _acOnly.asStateFlow()
    /** True when at least one AC train is in the current result set. */
    private val _acPresent = MutableStateFlow(false)
    val acPresent: StateFlow<Boolean> = _acPresent.asStateFlow()
    /** Departure time chosen by the user (epoch ms); null = now. */
    private val _pickedTime = MutableStateFlow<Long?>(null)
    val pickedTime: StateFlow<Long?> = _pickedTime.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private var betweenJob: Job? = null

    fun setSort(v: BwSort)   { _sort.value = v; regroup() }
    fun setSpeed(v: BwSpeed) { _speed.value = v; regroup(); refreshBoardForSpeed() }
    fun setAcOnly(v: Boolean) { _acOnly.value = v; regroup() }
    /** "Next" filter: only trains leaving within [NEXT_MINS]. */
    private val _nextOnly = MutableStateFlow(false)
    val nextOnly: StateFlow<Boolean> = _nextOnly.asStateFlow()
    fun setNextOnly(v: Boolean) { _nextOnly.value = v; regroup() }
    /** "My Trains": only the trains saved with ♡ (kept across stations). */
    private val _myTrainsOnly = MutableStateFlow(false)
    val myTrainsOnly: StateFlow<Boolean> = _myTrainsOnly.asStateFlow()
    fun setMyTrainsOnly(v: Boolean) { _myTrainsOnly.value = v; regroup() }
    init {
        // Hearting or un-hearting a train updates the My Trains list straight away.
        // (Here, after _myTrainsOnly, so it exists when the first value arrives.)
        viewModelScope.launch {
            com.yatrain.app.services.favourites.TrainFavouritesStore.favourites.collect { if (_myTrainsOnly.value) regroup() }
        }
    }
    companion object { const val NEXT_MINS = 30 }
    private fun refreshBoardForSpeed() { /* station board filters in the UI */ }

    // ── Day and time (as iOS): a service day runs 3 AM to 3 AM, up to a week ahead ──
    /** Bumped on every new day or time, so the list folds its earlier trains and goes back to the top. */
    private val _jumpToken = MutableStateFlow(0)
    val jumpToken: StateFlow<Int> = _jumpToken.asStateFlow()
    /** The service day on show. */
    fun serviceDate(): java.time.LocalDate =
        _pickedTime.value?.let { MumbaiTimetable.serviceDateOf(it) } ?: MumbaiTimetable.todayServiceDate()
    /** Days after today's service day (0 = today). */
    fun dayOffset(): Int =
        java.time.temporal.ChronoUnit.DAYS.between(MumbaiTimetable.todayServiceDate(), serviceDate()).toInt()
    /** Where the list opens: the picked time, else now. */
    fun anchorMs(): Long = _pickedTime.value ?: System.currentTimeMillis()

    /** A day and time to show (null = now). Now, give or take 2 minutes, is "now". */
    fun setTime(ms: Long?) {
        _pickedTime.value = ms?.takeUnless {
            MumbaiTimetable.serviceDateOf(it) == MumbaiTimetable.todayServiceDate() &&
                kotlin.math.abs(it - System.currentTimeMillis()) < 120_000
        }
        _jumpToken.value++
        val f = _fromStation.value; val t = _toStation.value
        if (f != null && t != null) loadBetween(f, t) else refreshBoard()
    }

    /** The next service day, from its first train. */
    fun showNextDay() {
        val d = serviceDate().plusDays(1)
        setTime(d.atStartOfDay(MumbaiTimetable.IST).plusMinutes(MumbaiTimetable.DAY_START_MINS.toLong()).toInstant().toEpochMilli())
    }

    /** Refresh button: every tap re-reads location (when automatic), the clock and the server. */
    fun refreshNow(needLocation: () -> Unit) {
        _refreshing.value = true
        if (fromIsAuto || _fromStation.value == null) { needLocation(); _refreshing.value = false; return }
        val f = _fromStation.value!!; val t = _toStation.value
        if (t != null) loadBetween(f, t) else refreshBoard(isLive = true)
        viewModelScope.launch { delay(1200); _refreshing.value = false }
    }

    private fun minsOf(ms: Long): Int {
        val z = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.of("Asia/Kolkata"))
        return z.hour * 60 + z.minute
    }

    fun loadBetween(from: MlStation, to: MlStation) {
        betweenJob?.cancel()
        betweenJob = viewModelScope.launch {
            _betweenLoading.value = true
            _betweenAll.value = emptyList(); regroup()
            // As on iOS: plan the journey over the line network. When it needs a change (Dadar → Vashi:
            // Central to Kurla, then Harbour), list the trains for the first leg only, on that leg's line.
            val leg = run {
                val a = netStationFor(from) ?: return@run null; val b = netStationFor(to) ?: return@run null
                MumbaiLocalNetwork.plan(a.id, b.id).firstOrNull()?.takeIf { it.size > 1 }?.first()
                    ?.takeIf { it.fromCode != null && it.toCode != null }
            }
            val changeAt = leg?.to?.name
            val fc = leg?.fromCode ?: com.yatrain.app.services.local.RailRadarCodes.forAppStation[from.code]?.firstOrNull() ?: from.code
            val tc = leg?.toCode ?: com.yatrain.app.services.local.RailRadarCodes.forAppStation[to.code]?.firstOrNull() ?: to.code
            val rrFrom = leg?.let { listOf(fc) } ?: com.yatrain.app.services.local.RailRadarCodes.forAppStation[from.code] ?: listOf(from.code)
            val rrTo   = leg?.let { listOf(tc) } ?: com.yatrain.app.services.local.RailRadarCodes.forAppStation[to.code] ?: listOf(to.code)
            // The whole day from the bundled timetable (any day). Without it, RailRadar's between-stations
            // timetable (boarding-station exact), and IRCTC only as a last fallback.
            val day = serviceDate(); val today = day == MumbaiTimetable.todayServiceDate()
            val liveD = async { if (!today) emptyList() else runCatching { RailRadarBoard.fetch(from.code, from.line) }.getOrDefault(emptyList()) }
            val trains = MumbaiTimetable.between(rrFrom, rrTo).ifEmpty {
                runCatching { RailRadarBoard.between(rrFrom, rrTo) }.getOrDefault(emptyList())
                    .ifEmpty { api.getBetweenTrains(fc, tc).getOrNull().orEmpty() }
            }
            val board = liveD.await()
            val liveBy = board.filter { it.trainNumber != null }.associateBy { it.trainNumber!! }
            val now = System.currentTimeMillis()
            val anchor = anchorMs()
            val todayDate = java.time.LocalDate.now(MumbaiTimetable.IST)
            val dayIdx = day.dayOfWeek.value - 1                                  // Mon=0
            fun atOf(dep: Int) = MumbaiTimetable.atMs(day, dep)
            fun nowAhead(dep: Int) = Math.floorDiv(atOf(dep) - now, 60_000L).toInt()
            val labels = listOf("M", "T", "W", "Th", "F", "Sa", "Su")
            // The service lists every train reaching the destination, boarding anywhere (Borivali → Vashi
            // returns CSMT/Thane/Panvel trains). Keep only trains that board at FROM and alight at TO.
            val fromCodes = (leg?.from?.codes?.values?.toList()
                ?: (com.yatrain.app.services.local.RailRadarCodes.forAppStation[from.code].orEmpty() + from.code)).map { it.uppercase() }.toSet()
            val toCodes   = (leg?.to?.codes?.values?.toList()
                ?: (com.yatrain.app.services.local.RailRadarCodes.forAppStation[to.code].orEmpty() + to.code)).map { it.uppercase() }.toSet()
            // Harbour, Trans-Harbour and Vasai–Diva run no fast service: unknown speeds there are slow.
            val slowOnly = leg?.line?.let { it in SlowNetLines } ?: run {
                val a = netStationFor(from); val b = netStationFor(to)
                val common = if (a != null && b != null) a.lines.intersect(b.lines.toSet()) else emptySet()
                common.isNotEmpty() && common.all { it in SlowNetLines }
            }
            // Running today? The live board lists every train in the next 2 h; a timetable train due in that
            // window but missing from it isn't running (Sunday timetable, mega block, cancelled). As iOS.
            // Only when the board looks complete (most trains due here are on it), so a failed half of
            // Dadar's two boards (DR / DDR) never hides a whole line.
            val due = if (!today) emptySet() else trains.filter { t -> (t.sourceCode.isBlank() || t.sourceCode.uppercase() in fromCodes) &&
                hhmm(t.departureTime)?.let { d -> nowAhead(d) in 0..114 } == true }.map { it.number }.toSet()
            val onBoard = if (due.isNotEmpty() && due.count { it in liveBy } * 2 >= due.size) liveBy.keys else null
            val rows = trains.mapNotNull { t ->
                if (!(t.number.length == 5 && t.number.startsWith("9"))) return@mapNotNull null      // locals only
                if (t.sourceCode.isNotBlank() && t.sourceCode.uppercase() !in fromCodes) return@mapNotNull null
                if (t.destinationCode.isNotBlank() && t.destinationCode.uppercase() !in toCodes) return@mapNotNull null
                val dep = hhmm(t.departureTime) ?: return@mapNotNull null
                val at = atOf(dep)
                val ahead = Math.floorDiv(at - anchor, 60_000L).toInt()
                val past = today && at < now - 60_000
                val tomorrow = today && !past && java.time.Instant.ofEpochMilli(at).atZone(MumbaiTimetable.IST).toLocalDate() != todayDate
                val runDays = if (t.runsOn.isEmpty()) emptyList() else labels.map { it in t.runsOn }
                if (runDays.size == 7 && !runDays[dayIdx]) return@mapNotNull null
                if (onBoard != null && nowAhead(dep) in 0..114 && t.number !in onBoard) return@mapNotNull null
                val arr = hhmm(t.arrivalTime)
                val dur = arr?.let { ((it - dep + 1440) % 1440).takeIf { m -> m in 1..300 } }
                val lv = liveBy[t.number]
                val nameU = (t.name + " " + (lv?.trainName ?: "")).uppercase()
                val fast = lv?.isFast ?: when { "FAST" in nameU -> true; "SLOW" in nameU -> false; else -> MumbaiTimetable.isFast(t.number) }
                val spd = when { "SEMI" in nameU -> BwSpeed.SEMI; fast == true -> BwSpeed.FAST; fast == false -> BwSpeed.SLOW
                    slowOnly -> BwSpeed.SLOW; else -> BwSpeed.ALL }
                LocalTrainRow(t.number, t.name, t.departureTime, t.arrivalTime, ahead, tomorrow, dur,
                    lv?.platformText ?: "", lv?.delayMinutes ?: 0, lv != null && today && lv.delayMinutes != null,
                    spd, "AC " in nameU || nameU.startsWith("AC"), runDays, fc, tc,
                    t.terminus.ifBlank { t.destination.ifBlank { changeAt ?: to.name } }, changeAt, at, past)
            }.distinctBy { it.number }
            _betweenAll.value = rows
            _speedsPresent.value = rows.map { it.speed }.toSet()
            regroup()
            _betweenLoading.value = false
        }
    }

    private fun regroup() {
        val all = _betweenAll.value
        _acPresent.value = all.any { it.isAc }
        var rows = all
        if (_speed.value != BwSpeed.ALL) rows = rows.filter { it.speed == _speed.value }
        if (_acOnly.value) rows = rows.filter { it.isAc }
        if (_nextOnly.value) rows = rows.filter { it.minutes in 0..NEXT_MINS }
        if (_myTrainsOnly.value) rows = rows.filter { com.yatrain.app.services.favourites.TrainFavouritesStore.isFavourite(it.number) }
        fun arrival(r: LocalTrainRow) = r.minutes + (r.durationMin ?: 10_000)
        _betweenRows.value = when (_sort.value) {
            // The whole day in time order (the list opens at the chosen time); the other sorts from then on.
            BwSort.NEXT -> rows.sortedWith(compareBy({ it.atMs }, { it.number }))
            BwSort.ARRIVAL -> rows.filter { it.minutes >= 0 }.sortedWith(compareBy({ arrival(it) }, { it.minutes }))
            BwSort.FASTEST -> rows.filter { it.minutes >= 0 }.sortedWith(compareBy({ it.durationMin ?: 10_000 }, { it.minutes }))
        }
    }

    private fun hhmm(s: String): Int? {
        val p = s.replace(".", ":").split(":"); if (p.size < 2) return null
        val h = p[0].trim().toIntOrNull() ?: return null; val m = p[1].take(2).toIntOrNull() ?: return null
        return (h % 24) * 60 + m
    }

    fun refreshIfNeeded() {
        if (!com.yatrain.app.services.live.RailRadarGate.onScreen) return   // app in the background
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


// ── iOS parity types ──────────────────────────────────────────────────────────
enum class BwSort(val key: String) { NEXT("bw.sort_next"), ARRIVAL("bw.sort_arrival"), FASTEST("bw.sort_fastest") }
enum class BwSpeed(val key: String) { ALL("bw.all"), FAST("bw.fast"), SLOW("bw.slow"), SEMI("bw.semi") }

/** One local train between FROM and TO (route mode list), as on iOS. */
data class LocalTrainRow(
    val number: String,
    val name: String,
    val departure: String,
    val arrival: String,
    /** Minutes from the chosen time. */
    val minutes: Int,
    val tomorrow: Boolean,
    val durationMin: Int?,
    val platform: String,
    val delay: Int,
    /** Tracked on RailRadar's live board right now. */
    val live: Boolean,
    val speed: BwSpeed,
    val isAc: Boolean,
    val runningDays: List<Boolean>,
    val fromCode: String,
    val toCode: String,
    val terminus: String,
    /** Set when the journey needs a change: the first leg ends here (the row's times are that leg's). */
    val changeAt: String? = null,
    /** When it leaves, on the day on show (epoch ms). */
    val atMs: Long = 0L,
    /** Already left (today only). */
    val past: Boolean = false,
)

/** The network station for an app station (its railway code first, then its name). */
internal fun netStationFor(s: MlStation): com.yatrain.app.services.local.NetStation? =
    com.yatrain.app.services.local.RailRadarCodes.forAppStation[s.code].orEmpty()
        .firstNotNullOfOrNull { MumbaiLocalNetwork.find(it) } ?: MumbaiLocalNetwork.find(s.name)
