package com.baseline.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.baseline.app.BaselineApplication
import com.baseline.app.domain.LogicalClock
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.ZoneId

class MorningBriefWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? BaselineApplication ?: return Result.success()
        val container = app.container
        val prefs = container.preferencesRepository.preferencesFlow.first()
        val anyEnabled = prefs.morningBriefEnabled || prefs.weeklyRecapEnabled || prefs.healthAlertsEnabled
        if (!anyEnabled) return Result.success()

        val now = LocalDateTime.now(ZoneId.systemDefault())
        val logicalTodayIso = LogicalClock.logicalDate(now, prefs.dayCutoffHour).toString()
        val inWindow = now.hour in prefs.morningBriefWindowStartHour until prefs.morningBriefWindowEndHour
        val alreadySent = prefs.lastBriefSentDateIso == logicalTodayIso

        val shouldSyncForBrief = prefs.morningBriefEnabled && inWindow && !alreadySent
        if (shouldSyncForBrief) {
            val today = container.baselineRepository.getAllDays()
                .lastOrNull { it.dateIso == logicalTodayIso }
            val needsSleepSync = (today?.sleepMinutes ?: 0) < MorningBriefPolicy.MIN_OVERNIGHT_SLEEP_MINUTES
            if (needsSleepSync) {
                val hasBgPermission = try {
                    container.healthConnectManager.getStatus().hasBackgroundPermission
                } catch (_: Throwable) {
                    false
                }
                if (hasBgPermission) {
                    try {
                        container.baselineRepository.syncInitialOrIncremental(forceFullBackfill = false)
                    } catch (_: Throwable) {
                        // Avoid retry loops on transient background Health Connect errors.
                    }
                }
            }
        }

        try {
            MorningBriefEvaluator.evaluateAndNotifyIfDue(
                context = app,
                repository = container.baselineRepository,
                preferencesRepository = container.preferencesRepository,
                aiRepository = container.morningBriefAiRepository,
            )
            NotificationSuiteEvaluator.evaluateAll(
                context = app,
                repository = container.baselineRepository,
                preferencesRepository = container.preferencesRepository,
                aiInsightsRepository = container.aiInsightsRepository,
            )
        } catch (_: Throwable) {
            // Ignore transient or revoked-permission errors safely.
        }
        return Result.success()
    }
}
