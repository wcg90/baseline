package com.baseline.app.domain.scoring

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

object ImpactsCalculator {
    const val MIN_BUCKET_SIZE = 5
    const val ACTIVE_STEPS_THRESHOLD = 10_000L
    const val ACTIVE_WORKOUT_MINUTES_THRESHOLD = 20
    const val LATE_BEDTIME_OFFSET_MINUTES = 30.0
    private const val MINUTES_PER_DAY = 1440.0

    fun analyze(
        days: List<DailyMetricSnapshot>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        minBucketSize: Int = MIN_BUCKET_SIZE,
    ): List<ImpactAnalysisGroup> {
        val sorted = days.sortedBy { it.date }
        val byDate = sorted.associateBy { it.date }
        return listOf(
            analyzeAlcohol(sorted, byDate, minBucketSize),
            analyzeActivity(sorted, byDate, minBucketSize),
            analyzeSleepTiming(sorted, zoneId, minBucketSize),
        )
    }

    /**
     * Day D alcohol drinks correlated strictly against Day D+1 Recovery, HRV, RHR, and Sleep.
     */
    private fun analyzeAlcohol(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
    ): ImpactAnalysisGroup {
        val hasAlcoholTracking = sorted.any { it.alcoholDrinks != null }
        val zero = mutableListOf<DailyMetricSnapshot>()
        val low = mutableListOf<DailyMetricSnapshot>()
        val high = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue

            val drinks = day.alcoholDrinks
            when {
                drinks != null && drinks <= 0.0 -> zero.add(nextDay)
                drinks != null && drinks <= 2.0 -> low.add(nextDay)
                drinks != null -> high.add(nextDay)
                hasAlcoholTracking && day.hasAnyActivityOrVitals() -> zero.add(nextDay)
            }
        }

        val buckets = buildGroupBuckets(
            baselineId = "alc_0",
            baselineLabel = "0 drinks",
            baselineOutcomes = zero,
            comparisons = listOf(
                Triple("alc_1_2", "1–2 drinks", low),
                Triple("alc_3_plus", "3+ drinks", high),
            ),
            minBucketSize = minBucketSize,
        )

