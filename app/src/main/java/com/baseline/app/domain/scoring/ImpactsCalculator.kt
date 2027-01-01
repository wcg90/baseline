package com.baseline.app.domain.scoring

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitBpBucket
import com.baseline.app.domain.model.HabitBpOutcome
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.HabitMoodOutcome
import com.baseline.app.domain.model.HabitImpactResult
import com.baseline.app.domain.model.HabitOutcomeMetric
import com.baseline.app.domain.model.HabitsImpactAnalysis
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.SameDayMoodBucket
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import com.baseline.app.domain.model.TopImpactFinding
import com.baseline.app.domain.model.WorkdayFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object ImpactsCalculator {
    const val MIN_BUCKET_SIZE = 5
    const val ACTIVE_STEPS_THRESHOLD = 10_000L
    const val ACTIVE_WORKOUT_MINUTES_THRESHOLD = 20
    const val STEADY_ACTIVE_HOURS_THRESHOLD = 8
    const val HIGH_STRAIN_THRESHOLD = 65.0
    const val HIGH_CAFFEINE_MG_THRESHOLD = 150.0
    const val HIGH_PROTEIN_GRAMS_THRESHOLD = 100.0
    const val LATE_BEDTIME_OFFSET_MINUTES = 30.0
    const val PLEASANT_MOOD_THRESHOLD = 4.0
    const val HIGH_RECOVERY_THRESHOLD = 55.0
    private const val MINUTES_PER_DAY = 1440.0

    fun analyze(
        days: List<DailyMetricSnapshot>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
        sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
        alcoholTrackingStartDate: LocalDate? = null,
        workdaysByDate: Map<String, Boolean> = emptyMap(),
        workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
    ): List<ImpactAnalysisGroup> {
        val sorted = days.sortedBy { it.date }
        val byDate = sorted.associateBy { it.date }
        val resolvedAlcoholStart = alcoholTrackingStartDate
            ?: AlcoholTrackingPolicy.resolveStartDate(sorted, configuredStartDateIso = null)
        return sortGroupsByPValue(
            buildList {
                // Alcohol card is ALWAYS computed on all days (never filtered by Sober Days Only).
                add(analyzeAlcohol(sorted, byDate, minBucketSize, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                add(analyzeActivity(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                if (sorted.any { it.activeHours != null }) {
                    add(analyzeMovementRhythm(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                }
                if (sorted.any { it.strainScore != null }) {
                    add(analyzeHighStrain(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                }
                if (sorted.any { (it.sleepMinutes ?: 0) > 0 }) {
                    add(
                        analyzeSleepDuration(
                            sorted = sorted,
                            byDate = byDate,
                            minBucketSize = minBucketSize,
                            excludeAlcoholConfounders = excludeAlcoholConfounders,
                            sleepTargetMinutes = sleepTargetMinutes,
                            alcoholTrackingStartDate = resolvedAlcoholStart,
                            workdaysByDate = workdaysByDate,
                            workdayFilter = workdayFilter,
                        ),
                    )
                }
                add(analyzeSleepTiming(sorted, byDate, zoneId, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                if (sorted.any { it.caffeineMg != null }) {
                    add(analyzeCaffeine(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                }
                if (sorted.any { it.nutritionProteinGrams != null }) {
                    add(analyzeProtein(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                }
                if (sorted.any { (it.sleepMinutes ?: 0) > 0 }) {
                    add(
                        analyzeConsecutiveShortSleep(
                            sorted = sorted,
                            byDate = byDate,
                            minBucketSize = minBucketSize,
                            excludeAlcoholConfounders = excludeAlcoholConfounders,
                            sleepTargetMinutes = sleepTargetMinutes,
                            alcoholTrackingStartDate = resolvedAlcoholStart,
                            workdaysByDate = workdaysByDate,
                            workdayFilter = workdayFilter,
                        ),
                    )
                }
                if (sorted.any { it.strainScore != null }) {
                    add(
                        analyzeConsecutiveHighStrain(
                            sorted = sorted,
                            byDate = byDate,
                            minBucketSize = minBucketSize,
                            excludeAlcoholConfounders = excludeAlcoholConfounders,
                            alcoholTrackingStartDate = resolvedAlcoholStart,
                            workdaysByDate = workdaysByDate,
                            workdayFilter = workdayFilter,
                        ),
                    )
                }
                if (resolvedAlcoholStart != null) {
                    add(analyzeAlcohol48hTail(sorted, byDate, minBucketSize, resolvedAlcoholStart, workdaysByDate, workdayFilter))
                }
                if (workdaysByDate.isNotEmpty()) {
                    // Workday cards are NEVER filtered by workdayFilter, but DO respect Sober Days Only.
                    add(analyzeWorkdayNextDay(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate))
                    add(analyzeNightBeforeWork(sorted, byDate, minBucketSize, excludeAlcoholConfounders, resolvedAlcoholStart, workdaysByDate))
                }
            },
        )
    }

    fun sortGroupsByPValue(groups: List<ImpactAnalysisGroup>): List<ImpactAnalysisGroup> =
        groups.sortedWith(
            compareBy<ImpactAnalysisGroup>(
                { it.bestConfidence.ordinal },
                { -(it.bestImpactMagnitude ?: -1.0) },
                { it.bestPValue ?: Double.POSITIVE_INFINITY },
                { -it.pairedDaysCount },
                { it.category.ordinal },
            ),
        )

    fun sortHabitsByPValue(
        habits: List<HabitImpactResult>,
        outcomeMetric: HabitOutcomeMetric = HabitOutcomeMetric.RECOVERY,
    ): List<HabitImpactResult> = habits.sortedWith(
        compareBy<HabitImpactResult>(
            { it.confidenceFor(outcomeMetric).ordinal },
            { -(it.impactMagnitudeFor(outcomeMetric) ?: -1.0) },
            { it.pValueFor(outcomeMetric) ?: Double.POSITIVE_INFINITY },
            { -it.sampleCountFor(outcomeMetric) },
            { it.habit.name.lowercase(Locale.US) },
        ),
    )

    fun extractTopFindings(
        coreGroups: List<ImpactAnalysisGroup>,
        moodNextDayGroup: ImpactAnalysisGroup?,
        sameDayRecoveryMood: SameDayRecoveryMoodAnalysis?,
        habitsAnalysis: HabitsImpactAnalysis?,
        habitOutcome: HabitOutcomeMetric,
        workdaySameDayMood: SameDayRecoveryMoodAnalysis? = null,
    ): List<TopImpactFinding> = buildList {
        for (group in coreGroups) {
            findingFromGroup(
                group = group,
                targetKey = group.category.name,
            )?.let(::add)
        }
        if (moodNextDayGroup != null) {
            findingFromGroup(
                group = moodNextDayGroup,
                targetKey = "mood_next_day",
            )?.let(::add)
        }
        if (sameDayRecoveryMood != null) {
            findingFromMoodAnalysis(
                analysis = sameDayRecoveryMood,
                targetKey = "same_day_recovery_mood",
                title = "Recovery → Mood",
            )?.let(::add)
        }
        if (workdaySameDayMood != null) {
            findingFromMoodAnalysis(
                analysis = workdaySameDayMood,
                targetKey = "workday_same_day_mood",
                title = "Workday → Mood",
            )?.let(::add)
        }
        for (habit in habitsAnalysis?.readyHabits.orEmpty()) {
            when (habitOutcome) {
                HabitOutcomeMetric.RECOVERY -> {
                    val b = habit.completedBucket
                    val p = b.pValue?.takeIf { it.isFinite() } ?: continue
                    if (!b.confidence.isActionableSignal()) continue
                    val (deltaText, isPositive) = formatPrimaryImpactDelta(b) ?: continue
                    add(
                        TopImpactFinding(
                            targetKey = "habit_${habit.habit.habitId}",
                            title = habit.habit.name,
                            subtitle = "Completed · Recovery",
                            deltaText = deltaText,
                            isPositive = isPositive,
                            confidence = b.confidence,
                            pValue = p,
                            impactMagnitude = b.primaryImpactMagnitude ?: 0.0,
                        ),
                    )
                }
                HabitOutcomeMetric.MOOD -> {
                    val b = habit.moodOutcome?.completedBucket ?: continue
                    val p = b.pValue?.takeIf { it.isFinite() } ?: continue
                    if (!b.confidence.isActionableSignal()) continue
                    val delta = b.deltaPleasantness ?: continue
                    add(
                        TopImpactFinding(
                            targetKey = "habit_${habit.habit.habitId}",
                            title = habit.habit.name,
                            subtitle = "Completed · Mood",
                            deltaText = "${UnitConverter.formatSigned(delta, 2)} mood",
                            isPositive = delta > 0.0,
                            confidence = b.confidence,
                            pValue = p,
                            impactMagnitude = b.primaryImpactMagnitude ?: 0.0,
                        ),
                    )
                }
                HabitOutcomeMetric.BLOOD_PRESSURE -> {
                    val b = habit.bpOutcome?.completedBucket ?: continue
                    val p = b.pValue?.takeIf { it.isFinite() } ?: continue
                    if (!b.confidence.isActionableSignal()) continue
                    val delta = b.deltaSystolic ?: continue
                    add(
                        TopImpactFinding(
                            targetKey = "habit_${habit.habit.habitId}",
                            title = habit.habit.name,
                            subtitle = "Completed · BP",
                            deltaText = "${UnitConverter.formatSigned(delta, 1, "mmHg")} sys",
                            isPositive = delta < 0.0,
                            confidence = b.confidence,
                            pValue = p,
                            impactMagnitude = b.primaryImpactMagnitude ?: 0.0,
                        ),
                    )
                }
            }
        }
    }.sortedWith(
        compareBy<TopImpactFinding>(
            { it.confidence.ordinal },
            { -it.impactMagnitude },
            { it.pValue },
            { it.title.lowercase(Locale.US) },
        ),
    )

    private fun findingFromGroup(
        group: ImpactAnalysisGroup,
        targetKey: String,
    ): TopImpactFinding? {
        val best = group.bestTierBucket?.takeIf { it.confidence.isActionableSignal() } ?: return null
        val (deltaText, isPositive) = formatPrimaryImpactDelta(best) ?: return null
        return TopImpactFinding(
            targetKey = targetKey,
            title = group.category.title,
            subtitle = best.label,
            deltaText = deltaText,
            isPositive = isPositive,
            confidence = best.confidence,
            pValue = best.pValue!!,
            impactMagnitude = best.primaryImpactMagnitude ?: 0.0,
        )
    }

    private fun formatPrimaryImpactDelta(bucket: ImpactBucket): Pair<String, Boolean>? = when {
        bucket.deltaRecovery != null -> {
            "${UnitConverter.formatSigned(bucket.deltaRecovery, 0, "%")} rec" to (bucket.deltaRecovery > 0.0)
        }
        bucket.deltaHrv != null -> {
            "${UnitConverter.formatSigned(bucket.deltaHrv, 0, "ms")} HRV" to (bucket.deltaHrv > 0.0)
        }
        bucket.deltaSleepMinutes != null -> {
            val sign = if (bucket.deltaSleepMinutes >= 0.0) "+" else "-"
            val formatted = "$sign${UnitConverter.formatDurationMinutes(abs(bucket.deltaSleepMinutes).roundToInt())} sleep"
            formatted to (bucket.deltaSleepMinutes > 0.0)
        }
        else -> null
    }

    private fun findingFromMoodAnalysis(
        analysis: SameDayRecoveryMoodAnalysis,
        targetKey: String,
        title: String,
    ): TopImpactFinding? {
        val tier = analysis.bestConfidence
        val best = if (tier.isActionableSignal()) {
            analysis.buckets
                .asSequence()
                .filter { !it.isBaseline && it.confidence == tier && it.pValue?.isFinite() == true }
                .sortedWith(
                    compareBy<SameDayMoodBucket>(
                        { -(it.primaryImpactMagnitude ?: -1.0) },
                        { it.pValue ?: Double.POSITIVE_INFINITY },
                    ),
                )
                .firstOrNull()
        } else {
            null
        }
        val delta = best?.deltaPleasantness ?: return null
        return TopImpactFinding(
            targetKey = targetKey,
            title = title,
            subtitle = best.label,
            deltaText = "${UnitConverter.formatSigned(delta, 2)} mood",
            isPositive = delta > 0.0,
            confidence = best.confidence,
            pValue = best.pValue!!,
            impactMagnitude = best.primaryImpactMagnitude ?: 0.0,
        )
    }

    private fun ImpactConfidence.isActionableSignal(): Boolean =
        this == ImpactConfidence.STRONG || this == ImpactConfidence.LIKELY

    /**
     * Day D mood (Valence avg pleasantness) correlated against Day D+1 Recovery, HRV, RHR, and Sleep.
     * When [excludeAlcoholConfounders] is true, excludes pairs where Day D had alcohol > 0 or was untracked.
     */
    fun analyzeMoodNextDay(
        days: List<DailyMetricSnapshot>,
        moods: List<MoodDaySnapshot>,
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
        alcoholTrackingStartDate: LocalDate? = null,
        workdaysByDate: Map<String, Boolean> = emptyMap(),
        workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
    ): ImpactAnalysisGroup {
        val byDate = days.associateBy { it.date }
        val resolvedAlcoholStart = alcoholTrackingStartDate
            ?: AlcoholTrackingPolicy.resolveStartDate(days, configuredStartDateIso = null)
        val pleasant = mutableListOf<DailyMetricSnapshot>()
        val unpleasant = mutableListOf<DailyMetricSnapshot>()

        for (mood in moods.sortedBy { it.dateIso }) {
            val date = runCatching { LocalDate.parse(mood.dateIso) }.getOrNull() ?: continue
            if (date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            val dayD = byDate[date]
            if (excludeAlcoholConfounders && dayD.isExcludedBySoberFilter(resolvedAlcoholStart)) continue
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
     * When [excludeAlcoholConfounders] is true, excludes Day D when PRIOR day (D-1) had alcohol > 0 or was untracked.
     */
    fun analyzeSameDayRecoveryToMood(
        days: List<DailyMetricSnapshot>,
        moods: List<MoodDaySnapshot>,
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
        alcoholTrackingStartDate: LocalDate? = null,
        workdaysByDate: Map<String, Boolean> = emptyMap(),
        workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
    ): SameDayRecoveryMoodAnalysis {
        val byDate = days.associateBy { it.date }
        val moodByDate = moods.associateBy { it.dateIso }
        val resolvedAlcoholStart = alcoholTrackingStartDate
            ?: AlcoholTrackingPolicy.resolveStartDate(days, configuredStartDateIso = null)
        val high = mutableListOf<MoodDaySnapshot>()
        val low = mutableListOf<MoodDaySnapshot>()

        for (day in days.sortedBy { it.date }) {
            val recovery = day.recoveryScore ?: continue
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && byDate[day.date.minusDays(1)].isExcludedBySoberFilter(resolvedAlcoholStart)) continue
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
        val test = if (highReady && lowReady) {
            ImpactsStats.welchTwoSampleTest(
                sampleA = high.map { it.avgPleasantness },
                sampleB = low.map { it.avgPleasantness },
                minN = minBucketSize,
            )
        } else {
            null
        }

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
                confidence = test?.confidence ?: ImpactConfidence.INSUFFICIENT,
                pValue = test?.pValue,
            ),
        )

        return SameDayRecoveryMoodAnalysis(
            baselineLabel = "High / Normal (≥ 55%)",
            buckets = buckets,
            pairedDaysCount = high.size + low.size,
        )
    }

    /**
     * Same-day Workday vs. Day Off correlated against Valence Mood (Pleasantness & Energy).
     * Never filtered by [WorkdayFilter], but respects [excludeAlcoholConfounders] on Day D-1.
     */
    fun analyzeWorkdayToSameDayMood(
        days: List<DailyMetricSnapshot>,
        moods: List<MoodDaySnapshot>,
        workdaysByDate: Map<String, Boolean>,
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
        alcoholTrackingStartDate: LocalDate? = null,
    ): SameDayRecoveryMoodAnalysis? {
        if (workdaysByDate.isEmpty() || moods.isEmpty()) return null
        val byDate = days.associateBy { it.date }
        val resolvedAlcoholStart = alcoholTrackingStartDate
            ?: AlcoholTrackingPolicy.resolveStartDate(days, configuredStartDateIso = null)
        val daysOff = mutableListOf<MoodDaySnapshot>()
        val workdays = mutableListOf<MoodDaySnapshot>()

        for (mood in moods.sortedBy { it.dateIso }) {
            val worked = workdaysByDate[mood.dateIso] ?: continue
            val date = runCatching { LocalDate.parse(mood.dateIso) }.getOrNull() ?: continue
            if (excludeAlcoholConfounders && byDate[date.minusDays(1)].isExcludedBySoberFilter(resolvedAlcoholStart)) continue
            if (worked) workdays.add(mood) else daysOff.add(mood)
        }

        val offReady = daysOff.size >= minBucketSize
        val workReady = workdays.size >= minBucketSize
        val offPleasant = if (offReady) daysOff.map { it.avgPleasantness }.average() else null
        val offEnergy = if (offReady) daysOff.map { it.avgEnergy }.average() else null
        val workPleasant = if (workReady) workdays.map { it.avgPleasantness }.average() else null
        val workEnergy = if (workReady) workdays.map { it.avgEnergy }.average() else null
        val test = if (offReady && workReady) {
            ImpactsStats.welchTwoSampleTest(
                sampleA = daysOff.map { it.avgPleasantness },
                sampleB = workdays.map { it.avgPleasantness },
                minN = minBucketSize,
            )
        } else {
            null
        }

        val buckets = listOf(
            SameDayMoodBucket(
                id = "wd_mood_off",
                label = "Day Off",
                sampleCount = daysOff.size,
                minRequired = minBucketSize,
                isBaseline = true,
                avgPleasantness = offPleasant,
                avgEnergy = offEnergy,
            ),
            SameDayMoodBucket(
                id = "wd_mood_work",
                label = "Workday",
                sampleCount = workdays.size,
                minRequired = minBucketSize,
                isBaseline = false,
                avgPleasantness = workPleasant,
                avgEnergy = workEnergy,
                deltaPleasantness = if (offPleasant != null && workPleasant != null) {
                    workPleasant - offPleasant
                } else {
                    null
                },
                deltaEnergy = if (offEnergy != null && workEnergy != null) {
                    workEnergy - offEnergy
                } else {
                    null
                },
                confidence = test?.confidence ?: ImpactConfidence.INSUFFICIENT,
                pValue = test?.pValue,
            ),
        )

        return SameDayRecoveryMoodAnalysis(
            baselineLabel = "Day Off",
            buckets = buckets,
            pairedDaysCount = daysOff.size + workdays.size,
            title = "Workday → Mood",
            subtitle = "Same-day Valence mood & energy on workdays vs. days off",
        )
    }

    /**
     * Per-habit Day D completion vs Day D+1 Recovery, HRV, RHR, and Sleep.
     * - Excludes archived and user-hidden habits.
     * - Pre-start guard: only counts a missing log as Not Completed for dates >= earliestLoggedDateIso
     *   and <= backupExportedLocalDate, AND only on dates that have at least one active-habit log entry.
     * - Two-sided n >= 5 guardrail: a habit is "ready" only when BOTH Completed and Not Completed
     *   buckets have >= minBucketSize paired D -> D+1 days.
     * - Sober filter excludes pairs where Day D had alcohol > 0 or was untracked.
     */
    fun analyzeHabitsNextDay(
        days: List<DailyMetricSnapshot>,
        habits: List<HabitInfo>,
        habitLogs: List<HabitLogDay>,
        backupExportedAtMs: Long?,
        zoneId: ZoneId = ZoneId.systemDefault(),
        minBucketSize: Int = MIN_BUCKET_SIZE,
        excludeAlcoholConfounders: Boolean = false,
        moods: List<MoodDaySnapshot> = emptyList(),
        alcoholTrackingStartDate: LocalDate? = null,
        workdaysByDate: Map<String, Boolean> = emptyMap(),
        workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
    ): HabitsImpactAnalysis {
        val sortedDays = days.sortedBy { it.date }
        val byDate = sortedDays.associateBy { it.date }
        val moodByDate = moods.associateBy { it.dateIso }
        val resolvedAlcoholStart = alcoholTrackingStartDate
            ?: AlcoholTrackingPolicy.resolveStartDate(sortedDays, configuredStartDateIso = null)
        val hasMoods = moodByDate.isNotEmpty()
        val hasBp = sortedDays.any { it.bpSystolicAvg != null && it.bpDiastolicAvg != null }
        val exportDate = backupExportedAtMs
            ?.takeIf { it > 0L }
            ?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            ?: sortedDays.lastOrNull()?.date

        val activeHabits = habits.filter { !it.isArchived }
        val activeHabitIds = activeHabits.mapTo(HashSet()) { it.habitId }
        val loggedDates = habitLogs
            .asSequence()
            .filter { it.habitId in activeHabitIds }
            .mapTo(HashSet()) { it.dateIso }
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
            val moodCompleted = mutableListOf<MoodDaySnapshot>()
            val moodNotCompleted = mutableListOf<MoodDaySnapshot>()
            val bpCompleted = mutableListOf<DailyMetricSnapshot>()
            val bpNotCompleted = mutableListOf<DailyMetricSnapshot>()

            if (earliestDate != null && exportDate != null) {
                for (day in sortedDays) {
                    if (day.date.isBefore(earliestDate) || day.date.isAfter(exportDate)) continue
                    if (day.dateIso !in loggedDates) continue
                    if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
                    if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(resolvedAlcoholStart)) continue
                    val nextDay = byDate[day.date.plusDays(1)]
                    val isDone = logsForHabit[day.dateIso]?.completed == true

                    if (nextDay != null && nextDay.hasNextMorningOutcome()) {
                        if (isDone) completed.add(nextDay) else notCompleted.add(nextDay)
                    }
                    if (hasMoods) {
                        moodByDate[day.date.plusDays(1).toString()]?.let { nextMood ->
                            if (isDone) moodCompleted.add(nextMood) else moodNotCompleted.add(nextMood)
                        }
                    }
                    if (hasBp && nextDay != null && nextDay.bpSystolicAvg != null && nextDay.bpDiastolicAvg != null) {
                        if (isDone) bpCompleted.add(nextDay) else bpNotCompleted.add(nextDay)
                    }
                }
            }

            val moodOutcome = if (hasMoods) {
                buildHabitMoodOutcome(habit.habitId, moodNotCompleted, moodCompleted, minBucketSize)
            } else {
                null
            }
            val bpOutcome = if (hasBp) {
                buildHabitBpOutcome(habit.habitId, bpNotCompleted, bpCompleted, minBucketSize)
            } else {
                null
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
                moodOutcome = moodOutcome,
                bpOutcome = bpOutcome,
            )
            if (bothReady) ready.add(result) else warmingUp.add(result)
        }

        return HabitsImpactAnalysis(
            readyHabits = sortHabitsByPValue(ready, HabitOutcomeMetric.RECOVERY),
            warmingUpHabits = warmingUp.sortedByDescending {
                it.completedBucket.sampleCount + it.notCompletedBucket.sampleCount
            },
            hiddenActiveCount = hiddenActiveCount,
        )
    }

    private fun buildHabitMoodOutcome(
        habitId: Long,
        notCompleted: List<MoodDaySnapshot>,
        completed: List<MoodDaySnapshot>,
        minBucketSize: Int,
    ): HabitMoodOutcome {
        val baseReady = notCompleted.size >= minBucketSize
        val compReady = completed.size >= minBucketSize
        val baseP = if (baseReady) notCompleted.map { it.avgPleasantness }.average() else null
        val baseE = if (baseReady) notCompleted.map { it.avgEnergy }.average() else null
        val compP = if (compReady) completed.map { it.avgPleasantness }.average() else null
        val compE = if (compReady) completed.map { it.avgEnergy }.average() else null
        val test = if (baseReady && compReady) {
            ImpactsStats.welchTwoSampleTest(
                sampleA = notCompleted.map { it.avgPleasantness },
                sampleB = completed.map { it.avgPleasantness },
                minN = minBucketSize,
            )
        } else {
            null
        }
        return HabitMoodOutcome(
            notCompletedBucket = SameDayMoodBucket(
                id = "habit_${habitId}_mood_no",
                label = "Not Completed",
                sampleCount = notCompleted.size,
                minRequired = minBucketSize,
                isBaseline = true,
                avgPleasantness = baseP,
                avgEnergy = baseE,
            ),
            completedBucket = SameDayMoodBucket(
                id = "habit_${habitId}_mood_yes",
                label = "Completed",
                sampleCount = completed.size,
                minRequired = minBucketSize,
                isBaseline = false,
                avgPleasantness = compP,
                avgEnergy = compE,
                deltaPleasantness = if (baseP != null && compP != null) compP - baseP else null,
                deltaEnergy = if (baseE != null && compE != null) compE - baseE else null,
                confidence = test?.confidence ?: ImpactConfidence.INSUFFICIENT,
                pValue = test?.pValue,
            ),
        )
    }

    private fun buildHabitBpOutcome(
        habitId: Long,
        notCompleted: List<DailyMetricSnapshot>,
        completed: List<DailyMetricSnapshot>,
        minBucketSize: Int,
    ): HabitBpOutcome {
        val baseReady = notCompleted.size >= minBucketSize
        val compReady = completed.size >= minBucketSize
        val baseSys = if (baseReady) notCompleted.avgOf { it.bpSystolicAvg } else null
        val baseDia = if (baseReady) notCompleted.avgOf { it.bpDiastolicAvg } else null
        val compSys = if (compReady) completed.avgOf { it.bpSystolicAvg } else null
        val compDia = if (compReady) completed.avgOf { it.bpDiastolicAvg } else null
        val test = if (baseReady && compReady) {
            ImpactsStats.welchTwoSampleTest(
                sampleA = notCompleted.mapNotNull { it.bpSystolicAvg },
                sampleB = completed.mapNotNull { it.bpSystolicAvg },
                minN = minBucketSize,
            )
        } else {
            null
        }
        return HabitBpOutcome(
            notCompletedBucket = HabitBpBucket(
                id = "habit_${habitId}_bp_no",
                label = "Not Completed",
                sampleCount = notCompleted.size,
                minRequired = minBucketSize,
                isBaseline = true,
                avgSystolic = baseSys,
                avgDiastolic = baseDia,
            ),
            completedBucket = HabitBpBucket(
                id = "habit_${habitId}_bp_yes",
                label = "Completed",
                sampleCount = completed.size,
                minRequired = minBucketSize,
                isBaseline = false,
                avgSystolic = compSys,
                avgDiastolic = compDia,
                deltaSystolic = if (baseSys != null && compSys != null) compSys - baseSys else null,
                deltaDiastolic = if (baseDia != null && compDia != null) compDia - baseDia else null,
                confidence = test?.confidence ?: ImpactConfidence.INSUFFICIENT,
                pValue = test?.pValue,
            ),
        )
    }

    /**
     * Day D alcohol drinks correlated strictly against Day D+1 Recovery, HRV, RHR, and Sleep.
     */
    private fun analyzeAlcohol(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val zero = mutableListOf<DailyMetricSnapshot>()
        val low = mutableListOf<DailyMetricSnapshot>()
        val high = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue

            val drinks = AlcoholTrackingPolicy.effectiveAlcoholDrinks(day, alcoholTrackingStartDate) ?: continue
            when {
                drinks <= 0.0 -> zero.add(nextDay)
                drinks <= 2.0 -> low.add(nextDay)
                else -> high.add(nextDay)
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
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val rest = mutableListOf<DailyMetricSnapshot>()
        val active = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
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

    private fun analyzeMovementRhythm(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val fewer = mutableListOf<DailyMetricSnapshot>()
        val steady = mutableListOf<DailyMetricSnapshot>()
        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
            val activeHours = day.activeHours ?: continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue
            if (activeHours >= STEADY_ACTIVE_HOURS_THRESHOLD) steady.add(nextDay) else fewer.add(nextDay)
        }
        val buckets = buildGroupBuckets(
            baselineId = "rhythm_low",
            baselineLabel = "< $STEADY_ACTIVE_HOURS_THRESHOLD active hrs",
            baselineOutcomes = fewer,
            comparisons = listOf(Triple("rhythm_steady", "≥ $STEADY_ACTIVE_HOURS_THRESHOLD active hrs", steady)),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.MOVEMENT_RHYTHM,
            baselineLabel = "< $STEADY_ACTIVE_HOURS_THRESHOLD active hrs",
            buckets = buckets,
            pairedDaysCount = fewer.size + steady.size,
        )
    }

    private fun analyzeHighStrain(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val low = mutableListOf<DailyMetricSnapshot>()
        val high = mutableListOf<DailyMetricSnapshot>()
        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
            val strain = day.strainScore ?: continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue
            if (strain >= HIGH_STRAIN_THRESHOLD) high.add(nextDay) else low.add(nextDay)
        }
        val buckets = buildGroupBuckets(
            baselineId = "strain_low",
            baselineLabel = "Normal (< 65)",
            baselineOutcomes = low,
            comparisons = listOf(Triple("strain_high", "High Strain (≥ 65)", high)),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.HIGH_STRAIN,
            baselineLabel = "Normal (< 65)",
            buckets = buckets,
            pairedDaysCount = low.size + high.size,
        )
    }

    private fun analyzeSleepDuration(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        sleepTargetMinutes: Int,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val met = mutableListOf<DailyMetricSnapshot>()
        val short = mutableListOf<DailyMetricSnapshot>()
        for (day in sorted) {
            if (day.date.minusDays(1).isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && byDate[day.date.minusDays(1)].isExcludedBySoberFilter(alcoholTrackingStartDate)) {
                continue
            }
            val mins = day.sleepMinutes?.takeIf { it > 0 } ?: continue
            if (!day.hasNextMorningOutcome()) continue
            if (mins >= sleepTargetMinutes) met.add(day) else short.add(day)
        }
        val targetLabel = com.baseline.app.domain.UnitConverter.formatDurationMinutes(sleepTargetMinutes)
        val buckets = buildGroupBuckets(
            baselineId = "sleep_met",
            baselineLabel = "≥ $targetLabel",
            baselineOutcomes = met,
            comparisons = listOf(Triple("sleep_short", "< $targetLabel", short)),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.SLEEP_DURATION,
            baselineLabel = "≥ $targetLabel",
            buckets = buckets,
            pairedDaysCount = met.size + short.size,
        )
    }

    private fun analyzeCaffeine(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val low = mutableListOf<DailyMetricSnapshot>()
        val high = mutableListOf<DailyMetricSnapshot>()
        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
            val mg = day.caffeineMg ?: continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue
            if (mg >= HIGH_CAFFEINE_MG_THRESHOLD) high.add(nextDay) else low.add(nextDay)
        }
        val buckets = buildGroupBuckets(
            baselineId = "caf_low",
            baselineLabel = "< 150 mg",
            baselineOutcomes = low,
            comparisons = listOf(Triple("caf_high", "≥ 150 mg", high)),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.CAFFEINE,
            baselineLabel = "< 150 mg",
            buckets = buckets,
            pairedDaysCount = low.size + high.size,
        )
    }

    private fun analyzeProtein(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val low = mutableListOf<DailyMetricSnapshot>()
        val high = mutableListOf<DailyMetricSnapshot>()
        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
            val protein = day.nutritionProteinGrams ?: continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue
            if (protein >= HIGH_PROTEIN_GRAMS_THRESHOLD) high.add(nextDay) else low.add(nextDay)
        }
        val buckets = buildGroupBuckets(
            baselineId = "pro_low",
            baselineLabel = "< 100 g",
            baselineOutcomes = low,
            comparisons = listOf(Triple("pro_high", "≥ 100 g", high)),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.PROTEIN,
            baselineLabel = "< 100 g",
            buckets = buckets,
            pairedDaysCount = low.size + high.size,
        )
    }

    /**
     * Multi-day cumulative sleep deficit:
     * compares morning D after meeting sleep target vs. 1 short night vs. 2+ consecutive short nights.
     */
    private fun analyzeConsecutiveShortSleep(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        sleepTargetMinutes: Int,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val met = mutableListOf<DailyMetricSnapshot>()
        val singleShort = mutableListOf<DailyMetricSnapshot>()
        val backToBackShort = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            val mins = day.sleepMinutes?.takeIf { it > 0 } ?: continue
            if (!day.hasNextMorningOutcome()) continue
            if (day.date.minusDays(1).isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            val prevDay = byDate[day.date.minusDays(1)]
            val prevPrevDay = byDate[day.date.minusDays(2)]
            if (excludeAlcoholConfounders && prevDay.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue

            if (mins >= sleepTargetMinutes) {
                met.add(day)
            } else {
                val prevMins = prevDay?.sleepMinutes?.takeIf { it > 0 } ?: continue
                if (prevMins < sleepTargetMinutes) {
                    if (excludeAlcoholConfounders && prevPrevDay.isExcludedBySoberFilter(alcoholTrackingStartDate)) {
                        continue
                    }
                    backToBackShort.add(day)
                } else {
                    singleShort.add(day)
                }
            }
        }

        val targetLabel = UnitConverter.formatDurationMinutes(sleepTargetMinutes)
        val buckets = buildGroupBuckets(
            baselineId = "cons_sleep_met",
            baselineLabel = "Met target (≥ $targetLabel)",
            baselineOutcomes = met,
            comparisons = listOf(
                Triple("cons_sleep_1", "1 short night", singleShort),
                Triple("cons_sleep_2_plus", "2+ short nights", backToBackShort),
            ),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.CONSECUTIVE_SHORT_SLEEP,
            baselineLabel = "Met target (≥ $targetLabel)",
            buckets = buckets,
            pairedDaysCount = met.size + singleShort.size + backToBackShort.size,
        )
    }

    /**
     * Multi-day cumulative strain load:
     * compares Day D+1 outcome after normal strain vs. 1 high-strain day vs. 2+ back-to-back high-strain days.
     */
    private fun analyzeConsecutiveHighStrain(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val normal = mutableListOf<DailyMetricSnapshot>()
        val singleHigh = mutableListOf<DailyMetricSnapshot>()
        val backToBackHigh = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            val strain = day.strainScore ?: continue
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue

            if (strain < HIGH_STRAIN_THRESHOLD) {
                normal.add(nextDay)
            } else {
                val prevDay = byDate[day.date.minusDays(1)]
                val prevStrain = prevDay?.strainScore ?: continue
                if (prevStrain >= HIGH_STRAIN_THRESHOLD) {
                    if (excludeAlcoholConfounders && prevDay.isExcludedBySoberFilter(alcoholTrackingStartDate)) {
                        continue
                    }
                    backToBackHigh.add(nextDay)
                } else {
                    singleHigh.add(nextDay)
                }
            }
        }

        val buckets = buildGroupBuckets(
            baselineId = "cons_strain_normal",
            baselineLabel = "Normal (< 65)",
            baselineOutcomes = normal,
            comparisons = listOf(
                Triple("cons_strain_1", "1 high day (≥ 65)", singleHigh),
                Triple("cons_strain_2_plus", "2+ high days", backToBackHigh),
            ),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.CONSECUTIVE_HIGH_STRAIN,
            baselineLabel = "Normal (< 65)",
            buckets = buckets,
            pairedDaysCount = normal.size + singleHigh.size + backToBackHigh.size,
        )
    }

    /**
     * 48-hour residual effect of alcohol: Day D drinks vs. Day D+2 outcome,
     * strictly requiring Day D+1 to be tracked sober (0.0 drinks) to isolate the 48h tail.
     * Always computed on all days (never filtered by Sober Days Only).
     */
    private fun analyzeAlcohol48hTail(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        alcoholTrackingStartDate: LocalDate,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val zero = mutableListOf<DailyMetricSnapshot>()
        val anyDrinks = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            if (day.date.isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) continue
            val drinksD = AlcoholTrackingPolicy.effectiveAlcoholDrinks(day, alcoholTrackingStartDate) ?: continue
            val dayD1 = byDate[day.date.plusDays(1)] ?: continue
            val drinksD1 = AlcoholTrackingPolicy.effectiveAlcoholDrinks(dayD1, alcoholTrackingStartDate) ?: continue
            if (drinksD1 > 0.0) continue
            val dayD2 = byDate[day.date.plusDays(2)] ?: continue
            if (!dayD2.hasNextMorningOutcome()) continue

            if (drinksD > 0.0) anyDrinks.add(dayD2) else zero.add(dayD2)
        }

        val buckets = buildGroupBuckets(
            baselineId = "alc48_zero",
            baselineLabel = "0 drinks on D",
            baselineOutcomes = zero,
            comparisons = listOf(
                Triple("alc48_any", "Any drinks on D", anyDrinks),
            ),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.ALCOHOL_48H_TAIL,
            baselineLabel = "0 drinks on D",
            buckets = buckets,
            pairedDaysCount = zero.size + anyDrinks.size,
        )
    }

    /**
     * Sleep bedtime timing (stored on morning Day D) vs Day D Recovery, HRV, RHR, and Sleep.
     * Uses circular mean across midnight wraparound.
     * When [excludeAlcoholConfounders] is true, excludes morning D if prior day D-1 had alcohol > 0 or was untracked.
     */
    private fun analyzeSleepTiming(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        zoneId: ZoneId,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
        workdayFilter: WorkdayFilter,
    ): ImpactAnalysisGroup {
        val pairs = sorted.mapNotNull { day ->
            if (day.date.minusDays(1).isExcludedByWorkdayFilter(workdaysByDate, workdayFilter)) {
                return@mapNotNull null
            }
            if (excludeAlcoholConfounders && byDate[day.date.minusDays(1)].isExcludedBySoberFilter(alcoholTrackingStartDate)) {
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
            val welch = if (baseReady && ready) {
                val baseRecSamples = baselineOutcomes.mapNotNull { it.recoveryScore }
                val compRecSamples = outcomes.mapNotNull { it.recoveryScore }
                when {
                    baseRecSamples.size >= minBucketSize && compRecSamples.size >= minBucketSize ->
                        ImpactsStats.welchTwoSampleTest(baseRecSamples, compRecSamples, minBucketSize)
                    else -> {
                        val baseHrvSamples = baselineOutcomes.mapNotNull { it.hrvRmssdMs }
                        val compHrvSamples = outcomes.mapNotNull { it.hrvRmssdMs }
                        if (baseHrvSamples.size >= minBucketSize && compHrvSamples.size >= minBucketSize) {
                            ImpactsStats.welchTwoSampleTest(baseHrvSamples, compHrvSamples, minBucketSize)
                        } else {
                            val baseSleepSamples = baselineOutcomes.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }
                            val compSleepSamples = outcomes.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }
                            ImpactsStats.welchTwoSampleTest(baseSleepSamples, compSleepSamples, minBucketSize)
                        }
                    }
                }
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
                    confidence = welch?.confidence ?: ImpactConfidence.INSUFFICIENT,
                    pValue = welch?.pValue,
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

    /**
     * Day D workday status vs. Day D+1 Recovery, HRV, RHR, and Sleep.
     * Never filtered by [WorkdayFilter], but respects [excludeAlcoholConfounders] on Day D.
     */
    private fun analyzeWorkdayNextDay(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
    ): ImpactAnalysisGroup {
        val daysOff = mutableListOf<DailyMetricSnapshot>()
        val workdays = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            val worked = workdaysByDate[day.dateIso] ?: continue
            if (excludeAlcoholConfounders && day.isExcludedBySoberFilter(alcoholTrackingStartDate)) continue
            val nextDay = byDate[day.date.plusDays(1)] ?: continue
            if (!nextDay.hasNextMorningOutcome()) continue
            if (worked) workdays.add(nextDay) else daysOff.add(nextDay)
        }

        val buckets = buildGroupBuckets(
            baselineId = "wd_next_off",
            baselineLabel = "Day Off",
            baselineOutcomes = daysOff,
            comparisons = listOf(
                Triple("wd_next_work", "Workday", workdays),
            ),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.WORKDAY,
            baselineLabel = "Day Off",
            buckets = buckets,
            pairedDaysCount = daysOff.size + workdays.size,
        )
    }

    /**
     * Morning Day D workday status (waking up for a workday vs. day off) vs. Morning Day D sleep & recovery.
     * Never filtered by [WorkdayFilter], but respects [excludeAlcoholConfounders] on Day D-1.
     */
    private fun analyzeNightBeforeWork(
        sorted: List<DailyMetricSnapshot>,
        byDate: Map<LocalDate, DailyMetricSnapshot>,
        minBucketSize: Int,
        excludeAlcoholConfounders: Boolean,
        alcoholTrackingStartDate: LocalDate?,
        workdaysByDate: Map<String, Boolean>,
    ): ImpactAnalysisGroup {
        val offMornings = mutableListOf<DailyMetricSnapshot>()
        val workMornings = mutableListOf<DailyMetricSnapshot>()

        for (day in sorted) {
            val worked = workdaysByDate[day.dateIso] ?: continue
            if (excludeAlcoholConfounders && byDate[day.date.minusDays(1)].isExcludedBySoberFilter(alcoholTrackingStartDate)) {
                continue
            }
            if (!day.hasNextMorningOutcome()) continue
            if (worked) workMornings.add(day) else offMornings.add(day)
        }

        val buckets = buildGroupBuckets(
            baselineId = "wd_eve_off",
            baselineLabel = "Day Off morning",
            baselineOutcomes = offMornings,
            comparisons = listOf(
                Triple("wd_eve_work", "Workday morning", workMornings),
            ),
            minBucketSize = minBucketSize,
        )
        return ImpactAnalysisGroup(
            category = ImpactCategory.WORK_TOMORROW,
            baselineLabel = "Day Off morning",
            buckets = buckets,
            pairedDaysCount = offMornings.size + workMornings.size,
        )
    }

    private fun LocalDate.isExcludedByWorkdayFilter(
        workdaysByDate: Map<String, Boolean>,
        filter: WorkdayFilter,
    ): Boolean {
        if (filter == WorkdayFilter.ALL) return false
        val worked = workdaysByDate[this.toString()] ?: return true
        return when (filter) {
            WorkdayFilter.ALL -> false
            WorkdayFilter.WORKDAYS -> !worked
            WorkdayFilter.DAYS_OFF -> worked
        }
    }

    private fun DailyMetricSnapshot?.isExcludedBySoberFilter(
        alcoholTrackingStartDate: LocalDate?,
    ): Boolean {
        if (alcoholTrackingStartDate == null) {
            return this != null && this.alcoholDrinks != null && this.alcoholDrinks > 0.0
        }
        if (this == null) return true
        val drinks = AlcoholTrackingPolicy.effectiveAlcoholDrinks(this, alcoholTrackingStartDate)
        return drinks == null || drinks > 0.0
    }

    private fun DailyMetricSnapshot.hasNextMorningOutcome(): Boolean {
        return recoveryScore != null ||
            hrvRmssdMs != null ||
            restingHrBpm != null ||
            (sleepMinutes ?: 0) > 0
    }

    private fun List<DailyMetricSnapshot>.avgOf(selector: (DailyMetricSnapshot) -> Double?): Double? {
        val values = mapNotNull(selector).filter { it.isFinite() }
        return if (values.isNotEmpty()) values.average() else null
    }
}
