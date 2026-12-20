package com.baseline.app.ui.impacts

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
import androidx.compose.material.icons.outlined.LocalBar
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.scoring.ImpactsCalculator
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryOptimal
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

data class ImpactsUiState(
    val syncedDaysCount: Int = 0,
    val groups: List<ImpactAnalysisGroup> = emptyList(),
)

class ImpactsViewModel(repository: BaselineRepository) : ViewModel() {
    val uiState: StateFlow<ImpactsUiState> = repository.allDaysFlow
        .map { days ->
            ImpactsUiState(
                syncedDaysCount = days.size,
                groups = ImpactsCalculator.analyze(days, ZoneId.systemDefault()),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ImpactsUiState())
}

@Composable
fun ImpactsScreen(
    viewModel: ImpactsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Next-day deltas across ${state.syncedDaysCount} synced days (minimum n = ${ImpactsCalculator.MIN_BUCKET_SIZE} per bucket).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        items(state.groups, key = { it.category.name }) { group ->
            ImpactGroupCard(group = group)
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun ImpactGroupCard(group: ImpactAnalysisGroup) {
    val icon = when (group.category) {
        ImpactCategory.ALCOHOL -> Icons.Outlined.LocalBar
        ImpactCategory.ACTIVITY -> Icons.AutoMirrored.Outlined.DirectionsRun
        ImpactCategory.SLEEP_TIMING -> Icons.Outlined.Bedtime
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
            }
            Text(
                text = "n = ${bucket.sampleCount}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!bucket.isReady) {
            val progress = (bucket.sampleCount.toFloat() / bucket.minRequired.toFloat()).coerceIn(0f, 1f)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "${bucket.sampleCount}/${bucket.minRequired} days logged — warming up",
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
private fun deltaColor(delta: Double?, higherIsBetter: Boolean): Color {
    if (delta == null || abs(delta) < 0.5) return MaterialTheme.colorScheme.onSurface
    val positive = if (higherIsBetter) delta > 0.0 else delta < 0.0
    return if (positive) RecoveryOptimal else RecoveryLow
}
