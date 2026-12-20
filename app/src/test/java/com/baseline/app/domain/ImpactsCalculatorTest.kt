package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.scoring.ImpactsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ImpactsCalculatorTest {

    private val zone = ZoneId.of("America/New_York")

    private fun epoch(date: LocalDate, hour: Int, minute: Int): Long {
        return date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
    }

    @Test
    fun alcohol_correlatesDayDDrinksAgainstDayDPlusOneOutcome() {
        val base = LocalDate.of(2026, 10, 1)
        val days = mutableListOf<DailyMetricSnapshot>()

        // 5 zero-drink days (days 0..4) followed by high recovery on days 1..5
        // 5 heavy-drink days (days 5..9) followed by poor recovery on days 6..10
        // Crucial: Day 5 itself has 3+ drinks BUT great recovery (from Day 4 = 0 drinks).
        // If aligned wrongly to same-day, 3+ drinks would absorb Day 5's high recovery.
        for (i in 0..10) {
            val d = base.plusDays(i.toLong())
            val drinksOnDay = when (i) {
                in 0..4 -> 0.0
                in 5..9 -> 4.0
                else -> 0.0
            }
            val morningOutcomeFromPrevDay = when (i) {
                0 -> 70.0 // no D-1
                in 1..5 -> 80.0 // preceded by 0 drinks (days 0..4)
                else -> 40.0 // preceded by 4 drinks (days 5..9)
            }
            days.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    alcoholDrinks = drinksOnDay,
                    recoveryScore = morningOutcomeFromPrevDay,
                    hrvRmssdMs = morningOutcomeFromPrevDay,
                    restingHrBpm = if (morningOutcomeFromPrevDay >= 70) 52.0 else 60.0,
                    sleepMinutes = if (morningOutcomeFromPrevDay >= 70) 460 else 390,
                ),
            )
        }

        val alcohol = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.ALCOHOL }
        val b0 = alcohol.buckets.first { it.id == "alc_0" }
        val b12 = alcohol.buckets.first { it.id == "alc_1_2" }
        val b3 = alcohol.buckets.first { it.id == "alc_3_plus" }

        assertTrue(b0.isReady)
        assertEquals(5, b0.sampleCount)
        assertEquals(80.0, b0.avgRecovery!!, 0.01)
        assertEquals(52.0, b0.avgRhr!!, 0.01)

        // 1-2 drinks has n = 0 -> hidden guardrail
        assertFalse(b12.isReady)
        assertEquals(0, b12.sampleCount)
        assertNull(b12.avgRecovery)
        assertNull(b12.deltaRecovery)

        // 3+ drinks strictly measures D+1 (days 6..10 -> 40.0, NOT Day 5's 80.0)
        assertTrue(b3.isReady)
        assertEquals(5, b3.sampleCount)
        assertEquals(40.0, b3.avgRecovery!!, 0.01)
        assertEquals(-40.0, b3.deltaRecovery!!, 0.01)
        assertEquals(8.0, b3.deltaRhr!!, 0.01)
        assertEquals(-70.0, b3.deltaSleepMinutes!!, 0.01)
    }

    @Test
    fun alcohol_skipsMissingNextDayGaps() {
        val base = LocalDate.of(2026, 10, 1)
        val days = listOf(
            // Day 0 has no Day 1 -> must be skipped
            DailyMetricSnapshot(dateIso = base.toString(), alcoholDrinks = 3.0, recoveryScore = 90.0),
            // Day 2 has no Day 3 -> must be skipped
            DailyMetricSnapshot(dateIso = base.plusDays(2).toString(), alcoholDrinks = 3.0, recoveryScore = 90.0),
            // Day 4 -> Day 5 valid pair
            DailyMetricSnapshot(dateIso = base.plusDays(4).toString(), alcoholDrinks = 3.0, recoveryScore = 90.0),
            DailyMetricSnapshot(dateIso = base.plusDays(5).toString(), alcoholDrinks = 0.0, recoveryScore = 45.0),
        )
        val alcohol = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.ALCOHOL }
        val b3 = alcohol.buckets.first { it.id == "alc_3_plus" }
        assertEquals(1, b3.sampleCount)
        assertFalse(b3.isReady)
        assertNull(b3.avgRecovery)
    }

    @Test
    fun activity_comparesWorkoutAndHighStepDaysAgainstRestOnNextDay() {
        val base = LocalDate.of(2026, 10, 1)
        val days = mutableListOf<DailyMetricSnapshot>()
        // Days 0..4: rest (3k steps, 0m workout) -> next morning Recovery 75
        // Days 5..9: active (workout 45m or 12k steps) -> next morning Recovery 60
        for (i in 0..10) {
            val isRest = i in 0..4
            days.add(
                DailyMetricSnapshot(
                    dateIso = base.plusDays(i.toLong()).toString(),
                    steps = if (isRest) 3500L else if (i % 2 == 0) 12_000L else 6_000L,
                    workoutMinutes = if (!isRest && i % 2 == 1) 45 else 0,
                    workoutCount = if (!isRest && i % 2 == 1) 1 else 0,
                    recoveryScore = if (i in 1..5) 75.0 else 60.0,
                    hrvRmssdMs = if (i in 1..5) 68.0 else 56.0,
                    restingHrBpm = if (i in 1..5) 54.0 else 57.0,
                    sleepMinutes = 450,
                ),
            )
        }
        val activity = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.ACTIVITY }
        val rest = activity.buckets.first { it.id == "act_rest" }
        val high = activity.buckets.first { it.id == "act_high" }

        assertTrue(rest.isReady)
        assertTrue(high.isReady)
        assertEquals(5, rest.sampleCount)
        assertEquals(5, high.sampleCount)
        assertEquals(-15.0, high.deltaRecovery!!, 0.01)
        assertEquals(-12.0, high.deltaHrv!!, 0.01)
        assertEquals(3.0, high.deltaRhr!!, 0.01)
    }

    @Test
    fun sleepTiming_handlesMidnightWraparoundCircularMean() {
        val base = LocalDate.of(2026, 10, 1)
        val days = mutableListOf<DailyMetricSnapshot>()
        // 5 nights at 23:00 (on-time) -> Recovery 78
        // 5 nights at 00:40 (late vs ~23:50 mean -> +50m) -> Recovery 58
        for (i in 0 until 10) {
            val d = base.plusDays(i.toLong())
            val isOnTime = i < 5
            val bedStart = if (isOnTime) epoch(d.minusDays(1), 23, 0) else epoch(d, 0, 40)
            days.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    sleepStartEpochMs = bedStart,
                    sleepMinutes = if (isOnTime) 460 else 410,
                    recoveryScore = if (isOnTime) 78.0 else 58.0,
                    hrvRmssdMs = if (isOnTime) 70.0 else 58.0,
                    restingHrBpm = if (isOnTime) 53.0 else 58.0,
                ),
            )
        }

        val timing = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.SLEEP_TIMING }
        val onTime = timing.buckets.first { it.id == "sleep_ontime" }
        val late = timing.buckets.first { it.id == "sleep_late" }

        assertTrue(onTime.isReady)
        assertTrue(late.isReady)
        assertEquals(5, onTime.sampleCount)
        assertEquals(5, late.sampleCount)
        assertEquals(-20.0, late.deltaRecovery!!, 0.01)
        assertEquals(-50.0, late.deltaSleepMinutes!!, 0.01)
    }

    @Test
    fun activity_excludesNullStepAndWorkoutDaysFromRestBucket() {
        val base = LocalDate.of(2026, 10, 1)
        val days = listOf(
            // Days 0..2 have ONLY activeCalories/HRV (steps & workouts null) -> must NOT count as Rest/Light
            DailyMetricSnapshot(dateIso = base.toString(), activeCaloriesKcal = 120.0, recoveryScore = 70.0),
            DailyMetricSnapshot(dateIso = base.plusDays(1).toString(), activeCaloriesKcal = 150.0, recoveryScore = 70.0),
            DailyMetricSnapshot(dateIso = base.plusDays(2).toString(), activeCaloriesKcal = 140.0, recoveryScore = 70.0),
            // Day 3 has steps = 3000 -> counts as Rest/Light paired with Day 4
            DailyMetricSnapshot(dateIso = base.plusDays(3).toString(), steps = 3000L, recoveryScore = 70.0),
            DailyMetricSnapshot(dateIso = base.plusDays(4).toString(), steps = 4000L, recoveryScore = 75.0),
        )
        val activity = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.ACTIVITY }
        val rest = activity.buckets.first { it.id == "act_rest" }
        assertEquals(1, rest.sampleCount)
        assertFalse(rest.isReady)
    }

    @Test
    fun sleepTiming_treatsEarlyBedtimeAcrossMidnightAsOnTime() {
        val base = LocalDate.of(2026, 10, 1)
        val days = mutableListOf<DailyMetricSnapshot>()
        // 5 nights at 23:00 (early relative to ~00:15 mean -> -75m offset, MUST be On-time)
        // 5 nights at 01:30 (late relative to ~00:15 mean -> +75m offset, MUST be Late)
        for (i in 0 until 10) {
            val d = base.plusDays(i.toLong())
            val isEarly = i < 5
            val bedStart = if (isEarly) epoch(d.minusDays(1), 23, 0) else epoch(d, 1, 30)
            days.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    sleepStartEpochMs = bedStart,
                    sleepMinutes = if (isEarly) 470 else 400,
                    recoveryScore = if (isEarly) 80.0 else 55.0,
                ),
            )
        }
        val timing = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.SLEEP_TIMING }
        val onTime = timing.buckets.first { it.id == "sleep_ontime" }
        val late = timing.buckets.first { it.id == "sleep_late" }

        assertTrue(onTime.isReady)
        assertTrue(late.isReady)
        assertEquals(5, onTime.sampleCount)
        assertEquals(5, late.sampleCount)
        assertEquals(-25.0, late.deltaRecovery!!, 0.01)
    }

    @Test
    fun warmupGuardrail_hidesStatsWhenBelowFiveSamples() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..3).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                alcoholDrinks = 1.0,
                recoveryScore = 65.0,
                hrvRmssdMs = 60.0,
                restingHrBpm = 56.0,
                sleepMinutes = 430,
            )
        }
        val alcohol = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.ALCOHOL }
        val b12 = alcohol.buckets.first { it.id == "alc_1_2" }
        assertEquals(3, b12.sampleCount)
        assertEquals(5, b12.minRequired)
        assertFalse(b12.isReady)
        assertNull(b12.avgRecovery)
        assertNull(b12.avgHrv)
        assertNull(b12.deltaRecovery)
        assertNotNull(b12.label)
    }
}
