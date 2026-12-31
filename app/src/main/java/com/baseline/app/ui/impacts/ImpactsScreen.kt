package com.baseline.app.ui.impacts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.baseline.app.data.bridge.ExternalBridgeFreshness
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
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
import com.baseline.app.domain.model.ImpactsWindow
import com.baseline.app.domain.model.SameDayMoodBucket
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import com.baseline.app.domain.model.TopImpactFinding
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import com.baseline.app.domain.scoring.ImpactConfidence
import com.baseline.app.domain.scoring.ImpactsCalculator
import com.baseline.app.ui.theme.FlagMuted
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    val habitOutcome: HabitOutcomeMetric = HabitOutcomeMetric.RECOVERY,
    val availableHabitOutcomes: List<HabitOutcomeMetric> = listOf(HabitOutcomeMetric.RECOVERY),
    val groups: List<ImpactAnalysisGroup> = emptyList(),
    val topFindings: List<TopImpactFinding> = emptyList(),
    val valenceLinked: Boolean = false,
    val valenceStaleDays: Long? = null,
    val valencePermissionLost: Boolean = false,
    val moodNextDayGroup: ImpactAnalysisGroup? = null,
    val sameDayRecoveryMood: SameDayRecoveryMoodAnalysis? = null,
    val regimenLinked: Boolean = false,
    val regimenStaleDays: Long? = null,
    val regimenPermissionLost: Boolean = false,
    val habitsAnalysis: HabitsImpactAnalysis? = null,
    val hiddenActiveHabits: List<HabitInfo> = emptyList(),
    val effectiveAlcoholStartDate: LocalDate? = null,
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
    val moods: List<com.baseline.app.domain.model.MoodDaySnapshot>,
    val habits: List<HabitInfo>,
    val habitLogs: List<com.baseline.app.domain.model.HabitLogDay>,
)

private data class ImpactsControls(
    val soberDaysOnly: Boolean = false,
    val significantOnly: Boolean = false,
    val window: ImpactsWindow = ImpactsWindow.ALL,
    val habitOutcome: HabitOutcomeMetric = HabitOutcomeMetric.RECOVERY,
)

