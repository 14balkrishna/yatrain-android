// TrainTimeline.kt — Yatrain
//
// A local train's every halt as one vertical timeline: scheduled time on the left, the station and
// its platform, the expected time on the right, and a train icon that glides along the line to where
// the train is now. Live from RailRadar when the train is tracked (actual and predicted times per
// halt, platform, delay); otherwise placed by the bundled timetable. A fast train lists only the
// stations it halts at, a slow one every station — nothing is left out.
// The same composable is the train card's "Stops" and the journey screen's ride, so the two always
// agree. Mirrors iOS's TrainTimelineView.swift.

package com.yatrain.app.ui.screens.search

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.LocalStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.i18n.tr
import com.yatrain.app.i18n.trf
import com.yatrain.app.services.live.TrainPositions
import com.yatrain.app.services.local.MumbaiTimetable
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId

private val TlNavy = Color(0xFF0E1F4B)
private val TlGreen = Color(0xFF2E9E4F)
private val TlRed = Color(0xFFE5161D)
private val TlTrack = Color(0xFFD5DBE6)
private val TlBlue = Color(0xFF1D4ED8)
private val TlOrange = Color(0xFFF97316)
private val TlZinc400 = Color(0xFF9CA3AF)
private val TlZinc500 = Color(0xFF6B7280)
private val RowH = 50.dp
/** The line runs down the left edge; its centre lines up with the journey screen's station nodes. */
private val LineW = 20.dp
private val TlIST: ZoneId = ZoneId.of("Asia/Kolkata")

/** What to draw: [number]'s run starting at [startMidnightMs]; [board]/[alight] are highlighted. */
data class TimelineSpec(
    val number: String,
    val startMidnightMs: Long,
    val board: String? = null,
    val alight: String? = null,
    /** Today's run: ask RailRadar where it is and show the moving train. */
    val live: Boolean = true,
    /** Only board … alight (a journey leg); otherwise the whole run, origin to terminus. */
    val segment: Boolean = false,
    /** The delay the station board already knows: used to place the train while there's no live run. */
    val knownDelay: Int = 0,
    /** Journey screen: the leg's line colour — the stations sit on the leg's own rail (5 dp, as its board and
     *  alight nodes). Otherwise a thin line: green where the train has run, grey ahead. */
    val rail: Color? = null,
)

/** True when there's a timeline to show for [number] (bundled, or a live run is known). */
fun hasTimeline(number: String?): Boolean =
    number != null && (MumbaiTimetable.train(number) != null || TrainPositions.runs.value[number] != null)

private class TlRow(
    val code: String, val name: String,
    val schedArr: Long?, val schedDep: Long?, val expArr: Long?, val expDep: Long?, val platform: String,
) {
    val arr: Long get() = expArr ?: schedArr ?: expDep ?: schedDep ?: 0L
    val dep: Long get() = expDep ?: schedDep ?: arr
    val sched: Long? get() = schedDep ?: schedArr
    val expected: Long? get() = expDep ?: expArr
}

private sealed class Where {
    object NotStarted : Where()
    data class At(val i: Int) : Where()
    data class Left(val i: Int) : Where()
    object Reached : Where()
}

/** Where the train is at [now] along the whole run, as a row index (fractions between halts). */
private fun place(rows: List<TlRow>, now: Long): Pair<Float, Where>? {
    val first = rows.firstOrNull() ?: return null
    val last = rows.last()
    if (now < first.dep) return 0f to Where.NotStarted
    if (now >= last.arr) return (rows.size - 1).toFloat() to Where.Reached
    for (i in rows.indices) {
        val r = rows[i]
        if (now >= r.arr && now < r.dep) return i.toFloat() to Where.At(i)
        if (i + 1 < rows.size && now >= r.dep && now < rows[i + 1].arr) {
            val span = (rows[i + 1].arr - r.dep).toFloat()
            val f = if (span > 0) (now - r.dep) / span else 0f
            return (i + f.coerceIn(0f, 1f)) to Where.Left(i)
        }
    }
    return null
}

private fun clock(ms: Long): String {
    val t = Instant.ofEpochMilli(ms).atZone(TlIST)
    val h = t.hour % 12
    return "%d:%02d %s".format(if (h == 0) 12 else h, t.minute, if (t.hour < 12) "AM" else "PM")
}

/** "TNA VASHI LOCAL" → "TNA Vashi Local"; names already in mixed case stay as they are. */
private fun readable(s: String): String =
    if (s != s.uppercase()) s else s.split(" ").joinToString(" ") { w ->
        if (w.length <= 3 && w.all(Char::isLetter)) w else w.lowercase().replaceFirstChar { it.uppercase() }
    }

