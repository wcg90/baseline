package com.baseline.app.ui.trends

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baseline.app.data.preferences.GeminiModelOption
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.TrendSection
import com.baseline.app.domain.model.TrendsPeriodInsight
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.BpTwoWindowSummary
import com.baseline.app.domain.scoring.BpWindowSummary
import com.baseline.app.domain.scoring.ImpactConfidence
import com.baseline.app.domain.scoring.PearsonCorrelationResult
import com.baseline.app.ui.theme.BodyFatAmber
import com.baseline.app.ui.theme.BpCrisis
import com.baseline.app.ui.theme.BpElevated
import com.baseline.app.ui.theme.BpNormal
import com.baseline.app.ui.theme.BpStage1
import com.baseline.app.ui.theme.BpStage2
import com.baseline.app.ui.theme.FlagMuted
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal
import com.baseline.app.ui.theme.SleepIndigo
import com.baseline.app.ui.theme.StrainBlue
import com.baseline.app.ui.theme.WeightTeal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val axisDateFmt = DateTimeFormatter.ofPattern("M/d", Locale.US)

@Composable
fun TrendsScreen(
    viewModel: TrendsViewModel,
    requestedSection: TrendSection? = null,
    onConsumedRequestedSection: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val orderedSections = remember(state.days) { orderTrendSections(state.days) }

    val showPeriodSummaryCard = state.hasGeminiApiKey && state.days.isNotEmpty()
    LaunchedEffect(requestedSection, state.days.isNotEmpty(), orderedSections, showPeriodSummaryCard) {
        val target = requestedSection ?: return@LaunchedEffect
        if (state.days.isNotEmpty()) {
            val idx = orderedSections.indexOf(target)
            if (target == TrendSection.COMPARE && !state.compareExpanded) {
                viewModel.toggleCompareExpanded()
            }
            if (idx >= 0) {
                val headerCount = 1 + if (showPeriodSummaryCard) 1 else 0
                listState.animateScrollToItem(idx + headerCount)
            }
        }
        onConsumedRequestedSection()
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "range_selector") {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                TrendRange.entries.forEachIndexed { index, range ->
                    SegmentedButton(
                        selected = state.range == range,
                        onClick = { viewModel.setRange(range) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = TrendRange.entries.size,
                        ),
                    ) {
                        Text(range.label, maxLines = 1)
                    }
                }
            }
        }

        if (showPeriodSummaryCard) {
            item(key = "period_summary") {
                TrendsPeriodSummaryCard(
                    rangeLabel = state.range.label,
                    summary = state.periodSummary,
                    isLoading = state.isGeneratingSummary,
                    errorMessage = state.summaryError,
                    onGenerate = { force -> viewModel.generatePeriodSummary(forceRefresh = force) },
                    modifier = Modifier.animateItem(),
                )
            }
        }

        if (state.days.isEmpty()) {
            item(key = "empty_state") {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("No trend data yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Connect Health Connect and sync your history to plot weight, recovery, sleep, strain, and blood pressure trends.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(orderedSections, key = { it.name }) { section ->
                val itemMod = Modifier.animateItem()
                val hasData = hasTrendDataInWindow(section, state.days)
                when (section) {
                    TrendSection.WEIGHT -> if (hasData) {
                        WeightTrendChartCard(
                            days = state.days,
                            weightUnit = state.weightUnit,
                            showBodyFat = state.showBodyFatOverlay,
                            onToggleBodyFat = viewModel::toggleBodyFatOverlay,
                            modifier = itemMod,
                        )
                    } else {
                        EmptyTrendCard(
                            title = "Weight (${state.weightUnit.label})",
                            rangeLabel = state.range.label,
                            modifier = itemMod,
                        )
                    }
                    TrendSection.RECOVERY -> if (hasData) {
                        RecoveryHrvRhrChartCard(
                            days = state.days,
                            showRecovery = state.showRecoverySeries,
                            showHrv = state.showHrvSeries,
                            showRhr = state.showRhrSeries,
                            onToggleRecovery = viewModel::toggleRecoverySeries,
                            onToggleHrv = viewModel::toggleHrvSeries,
                            onToggleRhr = viewModel::toggleRhrSeries,
                            modifier = itemMod,
                        )
                    } else {
                        EmptyTrendCard(
                            title = "Recovery, HRV & RHR",
                            rangeLabel = state.range.label,
                            modifier = itemMod,
                        )
                    }
                    TrendSection.SLEEP -> if (hasData) {
                        SleepTrendChartCard(
                            days = state.days,
                            sleepTargetMinutes = state.sleepTargetMinutes,
                            modifier = itemMod,
                        )
                    } else {
                        EmptyTrendCard(
                            title = "Sleep Duration & Stages",
                            rangeLabel = state.range.label,
                            modifier = itemMod,
                        )
                    }
                    TrendSection.STRAIN -> if (hasData) {
                        StrainActivityChartCard(
                            days = state.days,
                            mode = state.strainMode,
                            onSelectMode = viewModel::setStrainMode,
                            modifier = itemMod,
                        )
                    } else {
                        EmptyTrendCard(
                            title = "Strain & Activity",
                            rangeLabel = state.range.label,
                            modifier = itemMod,
                        )
                    }
                    TrendSection.BLOOD_PRESSURE -> if (hasData) {
                        BloodPressureChartCard(
                            days = state.days,
                            bpSummary = state.bpSummary,
                            showAmPmSplit = state.showBpAmPmSplit,
                            onToggleAmPm = viewModel::toggleBpAmPmSplit,
                            modifier = itemMod,
                        )
                    } else {
                        EmptyTrendCard(
                            title = "Blood Pressure (mmHg)",
                            rangeLabel = state.range.label,
                            modifier = itemMod,
                        )
                    }
                    TrendSection.COMPARE -> CompareAnyTwoChartCard(
                        days = state.days,
                        weightUnit = state.weightUnit,
                        moodsByDate = state.moodsByDate,
                        habitsPctByDate = state.habitsPctByDate,
                        effectiveAlcoholStartDate = state.effectiveAlcoholStartDate,
                        expanded = state.compareExpanded,
                        primary = state.comparePrimary,
                        overlay = state.compareOverlay,
                        lagMode = state.compareLagMode,
                        compareCorrelation = state.compareCorrelation,
                        comparePairedCount = state.comparePairedCount,
                        rankedPrimaryCandidates = state.rankedPrimaryCandidates,
                        rankedOverlayCandidates = state.rankedOverlayCandidates,
                        onToggleExpanded = viewModel::toggleCompareExpanded,
                        onSelectPrimary = viewModel::setComparePrimary,
                        onSelectOverlay = viewModel::setCompareOverlay,
                        onSelectLagMode = viewModel::setCompareLagMode,
                        modifier = itemMod,
                    )
                }
            }

            state.dayOfWeekSummary?.let { dowSummary ->
                item(key = "day_of_week_rhythm") {
                    DayOfWeekRhythmCard(
                        summary = dowSummary,
                        availableMetrics = state.availableDayOfWeekMetrics,
                        onSelectMetric = viewModel::setDayOfWeekMetric,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }

        item(key = "bottom_spacer") { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun EmptyTrendCard(
    title: String,
    rangeLabel: String,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "No data in $rangeLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun WeightTrendChartCard(
    days: List<DailyMetricSnapshot>,
    weightUnit: WeightUnit,
    showBodyFat: Boolean,
    onToggleBodyFat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rawVals = days.map { it.weightKg?.let { kg -> UnitConverter.convertWeight(kg, weightUnit) } }
    val ewmaVals = days.map { it.ewmaWeightKg?.let { kg -> UnitConverter.convertWeight(kg, weightUnit) } }
    val bodyFat = days.map { it.bodyFatPct }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    var selectedIdx by remember(days.size, weightUnit) { mutableStateOf<Int?>(null) }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Weight (${weightUnit.label})", style = MaterialTheme.typography.titleMedium)
                    val latestEwma = ewmaVals.lastOrNull { it != null }
                    Text(
                        text = latestEwma?.let { String.format(Locale.US, "EWMA %.1f %s", it, weightUnit.label) }
                            ?: "No weight data",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilterChip(
                    selected = showBodyFat,
                    onClick = onToggleBodyFat,
                    label = { Text("Body Fat %") },
                )
            }

            InteractiveChartFrame(
                pointCount = days.size,
                height = 190.dp,
                leftGutter = 42.dp,
                selectedIndex = selectedIdx,
                onSelectIndex = { selectedIdx = it },
                readoutText = { idx ->
                    val d = days[idx]
                    val parts = buildList {
                        add(d.date.format(axisDateFmt))
                        val hasWeight = ewmaVals[idx] != null || rawVals[idx] != null
                        if (!hasWeight) {
                            add("No data")
                        } else {
                            ewmaVals[idx]?.let { add(String.format(Locale.US, "EWMA %.1f %s", it, weightUnit.label)) }
                            rawVals[idx]?.let { add(String.format(Locale.US, "Raw %.1f", it)) }
                        }
                        if (showBodyFat) {
                            add(bodyFat[idx]?.let { String.format(Locale.US, "BF %.1f%%", it) } ?: "BF —")
                        }
                    }
                    parts.joinToString(" · ")
                },
            ) { bounds, measurer, activeIdx ->
                val weightVals = (rawVals + ewmaVals).filterNotNull()
                if (weightVals.isEmpty()) return@InteractiveChartFrame
                val minW = weightVals.minOrNull()!! - 0.5
                val maxW = weightVals.maxOrNull()!! + 0.5

                drawHorizontalGridAndYAxis(
                    bounds = bounds,
                    textMeasurer = measurer,
                    minVal = minW,
                    maxVal = maxW,
                    ticks = 4,
                    gridColor = gridColor,
                    labelColor = labelColor,
                    formatLabel = { String.format(Locale.US, "%.1f", it) },
                )

                days.indices.forEach { idx ->
                    val x = bounds.xForIndex(idx, days.size)
                    rawVals[idx]?.let { w ->
                        val r = if (idx == activeIdx) 4.5.dp.toPx() else 2.8.dp.toPx()
                        drawCircle(color = dotColor, radius = r, center = Offset(x, bounds.yForValue(w, minW, maxW)))
                    }
                }
                drawBoundSeriesPath(
                    values = ewmaVals,
                    bounds = bounds,
                    minVal = minW,
                    maxVal = maxW,
                    color = WeightTeal,
                    strokeWidthPx = 2.6.dp.toPx(),
                    highlightIdx = activeIdx,
                )

                if (showBodyFat) {
                    val bfVals = bodyFat.filterNotNull()
                    if (bfVals.isNotEmpty()) {
                        val minBf = bfVals.minOrNull()!! - 0.5
                        val maxBf = bfVals.maxOrNull()!! + 0.5
                        drawBoundSeriesPath(
                            values = bodyFat,
                            bounds = bounds,
                            minVal = minBf,
                            maxVal = maxBf,
                            color = BodyFatAmber,
                            strokeWidthPx = 2.dp.toPx(),
                            dashed = true,
                            highlightIdx = activeIdx,
                        )
                    }
                }
            }

            AxisLabelsRow(days)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendDot("EWMA", WeightTeal)
                LegendDot("Raw", dotColor)
                if (showBodyFat) LegendDot("Body Fat %", BodyFatAmber)
            }
        }
    }
}

@Composable
private fun RecoveryHrvRhrChartCard(
    days: List<DailyMetricSnapshot>,
    showRecovery: Boolean,
    showHrv: Boolean,
    showRhr: Boolean,
    onToggleRecovery: () -> Unit,
    onToggleHrv: () -> Unit,
    onToggleRhr: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    var selectedIdx by remember(days.size) { mutableStateOf<Int?>(null) }

    val hrvVals = days.mapNotNull { it.hrvRmssdMs }
    val rhrVals = days.mapNotNull { it.restingHrBpm }
    val activeCount = (if (showRecovery) 1 else 0) + (if (showHrv) 1 else 0) + (if (showRhr) 1 else 0)

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text("Recovery, HRV & RHR", style = MaterialTheme.typography.titleMedium)
                val latestRec = days.lastOrNull { it.recoveryScore != null }?.recoveryScore?.roundToInt()
                val avgHrv = hrvVals.takeIf { it.isNotEmpty() }?.average()
                val avgRhr = rhrVals.takeIf { it.isNotEmpty() }?.average()
                Text(
                    text = buildList {
                        latestRec?.let { add("Rec $it%") }
                        avgHrv?.let { add(String.format(Locale.US, "HRV %.0f ms", it)) }
                        avgRhr?.let { add(String.format(Locale.US, "RHR %.0f bpm", it)) }
                    }.joinToString(" · ").ifEmpty { "Waiting for 7-day baseline" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = showRecovery, onClick = onToggleRecovery, label = { Text("Recovery") })
                FilterChip(selected = showHrv, onClick = onToggleHrv, label = { Text("HRV") })
                FilterChip(selected = showRhr, onClick = onToggleRhr, label = { Text("RHR") })
            }

            InteractiveChartFrame(
                pointCount = days.size,
                height = 190.dp,
                leftGutter = 40.dp,
                selectedIndex = selectedIdx,
                onSelectIndex = { selectedIdx = it },
                readoutText = { idx ->
                    val d = days[idx]
                    buildList {
                        add(d.date.format(axisDateFmt))
                        if (showRecovery) {
                            add(d.recoveryScore?.let { "Rec ${it.roundToInt()}%" } ?: "Rec —")
                        }
                        if (showHrv) {
                            add(d.hrvRmssdMs?.let { "HRV ${it.roundToInt()} ms" } ?: "HRV —")
                        }
                        if (showRhr) {
                            add(d.restingHrBpm?.let { "RHR ${it.roundToInt()} bpm" } ?: "RHR —")
                        }
                    }.joinToString(" · ")
                },
            ) { bounds, measurer, activeIdx ->
                if (days.isEmpty()) return@InteractiveChartFrame

                val minH = (hrvVals.minOrNull() ?: 40.0) - 5.0
                val maxH = (hrvVals.maxOrNull() ?: 80.0) + 5.0
                val minR = ((rhrVals.minOrNull() ?: 50.0) - 3.0).coerceAtLeast(30.0)
                val maxR = (rhrVals.maxOrNull() ?: 70.0) + 3.0

                when {
                    activeCount == 1 && showHrv && hrvVals.isNotEmpty() -> drawHorizontalGridAndYAxis(
                        bounds, measurer, minH.coerceAtLeast(0.0), maxH, 5, gridColor, labelColor,
                        formatLabel = { "${it.roundToInt()}" },
                    )
                    activeCount == 1 && showRhr && rhrVals.isNotEmpty() -> drawHorizontalGridAndYAxis(
                        bounds, measurer, minR, maxR, 5, gridColor, labelColor,
                        formatLabel = { "${it.roundToInt()}" },
                    )
                    else -> drawHorizontalGridAndYAxis(
                        bounds, measurer, 0.0, 100.0, 5, gridColor, labelColor,
                        formatLabel = { "${it.roundToInt()}%" },
                    )
                }

                if (showRecovery) {
                    val baseY = bounds.yForValue(70.0, 0.0, 100.0)
                    drawLine(
                        color = RecoveryOptimal.copy(alpha = 0.4f),
                        start = Offset(bounds.left, baseY),
                        end = Offset(bounds.right, baseY),
                        strokeWidth = 1.2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                    drawBoundSeriesPath(
                        values = days.map { it.recoveryScore },
                        bounds = bounds,
                        minVal = 0.0,
                        maxVal = 100.0,
                        color = RecoveryOptimal,
                        strokeWidthPx = 2.6.dp.toPx(),
                        highlightIdx = activeIdx,
                    )
                }
                if (showHrv && hrvVals.isNotEmpty()) {
                    drawBoundSeriesPath(
                        values = days.map { it.hrvRmssdMs },
                        bounds = bounds,
                        minVal = minH.coerceAtLeast(0.0),
                        maxVal = maxH,
                        color = StrainBlue,
                        strokeWidthPx = 1.9.dp.toPx(),
                        highlightIdx = activeIdx,
                    )
                }
                if (showRhr && rhrVals.isNotEmpty()) {
                    drawBoundSeriesPath(
                        values = days.map { it.restingHrBpm },
                        bounds = bounds,
                        minVal = minR,
                        maxVal = maxR,
                        color = RecoveryLow,
                        strokeWidthPx = 1.9.dp.toPx(),
                        highlightIdx = activeIdx,
                    )
                }
            }

            AxisLabelsRow(days)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                if (showRecovery) LegendDot("Recovery %", RecoveryOptimal)
                if (showHrv) LegendDot("HRV", StrainBlue)
                if (showRhr) LegendDot("RHR", RecoveryLow)
            }
        }
    }
}

