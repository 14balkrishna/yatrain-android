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

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.rotate
import com.yatrain.app.R
import android.content.Context
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import com.yatrain.app.services.local.MumbaiTimetable
import com.yatrain.app.services.local.NextTrainWidget
import com.yatrain.app.services.local.TrainVoice
import androidx.compose.material.icons.filled.VolumeUp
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
import com.yatrain.app.i18n.IosStrings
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
            Text(picked?.let { timeChipText(it, LocalStrings.current.langCode) } ?: tr("bw.now"),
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
        // The day too (today and the next 6), as iOS: a service day runs 3 AM to 3 AM.
        val today = MumbaiTimetable.todayServiceDate()
        var dayIdx by remember { mutableIntStateOf(vm.dayOffset().coerceIn(0, MumbaiTimetable.MAX_DAYS - 1)) }
        val lang = LocalStrings.current.langCode
        AlertDialog(onDismissRequest = { picking = false },
            title = { Text(tr("bw.pick_time")) },
            text = { Column {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    (0 until MumbaiTimetable.MAX_DAYS).forEach { i ->
                        val on = i == dayIdx
                        Text(dayLabel(today.plusDays(i.toLong()), i, lang), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            color = if (on) Color.White else Navy, maxLines = 1, softWrap = false,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Navy else Color(0xFFEEF1F6))
                                .clickable { dayIdx = i }.padding(horizontal = 12.dp, vertical = 7.dp))
                    }
                }
                TimePicker(state)
            } },
            confirmButton = { TextButton(onClick = {
                val d = MumbaiTimetable.atMs(today.plusDays(dayIdx.toLong()), state.hour * 60 + state.minute)
                vm.setTime(d); picking = false }) { Text(tr("bw.done")) } },
            dismissButton = { TextButton(onClick = { vm.setTime(null); picking = false }) { Text(tr("bw.reset_now")) } })
    }
}

/** "Today", "Tomorrow", then "Sat 19". */
private fun dayLabel(date: java.time.LocalDate, offset: Int, lang: String): String = when (offset) {
    0 -> com.yatrain.app.i18n.AndroidExtraStrings.t("today", lang)
    1 -> com.yatrain.app.i18n.IosStrings.t("bw.tomorrow", lang).replaceFirstChar { it.uppercase() }
    else -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale(lang)) + " " + date.dayOfMonth
}

/** The time chip: "9:18 PM", "Tomorrow 9:18 PM", "Fri 9:18 PM". */
private fun timeChipText(ms: Long, lang: String): String {
    val time = Instant.ofEpochMilli(ms).atZone(IST).toLocalTime().toString().take(5).to12Hour()
    val date = MumbaiTimetable.serviceDateOf(ms)
    return when (val off = java.time.temporal.ChronoUnit.DAYS.between(MumbaiTimetable.todayServiceDate(), date).toInt()) {
        0 -> time
        1 -> dayLabel(date, off, lang) + " " + time
        else -> date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale(lang)) + " " + time
    }
}

/** "Fri, 18 Dec" for the day note. */
fun dayTitle(date: java.time.LocalDate, lang: String): String =
    date.format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM", java.util.Locale(lang)))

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
        if (com.yatrain.app.ui.screens.favourites.FavouritesFeature.onLocalCards) {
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

private val FavBlue = Color(0xFF1D5BD6)
private val LiveGreen = Color(0xFF1E9E3E)

/** A card action as a line icon: no box behind it, 24 dp tall in the row (the card keeps its height)
 *  but tappable over 44 × 44 (the touch area reaches past the drawn bounds). */
@Composable
private fun CardIcon(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Box(Modifier.cardTouchArea()
            .clickable(onClickLabel = label, onClick = onClick, indication = null,
                interactionSource = remember { MutableInteractionSource() })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center) { icon() }
}

/** 34 × 24 dp in the row, but measured 44 × 44 so the tap area reaches past the drawn bounds. */
internal fun Modifier.cardTouchArea(): Modifier = this.layout { m, _ ->
    val touch = 44.dp.roundToPx(); val w = 34.dp.roundToPx(); val h = 24.dp.roundToPx()
    val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(touch, touch))
    layout(w, h) { p.place((w - touch) / 2, (h - touch) / 2) }
}

