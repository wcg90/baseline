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
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.NoDrinks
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
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitImpactResult
import com.baseline.app.domain.model.HabitsImpactAnalysis
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.SameDayMoodBucket
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import com.baseline.app.domain.scoring.ImpactsCalculator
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
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class ImpactsUiState(
    val syncedDaysCount: Int = 0,
    val soberDaysOnly: Boolean = false,
    val groups: List<ImpactAnalysisGroup> = emptyList(),
    val valenceLinked: Boolean = false,
    val valenceStaleDays: Long? = null,
    val moodNextDayGroup: ImpactAnalysisGroup? = null,
    val sameDayRecoveryMood: SameDayRecoveryMoodAnalysis? = null,
    val regimenLinked: Boolean = false,
    val regimenStaleDays: Long? = null,
    val habitsAnalysis: HabitsImpactAnalysis? = null,
    val hiddenActiveHabits: List<HabitInfo> = emptyList(),
)

private data class BridgeBundle(
    val prefsValenceLinked: Boolean,
    val prefsRegimenLinked: Boolean,
    val valenceExportMs: Long?,
    val regimenExportMs: Long?,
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
            moods = moods,
            habits = habits,
            habitLogs = logs,
        )
    }

    val uiState: StateFlow<ImpactsUiState> = combine(
        repository.allDaysFlow,
        soberOnly,
        bridgeFlow,
    ) { days, excludeAlcohol, bridge ->
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val groups = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            excludeAlcoholConfounders = excludeAlcohol,
        )
        val moodNextDay = if (bridge.prefsValenceLinked) {
            ImpactsCalculator.analyzeMoodNextDay(
                days = days,
                moods = bridge.moods,
                excludeAlcoholConfounders = excludeAlcohol,
            )
        } else {
            null
        }
        val sameDayMood = if (bridge.prefsValenceLinked) {
            ImpactsCalculator.analyzeSameDayRecoveryToMood(
                days = days,
                moods = bridge.moods,
                excludeAlcoholConfounders = excludeAlcohol,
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
            )
        } else {
            null
        }
        val hiddenHabits = bridge.habits.filter { !it.isArchived && it.hiddenInImpacts }

        ImpactsUiState(
            syncedDaysCount = days.size,
            soberDaysOnly = excludeAlcohol,
            groups = groups,
            valenceLinked = bridge.prefsValenceLinked,
            valenceStaleDays = staleDaysIfOlderThan48h(bridge.valenceExportMs, nowMs),
            moodNextDayGroup = moodNextDay,
            sameDayRecoveryMood = sameDayMood,
            regimenLinked = bridge.prefsRegimenLinked,
            regimenStaleDays = staleDaysIfOlderThan48h(bridge.regimenExportMs, nowMs),
            habitsAnalysis = habitsAnalysis,
            hiddenActiveHabits = hiddenHabits,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImpactsUiState())

    fun toggleSoberDaysOnly() {
        soberOnly.update { !it }
    }

    fun setHabitHidden(habitId: Long, hidden: Boolean) {
        viewModelScope.launch {
            externalBridgeRepository.setHabitHidden(habitId, hidden)
        }
    }

    private fun staleDaysIfOlderThan48h(exportMs: Long?, nowMs: Long): Long? {
        if (exportMs == null || exportMs <= 0L) return null
        val ageHours = Duration.between(Instant.ofEpochMilli(exportMs), Instant.ofEpochMilli(nowMs)).toHours()
        return if (ageHours >= 48L) (ageHours / 24L).coerceAtLeast(2L) else null
    }
}

@Composable
fun ImpactsScreen(
    viewModel: ImpactsViewModel,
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
                        text = "Excluding alcohol-confounded pairs from Activity, Sleep Timing, Mood, and Habits. Alcohol card stays unfiltered.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }

        // Core Health Connect Impact Groups (Alcohol, Activity, Sleep Timing)
        items(state.groups, key = { it.category.name }) { group ->
            ImpactGroupCard(group = group)
        }

        // Valence Mood Overlays (only when linked)
        if (state.valenceLinked) {
            item(key = "valence_header") {
                SectionOverlayHeader(
                    title = "Mood (Valence)",
                    staleDays = state.valenceStaleDays,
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionOverlayHeader(
                        title = "Habits (Regimen)",
                        staleDays = state.regimenStaleDays,
                        modifier = Modifier.weight(1f),
                    )
                    if (habitsAnalysis.hiddenActiveCount > 0) {
                        TextButton(onClick = { showHiddenDialog = true }) {
                            Text("${habitsAnalysis.hiddenActiveCount} hidden")
                        }
                    }
                }
            }

            items(habitsAnalysis.readyHabits, key = { "habit_${it.habit.habitId}" }) { habitResult ->
                HabitImpactCard(
                    result = habitResult,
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
    modifier: Modifier = Modifier,
) {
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
        if (staleDays != null) {
            Surface(
                color = RecoveryModerate.copy(alpha = 0.16f),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = "Backup is $staleDays days old",
                    style = MaterialTheme.typography.labelSmall,
                    color = RecoveryModerate,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun ImpactGroupCard(group: ImpactAnalysisGroup) {
    val icon = when (group.category) {
        ImpactCategory.ALCOHOL -> Icons.Outlined.LocalBar
        ImpactCategory.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsRun
        ImpactCategory.SLEEP_TIMING -> Icons.Outlined.Bedtime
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
    onHide: () -> Unit,
) {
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
                            text = "Day D completion vs. Day D+1 recovery",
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

            ImpactBucketRow(bucket = result.notCompletedBucket, baselineLabel = "Not Completed")
            HorizontalDivider()
            ImpactBucketRow(bucket = result.completedBucket, baselineLabel = "Not Completed")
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
