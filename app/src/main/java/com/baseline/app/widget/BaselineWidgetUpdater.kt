package com.baseline.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.baseline.app.BaselineApplication
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

object BaselineWidgetUpdater {
    private val dateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)

    private data class WidgetSnapshot(
        val dateLabel: String,
        val hasRecovery: Boolean,
        val recoveryPct: Int,
        val weightDisplay: String,
        val weeklyDeltaDisplay: String,
        val sleepDisplay: String,
        val strainDisplay: String,
        val strainTargetDisplay: String,
        val stepsDisplay: String,
    )

    private suspend fun buildSnapshot(context: Context): WidgetSnapshot {
        val app = context.applicationContext as? BaselineApplication
            ?: return WidgetSnapshot("Today", false, 0, "—", "No data", "—", "—", "", "—")
        val prefs = app.container.preferencesRepository.preferencesFlow.first()
        val logicalToday = LogicalClock.logicalDate(
            LocalDateTime.now(ZoneId.systemDefault()),
            prefs.dayCutoffHour,
        )
        val sorted = app.container.baselineRepository.getAllDays().sortedBy { it.date }
        val todayMetric = sorted.lastOrNull { it.date == logicalToday } ?: sorted.lastOrNull()
        val referenceDate = todayMetric?.date ?: logicalToday
        val weightSummary = WeightEwmaCalculator.summarize(sorted, referenceDate)

        val recovery = todayMetric?.recoveryScore?.roundToInt()
        val weightDisplay = weightSummary.latestEwmaKg?.let {
            UnitConverter.formatWeight(it, prefs.weightUnit)
        } ?: "—"
        val deltaDisplay = weightSummary.weeklyRateKg?.let {
            UnitConverter.formatWeeklyWeightRate(it, prefs.weightUnit)
        } ?: "EWMA trend"
        val sleepDisplay = todayMetric?.sleepMinutes?.takeIf { it > 0 }?.let {
            UnitConverter.formatDurationMinutes(it)
        } ?: "—"
        val strainDisplay = todayMetric?.strainScore?.roundToInt()?.toString() ?: "—"
        val strainTarget = ScoringEngine.computeStrainTarget(todayMetric?.recoveryScore)
        val strainTargetDisplay = strainTarget?.let { "Target ${it.min}–${it.max}" }.orEmpty()
        val stepsDisplay = todayMetric?.steps?.let { UnitConverter.formatNumber(it) } ?: "—"

        return WidgetSnapshot(
            dateLabel = referenceDate.format(dateFormatter),
            hasRecovery = recovery != null,
            recoveryPct = recovery ?: 0,
            weightDisplay = weightDisplay,
            weeklyDeltaDisplay = deltaDisplay,
            sleepDisplay = sleepDisplay,
            strainDisplay = strainDisplay,
            strainTargetDisplay = strainTargetDisplay,
            stepsDisplay = stepsDisplay,
        )
    }

    private fun applySnapshot(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        snapshot: WidgetSnapshot,
    ) {
        prefs[BaselineWidgetState.KEY_DATE_LABEL] = snapshot.dateLabel
        prefs[BaselineWidgetState.KEY_HAS_RECOVERY] = snapshot.hasRecovery
        prefs[BaselineWidgetState.KEY_RECOVERY_PCT] = snapshot.recoveryPct
        prefs[BaselineWidgetState.KEY_WEIGHT_DISPLAY] = snapshot.weightDisplay
        prefs[BaselineWidgetState.KEY_WEEKLY_DELTA_DISPLAY] = snapshot.weeklyDeltaDisplay
        prefs[BaselineWidgetState.KEY_SLEEP_DISPLAY] = snapshot.sleepDisplay
        prefs[BaselineWidgetState.KEY_STRAIN_DISPLAY] = snapshot.strainDisplay
        prefs[BaselineWidgetState.KEY_STRAIN_TARGET_DISPLAY] = snapshot.strainTargetDisplay
        prefs[BaselineWidgetState.KEY_STEPS_DISPLAY] = snapshot.stepsDisplay
    }

    suspend fun syncWidgetState(context: Context, glanceId: GlanceId) {
        val snapshot = buildSnapshot(context)
        updateAppWidgetState(context.applicationContext, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply { applySnapshot(this, snapshot) }
        }
    }

    suspend fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        val snapshot = buildSnapshot(appContext)
        val manager = GlanceAppWidgetManager(appContext)
        val ids = manager.getGlanceIds(BaselineWidget::class.java)
        ids.forEach { glanceId ->
            updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                prefs.toMutablePreferences().apply { applySnapshot(this, snapshot) }
            }
        }
        BaselineWidget().updateAll(appContext)
    }
}
