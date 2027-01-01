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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baseline.app.data.bridge.ExternalBridgeFreshness
import com.baseline.app.data.bridge.ExternalBridgeHealth
import com.baseline.app.data.health.HealthConnectAvailability
import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.data.preferences.GeminiModelOption
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.BloodPressureSummary
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.model.MorningBriefInsight
import com.baseline.app.domain.model.SleepDebtSummary
import com.baseline.app.domain.model.StrainTargetBand
import com.baseline.app.domain.model.TodayDetailSheet
import com.baseline.app.domain.model.TrendSection
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.model.WorkdaySource
import com.baseline.app.ui.share.DoctorBpReportGenerator
import com.baseline.app.ui.theme.BodyFatAmber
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
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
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
    onOpenTrends: (TrendSection) -> Unit = {},
    onOpenImpacts: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeSheet by remember { mutableStateOf<TodayDetailSheet?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showWorkdayDialog by remember { mutableStateOf(false) }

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
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { viewModel.stepDate(-1) },
                                enabled = state.earliestDate != null && state.selectedDate.isAfter(state.earliestDate),
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronLeft,
                                    contentDescription = "Previous day",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Surface(
                                onClick = { showDatePicker = true },
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = state.selectedDate.format(dateHeaderFormatter),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                            IconButton(
                                onClick = { viewModel.stepDate(1) },
                                enabled = !state.isViewingToday,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = "Next day",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        if (!state.isViewingToday) {
                            AssistChip(
                                onClick = viewModel::jumpToToday,
                                label = { Text("Today") },
                            )
                        } else {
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
                    if (state.hasWorkdayTracking) {
                        val wd = state.selectedDateWorkday
                        val pillLabel = when {
                            wd == null -> "Set workday"
                            wd.isWorkday && wd.source == WorkdaySource.MANUAL -> "Workday · Edited"
                            wd.isWorkday -> "Workday"
                            wd.source == WorkdaySource.MANUAL -> "Day off · Edited"
                            else -> "Day off"
                        }
                        val pillIcon = if (wd?.isWorkday == true) {
                            Icons.Outlined.WorkOutline
                        } else {
                            Icons.Outlined.Weekend
                        }
                        val containerColor = when {
                            wd == null -> MaterialTheme.colorScheme.surfaceContainerHigh
                            wd.isWorkday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        }
                        val contentColor = when {
                            wd == null -> MaterialTheme.colorScheme.onSurfaceVariant
                            wd.isWorkday -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                        Surface(
                            onClick = { showWorkdayDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            color = containerColor,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = pillIcon,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = pillLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentColor,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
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

            if (state.bridgeAlerts.isNotEmpty()) {
                item {
                    BridgeStalenessBanner(
                        alerts = state.bridgeAlerts,
                        onOpenSettings = onOpenSettings,
                    )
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
                        onClick = { activeSheet = TodayDetailSheet.Recovery },
                        modifier = Modifier.weight(1.15f),
                    )
                    StrainHeroCard(
                        today = state.todayMetric,
                        strainTarget = state.strainTarget,
                        warmupDaysRemaining = state.warmupDaysRemaining,
                        onClick = { activeSheet = TodayDetailSheet.Strain },
                        modifier = Modifier.weight(0.85f),
                    )
                }
            }

            // Optional AI Morning Brief Insight Card
            state.morningBriefInsight?.let { insight ->
                item {
                    MorningBriefInsightCard(insight = insight)
                }
            }

            // Sleep + 7d Debt Hero Card
            item {
                SleepHeroCard(
                    today = state.todayMetric,
                    sleepDebt = state.sleepDebt,
                    onClick = { activeSheet = TodayDetailSheet.Sleep },
                )
            }

            // 5-Pill Health Monitor Strip
            if (state.healthMonitor.isNotEmpty()) {
                item {
                    HealthMonitorStrip(
                        items = state.healthMonitor,
                        onSelect = { kind -> activeSheet = TodayDetailSheet.HealthMonitor(kind) },
                    )
                }
            }

            // EWMA Weight Trend Card
            item {
                WeightTrendCard(
                    summary = state.weightTrend,
                    sparkline = state.weightSparklinePoints,
                    weightUnit = state.weightUnit,
                    onClick = { activeSheet = TodayDetailSheet.Weight },
                )
            }

            // Blood Pressure 7d/30d Card
            item {
                BloodPressureCard(
                    summary = state.bloodPressure,
                    onClick = { activeSheet = TodayDetailSheet.BloodPressure },
                )
            }

            // Steps & Workouts Card
            item {
                ActivityCard(
                    today = state.todayMetric,
                    activeHourStepThreshold = state.activeHourStepThreshold,
                    onClick = { activeSheet = TodayDetailSheet.Activity },
                )
            }

            // Optional Nutrition Card (shown only when nutrition/caffeine data exists)
            if (state.showNutritionCard) {
                item {
                    NutritionCard(
                        today = state.todayMetric,
                        onClick = { activeSheet = TodayDetailSheet.Nutrition },
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (showDatePicker) {
        val initialMillis = state.selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val earliestMillis = state.earliestDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val maxMillis = state.logicalToday.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val afterMin = earliestMillis == null || utcTimeMillis >= earliestMillis
                    return afterMin && utcTimeMillis <= maxMillis
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { ms ->
                            val picked = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            viewModel.selectDate(picked)
                        }
                        showDatePicker = false
                    },
                ) {
                    Text("Select")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showWorkdayDialog) {
        val dateIso = state.selectedDate.toString()
        val currentWd = state.selectedDateWorkday
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showWorkdayDialog = false },
            title = { Text(state.selectedDate.format(dateHeaderFormatter)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = when {
                            currentWd == null -> "No workday status recorded for this day."
                            currentWd.source == WorkdaySource.MANUAL ->
                                "Manually set to ${if (currentWd.isWorkday) "Workday" else "Day off"}."
                            else ->
                                "Detected from calendar as ${if (currentWd.isWorkday) "Workday" else "Day off"}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val isWork = currentWd?.isWorkday == true
                        val isOff = currentWd?.isWorkday == false
                        if (isWork) {
                            Button(
                                onClick = {
                                    viewModel.setWorkdayOverride(dateIso, true)
                                    showWorkdayDialog = false
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Workday")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.setWorkdayOverride(dateIso, true)
                                    showWorkdayDialog = false
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Workday")
                            }
                        }
                        if (isOff) {
                            Button(
                                onClick = {
                                    viewModel.setWorkdayOverride(dateIso, false)
                                    showWorkdayDialog = false
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Day off")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.setWorkdayOverride(dateIso, false)
                                    showWorkdayDialog = false
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Day off")
                            }
                        }
                    }
                    if (currentWd?.source == WorkdaySource.MANUAL && state.workdayCalendarEnabled) {
                        TextButton(
                            onClick = {
                                viewModel.clearWorkdayOverride(dateIso)
                                showWorkdayDialog = false
                            },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("Reset to Calendar")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showWorkdayDialog = false }) { Text("Close") }
            },
        )
    }

    val currentSheet = activeSheet
    if (currentSheet != null) {
        val healthConnectReady =
            state.healthConnectStatus.availability == HealthConnectAvailability.AVAILABLE &&
                state.healthConnectStatus.anyGranted
        TodayDetailBottomSheet(
            sheet = currentSheet,
            details = state.details,
            weightUnit = state.weightUnit,
            healthConnectReady = healthConnectReady,
            onDismiss = { activeSheet = null },
            onOpenTrends = onOpenTrends,
            onOpenImpacts = onOpenImpacts,
            onOpenSettings = onOpenSettings,
            onExportBpPdf = {
                scope.launch {
                    DoctorBpReportGenerator.generateAndShare(
                        context = context,
                        allDays = state.allDaysForReport,
                        windowDays = 90,
                        weightUnit = state.weightUnit,
                    )
                }
            },
        )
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
    onClick: () -> Unit,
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
        onClick = onClick,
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
                    text = "RECOVERY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CardChevron()
            }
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
    strainTarget: StrainTargetBand?,
    warmupDaysRemaining: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strain = today?.strainScore?.roundToInt()
    ElevatedCard(
        onClick = onClick,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.LocalFireDepartment,
                        contentDescription = null,
                        tint = StrainBlue,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "STRAIN",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CardChevron()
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
                    text = when {
                        strain == null && warmupDaysRemaining > 0 -> "Warm-up: ${warmupDaysRemaining}d left"
                        strainTarget != null -> "Target ${strainTarget.min}–${strainTarget.max}"
                        else -> "vs 60d p90"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (strainTarget != null && warmupDaysRemaining == 0) {
                        StrainBlue
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun MorningBriefInsightCard(
    insight: MorningBriefInsight,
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
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "MORNING BRIEF INSIGHT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                ) {
                    Text(
                        text = GeminiModelOption.badgeLabel(insight.model),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            Text(
                text = insight.headline,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            Text(
                text = insight.notableTrend,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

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
                        text = "Today's Tip",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = insight.actionableTip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun SleepHeroCard(
    today: DailyMetricSnapshot?,
    sleepDebt: SleepDebtSummary?,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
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
                    CardChevron()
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

            val rem = today?.sleepRemMinutes ?: 0
            val deep = today?.sleepDeepMinutes ?: 0
            val light = today?.sleepLightMinutes ?: 0
            val awake = today?.sleepAwakeMinutes ?: 0
            val stageTotal = rem + deep + light + awake
            if (stageTotal > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    ) {
                        if (deep > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(deep.toFloat())
                                    .fillMaxSize()
                                    .background(Color(0xFF4338CA)),
                            )
                        }
                        if (rem > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(rem.toFloat())
                                    .fillMaxSize()
                                    .background(Color(0xFF8B5CF6)),
                            )
                        }
                        if (light > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(light.toFloat())
                                    .fillMaxSize()
                                    .background(Color(0xFF818CF8)),
                            )
                        }
                        if (awake > 0) {
                            Box(
                                modifier = Modifier
                                    .weight(awake.toFloat())
                                    .fillMaxSize()
                                    .background(Color(0xFFE0A422)),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Deep ${UnitConverter.formatDurationMinutes(deep)} · REM ${UnitConverter.formatDurationMinutes(rem)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        today?.sleepEfficiencyPct?.let { eff ->
                            Text(
                                text = "Eff ${eff.roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = SleepIndigo,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthMonitorStrip(
    items: List<HealthMonitorItem>,
    onSelect: (HealthMonitorKind) -> Unit,
) {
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
                    onClick = { onSelect(item.kind) },
                    modifier = Modifier.animateItem(),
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
    weightUnit: WeightUnit,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    summary?.weeklyRateKg?.let { rate ->
                        Surface(
                            color = WeightTeal.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = UnitConverter.formatWeeklyWeightRate(rate, weightUnit),
                                style = MaterialTheme.typography.labelSmall,
                                color = WeightTeal,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    CardChevron()
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = summary?.latestEwmaKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val subtitle = buildList {
                        summary?.latestRawKg?.let { add("Raw ${UnitConverter.formatWeight(it, weightUnit)}") }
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
private fun BloodPressureCard(
    summary: BloodPressureSummary?,
    onClick: () -> Unit,
) {
    val zoneColor = when (summary?.zone) {
        AhaBloodPressureZone.NORMAL -> BpNormal
        AhaBloodPressureZone.ELEVATED -> BpElevated
        AhaBloodPressureZone.STAGE_1 -> BpStage1
        AhaBloodPressureZone.STAGE_2 -> BpStage2
        AhaBloodPressureZone.CRISIS -> BpCrisis
        null -> MaterialTheme.colorScheme.outline
    }

    val baseContainer = MaterialTheme.colorScheme.surfaceContainerLow
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (summary?.zone != null) {
                zoneColor.copy(alpha = 0.08f).compositeOver(baseContainer)
            } else {
                baseContainer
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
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
                    CardChevron()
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
            text = "$label · $readings ${if (readings == 1) "reading" else "readings"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActivityCard(
    today: DailyMetricSnapshot?,
    activeHourStepThreshold: Int,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "ACTIVITY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CardChevron()
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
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
            val activeHours = today?.activeHours
            if (activeHours != null) {
                val hourlySteps = remember(today.hourlyStepsCsv) {
                    MovementRhythmHelper.decodeHourlyStepsCsv(today.hourlyStepsCsv)
                }
                val workoutMask = today.hourlyWorkoutMask ?: 0
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$activeHours active ${if (activeHours == 1) "hr" else "hrs"}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        today.longestSedentaryMinutes?.let { sit ->
                            Text(
                                text = "Longest sit ${UnitConverter.formatDurationMinutes(sit)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (hourlySteps != null) {
                        val activeColor = MaterialTheme.colorScheme.primary
                        val mutedColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp),
                        ) {
                            val startHour = 6
                            val endHour = 23
                            val count = endHour - startHour + 1
                            val slotW = size.width / count.toFloat()
                            val barW = (slotW * 0.62f).coerceAtLeast(3f)
                            val maxSteps = maxOf(
                                activeHourStepThreshold * 2,
                                (startHour..endHour).maxOfOrNull { hourlySteps[it] } ?: 0,
                            ).toFloat()
                            for (i in 0 until count) {
                                val h = startHour + i
                                val steps = hourlySteps[h]
                                val hasWorkout = (workoutMask and (1 shl h)) != 0
                                val isActive = steps >= activeHourStepThreshold || hasWorkout
                                val cx = slotW * i + (slotW - barW) / 2f
                                if (isActive) {
                                    val frac = if (hasWorkout && steps < activeHourStepThreshold) {
                                        0.7f
                                    } else {
                                        (steps / maxSteps).coerceIn(0.32f, 1f)
                                    }
                                    val barH = size.height * frac
                                    drawRoundRect(
                                        color = if (hasWorkout) StrainBlue else activeColor,
                                        topLeft = Offset(cx, size.height - barH),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(3f, 3f),
                                    )
                                } else {
                                    drawRoundRect(
                                        color = mutedColor,
                                        topLeft = Offset(cx, size.height - 4.dp.toPx()),
                                        size = Size(barW, 4.dp.toPx()),
                                        cornerRadius = CornerRadius(2f, 2f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NutritionCard(
    today: DailyMetricSnapshot?,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Restaurant,
                        contentDescription = null,
                        tint = BodyFatAmber,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "NUTRITION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                CardChevron()
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = today?.nutritionCaloriesKcal?.roundToInt()?.let { "$it kcal" } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val macros = buildList {
                        today?.nutritionProteinGrams?.let { add("P ${it.roundToInt()}g") }
                        today?.nutritionCarbsGrams?.let { add("C ${it.roundToInt()}g") }
                        today?.nutritionFatGrams?.let { add("F ${it.roundToInt()}g") }
                    }.joinToString(" · ").ifEmpty { "No macros logged" }
                    Text(
                        text = macros,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                today?.caffeineMg?.let { mg ->
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${mg.roundToInt()} mg",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Caffeine",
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
private fun CardChevron() {
    Icon(
        imageVector = Icons.Outlined.ChevronRight,
        contentDescription = "Open details",
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.size(16.dp),
    )
}

@Composable
private fun BridgeStalenessBanner(
    alerts: List<ExternalBridgeHealth>,
    onOpenSettings: () -> Unit,
) {
    val bgColor = RecoveryModerate.copy(alpha = 0.14f)
        .compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)
    Surface(
        onClick = onOpenSettings,
        shape = RoundedCornerShape(16.dp),
        color = bgColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = RecoveryModerate,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = alerts.joinToString(" · ") { ExternalBridgeFreshness.summaryLabel(it) },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = RecoveryModerate,
                )
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = "Open Settings",
                    tint = RecoveryModerate,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
