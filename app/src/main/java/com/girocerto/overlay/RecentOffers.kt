package com.girocerto.overlay

import com.girocerto.domain.model.RideAnalysis
import com.girocerto.domain.model.RideOffer

/** Session-only observations, not a promise that the platform still offers the trip. */
internal class RecentOffers(private val defaultLifetimeMs: Long = 15_000L) {
    data class Entry(val analysis: RideAnalysis, val firstSeen: Long, val lifetimeMs: Long) {
        fun remainingFraction(now: Long) = (1f - (now - firstSeen).toFloat() / lifetimeMs).coerceIn(0f, 1f)
    }
    private val entries = linkedMapOf<String, Entry>()
    private data class Observation(val offer: RideOffer, val time: Long)
    // Keys are "appName:fare:distanceKm" to uniquely identify offers
    private val lastSeen = mutableMapOf<String, Observation>()

    fun add(analysis: RideAnalysis, now: Long, lifetimeMs: Long = defaultLifetimeMs): Boolean {
        lastSeen.entries.removeAll { now - it.value.time >= 120_000L }
        val offer = analysis.offer
        // Build a unique key combining app name, fare, and distance for proper deduplication
        val key = "${offer.appName}:${offer.fare}:${offer.distanceKm}"
        val previous = lastSeen.put(key, Observation(offer, now))
        if (previous?.offer == offer) return false
        entries.remove(key)
        entries[key] = Entry(analysis, now, lifetimeMs.coerceIn(15_000L, 30_000L))
        while (entries.size > 3) entries.remove(entries.keys.first())
        return true
    }

    fun active(now: Long): List<Entry> {
        entries.entries.removeAll { now - it.value.firstSeen >= it.value.lifetimeMs }
        return entries.values.toList().asReversed()
    }

    fun clear() { entries.clear(); lastSeen.clear() }
}
