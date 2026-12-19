package com.yatrain.app.ui.screens.search

import kotlin.math.*

// ─────────────────────────────────────────────────────────────────────────────
//  Fare types
// ─────────────────────────────────────────────────────────────────────────────

data class MlFares(val single: Int, val ret: Int, val monthly: Int, val quarterly: Int)

data class MlFareSlab(
    val minKm: Double,
    val maxKm: Double,
    val second: MlFares,
    val first:  MlFares,
    val ac:     MlFares
)

data class MlFareResult(
    val distanceKm: Double,
    val isCidco:    Boolean,
    val second:     MlFares,
    val first:      MlFares,
    val ac:         MlFares
)

// ─────────────────────────────────────────────────────────────────────────────
//  CIDCO zone — Navi Mumbai Harbour Line stations
// ─────────────────────────────────────────────────────────────────────────────

val cidcoStationCodes: Set<String> = setOf(
    "VSHI","SNPD","JNR","KPKH","GHSL","RBLE","AIRLI",
    "BLPR","KHAG","MSRV","KDSH","PNVL"
)

fun isCidcoJourney(from: MlStation, to: MlStation): Boolean =
    from.code in cidcoStationCodes || to.code in cidcoStationCodes

// ─────────────────────────────────────────────────────────────────────────────
//  Fare matrix (INR, effective 2024-25)
// ─────────────────────────────────────────────────────────────────────────────

private fun f(s: Int, r: Int, m: Int, q: Int) = MlFares(s, r, m, q)

val standardSlabs: List<MlFareSlab> = listOf(
    MlFareSlab(  0.1,  10.0, f(5,10,100,270),   f(25,50,345,930),    f(35,70,620,1675)),
    MlFareSlab( 10.1,  15.0, f(5,10,130,350),   f(35,70,475,1280),   f(50,100,855,2310)),
    MlFareSlab( 15.1,  20.0, f(10,20,130,350),  f(50,100,475,1280),  f(70,140,855,2310)),
    MlFareSlab( 20.1,  25.0, f(10,20,215,580),  f(50,100,715,1930),  f(70,140,1290,3480)),
    MlFareSlab( 25.1,  35.0, f(10,20,215,580),  f(70,140,715,1930),  f(95,190,1290,3480)),
    MlFareSlab( 35.1,  45.0, f(15,30,215,580),  f(75,150,715,1930),  f(100,200,1290,3480)),
    MlFareSlab( 45.1,  55.0, f(15,30,300,810),  f(85,170,950,2565),  f(105,210,1710,4615)),
    MlFareSlab( 55.1,  65.0, f(20,40,315,850),  f(90,180,950,2565),  f(115,230,1710,4615)),
    MlFareSlab( 65.1,  80.0, f(20,40,400,1080), f(100,200,1200,3240),f(125,250,2160,5830)),
    MlFareSlab( 80.1, 100.0, f(25,50,400,1080), f(115,230,1200,3240),f(140,280,2160,5830)),
    MlFareSlab(100.1, 130.0, f(30,60,500,1350), f(130,260,1450,3915),f(160,320,2610,7045)),
)

val cidcoSlabs: List<MlFareSlab> = listOf(
    MlFareSlab(  0.1,  10.0, f(5,10,105,285),   f(25,50,360,970),    f(35,70,620,1675)),
    MlFareSlab( 10.1,  15.0, f(10,20,135,365),  f(40,80,490,1325),   f(50,100,855,2310)),
    MlFareSlab( 15.1,  20.0, f(10,20,135,365),  f(50,100,490,1325),  f(70,140,855,2310)),
    MlFareSlab( 20.1,  25.0, f(10,20,225,610),  f(60,120,730,1970),  f(70,140,1290,3480)),
    MlFareSlab( 25.1,  35.0, f(15,30,225,610),  f(75,150,730,1970),  f(95,190,1290,3480)),
    MlFareSlab( 35.1,  45.0, f(15,30,225,610),  f(85,170,730,1970),  f(100,200,1290,3480)),
    MlFareSlab( 45.1,  55.0, f(15,30,315,850),  f(90,180,965,2605),  f(105,210,1710,4615)),
    MlFareSlab( 55.1,  65.0, f(20,40,330,890),  f(100,200,965,2605), f(115,230,1710,4615)),
    MlFareSlab( 65.1,  80.0, f(20,40,415,1120), f(110,220,1215,3280),f(125,250,2160,5830)),
    MlFareSlab( 80.1, 100.0, f(25,50,415,1120), f(120,240,1215,3280),f(140,280,2160,5830)),
    MlFareSlab(100.1, 130.0, f(35,70,515,1390), f(145,290,1465,3955),f(165,330,2610,7045)),
)

