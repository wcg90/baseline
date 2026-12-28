package com.baseline.app.data.bridge

import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.ExternalSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration

class ExternalBridgeFreshnessTest {

    private val nowMs = 1_800_000_000_000L

    private fun hoursAgo(hours: Long, extraMinutes: Long = 0L): Long =
        nowMs - Duration.ofHours(hours).plusMinutes(extraMinutes).toMillis()

    @Test
    fun evaluate_unlinkedReturnsNotLinked() {
        val prefs = BaselinePreferences()
        val valence = ExternalBridgeFreshness.evaluate(prefs, ExternalSource.VALENCE, nowMs)
        val regimen = ExternalBridgeFreshness.evaluate(prefs, ExternalSource.REGIMEN, nowMs)

        assertEquals(ExternalBridgeStatus.NOT_LINKED, valence.status)
        assertEquals(ExternalBridgeStatus.NOT_LINKED, regimen.status)
        assertFalse(valence.needsAttention)
        assertNull(valence.staleDays)
    }

    @Test
    fun evaluate_freshUnder48hReturnsOk() {
        for (exportMs in listOf(nowMs, hoursAgo(24), hoursAgo(47, extraMinutes = 59))) {
            val prefs = BaselinePreferences(
                valenceBackupUri = "content://valence",
                valenceLastImportedExportMs = exportMs,
                valencePermissionLost = false,
            )
            val health = ExternalBridgeFreshness.evaluate(prefs, ExternalSource.VALENCE, nowMs)
            assertEquals(ExternalBridgeStatus.OK, health.status)
            assertFalse(health.needsAttention)
            assertNull(health.staleDays)
        }
    }

    @Test
    fun evaluate_atAndAbove48hReturnsStaleWithDayCount() {
        val at48h = BaselinePreferences(
            valenceBackupUri = "content://valence",
            valenceLastImportedExportMs = hoursAgo(48),
        )
        val h48 = ExternalBridgeFreshness.evaluate(at48h, ExternalSource.VALENCE, nowMs)
        assertEquals(ExternalBridgeStatus.STALE, h48.status)
        assertEquals(2L, h48.staleDays)
        assertTrue(h48.needsAttention)
        assertEquals("Valence backup is 2 days old", ExternalBridgeFreshness.summaryLabel(h48))

        val at75h = BaselinePreferences(
            regimenBackupUri = "content://regimen",
            regimenLastImportedExportMs = hoursAgo(75),
        )
        val h75 = ExternalBridgeFreshness.evaluate(at75h, ExternalSource.REGIMEN, nowMs)
        assertEquals(ExternalBridgeStatus.STALE, h75.status)
        assertEquals(3L, h75.staleDays)
        assertTrue(h75.needsAttention)
        assertEquals("Regimen backup is 3 days old", ExternalBridgeFreshness.summaryLabel(h75))
    }

    @Test
    fun evaluate_permissionLostTakesPrecedenceEvenWhenFresh() {
        val prefs = BaselinePreferences(
            valenceBackupUri = "content://valence",
            valenceLastImportedExportMs = hoursAgo(1),
            valencePermissionLost = true,
        )
        val health = ExternalBridgeFreshness.evaluate(prefs, ExternalSource.VALENCE, nowMs)
        assertEquals(ExternalBridgeStatus.ACCESS_LOST, health.status)
        assertTrue(health.needsAttention)
        assertEquals("Valence file access lost", ExternalBridgeFreshness.summaryLabel(health))
    }

    @Test
    fun evaluate_linkedWithNullOrZeroTimestampReturnsOkWhenNoPermissionError() {
        for (ts in listOf(null, 0L, -1L)) {
            val prefs = BaselinePreferences(
                regimenBackupUri = "content://regimen",
                regimenLastImportedExportMs = ts,
                regimenPermissionLost = false,
            )
            val health = ExternalBridgeFreshness.evaluate(prefs, ExternalSource.REGIMEN, nowMs)
            assertEquals(ExternalBridgeStatus.OK, health.status)
            assertFalse(health.needsAttention)
            assertNull(health.staleDays)
        }
    }

    @Test
    fun evaluateAlerts_returnsOnlySourcesNeedingAttention() {
        val prefs = BaselinePreferences(
            valenceBackupUri = "content://valence",
            valenceLastImportedExportMs = hoursAgo(12),
            valencePermissionLost = false,
            regimenBackupUri = "content://regimen",
            regimenLastImportedExportMs = hoursAgo(50),
            regimenPermissionLost = false,
        )
        val alerts = ExternalBridgeFreshness.evaluateAlerts(prefs, nowMs)
        assertEquals(1, alerts.size)
        assertEquals(ExternalSource.REGIMEN, alerts.single().source)
        assertEquals(ExternalBridgeStatus.STALE, alerts.single().status)
    }
}
