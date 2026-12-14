// ExpressNowPanel.kt — Yatrain Android (port of iOS ExpressNowView.swift)
// Station screen → "Train" (Express) tab: the express / mail trains leaving the
// commuter's nearest express station, filled in automatically from their location
// and the current date and time (next 4 hours, today's running days).
//
//  • Nearest express station: in the Mumbai region the nearest long-distance terminus /
//    halt (CSMT, Dadar, LTT, Thane, Kalyan, Panvel, Mumbai Central, Bandra T, Borivali,
//    Vasai Road); elsewhere the nearest major station from the app's station table.
//  • The From field is pre-filled with that station until the user picks another.
//  • Refresh re-reads location, clock and server on every tap.

package com.yatrain.app.ui.screens.search

import com.yatrain.app.models.StationTrain
import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.i18n.TrainNameL10n
import com.yatrain.app.i18n.tr
import com.yatrain.app.i18n.trf
import com.yatrain.app.services.TrainAPIService
import com.yatrain.app.services.favourites.FavouriteTrain
import com.yatrain.app.services.live.RailRadarLive
import com.yatrain.app.services.local.MumbaiLocalNetwork
import com.yatrain.app.ui.screens.favourites.FavouriteHeartButton
import com.yatrain.app.ui.screens.track.StationInfo
import com.yatrain.app.ui.screens.track.nearestStation
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

data class ExpressDeparture(
    val number: String, val name: String, val time: String, val minutes: Int, val tomorrow: Boolean,
    val place: String, val note: String?, val platform: String, val delay: Int, val live: Boolean,
    val runningDays: List<Boolean>, val toCode: String,
)

class ExpressNowViewModel(app: Application) : AndroidViewModel(app) {
    private val api = TrainAPIService()
    private val _station = MutableStateFlow<StationInfo?>(null)
    val station: StateFlow<StationInfo?> = _station.asStateFlow()
    private val _km = MutableStateFlow<Double?>(null)
    val km: StateFlow<Double?> = _km.asStateFlow()
    private val _rows = MutableStateFlow<List<ExpressDeparture>>(emptyList())
    val rows: StateFlow<List<ExpressDeparture>> = _rows.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val _denied = MutableStateFlow(false)
    val denied: StateFlow<Boolean> = _denied.asStateFlow()
    private val _updatedAt = MutableStateFlow<Long?>(null)
    val updatedAt: StateFlow<Long?> = _updatedAt.asStateFlow()
    var isAuto = true; private set
    private var raw: List<com.yatrain.app.models.StationTrain> = emptyList()
    private var live: Map<String, Pair<String, Int?>> = emptyMap()
    private var job: Job? = null
    private var tick: Job? = null
    private val IST = ZoneId.of("Asia/Kolkata")

    /** Long-distance halts in the Mumbai region. */
    private val mumbaiExpress: List<StationInfo> by lazy {
        fun at(q: String, code: String, name: String) = MumbaiLocalNetwork.find(q)?.let { StationInfo(code, name, "Mumbai", it.lat, it.lng) }
        listOfNotNull(at("CSMT", "CSMT", "Mumbai CSMT"), at("Dadar", "DR", "Dadar"), at("Thane", "TNA", "Thane"), at("Kalyan", "KYN", "Kalyan"),
            at("Panvel", "PNVL", "Panvel"), at("Mumbai Central", "MMCT", "Mumbai Central"), at("Borivali", "BVI", "Borivali"),
            at("Vasai Road", "BSR", "Vasai Road")) +
            listOf(StationInfo("LTT", "Lokmanya Tilak Terminus", "Mumbai", 19.0697, 72.8907),
                   StationInfo("BDTS", "Bandra Terminus", "Mumbai", 19.0627, 72.8410))
    }

    fun start() {
        // No station yet → find it; a station but nothing listed (feed was down) → ask again.
        if (_station.value == null) locate() else if (_rows.value.isEmpty() && !_loading.value) load()
        tick?.cancel()
        tick = viewModelScope.launch { var n = 0; while (true) { delay(60_000); n++; relabel(); if (n % 5 == 0 && com.yatrain.app.services.live.RailRadarGate.onScreen) load(quiet = true) } }
    }
    fun stop() { tick?.cancel() }

    /** A station the user chose in the From field. */
    fun setStation(s: StationInfo) {
        if (s.code.equals(_station.value?.code, true)) return
        isAuto = false; _station.value = s; _km.value = null; load()
    }

    fun refresh() {
        _refreshing.value = true
        if (isAuto) locate()
        if (_station.value != null) load(quiet = true) else _refreshing.value = false
    }

