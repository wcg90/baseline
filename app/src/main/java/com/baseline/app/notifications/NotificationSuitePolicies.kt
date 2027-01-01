package com.baseline.app.notifications

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.WeeklyRecapInsight
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object WeeklyRecapPolicy {
    const val MIN_HOUR = 9

    fun isoWeekKey(date: LocalDate): String {
        val wf = WeekFields.ISO
        val week = date.get(wf.weekOfWeekBasedYear())
        val year = date.get(wf.weekBasedYear())
        return String.format(Locale.US, "%04d-W%02d", year, week)
    }

    fun shouldSendRecap(
        enabled: Boolean,
        hasNotificationPermission: Boolean,
        nowLocalDateTime: LocalDateTime,
        lastWeeklyRecapWeekIso: String?,
    ): Boolean {
        if (!enabled || !hasNotificationPermission) return false
        if (nowLocalDateTime.dayOfWeek != DayOfWeek.SUNDAY) return false
        if (nowLocalDateTime.hour < MIN_HOUR) return false
        val currentWeek = isoWeekKey(nowLocalDateTime.toLocalDate())
        return lastWeeklyRecapWeekIso != currentWeek
    }

    fun buildRecapContent(
        daysSortedAsc: List<DailyMetricSnapshot>,
        referenceDate: LocalDate,
        sleepTargetMinutes: Int = SleepDebtCalculator.DEFAULT_TARGET_MINUTES,
        weightUnit: WeightUnit = WeightUnit.LBS,
        aiInsight: WeeklyRecapInsight? = null,
    ): Pair<String, String> {
        val weekStart = referenceDate.minusDays(6)
        val week = daysSortedAsc.filter {
            !it.date.isBefore(weekStart) && !it.date.isAfter(referenceDate)
        }
        val avgRec = week.mapNotNull { it.recoveryScore }.takeIf { it.isNotEmpty() }?.average()
        val avgSleep = week.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 }?.toDouble() }
            .takeIf { it.isNotEmpty() }?.average()
        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = daysSortedAsc.filter { !it.date.isAfter(referenceDate) },
            targetMinutes = sleepTargetMinutes,
        )
        val weightSummary = WeightEwmaCalculator.summarize(daysSortedAsc, referenceDate)
        val bpSummary = ScoringEngine.summarizeBloodPressure(daysSortedAsc, referenceDate)

        val parts = buildList {
            avgRec?.let { add("Avg Recovery ${it.roundToInt()}%") }
            avgSleep?.let { add("Sleep ${UnitConverter.formatDurationMinutes(it.roundToInt())}/night") }
            if (sleepDebt.validDaysCount > 0 && abs(sleepDebt.debtMinutes7d) > 20) {
                val label = if (sleepDebt.debtMinutes7d > 0) "debt" else "surplus"
                add("${UnitConverter.formatDurationMinutes(abs(sleepDebt.debtMinutes7d))} $label")
            }
            weightSummary.weeklyRateKg?.let {
                add("Weight ${UnitConverter.formatWeeklyWeightRate(it, weightUnit)}")
            }
            if (bpSummary.avg7dSystolic != null && bpSummary.avg7dDiastolic != null) {
                add("BP ${bpSummary.avg7dSystolic.roundToInt()}/${bpSummary.avg7dDiastolic.roundToInt()}")
            }
        }
        val metricsBody = parts.joinToString(" · ").ifEmpty { "Open Baseline to review your week." }
        if (aiInsight == null) {
            return "Weekly Recap · Baseline" to metricsBody
        }
        val enriched = buildString {
            appendLine(aiInsight.headline.trim())
            appendLine(aiInsight.summary.trim())
            appendLine("Focus: ${aiInsight.nextWeekFocus.trim()}")
            append(metricsBody)
        }
        return "Weekly Recap · Baseline" to enriched
    }
}

object HealthAlertPolicy {

    fun findAlertReasons(
        today: DailyMetricSnapshot?,
        healthMonitor: List<HealthMonitorItem>,
    ): List<String> {
        if (today == null) return emptyList()
        val reasons = mutableListOf<String>()

        healthMonitor
            .filter { it.flag == HealthFlagLevel.ALERT }
            .forEach { item ->
                val detail = item.deltaDisplay?.let { " ($it)" }.orEmpty()
                reasons.add("${item.kind.label} >2σ$detail")
            }

        val sys = today.bpSystolicAvg
        val dia = today.bpDiastolicAvg
        if (sys != null && dia != null) {
            val zone = ScoringEngine.classifyBloodPressure(sys, dia)
            if (zone == AhaBloodPressureZone.STAGE_2 || zone == AhaBloodPressureZone.CRISIS) {
                reasons.add("BP ${sys.roundToInt()}/${dia.roundToInt()} (${zone.label})")
            }
        }
        return reasons
    }

    fun buildDedupeKey(dateIso: String, reasons: List<String>): String {
        return "$dateIso|${reasons.sorted().joinToString(";")}"
    }

    fun shouldSendAlert(
        enabled: Boolean,
        hasNotificationPermission: Boolean,
        dedupeKey: String,
        lastHealthAlertKey: String?,
        reasons: List<String>,
    ): Boolean {
        if (!enabled || !hasNotificationPermission) return false
        if (reasons.isEmpty()) return false
        return dedupeKey != lastHealthAlertKey
    }

    fun buildAlertContent(reasons: List<String>): Pair<String, String> {
        val title = if (reasons.size == 1) "Health Alert · Baseline" else "${reasons.size} Health Alerts · Baseline"
        val body = reasons.joinToString(" · ") + " — check Today for details."
        return title to body
    }
}
