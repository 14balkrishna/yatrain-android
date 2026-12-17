package com.yatrain.app.ui.screens.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.DirectionsRailway
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Tram
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.services.local.MumbaiTimetable
import com.yatrain.app.i18n.tr
import com.yatrain.app.i18n.trf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yatrain.app.i18n.AppStrings
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.ui.components.AdBannerCarousel
import com.yatrain.app.ui.screens.subscription.SubscriptionViewModel
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.AppOrange
import com.yatrain.app.ui.theme.LedFontFamily

private enum class FareClassRd { SECOND, FIRST, AC }

// ── Colours: same values as the iOS journey screen ──────────────────────────────
private val RdBg      = Color(0xFFEFF3FB)
private val RdNavy    = Color(0xFF0E1F4B)
private val RdBlue    = Color(0xFF173573)
private val RdOrange  = Color(0xFFFF6B00)
private val RdGreen   = Color(0xFF10B981)
private val RdZinc200 = Color(0xFFE2E8F0)
private val RdZinc400 = Color(0xFF94A3B8)
private val RdZinc500 = Color(0xFF64748B)
private val RdZinc600 = Color(0xFF475569)
private val RdZinc700 = Color(0xFF334155)

private fun MlLine.lineColor(): Color = when (this) {
    MlLine.WESTERN -> Color(0xFF2FA84F)
    MlLine.CENTRAL -> Color(0xFFE0462F)
    MlLine.HARBOUR -> Color(0xFF4A4FB0)
}

private fun MlLine.displayNameStr(s: AppStrings): String = when (this) {
    MlLine.WESTERN -> s.mlLineWestern
    MlLine.CENTRAL -> s.mlLineCentral
    MlLine.HARBOUR -> s.mlLineHarbour
}

/** Stations of a leg, origin and destination included (falls back across lines). */
private fun legStations(leg: MlRouteLeg): List<String> =
    stationsBetween(leg.fromCode, leg.toCode, leg.line).takeIf { it.size >= 2 }
        ?: stationsBetweenFromTemplate(leg.fromCode, leg.toCode).takeIf { it.size >= 2 }
        ?: networkPathNames(leg.fromCode, leg.toCode)        // e.g. Trans-Harbour: Ghansoli → Thane
        ?: listOf(leg.fromName, leg.toName)

private fun MlRouteOption.interchanges(): List<String> =
    segments.filterIsInstance<MlRouteSegment.Walk>().map { it.info.toName }

@Composable
private fun durationText(m: Int): String =
    if (m >= 60) trf("ml.r.hm", m / 60, m % 60) else trf("ml.r.min", m)

