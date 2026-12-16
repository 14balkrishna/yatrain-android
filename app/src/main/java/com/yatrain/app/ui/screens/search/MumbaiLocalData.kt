package com.yatrain.app.ui.screens.search

import java.util.Calendar
import kotlin.math.sqrt

// ─────────────────────────────────────────────────────────────────────────────
//  Domain types
// ─────────────────────────────────────────────────────────────────────────────

enum class MlLine(val displayName: String) {
    WESTERN("Western"), CENTRAL("Central"), HARBOUR("Harbour")
}

fun minsTo12h(totalMins: Int): String {
    val h = (totalMins / 60) % 24
    val m = totalMins % 60
    val h12 = when { h == 0 -> 12; h > 12 -> h - 12; else -> h }
    val suffix = if (h >= 12) "P" else "A"
    return "$h12:${m.toString().padStart(2, '0')}$suffix"
}

// No character class starts with ":" — Android's ICU regex reads "[:" as a POSIX property and throws.
// Not followed by A/P/AM/PM: those are already 12-hour ("8:42A" must not become "8:42AA").
private val HHMM = Regex("(?<![0-9.\\:])([0-9]{1,2})[.\\:]([0-9]{2})(?![0-9.\\:]|\\s?[AaPp])")

/** Every 24-hour "HH:mm" (or "HH.mm") in this text as the app's 12-hour style ("23:05" → "11:05P").
 *  Anything else ("—", "Last", "+5 min") is left as it is. */
fun String.to12Hour(): String =
    HHMM.replace(this) { m ->
        val h = m.groupValues[1].toInt(); val mm = m.groupValues[2].toInt()
        if (h > 24 || mm > 59) m.value else minsTo12h((h % 24) * 60 + mm)
    }

data class MlStation(
    val code: String,
    val name: String,
    val line: MlLine,
    val lat: Double,
    val lng: Double
)

data class MlDeparture(
    val destination: String,
    val destinationCode: String,
    val departureMins: Int,          // minutes from midnight (scheduled)
    val platform: Int,
    val line: MlLine,
    // ── Filled only for real trains from RailRadar's live station board ──
    val trainNumber: String? = null,
    val trainName: String? = null,
    val delayMinutes: Int? = null,   // RailRadar delay; 0 = on time
    val expectedAtMs: Long? = null,  // expected departure (epoch ms)
    val isFast: Boolean? = null,     // from the train name/type when it says FAST/SLOW; null = not stated
    val isAc: Boolean = false,
    val platformText: String? = null, // platform as RailRadar gives it ("4", "4A"); null = not announced
    val scheduledAtMs: Long? = null  // full-day board: the timetabled departure on the day on show (epoch ms)
) {
    val departureStr: String
        get() = minsTo12h(departureMins)

    fun minutesAway(nowMins: Int): Int = departureMins - nowMins
}

// Stop: station code + minutes elapsed from the FIRST stop of the service
private data class MlServiceStop(val code: String, val minsFromOrigin: Int)

// A repeating service on one line in one direction
private data class MlServiceTemplate(
    val line: MlLine,
    val stops: List<MlServiceStop>,   // ordered from origin to terminus
    val firstDep: Int,                // first departure from origin (mins from midnight)
    val lastDep: Int,                 // last departure from origin
    val freqMins: Int,                // headway in minutes
    val platform: Int,                // platform at each intermediate stop
    val isFast: Boolean = false       // true for fast trains that skip slow-only stations
)

// ─────────────────────────────────────────────────────────────────────────────
//  Station master list (with GPS for location detection)
// ─────────────────────────────────────────────────────────────────────────────

