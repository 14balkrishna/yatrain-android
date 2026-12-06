package com.yatrain.app.i18n

/** A few Android-only labels (screens iOS doesn't have), in all 7 languages. */
object AndroidExtraStrings {
    private val table = mapOf(
        "on_time" to mapOf("en" to "On time", "hi" to "समय पर", "mr" to "वेळेवर", "kn" to "ಸಮಯಕ್ಕೆ", "te" to "సమయానికి", "ta" to "சரியான நேரம்", "gu" to "સમયસર"),
        "temp" to mapOf("en" to "TEMP", "hi" to "तापमान", "mr" to "तापमान", "kn" to "ತಾಪಮಾನ", "te" to "ఉష్ణోగ్రత", "ta" to "வெப்பநிலை", "gu" to "તાપમાન"),
        "not_available" to mapOf("en" to "Not available", "hi" to "उपलब्ध नहीं", "mr" to "उपलब्ध नाही", "kn" to "ಲಭ್ಯವಿಲ್ಲ", "te" to "అందుబాటులో లేదు", "ta" to "கிடைக்கவில்லை", "gu" to "ઉપલબ્ધ નથી"),
    )
    fun t(key: String, lang: String): String = table[key]?.let { it[lang] ?: it["en"] } ?: key
}
