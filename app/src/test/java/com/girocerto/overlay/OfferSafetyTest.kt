package com.girocerto.overlay

import com.girocerto.domain.calculator.RideCalculator
import com.girocerto.domain.model.PlatformWork
import com.girocerto.domain.model.RideOffer
import com.girocerto.domain.model.ShiftRecord
import com.girocerto.domain.model.VehicleSettings
import com.girocerto.domain.model.WorkDay
import com.girocerto.domain.model.WorkPlatform
import com.girocerto.domain.model.addShift
import com.girocerto.monitoring.OfferActionLabels
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferSafetyTest {
    private val offer = RideOffer(20.0, 5.0, 15, appName = "Uber", sourcePackage = "com.ubercab.driver")
    private val analysis = RideCalculator.calculate(offer, VehicleSettings())

    @Test fun closedOfferReturnsOnlyAfterLeavingTheScreen() {
        val closed = RejectedOffers()
        closed.add(offer, 0)
        // Still visible in the driver app: every reading keeps it closed, for any length of time.
        for (time in 1_000L..600_000L step 1_000L) assertTrue(closed.contains(offer, time))
        assertTrue(closed.contains(offer, 719_999))
        assertFalse(closed.contains(offer, 839_999))
    }

    @Test fun closedOfferIsRecognizedWhenReadersDisagreeOnDetails() {
        val closed = RejectedOffers()
        closed.add(offer.copy(pickupDistanceKm = 1.5, destinationAddress = "Rua A, 10"), 0)
        assertTrue(closed.contains(offer.copy(destinationAddress = "Rua A 1O", passengerRating = 4.9), 1))
        assertTrue(closed.contains(offer.copy(distanceKm = 6.5), 2))
        assertTrue(closed.contains(offer.copy(durationMinutes = 0, pickupDistanceKm = 1.4), 3))
    }

    @Test fun anotherTripIsNeverHiddenByAClosedOne() {
        val closed = RejectedOffers()
        closed.add(offer, 0)
        assertFalse(closed.contains(offer.copy(fare = 20.5), 1))
        assertFalse(closed.contains(offer.copy(distanceKm = 5.3), 1))
        assertFalse(closed.contains(offer.copy(appName = "99"), 1))
        assertFalse(closed.contains(offer.copy(appName = "Uber Eats"), 1))
    }

    @Test fun nothingIsRecordedWhenTheTapFails() = runBlocking {
        var recorded = 0
        var works = false
        val acceptance = OfferAcceptance({ works }, { recorded++ }, { 0L })
        assertEquals(OfferAcceptance.Result.CLICK_FAILED, acceptance.accept(analysis))
        assertEquals(0, recorded)
        works = true
        assertEquals(OfferAcceptance.Result.ACCEPTED, acceptance.accept(analysis))
        assertEquals(OfferAcceptance.Result.DUPLICATE, acceptance.accept(analysis))
        assertEquals(1, recorded)
    }

    @Test fun storageFailureIsReportedInsteadOfThrown() = runBlocking {
        val acceptance = OfferAcceptance({ true }, { throw IOException("disk") }, { 0L })
        assertEquals(OfferAcceptance.Result.SAVE_FAILED, acceptance.accept(analysis))
    }

    @Test fun onlyWholeActionLabelsAreTapped() {
        listOf("Aceitar", "ACEITAR CORRIDA", "Toque para aceitar", "Aceitar • R$ 12,50", "Aceitar (8s)")
            .forEach { assertTrue(it, OfferActionLabels.isAccept(it)) }
        listOf("Aceite os termos", "Aceitar os termos de uso", "Não aceitar")
            .forEach { assertFalse(it, OfferActionLabels.isAccept(it)) }
        assertTrue(OfferActionLabels.isReject("Recusar corrida"))
        listOf("Fechar", "Ignorar", "Recusar cookies")
            .forEach { assertFalse(it, OfferActionLabels.isReject(it)) }
        assertTrue(OfferActionLabels.isAccept(null, "com.app:id/btn_accept"))
        assertFalse(OfferActionLabels.isAccept(null, "com.app:id/accept_terms"))
        assertFalse(OfferActionLabels.isReject(null, "com.app:id/btn_close"))
    }

    @Test fun secondShiftAddsWithoutCountingRideKmTwice() {
        val day = WorkDay(
            LocalDate.of(2026, 1, 2), listOf(PlatformWork(WorkPlatform.UBER, 50.0, 10.0, 0.0)),
            totalKm = 40.0, activeHours = 3.0, fixedCost = 0.0, variablePerKm = 0.0, grossGoal = 0.0
        )
        // The shift began with 30 km on the day; its 25 km of odometer include the 10 km ride.
        val updated = day.addShift(hours = 2.0, odometerKm = 25.0, dayKmAtStart = 30.0)
        assertEquals(55.0, updated.totalKm, 0.001)
        assertEquals(5.0, updated.activeHours, 0.001)
        assertEquals(40.0, day.addShift(2.0, null, 30.0).totalKm, 0.001)
    }

    @Test fun shiftTimeMustBeATimeOfDay() {
        assertEquals("08:05", ShiftRecord.normalizeTime(" 8:05 "))
        assertNull(ShiftRecord.normalizeTime("25:00"))
        assertNull(ShiftRecord.normalizeTime("agora"))
    }
}