val mumbaiLocalStations: List<MlStation> = listOf(
    // ── Western Line ─────────────────────────────────────────────────────────
    MlStation("CRG",   "Churchgate",      MlLine.WESTERN, 18.9357, 72.8255),
    MlStation("MRL",   "Marine Lines",    MlLine.WESTERN, 18.9427, 72.8265),
    MlStation("CRDR",  "Charni Road",     MlLine.WESTERN, 18.9522, 72.8172),
    MlStation("GTR",   "Grant Road",      MlLine.WESTERN, 18.9638, 72.8143),
    MlStation("MMCT",  "Mumbai Central",  MlLine.WESTERN, 18.9709, 72.8192),
    MlStation("MKM",   "Mahalakshmi",     MlLine.WESTERN, 18.9820, 72.8241),
    MlStation("LPRL",  "Lower Parel",     MlLine.WESTERN, 18.9960, 72.8325),
    MlStation("PRBR",  "Prabhadevi",      MlLine.WESTERN, 19.0071, 72.8285),
    MlStation("DDRW",  "Dadar (WR)",      MlLine.WESTERN, 19.0188, 72.8426),
    MlStation("MTGR",  "Matunga Road",    MlLine.WESTERN, 19.0310, 72.8469),
    MlStation("MHM",   "Mahim",           MlLine.WESTERN, 19.0414, 72.8408),
    MlStation("BA",    "Bandra",          MlLine.WESTERN, 19.0543, 72.8382),
    MlStation("KR",    "Khar Road",       MlLine.WESTERN, 19.0710, 72.8363),
    MlStation("SCZ",   "Santacruz",       MlLine.WESTERN, 19.0824, 72.8371),
    MlStation("VP",    "Vile Parle",      MlLine.WESTERN, 19.0978, 72.8420),
    MlStation("ADH",   "Andheri",         MlLine.WESTERN, 19.1181, 72.8480),
    MlStation("JGW",   "Jogeshwari",      MlLine.WESTERN, 19.1346, 72.8498),
    MlStation("RMDR",  "Ram Mandir",      MlLine.WESTERN, 19.1454, 72.8555),
    MlStation("GGN",   "Goregaon",        MlLine.WESTERN, 19.1565, 72.8623),
    MlStation("MLD",   "Malad",           MlLine.WESTERN, 19.1860, 72.8485),
    MlStation("KDVL",  "Kandivali",       MlLine.WESTERN, 19.2066, 72.8469),
    MlStation("BVI",   "Borivali",        MlLine.WESTERN, 19.2293, 72.8569),
    MlStation("DHR",   "Dahisar",         MlLine.WESTERN, 19.2397, 72.8626),
    MlStation("MRD",   "Mira Road",       MlLine.WESTERN, 19.2814, 72.8716),
    MlStation("BHR",   "Bhayander",       MlLine.WESTERN, 19.2996, 72.8805),
    MlStation("NGN",   "Naigaon",         MlLine.WESTERN, 19.3550, 72.8878),
    MlStation("BSR",   "Vasai Road",      MlLine.WESTERN, 19.3885, 72.9129),
    MlStation("NSP",   "Nalla Sopara",    MlLine.WESTERN, 19.4188, 72.9284),
    MlStation("VR",    "Virar",           MlLine.WESTERN, 19.4634, 72.9359),

    // ── Central Line ─────────────────────────────────────────────────────────
    MlStation("CSMT",  "CSMT",            MlLine.CENTRAL, 18.9400, 72.8355),
    MlStation("MBJR",  "Masjid Bunder",   MlLine.CENTRAL, 18.9472, 72.8396),
    MlStation("SNRD",  "Sandhurst Road",  MlLine.CENTRAL, 18.9476, 72.8373),
    MlStation("BCL",   "Byculla",         MlLine.CENTRAL, 18.9748, 72.8341),
    MlStation("CPKL",  "Chinchpokli",     MlLine.CENTRAL, 18.9930, 72.8358),
    MlStation("CRD",   "Currey Road",     MlLine.CENTRAL, 19.0084, 72.8343),
    MlStation("PRL",   "Parel",           MlLine.CENTRAL, 19.0150, 72.8456),
    MlStation("DDRC",  "Dadar (CR)",      MlLine.CENTRAL, 19.0176, 72.8427),
    MlStation("MTGC",  "Matunga",         MlLine.CENTRAL, 19.0280, 72.8470),
    MlStation("SN",    "Sion",            MlLine.CENTRAL, 19.0415, 72.8646),
    MlStation("KLR",   "Kurla",           MlLine.CENTRAL, 19.0666, 72.8793),
    MlStation("VVR",   "Vidyavihar",      MlLine.CENTRAL, 19.0808, 72.8907),
    MlStation("GHKP",  "Ghatkopar",       MlLine.CENTRAL, 19.0888, 72.9068),
    MlStation("VKL",   "Vikhroli",        MlLine.CENTRAL, 19.1067, 72.9237),
    MlStation("KNJM",  "Kanjur Marg",     MlLine.CENTRAL, 19.1216, 72.9326),
    MlStation("BHDP",  "Bhandup",         MlLine.CENTRAL, 19.1427, 72.9458),
    MlStation("NHUR",  "Nahur",           MlLine.CENTRAL, 19.1538, 72.9533),
    MlStation("MLND",  "Mulund",          MlLine.CENTRAL, 19.1696, 72.9593),
    MlStation("TNA",   "Thane",           MlLine.CENTRAL, 19.1865, 72.9682),
    MlStation("KLWA",  "Kalwa",           MlLine.CENTRAL, 19.2122, 72.9931),
    MlStation("MBR",   "Mumbra",          MlLine.CENTRAL, 19.2537, 73.0193),
    MlStation("DVA",   "Diva",            MlLine.CENTRAL, 19.2787, 73.0459),
    MlStation("DBV",   "Dombivali",       MlLine.CENTRAL, 19.2143, 73.0866),
    MlStation("TKLR",  "Thakurli",        MlLine.CENTRAL, 19.1947, 73.0848),
    MlStation("KYN",   "Kalyan",          MlLine.CENTRAL, 19.2403, 73.1305),

    // ── Central Line – Karjat Branch (beyond Kalyan) ─────────────────────────
    MlStation("VLDI",  "Vithalwadi",      MlLine.CENTRAL, 19.2284, 73.1491),
    MlStation("ULNR",  "Ulhasnagar",      MlLine.CENTRAL, 19.2182, 73.1629),
    MlStation("ABH",   "Ambernath",       MlLine.CENTRAL, 19.2104, 73.1836),
    MlStation("BUD",   "Badlapur",        MlLine.CENTRAL, 19.1668, 73.2387),
    MlStation("VGI",   "Vangani",         MlLine.CENTRAL, 19.0943, 73.3007),
    MlStation("SHLU",  "Shelu",           MlLine.CENTRAL, 19.0638, 73.3178),
    MlStation("NRL",   "Neral",           MlLine.CENTRAL, 19.0270, 73.3185),
    MlStation("BVS",   "Bhivpuri Road",   MlLine.CENTRAL, 18.9700, 73.3314),
    MlStation("KJT",   "Karjat",          MlLine.CENTRAL, 18.9115, 73.3206),

    // ── Central Line – Kasara Branch (beyond Kalyan) ─────────────────────────
    MlStation("SHAD",  "Shahad",          MlLine.CENTRAL, 19.2443, 73.1583),
    MlStation("ABY",   "Ambivli",         MlLine.CENTRAL, 19.2675, 73.1722),
    MlStation("TLA",   "Titwala",         MlLine.CENTRAL, 19.2964, 73.2033),
    MlStation("KDV",   "Khadavli",        MlLine.CENTRAL, 19.3565, 73.2189),
    MlStation("VSD",   "Vasind",          MlLine.CENTRAL, 19.4065, 73.2675),
    MlStation("ASO",   "Asangaon",        MlLine.CENTRAL, 19.4392, 73.3078),
    MlStation("ATG",   "Atgaon",          MlLine.CENTRAL, 19.5045, 73.3282),
    MlStation("THS",   "Thansit",         MlLine.CENTRAL, 19.5501, 73.3518),
    MlStation("KE",    "Khardi",          MlLine.CENTRAL, 19.5802, 73.3941),
    MlStation("OMB",   "Umbermali",       MlLine.CENTRAL, 19.6284, 73.4230),
    MlStation("KSRA",  "Kasara",          MlLine.CENTRAL, 19.6483, 73.4731),

    // ── Harbour Line ─────────────────────────────────────────────────────────
    MlStation("CSMTH", "CSMT",            MlLine.HARBOUR, 18.9400, 72.8355),
    MlStation("MBJH",  "Masjid",          MlLine.HARBOUR, 18.9476, 72.8373),
    MlStation("DKRD",  "Dockyard Road",   MlLine.HARBOUR, 18.9544, 72.8373),
    MlStation("REAY",  "Reay Road",       MlLine.HARBOUR, 18.9583, 72.8378),
    MlStation("CTGN",  "Cotton Green",    MlLine.HARBOUR, 18.9631, 72.8382),
    MlStation("SWR",   "Sewri",           MlLine.HARBOUR, 18.9680, 72.8426),
    MlStation("WDR",   "Wadala Road",     MlLine.HARBOUR, 18.9859, 72.8575),
    MlStation("GTBN",  "GTB Nagar",       MlLine.HARBOUR, 19.0003, 72.8622),
    MlStation("CHBT",  "Chunabhatti",     MlLine.HARBOUR, 19.0130, 72.8700),
    MlStation("TLNR",  "Tilaknagar",      MlLine.HARBOUR, 19.0205, 72.8747),
    MlStation("KLRH",  "Kurla",           MlLine.HARBOUR, 19.0719, 72.8808),
    MlStation("VYVR",  "Vidyavihar",      MlLine.HARBOUR, 19.0808, 72.8907),
    MlStation("GHKH",  "Ghatkopar",       MlLine.HARBOUR, 19.0864, 72.9091),
    MlStation("VKRH",  "Vikhroli",        MlLine.HARBOUR, 19.1067, 72.9237),
    MlStation("KNJH",  "Kanjur Marg",     MlLine.HARBOUR, 19.1216, 72.9326),
    MlStation("BHDH",  "Bhandup",         MlLine.HARBOUR, 19.1427, 72.9458),
    MlStation("NHURH", "Nahur",           MlLine.HARBOUR, 19.1538, 72.9533),
    MlStation("MLNDH", "Mulund",          MlLine.HARBOUR, 19.1696, 72.9593),
    MlStation("VSHI",  "Vashi",           MlLine.HARBOUR, 19.0768, 73.0163),
    MlStation("SNPD",  "Sanpada",         MlLine.HARBOUR, 19.0617, 73.0168),
    MlStation("JNR",   "Juinagar",        MlLine.HARBOUR, 19.0831, 73.0287),
    MlStation("KPKH",  "Koparkhairane",   MlLine.HARBOUR, 19.1070, 73.0241),
    MlStation("GHSL",  "Ghansoli",        MlLine.HARBOUR, 19.1104, 73.0061),
    MlStation("RBLE",  "Rabale",          MlLine.HARBOUR, 19.1266, 72.9985),
    MlStation("AIRLI", "Airoli",          MlLine.HARBOUR, 19.1512, 72.9981),
    MlStation("BLPR",  "Belapur",         MlLine.HARBOUR, 19.0186, 73.0417),
    MlStation("KHAG",  "Kharghar",        MlLine.HARBOUR, 19.0262, 73.0597),
    MlStation("MSRV",  "Mansarovar",      MlLine.HARBOUR, 18.9558, 73.0966),
    MlStation("KDSH",  "Khandeshwar",     MlLine.HARBOUR, 18.9680, 73.1073),
    MlStation("PNVL",  "Panvel",          MlLine.HARBOUR, 18.9896, 73.1153),

    // ── Harbour Line – Chembur Branch (CSMT→Panvel via Chembur) ──────────────
    MlStation("CMBR",  "Chembur",         MlLine.HARBOUR, 19.0599, 72.8994),
    MlStation("GV",    "Govandi",         MlLine.HARBOUR, 19.0434, 72.9196),
    MlStation("MNKD",  "Mankhurd",        MlLine.HARBOUR, 19.0269, 72.9316),
    MlStation("NERL",  "Nerul",           MlLine.HARBOUR, 19.0366, 73.0138),
    MlStation("SWDV",  "Seawoods Darave", MlLine.HARBOUR, 19.0030, 73.0196),
)

