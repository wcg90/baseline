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
        if (!prefs.morningBriefEnabled) return Result.success()

        val now = LocalDateTime.now(ZoneId.systemDefault())
        val logicalTodayIso = LogicalClock.logicalDate(now, prefs.dayCutoffHour).toString()
        val inWindow = now.hour in prefs.morningBriefWindowStartHour until prefs.morningBriefWindowEndHour
        val alreadySent = prefs.lastBriefSentDateIso == logicalTodayIso

        if (inWindow && !alreadySent) {
            val today = container.baselineRepository.getAllDays()
                .lastOrNull { it.dateIso == logicalTodayIso }
            val needsSleepSync = (today?.sleepMinutes ?: 0) < MorningBriefPolicy.MIN_OVERNIGHT_SLEEP_MINUTES
            if (needsSleepSync) {
                val hasBgPermission = try {
                    container.healthConnectManager.getStatus().hasBackgroundPermission
                } catch (_: SecurityException) {
                    false
                } catch (_: Throwable) {
                    false
                }
                if (hasBgPermission) {
                    try {
                        container.baselineRepository.syncInitialOrIncremental(forceFullBackfill = false)
                    } catch (_: SecurityException) {
                        // Background permission revoked mid-sync; fall through to evaluate cached data.
                    } catch (_: Throwable) {
                        // Avoid retry loops on transient background Health Connect errors.
                    }
                }
            }
            try {
                MorningBriefEvaluator.evaluateAndNotifyIfDue(
                    context = app,
                    repository = container.baselineRepository,
                    preferencesRepository = container.preferencesRepository,
                )
            } catch (_: SecurityException) {
                // Notification or HC permission revoked; do not crash or retry infinitely.
            } catch (_: Throwable) {
                // Ignore transient errors safely.
            }
        }
        return Result.success()
    }
}
