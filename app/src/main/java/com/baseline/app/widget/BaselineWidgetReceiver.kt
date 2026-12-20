package com.baseline.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BaselineWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BaselineWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        hydrateAsync(context)
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        hydrateAsync(context)
    }

    private fun hydrateAsync(context: Context) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                BaselineWidgetUpdater.refreshAll(appContext)
            } catch (_: Throwable) {
                // Swallow to keep widget updates resilient.
            } finally {
                pendingResult.finish()
            }
        }
    }
}