class ImpactsViewModel(
    repository: BaselineRepository,
    private val externalBridgeRepository: ExternalBridgeRepository,
    preferencesRepository: BaselinePreferencesRepository,
) : ViewModel() {
    private val controls = MutableStateFlow(ImpactsControls())

    private val bridgeFlow = combine(
        preferencesRepository.preferencesFlow,
        externalBridgeRepository.moodFlow,
        externalBridgeRepository.habitMetaFlow,
        externalBridgeRepository.habitDailyFlow,
    ) { prefs, moods, habits, logs ->
        BridgeBundle(
            prefsValenceLinked = prefs.isLinked(ExternalSource.VALENCE),
            prefsRegimenLinked = prefs.isLinked(ExternalSource.REGIMEN),
            valenceExportMs = prefs.valenceLastImportedExportMs,
            regimenExportMs = prefs.regimenLastImportedExportMs,
            valencePermissionLost = prefs.valencePermissionLost,
            regimenPermissionLost = prefs.regimenPermissionLost,
            sleepTargetMinutes = prefs.sleepTargetMinutes,
            alcoholTrackingStartDateIso = prefs.alcoholTrackingStartDateIso,
            moods = moods,
            habits = habits,
            habitLogs = logs,
        )
    }

    val uiState: StateFlow<ImpactsUiState> = combine(
        repository.allDaysFlow,
        controls,
        bridgeFlow,
    ) { allDays, ctrl, bridge ->
        val excludeAlcohol = ctrl.soberDaysOnly
        val window = ctrl.window
        val habitOutcome = ctrl.habitOutcome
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
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val groups = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            excludeAlcoholConfounders = excludeAlcohol,
            sleepTargetMinutes = bridge.sleepTargetMinutes,
            alcoholTrackingStartDate = effectiveAlcoholStartDate,
        )
        val moodNextDay = if (bridge.prefsValenceLinked) {
            ImpactsCalculator.analyzeMoodNextDay(
                days = days,
                moods = windowMoods,
                excludeAlcoholConfounders = excludeAlcohol,
                alcoholTrackingStartDate = effectiveAlcoholStartDate,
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
        )
        val hiddenHabits = bridge.habits.filter { !it.isArchived && it.hiddenInImpacts }

        ImpactsUiState(
            syncedDaysCount = days.size,
            window = window,
            soberDaysOnly = excludeAlcohol,
            significantOnly = ctrl.significantOnly,
            habitOutcome = effectiveOutcome,
            availableHabitOutcomes = availableOutcomes,
            groups = groups,
            topFindings = topFindings,
            valenceLinked = bridge.prefsValenceLinked,
            valenceStaleDays = ExternalBridgeFreshness.staleDaysIfStale(bridge.valenceExportMs, nowMs),
            valencePermissionLost = bridge.valencePermissionLost,
            moodNextDayGroup = moodNextDay,
            sameDayRecoveryMood = sameDayMood,
            regimenLinked = bridge.prefsRegimenLinked,
            regimenStaleDays = ExternalBridgeFreshness.staleDaysIfStale(bridge.regimenExportMs, nowMs),
            regimenPermissionLost = bridge.regimenPermissionLost,
            habitsAnalysis = sortedHabitsAnalysis,
            hiddenActiveHabits = hiddenHabits,
            effectiveAlcoholStartDate = effectiveAlcoholStartDate,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImpactsUiState())

    fun toggleSoberDaysOnly() {
        controls.update { it.copy(soberDaysOnly = !it.soberDaysOnly) }
    }

    fun toggleSignificantOnly() {
        controls.update { it.copy(significantOnly = !it.significantOnly) }
    }

    fun setWindow(window: ImpactsWindow) {
        controls.update { it.copy(window = window) }
    }

    fun setHabitOutcome(metric: HabitOutcomeMetric) {
        controls.update { it.copy(habitOutcome = metric) }
    }

    fun setHabitHidden(habitId: Long, hidden: Boolean) {
        viewModelScope.launch {
            externalBridgeRepository.setHabitHidden(habitId, hidden)
        }
    }
}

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
    val allMoodCards = remember(state.moodNextDayGroup, state.sameDayRecoveryMood) {
        buildList {
            state.moodNextDayGroup?.let { add(MoodCardItem.NextDay(it)) }
            state.sameDayRecoveryMood?.let { add(MoodCardItem.SameDay(it)) }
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

    val orderedKeys = buildList {
        add("controls")
        if (state.topFindings.isNotEmpty()) add("top_findings")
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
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
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (state.soberDaysOnly) {
                            "Excluding drinking & untracked days from non-Alcohol cards."
                        } else {
                            "Sorted by confidence, then impact size"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (state.soberDaysOnly) {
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

@Composable
private fun SectionOverlayHeader(
    title: String,
    staleDays: Long?,
    permissionLost: Boolean = false,
    onWarningClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val warningText = when {
        permissionLost -> "File access lost · Fix"
        staleDays != null -> "Backup is $staleDays days old · Fix"
        else -> null
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (warningText != null) {
            val badgeContent: @Composable () -> Unit = {
                Text(
                    text = warningText,
                    style = MaterialTheme.typography.labelSmall,
                    color = RecoveryModerate,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
            if (onWarningClick != null) {
                Surface(
                    onClick = onWarningClick,
                    color = RecoveryModerate.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    content = badgeContent,
                )
            } else {
                Surface(
                    color = RecoveryModerate.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    content = badgeContent,
                )
            }
        }
    }
}

@Composable
private fun TopFindingsCard(
    findings: List<TopImpactFinding>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSelectFinding: (TopImpactFinding) -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxCollapsed = 5
    val displayed = if (expanded || findings.size <= maxCollapsed) {
        findings
    } else {
        findings.take(maxCollapsed)
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column {
                        Text(
                            text = "Top Findings (${findings.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Strong & likely effects across all sections · tap to jump",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            displayed.forEachIndexed { idx, finding ->
                val deltaTint = if (finding.isPositive) RecoveryOptimal else RecoveryLow
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectFinding(finding) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        Text(
                            text = finding.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        Text(
                            text = finding.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = finding.deltaText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = deltaTint,
                            maxLines = 1,
                        )
                        ConfidenceBadge(
                            confidence = finding.confidence,
                            pValue = finding.pValue,
                        )
                    }
                }
                if (idx < displayed.lastIndex) {
                    HorizontalDivider()
                }
            }

            if (findings.size > maxCollapsed) {
                TextButton(
                    onClick = onToggleExpanded,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(if (expanded) "Show less" else "Show all (${findings.size})")
                }
            }
        }
    }
}

@Composable
private fun WarmingCoreGroupRow(
    group: ImpactAnalysisGroup,
    effectiveAlcoholStartDate: LocalDate?,
    onConfigureAlcoholTracking: () -> Unit,
) {
    val icon = categoryIcon(group.category)
    val progressSummary = group.buckets.joinToString(" · ") {
        "${it.label} ${it.sampleCount}/${it.minRequired}"
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = group.category.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = progressSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (group.category == ImpactCategory.ALCOHOL) {
            val baselineNote = if (effectiveAlcoholStartDate != null) {
                "0-drink baseline since ${effectiveAlcoholStartDate.format(alcoholBaselineDateFmt)} · Change"
            } else {
                "Untracked until first logged drink · Configure"
            }
            Text(
                text = baselineNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(onClick = onConfigureAlcoholTracking)
                    .padding(start = 26.dp, top = 2.dp),
            )
        }
    }
}

private fun categoryIcon(category: ImpactCategory) = when (category) {
    ImpactCategory.ALCOHOL -> Icons.Outlined.LocalBar
    ImpactCategory.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsRun
    ImpactCategory.MOVEMENT_RHYTHM -> Icons.AutoMirrored.Outlined.DirectionsWalk
    ImpactCategory.HIGH_STRAIN -> Icons.Outlined.LocalFireDepartment
    ImpactCategory.SLEEP_DURATION -> Icons.Outlined.Bedtime
    ImpactCategory.SLEEP_TIMING -> Icons.Outlined.Bedtime
    ImpactCategory.CAFFEINE -> Icons.Outlined.Coffee
    ImpactCategory.PROTEIN -> Icons.Outlined.Restaurant
    ImpactCategory.MOOD_NEXT_DAY -> Icons.Outlined.Mood
}

@Composable
private fun ImpactGroupCard(
    group: ImpactAnalysisGroup,
    effectiveAlcoholStartDate: LocalDate? = null,
    onConfigureAlcoholTracking: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val icon = categoryIcon(group.category)

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(group.category.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = group.category.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            group.buckets.forEachIndexed { idx, bucket ->
                ImpactBucketRow(
                    bucket = bucket,
                    baselineLabel = group.baselineLabel,
                )
                if (idx < group.buckets.lastIndex) {
                    HorizontalDivider()
                }
            }

            if (group.category == ImpactCategory.ALCOHOL) {
                val baselineNote = if (effectiveAlcoholStartDate != null) {
                    "0-drink baseline since ${effectiveAlcoholStartDate.format(alcoholBaselineDateFmt)} · Change"
                } else {
                    "Untracked until first logged drink · Configure"
                }
                Text(
                    text = baselineNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .let { mod ->
                            if (onConfigureAlcoholTracking != null) {
                                mod.clickable(onClick = onConfigureAlcoholTracking)
                            } else {
                                mod
                            }
                        }
                        .padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun SameDayRecoveryMoodCard(
    analysis: SameDayRecoveryMoodAnalysis,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Mood,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Same-Day Recovery → Mood", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Morning recovery vs. same-day Valence pleasantness & energy (1–6)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            analysis.buckets.forEachIndexed { idx, bucket ->
                SameDayMoodBucketRow(bucket = bucket, baselineLabel = analysis.baselineLabel)
                if (idx < analysis.buckets.lastIndex) {
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SameDayMoodBucketRow(bucket: SameDayMoodBucket, baselineLabel: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (bucket.isBaseline) {
                    BaselineBadge()
                } else if (bucket.isReady && bucket.confidence != ImpactConfidence.INSUFFICIENT) {
                    ConfidenceBadge(confidence = bucket.confidence, pValue = bucket.pValue)
                }
            }
            Text(
                text = "n = ${bucket.sampleCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!bucket.isReady) {
            WarmupBar(sampleCount = bucket.sampleCount, minRequired = bucket.minRequired)
        } else {
            val useDelta = !bucket.isBaseline && bucket.deltaPleasantness != null
            val isMuted = !bucket.isBaseline && bucket.confidence == ImpactConfidence.NOISE
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ImpactMetricCell(
                    label = "Pleasantness",
                    value = if (useDelta) {
                        UnitConverter.formatSigned(bucket.deltaPleasantness, 2)
                    } else {
                        bucket.avgPleasantness?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (useDelta) bucket.deltaPleasantness else null,
                        higherIsBetter = true,
                        threshold = 0.05,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "Energy",
                    value = if (!bucket.isBaseline && bucket.deltaEnergy != null) {
                        UnitConverter.formatSigned(bucket.deltaEnergy, 2)
                    } else {
                        bucket.avgEnergy?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (!bucket.isBaseline) bucket.deltaEnergy else null,
                        higherIsBetter = true,
                        threshold = 0.05,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            if (!bucket.isBaseline && bucket.deltaPleasantness == null) {
                Text(
                    text = "Averages shown — deltas appear once \"$baselineLabel\" reaches n ≥ ${bucket.minRequired}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HabitImpactCard(
    result: HabitImpactResult,
    outcomeMetric: HabitOutcomeMetric,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitle = when (outcomeMetric) {
        HabitOutcomeMetric.RECOVERY -> "Day D completion vs. Day D+1 recovery"
        HabitOutcomeMetric.MOOD -> "Day D completion vs. Day D+1 mood (1–6)"
        HabitOutcomeMetric.BLOOD_PRESSURE -> "Day D completion vs. Day D+1 blood pressure"
    }
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(result.habit.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = onHide, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.VisibilityOff,
                        contentDescription = "Hide ${result.habit.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            when (outcomeMetric) {
                HabitOutcomeMetric.RECOVERY -> {
                    ImpactBucketRow(bucket = result.notCompletedBucket, baselineLabel = "Not Completed")
                    HorizontalDivider()
                    ImpactBucketRow(bucket = result.completedBucket, baselineLabel = "Not Completed")
                }
                HabitOutcomeMetric.MOOD -> {
                    val mood = result.moodOutcome
                    if (mood == null) {
                        Text(
                            text = "Link Valence in Settings to analyze Mood impacts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        SameDayMoodBucketRow(bucket = mood.notCompletedBucket, baselineLabel = "Not Completed")
                        HorizontalDivider()
                        SameDayMoodBucketRow(bucket = mood.completedBucket, baselineLabel = "Not Completed")
                    }
                }
                HabitOutcomeMetric.BLOOD_PRESSURE -> {
                    val bp = result.bpOutcome
                    if (bp == null) {
                        Text(
                            text = "No paired blood pressure readings for this habit yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        HabitBpBucketRow(bucket = bp.notCompletedBucket)
                        HorizontalDivider()
                        HabitBpBucketRow(bucket = bp.completedBucket)
                    }
                }
            }
        }
    }
}

@Composable
private fun HabitBpBucketRow(bucket: HabitBpBucket) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (bucket.isBaseline) {
                    BaselineBadge()
                } else if (bucket.isReady && bucket.confidence != ImpactConfidence.INSUFFICIENT) {
                    ConfidenceBadge(confidence = bucket.confidence, pValue = bucket.pValue)
                }
            }
            Text(
                text = "n = ${bucket.sampleCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!bucket.isReady) {
            WarmupBar(sampleCount = bucket.sampleCount, minRequired = bucket.minRequired)
        } else {
            val useDelta = !bucket.isBaseline && bucket.deltaSystolic != null
            val isMuted = !bucket.isBaseline && bucket.confidence == ImpactConfidence.NOISE
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ImpactMetricCell(
                    label = "Systolic",
                    value = if (useDelta) {
                        UnitConverter.formatSigned(bucket.deltaSystolic, 1, "mmHg")
                    } else {
                        bucket.avgSystolic?.let { "${it.roundToInt()} mmHg" } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (useDelta) bucket.deltaSystolic else null,
                        higherIsBetter = false,
                        threshold = 1.0,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "Diastolic",
                    value = if (!bucket.isBaseline && bucket.deltaDiastolic != null) {
                        UnitConverter.formatSigned(bucket.deltaDiastolic, 1, "mmHg")
                    } else {
                        bucket.avgDiastolic?.let { "${it.roundToInt()} mmHg" } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (!bucket.isBaseline) bucket.deltaDiastolic else null,
                        higherIsBetter = false,
                        threshold = 1.0,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun WarmingHabitRow(
    result: HabitImpactResult,
    onHide: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(result.habit.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = "Done ${result.completedBucket.sampleCount}/${result.minRequired} · Missed ${result.notCompletedBucket.sampleCount}/${result.minRequired}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onHide, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = "Hide ${result.habit.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ImpactBucketRow(
    bucket: ImpactBucket,
    baselineLabel: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                if (bucket.isBaseline) {
                    BaselineBadge()
                } else if (bucket.isReady && bucket.confidence != ImpactConfidence.INSUFFICIENT) {
                    ConfidenceBadge(confidence = bucket.confidence, pValue = bucket.pValue)
                }
            }
            Text(
                text = "n = ${bucket.sampleCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!bucket.isReady) {
            WarmupBar(sampleCount = bucket.sampleCount, minRequired = bucket.minRequired)
        } else {
            val useDelta = !bucket.isBaseline && bucket.deltaRecovery != null
            val isMuted = !bucket.isBaseline && bucket.confidence == ImpactConfidence.NOISE
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ImpactMetricCell(
                    label = "Recovery",
                    value = if (useDelta) {
                        UnitConverter.formatSigned(bucket.deltaRecovery, 0, "%")
                    } else {
                        bucket.avgRecovery?.let { "${it.roundToInt()}%" } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (useDelta) bucket.deltaRecovery else null,
                        higherIsBetter = true,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "HRV",
                    value = if (!bucket.isBaseline && bucket.deltaHrv != null) {
                        UnitConverter.formatSigned(bucket.deltaHrv, 0, "ms")
                    } else {
                        bucket.avgHrv?.let { "${it.roundToInt()} ms" } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (!bucket.isBaseline) bucket.deltaHrv else null,
                        higherIsBetter = true,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "RHR",
                    value = if (!bucket.isBaseline && bucket.deltaRhr != null) {
                        UnitConverter.formatSigned(bucket.deltaRhr, 1, "bpm")
                    } else {
                        bucket.avgRhr?.let { "${it.roundToInt()} bpm" } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (!bucket.isBaseline) bucket.deltaRhr else null,
                        higherIsBetter = false,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "Sleep",
                    value = if (!bucket.isBaseline && bucket.deltaSleepMinutes != null) {
                        val sign = if (bucket.deltaSleepMinutes >= 0.0) "+" else "-"
                        "$sign${UnitConverter.formatDurationMinutes(abs(bucket.deltaSleepMinutes).roundToInt())}"
                    } else {
                        bucket.avgSleepMinutes?.let { UnitConverter.formatDurationMinutes(it.roundToInt()) } ?: "—"
                    },
                    valueColor = deltaColor(
                        delta = if (!bucket.isBaseline) bucket.deltaSleepMinutes else null,
                        higherIsBetter = true,
                        muted = isMuted,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            if (!bucket.isBaseline &&
                bucket.deltaRecovery == null &&
                bucket.deltaHrv == null &&
                bucket.deltaRhr == null
            ) {
                Text(
                    text = "Averages shown — deltas appear once \"$baselineLabel\" reaches n ≥ ${bucket.minRequired}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BaselineBadge() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = "Baseline",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ConfidenceBadge(
    confidence: ImpactConfidence,
    pValue: Double?,
) {
    val color = when (confidence) {
        ImpactConfidence.STRONG -> RecoveryOptimal
        ImpactConfidence.LIKELY -> RecoveryModerate
        ImpactConfidence.NOISE -> FlagMuted
        ImpactConfidence.INSUFFICIENT -> FlagMuted
    }
    val text = if (pValue != null && pValue.isFinite() && confidence != ImpactConfidence.INSUFFICIENT) {
        String.format(Locale.US, "%s · p=%.2f", confidence.label, pValue)
    } else {
        confidence.label
    }
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun WarmupBar(sampleCount: Int, minRequired: Int) {
    val progress = (sampleCount.toFloat() / minRequired.toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "$sampleCount/$minRequired days logged — warming up",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

@Composable
private fun ImpactMetricCell(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun deltaColor(
    delta: Double?,
    higherIsBetter: Boolean,
    threshold: Double = 0.5,
    muted: Boolean = false,
): Color {
    if (muted) return MaterialTheme.colorScheme.onSurfaceVariant
    if (delta == null || abs(delta) < threshold) return MaterialTheme.colorScheme.onSurface
    val positive = if (higherIsBetter) delta > 0.0 else delta < 0.0
    return if (positive) RecoveryOptimal else RecoveryLow
}
