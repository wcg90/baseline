package com.baseline.app.domain

import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.scoring.BpSummaryCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BpSummaryCalculatorTest {

    @Test
    fun classifyAhaZone_handlesAllFourBoundaries() {
        assertEquals(AhaBloodPressureZone.NORMAL, BpSummaryCalculator.classifyAhaZone(119.0, 79.0))
        assertEquals(AhaBloodPressureZone.ELEVATED, BpSummaryCalculator.classifyAhaZone(120.0, 79.0))
        assertEquals(AhaBloodPressureZone.ELEVATED, BpSummaryCalculator.classifyAhaZone(129.0, 79.0))
        assertEquals(AhaBloodPressureZone.STAGE_1, BpSummaryCalculator.classifyAhaZone(130.0, 75.0))
        assertEquals(AhaBloodPressureZone.STAGE_1, BpSummaryCalculator.classifyAhaZone(118.0, 80.0))
        assertEquals(AhaBloodPressureZone.STAGE_1, BpSummaryCalculator.classifyAhaZone(139.0, 89.0))
        assertEquals(AhaBloodPressureZone.STAGE_2, BpSummaryCalculator.classifyAhaZone(140.0, 80.0))
        assertEquals(AhaBloodPressureZone.STAGE_2, BpSummaryCalculator.classifyAhaZone(125.0, 90.0))
        assertEquals(AhaBloodPressureZone.STAGE_2, BpSummaryCalculator.classifyAhaZone(182.0, 121.0))
    }

    @Test
    fun summarize_computesWeighted7dAnd30dAverages() {
        val ref = LocalDate.of(2026, 12, 20)
        val days = listOf(
            // Within 30d only (20 days ago): 118/76 x 2 readings
            DailyMetricSnapshot(
                dateIso = ref.minusDays(20).toString(),
                bpSystolicAvg = 118.0,
                bpDiastolicAvg = 76.0,
                bpReadingCount = 2,
            ),
            // Within both 7d and 30d (2 days ago): 134/84 x 2 readings
            DailyMetricSnapshot(
                dateIso = ref.minusDays(2).toString(),
                bpSystolicAvg = 134.0,
                bpDiastolicAvg = 84.0,
                bpReadingCount = 2,
            ),
            // Outside 30d (35 days ago): must be excluded
            DailyMetricSnapshot(
                dateIso = ref.minusDays(35).toString(),
                bpSystolicAvg = 160.0,
                bpDiastolicAvg = 100.0,
                bpReadingCount = 5,
            ),
        )

        val summary = BpSummaryCalculator.summarize(days, ref)
        assertEquals(2, summary.window7d.readingCount)
        assertEquals(134.0, summary.window7d.avgSystolic!!, 0.01)
        assertEquals(84.0, summary.window7d.avgDiastolic!!, 0.01)
        assertEquals(AhaBloodPressureZone.STAGE_1, summary.window7d.zone)

        assertEquals(4, summary.window30d.readingCount)
        assertEquals(126.0, summary.window30d.avgSystolic!!, 0.01)
        assertEquals(80.0, summary.window30d.avgDiastolic!!, 0.01)
        assertEquals(AhaBloodPressureZone.STAGE_1, summary.window30d.zone)
    }

    @Test
    fun summarize_handlesEmptyWindowsGracefully() {
        val summary = BpSummaryCalculator.summarize(emptyList(), LocalDate.of(2026, 12, 20))
        assertEquals(0, summary.window7d.readingCount)
        assertNull(summary.window7d.avgSystolic)
        assertNull(summary.window7d.zone)
        assertEquals(0, summary.window30d.readingCount)
        assertNull(summary.window30d.avgDiastolic)
        assertNull(summary.window30d.zone)
    }
}
