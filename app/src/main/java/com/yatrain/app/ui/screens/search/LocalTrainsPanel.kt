// LocalTrainsPanel.kt — Yatrain Android (port of iOS TrainsBetweenView.swift + list view default)
//
//  Local tab (Station screen):
//  • Toolbar — departure time chip (defaults to now), sort (next to leave / earliest
//    arrival / fastest; route only), fast / semi-fast / slow filter (only kinds present),
//    list ⇄ LED indicator toggle. The LIST is the default (remembered).
//  • Route mode (FROM → TO): one card per local — departs → arrives, duration, F/S, Pf,
//    live delay, "Running now" only when RailRadar is tracking it, ♡ + alerts, and the
//    intermediate stops loaded on demand.
//  • Station mode: one card per departure (time, countdown, destination, Pf, F/S, delay).

package com.yatrain.app.ui.screens.search

import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.i18n.TrainNameL10n
import com.yatrain.app.i18n.tr
import com.yatrain.app.i18n.trf
import com.yatrain.app.services.favourites.FavouriteTrain
import com.yatrain.app.services.live.RailRadarLive
import com.yatrain.app.services.live.TrainPositions
import com.yatrain.app.i18n.AndroidExtraStrings
import com.yatrain.app.services.local.MumbaiLocalNetwork
import com.yatrain.app.ui.screens.favourites.FavouriteHeartButton
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

private val Navy = Color(0xFF0E1F4B)
private val Blue = Color(0xFF1D4ED8)
private val Orange = Color(0xFFF97316)
private val Red = Color(0xFFDC2626)
private val Zinc300 = Color(0xFFD1D5DB)
private val Zinc400 = Color(0xFF9CA3AF)
private val Zinc500 = Color(0xFF6B7280)
private val Zinc600 = Color(0xFF4B5563)
private val IST: ZoneId = ZoneId.of("Asia/Kolkata")

fun speedColor(s: BwSpeed) = when (s) { BwSpeed.FAST -> Color(0xFFE4572E); BwSpeed.SLOW -> Color(0xFF15803D); BwSpeed.SEMI -> Color(0xFFD97706); BwSpeed.ALL -> Navy }



/** List (default) vs LED indicator board, remembered across launches. */
@Composable
fun rememberLocalListMode(): MutableState<Boolean> {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("yatrain_local_view", Context.MODE_PRIVATE) }
    val state = remember { mutableStateOf(prefs.getBoolean("list_view_v2", true)) }
    LaunchedEffect(state.value) { prefs.edit().putBoolean("list_view_v2", state.value).apply() }
    return state
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalToolbar(vm: MumbaiLocalViewModel, isRoute: Boolean, listMode: MutableState<Boolean>) {
    val picked   by vm.pickedTime.collectAsState()
    val sort     by vm.sort.collectAsState()
    val speed    by vm.speed.collectAsState()
    val present  by vm.speedsPresent.collectAsState()
    val acOnly   by vm.acOnly.collectAsState()
    val acPresent by vm.acPresent.collectAsState()
    var picking by remember { mutableStateOf(false) }
    val AcColor = Color(0xFF0891B2)
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Navy).clickable { picking = true }.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Schedule, null, tint = Color.White, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
                Text(picked?.let { trf("bw.leave_at", Instant.ofEpochMilli(it).atZone(IST).toLocalTime().toString().take(5)) } ?: tr("bw.now"),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFEEF2F8))) {
                ModeButton(Icons.AutoMirrored.Filled.List, tr("bw.view_list"), listMode.value) { listMode.value = true }
                ModeButton(Icons.Filled.ViewAgenda, tr("bw.view_board"), !listMode.value) { listMode.value = false }
            }
        }
        val showChips = isRoute || speed != BwSpeed.ALL || present.any { it != BwSpeed.ALL } || acPresent
        if (showChips) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (isRoute) {
                BwSort.values().forEach { s -> Chip(tr(s.key), Blue, sort == s) { vm.setSort(s) } }
                Box(Modifier.width(1.dp).height(22.dp).background(Zinc300))
            }
            Chip(tr("bw.all"), Navy, speed == BwSpeed.ALL && !acOnly) { vm.setSpeed(BwSpeed.ALL); vm.setAcOnly(false) }
            listOf(BwSpeed.FAST, BwSpeed.SEMI, BwSpeed.SLOW).forEach { s ->
                if (s in present || speed == s) Chip(tr(s.key), speedColor(s), speed == s && !acOnly) { vm.setSpeed(s); vm.setAcOnly(false) }
            }
            if (acPresent || acOnly) {
                Box(Modifier.width(1.dp).height(22.dp).background(Zinc300))
                Chip("AC", AcColor, acOnly) { vm.setAcOnly(!acOnly) }
            }
        }
    }
    if (picking) {
        val now = LocalTime.now(IST)
        val init = picked?.let { Instant.ofEpochMilli(it).atZone(IST).toLocalTime() } ?: now
        val state = rememberTimePickerState(init.hour, init.minute, is24Hour = false)
        AlertDialog(onDismissRequest = { picking = false },
            title = { Text(tr("bw.pick_time")) },
            text = { TimePicker(state) },
            confirmButton = { TextButton(onClick = {
                val d = java.time.LocalDate.now(IST).atTime(state.hour, state.minute).atZone(IST).toInstant().toEpochMilli()
                vm.setTime(d); picking = false }) { Text(tr("bw.done")) } },
            dismissButton = { TextButton(onClick = { vm.setTime(null); picking = false }) { Text(tr("bw.reset_now")) } })
    }
}

