package com.baseline.app.domain.scoring

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightTrendSummary
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object WeightEwmaCalculator {
    const val ALPHA = 0.15
    const val ONE_MINUS_ALPHA = 1.0 - ALPHA
    const val RATE_WINDOW_DAYS = 14L
    const val MIN_RATE_SPAN_DAYS = 7L

    /**
     * Computes EWMA weight series from chronological `(date, rawWeightKg)` pairs.
     * Seeds on the first non-null weight, updates as `0.15 * w + 0.85 * prevEwma`,
     * and carries forward the latest EWMA on days without a weigh-in.
     */
    fun computeEwmaSeries(sortedDays: List<Pair<LocalDate, Double?>>): Map<LocalDate, Double> {
        val sorted = sortedDays.sortedBy { it.first }
        val result = LinkedHashMap<LocalDate, Double>(sorted.size)
        var currentEwma: Double? = null
        for ((date, rawWeight) in sorted) {
            if (rawWeight != null && rawWeight.isFinite() && rawWeight > 0.0) {
                currentEwma = if (currentEwma == null) {
                    rawWeight
                } else {
                    ALPHA * rawWeight + ONE_MINUS_ALPHA * currentEwma
                }
            }
            if (currentEwma != null) {
                result[date] = currentEwma
            }
        }
        return result
    }

    /**
     * Computes weekly rate of change (`kg/week`) across the 14-day window ending at [referenceDate],
     * using EWMA values. Returns null when fewer than [MIN_RATE_SPAN_DAYS] days separate the
     * earliest and latest EWMA points inside the window.
     */
    fun computeWeeklyRateKg(
        ewmaSeries: Map<LocalDate, Double>,
        referenceDate: LocalDate? = ewmaSeries.keys.maxOrNull(),
    ): Double? {
        if (referenceDate == null || ewmaSeries.size < 2) return null
        val windowStart = referenceDate.minusDays(RATE_WINDOW_DAYS)
        val inWindow = ewmaSeries.entries
            .filter { !it.key.isBefore(windowStart) && !it.key.isAfter(referenceDate) }
            .sortedBy { it.key }
        if (inWindow.size < 2) return null
        val start = inWindow.first()
        val end = inWindow.last()
        val spanDays = ChronoUnit.DAYS.between(start.key, end.key)
        if (spanDays < MIN_RATE_SPAN_DAYS) return null
        return (end.value - start.value) / (spanDays.toDouble() / 7.0)
    }

    fun summarize(
        daysSortedAsc: List<DailyMetricSnapshot>,
        referenceDate: LocalDate? = daysSortedAsc.lastOrNull()?.date,
    ): WeightTrendSummary {
        val ewmaSeries = computeEwmaSeries(daysSortedAsc.map { it.date to it.weightKg })
        val eligible = if (referenceDate != null) {
            daysSortedAsc.filter { !it.date.isAfter(referenceDate) }
        } else {
            daysSortedAsc
        }
        val latestRawKg = eligible.lastOrNull { it.weightKg != null }?.weightKg
        val latestEwmaKg = if (referenceDate != null) {
            ewmaSeries.entries.lastOrNull { !it.key.isAfter(referenceDate) }?.value
        } else {
            ewmaSeries.values.lastOrNull()
        }
        val weeklyRateKg = computeWeeklyRateKg(ewmaSeries, referenceDate)
        val weeklyRateLbs = weeklyRateKg?.let { UnitConverter.kgToLbs(it) }
        val latestBodyFatPct = eligible.lastOrNull { it.bodyFatPct != null }?.bodyFatPct
        val latestLeanMassKg = eligible.lastOrNull { it.leanMassKg != null }?.leanMassKg
        return WeightTrendSummary(
            latestRawKg = latestRawKg,
            latestEwmaKg = latestEwmaKg,
            weeklyRateKg = weeklyRateKg,
            weeklyRateLbs = weeklyRateLbs,
            latestBodyFatPct = latestBodyFatPct,
            latestLeanMassKg = latestLeanMassKg,
        )
    }
}