@Composable
private fun SleepTrendChartCard(
    days: List<DailyMetricSnapshot>,
    sleepTargetMinutes: Int,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    val missingColor = MaterialTheme.colorScheme.outlineVariant
    var selectedIdx by remember(days.size) { mutableStateOf<Int?>(null) }

    val targetHrs = sleepTargetMinutes / 60.0
    val maxHrs = maxOf(
        targetHrs + 1.5,
        days.mapNotNull { it.sleepMinutes?.let { m -> m / 60.0 } }.maxOrNull() ?: 8.0,
    ).coerceAtLeast(4.0)
    val trackedSleepDays = days.count { (it.sleepMinutes ?: 0) > 0 }
    val hasMissingSleep = trackedSleepDays < days.size
    val avgMins = days.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 } }.takeIf { it.isNotEmpty() }?.average()
    val hasStages = days.any {
        (it.sleepDeepMinutes ?: 0) + (it.sleepRemMinutes ?: 0) + (it.sleepLightMinutes ?: 0) > 0
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text("Sleep Duration & Stages", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = buildList {
                        avgMins?.let {
                            val countNote = if (hasMissingSleep) " ($trackedSleepDays/${days.size}d)" else ""
                            add("Avg ${UnitConverter.formatDurationMinutes(it.roundToInt())}$countNote")
                        }
                        add("Target ${UnitConverter.formatDurationMinutes(sleepTargetMinutes)}")
                    }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            InteractiveChartFrame(
                pointCount = days.size,
                height = 185.dp,
                leftGutter = 38.dp,
                selectedIndex = selectedIdx,
                onSelectIndex = { selectedIdx = it },
                readoutText = { idx ->
                    val d = days[idx]
                    val sleepMins = d.sleepMinutes?.takeIf { it > 0 }
                    if (sleepMins == null) {
                        "${d.date.format(axisDateFmt)} · No data"
                    } else {
                        buildList {
                            add(d.date.format(axisDateFmt))
                            add(UnitConverter.formatDurationMinutes(sleepMins))
                            d.sleepDeepMinutes?.takeIf { it > 0 }?.let { add("D ${UnitConverter.formatDurationMinutes(it)}") }
                            d.sleepRemMinutes?.takeIf { it > 0 }?.let { add("R ${UnitConverter.formatDurationMinutes(it)}") }
                            d.sleepEfficiencyPct?.let { add("Eff ${it.roundToInt()}%") }
                        }.joinToString(" · ")
                    }
                },
            ) { bounds, measurer, activeIdx ->
                drawHorizontalGridAndYAxis(
                    bounds = bounds,
                    textMeasurer = measurer,
                    minVal = 0.0,
                    maxVal = maxHrs,
                    ticks = 4,
                    gridColor = gridColor,
                    labelColor = labelColor,
                    formatLabel = { String.format(Locale.US, "%.0fh", it) },
                )

                val targetY = bounds.yForValue(targetHrs, 0.0, maxHrs)
                drawLine(
                    color = SleepIndigo.copy(alpha = 0.6f),
                    start = Offset(bounds.left, targetY),
                    end = Offset(bounds.right, targetY),
                    strokeWidth = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                )

                val barWidth = (bounds.width / days.size.coerceAtLeast(1) * 0.62f).coerceIn(2f, 18f)
                days.forEachIndexed { idx, d ->
                    val centerX = bounds.xForIndex(idx, days.size)
                    val x = centerX - barWidth / 2f
                    val deep = (d.sleepDeepMinutes ?: 0) / 60.0
                    val rem = (d.sleepRemMinutes ?: 0) / 60.0
                    val light = (d.sleepLightMinutes ?: 0) / 60.0
                    val stageSum = deep + rem + light
                    val alpha = if (activeIdx == null || activeIdx == idx) 1f else 0.45f

                    if (stageSum > 0.0) {
                        var cursorY = bounds.bottom
                        listOf(
                            deep to Color(0xFF4338CA),
                            rem to Color(0xFF8B5CF6),
                            light to Color(0xFF818CF8),
                        ).forEach { (hrs, color) ->
                            if (hrs > 0.0) {
                                val hPx = ((hrs / maxHrs) * bounds.height).toFloat()
                                drawRect(
                                    color = color.copy(alpha = alpha),
                                    topLeft = Offset(x, (cursorY - hPx).coerceAtLeast(bounds.top)),
                                    size = Size(barWidth, hPx),
                                )
                                cursorY -= hPx
                            }
                        }
                    } else {
                        val totalHrs = (d.sleepMinutes ?: 0) / 60.0
                        if (totalHrs > 0.0) {
                            val topY = bounds.yForValue(totalHrs, 0.0, maxHrs)
                            drawRoundRect(
                                color = SleepIndigo.copy(alpha = alpha),
                                topLeft = Offset(x, topY),
                                size = Size(barWidth, (bounds.bottom - topY).coerceAtLeast(0f)),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            )
                        } else {
                            drawCircle(
                                color = missingColor,
                                radius = (if (activeIdx == idx) 3f else 1.8f).dp.toPx(),
                                center = Offset(centerX, bounds.bottom),
                            )
                        }
                    }
                }
            }

            AxisLabelsRow(days)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (hasStages) {
                    LegendDot("Deep", Color(0xFF4338CA))
                    LegendDot("REM", Color(0xFF8B5CF6))
                    LegendDot("Light", Color(0xFF818CF8))
                } else {
                    LegendDot("Sleep", SleepIndigo)
                }
                if (hasMissingSleep) {
                    LegendDot("No data", missingColor)
                }
            }
        }
    }
}