@Composable
private fun ModeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(width = 40.dp, height = 32.dp).clip(RoundedCornerShape(50)).background(if (on) Navy else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Color.White else Navy, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun Chip(text: String, color: Color, on: Boolean, onClick: () -> Unit) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else color,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) color else Color.White)
            .border(if (on) 0.dp else 1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp))
}

@Composable
private fun Badge(text: String, color: Color) =
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 7.dp, vertical = 3.dp))

@Composable
private fun Outline(text: String, color: Color = Navy) =
    Text(text, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = color,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp))

private fun String.isLadiesSpl(): Boolean {
    val u = uppercase()
    return "LADIES" in u || "WD SPL" in u || "WOMEN SPL" in u
}

@Composable
private fun LiveOrTimetable(live: Boolean) {
    if (live) Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF16A34A))); Spacer(Modifier.width(4.dp))
        Text(tr("bw.running"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF15803D))
    } else Text(tr("bw.timetable"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Zinc400)
}

// ── Route mode: trains between FROM and TO ─────────────────────────────────────

@Composable
fun LocalRouteList(rows: List<LocalTrainRow>, loading: Boolean, countdown: Boolean, from: MlStation, to: MlStation, onOpen: (LocalTrainRow) -> Unit, onTrackLive: ((LocalTrainRow) -> Unit)? = null) {
    val lang = LocalStrings.current.langCode
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            loading && rows.isEmpty() -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Blue) }
            rows.isEmpty() -> Text(AndroidExtraStrings.t("no_direct_route", lang), fontSize = 13.sp, color = Zinc500, modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
            else -> {
                Text(trf("bw.count", rows.size), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Zinc500)
                rows.forEach { r -> RouteCard(r, countdown, from, to, lang, onTrackLive = onTrackLive?.let { cb -> { cb(r) } }) { onOpen(r) } }
            }
        }
    }
}

