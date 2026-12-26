package com.baseline.app.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baseline.app.MainActivity
import com.baseline.app.domain.UnitConverter
import com.baseline.app.ui.navigation.AppDestination
import com.baseline.app.ui.theme.BodyFatAmber
import com.baseline.app.ui.theme.BpCrisis
import com.baseline.app.ui.theme.BpElevated
import com.baseline.app.ui.theme.BpNormal
import com.baseline.app.ui.theme.BpStage1
import com.baseline.app.ui.theme.BpStage2
import com.baseline.app.ui.theme.DarkColorScheme
import com.baseline.app.ui.theme.FlagAlert
import com.baseline.app.ui.theme.FlagMuted
import com.baseline.app.ui.theme.FlagNormal
import com.baseline.app.ui.theme.FlagWatch
import com.baseline.app.ui.theme.LightColorScheme
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal
import com.baseline.app.ui.theme.SleepIndigo
import com.baseline.app.ui.theme.StrainBlue
import com.baseline.app.ui.theme.WeightTeal
import java.util.Locale

class BaselineWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        runCatching { BaselineWidgetUpdater.syncWidgetState(context, id) }
        provideContent {
            BaselineGlanceTheme {
                val prefs = currentState<Preferences>()
                val snapshot = BaselineWidgetState.decodeSnapshot(prefs)
                val size = LocalSize.current
                val plan = resolveWidgetLayout(
                    widthDp = size.width.value,
                    heightDp = size.height.value,
                )
                BaselineWidgetContent(
                    snapshot = snapshot,
                    plan = plan,
                )
            }
        }
    }
}

private val AdaptiveFallbackColors = ColorProviders(
    light = LightColorScheme,
    dark = DarkColorScheme,
)

@Composable
private fun BaselineGlanceTheme(content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceTheme(content = content)
    } else {
        GlanceTheme(
            colors = AdaptiveFallbackColors,
            content = content,
        )
    }
}

@Composable
private fun recoveryAccentColor(hasRecovery: Boolean, recoveryPct: Int): ColorProvider {
    return when (BaselineWidgetState.recoveryBucket(hasRecovery, recoveryPct)) {
        WidgetRecoveryBucket.OPTIMAL -> ColorProvider(RecoveryOptimal)
        WidgetRecoveryBucket.MODERATE -> ColorProvider(RecoveryModerate)
        WidgetRecoveryBucket.LOW -> ColorProvider(RecoveryLow)
        WidgetRecoveryBucket.UNKNOWN -> GlanceTheme.colors.onSurfaceVariant
    }
}

@Composable
private fun bpZoneColor(zoneCode: String): ColorProvider {
    return when (zoneCode) {
        "NORMAL" -> ColorProvider(BpNormal)
        "ELEVATED" -> ColorProvider(BpElevated)
        "STAGE_1" -> ColorProvider(BpStage1)
        "STAGE_2" -> ColorProvider(BpStage2)
        "CRISIS" -> ColorProvider(BpCrisis)
        else -> GlanceTheme.colors.onSurfaceVariant
    }
}

@Composable
private fun flagColor(flagCode: String): Color {
    return when (flagCode) {
        "NORMAL" -> FlagNormal
        "WATCH" -> FlagWatch
        "ALERT" -> FlagAlert
        else -> FlagMuted
    }
}

@Composable
private fun sleepDebtColor(severity: Int): ColorProvider {
    return when (severity) {
        1 -> ColorProvider(RecoveryOptimal)
        2 -> ColorProvider(RecoveryModerate)
        3 -> ColorProvider(RecoveryLow)
        else -> GlanceTheme.colors.onSurfaceVariant
    }
}