@Composable
private fun StrainActivityChartCard(
    days: List<DailyMetricSnapshot>,
    mode: StrainChartMode,
    onSelectMode: (StrainChartMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    val missingColor = MaterialTheme.colorScheme.outlineVariant
    var selectedIdx by remember(days.size, mode) { mutableStateOf<Int?>(null) }

    val values = days.map { d ->
        when (mode) {
            StrainChartMode.STRAIN -> d.strainScore
            StrainChartMode.STEPS -> d.steps?.toDouble()
            StrainChartMode.CALORIES -> d.activeCaloriesKcal
            StrainChartMode.ACTIVE_HOURS -> d.activeHours?.toDouble()
        }
    }
    val nonNull = values.filterNotNull()
    val hasMissing = nonNull.size < days.size
    val maxVal = when (mode) {
        StrainChartMode.STRAIN -> 100.0
        StrainChartMode.STEPS -> maxOf(10_000.0, (nonNull.maxOrNull() ?: 10_000.0) * 1.1)
        StrainChartMode.CALORIES -> maxOf(500.0, (nonNull.maxOrNull() ?: 500.0) * 1.1)
        StrainChartMode.ACTIVE_HOURS -> maxOf(12.0, (nonNull.maxOrNull() ?: 12.0) * 1.15)
    }

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text("Strain & Activity", style = MaterialTheme.typography.titleMedium)
                val countNote = if (hasMissing) " (${nonNull.size}/${days.size}d)" else ""
                val avgText = nonNull.takeIf { it.isNotEmpty() }?.average()?.let { avg ->
                    when (mode) {
                        StrainChartMode.STRAIN -> "Avg ${avg.roundToInt()}$countNote"
                        StrainChartMode.STEPS -> "Avg ${UnitConverter.formatNumber(avg.toLong())} steps$countNote"
                        StrainChartMode.CALORIES -> "Avg ${avg.roundToInt()} kcal$countNote"
                        StrainChartMode.ACTIVE_HOURS -> String.format(Locale.US, "Avg %.1f hrs%s", avg, countNote)
                    }
                } ?: "No data in window"
                Text(
                    text = avgText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StrainChartMode.entries.forEach { m ->
                    FilterChip(
                        selected = mode == m,
                        onClick = { onSelectMode(m) },
                        label = { Text(m.label) },
                    )
                }
            }

            InteractiveChartFrame(
                pointCount = days.size,
                height = 180.dp,
                leftGutter = 44.dp,
                selectedIndex = selectedIdx,
                onSelectIndex = { selectedIdx = it },
                readoutText = { idx ->
                    val d = days[idx]
                    val v = values[idx]
                    val vText = when {
                        v == null -> "No data"
                        mode == StrainChartMode.STRAIN -> "Strain ${v.roundToInt()}"
                        mode == StrainChartMode.STEPS -> "${UnitConverter.formatNumber(v.toLong())} steps"
                        mode == StrainChartMode.ACTIVE_HOURS -> "${v.roundToInt()} active hrs"
                        else -> "${v.roundToInt()} kcal"
                    }
                    "${d.date.format(axisDateFmt)} · $vText"
                },
            ) { bounds, measurer, activeIdx ->
                drawHorizontalGridAndYAxis(
                    bounds = bounds,
                    textMeasurer = measurer,
                    minVal = 0.0,
                    maxVal = maxVal,
                    ticks = 4,
                    gridColor = gridColor,
                    labelColor = labelColor,
                    formatLabel = { v ->
                        if (mode == StrainChartMode.STEPS && v >= 1000.0) {
                            String.format(Locale.US, "%.0fk", v / 1000.0)
                        } else {
                            "${v.roundToInt()}"
                        }
                    },
                )

                val barWidth = (bounds.width / days.size.coerceAtLeast(1) * 0.6f).coerceIn(2f, 18f)
                val minBarPx = 2.5.dp.toPx()
                days.indices.forEach { idx ->
                    val centerX = bounds.xForIndex(idx, days.size)
                    val v = values[idx]
                    if (v == null) {
                        drawCircle(
                            color = missingColor,
                            radius = (if (activeIdx == idx) 3f else 1.8f).dp.toPx(),
                            center = Offset(centerX, bounds.bottom),
                        )
                        return@forEach
                    }
                    val x = centerX - barWidth / 2f
                    val alpha = if (activeIdx == null || activeIdx == idx) 0.9f else 0.4f
                    if (v <= 0.0) {
                        drawRoundRect(
                            color = StrainBlue.copy(alpha = alpha),
                            topLeft = Offset(x, bounds.bottom - minBarPx),
                            size = Size(barWidth, minBarPx),
                            cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                        )
                    } else {
                        val topY = bounds.yForValue(v, 0.0, maxVal)
                        val hPx = (bounds.bottom - topY).coerceAtLeast(minBarPx)
                        drawRoundRect(
                            color = StrainBlue.copy(alpha = alpha),
                            topLeft = Offset(x, bounds.bottom - hPx),
                            size = Size(barWidth, hPx),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                        )
                    }
                }
            }

            AxisLabelsRow(days)
            if (hasMissing) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    LegendDot(mode.label, StrainBlue)
                    LegendDot("No data", missingColor)
                }
            }
        }
    }
}

