package com.baseline.app.domain.scoring

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.HabitImpactResult
import com.baseline.app.domain.model.HabitsImpactAnalysis
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.SameDayMoodBucket
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import java.time.Instant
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
    const val PLEASANT_MOOD_THRESHOLD = 4.0
    const val HIGH_RECOVERY_THRESHOLD = 55.0
    private const val MINUTES_PER_DAY = 1440.0

    fun analyze(
        days: List<DailyMetricSnapshot>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
    ): List<ImpactAnalysisGroup> {
        val sorted = days.sortedBy { it.date }
        val byDate = sorted.associateBy { it.date }
        return listOf(
            // Alcohol card is ALWAYS computed on all days (never filtered by Sober Days Only).
            analyzeAlcohol(sorted, byDate, minBucketSize),
            analyzeActivity(sorted, byDate, minBucketSize, excludeAlcoholConfounders),
            analyzeSleepTiming(sorted, byDate, zoneId, minBucketSize, excludeAlcoholConfounders),
        )
    }

    /**
     * Day D mood (Valence avg pleasantness) correlated against Day D+1 Recovery, HRV, RHR, and Sleep.
     * When [excludeAlcoholConfounders] is true, excludes pairs where Day D had alcohol > 0.
     */
    fun analyzeMoodNextDay(
        days: List<DailyMetricSnapshot>,
        moods: List<MoodDaySnapshot>,
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
    ): ImpactAnalysisGroup {
        val byDate = days.associateBy { it.date }
        val pleasant = mutableListOf<DailyMetricSnapshot>()
        val unpleasant = mutableListOf<DailyMetricSnapshot>()

        for (mood in moods.sortedBy { it.dateIso }) {
            val date = runCatching { LocalDate.parse(mood.dateIso) }.getOrNull() ?: continue
            val dayD = byDate[date]
            if (excludeAlcoholConfounders && dayD.hadAlcohol()) continue
            val nextDay = byDate[date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue

            if (mood.avgPleasantness >= PLEASANT_MOOD_THRESHOLD) {
                pleasant.add(nextDay)
            } else {
                unpleasant.add(nextDay)
            }
        }

        val buckets = buildGroupBuckets(
            baselineId = "mood_pleasant",
            baselineLabel = "Pleasant (≥ 4.0)",
            baselineOutcomes = pleasant,
            comparisons = listOf(
                Triple("mood_unpleasant", "Unpleasant (< 4.0)", unpleasant),
            ),
            minBucketSize = minBucketSize,
        )

        return ImpactAnalysisGroup(
            category = ImpactCategory.MOOD_NEXT_DAY,
            baselineLabel = "Pleasant (≥ 4.0)",
            buckets = buckets,
            pairedDaysCount = pleasant.size + unpleasant.size,
        )
    }

    /**
     * Same-day Recovery (>= 55% vs < 55%) correlated against same-day Valence Mood (Pleasantness & Energy).
     * When [excludeAlcoholConfounders] is true, excludes Day D when PRIOR day (D-1) had alcohol > 0.
     */
    fun analyzeSameDayRecoveryToMood(
        days: List<DailyMetricSnapshot>,
        moods: List<MoodDaySnapshot>,
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
    ): SameDayRecoveryMoodAnalysis {
        val byDate = days.associateBy { it.date }
        val moodByDate = moods.associateBy { it.dateIso }
        val high = mutableListOf<MoodDaySnapshot>()
        val low = mutableListOf<MoodDaySnapshot>()

        for (day in days.sortedBy { it.date }) {
            val recovery = day.recoveryScore ?: continue
            if (excludeAlcoholConfounders && byDate[day.date.minusDays(1)].hadAlcohol()) continue
            val mood = moodByDate[day.dateIso] ?: continue
            if (recovery >= HIGH_RECOVERY_THRESHOLD) {
                high.add(mood)
            } else {
                low.add(mood)
            }
        }

        val highReady = high.size >= minBucketSize
        val lowReady = low.size >= minBucketSize
        val highPleasant = if (highReady) high.map { it.avgPleasantness }.average() else null
        val highEnergy = if (highReady) high.map { it.avgEnergy }.average() else null
        val lowPleasant = if (lowReady) low.map { it.avgPleasantness }.average() else null
        val lowEnergy = if (lowReady) low.map { it.avgEnergy }.average() else null

        val buckets = listOf(
            SameDayMoodBucket(
                id = "rec_high",
                label = "High / Normal (≥ 55%)",
                sampleCount = high.size,
                minRequired = minBucketSize,
                isBaseline = true,
                avgPleasantness = highPleasant,
                avgEnergy = highEnergy,
            ),
            SameDayMoodBucket(
                id = "rec_low",
                label = "Low (< 55%)",
                sampleCount = low.size,
                minRequired = minBucketSize,
                isBaseline = false,
                avgPleasantness = lowPleasant,
                avgEnergy = lowEnergy,
                deltaPleasantness = if (highPleasant != null && lowPleasant != null) {
                    lowPleasant - highPleasant
                } else {
                    null
                },
                deltaEnergy = if (highEnergy != null && lowEnergy != null) {
                    lowEnergy - highEnergy
                } else {
                    null
                },
            ),
        )

        return SameDayRecoveryMoodAnalysis(
            baselineLabel = "High / Normal (≥ 55%)",
            buckets = buckets,
            pairedDaysCount = high.size + low.size,
        )
    }

    /**
     * Per-habit Day D completion vs Day D+1 Recovery, HRV, RHR, and Sleep.
     * - Excludes archived and user-hidden habits.
     * - Pre-start guard: only counts a missing log as Not Completed for dates >= earliestLoggedDateIso
     *   and <= backupExportedLocalDate.
     * - Two-sided n >= 5 guardrail: a habit is "ready" only when BOTH Completed and Not Completed
     *   buckets have >= minBucketSize paired D -> D+1 days.
     * - Sober filter excludes pairs where Day D had alcohol > 0.
     */
    fun analyzeHabitsNextDay(
        days: List<DailyMetricSnapshot>,
        habits: List<HabitInfo>,
        habitLogs: List<HabitLogDay>,
        backupExportedAtMs: Long?,
        zoneId: ZoneId = ZoneId.systemDefault(),
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
    ): HabitsImpactAnalysis {
        val sortedDays = days.sortedBy { it.date }
        val byDate = sortedDays.associateBy { it.date }
        val exportDate = backupExportedAtMs
            ?.takeIf { it > 0L }
            ?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            ?: sortedDays.lastOrNull()?.date

        val activeHabits = habits.filter { !it.isArchived }
        val hiddenActiveCount = activeHabits.count { it.hiddenInImpacts }
        val visibleHabits = activeHabits.filter { !it.hiddenInImpacts }

        val logsByHabitAndDate: Map<Long, Map<String, HabitLogDay>> = habitLogs
            .groupBy { it.habitId }
            .mapValues { (_, list) -> list.associateBy { it.dateIso } }

        val ready = mutableListOf<HabitImpactResult>()
        val warmingUp = mutableListOf<HabitImpactResult>()

        for (habit in visibleHabits) {
            val earliestDate = habit.earliestLoggedDateIso?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            }
            val logsForHabit = logsByHabitAndDate[habit.habitId].orEmpty()
            val completed = mutableListOf<DailyMetricSnapshot>()
            val notCompleted = mutableListOf<DailyMetricSnapshot>()

            if (earliestDate != null && exportDate != null) {
                for (day in sortedDays) {
                    if (day.date.isBefore(earliestDate) || day.date.isAfter(exportDate)) continue
                    if (excludeAlcoholConfounders && day.hadAlcohol()) continue
                    val nextDay = byDate[day.date.plusDays(1)] ?: continue
                    if (!nextDay.hasNextMorningOutcome()) continue

                    val log = logsForHabit[day.dateIso]
                    if (log?.completed == true) {
                        completed.add(nextDay)
                    } else {
                        notCompleted.add(nextDay)
                    }
                }
            }

            val bothReady = completed.size >= minBucketSize && notCompleted.size >= minBucketSize
            val buckets = buildGroupBuckets(
                baselineId = "habit_${habit.habitId}_no",
                baselineLabel = "Not Completed",
                baselineOutcomes = notCompleted,
                comparisons = listOf(
                    Triple("habit_${habit.habitId}_yes", "Completed", completed),
                ),
                minBucketSize = minBucketSize,
            )
            val result = HabitImpactResult(
                habit = habit,
                notCompletedBucket = buckets[0],
                completedBucket = buckets[1],
                minRequired = minBucketSize,
            )
            if (bothReady) ready.add(result) else warmingUp.add(result)
        }

        return HabitsImpactAnalysis(
            readyHabits = ready.sortedBy { it.habit.name.lowercase() },
            warmingUpHabits = warmingUp.sortedByDescending {
                it.completedBucket.sampleCount + it.notCompletedBucket.sampleCount
            },
            hiddenActiveCount = hiddenActiveCount,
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
        excludeAlcoholConfounders: Boolean,
    ): ImpactAnalysisGroup {
        val rest = mutableListOf<DailyMetricSnapshot>()
        val active = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            if (excludeAlcoholConfounders && day.hadAlcohol()) continue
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
     * When [excludeAlcoholConfounders] is true, excludes morning D if prior day D-1 had alcohol > 0.
     */
    private fun analyzeSleepTiming(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        zoneId: ZoneId,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
    ): ImpactAnalysisGroup {
        val pairs = sorted.mapNotNull { day ->
            if (excludeAlcoholConfounders && byDate[day.date.minusDays(1)].hadAlcohol()) {
                return@mapNotNull null
            }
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

    internal fun signedCircularOffsetMinutes(valueMin: Double, referenceMin: Double): Double {
        var diff = valueMin - referenceMin
        while (diff > MINUTES_PER_DAY / 2.0) diff -= MINUTES_PER_DAY
        while (diff < -MINUTES_PER_DAY / 2.0) diff += MINUTES_PER_DAY
        return diff
    }

    private fun DailyMetricSnapshot?.hadAlcohol(): Boolean {
        return this != null && this.alcoholDrinks != null && this.alcoholDrinks > 0.0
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
