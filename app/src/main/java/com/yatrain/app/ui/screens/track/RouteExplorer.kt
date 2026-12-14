// RouteExplorer.kt — Yatrain Android (port of iOS RouteExplorer.swift, Phase 2)
// Interactive route for the Track screen:
//  • EVERY station in travel order — stops and stations the train passes without
//    stopping (RailRadar `isHalt`; for Mumbai locals the skipped stations are filled
//    in from the network data).
//  • Major stations (ends, junctions/interchanges, long halts, the train's current
//    station, the user's own stations) anchor collapsible segments. Tapping a major
//    station expands/collapses everything up to the next one, with distance and travel
//    time per hop (estimated values marked "~").
//  • A floating ↓10 button jumps 10 stations down from the row at the top of the screen
//    (↑ back to the start at the end).

package com.yatrain.app.ui.screens.track

import com.yatrain.app.ui.screens.search.to12Hour

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yatrain.app.i18n.IosStrings
import com.yatrain.app.i18n.StationNameL10n
import com.yatrain.app.services.favourites.TrainFavouritesStore
import com.yatrain.app.services.live.LiveStation
import com.yatrain.app.services.live.LiveTrain
import com.yatrain.app.services.live.StationStatus
import com.yatrain.app.services.local.MumbaiLocalNetwork
import com.yatrain.app.services.local.NetStation
import kotlinx.coroutines.launch

private val Navy = Color(0xFF0E1F4B)
private val Blue = Color(0xFF1D4ED8)
private val Cyan = Color(0xFF00E1FF)
private val Zinc200 = Color(0xFFE5E7EB)
private val Zinc300 = Color(0xFFD1D5DB)
private val Zinc400 = Color(0xFF9CA3AF)
private val Zinc500 = Color(0xFF6B7280)
private val Zinc600 = Color(0xFF4B5563)
private val Orange = Color(0xFFF97316)
private val Red = Color(0xFFDC2626)

data class RouteNode(val id: String, val station: LiveStation, val isStop: Boolean, val isMajor: Boolean, val synthetic: Boolean)
data class RouteSegment(val id: Int, val start: Int, val end: Int) { val inner get() = (start + 1) until end }

object RouteExplorerModel {
    fun isLocal(no: String) = no.length == 5 && no.first() == '9' && no.all { it.isDigit() }

    fun nodes(train: LiveTrain, selected: Set<String>): List<RouteNode> {
        val local = isLocal(train.number)
        val stations = if (local) fillLocalGaps(train.stations) else train.stations
        val cur = stations.indexOfFirst { it.status == StationStatus.CURRENT }
        return stations.mapIndexed { i, s ->
            val stop = s.isStop ?: true
            val major = i == 0 || i == stations.lastIndex || i == cur || s.code.uppercase() in selected ||
                (stop && isMajorStation(s, local))
            RouteNode("rx-$i-${s.code}", s, stop, major, s.synthetic)
        }
    }

    /** Junctions, terminals, interchanges and long halts. */
    fun isMajorStation(s: LiveStation, local: Boolean): Boolean {
        if (local) {
            val n = MumbaiLocalNetwork.find(s.code) ?: MumbaiLocalNetwork.find(s.name) ?: return false
            if (n.lines.size >= 2) return true
            return MumbaiLocalNetwork.routes.any { it.stops.first() == n.id || it.stops.last() == n.id }
        }
        val u = " " + s.name.uppercase() + " "
        if (listOf(" JN ", " JN.", " JUNCTION", " CENTRAL", " TERMINUS", " TERMINAL", " CANTT", " CITY ").any { it in u }) return true
        if (s.haltMinutes >= 5) return true
        return com.yatrain.app.i18n.RegionalNameData.byCode.containsKey(s.code.uppercase())
    }

    fun segments(nodes: List<RouteNode>): List<RouteSegment> {
        val majors = nodes.indices.filter { nodes[it].isMajor }
        return majors.zipWithNext().mapNotNull { (a, b) -> if (b - a > 1) RouteSegment(a, a, b) else null }
    }

    /** Everything open on short routes; on long ones only the train's segment. */
    fun defaultExpanded(nodes: List<RouteNode>): Set<Int> {
        val segs = segments(nodes)
        if (nodes.size <= 40) return segs.map { it.id }.toSet()
        val cur = nodes.indexOfFirst { it.station.status == StationStatus.CURRENT }
        return segs.filter { cur in it.start..it.end }.map { it.id }.toSet()
    }

