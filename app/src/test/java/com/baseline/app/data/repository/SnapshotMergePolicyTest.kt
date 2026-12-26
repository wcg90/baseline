package com.baseline.app.data.repository

import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.domain.model.DailyMetricSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotMergePolicyTest {

    @Test
    fun grantedPermissionOverwritesStaleValueWithNull() {
        val existing = DailyMetricSnapshot(
            dateIso = "2026-12-20",
            hrvRmssdMs = 62.0,
            weightKg = 80.0,
            spo2Pct = 97.5,
        )
        val incoming = DailyMetricSnapshot(
            dateIso = "2026-12-20",
            hrvRmssdMs = null,
            weightKg = 79.5,
        )
        val merged = SnapshotMergePolicy.mergeForSyncedWindow(
            existing = existing,
            incoming = incoming,
            syncedPermissions = setOf(HealthConnectManager.PERM_HRV, HealthConnectManager.PERM_WEIGHT),
            dateIso = "2026-12-20",
            nowEpochMs = 1234L,
        )
        assertNotNull(merged)
        assertNull(merged!!.hrvRmssdMs) // cleared because PERM_HRV was synced
        assertEquals(79.5, merged.weightKg!!, 0.001)
        assertEquals(97.5, merged.spo2Pct!!, 0.001) // preserved because PERM_SPO2 was NOT synced
    }

    @Test
    fun returnsNullWhenAllSyncedFieldsBecomeEmpty() {
        val existing = DailyMetricSnapshot(
            dateIso = "2026-12-20",
            steps = 8000L,
        )
        val merged = SnapshotMergePolicy.mergeForSyncedWindow(
            existing = existing,
            incoming = null,
            syncedPermissions = setOf(HealthConnectManager.PERM_STEPS),
            dateIso = "2026-12-20",
            nowEpochMs = 1234L,
        )
        assertNull(merged)
    }
}
