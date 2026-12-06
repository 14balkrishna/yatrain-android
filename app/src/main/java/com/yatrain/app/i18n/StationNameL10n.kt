// StationNameL10n.kt — Yatrain Android (port of the iOS DynamicTranslator / StationNameLocalizer /
// StationTransliterator chain). Station and train names in the app language, offline and instant.
//
//  Station name order (same as iOS):
//    1. a verified name for the Indian Railways code (NDLS → नई दिल्ली)
//    2. the Mumbai local map's verified names (Devanagari for hi/mr, Gujarati)
//    3. that Devanagari name converted to Kannada / Telugu / Tamil script
//    4. phonetic transliteration of the English name (long tail of small stations)
//  Never machine-translated: a translated proper noun is a guess.
//
//  Train names: translated only when EVERY word is in the verified word list,
//  otherwise the published English name is kept ("Rajdhani" ≠ "रज्धनी").

package com.yatrain.app.i18n

import androidx.compose.runtime.Composable
import com.yatrain.app.services.local.MumbaiLocalNetwork

object StationNameL10n {

    /** "THANE" / "Kopar Khairane" / code → name in [lang] ("en" returns the input). */
    fun name(raw: String, lang: String, code: String? = null): String {
        if (lang == "en" || raw.isBlank()) return raw
        if (!code.isNullOrBlank()) RegionalNameData.byCode[code.uppercase()]?.get(lang)?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        val station = MumbaiLocalNetwork.find(raw)
        if (station != null) {
            if (lang == "hi" || lang == "mr") RegionalNameData.hi[station.id]?.let { return it }
            if (lang == "gu") RegionalNameData.gu[station.id]?.let { return it }
            station.codes.values.firstOrNull()?.let { c ->
                RegionalNameData.byCode[c.uppercase()]?.get(lang)?.takeIf { it.isNotBlank() }?.let { return it.trim() }
            }
            RegionalNameData.hi[station.id]?.let { dev -> IndicScript.fromDevanagari(dev, lang)?.let { return it } }
        }
        val english = station?.name ?: display(raw)
        val lookup = station?.codes?.values?.firstOrNull() ?: code ?: raw.uppercase()
        RegionalNameData.byCode[lookup.uppercase()]?.get(lang)?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        // "Mumbai CSMT" / "Mumbai LTT": the abbreviation is the station — use its verified name.
        raw.uppercase().split(" ", "-").map { it.trim('.', ',', '(', ')') }.firstNotNullOfOrNull { w ->
            if (w in RegionalNameData.acronyms) RegionalNameData.byCode[w]?.get(lang)?.takeIf { it.isNotBlank() } else null
        }?.let { return it.trim() }
        return StationTransliterator.transliterate(english, lang).ifBlank { english }
    }

    /** Readable English casing for API names: "MUMBAI LTT" → "Mumbai LTT", "SOLAPUR JN" → "Solapur Jn". */
    fun display(raw: String): String {
        MumbaiLocalNetwork.find(raw)?.let { return it.name }
        return raw.split(" ").filter { it.isNotEmpty() }.joinToString(" ") { w ->
            val u = w.uppercase()
            if (u.trim { !it.isLetterOrDigit() } in RegionalNameData.acronyms) u
            else w.lowercase().replaceFirstChar { it.titlecase() }
        }
    }
}

object TrainNameL10n {
    fun name(raw: String, lang: String): String {
        if (lang == "en" || raw.isBlank()) return raw
        val out = mutableListOf<String>()
        for (w in raw.split(" ").filter { it.isNotEmpty() }) {
            val key = w.uppercase().trim { !it.isLetterOrDigit() }
            if (key.isEmpty() || key.all { it.isDigit() }) { out += w; continue }
            val dev = RegionalNameData.trainWords[key] ?: return raw        // unknown word → keep English
            out += if (lang == "hi" || lang == "mr") dev else (IndicScript.fromDevanagari(dev, lang) ?: return raw)
        }
        return out.joinToString(" ")
    }
}

/** Station name in the current app language (Compose helper). */
@Composable
fun String.localStationName(code: String? = null): String = StationNameL10n.name(this, LocalStrings.current.langCode, code)

