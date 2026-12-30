package com.baseline.app.data.repository

import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.domain.model.DailyMetricSnapshot

/**
 * Pure Kotlin merge policy for permission-aware overwrites inside a synced date window.
 * For every permission present in [syncedPermissions], fields owned by that permission
 * are overwritten with [incoming]'s value (even when null, so deleting records or switching
 * source priority clears stale cached values). Fields whose permission was NOT synced
 * retain [existing]'s value.
 */
object SnapshotMergePolicy {

    fun mergeForSyncedWindow(
        existing: DailyMetricSnapshot?,
        incoming: DailyMetricSnapshot?,
        syncedPermissions: Set<String>,
        dateIso: String,
        nowEpochMs: Long,
    ): DailyMetricSnapshot? {
        val base = existing ?: DailyMetricSnapshot(dateIso = dateIso, syncedAtEpochMs = nowEpochMs)
        val inc = incoming

        val sleepSynced = HealthConnectManager.PERM_SLEEP in syncedPermissions
        val stepsSynced = HealthConnectManager.PERM_STEPS in syncedPermissions
        val activeCalSynced = HealthConnectManager.PERM_ACTIVE_CALORIES in syncedPermissions
        val exerciseSynced = HealthConnectManager.PERM_EXERCISE in syncedPermissions
        val hrvSynced = HealthConnectManager.PERM_HRV in syncedPermissions
        val rhrSynced = HealthConnectManager.PERM_RESTING_HR in syncedPermissions
        val weightSynced = HealthConnectManager.PERM_WEIGHT in syncedPermissions
        val bodyFatSynced = HealthConnectManager.PERM_BODY_FAT in syncedPermissions
        val leanMassSynced = HealthConnectManager.PERM_LEAN_BODY_MASS in syncedPermissions
        val bpSynced = HealthConnectManager.PERM_BLOOD_PRESSURE in syncedPermissions
        val nutritionSynced = HealthConnectManager.PERM_NUTRITION in syncedPermissions
        val alcoholSynced = HealthConnectManager.READ_ALCOHOL_PERMISSION in syncedPermissions
        val spo2Synced = HealthConnectManager.PERM_SPO2 in syncedPermissions
        val respRateSynced = HealthConnectManager.PERM_RESP_RATE in syncedPermissions

        val useIncomingSleep = sleepSynced || (inc != null && inc.hasSleepData())
        val useIncomingExercise = exerciseSynced || (inc != null && (inc.workoutMinutes != null || inc.workoutCount != null))
        val useIncomingBp = bpSynced || (inc != null && inc.bpSystolicAvg != null)
        val useIncomingNutrition = nutritionSynced || (inc != null && inc.hasNutritionData())

        val merged = DailyMetricSnapshot(
            dateIso = dateIso,
            hrvRmssdMs = if (hrvSynced) inc?.hrvRmssdMs else (inc?.hrvRmssdMs ?: base.hrvRmssdMs),
            restingHrBpm = if (rhrSynced) inc?.restingHrBpm else (inc?.restingHrBpm ?: base.restingHrBpm),
            sleepMinutes = if (useIncomingSleep) inc?.sleepMinutes else base.sleepMinutes,
            sleepStartEpochMs = if (useIncomingSleep) inc?.sleepStartEpochMs else base.sleepStartEpochMs,
            sleepEndEpochMs = if (useIncomingSleep) inc?.sleepEndEpochMs else base.sleepEndEpochMs,
            sleepRemMinutes = if (useIncomingSleep) inc?.sleepRemMinutes else base.sleepRemMinutes,
            sleepDeepMinutes = if (useIncomingSleep) inc?.sleepDeepMinutes else base.sleepDeepMinutes,
            sleepLightMinutes = if (useIncomingSleep) inc?.sleepLightMinutes else base.sleepLightMinutes,
            sleepAwakeMinutes = if (useIncomingSleep) inc?.sleepAwakeMinutes else base.sleepAwakeMinutes,
            sleepEfficiencyPct = if (useIncomingSleep) inc?.sleepEfficiencyPct else base.sleepEfficiencyPct,
            steps = if (stepsSynced) inc?.steps else (inc?.steps ?: base.steps),
            activeHours = if (stepsSynced) inc?.activeHours else (inc?.activeHours ?: base.activeHours),
            longestSedentaryMinutes = if (stepsSynced) {
                inc?.longestSedentaryMinutes
            } else {
                inc?.longestSedentaryMinutes ?: base.longestSedentaryMinutes
            },
            hourlyStepsCsv = if (stepsSynced) {
                inc?.hourlyStepsCsv
            } else {
                inc?.hourlyStepsCsv ?: base.hourlyStepsCsv
            },
            hourlyWorkoutMask = if (stepsSynced || exerciseSynced) {
                inc?.hourlyWorkoutMask
            } else {
                inc?.hourlyWorkoutMask ?: base.hourlyWorkoutMask
            },
            activeCaloriesKcal = if (activeCalSynced) {
                inc?.activeCaloriesKcal
            } else {
                inc?.activeCaloriesKcal ?: base.activeCaloriesKcal
            },
            workoutMinutes = if (useIncomingExercise) inc?.workoutMinutes else base.workoutMinutes,
            workoutCount = if (useIncomingExercise) inc?.workoutCount else base.workoutCount,
            weightKg = if (weightSynced) inc?.weightKg else (inc?.weightKg ?: base.weightKg),
            bodyFatPct = if (bodyFatSynced) inc?.bodyFatPct else (inc?.bodyFatPct ?: base.bodyFatPct),
            leanMassKg = if (leanMassSynced) inc?.leanMassKg else (inc?.leanMassKg ?: base.leanMassKg),
            bpSystolicAvg = if (useIncomingBp) inc?.bpSystolicAvg else base.bpSystolicAvg,
            bpDiastolicAvg = if (useIncomingBp) inc?.bpDiastolicAvg else base.bpDiastolicAvg,
            bpReadingCount = if (useIncomingBp) inc?.bpReadingCount else base.bpReadingCount,
            bpAmSystolicAvg = if (useIncomingBp) inc?.bpAmSystolicAvg else base.bpAmSystolicAvg,
            bpAmDiastolicAvg = if (useIncomingBp) inc?.bpAmDiastolicAvg else base.bpAmDiastolicAvg,
            bpPmSystolicAvg = if (useIncomingBp) inc?.bpPmSystolicAvg else base.bpPmSystolicAvg,
            bpPmDiastolicAvg = if (useIncomingBp) inc?.bpPmDiastolicAvg else base.bpPmDiastolicAvg,
            alcoholDrinks = if (alcoholSynced || nutritionSynced) {
                inc?.alcoholDrinks
            } else {
                inc?.alcoholDrinks ?: base.alcoholDrinks
            },
            nutritionCaloriesKcal = if (useIncomingNutrition) inc?.nutritionCaloriesKcal else base.nutritionCaloriesKcal,
            nutritionProteinGrams = if (useIncomingNutrition) inc?.nutritionProteinGrams else base.nutritionProteinGrams,
            nutritionCarbsGrams = if (useIncomingNutrition) inc?.nutritionCarbsGrams else base.nutritionCarbsGrams,
            nutritionFatGrams = if (useIncomingNutrition) inc?.nutritionFatGrams else base.nutritionFatGrams,
            caffeineMg = if (useIncomingNutrition) inc?.caffeineMg else base.caffeineMg,
            spo2Pct = if (spo2Synced) inc?.spo2Pct else (inc?.spo2Pct ?: base.spo2Pct),
            respiratoryRateBpm = if (respRateSynced) {
                inc?.respiratoryRateBpm
            } else {
                inc?.respiratoryRateBpm ?: base.respiratoryRateBpm
            },
            recoveryScore = base.recoveryScore,
            strainScore = base.strainScore,
            ewmaWeightKg = base.ewmaWeightKg,
            syncedAtEpochMs = nowEpochMs,
        )

        return if (merged.hasAnyRawData()) merged else null
    }