// ─────────────────────────────────────────────────────────────────────────────
//  Service templates — both directions, all three lines
// ─────────────────────────────────────────────────────────────────────────────

// Cumulative minutes from origin for each stop

private val westernNorth = listOf(
    MlServiceStop("CRG", 0), MlServiceStop("MRL", 2), MlServiceStop("CRDR", 4),
    MlServiceStop("GTR", 6), MlServiceStop("MMCT", 9), MlServiceStop("MKM", 11),
    MlServiceStop("LPRL", 13), MlServiceStop("PRBR", 15), MlServiceStop("DDRW", 18),
    MlServiceStop("MTGR", 20), MlServiceStop("MHM", 22), MlServiceStop("BA", 25),
    MlServiceStop("KR", 27), MlServiceStop("SCZ", 29), MlServiceStop("VP", 32),
    MlServiceStop("ADH", 35), MlServiceStop("JGW", 37), MlServiceStop("RMDR", 39),
    MlServiceStop("GGN", 42), MlServiceStop("MLD", 46), MlServiceStop("KDVL", 50),
    MlServiceStop("BVI", 54), MlServiceStop("DHR", 57), MlServiceStop("MRD", 63),
    MlServiceStop("BHR", 67), MlServiceStop("NGN", 72), MlServiceStop("BSR", 77),
    MlServiceStop("NSP", 82), MlServiceStop("VR", 87)
)
private val westernSouth = westernNorth.map { stop ->
    MlServiceStop(stop.code, westernNorth.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

// Western Fast trains skip slow-only stations (Marine Lines/Charni/Grant, Mahalaxmi/Lower Parel/Prabhadevi,
// Matunga Rd/Mahim, Khar/Santacruz/Vile Parle, Jogeshwari/Ram Mandir/Goregaon/Malad/Kandivali)
private val westernFastNorth = listOf(
    MlServiceStop("CRG", 0),  MlServiceStop("MMCT", 8),  MlServiceStop("DDRW", 14),
    MlServiceStop("BA", 19),  MlServiceStop("ADH", 25),  MlServiceStop("BVI", 36),
    MlServiceStop("DHR", 39), MlServiceStop("MRD", 45),  MlServiceStop("BHR", 49),
    MlServiceStop("NGN", 54), MlServiceStop("BSR", 59),  MlServiceStop("NSP", 64),
    MlServiceStop("VR", 69)
)
private val westernFastSouth = westernFastNorth.map { stop ->
    MlServiceStop(stop.code, westernFastNorth.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

private val centralEast = listOf(
    MlServiceStop("CSMT", 0), MlServiceStop("MBJR", 2), MlServiceStop("SNRD", 4),
    MlServiceStop("BCL", 7), MlServiceStop("CPKL", 9), MlServiceStop("CRD", 11),
    MlServiceStop("PRL", 13), MlServiceStop("DDRC", 16), MlServiceStop("MTGC", 18),
    MlServiceStop("SN", 20), MlServiceStop("KLR", 23), MlServiceStop("VVR", 25),
    MlServiceStop("GHKP", 29), MlServiceStop("VKL", 32), MlServiceStop("KNJM", 35),
    MlServiceStop("BHDP", 38), MlServiceStop("NHUR", 41), MlServiceStop("MLND", 44),
    MlServiceStop("TNA", 48), MlServiceStop("KLWA", 52), MlServiceStop("MBR", 56),
    MlServiceStop("DVA", 60), MlServiceStop("DBV", 65), MlServiceStop("TKLR", 68),
    MlServiceStop("KYN", 72)
)
private val centralWest = centralEast.map { stop ->
    MlServiceStop(stop.code, centralEast.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

// Central – Kasara branch (CSMT → Kasara, via Kalyan)
private val kasaraEast = centralEast + listOf(
    MlServiceStop("SHAD", 77), MlServiceStop("ABY",  82), MlServiceStop("TLA",  88),
    MlServiceStop("KDV",  95), MlServiceStop("VSD", 102), MlServiceStop("ASO", 108),
    MlServiceStop("ATG", 118), MlServiceStop("THS", 125), MlServiceStop("KE",  133),
    MlServiceStop("OMB", 141), MlServiceStop("KSRA",148)
)
private val kasaraWest = kasaraEast.map { stop ->
    MlServiceStop(stop.code, kasaraEast.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

// Central – Karjat branch (CSMT → Karjat, via Kalyan)
private val karjatEast = centralEast + listOf(
    MlServiceStop("VLDI", 77), MlServiceStop("ULNR", 80), MlServiceStop("ABH",  84),
    MlServiceStop("BUD",  92), MlServiceStop("VGI", 102), MlServiceStop("SHLU",108),
    MlServiceStop("NRL", 112), MlServiceStop("BVS", 119), MlServiceStop("KJT", 127)
)
private val karjatWest = karjatEast.map { stop ->
    MlServiceStop(stop.code, karjatEast.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

// Harbour – via Chembur branch (CSMT → Panvel via Chembur/Govandi/Mankhurd)
private val harbourViaChumbrSouth = listOf(
    MlServiceStop("CSMTH", 0),  MlServiceStop("MBJH",  2),  MlServiceStop("DKRD",  5),
    MlServiceStop("REAY",  7),  MlServiceStop("CTGN",  9),  MlServiceStop("SWR",  11),
    MlServiceStop("WDR",  16),  MlServiceStop("GTBN", 19),  MlServiceStop("CHBT", 22),
    MlServiceStop("TLNR", 24),  MlServiceStop("CMBR", 27),  MlServiceStop("GV",   30),
    MlServiceStop("MNKD", 33),  MlServiceStop("VSHI", 44),  MlServiceStop("SNPD", 47),
    MlServiceStop("JNR",  50),  MlServiceStop("NERL", 53),  MlServiceStop("SWDV", 56),
    MlServiceStop("BLPR", 60),  MlServiceStop("KHAG", 64),
    MlServiceStop("MSRV", 70),  MlServiceStop("KDSH", 74),  MlServiceStop("PNVL", 78)
)
private val harbourViaChumbrNorth = harbourViaChumbrSouth.map { stop ->
    MlServiceStop(stop.code, harbourViaChumbrSouth.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

private val harbourSouth = listOf(
    MlServiceStop("CSMTH", 0), MlServiceStop("MBJH", 2), MlServiceStop("DKRD", 5),
    MlServiceStop("REAY", 7), MlServiceStop("CTGN", 9), MlServiceStop("SWR", 11),
    MlServiceStop("WDR", 16), MlServiceStop("GTBN", 19), MlServiceStop("CHBT", 22),
    MlServiceStop("TLNR", 24), MlServiceStop("KLRH", 26), MlServiceStop("VYVR", 28),
    MlServiceStop("GHKH", 32), MlServiceStop("VKRH", 35), MlServiceStop("KNJH", 38),
    MlServiceStop("BHDH", 41), MlServiceStop("NHURH", 44), MlServiceStop("MLNDH", 47),
    MlServiceStop("VSHI", 56), MlServiceStop("SNPD", 59), MlServiceStop("JNR", 62),
    MlServiceStop("KPKH", 65), MlServiceStop("GHSL", 68), MlServiceStop("RBLE", 71),
    MlServiceStop("AIRLI", 74), MlServiceStop("BLPR", 80), MlServiceStop("KHAG", 84),
    MlServiceStop("MSRV", 90), MlServiceStop("KDSH", 94),
    MlServiceStop("PNVL", 98)
)
private val harbourNorth = harbourSouth.map { stop ->
    MlServiceStop(stop.code, harbourSouth.last().minsFromOrigin - stop.minsFromOrigin)
}.reversed()

// Short-terminating Harbour services CSMT ↔ Wadala Road
private val harbourShortSouth = harbourSouth.take(7)   // CSMT → WDR
private val harbourShortNorth = harbourNorth.takeLast(7) // WDR → CSMT

// Short-terminating Western services CRG ↔ Borivali (slow)
private val westernShortNorth = westernNorth.take(22)   // CRG → BVI
private val westernShortSouth = westernSouth.takeLast(22)

// Short-terminating Western fast services CRG ↔ Borivali (fast — 6 stops)
private val westernFastShortNorth = westernFastNorth.take(6)  // CRG → BVI fast
private val westernFastShortSouth = westernFastSouth.takeLast(6)

// Short-terminating Central services CSMT ↔ Thane
private val centralShortEast = centralEast.take(19)    // CSMT → TNA
private val centralShortWest = centralWest.takeLast(19)

private val allServiceTemplates = listOf(
    // Western — Churchgate → Virar (slow)
    MlServiceTemplate(MlLine.WESTERN, westernNorth,          firstDep = 4*60+35, lastDep = 23*60+30, freqMins = 15, platform = 1),
    // Western — Virar → Churchgate (slow)
    MlServiceTemplate(MlLine.WESTERN, westernSouth,          firstDep = 4*60,    lastDep = 23*60,    freqMins = 15, platform = 2),
    // Western — Churchgate → Borivali (slow short)
    MlServiceTemplate(MlLine.WESTERN, westernShortNorth,     firstDep = 4*60+40, lastDep = 23*60+40, freqMins = 10, platform = 1),
    // Western — Borivali → Churchgate (slow short)
    MlServiceTemplate(MlLine.WESTERN, westernShortSouth,     firstDep = 4*60+10, lastDep = 23*60+10, freqMins = 10, platform = 2),
    // Western — Churchgate → Virar (fast, platforms 3/4 on the fast tracks)
    MlServiceTemplate(MlLine.WESTERN, westernFastNorth,      firstDep = 4*60+45, lastDep = 23*60+25, freqMins = 20, platform = 3, isFast = true),
    // Western — Virar → Churchgate (fast)
    MlServiceTemplate(MlLine.WESTERN, westernFastSouth,      firstDep = 4*60+5,  lastDep = 23*60+5,  freqMins = 20, platform = 4, isFast = true),
    // Western — Churchgate → Borivali (fast short)
    MlServiceTemplate(MlLine.WESTERN, westernFastShortNorth, firstDep = 4*60+48, lastDep = 23*60+48, freqMins = 15, platform = 3, isFast = true),
    // Western — Borivali → Churchgate (fast short)
    MlServiceTemplate(MlLine.WESTERN, westernFastShortSouth, firstDep = 4*60+18, lastDep = 23*60+18, freqMins = 15, platform = 4, isFast = true),

    // Central — CSMT → Kalyan (eastbound)
    MlServiceTemplate(MlLine.CENTRAL, centralEast, firstDep = 4*60, lastDep = 23*60+30, freqMins = 12, platform = 1),
    // Central — Kalyan → CSMT (westbound)
    MlServiceTemplate(MlLine.CENTRAL, centralWest, firstDep = 4*60, lastDep = 23*60, freqMins = 12, platform = 2),
    // Central — CSMT → Thane (eastbound short)
    MlServiceTemplate(MlLine.CENTRAL, centralShortEast, firstDep = 4*60+10, lastDep = 23*60+50, freqMins = 10, platform = 1),
    // Central — Thane → CSMT (westbound short)
    MlServiceTemplate(MlLine.CENTRAL, centralShortWest, firstDep = 4*60+5, lastDep = 23*60+45, freqMins = 10, platform = 2),
    // Central — CSMT → Kasara (via Kalyan, Kasara branch)
    MlServiceTemplate(MlLine.CENTRAL, kasaraEast, firstDep = 4*60+15, lastDep = 22*60+30, freqMins = 30, platform = 1),
    // Central — Kasara → CSMT
    MlServiceTemplate(MlLine.CENTRAL, kasaraWest, firstDep = 4*60, lastDep = 22*60, freqMins = 30, platform = 2),
    // Central — CSMT → Karjat (via Kalyan, Karjat branch)
    MlServiceTemplate(MlLine.CENTRAL, karjatEast, firstDep = 4*60+20, lastDep = 22*60+20, freqMins = 30, platform = 1),
    // Central — Karjat → CSMT
    MlServiceTemplate(MlLine.CENTRAL, karjatWest, firstDep = 4*60+5, lastDep = 22*60+5, freqMins = 30, platform = 2),

    // Harbour — CSMT → Panvel (southbound full)
    MlServiceTemplate(MlLine.HARBOUR, harbourSouth, firstDep = 4*60+30, lastDep = 23*60+30, freqMins = 15, platform = 7),
    // Harbour — Panvel → CSMT (northbound full)
    MlServiceTemplate(MlLine.HARBOUR, harbourNorth, firstDep = 4*60, lastDep = 23*60, freqMins = 15, platform = 8),
    // Harbour — CSMT → Wadala Road (short)
    MlServiceTemplate(MlLine.HARBOUR, harbourShortSouth, firstDep = 4*60+37, lastDep = 23*60+37, freqMins = 12, platform = 7),
    // Harbour — Wadala Road → CSMT (short)
    MlServiceTemplate(MlLine.HARBOUR, harbourShortNorth, firstDep = 4*60+7, lastDep = 23*60+7, freqMins = 12, platform = 8),
    // Harbour — CSMT → Panvel via Chembur/Govandi/Mankhurd
    MlServiceTemplate(MlLine.HARBOUR, harbourViaChumbrSouth, firstDep = 4*60+35, lastDep = 23*60+35, freqMins = 20, platform = 7),
    // Harbour — Panvel → CSMT via Mankhurd/Govandi/Chembur
    MlServiceTemplate(MlLine.HARBOUR, harbourViaChumbrNorth, firstDep = 4*60+5, lastDep = 23*60+5, freqMins = 20, platform = 8),

)

// ─────────────────────────────────────────────────────────────────────────────
//  Departure generation
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Returns upcoming departures from [fromCode] (optionally filtered to [toCode])
 * relative to [nowMins] minutes from midnight.
 * Shows trains departing within the next 3 hours; hides trains more than 1 minute past.
 */
fun generateDepartures(
    fromCode: String,
    toCode: String? = null,
    nowMins: Int,
    maxResults: Int = 50
): List<MlDeparture> {
    val upcoming = mutableListOf<MlDeparture>()

    for (template in allServiceTemplates) {
        val stops = template.stops

        val fromIdx = stops.indexOfFirst { it.code.equals(fromCode, ignoreCase = true) }
        if (fromIdx < 0) continue

        // Determine destination: explicit toCode (must come after fromIdx), else last stop
        val destStop = if (!toCode.isNullOrBlank()) {
            stops.drop(fromIdx + 1).firstOrNull { it.code.equals(toCode, ignoreCase = true) }
        } else {
            stops.last().takeIf { it.code != fromCode }
        } ?: continue

        val minsToFrom = stops[fromIdx].minsFromOrigin

        var originDep = template.firstDep
        while (originDep <= template.lastDep) {
            val depAtFrom = originDep + minsToFrom
            val minsAway  = depAtFrom - nowMins
            if (minsAway >= -1) {
                upcoming.add(
                    MlDeparture(
                        destination     = mlStationName(destStop.code),
                        destinationCode = destStop.code,
                        departureMins   = depAtFrom,
                        platform        = template.platform,
                        line            = template.line,
                        isFast          = template.isFast
                    )
                )
            }
            originDep += template.freqMins
        }
    }

    return upcoming.sortedBy { it.departureMins }.take(maxResults)
}

/**
 * The same physical station on every line: Dadar (WR) / Dadar (CR), Kurla Central / Harbour, CSMT … —
 * entries that share a RailRadar code or a name. [st] itself comes first.
 */
fun mlTwins(st: MlStation): List<MlStation> {
    val codes = com.yatrain.app.services.local.RailRadarCodes.forAppStation[st.code].orEmpty().toSet()
    val base = st.name.substringBefore(" (").trim()
    return listOf(st) + mumbaiLocalStations.filter { o ->
        o.code != st.code && (o.name.substringBefore(" (").trim().equals(base, ignoreCase = true) ||
            com.yatrain.app.services.local.RailRadarCodes.forAppStation[o.code].orEmpty().any { it in codes })
    }
}

/** Boarding/alighting entries on one shared line for a direct train ([from]/[to] if they already are). */
fun mlDirectPair(from: MlStation, to: MlStation): Pair<MlStation, MlStation> {
    for (f in mlTwins(from)) for (t in mlTwins(to))
        if (f.line == t.line && travelTimeBetween(f.code, t.code, f.line) != null) return f to t
    return from to to
}

/** "RRCODE|APPCODE|Name": the map resolves the first part it knows. */
fun mlMapRef(code: String, name: String): String =
    (com.yatrain.app.services.local.RailRadarCodes.forAppStation[code].orEmpty().take(1) + code + name).joinToString("|")

/** Map link for this exact journey: ends, the stations where it changes (empty = direct) and its first train. */
fun MlRouteOption.mapLink(): Map<String, String> {
    val legs = legs
    val first = legs.firstOrNull(); val last = legs.lastOrNull()
    val out = mutableMapOf(
        "from" to mlMapRef(first?.fromCode ?: from.code, first?.fromName ?: from.name),
        "to"   to mlMapRef(last?.toCode ?: to.code, last?.toName ?: to.name),
        "via"  to legs.drop(1).joinToString(",") { mlMapRef(it.fromCode, it.fromName) }
    )
    first?.trainNumber?.let { out["train"] = it }
    return out
}

/** Looks up a display name for an ML station code. */
fun mlStationName(code: String): String =
    mumbaiLocalStations.firstOrNull { it.code.equals(code, ignoreCase = true) }?.name ?: code

/**
 * Finds the ordered list of station names between two codes by scanning all service templates.
 * Used for cross-line through-services where the destination is not on the declared line
 * (e.g. a Borivali→Vashi Trans-Harbour through train classified as a Western departure).
 * Returns emptyList() if no template covers both stations.
 */
fun stationsBetweenFromTemplate(fromCode: String, toCode: String): List<String> =
    allServiceTemplates.firstNotNullOfOrNull { tmpl ->
        val fi = tmpl.stops.indexOfFirst { it.code.equals(fromCode, ignoreCase = true) }
        val ti = tmpl.stops.indexOfFirst { it.code.equals(toCode,   ignoreCase = true) }
        if (fi < 0 || ti < 0 || fi >= ti) null
        else tmpl.stops.subList(fi, ti + 1).map { mlStationName(it.code) }
    } ?: emptyList()

/** Returns the nearest Mumbai Local station to the given GPS coordinates. */
fun nearestMlStation(lat: Double, lng: Double): MlStation? =
    mumbaiLocalStations.minByOrNull { s ->
        val dLat = lat - s.lat
        val dLng = lng - s.lng
        sqrt(dLat * dLat + dLng * dLng)
    }

/** Searches ML stations by name or code prefix. */
fun searchMlStations(query: String, limit: Int = 8): List<MlStation> {
    if (query.isBlank()) return emptyList()
    val q = query.trim().lowercase()
    return mumbaiLocalStations
        .filter { it.name.lowercase().contains(q) || it.code.lowercase().startsWith(q) }
        .take(limit)
}

/** Returns current time as minutes from midnight. */
fun currentDayMinutes(): Int {
    val c = Calendar.getInstance()
    return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
}

/**
 * The end of the line a train from [fromCode] to [toCode] is heading for ("towards …"), taken from
 * the longest offline service that runs from → to in that order, preferring [line]. This handles
 * branches and Trans-Harbour (Ghansoli → Vashi is towards Panvel, not CSMT).
 */
fun legTowards(fromCode: String, toCode: String, line: MlLine): String {
    val runs = allServiceTemplates.filter { t ->
        val fi = t.stops.indexOfFirst { it.code.equals(fromCode, ignoreCase = true) }
        val ti = t.stops.indexOfFirst { it.code.equals(toCode,   ignoreCase = true) }
        fi >= 0 && ti > fi
    }
    val best = (runs.filter { it.line == line }.ifEmpty { runs }).maxByOrNull { it.stops.size }
    return best?.let { mlStationName(it.stops.last().code) } ?: terminusName(fromCode, toCode, line)
}

/** App station code for a RailRadar / app code, or null when unknown. */
private fun appCodeFor(code: String): String? =
    mumbaiLocalStations.firstOrNull { it.code.equals(code, ignoreCase = true) }?.code
        ?: com.yatrain.app.services.local.RailRadarCodes.forAppStation.entries
            .firstOrNull { (_, rr) -> rr.any { it.equals(code, ignoreCase = true) } }?.key

/**
 * Timetable estimate of the station a train has most recently reached, for a train scheduled
 * to leave [fromCode] at [departureMins] heading to [destCode]. Only service patterns that run
 * from [fromCode] TOWARDS [destCode] are considered, so the estimate is never on the wrong side.
 * Returns null when the train hasn't started, has finished its run, or no pattern matches.
 * This is NOT a live position: the UI must label it as an estimate.
 */
fun estimateCurrentStation(fromCode: String, destCode: String, departureMins: Int, nowMins: Int): MlStation? {
    val from = appCodeFor(fromCode) ?: return null
    val dest = appCodeFor(destCode) ?: return null
    var best: Pair<Int, MlServiceTemplate>? = null
    for (t in allServiceTemplates) {
        val fi = t.stops.indexOfFirst { it.code.equals(from, ignoreCase = true) }
        val di = t.stops.indexOfFirst { it.code.equals(dest, ignoreCase = true) }
        if (fi < 0 || di <= fi) continue                       // must run from → dest, in that direction
        val originDep = departureMins - t.stops[fi].minsFromOrigin
        if (originDep < t.firstDep - 3 || originDep > t.lastDep + 3) continue
        val rem   = ((originDep - t.firstDep) % t.freqMins + t.freqMins) % t.freqMins
        val score = minOf(rem, t.freqMins - rem)
        if (best == null || score < best.first) best = score to t
    }
    val template  = best?.second ?: return null
    val fromIdx   = template.stops.indexOfFirst { it.code.equals(from, ignoreCase = true) }
    val originDep = departureMins - template.stops[fromIdx].minsFromOrigin
    val elapsed   = ((nowMins - originDep) % 1440 + 1440) % 1440
    if (elapsed > template.stops.last().minsFromOrigin) return null   // not started yet, or run finished
    val stopIdx   = template.stops.indexOfLast { it.minsFromOrigin <= elapsed }
    if (stopIdx < 0) return null
    return mumbaiLocalStations.firstOrNull { it.code.equals(template.stops[stopIdx].code, ignoreCase = true) }
}

// ─────────────────────────────────────────────────────────────────────────────
//  Cross-line route engine
// ─────────────────────────────────────────────────────────────────────────────

data class MlRouteLeg(
    val fromCode: String, val fromName: String,
    val toCode: String,   val toName: String,
    val line: MlLine,
    val departureMins: Int,
    val arrivalMins: Int,
    val platform: Int,
    val isFast: Boolean? = null,
    val trainNumber: String? = null,
    val delayMinutes: Int? = null,
    /** Where this train ends its run (when known), e.g. "Churchgate" for a Borivali→Bandra ride. */
    val terminus: String? = null
) {
    val travelMins: Int  get() = arrivalMins - departureMins
    val departureStr: String get() = minsTo12h(departureMins)
    val arrivalStr:   String get() = minsTo12h(arrivalMins)
}

data class MlWalk(val fromName: String, val toName: String, val walkMins: Int)

sealed class MlRouteSegment {
    data class Train(val leg: MlRouteLeg) : MlRouteSegment()
    data class Walk (val info: MlWalk)    : MlRouteSegment()
}

data class MlRouteOption(
    val from: MlStation,
    val to:   MlStation,
    val segments: List<MlRouteSegment>,
    val totalMins: Int,
    val firstDepartureMins: Int
) {
    val legs: List<MlRouteLeg>
        get() = segments.filterIsInstance<MlRouteSegment.Train>().map { it.leg }
    val interchangeCount: Int
        get() = segments.filterIsInstance<MlRouteSegment.Walk>().size
    val firstDepartureStr: String
        get() = minsTo12h(firstDepartureMins)
}

/**
 * Synthesise a one-leg MlRouteOption from a station-board departure.
 * Used so tapping a local train in the LED board shows the light route detail sheet.
 */
fun MlDeparture.toRouteOption(fromStation: MlStation): MlRouteOption? {
    // Try direct app-code match first; fall back to reversing the RailRadar code map.
    val toStation = mumbaiLocalStations.firstOrNull { it.code.equals(destinationCode, ignoreCase = true) }
        ?: run {
            val appCode = com.yatrain.app.services.local.RailRadarCodes.forAppStation.entries
                .firstOrNull { (_, rrCodes) -> rrCodes.any { it.equals(destinationCode, ignoreCase = true) } }?.key
            appCode?.let { c -> mumbaiLocalStations.firstOrNull { it.code.equals(c, ignoreCase = true) } }
        }
        ?: networkStationFor(destinationCode, destination)              // any suburban stop, e.g. Khopoli, Dahanu Road
        ?: return null
    // Ride time: the line timetable pattern, else estimated over the full network (Trans-Harbour, branches).
    val travelMins = travelTimeBetween(fromStation.code, toStation.code, line)
        ?: travelTimeBetween(fromStation.code, toStation.code, toStation.line)
        ?: networkRideMins(fromStation.code, toStation.code)
        ?: return null
    val leg = MlRouteLeg(
        fromCode     = fromStation.code, fromName = fromStation.name,
        toCode       = toStation.code,   toName   = toStation.name,
        line         = line,
        departureMins = departureMins,
        arrivalMins   = departureMins + travelMins,
        platform      = platform,
        isFast        = isFast,
        trainNumber   = trainNumber,
        delayMinutes  = delayMinutes,
        terminus      = toStation.name
    )
    return MlRouteOption(
        from               = fromStation,
        to                 = toStation,
        segments           = listOf(MlRouteSegment.Train(leg)),
        totalMins          = travelMins,
        firstDepartureMins = departureMins
    )
}

/** A station the app's line tables don't list, taken from the full network (code = its live code). */
fun networkStationFor(code: String, name: String): MlStation? {
    val net = com.yatrain.app.services.local.MumbaiLocalNetwork
    val st = net.stations.firstOrNull { code.uppercase() in it.codes.values } ?: net.find(name) ?: return null
    val line = when (st.lines.firstOrNull()) {
        com.yatrain.app.services.local.NetLine.WESTERN -> MlLine.WESTERN
        com.yatrain.app.services.local.NetLine.CENTRAL, com.yatrain.app.services.local.NetLine.VASAIDIVA -> MlLine.CENTRAL
        else -> MlLine.HARBOUR
    }
    return MlStation(st.codes.values.first(), st.name, line, st.lat, st.lng)
}

/** Travel time in minutes between two stations on the same line (either direction). */
fun travelTimeBetween(fromCode: String, toCode: String, line: MlLine): Int? {
    for (tmpl in allServiceTemplates) {
        if (tmpl.line != line) continue
        val fi = tmpl.stops.indexOfFirst { it.code.equals(fromCode, ignoreCase = true) }
        if (fi < 0) continue
        val ti = tmpl.stops.indexOfFirst { it.code.equals(toCode, ignoreCase = true) }
        if (ti <= fi) continue
        return tmpl.stops[ti].minsFromOrigin - tmpl.stops[fi].minsFromOrigin
    }
    return null
}

private fun nextLeg(fromCode: String, toCode: String, line: MlLine, afterMins: Int): MlRouteLeg? {
    val dep    = generateDepartures(fromCode, toCode, afterMins, maxResults = 1).firstOrNull() ?: return null
    val travel = travelTimeBetween(fromCode, toCode, line) ?: return null
    return MlRouteLeg(fromCode, mlStationName(fromCode), toCode, mlStationName(toCode),
        line, dep.departureMins, dep.departureMins + travel, dep.platform, dep.isFast)
}

private fun buildSingleInterchangeRoute(
    from: MlStation, to: MlStation,
    ixFromCode: String, ixToCode: String,
    walkMins: Int, nowMins: Int
): MlRouteOption? {
    val segs = mutableListOf<MlRouteSegment>()
    var t = nowMins

    if (!from.code.equals(ixFromCode, ignoreCase = true)) {
        val leg = nextLeg(from.code, ixFromCode, from.line, t) ?: return null
        segs.add(MlRouteSegment.Train(leg)); t = leg.arrivalMins
    }

    val walkFrom = (segs.lastOrNull() as? MlRouteSegment.Train)?.leg?.toName ?: from.name
    segs.add(MlRouteSegment.Walk(MlWalk(walkFrom, mlStationName(ixToCode), walkMins)))
    t += walkMins

    if (!to.code.equals(ixToCode, ignoreCase = true)) {
        val leg = nextLeg(ixToCode, to.code, to.line, t) ?: return null
        segs.add(MlRouteSegment.Train(leg)); t = leg.arrivalMins
    }

    val firstDep = (segs.firstOrNull() as? MlRouteSegment.Train)?.leg?.departureMins ?: nowMins
    return MlRouteOption(from, to, segs, t - firstDep, firstDep)
}

private fun buildDoubleInterchangeRoute(
    from: MlStation, to: MlStation,
    ix1FromCode: String, ix1ToCode: String, walk1Mins: Int,
    ix2FromCode: String, ix2ToCode: String, walk2Mins: Int,
    nowMins: Int
): MlRouteOption? {
    val segs = mutableListOf<MlRouteSegment>()
    var t = nowMins

    if (!from.code.equals(ix1FromCode, ignoreCase = true)) {
        val leg = nextLeg(from.code, ix1FromCode, from.line, t) ?: return null
        segs.add(MlRouteSegment.Train(leg)); t = leg.arrivalMins
    }

    val w1From = (segs.lastOrNull() as? MlRouteSegment.Train)?.leg?.toName ?: from.name
    segs.add(MlRouteSegment.Walk(MlWalk(w1From, mlStationName(ix1ToCode), walk1Mins)))
    t += walk1Mins

    if (!ix1ToCode.equals(ix2FromCode, ignoreCase = true)) {
        val leg = nextLeg(ix1ToCode, ix2FromCode, MlLine.CENTRAL, t) ?: return null
        segs.add(MlRouteSegment.Train(leg)); t = leg.arrivalMins
    }

    val w2From = (segs.lastOrNull() as? MlRouteSegment.Train)?.leg?.toName ?: mlStationName(ix1ToCode)
    segs.add(MlRouteSegment.Walk(MlWalk(w2From, mlStationName(ix2ToCode), walk2Mins)))
    t += walk2Mins

    if (!to.code.equals(ix2ToCode, ignoreCase = true)) {
        val leg = nextLeg(ix2ToCode, to.code, to.line, t) ?: return null
        segs.add(MlRouteSegment.Train(leg)); t = leg.arrivalMins
    }

    val firstDep = (segs.firstOrNull() as? MlRouteSegment.Train)?.leg?.departureMins ?: nowMins
    return MlRouteOption(from, to, segs, t - firstDep, firstDep)
}

/**
 * Returns up to 3 route options between [from] and [to], handling cross-line interchanges:
 *  - Direct  : same line
 *  - 1 change: Western↔Central via Dadar · Central↔Harbour via Kurla or CSMT
 *  - 2 changes: Western↔Harbour via Dadar + Kurla
 */
fun findRoutes(from: MlStation, to: MlStation, nowMins: Int): List<MlRouteOption> {
    val results = mutableListOf<MlRouteOption>()

    // Direct
    if (from.line == to.line) {
        val leg = nextLeg(from.code, to.code, from.line, nowMins) ?: return emptyList()
        return listOf(MlRouteOption(from, to, listOf(MlRouteSegment.Train(leg)), leg.travelMins, leg.departureMins))
    }

    // Single-interchange table: (sideA_line, sideA_code) ↔ (sideB_line, sideB_code, walkMins)
    data class IxEntry(val l1: MlLine, val c1: String, val l2: MlLine, val c2: String, val w: Int)
    val table = listOf(
        IxEntry(MlLine.WESTERN, "DDRW", MlLine.CENTRAL,  "DDRC",  8),
        IxEntry(MlLine.CENTRAL, "KLR",  MlLine.HARBOUR,  "KLRH",  5),
        IxEntry(MlLine.CENTRAL, "CSMT", MlLine.HARBOUR,  "CSMTH", 5),
    )

    for (ix in table) {
        val (ixFromCode, ixToCode) = when {
            ix.l1 == from.line && ix.l2 == to.line -> Pair(ix.c1, ix.c2)
            ix.l2 == from.line && ix.l1 == to.line -> Pair(ix.c2, ix.c1)
            else -> continue
        }
        buildSingleInterchangeRoute(from, to, ixFromCode, ixToCode, ix.w, nowMins)?.let { results.add(it) }
    }

    // Double interchange: Western ↔ Harbour via Dadar + Kurla
    if ((from.line == MlLine.WESTERN && to.line == MlLine.HARBOUR) ||
        (from.line == MlLine.HARBOUR && to.line == MlLine.WESTERN)) {
        val (a1, a2, b1, b2) = if (from.line == MlLine.WESTERN)
            listOf("DDRW", "DDRC", "KLR", "KLRH") else listOf("KLRH", "KLR", "DDRC", "DDRW")
        buildDoubleInterchangeRoute(from, to, a1, a2, 8, b1, b2, 5, nowMins)?.let { results.add(it) }
    }

    return results.sortedBy { it.firstDepartureMins }.take(3)
}
