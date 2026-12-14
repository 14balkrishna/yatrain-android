// LiveRunningCard.kt — Yatrain Android (port of iOS LiveRunningCard.swift, Phase 3)
// Live running status + on-screen platform countdown for the commuter's station.
// Every number comes from the latest train-status data (the countdown ticks toward the
// latest predicted arrival and is reset by each refresh). Live and timetable figures are
// labelled, and old data is flagged as possibly stale.

package com.yatrain.app.ui.screens.track

import com.yatrain.app.ui.screens.search.to12Hour

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.yatrain.app.i18n.IosStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.services.live.*
import com.yatrain.app.services.local.MumbaiLocalNetwork
import kotlinx.coroutines.delay
import java.time.Instant

private val Navy = Color(0xFF0E1F4B)
private val Green = Color(0xFF16A34A)
private val Blue = Color(0xFF1D4ED8)
private val Orange = Color(0xFFF97316)
private val Red = Color(0xFFDC2626)
private val Zinc400 = Color(0xFF9CA3AF)
private val Zinc500 = Color(0xFF6B7280)
private val Zinc600 = Color(0xFF4B5563)

/** Ticks every second (the countdowns). */
@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000L - System.currentTimeMillis() % 1000); now = System.currentTimeMillis() } }
    return now
}

private fun hhmm(ms: Long) = Instant.ofEpochMilli(ms).atZone(LiveRun.IST).toLocalTime().toString().take(5)

@Composable
fun LiveRunningCard(train: LiveTrain, lang: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { BoardStationStore.load(context); LiveStationAlerts.load(context) }
    val board by BoardStationStore.byTrain.collectAsState()
    val alerts by LiveStationAlerts.alerts.collectAsState()
    var showPicker by remember { mutableStateOf(false) }
    val now = rememberNow()

    val live = LiveRun.isLive(train.source)
    val status = LiveRun.status(train, live)
    val current = train.stations.firstOrNull { it.status == StationStatus.CURRENT }
    val next = LiveRun.nextHalt(train)
    val myStation = board[train.number]?.let { c -> train.stations.firstOrNull { it.code.equals(c, true) } }
    fun name(s: LiveStation) = StationNameL10n.name(StationNameL10n.display(s.name), lang, s.code)
    fun t(k: String) = IosStrings.t(k, lang)
    fun f(k: String, vararg a: Any) = IosStrings.f(k, lang, *a)

    Column(modifier.fillMaxWidth().shadow(6.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Header — status + where the data comes from
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("live.title"), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Zinc500,
                    letterSpacing = if (lang == "en") 1.5.sp else 0.sp, modifier = Modifier.weight(1f))
                val (txt, col) = when (status) {
                    RunStatus.NOT_STARTED -> t("live.s.notStarted") to Zinc500
                    RunStatus.RUNNING -> t("live.s.running") to Green
                    RunStatus.DELAYED -> f("live.s.delayed", LiveRun.delay(train)) to Red
                    RunStatus.STOPPED -> t("live.s.stopped") to Orange
                    RunStatus.COMPLETED -> t("live.s.completed") to Blue
                }
                Text(txt, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(col).padding(horizontal = 10.dp, vertical = 5.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (live) Green else Zinc400))
                Spacer(Modifier.width(5.dp))
                Text(if (live) f("live.src_live", hhmm(train.fetchedAt)) else t("live.src_timetable"),
                    fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (live) Green else Zinc500)
            }
            if (live && now - train.fetchedAt > 8 * 60_000) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = Orange, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
                Text(f("live.stale", ((now - train.fetchedAt) / 60_000).toInt()), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Orange)
            }
        }
        if (status != RunStatus.COMPLETED) {
            current?.let { c -> InfoRow(t("live.last"), name(c), c.expectedArrival.takeIf { LiveRun.date(it) != null }) }
            next?.let { n ->
                InfoRow(t("live.next"), name(n), null)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(96.dp))
                    val sched = LiveRun.scheduled(n)
                    val exp = LiveRun.date(n.expectedArrival)?.let { hhmm(it) }
                    val times = if (live && exp != null && exp != sched && sched != "—")
                        "$sched → $exp" + (if (n.delayMinutes > 0) " · +" + f("ml.r.min", n.delayMinutes) else "")
                        else if (sched == "—") (n.expectedArrival.takeIf { LiveRun.date(it) != null } ?: "—") else sched
                    Text(times.to12Hour(), fontSize = 12.sp, color = Zinc600, modifier = Modifier.weight(1f))
                    LiveRun.predictedArrival(n)?.let { arr ->
                        val secs = (arr - now) / 1000
                        Text(if (secs > 0) f("live.in", LiveRun.mmss(secs)) else t("live.due_now"),
                            fontSize = 15.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = if (live) Blue else Zinc500)
                    }
                }
            }
        }
        HorizontalDivider(color = Color(0xFFE5E7EB))
        // Platform countdown (OSD) for the commuter's station
        if (myStation != null && myStation.status != StationStatus.PASSED && status != RunStatus.COMPLETED) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("live.board_title"), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Zinc500,
                    letterSpacing = if (lang == "en") 1.5.sp else 0.sp, modifier = Modifier.weight(1f))
                Text(t("live.change"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Blue, modifier = Modifier.clickable { showPicker = true })
            }
            Text(name(myStation), fontSize = 18.sp, fontWeight = FontWeight.Black, color = Navy)
            LiveRun.predictedArrival(myStation)?.let { arr ->
                val secs = (arr - 120_000 - now) / 1000           // be there 2 min early
                val hasPf = myStation.platform.isNotBlank() && myStation.platform != "—"
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (secs < 5 * 60) Red else if (live) Navy else Zinc500).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (secs > 0) {
                        Text(if (hasPf) f("live.be_on", myStation.platform) else t("live.be_on_np"), fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold, color = Color.White.copy(alpha = 0.85f))
                        Text(LiveRun.mmss(secs), fontSize = 44.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace, color = Color.White)
                    } else Text(t("live.due_now_board"), fontSize = 16.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Text(f("live.train_due", hhmm(arr), name(myStation)) +
                        (if (myStation.delayMinutes > 0) " · +" + f("ml.r.min", myStation.delayMinutes) else "") +
                        (if (live) "" else " · " + t("live.timetable_only")), fontSize = 11.sp, color = Color.White.copy(alpha = 0.85f))
                }
            }
            // 15/30/45/60-minute approach alerts (live-timed, spoken)
            val currentLead = alerts.values.firstOrNull { it.trainNumber == train.number && it.stationCode.equals(myStation.code, true) && !it.fired }?.leadMinutes
            Text(currentLead?.let { f("live.alert_on", it) } ?: t("live.alert_me"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                color = if (currentLead == null) Zinc600 else Orange)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiveStationAlerts.leadOptions.forEach { m ->
                    val on = currentLead == m
                    Box(Modifier.weight(1f).heightIn(min = 38.dp).clip(RoundedCornerShape(10.dp)).background(if (on) Orange else Color(0xFFF3F4F6))
                        .clickable {
                            LiveStationAlerts.cancel(context, train.number, myStation.code)
                            if (!on) LiveStationAlerts.schedule(context, train, myStation, m)
                        }, contentAlignment = Alignment.Center) {
                        Text(f("ml.r.min", m), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Navy)
                    }
                }
            }
        } else if (status != RunStatus.COMPLETED) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Blue.copy(alpha = 0.08f)).clickable { showPicker = true }
                .padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Place, null, tint = Blue, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp))
                Text(t("live.choose"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Blue)
            }
        }
    }
    if (showPicker) BoardStationPicker(train, lang, onPick = { code -> BoardStationStore.set(context, train.number, code) }) { showPicker = false }
}