@Composable
private fun BloodPressureChartCard(
    days: List<DailyMetricSnapshot>,
    bpSummary: BpTwoWindowSummary,
    showAmPmSplit: Boolean,
    onToggleAmPm: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    var selectedIdx by remember(days.size) { mutableStateOf<Int?>(null) }

    val amSysAvg = days.mapNotNull { it.bpAmSystolicAvg }.takeIf { it.isNotEmpty() }?.average()
    val amDiaAvg = days.mapNotNull { it.bpAmDiastolicAvg }.takeIf { it.isNotEmpty() }?.average()
    val pmSysAvg = days.mapNotNull { it.bpPmSystolicAvg }.takeIf { it.isNotEmpty() }?.average()
    val pmDiaAvg = days.mapNotNull { it.bpPmDiastolicAvg }.takeIf { it.isNotEmpty() }?.average()

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Blood Pressure (mmHg)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "AHA lines: 120 / 130 / 140 sys",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilterChip(
                    selected = showAmPmSplit,
                    onClick = onToggleAmPm,
                    label = { Text("AM / PM") },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BpAhaSummaryPill(summary = bpSummary.window7d, modifier = Modifier.weight(1f))
                BpAhaSummaryPill(summary = bpSummary.window30d, modifier = Modifier.weight(1f))
            }

            InteractiveChartFrame(
                pointCount = days.size,
                height = 200.dp,
                leftGutter = 38.dp,
                selectedIndex = selectedIdx,
                onSelectIndex = { selectedIdx = it },
                readoutText = { idx ->
                    val d = days[idx]
                    if (d.bpSystolicAvg == null || d.bpDiastolicAvg == null) {
                        "${d.date.format(axisDateFmt)} · No data"
                    } else {
                        val avg = "${d.bpSystolicAvg.roundToInt()}/${d.bpDiastolicAvg.roundToInt()}"
                        buildList {
                            add(d.date.format(axisDateFmt))
                            add("Avg $avg")
                            if (d.bpAmSystolicAvg != null && d.bpAmDiastolicAvg != null) {
                                add("AM ${d.bpAmSystolicAvg.roundToInt()}/${d.bpAmDiastolicAvg.roundToInt()}")
                            }
                            if (d.bpPmSystolicAvg != null && d.bpPmDiastolicAvg != null) {
                                add("PM ${d.bpPmSystolicAvg.roundToInt()}/${d.bpPmDiastolicAvg.roundToInt()}")
                            }
                        }.joinToString(" · ")
                    }
                },
            ) { bounds, measurer, activeIdx ->
                val allValues = days.flatMap {
                    listOfNotNull(
                        it.bpSystolicAvg,
                        it.bpDiastolicAvg,
                        it.bpAmSystolicAvg,
                        it.bpPmSystolicAvg,
                    )
                }
                if (allValues.isEmpty()) return@InteractiveChartFrame
                val minP = (minOf(allValues.minOrNull()!!, 60.0) - 5.0).coerceAtLeast(40.0)
                val maxP = (maxOf(allValues.maxOrNull()!!, 145.0) + 5.0)

                drawHorizontalGridAndYAxis(
                    bounds = bounds,
                    textMeasurer = measurer,
                    minVal = minP,
                    maxVal = maxP,
                    ticks = 5,
                    gridColor = gridColor,
                    labelColor = labelColor,
                    formatLabel = { "${it.roundToInt()}" },
                )

                drawRect(
                    color = BpNormal.copy(alpha = 0.08f),
                    topLeft = Offset(bounds.left, bounds.yForValue(120.0, minP, maxP)),
                    size = Size(
                        bounds.width,
                        (bounds.yForValue(60.0, minP, maxP) - bounds.yForValue(120.0, minP, maxP)).coerceAtLeast(0f),
                    ),
                )

                listOf(120.0 to BpNormal, 130.0 to BpStage1, 140.0 to BpStage2).forEach { (thr, color) ->
                    val y = bounds.yForValue(thr, minP, maxP)
                    drawLine(
                        color = color.copy(alpha = 0.55f),
                        start = Offset(bounds.left, y),
                        end = Offset(bounds.right, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                    )
                }

                days.forEachIndexed { idx, d ->
                    val x = bounds.xForIndex(idx, days.size)
                    val sys = d.bpSystolicAvg
                    val dia = d.bpDiastolicAvg
                    if (sys != null && dia != null) {
                        drawLine(
                            color = SleepIndigo.copy(alpha = if (idx == activeIdx) 0.7f else 0.35f),
                            start = Offset(x, bounds.yForValue(sys, minP, maxP)),
                            end = Offset(x, bounds.yForValue(dia, minP, maxP)),
                            strokeWidth = (if (idx == activeIdx) 5.5f else 4f).dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    if (showAmPmSplit) {
                        d.bpAmSystolicAvg?.let {
                            drawCircle(
                                color = StrainBlue,
                                radius = (if (idx == activeIdx) 5f else 3.5f).dp.toPx(),
                                center = Offset(x - 2f, bounds.yForValue(it, minP, maxP)),
                            )
                        }
                        d.bpPmSystolicAvg?.let {
                            drawCircle(
                                color = BodyFatAmber,
                                radius = (if (idx == activeIdx) 5f else 3.5f).dp.toPx(),
                                center = Offset(x + 2f, bounds.yForValue(it, minP, maxP)),
                            )
                        }
                    } else if (sys != null && dia != null) {
                        drawCircle(color = BpStage2, radius = 3.5.dp.toPx(), center = Offset(x, bounds.yForValue(sys, minP, maxP)))
                        drawCircle(color = StrainBlue, radius = 3.5.dp.toPx(), center = Offset(x, bounds.yForValue(dia, minP, maxP)))
                    }
                }
            }

            AxisLabelsRow(days)

            if (showAmPmSplit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (amSysAvg != null && amDiaAvg != null) {
                            "AM: ${amSysAvg.roundToInt()}/${amDiaAvg.roundToInt()}"
                        } else {
                            "AM: —"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = StrainBlue,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (pmSysAvg != null && pmDiaAvg != null) {
                            "PM: ${pmSysAvg.roundToInt()}/${pmDiaAvg.roundToInt()}"
                        } else {
                            "PM: —"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = BodyFatAmber,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    LegendDot("Systolic", BpStage2)
                    LegendDot("Diastolic", StrainBlue)
                }
            }
        }
    }
}

@Composable
private fun CompareAnyTwoChartCard(
    days: List<DailyMetricSnapshot>,
    weightUnit: WeightUnit,
    moodsByDate: Map<String, MoodDaySnapshot>,
    habitsPctByDate: Map<String, Double>,
    effectiveAlcoholStartDate: LocalDate?,
    expanded: Boolean,
    primary: CompareMetric,
    overlay: CompareMetric,
    lagMode: CompareLagMode,
    compareCorrelation: PearsonCorrelationResult?,
    comparePairedCount: Int,
    rankedPrimaryCandidates: List<CompareCandidate>,
    rankedOverlayCandidates: List<CompareCandidate>,
    onToggleExpanded: () -> Unit,
    onSelectPrimary: (CompareMetric) -> Unit,
    onSelectOverlay: (CompareMetric) -> Unit,
    onSelectLagMode: (CompareLagMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    var pickingPrimary by remember { mutableStateOf<Boolean?>(null) }
    var selectedIdx by remember(days.size, primary, overlay, lagMode) { mutableStateOf<Int?>(null) }
    val lagSuffix = if (lagMode == CompareLagMode.NEXT_DAY) " (+1d)" else ""

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Compare Any 2 Metrics", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = when {
                            compareCorrelation != null -> String.format(
                                Locale.US,
                                "%s vs. %s%s · r = %+.2f · %s (p=%.2f, n=%d)",
                                primary.label,
                                overlay.label,
                                lagSuffix,
                                compareCorrelation.r,
                                compareCorrelation.confidence.label,
                                compareCorrelation.pValue,
                                compareCorrelation.n,
                            )
                            primary != overlay && comparePairedCount > 0 ->
                                "${primary.label} vs. ${overlay.label}$lagSuffix · Low n (n=$comparePairedCount)"
                            else -> "Dual-axis overlay with Pearson correlation"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = true,
                            onClick = { pickingPrimary = true },
                            label = { Text("A: ${primary.label}", maxLines = 1) },
                        )
                        FilterChip(
                            selected = false,
                            onClick = { pickingPrimary = false },
                            label = { Text("B: ${overlay.label}$lagSuffix", maxLines = 1) },
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompareLagMode.entries.forEach { mode ->
                            FilterChip(
                                selected = lagMode == mode,
                                onClick = { onSelectLagMode(mode) },
                                label = { Text(mode.label, maxLines = 1) },
                            )
                        }
                    }
                    if (compareCorrelation != null) {
                        val badgeColor = correlationConfidenceColor(compareCorrelation.confidence)
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = badgeColor.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "r = %+.2f · %s · p=%.2f (n=%d)",
                                    compareCorrelation.r,
                                    compareCorrelation.confidence.label,
                                    compareCorrelation.pValue,
                                    compareCorrelation.n,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    } else if (primary != overlay && comparePairedCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = FlagMuted.copy(alpha = 0.14f),
                        ) {
                            Text(
                                text = "Low n (n=$comparePairedCount) — need ≥ 5 paired days",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = FlagMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    val valsA = days.map {
                        primary.extract(it, weightUnit, moodsByDate, habitsPctByDate, effectiveAlcoholStartDate)
                    }
                    val rawValsB = days.map {
                        overlay.extract(it, weightUnit, moodsByDate, habitsPctByDate, effectiveAlcoholStartDate)
                    }
                    val valsB = if (lagMode.lagDays > 0) {
                        List(days.size) { i -> rawValsB.getOrNull(i + lagMode.lagDays) }
                    } else {
                        rawValsB
                    }
                    val nonNullA = valsA.filterNotNull()
                    val nonNullB = valsB.filterNotNull()

                    if (nonNullA.isEmpty() && nonNullB.isEmpty()) {
                        Text(
                            text = "Not enough paired data in this window to compare these metrics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        InteractiveChartFrame(
                            pointCount = days.size,
                            height = 195.dp,
                            leftGutter = 40.dp,
                            rightGutter = 40.dp,
                            selectedIndex = selectedIdx,
                            onSelectIndex = { selectedIdx = it },
                            readoutText = { idx ->
                                val textA = valsA[idx]?.let { primary.formatValue(it, weightUnit) } ?: "No data"
                                val textB = valsB[idx]?.let { overlay.formatValue(it, weightUnit) } ?: "No data"
                                if (lagMode == CompareLagMode.NEXT_DAY) {
                                    val nextDate = days.getOrNull(idx + 1)?.date?.format(axisDateFmt) ?: "—"
                                    "${days[idx].date.format(axisDateFmt)} ${primary.label}: $textA → $nextDate ${overlay.label}: $textB"
                                } else {
                                    "${days[idx].date.format(axisDateFmt)} · ${primary.label}: $textA · ${overlay.label}: $textB"
                                }
                            },
                        ) { bounds, measurer, activeIdx ->
                            if (nonNullA.isNotEmpty()) {
                                val (minA, maxA) = computeCompareAxisBounds(nonNullA, allowNegative = false)
                                drawHorizontalGridAndYAxis(
                                    bounds, measurer, minA, maxA, 4,
                                    gridColor, StrainBlue,
                                    formatLabel = { String.format(Locale.US, if (maxA >= 100) "%.0f" else "%.1f", it) },
                                    rightSide = false,
                                )
                                drawBoundSeriesPath(
                                    values = valsA,
                                    bounds = bounds,
                                    minVal = minA,
                                    maxVal = maxA,
                                    color = StrainBlue,
                                    strokeWidthPx = 2.4.dp.toPx(),
                                    highlightIdx = activeIdx,
                                )
                            }
                            if (nonNullB.isNotEmpty()) {
                                val (minB, maxB) = computeCompareAxisBounds(nonNullB, allowNegative = false)
                                drawHorizontalGridAndYAxis(
                                    bounds, measurer, minB, maxB, 4,
                                    gridColor, BodyFatAmber,
                                    formatLabel = { String.format(Locale.US, if (maxB >= 100) "%.0f" else "%.1f", it) },
                                    rightSide = true,
                                )
                                drawBoundSeriesPath(
                                    values = valsB,
                                    bounds = bounds,
                                    minVal = minB,
                                    maxVal = maxB,
                                    color = BodyFatAmber,
                                    strokeWidthPx = 2.2.dp.toPx(),
                                    dashed = true,
                                    highlightIdx = activeIdx,
                                )
                            }
                        }
                        AxisLabelsRow(days)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val labelA = if (nonNullA.size < days.size) {
                                "${primary.label} (${nonNullA.size}/${days.size}d)"
                            } else {
                                primary.label
                            }
                            val labelB = if (nonNullB.size < days.size) {
                                "${overlay.label}$lagSuffix (${nonNullB.size}/${days.size}d)"
                            } else {
                                "${overlay.label}$lagSuffix"
                            }
                            LegendDot(labelA, StrainBlue)
                            LegendDot(labelB, BodyFatAmber)
                        }
                    }
                }
            }
        }
    }

    pickingPrimary?.let { isPrimary ->
        val currentSelection = if (isPrimary) primary else overlay
        val otherMetric = if (isPrimary) overlay else primary
        val candidates = if (isPrimary) rankedPrimaryCandidates else rankedOverlayCandidates
        AlertDialog(
            onDismissRequest = { pickingPrimary = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (isPrimary) "Select Metric A" else "Select Metric B")
                    Text(
                        text = if (lagMode == CompareLagMode.NEXT_DAY) {
                            if (isPrimary) {
                                "Ranked by correlation with next-day ${otherMetric.label}"
                            } else {
                                "Ranked as next-day (+1d) outcome of ${otherMetric.label}"
                            }
                        } else {
                            "Ranked by correlation with ${otherMetric.label}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    candidates.forEach { candidate ->
                        val metric = candidate.metric
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isPrimary) onSelectPrimary(metric) else onSelectOverlay(metric)
                                    pickingPrimary = null
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = metric == currentSelection,
                                onClick = {
                                    if (isPrimary) onSelectPrimary(metric) else onSelectOverlay(metric)
                                    pickingPrimary = null
                                },
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = metric.label,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(8.dp))
                            val corr = candidate.correlation
                            if (corr != null) {
                                val badgeColor = correlationConfidenceColor(corr.confidence)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = badgeColor.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "r=%+.2f · %s", corr.r, corr.confidence.label),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = badgeColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            } else if (metric != otherMetric) {
                                Text(
                                    text = "Low n",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FlagMuted,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingPrimary = null }) { Text("Close") }
            },
        )
    }
}

