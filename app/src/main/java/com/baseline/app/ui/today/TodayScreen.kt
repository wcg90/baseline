package com.baseline.app.ui.today

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.BloodPressureSummary
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.ui.theme.BpCrisis
import com.baseline.app.ui.theme.BpElevated
import com.baseline.app.ui.theme.BpNormal
import com.baseline.app.ui.theme.BpStage1
import com.baseline.app.ui.theme.BpStage2
import com.baseline.app.ui.theme.FlagAlert
import com.baseline.app.ui.theme.FlagMuted
import com.baseline.app.ui.theme.FlagNormal
import com.baseline.app.ui.theme.FlagWatch
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal
import com.baseline.app.ui.theme.SleepIndigo
import com.baseline.app.ui.theme.StrainBlue
import com.baseline.app.ui.theme.WeightTeal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val dateHeaderFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)
private val syncTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = viewModel::refresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = state.logicalToday.format(dateHeaderFormatter),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.lastSyncEpochMs?.let { ts ->
                        val label = Instant.ofEpochMilli(ts)
                            .atZone(ZoneId.systemDefault())
                            .format(syncTimeFormatter)
                        Text(
                            text = "Synced $label",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.healthConnectStatus.availability != HealthConnectAvailability.AVAILABLE ||
                !state.healthConnectStatus.anyGranted
            ) {
                item {
                    ConnectHealthCard(
                        availability = state.healthConnectStatus.availability,
                        onOpenSettings = onOpenSettings,
                    )
                }
            }

            if (state.lastError != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.lastError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            // Hero Row: Recovery Gauge + Strain Card
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RecoveryHeroCard(
                        today = state.todayMetric,
                        warmupDaysRemaining = state.warmupDaysRemaining,
                        modifier = Modifier.weight(1.15f),
                    )
                    StrainHeroCard(
                        today = state.todayMetric,
                        warmupDaysRemaining = state.warmupDaysRemaining,
                        modifier = Modifier.weight(0.85f),
                    )
                }
            }

            // Sleep + 7d Debt Hero Card
            item {
                SleepHeroCard(
                    today = state.todayMetric,
                    sleepDebt = state.sleepDebt,
                )
            }

            // 5-Pill Health Monitor Strip
            if (state.healthMonitor.isNotEmpty()) {
                item {
                    HealthMonitorStrip(items = state.healthMonitor)
                }
            }

            // EWMA Weight Trend Card
            item {
                WeightTrendCard(
                    summary = state.weightTrend,
                    sparkline = state.weightSparklinePoints,
                )
            }

            // Blood Pressure 7d/30d Card
            item {
                BloodPressureCard(summary = state.bloodPressure)
            }

            // Steps & Workouts Card
            item {
                ActivityCard(today = state.todayMetric)
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ConnectHealthCard(
    availability: HealthConnectAvailability,
    onOpenSettings: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.HealthAndSafety,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (availability == HealthConnectAvailability.AVAILABLE) {
                        "Connect Health Connect"
                    } else {
                        "Health Connect Unavailable"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = if (availability == HealthConnectAvailability.AVAILABLE) {
                    "Grant read-only access to sleep, HRV, RHR, activity, weight, and blood pressure to start your 90-day offline backfill."
                } else {
                    "Install or update Health Connect from the Play Store, then return to Settings to grant permissions."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            )
            Button(onClick = onOpenSettings) {
                Text(if (availability == HealthConnectAvailability.AVAILABLE) "Open Permissions" else "View Status")
            }
        }
    }
}

