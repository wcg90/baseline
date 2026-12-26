package com.baseline.app.widget

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.baseline.app.BaselineApplication
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.ZoneId

object BaselineWidgetUpdater {

    private suspend fun buildSnapshot(context: Context): BaselineWidgetSnapshot {
        val app = context.applicationContext as? BaselineApplication
            ?: return BaselineWidgetSnapshot()
        val prefs = app.container.preferencesRepository.preferencesFlow.first()
        val allDays = app.container.baselineRepository.getAllDays()
        val zoneId = ZoneId.systemDefault()
        return BaselineWidgetSnapshotBuilder.build(
            allDays = allDays,
            prefs = prefs,
            now = LocalDateTime.now(zoneId),
            zoneId = zoneId,
        )
    }

    private fun applySnapshot(
        prefs: MutablePreferences,
        snapshot: BaselineWidgetSnapshot,
    ) {
        prefs[BaselineWidgetState.KEY_SNAPSHOT_JSON] = BaselineWidgetState.encodeSnapshot(snapshot)
        // Mirror core legacy keys so older/cached layouts remain consistent during upgrades.
        prefs[BaselineWidgetState.KEY_DATE_LABEL] = snapshot.shortDateLabel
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