private fun correlationConfidenceColor(confidence: ImpactConfidence): Color = when (confidence) {
    ImpactConfidence.STRONG -> RecoveryOptimal
    ImpactConfidence.LIKELY -> RecoveryModerate
    ImpactConfidence.NOISE, ImpactConfidence.INSUFFICIENT -> FlagMuted
}

private fun DrawScope.drawBoundSeriesPath(
    values: List<Double?>,
    bounds: ChartPlotBounds,
    minVal: Double,
    maxVal: Double,
    color: Color,
    strokeWidthPx: Float,
    dashed: Boolean = false,
    highlightIdx: Int? = null,
) {
    val runs = splitNonNullRuns(values)
    if (runs.isEmpty()) return
    val nonNullCount = runs.sumOf { it.size }
    val isSparse = runs.size > 1 || nonNullCount < values.size
    val showSparseDots = isSparse && values.size <= 90
    val isolatedRadius = (strokeWidthPx * 1.45f).coerceAtLeast(3.2.dp.toPx())
    val sparseDotRadius = 2.4.dp.toPx()
    val highlightRadius = 4.5.dp.toPx()
    val stroke = Stroke(
        width = strokeWidthPx,
        cap = StrokeCap.Round,
        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null,
    )

    for (run in runs) {
        if (run.size >= 2) {
            val path = Path()
            run.forEachIndexed { runIdx, point ->
                val x = bounds.xForIndex(point.index, values.size)
                val y = bounds.yForValue(point.value, minVal, maxVal)
                if (runIdx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path = path, color = color, style = stroke)
            if (showSparseDots) {
                for (point in run) {
                    val x = bounds.xForIndex(point.index, values.size)
                    val y = bounds.yForValue(point.value, minVal, maxVal)
                    drawCircle(color = color, radius = sparseDotRadius, center = Offset(x, y))
                }
            }
        } else {
            val point = run.first()
            val x = bounds.xForIndex(point.index, values.size)
            val y = bounds.yForValue(point.value, minVal, maxVal)
            drawCircle(color = color, radius = isolatedRadius, center = Offset(x, y))
        }
        if (highlightIdx != null) {
            run.firstOrNull { it.index == highlightIdx }?.let { point ->
                val x = bounds.xForIndex(point.index, values.size)
                val y = bounds.yForValue(point.value, minVal, maxVal)
                drawCircle(color = color, radius = highlightRadius, center = Offset(x, y))
            }
        }
    }
}

@Composable
private fun AxisLabelsRow(days: List<DailyMetricSnapshot>) {
    if (days.isEmpty()) return
    val first = days.first().date.format(axisDateFmt)
    val mid = days[days.size / 2].date.format(axisDateFmt)
    val last = days.last().date.format(axisDateFmt)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 38.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(mid, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(last, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BpAhaSummaryPill(
    summary: BpWindowSummary,
    modifier: Modifier = Modifier,
) {
    val zoneColor = when (summary.zone) {
        AhaBloodPressureZone.NORMAL -> BpNormal
        AhaBloodPressureZone.ELEVATED -> BpElevated
        AhaBloodPressureZone.STAGE_1 -> BpStage1
        AhaBloodPressureZone.STAGE_2 -> BpStage2
        AhaBloodPressureZone.CRISIS -> BpCrisis
        null -> MaterialTheme.colorScheme.outline
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = zoneColor.copy(alpha = 0.14f),
    ) {
        val text = if (summary.avgSystolic != null && summary.avgDiastolic != null && summary.zone != null) {
            "${summary.windowDays}D: ${summary.avgSystolic.roundToInt()}/${summary.avgDiastolic.roundToInt()} · ${summary.zone.label} (n=${summary.readingCount})"
        } else {
            "${summary.windowDays}D: —"
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = zoneColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendsPeriodSummaryCard(
    rangeLabel: String,
    summary: TrendsPeriodInsight?,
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
                        text = "$rangeLabel Period Summary",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (summary != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        ) {
                            Text(
                                text = GeminiModelOption.badgeLabel(summary.model),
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
                                    contentDescription = "Refresh summary",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (summary == null) {
                Text(
                    text = "Compare the first and second half of your $rangeLabel window for recovery, sleep, weight, BP, and weekday shifts.",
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
                        Text("Analyzing $rangeLabel…")
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Explain $rangeLabel Period")
                    }
                }
            } else {
                Text(
                    text = summary.headline,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = summary.summary,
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
                            text = "Key Shift",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = summary.keyShift,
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
private fun DayOfWeekRhythmCard(
    summary: DayOfWeekRhythmSummary,
    availableMetrics: List<DayOfWeekMetric>,
    onSelectMetric: (DayOfWeekMetric) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metricColor = when (summary.metric) {
        DayOfWeekMetric.RECOVERY -> RecoveryOptimal
        DayOfWeekMetric.SLEEP -> SleepIndigo
        DayOfWeekMetric.STRAIN -> StrainBlue
        DayOfWeekMetric.ALCOHOL -> BodyFatAmber
        DayOfWeekMetric.MOOD -> MaterialTheme.colorScheme.primary
    }
    val maxVal = summary.points.mapNotNull { it.average }.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
    val isLowerBetter = summary.metric == DayOfWeekMetric.ALCOHOL

    ElevatedCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Day-of-Week Rhythm", style = MaterialTheme.typography.titleMedium)

            if (availableMetrics.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    availableMetrics.forEach { metric ->
                        FilterChip(
                            selected = metric == summary.metric,
                            onClick = { onSelectMetric(metric) },
                            label = { Text(metric.label, maxLines = 1) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                summary.points.forEach { point ->
                    val avg = point.average
                    val isPeak = avg != null && summary.highestDay?.dayOfWeek == point.dayOfWeek
                    val isLow = avg != null && summary.lowestDay?.dayOfWeek == point.dayOfWeek &&
                        summary.highestDay?.dayOfWeek != point.dayOfWeek
                    val barColor = when {
                        avg == null -> MaterialTheme.colorScheme.surfaceVariant
                        isPeak && isLowerBetter -> RecoveryLow
                        isLow && isLowerBetter -> RecoveryOptimal
                        isPeak -> metricColor
                        isLow -> RecoveryModerate
                        else -> metricColor.copy(alpha = 0.52f)
                    }
                    val fraction = if (avg != null) (avg / maxVal).toFloat().coerceIn(0.08f, 1f) else 0.04f

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = avg?.let { DayOfWeekRhythmHelper.formatValue(summary.metric, it) } ?: "—",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height((76.dp * fraction).coerceAtLeast(4.dp))
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(barColor),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = point.shortLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isPeak || isLow) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            val hi = summary.highestDay
            val lo = summary.lowestDay
            val overall = summary.overallAverage
            if (hi?.average != null && lo?.average != null && overall != null) {
                val hiLabel = if (isLowerBetter) "Heaviest" else "Peak"
                val loLabel = if (isLowerBetter) "Lightest" else "Lowest"
                Text(
                    text = "$hiLabel: ${hi.shortLabel} (${DayOfWeekRhythmHelper.formatValue(summary.metric, hi.average)}) · " +
                        "$loLabel: ${lo.shortLabel} (${DayOfWeekRhythmHelper.formatValue(summary.metric, lo.average)}) · " +
                        "Avg: ${DayOfWeekRhythmHelper.formatValue(summary.metric, overall)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
