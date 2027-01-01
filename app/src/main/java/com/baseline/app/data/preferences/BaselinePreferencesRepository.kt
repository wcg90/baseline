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
import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.SleepDebtCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate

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
            activeHourStepThreshold = MovementRhythmHelper.sanitizeThreshold(
                prefs[KEY_ACTIVE_HOUR_STEP_THRESHOLD],
            ),
            weightUnit = prefs[KEY_WEIGHT_UNIT]?.let { raw ->
                runCatching { WeightUnit.valueOf(raw) }.getOrNull()
            } ?: WeightUnit.LBS,
            backfillDays = prefs[KEY_BACKFILL_DAYS]?.takeIf {
                it in BaselinePreferences.SUPPORTED_BACKFILL_DAYS
            } ?: BaselinePreferences.DEFAULT_BACKFILL_DAYS,
            initialBackfillCompleted = prefs[KEY_INITIAL_BACKFILL_COMPLETED] ?: false,
            lastSyncEpochMs = prefs[KEY_LAST_SYNC_EPOCH_MS],
            morningBriefEnabled = prefs[KEY_MORNING_BRIEF_ENABLED] ?: true,
            morningBriefWindowStartHour = prefs[KEY_MORNING_BRIEF_START_HOUR] ?: 7,
            morningBriefWindowEndHour = prefs[KEY_MORNING_BRIEF_END_HOUR] ?: 11,
            lastBriefSentDateIso = prefs[KEY_LAST_BRIEF_SENT_DATE_ISO],
            weeklyRecapEnabled = prefs[KEY_WEEKLY_RECAP_ENABLED] ?: false,
            lastWeeklyRecapWeekIso = prefs[KEY_LAST_WEEKLY_RECAP_WEEK_ISO],
            healthAlertsEnabled = prefs[KEY_HEALTH_ALERTS_ENABLED] ?: true,
            lastHealthAlertKey = prefs[KEY_LAST_HEALTH_ALERT_KEY],
            autoBackupUri = prefs[KEY_AUTO_BACKUP_URI],
            autoBackupDisplayName = prefs[KEY_AUTO_BACKUP_DISPLAY_NAME],
            autoBackupLastExportMs = prefs[KEY_AUTO_BACKUP_LAST_EXPORT_MS],
            autoBackupPermissionLost = prefs[KEY_AUTO_BACKUP_PERMISSION_LOST] ?: false,
            valenceBackupUri = prefs[extUriKey(ExternalSource.VALENCE)],
            valenceDisplayName = prefs[extNameKey(ExternalSource.VALENCE)],
            valenceLastImportedExportMs = prefs[extImportedKey(ExternalSource.VALENCE)],
            valencePermissionLost = prefs[extLostKey(ExternalSource.VALENCE)] ?: false,
            regimenBackupUri = prefs[extUriKey(ExternalSource.REGIMEN)],
            regimenDisplayName = prefs[extNameKey(ExternalSource.REGIMEN)],
            regimenLastImportedExportMs = prefs[extImportedKey(ExternalSource.REGIMEN)],
            regimenPermissionLost = prefs[extLostKey(ExternalSource.REGIMEN)] ?: false,
            alcoholTrackingStartDateIso = prefs[KEY_ALCOHOL_TRACKING_START_DATE_ISO]
                ?.trim()
                ?.takeIf { it.isNotEmpty() },
            workdayCalendarEnabled = prefs[KEY_WORKDAY_CALENDAR_ENABLED] ?: false,
            workdayCalendarIds = prefs[KEY_WORKDAY_CALENDAR_IDS].orEmpty(),
            workdayMatchKeywords = prefs[KEY_WORKDAY_MATCH_KEYWORDS]
                ?: BaselinePreferences.DEFAULT_WORKDAY_MATCH_KEYWORDS,
            workdayExcludeKeywords = prefs[KEY_WORKDAY_EXCLUDE_KEYWORDS]
                ?: BaselinePreferences.DEFAULT_WORKDAY_EXCLUDE_KEYWORDS,
            workdayLastSyncEpochMs = prefs[KEY_WORKDAY_LAST_SYNC_EPOCH_MS],
            geminiModel = prefs[KEY_GEMINI_MODEL]?.let { raw ->
                runCatching { GeminiModelOption.valueOf(raw) }.getOrNull()
            } ?: GeminiModelOption.FLASH_LITE_3_5,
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

    suspend fun replaceSourcePriorities(priorities: Map<MetricSourceCategory, String>) {
        context.baselineDataStore.edit { prefs ->
            for (category in MetricSourceCategory.entries) {
                val key = priorityKey(category)
                val pkg = priorities[category]
                if (pkg.isNullOrBlank()) {
                    prefs.remove(key)
                } else {
                    prefs[key] = pkg
                }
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

    suspend fun setActiveHourStepThreshold(threshold: Int) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_ACTIVE_HOUR_STEP_THRESHOLD] = MovementRhythmHelper.sanitizeThreshold(threshold)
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

    suspend fun setWeightUnit(unit: WeightUnit) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_WEIGHT_UNIT] = unit.name
        }
    }

    suspend fun setBackfillDays(days: Int) {
        val clamped = if (days in BaselinePreferences.SUPPORTED_BACKFILL_DAYS) {
            days
        } else {
            BaselinePreferences.DEFAULT_BACKFILL_DAYS
        }
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_BACKFILL_DAYS] = clamped
        }
    }

    suspend fun setWeeklyRecapEnabled(enabled: Boolean) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_WEEKLY_RECAP_ENABLED] = enabled
        }
    }

    suspend fun markWeeklyRecapSent(weekIso: String) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_LAST_WEEKLY_RECAP_WEEK_ISO] = weekIso
        }
    }

    suspend fun setHealthAlertsEnabled(enabled: Boolean) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_HEALTH_ALERTS_ENABLED] = enabled
        }
    }

    suspend fun markHealthAlertSent(alertKey: String) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_LAST_HEALTH_ALERT_KEY] = alertKey
        }
    }

    suspend fun setAutoBackupFile(uri: String, displayName: String?) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_AUTO_BACKUP_URI] = uri
            if (displayName.isNullOrBlank()) {
                prefs.remove(KEY_AUTO_BACKUP_DISPLAY_NAME)
            } else {
                prefs[KEY_AUTO_BACKUP_DISPLAY_NAME] = displayName
            }
            prefs[KEY_AUTO_BACKUP_PERMISSION_LOST] = false
        }
    }

    suspend fun markAutoBackupExported(epochMs: Long) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_AUTO_BACKUP_LAST_EXPORT_MS] = epochMs
            prefs[KEY_AUTO_BACKUP_PERMISSION_LOST] = false
        }
    }

    suspend fun setAutoBackupPermissionLost(lost: Boolean) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_AUTO_BACKUP_PERMISSION_LOST] = lost
        }
    }

    suspend fun clearAutoBackup() {
        context.baselineDataStore.edit { prefs ->
            prefs.remove(KEY_AUTO_BACKUP_URI)
            prefs.remove(KEY_AUTO_BACKUP_DISPLAY_NAME)
            prefs.remove(KEY_AUTO_BACKUP_LAST_EXPORT_MS)
            prefs.remove(KEY_AUTO_BACKUP_PERMISSION_LOST)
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

    suspend fun setAlcoholTrackingStartDate(dateIso: String?) {
        val parsed = dateIso
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() }
        context.baselineDataStore.edit { prefs ->
            if (parsed != null) {
                prefs[KEY_ALCOHOL_TRACKING_START_DATE_ISO] = parsed.toString()
            } else {
                prefs.remove(KEY_ALCOHOL_TRACKING_START_DATE_ISO)
            }
        }
    }

    suspend fun setGeminiModel(model: GeminiModelOption) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_GEMINI_MODEL] = model.name
        }
    }

    suspend fun setWorkdayCalendarEnabled(enabled: Boolean) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_WORKDAY_CALENDAR_ENABLED] = enabled
        }
    }

    suspend fun setWorkdayCalendarIds(ids: Set<String>) {
        context.baselineDataStore.edit { prefs ->
            val cleaned = ids.filter { it.isNotBlank() }.toSet()
            if (cleaned.isEmpty()) {
                prefs.remove(KEY_WORKDAY_CALENDAR_IDS)
            } else {
                prefs[KEY_WORKDAY_CALENDAR_IDS] = cleaned
            }
        }
    }

    suspend fun setWorkdayMatchKeywords(keywords: String) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_WORKDAY_MATCH_KEYWORDS] = keywords.trim()
        }
    }

    suspend fun setWorkdayExcludeKeywords(keywords: String) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_WORKDAY_EXCLUDE_KEYWORDS] = keywords.trim()
        }
    }

    suspend fun markWorkdaySynced(epochMs: Long) {
        context.baselineDataStore.edit { prefs ->
            prefs[KEY_WORKDAY_LAST_SYNC_EPOCH_MS] = epochMs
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
        private val KEY_ACTIVE_HOUR_STEP_THRESHOLD = intPreferencesKey("active_hour_step_threshold")
        private val KEY_INITIAL_BACKFILL_COMPLETED = booleanPreferencesKey("initial_backfill_completed")
        private val KEY_LAST_SYNC_EPOCH_MS = longPreferencesKey("last_sync_epoch_ms")
        private val KEY_MORNING_BRIEF_ENABLED = booleanPreferencesKey("morning_brief_enabled")
        private val KEY_MORNING_BRIEF_START_HOUR = intPreferencesKey("morning_brief_start_hour")
        private val KEY_MORNING_BRIEF_END_HOUR = intPreferencesKey("morning_brief_end_hour")
        private val KEY_LAST_BRIEF_SENT_DATE_ISO = stringPreferencesKey("last_brief_sent_date_iso")
        private val KEY_WEIGHT_UNIT = stringPreferencesKey("weight_unit")
        private val KEY_BACKFILL_DAYS = intPreferencesKey("backfill_days")
        private val KEY_WEEKLY_RECAP_ENABLED = booleanPreferencesKey("weekly_recap_enabled")
        private val KEY_LAST_WEEKLY_RECAP_WEEK_ISO = stringPreferencesKey("last_weekly_recap_week_iso")
        private val KEY_HEALTH_ALERTS_ENABLED = booleanPreferencesKey("health_alerts_enabled")
        private val KEY_LAST_HEALTH_ALERT_KEY = stringPreferencesKey("last_health_alert_key")
        private val KEY_AUTO_BACKUP_URI = stringPreferencesKey("auto_backup_uri")
        private val KEY_AUTO_BACKUP_DISPLAY_NAME = stringPreferencesKey("auto_backup_display_name")
        private val KEY_AUTO_BACKUP_LAST_EXPORT_MS = longPreferencesKey("auto_backup_last_export_ms")
        private val KEY_AUTO_BACKUP_PERMISSION_LOST = booleanPreferencesKey("auto_backup_permission_lost")
        private val KEY_ALCOHOL_TRACKING_START_DATE_ISO = stringPreferencesKey("alcohol_tracking_start_date_iso")
        private val KEY_WORKDAY_CALENDAR_ENABLED = booleanPreferencesKey("workday_calendar_enabled")
        private val KEY_WORKDAY_CALENDAR_IDS = stringSetPreferencesKey("workday_calendar_ids")
        private val KEY_WORKDAY_MATCH_KEYWORDS = stringPreferencesKey("workday_match_keywords")
        private val KEY_WORKDAY_EXCLUDE_KEYWORDS = stringPreferencesKey("workday_exclude_keywords")
        private val KEY_WORKDAY_LAST_SYNC_EPOCH_MS = longPreferencesKey("workday_last_sync_epoch_ms")
        private val KEY_GEMINI_MODEL = stringPreferencesKey("gemini_model")

        private fun priorityKey(category: MetricSourceCategory) =
            stringPreferencesKey("source_priority_${category.name.lowercase()}")

        private fun discoveredKey(category: MetricSourceCategory) =
            stringSetPreferencesKey("discovered_sources_${category.name.lowercase()}")
    }
}