// ── Devanagari → Gujarati / Kannada / Telugu / Tamil (Unicode block offset) ─────────────

object IndicScript {
    fun fromDevanagari(s: String, lang: String): String? {
        val base = when (lang) { "gu" -> 0x0A80; "kn" -> 0x0C80; "te" -> 0x0C00; "ta" -> 0x0B80; else -> return null }
        val tamil = lang == "ta"
        val virama = base + 0x4D
        val cps = s.codePoints().toArray()
        val out = StringBuilder()
        fun lastIsConsonant(): Boolean {
            if (out.isEmpty()) return false
            val o = out.codePointBefore(out.length) - base
            return o in 0x15..0x39
        }
        for ((i, c0) in cps.withIndex()) {
            var v = c0
            if (v !in 0x0900..0x097F) {
                // word break: Kannada/Telugu/Tamil write a final consonant with virama
                if (lang != "gu" && lastIsConsonant()) out.appendCodePoint(virama)
                out.appendCodePoint(v); continue
            }
            if (v == 0x093C) { if (lang == "gu" || lang == "kn") out.appendCodePoint(base + 0x3C); continue } // nukta
            if (v == 0x0901) v = 0x0902                                                                // chandrabindu
            if (lang != "gu") {
                if (v == 0x0945) v = 0x0947; if (v == 0x0949) v = 0x094B
                val atEnd = i + 1 >= cps.size || cps[i + 1] !in 0x0900..0x097F
                if (atEnd && v == 0x0947) { out.appendCodePoint(base + 0x46); continue }   // short final e
                if (atEnd && v == 0x0940) v = 0x093F                                       // short final i
            }
            if (tamil) {
                val fold = mapOf(0x0916 to 0x0915, 0x0917 to 0x0915, 0x0918 to 0x0915, 0x091B to 0x091A, 0x091D to 0x091C,
                    0x0920 to 0x091F, 0x0921 to 0x091F, 0x0922 to 0x091F, 0x0925 to 0x0924, 0x0926 to 0x0924,
                    0x0927 to 0x0924, 0x092B to 0x092A, 0x092C to 0x092A, 0x092D to 0x092A, 0x0936 to 0x0937)
                fold[v]?.let { v = it }
                if (v == 0x0902) {   // anusvara → ம் before labials, else ன்
                    val next = if (i + 1 < cps.size) cps[i + 1] else 0
                    out.appendCodePoint(if (next in listOf(0x092A, 0x092C, 0x092D, 0x092E)) 0x0BAE else 0x0BA9)
                    out.appendCodePoint(virama); continue
                }
                if (v == 0x0903) continue
            }
            out.appendCodePoint(v - 0x0900 + base)
        }
        if (lang != "gu" && lastIsConsonant()) out.appendCodePoint(virama)
        return out.toString().ifEmpty { null }
    }
}

// ── Phonetic Latin → Indic transliteration (long tail of small stations) ────────────────

object StationTransliterator {
    private class ScriptMap(val consonants: Map<String, String>, val vowels: Map<String, String>,
                            val vowelSigns: Map<String, String>, val virama: String)

    fun transliterate(english: String, lang: String): String {
        if (lang == "en") return english
        val sep = " -()/."
        val result = StringBuilder(); val word = StringBuilder()
        for (ch in english) {
            if (ch in sep) {
                if (word.isNotEmpty()) { result.append(renderWord(word.toString(), lang)); word.clear() }
                result.append(ch)
            } else word.append(ch)
        }
        if (word.isNotEmpty()) result.append(renderWord(word.toString(), lang))
        return result.toString()
    }

    private fun renderWord(w: String, lang: String) =
        if (w.uppercase() in RegionalNameData.acronyms) w.uppercase() else render(normalize(w), lang)

    private fun normalize(word: String): String {
        var w = word.lowercase()
        val whole = mapOf("road" to "rod", "gaon" to "gaanv", "nagar" to "nagar", "junction" to "jankshan", "city" to "siti",
            "cantt" to "kaint", "town" to "taaun", "terminus" to "tarminas", "central" to "sentral", "halt" to "holt")
        whole[w]?.let { return it }
        w = w.replace("gaon", "gaanv").replace("oa", "o")
        if (w.endsWith("i") && !w.endsWith("ee")) w = w.dropLast(1) + "ee"
        else if (w.endsWith("y")) w = w.dropLast(1) + "ee"
        return w
    }

