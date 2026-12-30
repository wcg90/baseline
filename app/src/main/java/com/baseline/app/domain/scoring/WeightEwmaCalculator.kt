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
    const val MAX_GAP_DAYS = 30L

    /**
     * Computes EWMA weight series from chronological `(date, rawWeightKg)` pairs.
     * Seeds on the first non-null weight, re-seeds after a gap longer than [MAX_GAP_DAYS],
     * updates as `0.15 * w + 0.85 * prevEwma`, and carries forward the latest EWMA on days
     * without a weigh-in for up to [MAX_GAP_DAYS] days.
     */
    fun computeEwmaSeries(sortedDays: List<Pair<LocalDate, Double?>>): Map<LocalDate, Double> {
        val sorted = sortedDays.sortedBy { it.first }
        val result = LinkedHashMap<LocalDate, Double>(sorted.size)
        var currentEwma: Double? = null
        var lastWeighInDate: LocalDate? = null
        for ((date, rawWeight) in sorted) {
            if (rawWeight != null && rawWeight.isFinite() && rawWeight > 0.0) {
                val shouldReseed = currentEwma == null ||
                    lastWeighInDate == null ||
                    ChronoUnit.DAYS.between(lastWeighInDate, date) > MAX_GAP_DAYS
                currentEwma = if (shouldReseed) {
                    rawWeight
                } else {
                    ALPHA * rawWeight + ONE_MINUS_ALPHA * currentEwma
                }
                lastWeighInDate = date
                result[date] = currentEwma
            } else if (
                currentEwma != null &&
                lastWeighInDate != null &&
                ChronoUnit.DAYS.between(lastWeighInDate, date) <= MAX_GAP_DAYS
            ) {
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
        val sorted = daysSortedAsc.sortedBy { it.date }
        val eligible = if (referenceDate != null) {
            sorted.filter { !it.date.isAfter(referenceDate) }
        } else {
            sorted
        }
        val effectiveRefDate = referenceDate ?: eligible.lastOrNull()?.date
        val ewmaSeries = computeEwmaSeries(eligible.map { it.date to it.weightKg })
        val latestRawEntry = eligible.lastOrNull {
            val w = it.weightKg
            w != null && w.isFinite() && w > 0.0
        }
        val latestRawKg = latestRawEntry?.weightKg
        val isFresh = latestRawEntry != null &&
            effectiveRefDate != null &&
            ChronoUnit.DAYS.between(latestRawEntry.date, effectiveRefDate) <= MAX_GAP_DAYS
        val latestEwmaKg = if (isFresh && effectiveRefDate != null) {
            ewmaSeries.entries.lastOrNull { !it.key.isAfter(effectiveRefDate) }?.value
        } else {
            null
        }
        var activeSegmentStartDate: LocalDate? = null
        var prevWeighInDate: LocalDate? = null
        for (day in eligible) {
            val w = day.weightKg
            if (w != null && w.isFinite() && w > 0.0) {
                if (prevWeighInDate == null || ChronoUnit.DAYS.between(prevWeighInDate, day.date) > MAX_GAP_DAYS) {
                    activeSegmentStartDate = day.date
                }
                prevWeighInDate = day.date
            }
        }
        val weeklyRateKg = if (isFresh && activeSegmentStartDate != null && effectiveRefDate != null) {
            computeWeeklyRateKg(
                ewmaSeries.filterKeys { !it.isBefore(activeSegmentStartDate) },
                effectiveRefDate,
            )
        } else {
            null
        }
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
