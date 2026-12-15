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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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

// ── Board header, toolbar and filters (as the iOS design) ──────────────────────
//
//  Live trains | ◎ Dadar · Updated 1:16 PM                 (⟳)
//  [All lines  W  C]   [🕐 Now ⌄]   [☰ ▤]
//  All  Next  Slow  Fast  Semi  AC

/** Lines with no fast service: every local there stops everywhere. */
val SlowNetLines = setOf(com.yatrain.app.services.local.NetLine.HARBOUR,
    com.yatrain.app.services.local.NetLine.TRANSHARBOUR, com.yatrain.app.services.local.NetLine.VASAIDIVA)

/** What a station tells us about speeds the board doesn't state. */
data class SpeedCtx(
    /** Every line here runs no fast trains (Ghansoli, Vashi…). */
    val allSlow: Boolean,
    /** A Western-line station other than Churchgate: Western fast trains use Pf 3/4, slow 1/2 (as iOS). */
    val westernPf: Boolean,
)

fun speedCtx(s: MlStation): SpeedCtx {
    val lines = netStationFor(s)?.lines.orEmpty()
    return SpeedCtx(allSlow = lines.isNotEmpty() && lines.all { it in SlowNetLines },
        westernPf = com.yatrain.app.services.local.NetLine.WESTERN in lines && !s.name.contains("Churchgate", true))
}

/** Western suburban trains are numbered 90xxx–93xxx. */
private val WesternNo = Regex("^9[0-3]\\d{3}$")

/** This departure's speed; unknown speeds on a slow-only line count as slow. */
fun MlDeparture.speedAt(ctx: SpeedCtx): BwSpeed = when {
    "SEMI" in (trainName ?: "").uppercase() -> BwSpeed.SEMI
    isFast == true -> BwSpeed.FAST
    isFast == false -> BwSpeed.SLOW
    ctx.allSlow || line == MlLine.HARBOUR -> BwSpeed.SLOW
    ctx.westernPf && trainNumber?.let { WesternNo.matches(it) } == true ->
        when ((platformText ?: platform.toString()).takeWhile { it.isDigit() }.toIntOrNull()) {
            3, 4 -> BwSpeed.FAST; 1, 2 -> BwSpeed.SLOW; else -> BwSpeed.ALL }
    else -> BwSpeed.ALL
}

fun MlLine.badgeColor(transHarbour: Boolean): Color = when (this) {
    MlLine.WESTERN -> Color(0xFF2FA84F); MlLine.CENTRAL -> Color(0xFFE0462F)
    MlLine.HARBOUR -> if (transHarbour) Color(0xFFF5A623) else Color(0xFF4A4FB0)
}
fun MlLine.badgeText(transHarbour: Boolean): String = when (this) {
    MlLine.WESTERN -> "W"; MlLine.CENTRAL -> "C"; MlLine.HARBOUR -> if (transHarbour) "TH" else "H"
}

