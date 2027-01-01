package com.baseline.app.data.ai

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.domain.scoring.RollingStats
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class MorningBriefPromptContext(
    val referenceDate: LocalDate,
    val allDays: List<DailyMetricSnapshot>,
    val sleepTargetMinutes: Int,
    val weightUnit: WeightUnit,
    val alcoholTrackingStartDateIso: String? = null,
    val zoneId: ZoneId = ZoneId.systemDefault(),
    val valenceLinked: Boolean = false,
    val moods: List<MoodDaySnapshot> = emptyList(),
    val regimenLinked: Boolean = false,
    val habits: List<HabitInfo> = emptyList(),
    val habitLogs: List<HabitLogDay> = emptyList(),
    val workdaysByDate: Map<String, Boolean> = emptyMap(),
)

/**
 * Builds a compact aggregated 7d vs 14d JSON summary (no raw daily rows) for Gemini
 * Morning Brief generation. Pure Kotlin + `org.json` so it runs in JVM unit tests.
 */
object MorningBriefPromptBuilder {
    const val SYSTEM_INSTRUCTION =
        "You are Baseline, a concise and grounded personal wellness coach. " +
            "Never diagnose, prescribe, or invent numbers not present in the provided JSON. " +
            "Use the user's preferred units from the JSON. " +
            "Always express sleep durations, stages, and sleep debt or surplus in hours and minutes (e.g., 6h 40m or 7.5h), never in raw minutes like 400 minutes. " +
            "Respond strictly as JSON with three plain-text fields (no markdown, no emojis): " +
            "headline (short one-line morning takeaway, <= 70 characters), " +
            "notable_trend (1-2 concise sentences connecting today with 7d vs 14d trends and any present BP, alcohol, mood, or habit signals), and " +
            "actionable_tip (1 concrete, practical action for today)."

    fun buildUserInput(summaryJson: JSONObject): String =
        "Summarize today's Baseline morning brief from this compact 7d/14d health JSON:\n$summaryJson"

    fun buildSummaryJson(context: MorningBriefPromptContext): JSONObject {
        val refDate = context.referenceDate
        val eligible = context.allDays
            .filter { !it.date.isAfter(refDate) }
            .sortedBy { it.date }
        val today = eligible.lastOrNull { it.date == refDate }
        val prior60Start = refDate.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
        val prior60 = eligible.filter { !it.date.isBefore(prior60Start) && it.date.isBefore(refDate) }
        val start7 = refDate.minusDays(6)
        val start14 = refDate.minusDays(13)
        val window7 = eligible.filter { !it.date.isBefore(start7) && !it.date.isAfter(refDate) }
        val window14 = eligible.filter { !it.date.isBefore(start14) && !it.date.isAfter(refDate) }

        val root = JSONObject()
        root.put("today", buildTodaySection(context, today, prior60))
        root.put("trends_7d_vs_14d", buildTrendsSection(context, eligible, window7, window14))

        buildBloodPressureSection(eligible, refDate)?.let { root.put("blood_pressure", it) }
        buildAlcoholSection(eligible, refDate, start7, start14, context.alcoholTrackingStartDateIso)
            ?.let { root.put("alcohol_sober_stats", it) }

        if (context.valenceLinked) {
            buildMoodSection(context.moods, refDate, start7, start14)?.let { root.put("valence_mood", it) }
        }
        if (context.regimenLinked) {
            buildHabitsSection(context.habits, context.habitLogs, refDate, start7, start14)
                ?.let { root.put("regimen_habits", it) }
        }

        return root
    }