@Composable
fun TrainTimeline(
    spec: TimelineSpec,
    /** Journey screen: a bell on each stop after boarding (name, when it's due). */
    onAlert: ((name: String, dueMs: Long) -> Unit)? = null,
    hasAlert: (String) -> Boolean = { false },
) {
    val lang = LocalStrings.current.langCode
    val runs by TrainPositions.runs.collectAsState()
    val train = MumbaiTimetable.train(spec.number)
    // RailRadar reports today's run: use it only if that is the run on screen.
    val run = runs[spec.number]?.takeIf { r ->
        spec.live && train?.stops?.firstOrNull()?.let { s0 ->
            val a = r.halts.first().schedDep ?: r.halts.first().schedArr
            val b = spec.startMidnightMs + maxOf(s0.dep, s0.arr) * 60_000L
            a == null || kotlin.math.abs(a - b) < 3 * 3_600_000L
        } != false
    }
    val all = remember(spec, run, train) {
        if (train != null) {
            fun at(m: Int): Long? = if (m >= 0) spec.startMidnightMs + m * 60_000L else null
            val delay = (run?.delay ?: spec.knownDelay) * 60_000L
            val shifted = run != null || spec.knownDelay > 0
            train.stops.map { s ->
                val h = run?.halts?.firstOrNull { it.code == s.code }
                val sa = at(s.arr); val sd = at(s.dep)
                // A halt the live report has no time for runs at the train's current delay.
                TlRow(s.code, MumbaiTimetable.name(s.code), sa, sd,
                    h?.expArr ?: if (shifted) sa?.plus(delay) else null,
                    h?.expDep ?: if (shifted) sd?.plus(delay) else null,
                    h?.platform.orEmpty())
            }
        } else run?.halts?.map { TlRow(it.code, it.name, it.schedArr, it.schedDep, it.expArr, it.expDep, it.platform) }.orEmpty()
    }
    // The rows shown, and where they sit in the whole run.
    val (rows, offset) = remember(all, spec) {
        val i = spec.board?.let { b -> all.indexOfFirst { it.code.equals(b, true) } }?.takeIf { spec.segment && it >= 0 }
        if (i == null) all to 0 else {
            val j = spec.alight?.let { a -> all.indices.firstOrNull { it > i && all[it].code.equals(a, true) } } ?: all.lastIndex
            all.subList(i, j + 1) to i
        }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(spec.number, spec.live) {
        if (!spec.live) return@LaunchedEffect
        while (true) { TrainPositions.refresh(spec.number); delay(60_000) }
    }

    val p = if (spec.live) place(all, now) else null
    // Show the train on the line only while the run is on (from an hour before it starts).
    val onLine: Float? = p?.let { (idx, w) ->
        when {
            w is Where.NotStarted && (all.first().dep - now) > 3_600_000L -> null
            w is Where.Reached && (now - all.last().arr) > 1_800_000L -> null
            else -> idx - offset
        }
    }
    val liveRun = run != null

    Column(verticalArrangement = Arrangement.spacedBy(if (spec.rail == null) 8.dp else 0.dp)) {
        // "● Live · 8 min late · Left Mira Road"             14 halts
        // On the journey screen the status sits beside the leg's rail, which runs on unbroken.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
                .then(if (spec.rail != null) Modifier.drawBehind {
                    val w = 5.dp.toPx()
                    drawRect(spec.rail, topLeft = Offset(LineW.toPx() / 2 - w / 2, 0f), size = Size(w, size.height))
                }.padding(start = LineW + 12.dp, top = 4.dp, bottom = 4.dp) else Modifier)
                .semantics(mergeDescendants = true) {}) {
            val status = p?.second?.let { w ->
                when (w) {
                    Where.NotStarted -> trf("tl.starts", clock(all.first().dep))
                    is Where.At -> trf("ml.pos.at", sn(all[w.i].name, lang))
                    is Where.Left -> trf("tl.left", sn(all[w.i].name, lang))
                    Where.Reached -> trf("ml.pos.reached", sn(all.last().name, lang))
                }
            }
            if (status != null) {
                if (liveRun) {
                    // The delay where the train is now (the feed's overall figure can lag behind).
                    val i = when (val w = p.second) { Where.NotStarted -> 0; is Where.At -> w.i; is Where.Left -> w.i; Where.Reached -> all.lastIndex }
                    val delay = all.getOrNull(i)?.let { r -> r.expected?.let { e -> r.sched?.let { s -> ((e - s) / 60_000f).let { Math.round(it) } } } }
                        ?.coerceAtLeast(0) ?: run?.delay ?: 0
                    Box(Modifier.size(7.dp).clip(CircleShape).background(TlGreen))
                    Text(tr("tl.live"), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TlGreen)
                    Text(if (delay > 1) trf("tl.late", delay) else tr("tl.on_time"), fontSize = 11.sp,
                        fontWeight = FontWeight.Bold, color = if (delay > 1) TlRed else TlGreen)
                } else {
                    Text(tr("bw.timetable"), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TlZinc500)
                    if (spec.knownDelay > 1) Text(trf("tl.late", spec.knownDelay), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TlRed)
                }
                Text("· $status", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TlNavy, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
            Spacer(Modifier.weight(1f))
            // A journey leg already says how many stops it rides.
            if (!spec.segment) Text(trf("tl.halts", all.size), fontSize = 11.sp, color = TlZinc500, maxLines = 1)
        }
        if (rows.isEmpty()) Text(tr("bw.stops_none"), fontSize = 12.sp, color = TlZinc500)
        else Line(rows, spec, onLine, liveRun, lang, onAlert, hasAlert)
    }
}

private fun sn(s: String, lang: String) = StationNameL10n.name(readable(s), lang)

@Composable
private fun Line(rows: List<TlRow>, spec: TimelineSpec, train: Float?, liveRun: Boolean, lang: String,
                 onAlert: ((String, Long) -> Unit)?, hasAlert: (String) -> Boolean) {
    val pad: Dp = if (spec.segment) RowH * 0.6f else 0.dp          // room above / below for a train outside the leg
    val lineX = LineW / 2
    val w = if (spec.rail == null) 3.dp else 5.dp
    val trackColor = spec.rail?.copy(alpha = 0.3f) ?: TlTrack
    val runColor = spec.rail ?: TlGreen
    // A journey leg's line runs on past its ends (the train comes from, and goes on to, other stations),
    // so a train still before the board station sits on the line too.
    val top = if (spec.segment) 0.dp else pad + RowH / 2
    val bottom = if (spec.segment) RowH * rows.size + pad * 2 else pad + RowH * (rows.size - 1) + RowH / 2
    // Glide: the icon moves continuously between the 1-second ticks.
    val target = train?.coerceIn(-0.35f, rows.size - 0.65f)
    val y by animateFloatAsState(target ?: 0f, tween(1000, easing = LinearEasing), label = "train")
    val trainY = if (target != null) pad + RowH * y + RowH / 2 else null
    Box(Modifier.fillMaxWidth().height(RowH * rows.size + pad * 2)) {
        // The line, and the part already run in green.
        Box(Modifier.offset(x = lineX - w / 2, y = top).size(w, bottom - top).background(trackColor))
        if (trainY != null && trainY > top)
            Box(Modifier.offset(x = lineX - w / 2, y = top).size(w, minOf(trainY, bottom) - top).background(runColor))
        Column(Modifier.padding(vertical = pad)) {
            rows.forEachIndexed { i, r ->
                TlRowView(r, passed = train != null && i < train - 0.001f, spec, liveRun, lang, onAlert, hasAlert)
            }
        }
        if (trainY != null) TrainIcon(liveRun, Modifier.offset(x = lineX - 17.dp, y = trainY - 17.dp).clearAndSetSemantics { })
    }
}

// ● Station name                     1:49 PM
// │ Pf 3 · Board                      1:52 PM   🔔
@Composable
private fun TlRowView(r: TlRow, passed: Boolean, spec: TimelineSpec, liveRun: Boolean, lang: String,
                      onAlert: ((String, Long) -> Unit)?, hasAlert: (String) -> Boolean) {
    val isBoard = spec.board?.equals(r.code, true) == true
    val isAlight = spec.alight?.equals(r.code, true) == true
    val tag = when { isBoard -> TlBlue; isAlight -> TlOrange; else -> null }
    val ring = spec.rail ?: tag
    val run = spec.rail ?: TlGreen
    val late = r.expected?.let { e -> r.sched?.let { s -> ((e - s) / 60_000L).toInt() } } ?: 0
    val name = sn(r.name, lang)
    Row(Modifier.fillMaxWidth().height(RowH).clip(RoundedCornerShape(8.dp))
            .background(tag?.copy(alpha = 0.08f) ?: Color.Transparent)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(LineW), contentAlignment = Alignment.Center) {
            if (tag != null && ring != null) Box(Modifier.size(20.dp).clip(CircleShape).background(Color.White).border(5.dp, ring, CircleShape))
            else Box(Modifier.size(12.dp).clip(CircleShape).background(if (passed) run else Color.White)
                .border(2.5.dp, if (passed) run else (spec.rail ?: TlNavy.copy(alpha = 0.55f)), CircleShape))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, fontSize = if (tag != null) 15.sp else 14.sp, fontWeight = if (tag != null) FontWeight.Bold else FontWeight.SemiBold,
                color = if (passed) TlZinc400 else Color(0xFF111827), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (r.platform.isNotBlank()) Text(trf("bw.pf", r.platform), fontSize = 10.5.sp, fontWeight = FontWeight.Bold,
                    color = if (passed) TlZinc400 else Color(0xFF475569))
                if (tag != null) Text(tr(if (isBoard) "ml.r.board" else "ml.r.get_off"), fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold, color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(tag).padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
        // Scheduled, and under it the expected time (live): red when late, green on time.
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(1.dp),
            modifier = Modifier.padding(start = 4.dp, end = if (onAlert == null) 8.dp else 2.dp)) {
            Text(r.sched?.let(::clock).orEmpty(), fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                color = if (passed) TlZinc400 else TlNavy, maxLines = 1, softWrap = false)
            val e = r.expected
            if (e != null && (liveRun || (spec.knownDelay > 0 && late != 0)))
                Text(clock(e), fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
                    color = when { passed -> TlZinc400; late > 1 -> TlRed; else -> TlGreen })
        }
        if (onAlert != null) {
            if (isBoard) Spacer(Modifier.size(32.dp))
            else {
                val on = hasAlert(name)
                Box(Modifier.size(32.dp).clickable { onAlert(name, r.expected ?: r.arr) }, contentAlignment = Alignment.Center) {
                    Icon(if (on) Icons.Filled.Notifications else Icons.Outlined.Notifications, tr("ml.r.set_alert").takeIf { it != "ml.r.set_alert" },
                        tint = if (on) TlOrange else TlZinc400, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun TrainIcon(liveRun: Boolean, modifier: Modifier) {
    val c = if (liveRun) TlRed else Color(0xFF64748B)
    val pulse = rememberInfiniteTransition(label = "pulse")
    val k by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart), label = "k")
    Box(modifier.size(34.dp), contentAlignment = Alignment.Center) {
        if (liveRun) Box(Modifier.size(34.dp).scale(0.8f + 0.45f * k).alpha(1f - k).clip(CircleShape).background(c.copy(alpha = 0.25f)))
        Box(Modifier.size(28.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Tram, null, tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}

// ── Journey legs ─────────────────────────────────────────────────────────────

/** A journey leg's train on the bundled timetable: its own codes for the two ends, halts and times. */
data class LegTrain(val no: String, val board: String, val alight: String, val hops: Int, val dep: Int, val arr: Int)

fun legTrain(no: String?, fromCode: String, toCode: String): LegTrain? {
    no ?: return null
    val t = MumbaiTimetable.train(no) ?: return null
    // A station can have a code per line: take the ones this train uses.
    val f = railCodes(fromCode).map { it.uppercase() } + fromCode.uppercase()
    val tc = railCodes(toCode).map { it.uppercase() } + toCode.uppercase()
    val i = t.stops.indexOfFirst { it.code.uppercase() in f }.takeIf { it >= 0 } ?: return null
    val j = t.stops.indices.firstOrNull { it > i && t.stops[it].code.uppercase() in tc } ?: return null
    val a = t.stops[i]; val b = t.stops[j]
    return LegTrain(no, a.code, b.code, j - i, if (a.dep >= 0) a.dep else a.arr, if (b.arr >= 0) b.arr else b.dep)
}

/** Epoch ms → minutes after midnight, IST. */
fun istMinuteOfDay(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(TlIST).let { it.hour * 60 + it.minute }

/** When a leg's train leaves (clock [depMins] today, or after midnight), epoch ms. */
fun legBoardMs(depMins: Int): Long {
    val now = System.currentTimeMillis()
    var d = Instant.ofEpochMilli(now).atZone(TlIST).toLocalDate().atStartOfDay(TlIST).plusMinutes(depMins.toLong())
        .toInstant().toEpochMilli()
    if (d < now - 6 * 3_600_000L) d += 86_400_000L
    return d
}

/**
 * When the leg's train gets to its last stop, minutes after midnight: RailRadar's prediction there (the
 * same time the timeline shows), else the timetable plus the running delay.
 */
@Composable
fun legArrivalMins(lt: LegTrain?, schedArr: Int, delay: Int): Int {
    val runs by TrainPositions.runs.collectAsState()
    val e = lt?.let { l -> runs[l.no]?.halts?.firstOrNull { it.code.equals(l.alight, true) }?.expArr }
    return e?.let(::istMinuteOfDay) ?: ((schedArr + delay) % 1440)
}
