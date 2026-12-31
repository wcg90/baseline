package com.baseline.app.domain.scoring

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.BloodPressureSummary
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.model.StrainTargetBand
import com.baseline.app.domain.model.StrainTargetZone
import com.baseline.app.domain.model.WeightUnit
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

object ScoringEngine {
    const val WEIGHT_HRV = 0.45
    const val WEIGHT_RHR = 0.35
    const val WEIGHT_SLEEP = 0.20

    const val STRAIN_WEIGHT_CALORIES = 0.45
    const val STRAIN_WEIGHT_STEPS = 0.30
    const val STRAIN_WEIGHT_WORKOUT = 0.25

    const val RECOVERY_CENTER = 70.0
    const val RECOVERY_Z_SCALE = 15.0

    const val WATCH_THRESHOLD_SD = 1.5
    const val ALERT_THRESHOLD_SD = 2.0

    /**
     * Computes Recovery Score (0–100), centered at 70 when at baseline average.
     * Enforces minimum 7-day warm-up before surfacing scores.
     * Gracefully re-weights remaining signals when a metric is missing.
     */
    fun computeRecoveryScore(
        today: DailyMetricSnapshot,
        prior60Days: List<DailyMetricSnapshot>,
        sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
    ): Double? {
        if (prior60Days.size < RollingStats.MIN_WARMUP_DAYS) return null

        val hrvBaseline = RollingStats.computeBaseline(prior60Days.mapNotNull { it.hrvRmssdMs })
        val rhrBaseline = RollingStats.computeBaseline(prior60Days.mapNotNull { it.restingHrBpm })
        val sleepBaseline = RollingStats.computeBaseline(
            prior60Days.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() },
        )

        var weightedSum = 0.0
        var totalWeight = 0.0

        val hrvToday = today.hrvRmssdMs
        if (hrvToday != null && hrvBaseline != null) {
            val sigma = max(hrvBaseline.stdDev, 1.0)
            val z = (hrvToday - hrvBaseline.mean) / sigma
            weightedSum += WEIGHT_HRV * z
            totalWeight += WEIGHT_HRV
        }

        val rhrToday = today.restingHrBpm
        if (rhrToday != null && rhrBaseline != null) {
            val sigma = max(rhrBaseline.stdDev, 0.5)
            // Lower RHR is better, so invert sign.
            val z = -(rhrToday - rhrBaseline.mean) / sigma
            weightedSum += WEIGHT_RHR * z
            totalWeight += WEIGHT_RHR
        }

        val sleepToday = today.sleepMinutes?.takeIf { it > 0 }?.toDouble()
        if (sleepToday != null && sleepBaseline != null) {
            val sigma = max(sleepBaseline.stdDev, 30.0)
            val durationZ = (sleepToday - sleepTargetMinutes.toDouble()) / sigma
            val qualityZ = computeSleepQualityZ(today, prior60Days)
            val z = if (qualityZ != null) {
                0.65 * durationZ + 0.35 * qualityZ
            } else {
                durationZ
            }
            weightedSum += WEIGHT_SLEEP * z
            totalWeight += WEIGHT_SLEEP
        }

