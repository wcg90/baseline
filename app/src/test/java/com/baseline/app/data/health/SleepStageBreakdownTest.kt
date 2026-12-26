package com.baseline.app.data.health

import androidx.health.connect.client.records.SleepSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class SleepStageBreakdownTest {

    @Test
    fun computesStageTotalsAndEfficiency() {
        val t0 = Instant.parse("2026-12-20T03:00:00Z")
        val session = SleepSessionSpan(
            startTime = t0,
            endTime = t0.plusSeconds(8 * 3600L),
            stages = listOf(
                SleepStageSpan(t0, t0.plusSeconds(120 * 60L), SleepSessionRecord.STAGE_TYPE_DEEP),
                SleepStageSpan(t0.plusSeconds(120 * 60L), t0.plusSeconds(210 * 60L), SleepSessionRecord.STAGE_TYPE_REM),
                SleepStageSpan(t0.plusSeconds(210 * 60L), t0.plusSeconds(420 * 60L), SleepSessionRecord.STAGE_TYPE_LIGHT),
                SleepStageSpan(t0.plusSeconds(420 * 60L), t0.plusSeconds(450 * 60L), SleepSessionRecord.STAGE_TYPE_AWAKE),
            ),
        )
        val brk = SleepAggregationHelper.computeStageBreakdown(listOf(session), 420)
        assertNotNull(brk)
        assertEquals(120, brk!!.deepMinutes)
        assertEquals(90, brk.remMinutes)
        assertEquals(210, brk.lightMinutes)
        assertEquals(30, brk.awakeMinutes)
        assertEquals(420.0 / 450.0 * 100.0, brk.efficiencyPct!!, 0.01)
    }

    @Test
    fun fallsBackToSpanEfficiencyWhenNoStagesPresent() {
        val t0 = Instant.parse("2026-12-20T03:00:00Z")
        val session = SleepSessionSpan(
            startTime = t0,
            endTime = t0.plusSeconds(480 * 60L),
            stages = emptyList(),
        )
        val brk = SleepAggregationHelper.computeStageBreakdown(listOf(session), 432)
        assertNotNull(brk)
        assertEquals(0, brk!!.deepMinutes)
        assertEquals(90.0, brk.efficiencyPct!!, 0.01)
    }

    @Test
    fun returnsNullWhenEmptySessions() {
        assertNull(SleepAggregationHelper.computeStageBreakdown(emptyList(), null))
    }
}
