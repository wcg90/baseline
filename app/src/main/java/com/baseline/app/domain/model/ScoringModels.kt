package com.baseline.app.domain.model

import java.time.LocalDate

data class DailyMetricSnapshot(
    val dateIso: String,
    val hrvRmssdMs: Double? = null,
    val restingHrBpm: Double? = null,
    val sleepMinutes: Int? = null,
    val sleepStartEpochMs: Long? = null,
    val sleepEndEpochMs: Long? = null,
    val steps: Long? = null,
    val activeHours: Int? = null,
    val longestSedentaryMinutes: Int? = null,
    val hourlyStepsCsv: String? = null,
    val hourlyWorkoutMask: Int? = null,
    val activeCaloriesKcal: Double? = null,
    val workoutMinutes: Int? = null,
    val workoutCount: Int? = null,
    val weightKg: Double? = null,
    val bodyFatPct: Double? = null,
    val leanMassKg: Double? = null,
    val bpSystolicAvg: Double? = null,
    val bpDiastolicAvg: Double? = null,
    val bpReadingCount: Int? = null,
    val bpAmSystolicAvg: Double? = null,
    val bpAmDiastolicAvg: Double? = null,
    val bpPmSystolicAvg: Double? = null,
    val bpPmDiastolicAvg: Double? = null,
    val alcoholDrinks: Double? = null,
    val nutritionCaloriesKcal: Double? = null,
    val sleepRemMinutes: Int? = null,
    val sleepDeepMinutes: Int? = null,
    val sleepLightMinutes: Int? = null,
    val sleepAwakeMinutes: Int? = null,
    val sleepEfficiencyPct: Double? = null,
    val nutritionProteinGrams: Double? = null,
    val nutritionCarbsGrams: Double? = null,
    val nutritionFatGrams: Double? = null,
    val caffeineMg: Double? = null,
    val spo2Pct: Double? = null,
    val respiratoryRateBpm: Double? = null,
    val recoveryScore: Double? = null,
    val strainScore: Double? = null,
    val ewmaWeightKg: Double? = null,
    val syncedAtEpochMs: Long = 0L,
) {
    val date: LocalDate
        get() = LocalDate.parse(dateIso)
}

enum class WeightUnit(val label: String) {
    LBS("lbs"),
    KG("kg"),
}

enum class StrainTargetZone(val label: String) {
    RECOVERY("Recover"),
    MODERATE("Steady"),
    HIGH("Push"),
}

data class StrainTargetBand(
    val min: Int,
    val max: Int,
    val zone: StrainTargetZone,
    val label: String,
)

data class RollingBaseline(
    val mean: Double,
    val stdDev: Double,
    val sampleCount: Int,
    val percentile90: Double? = null,
)

enum class HealthFlagLevel {
    NORMAL,
    WATCH,
    ALERT,
    INSUFFICIENT_DATA,
}

enum class HealthMonitorKind(val label: String) {
    HRV("HRV"),
    RHR("RHR"),
    SLEEP("Sleep"),
    BLOOD_PRESSURE("BP"),
    WEIGHT("Weight"),
    SPO2("SpO2"),
    RESPIRATORY_RATE("Resp Rate"),
}

data class HealthMonitorItem(
    val kind: HealthMonitorKind,
    val flag: HealthFlagLevel,
    val zScore: Double?,
    val currentValueDisplay: String?,
    val deltaDisplay: String?,
)

data class SleepDebtSummary(
    val debtMinutes7d: Int,
    val avgSleepMinutes7d: Int?,
    val targetMinutes: Int,
    val validDaysCount: Int,
    val bedtimeStdDevMinutes: Double?,
    val wakeTimeStdDevMinutes: Double?,
    val consistencyScore: Int?,
)

data class WeightTrendSummary(
    val latestRawKg: Double?,
    val latestEwmaKg: Double?,
    val weeklyRateKg: Double?,
    val weeklyRateLbs: Double?,
    val latestBodyFatPct: Double?,
    val latestLeanMassKg: Double?,
)

enum class AhaBloodPressureZone(val label: String) {
    NORMAL("Normal"),
    ELEVATED("Elevated"),
    STAGE_1("Stage 1"),
    STAGE_2("Stage 2"),
    CRISIS("Crisis"),
}

data class BloodPressureSummary(
    val avg7dSystolic: Double?,
    val avg7dDiastolic: Double?,
    val readings7d: Int,
    val avg30dSystolic: Double?,
    val avg30dDiastolic: Double?,
    val readings30d: Int,
    val zone: AhaBloodPressureZone?,
)

data class DailyComputedScores(
    val recoveryScore: Double?,
    val strainScore: Double?,
    val ewmaWeightKg: Double?,
)
