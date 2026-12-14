// MumbaiLocalNetwork.kt — GENERATED from the iOS app (MumbaiLocalNetwork.swift, itself
// generated from MumbaiLocalMap.html ROUTES + RR_GEO). Real per-line station codes
// (Dadar W = DDR, C = DR). Regenerate from iOS if the map data changes.
package com.yatrain.app.services.local

import kotlin.math.*

enum class NetLine { CENTRAL, HARBOUR, TRANSHARBOUR, VASAIDIVA, WESTERN }

data class NetStation(val id: String, val name: String, val lat: Double, val lng: Double, val codes: Map<NetLine, String>) {
    val lines: List<NetLine> get() = NetLine.values().filter { codes[it] != null }
    val distinctCodes: List<String> get() = codes.values.toSortedSet().toList()
    fun km(lat: Double, lng: Double): Double {
        val r = 6371.0; val dLat = Math.toRadians(lat - this.lat); val dLng = Math.toRadians(lng - this.lng)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(this.lat)) * cos(Math.toRadians(lat)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}

data class RouteRun(val id: String, val line: NetLine, val stops: List<String>)

object MumbaiLocalNetwork {
    val stations: List<NetStation> = listOf(
        NetStation("churchgate", "Churchgate", 18.93449, 72.82729, mapOf(NetLine.WESTERN to "CCG")),
        NetStation("marinelines", "Marine Lines", 18.94566, 72.82378, mapOf(NetLine.WESTERN to "MEL")),
        NetStation("charniroad", "Charni Road", 18.95139, 72.81891, mapOf(NetLine.WESTERN to "CYR")),
        NetStation("grantroad", "Grant Road", 18.9635, 72.8161, mapOf(NetLine.WESTERN to "GTR")),
        NetStation("mumbaicentral", "Mumbai Central", 18.970784, 72.819403, mapOf(NetLine.WESTERN to "MMCT")),
        NetStation("mahalaxmi", "Mahalaxmi", 18.98209, 72.82406, mapOf(NetLine.WESTERN to "MX")),
        NetStation("lowerparel", "Lower Parel", 18.99528, 72.83015, mapOf(NetLine.WESTERN to "PL")),
        NetStation("prabhadevi", "Prabhadevi", 19.00735, 72.835836, mapOf(NetLine.WESTERN to "EPR")),
        NetStation("dadar", "Dadar", 19.01888, 72.84299, mapOf(NetLine.WESTERN to "DDR", NetLine.CENTRAL to "DR")),
        NetStation("matungaroad", "Matunga Road", 19.02816, 72.84699, mapOf(NetLine.WESTERN to "MRU")),
        NetStation("mahim", "Mahim Jn", 19.04066, 72.84672, mapOf(NetLine.WESTERN to "MM", NetLine.HARBOUR to "MM")),
        NetStation("bandra", "Bandra", 19.05417, 72.84126, mapOf(NetLine.WESTERN to "BA", NetLine.HARBOUR to "BA")),
        NetStation("khar", "Khar Road", 19.0696, 72.84023, mapOf(NetLine.WESTERN to "KHAR", NetLine.HARBOUR to "KHAR")),
        NetStation("santacruz", "Santacruz", 19.08156, 72.84164, mapOf(NetLine.WESTERN to "STC", NetLine.HARBOUR to "STC")),
        NetStation("vileparle", "Vile Parle", 19.10004, 72.84406, mapOf(NetLine.WESTERN to "VLP", NetLine.HARBOUR to "VLP")),
        NetStation("andheri", "Andheri", 19.11874, 72.84692, mapOf(NetLine.WESTERN to "ADH", NetLine.HARBOUR to "ADH")),
        NetStation("jogeshwari", "Jogeshwari", 19.13647, 72.84896, mapOf(NetLine.WESTERN to "JOS", NetLine.HARBOUR to "JOS")),
        NetStation("rammandir", "Ram Mandir", 19.151804, 72.850128, mapOf(NetLine.WESTERN to "RMAR", NetLine.HARBOUR to "RMAR")),
        NetStation("goregaon", "Goregaon", 19.16461, 72.84961, mapOf(NetLine.WESTERN to "GMN", NetLine.HARBOUR to "GMN")),
        NetStation("malad", "Malad", 19.18723, 72.84898, mapOf(NetLine.WESTERN to "MDD")),
        NetStation("kandivali", "Kandivali", 19.20451, 72.85199, mapOf(NetLine.WESTERN to "KILE")),
        NetStation("borivali", "Borivali", 19.22891, 72.85673, mapOf(NetLine.WESTERN to "BVI")),
        NetStation("dahisar", "Dahisar", 19.25007, 72.85917, mapOf(NetLine.WESTERN to "DIC")),
        NetStation("miraroad", "Mira Road", 19.27972, 72.85612, mapOf(NetLine.WESTERN to "MIRA")),
        NetStation("bhayandar", "Bhayandar", 19.31093, 72.8526, mapOf(NetLine.WESTERN to "BYR")),
        NetStation("naigaon", "Naigaon", 19.35147, 72.84621, mapOf(NetLine.WESTERN to "NIG")),
        NetStation("vasai", "Vasai Road", 19.38275, 72.83189, mapOf(NetLine.WESTERN to "BSR", NetLine.VASAIDIVA to "BSR")),
        NetStation("nalasopara", "Nala Sopara", 19.4175, 72.81901, mapOf(NetLine.WESTERN to "NSP")),
        NetStation("virar", "Virar", 19.45495, 72.81202, mapOf(NetLine.WESTERN to "VR")),
        NetStation("vaitarna", "Vaitarna", 19.51845, 72.85011, mapOf(NetLine.WESTERN to "VTN")),
        NetStation("saphale", "Saphale", 19.57721, 72.82139, mapOf(NetLine.WESTERN to "SAH")),
        NetStation("kelvaroad", "Kelva Road", 19.62461, 72.7911, mapOf(NetLine.WESTERN to "KLV")),
        NetStation("palghar", "Palghar", 19.69807, 72.77214, mapOf(NetLine.WESTERN to "PLG")),
        NetStation("umroli", "Umroli", 19.75572, 72.76059, mapOf(NetLine.WESTERN to "UOI")),
        NetStation("boisar", "Boisar", 19.79843, 72.76171, mapOf(NetLine.WESTERN to "BOR")),
        NetStation("vangaon", "Vangaon", 19.88308, 72.76345, mapOf(NetLine.WESTERN to "VGN")),
        NetStation("dahanu", "Dahanu Road", 19.9913, 72.7436, mapOf(NetLine.WESTERN to "DRD")),
        NetStation("csmt", "CSMT", 18.94087, 72.83606, mapOf(NetLine.CENTRAL to "CSMT", NetLine.HARBOUR to "CSMT")),
        NetStation("masjid", "Masjid", 18.95195, 72.83834, mapOf(NetLine.CENTRAL to "MSD", NetLine.HARBOUR to "MSD")),
        NetStation("sandhurst", "Sandhurst Road", 18.96182, 72.83949, mapOf(NetLine.CENTRAL to "SNRD", NetLine.HARBOUR to "SNRD")),
        NetStation("byculla", "Byculla", 18.97664, 72.83287, mapOf(NetLine.CENTRAL to "BY")),
        NetStation("chinchpokli", "Chinchpokli", 18.98692, 72.83292, mapOf(NetLine.CENTRAL to "CHG")),
        NetStation("curryroad", "Currey Road", 18.994, 72.833, mapOf(NetLine.CENTRAL to "CRD")),
        NetStation("parel", "Parel", 19.00918, 72.83758, mapOf(NetLine.CENTRAL to "PR")),
        NetStation("matunga", "Matunga", 19.02733, 72.85026, mapOf(NetLine.CENTRAL to "MTN")),
        NetStation("sion", "Sion", 19.047642, 72.864111, mapOf(NetLine.CENTRAL to "SIN")),
        NetStation("kurla", "Kurla", 19.06515, 72.8794, mapOf(NetLine.CENTRAL to "CLA", NetLine.HARBOUR to "CLA")),
        NetStation("vidyavihar", "Vidyavihar", 19.079094, 72.897263, mapOf(NetLine.CENTRAL to "VVH")),
        NetStation("ghatkopar", "Ghatkopar", 19.0856, 72.90812, mapOf(NetLine.CENTRAL to "GC")),
        NetStation("vikhroli", "Vikhroli", 19.11194, 72.92847, mapOf(NetLine.CENTRAL to "VK")),
        NetStation("kanjurmarg", "Kanjurmarg", 19.12815, 72.92825, mapOf(NetLine.CENTRAL to "KJRD")),
        NetStation("bhandup", "Bhandup", 19.14228, 72.93779, mapOf(NetLine.CENTRAL to "BND")),
        NetStation("nahur", "Nahur", 19.15452, 72.94683, mapOf(NetLine.CENTRAL to "NHU")),
        NetStation("mulund", "Mulund", 19.17173, 72.95663, mapOf(NetLine.CENTRAL to "MLND")),
        NetStation("thane", "Thane", 19.186157, 72.976186, mapOf(NetLine.CENTRAL to "TNA", NetLine.TRANSHARBOUR to "TNA")),
        NetStation("kalva", "Kalwa", 19.19528, 72.9967, mapOf(NetLine.CENTRAL to "KLVA")),
        NetStation("mumbra", "Mumbra", 19.19014, 73.02314, mapOf(NetLine.CENTRAL to "MBQ")),
        NetStation("diva", "Diva Jn", 19.18865, 73.04244, mapOf(NetLine.CENTRAL to "DIVA", NetLine.VASAIDIVA to "DIVA")),
        NetStation("kopar", "Kopar", 19.21089, 73.07729, mapOf(NetLine.CENTRAL to "KOPR", NetLine.VASAIDIVA to "KOPR")),
        NetStation("dombivli", "Dombivli", 19.21812, 73.08689, mapOf(NetLine.CENTRAL to "DI")),
        NetStation("thakurli", "Thakurli", 19.22616, 73.0981, mapOf(NetLine.CENTRAL to "THK")),
        NetStation("kalyan", "Kalyan", 19.23544, 73.1311, mapOf(NetLine.CENTRAL to "KYN")),
        NetStation("shahad", "Shahad", 19.24426, 73.15828, mapOf(NetLine.CENTRAL to "SHAD")),
        NetStation("ambivli", "Ambivli", 19.267548, 73.172201, mapOf(NetLine.CENTRAL to "ABY")),
        NetStation("titwala", "Titwala", 19.296395, 73.203268, mapOf(NetLine.CENTRAL to "TLA")),
        NetStation("khadavli", "Khadavli", 19.356509, 73.218941, mapOf(NetLine.CENTRAL to "KDV")),
        NetStation("vasind", "Vasind", 19.406511, 73.267471, mapOf(NetLine.CENTRAL to "VSD")),
        NetStation("asangaon", "Asangaon", 19.43921, 73.30781, mapOf(NetLine.CENTRAL to "ASO")),
        NetStation("atgaon", "Atgaon", 19.50446, 73.32816, mapOf(NetLine.CENTRAL to "ATG")),
        NetStation("thansit", "Thansit", 19.55008, 73.35176, mapOf(NetLine.CENTRAL to "THS")),
        NetStation("khardi", "Khardi", 19.58017, 73.39407, mapOf(NetLine.CENTRAL to "KE")),
        NetStation("umbermali", "Umbermali", 19.62835, 73.42296, mapOf(NetLine.CENTRAL to "OMB")),
        NetStation("kasara", "Kasara", 19.6483, 73.47306, mapOf(NetLine.CENTRAL to "KSRA")),
        NetStation("vitthalwadi", "Vitthalwadi", 19.22836, 73.1491, mapOf(NetLine.CENTRAL to "VLDI")),
        NetStation("ulhasnagar", "Ulhasnagar", 19.2182, 73.16286, mapOf(NetLine.CENTRAL to "ULNR")),
        NetStation("ambernath", "Ambernath", 19.21042, 73.18356, mapOf(NetLine.CENTRAL to "ABH")),
        NetStation("badlapur", "Badlapur", 19.16679, 73.23874, mapOf(NetLine.CENTRAL to "BUD")),
        NetStation("vangani", "Vangani", 19.09434, 73.30067, mapOf(NetLine.CENTRAL to "VGI")),
        NetStation("shelu", "Shelu", 19.06382, 73.31776, mapOf(NetLine.CENTRAL to "SHLU")),
        NetStation("neral", "Neral", 19.02696, 73.31852, mapOf(NetLine.CENTRAL to "NRL")),
        NetStation("bhivpuri", "Bhivpuri Road", 18.970032, 73.331377, mapOf(NetLine.CENTRAL to "BVS")),
        NetStation("karjat", "Karjat", 18.91154, 73.32056, mapOf(NetLine.CENTRAL to "KJT")),
        NetStation("palasdhari", "Palasdhari", 18.884151, 73.320876, mapOf(NetLine.CENTRAL to "PDI")),
        NetStation("kelavli", "Kelavli", 18.845392, 73.318814, mapOf(NetLine.CENTRAL to "KLY")),
        NetStation("dolavli", "Dolavli", 18.833481, 73.320324, mapOf(NetLine.CENTRAL to "DLV")),
        NetStation("lowjee", "Lowjee", 18.809231, 73.3353, mapOf(NetLine.CENTRAL to "LWJ")),
        NetStation("khopoli", "Khopoli", 18.790504, 73.344086, mapOf(NetLine.CENTRAL to "KHPI")),
        NetStation("dockyard", "Dockyard Road", 18.9663, 72.84422, mapOf(NetLine.HARBOUR to "DKRD")),
        NetStation("reay", "Reay Road", 18.97628, 72.84449, mapOf(NetLine.HARBOUR to "RRD")),
        NetStation("cottongreen", "Cotton Green", 18.98649, 72.84326, mapOf(NetLine.HARBOUR to "CTGN")),
        NetStation("sewri", "Sewri", 18.99762, 72.85399, mapOf(NetLine.HARBOUR to "SVE")),
        NetStation("wadala", "Wadala Road", 19.01599, 72.85889, mapOf(NetLine.HARBOUR to "VDLR")),
        NetStation("gtbnagar", "GTB Nagar", 19.037815, 72.864071, mapOf(NetLine.HARBOUR to "GTBN")),
        NetStation("chunabhatti", "Chunabhatti", 19.051546, 72.868994, mapOf(NetLine.HARBOUR to "CHF")),
        NetStation("tilaknagar", "Tilak Nagar", 19.06554, 72.89102, mapOf(NetLine.HARBOUR to "TKNG")),
        NetStation("chembur", "Chembur", 19.06266, 72.90125, mapOf(NetLine.HARBOUR to "CMBR")),
        NetStation("govandi", "Govandi", 19.05575, 72.91456, mapOf(NetLine.HARBOUR to "GV")),
        NetStation("mankhurd", "Mankhurd", 19.04681, 72.93217, mapOf(NetLine.HARBOUR to "MNKD")),
        NetStation("vashi", "Vashi", 19.06319, 72.99885, mapOf(NetLine.HARBOUR to "VSH", NetLine.TRANSHARBOUR to "VSH")),
        NetStation("sanpada", "Sanpada", 19.0659, 73.00964, mapOf(NetLine.HARBOUR to "SNCR", NetLine.TRANSHARBOUR to "SNCR")),
        NetStation("juinagar", "Juinagar", 19.05585, 73.01844, mapOf(NetLine.HARBOUR to "JNJ", NetLine.TRANSHARBOUR to "JNJ")),
        NetStation("nerul", "Nerul", 19.033139, 73.018182, mapOf(NetLine.HARBOUR to "NEU", NetLine.TRANSHARBOUR to "NEU")),
        NetStation("seawoods", "Seawoods–Darave", 19.021918, 73.01892, mapOf(NetLine.HARBOUR to "SWDV", NetLine.TRANSHARBOUR to "SWDV")),
        NetStation("belapur", "CBD Belapur", 19.01907, 73.03917, mapOf(NetLine.HARBOUR to "BEPR", NetLine.TRANSHARBOUR to "BEPR")),
        NetStation("kharghar", "Kharghar", 19.02614, 73.05956, mapOf(NetLine.HARBOUR to "KHAG", NetLine.TRANSHARBOUR to "KHAG")),
        NetStation("mansarovar", "Mansarovar", 19.01662, 73.08056, mapOf(NetLine.HARBOUR to "MANR", NetLine.TRANSHARBOUR to "MANR")),
        NetStation("khandeshwar", "Khandeshwar", 19.00741, 73.09524, mapOf(NetLine.HARBOUR to "KNDS", NetLine.TRANSHARBOUR to "KNDS")),
        NetStation("panvel", "Panvel", 18.990627, 73.120335, mapOf(NetLine.HARBOUR to "PNVL", NetLine.TRANSHARBOUR to "PNVL")),
        NetStation("kingscircle", "King's Circle", 19.03191, 72.85762, mapOf(NetLine.HARBOUR to "KCE")),
        NetStation("dighagaon", "Digha Gaon", 19.17582, 72.99471, mapOf(NetLine.TRANSHARBOUR to "DIGH")),
        NetStation("airoli", "Airoli", 19.1586, 72.99938, mapOf(NetLine.TRANSHARBOUR to "AIRL")),
        NetStation("rabale", "Rabale", 19.13678, 73.00275, mapOf(NetLine.TRANSHARBOUR to "RABE")),
        NetStation("ghansoli", "Ghansoli", 19.11617, 73.00709, mapOf(NetLine.TRANSHARBOUR to "GNSL")),
        NetStation("koparkhairane", "Kopar Khairane", 19.10333, 73.0113, mapOf(NetLine.TRANSHARBOUR to "KPHN")),
        NetStation("turbhe", "Turbhe", 19.07622, 73.01776, mapOf(NetLine.TRANSHARBOUR to "TUH")),
        NetStation("juchandra", "Juchandra", 19.3601, 72.87271, mapOf(NetLine.VASAIDIVA to "JCNR")),
        NetStation("kamanroad", "Kaman Road", 19.33655, 72.91869, mapOf(NetLine.VASAIDIVA to "KARD")),
        NetStation("kharbao", "Kharbao", 19.29816, 72.98411, mapOf(NetLine.VASAIDIVA to "KHBV")),
        NetStation("bhiwandiroad", "Bhiwandi Road", 19.26867, 73.04613, mapOf(NetLine.VASAIDIVA to "BIRD")),
    )

