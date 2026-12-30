package com.baseline.app.domain.scoring

import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.ActivityDetail
import com.baseline.app.domain.model.BloodPressureDetail
import com.baseline.app.domain.model.BloodPressureSummary
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorDetail
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.model.NutritionDetail
import com.baseline.app.domain.model.RecoveryContributor
import com.baseline.app.domain.model.RecoveryDetail
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.SleepDetail
import com.baseline.app.domain.model.StrainContributor
import com.baseline.app.domain.model.StrainDetail
import com.baseline.app.domain.model.TodayDetailBundle
import com.baseline.app.domain.model.WeightDetail
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.domain.model.WeightUnit
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

object TodayDetailCalculator {

    fun build(
        todayMetric: DailyMetricSnapshot?,
        sortedDays: List<DailyMetricSnapshot>,
        prior60Days: List<DailyMetricSnapshot>,
        referenceDate: LocalDate,
        sleepTargetMinutes: Int,
        sleepDebt: SleepDebtSummary?,
        weightSummary: WeightTrendSummary?,
        bpSummary: BloodPressureSummary?,
        healthMonitor: List<HealthMonitorItem>,
        weightUnit: WeightUnit = WeightUnit.LBS,
        activeHourStepThreshold: Int = MovementRhythmHelper.DEFAULT_ACTIVE_HOUR_STEPS,
    ): TodayDetailBundle {
        val eligibleDesc = sortedDays
            .filter { !it.date.isAfter(referenceDate) }
            .sortedByDescending { it.date }
        val last7Desc = eligibleDesc.take(7)
        val warmupRemaining = (RollingStats.MIN_WARMUP_DAYS - prior60Days.size).coerceAtLeast(0)

        return TodayDetailBundle(
            recovery = buildRecovery(
                today = todayMetric,
                prior60 = prior60Days,
                last7Desc = last7Desc,
                sleepTargetMinutes = sleepTargetMinutes,
                warmupRemaining = warmupRemaining,
            ),
            strain = buildStrain(
                today = todayMetric,
                prior60 = prior60Days,
                last7Desc = last7Desc,
                warmupRemaining = warmupRemaining,
            ),
            sleep = buildSleep(
                today = todayMetric,
                sleepDebt = sleepDebt,
                last7Desc = last7Desc,
                targetMinutes = sleepTargetMinutes,
            ),
            healthMonitorByKind = buildHealthMonitorDetails(
                items = healthMonitor,
                prior60 = prior60Days,
                last7Desc = last7Desc,
                weightUnit = weightUnit,
            ),
            weight = buildWeight(
                weightSummary = weightSummary,
                eligibleDesc = eligibleDesc,
                weightUnit = weightUnit,
            ),
            bloodPressure = buildBloodPressure(
                today = todayMetric,
                bpSummary = bpSummary,
                eligibleDesc = eligibleDesc,
                referenceDate = referenceDate,
            ),
            activity = buildActivity(
                today = todayMetric,
                prior60 = prior60Days,
                last7Desc = last7Desc,
                activeHourStepThreshold = activeHourStepThreshold,
            ),
            nutrition = buildNutrition(
                today = todayMetric,
                last7Desc = last7Desc,
            ),
        )
    }

    private fun buildRecovery(
        today: DailyMetricSnapshot?,
        prior60: List<DailyMetricSnapshot>,
        last7Desc: List<DailyMetricSnapshot>,
        sleepTargetMinutes: Int,
        warmupRemaining: Int,
    ): RecoveryDetail {
        val hrvValues = prior60.mapNotNull { it.hrvRmssdMs }
        val rhrValues = prior60.mapNotNull { it.restingHrBpm }
        val sleepValues = prior60.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }

        val hrvBase = RollingStats.computeBaseline(hrvValues)
        val rhrBase = RollingStats.computeBaseline(rhrValues)
        val sleepBase = RollingStats.computeBaseline(sleepValues)

        val hrvToday = today?.hrvRmssdMs
        val rhrToday = today?.restingHrBpm
        val sleepToday = today?.sleepMinutes?.takeIf { it > 0 }?.toDouble()

