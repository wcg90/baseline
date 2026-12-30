package com.baseline.app.widget

import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.scoring.RollingStats
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object BaselineWidgetSnapshotBuilder {
    private val dateFormatter = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val syncTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun build(
        allDays: List<DailyMetricSnapshot>,
        prefs: BaselinePreferences,
        now: LocalDateTime,
        zoneId: ZoneId,
    ): BaselineWidgetSnapshot {
        val logicalToday = LogicalClock.logicalDate(now, prefs.dayCutoffHour)
        val sorted = allDays.sortedBy { it.date }
        val todayMetric = sorted.lastOrNull { it.date == logicalToday } ?: sorted.lastOrNull()
        val referenceDate = todayMetric?.date ?: logicalToday
        val windowStart = referenceDate.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
        val prior60 = sorted.filter {
            !it.date.isBefore(windowStart) && it.date.isBefore(referenceDate)
        }
        val eligibleSorted = sorted.filter { !it.date.isAfter(referenceDate) }

        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = eligibleSorted,
            targetMinutes = prefs.sleepTargetMinutes,
            zoneId = zoneId,
        )
        val weightSummary = WeightEwmaCalculator.summarize(eligibleSorted, referenceDate)
        val bpSummary = ScoringEngine.summarizeBloodPressure(eligibleSorted, referenceDate)
        val monitorItems = if (todayMetric != null) {
            ScoringEngine.computeHealthMonitor(todayMetric, prior60, prefs.weightUnit)
        } else {
            emptyList()
        }

        val warmupRemaining = (RollingStats.MIN_WARMUP_DAYS - prior60.size).coerceAtLeast(0)
        val recovery = todayMetric?.recoveryScore?.roundToInt()
        val strain = todayMetric?.strainScore?.roundToInt()
        val strainTarget = ScoringEngine.computeStrainTarget(todayMetric?.recoveryScore)

        val hrvDisplay = todayMetric?.hrvRmssdMs?.roundToInt()?.let { "$it ms" } ?: "—"
        val rhrDisplay = todayMetric?.restingHrBpm?.roundToInt()?.let { "$it bpm" } ?: "—"
        val activeCaloriesDisplay = todayMetric?.activeCaloriesKcal?.roundToInt()?.let {
            "${UnitConverter.formatNumber(it.toLong())} kcal"
        } ?: "—"

        val sleepDisplay = todayMetric?.sleepMinutes?.takeIf { it > 0 }?.let {
            UnitConverter.formatDurationMinutes(it)
        } ?: "—"
        val sleepWindowDisplay = if (todayMetric?.sleepStartEpochMs != null && todayMetric.sleepEndEpochMs != null) {
            "${UnitConverter.formatTimeOfDay(todayMetric.sleepStartEpochMs, zoneId)} – ${
                UnitConverter.formatTimeOfDay(todayMetric.sleepEndEpochMs, zoneId)
            }"
        } else {
            "Target ${UnitConverter.formatDurationMinutes(prefs.sleepTargetMinutes)}"
        }
        val debt = sleepDebt.debtMinutes7d
        val sleepDebtDisplay = when {
            sleepDebt.validDaysCount == 0 -> "—"
            debt > 0 -> "${UnitConverter.formatDurationMinutes(debt)} debt"
            debt < 0 -> "${UnitConverter.formatDurationMinutes(abs(debt))} surplus"
            else -> "On target"
        }
        val sleepDebtSeverity = when {
            sleepDebt.validDaysCount == 0 -> 0
            debt > 90 -> 3
            debt > 30 -> 2
            else -> 1
        }
        val sleepConsistencyDisplay = sleepDebt.consistencyScore?.let { "Consistency $it%" }.orEmpty()
        val sleepAvg7dDisplay = sleepDebt.avgSleepMinutes7d?.let {
            UnitConverter.formatDurationMinutes(it)
        } ?: "—"
        val sleepEfficiencyDisplay = todayMetric?.sleepEfficiencyPct?.let {
            "Eff ${it.roundToInt()}%"
        }.orEmpty()

        val stepsDisplay = todayMetric?.steps?.let { UnitConverter.formatNumber(it) } ?: "—"
        val activeHoursDisplay = todayMetric?.activeHours?.let {
            "$it active ${if (it == 1) "hr" else "hrs"}"
        }.orEmpty()
        val workoutMins = todayMetric?.workoutMinutes ?: 0
        val workoutCount = todayMetric?.workoutCount ?: 0
        val workoutSummaryDisplay = when {
            workoutCount > 0 && workoutMins > 0 -> {
                val noun = if (workoutCount == 1) "workout" else "workouts"
                "${UnitConverter.formatDurationMinutes(workoutMins)} · $workoutCount $noun"
            }
            workoutCount > 0 -> {
                val noun = if (workoutCount == 1) "workout" else "workouts"
                "$workoutCount $noun"
            }
            workoutMins > 0 -> UnitConverter.formatDurationMinutes(workoutMins)
            else -> "0 workouts"
        }

        val weightDisplay = weightSummary.latestEwmaKg?.let {
            UnitConverter.formatWeight(it, prefs.weightUnit)
        } ?: "—"
        val weeklyDeltaDisplay = weightSummary.weeklyRateKg?.let {
            UnitConverter.formatWeeklyWeightRate(it, prefs.weightUnit)
        } ?: "EWMA trend"
        val weightSubDisplay = buildList {
            weightSummary.latestRawKg?.let { add("Raw ${UnitConverter.formatWeight(it, prefs.weightUnit)}") }
            weightSummary.latestBodyFatPct?.let { add(String.format(Locale.US, "%.1f%% BF", it)) }
        }.joinToString(" · ").ifEmpty { "No weigh-ins" }
        val bodyCompDisplay = buildList {
            weightSummary.latestBodyFatPct?.let { add(String.format(Locale.US, "%.1f%% BF", it)) }
            weightSummary.latestLeanMassKg?.let {
                add("Lean ${UnitConverter.formatWeight(it, prefs.weightUnit)}")
            }
        }.joinToString(" · ")

        val bp7dDisplay = if (bpSummary.avg7dSystolic != null && bpSummary.avg7dDiastolic != null) {
            "${bpSummary.avg7dSystolic.roundToInt()}/${bpSummary.avg7dDiastolic.roundToInt()} mmHg"
        } else {
            "—"
        }
        val bp30dDisplay = if (bpSummary.avg30dSystolic != null && bpSummary.avg30dDiastolic != null) {
            "${bpSummary.avg30dSystolic.roundToInt()}/${bpSummary.avg30dDiastolic.roundToInt()}"
        } else {
            "—"
        }
        val bpReadings7dLabel = if (bpSummary.readings7d == 1) {
            "1 reading"
        } else {
            "${bpSummary.readings7d} readings"
        }
        val bpAmPmDisplay = buildList {
            if (todayMetric?.bpAmSystolicAvg != null && todayMetric.bpAmDiastolicAvg != null) {
                add("AM ${todayMetric.bpAmSystolicAvg.roundToInt()}/${todayMetric.bpAmDiastolicAvg.roundToInt()}")
            }
            if (todayMetric?.bpPmSystolicAvg != null && todayMetric.bpPmDiastolicAvg != null) {
                add("PM ${todayMetric.bpPmSystolicAvg.roundToInt()}/${todayMetric.bpPmDiastolicAvg.roundToInt()}")
            }
        }.joinToString(" · ")

        val recent7Eligible = eligibleSorted.takeLast(7)
        val hasRespiratoryVitals = recent7Eligible.any {
            it.spo2Pct != null || it.respiratoryRateBpm != null
        }
        val latestSpo2 = todayMetric?.spo2Pct ?: recent7Eligible.lastOrNull { it.spo2Pct != null }?.spo2Pct
        val latestResp = todayMetric?.respiratoryRateBpm
            ?: recent7Eligible.lastOrNull { it.respiratoryRateBpm != null }?.respiratoryRateBpm
        val spo2Display = latestSpo2?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—"
        val respRateDisplay = latestResp?.let { String.format(Locale.US, "%.1f br/m", it) } ?: "—"

        val showNutrition = recent7Eligible.any {
            it.nutritionCaloriesKcal != null ||
                it.nutritionProteinGrams != null ||
                it.nutritionCarbsGrams != null ||
                it.nutritionFatGrams != null ||
                it.caffeineMg != null
        }
        val nutritionCalDisplay = todayMetric?.nutritionCaloriesKcal?.roundToInt()?.let {
            "${UnitConverter.formatNumber(it.toLong())} kcal"
        } ?: "—"
        val nutritionMacrosDisplay = buildList {
            todayMetric?.nutritionProteinGrams?.let { add("P ${it.roundToInt()}g") }
            todayMetric?.nutritionCarbsGrams?.let { add("C ${it.roundToInt()}g") }
            todayMetric?.nutritionFatGrams?.let { add("F ${it.roundToInt()}g") }
        }.joinToString(" · ")
        val caffeineDisplay = todayMetric?.caffeineMg?.let {
            "${it.roundToInt()} mg"
        } ?: "—"

        val syncedTimeLabel = prefs.lastSyncEpochMs?.let { ts ->
            Instant.ofEpochMilli(ts).atZone(zoneId).format(syncTimeFormatter)
        }.orEmpty()

        val sevenDayDates = (6 downTo 0).map { referenceDate.minusDays(it.toLong()) }
        val byDate = eligibleSorted.associateBy { it.date }
        val sevenDayTrend = if (sorted.isEmpty()) {
            emptyList()
        } else {
            sevenDayDates.map { date ->
                val day = byDate[date]
                WidgetDayTrend(
                    dayLabel = date.dayOfWeek.name.take(1),
                    isToday = date == referenceDate,
                    recoveryPct = day?.recoveryScore?.roundToInt(),
                    sleepMinutes = day?.sleepMinutes?.takeIf { it > 0 },
                    steps = day?.steps,
                    strainScore = day?.strainScore?.roundToInt(),
                )
            }
        }

        val sevenDaySnapshots = sevenDayDates.mapNotNull { byDate[it] }
        val workouts7dCount = sevenDaySnapshots.sumOf { it.workoutCount ?: 0 }
        val workouts7dMins = sevenDaySnapshots.sumOf { it.workoutMinutes ?: 0 }
        val workouts7dSummary = when {
            workouts7dCount > 0 && workouts7dMins > 0 -> {
                val noun = if (workouts7dCount == 1) "workout" else "workouts"
                "$workouts7dCount $noun · ${UnitConverter.formatDurationMinutes(workouts7dMins)}"
            }
            workouts7dCount > 0 -> {
                val noun = if (workouts7dCount == 1) "workout" else "workouts"
                "$workouts7dCount $noun"
            }
            else -> "0 workouts"
        }
        val avg7dStepsValues = sevenDaySnapshots.mapNotNull { it.steps }
        val avg7dStepsDisplay = if (avg7dStepsValues.isNotEmpty()) {
            UnitConverter.formatNumber(avg7dStepsValues.average().roundToInt().toLong())
        } else {
            "—"
        }
        val avg7dRecValues = sevenDaySnapshots.mapNotNull { it.recoveryScore }
        val avg7dRecoveryDisplay = if (avg7dRecValues.isNotEmpty()) {
            "${avg7dRecValues.average().roundToInt()}%"
        } else {
            "—"
        }

        val widgetMonitor = monitorItems.map { item ->
            WidgetMonitorItem(
                label = item.kind.label,
                value = item.currentValueDisplay ?: "—",
                delta = item.deltaDisplay ?: if (item.flag == HealthFlagLevel.INSUFFICIENT_DATA) {
                    "Warming"
                } else {
                    item.flag.name.lowercase(Locale.US).replaceFirstChar { it.uppercaseChar() }
                },
                flagCode = item.flag.name,
            )
        }

        return BaselineWidgetSnapshot(
            dateLabel = referenceDate.format(dateFormatter),
            shortDateLabel = referenceDate.format(shortDateFormatter),
            syncedTimeLabel = syncedTimeLabel,
            hasRecovery = recovery != null,
            recoveryPct = recovery ?: 0,
            warmupDaysRemaining = warmupRemaining,
            hrvDisplay = hrvDisplay,
            rhrDisplay = rhrDisplay,
            hasStrain = strain != null,
            strainScore = strain ?: 0,
            strainDisplay = strain?.toString() ?: "—",
            strainTargetDisplay = strainTarget?.let { "Target ${it.min}–${it.max}" }.orEmpty(),
            strainTargetShort = strainTarget?.let { "${it.min}–${it.max}" }.orEmpty(),
            activeCaloriesDisplay = activeCaloriesDisplay,
            sleepDisplay = sleepDisplay,
            sleepWindowDisplay = sleepWindowDisplay,
            sleepDebtDisplay = sleepDebtDisplay,
            sleepDebtSeverity = sleepDebtSeverity,
            sleepConsistencyDisplay = sleepConsistencyDisplay,
            sleepAvg7dDisplay = sleepAvg7dDisplay,
            sleepEfficiencyDisplay = sleepEfficiencyDisplay,
            sleepRemMinutes = todayMetric?.sleepRemMinutes ?: 0,
            sleepDeepMinutes = todayMetric?.sleepDeepMinutes ?: 0,
            sleepLightMinutes = todayMetric?.sleepLightMinutes ?: 0,
            sleepAwakeMinutes = todayMetric?.sleepAwakeMinutes ?: 0,
            stepsDisplay = stepsDisplay,
            activeHoursDisplay = activeHoursDisplay,
            workoutSummaryDisplay = workoutSummaryDisplay,
            workouts7dSummary = workouts7dSummary,
            avg7dStepsDisplay = avg7dStepsDisplay,
            avg7dRecoveryDisplay = avg7dRecoveryDisplay,
            weightDisplay = weightDisplay,
            weeklyDeltaDisplay = weeklyDeltaDisplay,
            weightSubDisplay = weightSubDisplay,
            bodyCompDisplay = bodyCompDisplay,
            bp7dDisplay = bp7dDisplay,
            bp30dDisplay = bp30dDisplay,
            bpZoneLabel = bpSummary.zone?.label.orEmpty(),
            bpZoneCode = bpSummary.zone?.name.orEmpty(),
            bpReadings7dLabel = bpReadings7dLabel,
            bpAmPmDisplay = bpAmPmDisplay,
            hasRespiratoryVitals = hasRespiratoryVitals,
            spo2Display = spo2Display,
            respRateDisplay = respRateDisplay,
            showNutrition = showNutrition,
            nutritionCalDisplay = nutritionCalDisplay,
            nutritionMacrosDisplay = nutritionMacrosDisplay,
            caffeineDisplay = caffeineDisplay,
            healthMonitor = widgetMonitor,
            sevenDayTrend = sevenDayTrend,
        )
    }
}