    val routes: List<RouteRun> = listOf(
        RouteRun("WR", NetLine.WESTERN, listOf("churchgate", "marinelines", "charniroad", "grantroad", "mumbaicentral", "mahalaxmi", "lowerparel", "prabhadevi", "dadar", "matungaroad", "mahim", "bandra", "khar", "santacruz", "vileparle", "andheri", "jogeshwari", "rammandir", "goregaon", "malad", "kandivali", "borivali", "dahisar", "miraroad", "bhayandar", "naigaon", "vasai", "nalasopara", "virar", "vaitarna", "saphale", "kelvaroad", "palghar", "umroli", "boisar", "vangaon", "dahanu")),
        RouteRun("CR", NetLine.CENTRAL, listOf("csmt", "masjid", "sandhurst", "byculla", "chinchpokli", "curryroad", "parel", "dadar", "matunga", "sion", "kurla", "vidyavihar", "ghatkopar", "vikhroli", "kanjurmarg", "bhandup", "nahur", "mulund", "thane", "kalva", "mumbra", "diva", "kopar", "dombivli", "thakurli", "kalyan")),
        RouteRun("CRN", NetLine.CENTRAL, listOf("kalyan", "shahad", "ambivli", "titwala", "khadavli", "vasind", "asangaon", "atgaon", "thansit", "khardi", "umbermali", "kasara")),
        RouteRun("CRS", NetLine.CENTRAL, listOf("kalyan", "vitthalwadi", "ulhasnagar", "ambernath", "badlapur", "vangani", "shelu", "neral", "bhivpuri", "karjat", "palasdhari", "kelavli", "dolavli", "lowjee", "khopoli")),
        RouteRun("HR", NetLine.HARBOUR, listOf("csmt", "masjid", "sandhurst", "dockyard", "reay", "cottongreen", "sewri", "wadala", "gtbnagar", "chunabhatti", "kurla", "tilaknagar", "chembur", "govandi", "mankhurd", "vashi", "sanpada", "juinagar", "nerul", "seawoods", "belapur", "kharghar", "mansarovar", "khandeshwar", "panvel")),
        RouteRun("HRB", NetLine.HARBOUR, listOf("wadala", "kingscircle", "mahim", "bandra", "khar", "santacruz", "vileparle", "andheri", "jogeshwari", "rammandir", "goregaon")),
        RouteRun("TH", NetLine.TRANSHARBOUR, listOf("thane", "dighagaon", "airoli", "rabale", "ghansoli", "koparkhairane", "turbhe", "juinagar", "nerul", "seawoods", "belapur", "kharghar", "mansarovar", "khandeshwar", "panvel")),
        RouteRun("THV", NetLine.TRANSHARBOUR, listOf("turbhe", "sanpada", "vashi")),
        RouteRun("VD", NetLine.VASAIDIVA, listOf("vasai", "juchandra", "kamanroad", "kharbao", "bhiwandiroad", "kopar", "diva")),
    )

