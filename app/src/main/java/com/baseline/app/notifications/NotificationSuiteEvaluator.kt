package com.baseline.app.notifications

import android.content.Context
import com.baseline.app.data.ai.AiInsightsRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.scoring.RollingStats
import com.baseline.app.domain.scoring.ScoringEngine
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.ZoneId

object NotificationSuiteEvaluator {

    suspend fun evaluateAll(
        context: Context,
        repository: BaselineRepository,
        preferencesRepository: BaselinePreferencesRepository,
        aiInsightsRepository: AiInsightsRepository? = null,
    ) {
        val prefs = preferencesRepository.preferencesFlow.first()
        val hasPerm = MorningBriefNotificationHelper.hasPermission(context)
        if (!hasPerm) return

        val zoneId = ZoneId.systemDefault()
        val now = LocalDateTime.now(zoneId)
        val logicalToday = LogicalClock.logicalDate(now, prefs.dayCutoffHour)
        val logicalTodayIso = logicalToday.toString()
        val allDays = repository.getAllDays().sortedBy { it.date }
        val today = allDays.lastOrNull { it.date == logicalToday }

        // 1. Health Alerts (>2σ vital deviation or BP Stage 2 / Crisis)
        if (prefs.healthAlertsEnabled && today != null) {
            val windowStart = logicalToday.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
            val prior60 = allDays.filter { !it.date.isBefore(windowStart) && it.date.isBefore(logicalToday) }
            val monitor = ScoringEngine.computeHealthMonitor(today, prior60, prefs.weightUnit)
            val reasons = HealthAlertPolicy.findAlertReasons(today, monitor)
            if (reasons.isNotEmpty()) {
                val key = HealthAlertPolicy.buildDedupeKey(logicalTodayIso, reasons)
                if (HealthAlertPolicy.shouldSendAlert(true, true, key, prefs.lastHealthAlertKey, reasons)) {
                    val (title, body) = HealthAlertPolicy.buildAlertContent(reasons)
                    if (MorningBriefNotificationHelper.showHealthAlert(context, title, body)) {
                        preferencesRepository.markHealthAlertSent(key)
                    }
                }
            }
        }

        // 2. Weekly Recap (Sundays >= 9:00 AM, once per ISO week)
        if (WeeklyRecapPolicy.shouldSendRecap(
                enabled = prefs.weeklyRecapEnabled,
                hasNotificationPermission = true,
                nowLocalDateTime = now,
                lastWeeklyRecapWeekIso = prefs.lastWeeklyRecapWeekIso,
            ) && allDays.isNotEmpty()
        ) {
            val weekKey = WeeklyRecapPolicy.isoWeekKey(logicalToday)
            val aiRecap = runCatching {
                aiInsightsRepository?.getOrGenerateWeeklyRecap(
                    weekKey = weekKey,
                    referenceDate = logicalToday,
                    allDays = allDays,
                    prefs = prefs,
                    zoneId = zoneId,
                )
            }.getOrNull()
            val (title, body) = WeeklyRecapPolicy.buildRecapContent(
                daysSortedAsc = allDays,
                referenceDate = logicalToday,
                sleepTargetMinutes = prefs.sleepTargetMinutes,
                weightUnit = prefs.weightUnit,
                aiInsight = aiRecap,
            )
            if (MorningBriefNotificationHelper.showWeeklyRecap(context, title, body)) {
                preferencesRepository.markWeeklyRecapSent(weekKey)
            }
        }
    }
}
