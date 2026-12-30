package com.baseline.app.domain.model

import java.time.LocalDate

enum class TrendSection {
    WEIGHT,
    RECOVERY,
    SLEEP,
    STRAIN,
    BLOOD_PRESSURE,
    COMPARE,
}

sealed interface TodayDetailSheet {
    data object Recovery : TodayDetailSheet
    data object Strain : TodayDetailSheet
    data object Sleep : TodayDetailSheet
    data class HealthMonitor(val kind: HealthMonitorKind) : TodayDetailSheet
    data object Weight : TodayDetailSheet
    data object BloodPressure : TodayDetailSheet
    data object Activity : TodayDetailSheet
    data object Nutrition : TodayDetailSheet
}

data class RecoveryContributor(
    val label: String,
    val nominalWeightPct: Int,
    val effectiveWeightPct: Int?,
    val todayDisplay: String,
    val baselineDisplay: String?,
    val zScore: Double?,
    val sampleCount: Int,
    val plainSummary: String,
)

data class RecoveryDetail(
    val score: Double? = null,
    val warmupDaysRemaining: Int = 7,
    val baselineDaysCollected: Int = 0,
    val sleepQualityZ: Double? = null,
    val takeaway: String = "",
    val contributors: List<RecoveryContributor> = emptyList(),
    val recent7Days: List<DailyMetricSnapshot> = emptyList(),
)

data class StrainContributor(
    val label: String,
    val nominalWeightPct: Int,
    val effectiveWeightPct: Int?,
    val todayDisplay: String,
    val p90Display: String?,
    val avg60dDisplay: String?,
    val componentScore: Double?,
    val plainSummary: String,
)

data class StrainDetail(
    val score: Double? = null,
    val strainTarget: StrainTargetBand? = null,
    val warmupDaysRemaining: Int = 7,
    val baselineDaysCollected: Int = 0,
    val takeaway: String = "",
    val contributors: List<StrainContributor> = emptyList(),
    val recent7Days: List<DailyMetricSnapshot> = emptyList(),
)

data class SleepDetail(
    val today: DailyMetricSnapshot? = null,
    val summary: SleepDebtSummary? = null,
    val takeaway: String = "",
    val recent7Nights: List<DailyMetricSnapshot> = emptyList(),
)

data class HealthMonitorDetail(
    val item: HealthMonitorItem,
    val takeaway: String = "",
    val baselineMeanDisplay: String? = null,
    val baselineStdDevDisplay: String? = null,
    val sampleCount: Int = 0,
    val recent7Days: List<Pair<LocalDate, String>> = emptyList(),
)

data class WeightDetail(
    val summary: WeightTrendSummary? = null,
    val rawMinusEwmaKg: Double? = null,
    val takeaway: String = "",
    val recentWeighIns: List<DailyMetricSnapshot> = emptyList(),
)

data class BloodPressureDetail(
    val today: DailyMetricSnapshot? = null,
    val summary: BloodPressureSummary? = null,
    val takeaway: String = "",
    val amAvg7d: Pair<Double, Double>? = null,
    val pmAvg7d: Pair<Double, Double>? = null,
    val amAvg30d: Pair<Double, Double>? = null,
    val pmAvg30d: Pair<Double, Double>? = null,
    val recentReadings: List<DailyMetricSnapshot> = emptyList(),
)

data class ActivityDetail(
    val today: DailyMetricSnapshot? = null,
    val takeaway: String = "",
    val avg7dSteps: Long? = null,
    val p90Steps60d: Long? = null,
    val avg7dWorkoutMinutes: Int? = null,
    val p90WorkoutMinutes60d: Int? = null,
    val avg7dActiveCaloriesKcal: Double? = null,
    val p90ActiveCalories60d: Double? = null,
    val activeHoursToday: Int? = null,
    val avg7dActiveHours: Double? = null,
    val avg60dActiveHours: Double? = null,
    val longestSedentaryMinutesToday: Int? = null,
    val avg7dLongestSedentaryMinutes: Int? = null,
    val hourlyStepsToday: IntArray? = null,
    val hourlyWorkoutMaskToday: Int = 0,
    val activeHourStepThreshold: Int = 250,
    val nutritionCaloriesToday: Double? = null,
    val alcoholDrinksToday: Double? = null,
    val recent7Days: List<DailyMetricSnapshot> = emptyList(),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ActivityDetail) return false
        return today == other.today &&
            takeaway == other.takeaway &&
            avg7dSteps == other.avg7dSteps &&
            p90Steps60d == other.p90Steps60d &&
            avg7dWorkoutMinutes == other.avg7dWorkoutMinutes &&
            p90WorkoutMinutes60d == other.p90WorkoutMinutes60d &&
            avg7dActiveCaloriesKcal == other.avg7dActiveCaloriesKcal &&
            p90ActiveCalories60d == other.p90ActiveCalories60d &&
            activeHoursToday == other.activeHoursToday &&
            avg7dActiveHours == other.avg7dActiveHours &&
            avg60dActiveHours == other.avg60dActiveHours &&
            longestSedentaryMinutesToday == other.longestSedentaryMinutesToday &&
            avg7dLongestSedentaryMinutes == other.avg7dLongestSedentaryMinutes &&
            (hourlyStepsToday?.contentEquals(other.hourlyStepsToday) ?: (other.hourlyStepsToday == null)) &&
            hourlyWorkoutMaskToday == other.hourlyWorkoutMaskToday &&
            activeHourStepThreshold == other.activeHourStepThreshold &&
            nutritionCaloriesToday == other.nutritionCaloriesToday &&
            alcoholDrinksToday == other.alcoholDrinksToday &&
            recent7Days == other.recent7Days
    }

    override fun hashCode(): Int {
        var result = today?.hashCode() ?: 0
        result = 31 * result + takeaway.hashCode()
        result = 31 * result + (activeHoursToday ?: 0)
        result = 31 * result + (longestSedentaryMinutesToday ?: 0)
        result = 31 * result + (hourlyStepsToday?.contentHashCode() ?: 0)
        result = 31 * result + hourlyWorkoutMaskToday
        result = 31 * result + activeHourStepThreshold
        result = 31 * result + recent7Days.hashCode()
        return result
    }
}

data class NutritionDetail(
    val today: DailyMetricSnapshot? = null,
    val takeaway: String = "",
    val avg7dCalories: Double? = null,
    val avg7dProtein: Double? = null,
    val avg7dCarbs: Double? = null,
    val avg7dFat: Double? = null,
    val avg7dCaffeine: Double? = null,
    val recent7Days: List<DailyMetricSnapshot> = emptyList(),
)

data class TodayDetailBundle(
    val recovery: RecoveryDetail = RecoveryDetail(),
    val strain: StrainDetail = StrainDetail(),
    val sleep: SleepDetail = SleepDetail(),
    val healthMonitorByKind: Map<HealthMonitorKind, HealthMonitorDetail> = emptyMap(),
    val weight: WeightDetail = WeightDetail(),
    val bloodPressure: BloodPressureDetail = BloodPressureDetail(),
    val activity: ActivityDetail = ActivityDetail(),
    val nutrition: NutritionDetail = NutritionDetail(),
)