@Composable
private fun RecoveryHeroCard(
    today: DailyMetricSnapshot?,
    warmupDaysRemaining: Int,
    modifier: Modifier = Modifier,
) {
    val score = today?.recoveryScore?.roundToInt()
    val accent = when {
        score == null -> MaterialTheme.colorScheme.outline
        score >= 67 -> RecoveryOptimal
        score >= 34 -> RecoveryModerate
        else -> RecoveryLow
    }
    val statusLabel = when {
        score == null && warmupDaysRemaining > 0 -> "$warmupDaysRemaining d to baseline"
        score == null -> "Awaiting data"
        score >= 67 -> "Primed"
        score >= 34 -> "Moderate"
        else -> "Recover"
    }

    ElevatedCard(
        modifier = modifier.height(176.dp),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "RECOVERY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp),
                contentAlignment = Alignment.Center,
            ) {
                val trackColor = MaterialTheme.colorScheme.surfaceVariant
                Canvas(modifier = Modifier.size(92.dp)) {
                    val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round)
                    val inset = stroke.width / 2f
                    val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
                    drawArc(
                        color = trackColor,
                        startAngle = 140f,
                        sweepAngle = 260f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = stroke,
                    )
                    if (score != null) {
                        drawArc(
                            color = accent,
                            startAngle = 140f,
                            sweepAngle = 260f * (score / 100f).coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = stroke,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = score?.let { "$it%" } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (score != null) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "HRV ${today?.hrvRmssdMs?.roundToInt()?.let { "$it ms" } ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "RHR ${today?.restingHrBpm?.roundToInt()?.let { "$it" } ?: "—"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StrainHeroCard(
    today: DailyMetricSnapshot?,
    warmupDaysRemaining: Int,
    modifier: Modifier = Modifier,
) {
    val strain = today?.strainScore?.roundToInt()
    ElevatedCard(
        modifier = modifier.height(176.dp),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "STRAIN",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    imageVector = Icons.Outlined.LocalFireDepartment,
                    contentDescription = null,
                    tint = StrainBlue,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = strain?.toString() ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    color = if (strain != null) StrainBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { ((strain ?: 0) / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = StrainBlue,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
            Column {
                Text(
                    text = today?.activeCaloriesKcal?.roundToInt()?.let { "$it kcal" } ?: "— kcal",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = if (strain == null && warmupDaysRemaining > 0) {
                        "Warm-up: ${warmupDaysRemaining}d left"
                    } else {
                        "vs 60d p90"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SleepHeroCard(
    today: DailyMetricSnapshot?,
    sleepDebt: SleepDebtSummary?,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
                        imageVector = Icons.Outlined.Bedtime,
                        contentDescription = null,
                        tint = SleepIndigo,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SLEEP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                sleepDebt?.consistencyScore?.let { c ->
                    Surface(
                        color = SleepIndigo.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "Consistency $c%",
                            style = MaterialTheme.typography.labelSmall,
                            color = SleepIndigo,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = today?.sleepMinutes?.let { UnitConverter.formatDurationMinutes(it) } ?: "—",
                        style = MaterialTheme.typography.displaySmall,
                    )
                    val windowText = if (today?.sleepStartEpochMs != null && today.sleepEndEpochMs != null) {
                        "${UnitConverter.formatTimeOfDay(today.sleepStartEpochMs)} – ${
                            UnitConverter.formatTimeOfDay(today.sleepEndEpochMs)
                        }"
                    } else {
                        "Target ${UnitConverter.formatDurationMinutes(sleepDebt?.targetMinutes ?: 450)}"
                    }
                    Text(
                        text = windowText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    val debt = sleepDebt?.debtMinutes7d ?: 0
                    val debtText = when {
                        sleepDebt == null || sleepDebt.validDaysCount == 0 -> "—"
                        debt > 0 -> "${UnitConverter.formatDurationMinutes(debt)} debt"
                        debt < 0 -> "${UnitConverter.formatDurationMinutes(abs(debt))} surplus"
                        else -> "On target"
                    }
                    val debtColor = when {
                        sleepDebt == null || sleepDebt.validDaysCount == 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                        debt > 90 -> RecoveryLow
                        debt > 30 -> RecoveryModerate
                        else -> RecoveryOptimal
                    }
                    Text(
                        text = debtText,
                        style = MaterialTheme.typography.titleMedium,
                        color = debtColor,
                    )
                    Text(
                        text = "7d rolling (${sleepDebt?.validDaysCount ?: 0} nights)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun HealthMonitorStrip(items: List<HealthMonitorItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "HEALTH MONITOR",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.kind.name }) { item ->
                val badgeColor = when (item.flag) {
                    HealthFlagLevel.NORMAL -> FlagNormal
                    HealthFlagLevel.WATCH -> FlagWatch
                    HealthFlagLevel.ALERT -> FlagAlert
                    HealthFlagLevel.INSUFFICIENT_DATA -> FlagMuted
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = badgeColor.copy(alpha = 0.12f),
                    tonalElevation = 1.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(badgeColor),
                            )
                            Text(
                                text = item.kind.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeColor,
                            )
                        }
                        Text(
                            text = item.currentValueDisplay ?: "—",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = item.deltaDisplay ?: if (item.flag == HealthFlagLevel.INSUFFICIENT_DATA) {
                                "Warming up"
                            } else {
                                item.flag.name.lowercase().replaceFirstChar { it.uppercaseChar() }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeightTrendCard(
    summary: WeightTrendSummary?,
    sparkline: List<Pair<Double?, Double?>>,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
                        imageVector = Icons.Outlined.MonitorWeight,
                        contentDescription = null,
                        tint = WeightTeal,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "EWMA WEIGHT TREND",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                summary?.weeklyRateKg?.let { rate ->
                    Surface(
                        color = WeightTeal.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = UnitConverter.formatWeeklyLbsRate(rate),
                            style = MaterialTheme.typography.labelSmall,
                            color = WeightTeal,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = summary?.latestEwmaKg?.let { UnitConverter.formatLbs(it) } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val subtitle = buildList {
                        summary?.latestRawKg?.let { add("Raw ${UnitConverter.formatLbs(it)}") }
                        summary?.latestBodyFatPct?.let { add(String.format(Locale.US, "%.1f%% BF", it)) }
                    }.joinToString(" · ").ifEmpty { "No weigh-ins yet" }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MiniWeightSparkline(
                    points = sparkline,
                    modifier = Modifier
                        .width(120.dp)
                        .height(48.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniWeightSparkline(
    points: List<Pair<Double?, Double?>>,
    modifier: Modifier = Modifier,
) {
    val dotColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    Canvas(modifier = modifier) {
        val allVals = points.flatMap { listOfNotNull(it.first, it.second) }
        if (allVals.size < 2 || points.size < 2) return@Canvas
        val minV = allVals.minOrNull()!!
        val maxV = allVals.maxOrNull()!!
        val span = (maxV - minV).coerceAtLeast(0.5)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)

        fun yFor(v: Double): Float {
            val frac = ((v - minV) / span).toFloat()
            return size.height - 6.dp.toPx() - frac * (size.height - 12.dp.toPx())
        }

        val ewmaPath = Path()
        var started = false
        points.forEachIndexed { idx, (raw, ewma) ->
            val x = idx * stepX
            if (raw != null) {
                drawCircle(color = dotColor, radius = 2.dp.toPx(), center = Offset(x, yFor(raw)))
            }
            if (ewma != null) {
                val y = yFor(ewma)
                if (!started) {
                    ewmaPath.moveTo(x, y)
                    started = true
                } else {
                    ewmaPath.lineTo(x, y)
                }
            }
        }
        if (started) {
            drawPath(
                path = ewmaPath,
                color = WeightTeal,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
private fun BloodPressureCard(summary: BloodPressureSummary?) {
    val zoneColor = when (summary?.zone) {
        AhaBloodPressureZone.NORMAL -> BpNormal
        AhaBloodPressureZone.ELEVATED -> BpElevated
        AhaBloodPressureZone.STAGE_1 -> BpStage1
        AhaBloodPressureZone.STAGE_2 -> BpStage2
        AhaBloodPressureZone.CRISIS -> BpCrisis
        null -> MaterialTheme.colorScheme.outline
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (summary?.zone != null) {
                zoneColor.copy(alpha = 0.08f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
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
                        imageVector = Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = zoneColor,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "BLOOD PRESSURE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                summary?.zone?.let { z ->
                    Surface(
                        color = zoneColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            text = "AHA ${z.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = zoneColor,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BpStatBlock(
                    label = "7-day avg",
                    sys = summary?.avg7dSystolic,
                    dia = summary?.avg7dDiastolic,
                    readings = summary?.readings7d ?: 0,
                )
                BpStatBlock(
                    label = "30-day avg",
                    sys = summary?.avg30dSystolic,
                    dia = summary?.avg30dDiastolic,
                    readings = summary?.readings30d ?: 0,
                )
            }
        }
    }
}

@Composable
private fun BpStatBlock(label: String, sys: Double?, dia: Double?, readings: Int) {
    Column {
        Text(
            text = if (sys != null && dia != null) {
                "${sys.roundToInt()}/${dia.roundToInt()} mmHg"
            } else {
                "—"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "$label · $readings readings",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActivityCard(today: DailyMetricSnapshot?) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.DirectionsWalk,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = today?.steps?.let { UnitConverter.formatNumber(it) } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Steps today",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FitnessCenter,
                    contentDescription = null,
                    tint = StrainBlue,
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = today?.workoutMinutes?.let { UnitConverter.formatDurationMinutes(it) } ?: "0m",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${today?.workoutCount ?: 0} workouts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
