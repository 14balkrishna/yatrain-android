package com.yatrain.app.services.local

import android.content.Context
import android.speech.tts.TextToSpeech
import com.yatrain.app.i18n.IosStrings
import java.util.Locale

/**
 * Voice in your language (as iOS TrainVoice.swift): reads a train aloud —
 * "The 6:12 PM Fast local to Dadar leaves from platform 6 in 8 minutes. It is running 5 minutes late." —
 * in the app's language when the phone has a voice for it, else in Indian English.
 */
object TrainVoice {
    data class Say(val time: String, val speed: String, val speedEn: String, val to: String, val toEn: String,
                   val platform: String, val minutes: Int, val late: Int)

    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: (() -> Unit)? = null

    private fun locale(lang: String) = if (lang == "en") Locale("en", "IN") else Locale(lang, "IN")

    fun text(s: Say, lang: String): String {
        val en = lang == "en"
        val speed = if (en) s.speedEn else s.speed
        val to = if (en) s.toEn else s.to
        val mins = maxOf(1, s.minutes).toString()
        var out = if (s.platform.isBlank()) IosStrings.f("voice.next", lang, s.time, speed, to, mins)
                  else IosStrings.f("voice.next_pf", lang, s.time, speed, to, s.platform, mins)
        if (s.late >= 2) out += " " + IosStrings.f("voice.late", lang, s.late.toString())
        return out.replace("  ", " ")
    }

    fun speak(c: Context, s: Say, lang: String) {
        val t = tts
        if (t != null && ready && t.isSpeaking) { t.stop(); return }
        val go: () -> Unit = {
            val e = tts!!
            // No voice for the language on this phone: say it in Indian English rather than not at all.
            val ok = e.isLanguageAvailable(locale(lang)) >= TextToSpeech.LANG_AVAILABLE
            val l = if (ok) lang else "en"
            e.language = locale(l)
            e.setSpeechRate(0.95f)
            e.speak(text(s, l), TextToSpeech.QUEUE_FLUSH, null, "yatrain-train"); Unit
        }
        if (t == null) {
            pending = go
            tts = TextToSpeech(c.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
                if (ready) pending?.invoke()
                pending = null
            }
        } else if (ready) go() else pending = go
    }
}