/** Live: a train with signal waves rising from its top-right corner. */
@Composable
private fun LiveGlyph() {
    Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
        Icon(Icons.Outlined.Tram, null, tint = LiveGreen, modifier = Modifier.size(22.dp))
        Icon(Icons.Filled.Wifi, null, tint = LiveGreen,
            modifier = Modifier.size(10.dp).align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp).rotate(45f))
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
    /** In place of the live position: "Already left" or "Scheduled" (another day). */
    status: String? = null,
    /** The train's every halt with the moving train, in place of the plain stop list. */
    timeline: TimelineSpec? = null,
    /** Fast or slow advisor line under the train's ends. */
    tip: TrainTip? = null,
    /** Learns your routine: this train was opened or followed on the commuter's route. */
    onNote: (() -> Unit)? = null,
    /** Crowd signal (peak-hour estimate): 2 packed, 1 busy, 0 easier; null = none. */
    crowd: Int? = null,
    /** Trust label beside the platform: false for trains that have gone. */
    showTrust: Boolean = true,
    /** The station board tracks this train live (no live position of its own yet). */
    boardLive: Boolean = false,
    /** Share my live trip (today's trains only). */
    share: ShareTrip? = null,
    /** Will I make it? on foot to the station. */
    walk: WalkTip? = null,
) {
    val lang = LocalStrings.current.langCode
    var expanded by remember { mutableStateOf(false) }
    var stops by remember { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(expanded) { if (expanded && stops == null) stops = loadStops() }
    // Ladies specials: the whole card is pink.
    val ladies = strip.second == CardPink
    val nowTrain = LocalNowTrain.current
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().shadow(3.dp, shape, ambientColor = Color(0x22000000), spotColor = Color(0x22000000))
        .clip(shape).background(if (ladies) CardPinkBg else if (nowTrain) NowTrainBg else Color.White)
        .border(if (nowTrain) 1.5.dp else 1.dp, if (ladies) CardPink.copy(alpha = 0.5f) else if (nowTrain) NowTrainBorder else Color.Transparent, shape)
        .animateContentSize()) {
        // ▌S▐ 4:32 PM  CSMT        │ ⌖ At Charni Road   ● Running now
        // ▌L▐ 98550 : VASHI - CSMT
        // ▌W▐ PF: 1                          [ Stops ] [ Track live ]
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Strip(strip.first, strip.second, lang == "en")
            // Compact: 6 dp padding and 2 dp between the three lines (the text sizes are unchanged).
            Column(Modifier.weight(1f).padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                    Box(Modifier.width(RightWidth)) {
                        if (status != null) Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(IconGap), contentAlignment = Alignment.CenterStart) {
                                Icon(Icons.Filled.MyLocation, null, tint = Zinc400, modifier = Modifier.size(12.dp))
                            }
                            Text(status, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Zinc400, maxLines = 1)
                        } else PositionLine(number, positionName, minsAway, atCodes, atMs, timetableNear)
                    }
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
                if (walk != null) WalkLine(walk)
                if (tip != null) Row(
                    Modifier.clip(RoundedCornerShape(50)).background(if (tip.wait) Color(0xFFFFEDD5) else Color(0xFFDCFCE7))
                        .padding(horizontal = 8.dp, vertical = 3.dp).semantics(mergeDescendants = true) { },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val c = if (tip.wait) Color(0xFF9A3412) else Color(0xFF166534)
                    Icon(if (tip.wait) Icons.Filled.HourglassTop else Icons.Filled.Bolt, null, tint = c, modifier = Modifier.size(12.dp))
                    Text(tip.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = c, lineHeight = 14.sp)
                }
                // "PF: 1" · Stops · Track live
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val pfA11y = trf("bw.pf", platform?.takeIf { it.isNotBlank() } ?: "–")
                    Text(androidx.compose.ui.text.buildAnnotatedString {
                            append(tr("bw.pf_label") + " ")
                            withStyle(androidx.compose.ui.text.SpanStyle(fontSize = 18.sp)) { append(platform?.takeIf { it.isNotBlank() } ?: "–") }
                        }, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 20.sp,
                        color = if (platform.isNullOrBlank()) Zinc400 else Color(0xFF111827), maxLines = 1, softWrap = false,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = pfA11y })
                    if (showTrust && status == null && number != null) TrustChip(number, delay, boardLive)
                    Spacer(Modifier.weight(1f))
                    // Fav | Stops | Live — line icons, no box; the card keeps its height.
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (number != null && favourite != null) {
                            com.yatrain.app.ui.screens.favourites.FavouriteCardIcon(number, favourite, Modifier.cardTouchArea()) { fav ->
                                // Saved: the heart fills in. (FavouriteCardIcon handles the tap, so this is drawing only.)
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, null,
                                        tint = FavBlue, modifier = Modifier.size(23.dp))
                                }
                            }
                        }
                        val stopsLabel = tr(if (expanded) "bw.hide_btn" else "bw.stops_btn")
                        // Stop hand with an arrow over its palm: ↓ shows the stops, ↑ hides them.
                        CardIcon(stopsLabel, { expanded = !expanded; if (expanded) onNote?.invoke() }) {
                            Box(Modifier.size(26.dp), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.PanTool, null, tint = StopsRed, modifier = Modifier.size(21.dp))
                                Icon(if (expanded) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, null, tint = Color.Black,
                                    modifier = Modifier.align(Alignment.BottomCenter).offset(y = 4.dp).size(14.dp)
                                        .clip(CircleShape).background(Color.White).padding(1.dp))
                            }
                        }
                        if (onTrackLive != null) CardIcon(tr("ml.track_live"), onTrackLive) { LiveGlyph() }
                    }
                }
            }
        }
        if (expanded) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(if (ladies) CardPink.copy(alpha = 0.25f) else Color(0xFFEEF1F6)))
            if (share != null && number != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShareTripButton(share, number, delay)
                if (share.departsSchedMs != null) FollowButton(share, number, delay, onNote)
                if (share.departsSchedMs != null && share.voice != null) SpeakButton(share, number, delay)
            }
            if (crowd != null) CrowdLine(crowd)
            if (timeline != null && hasTimeline(timeline.number)) Box(Modifier.padding(12.dp)) { TrainTimeline(timeline) }
            else Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

/** Trust label: where this card's time comes from. LIVE when RailRadar is tracking the train itself,
 *  EXPECTED when only the station board predicts it, else TIMETABLE — so nobody mistakes a guess for a fact. As iOS. */
@Composable
private fun TrustChip(number: String, boardDelay: Int, boardLive: Boolean) {
    val positions by TrainPositions.positions.collectAsState()
    val runs by TrainPositions.runs.collectAsState()
    val p = positions[number]
    val tracked = p?.state == TrainPositions.State.RUNNING && !p.estimated
    val delay = maxOf(0, minOf(boardDelay, runs[number]?.delay ?: boardDelay))
    val late = delay >= 2
    val (text, fg, bg) = when {
        tracked && late -> Triple(trf("trust.live_late", delay), Color(0xFFB91C1C), Color(0xFFFEE2E2))
        tracked -> Triple(tr("trust.live_ontime"), Color(0xFF166534), Color(0xFFDCFCE7))
        late -> Triple(trf("trust.expected_late", delay), Color(0xFF9A3412), Color(0xFFFFEDD5))
        boardLive -> Triple(tr("trust.expected_ontime"), Color(0xFF1E40AF), Color(0xFFDBEAFE))
        else -> Triple(tr("trust.timetable"), Color(0xFF6B7280), Color(0xFFF3F4F6))
    }
    Text(text, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 6.dp, vertical = 2.dp))
}

/** What "Share my trip" needs besides the live state: the card's time and train, and where the commuter gets off. */
data class ShareTrip(val time: String, val trainLine: String, val reachName: String? = null, val reachSchedMs: Long? = null,
                     /** Follow on lock screen: the route title and when the train is due at the commuter's station. */
                     val route: String = "", val departsSchedMs: Long? = null,
                     /** Voice in your language: what to read aloud (minutes and delay are filled in live). */
                     val voice: TrainVoice.Say? = null)

/** Share my live trip: which train, where it is now, how late, and when it reaches the commuter's stop. As iOS. */
@Composable
private fun ShareTripButton(s: ShareTrip, number: String, boardDelay: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lang = LocalStrings.current.langCode
    val positions by TrainPositions.positions.collectAsState()
    val runs by TrainPositions.runs.collectAsState()
    val label = tr("share.trip.btn")
    Row(Modifier.padding(start = 12.dp, top = 10.dp).clip(RoundedCornerShape(50)).background(FavBlue.copy(alpha = 0.08f))
        .clickable(onClickLabel = label) {
            val p = positions[number]
            val delay = maxOf(0, minOf(boardDelay, runs[number]?.delay ?: boardDelay))
            // "5:28P" (the card's compact time) reads as "5:28 PM" in a message.
            val time = s.time.replace(Regex("(\\d)\\s*([AP])M?$"), "$1 $2M")
            val parts = mutableListOf(IosStrings.f("share.trip.on", lang, time, s.trainLine))
            if (p != null && p.state == TrainPositions.State.RUNNING && p.stationName.isNotBlank()) {
                val at = StationNameL10n.name(StationNameL10n.display(p.stationName), lang, p.stationCode.ifBlank { null })
                parts += if (delay >= 2) IosStrings.f("share.trip.pos_late", lang, at, delay) else IosStrings.f("share.trip.pos_ontime", lang, at)
            } else if (delay >= 2) parts += IosStrings.f("share.trip.late", lang, delay)
            if (s.reachName != null && s.reachSchedMs != null) {
                val t = java.time.Instant.ofEpochMilli(s.reachSchedMs + delay * 60_000L).atZone(java.time.ZoneId.of("Asia/Kolkata"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
                parts += IosStrings.f("share.trip.reach", lang, s.reachName, t)
            }
            parts += IosStrings.f("share.trip.footer", lang)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, parts.joinToString(" "))
            ctx.startActivity(android.content.Intent.createChooser(send, label))
        }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Filled.Share, null, tint = FavBlue, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = FavBlue)
    }
}

