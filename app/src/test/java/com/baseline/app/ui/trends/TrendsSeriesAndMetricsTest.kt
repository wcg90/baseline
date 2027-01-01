package com.baseline.app.ui.trends

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.TrendSection
import com.baseline.app.domain.model.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TrendsSeriesAndMetricsTest {

    @Test
    fun buildCalendarWindow_padsMissingDaysAndRespectsRangeCap() {
        val days = listOf(
            DailyMetricSnapshot(dateIso = "2026-10-01", steps = 4000L),
            DailyMetricSnapshot(dateIso = "2026-10-04", steps = 8000L),
            DailyMetricSnapshot(dateIso = "2026-10-06", steps = 6000L),
        )
        val paddedAll = buildCalendarWindow(days, rangeDays = 14)
        assertEquals(6, paddedAll.size)
        assertEquals("2026-10-01", paddedAll[0].dateIso)
        assertEquals(4000L, paddedAll[0].steps)
        assertEquals("2026-10-02", paddedAll[1].dateIso)
        assertNull(paddedAll[1].steps)
        assertEquals("2026-10-03", paddedAll[2].dateIso)
        assertNull(paddedAll[2].steps)
        assertEquals(8000L, paddedAll[3].steps)
        assertNull(paddedAll[4].steps)
        assertEquals(6000L, paddedAll[5].steps)

        val capped = buildCalendarWindow(days, rangeDays = 4)
        assertEquals(4, capped.size)
        assertEquals("2026-10-03", capped.first().dateIso)
        assertNull(capped.first().steps)
        assertEquals("2026-10-06", capped.last().dateIso)
    }

    @Test
    fun buildCalendarWindow_handlesEmptyInput() {
        assertEquals(emptyList<DailyMetricSnapshot>(), buildCalendarWindow(emptyList(), 14))
    }

    @Test
    fun splitNonNullRuns_breaksOnNullAndNonFiniteWhilePreservingZeroAndSingletons() {
        val runs = splitNonNullRuns(listOf(null, 0.0, 2.0, null, 5.0, Double.NaN, 1.0, 0.0))
        assertEquals(3, runs.size)
        assertEquals(listOf(SeriesPoint(1, 0.0), SeriesPoint(2, 2.0)), runs[0])
        assertEquals(listOf(SeriesPoint(4, 5.0)), runs[1])
        assertEquals(listOf(SeriesPoint(6, 1.0), SeriesPoint(7, 0.0)), runs[2])
    }

    @Test
    fun computeCompareAxisBounds_clampsNonNegativeAtZeroAndHandlesAllZeroSeries() {
        assertEquals(0.0 to 1.0, computeCompareAxisBounds(listOf(0.0, 0.0), allowNegative = false))
        assertEquals(0.0 to 2.5, computeCompareAxisBounds(listOf(0.0, 2.0), allowNegative = false))
        assertEquals(48.0 to 72.0, computeCompareAxisBounds(listOf(50.0, 70.0), allowNegative = false))
        assertEquals(-0.5 to 0.5, computeCompareAxisBounds(listOf(0.0, 0.0), allowNegative = true))
        assertEquals(-2.5 to 2.5, computeCompareAxisBounds(listOf(-2.0, 2.0), allowNegative = true))
    }

    @Test
    fun compareMetricExtract_distinguishesUntrackedAlcoholFromPostStartZero() {
        val start = LocalDate.of(2026, 10, 5)
        val pre = DailyMetricSnapshot(dateIso = "2026-10-04", steps = 5000L)
        val post = DailyMetricSnapshot(dateIso = "2026-10-05", steps = 5000L)
        val gap = DailyMetricSnapshot(dateIso = "2026-10-06")

        assertNull(
            CompareMetric.ALCOHOL.extract(pre, WeightUnit.LBS, emptyMap(), emptyMap(), start),
        )
        assertEquals(
            0.0,
            CompareMetric.ALCOHOL.extract(post, WeightUnit.LBS, emptyMap(), emptyMap(), start)!!,
            1e-6,
        )
        assertNull(
            CompareMetric.ALCOHOL.extract(gap, WeightUnit.LBS, emptyMap(), emptyMap(), start),
        )
    }

    @Test
    fun compareMetricFormatValue_includesUnitsForMacrosAndCalories() {
        assertEquals("0 kcal", CompareMetric.ACTIVE_KCAL.formatValue(0.0, WeightUnit.LBS))
        assertEquals("2100 kcal", CompareMetric.NUTRITION_KCAL.formatValue(2100.0, WeightUnit.LBS))
        assertEquals("0 g", CompareMetric.PROTEIN_G.formatValue(0.0, WeightUnit.LBS))
        assertEquals("120 mg", CompareMetric.CAFFEINE_MG.formatValue(120.0, WeightUnit.LBS))
        assertEquals("0", CompareMetric.STEPS.formatValue(0.0, WeightUnit.LBS))
        assertEquals("8 hrs", CompareMetric.ACTIVE_HOURS.formatValue(8.0, WeightUnit.LBS))
        assertEquals("2.5h", CompareMetric.LONGEST_SEDENTARY_HRS.formatValue(2.5, WeightUnit.LBS))
    }

    @Test
    fun compareMetricExtract_movementRhythmMetrics() {
        val day = DailyMetricSnapshot(
            dateIso = "2026-10-07",
            activeHours = 9,
            longestSedentaryMinutes = 150,
        )
        assertEquals(9.0, CompareMetric.ACTIVE_HOURS.extract(day, WeightUnit.LBS, emptyMap(), emptyMap())!!, 1e-6)
        assertEquals(2.5, CompareMetric.LONGEST_SEDENTARY_HRS.extract(day, WeightUnit.LBS, emptyMap(), emptyMap())!!, 1e-6)
    }

    @Test
    fun orderTrendSections_placesPopulatedBeforeCompareAndEmptyAtBottom() {
        val days = listOf(
            DailyMetricSnapshot(dateIso = "2026-10-01", sleepMinutes = 420, steps = 8000L),
        )
        val ordered = orderTrendSections(days)
        assertEquals(
            listOf(
                TrendSection.SLEEP,
                TrendSection.STRAIN,
                TrendSection.COMPARE,
                TrendSection.WEIGHT,
                TrendSection.RECOVERY,
                TrendSection.BLOOD_PRESSURE,
            ),
            ordered,
        )
    }

    @Test
    fun rankCompareCandidates_ordersByPValueThenAbsRWithNullLast() {
        val series = mapOf(
            CompareMetric.HRV to listOf(50.0, 52.0, 54.0, 56.0, 58.0, 60.0, 62.0, 64.0),
            CompareMetric.RHR to listOf(64.0, 62.0, 60.0, 58.0, 56.0, 54.0, 52.0, 50.0), // perfect -1.0
            CompareMetric.STEPS to listOf(4000.0, 9000.0, 5000.0, 8000.0, 6000.0, 7000.0, 5500.0, 6500.0), // noisy
            CompareMetric.PROTEIN_G to listOf(100.0, null, null, null, 120.0, null, null, null), // low n
        )
        val ranked = rankCompareCandidates(
            anchor = CompareMetric.HRV,
            availableMetrics = listOf(
                CompareMetric.HRV,
                CompareMetric.PROTEIN_G,
                CompareMetric.STEPS,
                CompareMetric.RHR,
            ),
            seriesByMetric = series,
        )
        assertEquals(
            listOf(
                CompareMetric.RHR,
                CompareMetric.STEPS,
                CompareMetric.PROTEIN_G,
                CompareMetric.HRV,
            ),
            ranked.map { it.metric },
        )
        assertNotNull(ranked[0].correlation)
        assertNotNull(ranked[1].correlation)
        assertTrue(ranked[0].correlation!!.pValue < ranked[1].correlation!!.pValue)
        assertNull(ranked[2].correlation)
        assertNull(ranked[3].correlation)
    }

    @Test
    fun rankCompareCandidates_supportsNextDayLagInBothDirections() {
        // B[d+1] is perfectly negatively correlated with A[d] (e.g., Alcohol -> Next-Day HRV)
        val alcohol = listOf(0.0, 3.0, 0.0, 4.0, 0.0, 2.0, 0.0, 3.0, 0.0)
        val hrv = listOf(60.0, 72.0, 50.0, 74.0, 46.0, 70.0, 54.0, 73.0, 48.0)
        val series = mapOf(
            CompareMetric.ALCOHOL to alcohol,
            CompareMetric.HRV to hrv,
        )

        val overlaySameDay = rankCompareCandidates(
            anchor = CompareMetric.ALCOHOL,
            availableMetrics = listOf(CompareMetric.ALCOHOL, CompareMetric.HRV),
            seriesByMetric = series,
            lagDays = 0,
            anchorIsPrimary = true,
        ).first { it.metric == CompareMetric.HRV }
        assertTrue((overlaySameDay.correlation?.r ?: 0.0) > 0.5)

        val overlayNextDay = rankCompareCandidates(
            anchor = CompareMetric.ALCOHOL,
            availableMetrics = listOf(CompareMetric.ALCOHOL, CompareMetric.HRV),
            seriesByMetric = series,
            lagDays = 1,
            anchorIsPrimary = true,
        ).first { it.metric == CompareMetric.HRV }
        assertTrue((overlayNextDay.correlation?.r ?: 0.0) < -0.95)

        val primaryNextDay = rankCompareCandidates(
            anchor = CompareMetric.HRV,
            availableMetrics = listOf(CompareMetric.ALCOHOL, CompareMetric.HRV),
            seriesByMetric = series,
            lagDays = 1,
            anchorIsPrimary = false,
        ).first { it.metric == CompareMetric.ALCOHOL }
        assertTrue((primaryNextDay.correlation?.r ?: 0.0) < -0.95)
    }
}
