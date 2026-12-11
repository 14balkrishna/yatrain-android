package com.yatrain.app.ui.screens.search

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.AppStrings
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.AppOrange
import com.yatrain.app.ui.theme.LedFontFamily

private enum class FareClassRd { SECOND, FIRST, AC }

// String constants used in this screen (not in AppStrings to avoid DEX register limit)
private const val STR_YOUR_JOURNEY    = "YOUR JOURNEY"
private const val STR_LEAVES          = "LEAVES"
private const val STR_ARRIVES         = "ARRIVES"
private const val STR_TRAVEL          = "TRAVEL"
private const val STR_ROUTE           = "ROUTE"
private const val STR_BOARD           = "Board"
private const val STR_ALIGHT          = "Alight"
private const val STR_ARRIVE          = "Arrive"
private const val STR_YOUR_DEST       = "your destination"
private const val STR_TOWARDS         = "towards"
private const val STR_SHOW_ON_MAP     = "Show this route on the map"
private const val STR_GET_THERE_FROM  = "GET THERE FROM"
private const val STR_RIDE_NOTE       = "Ride links open partner apps. Yatrain may earn a commission."
private const val STR_TOTALS_NOTE     = "Total single-journey · one ticket covers all changes"
private fun waitStr(mins: Int, minUnit: String) = "wait $mins $minUnit"
private fun formatMins(mins: Int): String = when {
    mins < 60      -> "${mins}m"
    mins % 60 == 0 -> "${mins / 60}h"
    else           -> "${mins / 60}h ${mins % 60}m"
}

private fun MlLine.lineColor(): Color = when (this) {
    MlLine.WESTERN -> Color(0xFF1f9d55)   // green — matches iOS Western line
    MlLine.CENTRAL -> Color(0xFF7B68EE)
    MlLine.HARBOUR -> Color(0xFF00ACC1)
}