@Composable
private fun BaselineWidgetContent(
    snapshot: BaselineWidgetSnapshot,
    plan: WidgetLayoutPlan,
) {
    val accentColor = recoveryAccentColor(snapshot.hasRecovery, snapshot.recoveryPct)
    val bucket = BaselineWidgetState.recoveryBucket(snapshot.hasRecovery, snapshot.recoveryPct)
    val statusLabel = BaselineWidgetState.recoveryStatusLabel(bucket)
    val isDashboard = plan.mode == WidgetLayoutMode.DASHBOARD
    val containerPadding = if (isDashboard) 10.dp else 8.dp
    val headerDate = if (isDashboard) snapshot.dateLabel else snapshot.shortDateLabel

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .clickable(actionStartActivity<MainActivity>())
            .padding(containerPadding),
    ) {
        // Direct child 1: Header (max 5 direct children inside)
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "Baseline",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (isDashboard) 12.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = headerDate,
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 6.dp),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            if (isDashboard && plan.showSyncedTime && snapshot.syncedTimeLabel.isNotBlank()) {
                Text(
                    text = "· ${snapshot.syncedTimeLabel}",
                    maxLines = 1,
                    modifier = GlanceModifier.padding(start = 4.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                    ),
                )
            }
            Spacer(modifier = GlanceModifier.defaultWeight())
            Box(
                modifier = GlanceModifier
                    .cornerRadius(8.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .clickable(actionRunCallback<RefreshWidgetActionCallback>())
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "↻",
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }

        when (plan.mode) {
            WidgetLayoutMode.COMPACT_2X1 -> Compact2x1Layout(snapshot, statusLabel, accentColor)
            WidgetLayoutMode.STANDARD_2X2 -> Standard2x2Layout(snapshot, statusLabel, accentColor)
            WidgetLayoutMode.WIDE_3X2 -> Wide3x2Layout(snapshot, statusLabel, accentColor)
            WidgetLayoutMode.WIDE_4X2 -> Wide4x2Layout(snapshot, statusLabel, accentColor)
            WidgetLayoutMode.NARROW_TALL -> NarrowTallLayout(snapshot, plan.narrowBoxCount, statusLabel, accentColor)
            WidgetLayoutMode.DASHBOARD -> DashboardBands(snapshot, plan, statusLabel, accentColor)
        }
    }
}

@Composable
private fun Compact2x1Layout(
    snapshot: BaselineWidgetSnapshot,
    statusLabel: String,
    accentColor: ColorProvider,
) {
    Row(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        CompactRecoveryCard(
            hasRecovery = snapshot.hasRecovery,
            recoveryPct = snapshot.recoveryPct,
            statusLabel = statusLabel,
            accentColor = accentColor,
            compact = true,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp),
        )
        CompactWeightCard(
            weightDisplay = snapshot.weightDisplay,
            weeklyDeltaDisplay = snapshot.weeklyDeltaDisplay,
            compact = true,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp),
        )
    }
}

@Composable
private fun Standard2x2Layout(
    snapshot: BaselineWidgetSnapshot,
    statusLabel: String,
    accentColor: ColorProvider,
) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        CompactRecoveryCard(
            hasRecovery = snapshot.hasRecovery,
            recoveryPct = snapshot.recoveryPct,
            statusLabel = statusLabel,
            accentColor = accentColor,
            compact = false,
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(bottom = 3.dp),
        )
        CompactWeightCard(
            weightDisplay = snapshot.weightDisplay,
            weeklyDeltaDisplay = snapshot.weeklyDeltaDisplay,
            compact = false,
            modifier = GlanceModifier.fillMaxWidth().padding(top = 3.dp),
        )
    }
}

@Composable
private fun Wide3x2Layout(
    snapshot: BaselineWidgetSnapshot,
    statusLabel: String,
    accentColor: ColorProvider,
) {
    Row(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        CompactRecoveryCard(
            hasRecovery = snapshot.hasRecovery,
            recoveryPct = snapshot.recoveryPct,
            statusLabel = statusLabel,
            accentColor = accentColor,
            compact = false,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp),
        )
        SmallStatCard(
            label = "SLEEP",
            value = snapshot.sleepDisplay,
            subtitle = "Strain ${snapshot.strainDisplay}",
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 3.dp),
        )
        CompactWeightCard(
            weightDisplay = snapshot.weightDisplay,
            weeklyDeltaDisplay = snapshot.weeklyDeltaDisplay,
            compact = false,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp),
        )
    }
}