@Composable
private fun stopsText(n: Int): String = if (n == 1) tr("ml.r.stops_1") else trf("ml.r.stops_n", n)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MlRouteDetailSheet(
    route:            MlRouteOption,
    allRouteOptions:  List<MlRouteOption> = emptyList(),
    nowMins:          Int,
    onDismiss:        () -> Unit,
    onSeeOnMap:       (MlRouteOption) -> Unit = {},
    onPlanJourney:    () -> Unit = {}
) {
    val s       = LocalStrings.current
    val lang    = s.langCode
    val subVm: SubscriptionViewModel = viewModel()
    val isPro by subVm.isPro.collectAsStateWithLifecycle()

    // Route options, like iOS: the tapped train's journey first, then the other ways to get there.
    val options = remember(route, allRouteOptions) {
        if (route in allRouteOptions) allRouteOptions
        else listOf(route) + allRouteOptions.filter { o ->
            o.legs.map { it.line } != route.legs.map { it.line } || o.interchanges() != route.interchanges()
        }
    }
    var currentRoute  by remember(route) { mutableStateOf(route) }
    var passengers    by remember { mutableStateOf(1) }
    var selectedClass by remember { mutableStateOf(FareClassRd.SECOND) }
    val bellAlerts    = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
    var bellTarget    by remember { mutableStateOf<Pair<String, Int>?>(null) }  // (stationName, timeMins)

    val totalDistKm = remember(currentRoute) { currentRoute.legs.sumOf { legDistanceKm(it.fromCode, it.toCode, it.line) } }
    val fareResult  = remember(currentRoute.from.code, currentRoute.to.code, totalDistKm) {
        calculateMlFareByDistance(currentRoute.from, currentRoute.to, totalDistKm)
    }
    val openMap = { val r = currentRoute; onDismiss(); onSeeOnMap(r) }   // the option shown now, not the one first tapped

    BackHandler(onBack = onDismiss)
    Box(modifier = Modifier.fillMaxSize().background(RdBg)) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Top bar: round back button + centred title (iOS inline navigation title)
            Box(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.align(Alignment.CenterStart).size(44.dp).clip(CircleShape).background(Color.White)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.cancel, tint = RdNavy, modifier = Modifier.size(22.dp))
                }
                Text(tr("ml.r.title"), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = RdNavy)
            }

            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                JourneySummaryCard(currentRoute, totalDistKm, lang, s, openMap)
                if (options.size > 1) {
                    RouteOptionsSection(options, currentRoute, lang) { currentRoute = it }
                }
                RouteTimelineCard(
                    route      = currentRoute,
                    s          = s,
                    lang       = lang,
                    bellAlerts = bellAlerts,
                    onOpenTrain = openMap,
                    onBellTap  = { name, timeMins -> bellTarget = name to timeMins }
                )
                InlineFareSection(
                    result        = fareResult,
                    selectedClass = selectedClass,
                    onClassChange = { selectedClass = it },
                    passengers    = passengers,
                    onPaxChange   = { passengers = it },
                    s             = s
                )
                AdBannerCarousel(isPro = isPro)
                Text(s.mlFareApprox, fontSize = 10.sp, color = RdZinc400, lineHeight = 14.sp)
                Spacer(Modifier.height(110.dp))   // clear the floating tab bar
            }
        }
    }

    bellTarget?.let { (stationName, stationMins) ->
        BellAlertPickerSheet(
            stationName  = stationName,
            stationMins  = stationMins,
            alreadySet   = bellAlerts[stationName],
            onConfirm    = { mins -> bellAlerts.clear(); bellAlerts[stationName] = mins; bellTarget = null },
            onDismiss    = { bellTarget = null }
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Journey summary (navy gradient card)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun JourneySummaryCard(route: MlRouteOption, distKm: Double, lang: String, s: AppStrings, onSeeOnMap: () -> Unit) {
    val legs      = route.legs
    val estimated = legs.any { it.trainNumber == null }
    val lastLeg   = legs.lastOrNull()
    val lastLt    = lastLeg?.let { remember(it) { legTrain(it.trainNumber, it.fromCode, it.toCode) } }
    val lastArr   = lastLeg?.let { legArrivalMins(lastLt, lastLt?.arr?.rem(1440) ?: it.arrivalMins, it.delayMinutes ?: 0) }
    val arrival   = lastArr?.let { (if (estimated) "~" else "") + com.yatrain.app.i18n.AndroidExtraStrings.clock(it, lang) } ?: "--"
    // A running delay shifts departure and arrival alike. The timetable's own times when it has the trains.
    val firstLt   = legs.firstOrNull()?.let { remember(it) { legTrain(it.trainNumber, it.fromCode, it.toCode) } }
    val duration  = if (firstLt != null && lastLt != null) ((lastLt.arr - firstLt.dep) % 1440 + 1440) % 1440 else route.totalMins
    // A fast train's halts, not every station it runs past.
    val hops      = legs.sumOf { legTrain(it.trainNumber, it.fromCode, it.toCode)?.hops ?: (legStations(it).size - 1) }
    val via       = route.interchanges().joinToString(", ") { StationNameL10n.name(it, lang) }
    val changes   = when (route.interchangeCount) {
        0    -> tr("ml.r.direct")
        1    -> trf("ml.changes_at_1", via)
        else -> trf("ml.changes_at_n", route.interchangeCount, via)
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF173573), Color(0xFF13264D))))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(tr("ml.r.your_journey"), fontSize = 10.sp, fontWeight = FontWeight.Bold,
            letterSpacing = if (lang == "en") 2.sp else 0.sp, color = Color.White.copy(0.7f))
        Text("${StationNameL10n.name(route.from.name, lang, route.from.code)} → ${StationNameL10n.name(route.to.name, lang, route.to.code)}",
            fontSize = 22.sp, fontWeight = FontWeight.Black, color = Color.White, lineHeight = 28.sp)
        Row(Modifier.fillMaxWidth()) {
            SummaryStat(tr("ml.r.leaves"), legs.firstOrNull()?.let { com.yatrain.app.i18n.AndroidExtraStrings.clock(it.departureMins, lang) } ?: "--", lang, Modifier.weight(1f))
            SummaryStat(tr("ml.r.arrives"), arrival, lang, Modifier.weight(1f))
            SummaryStat(tr("ml.r.travel"), durationText(duration), lang, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            legs.forEachIndexed { i, leg ->
                if (i > 0) Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Color.White.copy(0.6f), modifier = Modifier.size(12.dp))
                LinePill(leg.line, s)
            }
        }
        Text("$changes · ${stopsText(hops)} · ${"%.1f".format(distKm)} ${com.yatrain.app.i18n.AndroidExtraStrings.t("km", lang)}",
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White.copy(0.85f))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
                .clickable(onClick = onSeeOnMap).padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Map, null, tint = RdNavy, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("ml.r.show_map"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = RdNavy)
        }
    }
}