    private val vowelKeys = setOf("aa", "ee", "oo", "ai", "au", "a", "e", "i", "o", "u")

    private fun render(word: String, lang: String): String {
        if (word.none { it in 'a'..'z' || it in 'A'..'Z' }) return word
        if (word.uppercase() in RegionalNameData.acronyms) return word.uppercase()   // abbreviations stay readable
        val map = maps[lang] ?: return word
        // tokens: consonant (String) or vowel key (prefixed with "@")
        val units = mutableListOf<String>()
        val lower = word.lowercase()
        var i = 0
        while (i < lower.length) {
            var matched = false
            for (len in intArrayOf(3, 2, 1)) {
                if (i + len > lower.length) continue
                val chunk = lower.substring(i, i + len)
                map.consonants[chunk]?.let { units += it; i += len; matched = true }
                if (matched) break
                if (chunk in vowelKeys) { units += "@$chunk"; i += len; matched = true; break }
            }
            if (!matched) i += 1
        }
        val out = StringBuilder()
        var idx = 0
        while (idx < units.size) {
            val u = units[idx]
            if (!u.startsWith("@")) {
                out.append(u)
                val next = units.getOrNull(idx + 1)
                if (next != null && next.startsWith("@")) {
                    val key = next.drop(1)
                    if (key != "a") out.append(map.vowelSigns[key] ?: "")
                    idx += 2; continue
                }
                if (next != null) out.append(map.virama)   // conjunct
                idx += 1
            } else {
                out.append(map.vowels[u.drop(1)] ?: ""); idx += 1
            }
        }
        return out.toString()
    }

    private val devanagari = ScriptMap(
        mapOf("kh" to "ख", "gh" to "घ", "ch" to "च", "chh" to "छ", "jh" to "झ", "th" to "थ", "dh" to "ध",
            "ph" to "फ", "bh" to "भ", "sh" to "श", "kshh" to "क्ष", "gy" to "ज्ञ", "ng" to "ंग",
            "k" to "क", "g" to "ग", "c" to "च", "j" to "ज", "t" to "त", "d" to "द", "n" to "न",
            "p" to "प", "b" to "ब", "m" to "म", "y" to "य", "r" to "र", "l" to "ल", "v" to "व", "w" to "व",
            "s" to "स", "h" to "ह", "z" to "ज़", "f" to "फ़", "q" to "क", "x" to "क्स"),
        mapOf("a" to "अ", "aa" to "आ", "i" to "इ", "ee" to "ई", "u" to "उ", "oo" to "ऊ", "e" to "ए", "ai" to "ऐ", "o" to "ओ", "au" to "औ"),
        mapOf("aa" to "ा", "i" to "ि", "ee" to "ी", "u" to "ु", "oo" to "ू", "e" to "े", "ai" to "ै", "o" to "ो", "au" to "ौ"), "्")

    private val gujarati = ScriptMap(
        mapOf("kh" to "ખ", "gh" to "ઘ", "ch" to "ચ", "chh" to "છ", "jh" to "ઝ", "th" to "થ", "dh" to "ધ",
            "ph" to "ફ", "bh" to "ભ", "sh" to "શ", "k" to "ક", "g" to "ગ", "c" to "ચ", "j" to "જ",
            "t" to "ત", "d" to "દ", "n" to "ન", "p" to "પ", "b" to "બ", "m" to "મ", "y" to "ય", "r" to "ર",
            "l" to "લ", "v" to "વ", "w" to "વ", "s" to "સ", "h" to "હ", "z" to "ઝ", "f" to "ફ", "q" to "ક", "x" to "ક્સ"),
        mapOf("a" to "અ", "aa" to "આ", "i" to "ઇ", "ee" to "ઈ", "u" to "ઉ", "oo" to "ઊ", "e" to "એ", "ai" to "ઐ", "o" to "ઓ", "au" to "ઔ"),
        mapOf("aa" to "ા", "i" to "િ", "ee" to "ી", "u" to "ુ", "oo" to "ૂ", "e" to "ે", "ai" to "ૈ", "o" to "ો", "au" to "ૌ"), "્")