@Composable
private fun Wide4x2Layout(
    snapshot: BaselineWidgetSnapshot,
    statusLabel: String,
    accentColor: ColorProvider,
) {
    Row(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        CompactRecoveryCard(
            hasRecovery = snapshot.hasRecovery,
            recoveryPct = snapshot.recoveryPct,
            statusLabel = statusLabel,
            accentColor = accentColor,
            compact = false,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp),
        )
        SmallStatCard(
            label = "SLEEP",
            value = snapshot.sleepDisplay,
            subtitle = "Strain ${snapshot.strainDisplay}",
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp),
        )
        SmallStatCard(
            label = "STEPS",
            value = snapshot.stepsDisplay,
            subtitle = snapshot.strainTargetDisplay.ifEmpty { "Today" },
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(horizontal = 2.dp),
        )
        CompactWeightCard(
            weightDisplay = snapshot.weightDisplay,
            weeklyDeltaDisplay = snapshot.weeklyDeltaDisplay,
            compact = false,
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp),
        )
    }
}

@Composable
private fun NarrowTallLayout(
    snapshot: BaselineWidgetSnapshot,
    boxCount: Int,
    statusLabel: String,
    accentColor: ColorProvider,
) {
    // At most 6 direct children inside this Column (<= 10 cap).
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(bottom = 4.dp)) {
            DashboardRecoveryCard(snapshot, statusLabel, accentColor, GlanceModifier.fillMaxSize())
        }
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(vertical = 2.dp)) {
            DashboardSleepCard(snapshot, GlanceModifier.fillMaxSize())
        }
        Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(vertical = 2.dp)) {
            DashboardWeightCard(snapshot, GlanceModifier.fillMaxSize())
        }
        if (boxCount >= 4) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(vertical = 2.dp)) {
                DashboardActivityCard(snapshot, GlanceModifier.fillMaxSize())
            }
        }
        if (boxCount >= 5) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(vertical = 2.dp)) {
                DashboardBloodPressureCard(snapshot, GlanceModifier.fillMaxSize())
            }
        }
        if (boxCount >= 6) {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp)) {
                HealthMonitorStripCard(snapshot.healthMonitor, maxPills = 3)
            }
        }
    }
}

@Composable
private fun DashboardBands(
    snapshot: BaselineWidgetSnapshot,
    plan: WidgetLayoutPlan,
    statusLabel: String,
    accentColor: ColorProvider,
) {
    // Wrapped in a single Column with at most 8 direct children (<= 10 cap).
    // Note: Parent root Column has only 2 direct children (Header + this content).
    Column(modifier = GlanceModifier.fillMaxSize()) {
        // Band 1: Hero Row (Recovery + Strain)
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                DashboardRecoveryCard(snapshot, statusLabel, accentColor, GlanceModifier.fillMaxSize())
            }
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                DashboardStrainCard(snapshot, GlanceModifier.fillMaxSize())
            }
        }

        // Band 2: Sleep + Activity Row
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                DashboardSleepCard(snapshot, GlanceModifier.fillMaxSize())
            }
            Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                DashboardActivityCard(snapshot, GlanceModifier.fillMaxSize())
            }
        }

        // Band 3 (5x4+): EWMA Weight + Blood Pressure Row
        if (plan.showBodyAndBpRow) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                    DashboardWeightCard(snapshot, GlanceModifier.fillMaxSize())
                }
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                    DashboardBloodPressureCard(snapshot, GlanceModifier.fillMaxSize())
                }
            }
        }

        // Band 4 (5x4+): Health Monitor Strip
        if (plan.showHealthMonitorStrip) {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                HealthMonitorStripCard(
                    items = snapshot.healthMonitor,
                    maxPills = plan.maxMonitorPills,
                )
            }
        }

        // Band 5 (5x5+): Sleep Architecture & Consistency Card
        if (plan.showSleepDetailsCard) {
            Box(modifier = GlanceModifier.fillMaxWidth().padding(top = 6.dp)) {
                SleepArchitectureCard(snapshot)
            }
        }

        // Band 6 (5x6+): Smart 2-card row (Nutrition/BodyComp + Respiratory/BP AM-PM & 7d Workouts)
        if (plan.showVitalsAndNutritionRow) {
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(end = 3.dp)) {
                    if (snapshot.showNutrition) {
                        NutritionCard(snapshot, GlanceModifier.fillMaxSize())
                    } else {
                        BodyCompCard(snapshot, GlanceModifier.fillMaxSize())
                    }
                }
                Box(modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(start = 3.dp)) {
                    if (snapshot.hasRespiratoryVitals) {
                        RespiratoryVitalsCard(snapshot, GlanceModifier.fillMaxSize())
                    } else {
                        BpAndWorkoutsCard(snapshot, GlanceModifier.fillMaxSize())
                    }
                }
            }
        }

        // Band 7 (5x7+): 7-Day Recovery & Sleep Trend Card
        if (plan.showSevenDayRecoveryCard) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp)) {
                SevenDayRecoveryCard(snapshot)
            }
        }

        // Band 8 (5x8+ / Full Screen): 7-Day Activity & Steps Trend Card
        if (plan.showSevenDayActivityCard) {
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 6.dp)) {
                SevenDayActivityCard(snapshot)
            }
        }
    }
}