@Composable
private fun SummaryStat(label: String, value: String, lang: String, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = if (lang == "en") 1.2.sp else 0.sp,
            color = Color.White.copy(0.6f))
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
    }
}

@Composable
private fun LinePill(line: MlLine, s: AppStrings, vertical: Int = 4) {
    Text(line.displayNameStr(s), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(line.lineColor()).padding(horizontal = 8.dp, vertical = vertical.dp))
}

// ─────────────────────────────────────────────────────────────────────────────
//  Route options (horizontal cards)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RouteOptionsSection(options: List<MlRouteOption>, current: MlRouteOption, lang: String, onSelect: (MlRouteOption) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("ml.r.options"), fontSize = 10.sp, fontWeight = FontWeight.Bold,
            letterSpacing = if (lang == "en") 1.5.sp else 0.sp, color = RdZinc500)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val firstChanges = options.first().interchangeCount
            options.forEachIndexed { i, o ->
                val on    = o == current
                val via   = o.interchanges().joinToString(", ") { StationNameL10n.name(it, lang) }
                val label = tr(when {
                    i == 0 -> "ml.r.recommended"
                    o.interchangeCount < firstChanges -> "ml.r.fewer_changes"
                    else -> "ml.r.alternative"
                })
                val viaText = when (o.interchangeCount) {
                    0    -> tr("ml.r.direct")
                    1    -> trf("ml.r.via_1", via)
                    else -> trf("ml.r.via_n", o.interchangeCount, via)
                }
                Column(
                    Modifier.width(190.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (on) RdNavy else Color.White)
                        .border(if (on) 0.dp else 1.dp, if (on) Color.Transparent else RdZinc200, RoundedCornerShape(14.dp))
                        .clickable { onSelect(o) }.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White.copy(0.8f) else RdOrange)
                    Text(trf("ml.approx_min", o.totalMins), fontSize = 16.sp, fontWeight = FontWeight.Black,
                        color = if (on) Color.White else RdNavy)
                    Text(viaText, fontSize = 11.sp, color = if (on) Color.White.copy(0.85f) else RdZinc500,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        o.legs.forEach { l -> Box(Modifier.size(18.dp, 5.dp).clip(RoundedCornerShape(50)).background(l.line.lineColor())) }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Route timeline
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun RouteTimelineCard(
    route:       MlRouteOption,
    s:           AppStrings,
    lang:        String,
    bellAlerts:  Map<String, Int>,
    onOpenTrain: () -> Unit,
    onBellTap:   (stationName: String, stationTimeMins: Int) -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White)
            .border(1.dp, RdZinc200, RoundedCornerShape(18.dp)).padding(16.dp)
    ) {
        Text(tr("ml.r.route"), fontSize = 10.sp, fontWeight = FontWeight.Bold,
            letterSpacing = if (lang == "en") 1.5.sp else 0.sp, color = RdZinc500,
            modifier = Modifier.padding(bottom = 10.dp))
        val legs = route.legs
        val walks = route.segments.filterIsInstance<MlRouteSegment.Walk>()
        legs.forEachIndexed { i, leg ->
            key(route.hashCode(), i) {
                if (i > 0) InterchangeRow(prev = legs[i - 1], next = leg, walk = walks.getOrNull(i - 1)?.info, s = s, lang = lang)
                LegView(leg, i == 0, i == legs.lastIndex, s, lang, bellAlerts, onOpenTrain, onBellTap)
            }
        }
    }
}