// ─────────────────────────────────────────────────────────────────────────────
//  Distance calculation — cumulative haversine along the rail line
// ─────────────────────────────────────────────────────────────────────────────

internal fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val R    = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a    = sin(dLat / 2).pow(2) +
               cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return R * 2 * asin(sqrt(a))
}

// Station order per line — used to sum inter-station distances for accuracy
private val westernOrder = listOf(
    "CRG","MRL","CRDR","GTR","MMCT","MKM","LPRL","PRBR","DDRW","MTGR",
    "MHM","BA","KR","SCZ","VP","ADH","JGW","RMDR","GGN","MLD","KDVL",
    "BVI","DHR","MRD","BHR","NGN","BSR","NSP","VR"
)
private val centralOrder = listOf(
    "CSMT","MBJR","SNRD","BCL","CPKL","CRD","PRL","DDRC","MTGC","SN",
    "KLR","VVR","GHKP","VKL","KNJM","BHDP","NHUR","MLND","TNA","KLWA",
    "MBR","DVA","DBV","TKLR","KYN"
)
private val harbourOrder = listOf(
    "CSMTH","MBJH","DKRD","REAY","CTGN","SWR","WDR","GTBN","CHBT","TLNR",
    "KLRH","VYVR","GHKH","VKRH","KNJH","BHDH","NHURH","MLNDH",
    "VSHI","SNPD","JNR","KPKH","GHSL","RBLE","AIRLI",
    "BLPR","KHAG","MSRV","KDSH","PNVL"
)

private val karjatOrder = centralOrder + listOf("VLDI","ULNR","ABH","BUD","VGI","SHLU","NRL","BVS","KJT")
private val kasaraOrder = centralOrder + listOf("SHAD","ABY","TLA","KDV","VSD","ASO","ATG","THS","KE","OMB","KSRA")
// Harbour main line CSMT → Panvel (via Kurla, Chembur, Vashi)
private val harbourMainOrder = listOf(
    "CSMTH","MBJH","DKRD","REAY","CTGN","SWR","WDR","GTBN","CHBT","KLRH","TLNR",
    "CMBR","GV","MNKD","VSHI","SNPD","JNR","NERL","SWDV","BLPR","KHAG","MSRV","KDSH","PNVL"
)

/** The first station order on [line] (branches included) that contains both codes. */
private fun orderFor(fromCode: String, toCode: String, line: MlLine): List<String> {
    val orders = when (line) {
        MlLine.WESTERN -> listOf(westernOrder)
        MlLine.CENTRAL -> listOf(centralOrder, karjatOrder, kasaraOrder)
        MlLine.HARBOUR -> listOf(harbourMainOrder, harbourOrder)
    }
    return orders.firstOrNull { o -> o.any { it.equals(fromCode, true) } && o.any { it.equals(toCode, true) } } ?: orders.first()
}

private fun stationByCode(code: String): MlStation? =
    mumbaiLocalStations.firstOrNull { it.code.equals(code, ignoreCase = true) }

