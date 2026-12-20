package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.scoring.SleepDebtCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SleepDebtTest {

    private val zone = ZoneId.of("America/New_York")

    private fun epoch(date: LocalDate, hour: Int, minute: Int): Long {
        return date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
    }

    @Test
    fun sleepDebt_sumsShortfallsOver7Days() {
        val base = LocalDate.of(2026, 10, 1)
        // Target 450m (7h30m); 7 days of 420m (7h) => 210m (3h30m) debt
        val days = (0 until 7).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                sleepMinutes = 420,
            )
        }
        val summary = SleepDebtCalculator.compute(days, targetMinutes = 450, zoneId = zone)
        assertEquals(210, summary.debtMinutes7d)
        assertEquals(420, summary.avgSleepMinutes7d)
        assertEquals(7, summary.validDaysCount)
    }

    @Test
    fun sleepDebt_reportsSurplusAsNegativeDebt() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0 until 7).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                sleepMinutes = 480,
            )
        }
        val summary = SleepDebtCalculator.compute(days, targetMinutes = 450, zoneId = zone)
        assertEquals(-210, summary.debtMinutes7d)
    }

    @Test
    fun bedtimeConsistency_handlesMidnightWraparoundCorrectly() {
        val base = LocalDate.of(2026, 10, 1)
        // Alternate 23:30 and 00:15 — true spread is 45m (~22.5m SD), NOT 12 hours!
        val days = (0 until 6).map { i ->
            val d = base.plusDays(i.toLong())
            val start = if (i % 2 == 0) epoch(d.minusDays(1), 23, 30) else epoch(d, 0, 15)
            val end = epoch(d, 7, 15)
            DailyMetricSnapshot(
                dateIso = d.toString(),
                sleepMinutes = if (i % 2 == 0) 465 else 420,
                sleepStartEpochMs = start,
                sleepEndEpochMs = end,
            )
        }
        val summary = SleepDebtCalculator.compute(days, targetMinutes = 450, zoneId = zone)
        assertNotNull(summary.bedtimeStdDevMinutes)
        assertTrue(
            "Expected bedtime SD < 35m across midnight wraparound, got ${summary.bedtimeStdDevMinutes}",
            summary.bedtimeStdDevMinutes!! < 35.0,
        )
        assertEquals(0.0, summary.wakeTimeStdDevMinutes!!, 1.0)
        assertTrue("Expected high consistency score > 80, got ${summary.consistencyScore}", summary.consistencyScore!! > 80)
    }
}
