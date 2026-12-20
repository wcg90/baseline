package com.baseline.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.scoring.SleepDebtCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.baselineDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "baseline_preferences",
)

class BaselinePreferencesRepository(private val context: Context) {

    val preferencesFlow: Flow<BaselinePreferences> = context.baselineDataStore.data.map { prefs ->
        val priorities = buildMap {
            for (category in MetricSourceCategory.entries) {
                val pkg = prefs[priorityKey(category)].orEmpty()
                if (pkg.isNotBlank()) {
                    put(category, pkg)
                }
            }
        }
        val discovered = buildMap {
            for (category in MetricSourceCategory.entries) {
                val set = prefs[discoveredKey(category)].orEmpty()
                if (set.isNotEmpty()) {
                    put(category, set)
                }
            }
        }
        BaselinePreferences(
            sourcePriorities = priorities,
            discoveredSources = discovered,
            sleepTargetMinutes = prefs[KEY_SLEEP_TARGET_MINUTES]
                ?: SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
            dayCutoffHour = prefs[KEY_DAY_CUTOFF_HOUR]
                ?: LogicalClock.DEFAULT_CUTOFF_HOUR,
            initialBackfillCompleted = prefs[KEY_INITIAL_BACKFILL_COMPLETED] ?: false,
            lastSyncEpochMs = prefs[KEY_LAST_SYNC_EPOCH_MS],
            morningBriefEnabled = prefs[KEY_MORNING_BRIEF_ENABLED] ?: true,
            morningBriefWindowStartHour = prefs[KEY_MORNING_BRIEF_START_HOUR] ?: 7,
            morningBriefWindowEndHour = prefs[KEY_MORNING_BRIEF_END_HOUR] ?: 11,
            lastBriefSentDateIso = prefs[KEY_LAST_BRIEF_SENT_DATE_ISO],
        )
    }

    suspend fun setSourcePriority(category: MetricSourceCategory, packageName: String?) {
        context.baselineDataStore.edit { prefs ->
            val key = priorityKey(category)
            if (packageName.isNullOrBlank()) {
                prefs.remove(key)
            } else {
                prefs[key] = packageName
            }
        }
    }

    suspend fun mergeDiscoveredSources(found: Map<MetricSourceCategory, Set<String>>) {
        if (found.isEmpty()) return
        context.baselineDataStore.edit { prefs ->
            for ((category, packages) in found) {
                if (packages.isEmpty()) continue
                val key = discoveredKey(category)
                val merged = prefs[key].orEmpty() + packages.filter { it.isNotBlank() }
                prefs[key] = merged
            }
        }
    }

    suspend fun setSleepTargetMinutes(minutes: Int) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_SLEEP_TARGET_MINUTES] = minutes.coerceIn(240, 720)
        }
    }

    suspend fun setDayCutoffHour(hour: Int) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_DAY_CUTOFF_HOUR] = hour.coerceIn(0, 10)
        }
    }

    suspend fun markSyncCompleted(epochMs: Long, backfillCompleted: Boolean = true) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_LAST_SYNC_EPOCH_MS] = epochMs
            if (backfillCompleted) {
                prefs[KEY_INITIAL_BACKFILL_COMPLETED] = true
            }
        }
    }

    suspend fun setMorningBriefEnabled(enabled: Boolean) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_MORNING_BRIEF_ENABLED] = enabled
        }
    }

    suspend fun setMorningBriefWindow(startHour: Int, endHour: Int) {
        val clampedStart = startHour.coerceIn(4, 14)
        val clampedEnd = endHour.coerceIn(clampedStart + 1, 18)
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_MORNING_BRIEF_START_HOUR] = clampedStart
            prefs[KEY_MORNING_BRIEF_END_HOUR] = clampedEnd
        }
    }

    suspend fun markMorningBriefSent(dateIso: String) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_LAST_BRIEF_SENT_DATE_ISO] = dateIso
        }
    }

    companion object {
        private val KEY_SLEEP_TARGET_MINUTES = intPreferencesKey("sleep_target_minutes")
        private val KEY_DAY_CUTOFF_HOUR = intPreferencesKey("day_cutoff_hour")
        private val KEY_INITIAL_BACKFILL_COMPLETED = booleanPreferencesKey("initial_backfill_completed")
        private val KEY_LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
        private val KEY_MORNING_BRIEF_ENABLED = booleanPreferencesKey("morning_brief_enabled")
        private val KEY_MORNING_BRIEF_START_HOUR = intPreferencesKey("morning_brief_start_hour")
        private val KEY_MORNING_BRIEF_END_HOUR = intPreferencesKey("morning_brief_end_hour")
        private val KEY_LAST_BRIEF_SENT_DATE_ISO = stringPreferencesKey("last_brief_sent_date_iso")

        private fun priorityKey(category: MetricSourceCategory) =
            stringPreferencesKey("source_priority_${category.name.lowercase()}")

        private fun discoveredKey(category: MetricSourceCategory) =
            stringSetPreferencesKey("discovered_sources_${category.name.lowercase()}")
    }
}
