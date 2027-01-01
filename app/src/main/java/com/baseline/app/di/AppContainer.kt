package com.baseline.app.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.baseline.app.data.ai.AiInsightsRepository
import com.baseline.app.data.ai.GeminiApiKeyStore
import com.baseline.app.data.ai.GeminiRestClient
import com.baseline.app.data.ai.MorningBriefAiRepository
import com.baseline.app.data.backup.BaselineBackupRepository
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.calendar.CalendarWorkdaySyncManager
import com.baseline.app.data.calendar.WorkdayRepository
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

    val calendarWorkdaySyncManager: CalendarWorkdaySyncManager by lazy {
        CalendarWorkdaySyncManager(appContext)
    }

    val workdayRepository: WorkdayRepository by lazy {
        WorkdayRepository(
            workdayDao = database.workdayDao(),
            preferencesRepository = preferencesRepository,
            syncManager = calendarWorkdaySyncManager,
        )
    }

    val baselineBackupRepository: BaselineBackupRepository by lazy {
        BaselineBackupRepository(
            context = appContext,
            baselineRepository = baselineRepository,
            preferencesRepository = preferencesRepository,
            workdayRepository = workdayRepository,
        )
    }

    val geminiApiKeyStore: GeminiApiKeyStore by lazy {
        GeminiApiKeyStore(appContext)
    }

    val geminiRestClient: GeminiRestClient by lazy {
        GeminiRestClient()
    }

    val morningBriefAiRepository: MorningBriefAiRepository by lazy {
        MorningBriefAiRepository(
            context = appContext,
            insightDao = database.morningBriefInsightDao(),
            apiKeyStore = geminiApiKeyStore,
            baselineRepository = baselineRepository,
            externalBridgeRepository = externalBridgeRepository,
            preferencesRepository = preferencesRepository,
            restClient = geminiRestClient,
            workdayRepository = workdayRepository,
        )
    }

    val aiInsightsRepository: AiInsightsRepository by lazy {
        AiInsightsRepository(
            context = appContext,
            cacheDao = database.aiInsightCacheDao(),
            apiKeyStore = geminiApiKeyStore,
            externalBridgeRepository = externalBridgeRepository,
            preferencesRepository = preferencesRepository,
            restClient = geminiRestClient,
            workdayRepository = workdayRepository,
        )
    }

    val baselineRepository: BaselineRepository by lazy {
        BaselineRepository(
            database = database,
            preferencesRepository = preferencesRepository,
            healthConnectManager = healthConnectManager,
            onRefreshExternalBridge = {
                runCatching { externalBridgeRepository.refreshIfChanged(force = false) }
                runCatching {
                    val earliestHealthDate = database.dailyMetricDao().getAll().firstOrNull()
                        ?.let { runCatching { java.time.LocalDate.parse(it.dateIso) }.getOrNull() }
                    workdayRepository.syncFromCalendar(earliestHealthDate = earliestHealthDate)
                }
            },
            onSyncCompleted = {
                runCatching { BaselineWidgetUpdater.refreshAll(appContext) }
                runCatching {
                    MorningBriefEvaluator.evaluateAndNotifyIfDue(
                        context = appContext,
                        repository = baselineRepository,
                        preferencesRepository = preferencesRepository,
                        aiRepository = morningBriefAiRepository,
                    )
                }
                runCatching {
                    NotificationSuiteEvaluator.evaluateAll(
                        context = appContext,
                        repository = baselineRepository,
                        preferencesRepository = preferencesRepository,
                        aiInsightsRepository = aiInsightsRepository,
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
                            morningBriefAiRepository = morningBriefAiRepository,
                            workdayRepository = workdayRepository,
                        ) as T
                    }
                    modelClass.isAssignableFrom(TrendsViewModel::class.java) -> {
                        TrendsViewModel(
                            repository = baselineRepository,
                            preferencesRepository = preferencesRepository,
                            externalBridgeRepository = externalBridgeRepository,
                            geminiApiKeyStore = geminiApiKeyStore,
                            aiInsightsRepository = aiInsightsRepository,
                            workdayRepository = workdayRepository,
                        ) as T
                    }
                    modelClass.isAssignableFrom(ImpactsViewModel::class.java) -> {
                        ImpactsViewModel(
                            repository = baselineRepository,
                            externalBridgeRepository = externalBridgeRepository,
                            preferencesRepository = preferencesRepository,
                            geminiApiKeyStore = geminiApiKeyStore,
                            aiInsightsRepository = aiInsightsRepository,
                            workdayRepository = workdayRepository,
                        ) as T
                    }
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                        SettingsViewModel(
                            repository = baselineRepository,
                            preferencesRepository = preferencesRepository,
                            healthConnectManager = healthConnectManager,
                            externalBridgeRepository = externalBridgeRepository,
                            backupRepository = baselineBackupRepository,
                            geminiApiKeyStore = geminiApiKeyStore,
                            morningBriefAiRepository = morningBriefAiRepository,
                            workdayRepository = workdayRepository,
                        ) as T
                    }
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
}