/** Follow on lock screen: an ongoing notification counting down to this train's departure (as iOS's Live Activity). */
@Composable
private fun FollowButton(s: ShareTrip, number: String, boardDelay: Int, onNote: (() -> Unit)? = null) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lang = LocalStrings.current.langCode
    val positions by TrainPositions.positions.collectAsState()
    val runs by TrainPositions.runs.collectAsState()
    var on by remember { mutableStateOf(NextTrainWidget.following == number) }
    val delay = maxOf(0, minOf(boardDelay, runs[number]?.delay ?: boardDelay))
    val p = positions[number]
    val status = listOfNotNull(
        if (delay >= 2) IosStrings.f("lock.late", lang, delay) else IosStrings.f("lock.ontime", lang),
        p?.takeIf { it.state == TrainPositions.State.RUNNING && it.stationName.isNotBlank() }?.let {
            IosStrings.f("ml.pos.at", lang, StationNameL10n.name(StationNameL10n.display(it.stationName), lang, it.stationCode.ifBlank { null })) }
    ).joinToString(" · ")
    val departs = (s.departsSchedMs ?: 0L) + delay * 60_000L
    // While followed: the notification keeps the live delay and position (the card refreshes them).
    if (on) LaunchedEffect(status, departs) { NextTrainWidget.follow(ctx, number, s.trainLine, s.route, departs, status) }
    val label = tr(if (on) "lock.stop" else "lock.follow")
    val color = if (on) Color(0xFF6B7280) else Color(0xFF6D28D9)
    Row(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.08f))
        .clickable(onClickLabel = label) {
            if (on) NextTrainWidget.stop(ctx) else { NextTrainWidget.follow(ctx, number, s.trainLine, s.route, departs, status); onNote?.invoke() }
            on = !on
        }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(if (on) Icons.Filled.LockOpen else Icons.Filled.Lock, null, tint = color, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/**
 * Crowd signal, as an estimate from the hour and the direction (as iOS CrowdGuess.swift): towards town in
 * the morning rush and away from it in the evening rush is packed; the other way, or the edges of the rush,
 * busy; otherwise easier. Saturday one step lighter; no guess on Sundays or for trains that neither start nor
 * end in town. 2 packed, 1 busy, 0 easier, null none. [minute] is the minute of day at the commuter's station.
 */
object CrowdGuess {
    private val town = listOf("CSMT", "CST", "CHURCHGATE", "DADAR", "MUMBAI CENTRAL", "PAREL")
    private fun isTown(s: String) = s.uppercase().let { u -> town.any { it in u } }

    fun level(name: String, destination: String, minute: Int): Int? {
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata"))
        val weekday = cal.get(java.util.Calendar.DAY_OF_WEEK)
        if (weekday == java.util.Calendar.SUNDAY) return null
        val ends = name.replace(Regex("\\s+(AC\\s+)?((Fast|Slow|Semi[\\s-]?Fast)\\s+)?(EMU\\s+)?Local\\s*$", RegexOption.IGNORE_CASE), "")
            .trim().split(" - ")
        val src = if (ends.size >= 2) ends.first() else ""
        val dst = if (ends.size >= 2) ends.last() else destination
        val toward = isTown(dst) && !isTown(src)
        val away = isTown(src) && !isTown(dst)
        if (!toward && !away) return null
        val m = minute
        val amPeak = m in 450..660; val amEdge = m in 420 until 450 || m in 661 until 720
        val pmPeak = m in 1020..1290; val pmEdge = m in 990 until 1020 || m in 1291 until 1350
        var level = if (toward) (if (amPeak) 2 else if (amEdge || pmPeak) 1 else 0)
                    else (if (pmPeak) 2 else if (pmEdge || amPeak) 1 else 0)
        if (weekday == java.util.Calendar.SATURDAY) level = maxOf(0, level - 1)
        return level
    }
}

@Composable
private fun CrowdLine(level: Int) {
    val color = when (level) { 2 -> Color(0xFFB91C1C); 1 -> Color(0xFF9A3412); else -> Color(0xFF15803D) }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Filled.Groups, null, tint = color, modifier = Modifier.size(15.dp))
        Text(tr(when (level) { 2 -> "crowd.packed"; 1 -> "crowd.busy"; else -> "crowd.light" }),
            fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

/** Voice in your language: reads the train aloud (as iOS). */
@Composable
private fun SpeakButton(s: ShareTrip, number: String, boardDelay: Int) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lang = LocalStrings.current.langCode
    val runs by TrainPositions.runs.collectAsState()
    val delay = maxOf(0, minOf(boardDelay, runs[number]?.delay ?: boardDelay))
    val label = tr("voice.btn")
    Box(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).background(FavBlue.copy(alpha = 0.08f))
        .clickable(onClickLabel = label) {
            val mins = Math.floorDiv((s.departsSchedMs ?: 0L) + delay * 60_000L - System.currentTimeMillis(), 60_000L).toInt()
            s.voice?.let { TrainVoice.speak(ctx, it.copy(minutes = mins, late = delay), lang) }
        }.padding(horizontal = 11.dp, vertical = 6.dp).semantics { contentDescription = label }) {
        @Suppress("DEPRECATION") Icon(Icons.Filled.VolumeUp, null, tint = FavBlue, modifier = Modifier.size(16.dp))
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

/**
 * My Trains: every saved train, wherever it boards and on whichever line (not only the ones passing the
 * station on screen), under its trip "Dadar → Thane", at its saved times today.
 */
@Composable
fun MyTrainsList(favs: List<FavouriteTrain>, onOpen: (LocalTrainRow, MlStation, MlStation) -> Unit,
                 onTrackLive: ((LocalTrainRow) -> Unit)? = null,
                 near: MlStation? = null, onUseTrip: (MlStation, MlStation) -> Unit = { _, _ -> }) {
    val usuals by com.yatrain.app.services.local.CommuteRoutine.usuals.collectAsState()
    val lang = LocalStrings.current.langCode
    val zone = java.time.ZoneId.of("Asia/Kolkata")
    val midnight = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
    val now = System.currentTimeMillis()
    fun mins(hhmm: String) = com.yatrain.app.services.favourites.TrainFavouritesStore.minutes(hhmm)
    data class Trip(val from: MlStation, val to: MlStation, val rows: List<LocalTrainRow>)
    val trips = favs.mapNotNull { f ->
        val from = networkStationFor(f.fromCode, f.fromName) ?: return@mapNotNull null
        val to = networkStationFor(f.toCode, f.toName) ?: from
        val dep = mins(f.departure) ?: return@mapNotNull null
        val at = midnight + dep * 60_000L
        val left = Math.floorDiv(at - now, 60_000L).toInt()
        val dur = mins(f.arrival)?.let { (it - dep + 1440) % 1440 }?.takeIf { it in 1..300 }
        val fast = com.yatrain.app.services.local.MumbaiTimetable.isFast(f.number)
        Triple(from, to, LocalTrainRow(f.number, f.name, f.departure, f.arrival, left, false, dur, "", 0, false,
            when (fast) { true -> BwSpeed.FAST; false -> BwSpeed.SLOW; else -> BwSpeed.ALL }, false, f.runningDays,
            f.fromCode, f.toCode, f.toName, atMs = at, past = left < 0))
    }.groupBy { it.first.code + ">" + it.second.code }
        .map { (_, v) -> Trip(v.first().first, v.first().second, v.map { it.third }.sortedBy { it.atMs }) }
        .sortedBy { it.rows.first().atMs }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        UsualSection(usuals, near, onUseTrip)
        if (trips.isEmpty() && usuals.isEmpty()) Text(tr("bw.my_trains_empty"), fontSize = 13.sp, color = Zinc500,
            modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
        trips.forEach { t ->
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Favorite, null, tint = FavBlue, modifier = Modifier.size(13.dp))
                // Long names wrap: never cut off.
                Text(StationNameL10n.name(t.from.name, lang) +
                        (if (t.to.code != t.from.code) " → " + StationNameL10n.name(t.to.name, lang) else ""),
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = CardNavy)
            }
            t.rows.forEach { r -> key(r.number) {
                RouteCard(r, true, t.from, t.to, lang, true, onTrackLive = onTrackLive?.let { cb -> { cb(r) } }) { onOpen(r, t.from, t.to) }
            } }
        }
    }
}

