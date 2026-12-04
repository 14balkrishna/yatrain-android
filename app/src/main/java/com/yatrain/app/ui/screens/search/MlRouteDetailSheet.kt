package com.yatrain.app.ui.screens.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsTransit
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.AppOrange
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.ui.theme.LedFontFamily

private fun MlLine.color(): Color = when (this) {
    MlLine.WESTERN -> Color(0xFFFF8C00)
    MlLine.CENTRAL -> Color(0xFF7B68EE)
    MlLine.HARBOUR -> Color(0xFF00ACC1)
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
    val s        = LocalStrings.current
    val minsAway = route.firstDepartureMins - nowMins
    val etaText  = if (minsAway <= 0) s.mlDepartingNow.uppercase()
                   else s.mlInMinFmt.format(minsAway).uppercase()
    val etaColor = if (minsAway <= 2) Color(0xFF1B8A4A) else AppOrange

    var showFare by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState       = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor   = if (showFare) AppNavy else Color.White,
        dragHandle = {
            val handleColor = if (showFare) Color.White.copy(alpha = 0.30f) else Color(0xFFD1D5DB)
            Box(
                modifier         = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier.width(36.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(handleColor)
                )
            }
        }
    ) {
        if (showFare) {
            MlFareOverlay(
                from    = route.from,
                to      = route.to,
                onBack  = { showFare = false },
                onClose = onDismiss
            )
        } else {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 36.dp)
            ) {
                // ── Header: line chips + ETA ──────────────────────────────────
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        RouteLineBadge(route.from.line)
                        if (route.interchangeCount > 0) {
                            Text("→", color = Color(0xFF9CA3AF), fontSize = 14.sp, fontFamily = LedFontFamily)
                            route.legs.map { it.line }.distinct().drop(1).forEach { line ->
                                RouteLineBadge(line)
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(etaColor.copy(alpha = 0.12f))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(etaText, fontFamily = LedFontFamily, fontSize = 15.sp, color = etaColor)
                    }
                }

                Spacer(Modifier.height(12.dp))

                // ── Route title ───────────────────────────────────────────────
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(route.from.name, fontFamily = LedFontFamily, fontSize = 26.sp, color = AppNavy)
                    Text("  →  ",          fontFamily = LedFontFamily, fontSize = 20.sp, color = Color(0xFF9CA3AF))
                    Text(route.to.name,    fontFamily = LedFontFamily, fontSize = 26.sp, color = AppNavy)
                }
                Text(
                    buildString {
                        append("${s.mlTotal}: ${route.totalMins} ${s.mlMinUnit}")
                        if (route.interchangeCount > 0)
                            append("  ·  ${route.interchangeCount} ${if (route.interchangeCount > 1) s.mlChanges else s.mlChange}")
                    },
                    fontFamily = LedFontFamily,
                    fontSize   = 15.sp,
                    color      = Color(0xFF6B7280)
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFFF3F4F6))
                Spacer(Modifier.height(16.dp))

                // ── Segments ──────────────────────────────────────────────────
                route.segments.forEach { seg ->
                    when (seg) {
                        is MlRouteSegment.Train -> RouteLegCard(seg.leg)
                        is MlRouteSegment.Walk  -> RouteWalkConnector(seg.info)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Spacer(Modifier.height(16.dp))

                // ── See on Map ────────────────────────────────────────────────
                Button(
                    onClick  = { onDismiss(); onSeeOnMap() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape    = RoundedCornerShape(14.dp),
                    colors   = ButtonDefaults.buttonColors(containerColor = AppNavy, contentColor = Color.White)
                ) {
                    Icon(Icons.Outlined.Map, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.mlSeeOnMap, fontFamily = LedFontFamily, fontSize = 17.sp)
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Check Fare — opens in-app dark overlay
                    Button(
                        onClick  = { showFare = true },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape    = RoundedCornerShape(14.dp),
                        colors   = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF1B8A4A),
                            contentColor   = Color.White
                        )
                    ) {
                        Text(s.mlCheckFares, fontFamily = LedFontFamily, fontSize = 15.sp)
                    }

                    OutlinedButton(
                        onClick  = { onDismiss(); onPlanJourney() },
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape    = RoundedCornerShape(14.dp),
                        border   = androidx.compose.foundation.BorderStroke(1.dp, AppOrange),
                        colors   = ButtonDefaults.outlinedButtonColors(contentColor = AppOrange)
                    ) {
                        Icon(Icons.Outlined.DirectionsTransit, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.mlPlanJourney, fontFamily = LedFontFamily, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteLineBadge(line: MlLine) {
    val color = line.color()
    val s = LocalStrings.current
    val displayName = when (line) {
        MlLine.WESTERN -> s.mlLineWestern
        MlLine.CENTRAL -> s.mlLineCentral
        MlLine.HARBOUR -> s.mlLineHarbour
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(displayName, fontFamily = LedFontFamily, fontSize = 14.sp, color = color)
    }
}

@Composable
private fun RouteLegCard(leg: MlRouteLeg) {
    val lineColor = leg.line.color()
    val s = LocalStrings.current
    val lineDisplayName = when (leg.line) {
        MlLine.WESTERN -> s.mlLineWestern
        MlLine.CENTRAL -> s.mlLineCentral
        MlLine.HARBOUR -> s.mlLineHarbour
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFFF5F7FA))
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column {
            Row(
                modifier              = Modifier.fillMaxWidth(),
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(lineColor.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("$lineDisplayName ${s.mlLineSuffix}", fontFamily = LedFontFamily, fontSize = 13.sp, color = lineColor)
                    }
                    Text("${s.mlPltf} ${leg.platform}", fontFamily = LedFontFamily, fontSize = 14.sp, color = Color(0xFF6B7280))
                    if (leg.isFast != null) {
                        val fastColor = if (leg.isFast) Color(0xFF4FD4FF) else Color(0xFFFFD54F)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50.dp))
                                .background(fastColor.copy(alpha = 0.18f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (leg.isFast) "F" else "S",
                                fontFamily = LedFontFamily,
                                fontSize   = 12.sp,
                                color      = fastColor
                            )
                        }
                    }
                }
                Text("${leg.travelMins} ${s.mlMinUnit}", fontFamily = LedFontFamily, fontSize = 14.sp, color = Color(0xFF9CA3AF))
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(lineColor))
                Text(leg.fromName,     fontFamily = LedFontFamily, fontSize = 19.sp, color = AppNavy,                   modifier = Modifier.weight(1f))
                Text(leg.departureStr, fontFamily = LedFontFamily, fontSize = 22.sp, color = AppOrange)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(start = 4.dp)) {
                    repeat(3) {
                        Spacer(Modifier.height(3.dp))
                        Box(Modifier.width(2.dp).height(5.dp).background(lineColor.copy(0.35f)))
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(lineColor.copy(0.4f)))
                Text(leg.toName,      fontFamily = LedFontFamily, fontSize = 19.sp, color = AppNavy.copy(alpha = 0.7f),    modifier = Modifier.weight(1f))
                Text(leg.arrivalStr,  fontFamily = LedFontFamily, fontSize = 22.sp, color = AppOrange.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun RouteWalkConnector(walk: MlWalk) {
    val s = LocalStrings.current
    Row(
        modifier              = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.DirectionsWalk, contentDescription = null, tint = Color(0xFF9CA3AF), modifier = Modifier.size(18.dp))
        Text(
            "${s.mlWalkTo} ${walk.toName}  ·  ~${walk.walkMins} ${s.mlMinUnit}",
            fontFamily = LedFontFamily,
            fontSize   = 15.sp,
            color      = Color(0xFF6B7280)
        )
    }
}
