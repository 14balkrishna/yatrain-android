package com.yatrain.app.services.local

import com.yatrain.app.services.TrainAPIService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * TrainTrackingService provider backed by Yatrain's existing RailRadar live-status API.
 * Polls each tracked train number while the map screen is visible. Swap this class for
 * another provider without touching the map: it only emits JSON fixes + status strings.
 */
class LocalTrainTracker(
    private val scope: CoroutineScope,
    private val fetch: suspend (String) -> Result<com.yatrain.app.models.LiveStatus> = { TrainAPIService().getLiveStatus(it) },
    private val pollMs: Long = 30_000,
    private val now: () -> Long = System::currentTimeMillis,
    private val onFix: (String) -> Unit,
    private val onStatus: (number: String, state: String, message: String) -> Unit
) {
    private val jobs = HashMap<String, Job>()

    @Synchronized
    fun start(rawNumber: String) {
        val n = rawNumber.trim()
        if (!VALID.matches(n)) { onStatus(n, "error", "Enter a valid train number"); return }
        if (jobs[n]?.isActive == true) return
        jobs[n] = scope.launch {
            while (isActive) {
                onStatus(n, "loading", "")
                val fetchedAt = now()
                val result = fetch(n)
                result.onSuccess { s ->
                    if (s.currentStationName.isBlank() && s.currentStationCode.isBlank())
                        onStatus(n, "error", "The provider has no current position for this train")
                    else { onFix(LocalLiveFeed.toFixJson(s, n, fetchedAt)); onStatus(n, "ok", "") }
                }.onFailure { e ->
                    if (e is CancellationException) throw e
                    onStatus(n, "error", "Live status unavailable (${e.message ?: e.javaClass.simpleName})")
                }
                delay(pollMs)
            }
        }
    }

    @Synchronized fun stop(number: String) { jobs.remove(number.trim())?.cancel() }
    @Synchronized fun stopAll() { jobs.values.forEach { it.cancel() }; jobs.clear() }
    @Synchronized fun tracked(): List<String> = jobs.filterValues { it.isActive }.keys.sorted()

    companion object { private val VALID = Regex("[0-9A-Za-z-]{3,12}") }
}