private val RoutinePurple = Color(0xFF6D28D9)

/** Your usual trips (Learns your routine), at the top of My Trains. As iOS usualSection. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun UsualSection(usuals: List<com.yatrain.app.services.local.CommuteRoutine.Usual>, near: MlStation?,
                         onUseTrip: (MlStation, MlStation) -> Unit) {
    if (usuals.isEmpty()) return
    val R = com.yatrain.app.services.local.CommuteRoutine
    val list = R.ordered(usuals, near)
    var timeFor by remember { mutableStateOf<com.yatrain.app.services.local.CommuteRoutine.Usual?>(null) }
    var askForget by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Autorenew, null, tint = RoutinePurple, modifier = Modifier.size(14.dp))
            Text(tr("routine.section"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = RoutinePurple)
        }
        list.forEachIndexed { i, u -> key(u.id) {
            UsualCard(u, now = i == 0 && R.isNow(u, near), onUse = { R.stations(u)?.let { (f, t) -> onUseTrip(f, t) } },
                onChangeTime = { timeFor = u }, onNotMine = { R.hide(u) }, onForget = { askForget = true })
        } }
    }
    timeFor?.let { u ->
        val state = androidx.compose.material3.rememberTimePickerState(u.minute / 60, u.minute % 60, false)
        AlertDialog(onDismissRequest = { timeFor = null },
            title = { Text(tr("routine.change_time")) },
            text = { androidx.compose.material3.TimePicker(state) },
            confirmButton = { TextButton({ R.setTime(u, state.hour * 60 + state.minute); timeFor = null }) { Text(tr("routine.save")) } },
            dismissButton = { TextButton({ timeFor = null }) { Text(tr("fav.close")) } })
    }
    if (askForget) AlertDialog(onDismissRequest = { askForget = false },
        title = { Text(tr("routine.forget_q")) },
        confirmButton = { TextButton({ askForget = false; R.forget() }) { Text(tr("routine.forget"), color = Color(0xFFB91C1C)) } },
        dismissButton = { TextButton({ askForget = false }) { Text(tr("fav.close")) } })
}

/** One usual trip. From and To each get their own line and wrap: a long name is never cut off. */
@Composable
private fun UsualCard(u: com.yatrain.app.services.local.CommuteRoutine.Usual, now: Boolean, onUse: () -> Unit,
                      onChangeTime: () -> Unit, onNotMine: () -> Unit, onForget: () -> Unit) {
    val lang = LocalStrings.current.langCode
    val R = com.yatrain.app.services.local.CommuteRoutine
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(if (now) Color(0xFFF5F0FF) else Color.White)
        .border(if (now) 1.5.dp else 1.dp, if (now) RoutinePurple.copy(alpha = 0.5f) else Color(0xFFE5E7EB), RoundedCornerShape(12.dp))
        .clickable(onClick = onUse).padding(12.dp), verticalAlignment = Alignment.Top) {
        // From ● — To ●, as the stops timeline.
        Column(Modifier.padding(top = 6.dp, end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(9.dp).border(2.dp, RoutinePurple, CircleShape))
            Box(Modifier.width(2.dp).height(18.dp).background(RoutinePurple.copy(alpha = 0.35f)))
            Box(Modifier.size(9.dp).clip(CircleShape).background(RoutinePurple))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(StationNameL10n.name(u.fromName, lang), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CardNavy)
            Text(StationNameL10n.name(u.toName, lang), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = CardNavy)
            Text(if (u.suggested) tr("routine.suggested")
                 else R.daysText(u.days, lang) + " · " + IosStrings.f("routine.around", lang, R.clock(u.minute)),
                fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Color(0xFF4B5563))
            if (u.trainNumber != null && u.trainTime != null)
                Text(IosStrings.f("routine.train", lang, R.clock(R.hhmm(u.trainTime) ?: u.minute), u.trainNumber),
                    fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = RoutinePurple)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (now) Text(tr("routine.now"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(RoutinePurple).padding(horizontal = 8.dp, vertical = 3.dp))
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.MoreHoriz, tr("routine.change_time"), tint = Color(0xFF6B7280))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (!u.suggested) DropdownMenuItem(text = { Text(tr("routine.change_time")) }, onClick = { menu = false; onChangeTime() })
                    DropdownMenuItem(text = { Text(tr("routine.not_mine")) }, onClick = { menu = false; onNotMine() })
                    DropdownMenuItem(text = { Text(tr("routine.forget"), color = Color(0xFFB91C1C)) }, onClick = { menu = false; onForget() })
                }
            }
        }
    }
}