        val hrvZ = if (hrvToday != null && hrvBase != null) {
            (hrvToday - hrvBase.mean) / max(hrvBase.stdDev, 1.0)
        } else {
            null
        }
        val rhrZ = if (rhrToday != null && rhrBase != null) {
            // Lower RHR is favorable, matching ScoringEngine.
            -(rhrToday - rhrBase.mean) / max(rhrBase.stdDev, 0.5)
        } else {
            null
        }
        val sleepQualityZ = today?.let { ScoringEngine.computeSleepQualityZ(it, prior60) }
        val sleepZ = if (sleepToday != null && sleepBase != null) {
            val durationZ = (sleepToday - sleepTargetMinutes.toDouble()) / max(sleepBase.stdDev, 30.0)
            if (sleepQualityZ != null) 0.65 * durationZ + 0.35 * sleepQualityZ else durationZ
        } else {
            null
        }

        val activeWeight =
            (if (hrvZ != null) ScoringEngine.WEIGHT_HRV else 0.0) +
                (if (rhrZ != null) ScoringEngine.WEIGHT_RHR else 0.0) +
                (if (sleepZ != null) ScoringEngine.WEIGHT_SLEEP else 0.0)

        fun effectivePct(present: Boolean, nominal: Double): Int? {
            if (!present || activeWeight <= 0.0) return null
            return ((nominal / activeWeight) * 100.0).roundToInt()
        }

