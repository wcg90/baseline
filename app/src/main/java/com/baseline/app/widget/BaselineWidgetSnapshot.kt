package com.baseline.app.widget

import kotlinx.serialization.Serializable

@Serializable
data class WidgetMonitorItem(
    val label: String,
    val value: String,
    val delta: String,
    val flagCode: String,
)

@Serializable
data class WidgetDayTrend(
    val dayLabel: String,
    val isToday: Boolean,
    val recoveryPct: Int? = null,
    val sleepMinutes: Int? = null,
    val steps: Long? = null,
    val strainScore: Int? = null,
)

@Serializable
data class BaselineWidgetSnapshot(
    val dateLabel: String = "Today",
    val shortDateLabel: String = "Today",
    val syncedTimeLabel: String = "",
    val hasRecovery: Boolean = false,
    val recoveryPct: Int = 0,
    val warmupDaysRemaining: Int = 0,
    val hrvDisplay: String = "—",
    val rhrDisplay: String = "—",
    val hasStrain: Boolean = false,
    val strainScore: Int = 0,
    val strainDisplay: String = "—",
    val strainTargetDisplay: String = "",
    val strainTargetShort: String = "",
    val activeCaloriesDisplay: String = "—",
    val sleepDisplay: String = "—",
    val sleepWindowDisplay: String = "",
    val sleepDebtDisplay: String = "—",
    val sleepDebtSeverity: Int = 0, // 0=unknown, 1=optimal, 2=moderate, 3=high
    val sleepConsistencyDisplay: String = "",
    val sleepAvg7dDisplay: String = "—",
    val sleepEfficiencyDisplay: String = "",
    val sleepRemMinutes: Int = 0,
    val sleepDeepMinutes: Int = 0,
    val sleepLightMinutes: Int = 0,
    val sleepAwakeMinutes: Int = 0,
    val stepsDisplay: String = "—",
    val activeHoursDisplay: String = "",
    val workoutSummaryDisplay: String = "0 workouts",
    val workouts7dSummary: String = "0 workouts",
    val avg7dStepsDisplay: String = "—",
    val avg7dRecoveryDisplay: String = "—",
    val weightDisplay: String = "—",
    val weeklyDeltaDisplay: String = "EWMA trend",
    val weightSubDisplay: String = "No weigh-ins",
    val bodyCompDisplay: String = "",
    val bp7dDisplay: String = "—",
    val bp30dDisplay: String = "—",
    val bpZoneLabel: String = "",
    val bpZoneCode: String = "",
    val bpReadings7dLabel: String = "0 readings",
    val bpAmPmDisplay: String = "",
    val hasRespiratoryVitals: Boolean = false,
    val spo2Display: String = "—",
    val respRateDisplay: String = "—",
    val showNutrition: Boolean = false,
    val nutritionCalDisplay: String = "—",
    val nutritionMacrosDisplay: String = "",
    val caffeineDisplay: String = "—",
    val healthMonitor: List<WidgetMonitorItem> = emptyList(),
    val sevenDayTrend: List<WidgetDayTrend> = emptyList(),
)

enum class WidgetLayoutMode {
    COMPACT_2X1,
    STANDARD_2X2,
    WIDE_3X2,
    WIDE_4X2,
    NARROW_TALL,
    DASHBOARD,
}

data class WidgetLayoutPlan(
    val mode: WidgetLayoutMode,
    val narrowBoxCount: Int = 0,
    val showSyncedTime: Boolean = false,
    val showBodyAndBpRow: Boolean = false,
    val showHealthMonitorStrip: Boolean = false,
    val maxMonitorPills: Int = 0,
    val showSleepDetailsCard: Boolean = false,
    val showVitalsAndNutritionRow: Boolean = false,
    val showSevenDayRecoveryCard: Boolean = false,
    val showSevenDayActivityCard: Boolean = false,
)

fun resolveWidgetLayout(widthDp: Float, heightDp: Float): WidgetLayoutPlan {
    return when {
        heightDp < 100f -> WidgetLayoutPlan(mode = WidgetLayoutMode.COMPACT_2X1)
        widthDp < 240f && heightDp < 195f -> {
            val mode = if (widthDp >= 200f) WidgetLayoutMode.WIDE_3X2 else WidgetLayoutMode.STANDARD_2X2
            WidgetLayoutPlan(mode = mode)
        }
        widthDp < 240f && heightDp >= 195f -> {
            val boxes = when {
                heightDp >= 475f -> 6
                heightDp >= 385f -> 5
                heightDp >= 295f -> 4
                else -> 3
            }
            WidgetLayoutPlan(
                mode = WidgetLayoutMode.NARROW_TALL,
                narrowBoxCount = boxes,
            )
        }
        widthDp >= 240f && heightDp < 195f -> {
            val mode = if (widthDp >= 270f) WidgetLayoutMode.WIDE_4X2 else WidgetLayoutMode.WIDE_3X2
            WidgetLayoutPlan(mode = mode)
        }
        else -> WidgetLayoutPlan(
            mode = WidgetLayoutMode.DASHBOARD,
            showSyncedTime = widthDp >= 300f,
            showBodyAndBpRow = heightDp >= 245f,
            showHealthMonitorStrip = heightDp >= 295f,
            maxMonitorPills = if (widthDp >= 320f) 5 else 4,
            showSleepDetailsCard = heightDp >= 395f,
            showVitalsAndNutritionRow = heightDp >= 485f,
            showSevenDayRecoveryCard = heightDp >= 570f,
            showSevenDayActivityCard = heightDp >= 655f,
        )
    }
}