@Composable
private fun InfoRow(label: String, value: String, trailing: String?) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label, fontSize = 11.sp, color = Zinc500, modifier = Modifier.width(96.dp))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Navy, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing?.let { Text(it.to12Hour(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Zinc600) }
    }
}

/** Station picker with nearest-station suggestions. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardStationPicker(train: LiveTrain, lang: String, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val candidates = train.stations.filter { it.status != StationStatus.PASSED && it.isStop != false }
    val loc = remember { lastKnownLocation(context) }
    val nearby = remember(loc, candidates) {
        if (loc == null) emptyList() else candidates.mapNotNull { s ->
            val coord = (MumbaiLocalNetwork.find(s.code) ?: MumbaiLocalNetwork.find(s.name))?.let { it.lat to it.lng }
                ?: stationCoordFor(s.code)?.let { it.lat to it.lng } ?: return@mapNotNull null
            val r = FloatArray(1); Location.distanceBetween(loc.latitude, loc.longitude, coord.first, coord.second, r)
            s to r[0] / 1000.0
        }.sortedBy { it.second }.take(3)
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text(IosStrings.t("fav.close", lang)) }
                Text(IosStrings.t("live.picker_title", lang), fontWeight = FontWeight.Bold, color = Navy, fontSize = 16.sp)
            }
            Text(IosStrings.t("live.near", lang), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Zinc500, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            when {
                loc == null -> Text(IosStrings.t("live.loc_off", lang), fontSize = 12.sp, color = Zinc500)
                else -> nearby.forEach { (s, km) -> PickerRow(s, lang, IosStrings.f("live.km_away", lang, "%.1f".format(km))) { onPick(s.code); onDismiss() } }
            }
            Text(IosStrings.t("live.upcoming", lang), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Zinc500, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
            candidates.forEach { s -> PickerRow(s, lang, if (s.expectedArrival == "—") s.scheduledArrival else s.expectedArrival) { onPick(s.code); onDismiss() } }
        }
    }
}

@Composable
private fun PickerRow(s: LiveStation, lang: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(StationNameL10n.name(StationNameL10n.display(s.name), lang, s.code), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Navy)
            Text(s.code, fontSize = 11.sp, color = Zinc400)
        }
        Text(detail.to12Hour(), fontSize = 12.sp, color = Zinc500)
    }
    HorizontalDivider(color = Color(0xFFF1F3F6))
}

private fun lastKnownLocation(c: Context): Location? {
    if (ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
    val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return try {
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    } catch (_: SecurityException) { null }
}