@Composable
fun LiveTrainsHeader(place: String, status: String, refreshing: Boolean, refreshLabel: String, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(tr("ml.live_trains_title"), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Navy, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.width(1.5.dp).height(20.dp).background(Color(0xFFC7CEDB)))
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            if (place.isNotBlank()) {
                Icon(Icons.Outlined.Place, null, tint = Navy, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(4.dp))
            }
            Text(buildAnnotatedString {
                if (place.isNotBlank()) withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = Navy, fontSize = 14.sp)) { append(place) }
                if (status.isNotBlank()) withStyle(SpanStyle(color = Color(0xFF5B6478), fontSize = 13.sp)) {
                    append(if (place.isNotBlank()) " · $status" else status) }
            }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        Box(Modifier.size(42.dp).shadow(6.dp, CircleShape, ambientColor = Navy, spotColor = Navy).clip(CircleShape).background(Navy)
            .clickable(onClickLabel = refreshLabel, onClick = onRefresh), contentAlignment = Alignment.Center) {
            if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Icon(Icons.Filled.Refresh, refreshLabel, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalToolbar(vm: MumbaiLocalViewModel, isRoute: Boolean, listMode: MutableState<Boolean>,
                 lines: List<MlLine>, transHarbour: Boolean, lineFilter: MlLine?, onLine: (MlLine?) -> Unit) {
    val picked by vm.pickedTime.collectAsState()
    var picking by remember { mutableStateOf(false) }
    val pill = Modifier.shadow(3.dp, RoundedCornerShape(50), ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
        .clip(RoundedCornerShape(50)).background(Color.White).border(1.dp, Color(0xFFDDE2EC), RoundedCornerShape(50))
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // All lines + a badge per line (a route shows its line without the choice)
        Row(pill.weight(1f).height(40.dp).horizontalScroll(rememberScrollState()).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            val choosable = !isRoute && lines.size > 1
            if (!isRoute) {
                val on = lineFilter == null
                Text(tr("ml.all_lines"), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else Navy,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Navy else Color.Transparent)
                        .clickable { onLine(null) }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
            lines.forEach { l ->
                val on = lineFilter == l
                Box(Modifier.border(if (on) 2.dp else 0.dp, if (on) Navy else Color.Transparent, RoundedCornerShape(7.dp)).padding(3.dp)
                    .clip(RoundedCornerShape(5.dp)).background(l.badgeColor(transHarbour))
                    .then(if (choosable) Modifier.clickable { onLine(if (on) null else l) } else Modifier)
                    .defaultMinSize(minWidth = 28.dp).height(22.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    Text(l.badgeText(transHarbour), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        // 🕐 Now ⌄
        Row(pill.height(40.dp).clickable { picking = true }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Schedule, null, tint = Navy, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp))
            Text(picked?.let { Instant.ofEpochMilli(it).atZone(IST).toLocalTime().toString().take(5).to12Hour() } ?: tr("bw.now"),
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Navy, maxLines = 1, softWrap = false)
            Icon(Icons.Filled.KeyboardArrowDown, tr("bw.pick_time"), tint = Navy, modifier = Modifier.size(17.dp))
        }
        // List ⇄ indicator board
        Row(pill.padding(3.dp)) {
            ModeButton(Icons.AutoMirrored.Filled.List, tr("bw.view_list"), listMode.value) { listMode.value = true }
            ModeButton(Icons.Filled.ViewAgenda, tr("bw.view_board"), !listMode.value) { listMode.value = false }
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

/** All · Next · Slow · Fast · Semi · AC — a speed or AC chip only when such trains are here. */
@Composable
fun LocalFilterRow(vm: MumbaiLocalViewModel, speedsPresent: Set<BwSpeed>, acPresent: Boolean) {
    val speed by vm.speed.collectAsState()
    val acOnly by vm.acOnly.collectAsState()
    val nextOnly by vm.nextOnly.collectAsState()
    val mine by vm.myTrainsOnly.collectAsState()
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Chip(tr("bw.all"), Navy, speed == BwSpeed.ALL && !acOnly && !nextOnly && !mine) {
            vm.setSpeed(BwSpeed.ALL); vm.setAcOnly(false); vm.setNextOnly(false); vm.setMyTrainsOnly(false) }
        Chip(tr("bw.next"), Color(0xFF0E7490), nextOnly) { vm.setNextOnly(!nextOnly) }
        listOf(BwSpeed.SLOW, BwSpeed.FAST, BwSpeed.SEMI).forEach { s ->
            if (s in speedsPresent || speed == s) Chip(tr(s.key), speedColor(s), speed == s) { vm.setSpeed(if (speed == s) BwSpeed.ALL else s) }
        }
        if (acPresent || acOnly) Chip("AC", Color(0xFF2563EB), acOnly) { vm.setAcOnly(!acOnly) }
    }
        // My Trains — on the right, under the list/board switch (off with favourites for now).
        if (com.yatrain.app.ui.screens.favourites.FavouritesFeature.enabled) {
            Spacer(Modifier.width(8.dp))
            MyTrainsButton(mine) { vm.setMyTrainsOnly(!mine) }
        }
    }
}

/** Plum — "My Trains" (the network map's Vasai–Diva purple, as iOS's appPlum). */
val AppPlum = Color(0xFF6F2C91)

@Composable
private fun MyTrainsButton(on: Boolean, onClick: () -> Unit) {
    val hint = tr("bw.my_trains_a11y")
    // Filled plum as in the design; on: a deeper plum with a ♥ and a soft ring.
    Row(Modifier.border(2.dp, if (on) AppPlum.copy(alpha = 0.35f) else Color.Transparent, RoundedCornerShape(50)).padding(2.dp)
        .clip(RoundedCornerShape(50)).background(if (on) Color(0xFF4E1D66) else AppPlum)
        .clickable(onClickLabel = hint, onClick = onClick).semantics { selected = on }
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (on) { Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(11.dp)); Spacer(Modifier.width(4.dp)) }
        Text(tr("bw.my_trains"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, softWrap = false)
    }
}

/**
 * The board for "My Trains": saved trains on the live board, plus saved trains that board or get off here
 * later in the day (the live board only covers the next 2 h), at their saved times.
 */
fun myTrainsBoard(departures: List<MlDeparture>, favs: List<com.yatrain.app.services.favourites.FavouriteTrain>,
                  station: MlStation): List<MlDeparture> {
    val nums = favs.map { it.number }.toSet()
    val live = departures.filter { it.trainNumber in nums }
    val have = live.mapNotNull { it.trainNumber }.toSet()
    val codes = (railCodes(station.code) + station.code).map { it.uppercase() }.toSet()
    fun norm(s: String) = s.lowercase().replace(Regex("\\(.*?\\)"), "").filter { it.isLetter() }
    fun here(code: String, name: String) = code.uppercase() in codes || (name.isNotBlank() && norm(name) == norm(station.name))
    fun mins(hhmm: String): Int? {
        val p = hhmm.replace(".", ":").split(":"); if (p.size < 2) return null
        val h = p[0].trim().toIntOrNull() ?: return null; val m = p[1].take(2).toIntOrNull() ?: return null
        return (h % 24) * 60 + m
    }
    val saved = favs.filter { it.number !in have }.mapNotNull { f ->
        val at = when {
            here(f.fromCode, f.fromName) -> mins(f.departure)      // boards here
            here(f.toCode, f.toName) -> mins(f.arrival)            // gets off here
            else -> null
        } ?: return@mapNotNull null
        MlDeparture(destination = f.toName, destinationCode = f.toCode, departureMins = at, platform = 0,
            line = station.line, trainNumber = f.number, trainName = f.name)
    }
    val now = currentDayMinutes()
    return (live + saved).sortedBy { minsAhead(it, now) }
}

@Composable
private fun ModeButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(width = 38.dp, height = 32.dp).clip(RoundedCornerShape(50)).background(if (on) Navy else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (on) Color.White else Navy, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun Chip(text: String, color: Color, on: Boolean, onClick: () -> Unit) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (on) Color.White else color,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) color else Color.White)
            .border(if (on) 0.dp else 1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))
}

private fun String.isLadiesSpl(): Boolean {
    val u = uppercase()
    return "LADIES" in u || "MAHILA" in u || "WD SPL" in u || "WOMEN SPL" in u
}

// ── The train card (one compact row, as the iOS design) ────────────────────────
//
//  ▌F▐ 12:03 PM  Vashi (AC)        │ ◎ At Airoli  ● Running now        ♡
//  ▌A▐ 99445 · Thane – Vashi Local │ [Pf 1] [⏱ +4 min] [⤳ Stops] [Track Live]

private val CardNavy = Color(0xFF0E1F4B)
private val CardGreen = Color(0xFF3E9B41)
private val CardRed = Color(0xFFD3302A)
private val TrackWidth = 44.dp
private val CardPink = Color(0xFFEC4899)
/** Where the train is now: a bright red that catches the eye ("Where is my train?"). As iOS. */
private val LiveRed = Color(0xFFE5161D)
private val StopsRed = Color(0xFFB3322C)
private val CardPinkBg = Color(0xFFFCE4F1)
private val RightWidth = 182.dp       // the live position, right of the divider (iOS: 178)
private val IconGap = 16.dp           // the ◎ and its gap: Pf lines up under the station

/** FAST (red) · SLOW (green) · L-SPL (pink) · LOCAL (grey, speed not known). Semi-fast counts as fast. */
@Composable
private fun stripStyle(name: String, speed: BwSpeed, lang: String): Pair<String, Color> {
    val en = lang == "en"
    return when {
        name.isLadiesSpl() -> (if (en) "L-SPL" else tr("ml.ladies")) to CardPink
        speed == BwSpeed.FAST || speed == BwSpeed.SEMI -> (if (en) "FAST" else tr("bw.fast")) to CardRed
        speed == BwSpeed.SLOW -> (if (en) "SLOW" else tr("bw.slow")) to CardGreen
        else -> (if (en) "LOCAL" else tr("ml.tab.mumbai_local")) to Color(0xFF94A3B8)
    }
}

@Composable
private fun Strip(label: String, color: Color, en: Boolean) {
    Box(Modifier.width(18.dp).fillMaxHeight().background(color), contentAlignment = Alignment.Center) {
        val style = LocalTextStyle.current.copy(fontSize = 7.5.sp, lineHeight = 8.5.sp, fontWeight = FontWeight.Black, color = Color.White,
            platformStyle = PlatformTextStyle(includeFontPadding = false))
        if (en) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            label.uppercase().take(6).forEach { Text(it.toString(), style = style) }
        } else {
            // Drawn sideways (reading up the strip). Drawing, not layout, so the word never sets the card's height.
            val tm = androidx.compose.ui.text.rememberTextMeasurer()
            Spacer(Modifier.fillMaxSize().drawBehind {
                val r = tm.measure(label, style, maxLines = 1, softWrap = false)
                rotate(-90f) { drawText(r, topLeft = androidx.compose.ui.geometry.Offset((size.width - r.size.width) / 2f, (size.height - r.size.height) / 2f)) }
            })
        }
    }
}

@Composable
private fun CompactTrainCard(
    strip: Pair<String, Color>,
    time: String,
    destination: String,
    isAc: Boolean,
    trainLine: String,
    a11y: String,
    number: String?,
    positionName: String,
    minsAway: Int?,
    atCodes: List<String>,
    atMs: Long?,
    timetableNear: String?,
    platform: String?,
    delay: Int,
    loadStops: suspend () -> List<String>,
    onOpen: () -> Unit,
    onTrackLive: (() -> Unit)?,
    favourite: (() -> FavouriteTrain)?,
) {
    val lang = LocalStrings.current.langCode
    var expanded by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(expanded) { if (expanded && stops == null) stops = loadStops() }
    // Ladies specials: the whole card is pink.
    val ladies = strip.second == CardPink
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
        .clip(shape).background(if (ladies) CardPinkBg else Color.White)
        .border(1.dp, if (ladies) CardPink.copy(alpha = 0.5f) else Color.Transparent, shape)
        .animateContentSize()) {
        // ▌S▐ 4:32 PM  CSMT        │ ⌖ At Charni Road   ● Running now
        // ▌L▐ 98550 : VASHI - CSMT
        // ▌W▐ PF: 1                          [ Stops ] [ Track live ]
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Strip(strip.first, strip.second, lang == "en")
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Time and destination (opens the journey)
                    Row(Modifier.weight(1f).clickable(onClick = onOpen).semantics(mergeDescendants = true) { contentDescription = a11y },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(time, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = CardNavy, maxLines = 1, softWrap = false)
                        Spacer(Modifier.width(7.dp))
                        Text(destination, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = CardNavy, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (isAc) {
                            Spacer(Modifier.width(5.dp))
                            Text("AC", fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color.White,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF4F7CF0)).padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                    Box(Modifier.padding(horizontal = 8.dp).size(1.dp, 20.dp)
                        .background(if (ladies) CardPink.copy(alpha = 0.3f) else Color(0xFFE3E7EE)))
                    Box(Modifier.width(RightWidth)) { PositionLine(number, positionName, minsAway, atCodes, atMs, timetableNear) }
                }
                // "98550 : VASHI - CSMT" — the number in grey, the train's own ends in black, across the card.
                val no = trainLine.substringBefore(" : ", "")
                Text(androidx.compose.ui.text.buildAnnotatedString {
                        if (no.isNotEmpty()) {
                            withStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFF6B7280))) { append("$no :") }
                            append(" " + trainLine.substringAfter(" : "))
                        } else append(trainLine)
                    }, fontSize = 13.sp, color = Color(0xFF111827), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).clearAndSetSemantics { })
                // "PF: 1" · Stops · Track live
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val pfA11y = trf("bw.pf", platform?.takeIf { it.isNotBlank() } ?: "–")
                    Text(androidx.compose.ui.text.buildAnnotatedString {
                            append(tr("bw.pf_label") + " ")
                            withStyle(androidx.compose.ui.text.SpanStyle(fontSize = 20.sp)) { append(platform?.takeIf { it.isNotBlank() } ?: "–") }
                        }, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                        color = if (platform.isNullOrBlank()) Zinc400 else Color(0xFF111827), maxLines = 1, softWrap = false,
                        modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = pfA11y })
                    val stopsLabel = tr(if (expanded) "bw.hide_btn" else "bw.stops_btn")
                    CardPill(stopsLabel, StopsRed) { expanded = !expanded }
                    if (onTrackLive != null) CardPill(tr("ml.track_short"), CardGreen, onTrackLive)
                }
            }
        }
        if (expanded) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(if (ladies) CardPink.copy(alpha = 0.25f) else Color(0xFFEEF1F6)))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val st = stops
                val positions by TrainPositions.positions.collectAsState()
                val p = number?.let { positions[it] }
                // Where the train is now (running, or waiting at its origin), highlighted in the list.
                val here = p?.takeIf { it.stationName.isNotBlank() &&
                    (it.state == TrainPositions.State.RUNNING || it.state == TrainPositions.State.NOT_STARTED) }
                val hl = if (here?.estimated == false) LiveRed else Color(0xFF64748B)
                when {
                    st == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                        Text(tr("bw.stops_loading"), fontSize = 12.sp, color = Zinc500) }
                    st.isEmpty() -> Text(tr("bw.stops_none"), fontSize = 12.sp, color = Zinc500)
                    else -> {
                        val at = here?.let { h -> st.indexOfFirst { sameStop(h.stationName, h.stationCode, it) } }?.takeIf { it >= 0 }
                        // The train hasn't reached this list yet (still coming towards you): where it is now, on top.
                        if (here != null && at == null) {
                            LiveStopRow(StationNameL10n.name(StationNameL10n.display(here.stationName), lang, here.stationCode.ifBlank { null }), hl, here.estimated)
                            Box(Modifier.padding(start = 6.dp).size(2.dp, 10.dp).background(hl.copy(alpha = 0.35f)))
                        }
                        st.forEachIndexed { i, n ->
                            val name = StationNameL10n.name(StationNameL10n.display(n), lang)
                            if (i == at) LiveStopRow(name, hl, here!!.estimated)
                            else {
                                val passed = at != null && i < at
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
                                        Box(Modifier.size(8.dp).clip(CircleShape).background(when {
                                            passed -> Color(0xFFCBD5E1); i == st.lastIndex -> Orange; else -> CardNavy }))
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Text(name, fontSize = 13.sp,
                                        fontWeight = if (i == 0 || i == st.lastIndex) FontWeight.Bold else FontWeight.Normal,
                                        color = if (passed) Zinc400 else Color(0xFF1F2937))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A filled pill with white words (Stops / Track live). */
@Composable
private fun CardPill(title: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.height(26.dp).clip(RoundedCornerShape(50)).background(color).clickable(onClickLabel = title, onClick = onClick)
        .padding(horizontal = 15.dp), contentAlignment = Alignment.Center) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1, softWrap = false)
    }
}