@Composable
fun LocalRouteList(rows: List<LocalTrainRow>, loading: Boolean, countdown: Boolean, from: MlStation, to: MlStation, onOpen: (LocalTrainRow) -> Unit, onTrackLive: ((LocalTrainRow) -> Unit)? = null, emptyText: String? = null,
                   day: DayView? = null) {
    val lang = LocalStrings.current.langCode
    // Fast or slow advisor: today, which of the next trains gets there first (iOS: BetweenResultsList.advise).
    val runs by com.yatrain.app.services.live.TrainPositions.runs.collectAsState()
    val reachName = StationNameL10n.name(rows.firstOrNull()?.changeAt ?: to.name, lang)
    val tips = if (countdown && (day?.liveDay ?: true))
                   adviseTrains(rows, reachName, lang, runs.mapValues { it.value.delay })
               else emptyMap()
    val fix by CommuterLocation.fix.collectAsState()
    val walks = if (countdown && day?.liveDay == true) {
        val now = System.currentTimeMillis()
        walkTips(rows.filter { it.atMs > 0 }.map { r -> Triple(r.number, Math.floorDiv(r.atMs - now, 60_000L).toInt(),
            maxOf(0, minOf(r.delay, runs[r.number]?.delay ?: r.delay))) }, fix?.let { haversineKm(it.first, it.second, from.lat, from.lng) }, lang)
    } else emptyMap()
    // Next train on the home screen: the route's next trains go to the widget (as iOS).
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    if (countdown && day?.liveDay == true) {
        val now = System.currentTimeMillis()
        val next = rows.filter { it.atMs > 0 }.map { it to maxOf(0, minOf(it.delay, runs[it.number]?.delay ?: it.delay)) }
            .filter { (r, d) -> r.atMs + d * 60_000L >= now }.take(8).sortedBy { (r, d) -> r.atMs + d * 60_000L }
        val title = StationNameL10n.name(from.name, lang) + " → " + reachName
        val key = next.joinToString(",") { (r, d) -> "${r.number}:$d:${r.platform}" } + title
        LaunchedEffect(key) {
            NextTrainWidget.save(appCtx, NextTrainWidget.Snapshot(title, next.map { (r, d) ->
                val speed = when (r.speed) { BwSpeed.FAST -> IosStrings.f("bw.fast", lang); BwSpeed.SLOW -> IosStrings.f("bw.slow", lang); else -> "" }
                NextTrainWidget.Train(r.atMs + d * 60_000L, r.departure.to12Hour().replace(Regex("(\\d)\\s*([AP])M?$"), "$1 $2M"),
                    listOf(speed, r.platform.takeIf { it.isNotBlank() }?.let { IosStrings.f("bw.pf", lang, it) } ?: "").filter { it.isNotBlank() }.joinToString(" · "),
                    if (d >= 2) IosStrings.f("lock.late", lang, d) else "")
            }, IosStrings.f("widget.empty", lang)))
        }
    }
    // Disruption rescue: many of the next trains badly late (as iOS).
    val rescue = if (countdown && day?.liveDay == true) {
        val now = System.currentTimeMillis()
        disruption(rows.filter { it.atMs > 0 }.map { r ->
            DisruptRow(Math.floorDiv(r.atMs - now, 60_000L).toInt(), maxOf(0, minOf(r.delay, runs[r.number]?.delay ?: r.delay)),
                r.durationMin, r.departure.to12Hour().replace(Regex("(\\d)\\s*([AP])M?$"), "$1 $2M"))
        }, reachName, lang, fix?.let { haversineKm(it.first, it.second, from.lat, from.lng) })
    } else null
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        when {
            loading && rows.isEmpty() -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Blue) }
            rows.isEmpty() -> Text(emptyText ?: if (day != null) tr("ml.no_trains_route") else AndroidExtraStrings.t("no_direct_route", lang), fontSize = 13.sp, color = Zinc500, modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
            // A late train counts as gone only once it has actually left (its delay is added), as iOS.
            day != null && rows.any { it.atMs > 0 } -> DayList(rows, { it.atMs }, { it.number }, day,
                leavesMs = { if (day.liveDay) it.atMs + maxOf(0, it.delay) * 60_000L else it.atMs }, banner = rescue,
                bannerKey = "${from.code}|${from.name}>${to.code}|${to.name}") { r ->
                RouteCard(r, countdown, from, to, lang, day.liveDay, tips[r.number], walk = walks[r.number], onTrackLive = onTrackLive?.let { cb -> { cb(r) } }) { onOpen(r) } }
            else -> rows.forEach { r -> key(r.number) { RouteCard(r, countdown, from, to, lang, true, tips[r.number], onTrackLive = onTrackLive?.let { cb -> { cb(r) } }) { onOpen(r) } } }
        }
    }
}

/** The commuter's last location fix (set whenever the board locates them). */
object CommuterLocation { val fix = kotlinx.coroutines.flow.MutableStateFlow<Pair<Double, Double>?>(null) }

/** Will I make it? 0 = leave in N min, 1 = leave now, 2 = can't be caught on foot. */
data class WalkTip(val text: String, val kind: Int)

/** As iOS: within 3 km, minutes on foot (≈ 1.3 × straight line at 4.8 km/h, plus 2 min to the platform)
 *  against the next trains' live departures ([rows]: number, minutes from now, live delay). */
internal fun walkTips(rows: List<Triple<String, Int, Int>>, km: Double?, lang: String): Map<String, WalkTip> {
    if (km == null || km > 3) return emptyMap()
    val walk = Math.ceil(km * 1.3 / 4.8 * 60).toInt() + 2
    val out = HashMap<String, WalkTip>()
    val missed = mutableListOf<String>()
    for ((no, mins, delay) in rows.filter { it.second + it.third >= 0 }.take(40)) {
        val leave = mins + delay - walk
        if (leave < 0) { out[no] = WalkTip(IosStrings.f("walk.miss", lang, walk), 2); missed += no; continue }
        // At most 3 "can't make it" lines just before the first train that can still be caught.
        missed.dropLast(3).forEach { out.remove(it) }
        out[no] = if (leave <= 1) WalkTip(IosStrings.f("walk.now", lang, walk), 1) else WalkTip(IosStrings.f("walk.go", lang, leave, walk), 0)
        break
    }
    return out
}

@Composable
private fun WalkLine(w: WalkTip) {
    val (fg, bg) = when (w.kind) { 0 -> Color(0xFF166534) to Color(0xFFDCFCE7); 1 -> Color(0xFF9A3412) to Color(0xFFFFEDD5)
                                   else -> Color(0xFF6B7280) to Color(0xFFF3F4F6) }
    Row(Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(@Suppress("DEPRECATION") Icons.Filled.DirectionsWalk, null, tint = fg, modifier = Modifier.size(12.dp))
        Text(w.text, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = fg, lineHeight = 14.sp)
    }
}

/** One train for [disruption]: minutes from now (timetable), live delay, minutes to the stop, card time. */
data class DisruptRow(val minutes: Int, val delay: Int, val durationMin: Int?, val time: String)
/** The disruption banner's two lines: how bad, and (between two stations) the train that gets there first. */
data class Disruption(val body: String, val best: String?)

/** Disruption rescue, as iOS: 3+ of the next 8 trains 15+ min late. */
internal fun disruption(rows: List<DisruptRow>, reachName: String, lang: String, km: Double? = null): Disruption? {
    val next = rows.filter { it.minutes + it.delay >= 0 }.take(8)
    val late = next.map { it.delay }.filter { it >= 15 }.sorted()
    if (late.size < 3) return null
    val body = IosStrings.f("disrupt.body", lang, late.size, next.size, late[late.size / 2])
    // Only a train the commuter can still reach (on foot, when they're near the station).
    val walk = km?.takeIf { it <= 3 }?.let { Math.ceil(it * 1.3 / 4.8 * 60).toInt() + 2 } ?: 0
    val b = next.filter { it.durationMin != null && it.minutes + it.delay >= walk }.minByOrNull { it.minutes + it.delay + it.durationMin!! }
    val best = b?.let {
        val reach = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Kolkata")).plusMinutes((it.minutes + it.delay + it.durationMin!!).toLong())
            .format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
        IosStrings.f("disrupt.best", lang, reachName, it.time, reach)
    }
    return Disruption(body, best)
}