@Composable
private fun LegView(
    leg: MlRouteLeg, isFirst: Boolean, isLast: Boolean, s: AppStrings, lang: String,
    bellAlerts: Map<String, Int>, onOpenTrain: () -> Unit, onBellTap: (String, Int) -> Unit
) {
    val color    = leg.line.lineColor()
    val est      = leg.trainNumber == null
    val delay    = leg.delayMinutes ?: 0
    val stations = remember(leg) { legStations(leg) }
    val mid      = stations.drop(1).dropLast(1)
    var open     by remember(leg) { mutableStateOf(true) }
    val sn: (String) -> String = { StationNameL10n.name(it, lang) }
    // The train on the bundled timetable: exact times, its halts only, and the moving-train timeline.
    val lt       = remember(leg) { legTrain(leg.trainNumber, leg.fromCode, leg.toCode) }
    val depMins  = lt?.dep?.rem(1440) ?: leg.departureMins
    val arrMins  = legArrivalMins(lt, lt?.arr?.rem(1440) ?: leg.arrivalMins, delay)

    val runs by com.yatrain.app.services.live.TrainPositions.runs.collectAsState()
    val timelineOpen = open && lt != null
    // Board — when the timeline is open its stations (board to get-off) sit on the leg's rail instead.
    if (!timelineOpen) StationNode(
        name = StationNameL10n.name(leg.fromName, lang, leg.fromCode),
        time = (if (est) "~" else "") + com.yatrain.app.i18n.AndroidExtraStrings.clock(depMins, lang),
        detail = tr("ml.r.board") + (if (leg.platform > 0) " · " + trf("ml.r.platform", leg.platform.toString()) else ""),
        color = color, big = isFirst, bellSet = false, onBell = null
    )
    // Ride: coloured rail on the left, details on the right
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(20.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(color))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                LinePill(leg.line, s, vertical = 3)
                Text(trf("ml.r.towards", sn(leg.terminus?.takeIf { it.isNotBlank() } ?: legTowards(leg.fromCode, leg.toCode, leg.line))),   // the train's own terminus when known
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RdZinc700,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                leg.isFast?.let { fast ->
                    Text(tr(if (fast) "ml.r.fast" else "ml.r.slow"), fontSize = 9.sp, fontWeight = FontWeight.Black, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(if (fast) RdGreen else Color(0xFF9CA3AF))
                            .padding(horizontal = 5.dp, vertical = 2.dp))
                }
            }
            val no = leg.trainNumber
            if (no != null) {
                Row(Modifier.clickable(onClick = onOpenTrain), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Filled.Tram, null, tint = RdBlue, modifier = Modifier.size(14.dp))
                    Text(leg.terminus?.let { trf("ml.r.train_to", no, sn(it)) } ?: trf("ml.r.train", no),
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = RdBlue)
                    // With the live timeline open, its own delay is the one shown (no second, older figure).
                    if (delay > 0 && !(open && lt != null && runs[lt.no] != null)) Text("+" + trf("ml.r.min", delay), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = RdBlue, modifier = Modifier.size(14.dp))
                }
            } else {
                Text(tr("ml.r.no_listing"), fontSize = 11.sp, color = RdZinc500)
            }
            val canOpen = mid.isNotEmpty() || lt != null
            Row(
                Modifier.then(if (canOpen) Modifier.clickable { open = !open } else Modifier),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("${stopsText(lt?.hops ?: (stations.size - 1))} · ${trf("ml.r.min", lt?.let { it.arr - it.dep } ?: leg.travelMins)} · ${"%.1f".format(legDistanceKm(leg.fromCode, leg.toCode, leg.line))} ${com.yatrain.app.i18n.AndroidExtraStrings.t("km", lang)}",
                    fontSize = 12.sp, color = RdZinc500)
                if (canOpen) Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null,
                    tint = RdZinc400, modifier = Modifier.size(16.dp))
            }
            if (open && lt == null) {
                Column(Modifier.padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    mid.forEachIndexed { k, st ->
                        val eta = leg.departureMins + ((leg.arrivalMins - leg.departureMins) * (k + 1f) / (mid.size + 1f)).toInt() + delay
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(8.dp).border(2.dp, color, CircleShape))
                            Text(sn(st), fontSize = 12.sp, color = RdZinc700, modifier = Modifier.weight(1f))
                            Text("~" + com.yatrain.app.i18n.AndroidExtraStrings.clock(eta, lang), fontSize = 11.sp, color = RdZinc400)
                            BellIcon(bellAlerts.containsKey(st), 18.dp) { onBellTap(st, eta) }
                        }
                    }
                }
            }
        }
    }
    if (timelineOpen && lt != null) {
        // The same timeline as the train card, on the leg's own rail: every halt from board to get-off,
        // platforms, live times and the moving train.
        TrainTimeline(
            TimelineSpec(lt.no, MumbaiTimetable.startMidnight(lt.no, lt.board, legBoardMs(depMins)),
                board = lt.board, alight = lt.alight, segment = true, knownDelay = delay, rail = color),
            onAlert = { name, due -> onBellTap(name, istMinuteOfDay(due)) },
            hasAlert = { bellAlerts.containsKey(it) })
        return
    }
    // Alight
    StationNode(
        name = StationNameL10n.name(leg.toName, lang, leg.toCode),
        time = (if (est) "~" else "") + com.yatrain.app.i18n.AndroidExtraStrings.clock(arrMins, lang),
        detail = tr(if (isLast) "ml.r.arrive" else "ml.r.get_off"),
        color = color, big = isLast,
        bellSet = bellAlerts.containsKey(leg.toName), onBell = { onBellTap(leg.toName, arrMins) }
    )
}

