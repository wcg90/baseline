package com.baseline.app.notifications

import android.content.Context
import com.baseline.app.data.ai.MorningBriefAiRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.scoring.RollingStats
import com.baseline.app.domain.scoring.ScoringEngine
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
        aiRepository: MorningBriefAiRepository? = null,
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

        val windowStart = logicalToday.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
        val prior60 = allDays.filter {
            !it.date.isBefore(windowStart) && it.date.isBefore(logicalToday)
        }
        val monitor = ScoringEngine.computeHealthMonitor(todayMetric, prior60, prefs.weightUnit)
        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = allDays.filter { !it.date.isAfter(logicalToday) },
            targetMinutes = prefs.sleepTargetMinutes,
            zoneId = zoneId,
        )
        val weightSummary = WeightEwmaCalculator.summarize(allDays, logicalToday)
        val aiInsight = runCatching {
            aiRepository?.getOrGenerateInsight(
                dateIso = logicalTodayIso,
                allDays = allDays,
                prefs = prefs,
                zoneId = zoneId,
            )
        }.getOrNull()
        val (title, body) = MorningBriefPolicy.buildBriefContent(
            today = todayMetric,
            sleepDebt = sleepDebt,
            weightSummary = weightSummary,
            weightUnit = prefs.weightUnit,
            strainTarget = ScoringEngine.computeStrainTarget(todayMetric.recoveryScore),
            healthAlerts = monitor,
            aiInsight = aiInsight,
        )

        val shown = MorningBriefNotificationHelper.showBrief(context, title, body)
        if (shown) {
            preferencesRepository.markMorningBriefSent(logicalTodayIso)
        }
        return shown
    }

    suspend fun sendTestBrief(
        context: Context,
        repository: BaselineRepository,
        preferencesRepository: BaselinePreferencesRepository,
        aiRepository: MorningBriefAiRepository? = null,
    ): Boolean {
        val prefs = preferencesRepository.preferencesFlow.first()
        val zoneId = ZoneId.systemDefault()
        val allDays = repository.getAllDays().sortedBy { it.date }
        val latest = allDays.lastOrNull()
        val (title, body) = if (latest != null) {
            val windowStart = latest.date.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
            val prior60 = allDays.filter { !it.date.isBefore(windowStart) && it.date.isBefore(latest.date) }
            val monitor = ScoringEngine.computeHealthMonitor(latest, prior60, prefs.weightUnit)
            val sleepDebt = SleepDebtCalculator.compute(
                recentDays = allDays.filter { !it.date.isAfter(latest.date) },
                targetMinutes = prefs.sleepTargetMinutes,
                zoneId = zoneId,
            )
            val weightSummary = WeightEwmaCalculator.summarize(allDays, latest.date)
            val aiInsight = runCatching {
                aiRepository?.getOrGenerateInsight(
                    dateIso = latest.dateIso,
                    allDays = allDays,
                    prefs = prefs,
                    zoneId = zoneId,
                    forceRefresh = true,
                )
            }.getOrNull()
            MorningBriefPolicy.buildBriefContent(
                today = latest,
                sleepDebt = sleepDebt,
                weightSummary = weightSummary,
                weightUnit = prefs.weightUnit,
                strainTarget = ScoringEngine.computeStrainTarget(latest.recoveryScore),
                healthAlerts = monitor,
                aiInsight = aiInsight,
            )
        } else {
            "Recovery 74% · Baseline (Preview)" to
                "Sleep 7h 38m · HRV 62 ms · RHR 54 bpm · Target Strain 65–90"
        }
        return MorningBriefNotificationHelper.showBrief(context, title, body)
    }
}
