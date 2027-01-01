package com.baseline.app.ui.trends

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.MoodDaySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class DayOfWeekRhythmHelperTest {

    @Test
    fun compute_ordersMonToSunAndIdentifiesPeakAndLowestDays() {
        // 2026-12-21 is a Monday; 2026-12-27 is a Sunday.
        val monday = LocalDate.of(2026, 12, 21)
        val days = listOf(
            DailyMetricSnapshot(dateIso = monday.toString(), recoveryScore = 82.0, sleepMinutes = 480, alcoholDrinks = null),
            DailyMetricSnapshot(dateIso = monday.plusDays(1).toString(), recoveryScore = 76.0, sleepMinutes = 450, alcoholDrinks = null),
            DailyMetricSnapshot(dateIso = monday.plusDays(4).toString(), recoveryScore = 70.0, sleepMinutes = 420, alcoholDrinks = 2.0),
            DailyMetricSnapshot(dateIso = monday.plusDays(5).toString(), recoveryScore = 54.0, sleepMinutes = 390, alcoholDrinks = 3.0),
            DailyMetricSnapshot(dateIso = monday.plusDays(6).toString(), recoveryScore = 62.0, sleepMinutes = 410, alcoholDrinks = null),
            DailyMetricSnapshot(dateIso = monday.plusDays(7).toString(), recoveryScore = 86.0, sleepMinutes = 470, alcoholDrinks = null), // Next Monday
        )
        val moods = mapOf(
            monday.toString() to MoodDaySnapshot(monday.toString(), 5.0, 4.0, 1, "High Pleasant", 0),
            monday.plusDays(5).toString() to MoodDaySnapshot(monday.plusDays(5).toString(), 3.2, 2.8, 1, "Low", 1),
        )
        val alcoholStart = monday

        val available = DayOfWeekRhythmHelper.availableMetrics(days, moods, alcoholStart)
        assertEquals(
            listOf(DayOfWeekMetric.RECOVERY, DayOfWeekMetric.SLEEP, DayOfWeekMetric.ALCOHOL, DayOfWeekMetric.MOOD),
            available,
        )

        val recSummary = DayOfWeekRhythmHelper.compute(DayOfWeekMetric.RECOVERY, days, moods, alcoholStart)
        assertNotNull(recSummary)
        assertEquals(DayOfWeek.MONDAY, recSummary!!.points.first().dayOfWeek)
        assertEquals(DayOfWeek.SUNDAY, recSummary.points.last().dayOfWeek)
        assertEquals(84.0, recSummary.points[0].average!!, 0.01)
        assertEquals(2, recSummary.points[0].sampleCount)
        assertNull(recSummary.points[2].average) // Wednesday empty
        assertEquals(DayOfWeek.MONDAY, recSummary.highestDay?.dayOfWeek)
        assertEquals(DayOfWeek.SATURDAY, recSummary.lowestDay?.dayOfWeek)

        val alcSummary = DayOfWeekRhythmHelper.compute(DayOfWeekMetric.ALCOHOL, days, moods, alcoholStart)
        assertNotNull(alcSummary)
        assertEquals(DayOfWeek.SATURDAY, alcSummary!!.highestDay?.dayOfWeek)
        assertEquals(3.0, alcSummary.highestDay?.average!!, 0.01)
        assertEquals(0.0, alcSummary.points[0].average!!, 0.01) // Monday post-start sober -> 0.0
    }
}