@Composable
private fun RouteCard(r: LocalTrainRow, countdown: Boolean, from: MlStation, to: MlStation, lang: String, onTrackLive: (() -> Unit)? = null, onOpen: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }   // names, fallback?
    LaunchedEffect(expanded) {
        if (!expanded || stops != null) return@LaunchedEffect
        val live = RailRadarLive.fetch(r.number)
        val a = live?.stations?.indexOfFirst { it.code.equals(r.fromCode, true) } ?: -1
        val b = live?.stations?.indexOfFirst { it.code.equals(r.toCode, true) } ?: -1
        stops = if (live != null && a >= 0 && b > a) live.stations.subList(a, b + 1).filter { it.isStop != false }.map { it.name } to false
        else {
            // Every station on the line between them (labelled).
            val na = MumbaiLocalNetwork.find(from.name) ?: MumbaiLocalNetwork.find(r.fromCode)
            val nb = MumbaiLocalNetwork.find(to.name) ?: MumbaiLocalNetwork.find(r.toCode)
            val run = MumbaiLocalNetwork.routes.firstOrNull { na != null && nb != null && na.id in it.stops && nb.id in it.stops }
            val names = if (run != null && na != null && nb != null) {
                val i = run.stops.indexOf(na.id); val j = run.stops.indexOf(nb.id)
                (if (i <= j) run.stops.subList(i, j + 1) else run.stops.subList(j, i + 1).reversed()).mapNotNull { MumbaiLocalNetwork.station(it)?.name }
            } else emptyList()
            names to true
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Color(0xFFE5E9F2), RoundedCornerShape(16.dp))
        .animateContentSize().clickable(onClick = onOpen).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(r.departure.to12Hour(), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Navy)
                        Text(when { r.tomorrow -> tr("bw.tomorrow"); !countdown -> tr("bw.departs")
                            r.minutes == 0 -> tr("live.due_now"); else -> trf("bw.in_min", r.minutes) },
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (countdown && !r.tomorrow && r.minutes <= 5) Red else Zinc500)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(r.durationMin?.let { trf("bw.dur", it) } ?: "—", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Zinc500)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Blue))
                            Box(Modifier.weight(1f).height(1.5.dp).background(Blue.copy(alpha = 0.35f)))
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Orange))
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (r.arrival.isBlank()) "—" else r.arrival.to12Hour(), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Navy)
                        Text(StationNameL10n.name(r.changeAt ?: to.name, lang), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Zinc500, maxLines = 1)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (r.speed != BwSpeed.ALL) Badge(tr(r.speed.key).uppercase(), speedColor(r.speed))
                    if (r.isAc) Badge("AC", Color(0xFF0891B2))
                    else if (r.live) Outline("NON-AC")
                    if (r.name.isLadiesSpl()) Badge("LADIES SPL", Color(0xFF9333EA))
                    if (r.platform.isNotBlank()) Outline(trf("bw.pf", r.platform))
                    if (r.delay > 0) Badge("+" + trf("ml.r.min", r.delay), Red)
                    LiveOrTimetable(r.live)
                }
                Text("${r.number} · " + (r.changeAt?.let { trf("bw.first_leg", StationNameL10n.name(it, lang)) }
                        ?: trf("bw.towards", StationNameL10n.name(StationNameL10n.display(r.terminus), lang))),
                    fontSize = 12.sp, color = Zinc600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TrainNowLine(r.number, r.name.ifBlank { "Local ${r.number}" }, if (r.tomorrow) Int.MAX_VALUE else r.minutes,
                    atCodes = railCodes(r.fromCode), atMs = nextAtMs(r.departure, r.tomorrow))
            }
            FavouriteHeartButton(r.number) {
                FavouriteTrain(r.number, r.name.ifBlank { "Local ${r.number}" }, r.fromCode, from.name, r.toCode, to.name,
                    r.departure, r.arrival, r.runningDays)
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.clickable { expanded = !expanded }.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Route, null, tint = Blue, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
                Text(when { expanded -> tr("bw.hide_stops"); stops?.second == false -> trf("bw.n_stops", maxOf(0, stops!!.first.size - 1)); else -> tr("bw.show_stops") },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Blue)
                Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Blue, modifier = Modifier.size(16.dp))
            }
            if (onTrackLive != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(Color(0xFF16A34A))
                        .clickable(onClick = onTrackLive)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(LocalStrings.current.mlTrackLiveTrain, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        if (expanded) {
            val st = stops
            if (st == null) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                Text(tr("bw.stops_loading"), fontSize = 12.sp, color = Zinc500)
            } else {
                if (st.second) Text(tr(if (st.first.isEmpty()) "bw.stops_none" else "bw.stops_fallback"), fontSize = 11.sp, color = Zinc500)
                st.first.forEachIndexed { i, n ->
                    val end = i == 0 || i == st.first.lastIndex
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(if (end) Orange else Blue)); Spacer(Modifier.width(10.dp))
                        Text(StationNameL10n.name(StationNameL10n.display(n), lang), fontSize = 13.sp,
                            fontWeight = if (end) FontWeight.Bold else FontWeight.Normal, color = Color(0xFF1F2937))
                    }
                }
            }
        }
    }
}

