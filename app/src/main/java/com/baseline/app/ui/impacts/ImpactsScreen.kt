package com.baseline.app.ui.impacts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.NoDrinks
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.ai.AiGenerationResult
import com.baseline.app.data.ai.AiInsightsPromptBuilder
import com.baseline.app.data.ai.AiInsightsRepository
import com.baseline.app.data.ai.GeminiApiKeyStore
import com.baseline.app.data.bridge.ExternalBridgeFreshness
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.calendar.WorkdayRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.data.preferences.GeminiModelOption
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.HabitBpBucket
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitImpactResult
import com.baseline.app.domain.model.HabitOutcomeMetric
import com.baseline.app.domain.model.HabitsImpactAnalysis
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.ImpactsPlaybookInsight
import com.baseline.app.domain.model.ImpactsWindow
import com.baseline.app.domain.model.SameDayMoodBucket
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import com.baseline.app.domain.model.TopImpactFinding
import com.baseline.app.domain.model.WorkdayFilter
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.domain.scoring.ImpactConfidence
import com.baseline.app.domain.scoring.ImpactsCalculator
import com.baseline.app.ui.theme.FlagMuted
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val alcoholBaselineDateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

data class ImpactsUiState(
    val syncedDaysCount: Int = 0,
    val window: ImpactsWindow = ImpactsWindow.ALL,
    val soberDaysOnly: Boolean = false,
    val significantOnly: Boolean = false,
    val workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
    val hasWorkdayData: Boolean = false,
    val habitOutcome: HabitOutcomeMetric = HabitOutcomeMetric.RECOVERY,
    val availableHabitOutcomes: List<HabitOutcomeMetric> = listOf(HabitOutcomeMetric.RECOVERY),
    val groups: List<ImpactAnalysisGroup> = emptyList(),
    val topFindings: List<TopImpactFinding> = emptyList(),
    val valenceLinked: Boolean = false,
    val valenceStaleDays: Long? = null,
    val valencePermissionLost: Boolean = false,
    val moodNextDayGroup: ImpactAnalysisGroup? = null,
    val sameDayRecoveryMood: SameDayRecoveryMoodAnalysis? = null,
    val workdaySameDayMood: SameDayRecoveryMoodAnalysis? = null,
    val regimenLinked: Boolean = false,
    val regimenStaleDays: Long? = null,
    val regimenPermissionLost: Boolean = false,
    val habitsAnalysis: HabitsImpactAnalysis? = null,
    val hiddenActiveHabits: List<HabitInfo> = emptyList(),
    val effectiveAlcoholStartDate: LocalDate? = null,
    val latestDateIso: String? = null,
    val hasGeminiApiKey: Boolean = false,
    val selectedGeminiModel: GeminiModelOption = GeminiModelOption.FLASH_LITE_3_5,
    val playbook: ImpactsPlaybookInsight? = null,
    val isGeneratingPlaybook: Boolean = false,
    val playbookError: String? = null,
)

private sealed interface MoodCardItem {
    val key: String
    val bestConfidence: ImpactConfidence
    val bestImpactMagnitude: Double?
    val bestPValue: Double?
    val pairedDaysCount: Int
    val canonicalOrder: Int

    data class NextDay(val group: ImpactAnalysisGroup) : MoodCardItem {
        override val key: String = "mood_next_day"
        override val bestConfidence: ImpactConfidence = group.bestConfidence
        override val bestImpactMagnitude: Double? = group.bestImpactMagnitude
        override val bestPValue: Double? = group.bestPValue
        override val pairedDaysCount: Int = group.pairedDaysCount
        override val canonicalOrder: Int = 0
    }

    data class SameDay(val analysis: SameDayRecoveryMoodAnalysis) : MoodCardItem {
        override val key: String = "same_day_recovery_mood"
        override val bestConfidence: ImpactConfidence = analysis.bestConfidence
        override val bestImpactMagnitude: Double? = analysis.bestImpactMagnitude
        override val bestPValue: Double? = analysis.bestPValue
        override val pairedDaysCount: Int = analysis.pairedDaysCount
        override val canonicalOrder: Int = 1
    }