    private val byId = stations.associateBy { it.id }
    fun station(id: String): NetStation? = byId[id]
    private fun key(s: String) = s.lowercase().filter { it.isLetter() }

    /** Station by code or (loose) name. */
    fun find(q: String): NetStation? {
        val t = q.trim(); if (t.isEmpty()) return null
        stations.firstOrNull { t.uppercase() in it.codes.values }?.let { return it }
        val k = key(t)
        return stations.firstOrNull { key(it.name) == k }
            ?: stations.firstOrNull { k.length >= 4 && (key(it.name).startsWith(k) || k.startsWith(key(it.name))) }
    }

    fun nearest(lat: Double, lng: Double): NetStation? = stations.minByOrNull { it.km(lat, lng) }

    /**
     * Stations to ask "trains between here and there" toward, when a station's own departures list
     * is unavailable: the next stop each way, both ends of every run of [line] through it, and the
     * big interchanges on those runs. Returned as that line's station codes, without the station itself.
     */
    fun boardProbeCodes(station: NetStation, line: NetLine): List<String> {
        val hubs = setOf("dadar", "kurla", "thane", "kalyan", "andheri", "borivali",
                         "bandra", "vashi", "panvel", "virar", "csmt", "churchgate", "wadala")
        val ids = mutableListOf<String>()
        for (run in routes) {
            if (run.line != line) continue
            val i = run.stops.indexOf(station.id); if (i < 0) continue
            if (i > 0) ids += run.stops[i - 1]
            if (i + 1 < run.stops.size) ids += run.stops[i + 1]
            ids += run.stops.first(); ids += run.stops.last()
            ids += run.stops.filter { it in hubs }
        }
        return ids.filter { it != station.id }.mapNotNull { byId[it]?.codes?.get(line) }.distinct()
    }