    private fun buildTodaySection(
        context: MorningBriefPromptContext,
        today: DailyMetricSnapshot?,
        prior60: List<DailyMetricSnapshot>,
    ): JSONObject {
        val obj = JSONObject()
        obj.put("date", context.referenceDate.toString())
        obj.put("sleep_target", UnitConverter.formatDurationMinutes(context.sleepTargetMinutes))
        if (today == null) return obj

        today.recoveryScore?.let { obj.put("recovery_pct", it.roundToInt()) }
        today.strainScore?.let { obj.put("strain_score", it.roundToInt()) }
        ScoringEngine.computeStrainTarget(today.recoveryScore)?.let {
            obj.put("strain_target", it.label)
        }
        today.sleepMinutes?.takeIf { it > 0 }?.let {
            obj.put("sleep", UnitConverter.formatDurationMinutes(it))
            obj.put("sleep_hours", roundTo(it / 60.0, 1))
        }

        val deep = today.sleepDeepMinutes ?: 0
        val rem = today.sleepRemMinutes ?: 0
        val light = today.sleepLightMinutes ?: 0
        val awake = today.sleepAwakeMinutes ?: 0
        if (deep > 0 || rem > 0 || light > 0 || awake > 0) {
            obj.put(
                "sleep_stages",
                JSONObject().apply {
                    put("deep", UnitConverter.formatDurationMinutes(deep))
                    put("rem", UnitConverter.formatDurationMinutes(rem))
                    put("light", UnitConverter.formatDurationMinutes(light))
                    put("awake", UnitConverter.formatDurationMinutes(awake))
                },
            )
        }

        today.sleepEfficiencyPct?.takeIf { it.isFinite() }?.let {
            obj.put("sleep_efficiency_pct", roundTo(it, 1))
        }
        today.hrvRmssdMs?.takeIf { it.isFinite() }?.let {
            obj.put("hrv_ms", roundTo(it, 1))
        }
        today.restingHrBpm?.takeIf { it.isFinite() }?.let {
            obj.put("rhr_bpm", roundTo(it, 1))
        }
        context.workdaysByDate[context.referenceDate.toString()]?.let {
            obj.put("is_workday", it)
        }
        context.workdaysByDate[context.referenceDate.minusDays(1).toString()]?.let {
            obj.put("worked_yesterday", it)
        }

        val flags = ScoringEngine.computeHealthMonitor(today, prior60, context.weightUnit)
            .filter { it.flag == HealthFlagLevel.WATCH || it.flag == HealthFlagLevel.ALERT }
        if (flags.isNotEmpty()) {
            val flagsArray = JSONArray()
            for (item in flags) {
                flagsArray.put(
                    JSONObject().apply {
                        put("metric", item.kind.label)
                        put("level", item.flag.name)
                        item.currentValueDisplay?.let { put("value", it) }
                        item.deltaDisplay?.let { put("delta", it) }
                    },
                )
            }
            obj.put("active_health_flags", flagsArray)
        }
        return obj
    }

