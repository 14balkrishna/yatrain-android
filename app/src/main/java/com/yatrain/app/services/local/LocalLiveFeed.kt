package com.yatrain.app.services.local

/** Text helpers for the Mumbai local map's arrival alarms (no Android dependencies, unit-testable). */
object LocalLiveFeed {
    /** Spoken / notification text for an arrival alarm. */
    fun announcement(station: String, leadMinutes: Int): String =
        if (leadMinutes <= 0) "Attention! You have reached $station station. Please alight now."
        else "Attention! Your destination, $station Station, is approaching. Please prepare to alight."
}