    data class WorkdaySameDay(val analysis: SameDayRecoveryMoodAnalysis) : MoodCardItem {
        override val key: String = "workday_same_day_mood"
        override val bestConfidence: ImpactConfidence = analysis.bestConfidence
        override val bestImpactMagnitude: Double? = analysis.bestImpactMagnitude
        override val bestPValue: Double? = analysis.bestPValue
        override val pairedDaysCount: Int = analysis.pairedDaysCount
        override val canonicalOrder: Int = 2
    }
}

private data class BridgeBundle(
    val prefsValenceLinked: Boolean,
    val prefsRegimenLinked: Boolean,
    val valenceExportMs: Long?,
    val regimenExportMs: Long?,
    val valencePermissionLost: Boolean,
    val regimenPermissionLost: Boolean,
    val sleepTargetMinutes: Int,
    val alcoholTrackingStartDateIso: String?,
    val geminiModel: GeminiModelOption,
    val moods: List<com.baseline.app.domain.model.MoodDaySnapshot>,
    val habits: List<HabitInfo>,
    val habitLogs: List<com.baseline.app.domain.model.HabitLogDay>,
    val workdaysByDate: Map<String, Boolean>,
)

private data class ImpactsControls(
    val soberDaysOnly: Boolean = false,
    val significantOnly: Boolean = false,
    val workdayFilter: WorkdayFilter = WorkdayFilter.ALL,
    val window: ImpactsWindow = ImpactsWindow.ALL,
    val habitOutcome: HabitOutcomeMetric = HabitOutcomeMetric.RECOVERY,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ImpactsViewModel(
    repository: BaselineRepository,
    private val externalBridgeRepository: ExternalBridgeRepository,
    preferencesRepository: BaselinePreferencesRepository,
    geminiApiKeyStore: GeminiApiKeyStore,
    private val aiInsightsRepository: AiInsightsRepository,
    workdayRepository: WorkdayRepository,
) : ViewModel() {
    private val controls = MutableStateFlow(ImpactsControls())
    private val isGeneratingPlaybook = MutableStateFlow(false)
    private val playbookError = MutableStateFlow<String?>(null)

    private val bridgeFlow = combine(
        preferencesRepository.preferencesFlow,
        externalBridgeRepository.moodFlow,
        externalBridgeRepository.habitMetaFlow,
        externalBridgeRepository.habitDailyFlow,
        workdayRepository.workdayFlagsByDateFlow,
    ) { prefs, moods, habits, logs, workdays ->
        BridgeBundle(
            prefsValenceLinked = prefs.isLinked(ExternalSource.VALENCE),
            prefsRegimenLinked = prefs.isLinked(ExternalSource.REGIMEN),
            valenceExportMs = prefs.valenceLastImportedExportMs,
            regimenExportMs = prefs.regimenLastImportedExportMs,
            valencePermissionLost = prefs.valencePermissionLost,
            regimenPermissionLost = prefs.regimenPermissionLost,
            sleepTargetMinutes = prefs.sleepTargetMinutes,
            alcoholTrackingStartDateIso = prefs.alcoholTrackingStartDateIso,
            geminiModel = prefs.geminiModel,
            moods = moods,
            habits = habits,
            habitLogs = logs,
            workdaysByDate = workdays,
        )
    }

    private val coreUiFlow: StateFlow<ImpactsUiState> = combine(
        repository.allDaysFlow,
        controls,
        bridgeFlow,
    ) { allDays, ctrl, bridge ->
        val excludeAlcohol = ctrl.soberDaysOnly
        val window = ctrl.window
        val habitOutcome = ctrl.habitOutcome
        val hasWorkdayData = bridge.workdaysByDate.isNotEmpty()
        val effectiveWorkdayFilter = if (hasWorkdayData) ctrl.workdayFilter else WorkdayFilter.ALL
        val sorted = allDays.sortedBy { it.date }
        val effectiveAlcoholStartDate = AlcoholTrackingPolicy.resolveStartDate(
            allDays = sorted,
            configuredStartDateIso = bridge.alcoholTrackingStartDateIso,
        )
        val days = if (window.days != null) sorted.takeLast(window.days) else sorted
        val allowedDates = days.map { it.dateIso }.toSet()
        val windowMoods = if (window.days != null) {
            bridge.moods.filter { it.dateIso in allowedDates }
        } else {
            bridge.moods
        }
        val windowWorkdays = if (window.days != null) {
            bridge.workdaysByDate.filterKeys { it in allowedDates }
        } else {
            bridge.workdaysByDate
        }
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val groups = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            excludeAlcoholConfounders = excludeAlcohol,
            sleepTargetMinutes = bridge.sleepTargetMinutes,
            alcoholTrackingStartDate = effectiveAlcoholStartDate,
            workdaysByDate = windowWorkdays,
            workdayFilter = effectiveWorkdayFilter,
        )
        val moodNextDay = if (bridge.prefsValenceLinked) {
            ImpactsCalculator.analyzeMoodNextDay(
                days = days,
                moods = windowMoods,
                excludeAlcoholConfounders = excludeAlcohol,
                alcoholTrackingStartDate = effectiveAlcoholStartDate,
                workdaysByDate = windowWorkdays,
                workdayFilter = effectiveWorkdayFilter,
            )
        } else {
            null
        }
        val sameDayMood = if (bridge.prefsValenceLinked) {
            ImpactsCalculator.analyzeSameDayRecoveryToMood(
                days = days,
                moods = windowMoods,
                excludeAlcoholConfounders = excludeAlcohol,
                alcoholTrackingStartDate = effectiveAlcoholStartDate,
                workdaysByDate = windowWorkdays,
                workdayFilter = effectiveWorkdayFilter,
            )
        } else {
            null
        }
        val workdaySameDayMood = if (bridge.prefsValenceLinked && windowWorkdays.isNotEmpty()) {
            ImpactsCalculator.analyzeWorkdayToSameDayMood(
                days = days,
                moods = windowMoods,
                workdaysByDate = windowWorkdays,
                excludeAlcoholConfounders = excludeAlcohol,
                alcoholTrackingStartDate = effectiveAlcoholStartDate,
            )
        } else {
            null
        }
        val habitsAnalysis = if (bridge.prefsRegimenLinked) {
            ImpactsCalculator.analyzeHabitsNextDay(
                days = days,
                habits = bridge.habits,
                habitLogs = bridge.habitLogs,
                backupExportedAtMs = bridge.regimenExportMs,
                zoneId = zone,
                excludeAlcoholConfounders = excludeAlcohol,
                moods = if (bridge.prefsValenceLinked) windowMoods else emptyList(),
                alcoholTrackingStartDate = effectiveAlcoholStartDate,
                workdaysByDate = windowWorkdays,
                workdayFilter = effectiveWorkdayFilter,
            )
        } else {
            null
        }
        val hasBp = days.any { it.bpSystolicAvg != null && it.bpDiastolicAvg != null }
        val availableOutcomes = buildList {
            add(HabitOutcomeMetric.RECOVERY)
            if (bridge.prefsValenceLinked) add(HabitOutcomeMetric.MOOD)
            if (hasBp) add(HabitOutcomeMetric.BLOOD_PRESSURE)
        }
        val effectiveOutcome = if (habitOutcome in availableOutcomes) {
            habitOutcome
        } else {
            HabitOutcomeMetric.RECOVERY
        }
        val sortedHabitsAnalysis = habitsAnalysis?.let { analysis ->
            analysis.copy(
                readyHabits = ImpactsCalculator.sortHabitsByPValue(
                    habits = analysis.readyHabits,
                    outcomeMetric = effectiveOutcome,
                ),
            )
        }
        val topFindings = ImpactsCalculator.extractTopFindings(
            coreGroups = groups,
            moodNextDayGroup = moodNextDay,
            sameDayRecoveryMood = sameDayMood,
            habitsAnalysis = sortedHabitsAnalysis,
            habitOutcome = effectiveOutcome,
            workdaySameDayMood = workdaySameDayMood,
        )
        val hiddenHabits = bridge.habits.filter { !it.isArchived && it.hiddenInImpacts }

        ImpactsUiState(
            syncedDaysCount = days.size,
            window = window,
            soberDaysOnly = excludeAlcohol,
            significantOnly = ctrl.significantOnly,
            workdayFilter = effectiveWorkdayFilter,
            hasWorkdayData = hasWorkdayData,
            habitOutcome = effectiveOutcome,
            availableHabitOutcomes = availableOutcomes,
            groups = groups,
            topFindings = topFindings,
            valenceLinked = bridge.prefsValenceLinked,
            valenceStaleDays = ExternalBridgeFreshness.staleDaysIfStale(bridge.valenceExportMs, nowMs),
            valencePermissionLost = bridge.valencePermissionLost,
            moodNextDayGroup = moodNextDay,
            sameDayRecoveryMood = sameDayMood,
            workdaySameDayMood = workdaySameDayMood,
            regimenLinked = bridge.prefsRegimenLinked,
            regimenStaleDays = ExternalBridgeFreshness.staleDaysIfStale(bridge.regimenExportMs, nowMs),
            regimenPermissionLost = bridge.regimenPermissionLost,
            habitsAnalysis = sortedHabitsAnalysis,
            hiddenActiveHabits = hiddenHabits,
            effectiveAlcoholStartDate = effectiveAlcoholStartDate,
            latestDateIso = days.lastOrNull()?.dateIso,
            selectedGeminiModel = bridge.geminiModel,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImpactsUiState())

    private val playbookFlow = coreUiFlow
        .combine(controls) { core, _ ->
            val latest = core.latestDateIso ?: return@combine null
            "impacts:${core.window.name}:sober=${core.soberDaysOnly}:workday=${core.workdayFilter.name}:outcome=${core.habitOutcome.name}:${core.selectedGeminiModel.name}:$latest"
        }
        .distinctUntilChanged()
        .flatMapLatest { key ->
            if (key == null) flowOf(null) else aiInsightsRepository.observeImpactsPlaybook(key)
        }

    val uiState: StateFlow<ImpactsUiState> = combine(
        coreUiFlow,
        geminiApiKeyStore.hasKeyFlow,
        playbookFlow,
        isGeneratingPlaybook,
        playbookError,
    ) { core, hasKey, playbook, generating, err ->
        core.copy(
            hasGeminiApiKey = hasKey,
            playbook = playbook,
            isGeneratingPlaybook = generating,
            playbookError = err,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImpactsUiState())

    fun toggleSoberDaysOnly() {
        playbookError.value = null
        controls.update { it.copy(soberDaysOnly = !it.soberDaysOnly) }
    }

    fun toggleSignificantOnly() {
        controls.update { it.copy(significantOnly = !it.significantOnly) }
    }

    fun setWorkdayFilter(filter: WorkdayFilter) {
        playbookError.value = null
        controls.update { current ->
            val next = if (current.workdayFilter == filter) WorkdayFilter.ALL else filter
            current.copy(workdayFilter = next)
        }
    }

    fun setWindow(window: ImpactsWindow) {
        playbookError.value = null
        controls.update { it.copy(window = window) }
    }

    fun setHabitOutcome(metric: HabitOutcomeMetric) {
        playbookError.value = null
        controls.update { it.copy(habitOutcome = metric) }
    }

    fun setHabitHidden(habitId: Long, hidden: Boolean) {
        viewModelScope.launch {
            externalBridgeRepository.setHabitHidden(habitId, hidden)
        }
    }

    fun generatePlaybook(forceRefresh: Boolean = false) {
        if (isGeneratingPlaybook.value) return
        val current = coreUiFlow.value
        val latest = current.latestDateIso ?: return
        val cacheKey = "impacts:${current.window.name}:sober=${current.soberDaysOnly}:workday=${current.workdayFilter.name}:outcome=${current.habitOutcome.name}:${current.selectedGeminiModel.name}:$latest"
        val json = AiInsightsPromptBuilder.buildImpactsPlaybookJson(
            windowLabel = current.window.label,
            syncedDaysCount = current.syncedDaysCount,
            soberDaysOnly = current.soberDaysOnly,
            habitOutcome = current.habitOutcome,
            topFindings = current.topFindings,
            coreGroups = current.groups,
            moodNextDayGroup = current.moodNextDayGroup,
            sameDayRecoveryMood = current.sameDayRecoveryMood,
            habitsAnalysis = current.habitsAnalysis,
            workdayFilter = current.workdayFilter,
            workdaySameDayMood = current.workdaySameDayMood,
        )
        viewModelScope.launch {
            isGeneratingPlaybook.value = true
            playbookError.value = null
            try {
                when (val result = aiInsightsRepository.generateImpactsPlaybook(cacheKey, json, forceRefresh)) {
                    is AiGenerationResult.Success -> playbookError.value = null
                    is AiGenerationResult.Error -> playbookError.value = result.message
                }
            } finally {
                isGeneratingPlaybook.value = false
            }
        }
    }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImpactsScreen(
    viewModel: ImpactsViewModel,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var coreWarmingUpExpanded by remember { mutableStateOf(false) }
    var warmingUpExpanded by remember { mutableStateOf(false) }
    var topFindingsExpanded by remember { mutableStateOf(false) }
    var showHiddenDialog by remember { mutableStateOf(false) }

    val readyGroups = remember(state.groups) {
        state.groups.filter { it.bestPValue != null }
    }
    val warmingUpCoreGroups = remember(state.groups) {
        state.groups.filter { it.bestPValue == null }
    }
    val visibleCoreGroups = remember(readyGroups, state.significantOnly) {
        if (state.significantOnly) readyGroups.filter { it.bestPValue!! < 0.15 } else readyGroups
    }
    val allMoodCards = remember(state.moodNextDayGroup, state.sameDayRecoveryMood, state.workdaySameDayMood) {
        buildList {
            state.moodNextDayGroup?.let { add(MoodCardItem.NextDay(it)) }
            state.sameDayRecoveryMood?.let { add(MoodCardItem.SameDay(it)) }
            state.workdaySameDayMood?.let { add(MoodCardItem.WorkdaySameDay(it)) }
        }.sortedWith(
            compareBy<MoodCardItem>(
                { it.bestConfidence.ordinal },
                { -(it.bestImpactMagnitude ?: -1.0) },
                { it.bestPValue ?: Double.POSITIVE_INFINITY },
                { -it.pairedDaysCount },
                { it.canonicalOrder },
            ),
        )
    }
    val visibleMoodCards = remember(allMoodCards, state.significantOnly) {
        if (state.significantOnly) {
            allMoodCards.filter { it.bestPValue != null && it.bestPValue!! < 0.15 }
        } else {
            allMoodCards
        }
    }
    val habitsAnalysis = state.habitsAnalysis
    val visibleReadyHabits = remember(habitsAnalysis, state.significantOnly, state.habitOutcome) {
        val ready = habitsAnalysis?.readyHabits.orEmpty()
        if (state.significantOnly) {
            ready.filter { it.pValueFor(state.habitOutcome)?.let { p -> p < 0.15 } == true }
        } else {
            ready
        }
    }
    val showCoreWarmingCard = !state.significantOnly && warmingUpCoreGroups.isNotEmpty()
    val showValenceSection = state.valenceLinked && visibleMoodCards.isNotEmpty()
    val showRegimenSection = state.regimenLinked && habitsAnalysis != null && (
        !state.significantOnly ||
            visibleReadyHabits.isNotEmpty() ||
            state.availableHabitOutcomes.size > 1
        )
    val showSignificantEmpty = state.significantOnly &&
        visibleCoreGroups.isEmpty() &&
        visibleMoodCards.isEmpty() &&
        visibleReadyHabits.isEmpty()

    val showPlaybookCard = state.hasGeminiApiKey && (readyGroups.isNotEmpty() || state.topFindings.isNotEmpty())
    val orderedKeys = buildList {
        add("controls")
        if (state.topFindings.isNotEmpty()) add("top_findings")
        if (showPlaybookCard) add("ai_playbook")
        if (showSignificantEmpty) add("significant_empty")
        visibleCoreGroups.forEach { add(it.category.name) }
        if (showCoreWarmingCard) add("core_warming_up")
        if (showValenceSection) {
            add("valence_header")
            visibleMoodCards.forEach { add(it.key) }
        }
        if (showRegimenSection) {
            add("regimen_header")
            visibleReadyHabits.forEach { add("habit_${it.habit.habitId}") }
            if (!state.significantOnly && habitsAnalysis.readyHabits.isEmpty() && habitsAnalysis.warmingUpHabits.isEmpty()) {
                add("habits_empty")
            }
            if (!state.significantOnly && habitsAnalysis.warmingUpHabits.isNotEmpty()) {
                add("habits_warming_up")
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ImpactsWindow.entries.forEachIndexed { index, window ->
                        SegmentedButton(
                            selected = state.window == window,
                            onClick = { viewModel.setWindow(window) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = ImpactsWindow.entries.size,
                            ),
                        ) {
                            Text(window.label)
                        }
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = state.soberDaysOnly,
                        onClick = viewModel::toggleSoberDaysOnly,
                        label = { Text("Sober days only") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.NoDrinks,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                    FilterChip(
                        selected = state.significantOnly,
                        onClick = viewModel::toggleSignificantOnly,
                        label = { Text("Significant only") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                    )
                    if (state.hasWorkdayData) {
                        FilterChip(
                            selected = state.workdayFilter == WorkdayFilter.WORKDAYS,
                            onClick = { viewModel.setWorkdayFilter(WorkdayFilter.WORKDAYS) },
                            label = { Text("Workdays") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.WorkOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                        FilterChip(
                            selected = state.workdayFilter == WorkdayFilter.DAYS_OFF,
                            onClick = { viewModel.setWorkdayFilter(WorkdayFilter.DAYS_OFF) },
                            label = { Text("Days off") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Weekend,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                        )
                    }
                }
                val filterParts = buildList {
                    if (state.soberDaysOnly) add("sober days")
                    when (state.workdayFilter) {
                        WorkdayFilter.WORKDAYS -> add("workdays only")
                        WorkdayFilter.DAYS_OFF -> add("days off only")
                        WorkdayFilter.ALL -> Unit
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (filterParts.isNotEmpty()) {
                            "Filtered to ${filterParts.joinToString(" · ")} on non-confounder cards."
                        } else {
                            "Sorted by confidence, then impact size"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (filterParts.isNotEmpty()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${state.syncedDaysCount} days · n ≥ ${ImpactsCalculator.MIN_BUCKET_SIZE}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.topFindings.isNotEmpty()) {
            item(key = "top_findings") {
                TopFindingsCard(
                    findings = state.topFindings,
                    expanded = topFindingsExpanded,
                    onToggleExpanded = { topFindingsExpanded = !topFindingsExpanded },
                    onSelectFinding = { finding ->
                        val targetIndex = orderedKeys.indexOf(finding.targetKey)
                        if (targetIndex >= 0) {
                            scope.launch { listState.animateScrollToItem(targetIndex) }
                        }
                    },
                    modifier = Modifier.animateItem(),
                )
            }
        }

        if (showPlaybookCard) {
            item(key = "ai_playbook") {
                ImpactsPlaybookCard(
                    windowLabel = state.window.label,
                    playbook = state.playbook,
                    isLoading = state.isGeneratingPlaybook,
                    errorMessage = state.playbookError,
                    onGenerate = { force -> viewModel.generatePlaybook(forceRefresh = force) },
                    modifier = Modifier.animateItem(),
                )
            }
        }

        if (showSignificantEmpty) {
            item(key = "significant_empty") {
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "No strong or likely impacts in this window yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = viewModel::toggleSignificantOnly) {
                            Text("Show all")
                        }
                    }
                }
            }
        }

        // Core Health Connect Impact Groups (sorted by p-value; incomplete collapsed below)
        items(visibleCoreGroups, key = { it.category.name }) { group ->
            ImpactGroupCard(
                group = group,
                effectiveAlcoholStartDate = state.effectiveAlcoholStartDate,
                onConfigureAlcoholTracking = onOpenSettings,
                modifier = Modifier.animateItem(),
            )
        }

        if (showCoreWarmingCard) {
            val isExpanded = coreWarmingUpExpanded || visibleCoreGroups.isEmpty()
            item(key = "core_warming_up") {
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { coreWarmingUpExpanded = !isExpanded }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Warming up / needs data (${warmingUpCoreGroups.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                imageVector = if (isExpanded) {
                                    Icons.Outlined.ExpandLess
                                } else {
                                    Icons.Outlined.ExpandMore
                                },
                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AnimatedVisibility(visible = isExpanded) {
                            Column(
                                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                warmingUpCoreGroups.forEachIndexed { idx, group ->
                                    WarmingCoreGroupRow(
                                        group = group,
                                        effectiveAlcoholStartDate = state.effectiveAlcoholStartDate,
                                        onConfigureAlcoholTracking = onOpenSettings,
                                    )
                                    if (idx < warmingUpCoreGroups.lastIndex) {
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Valence Mood Overlays (only when linked)
        if (showValenceSection) {
            item(key = "valence_header") {
                SectionOverlayHeader(
                    title = "Mood (Valence)",
                    staleDays = state.valenceStaleDays,
                    permissionLost = state.valencePermissionLost,
                    onWarningClick = onOpenSettings,
                )
            }
            items(visibleMoodCards, key = { it.key }) { card ->
                when (card) {
                    is MoodCardItem.NextDay -> ImpactGroupCard(
                        group = card.group,
                        modifier = Modifier.animateItem(),
                    )
                    is MoodCardItem.SameDay -> SameDayRecoveryMoodCard(
                        analysis = card.analysis,
                        modifier = Modifier.animateItem(),
                    )
                    is MoodCardItem.WorkdaySameDay -> SameDayRecoveryMoodCard(
                        analysis = card.analysis,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        // Regimen Habits Overlay (only when linked)
        if (showRegimenSection) {
            item(key = "regimen_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionOverlayHeader(
                            title = "Habits (Regimen)",
                            staleDays = state.regimenStaleDays,
                            permissionLost = state.regimenPermissionLost,
                            onWarningClick = onOpenSettings,
                            modifier = Modifier.weight(1f),
                        )
                        if (habitsAnalysis.hiddenActiveCount > 0) {
                            TextButton(onClick = { showHiddenDialog = true }) {
                                Text("${habitsAnalysis.hiddenActiveCount} hidden")
                            }
                        }
                    }
                    if (state.availableHabitOutcomes.size > 1) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.availableHabitOutcomes.forEach { metric ->
                                FilterChip(
                                    selected = state.habitOutcome == metric,
                                    onClick = { viewModel.setHabitOutcome(metric) },
                                    label = { Text(metric.label) },
                                )
                            }
                        }
                    }
                }
            }

            items(visibleReadyHabits, key = { "habit_${it.habit.habitId}" }) { habitResult ->
                HabitImpactCard(
                    result = habitResult,
                    outcomeMetric = state.habitOutcome,
                    onHide = { viewModel.setHabitHidden(habitResult.habit.habitId, true) },
                    modifier = Modifier.animateItem(),
                )
            }

            if (!state.significantOnly && habitsAnalysis.readyHabits.isEmpty() && habitsAnalysis.warmingUpHabits.isEmpty()) {
                item(key = "habits_empty") {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text(
                            text = "No active Regimen habits available for comparison yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp),
                        )
                    }
                }
            }

            if (!state.significantOnly && habitsAnalysis.warmingUpHabits.isNotEmpty()) {
                item(key = "habits_warming_up") {
                    ElevatedCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { warmingUpExpanded = !warmingUpExpanded }
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Warming up / needs contrast (${habitsAnalysis.warmingUpHabits.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    imageVector = if (warmingUpExpanded) {
                                        Icons.Outlined.ExpandLess
                                    } else {
                                        Icons.Outlined.ExpandMore
                                    },
                                    contentDescription = if (warmingUpExpanded) "Collapse" else "Expand",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            AnimatedVisibility(visible = warmingUpExpanded) {
                                Column(
                                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    habitsAnalysis.warmingUpHabits.forEachIndexed { idx, item ->
                                        WarmingHabitRow(
                                            result = item,
                                            onHide = { viewModel.setHabitHidden(item.habit.habitId, true) },
                                        )
                                        if (idx < habitsAnalysis.warmingUpHabits.lastIndex) {
                                            HorizontalDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showHiddenDialog) {
        AlertDialog(
            onDismissRequest = { showHiddenDialog = false },
            title = { Text("Hidden Habits") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.hiddenActiveHabits.forEach { habit ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(habit.name, style = MaterialTheme.typography.bodyMedium)
                            IconButton(
                                onClick = { viewModel.setHabitHidden(habit.habitId, false) },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Visibility,
                                    contentDescription = "Show ${habit.name}",
                                )
                            }
                        }
                    }
                    if (state.hiddenActiveHabits.isEmpty()) {
                        Text(
                            text = "No hidden habits.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHiddenDialog = false }) { Text("Done") }
            },
        )
    }
}
