package com.baseline.app.ui.trends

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.scoring.BpTwoWindowSummary
import com.baseline.app.domain.scoring.BpWindowSummary
import com.baseline.app.ui.theme.BodyFatAmber
import com.baseline.app.ui.theme.BpCrisis
import com.baseline.app.ui.theme.BpElevated
import com.baseline.app.ui.theme.BpNormal
import com.baseline.app.ui.theme.BpStage1
import com.baseline.app.ui.theme.BpStage2
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryOptimal
import com.baseline.app.ui.theme.SleepIndigo
import com.baseline.app.ui.theme.StrainBlue
import com.baseline.app.ui.theme.WeightTeal
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val axisDateFmt = DateTimeFormatter.ofPattern("M/d", Locale.US)

@Composable
fun TrendsScreen(
    viewModel: TrendsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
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
                        Text(range.label)
                    }
                }
            }
        }

        if (state.days.isEmpty()) {
            item {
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
                            "Connect Health Connect and sync your history to plot weight, recovery, HRV, RHR, and blood pressure trends.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            item {
                WeightTrendChartCard(
                    days = state.days,
                    showBodyFat = state.showBodyFatOverlay,
                    onToggleBodyFat = viewModel::toggleBodyFatOverlay,
                )
            }

            item {
                RecoveryHrvRhrChartCard(days = state.days)
            }

            item {
                BloodPressureChartCard(
                    days = state.days,
                    bpSummary = state.bpSummary,
                    showAmPmSplit = state.showBpAmPmSplit,
                    onToggleAmPm = viewModel::toggleBpAmPmSplit,
                )
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun WeightTrendChartCard(
    days: List<DailyMetricSnapshot>,
    showBodyFat: Boolean,
    onToggleBodyFat: () -> Unit,
) {
    val rawLbs = days.map { it.weightKg?.let(UnitConverter::kgToLbs) }
    val ewmaLbs = days.map { it.ewmaWeightKg?.let(UnitConverter::kgToLbs) }
    val bodyFat = days.map { it.bodyFatPct }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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
                    Text("Weight (lbs)", style = MaterialTheme.typography.titleMedium)
                    val latestEwma = ewmaLbs.lastOrNull { it != null }
                    Text(
                        text = latestEwma?.let { String.format(Locale.US, "EWMA %.1f lbs", it) } ?: "No weight data",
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

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
            ) {
                val weightVals = (rawLbs + ewmaLbs).filterNotNull()
                if (weightVals.isEmpty()) return@Canvas
                val minW = weightVals.minOrNull()!! - 0.5
                val maxW = weightVals.maxOrNull()!! + 0.5
                val spanW = (maxW - minW).coerceAtLeast(1.0)
                val stepX = if (days.size > 1) size.width / (days.size - 1) else 0f

                for (i in 0..3) {
                    val y = size.height * (i / 3f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }

                fun yForWeight(v: Double): Float {
                    val frac = ((v - minW) / spanW).toFloat()
                    return size.height - frac * size.height
                }

                val ewmaPath = Path()
                var started = false
                days.indices.forEach { idx ->
                    val x = idx * stepX
                    rawLbs[idx]?.let { w ->
                        drawCircle(color = dotColor, radius = 3.dp.toPx(), center = Offset(x, yForWeight(w)))
                    }
                    ewmaLbs[idx]?.let { ew ->
                        val y = yForWeight(ew)
                        if (!started) {
                            ewmaPath.moveTo(x, y)
                            started = true
                        } else {
                            ewmaPath.lineTo(x, y)
                        }
                    }
                }
                if (started) {
                    drawPath(ewmaPath, WeightTeal, style = Stroke(2.8.dp.toPx(), cap = StrokeCap.Round))
                }

                if (showBodyFat) {
                    val bfVals = bodyFat.filterNotNull()
                    if (bfVals.size >= 2) {
                        val minBf = bfVals.minOrNull()!! - 0.5
                        val maxBf = bfVals.maxOrNull()!! + 0.5
                        val spanBf = (maxBf - minBf).coerceAtLeast(1.0)
                        val bfPath = Path()
                        var bfStarted = false
                        bodyFat.forEachIndexed { idx, bf ->
                            if (bf != null) {
                                val x = idx * stepX
                                val y = size.height - (((bf - minBf) / spanBf).toFloat() * size.height)
                                if (!bfStarted) {
                                    bfPath.moveTo(x, y)
                                    bfStarted = true
                                } else {
                                    bfPath.lineTo(x, y)
                                }
                            }
                        }
                        if (bfStarted) {
                            drawPath(
                                path = bfPath,
                                color = BodyFatAmber,
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                                ),
                            )
                        }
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
private fun RecoveryHrvRhrChartCard(days: List<DailyMetricSnapshot>) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column {
                Text("Recovery, HRV & RHR", style = MaterialTheme.typography.titleMedium)
                val latestRec = days.lastOrNull { it.recoveryScore != null }?.recoveryScore?.roundToInt()
                val avgHrv = days.mapNotNull { it.hrvRmssdMs }.takeIf { it.isNotEmpty() }?.average()
                val avgRhr = days.mapNotNull { it.restingHrBpm }.takeIf { it.isNotEmpty() }?.average()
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

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp),
            ) {
                if (days.isEmpty()) return@Canvas
                val stepX = if (days.size > 1) size.width / (days.size - 1) else 0f
                for (i in 0..4) {
                    val y = size.height * (i / 4f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }

                // Baseline 70% reference line
                val baselineY = size.height * (1f - 0.70f)
                drawLine(
                    color = RecoveryOptimal.copy(alpha = 0.45f),
                    start = Offset(0f, baselineY),
                    end = Offset(size.width, baselineY),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                )

                // Recovery % (0..100 scale)
                drawSeriesPath(
                    values = days.map { it.recoveryScore },
                    minVal = 0.0,
                    maxVal = 100.0,
                    stepX = stepX,
                    color = RecoveryOptimal,
                    strokeWidthPx = 2.8.dp.toPx(),
                )

                // HRV normalized within range
                val hrvVals = days.mapNotNull { it.hrvRmssdMs }
                if (hrvVals.size >= 2) {
                    val minH = (hrvVals.minOrNull()!! - 5.0).coerceAtLeast(0.0)
                    val maxH = hrvVals.maxOrNull()!! + 5.0
                    drawSeriesPath(
                        values = days.map { it.hrvRmssdMs },
                        minVal = minH,
                        maxVal = maxH,
                        stepX = stepX,
                        color = StrainBlue,
                        strokeWidthPx = 1.8.dp.toPx(),
                    )
                }

                // RHR normalized within range
                val rhrVals = days.mapNotNull { it.restingHrBpm }
                if (rhrVals.size >= 2) {
                    val minR = (rhrVals.minOrNull()!! - 3.0).coerceAtLeast(30.0)
                    val maxR = rhrVals.maxOrNull()!! + 3.0
                    drawSeriesPath(
                        values = days.map { it.restingHrBpm },
                        minVal = minR,
                        maxVal = maxR,
                        stepX = stepX,
                        color = RecoveryLow,
                        strokeWidthPx = 1.8.dp.toPx(),
                    )
                }
            }

            AxisLabelsRow(days)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendDot("Recovery %", RecoveryOptimal)
                LegendDot("HRV", StrainBlue)
                LegendDot("RHR", RecoveryLow)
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
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val amSysAvg = days.mapNotNull { it.bpAmSystolicAvg }.takeIf { it.isNotEmpty() }?.average()
    val amDiaAvg = days.mapNotNull { it.bpAmDiastolicAvg }.takeIf { it.isNotEmpty() }?.average()
    val pmSysAvg = days.mapNotNull { it.bpPmSystolicAvg }.takeIf { it.isNotEmpty() }?.average()
    val pmDiaAvg = days.mapNotNull { it.bpPmDiastolicAvg }.takeIf { it.isNotEmpty() }?.average()

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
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

            // 7D vs 30D AHA Summary Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BpAhaSummaryPill(summary = bpSummary.window7d, modifier = Modifier.weight(1f))
                BpAhaSummaryPill(summary = bpSummary.window30d, modifier = Modifier.weight(1f))
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
            ) {
                val allValues = days.flatMap {
                    listOfNotNull(
                        it.bpSystolicAvg,
                        it.bpDiastolicAvg,
                        it.bpAmSystolicAvg,
                        it.bpPmSystolicAvg,
                    )
                }
                if (allValues.isEmpty()) return@Canvas
                val minP = (minOf(allValues.minOrNull()!!, 60.0) - 5.0).coerceAtLeast(40.0)
                val maxP = (maxOf(allValues.maxOrNull()!!, 145.0) + 5.0)
                val spanP = (maxP - minP).coerceAtLeast(20.0)
                val stepX = if (days.size > 1) size.width / (days.size - 1) else 0f

                fun yFor(v: Double): Float {
                    val frac = ((v - minP) / spanP).toFloat()
                    return size.height - frac * size.height
                }

                // Subtle AHA normal band (<120 sys down to 80 dia)
                drawRect(
                    color = BpNormal.copy(alpha = 0.08f),
                    topLeft = Offset(0f, yFor(120.0)),
                    size = Size(size.width, (yFor(60.0) - yFor(120.0)).coerceAtLeast(0f)),
                )

                listOf(120.0 to BpNormal, 130.0 to BpStage1, 140.0 to BpStage2).forEach { (thr, color) ->
                    val y = yFor(thr)
                    drawLine(
                        color = color.copy(alpha = 0.5f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                    )
                }
                drawLine(gridColor, Offset(0f, yFor(80.0)), Offset(size.width, yFor(80.0)), 1.dp.toPx())

                // Vertical systolic-diastolic range bar per day
                days.forEachIndexed { idx, d ->
                    val x = idx * stepX
                    val sys = d.bpSystolicAvg
                    val dia = d.bpDiastolicAvg
                    if (sys != null && dia != null) {
                        drawLine(
                            color = SleepIndigo.copy(alpha = 0.35f),
                            start = Offset(x, yFor(sys)),
                            end = Offset(x, yFor(dia)),
                            strokeWidth = 4.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                    if (showAmPmSplit) {
                        d.bpAmSystolicAvg?.let {
                            drawCircle(color = StrainBlue, radius = 3.5.dp.toPx(), center = Offset(x - 2f, yFor(it)))
                        }
                        d.bpPmSystolicAvg?.let {
                            drawCircle(color = BodyFatAmber, radius = 3.5.dp.toPx(), center = Offset(x + 2f, yFor(it)))
                        }
                    } else if (sys != null && dia != null) {
                        drawCircle(color = BpStage2, radius = 3.5.dp.toPx(), center = Offset(x, yFor(sys)))
                        drawCircle(color = StrainBlue, radius = 3.5.dp.toPx(), center = Offset(x, yFor(dia)))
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSeriesPath(
    values: List<Double?>,
    minVal: Double,
    maxVal: Double,
    stepX: Float,
    color: Color,
    strokeWidthPx: Float,
) {
    val span = (maxVal - minVal).coerceAtLeast(1.0)
    val path = Path()
    var started = false
    values.forEachIndexed { idx, v ->
        if (v != null) {
            val x = idx * stepX
            val frac = ((v - minVal) / span).toFloat().coerceIn(0f, 1f)
            val y = size.height - frac * size.height
            if (!started) {
                path.moveTo(x, y)
                started = true
            } else {
                path.lineTo(x, y)
            }
        }
    }
    if (started) {
        drawPath(path, color, style = Stroke(strokeWidthPx, cap = StrokeCap.Round))
    }
}

@Composable
private fun AxisLabelsRow(days: List<DailyMetricSnapshot>) {
    if (days.isEmpty()) return
    val first = days.first().date.format(axisDateFmt)
    val mid = days[days.size / 2].date.format(axisDateFmt)
    val last = days.last().date.format(axisDateFmt)
    Row(
        modifier = Modifier.fillMaxWidth(),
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
