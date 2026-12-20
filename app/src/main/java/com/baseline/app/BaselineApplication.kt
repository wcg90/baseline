package com.baseline.app

import android.app.Application
import com.baseline.app.data.health.HealthConnectSyncScheduler
import com.baseline.app.di.AppContainer
import com.baseline.app.notifications.MorningBriefNotificationHelper
import com.baseline.app.notifications.MorningBriefScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BaselineApplication : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        MorningBriefNotificationHelper.ensureChannel(this)
        HealthConnectSyncScheduler.schedulePeriodicSync(this)
        appScope.launch {
            val enabled = runCatching {
                container.preferencesRepository.preferencesFlow.first().morningBriefEnabled
            }.getOrDefault(true)
            MorningBriefScheduler.syncSchedule(this@BaselineApplication, enabled)
        }
    }
}
