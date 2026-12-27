package com.girocerto.ui.home

import com.girocerto.domain.model.PlatformWork
import com.girocerto.domain.model.WorkDay
import com.girocerto.domain.model.WorkPlatform
import com.girocerto.ui.goals.inputNumber
import com.girocerto.ui.goals.inputValue
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DayFieldsTest {
    private fun day(km: Double, revenue: Double) = WorkDay(
        LocalDate.of(2026, 1, 2), listOf(PlatformWork(WorkPlatform.UBER, revenue, km, 0.0)),
        totalKm = km, activeHours = 2.0, fixedCost = 0.0, variablePerKm = 0.0, grossGoal = 0.0
    )

    @Test fun brazilianNumbersKeepTheirSize() {
        assertEquals(1500.0, inputNumber("1.500")!!, 0.0)
        assertEquals(45200.0, inputNumber("45.200")!!, 0.0)
        assertEquals(1234567.89, inputNumber("1.234.567,89")!!, 0.0)
        assertEquals(1.5, inputNumber("1,5")!!, 0.0)
        assertEquals(1.5, inputNumber("1.5")!!, 0.0)
        assertEquals(0.85, inputNumber("0.850")!!, 0.0)
        listOf("", "abc", "1,2,3", "1.50.0", "-5").forEach { assertNull(it, inputNumber(it)) }
    }

    @Test fun storedValuesSurviveTheRoundTripThroughTheField() {
        listOf(1500.0, 123.456, 0.85, 1234.5).forEach {
            assertEquals(it, inputNumber(inputValue(it))!!, 0.005)
        }
    }

    @Test fun rideAcceptedWhileEditingIsNotLost() {
        val edits = DayFields.none().toMutableList().apply { this[1] = "3,5" }
        val after = DayFields.stored(day(km = 25.0, revenue = 80.0))
        assertEquals(25.0, DayFields.number(edits, after, 0), 0.0)
        assertEquals(3.5, DayFields.number(edits, after, 1), 0.0)
        assertEquals("80", DayFields.text(edits, after, 2 + WorkPlatform.UBER.ordinal))
    }

    @Test fun savedEditsStopOverridingTheDay() {
        val edits = DayFields.none().toMutableList().apply { this[0] = "25,0" }
        assertEquals(DayFields.none(), DayFields.settle(edits, DayFields.stored(day(25.0, 80.0))))
    }

    @Test fun emptyDayAsksForKmAndHours() {
        val stored = DayFields.stored(null)
        assertEquals("", DayFields.text(DayFields.none(), stored, 0))
        assertEquals(-1.0, DayFields.number(DayFields.none(), stored, 0), 0.0)
        assertEquals("0", DayFields.text(DayFields.none(), stored, 2))
    }

    @Test fun shorterDraftsKeepEachGroupAligned() {
        val old = List(2 + 3 * 6) { "$it" }
        val restored = DayFields.restore(old)
        assertEquals(DayFields.size, restored.size)
        assertEquals("8", restored[2 + DayFields.platformCount])
    }
}
