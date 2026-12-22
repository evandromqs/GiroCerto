package com.girocerto.overlay

import com.girocerto.domain.model.RideAnalysis
import com.girocerto.domain.model.RideOffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * Single path for accepting an offer (button or voice). Earnings are recorded only after the tap
 * in the driver app worked, and the same offer cannot be accepted twice.
 */
internal class OfferAcceptance(
    private val click: (packageName: String) -> Boolean,
    private val record: suspend (RideAnalysis) -> Unit,
    private val now: () -> Long,
    private val windowMs: Long = 120_000L
) {
    enum class Result { ACCEPTED, CLICK_FAILED, SAVE_FAILED, DUPLICATE }

    private val claimed = mutableMapOf<RideOffer, Long>()

    suspend fun accept(analysis: RideAnalysis): Result {
        val offer = analysis.offer
        claimed.values.removeAll { now() - it >= windowMs }
        if (offer in claimed) return Result.DUPLICATE
        claimed[offer] = now()

        // The driver app may still be coming to the foreground.
        var clicked = false
        var attempt = 0
        while (!clicked && attempt < ATTEMPTS) {
            delay(if (attempt == 0) FIRST_DELAY_MS else RETRY_DELAY_MS)
            clicked = click(offer.sourcePackage)
            attempt++
        }
        if (!clicked) {
            claimed.remove(offer)
            return Result.CLICK_FAILED
        }
        return try {
            record(analysis)
            Result.ACCEPTED
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.SAVE_FAILED
        }
    }

    private companion object {
        const val ATTEMPTS = 9
        const val FIRST_DELAY_MS = 250L
        const val RETRY_DELAY_MS = 300L
    }
}
