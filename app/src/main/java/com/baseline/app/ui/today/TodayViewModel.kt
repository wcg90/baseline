package com.baseline.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.ai.MorningBriefAiRepository
import com.baseline.app.data.bridge.ExternalBridgeFreshness
import com.baseline.app.data.bridge.ExternalBridgeHealth
import com.baseline.app.data.calendar.WorkdayRepository
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.health.HealthConnectStatus
import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.model.BloodPressureSummary
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.MorningBriefInsight
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.StrainTargetBand
import com.baseline.app.domain.model.TodayDetailBundle
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.model.WorkdayDay
import com.baseline.app.domain.scoring.RollingStats
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.TodayDetailCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

data class TodayUiState(
    val logicalToday: LocalDate = LocalDate.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val earliestDate: LocalDate? = null,
    val isViewingToday: Boolean = true,
    val weightUnit: WeightUnit = WeightUnit.LBS,
    val activeHourStepThreshold: Int = MovementRhythmHelper.DEFAULT_ACTIVE_HOUR_STEPS,
    val strainTarget: StrainTargetBand? = null,
    val showNutritionCard: Boolean = false,
    val allDaysForReport: List<DailyMetricSnapshot> = emptyList(),
    val todayMetric: DailyMetricSnapshot? = null,
    val healthMonitor: List<HealthMonitorItem> = emptyList(),
    val sleepDebt: SleepDebtSummary? = null,
    val weightTrend: WeightTrendSummary? = null,
    val weightSparklinePoints: List<Pair<Double?, Double?>> = emptyList(), // (rawKg, ewmaKg)
    val bloodPressure: BloodPressureSummary? = null,
    val details: TodayDetailBundle = TodayDetailBundle(),
    val totalDaysStored: Int = 0,
    val warmupDaysRemaining: Int = RollingStats.MIN_WARMUP_DAYS,
    val healthConnectStatus: HealthConnectStatus = HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    val isRefreshing: Boolean = false,
    val lastSyncEpochMs: Long? = null,
    val lastError: String? = null,
    val bridgeAlerts: List<ExternalBridgeHealth> = emptyList(),
    val morningBriefInsight: MorningBriefInsight? = null,
    val hasWorkdayTracking: Boolean = false,
    val workdayCalendarEnabled: Boolean = false,
    val selectedDateWorkday: WorkdayDay? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val repository: BaselineRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
    private val morningBriefAiRepository: MorningBriefAiRepository,
    private val workdayRepository: WorkdayRepository,
) : ViewModel() {

    private val hcStatus = MutableStateFlow(
        HealthConnectStatus(HealthConnectAvailability.UNAVAILABLE),
    )
    private val pickedDate = MutableStateFlow<LocalDate?>(null)

    private val coreUiFlow = combine(
        repository.allDaysFlow,
        preferencesRepository.preferencesFlow,
        repository.syncState,
        hcStatus,
        pickedDate,
    ) { allDays, prefs, syncState, status, chosenDate ->
        val zoneId = ZoneId.systemDefault()
        val logicalToday = LogicalClock.logicalDate(LocalDateTime.now(zoneId), prefs.dayCutoffHour)
        val sorted = allDays.sortedBy { it.date }
        val earliestDate = sorted.firstOrNull()?.date
        val effectiveDate = chosenDate
            ?.let { d ->
                when {
                    d.isAfter(logicalToday) -> logicalToday
                    earliestDate != null && d.isBefore(earliestDate) -> earliestDate
                    else -> d
                }
            } ?: logicalToday
        val isViewingToday = effectiveDate == logicalToday
        val todayMetric = sorted.lastOrNull { it.date == effectiveDate }
            ?: if (chosenDate == null) sorted.lastOrNull() else null
        val referenceDate = if (chosenDate == null) {
            todayMetric?.date ?: logicalToday
        } else {
            effectiveDate
        }
        val windowStart = referenceDate.minusDays(RollingStats.BASELINE_WINDOW_DAYS.toLong())
        val prior60 = sorted.filter {
            !it.date.isBefore(windowStart) && it.date.isBefore(referenceDate)
        }
        val monitor = if (todayMetric != null) {
            ScoringEngine.computeHealthMonitor(todayMetric, prior60, prefs.weightUnit)
        } else {
            emptyList()
        }
        val eligibleSorted = sorted.filter { !it.date.isAfter(referenceDate) }
        val sleepDebt = SleepDebtCalculator.compute(
            recentDays = eligibleSorted,
            targetMinutes = prefs.sleepTargetMinutes,
            zoneId = zoneId,
        )
        val weightSummary = WeightEwmaCalculator.summarize(eligibleSorted, referenceDate)
        val weightSparkline = eligibleSorted
            .takeLast(21)
            .map { it.weightKg to it.ewmaWeightKg }
        val bpSummary = ScoringEngine.summarizeBloodPressure(eligibleSorted, referenceDate)
        val warmupRemaining = (RollingStats.MIN_WARMUP_DAYS - prior60.size).coerceAtLeast(0)
        val showNutrition = eligibleSorted.takeLast(7).any {
            it.nutritionCaloriesKcal != null ||
                it.nutritionProteinGrams != null ||
                it.nutritionCarbsGrams != null ||
                it.nutritionFatGrams != null ||
                it.caffeineMg != null
        }
        val details = TodayDetailCalculator.build(
            todayMetric = todayMetric,
            sortedDays = sorted,
            prior60Days = prior60,
            referenceDate = referenceDate,
            sleepTargetMinutes = prefs.sleepTargetMinutes,
            sleepDebt = sleepDebt,
            weightSummary = weightSummary,
            bpSummary = bpSummary,
            healthMonitor = monitor,
            weightUnit = prefs.weightUnit,
            activeHourStepThreshold = prefs.activeHourStepThreshold,
        )

        TodayUiState(
            logicalToday = logicalToday,
            selectedDate = effectiveDate,
            earliestDate = earliestDate,
            isViewingToday = isViewingToday,
            weightUnit = prefs.weightUnit,
            activeHourStepThreshold = prefs.activeHourStepThreshold,
            strainTarget = ScoringEngine.computeStrainTarget(todayMetric?.recoveryScore),
            showNutritionCard = showNutrition,
            allDaysForReport = sorted,
            todayMetric = todayMetric,
            healthMonitor = monitor,
            sleepDebt = sleepDebt,
            weightTrend = weightSummary,
            weightSparklinePoints = weightSparkline,
            bloodPressure = bpSummary,
            details = details,
            totalDaysStored = sorted.size,
            warmupDaysRemaining = warmupRemaining,
            healthConnectStatus = status,
            isRefreshing = syncState.isSyncing,
            lastSyncEpochMs = prefs.lastSyncEpochMs,
            lastError = syncState.lastError,
            bridgeAlerts = ExternalBridgeFreshness.evaluateAlerts(prefs, System.currentTimeMillis()),
        )
    }

    private val insightForSelectedDateFlow = combine(
        preferencesRepository.preferencesFlow,
        pickedDate,
    ) { prefs, chosenDate ->
        val logicalToday = LogicalClock.logicalDate(
            LocalDateTime.now(ZoneId.systemDefault()),
            prefs.dayCutoffHour,
        )
        (chosenDate ?: logicalToday).toString()
    }
        .distinctUntilChanged()
        .flatMapLatest { dateIso ->
            morningBriefAiRepository.observeInsightForDate(dateIso)
        }

    val uiState: StateFlow<TodayUiState> = combine(
        coreUiFlow,
        insightForSelectedDateFlow,
        workdayRepository.workdaysByDateFlow,
        preferencesRepository.preferencesFlow,
    ) { core, insight, workdaysByDate, prefs ->
        val hasWorkdayTracking = prefs.workdayCalendarEnabled || workdaysByDate.isNotEmpty()
        core.copy(
            morningBriefInsight = insight,
            hasWorkdayTracking = hasWorkdayTracking,
            workdayCalendarEnabled = prefs.workdayCalendarEnabled,
            selectedDateWorkday = workdaysByDate[core.selectedDate.toString()],
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TodayUiState(),
    )

    fun setWorkdayOverride(dateIso: String, isWorkday: Boolean) {
        viewModelScope.launch {
            workdayRepository.setManualOverride(dateIso, isWorkday)
        }
    }

    fun clearWorkdayOverride(dateIso: String) {
        viewModelScope.launch {
            workdayRepository.clearManualOverride(dateIso)
        }
    }

    fun stepDate(deltaDays: Int) {
        val current = uiState.value
        val candidate = current.selectedDate.plusDays(deltaDays.toLong())
        selectDate(candidate)
    }

    fun selectDate(date: LocalDate) {
        val current = uiState.value
        val earliest = current.earliestDate
        val clamped = when {
            date.isAfter(current.logicalToday) -> current.logicalToday
            earliest != null && date.isBefore(earliest) -> earliest
            else -> date
        }
        pickedDate.value = if (clamped == current.logicalToday) null else clamped
    }

    fun jumpToToday() {
        pickedDate.value = null
    }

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
