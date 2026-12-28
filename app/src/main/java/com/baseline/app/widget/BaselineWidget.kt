package com.baseline.app.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baseline.app.MainActivity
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

class BaselineWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        runCatching { BaselineWidgetUpdater.syncWidgetState(context, id) }
        provideContent {
            BaselineGlanceTheme {
                val prefs = currentState<Preferences>()
                val snapshot = BaselineWidgetState.decodeSnapshot(prefs)
                val size = androidx.glance.LocalSize.current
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
internal fun BaselineGlanceTheme(content: @Composable () -> Unit) {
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
internal fun recoveryAccentColor(hasRecovery: Boolean, recoveryPct: Int): ColorProvider {
    return when (BaselineWidgetState.recoveryBucket(hasRecovery, recoveryPct)) {
        WidgetRecoveryBucket.OPTIMAL -> ColorProvider(RecoveryOptimal)
        WidgetRecoveryBucket.MODERATE -> ColorProvider(RecoveryModerate)
        WidgetRecoveryBucket.LOW -> ColorProvider(RecoveryLow)
        WidgetRecoveryBucket.UNKNOWN -> GlanceTheme.colors.onSurfaceVariant
    }
}

@Composable
internal fun bpZoneColor(zoneCode: String): ColorProvider {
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
internal fun flagColor(flagCode: String): Color {
    return when (flagCode) {
        "NORMAL" -> FlagNormal
        "WATCH" -> FlagWatch
        "ALERT" -> FlagAlert
        else -> FlagMuted
    }
}

@Composable
internal fun sleepDebtColor(severity: Int): ColorProvider {
    return when (severity) {
        1 -> ColorProvider(RecoveryOptimal)
        2 -> ColorProvider(RecoveryModerate)
        3 -> ColorProvider(RecoveryLow)
        else -> GlanceTheme.colors.onSurfaceVariant
    }
}

@Composable
internal fun GlanceModifier.dashboardCardChrome(
    horizontalPadding: Dp = 10.dp,
    verticalPadding: Dp = 7.dp,
): GlanceModifier = this
    .cornerRadius(14.dp)
    .background(GlanceTheme.colors.surfaceVariant)
    .padding(horizontal = horizontalPadding, vertical = verticalPadding)

@Composable
internal fun BaselineWidgetContent(
    snapshot: BaselineWidgetSnapshot,
    plan: WidgetLayoutPlan,
    trendsActionProvider: @Composable () -> Action = { trendsIntentAction() },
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
            WidgetLayoutMode.DASHBOARD -> DashboardBands(snapshot, plan, statusLabel, accentColor, trendsActionProvider)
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
internal fun StatusPill(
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
