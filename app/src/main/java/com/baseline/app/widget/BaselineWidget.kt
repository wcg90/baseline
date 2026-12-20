package com.baseline.app.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.baseline.app.MainActivity
import com.baseline.app.ui.theme.DarkColorScheme
import com.baseline.app.ui.theme.LightColorScheme
import com.baseline.app.ui.theme.RecoveryLow
import com.baseline.app.ui.theme.RecoveryModerate
import com.baseline.app.ui.theme.RecoveryOptimal

class BaselineWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        runCatching { BaselineWidgetUpdater.syncWidgetState(context, id) }
        provideContent {
            BaselineGlanceTheme {
                val prefs = currentState<Preferences>()
                BaselineWidgetContent(
                    dateLabel = prefs[BaselineWidgetState.KEY_DATE_LABEL] ?: "Today",
                    hasRecovery = prefs[BaselineWidgetState.KEY_HAS_RECOVERY] ?: false,
                    recoveryPct = prefs[BaselineWidgetState.KEY_RECOVERY_PCT] ?: 0,
                    weightDisplay = prefs[BaselineWidgetState.KEY_WEIGHT_DISPLAY] ?: "—",
                    weeklyDeltaDisplay = prefs[BaselineWidgetState.KEY_WEEKLY_DELTA_DISPLAY] ?: "—",
                )
            }
        }
    }
}

@Composable
private fun BaselineGlanceTheme(content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        GlanceTheme(content = content)
    } else {
        GlanceTheme(
            colors = ColorProviders(
                light = LightColorScheme,
                dark = DarkColorScheme,
            ),
            content = content,
        )
    }
}

@Composable
private fun BaselineWidgetContent(
    dateLabel: String,
    hasRecovery: Boolean,
    recoveryPct: Int,
    weightDisplay: String,
    weeklyDeltaDisplay: String,
) {
    val bucket = BaselineWidgetState.recoveryBucket(hasRecovery, recoveryPct)
    val accentColor = when (bucket) {
        WidgetRecoveryBucket.OPTIMAL -> ColorProvider(RecoveryOptimal)
        WidgetRecoveryBucket.MODERATE -> ColorProvider(RecoveryModerate)
        WidgetRecoveryBucket.LOW -> ColorProvider(RecoveryLow)
        WidgetRecoveryBucket.UNKNOWN -> GlanceTheme.colors.onSurfaceVariant
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(GlanceTheme.colors.surface)
            .clickable(actionStartActivity<MainActivity>())
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "BASELINE",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
            Spacer(modifier = GlanceModifier.defaultWeight())
            Text(
                text = dateLabel,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 10.sp,
                ),
            )
        }

        Spacer(modifier = GlanceModifier.height(6.dp))

        Text(
            text = if (hasRecovery) "$recoveryPct%" else "—",
            maxLines = 1,
            style = TextStyle(
                color = accentColor,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = BaselineWidgetState.recoveryStatusLabel(bucket),
            maxLines = 1,
            style = TextStyle(
                color = accentColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
        )

        Spacer(modifier = GlanceModifier.defaultWeight())

        Column(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = weightDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = weeklyDeltaDisplay,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                ),
            )
        }
    }
}