@Composable
private fun RescueBanner(r: Disruption, key: String) {
    // ✕ hides it everywhere for the rest of the day (as iOS); it comes back tomorrow.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("yatrain_disrupt_hidden_v1", android.content.Context.MODE_PRIVATE) }
    val today = remember { java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString() }
    var closed by remember(key) { mutableStateOf(prefs.getString("closed_on", null) == today) }
    if (closed) return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFFFF7ED))
        .border(1.dp, Color(0xFFFDBA74), RoundedCornerShape(10.dp)).padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Filled.Warning, null, tint = Color(0xFFB45309), modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(tr("disrupt.title"), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF7C2D12))
            Text(r.body, fontSize = 13.sp, color = Color(0xFF7C2D12))
            r.best?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF166534)) }
        }
        IconButton(onClick = { prefs.edit().putString("closed_on", today).apply(); closed = true },
            modifier = Modifier.size(32.dp).offset(y = (-8).dp)) {
            Icon(Icons.Filled.Close, tr("fav.close"), tint = Color(0xFF9A3412), modifier = Modifier.size(18.dp))
        }
    }
}

/** A line under a train: "Wait for the 9:12 PM: …" ([wait]) or "Reaches Dadar 6 min before the 9:08 PM". */
data class TrainTip(val text: String, val wait: Boolean)

/**
 * Fast or slow advisor, as iOS: for the next few trains, is there one leaving up to 20 min later that gets
 * there 3+ min sooner, counting each train's live delay? Keyed by train number.
 */
internal fun adviseTrains(rows: List<LocalTrainRow>, station: String, lang: String,
                          runDelays: Map<String, Int> = emptyMap()): Map<String, TrainTip> {
    val now = System.currentTimeMillis()
    fun leaves(r: LocalTrainRow) = if (r.atMs > 0) Math.floorDiv(r.atMs - now, 60_000L).toInt() else r.minutes
    val list = rows.filter { !it.past && it.durationMin != null && leaves(it) + maxOf(0, it.delay) >= -1 }.take(10)
    // The station board can predict a delay for a train its own live feed shows on time (97238: board 21 min,
    // train "at Thane, 0 min"): the smaller wins. A lost train's feed delay runs away, so it never raises one.
    fun delay(r: LocalTrainRow) = maxOf(0, minOf(r.delay, runDelays[r.number] ?: r.delay))
    fun arrives(r: LocalTrainRow) = leaves(r) + delay(r) + (r.durationMin ?: 0)
    // "5:41P", or "5:41P (97402)" when another train leaves at the same time.
    fun label(r: LocalTrainRow) = r.departure.to12Hour().let { t ->
        if (list.any { it.departure == r.departure && it.number != r.number }) "$t (${r.number})" else t }
    val out = HashMap<String, TrainTip>()
    list.take(4).forEachIndexed { i, a ->
        if (out.containsKey(a.number)) return@forEachIndexed
        val b = list.drop(i + 1).filter { leaves(it) >= leaves(a) && leaves(it) - leaves(a) <= 20 }.minByOrNull(::arrives)
            ?: return@forEachIndexed
        val gain = arrives(a) - arrives(b)
        if (gain < 3) return@forEachIndexed
        out[a.number] = TrainTip(IosStrings.f("ml.adv.wait", lang, label(b), station, gain), true)
        out.putIfAbsent(b.number, TrainTip(IosStrings.f("ml.adv.faster", lang, station, gain, label(a)), false))
    }
    return out
}

private fun speedWord(s: BwSpeed, lang: String) = when (s) {
    BwSpeed.FAST, BwSpeed.SEMI -> IosStrings.t("bw.fast", lang)
    BwSpeed.SLOW -> IosStrings.t("bw.slow", lang)
    else -> ""
}

