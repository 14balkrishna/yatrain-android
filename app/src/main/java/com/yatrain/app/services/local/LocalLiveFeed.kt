package com.yatrain.app.services.local

/** Text helpers for the Mumbai local map's alarms (no Android dependencies, unit-testable). */
object LocalLiveFeed {
    const val KIND_BOARD = "board"     // "my train is reaching my station"
    const val KIND_ALIGHT = "alight"   // "I'm about to reach my destination"

    /** Spoken / notification text for an alarm. */
    fun announcement(station: String, leadMinutes: Int, kind: String = KIND_ALIGHT, train: String = ""): String {
        val tn = if (train.isNotBlank()) "Train $train" else "Your train"
        return if (kind == KIND_BOARD) {
            if (leadMinutes <= 0) "Attention! $tn is arriving at $station now."
            else "$tn will reach $station in about ${if (leadMinutes == 1) "1 minute" else "$leadMinutes minutes"}. Please get ready to board."
        } else {
            if (leadMinutes <= 0) "Attention! You have reached $station station. Please alight now."
            else "Attention! Your destination, $station Station, is approaching. Please prepare to alight."
        }
    }
}