    private fun DailyMetricSnapshot.hasSleepData(): Boolean {
        return sleepMinutes != null ||
            sleepRemMinutes != null ||
            sleepDeepMinutes != null ||
            sleepLightMinutes != null
    }

    private fun DailyMetricSnapshot.hasNutritionData(): Boolean {
        return nutritionCaloriesKcal != null ||
            nutritionProteinGrams != null ||
            nutritionCarbsGrams != null ||
            nutritionFatGrams != null ||
            caffeineMg != null
    }

    fun DailyMetricSnapshot.hasAnyRawData(): Boolean {
        return hrvRmssdMs != null ||
            restingHrBpm != null ||
            sleepMinutes != null ||
            sleepRemMinutes != null ||
            sleepDeepMinutes != null ||
            sleepLightMinutes != null ||
            steps != null ||
            activeHours != null ||
            activeCaloriesKcal != null ||
            workoutMinutes != null ||
            workoutCount != null ||
            weightKg != null ||
            bodyFatPct != null ||
            leanMassKg != null ||
            bpSystolicAvg != null ||
            alcoholDrinks != null ||
            nutritionCaloriesKcal != null ||
            nutritionProteinGrams != null ||
            nutritionCarbsGrams != null ||
            nutritionFatGrams != null ||
            caffeineMg != null ||
            spo2Pct != null ||
            respiratoryRateBpm != null
    }
}
