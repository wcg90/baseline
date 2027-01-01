package com.baseline.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.ActivityDetail
import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.BloodPressureDetail
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorDetail
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.model.NutritionDetail
import com.baseline.app.domain.model.RecoveryContributor
import com.baseline.app.domain.model.RecoveryDetail
import com.baseline.app.domain.model.SleepDetail
import com.baseline.app.domain.model.StrainContributor
import com.baseline.app.domain.model.StrainDetail
import com.baseline.app.domain.model.TodayDetailBundle
import com.baseline.app.domain.model.TodayDetailSheet
import com.baseline.app.domain.model.TrendSection
import com.baseline.app.domain.model.WeightDetail
import com.baseline.app.domain.model.WeightUnit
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
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val detailDateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

private data class BarPoint(
    val dayLabel: String,
    val value: Double?,
    val color: Color,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayDetailBottomSheet(
    sheet: TodayDetailSheet,
    details: TodayDetailBundle,
    weightUnit: WeightUnit = WeightUnit.LBS,
    healthConnectReady: Boolean,
    onDismiss: () -> Unit,
    onOpenTrends: (TrendSection) -> Unit,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
    onExportBpPdf: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (sheet) {
                TodayDetailSheet.Recovery -> RecoveryDetailContent(
                    detail = details.recovery,
                    healthConnectReady = healthConnectReady,
                    onOpenTrends = {
                        onDismiss()
                        onOpenTrends(TrendSection.RECOVERY)
                    },
                    onOpenImpacts = {
                        onDismiss()
                        onOpenImpacts()
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                TodayDetailSheet.Strain -> StrainDetailContent(
                    detail = details.strain,
                    healthConnectReady = healthConnectReady,
                    onOpenImpacts = {
                        onDismiss()
                        onOpenImpacts()
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                TodayDetailSheet.Sleep -> SleepDetailContent(
                    detail = details.sleep,
                    healthConnectReady = healthConnectReady,
                    onOpenImpacts = {
                        onDismiss()
                        onOpenImpacts()
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                is TodayDetailSheet.HealthMonitor -> {
                    val detail = details.healthMonitorByKind[sheet.kind]
                    if (detail != null) {
                        HealthMonitorDetailContent(
                            detail = detail,
                            healthConnectReady = healthConnectReady,
                            onOpenTrends = { section ->
                                onDismiss()
                                onOpenTrends(section)
                            },
                            onOpenImpacts = {
                                onDismiss()
                                onOpenImpacts()
                            },
                            onOpenSettings = {
                                onDismiss()
                                onOpenSettings()
                            },
                        )
                    } else {
                        DetailSheetHeader(
                            icon = Icons.Outlined.MonitorHeart,
                            tint = FlagMuted,
                            title = sheet.kind.label,
                            badgeText = "No data",
                            badgeColor = FlagMuted,
                        )
                        TakeawayBox("No readings synced yet for ${sheet.kind.label}.")
                        if (!healthConnectReady) {
                            OpenSettingsButton {
                                onDismiss()
                                onOpenSettings()
                            }
                        }
                    }
                }
                TodayDetailSheet.Weight -> WeightDetailContent(
                    detail = details.weight,
                    weightUnit = weightUnit,
                    healthConnectReady = healthConnectReady,
                    onOpenTrends = {
                        onDismiss()
                        onOpenTrends(TrendSection.WEIGHT)
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                TodayDetailSheet.BloodPressure -> BloodPressureDetailContent(
                    detail = details.bloodPressure,
                    healthConnectReady = healthConnectReady,
                    onOpenTrends = {
                        onDismiss()
                        onOpenTrends(TrendSection.BLOOD_PRESSURE)
                    },
                    onExportPdf = {
                        onDismiss()
                        onExportBpPdf()
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                TodayDetailSheet.Activity -> ActivityDetailContent(
                    detail = details.activity,
                    healthConnectReady = healthConnectReady,
                    onOpenImpacts = {
                        onDismiss()
                        onOpenImpacts()
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
                TodayDetailSheet.Nutrition -> NutritionDetailContent(
                    detail = details.nutrition,
                    healthConnectReady = healthConnectReady,
                    onOpenImpacts = {
                        onDismiss()
                        onOpenImpacts()
                    },
                    onOpenSettings = {
                        onDismiss()
                        onOpenSettings()
                    },
                )
            }
        }
    }
}

@Composable
private fun RecoveryDetailContent(
    detail: RecoveryDetail,
    healthConnectReady: Boolean,
    onOpenTrends: () -> Unit,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val score = detail.score?.roundToInt()
    val accent = when {
        score == null -> FlagMuted
        score >= 67 -> RecoveryOptimal
        score >= 34 -> RecoveryModerate
        else -> RecoveryLow
    }
    val badge = when {
        score == null && detail.warmupDaysRemaining > 0 -> "${detail.warmupDaysRemaining}d to baseline"
        score == null -> "Awaiting data"
        score >= 67 -> "$score% · Primed"
        score >= 34 -> "$score% · Moderate"
        else -> "$score% · Recover"
    }

    DetailSheetHeader(
        icon = Icons.Outlined.MonitorHeart,
        tint = accent,
        title = "Recovery",
        badgeText = badge,
        badgeColor = accent,
    )
    TakeawayBox(detail.takeaway)

    if (detail.warmupDaysRemaining > 0) {
        WarmupProgressRow(
            collected = detail.baselineDaysCollected,
            needed = 7,
            accent = accent,
        )
    }

    SectionLabel("SIGNAL BREAKDOWN")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        detail.contributors.forEach { contributor ->
            RecoveryContributorRow(contributor)
        }
    }

    val bars = detail.recent7Days.reversed().map { day ->
        val s = day.recoveryScore
        val c = when {
            s == null -> FlagMuted
            s >= 67.0 -> RecoveryOptimal
            s >= 34.0 -> RecoveryModerate
            else -> RecoveryLow
        }
        BarPoint(dayLabel = day.date.shortInitial(), value = s, color = c)
    }
    if (bars.any { it.value != null }) {
        SectionLabel("LAST 7 DAYS")
        SevenDayBarStrip(
            items = bars,
            maxValue = 100.0,
            targetValue = 70.0,
        )
    }

    CollapsibleCalculationSection(key = "recovery") {
        Text(
            text = "Recovery blends HRV (45%), resting heart rate (35%, lower is better), and sleep (20%, 65% duration vs. target + 35% sleep quality/efficiency when stages are recorded) against your prior 60-day baseline.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Formula: clamp(70 + 15 × composite z, 0, 100). Missing signals automatically re-weight the remaining ones.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        detail.contributors.forEach { c ->
            val weightText = if (c.effectiveWeightPct != null && c.effectiveWeightPct != c.nominalWeightPct) {
                "${c.effectiveWeightPct}% (adj. from ${c.nominalWeightPct}%)"
            } else {
                "${c.nominalWeightPct}%"
            }
            val zText = c.zScore?.let { String.format(Locale.US, "%+.2fσ", it) } ?: "—"
            val baseText = c.baselineDisplay ?: "Warming up (${c.sampleCount}/7d)"
            Text(
                text = "• ${c.label} [$weightText]: $baseText · z = $zText (n=${c.sampleCount})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    SheetFooterActions(
        primaryLabel = "Open in Trends",
        primaryIcon = Icons.Outlined.Insights,
        onPrimary = onOpenTrends,
        secondaryLabel = "View in Impacts",
        secondaryIcon = Icons.Outlined.Science,
        onSecondary = onOpenImpacts,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun RecoveryContributorRow(contributor: RecoveryContributor) {
    val barColor = when {
        contributor.zScore == null -> FlagMuted
        contributor.zScore >= 0.5 -> RecoveryOptimal
        contributor.zScore <= -0.5 -> RecoveryLow
        else -> RecoveryModerate
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = contributor.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = contributor.todayDisplay,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = contributor.plainSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (contributor.zScore != null) {
                CenteredDeviationBar(
                    zScore = contributor.zScore,
                    accentColor = barColor,
                )
            }
        }
    }
}

@Composable
private fun StrainDetailContent(
    detail: StrainDetail,
    healthConnectReady: Boolean,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val strain = detail.score?.roundToInt()
    val badge = when {
        strain == null && detail.warmupDaysRemaining > 0 -> "${detail.warmupDaysRemaining}d to baseline"
        strain == null -> "Awaiting data"
        strain >= 75 -> "$strain · High"
        strain >= 40 -> "$strain · Moderate"
        else -> "$strain · Light"
    }

    DetailSheetHeader(
        icon = Icons.Outlined.LocalFireDepartment,
        tint = StrainBlue,
        title = "Strain",
        badgeText = badge,
        badgeColor = StrainBlue,
    )
    TakeawayBox(detail.takeaway)

    detail.strainTarget?.let { target ->
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = StrainBlue.copy(alpha = 0.12f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recovery-based target",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = target.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = StrainBlue,
                )
            }
        }
    }

    if (detail.warmupDaysRemaining > 0) {
        WarmupProgressRow(
            collected = detail.baselineDaysCollected,
            needed = 7,
            accent = StrainBlue,
        )
    }

    SectionLabel("OUTPUT BREAKDOWN")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        detail.contributors.forEach { contributor ->
            StrainContributorRow(contributor)
        }
    }

    val bars = detail.recent7Days.reversed().map { day ->
        BarPoint(dayLabel = day.date.shortInitial(), value = day.strainScore, color = StrainBlue)
    }
    if (bars.any { it.value != null }) {
        SectionLabel("LAST 7 DAYS")
        SevenDayBarStrip(
            items = bars,
            maxValue = 100.0,
            targetValue = 85.0,
        )
    }

    CollapsibleCalculationSection(key = "strain") {
        Text(
            text = "Strain compares active calories (45%), steps (30%), and workout minutes (25%) against your 60-day 90th-percentile day (p90 = 85).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        detail.contributors.forEach { c ->
            val weightText = if (c.effectiveWeightPct != null && c.effectiveWeightPct != c.nominalWeightPct) {
                "${c.effectiveWeightPct}% (adj. from ${c.nominalWeightPct}%)"
            } else {
                "${c.nominalWeightPct}%"
            }
            val scoreText = c.componentScore?.roundToInt()?.toString() ?: "—"
            Text(
                text = "• ${c.label} [$weightText]: avg ${c.avg60dDisplay ?: "—"} · p90 ${c.p90Display ?: "—"} · sub-score $scoreText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    SheetFooterActions(
        primaryLabel = "View in Impacts",
        primaryIcon = Icons.Outlined.Science,
        onPrimary = onOpenImpacts,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun StrainContributorRow(contributor: StrainContributor) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = contributor.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = contributor.todayDisplay,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
            LinearProgressIndicator(
                progress = { ((contributor.componentScore ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = StrainBlue,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Text(
                text = contributor.plainSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SleepDetailContent(
    detail: SleepDetail,
    healthConnectReady: Boolean,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val summary = detail.summary
    val target = summary?.targetMinutes ?: 450
    val badge = summary?.consistencyScore?.let { "Consistency $it%" }

    DetailSheetHeader(
        icon = Icons.Outlined.Bedtime,
        tint = SleepIndigo,
        title = "Sleep",
        badgeText = badge,
        badgeColor = SleepIndigo,
    )
    TakeawayBox(detail.takeaway)

    val debt = summary?.debtMinutes7d ?: 0
    val debtValue = when {
        summary == null || summary.validDaysCount == 0 -> "—"
        debt > 0 -> "${UnitConverter.formatDurationMinutes(debt)} debt"
        debt < 0 -> "${UnitConverter.formatDurationMinutes(abs(debt))} surplus"
        else -> "On target"
    }
    val debtColor = when {
        summary == null || summary.validDaysCount == 0 -> MaterialTheme.colorScheme.onSurface
        debt > 90 -> RecoveryLow
        debt > 30 -> RecoveryModerate
        else -> RecoveryOptimal
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "7d Avg",
            value = summary?.avgSleepMinutes7d?.let { UnitConverter.formatDurationMinutes(it) } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "7d Balance",
            value = debtValue,
            valueColor = debtColor,
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Target",
            value = UnitConverter.formatDurationMinutes(target),
            modifier = Modifier.weight(1f),
        )
    }

    if (summary?.bedtimeStdDevMinutes != null || summary?.wakeTimeStdDevMinutes != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactStatTile(
                label = "Bedtime Swing",
                value = summary.bedtimeStdDevMinutes?.let { "±${UnitConverter.formatDurationMinutes(it.roundToInt())}" } ?: "—",
                modifier = Modifier.weight(1f),
            )
            CompactStatTile(
                label = "Wake Swing",
                value = summary.wakeTimeStdDevMinutes?.let { "±${UnitConverter.formatDurationMinutes(it.roundToInt())}" } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
    }

    val rem = detail.today?.sleepRemMinutes ?: 0
    val deep = detail.today?.sleepDeepMinutes ?: 0
    val light = detail.today?.sleepLightMinutes ?: 0
    val awake = detail.today?.sleepAwakeMinutes ?: 0
    if (rem + deep + light + awake > 0 || detail.today?.sleepEfficiencyPct != null) {
        SectionLabel("SLEEP STAGES & EFFICIENCY")
        if (rem + deep + light + awake > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
            ) {
                if (deep > 0) Box(Modifier.weight(deep.toFloat()).height(10.dp).background(Color(0xFF4338CA)))
                if (rem > 0) Box(Modifier.weight(rem.toFloat()).height(10.dp).background(Color(0xFF8B5CF6)))
                if (light > 0) Box(Modifier.weight(light.toFloat()).height(10.dp).background(Color(0xFF818CF8)))
                if (awake > 0) Box(Modifier.weight(awake.toFloat()).height(10.dp).background(Color(0xFFE0A422)))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactStatTile(label = "Deep", value = UnitConverter.formatDurationMinutes(deep), modifier = Modifier.weight(1f))
                CompactStatTile(label = "REM", value = UnitConverter.formatDurationMinutes(rem), modifier = Modifier.weight(1f))
                CompactStatTile(label = "Light", value = UnitConverter.formatDurationMinutes(light), modifier = Modifier.weight(1f))
                CompactStatTile(label = "Awake", value = UnitConverter.formatDurationMinutes(awake), modifier = Modifier.weight(1f))
            }
        }
        detail.today?.sleepEfficiencyPct?.let { eff ->
            CompactStatTile(
                label = "Sleep Efficiency",
                value = String.format(Locale.US, "%.0f%%", eff),
                valueColor = SleepIndigo,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val nights = detail.recent7Nights
    val bars = nights.reversed().map { day ->
        BarPoint(
            dayLabel = day.date.shortInitial(),
            value = day.sleepMinutes?.takeIf { it > 0 }?.toDouble(),
            color = SleepIndigo,
        )
    }
    if (bars.any { it.value != null }) {
        val maxVal = maxOf(target.toDouble() * 1.25, bars.mapNotNull { it.value }.maxOrNull() ?: 480.0)
        SectionLabel("LAST 7 NIGHTS")
        SevenDayBarStrip(
            items = bars,
            maxValue = maxVal,
            targetValue = target.toDouble(),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            nights.filter { (it.sleepMinutes ?: 0) > 0 }.forEach { night ->
                val mins = night.sleepMinutes ?: 0
                val delta = mins - target
                val deltaStr = when {
                    delta == 0 -> "on target"
                    delta > 0 -> "+${UnitConverter.formatDurationMinutes(delta)}"
                    else -> "-${UnitConverter.formatDurationMinutes(abs(delta))}"
                }
                val window = if (night.sleepStartEpochMs != null && night.sleepEndEpochMs != null) {
                    "${UnitConverter.formatTimeOfDay(night.sleepStartEpochMs)} – ${UnitConverter.formatTimeOfDay(night.sleepEndEpochMs)}"
                } else {
                    null
                }
                DetailHistoryRow(
                    date = night.date,
                    primary = UnitConverter.formatDurationMinutes(mins),
                    secondary = window,
                    trailing = deltaStr,
                    trailingColor = if (delta >= 0) RecoveryOptimal else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    CollapsibleCalculationSection(key = "sleep") {
        Text(
            text = "7-day sleep balance sums (target − actual sleep) across the past 7 valid nights. Positive means debt; negative means surplus.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Consistency uses circular standard deviation so midnight wraparound (e.g. 11:30 PM vs. 12:15 AM) is measured accurately. 0m SD = 100%, 90m SD ≈ 40%, 150m SD = 0%.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SheetFooterActions(
        primaryLabel = "Adjust Sleep Target",
        primaryIcon = Icons.Outlined.Tune,
        onPrimary = onOpenSettings,
        secondaryLabel = "View in Impacts",
        secondaryIcon = Icons.Outlined.Science,
        onSecondary = onOpenImpacts,
        showSettings = false,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun HealthMonitorDetailContent(
    detail: HealthMonitorDetail,
    healthConnectReady: Boolean,
    onOpenTrends: (TrendSection) -> Unit,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val item = detail.item
    val badgeColor = when (item.flag) {
        HealthFlagLevel.NORMAL -> FlagNormal
        HealthFlagLevel.WATCH -> FlagWatch
        HealthFlagLevel.ALERT -> FlagAlert
        HealthFlagLevel.INSUFFICIENT_DATA -> FlagMuted
    }
    val badgeLabel = when (item.flag) {
        HealthFlagLevel.NORMAL -> "Normal"
        HealthFlagLevel.WATCH -> "Watch"
        HealthFlagLevel.ALERT -> "Alert"
        HealthFlagLevel.INSUFFICIENT_DATA -> "Warming up"
    }

    DetailSheetHeader(
        icon = Icons.Outlined.MonitorHeart,
        tint = badgeColor,
        title = item.kind.label,
        badgeText = badgeLabel,
        badgeColor = badgeColor,
    )
    TakeawayBox(detail.takeaway)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "Latest",
            value = item.currentValueDisplay ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "vs 60d Avg",
            value = item.deltaDisplay ?: "—",
            valueColor = if (item.flag == HealthFlagLevel.INSUFFICIENT_DATA) {
                MaterialTheme.colorScheme.onSurface
            } else {
                badgeColor
            },
            modifier = Modifier.weight(1f),
        )
    }

    if (item.zScore != null) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Position vs. your typical 60-day range",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                CenteredDeviationBar(
                    zScore = item.zScore,
                    accentColor = badgeColor,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Lower", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Typical range", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Higher", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (detail.recent7Days.isNotEmpty()) {
        SectionLabel("RECENT READINGS")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            detail.recent7Days.forEach { (date, formatted) ->
                DetailHistoryRow(
                    date = date,
                    primary = formatted,
                    secondary = null,
                    trailing = null,
                )
            }
        }
    }

    CollapsibleCalculationSection(key = "monitor-${item.kind.name}") {
        val baseLine = if (detail.baselineMeanDisplay != null && detail.baselineStdDevDisplay != null) {
            "60-day baseline: ${detail.baselineMeanDisplay} (${detail.baselineStdDevDisplay}, n=${detail.sampleCount})."
        } else {
            "60-day baseline needs at least 7 prior days (currently ${detail.sampleCount})."
        }
        Text(
            text = baseLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val zText = item.zScore?.let { String.format(Locale.US, "%+.2fσ", it) } ?: "—"
        Text(
            text = "Current deviation: $zText. Flags: <1.5σ Normal, 1.5–2.0σ Watch, >2.0σ Alert.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val trendSection = when (item.kind) {
        HealthMonitorKind.HRV, HealthMonitorKind.RHR -> TrendSection.RECOVERY
        HealthMonitorKind.SLEEP -> TrendSection.SLEEP
        HealthMonitorKind.WEIGHT -> TrendSection.WEIGHT
        HealthMonitorKind.BLOOD_PRESSURE -> TrendSection.BLOOD_PRESSURE
        HealthMonitorKind.SPO2, HealthMonitorKind.RESPIRATORY_RATE -> TrendSection.COMPARE
    }
    SheetFooterActions(
        primaryLabel = "Open in Trends",
        primaryIcon = Icons.Outlined.Insights,
        onPrimary = { onOpenTrends(trendSection) },
        secondaryLabel = "View in Impacts",
        secondaryIcon = Icons.Outlined.Science,
        onSecondary = onOpenImpacts,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun WeightDetailContent(
    detail: WeightDetail,
    weightUnit: WeightUnit,
    healthConnectReady: Boolean,
    onOpenTrends: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val summary = detail.summary
    val badge = summary?.weeklyRateKg?.let { UnitConverter.formatWeeklyWeightRate(it, weightUnit) }

    DetailSheetHeader(
        icon = Icons.Outlined.MonitorWeight,
        tint = WeightTeal,
        title = "Weight Trend",
        badgeText = badge,
        badgeColor = WeightTeal,
    )
    TakeawayBox(detail.takeaway)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "Trend (EWMA)",
            value = summary?.latestEwmaKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—",
            valueColor = WeightTeal,
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Latest Scale",
            value = summary?.latestRawKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Noise Δ",
            value = detail.rawMinusEwmaKg?.let {
                UnitConverter.formatSignedWeightDelta(it, weightUnit, 1)
            } ?: "—",
            modifier = Modifier.weight(1f),
        )
    }

    if (summary?.latestBodyFatPct != null || summary?.latestLeanMassKg != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactStatTile(
                label = "Body Fat",
                value = summary.latestBodyFatPct?.let { String.format(Locale.US, "%.1f%%", it) } ?: "—",
                valueColor = BodyFatAmber,
                modifier = Modifier.weight(1f),
            )
            CompactStatTile(
                label = "Lean Mass",
                value = summary.latestLeanMassKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (detail.recentWeighIns.isNotEmpty()) {
        SectionLabel("RECENT WEIGH-INS")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            detail.recentWeighIns.forEach { day ->
                val rawStr = day.weightKg?.let { UnitConverter.formatWeight(it, weightUnit) } ?: "—"
                val ewmaStr = day.ewmaWeightKg?.let { "Trend ${UnitConverter.formatWeight(it, weightUnit)}" }
                val compStr = buildList {
                    day.bodyFatPct?.let { add(String.format(Locale.US, "%.1f%%", it)) }
                    day.leanMassKg?.let { add("Lean ${UnitConverter.formatWeight(it, weightUnit)}") }
                }.joinToString(" · ").ifEmpty { null }
                DetailHistoryRow(
                    date = day.date,
                    primary = rawStr,
                    secondary = listOfNotNull(ewmaStr, compStr).joinToString(" · ").ifEmpty { null },
                    trailing = null,
                )
            }
        }
    }

    CollapsibleCalculationSection(key = "weight") {
        Text(
            text = "EWMA (Exponentially Weighted Moving Average) filters daily water-weight noise using α = 0.15: new trend = 0.15 × raw + 0.85 × prior trend.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = "Weekly rate uses the slope of EWMA across a 14-day window (requiring at least 7 days between the first and last point).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SheetFooterActions(
        primaryLabel = "Open in Trends",
        primaryIcon = Icons.Outlined.Insights,
        onPrimary = onOpenTrends,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun BloodPressureDetailContent(
    detail: BloodPressureDetail,
    healthConnectReady: Boolean,
    onOpenTrends: () -> Unit,
    onExportPdf: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val summary = detail.summary
    val zoneColor = bpZoneColor(summary?.zone)
    val badge = summary?.zone?.let { "AHA ${it.label}" }

    DetailSheetHeader(
        icon = Icons.Outlined.FavoriteBorder,
        tint = zoneColor,
        title = "Blood Pressure",
        badgeText = badge,
        badgeColor = zoneColor,
    )
    TakeawayBox(detail.takeaway)

    val todaySys = detail.today?.bpSystolicAvg
    val todayDia = detail.today?.bpDiastolicAvg
    if (todaySys != null && todayDia != null) {
        CompactStatTile(
            label = "Latest Reading (${detail.today.bpReadingCount ?: 1} today)",
            value = "${todaySys.roundToInt()}/${todayDia.roundToInt()} mmHg",
            modifier = Modifier.fillMaxWidth(),
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "7d Avg (${summary?.readings7d ?: 0})",
            value = formatBpPair(summary?.avg7dSystolic, summary?.avg7dDiastolic),
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "30d Avg (${summary?.readings30d ?: 0})",
            value = formatBpPair(summary?.avg30dSystolic, summary?.avg30dDiastolic),
            modifier = Modifier.weight(1f),
        )
    }

    if (detail.amAvg7d != null || detail.pmAvg7d != null || detail.amAvg30d != null || detail.pmAvg30d != null) {
        SectionLabel("AM VS. PM SPLIT")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactStatTile(
                label = "AM (7d / 30d)",
                value = "${formatBpPairShort(detail.amAvg7d)} · ${formatBpPairShort(detail.amAvg30d)}",
                valueColor = StrainBlue,
                modifier = Modifier.weight(1f),
            )
            CompactStatTile(
                label = "PM (7d / 30d)",
                value = "${formatBpPairShort(detail.pmAvg7d)} · ${formatBpPairShort(detail.pmAvg30d)}",
                valueColor = BodyFatAmber,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (detail.recentReadings.isNotEmpty()) {
        SectionLabel("RECENT DAYS")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            detail.recentReadings.forEach { day ->
                val count = day.bpReadingCount ?: 1
                DetailHistoryRow(
                    date = day.date,
                    primary = formatBpPair(day.bpSystolicAvg, day.bpDiastolicAvg),
                    secondary = "$count ${if (count == 1) "reading" else "readings"}",
                    trailing = null,
                )
            }
        }
    }

    CollapsibleCalculationSection(key = "bp", title = "AHA categories & how it's calculated") {
        Text(
            text = "7-day and 30-day averages weight each day by its reading count. AHA category is taken from the 7-day average (or 30-day if no readings in the last week).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AhaLegendRow("Normal", "< 120 and < 80", BpNormal)
        AhaLegendRow("Elevated", "120–129 and < 80", BpElevated)
        AhaLegendRow("Stage 1", "130–139 or 80–89", BpStage1)
        AhaLegendRow("Stage 2", "≥ 140 or ≥ 90", BpStage2)
        AhaLegendRow("Crisis", "> 180 or > 120", BpCrisis)
    }

    SheetFooterActions(
        primaryLabel = "Open in Trends",
        primaryIcon = Icons.Outlined.Insights,
        onPrimary = onOpenTrends,
        secondaryLabel = "Export Doctor PDF",
        secondaryIcon = Icons.Outlined.PictureAsPdf,
        onSecondary = onExportPdf,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun NutritionDetailContent(
    detail: NutritionDetail,
    healthConnectReady: Boolean,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val today = detail.today
    DetailSheetHeader(
        icon = Icons.Outlined.Restaurant,
        tint = BodyFatAmber,
        title = "Nutrition",
        badgeText = today?.nutritionCaloriesKcal?.roundToInt()?.let { "$it kcal" },
        badgeColor = BodyFatAmber,
    )
    TakeawayBox(detail.takeaway)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "Protein",
            value = today?.nutritionProteinGrams?.let { "${it.roundToInt()} g" } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Carbs",
            value = today?.nutritionCarbsGrams?.let { "${it.roundToInt()} g" } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Fat",
            value = today?.nutritionFatGrams?.let { "${it.roundToInt()} g" } ?: "—",
            modifier = Modifier.weight(1f),
        )
    }

    val p = today?.nutritionProteinGrams ?: 0.0
    val c = today?.nutritionCarbsGrams ?: 0.0
    val f = today?.nutritionFatGrams ?: 0.0
    val macroTotalKcal = p * 4.0 + c * 4.0 + f * 9.0
    if (macroTotalKcal > 0.0) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
            ) {
                if (p > 0) Box(Modifier.weight((p * 4.0).toFloat()).height(10.dp).background(RecoveryOptimal))
                if (c > 0) Box(Modifier.weight((c * 4.0).toFloat()).height(10.dp).background(StrainBlue))
                if (f > 0) Box(Modifier.weight((f * 9.0).toFloat()).height(10.dp).background(BodyFatAmber))
            }
            Text(
                text = String.format(
                    Locale.US,
                    "Protein %.0f%% · Carbs %.0f%% · Fat %.0f%% of macro kcal",
                    (p * 4.0 / macroTotalKcal) * 100.0,
                    (c * 4.0 / macroTotalKcal) * 100.0,
                    (f * 9.0 / macroTotalKcal) * 100.0,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "Caffeine Today",
            value = today?.caffeineMg?.let { "${it.roundToInt()} mg" } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "7d Avg Calories",
            value = detail.avg7dCalories?.let { "${it.roundToInt()} kcal" } ?: "—",
            modifier = Modifier.weight(1f),
        )
    }

    if (detail.recent7Days.isNotEmpty()) {
        SectionLabel("RECENT LOGS")
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            detail.recent7Days.forEach { day ->
                val secondary = buildList {
                    day.nutritionProteinGrams?.let { add("P ${it.roundToInt()}g") }
                    day.nutritionCarbsGrams?.let { add("C ${it.roundToInt()}g") }
                    day.nutritionFatGrams?.let { add("F ${it.roundToInt()}g") }
                    day.caffeineMg?.let { add("${it.roundToInt()}mg caf") }
                }.joinToString(" · ").ifEmpty { null }
                DetailHistoryRow(
                    date = day.date,
                    primary = day.nutritionCaloriesKcal?.let { "${it.roundToInt()} kcal" } ?: "—",
                    secondary = secondary,
                    trailing = null,
                )
            }
        }
    }

    SheetFooterActions(
        primaryLabel = "View in Impacts",
        primaryIcon = Icons.Outlined.Science,
        onPrimary = onOpenImpacts,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun ActivityDetailContent(
    detail: ActivityDetail,
    healthConnectReady: Boolean,
    onOpenImpacts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val today = detail.today
    DetailSheetHeader(
        icon = Icons.AutoMirrored.Outlined.DirectionsWalk,
        tint = MaterialTheme.colorScheme.primary,
        title = "Activity",
        badgeText = today?.workoutCount?.takeIf { it > 0 }?.let {
            "$it ${if (it == 1) "workout" else "workouts"}"
        },
        badgeColor = StrainBlue,
    )
    TakeawayBox(detail.takeaway)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactStatTile(
            label = "Steps (7d avg)",
            value = detail.avg7dSteps?.let { UnitConverter.formatNumber(it) } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Workouts (7d)",
            value = detail.avg7dWorkoutMinutes?.let { UnitConverter.formatDurationMinutes(it) } ?: "—",
            modifier = Modifier.weight(1f),
        )
        CompactStatTile(
            label = "Active (7d)",
            value = detail.avg7dActiveCaloriesKcal?.roundToInt()?.let { "$it kcal" } ?: "—",
            modifier = Modifier.weight(1f),
        )
    }

    if (detail.activeHoursToday != null || detail.hourlyStepsToday != null) {
        SectionLabel("MOVEMENT RHYTHM")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactStatTile(
                label = detail.avg60dActiveHours?.let {
                    String.format(Locale.US, "Active hrs (60d %.1f)", it)
                } ?: "Active hrs",
                value = detail.activeHoursToday?.let { "$it hrs" } ?: "—",
                modifier = Modifier.weight(1f),
            )
            CompactStatTile(
                label = detail.avg7dLongestSedentaryMinutes?.let {
                    "Longest sit (7d ${UnitConverter.formatDurationMinutes(it)})"
                } ?: "Longest sit",
                value = detail.longestSedentaryMinutesToday?.let {
                    UnitConverter.formatDurationMinutes(it)
                } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
        detail.hourlyStepsToday?.let { hourly ->
            HourlyRhythmChart(
                hourlySteps = hourly,
                workoutMask = detail.hourlyWorkoutMaskToday,
                threshold = detail.activeHourStepThreshold,
            )
        }
    }

    if (detail.p90Steps60d != null || detail.p90WorkoutMinutes60d != null || detail.p90ActiveCalories60d != null) {
        SectionLabel("60-DAY HIGH BENCHMARKS (P90)")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompactStatTile(
                label = "Steps",
                value = detail.p90Steps60d?.let { UnitConverter.formatNumber(it) } ?: "—",
                modifier = Modifier.weight(1f),
            )
            CompactStatTile(
                label = "Workouts",
                value = detail.p90WorkoutMinutes60d?.let { UnitConverter.formatDurationMinutes(it) } ?: "—",
                modifier = Modifier.weight(1f),
            )
            CompactStatTile(
                label = "Active kcal",
                value = detail.p90ActiveCalories60d?.roundToInt()?.let { "$it" } ?: "—",
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (detail.nutritionCaloriesToday != null || detail.alcoholDrinksToday != null) {
        val parts = buildList {
            detail.nutritionCaloriesToday?.let { add("Nutrition ${it.roundToInt()} kcal") }
            detail.alcoholDrinksToday?.let {
                val label = if (it == 1.0) "1 drink" else String.format(Locale.US, "%.1f drinks", it)
                add("Alcohol $label")
            }
        }
        Text(
            text = "Logged today: ${parts.joinToString(" · ")}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val bars = detail.recent7Days.reversed().map { day ->
        BarPoint(
            dayLabel = day.date.shortInitial(),
            value = day.steps?.toDouble(),
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (bars.any { it.value != null }) {
        val maxVal = maxOf(
            detail.p90Steps60d?.toDouble() ?: 0.0,
            bars.mapNotNull { it.value }.maxOrNull() ?: 10000.0,
            1000.0,
        )
        SectionLabel("LAST 7 DAYS — STEPS")
        SevenDayBarStrip(
            items = bars,
            maxValue = maxVal,
            targetValue = detail.p90Steps60d?.toDouble(),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            detail.recent7Days.filter {
                it.steps != null || (it.workoutMinutes ?: 0) > 0 || it.activeCaloriesKcal != null
            }.forEach { day ->
                val secondary = buildList {
                    day.activeHours?.let { add("$it active hrs") }
                    day.workoutMinutes?.takeIf { it > 0 }?.let {
                        add(UnitConverter.formatDurationMinutes(it) + " workout")
                    }
                    day.activeCaloriesKcal?.let { add("${it.roundToInt()} kcal") }
                }.joinToString(" · ").ifEmpty { null }
                DetailHistoryRow(
                    date = day.date,
                    primary = day.steps?.let { "${UnitConverter.formatNumber(it)} steps" } ?: "—",
                    secondary = secondary,
                    trailing = null,
                )
            }
        }
    }

    CollapsibleCalculationSection(key = "activity") {
        Text(
            text = "7-day averages average available days inside the past week. 60-day high benchmarks use the 90th percentile (p90) across prior 60 days — the same targets that scale your Strain score. An active hour counts ≥ ${detail.activeHourStepThreshold} steps or ≥ 5 min of a logged workout. Longest sit measures consecutive awake 30-min blocks without movement.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    SheetFooterActions(
        primaryLabel = "View in Impacts",
        primaryIcon = Icons.Outlined.Science,
        onPrimary = onOpenImpacts,
        showSettings = !healthConnectReady,
        onOpenSettings = onOpenSettings,
    )
}

@Composable
private fun HourlyRhythmChart(
    hourlySteps: IntArray,
    workoutMask: Int,
    threshold: Int,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val lineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "24-hour distribution",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Line: $threshold steps/hr · Blue: workout",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
        ) {
            val count = 24
            val maxVal = maxOf(
                threshold * 2,
                hourlySteps.maxOrNull() ?: 0,
            ).toFloat()
            val slotW = size.width / count.toFloat()
            val barW = (slotW * 0.65f).coerceAtLeast(3f)
            val thresholdY = size.height * (1f - (threshold / maxVal).coerceIn(0f, 1f))
            drawLine(
                color = lineColor,
                start = Offset(0f, thresholdY),
                end = Offset(size.width, thresholdY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
            )
            for (h in 0 until count) {
                val steps = if (h < hourlySteps.size) hourlySteps[h] else 0
                val hasWorkout = (workoutMask and (1 shl h)) != 0
                val isActive = steps >= threshold || hasWorkout
                val x = h * slotW + (slotW - barW) / 2f
                val barH = if (steps <= 0 && !hasWorkout) {
                    2.dp.toPx()
                } else {
                    val frac = if (hasWorkout && steps == 0) 0.5f else (steps / maxVal).coerceIn(0.05f, 1f)
                    (size.height * frac).coerceAtLeast(3.dp.toPx())
                }
                val color = when {
                    hasWorkout -> StrainBlue
                    isActive -> activeColor
                    else -> mutedColor
                }
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, size.height - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(3f, 3f),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("12a", "6a", "12p", "6p", "11p").forEach { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DetailSheetHeader(
    icon: ImageVector,
    tint: Color,
    title: String,
    badgeText: String? = null,
    badgeColor: Color = tint,
) {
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
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        if (badgeText != null) {
            Surface(
                color = badgeColor.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun TakeawayBox(text: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun WarmupProgressRow(
    collected: Int,
    needed: Int,
    accent: Color,
) {
    val fraction = (collected.toFloat() / needed.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Baseline warm-up",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "$collected / $needed days",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = accent,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = accent,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun CompactStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DetailHistoryRow(
    date: LocalDate,
    primary: String,
    secondary: String?,
    trailing: String?,
    trailingColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = date.format(detailDateFmt),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
            if (secondary != null) {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = primary,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (trailing != null) {
                Text(
                    text = trailing,
                    style = MaterialTheme.typography.labelSmall,
                    color = trailingColor,
                )
            }
        }
    }
}

@Composable
private fun CenteredDeviationBar(
    zScore: Double,
    accentColor: Color,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val normalZoneColor = FlagNormal.copy(alpha = 0.22f)
    val centerLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    val clamped = (zScore / 2.5).toFloat().coerceIn(-1f, 1f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(16.dp),
    ) {
        val midY = size.height / 2f
        val barH = 6.dp.toPx()
        val barTop = midY - barH / 2f
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, barTop),
            size = Size(size.width, barH),
            cornerRadius = CornerRadius(barH / 2f, barH / 2f),
        )
        // Normal range (-1.5 to +1.5 SD out of ±2.5 SD)
        val normFraction = 1.5f / 2.5f
        val normHalfW = (size.width / 2f) * normFraction
        drawRect(
            color = normalZoneColor,
            topLeft = Offset(size.width / 2f - normHalfW, barTop),
            size = Size(normHalfW * 2f, barH),
        )
        // Baseline center tick
        drawLine(
            color = centerLineColor,
            start = Offset(size.width / 2f, barTop - 3.dp.toPx()),
            end = Offset(size.width / 2f, barTop + barH + 3.dp.toPx()),
            strokeWidth = 1.5.dp.toPx(),
        )
        // Current marker dot
        val dotX = (size.width / 2f + clamped * (size.width / 2f - 6.dp.toPx()))
            .coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
        drawCircle(
            color = accentColor,
            radius = 5.5.dp.toPx(),
            center = Offset(dotX, midY),
        )
    }
}

@Composable
private fun SevenDayBarStrip(
    items: List<BarPoint>,
    maxValue: Double,
    targetValue: Double? = null,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    val targetLineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
    val safeMax = maxValue.coerceAtLeast(1.0)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            val count = items.size.coerceAtLeast(1)
            val slotW = size.width / count
            val barW = (slotW * 0.48f).coerceAtMost(28.dp.toPx())
            val corner = CornerRadius(5.dp.toPx(), 5.dp.toPx())

            items.forEachIndexed { idx, pt ->
                val left = idx * slotW + (slotW - barW) / 2f
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(left, 0f),
                    size = Size(barW, size.height),
                    cornerRadius = corner,
                )
                val v = pt.value
                if (v != null && v > 0.0) {
                    val frac = (v / safeMax).toFloat().coerceIn(0.05f, 1f)
                    val h = size.height * frac
                    drawRoundRect(
                        color = pt.color,
                        topLeft = Offset(left, size.height - h),
                        size = Size(barW, h),
                        cornerRadius = corner,
                    )
                }
            }

            if (targetValue != null && targetValue > 0.0) {
                val frac = (targetValue / safeMax).toFloat().coerceIn(0f, 1f)
                val y = size.height - size.height * frac
                drawLine(
                    color = targetLineColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            items.forEach { pt ->
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = pt.dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CollapsibleCalculationSection(
    key: String,
    title: String = "How it's calculated",
    content: @Composable ColumnScope.() -> Unit,
) {
    var expanded by remember(key) { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}

@Composable
private fun SheetFooterActions(
    primaryLabel: String,
    primaryIcon: ImageVector,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    secondaryIcon: ImageVector? = null,
    onSecondary: (() -> Unit)? = null,
    showSettings: Boolean = false,
    onOpenSettings: () -> Unit = {},
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (secondaryLabel != null && onSecondary != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onSecondary,
                    modifier = Modifier.weight(1f),
                ) {
                    if (secondaryIcon != null) {
                        Icon(
                            imageVector = secondaryIcon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onPrimary,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = primaryIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(primaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Button(
                onClick = onPrimary,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = primaryIcon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(primaryLabel)
            }
        }
        if (showSettings) {
            OpenSettingsButton(onClick = onOpenSettings)
        }
    }
}

@Composable
private fun OpenSettingsButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text("Open Settings")
    }
}

@Composable
private fun AhaLegendRow(label: String, range: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = "$range mmHg",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun bpZoneColor(zone: AhaBloodPressureZone?): Color = when (zone) {
    AhaBloodPressureZone.NORMAL -> BpNormal
    AhaBloodPressureZone.ELEVATED -> BpElevated
    AhaBloodPressureZone.STAGE_1 -> BpStage1
    AhaBloodPressureZone.STAGE_2 -> BpStage2
    AhaBloodPressureZone.CRISIS -> BpCrisis
    null -> FlagMuted
}

private fun formatBpPair(sys: Double?, dia: Double?): String {
    return if (sys != null && dia != null) {
        "${sys.roundToInt()}/${dia.roundToInt()} mmHg"
    } else {
        "—"
    }
}

private fun formatBpPairShort(pair: Pair<Double, Double>?): String {
    return if (pair != null) {
        "${pair.first.roundToInt()}/${pair.second.roundToInt()}"
    } else {
        "—"
    }
}

private fun LocalDate.shortInitial(): String = when (dayOfWeek) {
    DayOfWeek.MONDAY -> "M"
    DayOfWeek.TUESDAY -> "T"
    DayOfWeek.WEDNESDAY -> "W"
    DayOfWeek.THURSDAY -> "T"
    DayOfWeek.FRIDAY -> "F"
    DayOfWeek.SATURDAY -> "S"
    DayOfWeek.SUNDAY -> "S"
}
