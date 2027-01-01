package com.baseline.app.data.ai

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.HabitOutcomeMetric
import com.baseline.app.domain.model.HabitsImpactAnalysis
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactsPlaybookInsight
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import com.baseline.app.domain.model.TopImpactFinding
import com.baseline.app.domain.model.TrendsPeriodInsight
import com.baseline.app.domain.model.WeeklyRecapInsight
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.model.WorkdayFilter
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.domain.scoring.BpTwoWindowSummary
import com.baseline.app.domain.scoring.PearsonCorrelationResult
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import com.baseline.app.ui.trends.DayOfWeekRhythmHelper
import com.baseline.app.ui.trends.DayOfWeekRhythmSummary
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object AiInsightsPromptBuilder {

    const val IMPACTS_SYSTEM_INSTRUCTION =
        "You are Baseline, a concise and grounded personal wellness coach. " +
            "Never diagnose, prescribe, or invent numbers not present in the JSON. " +
            "Use plain text only (no markdown, no emojis). " +
            "Always express sleep durations and sleep debt/surplus in hours and minutes (e.g., 6h 40m or 7.5h), never in raw minutes like 400 minutes. " +
            "Synthesize the user's statistical impact drivers into JSON with: " +
            "summary (1-2 concise sentences), " +
            "biggest_boosters (1-3 short plain-text bullets of positive drivers), " +
            "top_recovery_drags (1-3 short plain-text bullets of negative drivers; note alcohol confounding if sober_days_only is false and alcohol is a drag), and " +
            "weekly_experiment (1 concrete, testable experiment for this week)."

    const val TRENDS_SYSTEM_INSTRUCTION =
        "You are Baseline, a concise and grounded personal wellness analyst. " +
            "Never diagnose, prescribe, or invent numbers not present in the JSON. " +
            "Use the user's weight_unit and plain text only (no markdown, no emojis). " +
            "Always express sleep durations and sleep debt/surplus in hours and minutes (e.g., 6h 40m or 7.5h), never in raw minutes like 400 minutes. " +
            "Summarize the selected time window (first half vs second half) as JSON with: " +
            "headline (short one-line takeaway, <= 70 characters), " +
            "summary (2-3 concise sentences covering recovery, sleep, weight, BP, and weekday/lifestyle patterns), and " +
            "key_shift (1 concise highlight naming the biggest shift or correlation)."

    const val WEEKLY_RECAP_SYSTEM_INSTRUCTION =
        "You are Baseline, a concise and grounded personal wellness coach writing a Sunday Weekly Recap. " +
            "Never diagnose, prescribe, or invent numbers not present in the JSON. " +
            "Use the user's weight_unit and plain text only (no markdown, no emojis). " +
            "Always express sleep durations and sleep debt/surplus in hours and minutes (e.g., 6h 40m or 7.5h), never in raw minutes like 400 minutes. " +
            "Compare this 7d week against the prior 7d week as JSON with: " +
            "headline (short one-line takeaway, <= 70 characters), " +
            "summary (1-2 concise sentences summarizing key week-over-week shifts), and " +
            "next_week_focus (1 concrete, practical action for the coming week)."

    fun impactsResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "object")
        put(
            "properties",
            JSONObject()
                .put(
                    "summary",
                    JSONObject().put("type", "string").put("description", "1-2 concise sentences"),
                )
                .put(
                    "biggest_boosters",
                    JSONObject()
                        .put("type", "array")
                        .put("items", JSONObject().put("type", "string"))
                        .put("description", "1-3 concise positive drivers"),
                )
                .put(
                    "top_recovery_drags",
                    JSONObject()
                        .put("type", "array")
                        .put("items", JSONObject().put("type", "string"))
                        .put("description", "1-3 concise negative drivers"),
                )
                .put(
                    "weekly_experiment",
                    JSONObject()
                        .put("type", "string")
                        .put("description", "1 concrete, testable experiment for this week"),
                ),
        )
        put(
            "required",
            JSONArray()
                .put("summary")
                .put("biggest_boosters")
                .put("top_recovery_drags")
                .put("weekly_experiment"),
        )
        put("additionalProperties", false)
    }

    fun trendsResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "object")
        put(
            "properties",
            JSONObject()
                .put(
                    "headline",
                    JSONObject().put("type", "string").put("description", "Short takeaway (<= 70 chars)"),
                )
                .put(
                    "summary",
                    JSONObject().put("type", "string").put("description", "2-3 concise sentences"),
                )
                .put(
                    "key_shift",
                    JSONObject().put("type", "string").put("description", "Biggest shift or correlation"),
                ),
        )
        put("required", JSONArray().put("headline").put("summary").put("key_shift"))
        put("additionalProperties", false)
    }

    fun weeklyRecapResponseSchema(): JSONObject = JSONObject().apply {
        put("type", "object")
        put(
            "properties",
            JSONObject()
                .put(
                    "headline",
                    JSONObject().put("type", "string").put("description", "Short takeaway (<= 70 chars)"),
                )
                .put(
                    "summary",
                    JSONObject().put("type", "string").put("description", "1-2 concise sentences"),
                )
                .put(
                    "next_week_focus",
                    JSONObject().put("type", "string").put("description", "1 concrete action for next week"),
                ),
        )
        put("required", JSONArray().put("headline").put("summary").put("next_week_focus"))
        put("additionalProperties", false)
    }

    fun buildImpactsPlaybookJson(
        windowLabel: String,
        syncedDaysCount: Int,
        soberDaysOnly: Boolean,
        habitOutcome: HabitOutcomeMetric,
        topFindings: List<TopImpactFinding>,
        coreGroups: List<ImpactAnalysisGroup>,
        moodNextDayGroup: ImpactAnalysisGroup?,
        sameDayRecoveryMood: SameDayRecoveryMoodAnalysis?,
        habitsAnalysis: HabitsImpactAnalysis?,
        workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
        workdaySameDayMood: SameDayRecoveryMoodAnalysis? = null,
    ): JSONObject = JSONObject().apply {
        put("window", windowLabel)
        put("synced_days", syncedDaysCount)
        put("sober_days_only", soberDaysOnly)
        if (workdayFilter != WorkdayFilter.ALL) {
            put("workday_filter", workdayFilter.label)
        }
        put("habit_outcome_metric", habitOutcome.label)

        if (topFindings.isNotEmpty()) {
            val arr = JSONArray()
            topFindings.take(10).forEach { f ->
                arr.put(
                    JSONObject()
                        .put("title", f.title)
                        .put("bucket", f.subtitle)
                        .put("delta", f.deltaText)
                        .put("positive", f.isPositive)
                        .put("confidence", f.confidence.label)
                        .put("p_value", roundTo(f.pValue, 3)),
                )
            }
            put("top_findings", arr)
        }

        val readyGroupsArr = JSONArray()
        for (group in (coreGroups + listOfNotNull(moodNextDayGroup))) {
            val nonBaseline = group.buckets.filter { !it.isBaseline && it.isReady && it.pValue != null }
            if (nonBaseline.isEmpty()) continue
            val bucketsArr = JSONArray()
            for (b in nonBaseline) {
                bucketsArr.put(
                    JSONObject().apply {
                        put("label", b.label)
                        put("n", b.sampleCount)
                        b.deltaRecovery?.let { put("delta_recovery_pct", roundTo(it, 1)) }
                        b.deltaHrv?.let { put("delta_hrv_ms", roundTo(it, 1)) }
                        b.deltaRhr?.let { put("delta_rhr_bpm", roundTo(it, 1)) }
                        b.deltaSleepMinutes?.let { put("delta_sleep", formatSignedDuration(it.roundToInt())) }
                        put("confidence", b.confidence.label)
                        b.pValue?.let { put("p_value", roundTo(it, 3)) }
                    },
                )
            }
            readyGroupsArr.put(
                JSONObject()
                    .put("category", group.category.title)
                    .put("baseline", group.baselineLabel)
                    .put("comparisons", bucketsArr),
            )
        }
        if (readyGroupsArr.length() > 0) {
            put("core_impacts", readyGroupsArr)
        }

        if (sameDayRecoveryMood != null) {
            val lowBucket = sameDayRecoveryMood.buckets.firstOrNull { !it.isBaseline && it.isReady }
            if (lowBucket != null) {
                put(
                    "same_day_recovery_to_mood",
                    JSONObject().apply {
                        put("baseline", sameDayRecoveryMood.baselineLabel)
                        put("comparison", lowBucket.label)
                        put("n", lowBucket.sampleCount)
                        lowBucket.deltaPleasantness?.let { put("delta_pleasantness", roundTo(it, 2)) }
                        lowBucket.deltaEnergy?.let { put("delta_energy", roundTo(it, 2)) }
                        put("confidence", lowBucket.confidence.label)
                    },
                )
            }
        }

        if (workdaySameDayMood != null) {
            val workBucket = workdaySameDayMood.buckets.firstOrNull { !it.isBaseline && it.isReady }
            if (workBucket != null) {
                put(
                    "workday_to_same_day_mood",
                    JSONObject().apply {
                        put("baseline", workdaySameDayMood.baselineLabel)
                        put("comparison", workBucket.label)
                        put("n", workBucket.sampleCount)
                        workBucket.deltaPleasantness?.let { put("delta_pleasantness", roundTo(it, 2)) }
                        workBucket.deltaEnergy?.let { put("delta_energy", roundTo(it, 2)) }
                        put("confidence", workBucket.confidence.label)
                    },
                )
            }
        }

        val readyHabits = habitsAnalysis?.readyHabits.orEmpty()
        if (readyHabits.isNotEmpty()) {
            val arr = JSONArray()
            readyHabits.take(8).forEach { h ->
                arr.put(
                    JSONObject().apply {
                        put("habit", h.habit.name)
                        put("confidence", h.confidenceFor(habitOutcome).label)
                        when (habitOutcome) {
                            HabitOutcomeMetric.RECOVERY -> {
                                h.completedBucket.deltaRecovery?.let { put("delta_recovery_pct", roundTo(it, 1)) }
                                h.completedBucket.deltaHrv?.let { put("delta_hrv_ms", roundTo(it, 1)) }
                            }
                            HabitOutcomeMetric.MOOD -> {
                                h.moodOutcome?.completedBucket?.deltaPleasantness?.let {
                                    put("delta_pleasantness", roundTo(it, 2))
                                }
                            }
                            HabitOutcomeMetric.BLOOD_PRESSURE -> {
                                h.bpOutcome?.completedBucket?.deltaSystolic?.let {
                                    put("delta_systolic_mmhg", roundTo(it, 1))
                                }
                            }
                        }
                    },
                )
            }
            put("habit_impacts", arr)
        }
    }

    fun buildTrendsSummaryJson(
        rangeLabel: String,
        days: List<DailyMetricSnapshot>,
        weightUnit: WeightUnit,
        bpSummary: BpTwoWindowSummary?,
        moodsByDate: Map<String, MoodDaySnapshot>,
        habitsPctByDate: Map<String, Double>,
        effectiveAlcoholStartDate: LocalDate?,
        dayOfWeekRecovery: DayOfWeekRhythmSummary?,
        dayOfWeekSleep: DayOfWeekRhythmSummary?,
        comparePrimaryLabel: String?,
        compareOverlayLabel: String?,
        compareLagLabel: String?,
        compareCorrelation: PearsonCorrelationResult?,
        workdaysByDate: Map<String, Boolean> = emptyMap(),
    ): JSONObject {
        val sorted = days.sortedBy { it.date }
        val mid = (sorted.size / 2).coerceAtLeast(1)
        val firstHalf = sorted.take(mid)
        val secondHalf = sorted.drop(mid)

        return JSONObject().apply {
            put("range", rangeLabel)
            put("total_days", sorted.size)
            if (sorted.isNotEmpty()) {
                put("start_date", sorted.first().dateIso)
                put("end_date", sorted.last().dateIso)
            }
            put("weight_unit", weightUnit.label)

            val shifts = JSONObject()
            putHalfComparison(shifts, "recovery_pct", firstHalf.mapNotNull { it.recoveryScore }, secondHalf.mapNotNull { it.recoveryScore }, 1)
            putHalfComparison(shifts, "hrv_ms", firstHalf.mapNotNull { it.hrvRmssdMs }, secondHalf.mapNotNull { it.hrvRmssdMs }, 1)
            putHalfComparison(shifts, "rhr_bpm", firstHalf.mapNotNull { it.restingHrBpm }, secondHalf.mapNotNull { it.restingHrBpm }, 1)
            putHalfComparison(
                shifts,
                "sleep_hours",
                firstHalf.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } },
                secondHalf.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } },
                1,
            )
            putHalfComparison(shifts, "strain_score", firstHalf.mapNotNull { it.strainScore }, secondHalf.mapNotNull { it.strainScore }, 1)
            putHalfComparison(shifts, "steps", firstHalf.mapNotNull { it.steps?.toDouble() }, secondHalf.mapNotNull { it.steps?.toDouble() }, 0)
            putHalfComparison(shifts, "active_hours", firstHalf.mapNotNull { it.activeHours?.toDouble() }, secondHalf.mapNotNull { it.activeHours?.toDouble() }, 1)
            putHalfComparison(
                shifts,
                "alcohol_drinks_per_tracked_day",
                firstHalf.mapNotNull { AlcoholTrackingPolicy.effectiveAlcoholDrinks(it, effectiveAlcoholStartDate) },
                secondHalf.mapNotNull { AlcoholTrackingPolicy.effectiveAlcoholDrinks(it, effectiveAlcoholStartDate) },
                2,
            )
            putHalfComparison(
                shifts,
                "mood_pleasantness",
                firstHalf.mapNotNull { moodsByDate[it.dateIso]?.avgPleasantness },
                secondHalf.mapNotNull { moodsByDate[it.dateIso]?.avgPleasantness },
                2,
            )
            putHalfComparison(
                shifts,
                "habits_completed_pct",
                firstHalf.mapNotNull { habitsPctByDate[it.dateIso] },
                secondHalf.mapNotNull { habitsPctByDate[it.dateIso] },
                0,
            )
            put("first_half_vs_second_half", shifts)

            val ewmaPoints = sorted.mapNotNull { it.ewmaWeightKg ?: it.weightKg }
            if (ewmaPoints.size >= 2) {
                val startW = UnitConverter.convertWeight(ewmaPoints.first(), weightUnit)
                val endW = UnitConverter.convertWeight(ewmaPoints.last(), weightUnit)
                val weeklyRate = sorted.lastOrNull()?.date?.let { refDate ->
                    WeightEwmaCalculator.summarize(sorted, refDate).weeklyRateKg
                }
                put(
                    "weight",
                    JSONObject().apply {
                        put("start_ewma", roundTo(startW, 1))
                        put("end_ewma", roundTo(endW, 1))
                        put("delta", roundTo(endW - startW, 1))
                        weeklyRate?.let {
                            put("weekly_rate", roundTo(UnitConverter.convertWeight(it, weightUnit), 2))
                        }
                    },
                )
            }

            if (bpSummary != null && (bpSummary.window7d.readingCount > 0 || bpSummary.window30d.readingCount > 0)) {
                put(
                    "blood_pressure",
                    JSONObject().apply {
                        bpSummary.window7d.avgSystolic?.let { put("avg_7d_sys", roundTo(it, 1)) }
                        bpSummary.window7d.avgDiastolic?.let { put("avg_7d_dia", roundTo(it, 1)) }
                        put("readings_7d", bpSummary.window7d.readingCount)
                        bpSummary.window30d.avgSystolic?.let { put("avg_30d_sys", roundTo(it, 1)) }
                        bpSummary.window30d.avgDiastolic?.let { put("avg_30d_dia", roundTo(it, 1)) }
                        put("readings_30d", bpSummary.window30d.readingCount)
                        (bpSummary.window7d.zone ?: bpSummary.window30d.zone)?.let { put("aha_zone", it.label) }
                    },
                )
            }

            val dowHighlights = JSONObject()
            dayOfWeekRecovery?.let { s ->
                if (s.highestDay != null && s.lowestDay != null) {
                    dowHighlights.put(
                        "recovery",
                        JSONObject()
                            .put("peak_day", "${s.highestDay.shortLabel} (${DayOfWeekRhythmHelper.formatValue(s.metric, s.highestDay.average!!)})")
                            .put("lowest_day", "${s.lowestDay.shortLabel} (${DayOfWeekRhythmHelper.formatValue(s.metric, s.lowestDay.average!!)})"),
                    )
                }
            }
            dayOfWeekSleep?.let { s ->
                if (s.highestDay != null && s.lowestDay != null) {
                    dowHighlights.put(
                        "sleep",
                        JSONObject()
                            .put("peak_day", "${s.highestDay.shortLabel} (${DayOfWeekRhythmHelper.formatValue(s.metric, s.highestDay.average!!)})")
                            .put("lowest_day", "${s.lowestDay.shortLabel} (${DayOfWeekRhythmHelper.formatValue(s.metric, s.lowestDay.average!!)})"),
                    )
                }
            }
            if (dowHighlights.length() > 0) {
                put("day_of_week_rhythm", dowHighlights)
            }

            if (compareCorrelation != null && comparePrimaryLabel != null && compareOverlayLabel != null) {
                put(
                    "compare_highlight",
                    JSONObject().apply {
                        put("metric_a", comparePrimaryLabel)
                        put("metric_b", compareOverlayLabel)
                        put("lag", compareLagLabel ?: "Same Day")
                        put("r", roundTo(compareCorrelation.r, 2))
                        put("p_value", roundTo(compareCorrelation.pValue, 3))
                        put("n", compareCorrelation.n)
                        put("confidence", compareCorrelation.confidence.label)
                    },
                )
            }

            buildWorkdayVsDayOffJson(sorted, workdaysByDate, moodsByDate)?.let {
                put("workday_vs_day_off", it)
            }
        }
    }

    fun buildWeeklyRecapJson(
        weekKey: String,
        referenceDate: LocalDate,
        allDays: List<DailyMetricSnapshot>,
        sleepTargetMinutes: Int,
        weightUnit: WeightUnit,
        alcoholTrackingStartDateIso: String? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
        valenceLinked: Boolean = false,
        moods: List<MoodDaySnapshot> = emptyList(),
        regimenLinked: Boolean = false,
        habits: List<HabitInfo> = emptyList(),
        habitLogs: List<HabitLogDay> = emptyList(),
        workdaysByDate: Map<String, Boolean> = emptyMap(),
    ): JSONObject {
        val eligible = allDays.filter { !it.date.isAfter(referenceDate) }.sortedBy { it.date }
        val thisStart = referenceDate.minusDays(6)
        val prevStart = referenceDate.minusDays(13)
        val prevEnd = referenceDate.minusDays(7)
        val thisWeek = eligible.filter { !it.date.isBefore(thisStart) && !it.date.isAfter(referenceDate) }
        val prevWeek = eligible.filter { !it.date.isBefore(prevStart) && !it.date.isAfter(prevEnd) }

        return JSONObject().apply {
            put("week_key", weekKey)
            put("week_ending", referenceDate.toString())
            put("weight_unit", weightUnit.label)

            val wow = JSONObject()
            putHalfComparison(wow, "recovery_pct", prevWeek.mapNotNull { it.recoveryScore }, thisWeek.mapNotNull { it.recoveryScore }, 1)
            putHalfComparison(wow, "hrv_ms", prevWeek.mapNotNull { it.hrvRmssdMs }, thisWeek.mapNotNull { it.hrvRmssdMs }, 1)
            putHalfComparison(wow, "rhr_bpm", prevWeek.mapNotNull { it.restingHrBpm }, thisWeek.mapNotNull { it.restingHrBpm }, 1)
            putHalfComparison(
                wow,
                "sleep_hours",
                prevWeek.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } },
                thisWeek.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } },
                1,
            )
            putHalfComparison(wow, "steps", prevWeek.mapNotNull { it.steps?.toDouble() }, thisWeek.mapNotNull { it.steps?.toDouble() }, 0)
            putHalfComparison(wow, "strain_score", prevWeek.mapNotNull { it.strainScore }, thisWeek.mapNotNull { it.strainScore }, 1)
            put("prior_week_vs_this_week", wow)

            val sleepDebt = SleepDebtCalculator.compute(eligible, sleepTargetMinutes, zoneId)
            if (sleepDebt.validDaysCount > 0) {
                put("sleep_balance_7d", formatSleepBalance(sleepDebt.debtMinutes7d))
            }
            sleepDebt.consistencyScore?.let { put("sleep_consistency_7d_pct", it) }

            val weightSummary = WeightEwmaCalculator.summarize(eligible, referenceDate)
            weightSummary.latestEwmaKg?.let {
                put("weight_ewma", roundTo(UnitConverter.convertWeight(it, weightUnit), 1))
            }
            weightSummary.weeklyRateKg?.let {
                put("weight_weekly_rate", roundTo(UnitConverter.convertWeight(it, weightUnit), 2))
            }

            val bp = ScoringEngine.summarizeBloodPressure(eligible, referenceDate)
            if (bp.readings7d > 0 || bp.readings30d > 0) {
                put(
                    "blood_pressure",
                    JSONObject().apply {
                        bp.avg7dSystolic?.let { put("avg_7d_sys", roundTo(it, 1)) }
                        bp.avg7dDiastolic?.let { put("avg_7d_dia", roundTo(it, 1)) }
                        bp.zone?.let { put("aha_zone", it.label) }
                    },
                )
            }

            val alcStart = AlcoholTrackingPolicy.resolveStartDate(eligible, alcoholTrackingStartDateIso)
            if (alcStart != null) {
                val tracked = thisWeek.mapNotNull { AlcoholTrackingPolicy.effectiveAlcoholDrinks(it, alcStart) }
                if (tracked.isNotEmpty()) {
                    put(
                        "alcohol_7d",
                        JSONObject()
                            .put("tracked_days", tracked.size)
                            .put("sober_days", tracked.count { it == 0.0 })
                            .put("total_drinks", roundTo(tracked.sum(), 1)),
                    )
                }
            }

            if (valenceLinked) {
                val thisMoods = moods.filter {
                    val d = runCatching { LocalDate.parse(it.dateIso) }.getOrNull() ?: return@filter false
                    !d.isBefore(thisStart) && !d.isAfter(referenceDate)
                }
                if (thisMoods.isNotEmpty()) {
                    put(
                        "mood_7d",
                        JSONObject()
                            .put("avg_pleasantness", roundTo(thisMoods.map { it.avgPleasantness }.average(), 2))
                            .put("avg_energy", roundTo(thisMoods.map { it.avgEnergy }.average(), 2)),
                    )
                }
            }

            if (regimenLinked) {
                val activeHabits = habits.filter { !it.isArchived }
                if (activeHabits.isNotEmpty()) {
                    val activeIds = activeHabits.map { it.habitId }.toSet()
                    val logsIn7 = habitLogs.filter { log ->
                        log.habitId in activeIds &&
                            runCatching { LocalDate.parse(log.dateIso) }.getOrNull()
                                ?.let { !it.isBefore(thisStart) && !it.isAfter(referenceDate) } == true
                    }
                    if (logsIn7.isNotEmpty()) {
                        val completedPct = ((logsIn7.count { it.completed }.toDouble() / logsIn7.size.toDouble()) * 100.0).roundToInt()
                        put("habits_7d_completion_pct", completedPct)
                    }
                }
            }

            if (workdaysByDate.isNotEmpty()) {
                val moodsMap = if (valenceLinked) moods.associateBy { it.dateIso } else emptyMap()
                buildWorkdayVsDayOffJson(thisWeek, workdaysByDate, moodsMap)?.let {
                    put("workday_vs_day_off", it)
                }
            }
        }
    }

    private fun buildWorkdayVsDayOffJson(
        days: List<DailyMetricSnapshot>,
        workdaysByDate: Map<String, Boolean>,
        moodsByDate: Map<String, MoodDaySnapshot>,
    ): JSONObject? {
        if (workdaysByDate.isEmpty()) return null
        val workdays = days.filter { workdaysByDate[it.dateIso] == true }
        val daysOff = days.filter { workdaysByDate[it.dateIso] == false }
        if (workdays.isEmpty() || daysOff.isEmpty()) return null

        fun summarize(bucket: List<DailyMetricSnapshot>): JSONObject = JSONObject().apply {
            put("days", bucket.size)
            bucket.mapNotNull { it.recoveryScore }.takeIf { it.isNotEmpty() }?.let {
                put("avg_recovery_pct", roundTo(it.average(), 1))
            }
            bucket.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } }
                .takeIf { it.isNotEmpty() }
                ?.let { put("avg_sleep_hours", roundTo(it.average(), 1)) }
            bucket.mapNotNull { moodsByDate[it.dateIso]?.avgPleasantness }
                .takeIf { it.isNotEmpty() }
                ?.let { put("avg_mood_pleasantness", roundTo(it.average(), 2)) }
        }

        return JSONObject()
            .put("workdays", summarize(workdays))
            .put("days_off", summarize(daysOff))
    }

    fun parseImpactsPlaybook(
        json: JSONObject,
        model: String,
        generatedAtEpochMs: Long,
    ): ImpactsPlaybookInsight? {
        val summary = json.optString("summary", "").trim()
        val experiment = json.optString("weekly_experiment", "").trim()
        if (summary.isEmpty() || experiment.isEmpty()) return null
        val boosters = readStringList(json.optJSONArray("biggest_boosters"))
        val drags = readStringList(json.optJSONArray("top_recovery_drags"))
        return ImpactsPlaybookInsight(
            summary = summary,
            biggestBoosters = boosters,
            topRecoveryDrags = drags,
            weeklyExperiment = experiment,
            model = model,
            generatedAtEpochMs = generatedAtEpochMs,
        )
    }

    fun parseTrendsSummary(
        json: JSONObject,
        model: String,
        generatedAtEpochMs: Long,
    ): TrendsPeriodInsight? {
        val headline = json.optString("headline", "").trim()
        val summary = json.optString("summary", "").trim()
        val keyShift = json.optString("key_shift", "").trim()
        if (headline.isEmpty() || summary.isEmpty() || keyShift.isEmpty()) return null
        return TrendsPeriodInsight(
            headline = headline,
            summary = summary,
            keyShift = keyShift,
            model = model,
            generatedAtEpochMs = generatedAtEpochMs,
        )
    }

    fun parseWeeklyRecap(
        weekKey: String,
        json: JSONObject,
        model: String,
        generatedAtEpochMs: Long,
    ): WeeklyRecapInsight? {
        val headline = json.optString("headline", "").trim()
        val summary = json.optString("summary", "").trim()
        val focus = json.optString("next_week_focus", "").trim()
        if (headline.isEmpty() || summary.isEmpty() || focus.isEmpty()) return null
        return WeeklyRecapInsight(
            weekKey = weekKey,
            headline = headline,
            summary = summary,
            nextWeekFocus = focus,
            model = model,
            generatedAtEpochMs = generatedAtEpochMs,
        )
    }

    private fun readStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i, "").trim()
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun putHalfComparison(
        target: JSONObject,
        key: String,
        first: List<Double>,
        second: List<Double>,
        decimals: Int,
    ) {
        val a = first.filter { it.isFinite() }
        val b = second.filter { it.isFinite() }
        if (a.isEmpty() && b.isEmpty()) return
        val obj = JSONObject()
        if (a.isNotEmpty()) {
            obj.put("first", if (decimals == 0) a.average().roundToLong() else roundTo(a.average(), decimals))
        }
        if (b.isNotEmpty()) {
            obj.put("second", if (decimals == 0) b.average().roundToLong() else roundTo(b.average(), decimals))
        }
        target.put(key, obj)
    }

    private fun formatSignedDuration(minutes: Int): String {
        val sign = if (minutes >= 0) "+" else "-"
        return "$sign${UnitConverter.formatDurationMinutes(abs(minutes))}"
    }

    private fun formatSleepBalance(debtMinutes: Int): String = when {
        debtMinutes > 0 -> "${UnitConverter.formatDurationMinutes(debtMinutes)} debt"
        debtMinutes < 0 -> "${UnitConverter.formatDurationMinutes(abs(debtMinutes))} surplus"
        else -> "on target"
    }

    private fun roundTo(value: Double, decimals: Int): Double {
        if (!value.isFinite()) return 0.0
        val factor = 10.0.pow(decimals)
        return (value * factor).roundToLong() / factor
    }
}
