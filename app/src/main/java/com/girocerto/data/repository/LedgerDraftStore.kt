package com.girocerto.data.repository

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.LocalDate

/** Persistencia Android dos rascunhos, isolada do ViewModel. */
class LedgerDraftStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ledger_drafts_v1", Context.MODE_PRIVATE)

    suspend fun load(revision: Long): Map<String, List<String>> = withContext(Dispatchers.IO) {
        if (prefs.getLong("revision", 0L) != revision) {
            check(prefs.edit().clear().putLong("revision", revision).commit())
        }
        prefs.all.mapNotNull { (key, value) ->
            if (key == "revision") return@mapNotNull null
            runCatching {
                val array = JSONArray(value as String)
                // Drafts written before a platform was added are shorter.
                require(array.length() in MIN_FIELD_COUNT..FIELD_COUNT && (array.length() - 2) % 3 == 0)
                key to (0 until array.length()).map { array.getString(it).take(MAX_FIELD_LENGTH).let(::fromOldFormat) }
            }.getOrNull()
        }.toMap()
    }

    suspend fun save(revision: Long, date: LocalDate, fields: List<String>) = withContext(Dispatchers.IO) {
        check(fields.size == FIELD_COUNT)
        check(prefs.edit().putLong("revision", revision).putString(date.toString(), JSONArray(fields).toString()).commit())
    }

    suspend fun remove(date: LocalDate) = withContext(Dispatchers.IO) {
        check(prefs.edit().remove(date.toString()).commit())
    }

    /** Older versions stored decimals with a dot ("12.345"), which now reads as thousands. */
    private fun fromOldFormat(field: String) =
        if (',' in field || field.count { it == '.' } != 1) field else field.replace('.', ',')

    suspend fun clear(revision: Long) = withContext(Dispatchers.IO) {
        check(prefs.edit().clear().putLong("revision", revision).commit())
    }

    private companion object {
        // Day km and hours, then revenue, km and hours for each platform.
        val FIELD_COUNT = 2 + 3 * com.girocerto.domain.model.WorkPlatform.entries.size
        const val MIN_FIELD_COUNT = 20
        const val MAX_FIELD_LENGTH = 18
    }
}