    // ── Journey planner (port of iOS MumbaiJourneyPlanner / the map's planner) ──────────────
    // Graph = each run's stations in order; ride = km × 1.15 ÷ 42 km/h + 0.5 min dwell;
    // a change costs 3 min walk + 5 min wait. Options: fastest, fewest changes (+45 min each),
    // and one avoiding the fastest route's interchanges; ranked by time + 4 min per change.

    /** One leg of a journey: [stops] are station ids from boarding to alighting, all on [line]. */
    data class NetLeg(val line: NetLine, val stops: List<String>) {
        val from: NetStation get() = byId.getValue(stops.first())
        val to: NetStation get() = byId.getValue(stops.last())
        /** This leg's railway codes on its own line (Dadar on Central = DR, on Western = DDR). */
        val fromCode: String? get() = from.codes[line]
        val toCode: String? get() = to.codes[line]
    }

    private data class Edge(val to: String, val line: NetLine)
    private val adj: Map<String, List<Edge>> by lazy {
        val a = mutableMapOf<String, MutableList<Edge>>()
        for (run in routes) for (i in 0 until run.stops.size - 1) {
            val x = run.stops[i]; val y = run.stops[i + 1]
            a.getOrPut(x) { mutableListOf() } += Edge(y, run.line)
            a.getOrPut(y) { mutableListOf() } += Edge(x, run.line)
        }
        a
    }
    private fun linesAt(id: String) = adj[id].orEmpty().map { it.line }.toSet()
    private fun edgeMin(a: String, b: String): Double {
        val x = byId[a] ?: return 0.5; val y = byId[b] ?: return 0.5
        return x.km(y.lat, y.lng) * 1.15 / 42.0 * 60 + 0.5
    }

