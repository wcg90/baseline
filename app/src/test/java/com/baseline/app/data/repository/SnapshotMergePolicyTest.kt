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

    @Test
    fun truncatedRespRateRead_preservesUnseenDatesAndMergesReadDates() {
        val unseenDateExisting = DailyMetricSnapshot(
            dateIso = "2026-12-25",
            respiratoryRateBpm = 14.3,
        )
        val mergedUnseen = SnapshotMergePolicy.mergeForSyncedWindow(
            existing = unseenDateExisting,
            incoming = DailyMetricSnapshot(dateIso = "2026-12-25", respiratoryRateBpm = null),
            syncedPermissions = emptySet(), // PERM_RESP_RATE omitted because pagination truncated
            dateIso = "2026-12-25",
            nowEpochMs = 2000L,
        )
        assertNotNull(mergedUnseen)
        assertEquals(14.3, mergedUnseen!!.respiratoryRateBpm!!, 0.001)

        val readDateExisting = DailyMetricSnapshot(
            dateIso = "2026-12-26",
            respiratoryRateBpm = 14.0,
        )
        val mergedRead = SnapshotMergePolicy.mergeForSyncedWindow(
            existing = readDateExisting,
            incoming = DailyMetricSnapshot(dateIso = "2026-12-26", respiratoryRateBpm = 15.1),
            syncedPermissions = emptySet(),
            dateIso = "2026-12-26",
            nowEpochMs = 2000L,
        )
        assertNotNull(mergedRead)
        assertEquals(15.1, mergedRead!!.respiratoryRateBpm!!, 0.001)
    }

    @Test
    fun movementRhythmFieldsFollowStepsAndExerciseSyncOwnership() {
        val existing = DailyMetricSnapshot(
            dateIso = "2026-12-27",
            steps = 7000L,
            activeHours = 8,
            longestSedentaryMinutes = 120,
            hourlyStepsCsv = "0,0,0,0,0,0,0,0,300,300,0,0,0,0,0,0,0,0,0,0,0,0,0,0",
            hourlyWorkoutMask = 1 shl 18,
        )
        // Neither steps nor exercise synced -> all rhythm fields preserved
        val preserved = SnapshotMergePolicy.mergeForSyncedWindow(
            existing = existing,
            incoming = DailyMetricSnapshot(dateIso = "2026-12-27"),
            syncedPermissions = emptySet(),
            dateIso = "2026-12-27",
            nowEpochMs = 5000L,
        )!!
        assertEquals(8, preserved.activeHours)
        assertEquals(120, preserved.longestSedentaryMinutes)
        assertEquals(1 shl 18, preserved.hourlyWorkoutMask)

        // Steps synced with nulls -> step-owned rhythm fields cleared
        val cleared = SnapshotMergePolicy.mergeForSyncedWindow(
            existing = existing,
            incoming = DailyMetricSnapshot(dateIso = "2026-12-27"),
            syncedPermissions = setOf(HealthConnectManager.PERM_STEPS),
            dateIso = "2026-12-27",
            nowEpochMs = 5000L,
        )
        assertNull(cleared)
    }
}
