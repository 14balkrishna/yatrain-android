package com.yatrain.app.ui.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.googlefonts.Font
import androidx.compose.ui.text.googlefonts.GoogleFont
import com.yatrain.app.R

private val GoogleFontsProvider = GoogleFont.Provider(
    providerAuthority = "com.google.android.gms.fonts",
    providerPackage   = "com.google.android.gms",
    certificates      = R.array.com_google_android_gms_fonts_certs
)

// VT323 — dot-matrix / LED terminal font; perfect for departure boards
private val Vt323 = GoogleFont("VT323")

val LedFontFamily = FontFamily(
    Font(googleFont = Vt323, fontProvider = GoogleFontsProvider, weight = FontWeight.Normal)
)

// NEI LED V2 (SNSR Productions, SIL OFL 1.1) — bundled dot-matrix font for the Mumbai local
// timetable board only. Licence: assets/licenses/NEI_LED_V2_OFL.txt
val TimetableLedFontFamily = FontFamily(
    androidx.compose.ui.text.font.Font(R.font.nei_led_v2, FontWeight.Normal)
)
