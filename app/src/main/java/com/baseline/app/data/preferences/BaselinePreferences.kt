package com.baseline.app.data.preferences

import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.scoring.SleepDebtCalculator

enum class MetricSourceCategory(val label: String) {
    SLEEP("Sleep"),
    HRV("HRV"),
    RESTING_HR("Resting HR"),
    WEIGHT_BODY_COMP("Weight & Body Comp"),
    BLOOD_PRESSURE("Blood Pressure"),
    STEPS("Steps"),
}

data class BaselinePreferences(
    /** Empty string or absent key means Auto / Aggregate. */
    val sourcePriorities: Map<MetricSourceCategory, String> = emptyMap(),
    /** Package names discovered per category during Health Connect syncs. */
    val discoveredSources: Map<MetricSourceCategory, Set<String>> = emptyMap(),
    val sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
    val dayCutoffHour: Int = LogicalClock.DEFAULT_CUTOFF_HOUR,
    val initialBackfillCompleted: Boolean = false,
    val lastSyncEpochMs: Long? = null,
    val morningBriefEnabled: Boolean = true,
    val morningBriefWindowStartHour: Int = 7,
    val morningBriefWindowEndHour: Int = 11,
    val lastBriefSentDateIso: String? = null,
) {
    fun preferredPackageFor(category: MetricSourceCategory): String? {
        return sourcePriorities[category]?.takeIf { it.isNotBlank() }
    }
}

object KnownHealthSources {
    fun friendlyName(packageName: String): String {
        if (packageName.isBlank()) return "Auto / Aggregate"
        return when {
            packageName == "com.withings.wiscale2" -> "Withings"
            packageName == "com.fitbit.FitbitMobile" -> "Fitbit"
            packageName == "com.google.android.apps.fitness" -> "Google Fit"
            packageName == "com.google.android.apps.healthdata" -> "Health Connect"
            packageName == "com.sec.android.app.shealth" -> "Samsung Health"
            packageName == "com.garmin.android.apps.connectmobile" -> "Garmin Connect"
            packageName == "com.ouraring.oura" -> "Oura"
            packageName == "com.whoop.android" -> "WHOOP"
            packageName == "com.drinktracker.app" -> "Drink Tracker"
            packageName == "com.myfitnesspal.android" -> "MyFitnessPal"
            packageName == "com.cronometer.android.gold" -> "Cronometer"
            packageName.contains("withings", ignoreCase = true) -> "Withings"
            packageName.contains("fitbit", ignoreCase = true) -> "Fitbit"
            packageName.contains("garmin", ignoreCase = true) -> "Garmin"
            packageName.contains("oura", ignoreCase = true) -> "Oura"
            packageName.contains("whoop", ignoreCase = true) -> "WHOOP"
            else -> packageName.substringAfterLast('.').replaceFirstChar { it.uppercaseChar() }
        }
    }
}
