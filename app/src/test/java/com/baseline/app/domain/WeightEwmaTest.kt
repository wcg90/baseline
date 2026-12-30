package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WeightEwmaTest {

    @Test
    fun computeEwmaSeries_seedsAndAppliesAlpha015() {
        val base = LocalDate.of(2026, 10, 1)
        val input = listOf(
            base to 80.0,
            base.plusDays(1) to 82.0,
            base.plusDays(2) to null,
            base.plusDays(3) to 80.0,
        )
        val ewma = WeightEwmaCalculator.computeEwmaSeries(input)
        assertEquals(80.0, ewma[base]!!, 1e-9)
        val day1Expected = 0.15 * 82.0 + 0.85 * 80.0 // 80.3
        assertEquals(day1Expected, ewma[base.plusDays(1)]!!, 1e-9)
        // Missing day carries forward
        assertEquals(day1Expected, ewma[base.plusDays(2)]!!, 1e-9)
        val day3Expected = 0.15 * 80.0 + 0.85 * day1Expected
        assertEquals(day3Expected, ewma[base.plusDays(3)]!!, 1e-9)
    }

    @Test
    fun computeEwmaSeries_skipsLeadingNulls() {
        val base = LocalDate.of(2026, 10, 1)
        val input = listOf(
            base to null,
            base.plusDays(1) to null,
            base.plusDays(2) to 75.5,
        )
        val ewma = WeightEwmaCalculator.computeEwmaSeries(input)
        assertNull(ewma[base])
        assertNull(ewma[base.plusDays(1)])
        assertEquals(75.5, ewma[base.plusDays(2)]!!, 1e-9)
    }

    @Test
    fun weeklyRate_detectsDownwardTrendInLbsPerWeek() {
        val base = LocalDate.of(2026, 10, 1)
        // Steady drop of ~0.5 kg/week over 28 days so EWMA stabilizes.
        val days = (0..27).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                weightKg = 85.0 - (i * (0.5 / 7.0)),
            )
        }
        val summary = WeightEwmaCalculator.summarize(days)
        assertNotNull(summary.weeklyRateKg)
        assertNotNull(summary.weeklyRateLbs)
        assertTrue("Expected negative weekly rate, got ${summary.weeklyRateKg}", summary.weeklyRateKg!! < -0.3)
        assertEquals(UnitConverter.kgToLbs(summary.weeklyRateKg!!), summary.weeklyRateLbs!!, 1e-6)
    }

    @Test
    fun weeklyRate_returnsNullWhenSpanUnder7Days() {
        val base = LocalDate.of(2026, 10, 1)
        val ewma = WeightEwmaCalculator.computeEwmaSeries(
            listOf(
                base to 80.0,
                base.plusDays(3) to 79.5,
                base.plusDays(5) to 79.2,
            ),
        )
        assertNull(WeightEwmaCalculator.computeWeeklyRateKg(ewma, base.plusDays(5)))
    }

    @Test
    fun computeEwmaSeries_stopsCarryForwardAndReseedsAfterLongGap() {
        val d1 = LocalDate.of(2025, 12, 29)
        val dGapWithin = d1.plusDays(30)
        val dGapBeyond = d1.plusDays(31)
        val dNov2 = LocalDate.of(2026, 11, 2)
        val dDec22 = LocalDate.of(2026, 12, 22)
        val dDec23 = LocalDate.of(2026, 12, 23)
        val dDec24 = LocalDate.of(2026, 12, 24)

        val ewma = WeightEwmaCalculator.computeEwmaSeries(
            listOf(
                d1 to 108.7,
                dGapWithin to null,
                dGapBeyond to null,
                dNov2 to 106.4,
                dDec22 to null,
                dDec23 to 102.134,
                dDec24 to 101.281,
            ),
        )

        assertEquals(108.7, ewma[d1]!!, 1e-9)
        assertEquals(108.7, ewma[dGapWithin]!!, 1e-9)
        assertNull(ewma[dGapBeyond])
        assertEquals(106.4, ewma[dNov2]!!, 1e-9)
        assertNull(ewma[dDec22])
        assertEquals(102.134, ewma[dDec23]!!, 1e-9)
        val expectedDec24 = 0.15 * 101.281 + 0.85 * 102.134
        assertEquals(expectedDec24, ewma[dDec24]!!, 1e-9)
    }

    @Test
    fun summarize_returnsNullEwmaAndRateWhenLatestWeighInIsStale() {
        val lastWeighIn = LocalDate.of(2026, 11, 1)
        val refDate = lastWeighIn.plusDays(WeightEwmaCalculator.MAX_GAP_DAYS + 1)
        val days = listOf(
            DailyMetricSnapshot(dateIso = lastWeighIn.minusDays(10).toString(), weightKg = 100.0),
            DailyMetricSnapshot(dateIso = lastWeighIn.toString(), weightKg = 98.0),
            DailyMetricSnapshot(dateIso = refDate.toString(), weightKg = null),
        )
        val summary = WeightEwmaCalculator.summarize(days, refDate)
        assertEquals(98.0, summary.latestRawKg!!, 1e-9)
        assertNull(summary.latestEwmaKg)
        assertNull(summary.weeklyRateKg)
        assertNull(summary.weeklyRateLbs)
    }

    @Test
    fun summarize_doesNotComputeWeeklyRateAcrossReseedBoundary() {
        val priorWeighIn = LocalDate.of(2026, 11, 1)
        // Carry-forward from priorWeighIn stays active until Nov 31 (Dec 1).
        // Dec 2 is 31 days after Nov 1 -> re-seed inside the 14-day window ending Dec 5.
        val reseedDate = priorWeighIn.plusDays(WeightEwmaCalculator.MAX_GAP_DAYS + 1)
        val refDate = reseedDate.plusDays(3)
        val days = listOf(
            DailyMetricSnapshot(dateIso = priorWeighIn.toString(), weightKg = 106.4),
            DailyMetricSnapshot(dateIso = reseedDate.minusDays(1).toString(), weightKg = null),
            DailyMetricSnapshot(dateIso = reseedDate.toString(), weightKg = 102.1),
            DailyMetricSnapshot(dateIso = refDate.toString(), weightKg = 101.5),
        )
        val summary = WeightEwmaCalculator.summarize(days, refDate)
        assertEquals(101.5, summary.latestRawKg!!, 1e-9)
        assertEquals(0.15 * 101.5 + 0.85 * 102.1, summary.latestEwmaKg!!, 1e-9)
        assertNull(summary.weeklyRateKg)
    }
}