/** Route rows in the LED indicator look. */
fun LocalTrainRow.asDeparture(line: MlLine): MlDeparture {
    val p = departure.replace(".", ":").split(":")
    val mins = ((p.getOrNull(0)?.toIntOrNull() ?: 0) % 24) * 60 + (p.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0)
    return MlDeparture(destination = terminus, destinationCode = toCode, departureMins = mins, platform = platform.filter { it.isDigit() }.toIntOrNull() ?: 0,
        line = line, trainNumber = number, trainName = name, delayMinutes = delay,
        isFast = when (speed) { BwSpeed.FAST -> true; BwSpeed.SLOW -> false; else -> null }, isAc = isAc,
        platformText = platform.ifBlank { null })
}

// ── Station mode: departures as cards (the default view) ───────────────────────

@Composable
fun LocalStationList(
    departures:   List<MlDeparture>,
    speed:        BwSpeed,
    fromCode:     String,
    fromName:     String,
    countdown:    Boolean,
    onTap:        (MlDeparture) -> Unit,
    onTrackLive:  ((MlDeparture) -> Unit)? = null
) {
    val lang = LocalStrings.current.langCode
    var nowMins by remember { mutableIntStateOf(currentDayMinutes()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); nowMins = currentDayMinutes() } }
    val shown = departures.filter { d ->
        when (speed) { BwSpeed.ALL -> true; BwSpeed.FAST -> d.isFast == true; BwSpeed.SLOW -> d.isFast == false
            BwSpeed.SEMI -> (d.trainName ?: "").uppercase().contains("SEMI") }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (shown.isEmpty()) Text(tr("ml.no_trains"), fontSize = 13.sp, color = Zinc500, modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
        else Text(trf("bw.count", shown.size), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Zinc500)
        shown.forEach { d ->
            StationDepartureCard(d, fromCode, fromName, countdown, nowMins, lang, onTap, onTrackLive)
        }
    }
}