@Composable
private fun DashboardRecoveryCard(
    snapshot: BaselineWidgetSnapshot,
    statusLabel: String,
    accentColor: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
) {
    val valueText = if (snapshot.hasRecovery) "${snapshot.recoveryPct}%" else "—"
    val progress = if (snapshot.hasRecovery) (snapshot.recoveryPct / 100f).coerceIn(0f, 1f) else 0f
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "RECOVERY",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            StatusPill(
                label = if (!snapshot.hasRecovery && snapshot.warmupDaysRemaining > 0) {
                    "${snapshot.warmupDaysRemaining}d left"
                } else {
                    statusLabel
                },
                accentColor = accentColor,
                compact = false,
            )
        }
        Text(
            text = valueText,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp, bottom = 3.dp),
            style = TextStyle(
                color = accentColor,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        LinearProgressIndicator(
            progress = progress,
            modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
            color = accentColor,
            backgroundColor = GlanceTheme.colors.widgetBackground,
        )
        Text(
            text = "HRV ${snapshot.hrvDisplay} · RHR ${snapshot.rhrDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 3.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun DashboardStrainCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val strainColor = ColorProvider(StrainBlue)
    val valueColor = if (snapshot.hasStrain) strainColor else GlanceTheme.colors.onSurfaceVariant
    val progress = if (snapshot.hasStrain) (snapshot.strainScore / 100f).coerceIn(0f, 1f) else 0f
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "STRAIN",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.strainTargetShort.isNotBlank()) {
                StatusPill(
                    label = snapshot.strainTargetShort,
                    accentColor = strainColor,
                    compact = false,
                )
            }
        }
        Text(
            text = snapshot.strainDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp, bottom = 3.dp),
            style = TextStyle(
                color = valueColor,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        LinearProgressIndicator(
            progress = progress,
            modifier = GlanceModifier.fillMaxWidth().height(5.dp).cornerRadius(3.dp),
            color = strainColor,
            backgroundColor = GlanceTheme.colors.widgetBackground,
        )
        val footer = buildString {
            append(snapshot.activeCaloriesDisplay)
            if (snapshot.strainTargetDisplay.isNotBlank()) {
                append(" · ")
                append(snapshot.strainTargetDisplay)
            }
        }
        Text(
            text = footer,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 3.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun DashboardSleepCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "SLEEP",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(SleepIndigo),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = snapshot.sleepDebtDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = sleepDebtColor(snapshot.sleepDebtSeverity),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Text(
            text = snapshot.sleepDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.sleepWindowDisplay.ifBlank { "7d avg ${snapshot.sleepAvg7dDisplay}" },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun DashboardActivityCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "ACTIVITY",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = snapshot.activeCaloriesDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(StrainBlue),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Text(
            text = snapshot.stepsDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.workoutSummaryDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun DashboardWeightCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val teal = ColorProvider(WeightTeal)
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "WEIGHT",
                maxLines = 1,
                style = TextStyle(
                    color = teal,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            StatusPill(
                label = snapshot.weeklyDeltaDisplay,
                accentColor = teal,
                compact = true,
            )
        }
        Text(
            text = snapshot.weightDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.weightSubDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun DashboardBloodPressureCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val zoneColor = bpZoneColor(snapshot.bpZoneCode)
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "BLOOD PRESSURE",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.bpZoneLabel.isNotBlank()) {
                StatusPill(
                    label = snapshot.bpZoneLabel,
                    accentColor = zoneColor,
                    compact = true,
                )
            }
        }
        Text(
            text = snapshot.bp7dDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "7d (${snapshot.bpReadings7dLabel.substringBefore(' ')}) · 30d ${snapshot.bp30dDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun HealthMonitorStripCard(
    items: List<WidgetMonitorItem>,
    maxPills: Int,
) {
    val shown = items.take(maxPills.coerceAtLeast(1))
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Text(
            text = "HEALTH MONITOR",
            maxLines = 1,
            modifier = GlanceModifier.padding(start = 2.dp, bottom = 4.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        if (shown.isEmpty()) {
            Text(
                text = "Syncing baseline vitals…",
                maxLines = 1,
                modifier = GlanceModifier.padding(start = 2.dp),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                shown.forEach { item ->
                    val dotColor = flagColor(item.flagCode)
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .padding(horizontal = 2.dp),
                    ) {
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(10.dp)
                                .background(GlanceTheme.colors.widgetBackground)
                                .padding(horizontal = 5.dp, vertical = 4.dp),
                        ) {
                            Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                                Box(
                                    modifier = GlanceModifier
                                        .size(6.dp)
                                        .cornerRadius(3.dp)
                                        .background(ColorProvider(dotColor)),
                                ) {}
                                Text(
                                    text = item.label,
                                    maxLines = 1,
                                    modifier = GlanceModifier.padding(start = 3.dp),
                                    style = TextStyle(
                                        color = ColorProvider(dotColor),
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                            }
                            Text(
                                text = item.value,
                                maxLines = 1,
                                modifier = GlanceModifier.padding(top = 1.dp),
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurface,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                            Text(
                                text = item.delta,
                                maxLines = 1,
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 8.sp,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SleepArchitectureCard(snapshot: BaselineWidgetSnapshot) {
    val stageBitmap = renderSleepStagesBarBitmap(
        deep = snapshot.sleepDeepMinutes,
        rem = snapshot.sleepRemMinutes,
        light = snapshot.sleepLightMinutes,
        awake = snapshot.sleepAwakeMinutes,
    )
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 5.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "SLEEP ARCHITECTURE",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(SleepIndigo),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.sleepEfficiencyDisplay.isNotBlank()) {
                Box(modifier = GlanceModifier.padding(end = 4.dp)) {
                    StatusPill(
                        label = snapshot.sleepEfficiencyDisplay,
                        accentColor = ColorProvider(SleepIndigo),
                        compact = true,
                    )
                }
            }
            if (snapshot.sleepConsistencyDisplay.isNotBlank()) {
                StatusPill(
                    label = snapshot.sleepConsistencyDisplay,
                    accentColor = GlanceTheme.colors.onSurface,
                    compact = true,
                )
            }
        }
        if (stageBitmap != null) {
            Image(
                provider = ImageProvider(stageBitmap),
                contentDescription = "Sleep stage distribution",
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(9.dp).cornerRadius(5.dp),
            )
        }
        val detailLine = if (stageBitmap != null) {
            buildList {
                add("Deep ${UnitConverter.formatDurationMinutes(snapshot.sleepDeepMinutes)}")
                add("REM ${UnitConverter.formatDurationMinutes(snapshot.sleepRemMinutes)}")
                add("Light ${UnitConverter.formatDurationMinutes(snapshot.sleepLightMinutes)}")
                add("7d ${snapshot.sleepAvg7dDisplay}")
            }.joinToString(" · ")
        } else {
            "7d avg ${snapshot.sleepAvg7dDisplay} · ${snapshot.sleepDebtDisplay}"
        }
        Text(
            text = detailLine,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 4.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun NutritionCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "NUTRITION",
                maxLines = 1,
                style = TextStyle(
                    color = ColorProvider(BodyFatAmber),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            if (snapshot.caffeineDisplay != "—") {
                Text(
                    text = "Caff ${snapshot.caffeineDisplay}",
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                    ),
                )
            }
        }
        Text(
            text = snapshot.nutritionCalDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.nutritionMacrosDisplay.ifBlank { "No macros logged" },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun BodyCompCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    val teal = ColorProvider(WeightTeal)
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = "BODY COMPOSITION",
            maxLines = 1,
            style = TextStyle(
                color = teal,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.bodyCompDisplay.ifBlank { snapshot.weightDisplay },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.weightSubDisplay,
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun RespiratoryVitalsCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = "RESPIRATORY & O₂",
            maxLines = 1,
            style = TextStyle(
                color = ColorProvider(RecoveryOptimal),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "SpO₂ ${snapshot.spo2Display}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "Resp ${snapshot.respRateDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun BpAndWorkoutsCard(
    snapshot: BaselineWidgetSnapshot,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Text(
            text = "BP AM/PM & 7D",
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = snapshot.bpAmPmDisplay.ifBlank { snapshot.workouts7dSummary },
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 2.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = if (snapshot.bpAmPmDisplay.isNotBlank()) snapshot.workouts7dSummary else "30d BP ${snapshot.bp30dDisplay}",
            maxLines = 1,
            modifier = GlanceModifier.padding(top = 1.dp),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 9.sp,
            ),
        )
    }
}

@Composable
private fun trendsIntentAction() = actionStartActivity(
    Intent(LocalContext.current, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(MainActivity.EXTRA_START_TAB, AppDestination.Trends.route)
    },
)

@Composable
private fun SevenDayRecoveryCard(snapshot: BaselineWidgetSnapshot) {
    val openTrends = trendsIntentAction()
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .clickable(openTrends)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "7-DAY RECOVERY & SLEEP",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "Avg ${snapshot.avg7dRecoveryDisplay}",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        if (snapshot.sevenDayTrend.isEmpty()) {
            Text(
                text = "Build 7 days of data to unlock trends",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        } else {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.Bottom,
            ) {
                snapshot.sevenDayTrend.takeLast(7).forEach { day ->
                    val rec = day.recoveryPct
                    val barHeight = if (rec != null) {
                        (4f + (rec.coerceIn(0, 100) / 100f) * 30f).dp
                    } else {
                        4.dp
                    }
                    val barColor = if (rec != null) {
                        recoveryAccentColor(hasRecovery = true, recoveryPct = rec)
                    } else {
                        GlanceTheme.colors.widgetBackground
                    }
                    val sleepLabel = day.sleepMinutes?.let {
                        val h = it / 60
                        val m = it % 60
                        if (h > 0) "${h}h${if (m >= 10) "$m" else ""}" else "${m}m"
                    } ?: "—"
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                        verticalAlignment = Alignment.Vertical.Bottom,
                    ) {
                        Text(
                            text = rec?.let { "$it" } ?: "—",
                            maxLines = 1,
                            style = TextStyle(
                                color = if (day.isToday) barColor else GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 8.sp,
                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                            ),
                        )
                        Box(
                            modifier = GlanceModifier
                                .width(18.dp)
                                .height(barHeight)
                                .cornerRadius(4.dp)
                                .background(barColor),
                        ) {}
                        Text(
                            text = sleepLabel,
                            maxLines = 1,
                            modifier = GlanceModifier.padding(top = 2.dp),
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 7.sp,
                                textAlign = TextAlign.Center,
                            ),
                        )
                        Text(
                            text = day.dayLabel,
                            maxLines = 1,
                            style = TextStyle(
                                color = if (day.isToday) {
                                    GlanceTheme.colors.onSurface
                                } else {
                                    GlanceTheme.colors.onSurfaceVariant
                                },
                                fontSize = 9.sp,
                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SevenDayActivityCard(snapshot: BaselineWidgetSnapshot) {
    val openTrends = trendsIntentAction()
    val strainColor = ColorProvider(StrainBlue)
    val days = snapshot.sevenDayTrend.takeLast(7)
    val maxSteps = days.mapNotNull { it.steps }.maxOrNull()?.coerceAtLeast(8_000L) ?: 8_000L

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(14.dp)
            .background(GlanceTheme.colors.surfaceVariant)
            .clickable(openTrends)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "7-DAY ACTIVITY",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = "Avg ${snapshot.avg7dStepsDisplay} · ${snapshot.workouts7dSummary}",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        if (days.isEmpty()) {
            Text(
                text = "No activity history yet",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        } else {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.Vertical.Bottom,
            ) {
                days.forEach { day ->
                    val steps = day.steps
                    val frac = if (steps != null && maxSteps > 0L) {
                        (steps.toFloat() / maxSteps.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val barHeight = if (steps != null) (4f + frac * 30f).dp else 4.dp
                    val stepShort = steps?.let { formatStepsShort(it) } ?: "—"
                    val barColor = if (steps != null) strainColor else GlanceTheme.colors.widgetBackground
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                        verticalAlignment = Alignment.Vertical.Bottom,
                    ) {
                        Text(
                            text = stepShort,
                            maxLines = 1,
                            style = TextStyle(
                                color = if (day.isToday) strainColor else GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 8.sp,
                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                            ),
                        )
                        Box(
                            modifier = GlanceModifier
                                .width(18.dp)
                                .height(barHeight)
                                .cornerRadius(4.dp)
                                .background(barColor),
                        ) {}
                        Text(
                            text = day.dayLabel,
                            maxLines = 1,
                            modifier = GlanceModifier.padding(top = 2.dp),
                            style = TextStyle(
                                color = if (day.isToday) {
                                    GlanceTheme.colors.onSurface
                                } else {
                                    GlanceTheme.colors.onSurfaceVariant
                                },
                                fontSize = 9.sp,
                                fontWeight = if (day.isToday) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                }
            }
        }
    }
}

private fun formatStepsShort(steps: Long): String {
    return if (steps >= 1_000L) {
        String.format(Locale.US, "%.1fk", steps / 1_000.0)
    } else {
        steps.toString()
    }
}

@Composable
private fun SmallStatCard(
    label: String,
    value: String,
    subtitle: String,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(modifier = modifier) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(12.dp)
                .background(GlanceTheme.colors.surfaceVariant)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = label,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Text(
                text = value,
                maxLines = 1,
                modifier = GlanceModifier.padding(top = 2.dp),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = subtitle,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        }
    }
}

@Composable
private fun CompactRecoveryCard(
    hasRecovery: Boolean,
    recoveryPct: Int,
    statusLabel: String,
    accentColor: ColorProvider,
    compact: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val valueText = if (hasRecovery) "$recoveryPct%" else "—"
    Box(modifier = modifier) {
        if (compact) {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(12.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                    Text(
                        text = valueText,
                        maxLines = 1,
                        style = TextStyle(
                            color = accentColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Box(modifier = GlanceModifier.padding(start = 4.dp)) {
                        StatusPill(
                            label = statusLabel,
                            accentColor = accentColor,
                            compact = true,
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .cornerRadius(12.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Vertical.CenterVertically,
            ) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    Text(
                        text = "RECOVERY",
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    StatusPill(
                        label = statusLabel,
                        accentColor = accentColor,
                        compact = false,
                    )
                }
                Text(
                    text = valueText,
                    maxLines = 1,
                    modifier = GlanceModifier.padding(top = 2.dp),
                    style = TextStyle(
                        color = accentColor,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

@Composable
private fun CompactWeightCard(
    weightDisplay: String,
    weeklyDeltaDisplay: String,
    compact: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    Box(modifier = modifier) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(12.dp)
                .background(GlanceTheme.colors.surfaceVariant)
                .padding(
                    horizontal = if (compact) 8.dp else 10.dp,
                    vertical = if (compact) 5.dp else 8.dp,
                ),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            if (!compact) {
                Text(
                    text = "EWMA WEIGHT",
                    maxLines = 1,
                    modifier = GlanceModifier.padding(bottom = 2.dp),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
            Text(
                text = weightDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (compact) 13.sp else 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = weeklyDeltaDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    accentColor: ColorProvider,
    compact: Boolean,
) {
    Box(
        modifier = GlanceModifier
            .cornerRadius(8.dp)
            .background(GlanceTheme.colors.widgetBackground)
            .padding(
                horizontal = if (compact) 5.dp else 6.dp,
                vertical = 2.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            maxLines = 1,
            style = TextStyle(
                color = accentColor,
                fontSize = if (compact) 8.sp else 9.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
}
