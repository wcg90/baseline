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

        val merged = DailyMetricSnapshot(
            dateIso = dateIso,
            hrvRmssdMs = if (hrvSynced) inc?.hrvRmssdMs else base.hrvRmssdMs,
            restingHrBpm = if (rhrSynced) inc?.restingHrBpm else base.restingHrBpm,
            sleepMinutes = if (sleepSynced) inc?.sleepMinutes else base.sleepMinutes,
            sleepStartEpochMs = if (sleepSynced) inc?.sleepStartEpochMs else base.sleepStartEpochMs,
            sleepEndEpochMs = if (sleepSynced) inc?.sleepEndEpochMs else base.sleepEndEpochMs,
            sleepRemMinutes = if (sleepSynced) inc?.sleepRemMinutes else base.sleepRemMinutes,
            sleepDeepMinutes = if (sleepSynced) inc?.sleepDeepMinutes else base.sleepDeepMinutes,
            sleepLightMinutes = if (sleepSynced) inc?.sleepLightMinutes else base.sleepLightMinutes,
            sleepAwakeMinutes = if (sleepSynced) inc?.sleepAwakeMinutes else base.sleepAwakeMinutes,
            sleepEfficiencyPct = if (sleepSynced) inc?.sleepEfficiencyPct else base.sleepEfficiencyPct,
            steps = if (stepsSynced) inc?.steps else base.steps,
            activeCaloriesKcal = if (activeCalSynced) inc?.activeCaloriesKcal else base.activeCaloriesKcal,
            workoutMinutes = if (exerciseSynced) inc?.workoutMinutes else base.workoutMinutes,
            workoutCount = if (exerciseSynced) inc?.workoutCount else base.workoutCount,
            weightKg = if (weightSynced) inc?.weightKg else base.weightKg,
            bodyFatPct = if (bodyFatSynced) inc?.bodyFatPct else base.bodyFatPct,
            leanMassKg = if (leanMassSynced) inc?.leanMassKg else base.leanMassKg,
            bpSystolicAvg = if (bpSynced) inc?.bpSystolicAvg else base.bpSystolicAvg,
            bpDiastolicAvg = if (bpSynced) inc?.bpDiastolicAvg else base.bpDiastolicAvg,
            bpReadingCount = if (bpSynced) inc?.bpReadingCount else base.bpReadingCount,
            bpAmSystolicAvg = if (bpSynced) inc?.bpAmSystolicAvg else base.bpAmSystolicAvg,
            bpAmDiastolicAvg = if (bpSynced) inc?.bpAmDiastolicAvg else base.bpAmDiastolicAvg,
            bpPmSystolicAvg = if (bpSynced) inc?.bpPmSystolicAvg else base.bpPmSystolicAvg,
            bpPmDiastolicAvg = if (bpSynced) inc?.bpPmDiastolicAvg else base.bpPmDiastolicAvg,
            alcoholDrinks = if (alcoholSynced || nutritionSynced) inc?.alcoholDrinks else base.alcoholDrinks,
            nutritionCaloriesKcal = if (nutritionSynced) inc?.nutritionCaloriesKcal else base.nutritionCaloriesKcal,
            nutritionProteinGrams = if (nutritionSynced) inc?.nutritionProteinGrams else base.nutritionProteinGrams,
            nutritionCarbsGrams = if (nutritionSynced) inc?.nutritionCarbsGrams else base.nutritionCarbsGrams,
            nutritionFatGrams = if (nutritionSynced) inc?.nutritionFatGrams else base.nutritionFatGrams,
            caffeineMg = if (nutritionSynced) inc?.caffeineMg else base.caffeineMg,
            spo2Pct = if (spo2Synced) inc?.spo2Pct else base.spo2Pct,
            respiratoryRateBpm = if (respRateSynced) inc?.respiratoryRateBpm else base.respiratoryRateBpm,
            recoveryScore = base.recoveryScore,
            strainScore = base.strainScore,
            ewmaWeightKg = base.ewmaWeightKg,
            syncedAtEpochMs = nowEpochMs,
        )

        return if (merged.hasAnyRawData()) merged else null
    }

    fun DailyMetricSnapshot.hasAnyRawData(): Boolean {
        return hrvRmssdMs != null ||
            restingHrBpm != null ||
            sleepMinutes != null ||
            sleepRemMinutes != null ||
            sleepDeepMinutes != null ||
            sleepLightMinutes != null ||
            steps != null ||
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