@Composable
private fun StationDepartureCard(
    d:           MlDeparture,
    fromCode:    String,
    fromName:    String,
    countdown:   Boolean,
    nowMins:     Int,
    lang:        String,
    onTap:       (MlDeparture) -> Unit,
    onTrackLive: ((MlDeparture) -> Unit)?
) {
    var expanded by remember { mutableStateOf(false) }
    var stops    by remember(d.destinationCode) { mutableStateOf<List<String>?>(null) }

    // Timetable-based position — recalculates automatically when nowMins ticks every 30 s
    // Only for timetable rows: real RailRadar rows have live data and a Track Live button.
    val currentStation = remember(fromCode, d.destinationCode, d.departureMins, nowMins) {
        if (d.trainNumber != null) null
        else estimateCurrentStation(fromCode, d.destinationCode, d.departureMins, nowMins)
    }

    // Offline stop list (fetched on first expand)
    LaunchedEffect(expanded, d.destinationCode) {
        if (!expanded || stops != null) return@LaunchedEffect
        val na = MumbaiLocalNetwork.find(fromName) ?: MumbaiLocalNetwork.find(fromCode)
        val nb = MumbaiLocalNetwork.find(d.destination) ?: MumbaiLocalNetwork.find(d.destinationCode)
        val run = MumbaiLocalNetwork.routes.firstOrNull { na != null && nb != null && na.id in it.stops && nb.id in it.stops }
        stops = if (run != null && na != null && nb != null) {
            val i = run.stops.indexOf(na.id); val j = run.stops.indexOf(nb.id)
            (if (i <= j) run.stops.subList(i, j + 1) else run.stops.subList(j, i + 1).reversed())
                .mapNotNull { MumbaiLocalNetwork.station(it)?.name }
        } else emptyList()
    }

    val ahead = d.expectedAtMs?.let { maxOf(0, ((it - System.currentTimeMillis()) / 60_000).toInt()) }
        ?: ((d.departureMins - nowMins + 1440) % 1440).let { if (it > 1440 - 90) 0 else it }
    val sp = when { (d.trainName ?: "").uppercase().contains("SEMI") -> BwSpeed.SEMI; d.isFast == true -> BwSpeed.FAST; d.isFast == false -> BwSpeed.SLOW; else -> BwSpeed.ALL }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White)
            .border(1.dp, Color(0xFFE5E9F2), RoundedCornerShape(16.dp))
            .animateContentSize().clickable { onTap(d) }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ── Header: time + destination + heart ───────────────────────────────
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column {
                        Text(d.departureStr, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Navy)
                        Text(if (!countdown) tr("bw.departs") else if (ahead == 0) tr("live.due_now") else trf("bw.in_min", ahead),
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (countdown && ahead <= 5) Red else Orange)
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(StationNameL10n.name(StationNameL10n.display(d.destination), lang, d.destinationCode),
                            fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Navy, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("ARRIVES · ENDS HERE", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Orange, letterSpacing = 0.3.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (sp != BwSpeed.ALL) Badge(tr(sp.key).uppercase(), speedColor(sp))
                    if (d.isAc) Badge("AC", Color(0xFF0891B2))
                    if ((d.trainName ?: "").isLadiesSpl()) Badge("LADIES SPL", Color(0xFF9333EA))
                    (d.platformText ?: d.platform.takeIf { it > 0 }?.toString())?.let { Outline(trf("bw.pf", it)) }
                    if ((d.delayMinutes ?: 0) > 0) Badge("+" + trf("ml.r.min", d.delayMinutes!!), Red)
                    LiveOrTimetable(d.delayMinutes != null && countdown)
                }
                d.trainNumber?.let { no ->
                    Text(no + (d.trainName?.takeIf { it.isNotBlank() }?.let { " · " + TrainNameL10n.name(it, lang) } ?: ""),
                        fontSize = 12.sp, color = Zinc600, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            d.trainNumber?.let { no ->
                FavouriteHeartButton(no) {
                    FavouriteTrain(no, d.trainName ?: "Local $no", fromCode, fromName, d.destinationCode, d.destination, d.departureStr, "")
                }
            }
        }

        d.trainNumber?.let { no -> TrainNowLine(no, d.trainName?.takeIf { it.isNotBlank() } ?: "Local $no", ahead,
            atCodes = railCodes(fromCode), atMs = d.expectedAtMs) }

        // ── Timetable position estimate (labelled as such) ───────────────────
        if (currentStation != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Blue.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.LocationOn, null, tint = Blue, modifier = Modifier.size(15.dp))
                Column(Modifier.weight(1f)) {
                    Text(com.yatrain.app.i18n.AndroidExtraStrings.t("est_near", lang)
                            .replace("%s", StationNameL10n.name(StationNameL10n.display(currentStation.name), lang, currentStation.code)),
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Blue)
                    Text(com.yatrain.app.i18n.AndroidExtraStrings.t("est_basis", lang), fontSize = 10.sp, color = Zinc500)
                }
            }
        }

        // ── Show stops toggle + compact Track Live button (collapsed) ─────────
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.clickable { expanded = !expanded }.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Route, null, tint = Blue, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(6.dp))
                Text(if (expanded) tr("bw.hide_stops") else tr("bw.show_stops"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Blue)
                Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Blue, modifier = Modifier.size(16.dp))
            }
            if (onTrackLive != null && !expanded) {
                Box(Modifier.clip(RoundedCornerShape(50.dp)).background(Color(0xFF16A34A))
                    .clickable { onTrackLive(d) }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Icon(Icons.Filled.Navigation, null, tint = Color.White, modifier = Modifier.size(12.dp))
                        Text(LocalStrings.current.mlTrackLiveTrain, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
        // ── Expanded: stop list with current-position highlight ──────────────
        if (expanded) {
            val st = stops
            if (st == null) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                Text(tr("bw.stops_loading"), fontSize = 12.sp, color = Zinc500)
            } else {
                st.forEachIndexed { i, n ->
                    val isEnd     = i == 0 || i == st.lastIndex
                    val isCurrent = currentStation?.name?.let { n.trim().equals(it.trim(), ignoreCase = true) } == true
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        if (isCurrent) {
                            // Radio-button indicator: outer blue ring + white gap + inner blue dot
                            Box(
                                Modifier.size(14.dp)
                                    .border(2.dp, Blue, CircleShape)
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(Blue)
                            )
                        } else {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (i == st.lastIndex) Orange else Blue))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            StationNameL10n.name(StationNameL10n.display(n), lang),
                            fontSize = 13.sp,
                            fontWeight = if (isEnd || isCurrent) FontWeight.Bold else FontWeight.Normal,
                            color = if (isCurrent) Blue else Color(0xFF1F2937)
                        )
                    }
                }
            }
            // Full-width Track Live button when expanded
            if (onTrackLive != null) {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(50.dp)).background(Color(0xFF16A34A))
                    .clickable { onTrackLive(d) }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Navigation, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text(LocalStrings.current.mlTrackLiveTrain, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}


