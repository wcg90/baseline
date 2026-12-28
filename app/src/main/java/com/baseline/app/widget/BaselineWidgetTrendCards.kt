package com.baseline.app.widget

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baseline.app.MainActivity
import com.baseline.app.ui.navigation.AppDestination
import com.baseline.app.ui.theme.StrainBlue
import java.util.Locale

private data class TrendBarColumn(
    val valueLabel: String,
    val valueColor: ColorProvider,
    val barHeight: Dp,
    val barColor: ColorProvider,
    val subLabel: String? = null,
    val dayLabel: String,
    val isToday: Boolean,
)

@Composable
internal fun trendsIntentAction() = actionStartActivity(
    Intent(LocalContext.current, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(MainActivity.EXTRA_START_TAB, AppDestination.Trends.route)
    },
)

@Composable
internal fun SevenDayRecoveryCard(
    snapshot: BaselineWidgetSnapshot,
    trendsActionProvider: @Composable () -> Action = { trendsIntentAction() },
) {
    val openTrends = trendsActionProvider()
    val columns = snapshot.sevenDayTrend.takeLast(7).map { day ->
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
        TrendBarColumn(
            valueLabel = rec?.let { "$it" } ?: "—",
            valueColor = if (day.isToday) barColor else GlanceTheme.colors.onSurfaceVariant,
            barHeight = barHeight,
            barColor = barColor,
            subLabel = sleepLabel,
            dayLabel = day.dayLabel,
            isToday = day.isToday,
        )
    }

    SevenDayBarChartCard(
        title = "7-DAY RECOVERY & SLEEP",
        summaryText = "Avg ${snapshot.avg7dRecoveryDisplay}",
        emptyText = "Build 7 days of data to unlock trends",
        columns = columns,
        openTrends = openTrends,
    )
}

@Composable
internal fun SevenDayActivityCard(
    snapshot: BaselineWidgetSnapshot,
    trendsActionProvider: @Composable () -> Action = { trendsIntentAction() },
) {
    val openTrends = trendsActionProvider()
    val strainColor = ColorProvider(StrainBlue)
    val days = snapshot.sevenDayTrend.takeLast(7)
    val maxSteps = days.mapNotNull { it.steps }.maxOrNull()?.coerceAtLeast(8_000L) ?: 8_000L
    val columns = days.map { day ->
        val steps = day.steps
        val frac = if (steps != null && maxSteps > 0L) {
            (steps.toFloat() / maxSteps.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val barHeight = if (steps != null) (4f + frac * 30f).dp else 4.dp
        val barColor = if (steps != null) strainColor else GlanceTheme.colors.widgetBackground
        TrendBarColumn(
            valueLabel = steps?.let { formatStepsShort(it) } ?: "—",
            valueColor = if (day.isToday) strainColor else GlanceTheme.colors.onSurfaceVariant,
            barHeight = barHeight,
            barColor = barColor,
            subLabel = null,
            dayLabel = day.dayLabel,
            isToday = day.isToday,
        )
    }

    SevenDayBarChartCard(
        title = "7-DAY ACTIVITY",
        summaryText = "Avg ${snapshot.avg7dStepsDisplay} · ${snapshot.workouts7dSummary}",
        emptyText = "No activity history yet",
        columns = columns,
        openTrends = openTrends,
    )
}

@Composable
private fun SevenDayBarChartCard(
    title: String,
    summaryText: String,
    emptyText: String,
    columns: List<TrendBarColumn>,
    openTrends: Action,
) {
    // Keep clickable before padding so the entire rounded card is tappable.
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
                text = title,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = summaryText,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        if (columns.isEmpty()) {
            Text(
                text = emptyText,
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
                columns.forEach { col ->
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        horizontalAlignment = Alignment.Horizontal.CenterHorizontally,
                        verticalAlignment = Alignment.Vertical.Bottom,
                    ) {
                        Text(
                            text = col.valueLabel,
                            maxLines = 1,
                            style = TextStyle(
                                color = col.valueColor,
                                fontSize = 8.sp,
                                fontWeight = if (col.isToday) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                            ),
                        )
                        Box(
                            modifier = GlanceModifier
                                .width(18.dp)
                                .height(col.barHeight)
                                .cornerRadius(4.dp)
                                .background(col.barColor),
                        ) {}
                        if (col.subLabel != null) {
                            Text(
                                text = col.subLabel,
                                maxLines = 1,
                                modifier = GlanceModifier.padding(top = 2.dp),
                                style = TextStyle(
                                    color = GlanceTheme.colors.onSurfaceVariant,
                                    fontSize = 7.sp,
                                    textAlign = TextAlign.Center,
                                ),
                            )
                        }
                        Text(
                            text = col.dayLabel,
                            maxLines = 1,
                            modifier = if (col.subLabel == null) GlanceModifier.padding(top = 2.dp) else GlanceModifier,
                            style = TextStyle(
                                color = if (col.isToday) {
                                    GlanceTheme.colors.onSurface
                                } else {
                                    GlanceTheme.colors.onSurfaceVariant
                                },
                                fontSize = 9.sp,
                                fontWeight = if (col.isToday) FontWeight.Bold else FontWeight.Medium,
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
