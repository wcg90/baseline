package com.baseline.app.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.baseline.app.data.backup.BaselineBackupRepository
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.local.BaselineDatabase
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.notifications.MorningBriefEvaluator
import com.baseline.app.notifications.NotificationSuiteEvaluator
import com.baseline.app.ui.impacts.ImpactsViewModel
import com.baseline.app.ui.settings.SettingsViewModel
import com.baseline.app.ui.today.TodayViewModel
import com.baseline.app.ui.trends.TrendsViewModel
import com.baseline.app.widget.BaselineWidgetUpdater

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: BaselineDatabase by lazy {
        BaselineDatabase.create(appContext)
    }

    val preferencesRepository: BaselinePreferencesRepository by lazy {
        BaselinePreferencesRepository(appContext)
    }

    val healthConnectManager: HealthConnectManager by lazy {
        HealthConnectManager(appContext)
    }

    val externalBridgeRepository: ExternalBridgeRepository by lazy {
        ExternalBridgeRepository(
            context = appContext,
            database = database,
            preferencesRepository = preferencesRepository,
        )
    }

    val baselineBackupRepository: BaselineBackupRepository by lazy {
        BaselineBackupRepository(
            context = appContext,
            baselineRepository = baselineRepository,
            preferencesRepository = preferencesRepository,
        )
    }

    val baselineRepository: BaselineRepository by lazy {
        BaselineRepository(
            database = database,
            preferencesRepository = preferencesRepository,
            healthConnectManager = healthConnectManager,
            onRefreshExternalBridge = {
                runCatching { externalBridgeRepository.refreshIfChanged(force = false) }
            },
            onSyncCompleted = {
                runCatching { BaselineWidgetUpdater.refreshAll(appContext) }
                runCatching {
                    MorningBriefEvaluator.evaluateAndNotifyIfDue(
                        context = appContext,
                        repository = baselineRepository,
                        preferencesRepository = preferencesRepository,
                    )
                }
                runCatching {
                    NotificationSuiteEvaluator.evaluateAll(
                        context = appContext,
                        repository = baselineRepository,
                        preferencesRepository = preferencesRepository,
                    )
                }
                runCatching { baselineBackupRepository.writeAutoBackupIfLinked() }
            },
        )
    }

    val viewModelFactory: ViewModelProvider.Factory by lazy {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(TodayViewModel::class.java) -> {
                        TodayViewModel(
                            repository = baselineRepository,
                            preferencesRepository = preferencesRepository,
                            healthConnectManager = healthConnectManager,
                        ) as T
                    }
                    modelClass.isAssignableFrom(TrendsViewModel::class.java) -> {
                        TrendsViewModel(
                            repository = baselineRepository,
                            preferencesRepository = preferencesRepository,
                            externalBridgeRepository = externalBridgeRepository,
                        ) as T
                    }
                    modelClass.isAssignableFrom(ImpactsViewModel::class.java) -> {
                        ImpactsViewModel(
                            repository = baselineRepository,
                            externalBridgeRepository = externalBridgeRepository,
                            preferencesRepository = preferencesRepository,
                        ) as T
                    }
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                        SettingsViewModel(
                            repository = baselineRepository,
                            preferencesRepository = preferencesRepository,
                            healthConnectManager = healthConnectManager,
                            externalBridgeRepository = externalBridgeRepository,
                            backupRepository = baselineBackupRepository,
                        ) as T
                    }
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
}
