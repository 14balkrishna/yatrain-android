package com.yatrain.app.i18n

/** A few Android-only labels (screens iOS doesn't have), in all 7 languages. */
object AndroidExtraStrings {
    private val table = mapOf(
        "today" to mapOf("en" to "Today", "hi" to "आज", "mr" to "आज", "kn" to "ಇಂದು", "te" to "ఈరోజు", "ta" to "இன்று", "gu" to "આજે"),
        "on_time" to mapOf("en" to "On time", "hi" to "समय पर", "mr" to "वेळेवर", "kn" to "ಸಮಯಕ್ಕೆ", "te" to "సమయానికి", "ta" to "சரியான நேரம்", "gu" to "સમયસર"),
        "temp" to mapOf("en" to "TEMP", "hi" to "तापमान", "mr" to "तापमान", "kn" to "ತಾಪಮಾನ", "te" to "ఉష్ణోగ్రత", "ta" to "வெப்பநிலை", "gu" to "તાપમાન"),
        "not_available" to mapOf("en" to "Not available", "hi" to "उपलब्ध नहीं", "mr" to "उपलब्ध नाही", "kn" to "ಲಭ್ಯವಿಲ್ಲ", "te" to "అందుబాటులో లేదు", "ta" to "கிடைக்கவில்லை", "gu" to "ઉપલબ્ધ નથી"),
        "now_at" to mapOf("en" to "%1${'$'}s is currently at %2${'$'}s", "hi" to "%1${'$'}s अभी %2${'$'}s पर है", "mr" to "%1${'$'}s सध्या %2${'$'}s येथे आहे", "kn" to "%1${'$'}s ಈಗ %2${'$'}s ನಲ್ಲಿದೆ", "te" to "%1${'$'}s ప్రస్తుతం %2${'$'}s వద్ద ఉంది", "ta" to "%1${'$'}s தற்போது %2${'$'}s இல் உள்ளது", "gu" to "%1${'$'}s હાલમાં %2${'$'}s પર છે"),
        "now_reached" to mapOf("en" to "%1${'$'}s has reached %2${'$'}s", "hi" to "%1${'$'}s %2${'$'}s पहुँच गई है", "mr" to "%1${'$'}s %2${'$'}s येथे पोहोचली", "kn" to "%1${'$'}s %2${'$'}s ತಲುಪಿದೆ", "te" to "%1${'$'}s %2${'$'}s చేరుకుంది", "ta" to "%1${'$'}s %2${'$'}s ஐ அடைந்தது", "gu" to "%1${'$'}s %2${'$'}s પહોંચી ગઈ છે"),
        "yet_to_start" to mapOf("en" to "yet to start", "hi" to "अभी रवाना नहीं हुई", "mr" to "अजून सुटलेली नाही", "kn" to "ಇನ್ನೂ ಹೊರಟಿಲ್ಲ", "te" to "ఇంకా బయలుదేరలేదు", "ta" to "இன்னும் புறப்படவில்லை", "gu" to "હજી ઉપડી નથી"),
        "locating" to mapOf("en" to "Finding where %1${'$'}s is…", "hi" to "%1${'$'}s की जगह खोज रहे हैं…", "mr" to "%1${'$'}s कुठे आहे ते शोधत आहोत…", "kn" to "%1${'$'}s ಎಲ್ಲಿದೆ ಎಂದು ಹುಡುಕುತ್ತಿದೆ…", "te" to "%1${'$'}s ఎక్కడ ఉందో వెతుకుతోంది…", "ta" to "%1${'$'}s எங்கே என்று தேடுகிறது…", "gu" to "%1${'$'}s ક્યાં છે તે શોધી રહ્યા છીએ…"),
        "not_running_yet" to mapOf("en" to "%1${'$'}s is yet to start", "hi" to "%1${'$'}s अभी रवाना नहीं हुई", "mr" to "%1${'$'}s अजून सुटलेली नाही", "kn" to "%1${'$'}s ಇನ್ನೂ ಹೊರಟಿಲ್ಲ", "te" to "%1${'$'}s ఇంకా బయలుదేరలేదు", "ta" to "%1${'$'}s இன்னும் புறப்படவில்லை", "gu" to "%1${'$'}s હજી ઉપડી નથી"),
        "no_live_loc" to mapOf("en" to "%1${'$'}s: live location not available", "hi" to "%1${'$'}s: लाइव लोकेशन उपलब्ध नहीं", "mr" to "%1${'$'}s: लाइव्ह लोकेशन उपलब्ध नाही", "kn" to "%1${'$'}s: ಲೈವ್ ಸ್ಥಳ ಲಭ್ಯವಿಲ್ಲ", "te" to "%1${'$'}s: లైవ్ లొకేషన్ అందుబాటులో లేదు", "ta" to "%1${'$'}s: நேரடி இருப்பிடம் கிடைக்கவில்லை", "gu" to "%1${'$'}s: લાઇવ લોકેશન ઉપલબ્ધ નથી"),
        "now_est" to mapOf("en" to "%1${'$'}s should be near %2${'$'}s (as per timetable)", "hi" to "समय-सारणी के अनुसार %1${'$'}s अभी %2${'$'}s के पास होनी चाहिए", "mr" to "वेळापत्रकानुसार %1${'$'}s सध्या %2${'$'}s जवळ असावी", "kn" to "ವೇಳಾಪಟ್ಟಿಯ ಪ್ರಕಾರ %1${'$'}s ಈಗ %2${'$'}s ಬಳಿ ಇರಬೇಕು", "te" to "టైమ్‌టేబుల్ ప్రకారం %1${'$'}s ఇప్పుడు %2${'$'}s దగ్గర ఉండాలి", "ta" to "கால அட்டவணைப்படி %1${'$'}s இப்போது %2${'$'}s அருகில் இருக்க வேண்டும்", "gu" to "સમયપત્રક મુજબ %1${'$'}s હાલમાં %2${'$'}s પાસે હોવી જોઈએ"),
        "no_direct_route" to mapOf("en" to "No direct local train between these stations. See the journeys with a change below.", "hi" to "इन स्टेशनों के बीच कोई सीधी लोकल ट्रेन नहीं है। नीचे बदलाव वाली यात्राएँ देखें।", "mr" to "या स्थानकांदरम्यान थेट लोकल गाडी नाही. खाली गाडी बदलून जाण्याचे पर्याय पाहा.", "kn" to "ಈ ನಿಲ್ದಾಣಗಳ ನಡುವೆ ನೇರ ಲೋಕಲ್ ರೈಲು ಇಲ್ಲ. ಕೆಳಗೆ ಬದಲಾವಣೆಯಿರುವ ಪ್ರಯಾಣಗಳನ್ನು ನೋಡಿ.", "te" to "ఈ స్టేషన్ల మధ్య నేరుగా లోకల్ రైలు లేదు. కింద మార్పుతో ఉన్న ప్రయాణాలు చూడండి.", "ta" to "இந்த நிலையங்களுக்கு இடையே நேரடி லோக்கல் ரயில் இல்லை. கீழே மாற்றத்துடன் கூடிய பயணங்களைப் பார்க்கவும்.", "gu" to "આ સ્ટેશનો વચ્ચે કોઈ સીધી લોકલ ટ્રેન નથી. નીચે ટ્રેન બદલીને જવાના વિકલ્પો જુઓ."),
        "est_near" to mapOf("en" to "Estimated near %s", "hi" to "अनुमानित: %s के पास", "mr" to "अंदाजे: %s जवळ", "kn" to "ಅಂದಾಜು: %s ಬಳಿ", "te" to "అంచనా: %s దగ్గర", "ta" to "மதிப்பீடு: %s அருகில்", "gu" to "અંદાજે: %s પાસે"),
        "est_basis" to mapOf("en" to "From the timetable, not live tracking", "hi" to "समय-सारणी से, लाइव ट्रैकिंग नहीं", "mr" to "वेळापत्रकावरून, लाइव्ह ट्रॅकिंग नाही", "kn" to "ವೇಳಾಪಟ್ಟಿಯಿಂದ, ಲೈವ್ ಟ್ರ್ಯಾಕಿಂಗ್ ಅಲ್ಲ", "te" to "టైమ్‌టేబుల్ ఆధారంగా, లైవ్ ట్రాకింగ్ కాదు", "ta" to "கால அட்டவணைப்படி, நேரடி கண்காணிப்பு அல்ல", "gu" to "સમયપત્રક પરથી, લાઇવ ટ્રેકિંગ નહીં"),
        "km" to mapOf("en" to "km", "hi" to "कि.मी.", "mr" to "कि.मी.", "kn" to "ಕಿ.ಮೀ.", "te" to "కి.మీ.", "ta" to "கி.மீ.", "gu" to "કિ.મી."),
        "stop_passed" to mapOf("en" to "This stop has already passed", "hi" to "यह स्टेशन पहले ही निकल चुका है", "mr" to "हे स्थानक आधीच मागे गेले आहे", "kn" to "ಈ ನಿಲ್ದಾಣ ಈಗಾಗಲೇ ದಾಟಿದೆ", "te" to "ఈ స్టేషన్ ఇప్పటికే దాటిపోయింది", "ta" to "இந்த நிலையம் ஏற்கனவே கடந்துவிட்டது", "gu" to "આ સ્ટેશન પહેલેથી જ પસાર થઈ ગયું છે"),
        // Day parts for clock times: night (0–3), morning (4–11), afternoon (12–15), evening (16–19), night (20–23)
        "dp_night" to mapOf("en" to "", "hi" to "रात", "mr" to "रात्री", "kn" to "ರಾತ್ರಿ", "te" to "రాత్రి", "ta" to "இரவு", "gu" to "રાત્રે"),
        "dp_morning" to mapOf("en" to "", "hi" to "सुबह", "mr" to "सकाळी", "kn" to "ಬೆಳಿಗ್ಗೆ", "te" to "ఉదయం", "ta" to "காலை", "gu" to "સવારે"),
        "dp_afternoon" to mapOf("en" to "", "hi" to "दोपहर", "mr" to "दुपारी", "kn" to "ಮಧ್ಯಾಹ್ನ", "te" to "మధ్యాహ్నం", "ta" to "மதியம்", "gu" to "બપોરે"),
        "dp_evening" to mapOf("en" to "", "hi" to "शाम", "mr" to "संध्याकाळी", "kn" to "ಸಂಜೆ", "te" to "సాయంత్రం", "ta" to "மாலை", "gu" to "સાંજે"),
    )
    fun t(key: String, lang: String): String = table[key]?.let { it[lang] ?: it["en"] } ?: key
    /** [t] with %1$s, %2$s … replaced by [args] in order. */
    fun f(key: String, lang: String, vararg args: String): String =
        args.foldIndexed(t(key, lang)) { i, acc, a -> acc.replace("%${i + 1}${'$'}s", a) }

    /** Clock time in [lang]: "8:15 AM" in English, "सकाळी 8:15" (day part + 12-hour time) otherwise. */
    fun clock(totalMins: Int, lang: String): String {
        val m = ((totalMins % 1440) + 1440) % 1440
        val h = m / 60; val mm = (m % 60).toString().padStart(2, '0')
        val h12 = if (h % 12 == 0) 12 else h % 12
        if (lang == "en") return "$h12:$mm ${if (h < 12) "AM" else "PM"}"
        val part = when (h) { in 4..11 -> "dp_morning"; in 12..15 -> "dp_afternoon"; in 16..19 -> "dp_evening"; else -> "dp_night" }
        return "${t(part, lang)} $h12:$mm"
    }
}
