package com.baseline.app.data.health

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.baseline.app.BaselineApplication

class HealthConnectSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? BaselineApplication ?: return Result.success()
        val ok = runCatching {
            app.container.baselineRepository.syncInitialOrIncremental(forceFullBackfill = false)
        }.getOrDefault(false)
        return if (ok || runAttemptCount >= MAX_RETRIES) Result.success() else Result.retry()
    }

    companion object {
        private const val MAX_RETRIES = 2
    }
}
