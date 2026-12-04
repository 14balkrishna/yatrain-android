package com.yatrain.app.ui.screens.search

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AlarmAdd
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.services.local.MlDailyAlarms
import com.yatrain.app.ui.theme.AppMuted
import com.yatrain.app.ui.theme.AppNavy
import com.yatrain.app.ui.theme.AppOrange
import com.yatrain.app.ui.theme.ButtonGreen
import com.yatrain.app.ui.theme.ButtonGreenLabel
import com.yatrain.app.ui.theme.LedFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MumbaiLocalDetailSheet(
    dep:          MlDeparture,
    fromStation:  MlStation?,
    onDismiss:    () -> Unit,
    onTrackTrain: () -> Unit
) {
    val context  = LocalContext.current
    val s        = LocalStrings.current
    val nowMins  = remember { currentDayMinutes() }
    val minsAway = dep.expectedAtMs?.let { ((it - System.currentTimeMillis()) / 60_000L).toInt() } ?: (dep.departureMins - nowMins)
    val platformLabel = dep.platformText ?: if (dep.trainNumber != null) "–" else dep.platform.toString()
    val etaText  = if (minsAway <= 0) s.mlDepartingNow else s.mlInMinFmt.format(minsAway)
    var showAlarmMenu by remember { mutableStateOf(false) }
    var showFare      by remember { mutableStateOf(false) }
    val reminderOptions = listOf(10, 15, 30, 45, 60)

    val toStation = remember(dep.destinationCode) {
        mumbaiLocalStations.firstOrNull { it.code.equals(dep.destinationCode, ignoreCase = true) }
    }

    val depCopy    = dep
    val contextRef = context

    fun setDailyAlarm(minutesBefore: Int) {
        val reminderMins = depCopy.departureMins - minutesBefore
        val normalised   = ((reminderMins % (24 * 60)) + (24 * 60)) % (24 * 60)
        val hour   = normalised / 60
        val minute = normalised % 60
        val message =
            "Board in $minutesBefore min · ${depCopy.line.displayName} Line to ${depCopy.destination}" +
            " · Departs ${depCopy.departureStr} · Platform ${depCopy.platform}"
        try {
            MlDailyAlarms.set(contextRef, hour, minute, message)
            Toast.makeText(contextRef, s.mlAlarmSetFmt.format(hour, minute), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(contextRef, s.mlCouldNotOpenAlarm, Toast.LENGTH_SHORT).show()
        }
    }

    val lineColor = when (dep.line) {
        MlLine.WESTERN -> Color(0xFFFF8C00)
        MlLine.CENTRAL -> Color(0xFF7B68EE)
        MlLine.HARBOUR -> Color(0xFF00ACC1)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState       = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor   = if (showFare && fromStation != null && toStation != null) AppNavy else Color.White,
        dragHandle = {
            val handleColor = if (showFare) Color.White.copy(alpha = 0.30f) else Color(0xFFD1D5DB)
            Box(
                modifier         = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(36.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(handleColor)
                )
            }
        }
    ) {
        if (showFare && fromStation != null && toStation != null) {
            MlFareOverlay(
                from    = fromStation,
                to      = toStation,
                onBack  = { showFare = false },
                onClose = onDismiss
            )
        } else {
            // ── Normal detail view ────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 36.dp)
            ) {
                // ── Line badge + platform ────────────────────────────────────
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    val lineDisplayName = when (dep.line) {
                        MlLine.WESTERN -> s.mlLineWestern
                        MlLine.CENTRAL -> s.mlLineCentral
                        MlLine.HARBOUR -> s.mlLineHarbour
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50.dp))
                            .background(lineColor.copy(alpha = 0.12f))
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            "$lineDisplayName ${s.mlLineSuffix}",
                            fontFamily = LedFontFamily,
                            fontSize   = 15.sp,
                            color      = lineColor
                        )
                    }
                    Row(
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            s.mlPlatformCaps,
                            fontFamily    = LedFontFamily,
                            fontSize      = 13.sp,
                            color         = Color(0xFF9CA3AF),
                            letterSpacing = 1.sp
                        )
                        Text(
                            platformLabel,
                            fontFamily = LedFontFamily,
                            fontSize   = 26.sp,
                            color      = AppNavy
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFFF3F4F6))
                Spacer(Modifier.height(16.dp))

                // ── Route ────────────────────────────────────────────────────
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        fromStation?.name ?: "—",
                        fontFamily = LedFontFamily,
                        fontSize   = 26.sp,
                        color      = AppNavy
                    )
                    Text(
                        "  →  ",
                        fontFamily = LedFontFamily,
                        fontSize   = 20.sp,
                        color      = Color(0xFF9CA3AF)
                    )
                    Text(
                        dep.destination,
                        fontFamily = LedFontFamily,
                        fontSize   = 26.sp,
                        color      = AppNavy
                    )
                }

                // ── Real train metadata ──────────────────────────────────────
                dep.trainNumber?.let { num ->
                    Spacer(Modifier.height(6.dp))
                    val bits = listOfNotNull(
                        num,
                        dep.trainName,
                        when (dep.isFast) { true -> s.mlFastTag; false -> s.mlSlowTag; null -> null },
                        if (dep.isAc) "AC" else null,
                        dep.delayMinutes?.let { if (it <= 0) s.mlOnTime else "${it} ${s.mlMinLate}" }
                    )
                    Text(bits.joinToString("  ·  "), fontSize = 13.sp,
                        color = if ((dep.delayMinutes ?: 0) >= 5) Color(0xFFD32F2F) else Color(0xFF6B7280))
                }

                Spacer(Modifier.height(16.dp))

                // ── Time card ────────────────────────────────────────────────
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF5F7FA))
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                ) {
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        Text(
                            dep.departureStr,
                            fontFamily = LedFontFamily,
                            fontSize   = 42.sp,
                            fontWeight = FontWeight.Bold,
                            color      = AppOrange
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                etaText.uppercase(),
                                fontFamily = LedFontFamily,
                                fontSize   = 17.sp,
                                color      = if (minsAway <= 1) Color(0xFF1B8A4A) else AppOrange
                            )
                            Text(
                                "${s.mlPlatformCaps} $platformLabel",
                                fontFamily = LedFontFamily,
                                fontSize   = 14.sp,
                                color      = Color(0xFF9CA3AF)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                // ── Track Train ──────────────────────────────────────────────
                Button(
                    onClick  = { onDismiss(); onTrackTrain() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape    = RoundedCornerShape(14.dp),
                    colors   = ButtonDefaults.buttonColors(containerColor = AppNavy, contentColor = Color.White)
                ) {
                    Icon(Icons.Outlined.MyLocation, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(s.mlTrackTrain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(10.dp))

                // ── Check Fare + Set Daily Train ─────────────────────────────
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick  = { showFare = true },
                        enabled  = fromStation != null && toStation != null,
                        modifier = Modifier.weight(1f).height(52.dp),
                        shape    = RoundedCornerShape(14.dp),
                        border   = null,
                        colors   = ButtonDefaults.outlinedButtonColors(containerColor = ButtonGreen, contentColor = ButtonGreenLabel)
                    ) {
                        Text(s.mlCheckFares, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick  = { showAlarmMenu = true },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape    = RoundedCornerShape(14.dp),
                            border   = BorderStroke(1.dp, AppOrange),
                            colors   = ButtonDefaults.outlinedButtonColors(contentColor = AppOrange)
                        ) {
                            Icon(Icons.Outlined.AlarmAdd, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.mlSetDailyTrain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        DropdownMenu(
                            expanded         = showAlarmMenu,
                            onDismissRequest = { showAlarmMenu = false },
                            containerColor   = Color.White
                        ) {
                            Text(
                                s.mlRemindBefore,
                                fontSize  = 11.sp,
                                color     = Color(0xFF9CA3AF),
                                modifier  = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                            HorizontalDivider(color = Color(0xFFF3F4F6))
                            reminderOptions.forEach { mins ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            verticalAlignment     = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                Icons.Outlined.AlarmAdd,
                                                contentDescription = null,
                                                tint     = AppOrange,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                "$mins ${s.mlMinBefore}",
                                                fontSize   = 14.sp,
                                                fontWeight = FontWeight.Medium,
                                                color      = Color(0xFF1F2937)
                                            )
                                        }
                                    },
                                    onClick = {
                                        showAlarmMenu = false
                                        setDailyAlarm(mins)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                    }
                }
                // ── Last-mile ride options ───────────────────────────────────
                if (toStation != null) {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = Color(0xFFF3F4F6))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Get there from ${dep.destination}",
                        fontSize      = 11.sp,
                        fontWeight    = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color         = AppMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val ctx = context
                        val lat = toStation.lat
                        val lng = toStation.lng
                        val stationName = dep.destination
                        listOf(
                            Triple("Uber",   "https://m.uber.com/ul/?action=setPickup&dropoff[latitude]=$lat&dropoff[longitude]=$lng&dropoff[nickname]=${Uri.encode(stationName)}", Color(0xFF000000)),
                            Triple("Ola",    "https://book.olacabs.com/?drop_lat=$lat&drop_lng=$lng&drop_name=${Uri.encode(stationName)}&utm_source=yatrain",                      Color(0xFF27AE60)),
                            Triple("Rapido", "https://rapido.bike/?utm_source=yatrain",                                                                                            Color(0xFFFFB800))
                        ).forEach { (label, url, tint) ->
                            OutlinedButton(
                                onClick  = {
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape    = RoundedCornerShape(10.dp),
                                border   = BorderStroke(1.dp, tint.copy(alpha = 0.5f)),
                                colors   = ButtonDefaults.outlinedButtonColors(contentColor = tint)
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}