@Composable
private fun RouteCard(r: LocalTrainRow, countdown: Boolean, from: MlStation, to: MlStation, lang: String, liveDay: Boolean, tip: TrainTip? = null, walk: WalkTip? = null, onTrackLive: (() -> Unit)? = null, onOpen: () -> Unit) {
    val dest = StationNameL10n.name(r.changeAt ?: to.name, lang)
    // As the station board: the train's own ends — "98550 : VASHI - CSMT"
    val line = r.number + (r.name.takeIf { it.isNotBlank() }?.let { " : " + trainEnds(it, lang) } ?: "")
    val strip = stripStyle(r.name, r.speed, lang)
    // Minutes from now (the row's own minutes count from the chosen time).
    val fromNow = if (r.atMs > 0) Math.floorDiv(r.atMs - System.currentTimeMillis(), 60_000L).toInt() else r.minutes
    val countdownText = when { r.past || !liveDay -> null; r.tomorrow -> tr("bw.tomorrow"); !countdown -> null; r.minutes <= 0 -> tr("live.due_now"); else -> trf("bw.in_min", r.minutes) }
    CompactTrainCard(
        strip = strip, time = r.departure.to12Hour(), destination = dest, isAc = r.isAc, trainLine = line,
        a11y = listOfNotNull(r.departure.to12Hour(), countdownText, dest, strip.first, if (r.isAc) "AC" else null, line).joinToString(", "),
        number = r.number, positionName = r.name.ifBlank { "Local ${r.number}" },
        minsAway = if (r.tomorrow || !liveDay) Int.MAX_VALUE else fromNow, atCodes = railCodes(r.fromCode),
        atMs = if (r.atMs > 0) r.atMs else nextAtMs(r.departure, r.tomorrow),
        timetableNear = null, platform = r.platform, delay = r.delay,
        status = when { !liveDay -> tr("ml.pos.scheduled"); fromNow < -120 -> tr("ml.pos.left"); else -> null },
        timeline = run {
            val at = if (r.atMs > 0) r.atMs else nextAtMs(r.departure, r.tomorrow) ?: return@run null
            TimelineSpec(r.number, MumbaiTimetable.startMidnight(r.number, r.fromCode, at), board = r.fromCode,
                alight = r.toCode, live = liveDay, knownDelay = r.delay)
        },
        loadStops = {
            MumbaiTimetable.stopNames(r.number, listOf(r.fromCode), r.toCode)?.let { return@CompactTrainCard it }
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
        onOpen = onOpen, onTrackLive = onTrackLive, tip = tip, walk = walk, showTrust = liveDay && fromNow + maxOf(0, r.delay) >= 0, boardLive = r.live,
        onNote = if (liveDay && r.changeAt == null) ({ com.yatrain.app.services.local.CommuteRoutine.noteTrain(from, to, r.number, r.departure) }) else null,
        crowd = if (!liveDay || fromNow + maxOf(0, r.delay) < 0) null else r.departure.split(":").let { p ->
            if (p.size < 2) null else CrowdGuess.level(r.name, to.name, (p[0].toIntOrNull() ?: 0) * 60 + (p[1].take(2).toIntOrNull() ?: 0)) },
        share = if (!liveDay || fromNow + maxOf(0, r.delay) < -120) null else ShareTrip(r.departure.to12Hour(), line, dest,
            (if (r.atMs > 0) r.atMs else nextAtMs(r.departure, r.tomorrow))?.let { at -> r.durationMin?.let { at + it * 60_000L } },
            route = StationNameL10n.name(from.name, lang) + " → " + dest,
            departsSchedMs = (if (r.atMs > 0) r.atMs else nextAtMs(r.departure, r.tomorrow))?.takeIf { fromNow + maxOf(0, r.delay) >= 0 },
            voice = TrainVoice.Say(r.departure.to12Hour().replace(Regex("(\\d)\\s*([AP])M?$"), "$1 $2M"),
                speedWord(r.speed, lang), speedWord(r.speed, "en"), dest, r.changeAt ?: to.name, r.platform ?: "", 0, 0)),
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

/** Minutes until [d] leaves (live expected time when known); below zero once it has gone (full-day board). */
fun minsAhead(d: MlDeparture, nowMins: Int): Int =
    d.expectedAtMs?.let { Math.floorDiv(it - System.currentTimeMillis(), 60_000L).toInt().let { m -> if (m >= -1) maxOf(0, m) else m } }
        ?: ((d.departureMins - nowMins + 1440) % 1440).let { if (it > 1440 - 90) 0 else it }

/** The station board after the line, speed, AC and Next filters. */
fun filterStationBoard(departures: List<MlDeparture>, line: MlLine?, speed: BwSpeed, acOnly: Boolean, nextOnly: Boolean,
                       ctx: SpeedCtx, nowMins: Int, anchorMs: Long? = null): List<MlDeparture> = departures.filter { d ->
    (line == null || d.line == line) &&
    (speed == BwSpeed.ALL || d.speedAt(ctx) == speed) &&
    (!acOnly || d.isAc) &&
    (!nextOnly || (if (anchorMs != null && d.expectedAtMs != null)
        Math.floorDiv(d.expectedAtMs - anchorMs, 60_000L) in -1..MumbaiLocalViewModel.NEXT_MINS.toLong()
        else minsAhead(d, nowMins) in 0..MumbaiLocalViewModel.NEXT_MINS))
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
    day:          DayView? = null,
) {
    val lang = LocalStrings.current.langCode
    var nowMins by remember { mutableIntStateOf(currentDayMinutes()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); nowMins = currentDayMinutes() } }
    val runs by TrainPositions.runs.collectAsState()
    val fix by CommuterLocation.fix.collectAsState()
    val walks = if (countdown && day?.liveDay == true) {
        val now = System.currentTimeMillis()
        val st = mumbaiLocalStations.firstOrNull { it.code.equals(fromCode, true) }
        walkTips(departures.filter { it.trainNumber != null && (it.scheduledAtMs ?: it.expectedAtMs) != null }.map { d ->
            val b = d.delayMinutes ?: 0
            Triple(d.trainNumber!!, Math.floorDiv((d.scheduledAtMs ?: d.expectedAtMs!!) - now, 60_000L).toInt(),
                maxOf(0, minOf(b, runs[d.trainNumber]?.delay ?: b)))
        }, if (fix != null && st != null) haversineKm(fix!!.first, fix!!.second, st.lat, st.lng) else null, lang)
    } else emptyMap()
    // Disruption rescue: many of the next trains badly late (as iOS).
    val rescue = if (countdown && day?.liveDay == true) {
        val now = System.currentTimeMillis()
        disruption(departures.filter { it.trainNumber != null && (it.scheduledAtMs ?: it.expectedAtMs) != null }.map { d ->
            val b = d.delayMinutes ?: 0
            DisruptRow(Math.floorDiv((d.scheduledAtMs ?: d.expectedAtMs!!) - now, 60_000L).toInt(),
                maxOf(0, minOf(b, runs[d.trainNumber!!]?.delay ?: b)), null, "")
        }, "", lang)
    } else null
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (departures.isEmpty()) Text(emptyText ?: tr("ml.no_trains"), fontSize = 13.sp, color = Zinc500, modifier = Modifier.fillMaxWidth().padding(vertical = 30.dp))
        else if (day != null && departures.all { it.expectedAtMs != null })
            DayList(departures, { it.scheduledAtMs ?: it.expectedAtMs!! }, { it.trainNumber ?: "${it.departureMins}-${it.destinationCode}" }, day,
                leavesMs = { maxOf(it.expectedAtMs!!, it.scheduledAtMs ?: 0L) }, banner = rescue, bannerKey = "$fromCode|$fromName") { d ->
                StationDepartureCard(d, ctx, fromCode, fromName, countdown, nowMins, lang, onTap, onTrackLive, day.liveDay,
                    walk = d.trainNumber?.let { walks[it] }) }
        else departures.forEach { d ->
            key(d.trainNumber ?: "${d.departureMins}-${d.destinationCode}") {
                StationDepartureCard(d, ctx, fromCode, fromName, countdown, nowMins, lang, onTap, onTrackLive)
            }
        }
    }
}

/** How the day's list is shown: where it opens, whether it's today, and where it goes next. */
data class DayView(
    /** Where the list opens: the picked time, else now. */
    val anchorMs: Long,
    /** Today (live positions, the Now line); false for another day's timetable. */
    val liveDay: Boolean,
    /** The red Now line between gone and coming trains (today at the current time). */
    val nowLine: Boolean,
    /** An hour heading whenever the hour changes (time order only). */
    val hourHeaders: Boolean,
    /** A new station, day or time: earlier trains fold away again. */
    val resetKey: Any,
    /** The next day's trains (null on the last day the picker offers). */
    val onNextDay: (() -> Unit)?,
)

private const val DayPage = 40

/** The current train (the next to leave): its card is drawn in pastel. */
internal val LocalNowTrain = androidx.compose.runtime.compositionLocalOf { false }
internal val NowTrainBg = Color(0xFFFEFAE7)
internal val NowTrainBorder = Color(0xFFF2C14E)

/**
 * A whole day's trains, as iOS: the list opens at [DayView.anchorMs] with the earlier ones folded away
 * ("Show N earlier trains"), an hour heading when the hour changes, a red "Now" line between gone and
 * coming trains, and "Last train of the day" with the next day's button at the end. Cards are added
 * [DayPage] at a time as the list is scrolled, so a station with 800 trains a day stays quick.
 */
@Composable
private fun <T> DayList(items: List<T>, atMs: (T) -> Long, keyOf: (T) -> Any, day: DayView,
                        leavesMs: (T) -> Long = atMs, banner: Disruption? = null, bannerKey: String = "",
                        card: @Composable (T) -> Unit) {
    // [items] come in timetable order ([atMs], the time on the card); [leavesMs] is when it actually leaves
    // (later for a late train), which decides whether it has gone.
    val cut = day.anchorMs - 60_000
    val earlier = remember(items, cut) { items.filter { leavesMs(it) < cut } }
    val later = remember(items, cut) { items.filter { leavesMs(it) >= cut } }
    // Every train that has left waits in the "earlier trains" accordion: the current train is the first card.
    var revealed by remember(day.resetKey) { mutableIntStateOf(0) }
    var limit by remember(day.resetKey) { mutableIntStateOf(DayPage) }
    val shownEarlier = earlier.takeLast(revealed.coerceAtMost(earlier.size))
    if (earlier.isNotEmpty()) {
        val more = earlier.size - shownEarlier.size
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (more > 0) DayCapsule(trf("ml.earlier", more), Icons.Filled.KeyboardArrowUp, Modifier.weight(1f)) {
                revealed = (shownEarlier.size + 50).coerceAtMost(earlier.size) }
            if (revealed > 0) DayCapsule(tr("ml.hide_earlier"), Icons.Filled.KeyboardArrowDown,
                if (more > 0) Modifier else Modifier.weight(1f)) { revealed = 0 }
        }
    }
    var lastHour = -1
    val shown = shownEarlier + later.take(limit)
    shown.forEachIndexed { i, it ->
        if (day.nowLine && i == shownEarlier.size && shownEarlier.isNotEmpty()) NowLine()
        if (banner != null && day.nowLine && i == shownEarlier.size) RescueBanner(banner, bannerKey)
        if (day.hourHeaders) {
            val h = Instant.ofEpochMilli(atMs(it)).atZone(IST).hour
            if (h != lastHour) { HourHeader(h); lastHour = h }
        }
        key(keyOf(it)) {
            val past = day.liveDay && leavesMs(it) < System.currentTimeMillis() - 60_000
            // The current train: the first still to leave, today at the current time.
            val isNow = day.nowLine && i == shownEarlier.size
            androidx.compose.runtime.CompositionLocalProvider(LocalNowTrain provides isNow) {
                Box(Modifier.alpha(if (past) 0.55f else 1f)) { card(it) }
            }
        }
    }
    if (later.size > limit) {
        // Near the bottom of the screen: the next cards.
        val screenH = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
        Box(Modifier.fillMaxWidth().height(1.dp).onGloballyPositioned { c ->
            if (c.positionInWindow().y < screenH * 1.6f && later.size > limit) limit += DayPage })
    } else Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("ml.day_end"), fontSize = 13.sp, color = Zinc500)
        day.onNextDay?.let { next ->
            Row(Modifier.clip(RoundedCornerShape(50)).background(Navy).clickable(onClick = next)
                .padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("ml.next_day"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Filled.ArrowForward, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DayCapsule(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.height(40.dp).clip(RoundedCornerShape(50)).background(Color.White)
            .border(1.dp, Color(0xFFDDE2EC), RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Icon(icon, null, tint = Navy, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Navy, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "4 PM ────────" */
@Composable
private fun HourHeader(h: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "AM" else "PM"}", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Zinc500)
        Spacer(Modifier.width(10.dp)); Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFDDE2EC)))
    }
}

/** "● Now ────────" in red, between the trains that have gone and the ones to come. */
@Composable
private fun NowLine() {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(LiveRed)); Spacer(Modifier.width(6.dp))
        Text(tr("ml.now_marker"), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = LiveRed)
        Spacer(Modifier.width(8.dp)); Box(Modifier.weight(1f).height(1.5.dp).background(LiveRed))
    }
}

