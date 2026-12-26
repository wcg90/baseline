package com.baseline.app.widget

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

enum class WidgetRecoveryBucket {
    OPTIMAL,
    MODERATE,
    LOW,
    UNKNOWN,
}

object BaselineWidgetState {
    val KEY_DATE_LABEL = stringPreferencesKey("widget_date_label")
    val KEY_HAS_RECOVERY = booleanPreferencesKey("widget_has_recovery")
    val KEY_RECOVERY_PCT = intPreferencesKey("widget_recovery_pct")
    val KEY_WEIGHT_DISPLAY = stringPreferencesKey("widget_weight_display")
    val KEY_WEEKLY_DELTA_DISPLAY = stringPreferencesKey("widget_weekly_delta_display")
    val KEY_SLEEP_DISPLAY = stringPreferencesKey("widget_sleep_display")
    val KEY_STRAIN_DISPLAY = stringPreferencesKey("widget_strain_display")
    val KEY_STRAIN_TARGET_DISPLAY = stringPreferencesKey("widget_strain_target_display")
    val KEY_STEPS_DISPLAY = stringPreferencesKey("widget_steps_display")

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