        return ImpactAnalysisGroup(
            category = ImpactCategory.ALCOHOL,
            baselineLabel = "0 drinks",
            buckets = buckets,
            pairedDaysCount = zero.size + low.size + high.size,
        )
    }

    /**
     * Day D workout / high-step activity correlated strictly against Day D+1 Recovery, HRV, RHR, and Sleep.
     */
    private fun analyzeActivity(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
    ): ImpactAnalysisGroup {
        val rest = mutableListOf<DailyMetricSnapshot>()
        val active = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            val hasActivityData = day.steps != null ||
                day.workoutMinutes != null ||
                day.workoutCount != null
            if (!hasActivityData) continue

            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue

            val isActive = (day.workoutMinutes ?: 0) >= ACTIVE_WORKOUT_MINUTES_THRESHOLD ||
                (day.workoutCount ?: 0) >= 1 ||
                (day.steps ?: 0L) >= ACTIVE_STEPS_THRESHOLD

            if (isActive) {
                active.add(nextDay)
            } else {
                rest.add(nextDay)
            }
        }

        val buckets = buildGroupBuckets(
            baselineId = "act_rest",
            baselineLabel = "Rest / Light",
            baselineOutcomes = rest,
            comparisons = listOf(
                Triple("act_high", "Workout / 10k+", active),
            ),
            minBucketSize = minBucketSize,
        )

        return ImpactAnalysisGroup(
            category = ImpactCategory.ACTIVITY,
            baselineLabel = "Rest / Light",
            buckets = buckets,
            pairedDaysCount = rest.size + active.size,
        )
    }

    /**
     * Sleep bedtime timing (stored on morning Day D) vs Day D Recovery, HRV, RHR, and Sleep.
     * Uses circular mean across midnight wraparound.
     */
    private fun analyzeSleepTiming(
        sorted: List<DailyMetricSnapshot>,
        zoneId: ZoneId,
        minBucketSize: Int,
    ): ImpactAnalysisGroup {
        val pairs = sorted.mapNotNull { day ->
            val startMs = day.sleepStartEpochMs ?: return@mapNotNull null
            if (!day.hasNextMorningOutcome()) return@mapNotNull null
            day to SleepDebtCalculator.epochToMinuteOfDay(startMs, zoneId)
        }
        val meanBedtime = circularMeanMinutes(pairs.map { it.second })

        val onTime = mutableListOf<DailyMetricSnapshot>()
        val late = mutableListOf<DailyMetricSnapshot>()

        if (meanBedtime != null) {
            for ((day, bedMin) in pairs) {
                val offset = signedCircularOffsetMinutes(bedMin, meanBedtime)
                if (offset > LATE_BEDTIME_OFFSET_MINUTES) {
                    late.add(day)
                } else {
                    onTime.add(day)
                }
            }
        }

        val buckets = buildGroupBuckets(
            baselineId = "sleep_ontime",
            baselineLabel = "On-time",
            baselineOutcomes = onTime,
            comparisons = listOf(
                Triple("sleep_late", "Late (>30m)", late),
            ),
            minBucketSize = minBucketSize,
        )

        return ImpactAnalysisGroup(
            category = ImpactCategory.SLEEP_TIMING,
            baselineLabel = "On-time",
            buckets = buckets,
            pairedDaysCount = onTime.size + late.size,
        )
    }

    private fun buildGroupBuckets(
        baselineId: String,
        baselineLabel: String,
        baselineOutcomes: List<DailyMetricSnapshot>,
        comparisons: List<Triple<String, String, List<DailyMetricSnapshot>>>,
        minBucketSize: Int,
    ): List<ImpactBucket> {
        val baseReady = baselineOutcomes.size >= minBucketSize
        val baseRec = if (baseReady) baselineOutcomes.avgOf { it.recoveryScore } else null
        val baseHrv = if (baseReady) baselineOutcomes.avgOf { it.hrvRmssdMs } else null
        val baseRhr = if (baseReady) baselineOutcomes.avgOf { it.restingHrBpm } else null
        val baseSleep = if (baseReady) {
            baselineOutcomes.avgOf { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }
        } else {
            null
        }

        val result = mutableListOf(
            ImpactBucket(
                id = baselineId,
                label = baselineLabel,
                sampleCount = baselineOutcomes.size,
                minRequired = minBucketSize,
                isBaseline = true,
                avgRecovery = baseRec,
                avgHrv = baseHrv,
                avgRhr = baseRhr,
                avgSleepMinutes = baseSleep,
            ),
        )

        for ((id, label, outcomes) in comparisons) {
            val ready = outcomes.size >= minBucketSize
            val avgRec = if (ready) outcomes.avgOf { it.recoveryScore } else null
            val avgHrv = if (ready) outcomes.avgOf { it.hrvRmssdMs } else null
            val avgRhr = if (ready) outcomes.avgOf { it.restingHrBpm } else null
            val avgSleep = if (ready) {
                outcomes.avgOf { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }
            } else {
                null
            }
            result.add(
                ImpactBucket(
                    id = id,
                    label = label,
                    sampleCount = outcomes.size,
                    minRequired = minBucketSize,
                    isBaseline = false,
                    avgRecovery = avgRec,
                    avgHrv = avgHrv,
                    avgRhr = avgRhr,
                    avgSleepMinutes = avgSleep,
                    deltaRecovery = if (ready && avgRec != null && baseRec != null) avgRec - baseRec else null,
                    deltaHrv = if (ready && avgHrv != null && baseHrv != null) avgHrv - baseHrv else null,
                    deltaRhr = if (ready && avgRhr != null && baseRhr != null) avgRhr - baseRhr else null,
                    deltaSleepMinutes = if (ready && avgSleep != null && baseSleep != null) {
                        avgSleep - baseSleep
                    } else {
                        null
                    },
                ),
            )
        }
        return result
    }

    internal fun circularMeanMinutes(minutesOfDay: List<Double>): Double? {
        if (minutesOfDay.isEmpty()) return null
        val scale = (2.0 * PI) / MINUTES_PER_DAY
        var sumSin = 0.0
        var sumCos = 0.0
        for (m in minutesOfDay) {
            val angle = m * scale
            sumSin += sin(angle)
            sumCos += cos(angle)
        }
        val avgSin = sumSin / minutesOfDay.size
        val avgCos = sumCos / minutesOfDay.size
        var angle = atan2(avgSin, avgCos)
        if (angle < 0.0) angle += 2.0 * PI
        return angle / scale
    }

    /**
     * Returns signed difference `value - reference` wrapped to `[-720, +720]` minutes.
     * Positive means later than reference (e.g., 00:30 relative to 23:30 is +60 min).
     */
    internal fun signedCircularOffsetMinutes(valueMin: Double, referenceMin: Double): Double {
        var diff = valueMin - referenceMin
        while (diff > MINUTES_PER_DAY / 2.0) diff -= MINUTES_PER_DAY
        while (diff < -MINUTES_PER_DAY / 2.0) diff += MINUTES_PER_DAY
        return diff
    }

    private fun DailyMetricSnapshot.hasNextMorningOutcome(): Boolean {
        return recoveryScore != null ||
            hrvRmssdMs != null ||
            restingHrBpm != null ||
            (sleepMinutes ?: 0) > 0
    }

    private fun DailyMetricSnapshot.hasAnyActivityOrVitals(): Boolean {
        return steps != null ||
            activeCaloriesKcal != null ||
            workoutMinutes != null ||
            hrvRmssdMs != null ||
            restingHrBpm != null ||
            sleepMinutes != null
    }

    private fun List<DailyMetricSnapshot>.avgOf(selector: (DailyMetricSnapshot) -> Double?): Double? {
        val values = mapNotNull(selector).filter { it.isFinite() }
        return if (values.isNotEmpty()) values.average() else null
    }
}
