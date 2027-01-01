package com.baseline.app.notifications

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.MorningBriefInsight
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.StrainTargetBand
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.domain.model.WeightUnit
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

object MorningBriefPolicy {
    const val MIN_OVERNIGHT_SLEEP_MINUTES = 180

    fun shouldSendBrief(
        enabled: Boolean,
        hasNotificationPermission: Boolean,
        nowLocalTime: LocalTime,
        logicalTodayIso: String,
        windowStartHour: Int,
        windowEndHour: Int,
        lastBriefSentDateIso: String?,
        todayMetric: DailyMetricSnapshot?,
    ): Boolean {
        if (!enabled || !hasNotificationPermission) return false
        if (lastBriefSentDateIso == logicalTodayIso) return false
        if (windowEndHour <= windowStartHour) return false
        if (nowLocalTime.hour < windowStartHour || nowLocalTime.hour >= windowEndHour) return false
        return (todayMetric?.sleepMinutes ?: 0) >= MIN_OVERNIGHT_SLEEP_MINUTES
    }

    fun buildBriefContent(
        today: DailyMetricSnapshot,
        sleepDebt: SleepDebtSummary?,
        weightSummary: WeightTrendSummary?,
        weightUnit: WeightUnit = WeightUnit.LBS,
        strainTarget: StrainTargetBand? = null,
        healthAlerts: List<HealthMonitorItem> = emptyList(),
        aiInsight: MorningBriefInsight? = null,
    ): Pair<String, String> {
        val recoveryText = today.recoveryScore?.roundToInt()?.let { "Recovery $it%" }
            ?: "Morning Brief"
        val title = if (today.recoveryScore != null) {
            "$recoveryText · Baseline"
        } else {
            "Morning Brief · Baseline"
        }

        val parts = buildList {
            today.sleepMinutes?.takeIf { it > 0 }?.let {
                add("Sleep ${UnitConverter.formatDurationMinutes(it)}")
            }
            today.hrvRmssdMs?.let { add("HRV ${it.roundToInt()} ms") }
            today.restingHrBpm?.let { add("RHR ${it.roundToInt()} bpm") }
            strainTarget?.let { add("Target Strain ${it.min}–${it.max}") }
            sleepDebt?.let { debt ->
                if (debt.validDaysCount > 0 && debt.debtMinutes7d > 30) {
                    add("${UnitConverter.formatDurationMinutes(debt.debtMinutes7d)} debt")
                } else if (debt.validDaysCount > 0 && debt.debtMinutes7d < -30) {
                    add("${UnitConverter.formatDurationMinutes(abs(debt.debtMinutes7d))} surplus")
                }
            }
            weightSummary?.latestEwmaKg?.let { ewmaKg ->
                val delta = weightSummary.weeklyRateKg?.let {
                    " (${UnitConverter.formatWeeklyWeightRate(it, weightUnit)})"
                }.orEmpty()
                add("${UnitConverter.formatWeight(ewmaKg, weightUnit)}$delta")
            }
            val alertLabels = healthAlerts
                .filter { it.flag == HealthFlagLevel.ALERT }
                .map { it.kind.label }
            if (alertLabels.isNotEmpty()) {
                add("⚠ Alert: ${alertLabels.joinToString(", ")}")
            }
        }
        val metricsBody = parts.joinToString(" · ").ifEmpty { "Your overnight metrics are ready." }
        if (aiInsight == null) {
            return title to metricsBody
        }
        val enrichedBody = buildString {
            appendLine(aiInsight.headline.trim())
            appendLine(aiInsight.notableTrend.trim())
            appendLine("Tip: ${aiInsight.actionableTip.trim()}")
            append(metricsBody)
        }
        return title to enrichedBody
    }
}