private fun sumAlongLine(order: List<String>, fromCode: String, toCode: String): Double? {
    val fi = order.indexOfFirst { it.equals(fromCode, ignoreCase = true) }
    val ti = order.indexOfFirst { it.equals(toCode, ignoreCase = true) }
    if (fi < 0 || ti < 0 || fi == ti) return null
    val (lo, hi) = if (fi < ti) fi to ti else ti to fi
    var dist = 0.0
    for (i in lo until hi) {
        val s1 = stationByCode(order[i]) ?: return null
        val s2 = stationByCode(order[i + 1]) ?: return null
        dist += haversineKm(s1.lat, s1.lng, s2.lat, s2.lng)
    }
    return dist
}

// Rail distance over the Mumbai local network (same station coordinates and routes as the map and
// the iOS app): shortest path along the tracks, summed station to station.
private val netAdj: Map<String, List<Pair<String, Double>>> by lazy {
    val net = com.yatrain.app.services.local.MumbaiLocalNetwork
    val m = mutableMapOf<String, MutableList<Pair<String, Double>>>()
    for (run in net.routes) for (i in 0 until run.stops.size - 1) {
        val a = net.station(run.stops[i]) ?: continue; val b = net.station(run.stops[i + 1]) ?: continue
        val km = a.km(b.lat, b.lng)
        m.getOrPut(a.id) { mutableListOf() }.add(b.id to km)
        m.getOrPut(b.id) { mutableListOf() }.add(a.id to km)
    }
    m
}

private fun netIdFor(code: String): String? {
    val net = com.yatrain.app.services.local.MumbaiLocalNetwork
    com.yatrain.app.services.local.RailRadarCodes.forAppStation[code.uppercase()].orEmpty().forEach { c ->
        net.stations.firstOrNull { c in it.codes.values }?.let { return it.id }
    }
    return net.find(mlStationName(code).substringBefore(" (").trim())?.id
}

/** Track km between two app station codes, or null if either isn't on the network. */
fun networkKm(fromCode: String, toCode: String): Double? = networkRoute(fromCode, toCode)?.first

/** Station names along the tracks from one code to the other, both ends included. */
fun networkPathNames(fromCode: String, toCode: String): List<String>? = networkRoute(fromCode, toCode)?.second
    ?.mapNotNull { com.yatrain.app.services.local.MumbaiLocalNetwork.station(it)?.name }?.takeIf { it.size >= 2 }

/** Shortest track path over the network: (km, station ids). */
private fun networkRoute(fromCode: String, toCode: String): Pair<Double, List<String>>? {
    val a = netIdFor(fromCode) ?: return null; val b = netIdFor(toCode) ?: return null
    if (a == b) return 0.0 to listOf(a)
    val dist = mutableMapOf(a to 0.0); val prev = mutableMapOf<String, String>()
    val open = java.util.PriorityQueue<Pair<Double, String>>(compareBy { it.first })
    open.add(0.0 to a)
    while (open.isNotEmpty()) {
        val (d, u) = open.poll()
        if (u == b) {
            val path = generateSequence(b) { prev[it] }.toList().reversed()
            return d to path
        }
        if (d > (dist[u] ?: Double.MAX_VALUE)) continue
        for ((v, w) in netAdj[u].orEmpty()) if (d + w < (dist[v] ?: Double.MAX_VALUE)) { dist[v] = d + w; prev[v] = u; open.add(d + w to v) }
    }
    return null
}

/** Estimated ride minutes over the network (same rule as the map: km × 1.15 curve at 42 km/h + 0.5 min a stop). */
fun networkRideMins(fromCode: String, toCode: String): Int? {
    val (km, path) = networkRoute(fromCode, toCode) ?: return null
    if (path.size < 2) return null
    return kotlin.math.round(km * 1.15 / 42.0 * 60 + 0.5 * (path.size - 1)).toInt()
}

fun railDistanceKm(from: MlStation, to: MlStation): Double {
    networkKm(from.code, to.code)?.takeIf { it > 0.0 }?.let { return it }
    val order = orderFor(from.code, to.code, from.line)
    // Same line: sum inter-station haversine for accuracy
    if (from.line == to.line) {
        sumAlongLine(order, from.code, to.code)?.let { return it }
    }
    // Cross-line: straight-line haversine (approximation)
    return haversineKm(from.lat, from.lng, to.lat, to.lng)
}

