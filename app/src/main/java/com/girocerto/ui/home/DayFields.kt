package com.girocerto.ui.home

import com.girocerto.domain.model.WorkDay
import com.girocerto.domain.model.WorkPlatform
import com.girocerto.ui.goals.inputNumber
import com.girocerto.ui.goals.inputValue

/**
 * Text fields of the day form: day km, day hours, then revenue, km and hours for each platform.
 *
 * Only what the driver typed is kept as an edit. Every other field follows the stored day, so a
 * ride accepted while the form is open is not overwritten by an old total when saving.
 */
internal object DayFields {
    const val UNCHANGED = "~unchanged"
    val platformCount = WorkPlatform.entries.size
    val size = 2 + 3 * platformCount

    fun none(): List<String> = List(size) { UNCHANGED }

    fun stored(day: WorkDay?): List<Double?> {
        val entries = WorkPlatform.entries.map { platform -> day?.entries?.find { it.platform == platform } }
        return listOf(day?.totalKm, day?.activeHours) +
            entries.map { it?.revenue ?: 0.0 } + entries.map { it?.km ?: 0.0 } + entries.map { it?.hours ?: 0.0 }
    }

    /** Drafts written before a platform existed are shorter: realign each group. */
    fun restore(draft: List<String>?): List<String> {
        if (draft == null || draft.size < 2 || (draft.size - 2) % 3 != 0) return none()
        val saved = (draft.size - 2) / 3
        return draft.take(2) + (0 until 3).flatMap { group ->
            (0 until platformCount).map { i -> if (i < saved) draft[2 + group * saved + i] else UNCHANGED }
        }
    }

    fun text(edits: List<String>, stored: List<Double?>, index: Int): String =
        if (edits[index] == UNCHANGED) stored[index]?.let(::inputValue).orEmpty() else edits[index]

    fun number(edits: List<String>, stored: List<Double?>, index: Int): Double =
        (if (edits[index] == UNCHANGED) stored[index] else inputNumber(edits[index])) ?: -1.0

    /** Drops edits that already match the stored day, for example right after saving. */
    fun settle(edits: List<String>, stored: List<Double?>): List<String> = edits.mapIndexed { index, edit ->
        if (edit != UNCHANGED && stored[index] != null && inputNumber(edit) == stored[index]) UNCHANGED else edit
    }
}
