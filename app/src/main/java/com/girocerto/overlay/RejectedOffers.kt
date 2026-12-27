package com.girocerto.overlay

import com.girocerto.domain.model.RideOffer
import kotlin.math.abs

/**
 * What makes two readings the same trip. Text and image readings of one offer often disagree on the
 * address, the rating or the pickup leg, so those details must not turn it into a new offer.
 */
internal data class OfferSignature(val app: String, val fare: Double, val distanceKm: Double, val pickupKm: Double) {
    private val totalKm get() = distanceKm + pickupKm

    fun matches(other: OfferSignature): Boolean =
        app.equals(other.app, ignoreCase = true) && abs(fare - other.fare) < 0.01 &&
            // One reading may miss the pickup leg or already include it in the trip.
            (near(distanceKm, other.distanceKm) || near(totalKm, other.totalKm) ||
                near(totalKm, other.distanceKm) || near(distanceKm, other.totalKm))

    private fun near(a: Double, b: Double) = abs(a - b) <= TOLERANCE_KM

    companion object {
        // Tight on purpose: a different trip with the same minimum fare must still be shown.
        private const val TOLERANCE_KM = 0.11

        fun of(app: String, fare: Double, distanceKm: Double, pickupKm: Double) = OfferSignature(
            // "99" or "99Food" depends on which words were read, not on the trip.
            if (app.startsWith("99")) "99" else app, fare, distanceKm, pickupKm
        )
    }
}

internal fun RideOffer.signature() = OfferSignature.of(appName, fare, distanceKm, pickupDistanceKm)

/**
 * Offers the driver closed, refused, accepted or let expire. They stay hidden for as long as the
 * driver app keeps showing them, and can return once they have been off the screen for [windowMs].
 */
internal class RejectedOffers(private val windowMs: Long = 120_000L) {
    private class Entry(val signature: OfferSignature, var lastSeen: Long)
    private val entries = mutableListOf<Entry>()

    fun add(offer: RideOffer, now: Long) = add(offer.signature(), now)

    @Synchronized fun add(signature: OfferSignature, now: Long) {
        if (!contains(signature, now)) entries += Entry(signature, now)
    }

    fun contains(offer: RideOffer, now: Long) = contains(offer.signature(), now)

    @Synchronized fun clear() = entries.clear()

    /** Asking counts as seeing the offer again, which keeps it hidden. */
    @Synchronized fun contains(signature: OfferSignature, now: Long): Boolean {
        entries.removeAll { now - it.lastSeen >= windowMs }
        val match = entries.firstOrNull { it.signature.matches(signature) } ?: return false
        match.lastSeen = now
        return true
    }
}
