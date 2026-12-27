package com.girocerto.overlay

import com.girocerto.domain.model.RideAnalysis
import com.girocerto.domain.model.WorkPlatform
import com.girocerto.domain.repository.RideHistoryRepository
import com.girocerto.domain.repository.WorkLedgerRepository

/** Persists an accepted offer in both history and the daily ledger. */
internal class AcceptedRideRecorder(
    private val history: RideHistoryRepository,
    private val ledger: WorkLedgerRepository
) {
    suspend fun record(analysis: RideAnalysis) {
        // "Salvar ofertas" may have stored this same trip when it appeared.
        if (history.rides.value.none { it.isSameTripAs(analysis) }) history.saveRide(analysis)
        ledger.recordAcceptedRide(
            platform = WorkPlatform.fromAppName(analysis.offer.appName),
            fare = analysis.offer.fare,
            distanceKm = analysis.totalDistanceKm
        )
    }

    private fun RideAnalysis.isSameTripAs(other: RideAnalysis): Boolean =
        offer.appName == other.offer.appName && offer.fare == other.offer.fare &&
            offer.distanceKm == other.offer.distanceKm &&
            kotlin.math.abs(timestamp - other.timestamp) < SAME_TRIP_WINDOW_MS

    private companion object { const val SAME_TRIP_WINDOW_MS = 120_000L }
}
