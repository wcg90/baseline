package com.baseline.app.domain.scoring

import com.baseline.app.domain.model.DailyMetricSnapshot
import java.time.LocalDate

/**
 * Policy for distinguishing untracked alcohol days (`null`) from tracked 0-drink days (`0.0`).
 *
 * Health Connect's `AlcoholConsumptionRecord` (and the nutrition keyword fallback) only write
 * records on days when drinks > 0. Days without a record are treated as `0.0` only on or after
 * the resolved tracking start date (explicitly configured or earliest logged alcohol date) and
 * only when the day actually contains tracked health data rather than an empty gap placeholder.
 */
object AlcoholTrackingPolicy {

    fun resolveStartDate(
        allDays: List<DailyMetricSnapshot>,
        configuredStartDateIso: String?,
    ): LocalDate? {
        configuredStartDateIso
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { raw -> runCatching { LocalDate.parse(raw) }.getOrNull() }
            ?.let { return it }

        return allDays
            .asSequence()
            .filter { it.alcoholDrinks != null }
            .minOfOrNull { it.date }
    }

    fun effectiveAlcoholDrinks(
        day: DailyMetricSnapshot,
        effectiveStartDate: LocalDate?,
    ): Double? {
        day.alcoholDrinks?.let { return it }
        if (effectiveStartDate == null || day.date.isBefore(effectiveStartDate)) return null
        return if (day.hasAnyTrackedSignal()) 0.0 else null
    }

    private fun DailyMetricSnapshot.hasAnyTrackedSignal(): Boolean {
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
            bpDiastolicAvg != null ||
            nutritionCaloriesKcal != null ||
            nutritionProteinGrams != null ||
            nutritionCarbsGrams != null ||
            nutritionFatGrams != null ||
            caffeineMg != null ||
            spo2Pct != null ||
            respiratoryRateBpm != null ||
            recoveryScore != null ||
            strainScore != null
    }
}
