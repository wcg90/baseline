package com.baseline.app.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.health.HealthConnectStatus
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.notifications.MorningBriefNotificationHelper
import com.baseline.app.notifications.MorningBriefScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferences: BaselinePreferences = BaselinePreferences(),
    val healthConnectStatus: HealthConnectStatus = HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    val hasNotificationPermission: Boolean = true,
    val isSyncing: Boolean = false,
    val statusMessage: String? = null,
)

class SettingsViewModel(
    private val repository: BaselineRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
) : ViewModel() {
    private val hcStatus = MutableStateFlow(
        HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    )
    private val hasNotifPerm = MutableStateFlow(true)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SettingsUiState> = combine(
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
            statusMessage.value = "${category.label} source updated. Run re-sync to apply historically."
        }
    }

    fun setSleepTargetMinutes(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.setSleepTargetMinutes(minutes)
            repository.recomputeScoresOnly()
        }
    }

    fun setDayCutoffHour(hour: Int) {
        viewModelScope.launch {
            preferencesRepository.setDayCutoffHour(hour)
        }
    }

    fun setMorningBriefEnabled(context: Context, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setMorningBriefEnabled(enabled)
            MorningBriefScheduler.syncSchedule(context, enabled)
        }
    }

    fun setMorningBriefWindow(startHour: Int, endHour: Int) {
        viewModelScope.launch {
            preferencesRepository.setMorningBriefWindow(startHour, endHour)
        }
    }

    fun runManual90DayResync() {
        viewModelScope.launch {
            statusMessage.value = null
            val ok = repository.syncInitialOrIncremental(forceFullBackfill = true)
            hcStatus.value = healthConnectManager.getStatus()
            statusMessage.value = if (ok) {
                "90-day re-sync complete."
            } else {
                "Grant Health Connect permissions before syncing."
            }
        }
    }
}
