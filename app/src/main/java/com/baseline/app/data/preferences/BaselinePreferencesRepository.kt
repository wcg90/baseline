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
            valenceBackupUri = prefs[extUriKey(ExternalSource.VALENCE)],
            valenceDisplayName = prefs[extNameKey(ExternalSource.VALENCE)],
            valenceLastImportedExportMs = prefs[extImportedKey(ExternalSource.VALENCE)],
            valencePermissionLost = prefs[extLostKey(ExternalSource.VALENCE)] ?: false,
            regimenBackupUri = prefs[extUriKey(ExternalSource.REGIMEN)],
            regimenDisplayName = prefs[extNameKey(ExternalSource.REGIMEN)],
            regimenLastImportedExportMs = prefs[extImportedKey(ExternalSource.REGIMEN)],
            regimenPermissionLost = prefs[extLostKey(ExternalSource.REGIMEN)] ?: false,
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

    suspend fun linkExternalSource(source: ExternalSource, uri: String, displayName: String?) {
        context.baselineDataStore.edit { prefs ->
            prefs[extUriKey(source)] = uri
            if (displayName.isNullOrBlank()) prefs.remove(extNameKey(source)) else prefs[extNameKey(source)] = displayName
            prefs.remove(extImportedKey(source))
            prefs[extLostKey(source)] = false
        }
    }

    suspend fun clearExternalSource(source: ExternalSource) {
        context.baselineDataStore.edit { prefs ->
            prefs.remove(extUriKey(source))
            prefs.remove(extNameKey(source))
            prefs.remove(extImportedKey(source))
            prefs.remove(extLostKey(source))
        }
    }

    suspend fun markExternalImported(source: ExternalSource, exportMs: Long) {
        context.baselineDataStore.edit { prefs ->
            prefs[extImportedKey(source)] = exportMs
            prefs[extLostKey(source)] = false
        }
    }

    suspend fun setExternalPermissionLost(source: ExternalSource, lost: Boolean) {
        context.baselineDataStore.edit { prefs ->
            prefs[extLostKey(source)] = lost
        }
    }

    private fun extUriKey(source: ExternalSource) =
        stringPreferencesKey("${source.name.lowercase()}_backup_uri")

    private fun extNameKey(source: ExternalSource) =
        stringPreferencesKey("${source.name.lowercase()}_display_name")

    private fun extImportedKey(source: ExternalSource) =
        longPreferencesKey("${source.name.lowercase()}_last_imported_export_ms")

    private fun extLostKey(source: ExternalSource) =
        booleanPreferencesKey("${source.name.lowercase()}_permission_lost")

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
