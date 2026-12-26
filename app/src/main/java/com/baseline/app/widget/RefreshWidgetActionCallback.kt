package com.baseline.app.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import com.baseline.app.BaselineApplication

class RefreshWidgetActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val app = context.applicationContext as? BaselineApplication
        if (app != null) {
            runCatching {
                val status = app.container.healthConnectManager.getStatus()
                if (status.anyGranted) {
                    app.container.baselineRepository.syncInitialOrIncremental(forceFullBackfill = false)
                }
            }
        }
        runCatching { BaselineWidgetUpdater.refreshAll(context) }
    }
}
