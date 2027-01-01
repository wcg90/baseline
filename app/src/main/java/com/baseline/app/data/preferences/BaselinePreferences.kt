package com.baseline.app.data.preferences

import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.SleepDebtCalculator

enum class MetricSourceCategory(val label: String) {
    SLEEP("Sleep"),
    WORKOUTS("Workouts"),
    HRV("HRV"),
    RESTING_HR("Resting HR"),
    WEIGHT_BODY_COMP("Weight & Body Comp"),
    BLOOD_PRESSURE("Blood Pressure"),
    STEPS("Steps"),
    SPO2("SpO2"),
    RESPIRATORY_RATE("Resp Rate"),
    NUTRITION("Nutrition"),
    ALCOHOL("Alcohol"),
}

enum class ExternalSource(val label: String, val fileHint: String) {
    VALENCE("Valence", "valence_backup.json"),
    REGIMEN("Regimen", "Regimen auto-backup JSON"),
}

enum class GeminiModelOption(
    val modelId: String,
    val label: String,
    val shortLabel: String,
    val subtitle: String,
    val thinkingLevel: String,
) {
    FLASH_LITE_3_5(
        modelId = "gemini-3.5-flash-lite",
        label = "Gemini 3.5 Flash-Lite",
        shortLabel = "3.5 Flash-Lite",
        subtitle = "Fastest · Free tier & lowest cost",
        thinkingLevel = "minimal",
    ),
    HELIUM(
        modelId = "gemini-helium",
        label = "Gemini Helium",
        shortLabel = "Helium",
        subtitle = "Balanced · Smarter synthesis (Recommended for paid)",
        thinkingLevel = "low",
    ),
    NEON_4(
        modelId = "gemini-4-neon",
        label = "Gemini 4 Neon",
        shortLabel = "4 Neon",
        subtitle = "Frontier intelligence · Paid tier only",
        thinkingLevel = "low",
    ),
    CARBON_4(
        modelId = "gemini-4-carbon",
        label = "Gemini 4 Carbon",
        shortLabel = "4 Carbon",
        subtitle = "Deepest reasoning · Paid tier only",
        thinkingLevel = "low",
    ),
    ;

    companion object {
        fun fromModelId(id: String?): GeminiModelOption? =
            entries.firstOrNull { it.modelId == id }

        fun badgeLabel(modelId: String): String =
            fromModelId(modelId)?.shortLabel ?: "Gemini"
    }
}

data class BaselinePreferences(
    /** Empty string or absent key means Auto / Aggregate. */
    val sourcePriorities: Map<MetricSourceCategory, String> = emptyMap(),
    /** Package names discovered per category during Health Connect syncs. */
    val discoveredSources: Map<MetricSourceCategory, Set<String>> = emptyMap(),
    val sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
    val dayCutoffHour: Int = LogicalClock.DEFAULT_CUTOFF_HOUR,
    val activeHourStepThreshold: Int = MovementRhythmHelper.DEFAULT_ACTIVE_HOUR_STEPS,
    val weightUnit: WeightUnit = WeightUnit.LBS,
    val backfillDays: Int = DEFAULT_BACKFILL_DAYS,
    val initialBackfillCompleted: Boolean = false,
    val lastSyncEpochMs: Long? = null,
    val morningBriefEnabled: Boolean = true,
    val morningBriefWindowStartHour: Int = 7,
    val morningBriefWindowEndHour: Int = 11,
    val lastBriefSentDateIso: String? = null,
    val weeklyRecapEnabled: Boolean = false,
    val lastWeeklyRecapWeekIso: String? = null,
    val healthAlertsEnabled: Boolean = true,
    val lastHealthAlertKey: String? = null,
    val autoBackupUri: String? = null,
    val autoBackupDisplayName: String? = null,
    val autoBackupLastExportMs: Long? = null,
    val autoBackupPermissionLost: Boolean = false,
    val valenceBackupUri: String? = null,
    val valenceDisplayName: String? = null,
    val valenceLastImportedExportMs: Long? = null,
    val valencePermissionLost: Boolean = false,
    val regimenBackupUri: String? = null,
    val regimenDisplayName: String? = null,
    val regimenLastImportedExportMs: Long? = null,
    val regimenPermissionLost: Boolean = false,
    val alcoholTrackingStartDateIso: String? = null,
    val workdayCalendarEnabled: Boolean = false,
    val workdayCalendarIds: Set<String> = emptySet(),
    val workdayMatchKeywords: String = DEFAULT_WORKDAY_MATCH_KEYWORDS,
    val workdayExcludeKeywords: String = DEFAULT_WORKDAY_EXCLUDE_KEYWORDS,
    val workdayLastSyncEpochMs: Long? = null,
    val geminiModel: GeminiModelOption = GeminiModelOption.FLASH_LITE_3_5,
) {
    fun uriFor(source: ExternalSource): String? = when (source) {
        ExternalSource.VALENCE -> valenceBackupUri
        ExternalSource.REGIMEN -> regimenBackupUri
    }

    fun isLinked(source: ExternalSource): Boolean = !uriFor(source).isNullOrBlank()

    fun displayNameFor(source: ExternalSource): String? = when (source) {
        ExternalSource.VALENCE -> valenceDisplayName
        ExternalSource.REGIMEN -> regimenDisplayName
    }

    fun lastImportedFor(source: ExternalSource): Long? = when (source) {
        ExternalSource.VALENCE -> valenceLastImportedExportMs
        ExternalSource.REGIMEN -> regimenLastImportedExportMs
    }

    fun permissionLostFor(source: ExternalSource): Boolean = when (source) {
        ExternalSource.VALENCE -> valencePermissionLost
        ExternalSource.REGIMEN -> regimenPermissionLost
    }

    fun isAutoBackupLinked(): Boolean = !autoBackupUri.isNullOrBlank()

    fun preferredPackageFor(category: MetricSourceCategory): String? {
        return sourcePriorities[category]?.takeIf { it.isNotBlank() }
    }

    companion object {
        const val DEFAULT_BACKFILL_DAYS = 90
        val SUPPORTED_BACKFILL_DAYS = listOf(90, 180, 365)
        const val DEFAULT_WORKDAY_MATCH_KEYWORDS = "Work"
        const val DEFAULT_WORKDAY_EXCLUDE_KEYWORDS = "Time Off, PTO, Vacation, OOO, Out of Office, Holiday, Sick"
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
            packageName == "com.drinktracker.app" || packageName == "com.wcg90.drinktracker" -> "Drink Tracker"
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