    private fun search(from: String, to: String, changePenalty: Double = 0.0, avoid: Set<String> = emptySet()): List<NetLeg>? {
        data class Key(val s: String, val l: NetLine)
        val dist = HashMap<Key, Double>(); val prev = HashMap<Key, Pair<Key, Boolean>>()   // (previous, isRide)
        val open = java.util.PriorityQueue<Pair<Double, Key>>(compareBy { it.first })
        for (l in linesAt(from)) { val k = Key(from, l); dist[k] = 0.0; open += 0.0 to k }
        var end: Key? = null
        while (open.isNotEmpty()) {
            val (d, k) = open.poll()
            if (d > (dist[k] ?: Double.MAX_VALUE)) continue
            if (k.s == to) { end = k; break }
            for (e in adj[k.s].orEmpty()) if (e.line == k.l) {
                val nk = Key(e.to, k.l); val nd = d + edgeMin(k.s, e.to)
                if (nd < (dist[nk] ?: Double.MAX_VALUE)) { dist[nk] = nd; prev[nk] = k to true; open += nd to nk }
            }
            if (k.s != from) for (l2 in linesAt(k.s)) if (l2 != k.l) {
                val nk = Key(k.s, l2); val nd = d + 3 + 5 + changePenalty + if (k.s in avoid) 30 else 0
                if (nd < (dist[nk] ?: Double.MAX_VALUE)) { dist[nk] = nd; prev[nk] = k to false; open += nd to nk }
            }
        }
        var k = end ?: return null
        val steps = mutableListOf<Triple<Key, Key, Boolean>>()          // (from, to, isRide)
        while (true) { val (p, ride) = prev[k] ?: break; steps += Triple(p, k, ride); k = p }
        steps.reverse()
        val legs = mutableListOf<NetLeg>(); var cur: MutableList<String>? = null; var line: NetLine? = null
        for ((a, b, ride) in steps) {
            if (!ride) { cur?.let { legs += NetLeg(line!!, it) }; cur = null; continue }
            if (cur == null) { cur = mutableListOf(a.s); line = b.l }
            cur += b.s
        }
        cur?.let { legs += NetLeg(line!!, it) }
        return legs.ifEmpty { null }
    }

