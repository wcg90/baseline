package com.baseline.app.notifications

import android.content.Context
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.ZoneId

object MorningBriefEvaluator {

    suspend fun evaluateAndNotifyIfDue(
        context: Context,
        repository: BaselineRepository,
        preferencesRepository: BaselinePreferencesRepository,
    ): Boolean {
        val prefs = preferencesRepository.preferencesFlow.first()
        val zoneId = ZoneId.systemDefault()
        val now = LocalDateTime.now(zoneId)
        val logicalToday = LogicalClock.logicalDate(now, prefs.dayCutoffHour)
        val logicalTodayIso = logicalToday.toString()

        val allDays = repository.getAllDays().sortedBy { it.date }
        val todayMetric = allDays.lastOrNull { it.date == logicalToday }

        val shouldSend = MorningBriefPolicy.shouldSendBrief(
            enabled = prefs.morningBriefEnabled,
            hasNotificationPermission = MorningBriefNotificationHelper.hasPermission(context),
            nowLocalTime = now.toLocalTime(),
            logicalTodayIso = logicalTodayIso,
            windowStartHour = prefs.morningBriefWindowStartHour,
            windowEndHour = prefs.morningBriefWindowEndHour,
            lastBriefSentDateIso = prefs.lastBriefSentDateIso,
            todayMetric = todayMetric,
        )
        if (!shouldSend || todayMetric == null) return false

        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = allDays.filter { !it.date.isAfter(logicalToday) },
            targetMinutes = prefs.sleepTargetMinutes,
            zoneId = zoneId,
        )
        val weightSummary = WeightEwmaCalculator.summarize(allDays, logicalToday)
        val (title, body) = MorningBriefPolicy.buildBriefContent(
            today = todayMetric,
            sleepDebt = sleepDebt,
            weightSummary = weightSummary,
        )

        val shown = MorningBriefNotificationHelper.showBrief(context, title, body)
        if (shown) {
            preferencesRepository.markMorningBriefSent(logicalTodayIso)
        }
        return shown
    }
}