    /**
     * Nearest express station from the phone's location. Uses Google's fused location (as the Local
     * tab does): the cached fix when there is one, plus a fresh fix when there isn't or it's over
     * 5 minutes old. LocationManager.getLastKnownLocation alone is often empty on real phones
     * (no app has used GPS lately), which left this board saying location was off.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun locate() {
        val c = getApplication<Application>()
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            _denied.value = _station.value == null; _refreshing.value = false; return
        }
        _denied.value = false
        val fused = com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(c)
        fun fail() { if (_station.value == null) _denied.value = true; _refreshing.value = false }
        fun fresh(haveFix: Boolean) {
            val cts = com.google.android.gms.tasks.CancellationTokenSource()
            viewModelScope.launch { delay(15_000); cts.cancel() }
            fused.getCurrentLocation(com.google.android.gms.location.LocationRequest.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                .addOnSuccessListener { l -> if (l != null) useFix(l) else if (!haveFix) fail() }
                .addOnFailureListener { if (!haveFix) fail() }
        }
        fused.lastLocation
            .addOnSuccessListener { last ->
                if (last != null) useFix(last)
                if (last == null || System.currentTimeMillis() - last.time > 5 * 60_000L) fresh(last != null)
            }
            .addOnFailureListener {
                // No Play services: the platform's last known fix.
                val lm = c.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
                listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                    .mapNotNull { p -> runCatching { lm.getLastKnownLocation(p) }.getOrNull() }.maxByOrNull { it.time }
                    ?.let(::useFix) ?: fail()
            }
    }

    private fun useFix(l: Location) {
        _denied.value = false
        val (s, km) = nearestExpress(l.latitude, l.longitude) ?: run { _refreshing.value = false; return }
        _km.value = km
        if (!s.code.equals(_station.value?.code, true)) { _station.value = s; load() }
        else if (_rows.value.isEmpty() && !_loading.value) load()
        else _refreshing.value = false
    }

    private fun dist(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val r = FloatArray(1); Location.distanceBetween(aLat, aLng, bLat, bLng, r); return r[0] / 1000.0
    }

    private fun nearestExpress(lat: Double, lng: Double): Pair<StationInfo, Double>? {
        val nearLocal = MumbaiLocalNetwork.nearest(lat, lng)
        if (nearLocal != null && nearLocal.km(lat, lng) < 30) {
            val best = mumbaiExpress.minByOrNull { dist(lat, lng, it.lat, it.lng) } ?: return null
            return best to dist(lat, lng, best.lat, best.lng)
        }
        val s = nearestStation(lat, lng) ?: return null
        return s to dist(lat, lng, s.lat, s.lng)
    }

    private fun load(quiet: Boolean = false) {
        val s = _station.value ?: return
        job?.cancel()
        if (!quiet) { _loading.value = true; _rows.value = emptyList() }
        job = viewModelScope.launch {
            // IRCTC first; RailRadar's station timetable when it comes back empty (as iOS).
            val list = async { api.getStationTrains(s.code).getOrNull().orEmpty().ifEmpty { RailRadarLive.stationTrains(s.code) } }
            val board = async { RailRadarLive.board(s.code) }
            raw = list.await(); live = board.await()
            // Both station lists empty (RailRadar over quota, IRCTC's station list broken):
            // rebuild the board from between-stations lookups toward big junctions (as iOS).
            if (raw.isEmpty()) raw = api.stationBoardViaBetween(s.code, com.yatrain.app.services.EXPRESS_HUBS)
                .filter { com.yatrain.app.services.runsNext(it.runsOn, it.departureTime) }
                .map { b -> StationTrain(number = b.number, name = b.name, source = b.source, destination = b.destination,
                                         departure = b.departureTime, originatesHere = b.sourceCode.equals(s.code, true)) }
            _loading.value = false; _refreshing.value = false
            _updatedAt.value = System.currentTimeMillis()
            relabel()
        }
    }

    private fun mins(s: String): Int? {
        val p = s.replace(".", ":").split(":"); if (p.size < 2) return null
        return ((p[0].trim().toIntOrNull() ?: return null) % 24) * 60 + (p[1].take(2).toIntOrNull() ?: return null)
    }

    fun relabel() {
        val now = ZonedDateTime.now(IST)
        val start = now.hour * 60 + now.minute
        val seen = mutableSetOf<String>()
        _rows.value = raw.mapNotNull { e ->
            if (e.number.length == 5 && e.number.startsWith("9")) return@mapNotNull null       // locals: the Local tab
            val ends = e.terminatesHere || e.departure.isBlank()
            val t = (if (ends) e.arrival else e.departure).replace(".", ":")
            val dep = mins(t) ?: return@mapNotNull null
            val ahead = (dep - start + 1440) % 1440
            if (ahead > 240 || !seen.add(e.number)) return@mapNotNull null
            val lv = live[e.number]
            ExpressDeparture(e.number, e.name, t.take(5), ahead, dep < start,
                StationNameL10n.display(if (ends) e.source else e.destination),
                if (ends) "ends" else if (e.originatesHere) "starts" else null,
                lv?.first?.takeIf { it.isNotBlank() } ?: e.platform, lv?.second ?: e.delayMinutes, lv?.second != null, emptyList(),
                if (ends) _station.value?.code.orEmpty() else "")
        }.sortedBy { it.minutes }
    }
}

@Composable
fun ExpressNowList(vm: ExpressNowViewModel, onOpenTrain: (String) -> Unit) {
    val lang = LocalStrings.current.langCode
    val station by vm.station.collectAsState()
    val km by vm.km.collectAsState()
    val rows by vm.rows.collectAsState()
    val loading by vm.loading.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    val denied by vm.denied.collectAsState()
    val updated by vm.updatedAt.collectAsState()
    var showAll by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { vm.start(); onDispose { vm.stop() } }
    LaunchedEffect(lang) { vm.relabel() }

    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("ex.title"), fontSize = 14.sp, fontWeight = FontWeight.Black, color = Color(0xFF0E1F4B),
                    letterSpacing = if (lang == "en") 1.sp else 0.sp)
                val sub = station?.let { s ->
                    buildList {
                        add(StationNameL10n.name(s.name, lang, s.code))
                        if (vm.isAuto) km?.let { add(if (it < 1) tr("ml.you_are_here") else trf("ml.km_away", "%.1f".format(it))) }
                        if (loading || refreshing) add(tr("ml.updating"))
                        else updated?.let { add(trf("ml.updated", java.time.Instant.ofEpochMilli(it).atZone(ZoneId.of("Asia/Kolkata")).toLocalTime().toString().take(5))) }
                    }.joinToString(" · ")
                } ?: tr("ex.locating")
                Text(sub, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE4572E), maxLines = 2)
            }
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF3DD68C)).clickable { vm.refresh() }   // always tappable
                .padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                if (refreshing) CircularProgressIndicator(Modifier.size(12.dp), color = Color(0xFF0B3D1F), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, null, tint = Color(0xFF0B3D1F), modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(tr("ml.refresh"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0B3D1F))
            }
        }
        when {
            denied && station == null -> Text(tr("ex.loc_off"), fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(vertical = 24.dp))
            station == null || loading -> Row(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.size(22.dp)); Spacer(Modifier.width(10.dp))
                Text(if (station == null) tr("ex.locating") else tr("track.loading_trains"), fontSize = 12.sp, color = Color(0xFF6B7280))
            }
            rows.isEmpty() -> Text(tr("ex.none"), fontSize = 13.sp, color = Color(0xFF6B7280), modifier = Modifier.padding(vertical = 24.dp))
            else -> {
                Text(trf("bw.count", rows.size), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6B7280))
                (if (showAll) rows else rows.take(12)).forEach { d -> ExpressCard(d, station!!, lang) { onOpenTrain(d.number) } }
                if (rows.size > 12) TextButton(onClick = { showAll = !showAll }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showAll) tr("ml.show_fewer") else trf("ml.show_all", rows.size), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ExpressCard(d: ExpressDeparture, at: StationInfo, lang: String, onTap: () -> Unit) {
    val navy = Color(0xFF0E1F4B)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Color(0xFFE5E9F2), RoundedCornerShape(16.dp))
        .clickable(onClick = onTap).padding(14.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(d.time.to12Hour(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = navy)
                    Text(when { d.tomorrow -> tr("bw.tomorrow"); d.minutes == 0 -> tr("live.due_now"); else -> trf("bw.in_min", d.minutes) },
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (!d.tomorrow && d.minutes <= 10) Color(0xFFDC2626) else Color(0xFF6B7280))
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(StationNameL10n.name(d.place, lang, d.toCode.ifBlank { null }), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = navy,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    d.note?.let { Text(tr(if (it == "ends") "ml.note.ends" else "ml.note.starts"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF97316)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (d.platform.isNotBlank() && d.platform != "—") Text(trf("bw.pf", d.platform), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = navy,
                    modifier = Modifier.border(1.dp, navy.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp))
                if (d.delay > 0) Text("+" + trf("ml.r.min", d.delay), fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFDC2626)).padding(horizontal = 7.dp, vertical = 3.dp))
                if (d.live) Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF16A34A))); Spacer(Modifier.width(4.dp))
                    Text(tr("bw.running"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF15803D))
                } else Text(tr("bw.timetable"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF9CA3AF))
            }
            Text(if (d.name.isBlank()) d.number else "${d.number} · ${TrainNameL10n.name(d.name, lang)}", fontSize = 12.sp, color = Color(0xFF4B5563),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            // Express trains run for hours before reaching this station: always look them up.
            TrainNowLine(d.number, d.name.ifBlank { d.number }, if (d.tomorrow) Int.MAX_VALUE else d.minutes, maxAheadMins = 24 * 60,
                atCodes = listOf(at.code), atMs = System.currentTimeMillis() + d.minutes * 60_000L)
        }
        FavouriteHeartButton(d.number) {
            FavouriteTrain(d.number, d.name.ifBlank { d.number }, at.code, at.name, d.toCode, d.place, d.time, "", d.runningDays)
        }
    }
}