@Composable
private fun StationDepartureCard(
    d: MlDeparture, ctx: SpeedCtx, fromCode: String, fromName: String, countdown: Boolean, nowMins: Int, lang: String,
    onTap: (MlDeparture) -> Unit, onTrackLive: ((MlDeparture) -> Unit)?, liveDay: Boolean = true, walk: WalkTip? = null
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
    val countdownText = if (!countdown || !liveDay || ahead < 0) null else if (ahead == 0) tr("live.due_now") else trf("bw.in_min", ahead)
    // "4:32 PM", as the design (departureStr is the board's compact "4:32P").
    val time = "%d:%02d %s".format((d.departureMins / 60 % 12).let { if (it == 0) 12 else it }, d.departureMins % 60,
        if (d.departureMins / 60 % 24 < 12) "AM" else "PM")
    CompactTrainCard(
        strip = strip, time = time, destination = dest, isAc = d.isAc, trainLine = line,
        a11y = listOfNotNull(time, countdownText, dest, strip.first, if (d.isAc) "AC" else null, line).joinToString(", "),
        number = d.trainNumber, positionName = d.trainName?.takeIf { it.isNotBlank() } ?: "Local ${d.trainNumber}",
        minsAway = if (liveDay) ahead else Int.MAX_VALUE, atCodes = railCodes(fromCode), atMs = d.expectedAtMs, timetableNear = near,
        platform = d.platformText ?: d.platform.takeIf { it > 0 }?.toString(), delay = d.delayMinutes ?: 0,
        status = when { !liveDay -> tr("ml.pos.scheduled"); ahead < -120 -> tr("ml.pos.left"); else -> null },
        timeline = d.trainNumber?.let { no ->
            // This station's code on the train's own list (a station can have a code per line).
            val codes = railCodes(fromCode).map { it.uppercase() }
            val board = MumbaiTimetable.train(no)?.stops?.firstOrNull { it.code.uppercase() in codes }?.code ?: fromCode
            val at = d.scheduledAtMs ?: d.expectedAtMs ?: return@let null
            TimelineSpec(no, MumbaiTimetable.startMidnight(no, board, at), board = board, live = liveDay,
                knownDelay = d.delayMinutes ?: 0)
        },
        loadStops = {
            // The train's own stops from the bundled timetable, else the line's.
            d.trainNumber?.let { MumbaiTimetable.stopNames(it, railCodes(fromCode)) }?.let { return@CompactTrainCard it }
            // From here to where the train ends (offline network).
            offlineStops(MumbaiLocalNetwork.find(fromName) ?: MumbaiLocalNetwork.find(fromCode),
                         MumbaiLocalNetwork.find(StationNameL10n.display(d.destination)) ?: MumbaiLocalNetwork.find(d.destination)
                             ?: MumbaiLocalNetwork.find(d.destinationCode))
        },
        onOpen = { onTap(d) }, onTrackLive = onTrackLive?.let { cb -> { cb(d) } }, walk = walk, showTrust = liveDay && ahead + maxOf(0, d.delayMinutes ?: 0) >= 0,
        crowd = if (!liveDay || ahead + maxOf(0, d.delayMinutes ?: 0) < 0) null
                else CrowdGuess.level(d.trainName ?: "", StationNameL10n.display(d.destination), d.departureMins % 1440),
        share = if (!liveDay || d.trainNumber == null || ahead + maxOf(0, d.delayMinutes ?: 0) < -120) null else ShareTrip(time, line,
            route = StationNameL10n.name(fromName, lang) + " → " + dest,
            departsSchedMs = (d.scheduledAtMs ?: d.expectedAtMs)?.takeIf { ahead + maxOf(0, d.delayMinutes ?: 0) >= 0 },
            voice = TrainVoice.Say(time, speedWord(d.speedAt(ctx), lang), speedWord(d.speedAt(ctx), "en"), dest,
                StationNameL10n.display(d.destination), d.platformText ?: d.platform.takeIf { it > 0 }?.toString() ?: "", 0, 0)),
        favourite = d.trainNumber?.let { no -> { FavouriteTrain(no, d.trainName ?: "Local $no", fromCode, fromName, d.destinationCode, d.destination,
            // Saved as 24-hour "HH:mm" (the card shows 12-hour "4:16P", which read back as 4:16 AM).
            "%02d:%02d".format((d.departureMins / 60) % 24, d.departureMins % 60), "") } })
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