    private fun net(s: LiveStation): NetStation? = MumbaiLocalNetwork.find(s.code) ?: MumbaiLocalNetwork.find(s.name)

    private fun skipped(a: NetStation, b: NetStation): List<NetStation> {
        for (run in MumbaiLocalNetwork.routes) {
            val i = run.stops.indexOf(a.id); val j = run.stops.indexOf(b.id)
            if (i < 0 || j < 0 || kotlin.math.abs(i - j) <= 1) continue
            val ids = if (i < j) run.stops.subList(i + 1, j) else run.stops.subList(j + 1, i).reversed()
            return ids.mapNotNull { MumbaiLocalNetwork.station(it) }
        }
        return emptyList()
    }

    /** Mumbai locals: add the stations a fast train skips (as pass-through rows). */
    private fun fillLocalGaps(st: List<LiveStation>): List<LiveStation> {
        if (st.size < 2) return st
        val out = mutableListOf<LiveStation>()
        for (i in st.indices) {
            out += st[i]
            if (i + 1 >= st.size) continue
            val a = net(st[i]) ?: continue; val b = net(st[i + 1]) ?: continue
            val between = skipped(a, b); if (between.isEmpty()) continue
            val sa = st[i]; val sb = st[i + 1]
            val total = maxOf(0.001, a.km(b.lat, b.lng))
            for (n in between) {
                val f = a.km(n.lat, n.lng) / total
                val status = if (sb.status == StationStatus.PASSED || sb.status == StationStatus.CURRENT) StationStatus.PASSED else StationStatus.UPCOMING
                val km = if (sa.distanceKm > 0 && sb.distanceKm > 0) sa.distanceKm + (sb.distanceKm - sa.distanceKm) * f else 0.0
                out += LiveStation(n.codes.values.firstOrNull() ?: n.id.uppercase(), n.name, "—", "—", "—", 0, "—", 0, km, status,
                    isStop = false, synthetic = true)
            }
        }
        return out
    }

    fun minutes(hhmm: String): Int? {
        val p = hhmm.split(":"); if (p.size < 2) return null
        val h = p[0].trim().toIntOrNull() ?: return null; val m = p[1].take(2).toIntOrNull() ?: return null
        return h * 60 + m
    }
    fun time(s: LiveStation) = minutes(s.scheduledDeparture) ?: minutes(s.scheduledArrival)

    /** Minutes between rows: timetable when both have times, else interpolated by distance ("~"). */
    fun minutesBetween(nodes: List<RouteNode>, i: Int, j: Int): Pair<Int, Boolean>? {
        val a = time(nodes[i].station); val b = minutes(nodes[j].station.scheduledArrival) ?: time(nodes[j].station)
        if (a != null && b != null) return ((b - a + 1440) % 1440) to false
        val pi = (0..i).reversed().firstOrNull { time(nodes[it].station) != null } ?: return null
        val ni = (j until nodes.size).firstOrNull { time(nodes[it].station) != null } ?: return null
        if (ni <= pi) return null
        val ta = time(nodes[pi].station)!!; val tb = time(nodes[ni].station)!!
        val da = nodes[pi].station.distanceKm; val db = nodes[ni].station.distanceKm
        val di = nodes[i].station.distanceKm; val dj = nodes[j].station.distanceKm
        if (db <= da || dj < di || (di <= 0 && i != pi)) return null
        val v = Math.round(((tb - ta + 1440) % 1440).toDouble() * (dj - di) / (db - da)).toInt()
        return if (v > 0) v to true else null
    }
}

/** Route state that survives recomposition: nodes, expanded segments, rendered keys (for the jump). */
class RouteExplorerState(val nodes: List<RouteNode>, initial: Set<Int>) {
    var expanded by mutableStateOf(initial)
    val segments = RouteExplorerModel.segments(nodes)
    private val byStart = segments.associateBy { it.start }
    fun segmentAt(i: Int) = byStart[i]
    val hidden: Set<Int> get() = segments.filter { it.id !in expanded }.flatMap { it.inner }.toSet()
    /** Lazy item keys in order (stations + collapsed connectors). */
    val itemKeys: List<String> get() {
        val h = hidden; val out = mutableListOf<String>()
        nodes.forEachIndexed { i, n ->
            if (i in h) return@forEachIndexed
            out += n.id
            segmentAt(i)?.let { if (it.id !in expanded) out += "rxc-${it.id}" }
        }
        return out
    }
    val stationKeys: List<String> get() = itemKeys.filter { !it.startsWith("rxc-") }
    fun toggle(s: RouteSegment) { expanded = if (s.id in expanded) expanded - s.id else expanded + s.id }
}