/** "Mumbai CSMT - Titwala Fast Local" → "MUMBAI CSMT - TITWALA": where the train starts and ends. As iOS. */
private fun trainEnds(name: String, lang: String): String {
    val ends = name.replace(Regex("\\s+(AC\\s+)?((Fast|Slow|Semi[\\s-]?Fast)\\s+)?(EMU\\s+)?Local\\s*$", RegexOption.IGNORE_CASE), "")
        .trim().ifBlank { name }
    return if (lang == "en") ends.uppercase() else TrainNameL10n.name(ends, lang)
}

/** Same station? By the network's names/codes, else by name. */
private fun sameStop(name: String, code: String, listName: String): Boolean {
    val a = MumbaiLocalNetwork.find(name) ?: code.takeIf { it.isNotBlank() }?.let { MumbaiLocalNetwork.find(it) }
    val b = MumbaiLocalNetwork.find(StationNameL10n.display(listName)) ?: MumbaiLocalNetwork.find(listName)
    if (a != null && b != null) return a.id == b.id
    return name.trim().equals(listName.trim(), ignoreCase = true)
}

/** The stop the train is at now: ring marker, bold name, "● Train is here" (or "Timetable" for an estimate). */
@Composable
private fun LiveStopRow(name: String, color: Color, estimated: Boolean) {
    // The tint runs 8 dp past the list on each side, so the ring stays in line with the other stops' dots.
    Row(Modifier.fillMaxWidth().layout { m, c ->
            val out = 8.dp.roundToPx()
            val pl = m.measure(c.copy(minWidth = c.maxWidth + 2 * out, maxWidth = c.maxWidth + 2 * out))
            layout(c.maxWidth, pl.height) { pl.place(-out, 0) }
        }.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.1f))
        .padding(horizontal = 8.dp, vertical = 5.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).border(2.dp, color, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        }
        Spacer(Modifier.width(10.dp))
        Text(name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        if (!estimated) { Box(Modifier.size(6.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(4.dp)) }
        Text(tr(if (estimated) "bw.timetable" else "bw.train_here"), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, color = color,
            maxLines = 1, softWrap = false)
    }
}

