package com.baseline.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.health.HealthConnectStatus
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.model.BloodPressureSummary
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.domain.scoring.RollingStats
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

data class TodayUiState(
    val logicalToday: LocalDate = LocalDate.now(),
    val todayMetric: DailyMetricSnapshot? = null,
    val healthMonitor: List<HealthMonitorItem> = emptyList(),
    val sleepDebt: SleepDebtSummary? = null,
    val weightTrend: WeightTrendSummary? = null,
    val weightSparklinePoints: List<Pair<Double?, Double?>> = emptyList(), // (rawKg, ewmaKg)
    val bloodPressure: BloodPressureSummary? = null,
    val totalDaysStored: Int = 0,
    val warmupDaysRemaining: Int = RollingStats.MIN_WARMUP_DAYS,
    val healthConnectStatus: HealthConnectStatus = HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    val isRefreshing: Boolean = false,
    val lastSyncEpochMs: Long? = null,
    val lastError: String? = null,
)

class TodayViewModel(
    private val repository: BaselineRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
) : ViewModel() {

    private val hcStatus = MutableStateFlow(
        HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    )

    val uiState: StateFlow<TodayUiState> = combine(
        repository.allDaysFlow,
        preferencesRepository.preferencesFlow,
        repository.syncState,
        hcStatus,
    ) { allDays, prefs, syncState, status ->
        val zoneId = ZoneId.systemDefault()
        val logicalToday = LogicalClock.logicalDate(LocalDateTime.now(zoneId), prefs.dayCutoffHour)
        val sorted = allDays.sortedBy { it.date }
        val todayMetric = sorted.lastOrNull { it.date == logicalToday }
            ?: sorted.lastOrNull()
        val referenceDate = todayMetric?.date ?: logicalToday
        val windowStart = referenceDate.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
        val prior60 = sorted.filter {
            !it.date.isBefore(windowStart) && it.date.isBefore(referenceDate)
        }
        val monitor = if (todayMetric != null) {
            ScoringEngine.computeHealthMonitor(todayMetric, prior60)
        } else {
            emptyList()
        }
        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = sorted.filter { !it.date.isAfter(referenceDate) },
            targetMinutes = prefs.sleepTargetMinutes,
            zoneId = zoneId,
        )
        val weightSummary = WeightEwmaCalculator.summarize(sorted, referenceDate)
        val weightSparkline = sorted
            .takeLast(21)
            .map { it.weightKg to it.ewmaWeightKg }
        val bpSummary = ScoringEngine.summarizeBloodPressure(sorted, referenceDate)
        val warmupRemaining = (RollingStats.MIN_WARMUP_DAYS - prior60.size).coerceAtLeast(0)

        TodayUiState(
            logicalToday = logicalToday,
            todayMetric = todayMetric,
            healthMonitor = monitor,
            sleepDebt = sleepDebt,
            weightTrend = weightSummary,
            weightSparklinePoints = weightSparkline,
            bloodPressure = bpSummary,
            totalDaysStored = sorted.size,
            warmupDaysRemaining = warmupRemaining,
            healthConnectStatus = status,
            isRefreshing = syncState.isSyncing,
            lastSyncEpochMs = prefs.lastSyncEpochMs,
            lastError = syncState.lastError,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TodayUiState(),
    )

    fun onResume() {
        viewModelScope.launch {
            val status = healthConnectManager.getStatus()
            hcStatus.value = status
            if (status.anyGranted) {
                repository.syncInitialOrIncremental(forceFullBackfill = false)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val status = healthConnectManager.getStatus()
            hcStatus.value = status
            if (status.anyGranted) {
                repository.syncInitialOrIncremental(forceFullBackfill = false)
            }
        }
    }
}