@Composable
fun rememberRouteExplorerState(train: LiveTrain, selected: Set<String>): RouteExplorerState {
    val nodes = remember(train, selected) { RouteExplorerModel.nodes(train, selected) }
    return remember(train.number, nodes.size, nodes.map { it.isMajor }) {
        RouteExplorerState(nodes, RouteExplorerModel.defaultExpanded(nodes))
    }
}

/** Route rows as LazyColumn items. */
fun LazyListScope.routeExplorerItems(
    train: LiveTrain, state: RouteExplorerState, lang: String,
    hasAlert: (String) -> Boolean, onAlertTap: (LiveStation) -> Unit,
) {
    val nodes = state.nodes
    item(key = "rx-toolbar") { RouteToolbar(train, state, lang) }
    val hidden = state.hidden
    nodes.forEachIndexed { i, node ->
        if (i in hidden) return@forEachIndexed
        item(key = node.id) {
            val seg = state.segmentAt(i)
            when {
                node.isMajor || node.station.status == StationStatus.CURRENT ->
                    StationRouteRow(node.station, lang, i == 0, i == nodes.lastIndex, true,
                        isSelected(train, node, hasAlert), hasAlert(node.station.code), { onAlertTap(node.station) },
                        expand = seg?.let { it.id in state.expanded }, onTitleTap = seg?.let { s -> { state.toggle(s) } }, hop = null)
                node.isStop ->
                    StationRouteRow(node.station, lang, i == 0, i == nodes.lastIndex, false, false, hasAlert(node.station.code),
                        { onAlertTap(node.station) }, null, null, hop = hopText(nodes, i, lang))
                else -> PassThroughRow(node.station, lang, hopText(nodes, i, lang))
            }
        }
        state.segmentAt(i)?.let { seg -> if (seg.id !in state.expanded) item(key = "rxc-${seg.id}") { CollapsedConnector(nodes, seg, lang) { state.toggle(seg) } } }
    }
}

private fun isSelected(train: LiveTrain, n: RouteNode, hasAlert: (String) -> Boolean): Boolean =
    hasAlert(n.station.code) || TrainFavouritesStore.favourite(train.number)?.let {
        n.station.code.uppercase() in listOf(it.fromCode.uppercase(), it.toCode.uppercase())
    } ?: false

private fun hopText(nodes: List<RouteNode>, i: Int, lang: String): String? {
    if (i == 0) return null
    val a = nodes[i - 1].station; val b = nodes[i].station
    val parts = mutableListOf<String>()
    if (a.distanceKm > 0 && b.distanceKm > a.distanceKm) parts += "+%.1f km".format(b.distanceKm - a.distanceKm)
    RouteExplorerModel.minutesBetween(nodes, i - 1, i)?.let { (v, est) -> parts += (if (est) "~" else "") + IosStrings.f("ml.r.min", lang, v) }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

@Composable
private fun RouteToolbar(train: LiveTrain, state: RouteExplorerState, lang: String) {
    val allOpen = state.segments.all { it.id in state.expanded }
    val stops = state.nodes.count { it.isStop }
    val last = train.stations.lastOrNull()
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(IosStrings.f("ml.rx.counts", lang, state.nodes.size, stops), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF374151))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.ArrowDownward, null, tint = Blue, modifier = Modifier.size(12.dp))
                    Text(IosStrings.f("ml.rx.towards", lang, StationNameL10n.name(StationNameL10n.display(last?.name ?: ""), lang, last?.code)),
                        fontSize = 11.sp, color = Blue, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (state.segments.isNotEmpty()) {
                Row(Modifier.clip(RoundedCornerShape(50)).background(Blue.copy(alpha = 0.08f))
                    .clickable { state.expanded = if (allOpen) emptySet() else state.segments.map { it.id }.toSet() }
                    .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (allOpen) Icons.Filled.UnfoldLess else Icons.Filled.UnfoldMore, null, tint = Blue, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(IosStrings.t(if (allOpen) "ml.rx.majors_only" else "ml.rx.show_all", lang), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Blue)
                }
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend({ Box(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)).background(Blue)) }, IosStrings.t("ml.rx.major", lang))
            Legend({ Box(Modifier.size(9.dp).clip(CircleShape).background(Zinc300)) }, IosStrings.t("ml.rx.stop", lang))
            Legend({ Box(Modifier.size(8.dp).border(1.5.dp, Zinc300, CircleShape)) }, IosStrings.t("ml.rx.passes", lang))
        }
    }
}

