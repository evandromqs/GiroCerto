package com.girocerto.overlay

import com.girocerto.domain.model.RideAnalysis
import com.girocerto.domain.model.RideOffer

/** Session-only observations, not a promise that the platform still offers the trip. */
internal class RecentOffers(
    private val defaultLifetimeMs: Long = 15_000L,
    private val onExpired: (RideOffer) -> Unit = {}
) {
    data class Entry(val analysis: RideAnalysis, val firstSeen: Long, val lifetimeMs: Long) {
        fun remainingFraction(now: Long) = (1f - (now - firstSeen).toFloat() / lifetimeMs).coerceIn(0f, 1f)
    }
    private val entries = linkedMapOf<String, Entry>()
    private data class Observation(val offer: RideOffer, val time: Long)
    // Repeated observations cannot resurrect an expired offer. After two minutes
    // without observations, an identical fare/route can legitimately be a new trip.
    private val lastSeen = mutableMapOf<String, Observation>()

    /** True only for an offer that was not on screen yet. */
    fun add(analysis: RideAnalysis, now: Long, lifetimeMs: Long = defaultLifetimeMs): Boolean {
        lastSeen.entries.removeAll { now - it.value.time >= 120_000L }
        val offer = analysis.offer
        val key = when {
            offer.appName.contains("uber", true) -> "uber"
            offer.appName.contains("99") || offer.appName.contains("didi", true) -> "99"
            offer.appName.contains("ifood", true) -> "ifood"
            else -> offer.appName.lowercase()
        }
        val previous = lastSeen.put(key, Observation(offer, now))
        if (previous != null && previous.offer.signature().matches(offer.signature())) {
            // Same trip read again: fill in what was missing, without restarting its timer.
            entries[key]?.let { if (offer.details() > it.analysis.offer.details()) entries[key] = it.copy(analysis = analysis) }
            return false
        }
        entries.remove(key)
        entries[key] = Entry(analysis, now, lifetimeMs.coerceIn(15_000L, 30_000L))
        while (entries.size > 3) entries.remove(entries.keys.first())
        return true
    }

    private fun RideOffer.details() = listOf(
        durationMinutes > 0, pickupDistanceKm > 0, destinationAddress.isNotBlank(), passengerRating != null
    ).count { it }

    fun active(now: Long): List<Entry> {
        val expired = entries.values.filter { now - it.firstSeen >= it.lifetimeMs }
        if (expired.isNotEmpty()) {
            entries.values.removeAll(expired)
            expired.forEach { onExpired(it.analysis.offer) }
        }
        return entries.values.toList().asReversed()
    }

    /** Drops a card the driver acted on; the observation is kept so it is not listed again. */
    fun remove(offer: RideOffer) {
        val signature = offer.signature()
        entries.values.removeAll { it.analysis.offer.signature().matches(signature) }
    }

    fun clear() { entries.clear(); lastSeen.clear() }
}
