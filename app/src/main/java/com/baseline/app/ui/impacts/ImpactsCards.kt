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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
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

@Composable
internal fun SectionOverlayHeader(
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
internal fun TopFindingsCard(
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
internal fun WarmingCoreGroupRow(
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
    ImpactCategory.CONSECUTIVE_SHORT_SLEEP -> Icons.Outlined.Bedtime
    ImpactCategory.CONSECUTIVE_HIGH_STRAIN -> Icons.Outlined.LocalFireDepartment
    ImpactCategory.ALCOHOL_48H_TAIL -> Icons.Outlined.LocalBar
    ImpactCategory.WORKDAY -> Icons.Outlined.WorkOutline
    ImpactCategory.WORK_TOMORROW -> Icons.Outlined.Bedtime
}

@Composable
internal fun ImpactsPlaybookCard(
    windowLabel: String,
    playbook: ImpactsPlaybookInsight?,
    isLoading: Boolean,
    errorMessage: String?,
    onGenerate: (forceRefresh: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Personal Playbook",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (playbook != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        ) {
                            Text(
                                text = GeminiModelOption.badgeLabel(playbook.model),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        IconButton(
                            onClick = { onGenerate(true) },
                            enabled = !isLoading,
                            modifier = Modifier.size(32.dp),
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh playbook",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (playbook == null) {
                Text(
                    text = "Distill your $windowLabel statistical impacts into biggest boosters, recovery drags, and one experiment for this week.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FilledTonalButton(
                    onClick = { onGenerate(false) },
                    enabled = !isLoading,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Summarizing Impacts…")
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Summarize Impacts")
                    }
                }
            } else {
                Text(
                    text = playbook.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (playbook.biggestBoosters.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "BIGGEST BOOSTERS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RecoveryOptimal,
                        )
                        playbook.biggestBoosters.forEach { bullet ->
                            Text(
                                text = "• $bullet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (playbook.topRecoveryDrags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "TOP RECOVERY DRAGS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = RecoveryLow,
                        )
                        playbook.topRecoveryDrags.forEach { bullet ->
                            Text(
                                text = "• $bullet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "This Week's Experiment",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = playbook.weeklyExperiment,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun ImpactGroupCard(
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
internal fun SameDayRecoveryMoodCard(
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
                    Text(analysis.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = analysis.subtitle,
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
internal fun HabitImpactCard(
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
internal fun WarmingHabitRow(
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