@Composable
private fun Legend(mark: @Composable () -> Unit, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) { mark(); Spacer(Modifier.width(4.dp)); Text(text, fontSize = 10.sp, color = Zinc500) }
}

/** One stop / major station row: timeline, name, code · Pf · km, times, bell. */
@Composable
private fun StationRouteRow(
    s: LiveStation, lang: String, isFirst: Boolean, isLast: Boolean, isMajor: Boolean, isSelected: Boolean,
    hasAlert: Boolean, onAlert: () -> Unit, expand: Boolean?, onTitleTap: (() -> Unit)?, hop: String?,
) {
    val passed = s.status == StationStatus.PASSED
    val current = s.status == StationStatus.CURRENT
    val lineTop = if (passed || current) Cyan else Zinc200
    val lineBottom = if (passed) Cyan else Zinc200
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 18.dp, end = 12.dp)
        .then(if (isSelected) Modifier.background(Orange.copy(alpha = 0.06f), RoundedCornerShape(10.dp)) else Modifier)) {
        // Timeline
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(2.dp).weight(1f).background(if (isFirst) Color.Transparent else lineTop))
                Box(Modifier.width(2.dp).weight(1f).background(if (isLast) Color.Transparent else lineBottom))
            }
            when {
                current -> Box(Modifier.size(28.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(Orange), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Tram, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
                isMajor -> Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(if (passed) Cyan else Navy))
                else -> Box(Modifier.size(10.dp).clip(CircleShape).background(if (passed) Cyan else Zinc300))
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 10.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                modifier = if (onTitleTap != null) Modifier.clickable(onClick = onTitleTap) else Modifier) {
                Text(StationNameL10n.name(StationNameL10n.display(s.name), lang, s.code),
                    fontSize = if (isMajor) 16.sp else 14.sp, fontWeight = if (isMajor || current) FontWeight.Bold else FontWeight.Medium,
                    color = if (passed) Zinc400 else Navy, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (expand != null) {
                    Spacer(Modifier.width(4.dp))
                    Icon(if (expand) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = Zinc500, modifier = Modifier.size(18.dp))
                }
            }
            val meta = buildList {
                add(s.code)
                if (s.platform.isNotBlank() && s.platform != "—") add(IosStrings.f("live.platform", lang, s.platform))
                if (s.distanceKm > 0) add("%.0f km".format(s.distanceKm))
            }.joinToString("  ")
            Text(meta, fontSize = 11.sp, color = Zinc400)
            if (hop != null) Text(hop, fontSize = 10.sp, color = Zinc400)
            if (current) Text("● " + IosStrings.t("live.last", lang), fontSize = 11.sp, color = Orange, fontWeight = FontWeight.SemiBold)
        }
        Column(Modifier.padding(top = 10.dp), horizontalAlignment = Alignment.End) {
            val sched = s.scheduledArrival.takeIf { it != "—" } ?: s.scheduledDeparture
            if (sched != "—") Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (s.delayMinutes > 0 && s.expectedArrival != "—") s.expectedArrival else sched).to12Hour(), fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, color = if (passed) Zinc400 else Navy)
                if (s.delayMinutes > 0 && !s.synthetic) {
                    Spacer(Modifier.width(4.dp))
                    Text("+" + IosStrings.f("ml.r.min", lang, s.delayMinutes), fontSize = 11.sp, color = if (s.delayMinutes >= 5) Red else Orange)
                }
            }
            if (!passed && !s.synthetic) {
                Icon(if (hasAlert) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone, null,
                    tint = if (hasAlert) Orange else Zinc400,
                    modifier = Modifier.padding(top = 4.dp).size(28.dp).clip(CircleShape).clickable(onClick = onAlert).padding(4.dp))
            }
        }
    }
}