    private val kannada = ScriptMap(
        mapOf("kh" to "ಖ", "gh" to "ಘ", "ch" to "ಚ", "chh" to "ಛ", "jh" to "ಝ", "th" to "ಥ", "dh" to "ಧ",
            "ph" to "ಫ", "bh" to "ಭ", "sh" to "ಶ", "k" to "ಕ", "g" to "ಗ", "c" to "ಚ", "j" to "ಜ",
            "t" to "ತ", "d" to "ದ", "n" to "ನ", "p" to "ಪ", "b" to "ಬ", "m" to "ಮ", "y" to "ಯ", "r" to "ರ",
            "l" to "ಲ", "v" to "ವ", "w" to "ವ", "s" to "ಸ", "h" to "ಹ", "z" to "ಜ", "f" to "ಫ", "q" to "ಕ", "x" to "ಕ್ಸ"),
        mapOf("a" to "ಅ", "aa" to "ಆ", "i" to "ಇ", "ee" to "ಈ", "u" to "ಉ", "oo" to "ಊ", "e" to "ಎ", "ai" to "ಐ", "o" to "ಒ", "au" to "ಔ"),
        mapOf("aa" to "ಾ", "i" to "ಿ", "ee" to "ೀ", "u" to "ು", "oo" to "ೂ", "e" to "ೆ", "ai" to "ೈ", "o" to "ೊ", "au" to "ೌ"), "್")

    private val telugu = ScriptMap(
        mapOf("kh" to "ఖ", "gh" to "ఘ", "ch" to "చ", "chh" to "ఛ", "jh" to "ఝ", "th" to "థ", "dh" to "ధ",
            "ph" to "ఫ", "bh" to "భ", "sh" to "శ", "k" to "క", "g" to "గ", "c" to "చ", "j" to "జ",
            "t" to "త", "d" to "ద", "n" to "న", "p" to "ప", "b" to "బ", "m" to "మ", "y" to "య", "r" to "ర",
            "l" to "ల", "v" to "వ", "w" to "వ", "s" to "స", "h" to "హ", "z" to "జ", "f" to "ఫ", "q" to "క", "x" to "క్స"),
        mapOf("a" to "అ", "aa" to "ఆ", "i" to "ఇ", "ee" to "ఈ", "u" to "ఉ", "oo" to "ఊ", "e" to "ఎ", "ai" to "ఐ", "o" to "ఒ", "au" to "ఔ"),
        mapOf("aa" to "ా", "i" to "ి", "ee" to "ీ", "u" to "ు", "oo" to "ూ", "e" to "ె", "ai" to "ై", "o" to "ొ", "au" to "ౌ"), "్")

    private val tamil = ScriptMap(
        mapOf("kh" to "க", "gh" to "க", "ch" to "ச", "chh" to "ச", "jh" to "ஜ", "th" to "த", "dh" to "த",
            "ph" to "ப", "bh" to "ப", "sh" to "ஷ", "k" to "க", "g" to "க", "c" to "ச", "j" to "ஜ",
            "t" to "ட", "d" to "ட", "n" to "ன", "p" to "ப", "b" to "ப", "m" to "ம", "y" to "ய", "r" to "ர",
            "l" to "ல", "v" to "வ", "w" to "வ", "s" to "ஸ", "h" to "ஹ", "z" to "ஜ", "f" to "ஃப", "q" to "க", "x" to "க்ஸ"),
        mapOf("a" to "அ", "aa" to "ஆ", "i" to "இ", "ee" to "ஈ", "u" to "உ", "oo" to "ஊ", "e" to "எ", "ai" to "ஐ", "o" to "ஒ", "au" to "ஔ"),
        mapOf("aa" to "ா", "i" to "ி", "ee" to "ீ", "u" to "ு", "oo" to "ூ", "e" to "ெ", "ai" to "ை", "o" to "ொ", "au" to "ௌ"), "்")

    private val maps = mapOf("hi" to devanagari, "mr" to devanagari, "gu" to gujarati, "kn" to kannada, "te" to telugu, "ta" to tamil)
}
