package com.baseline.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.ai.GeminiApiKeyStore
import com.baseline.app.data.ai.MorningBriefAiRepository
import com.baseline.app.data.backup.BackupResult
import com.baseline.app.data.backup.BaselineBackupRepository
import com.baseline.app.data.bridge.BridgeImportResult
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.health.HealthConnectStatus
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.notifications.MorningBriefEvaluator
import com.baseline.app.notifications.MorningBriefNotificationHelper
import com.baseline.app.notifications.MorningBriefScheduler
import com.baseline.app.widget.BaselineWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BridgeUiState(
    val busySource: ExternalSource? = null,
    val errors: Map<ExternalSource, String> = emptyMap(),
    val messages: Map<ExternalSource, String> = emptyMap(),
)

data class BackupUiState(
    val isBusy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

data class SettingsUiState(
    val preferences: BaselinePreferences = BaselinePreferences(),
    val healthConnectStatus: HealthConnectStatus = HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    val hasNotificationPermission: Boolean = true,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null,
    val bridge: BridgeUiState = BridgeUiState(),
    val backup: BackupUiState = BackupUiState(),
    val regimenHabits: List<HabitInfo> = emptyList(),
    val autoAlcoholStartDateIso: String? = null,
    val hasGeminiApiKey: Boolean = false,
    val geminiKeyMessage: String? = null,
    val geminiKeyError: String? = null,
    val isSendingTestBrief: Boolean = false,
)

class SettingsViewModel(
    private val repository: BaselineRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
    private val externalBridgeRepository: ExternalBridgeRepository,
    private val backupRepository: BaselineBackupRepository,
    private val geminiApiKeyStore: GeminiApiKeyStore,
    private val morningBriefAiRepository: MorningBriefAiRepository,
) : ViewModel() {
    private val hcStatus = MutableStateFlow(
        HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    )
    private val hasNotifPerm = MutableStateFlow(true)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val bridgeState = MutableStateFlow(BridgeUiState())
    private val backupState = MutableStateFlow(BackupUiState())
    private val geminiKeyMessage = MutableStateFlow<String?>(null)
    private val geminiKeyError = MutableStateFlow<String?>(null)
    private val isSendingTestBrief = MutableStateFlow(false)

    private val coreFlow = combine(
        preferencesRepository.preferencesFlow,
        hcStatus,
        hasNotifPerm,
        repository.syncState,
        statusMessage,
    ) { prefs, status, notifPerm, sync, msg ->
        SettingsUiState(
            preferences = prefs,
            healthConnectStatus = status,
            hasNotificationPermission = notifPerm,
            isSyncing = sync.isSyncing,
            statusMessage = msg ?: sync.lastError,
        )
    }

    private data class GeminiUiStatus(
        val hasKey: Boolean,
        val message: String?,
        val error: String?,
        val sendingTestBrief: Boolean,
    )

    private val geminiUiFlow = combine(
        geminiApiKeyStore.hasKeyFlow,
        geminiKeyMessage,
        geminiKeyError,
        isSendingTestBrief,
    ) { hasKey, msg, err, sending ->
        GeminiUiStatus(hasKey, msg, err, sending)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        coreFlow,
        bridgeState,
        backupState,
        combine(
            externalBridgeRepository.habitMetaFlow,
            repository.allDaysFlow,
        ) { habits, days -> habits to days },
        geminiUiFlow,
    ) { core, bridge, backup, habitsAndDays, gemini ->
        val (habits, days) = habitsAndDays
        core.copy(
            bridge = bridge,
            backup = backup,
            regimenHabits = habits.filter { !it.isArchived },
            autoAlcoholStartDateIso = AlcoholTrackingPolicy.resolveStartDate(days, null)?.toString(),
            hasGeminiApiKey = gemini.hasKey,
            geminiKeyMessage = gemini.message,
            geminiKeyError = gemini.error,
            isSendingTestBrief = gemini.sendingTestBrief,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun refreshStatus(context: Context? = null) {
        viewModelScope.launch {
            hcStatus.value = healthConnectManager.getStatus()
            if (context != null) {
                hasNotifPerm.value = MorningBriefNotificationHelper.hasPermission(context)
            }
        }
    }

    fun openPermissionsOrSettings(context: Context) {
        val opened = healthConnectManager.openPermissionsOrSettings(context)
        if (!opened) {
            statusMessage.value = "Unable to open Health Connect settings on this device."
        }
    }

    fun setSourcePriority(category: MetricSourceCategory, packageName: String?) {
        viewModelScope.launch {
            preferencesRepository.setSourcePriority(category, packageName)
            statusMessage.value = "${category.label} source updated. Run re-sync to apply cleanly."
        }
    }

    fun setWeightUnit(context: Context, unit: WeightUnit) {
        viewModelScope.launch {
            preferencesRepository.setWeightUnit(unit)
            runCatching { BaselineWidgetUpdater.refreshAll(context) }
        }
    }

    fun setBackfillDays(days: Int) {
        viewModelScope.launch {
            preferencesRepository.setBackfillDays(days)
            statusMessage.value = "Backfill depth set to ${days} days. Run re-sync to pull older history."
        }
    }

    fun setSleepTargetMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.setSleepTargetMinutes(minutes)
            repository.recomputeScoresOnly()
        }
    }

    fun setActiveHourStepThreshold(threshold: Int) {
        viewModelScope.launch {
            preferencesRepository.setActiveHourStepThreshold(threshold)
            repository.recomputeMovementRhythmForThreshold(threshold)
        }
    }

    fun setDayCutoffHour(hour: Int) {
        viewModelScope.launch {
            preferencesRepository.setDayCutoffHour(hour)
        }
    }

    fun setAlcoholTrackingStartDate(dateIso: String?) {
        viewModelScope.launch {
            preferencesRepository.setAlcoholTrackingStartDate(dateIso)
        }
    }

    fun setMorningBriefEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setMorningBriefEnabled(enabled)
            syncWorkerSchedule(context)
        }
    }

    fun setWeeklyRecapEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setWeeklyRecapEnabled(enabled)
            syncWorkerSchedule(context)
        }
    }

    fun setHealthAlertsEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setHealthAlertsEnabled(enabled)
            syncWorkerSchedule(context)
        }
    }

    private suspend fun syncWorkerSchedule(context: Context) {
        val prefs = preferencesRepository.preferencesFlow.first()
        val anyEnabled = prefs.morningBriefEnabled || prefs.weeklyRecapEnabled || prefs.healthAlertsEnabled
        MorningBriefScheduler.syncSchedule(context, anyEnabled)
    }

    fun sendTestBrief(context: Context) {
        if (isSendingTestBrief.value) return
        viewModelScope.launch {
            isSendingTestBrief.value = true
            try {
                val sent = MorningBriefEvaluator.sendTestBrief(
                    context = context,
                    repository = repository,
                    preferencesRepository = preferencesRepository,
                    aiRepository = morningBriefAiRepository,
                )
                statusMessage.value = if (sent) {
                    "Test Morning Brief sent."
                } else {
                    "Grant notification permission to preview Morning Brief."
                }
            } finally {
                isSendingTestBrief.value = false
            }
        }
    }

    fun saveGeminiApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            geminiKeyMessage.value = null
            geminiKeyError.value = "Enter a valid Gemini API key."
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                geminiApiKeyStore.saveKey(trimmed)
            }
            if (ok) {
                geminiKeyError.value = null
                geminiKeyMessage.value = "API key saved securely on device."
            } else {
                geminiKeyMessage.value = null
                geminiKeyError.value = "Could not store API key securely on this device."
            }
        }
    }

    fun clearGeminiApiKey() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                geminiApiKeyStore.clearKey()
            }
            geminiKeyError.value = null
            geminiKeyMessage.value = "API key cleared."
        }
    }

    fun setGeminiModel(model: com.baseline.app.data.preferences.GeminiModelOption) {
        viewModelScope.launch {
            preferencesRepository.setGeminiModel(model)
            geminiKeyError.value = null
            geminiKeyMessage.value = "Switched model to ${model.label}. Tap Send Test Brief to preview."
        }
    }

    fun setMorningBriefWindow(startHour: Int, endHour: Int) {
        viewModelScope.launch {
            preferencesRepository.setMorningBriefWindow(startHour, endHour)
        }
    }

    fun runManualBackfillResync() {
        viewModelScope.launch {
            val days = preferencesRepository.preferencesFlow.first().backfillDays
            statusMessage.value = null
            val ok = repository.syncInitialOrIncremental(forceFullBackfill = true)
            hcStatus.value = healthConnectManager.getStatus()
            statusMessage.value = if (ok) {
                "${days}-day re-sync complete."
            } else {
                "Grant Health Connect permissions before syncing."
            }
        }
    }

    fun configureAutoBackup(uri: Uri) {
        viewModelScope.launch {
            backupState.value = BackupUiState(isBusy = true)
            when (val result = backupRepository.configureAutoBackup(uri)) {
                is BackupResult.Success ->
                    backupState.value = BackupUiState(message = "Auto-backup saved (${result.daysCount} days).")
                is BackupResult.Error ->
                    backupState.value = BackupUiState(error = result.message)
            }
        }
    }

    fun runAutoBackupNow() {
        viewModelScope.launch {
            backupState.value = BackupUiState(isBusy = true)
            when (val result = backupRepository.writeAutoBackupNow()) {
                is BackupResult.Success ->
                    backupState.value = BackupUiState(message = "Backup updated (${result.daysCount} days).")
                is BackupResult.Error ->
                    backupState.value = BackupUiState(error = result.message)
            }
        }
    }

    fun restoreBackup(uri: Uri) {
        viewModelScope.launch {
            backupState.value = BackupUiState(isBusy = true)
            when (val result = backupRepository.restoreFromUri(uri)) {
                is BackupResult.Success ->
                    backupState.value = BackupUiState(message = "Restored ${result.daysCount} days from backup.")
                is BackupResult.Error ->
                    backupState.value = BackupUiState(error = result.message)
            }
        }
    }

    fun disconnectAutoBackup() {
        viewModelScope.launch {
            backupRepository.disconnectAutoBackup()
            backupState.value = BackupUiState(message = "Auto-backup disconnected.")
        }
    }

    fun linkExternalBackup(source: ExternalSource, uri: Uri) {
        viewModelScope.launch {
            bridgeState.update {
                it.copy(
                    busySource = source,
                    errors = it.errors - source,
                    messages = it.messages - source,
                )
            }
            when (val result = externalBridgeRepository.linkAndImport(source, uri)) {
                is BridgeImportResult.Success -> {
                    val unit = if (source == ExternalSource.VALENCE) "days" else "habits"
                    bridgeState.update {
                        it.copy(
                            busySource = null,
                            messages = it.messages + (source to "Imported ${result.count} $unit."),
                        )
                    }
                }
                is BridgeImportResult.Error -> {
                    bridgeState.update {
                        it.copy(
                            busySource = null,
                            errors = it.errors + (source to result.message),
                        )
                    }
                }
            }
        }
    }

    fun refreshExternalSource(source: ExternalSource) {
        viewModelScope.launch {
            bridgeState.update {
                it.copy(
                    busySource = source,
                    errors = it.errors - source,
                    messages = it.messages - source,
                )
            }
            when (val result = externalBridgeRepository.refreshSource(source, force = true)) {
                is BridgeImportResult.Success -> {
                    val unit = if (source == ExternalSource.VALENCE) "days" else "habits"
                    bridgeState.update {
                        it.copy(
                            busySource = null,
                            messages = it.messages + (source to "Refreshed (${result.count} $unit)."),
                        )
                    }
                }
                is BridgeImportResult.Error -> {
                    bridgeState.update {
                        it.copy(
                            busySource = null,
                            errors = it.errors + (source to result.message),
                        )
                    }
                }
            }
        }
    }

    fun disconnectExternalSource(source: ExternalSource) {
        viewModelScope.launch {
            bridgeState.update {
                it.copy(
                    busySource = source,
                    errors = it.errors - source,
                    messages = it.messages - source,
                )
            }
            externalBridgeRepository.disconnect(source)
            bridgeState.update {
                it.copy(
                    busySource = null,
                    messages = it.messages + (source to "${source.label} disconnected."),
                )
            }
        }
    }

    fun setHabitHidden(habitId: Long, hidden: Boolean) {
        viewModelScope.launch {
            externalBridgeRepository.setHabitHidden(habitId, hidden)
        }
    }
}