        if (totalWeight <= 0.0) return null
        val compositeZ = weightedSum / totalWeight
        return (RECOVERY_CENTER + RECOVERY_Z_SCALE * compositeZ).coerceIn(0.0, 100.0)
    }

    /**
     * Computes a z-score for sleep quality blending sleep efficiency (%) and
     * restorative share ((REM + Deep) / total sleep %) when stage data exists.
     * Falls back to population benchmarks (eff 85±5%, restorative 40±8%) until
     * 7 prior days of personal history accumulate.
     */
    fun computeSleepQualityZ(
        today: DailyMetricSnapshot,
        prior60Days: List<DailyMetricSnapshot>,
    ): Double? {
        val zParts = ArrayList<Double>(2)

        val effToday = today.sleepEfficiencyPct?.takeIf { it in 1.0..100.0 }
        if (effToday != null) {
            val effHistory = prior60Days.mapNotNull { it.sleepEfficiencyPct?.takeIf { e -> e in 1.0..100.0 } }
            val effBase = RollingStats.computeBaseline(effHistory)
            val z = if (effBase != null) {
                (effToday - effBase.mean) / max(effBase.stdDev, 3.0)
            } else {
                (effToday - 85.0) / 5.0
            }
            zParts.add(z.coerceIn(-3.0, 3.0))
        }

        val restToday = restorativePct(today)
        if (restToday != null) {
            val restHistory = prior60Days.mapNotNull(::restorativePct)
            val restBase = RollingStats.computeBaseline(restHistory)
            val z = if (restBase != null) {
                (restToday - restBase.mean) / max(restBase.stdDev, 4.0)
            } else {
                (restToday - 40.0) / 8.0
            }
            zParts.add(z.coerceIn(-3.0, 3.0))
        }

        return if (zParts.isNotEmpty()) zParts.average() else null
    }

    fun restorativePct(snapshot: DailyMetricSnapshot): Double? {
        val total = snapshot.sleepMinutes?.takeIf { it > 0 } ?: return null
        val rem = snapshot.sleepRemMinutes ?: return null
        val deep = snapshot.sleepDeepMinutes ?: return null
        return (((rem + deep).toDouble() / total.toDouble()) * 100.0).coerceIn(0.0, 100.0)
    }

    fun computeStrainTarget(recoveryScore: Double?): StrainTargetBand? {
        val rec = recoveryScore ?: return null
        return when {
            rec >= 67.0 -> StrainTargetBand(65, 90, StrainTargetZone.HIGH, "65–90 · Push")
            rec >= 34.0 -> StrainTargetBand(40, 65, StrainTargetZone.MODERATE, "40–65 · Steady")
            else -> StrainTargetBand(10, 40, StrainTargetZone.RECOVERY, "10–40 · Light")
        }
    }

    /**
     * Computes Strain Score (0–100) by normalizing active calories, steps, and workout minutes
     * against the user's 60-day 90th-percentile day (where hitting p90 scores ~85).
     */
    fun computeStrainScore(
        today: DailyMetricSnapshot,
        prior60Days: List<DailyMetricSnapshot>,
    ): Double? {
        if (prior60Days.size < RollingStats.MIN_WARMUP_DAYS) return null

        val calBaseline = RollingStats.computeBaseline(
            prior60Days.mapNotNull { it.activeCaloriesKcal?.takeIf { c -> c >= 0.0 } },
        )
        val stepsBaseline = RollingStats.computeBaseline(
            prior60Days.mapNotNull { it.steps?.takeIf { s -> s >= 0L }?.toDouble() },
        )
        val workoutBaseline = RollingStats.computeBaseline(
            prior60Days.mapNotNull { it.workoutMinutes?.takeIf { w -> w >= 0 }?.toDouble() },
        )

        var weightedSum = 0.0
        var totalWeight = 0.0

        val calToday = today.activeCaloriesKcal
        val calP90 = calBaseline?.percentile90
        if (calToday != null && calP90 != null && calP90 > 0.0) {
            weightedSum += STRAIN_WEIGHT_CALORIES * ((calToday / calP90) * 85.0).coerceIn(0.0, 100.0)
            totalWeight += STRAIN_WEIGHT_CALORIES
        }

        val stepsToday = today.steps?.toDouble()
        val stepsP90 = stepsBaseline?.percentile90
        if (stepsToday != null && stepsP90 != null && stepsP90 > 0.0) {
            weightedSum += STRAIN_WEIGHT_STEPS * ((stepsToday / stepsP90) * 85.0).coerceIn(0.0, 100.0)
            totalWeight += STRAIN_WEIGHT_STEPS
        }

        val workoutToday = today.workoutMinutes?.toDouble()
        val workoutP90 = workoutBaseline?.percentile90
        if (workoutToday != null && workoutP90 != null && workoutP90 > 0.0) {
            weightedSum += STRAIN_WEIGHT_WORKOUT * ((workoutToday / workoutP90) * 85.0).coerceIn(0.0, 100.0)
            totalWeight += STRAIN_WEIGHT_WORKOUT
        }

        if (totalWeight <= 0.0) return null
        return (weightedSum / totalWeight).coerceIn(0.0, 100.0)
    }

    /**
     * Evaluates HRV, RHR, Sleep, Blood Pressure, Weight, and (when present) SpO2 & Respiratory Rate
     * against their 60-day baselines. `< 1.5 SD` = Normal, `1.5–2.0 SD` = Watch, `> 2.0 SD` = Alert.
     */
    fun computeHealthMonitor(
        today: DailyMetricSnapshot,
        prior60Days: List<DailyMetricSnapshot>,
        weightUnit: WeightUnit = WeightUnit.LBS,
    ): List<HealthMonitorItem> {
        val items = mutableListOf(
            evaluateScalar(
                kind = HealthMonitorKind.HRV,
                todayValue = today.hrvRmssdMs,
                historyValues = prior60Days.mapNotNull { it.hrvRmssdMs },
                minSigma = 1.0,
                formatValue = { String.format(Locale.US, "%.0f ms", it) },
                formatDelta = { UnitConverter.formatSigned(it, 0, "ms") },
            ),
            evaluateScalar(
                kind = HealthMonitorKind.RHR,
                todayValue = today.restingHrBpm,
                historyValues = prior60Days.mapNotNull { it.restingHrBpm },
                minSigma = 0.5,
                formatValue = { String.format(Locale.US, "%.0f bpm", it) },
                formatDelta = { UnitConverter.formatSigned(it, 0, "bpm") },
            ),
            evaluateScalar(
                kind = HealthMonitorKind.SLEEP,
                todayValue = today.sleepMinutes?.takeIf { it > 0 }?.toDouble(),
                historyValues = prior60Days.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() },
                minSigma = 15.0,
                formatValue = { UnitConverter.formatDurationMinutes(it.roundToInt()) },
                formatDelta = { delta ->
                    val sign = if (delta >= 0.0) "+" else "-"
                    "$sign${UnitConverter.formatDurationMinutes(abs(delta).roundToInt())}"
                },
            ),
            evaluateBloodPressure(today, prior60Days),
            evaluateScalar(
                kind = HealthMonitorKind.WEIGHT,
                todayValue = today.ewmaWeightKg ?: today.weightKg,
                historyValues = prior60Days.mapNotNull { it.ewmaWeightKg ?: it.weightKg },
                minSigma = 0.2,
                formatValue = { UnitConverter.formatWeight(it, weightUnit) },
                formatDelta = { deltaKg ->
                    UnitConverter.formatSignedWeightDelta(deltaKg, weightUnit, 1)
                },
            ),
        )

        if (today.spo2Pct != null || prior60Days.any { it.spo2Pct != null }) {
            items.add(
                evaluateScalar(
                    kind = HealthMonitorKind.SPO2,
                    todayValue = today.spo2Pct,
                    historyValues = prior60Days.mapNotNull { it.spo2Pct },
                    minSigma = 0.5,
                    formatValue = { String.format(Locale.US, "%.1f%%", it) },
                    formatDelta = { UnitConverter.formatSigned(it, 1, "%") },
                ),
            )
        }
        if (today.respiratoryRateBpm != null || prior60Days.any { it.respiratoryRateBpm != null }) {
            items.add(
                evaluateScalar(
                    kind = HealthMonitorKind.RESPIRATORY_RATE,
                    todayValue = today.respiratoryRateBpm,
                    historyValues = prior60Days.mapNotNull { it.respiratoryRateBpm },
                    minSigma = 0.5,
                    formatValue = { String.format(Locale.US, "%.1f br/m", it) },
                    formatDelta = { UnitConverter.formatSigned(it, 1, "br/m") },
                ),
            )
        }
        return sortHealthMonitorBySeverity(items)
    }

    fun sortHealthMonitorBySeverity(items: List<HealthMonitorItem>): List<HealthMonitorItem> =
        items.sortedWith(
            compareBy<HealthMonitorItem>(
                { flagSeverityRank(it.flag) },
                {
                    if (it.flag == HealthFlagLevel.ALERT || it.flag == HealthFlagLevel.WATCH) {
                        -(it.zScore?.takeIf { z -> z.isFinite() }?.let(::abs) ?: -1.0)
                    } else {
                        0.0
                    }
                },
                { it.kind.ordinal },
            ),
        )

    private fun flagSeverityRank(flag: HealthFlagLevel): Int = when (flag) {
        HealthFlagLevel.ALERT -> 0
        HealthFlagLevel.WATCH -> 1
        HealthFlagLevel.NORMAL -> 2
        HealthFlagLevel.INSUFFICIENT_DATA -> 3
    }

    private fun evaluateScalar(
        kind: HealthMonitorKind,
        todayValue: Double?,
        historyValues: List<Double>,
        minSigma: Double,
        formatValue: (Double) -> String,
        formatDelta: (Double) -> String,
    ): HealthMonitorItem {
        val displayValue = todayValue?.let(formatValue)
        val baseline = RollingStats.computeBaseline(historyValues)
        if (todayValue == null || baseline == null) {
            return HealthMonitorItem(
                kind = kind,
                flag = HealthFlagLevel.INSUFFICIENT_DATA,
                zScore = null,
                currentValueDisplay = displayValue,
                deltaDisplay = null,
            )
        }
        val sigma = max(baseline.stdDev, minSigma)
        val delta = todayValue - baseline.mean
        val z = delta / sigma
        return HealthMonitorItem(
            kind = kind,
            flag = flagForZScore(abs(z)),
            zScore = z,
            currentValueDisplay = displayValue,
            deltaDisplay = formatDelta(delta),
        )
    }

    private fun evaluateBloodPressure(
        today: DailyMetricSnapshot,
        prior60Days: List<DailyMetricSnapshot>,
    ): HealthMonitorItem {
        val sys = today.bpSystolicAvg
        val dia = today.bpDiastolicAvg
        val displayValue = if (sys != null && dia != null) {
            "${sys.roundToInt()}/${dia.roundToInt()}"
        } else {
            null
        }
        val sysBaseline = RollingStats.computeBaseline(prior60Days.mapNotNull { it.bpSystolicAvg })
        val diaBaseline = RollingStats.computeBaseline(prior60Days.mapNotNull { it.bpDiastolicAvg })
        if (sys == null || dia == null || sysBaseline == null || diaBaseline == null) {
            return HealthMonitorItem(
                kind = HealthMonitorKind.BLOOD_PRESSURE,
                flag = HealthFlagLevel.INSUFFICIENT_DATA,
                zScore = null,
                currentValueDisplay = displayValue,
                deltaDisplay = null,
            )
        }
        val sysZ = (sys - sysBaseline.mean) / max(sysBaseline.stdDev, 2.0)
        val diaZ = (dia - diaBaseline.mean) / max(diaBaseline.stdDev, 2.0)
        val dominantZ = if (abs(sysZ) >= abs(diaZ)) sysZ else diaZ
        val sysDelta = sys - sysBaseline.mean
        val diaDelta = dia - diaBaseline.mean
        return HealthMonitorItem(
            kind = HealthMonitorKind.BLOOD_PRESSURE,
            flag = flagForZScore(max(abs(sysZ), abs(diaZ))),
            zScore = dominantZ,
            currentValueDisplay = displayValue,
            deltaDisplay = "${UnitConverter.formatSigned(sysDelta, 0)}/${UnitConverter.formatSigned(diaDelta, 0)}",
        )
    }

    fun flagForZScore(absZ: Double): HealthFlagLevel {
        return when {
            absZ > ALERT_THRESHOLD_SD -> HealthFlagLevel.ALERT
            absZ >= WATCH_THRESHOLD_SD -> HealthFlagLevel.WATCH
            else -> HealthFlagLevel.NORMAL
        }
    }

    /**
     * Classifies blood pressure per American Heart Association (AHA) categories.
     */
    fun classifyBloodPressure(systolic: Double, diastolic: Double): AhaBloodPressureZone {
        return when {
            systolic > 180.0 || diastolic > 120.0 -> AhaBloodPressureZone.CRISIS
            systolic >= 140.0 || diastolic >= 90.0 -> AhaBloodPressureZone.STAGE_2
            systolic >= 130.0 || diastolic >= 80.0 -> AhaBloodPressureZone.STAGE_1
            systolic >= 120.0 && diastolic < 80.0 -> AhaBloodPressureZone.ELEVATED
            else -> AhaBloodPressureZone.NORMAL
        }
    }

    fun summarizeBloodPressure(
        daysSortedAsc: List<DailyMetricSnapshot>,
        referenceDate: LocalDate? = daysSortedAsc.lastOrNull()?.date,
    ): BloodPressureSummary {
        if (referenceDate == null) {
            return BloodPressureSummary(null, null, 0, null, null, 0, null)
        }
        val window7Start = referenceDate.minusDays(6)
        val window30Start = referenceDate.minusDays(29)

        val days7 = daysSortedAsc.filter {
            !it.date.isBefore(window7Start) && !it.date.isAfter(referenceDate) &&
                it.bpSystolicAvg != null && it.bpDiastolicAvg != null
        }
        val days30 = daysSortedAsc.filter {
            !it.date.isBefore(window30Start) && !it.date.isAfter(referenceDate) &&
                it.bpSystolicAvg != null && it.bpDiastolicAvg != null
        }

        val (sys7, dia7, count7) = weightedBpAverage(days7)
        val (sys30, dia30, count30) = weightedBpAverage(days30)

        val zone = when {
            sys7 != null && dia7 != null -> classifyBloodPressure(sys7, dia7)
            sys30 != null && dia30 != null -> classifyBloodPressure(sys30, dia30)
            else -> null
        }

        return BloodPressureSummary(
            avg7dSystolic = sys7,
            avg7dDiastolic = dia7,
            readings7d = count7,
            avg30dSystolic = sys30,
            avg30dDiastolic = dia30,
            readings30d = count30,
            zone = zone,
        )
    }

    private fun weightedBpAverage(days: List<DailyMetricSnapshot>): Triple<Double?, Double?, Int> {
        if (days.isEmpty()) return Triple(null, null, 0)
        var sysWeighted = 0.0
        var diaWeighted = 0.0
        var totalWeight = 0
        for (day in days) {
            val sys = day.bpSystolicAvg ?: continue
            val dia = day.bpDiastolicAvg ?: continue
            val weight = (day.bpReadingCount ?: 1).coerceAtLeast(1)
            sysWeighted += sys * weight
            diaWeighted += dia * weight
            totalWeight += weight
        }
        return if (totalWeight > 0) {
            Triple(sysWeighted / totalWeight, diaWeighted / totalWeight, totalWeight)
        } else {
            Triple(null, null, 0)
        }
    }

    /**
     * Recomputes EWMA weight, Recovery Score, and Strain Score across the chronological history
     * using strictly prior 60-day windows for each date.
     */
    fun recomputeSeries(
        sortedDays: List<DailyMetricSnapshot>,
        sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
    ): List<DailyMetricSnapshot> {
        val chronological = sortedDays.sortedBy { it.date }
        val ewmaByDate = WeightEwmaCalculator.computeEwmaSeries(
            chronological.map { it.date to it.weightKg },
        )

        val updated = ArrayList<DailyMetricSnapshot>(chronological.size)
        for (index in chronological.indices) {
            val day = chronological[index]
            val windowStart = day.date.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
            val prior60 = chronological
                .subList(0, index)
                .filter { !it.date.isBefore(windowStart) }
            val ewma = ewmaByDate[day.date]
            val withEwma = day.copy(ewmaWeightKg = ewma)
            val recovery = computeRecoveryScore(
                today = withEwma,
                prior60Days = prior60,
                sleepTargetMinutes = sleepTargetMinutes,
            )
            val strain = computeStrainScore(
                today = withEwma,
                prior60Days = prior60,
            )
            updated.add(
                withEwma.copy(
                    recoveryScore = recovery,
                    strainScore = strain,
                    ewmaWeightKg = ewma,
                ),
            )
        }
        return updated
    }
}
