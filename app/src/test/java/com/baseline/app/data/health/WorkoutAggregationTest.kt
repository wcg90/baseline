package com.baseline.app.data.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class WorkoutAggregationTest {

    private val zone = ZoneId.of("America/New_York")
    private val day1 = LocalDate.of(2026, 12, 20)

    private fun at(date: LocalDate, hour: Int, minute: Int = 0) =
        date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant()

    @Test
    fun multiSourceDuplicateWorkouts_selectsFitbitAndDoesNotDoubleCount() {
        val spans = listOf(
            WorkoutSpan(at(day1, 7, 0), at(day1, 7, 45), HealthSourceSelector.PKG_FITBIT),
            WorkoutSpan(at(day1, 7, 0), at(day1, 7, 45), HealthSourceSelector.PKG_GOOGLE_FIT),
            WorkoutSpan(at(day1, 7, 2), at(day1, 7, 46), HealthSourceSelector.PKG_HEALTH_CONNECT),
        )
        val result = WorkoutAggregationHelper.aggregateByDate(
            spans = spans,
            preferredPackage = null,
            zoneId = zone,
            cutoffHour = 4,
        )
        assertEquals(DailyWorkoutSummary(workoutCount = 1, workoutMinutes = 45), result[day1])
    }

    @Test
    fun overlappingNestedAndChainedSessions_mergeIntoSingleWorkout() {
        val spans = listOf(
            WorkoutSpan(at(day1, 8, 0), at(day1, 8, 40), HealthSourceSelector.PKG_FITBIT),
            // Nested inside first
            WorkoutSpan(at(day1, 8, 10), at(day1, 8, 30), HealthSourceSelector.PKG_FITBIT),
            // Overlaps tail of first (chained)
            WorkoutSpan(at(day1, 8, 35), at(day1, 9, 15), HealthSourceSelector.PKG_FITBIT),
            // Overlaps tail of second
            WorkoutSpan(at(day1, 9, 10), at(day1, 9, 30), HealthSourceSelector.PKG_FITBIT),
        )
        val result = WorkoutAggregationHelper.aggregateByDate(
            spans = spans,
            preferredPackage = null,
            zoneId = zone,
            cutoffHour = 4,
        )
        // Merged span: 08:00 -> 09:30 = 90 min, 1 workout
        assertEquals(DailyWorkoutSummary(workoutCount = 1, workoutMinutes = 90), result[day1])
    }

    @Test
    fun disjointAndBackToBackTouchingSessions_remainDistinctAndSumDuration() {
        val spans = listOf(
            WorkoutSpan(at(day1, 7, 0), at(day1, 7, 30), HealthSourceSelector.PKG_FITBIT),
            // Touches exact endTime of previous session
            WorkoutSpan(at(day1, 7, 30), at(day1, 8, 0), HealthSourceSelector.PKG_FITBIT),
            // Separate afternoon workout
            WorkoutSpan(at(day1, 17, 0), at(day1, 17, 45), HealthSourceSelector.PKG_FITBIT),
        )
        val result = WorkoutAggregationHelper.aggregateByDate(
            spans = spans,
            preferredPackage = null,
            zoneId = zone,
            cutoffHour = 4,
        )
        assertEquals(DailyWorkoutSummary(workoutCount = 3, workoutMinutes = 105), result[day1])
    }

    @Test
    fun explicitPreferredPackage_overridesFitbitDefault() {
        val spans = listOf(
            WorkoutSpan(at(day1, 7, 0), at(day1, 8, 0), HealthSourceSelector.PKG_FITBIT),
            WorkoutSpan(at(day1, 18, 0), at(day1, 18, 30), HealthSourceSelector.PKG_GARMIN),
        )
        val result = WorkoutAggregationHelper.aggregateByDate(
            spans = spans,
            preferredPackage = HealthSourceSelector.PKG_GARMIN,
            zoneId = zone,
            cutoffHour = 4,
        )
        assertEquals(DailyWorkoutSummary(workoutCount = 1, workoutMinutes = 30), result[day1])
    }

    @Test
    fun zeroAndNegativeDurationSpans_areIgnored() {
        val spans = listOf(
            WorkoutSpan(at(day1, 9, 0), at(day1, 9, 0), HealthSourceSelector.PKG_FITBIT),
            WorkoutSpan(at(day1, 10, 0), at(day1, 9, 45), HealthSourceSelector.PKG_FITBIT),
        )
        val merged = WorkoutAggregationHelper.mergeOverlappingIntervals(spans)
        assertTrue(merged.isEmpty())
        val result = WorkoutAggregationHelper.aggregateByDate(
            spans = spans,
            preferredPackage = null,
            zoneId = zone,
            cutoffHour = 4,
        )
        assertNull(result[day1])
    }

    @Test
    fun switchingWearables_preservesBothErasWhileExcludingGoogleFitMirrors() {
        val garminDay = LocalDate.of(2026, 10, 10)
        val fitbitDay = LocalDate.of(2026, 12, 20)
        val mirrorOnlyDay = LocalDate.of(2026, 12, 21)
        val spans = listOf(
            WorkoutSpan(at(garminDay, 7, 0), at(garminDay, 7, 40), HealthSourceSelector.PKG_GARMIN),
            WorkoutSpan(at(garminDay, 7, 0), at(garminDay, 7, 40), HealthSourceSelector.PKG_GOOGLE_FIT),
            WorkoutSpan(at(fitbitDay, 18, 0), at(fitbitDay, 18, 50), HealthSourceSelector.PKG_FITBIT),
            WorkoutSpan(at(fitbitDay, 18, 0), at(fitbitDay, 18, 50), HealthSourceSelector.PKG_GOOGLE_FIT),
            WorkoutSpan(at(mirrorOnlyDay, 9, 0), at(mirrorOnlyDay, 9, 30), HealthSourceSelector.PKG_GOOGLE_FIT),
        )
        val result = WorkoutAggregationHelper.aggregateByDate(
            spans = spans,
            preferredPackage = null,
            zoneId = zone,
            cutoffHour = 4,
        )
        assertEquals(DailyWorkoutSummary(workoutCount = 1, workoutMinutes = 40), result[garminDay])
        assertEquals(DailyWorkoutSummary(workoutCount = 1, workoutMinutes = 50), result[fitbitDay])
        assertNull(result[mirrorOnlyDay])
    }
}
