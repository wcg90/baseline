package com.baseline.app.data.bridge

import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.ExternalSource
import java.time.Duration
import java.time.Instant

enum class ExternalBridgeStatus {
    NOT_LINKED,
    OK,
    STALE,
    ACCESS_LOST,
}

data class ExternalBridgeHealth(
    val source: ExternalSource,
    val status: ExternalBridgeStatus,
    val staleDays: Long? = null,
    val lastExportMs: Long? = null,
) {
    val needsAttention: Boolean
        get() = status == ExternalBridgeStatus.STALE || status == ExternalBridgeStatus.ACCESS_LOST
}

object ExternalBridgeFreshness {
    const val STALE_THRESHOLD_HOURS = 48L

    fun staleDaysIfStale(
        exportMs: Long?,
        nowMs: Long,
        thresholdHours: Long = STALE_THRESHOLD_HOURS,
    ): Long? {
        if (exportMs == null || exportMs <= 0L) return null
        val ageHours = Duration.between(
            Instant.ofEpochMilli(exportMs),
            Instant.ofEpochMilli(nowMs),
        ).toHours()
        return if (ageHours >= thresholdHours) (ageHours / 24L).coerceAtLeast(2L) else null
    }

    fun evaluate(
        prefs: BaselinePreferences,
        source: ExternalSource,
        nowMs: Long = System.currentTimeMillis(),
    ): ExternalBridgeHealth {
        if (!prefs.isLinked(source)) {
            return ExternalBridgeHealth(source = source, status = ExternalBridgeStatus.NOT_LINKED)
        }
        val lastMs = prefs.lastImportedFor(source)
        val staleDays = staleDaysIfStale(lastMs, nowMs)
        return when {
            prefs.permissionLostFor(source) -> ExternalBridgeHealth(
                source = source,
                status = ExternalBridgeStatus.ACCESS_LOST,
                staleDays = staleDays,
                lastExportMs = lastMs,
            )
            staleDays != null -> ExternalBridgeHealth(
                source = source,
                status = ExternalBridgeStatus.STALE,
                staleDays = staleDays,
                lastExportMs = lastMs,
            )
            else -> ExternalBridgeHealth(
                source = source,
                status = ExternalBridgeStatus.OK,
                lastExportMs = lastMs,
            )
        }
    }

    fun evaluateAlerts(
        prefs: BaselinePreferences,
        nowMs: Long = System.currentTimeMillis(),
    ): List<ExternalBridgeHealth> {
        return ExternalSource.entries
            .map { evaluate(prefs, it, nowMs) }
            .filter { it.needsAttention }
    }

    fun summaryLabel(health: ExternalBridgeHealth): String = when (health.status) {
        ExternalBridgeStatus.ACCESS_LOST -> "${health.source.label} file access lost"
        ExternalBridgeStatus.STALE -> "${health.source.label} backup is ${health.staleDays} days old"
        else -> ""
    }
}
