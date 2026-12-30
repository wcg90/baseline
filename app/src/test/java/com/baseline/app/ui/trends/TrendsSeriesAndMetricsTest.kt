package com.baseline.app.ui.trends

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