private fun MlLine.displayNameStr(s: AppStrings): String = when (this) {
    MlLine.WESTERN -> s.mlLineWestern
    MlLine.CENTRAL -> s.mlLineCentral
    MlLine.HARBOUR -> s.mlLineHarbour
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MlRouteDetailSheet(
    route:         MlRouteOption,
    nowMins:       Int,
    onDismiss:     () -> Unit,
    onSeeOnMap:    () -> Unit = {},
    onPlanJourney: () -> Unit = {}
) {
    val s       = LocalStrings.current
    val context = LocalContext.current

    var passengers    by remember { mutableStateOf(1) }
    var selectedClass by remember { mutableStateOf(FareClassRd.SECOND) }
    val bellAlerts    = remember { androidx.compose.runtime.mutableStateMapOf<String, Int>() }
    var bellTarget    by remember { mutableStateOf<Pair<String, Int>?>(null) }  // (stationName, timeMins)

    // Sum actual leg distances so cross-line fares are based on real rail km, not endpoint haversine
    val totalDistKm = remember(route) { route.legs.sumOf { legDistanceKm(it.fromCode, it.toCode, it.line) } }
    val fareResult  = remember(route.from.code, route.to.code, totalDistKm) {
        calculateMlFareByDistance(route.from, route.to, totalDistKm)
    }
    val arrivalMins = route.firstDepartureMins + route.totalMins
    val leavesStr   = minsTo12h(route.firstDepartureMins)
    val arrivesStr  = minsTo12h(arrivalMins)
    val totalStops  = route.legs.sumOf { leg -> stopsBetween(leg.fromCode, leg.toCode, leg.line) }
    val changeAt    = if (route.interchangeCount == 1) {
        (route.segments.firstOrNull { it is MlRouteSegment.Walk } as? MlRouteSegment.Walk)?.info?.toName
    } else null

    BackHandler(onBack = onDismiss)
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFFF0F2F5))) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // Top navigation bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFFF0F2F5))
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = AppNavy)
                }
                Text(
                    STR_YOUR_JOURNEY,
                    fontFamily    = LedFontFamily,
                    fontSize      = 13.sp,
                    fontWeight    = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    color         = AppNavy
                )
            }

            Column(modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 40.dp)) {
                // 1. Journey summary (dark navy card, includes map button)
                JourneySummaryCard(
                    route = route, leavesStr = leavesStr, arrivesStr = arrivesStr,
                    totalMins = route.totalMins, totalStops = totalStops,
                    distKm = totalDistKm, changeAt = changeAt, s = s,
                    onSeeOnMap = { onDismiss(); onSeeOnMap() }
                )

                Spacer(Modifier.height(10.dp))

                // 2. Route timeline (white card)
                RouteTimelineCard(
                    route      = route,
                    s          = s,
                    bellAlerts = bellAlerts,
                    onBellTap  = { name, timeMins -> bellTarget = name to timeMins }
                )

                Spacer(Modifier.height(10.dp))

                // 3. Fare section (always shown; falls back to unavailable message)
                InlineFareSection(
                    result        = fareResult,
                    selectedClass = selectedClass,
                    onClassChange = { selectedClass = it },
                    passengers    = passengers,
                    onPaxChange   = { passengers = it },
                    s             = s
                )
                Spacer(Modifier.height(20.dp))

                // 4. Last-mile
                LastMileSection(toStation = route.to, s = s, context = context)

                Spacer(Modifier.height(16.dp))

                // Fare disclaimer
                Text(
                    s.mlFareApprox,
                    fontFamily = LedFontFamily,
                    fontSize   = 10.sp,
                    color      = Color(0xFF9CA3AF),
                    lineHeight = 14.sp
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Bell arrival-alert picker sheet
    bellTarget?.let { (stationName, stationMins) ->
        BellAlertPickerSheet(
            stationName  = stationName,
            stationMins  = stationMins,
            alreadySet   = bellAlerts[stationName],
            onConfirm    = { mins -> bellAlerts[stationName] = mins; bellTarget = null },
            onDismiss    = { bellTarget = null }
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Journey Summary Card
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun JourneySummaryCard(
    route:      MlRouteOption,
    leavesStr:  String,
    arrivesStr: String,
    totalMins:  Int,
    totalStops: Int,
    distKm:     Double,
    changeAt:   String?,
    s:          AppStrings,
    onSeeOnMap: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppNavy)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column {
            Text(
                STR_YOUR_JOURNEY,
                fontFamily    = LedFontFamily,
                fontSize      = 10.sp,
                letterSpacing = 1.8.sp,
                color         = Color.White.copy(alpha = 0.45f)
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    route.from.name,
                    fontFamily = LedFontFamily, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = Color.White, maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text("  →  ", fontFamily = LedFontFamily, fontSize = 16.sp, color = Color.White.copy(0.4f))
                Text(
                    route.to.name,
                    fontFamily = LedFontFamily, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    color = Color.White, maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                SummaryTimeCell(STR_LEAVES,  leavesStr,          Modifier.weight(1f))
                SummaryTimeCell(STR_ARRIVES, arrivesStr,         Modifier.weight(1f))
                SummaryTimeCell(STR_TRAVEL,  formatMins(totalMins), Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                route.legs.map { it.line }.distinct().forEach { LineBadgeOnNavy(it, s) }
            }
            Spacer(Modifier.height(10.dp))
            val parts = buildList<String> {
                when {
                    route.interchangeCount == 0 -> add("Direct")
                    changeAt != null            -> add("1 change at $changeAt")
                    else                        -> add("${route.interchangeCount} changes")
                }
                if (totalStops > 0) add("$totalStops stops")
                add("${"%.1f".format(distKm)} km")
            }
            Text(parts.joinToString(" · "), fontFamily = LedFontFamily, fontSize = 13.sp, color = Color.White.copy(0.65f))
            Spacer(Modifier.height(16.dp))
            Button(
                onClick  = onSeeOnMap,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape    = RoundedCornerShape(12.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = AppNavy)
            ) {
                Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(STR_SHOW_ON_MAP, fontFamily = LedFontFamily, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SummaryTimeCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, fontFamily = LedFontFamily, fontSize = 10.sp, letterSpacing = 1.sp, color = Color.White.copy(0.45f))
        Spacer(Modifier.height(4.dp))
        Text(value, fontFamily = LedFontFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
private fun LineBadgeOnNavy(line: MlLine, s: AppStrings) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(line.lineColor())
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(line.displayNameStr(s), fontFamily = LedFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Route Timeline Card
// ─────────────────────────────────────────────────────────────────────────────

private val RAIL_COL_W = 24.dp

@Composable
private fun RouteTimelineCard(
    route:       MlRouteOption,
    s:           AppStrings,
    bellAlerts:  Map<String, Int> = emptyMap(),
    onBellTap:   (stationName: String, stationTimeMins: Int) -> Unit = { _, _ -> }
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column {
            Text(
                STR_ROUTE,
                fontFamily    = LedFontFamily,
                fontSize      = 10.sp,
                letterSpacing = 1.8.sp,
                fontWeight    = FontWeight.Bold,
                color         = Color(0xFF6B7280)
            )
            Spacer(Modifier.height(16.dp))

            val segments   = route.segments
            val lastSegIdx = segments.lastIndex

            segments.forEachIndexed { idx, seg ->
                androidx.compose.runtime.key(idx) {
                    when (seg) {
                        is MlRouteSegment.Train -> {
                            val leg       = seg.leg
                            val lineColor = leg.line.lineColor()
                            val lineName  = leg.line.displayNameStr(s)
                            val towards   = terminusName(leg.fromCode, leg.toCode, leg.line)
                            val distKm    = legDistanceKm(leg.fromCode, leg.toCode, leg.line)
                            val isLastLeg = idx == lastSegIdx
                            val allSt     = stationsBetween(leg.fromCode, leg.toCode, leg.line)
                            val midSt     = remember(allSt) { allSt.drop(1).dropLast(1) }
                            var showStops by remember { mutableStateOf(false) }

                            // 1. Origin station (no bell — user is boarding)
                            RailOriginDestRow(
                                name       = leg.fromName,
                                timeStr    = leg.departureStr,
                                label      = if (leg.platform > 0) "$STR_BOARD · Platform ${leg.platform}" else "$STR_BOARD · $lineName",
                                lineColor  = lineColor,
                                lineBefore = false,
                                lineAfter  = true,
                                bellSet    = false,
                                onBell     = null
                            )

                            // 2. Direction/speed info
                            RailLineInfoRow(lineName, towards, leg.isFast, lineColor)

                            // 2b. Train number + delay (when known from live data)
                            if (leg.trainNumber != null) {
                                RailTrainNumberRow(leg.trainNumber, leg.delayMinutes, lineColor)
                            }

                            // 3. Stops toggle
                            RailStopsToggle(
                                stops    = midSt.size,
                                mins     = leg.travelMins,
                                distKm   = distKm,
                                expanded = showStops,
                                onToggle = { showStops = !showStops },
                                lineColor = lineColor
                            )

                            // 4. Intermediate stops (expanded by default)
                            if (showStops) {
                                midSt.forEachIndexed { i, stName ->
                                    val frac      = (i + 1f) / (midSt.size + 1f)
                                    val approxMin = leg.departureMins + ((leg.arrivalMins - leg.departureMins) * frac).toInt()
                                    RailIntermediateStop(
                                        name      = stName,
                                        timeStr   = "~${minsTo12h(approxMin)}",
                                        lineColor = lineColor,
                                        bellSet   = bellAlerts.containsKey(stName),
                                        onBell    = { onBellTap(stName, approxMin) }
                                    )
                                }
                            }

                            // 5. Destination station (with bell)
                            RailOriginDestRow(
                                name       = leg.toName,
                                timeStr    = "~${leg.arrivalStr}",
                                label      = if (isLastLeg) "$STR_ARRIVE · $STR_YOUR_DEST" else "$STR_ALIGHT · change here",
                                lineColor  = lineColor,
                                lineBefore = true,
                                lineAfter  = false,
                                bellSet    = bellAlerts.containsKey(leg.toName),
                                onBell     = { onBellTap(leg.toName, leg.arrivalMins) }
                            )
                        }
                        is MlRouteSegment.Walk -> {
                            val walk        = seg.info
                            val prevArrival = (segments.getOrNull(idx - 1) as? MlRouteSegment.Train)?.leg?.arrivalMins ?: 0
                            val nextDep     = (segments.getOrNull(idx + 1) as? MlRouteSegment.Train)?.leg?.departureMins ?: 0
                            val waitMins    = maxOf(0, nextDep - prevArrival - walk.walkMins)
                            Spacer(Modifier.height(6.dp))
                            InterchangeCard(atStation = walk.toName, walkMins = walk.walkMins, waitMins = waitMins, minUnit = s.mlMinUnit, changeAt = s.mlChangeAt)
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailOriginDestRow(
    name: String, timeStr: String, label: String, lineColor: Color,
    lineBefore: Boolean, lineAfter: Boolean,
    bellSet: Boolean, onBell: (() -> Unit)?
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RAIL_COL_W), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (lineBefore) Box(Modifier.width(2.dp).height(10.dp).background(lineColor))
                Box(Modifier.size(20.dp).border(3.dp, lineColor, CircleShape))
                if (lineAfter)  Box(Modifier.width(2.dp).height(10.dp).background(lineColor))
            }
        }
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, fontFamily = LedFontFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppNavy)
                Text(label, fontFamily = LedFontFamily, fontSize = 12.sp, color = Color(0xFF6B7280))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(timeStr, fontFamily = LedFontFamily, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
                if (onBell != null) {
                    IconButton(onClick = onBell, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector        = if (bellSet) Icons.Filled.Notifications else Icons.Outlined.NotificationsNone,
                            contentDescription = "Set arrival alert",
                            tint               = if (bellSet) AppOrange else Color(0xFF9CA3AF),
                            modifier           = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RailLineInfoRow(lineName: String, towards: String, isFast: Boolean?, lineColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RAIL_COL_W), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).height(32.dp).background(lineColor))
        }
        Spacer(Modifier.width(12.dp))
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier              = Modifier.padding(vertical = 4.dp)
        ) {
            Box(Modifier.clip(RoundedCornerShape(50.dp)).background(lineColor).padding(horizontal = 10.dp, vertical = 4.dp)) {
                Text(lineName, fontFamily = LedFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Text(STR_TOWARDS + " " + towards, fontFamily = LedFontFamily, fontSize = 12.sp, color = Color(0xFF6B7280))
            if (isFast != null) {
                Box(Modifier.border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(50.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text(if (isFast) "FAST" else "SLOW", fontFamily = LedFontFamily, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6B7280))
                }
            }
        }
    }
}

@Composable
private fun RailTrainNumberRow(trainNumber: String, delayMins: Int?, lineColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RAIL_COL_W), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).height(28.dp).background(lineColor))
        }
        Spacer(Modifier.width(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(vertical = 2.dp)
        ) {
            Icon(Icons.Outlined.DirectionsRailway, null, tint = Color(0xFF6B7280), modifier = Modifier.size(14.dp))
            Text("Train $trainNumber", fontFamily = LedFontFamily, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF374151))
            if (delayMins != null && delayMins > 0) {
                Text("+$delayMins min", fontFamily = LedFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
            }
            Icon(Icons.Filled.ChevronRight, null, tint = Color(0xFF9CA3AF), modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun RailStopsToggle(stops: Int, mins: Int, distKm: Double, expanded: Boolean, onToggle: () -> Unit, lineColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RAIL_COL_W), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).height(36.dp).background(lineColor))
        }
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier.clickable(onClick = onToggle).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val parts = buildList<String> {
                if (stops > 0) add("$stops ${if (stops == 1) "stop" else "stops"}")
                add("$mins min")
                if (distKm > 0.1) add("${"%.1f".format(distKm)} km")
            }
            Text(parts.joinToString(" · "), fontFamily = LedFontFamily, fontSize = 12.sp, color = Color(0xFF6B7280))
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Color(0xFF9CA3AF), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun RailIntermediateStop(name: String, timeStr: String, lineColor: Color, bellSet: Boolean, onBell: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RAIL_COL_W), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(2.dp).height(8.dp).background(lineColor))
                Box(Modifier.size(12.dp).border(2.dp, lineColor, CircleShape))
                Box(Modifier.width(2.dp).height(8.dp).background(lineColor))
            }
        }
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(name, fontFamily = LedFontFamily, fontSize = 14.sp, color = Color(0xFF374151), modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(timeStr, fontFamily = LedFontFamily, fontSize = 13.sp, color = Color(0xFF6B7280))
                IconButton(onClick = onBell, modifier = Modifier.size(28.dp)) {
                    Icon(
                        if (bellSet) Icons.Filled.Notifications else Icons.Outlined.NotificationsNone,
                        null, tint = if (bellSet) AppOrange else Color(0xFF9CA3AF), modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun InterchangeCard(atStation: String, walkMins: Int, waitMins: Int, minUnit: String, changeAt: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFFFF3E0))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(AppOrange.copy(0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.DirectionsWalk, contentDescription = null, tint = AppOrange, modifier = Modifier.size(20.dp))
        }
        Column {
            Text("$changeAt $atStation", fontFamily = LedFontFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
            Spacer(Modifier.height(2.dp))
            val walkText = buildString {
                append("Walk ~$walkMins $minUnit")
                if (waitMins > 0) append("  ·  ${waitStr(waitMins, minUnit)}")
            }
            Text(walkText, fontFamily = LedFontFamily, fontSize = 12.sp, color = Color(0xFF9C6E00))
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
            Text(stationName, fontSize = 14.sp, color = Color(0xFF6B7280))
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
                    val alarmMins = ((stationMins - selected + 24 * 60) % (24 * 60))
                    com.yatrain.app.services.local.MlDailyAlarms.set(
                        context, alarmMins / 60, alarmMins % 60,
                        "Arriving ${stationName} in ${selected} min"
                    )
                    onConfirm(selected)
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
                Text(s.mlFareHeader, fontFamily = LedFontFamily, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold, color = AppOrange)
                if (result != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (result.isCidco) {
                            Box(modifier = Modifier.clip(RoundedCornerShape(50.dp)).background(Color(0xFF0077B6).copy(0.10f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                                Text(s.mlFareCidcoZone, fontFamily = LedFontFamily, fontSize = 11.sp, color = Color(0xFF0077B6))
                            }
                        }
                        Text("~${"%.1f".format(result.distanceKm)} km", fontFamily = LedFontFamily, fontSize = 13.sp, color = Color(0xFF6B7280))
                    }
                }
            }

            if (result == null || baseFares == null) {
                // Unavailable state
                Box(
                    modifier         = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(s.mlFareUnavailable, fontFamily = LedFontFamily, fontSize = 13.sp, color = Color(0xFF9CA3AF))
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
                            Text(label, fontFamily = LedFontFamily, fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = if (isSel) Color.White else Color(0xFF6B7280))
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
                Text(s.mlFareApprox, fontFamily = LedFontFamily, fontSize = 10.sp, color = Color(0xFF9CA3AF), lineHeight = 14.sp)
            }
        }
    }

    Spacer(Modifier.height(8.dp))

    // Passengers counter — iOS-style combined pill
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(s.passengers, fontFamily = LedFontFamily, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppNavy)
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
                            Text("−", fontFamily = LedFontFamily, fontSize = 20.sp, color = if (passengers > 1) AppNavy else Color(0xFFD1D5DB))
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
                            Text("+", fontFamily = LedFontFamily, fontSize = 20.sp, color = if (passengers < 9) AppNavy else Color(0xFFD1D5DB))
                        }
                    }
                }
                // Count outside pill
                Text("$passengers", fontFamily = LedFontFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AppNavy)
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
                    TotalCell("2nd ${s.mlTotal}", result.second.single * passengers, Modifier.weight(1f))
                    TotalCell("1st ${s.mlTotal}", result.first.single  * passengers, Modifier.weight(1f))
                    TotalCell("AC ${s.mlTotal}",  result.ac.single     * passengers, Modifier.weight(1f))
                }
                val paxWord = if (passengers == 1) "passenger" else "passengers"
                Text(
                    "Total single-journey fare for $passengers $paxWord · one ticket covers all changes",
                    fontFamily = LedFontFamily,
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
        Text("₹$amount", fontFamily = LedFontFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppNavy)
        Text(label, fontFamily = LedFontFamily, fontSize = 10.sp, color = Color(0xFF9CA3AF))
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
        Text(label, fontFamily = LedFontFamily, fontSize = 18.sp, color = if (enabled) AppNavy else Color(0xFFD1D5DB))
    }
}

@Composable
private fun TotalCell(label: String, amount: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("₹$amount", fontFamily = LedFontFamily, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppNavy)
        Text(label, fontFamily = LedFontFamily, fontSize = 10.sp, color = Color(0xFF9CA3AF))
    }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Last-mile section
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun LastMileSection(toStation: MlStation, s: AppStrings, context: android.content.Context) {
    val lat         = toStation.lat
    val lng         = toStation.lng
    val stationName = toStation.name

    Column {
        Text(
            "$STR_GET_THERE_FROM ${stationName.uppercase()}",
            fontFamily    = LedFontFamily,
            fontSize      = 11.sp,
            letterSpacing = 1.2.sp,
            color         = Color(0xFF9CA3AF)
        )
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("Uber",   "https://m.uber.com/ul/?action=setPickup&dropoff[latitude]=$lat&dropoff[longitude]=$lng&dropoff[nickname]=${Uri.encode(stationName)}", Color(0xFF111111)),
                Triple("Ola",    "https://book.olacabs.com/?drop_lat=$lat&drop_lng=$lng&drop_name=${Uri.encode(stationName)}&utm_source=yatrain", Color(0xFF27AE60)),
                Triple("Rapido", "https://rapido.bike/?utm_source=yatrain", Color(0xFFFFB800))
            ).forEach { (label, url, tint) ->
                OutlinedButton(
                    onClick = {
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        catch (e: Exception) { Toast.makeText(context, "Could not open $label", Toast.LENGTH_SHORT).show() }
                    },
                    modifier = Modifier.weight(1f),
                    shape    = RoundedCornerShape(10.dp),
                    border   = BorderStroke(1.dp, tint.copy(alpha = 0.4f)),
                    colors   = ButtonDefaults.outlinedButtonColors(contentColor = tint)
                ) {
                    Text(label, fontFamily = LedFontFamily, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(STR_RIDE_NOTE, fontFamily = LedFontFamily, fontSize = 10.sp, color = Color(0xFF9CA3AF), lineHeight = 14.sp)
    }
}