/** "◎ At Airoli  ● Running now" — the position (live, or the timetable's). */
@Composable
private fun PositionLine(number: String?, fallbackName: String, minsAway: Int?, atCodes: List<String>, atMs: Long?, timetableNear: String?) {
    val lang = LocalStrings.current.langCode
    val positions by TrainPositions.positions.collectAsState()
    val lookUp = number != null && (minsAway == null || minsAway <= 150)
    // Once a minute: TrainPositions decides whether that needs a RailRadar request.
    if (lookUp) LaunchedEffect(number) { while (true) { TrainPositions.refresh(number!!, atCodes, atMs); delay(60_000) } }
    val p = number?.let { positions[it] }
    val station = p?.let { StationNameL10n.name(StationNameL10n.display(it.stationName), lang, it.stationCode.ifBlank { null }) } ?: ""
    val (text, color) = when {
        number == null -> (timetableNear?.let { trf("ml.pos.near", StationNameL10n.name(StationNameL10n.display(it), lang)) } ?: tr("ml.pos.none")) to Zinc600
        !lookUp -> tr("ml.pos.not_started") to Zinc500
        p == null -> tr("ml.pos.finding") to Zinc400
        p.state == TrainPositions.State.UNKNOWN -> tr("ml.pos.none") to Zinc400
        p.state == TrainPositions.State.NOT_STARTED -> tr("ml.pos.not_started") to Zinc500
        p.state == TrainPositions.State.COMPLETED -> trf("ml.pos.reached", station) to Zinc600
        p.estimated -> trf("ml.pos.near", station) to Zinc600
        else -> trf("ml.pos.at", station) to LiveRed
    }
    // Live only when the position itself is live; "Timetable" only for a timetable estimate.
    val live = p?.state == TrainPositions.State.RUNNING && !p.estimated
    val estimated = p?.estimated == true || (number == null && timetableNear != null)
    // "At <station>" is always shown in full: "Running now" drops to just its dot first, and a very long
    // name wraps onto a second line rather than being cut short. As iOS.
    val nameStyle = LocalTextStyle.current.copy(fontSize = 11.5.sp, fontWeight = if (live) FontWeight.Bold else FontWeight.SemiBold)
    val tagStyle = LocalTextStyle.current.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium)
    val tag = when { live -> tr("bw.running"); estimated -> tr("bw.timetable"); else -> null }
    val tm = androidx.compose.ui.text.rememberTextMeasurer()
    // No BoxWithConstraints here: the card's row asks for intrinsic sizes, which crash a subcomposed
    // layout. The row's width is read once laid out instead (0 until then: tag shown).
    var rowW by remember { mutableIntStateOf(0) }
    run {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val px = { dp: androidx.compose.ui.unit.Dp -> with(density) { dp.roundToPx() } }
        val nameW = tm.measure(text, nameStyle, maxLines = 1, softWrap = false).size.width
        val tagW = tag?.let { tm.measure(it, tagStyle, maxLines = 1, softWrap = false).size.width } ?: 0
        val dotW = if (live) px(10.dp) else 0
        val showTag = tag != null && (rowW == 0 || nameW + tagW + dotW + px(IconGap) + px(8.dp) <= rowW)
        Row(Modifier.fillMaxWidth().onSizeChanged { rowW = it.width }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(IconGap), contentAlignment = Alignment.CenterStart) {
                Icon(Icons.Filled.MyLocation, null, tint = color, modifier = Modifier.size(12.dp))
            }
            Text(text, style = nameStyle, color = color, maxLines = 2, modifier = Modifier.weight(1f))
            if (live) {
                Spacer(Modifier.width(4.dp)); Box(Modifier.size(6.dp).clip(CircleShape).background(CardGreen))
                if (showTag) { Spacer(Modifier.width(4.dp)); Text(tag!!, style = tagStyle, color = Color(0xFF4B5563), maxLines = 1, softWrap = false) }
            } else if (showTag) {
                Spacer(Modifier.width(4.dp))
                Text(tag!!, style = tagStyle, color = Zinc400, maxLines = 1, softWrap = false)
            }
        }
    }
}

