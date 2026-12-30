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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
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
    val habitOutcome: HabitOutcomeMetric = HabitOutcomeMetric.RECOVERY,
    val availableHabitOutcomes: List<HabitOutcomeMetric> = listOf(HabitOutcomeMetric.RECOVERY),
    val groups: List<ImpactAnalysisGroup> = emptyList(),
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

class ImpactsViewModel(
    repository: BaselineRepository,
    private val externalBridgeRepository: ExternalBridgeRepository,
    preferencesRepository: BaselinePreferencesRepository,
) : ViewModel() {
    private val soberOnly = MutableStateFlow(false)
    private val selectedWindow = MutableStateFlow(ImpactsWindow.ALL)
    private val selectedHabitOutcome = MutableStateFlow(HabitOutcomeMetric.RECOVERY)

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
        soberOnly,
        selectedWindow,
        selectedHabitOutcome,
        bridgeFlow,
    ) { allDays, excludeAlcohol, window, habitOutcome, bridge ->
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
        val hiddenHabits = bridge.habits.filter { !it.isArchived && it.hiddenInImpacts }

        ImpactsUiState(
            syncedDaysCount = days.size,
            window = window,
            soberDaysOnly = excludeAlcohol,
            habitOutcome = effectiveOutcome,
            availableHabitOutcomes = availableOutcomes,
            groups = groups,
            valenceLinked = bridge.prefsValenceLinked,
            valenceStaleDays = ExternalBridgeFreshness.staleDaysIfStale(bridge.valenceExportMs, nowMs),
            valencePermissionLost = bridge.valencePermissionLost,
            moodNextDayGroup = moodNextDay,
            sameDayRecoveryMood = sameDayMood,
            regimenLinked = bridge.prefsRegimenLinked,
            regimenStaleDays = ExternalBridgeFreshness.staleDaysIfStale(bridge.regimenExportMs, nowMs),
            regimenPermissionLost = bridge.regimenPermissionLost,
            habitsAnalysis = habitsAnalysis,
            hiddenActiveHabits = hiddenHabits,
            effectiveAlcoholStartDate = effectiveAlcoholStartDate,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImpactsUiState())

    fun toggleSoberDaysOnly() {
        soberOnly.update { !it }
    }

    fun setWindow(window: ImpactsWindow) {
        selectedWindow.value = window
    }

    fun setHabitOutcome(metric: HabitOutcomeMetric) {
        selectedHabitOutcome.value = metric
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
    var warmingUpExpanded by remember { mutableStateOf(false) }
    var showHiddenDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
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
                    horizontalArrangement = Arrangement.SpaceBetween,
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
                    Text(
                        text = "${state.syncedDaysCount} days · n ≥ ${ImpactsCalculator.MIN_BUCKET_SIZE}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.soberDaysOnly) {
                    Text(
                        text = "Excluding drinking and untracked-alcohol days from non-Alcohol cards. Alcohol card stays unfiltered.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }

        // Core Health Connect Impact Groups (Alcohol, Activity, Sleep Timing)
        items(state.groups, key = { it.category.name }) { group ->
            ImpactGroupCard(
                group = group,
                effectiveAlcoholStartDate = state.effectiveAlcoholStartDate,
                onConfigureAlcoholTracking = onOpenSettings,
            )
        }

        // Valence Mood Overlays (only when linked)
        if (state.valenceLinked) {
            item(key = "valence_header") {
                SectionOverlayHeader(
                    title = "Mood (Valence)",
                    staleDays = state.valenceStaleDays,
                    permissionLost = state.valencePermissionLost,
                    onWarningClick = onOpenSettings,
                )
            }
            state.moodNextDayGroup?.let { moodGroup ->
                item(key = "mood_next_day") {
                    ImpactGroupCard(group = moodGroup)
                }
            }
            state.sameDayRecoveryMood?.let { sameDay ->
                item(key = "same_day_recovery_mood") {
                    SameDayRecoveryMoodCard(analysis = sameDay)
                }
            }
        }

        // Regimen Habits Overlay (only when linked)
        if (state.regimenLinked && state.habitsAnalysis != null) {
            val habitsAnalysis = state.habitsAnalysis!!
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

            items(habitsAnalysis.readyHabits, key = { "habit_${it.habit.habitId}" }) { habitResult ->
                HabitImpactCard(
                    result = habitResult,
                    outcomeMetric = state.habitOutcome,
                    onHide = { viewModel.setHabitHidden(habitResult.habit.habitId, true) },
                )
            }

            if (habitsAnalysis.readyHabits.isEmpty() && habitsAnalysis.warmingUpHabits.isEmpty()) {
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

            if (habitsAnalysis.warmingUpHabits.isNotEmpty()) {
                item(key = "habits_warming_up") {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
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
private fun ImpactGroupCard(
    group: ImpactAnalysisGroup,
    effectiveAlcoholStartDate: LocalDate? = null,
    onConfigureAlcoholTracking: (() -> Unit)? = null,
) {
    val icon = when (group.category) {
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

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
private fun SameDayRecoveryMoodCard(analysis: SameDayRecoveryMoodAnalysis) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
                    valueColor = deltaColor(if (useDelta) bucket.deltaPleasantness else null, higherIsBetter = true, threshold = 0.05),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "Energy",
                    value = if (!bucket.isBaseline && bucket.deltaEnergy != null) {
                        UnitConverter.formatSigned(bucket.deltaEnergy, 2)
                    } else {
                        bucket.avgEnergy?.let { String.format(Locale.US, "%.2f", it) } ?: "—"
                    },
                    valueColor = deltaColor(if (!bucket.isBaseline) bucket.deltaEnergy else null, higherIsBetter = true, threshold = 0.05),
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
) {
    val subtitle = when (outcomeMetric) {
        HabitOutcomeMetric.RECOVERY -> "Day D completion vs. Day D+1 recovery"
        HabitOutcomeMetric.MOOD -> "Day D completion vs. Day D+1 mood (1–6)"
        HabitOutcomeMetric.BLOOD_PRESSURE -> "Day D completion vs. Day D+1 blood pressure"
    }
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
                        if (useDelta) bucket.deltaSystolic else null,
                        higherIsBetter = false,
                        threshold = 1.0,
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
                        if (!bucket.isBaseline) bucket.deltaDiastolic else null,
                        higherIsBetter = false,
                        threshold = 1.0,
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
                    valueColor = deltaColor(if (useDelta) bucket.deltaRecovery else null, higherIsBetter = true),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "HRV",
                    value = if (!bucket.isBaseline && bucket.deltaHrv != null) {
                        UnitConverter.formatSigned(bucket.deltaHrv, 0, "ms")
                    } else {
                        bucket.avgHrv?.let { "${it.roundToInt()} ms" } ?: "—"
                    },
                    valueColor = deltaColor(if (!bucket.isBaseline) bucket.deltaHrv else null, higherIsBetter = true),
                    modifier = Modifier.weight(1f),
                )
                ImpactMetricCell(
                    label = "RHR",
                    value = if (!bucket.isBaseline && bucket.deltaRhr != null) {
                        UnitConverter.formatSigned(bucket.deltaRhr, 1, "bpm")
                    } else {
                        bucket.avgRhr?.let { "${it.roundToInt()} bpm" } ?: "—"
                    },
                    valueColor = deltaColor(if (!bucket.isBaseline) bucket.deltaRhr else null, higherIsBetter = false),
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
                        if (!bucket.isBaseline) bucket.deltaSleepMinutes else null,
                        higherIsBetter = true,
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
    val text = if (pValue != null && confidence != ImpactConfidence.NOISE) {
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
): Color {
    if (delta == null || abs(delta) < threshold) return MaterialTheme.colorScheme.onSurface
    val positive = if (higherIsBetter) delta > 0.0 else delta < 0.0
    return if (positive) RecoveryOptimal else RecoveryLow
}
