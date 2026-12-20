package com.baseline.app.notifications

import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.WeightTrendSummary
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
            sleepDebt?.let { debt ->
                if (debt.validDaysCount > 0 && debt.debtMinutes7d > 30) {
                    add("${UnitConverter.formatDurationMinutes(debt.debtMinutes7d)} debt")
                } else if (debt.validDaysCount > 0 && debt.debtMinutes7d < -30) {
                    add("${UnitConverter.formatDurationMinutes(abs(debt.debtMinutes7d))} surplus")
                }
            }
            weightSummary?.latestEwmaKg?.let { ewmaKg ->
                val delta = weightSummary.weeklyRateKg?.let { " (${UnitConverter.formatWeeklyLbsRate(it)})" }.orEmpty()
                add("${UnitConverter.formatLbs(ewmaKg)}$delta")
            }
        }
        val body = parts.joinToString(" · ").ifEmpty { "Your overnight metrics are ready." }
        return title to body
    }
}
