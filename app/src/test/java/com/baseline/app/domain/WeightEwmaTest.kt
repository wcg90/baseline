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
}