// ── Route mode: trains between FROM and TO ─────────────────────────────────────

@Composable
fun LocalRouteList(rows: List<LocalTrainRow>, loading: Boolean, countdown: Boolean, from: MlStation, to: MlStation, onOpen: (LocalTrainRow) -> Unit, onTrackLive: ((LocalTrainRow) -> Unit)? = null, emptyText: String? = null) {
    val lang = LocalStrings.current.langCode
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        when {
            loading && rows.isEmpty() -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Blue) }
            rows.isEmpty() -> Text(emptyText ?: AndroidExtraStrings.t("no_direct_route", lang), fontSize = 13.sp, color = Zinc500, modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
            else -> rows.forEach { r -> key(r.number) { RouteCard(r, countdown, from, to, lang, onTrackLive = onTrackLive?.let { cb -> { cb(r) } }) { onOpen(r) } } }
        }
    }
}

@Composable
private fun RouteCard(r: LocalTrainRow, countdown: Boolean, from: MlStation, to: MlStation, lang: String, onTrackLive: (() -> Unit)? = null, onOpen: () -> Unit) {
    val dest = StationNameL10n.name(r.changeAt ?: to.name, lang)
    // As the station board: the train's own ends — "98550 : VASHI - CSMT"
    val line = r.number + (r.name.takeIf { it.isNotBlank() }?.let { " : " + trainEnds(it, lang) } ?: "")
    val strip = stripStyle(r.name, r.speed, lang)
    val countdownText = when { r.tomorrow -> tr("bw.tomorrow"); !countdown -> null; r.minutes == 0 -> tr("live.due_now"); else -> trf("bw.in_min", r.minutes) }
    CompactTrainCard(
        strip = strip, time = r.departure.to12Hour(), destination = dest, isAc = r.isAc, trainLine = line,
        a11y = listOfNotNull(r.departure.to12Hour(), countdownText, dest, strip.first, if (r.isAc) "AC" else null, line).joinToString(", "),
        number = r.number, positionName = r.name.ifBlank { "Local ${r.number}" },
        minsAway = if (r.tomorrow) Int.MAX_VALUE else r.minutes, atCodes = railCodes(r.fromCode), atMs = nextAtMs(r.departure, r.tomorrow),
        timetableNear = null, platform = r.platform, delay = r.delay,
        loadStops = {
            val live = RailRadarLive.fetch(r.number)
            val a = live?.stations?.indexOfFirst { it.code.equals(r.fromCode, true) } ?: -1
            val b = live?.stations?.indexOfFirst { it.code.equals(r.toCode, true) } ?: -1
            if (live != null && a >= 0 && b > a) live.stations.subList(a, b + 1).filter { it.isStop != false }.map { it.name }
            else {
                // Every station on the line between them.
                offlineStops(MumbaiLocalNetwork.find(from.name) ?: MumbaiLocalNetwork.find(r.fromCode),
                             MumbaiLocalNetwork.find(r.changeAt ?: to.name) ?: MumbaiLocalNetwork.find(r.toCode))
            }
        },
        onOpen = onOpen, onTrackLive = onTrackLive,
        favourite = { FavouriteTrain(r.number, r.name.ifBlank { "Local ${r.number}" }, r.fromCode, from.name, r.toCode, to.name,
            r.departure, r.arrival, r.runningDays) })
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

/** Stations from [a] to [b] on one run of the offline network, else along the planned journey. */
fun offlineStops(a: com.yatrain.app.services.local.NetStation?, b: com.yatrain.app.services.local.NetStation?): List<String> {
    if (a == null || b == null || a.id == b.id) return emptyList()
    val run = MumbaiLocalNetwork.routes.firstOrNull { a.id in it.stops && b.id in it.stops }
    val ids = if (run != null) {
        val i = run.stops.indexOf(a.id); val j = run.stops.indexOf(b.id)
        if (i <= j) run.stops.subList(i, j + 1) else run.stops.subList(j, i + 1).reversed()
    } else MumbaiLocalNetwork.plan(a.id, b.id).firstOrNull()?.flatMapIndexed { k, l -> if (k == 0) l.stops else l.stops.drop(1) }.orEmpty()
    return ids.mapNotNull { MumbaiLocalNetwork.station(it)?.name }
}

// ── Station mode: departures as cards (the default view) ───────────────────────

/** Minutes until [d] leaves (live expected time when known). */
fun minsAhead(d: MlDeparture, nowMins: Int): Int =
    d.expectedAtMs?.let { maxOf(0, ((it - System.currentTimeMillis()) / 60_000).toInt()) }
        ?: ((d.departureMins - nowMins + 1440) % 1440).let { if (it > 1440 - 90) 0 else it }

/** The station board after the line, speed, AC and Next filters. */
fun filterStationBoard(departures: List<MlDeparture>, line: MlLine?, speed: BwSpeed, acOnly: Boolean, nextOnly: Boolean,
                       ctx: SpeedCtx, nowMins: Int): List<MlDeparture> = departures.filter { d ->
    (line == null || d.line == line) &&
    (speed == BwSpeed.ALL || d.speedAt(ctx) == speed) &&
    (!acOnly || d.isAc) &&
    (!nextOnly || minsAhead(d, nowMins) <= MumbaiLocalViewModel.NEXT_MINS)
}

@Composable
fun LocalStationList(
    departures:   List<MlDeparture>,
    ctx:          SpeedCtx,
    fromCode:     String,
    fromName:     String,
    countdown:    Boolean,
    onTap:        (MlDeparture) -> Unit,
    onTrackLive:  ((MlDeparture) -> Unit)? = null,
    emptyText:    String? = null,
) {
    val lang = LocalStrings.current.langCode
    var nowMins by remember { mutableIntStateOf(currentDayMinutes()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); nowMins = currentDayMinutes() } }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (departures.isEmpty()) Text(emptyText ?: tr("ml.no_trains"), fontSize = 13.sp, color = Zinc500, modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
        departures.forEach { d ->
            key(d.trainNumber ?: "${d.departureMins}-${d.destinationCode}") {
                StationDepartureCard(d, ctx, fromCode, fromName, countdown, nowMins, lang, onTap, onTrackLive)
            }
        }
    }
}

