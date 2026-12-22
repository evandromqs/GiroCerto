package com.girocerto.overlay

import com.girocerto.domain.model.RideOffer

/** Offers the driver refused. They only stay hidden while the same trip can still be on screen. */
internal class RejectedOffers(private val windowMs: Long = 120_000L) {
    private val rejectedAt = mutableMapOf<String, Long>()

    fun add(offer: RideOffer, now: Long) { rejectedAt[key(offer)] = now }

    fun contains(offer: RideOffer, now: Long): Boolean {
        rejectedAt.values.removeAll { now - it >= windowMs }
        return key(offer) in rejectedAt
    }

    private fun key(offer: RideOffer) = "${offer.appName}:${offer.fare}:${offer.distanceKm}"
}
