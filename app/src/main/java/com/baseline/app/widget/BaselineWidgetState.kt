package com.baseline.app.widget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class WidgetRecoveryBucket {
    OPTIMAL,
    MODERATE,
    LOW,
    UNKNOWN,
}

object BaselineWidgetState {
    val KEY_SNAPSHOT_JSON = stringPreferencesKey("widget_snapshot_json")

    // Legacy keys retained for seamless fallback reading before the first refresh after update.
    val KEY_DATE_LABEL = stringPreferencesKey("widget_date_label")
    val KEY_HAS_RECOVERY = booleanPreferencesKey("widget_has_recovery")
    val KEY_RECOVERY_PCT = intPreferencesKey("widget_recovery_pct")
    val KEY_WEIGHT_DISPLAY = stringPreferencesKey("widget_weight_display")
    val KEY_WEEKLY_DELTA_DISPLAY = stringPreferencesKey("widget_weekly_delta_display")
    val KEY_SLEEP_DISPLAY = stringPreferencesKey("widget_sleep_display")
    val KEY_STRAIN_DISPLAY = stringPreferencesKey("widget_strain_display")
    val KEY_STRAIN_TARGET_DISPLAY = stringPreferencesKey("widget_strain_target_display")
    val KEY_STEPS_DISPLAY = stringPreferencesKey("widget_steps_display")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSnapshot(snapshot: BaselineWidgetSnapshot): String = json.encodeToString(snapshot)

    fun decodeSnapshotJson(raw: String?): BaselineWidgetSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<BaselineWidgetSnapshot>(raw) }.getOrNull()
    }

    fun decodeSnapshot(prefs: Preferences): BaselineWidgetSnapshot {
        decodeSnapshotJson(prefs[KEY_SNAPSHOT_JSON])?.let { return it }

        val dateLabel = prefs[KEY_DATE_LABEL] ?: "Today"
        val strainDisplay = prefs[KEY_STRAIN_DISPLAY] ?: "—"
        val parsedStrain = strainDisplay.toIntOrNull()
        val targetDisplay = prefs[KEY_STRAIN_TARGET_DISPLAY].orEmpty()
        return BaselineWidgetSnapshot(
            dateLabel = dateLabel,
            shortDateLabel = dateLabel,
            hasRecovery = prefs[KEY_HAS_RECOVERY] ?: false,
            recoveryPct = prefs[KEY_RECOVERY_PCT] ?: 0,
            weightDisplay = prefs[KEY_WEIGHT_DISPLAY] ?: "—",
            weeklyDeltaDisplay = prefs[KEY_WEEKLY_DELTA_DISPLAY] ?: "EWMA trend",
            sleepDisplay = prefs[KEY_SLEEP_DISPLAY] ?: "—",
            hasStrain = parsedStrain != null,
            strainScore = parsedStrain ?: 0,
            strainDisplay = strainDisplay,
            strainTargetDisplay = targetDisplay,
            strainTargetShort = targetDisplay.removePrefix("Target ").trim(),
            stepsDisplay = prefs[KEY_STEPS_DISPLAY] ?: "—",
        )
    }

    fun recoveryBucket(hasRecovery: Boolean, recoveryPct: Int): WidgetRecoveryBucket {
        if (!hasRecovery) return WidgetRecoveryBucket.UNKNOWN
        return when {
            recoveryPct >= 67 -> WidgetRecoveryBucket.OPTIMAL
            recoveryPct >= 34 -> WidgetRecoveryBucket.MODERATE
            else -> WidgetRecoveryBucket.LOW
        }
    }

    fun recoveryStatusLabel(bucket: WidgetRecoveryBucket): String = when (bucket) {
        WidgetRecoveryBucket.OPTIMAL -> "Primed"
        WidgetRecoveryBucket.MODERATE -> "Moderate"
        WidgetRecoveryBucket.LOW -> "Recover"
        WidgetRecoveryBucket.UNKNOWN -> "Warming up"
    }
}