// ─────────────────────────────────────────────────────────────────────────────
//  Fare lookup
// ─────────────────────────────────────────────────────────────────────────────

fun calculateMlFare(from: MlStation, to: MlStation): MlFareResult? {
    val distKm = railDistanceKm(from, to)
    val cidco  = isCidcoJourney(from, to)
    val slabs  = if (cidco) cidcoSlabs else standardSlabs
    val slab   = slabs.firstOrNull { distKm >= it.minKm && distKm <= it.maxKm } ?: return null
    return MlFareResult(distKm, cidco, slab.second, slab.first, slab.ac)
}

/** Fare lookup using a pre-computed total distance (use for multi-leg routes). */
fun calculateMlFareByDistance(from: MlStation, to: MlStation, totalDistKm: Double): MlFareResult? {
    if (totalDistKm <= 0.0) return null
    val cidco = isCidcoJourney(from, to)
    val slabs = if (cidco) cidcoSlabs else standardSlabs
    val slab  = slabs.firstOrNull { totalDistKm >= it.minKm && totalDistKm <= it.maxKm } ?: return null
    return MlFareResult(totalDistKm, cidco, slab.second, slab.first, slab.ac)
}

/** Rail distance actually travelled on a journey: the sum of its train legs (changes included). */
fun MlRouteOption.railKm(): Double = legs.sumOf { legDistanceKm(it.fromCode, it.toCode, it.line) }

/** Fare for a planned journey, charged on the distance really travelled, not the straight line. */
fun MlRouteOption.fare(): MlFareResult? =
    railKm().takeIf { it > 0.0 }?.let { calculateMlFareByDistance(from, to, it) } ?: calculateMlFare(from, to)

/** Returns all station names between two codes on a line, including origin and destination. */
fun stationsBetween(fromCode: String, toCode: String, line: MlLine): List<String> {
    val order = orderFor(fromCode, toCode, line)
    val fi = order.indexOfFirst { it.equals(fromCode, ignoreCase = true) }
    val ti = order.indexOfFirst { it.equals(toCode,   ignoreCase = true) }
    if (fi < 0 || ti < 0) return emptyList()
    val sub = if (fi <= ti) order.subList(fi, ti + 1) else order.subList(ti, fi + 1).reversed()
    return sub.map { mlStationName(it) }
}

/** Counts intermediate stops between two stations on a line (excludes origin and destination). */
fun stopsBetween(fromCode: String, toCode: String, line: MlLine): Int {
    val order = orderFor(fromCode, toCode, line)
    val fi = order.indexOfFirst { it.equals(fromCode, ignoreCase = true) }
    val ti = order.indexOfFirst { it.equals(toCode,   ignoreCase = true) }
    if (fi < 0 || ti < 0) return 0
    return maxOf(0, kotlin.math.abs(ti - fi) - 1)
}

/** Returns the display name of the terminus in the direction of travel. */
fun terminusName(fromCode: String, toCode: String, line: MlLine): String {
    val order = orderFor(fromCode, toCode, line)
    val fi = order.indexOfFirst { it.equals(fromCode, ignoreCase = true) }
    val ti = order.indexOfFirst { it.equals(toCode,   ignoreCase = true) }
    if (fi < 0 || ti < 0) return mlStationName(toCode)
    val termCode = if (ti > fi) order.last() else order.first()
    return mlStationName(termCode)
}

/** Rail distance between two stations identified by code on a given line. */
fun legDistanceKm(fromCode: String, toCode: String, line: MlLine): Double {
    networkKm(fromCode, toCode)?.takeIf { it > 0.0 }?.let { return it }
    val from = mumbaiLocalStations.firstOrNull { it.code.equals(fromCode, ignoreCase = true) } ?: return 0.0
    val to   = mumbaiLocalStations.firstOrNull { it.code.equals(toCode,   ignoreCase = true) } ?: return 0.0
    return railDistanceKm(from, to)
}