        val contributors = listOf(
            RecoveryContributor(
                label = "HRV",
                nominalWeightPct = (ScoringEngine.WEIGHT_HRV * 100).roundToInt(),
                effectiveWeightPct = effectivePct(hrvZ != null, ScoringEngine.WEIGHT_HRV),
                todayDisplay = hrvToday?.let { String.format(Locale.US, "%.0f ms", it) } ?: "—",
                baselineDisplay = hrvBase?.let {
                    String.format(Locale.US, "%.0f ± %.1f ms", it.mean, it.stdDev)
                },
                zScore = hrvZ,
                sampleCount = hrvValues.size,
                plainSummary = describeRecoveryHrv(hrvToday, hrvBase?.mean, hrvZ),
            ),
            RecoveryContributor(
                label = "Resting HR",
                nominalWeightPct = (ScoringEngine.WEIGHT_RHR * 100).roundToInt(),
                effectiveWeightPct = effectivePct(rhrZ != null, ScoringEngine.WEIGHT_RHR),
                todayDisplay = rhrToday?.let { String.format(Locale.US, "%.0f bpm", it) } ?: "—",
                baselineDisplay = rhrBase?.let {
                    String.format(Locale.US, "%.1f ± %.1f bpm", it.mean, it.stdDev)
                },
                zScore = rhrZ,
                sampleCount = rhrValues.size,
                plainSummary = describeRecoveryRhr(rhrToday, rhrBase?.mean, rhrZ),
            ),
            RecoveryContributor(
                label = "Sleep",
                nominalWeightPct = (ScoringEngine.WEIGHT_SLEEP * 100).roundToInt(),
                effectiveWeightPct = effectivePct(sleepZ != null, ScoringEngine.WEIGHT_SLEEP),
                todayDisplay = sleepToday?.let { UnitConverter.formatDurationMinutes(it.roundToInt()) } ?: "—",
                baselineDisplay = sleepBase?.let {
                    "Target ${UnitConverter.formatDurationMinutes(sleepTargetMinutes)} · avg ${
                        UnitConverter.formatDurationMinutes(it.mean.roundToInt())
                    }"
                },
                zScore = sleepZ,
                sampleCount = sleepValues.size,
                plainSummary = describeRecoverySleep(sleepToday?.roundToInt(), sleepTargetMinutes, sleepZ),
            ),
        )

        val score = today?.recoveryScore
        val takeaway = when {
            today == null && warmupRemaining > 0 ->
                "Sync your Health Connect history to start building your 7-day baseline before recovery scores unlock."
            warmupRemaining > 0 ->
                "Building your baseline: ${prior60.size} of ${RollingStats.MIN_WARMUP_DAYS} prior days collected ($warmupRemaining more needed to score recovery)."
            score == null ->
                "Waiting for today's HRV, resting heart rate, or sleep data to calculate recovery."
            score >= 67.0 ->
                "Your body looks well recovered compared with your recent 60-day baseline — a good day for higher intensity."
            score >= 34.0 ->
                "Your recovery is close to your typical baseline — steady training or moderate effort fits well today."
            else ->
                "Recovery signals are below your typical baseline — lighter activity and extra sleep may help you bounce back."
        }

        return RecoveryDetail(
            score = score,
            warmupDaysRemaining = warmupRemaining,
            baselineDaysCollected = prior60.size,
            sleepQualityZ = sleepQualityZ,
            takeaway = takeaway,
            contributors = contributors,
            recent7Days = last7Desc,
        )
    }

    private fun buildStrain(
        today: DailyMetricSnapshot?,
        prior60: List<DailyMetricSnapshot>,
        last7Desc: List<DailyMetricSnapshot>,
        warmupRemaining: Int,
    ): StrainDetail {
        val calValues = prior60.mapNotNull { it.activeCaloriesKcal?.takeIf { c -> c >= 0.0 } }
        val stepValues = prior60.mapNotNull { it.steps?.takeIf { s -> s >= 0L }?.toDouble() }
        val workoutValues = prior60.mapNotNull { it.workoutMinutes?.takeIf { w -> w >= 0 }?.toDouble() }

        val calBase = RollingStats.computeBaseline(calValues)
        val stepBase = RollingStats.computeBaseline(stepValues)
        val workoutBase = RollingStats.computeBaseline(workoutValues)

        val calToday = today?.activeCaloriesKcal
        val stepToday = today?.steps?.toDouble()
        val workoutToday = today?.workoutMinutes?.toDouble()

        val calScore = componentStrainScore(calToday, calBase?.percentile90)
        val stepScore = componentStrainScore(stepToday, stepBase?.percentile90)
        val workoutScore = componentStrainScore(workoutToday, workoutBase?.percentile90)

        val activeWeight =
            (if (calScore != null) ScoringEngine.STRAIN_WEIGHT_CALORIES else 0.0) +
                (if (stepScore != null) ScoringEngine.STRAIN_WEIGHT_STEPS else 0.0) +
                (if (workoutScore != null) ScoringEngine.STRAIN_WEIGHT_WORKOUT else 0.0)

        fun effectivePct(present: Boolean, nominal: Double): Int? {
            if (!present || activeWeight <= 0.0) return null
            return ((nominal / activeWeight) * 100.0).roundToInt()
        }

        val contributors = listOf(
            StrainContributor(
                label = "Active Calories",
                nominalWeightPct = (ScoringEngine.STRAIN_WEIGHT_CALORIES * 100).roundToInt(),
                effectiveWeightPct = effectivePct(calScore != null, ScoringEngine.STRAIN_WEIGHT_CALORIES),
                todayDisplay = calToday?.roundToInt()?.let { "$it kcal" } ?: "—",
                p90Display = calBase?.percentile90?.roundToInt()?.let { "$it kcal" },
                avg60dDisplay = calBase?.mean?.roundToInt()?.let { "$it kcal" },
                componentScore = calScore,
                plainSummary = describeStrainSignal(calScore, "Active burn"),
            ),
            StrainContributor(
                label = "Steps",
                nominalWeightPct = (ScoringEngine.STRAIN_WEIGHT_STEPS * 100).roundToInt(),
                effectiveWeightPct = effectivePct(stepScore != null, ScoringEngine.STRAIN_WEIGHT_STEPS),
                todayDisplay = today?.steps?.let { UnitConverter.formatNumber(it) } ?: "—",
                p90Display = stepBase?.percentile90?.roundToLong()?.let { UnitConverter.formatNumber(it) },
                avg60dDisplay = stepBase?.mean?.roundToLong()?.let { UnitConverter.formatNumber(it) },
                componentScore = stepScore,
                plainSummary = describeStrainSignal(stepScore, "Step count"),
            ),
            StrainContributor(
                label = "Workout Time",
                nominalWeightPct = (ScoringEngine.STRAIN_WEIGHT_WORKOUT * 100).roundToInt(),
                effectiveWeightPct = effectivePct(workoutScore != null, ScoringEngine.STRAIN_WEIGHT_WORKOUT),
                todayDisplay = today?.workoutMinutes?.let { UnitConverter.formatDurationMinutes(it) } ?: "—",
                p90Display = workoutBase?.percentile90?.roundToInt()?.let { UnitConverter.formatDurationMinutes(it) },
                avg60dDisplay = workoutBase?.mean?.roundToInt()?.let { UnitConverter.formatDurationMinutes(it) },
                componentScore = workoutScore,
                plainSummary = describeStrainSignal(workoutScore, "Workout minutes"),
            ),
        )

        val score = today?.strainScore
        val takeaway = when {
            today == null && warmupRemaining > 0 ->
                "Sync your activity history so Baseline can learn what a typical heavy day looks like for you."
            warmupRemaining > 0 ->
                "Still warming up: ${prior60.size} of ${RollingStats.MIN_WARMUP_DAYS} prior days collected ($warmupRemaining more needed to benchmark strain)."
            score == null ->
                "No movement data logged yet today to compare against your heavier days."
            score >= 75.0 ->
                "Today is a high-output day, close to or above your busiest days from the last 60 days."
            score >= 40.0 ->
                "Moderate training load so far — roughly in the middle of your usual daily output."
            else ->
                "Light day so far compared with your typical high-output days."
        }

        return StrainDetail(
            score = score,
            strainTarget = ScoringEngine.computeStrainTarget(today?.recoveryScore),
            warmupDaysRemaining = warmupRemaining,
            baselineDaysCollected = prior60.size,
            takeaway = takeaway,
            contributors = contributors,
            recent7Days = last7Desc,
        )
    }

    private fun componentStrainScore(today: Double?, p90: Double?): Double? {
        if (today == null || p90 == null || p90 <= 0.0) return null
        return ((today / p90) * 85.0).coerceIn(0.0, 100.0)
    }

    private fun buildSleep(
        today: DailyMetricSnapshot?,
        sleepDebt: SleepDebtSummary?,
        last7Desc: List<DailyMetricSnapshot>,
        targetMinutes: Int,
    ): SleepDetail {
        val summary = sleepDebt
        val takeaway = when {
            summary == null || summary.validDaysCount == 0 ->
                "No sleep nights recorded yet. Your target is ${UnitConverter.formatDurationMinutes(targetMinutes)} per night."
            summary.debtMinutes7d > 90 ->
                "You've built up ${UnitConverter.formatDurationMinutes(summary.debtMinutes7d)} of sleep debt over the past ${summary.validDaysCount} nights. Turning in earlier over the next few days can help catch up."
            summary.debtMinutes7d > 30 ->
                "You're slightly behind target (${UnitConverter.formatDurationMinutes(summary.debtMinutes7d)} debt over ${summary.validDaysCount} nights). One solid night should close most of the gap."
            summary.debtMinutes7d < -30 ->
                "You're ahead of your sleep goal with ${UnitConverter.formatDurationMinutes(abs(summary.debtMinutes7d))} of surplus across ${summary.validDaysCount} nights."
            else ->
                "You're right on pace with your ${UnitConverter.formatDurationMinutes(targetMinutes)} nightly sleep target."
        }

        return SleepDetail(
            today = today,
            summary = summary,
            takeaway = takeaway,
            recent7Nights = last7Desc,
        )
    }

    private fun buildHealthMonitorDetails(
        items: List<HealthMonitorItem>,
        prior60: List<DailyMetricSnapshot>,
        last7Desc: List<DailyMetricSnapshot>,
        weightUnit: WeightUnit,
    ): Map<HealthMonitorKind, HealthMonitorDetail> {
        val result = LinkedHashMap<HealthMonitorKind, HealthMonitorDetail>()
        for (item in items) {
            result[item.kind] = buildSingleMonitorDetail(item, prior60, last7Desc, weightUnit)
        }
        return result
    }

    private fun buildSingleMonitorDetail(
        item: HealthMonitorItem,
        prior60: List<DailyMetricSnapshot>,
        last7Desc: List<DailyMetricSnapshot>,
        weightUnit: WeightUnit,
    ): HealthMonitorDetail {
        var meanDisplay: String? = null
        var stdDisplay: String? = null
        var sampleCount = 0
        val recentValues: List<Pair<LocalDate, String>>

        when (item.kind) {
            HealthMonitorKind.HRV -> {
                val vals = prior60.mapNotNull { it.hrvRmssdMs }
                sampleCount = vals.size
                RollingStats.computeBaseline(vals)?.let {
                    meanDisplay = String.format(Locale.US, "%.0f ms", it.mean)
                    stdDisplay = String.format(Locale.US, "±%.1f ms", it.stdDev)
                }
                recentValues = last7Desc.mapNotNull { d ->
                    d.hrvRmssdMs?.let { d.date to String.format(Locale.US, "%.0f ms", it) }
                }
            }
            HealthMonitorKind.RHR -> {
                val vals = prior60.mapNotNull { it.restingHrBpm }
                sampleCount = vals.size
                RollingStats.computeBaseline(vals)?.let {
                    meanDisplay = String.format(Locale.US, "%.1f bpm", it.mean)
                    stdDisplay = String.format(Locale.US, "±%.1f bpm", it.stdDev)
                }
                recentValues = last7Desc.mapNotNull { d ->
                    d.restingHrBpm?.let { d.date to String.format(Locale.US, "%.0f bpm", it) }
                }
            }
            HealthMonitorKind.SLEEP -> {
                val vals = prior60.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }
                sampleCount = vals.size
                RollingStats.computeBaseline(vals)?.let {
                    meanDisplay = UnitConverter.formatDurationMinutes(it.mean.roundToInt())
                    stdDisplay = "±${UnitConverter.formatDurationMinutes(it.stdDev.roundToInt())}"
                }
                recentValues = last7Desc.mapNotNull { d ->
                    d.sleepMinutes?.takeIf { it > 0 }?.let {
                        d.date to UnitConverter.formatDurationMinutes(it)
                    }
                }
            }
            HealthMonitorKind.BLOOD_PRESSURE -> {
                val sysVals = prior60.mapNotNull { it.bpSystolicAvg }
                val diaVals = prior60.mapNotNull { it.bpDiastolicAvg }
                sampleCount = minOf(sysVals.size, diaVals.size)
                val sysBase = RollingStats.computeBaseline(sysVals)
                val diaBase = RollingStats.computeBaseline(diaVals)
                if (sysBase != null && diaBase != null) {
                    meanDisplay = "${sysBase.mean.roundToInt()}/${diaBase.mean.roundToInt()} mmHg"
                    stdDisplay = String.format(Locale.US, "±%.1f/%.1f", sysBase.stdDev, diaBase.stdDev)
                }
                recentValues = last7Desc.mapNotNull { d ->
                    val s = d.bpSystolicAvg
                    val dia = d.bpDiastolicAvg
                    if (s != null && dia != null) {
                        d.date to "${s.roundToInt()}/${dia.roundToInt()}"
                    } else {
                        null
                    }
                }
            }
            HealthMonitorKind.WEIGHT -> {
                val vals = prior60.mapNotNull { it.ewmaWeightKg ?: it.weightKg }
                sampleCount = vals.size
                RollingStats.computeBaseline(vals)?.let {
                    meanDisplay = UnitConverter.formatWeight(it.mean, weightUnit)
                    stdDisplay = String.format(
                        Locale.US,
                        "±%.1f %s",
                        UnitConverter.convertWeight(it.stdDev, weightUnit),
                        weightUnit.label,
                    )
                }
                recentValues = last7Desc.mapNotNull { d ->
                    (d.ewmaWeightKg ?: d.weightKg)?.let { d.date to UnitConverter.formatWeight(it, weightUnit) }
                }
            }
            HealthMonitorKind.SPO2 -> {
                val vals = prior60.mapNotNull { it.spo2Pct }
                sampleCount = vals.size
                RollingStats.computeBaseline(vals)?.let {
                    meanDisplay = String.format(Locale.US, "%.1f%%", it.mean)
                    stdDisplay = String.format(Locale.US, "±%.1f%%", it.stdDev)
                }
                recentValues = last7Desc.mapNotNull { d ->
                    d.spo2Pct?.let { d.date to String.format(Locale.US, "%.1f%%", it) }
                }
            }
            HealthMonitorKind.RESPIRATORY_RATE -> {
                val vals = prior60.mapNotNull { it.respiratoryRateBpm }
                sampleCount = vals.size
                RollingStats.computeBaseline(vals)?.let {
                    meanDisplay = String.format(Locale.US, "%.1f br/m", it.mean)
                    stdDisplay = String.format(Locale.US, "±%.1f br/m", it.stdDev)
                }
                recentValues = last7Desc.mapNotNull { d ->
                    d.respiratoryRateBpm?.let { d.date to String.format(Locale.US, "%.1f br/m", it) }
                }
            }
        }

        val takeaway = when (item.flag) {
            HealthFlagLevel.INSUFFICIENT_DATA ->
                "Still gathering enough readings to define your typical 60-day ${item.kind.label} range ($sampleCount/${RollingStats.MIN_WARMUP_DAYS} baseline days)."
            HealthFlagLevel.NORMAL ->
                "Within your typical 60-day ${item.kind.label} range."
            HealthFlagLevel.WATCH -> {
                val dir = if ((item.zScore ?: 0.0) >= 0.0) "above" else "below"
                "Slightly $dir your typical 60-day ${item.kind.label} range — worth keeping an eye on."
            }
            HealthFlagLevel.ALERT -> {
                val dir = if ((item.zScore ?: 0.0) >= 0.0) "above" else "below"
                "Noticeably $dir your usual 60-day ${item.kind.label} range compared with recent history."
            }
        }

        return HealthMonitorDetail(
            item = item,
            takeaway = takeaway,
            baselineMeanDisplay = meanDisplay,
            baselineStdDevDisplay = stdDisplay,
            sampleCount = sampleCount,
            recent7Days = recentValues,
        )
    }

    private fun buildWeight(
        weightSummary: WeightTrendSummary?,
        eligibleDesc: List<DailyMetricSnapshot>,
        weightUnit: WeightUnit,
    ): WeightDetail {
        val raw = weightSummary?.latestRawKg
        val ewma = weightSummary?.latestEwmaKg
        val rawMinusEwmaKg = if (raw != null && ewma != null) raw - ewma else null
        val recentWeighIns = eligibleDesc
            .filter { it.weightKg != null }
            .take(7)

        val takeaway = when {
            ewma == null ->
                "No weigh-ins recorded yet. Once you log a few days, Baseline will smooth out normal water-weight swings."
            weightSummary.weeklyRateKg != null -> {
                val rate = UnitConverter.convertWeight(weightSummary.weeklyRateKg, weightUnit)
                val absRate = abs(rate)
                val direction = when {
                    absRate < (if (weightUnit == WeightUnit.LBS) 0.15 else 0.07) -> "holding steady"
                    rate < 0.0 -> "trending down"
                    else -> "trending up"
                }
                val rateStr = String.format(Locale.US, "%.2f %s/wk", absRate, weightUnit.label)
                if (direction == "holding steady") {
                    "Your smoothed weight trend is $direction over the last two weeks."
                } else {
                    "Your smoothed weight trend is $direction at about $rateStr over the last two weeks."
                }
            }
            else ->
                "Smoothing has started — log weigh-ins across at least 7 days to unlock your weekly rate of change."
        }

        return WeightDetail(
            summary = weightSummary,
            rawMinusEwmaKg = rawMinusEwmaKg,
            takeaway = takeaway,
            recentWeighIns = recentWeighIns,
        )
    }

    private fun buildBloodPressure(
        today: DailyMetricSnapshot?,
        bpSummary: BloodPressureSummary?,
        eligibleDesc: List<DailyMetricSnapshot>,
        referenceDate: LocalDate,
    ): BloodPressureDetail {
        val window7Start = referenceDate.minusDays(6)
        val window30Start = referenceDate.minusDays(29)

        val days7 = eligibleDesc.filter { !it.date.isBefore(window7Start) }
        val days30 = eligibleDesc.filter { !it.date.isBefore(window30Start) }

        val am7 = averagePair(days7, { it.bpAmSystolicAvg }, { it.bpAmDiastolicAvg })
        val pm7 = averagePair(days7, { it.bpPmSystolicAvg }, { it.bpPmDiastolicAvg })
        val am30 = averagePair(days30, { it.bpAmSystolicAvg }, { it.bpAmDiastolicAvg })
        val pm30 = averagePair(days30, { it.bpPmSystolicAvg }, { it.bpPmDiastolicAvg })

        val recentReadings = eligibleDesc
            .filter { it.bpSystolicAvg != null && it.bpDiastolicAvg != null }
            .take(7)

        val takeaway = when {
            bpSummary == null || bpSummary.zone == null ->
                "No blood pressure readings synced yet. Once readings appear, Baseline groups your 7-day and 30-day averages by AHA category."
            bpSummary.readings7d > 0 ->
                "Your 7-day average (${bpSummary.readings7d} ${if (bpSummary.readings7d == 1) "reading" else "readings"}) falls in the AHA ${bpSummary.zone.label} range."
            else ->
                "No readings in the past 7 days. Your 30-day average falls in the AHA ${bpSummary.zone.label} range."
        }

        return BloodPressureDetail(
            today = today,
            summary = bpSummary,
            takeaway = takeaway,
            amAvg7d = am7,
            pmAvg7d = pm7,
            amAvg30d = am30,
            pmAvg30d = pm30,
            recentReadings = recentReadings,
        )
    }

    private fun averagePair(
        days: List<DailyMetricSnapshot>,
        sysSelector: (DailyMetricSnapshot) -> Double?,
        diaSelector: (DailyMetricSnapshot) -> Double?,
    ): Pair<Double, Double>? {
        val pairs = days.mapNotNull { day ->
            val sys = sysSelector(day)
            val dia = diaSelector(day)
            if (sys != null && dia != null) sys to dia else null
        }
        if (pairs.isEmpty()) return null
        val avgSys = pairs.map { it.first }.average()
        val avgDia = pairs.map { it.second }.average()
        return avgSys to avgDia
    }

    private fun buildActivity(
        today: DailyMetricSnapshot?,
        prior60: List<DailyMetricSnapshot>,
        last7Desc: List<DailyMetricSnapshot>,
        activeHourStepThreshold: Int,
    ): ActivityDetail {
        val steps7 = last7Desc.mapNotNull { it.steps }
        val workouts7 = last7Desc.mapNotNull { it.workoutMinutes }
        val activeCal7 = last7Desc.mapNotNull { it.activeCaloriesKcal }
        val activeHours7 = last7Desc.mapNotNull { it.activeHours }
        val activeHours60 = prior60.mapNotNull { it.activeHours }
        val longestSit7 = last7Desc.mapNotNull { it.longestSedentaryMinutes }

        val avg7Steps = steps7.takeIf { it.isNotEmpty() }?.average()?.roundToLong()
        val avg7Workouts = workouts7.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avg7ActiveCal = activeCal7.takeIf { it.isNotEmpty() }?.average()
        val avg7ActiveHours = activeHours7.takeIf { it.isNotEmpty() }?.average()
        val avg60ActiveHours = activeHours60.takeIf { it.isNotEmpty() }?.average()
        val avg7LongestSit = longestSit7.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

        val p90Steps = RollingStats.computeBaseline(prior60.mapNotNull { it.steps?.toDouble() })
            ?.percentile90?.roundToLong()
        val p90Workouts = RollingStats.computeBaseline(prior60.mapNotNull { it.workoutMinutes?.toDouble() })
            ?.percentile90?.roundToInt()
        val p90ActiveCal = RollingStats.computeBaseline(prior60.mapNotNull { it.activeCaloriesKcal })
            ?.percentile90

        val todaySteps = today?.steps
        val todayActiveHours = today?.activeHours
        val todayLongestSit = today?.longestSedentaryMinutes
        val baseTakeaway = when {
            todaySteps == null && avg7Steps == null ->
                "No steps or workout records synced yet. Activity totals will appear here as Health Connect updates."
            todaySteps != null && avg7Steps != null && avg7Steps > 0L -> {
                val pctDiff = (((todaySteps - avg7Steps).toDouble() / avg7Steps.toDouble()) * 100.0).roundToInt()
                when {
                    pctDiff >= 15 -> "You're ${pctDiff}% ahead of your 7-day step average today."
                    pctDiff <= -15 -> "You're ${abs(pctDiff)}% below your 7-day step average so far today."
                    else -> "Your step count today is right around your 7-day average."
                }
            }
            todaySteps != null ->
                "You've logged ${UnitConverter.formatNumber(todaySteps)} steps so far today."
            else ->
                "Averaging ${UnitConverter.formatNumber(avg7Steps ?: 0L)} steps per day across recent logs."
        }
        val takeaway = when {
            todayLongestSit != null && todayLongestSit >= 180 &&
                ((today?.workoutMinutes ?: 0) >= 20 || (todaySteps ?: 0L) >= 8_000L) ->
                "$baseTakeaway Despite solid total output, your longest sitting stretch reached ${UnitConverter.formatDurationMinutes(todayLongestSit)}."
            todayActiveHours != null && avg60ActiveHours != null && todayActiveHours >= avg60ActiveHours + 1.5 ->
                "$baseTakeaway Steady movement across $todayActiveHours active hours (above your ${String.format(Locale.US, "%.1f", avg60ActiveHours)} hr baseline)."
            else -> baseTakeaway
        }

        return ActivityDetail(
            today = today,
            takeaway = takeaway,
            avg7dSteps = avg7Steps,
            p90Steps60d = p90Steps,
            avg7dWorkoutMinutes = avg7Workouts,
            p90WorkoutMinutes60d = p90Workouts,
            avg7dActiveCaloriesKcal = avg7ActiveCal,
            p90ActiveCalories60d = p90ActiveCal,
            activeHoursToday = todayActiveHours,
            avg7dActiveHours = avg7ActiveHours,
            avg60dActiveHours = avg60ActiveHours,
            longestSedentaryMinutesToday = todayLongestSit,
            avg7dLongestSedentaryMinutes = avg7LongestSit,
            hourlyStepsToday = MovementRhythmHelper.decodeHourlyStepsCsv(today?.hourlyStepsCsv),
            hourlyWorkoutMaskToday = today?.hourlyWorkoutMask ?: 0,
            activeHourStepThreshold = MovementRhythmHelper.sanitizeThreshold(activeHourStepThreshold),
            nutritionCaloriesToday = today?.nutritionCaloriesKcal?.takeIf { it > 0.0 },
            alcoholDrinksToday = today?.alcoholDrinks?.takeIf { it > 0.0 },
            recent7Days = last7Desc,
        )
    }

    private fun buildNutrition(
        today: DailyMetricSnapshot?,
        last7Desc: List<DailyMetricSnapshot>,
    ): NutritionDetail {
        val cals = last7Desc.mapNotNull { it.nutritionCaloriesKcal }
        val pro = last7Desc.mapNotNull { it.nutritionProteinGrams }
        val carbs = last7Desc.mapNotNull { it.nutritionCarbsGrams }
        val fat = last7Desc.mapNotNull { it.nutritionFatGrams }
        val caf = last7Desc.mapNotNull { it.caffeineMg }

        val avgCals = cals.takeIf { it.isNotEmpty() }?.average()
        val avgPro = pro.takeIf { it.isNotEmpty() }?.average()
        val avgCarbs = carbs.takeIf { it.isNotEmpty() }?.average()
        val avgFat = fat.takeIf { it.isNotEmpty() }?.average()
        val avgCaf = caf.takeIf { it.isNotEmpty() }?.average()

        val takeaway = when {
            today?.nutritionCaloriesKcal != null && avgCals != null -> {
                val delta = (today.nutritionCaloriesKcal - avgCals).roundToInt()
                val dir = if (delta >= 0) "above" else "below"
                "Logged ${today.nutritionCaloriesKcal.roundToInt()} kcal today (${abs(delta)} kcal $dir your 7-day average)."
            }
            today?.caffeineMg != null ->
                "Logged ${today.caffeineMg.roundToInt()} mg caffeine today."
            avgCals != null ->
                "Averaging ${avgCals.roundToInt()} kcal/day across your recent nutrition logs."
            else ->
                "No nutrition or macro entries synced yet."
        }

        return NutritionDetail(
            today = today,
            takeaway = takeaway,
            avg7dCalories = avgCals,
            avg7dProtein = avgPro,
            avg7dCarbs = avgCarbs,
            avg7dFat = avgFat,
            avg7dCaffeine = avgCaf,
            recent7Days = last7Desc.filter {
                it.nutritionCaloriesKcal != null ||
                    it.nutritionProteinGrams != null ||
                    it.nutritionCarbsGrams != null ||
                    it.nutritionFatGrams != null ||
                    it.caffeineMg != null
            },
        )
    }

    private fun describeRecoveryHrv(today: Double?, mean: Double?, z: Double?): String = when {
        today == null -> "No HRV reading today"
        mean == null || z == null -> "Gathering 60d baseline"
        z >= 0.5 -> "Above typical baseline"
        z <= -0.5 -> "Below typical baseline"
        else -> "Near typical baseline"
    }

    private fun describeRecoveryRhr(today: Double?, mean: Double?, invertedZ: Double?): String = when {
        today == null -> "No resting HR today"
        mean == null || invertedZ == null -> "Gathering 60d baseline"
        invertedZ >= 0.5 -> "Lower than usual (favorable)"
        invertedZ <= -0.5 -> "Higher than usual"
        else -> "Near typical baseline"
    }

    private fun describeRecoverySleep(todayMin: Int?, targetMin: Int, z: Double?): String = when {
        todayMin == null -> "No sleep logged"
        z == null -> "Gathering 60d baseline"
        todayMin >= targetMin + 15 -> "Above sleep target"
        todayMin <= targetMin - 15 -> "Short of sleep target"
        else -> "Close to sleep target"
    }

    private fun describeStrainSignal(score: Double?, label: String): String = when {
        score == null -> "No data or baseline yet"
        score >= 85.0 -> "$label is at or above your top days"
        score >= 50.0 -> "$label is moderately high today"
        else -> "$label is light so far"
    }
}