@Composable
private fun StationNode(name: String, time: String, detail: String, color: Color, big: Boolean, bellSet: Boolean, onBell: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White).border(if (big) 5.dp else 3.dp, color, CircleShape))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(name, fontSize = if (big) 16.sp else 14.sp, fontWeight = FontWeight.Bold, color = RdNavy)
            Text(detail, fontSize = 11.sp, color = RdZinc500)
        }
        Text(time, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = RdNavy)
        if (onBell != null) BellIcon(bellSet, 20.dp, onBell)
    }
}

@Composable
private fun BellIcon(set: Boolean, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Icon(
        if (set) Icons.Filled.Notifications else Icons.Outlined.NotificationsNone, null,
        tint = if (set) RdOrange else RdZinc400,
        modifier = Modifier.size(size + 8.dp).clip(CircleShape).clickable(onClick = onClick).padding(4.dp)
    )
}

@Composable
private fun InterchangeRow(prev: MlRouteLeg, next: MlRouteLeg, walk: MlWalk?, s: AppStrings, lang: String) {
    val walkMins = walk?.walkMins ?: 3
    val wait = maxOf(0, ((next.departureMins - (prev.arrivalMins + (prev.delayMinutes ?: 0))) % 1440 + 1440) % 1440 - walkMins)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(12.dp))
            .background(RdOrange.copy(alpha = 0.08f)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top
    ) {
        Icon(Icons.AutoMirrored.Filled.DirectionsWalk, null, tint = RdOrange, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(trf("ml.r.change_at", StationNameL10n.name(next.fromName, lang, next.fromCode)),
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = RdOrange)
            Text(trf("ml.r.walk", walkMins, next.line.displayNameStr(s)) + " · " + trf("ml.r.wait", wait),
                fontSize = 11.sp, color = RdZinc600)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Bell Arrival Alert Picker Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BellAlertPickerSheet(
    stationName: String,
    stationMins: Int,
    alreadySet:  Int?,
    onConfirm:   (Int) -> Unit,
    onDismiss:   () -> Unit
) {
    val context   = LocalContext.current
    val s         = LocalStrings.current
    var selected  by remember { mutableStateOf(alreadySet ?: 5) }
    val options   = listOf(5, 10, 15, 30)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState       = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor   = Color.White,
        dragHandle       = { BottomSheetDefaults.DragHandle(color = Color(0xFFCBD5E1)) }
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(AppOrange.copy(0.10f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Notifications, null, tint = AppOrange, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(s.arrivalAlert, fontSize = 20.sp, fontWeight = FontWeight.Black, color = AppNavy)
            Text(StationNameL10n.name(stationName, s.langCode), fontSize = 14.sp, color = Color(0xFF6B7280))
            Spacer(Modifier.height(20.dp))
            Text(s.wakeMeBeforeArrival, fontSize = 10.sp, letterSpacing = 1.2.sp, fontWeight = FontWeight.Bold, color = Color(0xFF9CA3AF))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { mins ->
                    val sel = mins == selected
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (sel) AppNavy else Color(0xFFF1F5F9))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { selected = mins }
                        .padding(vertical = 14.dp), contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$mins", fontSize = 20.sp, fontWeight = FontWeight.Black, color = if (sel) Color.White else AppNavy)
                            Text(s.minLabel, fontSize = 11.sp, color = if (sel) Color.White.copy(0.75f) else Color(0xFF9CA3AF))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick  = {
                    // One-time alarm for THIS journey (not a daily repeat): minutes until the
                    // train reaches the stop, minus the chosen lead. Shares the app's single
                    // "get off" alarm slot, so a new bell replaces the previous one.
                    val now   = currentDayMinutes()
                    val delta = ((stationMins - now) % 1440 + 1440) % 1440
                    if (delta > 1440 - 90) {
                        android.widget.Toast.makeText(context, com.yatrain.app.i18n.AndroidExtraStrings.t("stop_passed", s.langCode), android.widget.Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } else {
                        val trigger = maxOf(System.currentTimeMillis() + 5_000L,
                            System.currentTimeMillis() + (delta - selected) * 60_000L)
                        val id = "rd-$stationName-$stationMins"
                        val res = com.yatrain.app.services.local.LocalArrivalAlarms.schedule(
                            context, id, stationName, selected, "timetable", trigger)
                        if (res == "inexact") com.yatrain.app.services.live.ExactAlarms.askIfNeeded(context)
                        onConfirm(selected)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape    = RoundedCornerShape(16.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = AppOrange)
            ) {
                Icon(Icons.Filled.Notifications, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${s.setAlertMin} $selected ${s.minLabel}", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(s.cancel, fontSize = 14.sp, color = Color(0xFF9CA3AF))
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Inline Fare Section
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun InlineFareSection(
    result:        MlFareResult?,
    selectedClass: FareClassRd,
    onClassChange: (FareClassRd) -> Unit,
    passengers:    Int,
    onPaxChange:   (Int) -> Unit,
    s:             AppStrings
) {
    val baseFares = result?.let {
        when (selectedClass) {
            FareClassRd.SECOND -> it.second
            FareClassRd.FIRST  -> it.first
            FareClassRd.AC     -> it.ac
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(s.mlFareHeader, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold, color = AppOrange)
                if (result != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (result.isCidco) {
                            Box(modifier = Modifier.clip(RoundedCornerShape(50.dp)).background(Color(0xFF0077B6).copy(0.10f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                                Text(s.mlFareCidcoZone, fontSize = 11.sp, color = Color(0xFF0077B6))
                            }
                        }
                        Text("~${"%.1f".format(result.distanceKm)} ${com.yatrain.app.i18n.AndroidExtraStrings.t("km", s.langCode)}", fontSize = 13.sp, color = Color(0xFF6B7280))
                    }
                }
            }

            if (result == null || baseFares == null) {
                // Unavailable state
                Box(
                    modifier         = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(s.mlFareUnavailable, fontSize = 13.sp, color = Color(0xFF9CA3AF))
                }
            } else {
                // Class selector
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(FareClassRd.SECOND to s.mlFare2ndClass, FareClassRd.FIRST to s.mlFare1stClass, FareClassRd.AC to s.mlFareAcLocal).forEach { (cls, label) ->
                        val isSel = selectedClass == cls
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) AppNavy else Color(0xFFF5F7FA))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClassChange(cls) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = if (isSel) Color.White else Color(0xFF6B7280))
                        }
                    }
                }

                // Fare grid
                Row(modifier = Modifier.fillMaxWidth()) {
                    FareCellInline(s.mlFareSingle,    baseFares.single,    Modifier.weight(1f))
                    FareCellInline(s.mlFareReturn,    baseFares.ret,       Modifier.weight(1f))
                    FareCellInline(s.mlFareMonthly,   baseFares.monthly,   Modifier.weight(1f))
                    FareCellInline(s.mlFareQuarterly, baseFares.quarterly, Modifier.weight(1f))
                }

                HorizontalDivider(color = Color(0xFFECEEF1))
                Text(s.mlFareApprox, fontSize = 10.sp, color = Color(0xFF9CA3AF), lineHeight = 14.sp)
            }
        }
    }

    Spacer(Modifier.height(8.dp))

    // Passengers counter — iOS-style combined pill
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(tr("ml.r.passengers"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Combined [−|+] pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(Color(0xFFF0F2F5))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp, 40.dp)
                                .clickable(
                                    enabled           = passengers > 1,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication        = null
                                ) { if (passengers > 1) onPaxChange(passengers - 1) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("−", fontSize = 20.sp, color = if (passengers > 1) AppNavy else Color(0xFFD1D5DB))
                        }
                        Box(Modifier.width(1.dp).height(20.dp).background(Color(0xFFD1D5DB)))
                        Box(
                            modifier = Modifier
                                .size(44.dp, 40.dp)
                                .clickable(
                                    enabled           = passengers < 9,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication        = null
                                ) { if (passengers < 9) onPaxChange(passengers + 1) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", fontSize = 20.sp, color = if (passengers < 9) AppNavy else Color(0xFFD1D5DB))
                        }
                    }
                }
                // Count outside pill
                Text("$passengers", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppNavy)
            }
        }
    }

    if (result != null) {
        Spacer(Modifier.height(8.dp))

        // All-class single-journey totals
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    TotalCell(trf("ml.r.total", tr("ml.r.cls_2nd")), result.second.single * passengers, Modifier.weight(1f))
                    TotalCell(trf("ml.r.total", tr("ml.r.cls_1st")), result.first.single  * passengers, Modifier.weight(1f))
                    TotalCell(trf("ml.r.total", tr("ml.r.cls_ac")), result.ac.single     * passengers, Modifier.weight(1f))
                }
                Text(
                    if (passengers == 1) tr("ml.r.total_note_1") else trf("ml.r.total_note_n", passengers),
                    fontSize   = 10.sp,
                    color      = Color(0xFF9CA3AF),
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun FareCellInline(label: String, amount: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("₹$amount", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppNavy)
        Text(label, fontSize = 10.sp, color = Color(0xFF9CA3AF))
    }
}

@Composable
private fun PaxButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) Color(0xFFF0F2F5) else Color(0xFFF8F9FA))
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 18.sp, color = if (enabled) AppNavy else Color(0xFFD1D5DB))
    }
}

@Composable
private fun TotalCell(label: String, amount: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("₹$amount", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppNavy)
        Text(label, fontSize = 10.sp, color = Color(0xFF9CA3AF))
    }
}