    private fun estMin(legs: List<NetLeg>): Double =
        legs.sumOf { l -> l.stops.zipWithNext().sumOf { (a, b) -> edgeMin(a, b) } } + 5.0 * legs.size + 3.0 * (legs.size - 1)

    /** Up to three journeys from [fromId] to [toId], best first (same rules as iOS and the map). */
    fun plan(fromId: String, toId: String): List<List<NetLeg>> {
        if (fromId == toId || byId[fromId] == null || byId[toId] == null) return emptyList()
        val out = mutableListOf<List<NetLeg>>()
        fun sig(p: List<NetLeg>) = p.joinToString("/") { "${it.line}:${it.stops.first()}>${it.stops.last()}" }
        fun add(p: List<NetLeg>?) { if (p != null && out.none { sig(it) == sig(p) }) out += p }
        val fastest = search(fromId, toId)
        add(fastest)
        add(search(fromId, toId, changePenalty = 45.0))
        if (fastest != null && fastest.size > 1) add(search(fromId, toId, avoid = fastest.drop(1).map { it.stops.first() }.toSet()))
        return out.sortedBy { estMin(it) + (it.size - 1) * 4 }
    }

    /** Probe codes for a station's railway [code] (every line that station uses that code on). */
    fun boardProbeCodes(code: String): List<String> {
        val st = stations.firstOrNull { code.uppercase() in it.codes.values } ?: return emptyList()
        return st.lines.filter { st.codes[it] == code.uppercase() }.flatMap { boardProbeCodes(st, it) }.distinct()
    }
}