// ── "<Train> is currently at <Station>" — live position line shared by every train card ──

/** Railway codes for an app station code ("GHSL" → ["GNSL"]); unknown codes are kept as they are. */
fun railCodes(code: String): List<String> =
    com.yatrain.app.services.local.RailRadarCodes.forAppStation[code] ?: listOf(code)

/** Next time [hhmm] (IST) comes round — tomorrow if [tomorrow] — in epoch ms; null if unreadable. */
fun nextAtMs(hhmm: String, tomorrow: Boolean): Long? {
    val p = hhmm.replace(".", ":").split(":"); if (p.size < 2) return null
    val h = p[0].trim().toIntOrNull() ?: return null; val m = p[1].take(2).toIntOrNull() ?: return null
    val ist = java.time.ZoneId.of("Asia/Kolkata")
    var t = java.time.ZonedDateTime.now(ist).toLocalDate().atStartOfDay(ist).plusMinutes((h % 24) * 60L + m)
    if (tomorrow) t = t.plusDays(1)
    return t.toInstant().toEpochMilli()
}

/**
 * Live position of train [number] from RailRadar, refreshed every minute while the card is on screen.
 * Trains leaving more than [maxAheadMins] from now can't be running yet, so they aren't looked up.
 */
@Composable
fun TrainNowLine(number: String, fallbackName: String, minsAway: Int?, maxAheadMins: Int = 150,
                 atCodes: List<String> = emptyList(), atMs: Long? = null) {
    val lang = LocalStrings.current.langCode
    val positions by TrainPositions.positions.collectAsState()
    val lookUp = minsAway == null || minsAway <= maxAheadMins
    // Not placed yet → look again in 20 s; otherwise once a minute.
    if (lookUp) LaunchedEffect(number) { while (true) {
        TrainPositions.refresh(number, atCodes, atMs)
        delay(if (TrainPositions.positions.value[number]?.state == TrainPositions.State.UNKNOWN) 20_000 else 60_000)
    } }
    val p = positions[number]
    val name = TrainNameL10n.name((p?.trainName?.takeIf { it.isNotBlank() } ?: fallbackName).trim(), lang)
    val station = p?.let { StationNameL10n.name(StationNameL10n.display(it.stationName), lang, it.stationCode.ifBlank { null }) }
    val (text, color) = when {
        !lookUp -> AndroidExtraStrings.f("not_running_yet", lang, name) to Zinc500
        p == null -> AndroidExtraStrings.f("locating", lang, name) to Zinc500
        p.state == TrainPositions.State.UNKNOWN -> AndroidExtraStrings.f("no_live_loc", lang, name) to Zinc500
        // No live feed: where the timetable puts it.
        p.estimated && p.state == TrainPositions.State.NOT_STARTED -> AndroidExtraStrings.f("not_running_yet", lang, name) to Zinc500
        p.estimated -> AndroidExtraStrings.f("now_est", lang, name, station!!) to Zinc600
        p.state == TrainPositions.State.COMPLETED -> AndroidExtraStrings.f("now_reached", lang, name, station!!) to Zinc600
        p.state == TrainPositions.State.NOT_STARTED ->
            (AndroidExtraStrings.f("now_at", lang, name, station!!) + " · " + AndroidExtraStrings.t("yet_to_start", lang)) to Zinc600
        else -> AndroidExtraStrings.f("now_at", lang, name, station!!) to Color(0xFF15803D)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Filled.MyLocation, null, tint = color, modifier = Modifier.size(13.dp))
        Text(text, fontSize = 12.sp, fontWeight = if (p?.state == TrainPositions.State.RUNNING) FontWeight.SemiBold else FontWeight.Normal,
            color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
