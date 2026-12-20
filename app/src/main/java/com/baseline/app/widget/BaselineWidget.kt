package com.baseline.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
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
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baseline.app.MainActivity
import com.baseline.app.ui.theme.DarkColorScheme
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal

class BaselineWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            COMPACT_2X1,
            STANDARD_2X2,
            WIDE_3X2,
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        runCatching { BaselineWidgetUpdater.syncWidgetState(context, id) }
        provideContent {
            BaselineGlanceTheme {
                val prefs = currentState<Preferences>()
                val size = LocalSize.current
                val layoutMode = when {
                    size.height < 100.dp -> WidgetLayoutMode.COMPACT_2X1
                    size.width >= 200.dp -> WidgetLayoutMode.WIDE_3X2
                    else -> WidgetLayoutMode.STANDARD_2X2
                }
                BaselineWidgetContent(
                    dateLabel = prefs[BaselineWidgetState.KEY_DATE_LABEL] ?: "Today",
                    hasRecovery = prefs[BaselineWidgetState.KEY_HAS_RECOVERY] ?: false,
                    recoveryPct = prefs[BaselineWidgetState.KEY_RECOVERY_PCT] ?: 0,
                    weightDisplay = prefs[BaselineWidgetState.KEY_WEIGHT_DISPLAY] ?: "—",
                    weeklyDeltaDisplay = prefs[BaselineWidgetState.KEY_WEEKLY_DELTA_DISPLAY] ?: "—",
                    layoutMode = layoutMode,
                )
            }
        }
    }

    companion object {
        private val COMPACT_2X1 = DpSize(110.dp, 56.dp)
        private val STANDARD_2X2 = DpSize(110.dp, 110.dp)
        private val WIDE_3X2 = DpSize(210.dp, 110.dp)
    }
}

private enum class WidgetLayoutMode {
    COMPACT_2X1,
    STANDARD_2X2,
    WIDE_3X2,
}

private val DarkGlanceColors = ColorProviders(
    light = DarkColorScheme,
    dark = DarkColorScheme,
)

@Composable
private fun BaselineGlanceTheme(content: @Composable () -> Unit) {
    GlanceTheme(
        colors = DarkGlanceColors,
        content = content,
    )
}

@Composable
private fun BaselineWidgetContent(
    dateLabel: String,
    hasRecovery: Boolean,
    recoveryPct: Int,
    weightDisplay: String,
    weeklyDeltaDisplay: String,
    layoutMode: WidgetLayoutMode,
) {
    val bucket = BaselineWidgetState.recoveryBucket(hasRecovery, recoveryPct)
    val accentColor = when (bucket) {
        WidgetRecoveryBucket.OPTIMAL -> ColorProvider(RecoveryOptimal)
        WidgetRecoveryBucket.MODERATE -> ColorProvider(RecoveryModerate)
        WidgetRecoveryBucket.LOW -> ColorProvider(RecoveryLow)
        WidgetRecoveryBucket.UNKNOWN -> GlanceTheme.colors.onSurfaceVariant
    }
    val statusLabel = BaselineWidgetState.recoveryStatusLabel(bucket)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(16.dp)
            .background(GlanceTheme.colors.background)
            .clickable(actionStartActivity<MainActivity>())
            .padding(10.dp),
    ) {
        // Compact header row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "Baseline",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = dateLabel,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(6.dp))

        when (layoutMode) {
            WidgetLayoutMode.COMPACT_2X1 -> {
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    RecoveryMetricCard(
                        hasRecovery = hasRecovery,
                        recoveryPct = recoveryPct,
                        statusLabel = statusLabel,
                        accentColor = accentColor,
                        compact = true,
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    WeightMetricCard(
                        weightDisplay = weightDisplay,
                        weeklyDeltaDisplay = weeklyDeltaDisplay,
                        compact = true,
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    )
                }
            }

            WidgetLayoutMode.WIDE_3X2 -> {
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.Vertical.CenterVertically,
                ) {
                    RecoveryMetricCard(
                        hasRecovery = hasRecovery,
                        recoveryPct = recoveryPct,
                        statusLabel = statusLabel,
                        accentColor = accentColor,
                        compact = false,
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    WeightMetricCard(
                        weightDisplay = weightDisplay,
                        weeklyDeltaDisplay = weeklyDeltaDisplay,
                        compact = false,
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    )
                }
            }

            WidgetLayoutMode.STANDARD_2X2 -> {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    RecoveryMetricCard(
                        hasRecovery = hasRecovery,
                        recoveryPct = recoveryPct,
                        statusLabel = statusLabel,
                        accentColor = accentColor,
                        compact = false,
                        modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    )
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    WeightMetricCard(
                        weightDisplay = weightDisplay,
                        weeklyDeltaDisplay = weeklyDeltaDisplay,
                        compact = false,
                        modifier = GlanceModifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecoveryMetricCard(
    hasRecovery: Boolean,
    recoveryPct: Int,
    statusLabel: String,
    accentColor: ColorProvider,
    compact: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val valueText = if (hasRecovery) "$recoveryPct%" else "—"
    if (compact) {
        Column(
            modifier = modifier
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
                Spacer(modifier = GlanceModifier.width(4.dp))
                StatusPill(
                    label = statusLabel,
                    accentColor = accentColor,
                    compact = true,
                )
            }
        }
    } else {
        Column(
            modifier = modifier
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
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = valueText,
                maxLines = 1,
                style = TextStyle(
                    color = accentColor,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
    }
}

@Composable
private fun WeightMetricCard(
    weightDisplay: String,
    weeklyDeltaDisplay: String,
    compact: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    Column(
        modifier = modifier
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
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
        }
        Text(
            text = weightDisplay,
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = if (compact) 13.sp else 16.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = weeklyDeltaDisplay,
            maxLines = 1,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = if (compact) 10.sp else 11.sp,
            ),
        )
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
            .background(GlanceTheme.colors.background)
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