    private fun buildTrendsSection(
        context: MorningBriefPromptContext,
        eligible: List<DailyMetricSnapshot>,
        window7: List<DailyMetricSnapshot>,
        window14: List<DailyMetricSnapshot>,
    ): JSONObject {
        val obj = JSONObject()

        putAvgPairDouble(obj, "recovery_pct", window7.mapNotNull { it.recoveryScore }, window14.mapNotNull { it.recoveryScore }, 1)
        putAvgPairDouble(obj, "hrv_ms", window7.mapNotNull { it.hrvRmssdMs }, window14.mapNotNull { it.hrvRmssdMs }, 1)
        putAvgPairDouble(obj, "rhr_bpm", window7.mapNotNull { it.restingHrBpm }, window14.mapNotNull { it.restingHrBpm }, 1)
        putAvgPairDouble(
            obj,
            "sleep_hours",
            window7.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } },
            window14.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.let { m -> m / 60.0 } },
            1,
        )
        putAvgPairLong(
            obj,
            "steps",
            window7.mapNotNull { it.steps?.toDouble() },
            window14.mapNotNull { it.steps?.toDouble() },
        )
        putAvgPairDouble(
            obj,
            "active_hours",
            window7.mapNotNull { it.activeHours?.toDouble() },
            window14.mapNotNull { it.activeHours?.toDouble() },
            1,
        )
        putAvgPairDouble(
            obj,
            "strain_score",
            window7.mapNotNull { it.strainScore },
            window14.mapNotNull { it.strainScore },
            1,
        )

        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = eligible,
            targetMinutes = context.sleepTargetMinutes,
            zoneId = context.zoneId,
        )
        if (sleepDebt.validDaysCount > 0) {
            obj.put("sleep_balance_7d", formatSleepBalance(sleepDebt.debtMinutes7d))
        }
        sleepDebt.consistencyScore?.let { obj.put("sleep_consistency_7d_pct", it) }

        val weightSummary = WeightEwmaCalculator.summarize(eligible, context.referenceDate)
        if (weightSummary.latestEwmaKg != null || weightSummary.weeklyRateKg != null) {
            obj.put("weight_unit", context.weightUnit.label)
            weightSummary.latestEwmaKg?.let {
                obj.put("weight_ewma", roundTo(UnitConverter.convertWeight(it, context.weightUnit), 1))
            }
            weightSummary.weeklyRateKg?.let {
                obj.put("weight_weekly_rate", roundTo(UnitConverter.convertWeight(it, context.weightUnit), 2))
            }
        }

        putOptionalAvg7(obj, "spo2_7d_avg_pct", window7.mapNotNull { it.spo2Pct }, 1)
        putOptionalAvg7(obj, "resp_rate_7d_avg_bpm", window7.mapNotNull { it.respiratoryRateBpm }, 1)
        putOptionalAvg7(obj, "calories_7d_avg_kcal", window7.mapNotNull { it.nutritionCaloriesKcal }, 0)
        putOptionalAvg7(obj, "protein_7d_avg_g", window7.mapNotNull { it.nutritionProteinGrams }, 1)
        putOptionalAvg7(obj, "carbs_7d_avg_g", window7.mapNotNull { it.nutritionCarbsGrams }, 1)
        putOptionalAvg7(obj, "fat_7d_avg_g", window7.mapNotNull { it.nutritionFatGrams }, 1)
        putOptionalAvg7(obj, "caffeine_7d_avg_mg", window7.mapNotNull { it.caffeineMg }, 0)

        return obj
    }

    private fun buildBloodPressureSection(
        eligible: List<DailyMetricSnapshot>,
        refDate: LocalDate,
    ): JSONObject? {
        val summary = ScoringEngine.summarizeBloodPressure(eligible, refDate)
        if (summary.readings7d == 0 && summary.readings30d == 0) return null
        return JSONObject().apply {
            summary.avg7dSystolic?.let { put("avg_7d_sys", roundTo(it, 1)) }
            summary.avg7dDiastolic?.let { put("avg_7d_dia", roundTo(it, 1)) }
            put("readings_7d", summary.readings7d)
            summary.avg30dSystolic?.let { put("avg_30d_sys", roundTo(it, 1)) }
            summary.avg30dDiastolic?.let { put("avg_30d_dia", roundTo(it, 1)) }
            put("readings_30d", summary.readings30d)
            summary.zone?.let { put("aha_zone", it.label) }
        }
    }

    private fun buildAlcoholSection(
        eligible: List<DailyMetricSnapshot>,
        refDate: LocalDate,
        start7: LocalDate,
        start14: LocalDate,
        configuredStartDateIso: String?,
    ): JSONObject? {
        val effectiveStart = AlcoholTrackingPolicy.resolveStartDate(eligible, configuredStartDateIso)
            ?: return null
        val window7 = eligible.filter { !it.date.isBefore(start7) && !it.date.isAfter(refDate) }
        val window14 = eligible.filter { !it.date.isBefore(start14) && !it.date.isAfter(refDate) }

        val stats14 = computeAlcoholWindow(window14, effectiveStart)
        if (stats14.trackedDays == 0) return null
        val stats7 = computeAlcoholWindow(window7, effectiveStart)

        val dayByDate = eligible.associateBy { it.date }
        var streak = 0
        var cursor = refDate
        while (!cursor.isBefore(effectiveStart)) {
            val day = dayByDate[cursor]
            val effective = day?.let { AlcoholTrackingPolicy.effectiveAlcoholDrinks(it, effectiveStart) }
            if (effective == null || effective > 0.0) break
            streak += 1
            cursor = cursor.minusDays(1)
        }

        return JSONObject().apply {
            put("d7", stats7.toJson())
            put("d14", stats14.toJson())
            put("current_sober_streak_days", streak)
        }
    }

    private data class AlcoholWindowStats(
        val trackedDays: Int,
        val soberDays: Int,
        val drinkingDays: Int,
        val totalDrinks: Double,
    ) {
        fun toJson(): JSONObject = JSONObject().apply {
            put("tracked_days", trackedDays)
            put("sober_days", soberDays)
            put("drinking_days", drinkingDays)
            put("total_drinks", roundTo(totalDrinks, 1))
            if (trackedDays > 0) {
                put("avg_drinks", roundTo(totalDrinks / trackedDays.toDouble(), 2))
            }
        }
    }

    private fun computeAlcoholWindow(
        days: List<DailyMetricSnapshot>,
        effectiveStart: LocalDate,
    ): AlcoholWindowStats {
        var tracked = 0
        var sober = 0
        var drinking = 0
        var total = 0.0
        for (day in days) {
            val effective = AlcoholTrackingPolicy.effectiveAlcoholDrinks(day, effectiveStart) ?: continue
            tracked += 1
            if (effective > 0.0) {
                drinking += 1
                total += effective
            } else {
                sober += 1
            }
        }
        return AlcoholWindowStats(tracked, sober, drinking, total)
    }

    private fun buildMoodSection(
        moods: List<MoodDaySnapshot>,
        refDate: LocalDate,
        start7: LocalDate,
        start14: LocalDate,
    ): JSONObject? {
        val parsed = moods.mapNotNull { m ->
            val date = runCatching { LocalDate.parse(m.dateIso) }.getOrNull() ?: return@mapNotNull null
            if (date.isAfter(refDate) || date.isBefore(start14)) return@mapNotNull null
            date to m
        }.sortedBy { it.first }
        if (parsed.isEmpty()) return null

        val in7 = parsed.filter { !it.first.isBefore(start7) }
        return JSONObject().apply {
            if (in7.isNotEmpty()) put("d7", summarizeMoodWindow(in7))
            put("d14", summarizeMoodWindow(parsed))
        }
    }

    private fun summarizeMoodWindow(entries: List<Pair<LocalDate, MoodDaySnapshot>>): JSONObject {
        val avgPleasantness = entries.map { it.second.avgPleasantness }.average()
        val avgEnergy = entries.map { it.second.avgEnergy }.average()
        val grouped = entries.groupBy { it.second.dominantQuadrant }
        val dominantQuadrant = grouped.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<Pair<LocalDate, MoodDaySnapshot>>>> { it.value.size }
                    .thenByDescending { entry -> entry.value.maxOf { it.first } }
                    .thenBy { it.key },
            )
            .first()
            .key
        return JSONObject().apply {
            put("days", entries.size)
            put("avg_pleasantness", roundTo(avgPleasantness, 2))
            put("avg_energy", roundTo(avgEnergy, 2))
            put("dominant_quadrant", dominantQuadrant)
        }
    }

    private fun buildHabitsSection(
        habits: List<HabitInfo>,
        habitLogs: List<HabitLogDay>,
        refDate: LocalDate,
        start7: LocalDate,
        start14: LocalDate,
    ): JSONObject? {
        val activeHabits = habits.filter { !it.isArchived }
        if (activeHabits.isEmpty()) return null

        val logsByHabitDate = habitLogs
            .groupBy { it.habitId }
            .mapValues { (_, logs) ->
                logs.associate { it.dateIso to it.completed }
            }

        data class HabitRate(val name: String, val rate7Pct: Double?, val done7: Int, val eligible7: Int, val done14: Int, val eligible14: Int)

        val rates = activeHabits.mapNotNull { habit ->
            val earliest = habit.earliestLoggedDateIso
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                ?: habitLogs.asSequence()
                    .filter { it.habitId == habit.habitId }
                    .mapNotNull { runCatching { LocalDate.parse(it.dateIso) }.getOrNull() }
                    .minOrNull()
            if (earliest != null && earliest.isAfter(refDate)) return@mapNotNull null

            val map = logsByHabitDate[habit.habitId].orEmpty()
            val effStart7 = if (earliest != null && earliest.isAfter(start7)) earliest else start7
            val effStart14 = if (earliest != null && earliest.isAfter(start14)) earliest else start14

            val (done7, elig7) = countHabitCompletions(map, effStart7, refDate)
            val (done14, elig14) = countHabitCompletions(map, effStart14, refDate)
            if (elig14 == 0) return@mapNotNull null

            val rate7 = if (elig7 > 0) (done7.toDouble() / elig7.toDouble()) * 100.0 else null
            HabitRate(habit.name, rate7, done7, elig7, done14, elig14)
        }

        if (rates.isEmpty()) return null

        val totalDone7 = rates.sumOf { it.done7 }
        val totalElig7 = rates.sumOf { it.eligible7 }
        val totalDone14 = rates.sumOf { it.done14 }
        val totalElig14 = rates.sumOf { it.eligible14 }

        val ranked7 = rates
            .filter { it.rate7Pct != null }
            .sortedWith(compareByDescending<HabitRate> { it.rate7Pct!! }.thenBy { it.name })
        val top7 = ranked7.take(3)
        val topNames = top7.map { it.name }.toSet()
        val lowest7 = ranked7
            .sortedWith(compareBy<HabitRate> { it.rate7Pct!! }.thenBy { it.name })
            .filter { ranked7.size > 3 || it.name !in topNames }
            .take(3)

        return JSONObject().apply {
            put("active_habit_count", rates.size)
            if (totalElig7 > 0) {
                put("overall_completion_7d_pct", ((totalDone7.toDouble() / totalElig7.toDouble()) * 100.0).roundToInt())
            }
            if (totalElig14 > 0) {
                put("overall_completion_14d_pct", ((totalDone14.toDouble() / totalElig14.toDouble()) * 100.0).roundToInt())
            }
            if (top7.isNotEmpty()) {
                val arr = JSONArray()
                top7.forEach {
                    arr.put(JSONObject().put("name", it.name).put("rate_7d_pct", it.rate7Pct!!.roundToInt()))
                }
                put("top_habits_7d", arr)
            }
            if (lowest7.isNotEmpty()) {
                val arr = JSONArray()
                lowest7.forEach {
                    arr.put(JSONObject().put("name", it.name).put("rate_7d_pct", it.rate7Pct!!.roundToInt()))
                }
                put("lowest_habits_7d", arr)
            }
        }
    }

    private fun countHabitCompletions(
        completedByDate: Map<String, Boolean>,
        start: LocalDate,
        end: LocalDate,
    ): Pair<Int, Int> {
        if (start.isAfter(end)) return 0 to 0
        var done = 0
        var eligible = 0
        var cursor = start
        while (!cursor.isAfter(end)) {
            eligible += 1
            if (completedByDate[cursor.toString()] == true) done += 1
            cursor = cursor.plusDays(1)
        }
        return done to eligible
    }

    private fun putAvgPairDouble(
        target: JSONObject,
        key: String,
        values7: List<Double>,
        values14: List<Double>,
        decimals: Int,
    ) {
        val v7 = values7.filter { it.isFinite() }
        val v14 = values14.filter { it.isFinite() }
        if (v7.isEmpty() && v14.isEmpty()) return
        target.put(
            key,
            JSONObject().apply {
                if (v7.isNotEmpty()) put("avg_7d", roundTo(v7.average(), decimals))
                if (v14.isNotEmpty()) put("avg_14d", roundTo(v14.average(), decimals))
            },
        )
    }

    private fun putAvgPairInt(
        target: JSONObject,
        key: String,
        values7: List<Double>,
        values14: List<Double>,
    ) {
        val v7 = values7.filter { it.isFinite() }
        val v14 = values14.filter { it.isFinite() }
        if (v7.isEmpty() && v14.isEmpty()) return
        target.put(
            key,
            JSONObject().apply {
                if (v7.isNotEmpty()) put("avg_7d", v7.average().roundToInt())
                if (v14.isNotEmpty()) put("avg_14d", v14.average().roundToInt())
            },
        )
    }

    private fun putAvgPairLong(
        target: JSONObject,
        key: String,
        values7: List<Double>,
        values14: List<Double>,
    ) {
        val v7 = values7.filter { it.isFinite() }
        val v14 = values14.filter { it.isFinite() }
        if (v7.isEmpty() && v14.isEmpty()) return
        target.put(
            key,
            JSONObject().apply {
                if (v7.isNotEmpty()) put("avg_7d", v7.average().roundToLong())
                if (v14.isNotEmpty()) put("avg_14d", v14.average().roundToLong())
            },
        )
    }

    private fun putOptionalAvg7(
        target: JSONObject,
        key: String,
        values7: List<Double>,
        decimals: Int,
    ) {
        val finite = values7.filter { it.isFinite() }
        if (finite.isEmpty()) return
        if (decimals == 0) {
            target.put(key, finite.average().roundToInt())
        } else {
            target.put(key, roundTo(finite.average(), decimals))
        }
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