@Composable
private fun StationDepartureCard(
    d: MlDeparture, ctx: SpeedCtx, fromCode: String, fromName: String, countdown: Boolean, nowMins: Int, lang: String,
    onTap: (MlDeparture) -> Unit, onTrackLive: ((MlDeparture) -> Unit)?
) {
    // Timetable rows (no train number): where the timetable puts the train.
    val near = remember(fromCode, d.destinationCode, d.departureMins, nowMins) {
        if (d.trainNumber != null) null else estimateCurrentStation(fromCode, d.destinationCode, d.departureMins, nowMins)?.name
    }
    val ahead = minsAhead(d, nowMins)
    val dest = StationNameL10n.name(StationNameL10n.display(d.destination), lang, d.destinationCode)
    val line = d.trainNumber?.let { no -> no + (d.trainName?.takeIf { it.isNotBlank() }?.let { " : " + trainEnds(it, lang) } ?: "") }
        ?: tr("bw.timetable")
    val strip = stripStyle(d.trainName ?: "", d.speedAt(ctx), lang)
    val countdownText = if (!countdown) null else if (ahead == 0) tr("live.due_now") else trf("bw.in_min", ahead)
    // "4:32 PM", as the design (departureStr is the board's compact "4:32P").
    val time = "%d:%02d %s".format((d.departureMins / 60 % 12).let { if (it == 0) 12 else it }, d.departureMins % 60,
        if (d.departureMins / 60 % 24 < 12) "AM" else "PM")
    CompactTrainCard(
        strip = strip, time = time, destination = dest, isAc = d.isAc, trainLine = line,
        a11y = listOfNotNull(time, countdownText, dest, strip.first, if (d.isAc) "AC" else null, line).joinToString(", "),
        number = d.trainNumber, positionName = d.trainName?.takeIf { it.isNotBlank() } ?: "Local ${d.trainNumber}",
        minsAway = ahead, atCodes = railCodes(fromCode), atMs = d.expectedAtMs, timetableNear = near,
        platform = d.platformText ?: d.platform.takeIf { it > 0 }?.toString(), delay = d.delayMinutes ?: 0,
        loadStops = {
            // From here to where the train ends (offline network).
            offlineStops(MumbaiLocalNetwork.find(fromName) ?: MumbaiLocalNetwork.find(fromCode),
                         MumbaiLocalNetwork.find(StationNameL10n.display(d.destination)) ?: MumbaiLocalNetwork.find(d.destination)
                             ?: MumbaiLocalNetwork.find(d.destinationCode))
        },
        onOpen = { onTap(d) }, onTrackLive = onTrackLive?.let { cb -> { cb(d) } },
        favourite = d.trainNumber?.let { no -> { FavouriteTrain(no, d.trainName ?: "Local $no", fromCode, fromName, d.destinationCode, d.destination, d.departureStr, "") } })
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
    // Once a minute: TrainPositions decides whether that needs a RailRadar request.
    if (lookUp) LaunchedEffect(number) { while (true) { TrainPositions.refresh(number, atCodes, atMs); delay(60_000) } }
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

/** Track Live: a crosshair ring with a navigation arrow inside (same as iOS). */
val TrackLiveIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder("TrackLive", 24.dp, 24.dp, 24f, 24f).apply {
        val stroke = androidx.compose.ui.graphics.SolidColor(Color.Black)
        fun line(d: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) = addPath(
            androidx.compose.ui.graphics.vector.PathBuilder().apply(d).nodes, stroke = stroke, strokeLineWidth = 2.2f,
            strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round, strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round)
        // Ring (radius 8.64 about the centre)
        line { moveTo(12f, 3.36f); arcTo(8.64f, 8.64f, 0f, true, true, 11.99f, 3.36f); close() }
        // Ticks at 12, 3, 6 and 9 o'clock
        line { moveTo(12f, 0.5f); lineTo(12f, 6f); moveTo(12f, 18f); lineTo(12f, 23.5f)
               moveTo(0.5f, 12f); lineTo(6f, 12f); moveTo(18f, 12f); lineTo(23.5f, 12f) }
        // Navigation arrow, pointing up
        line { moveTo(12f, 7.9f); lineTo(15.6f, 16.1f); lineTo(12f, 14.2f); lineTo(8.4f, 16.1f); close() }
    }.build()
}