@Composable
private fun PassThroughRow(s: LiveStation, lang: String, hop: String?) {
    val passed = s.status == StationStatus.PASSED
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 18.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(if (passed) Cyan else Zinc200))
            Box(Modifier.size(9.dp).clip(CircleShape).background(Color.White).border(1.5.dp, if (passed) Cyan else Zinc300, CircleShape))
        }
        Column(Modifier.padding(start = 10.dp, top = 6.dp, bottom = 6.dp)) {
            Text(StationNameL10n.name(StationNameL10n.display(s.name), lang, s.code), fontSize = 12.sp,
                color = if (passed) Zinc400 else Zinc600, maxLines = 1)
            Row {
                Text(IosStrings.t("ml.rx.no_stop", lang), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Zinc400)
                if (hop != null) { Spacer(Modifier.width(6.dp)); Text(hop, fontSize = 9.sp, color = Zinc400) }
            }
        }
    }
}

@Composable
private fun CollapsedConnector(nodes: List<RouteNode>, seg: RouteSegment, lang: String, onTap: () -> Unit) {
    val inner = nodes.subList(seg.start + 1, seg.end)
    val stops = inner.count { it.isStop }
    val a = nodes[seg.start].station; val b = nodes[seg.end].station
    val km = if (a.distanceKm > 0 && b.distanceKm > a.distanceKm) b.distanceKm - a.distanceKm else null
    val mins = RouteExplorerModel.minutesBetween(nodes, seg.start, seg.end)
    val line = if (b.status == StationStatus.PASSED || b.status == StationStatus.CURRENT) Cyan else Zinc200
    val parts = buildList {
        add(IosStrings.f("ml.rx.n_stations", lang, inner.size))
        if (stops > 0) add(IosStrings.f("ml.rx.n_stops", lang, stops))
        km?.let { add("%.0f km".format(it)) }
        mins?.let { (v, est) -> add((if (est) "~" else "") + IosStrings.f("ml.r.min", lang, v)) }
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onTap).padding(start = 18.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(3) { Box(Modifier.size(3.dp).clip(CircleShape).background(line)) }
        }
        Row(Modifier.padding(start = 10.dp).clip(RoundedCornerShape(50)).background(Blue.copy(alpha = 0.07f)).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Blue, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(parts.joinToString(" · "), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Blue, maxLines = 1)
        }
    }
}

/** Floating ↓10 / ↑ button: jumps 10 stations down from the station row at the top of the screen. */
@Composable
fun RouteJumpButton(listState: LazyListState, state: RouteExplorerState, lang: String, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val keys = state.itemKeys
    val stationKeys = state.stationKeys
    val topKey by remember(keys) {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.firstOrNull { (it.key as? String)?.startsWith("rx-") == true && it.key != "rx-toolbar" && it.offset >= -20 }?.key as? String }
    }
    val routeVisible by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { (it.key as? String)?.startsWith("rx") == true } } }
    if (!routeVisible || stationKeys.size <= 12) return
    val curPos = topKey?.let { stationKeys.indexOf(it) } ?: -1
    val atEnd = curPos >= 0 && curPos + 10 >= stationKeys.lastIndex
    Box(modifier.size(56.dp).shadow(8.dp, CircleShape).clip(CircleShape).background(Orange).clickable {
        // ↑ goes to the top of the screen, as iOS does. A long animated scroll to a computed route row
        // landed short and could bounce back down while rows above were still being measured.
        if (atEnd) { scope.launch { listState.scrollToItem(0) }; return@clickable }
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == topKey } ?: return@clickable
        val fromItem = keys.indexOf(topKey)
        val targetKey = if (atEnd) stationKeys.first() else stationKeys[minOf(curPos + 10, stationKeys.lastIndex)]
        val toItem = keys.indexOf(targetKey)
        if (fromItem < 0 || toItem < 0) return@clickable
        scope.launch { listState.animateScrollToItem(maxOf(0, info.index + (toItem - fromItem))) }
    }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (atEnd) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                IosStrings.t(if (atEnd) "ml.rx.top_a11y" else "ml.rx.jump_a11y", lang), tint = Color.White, modifier = Modifier.size(22.dp))
            if (!atEnd) Text("10", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}
