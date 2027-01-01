package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitBpBucket
import com.baseline.app.domain.model.HabitBpOutcome
import com.baseline.app.domain.model.HabitMoodOutcome
import com.baseline.app.domain.model.HabitImpactResult
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.HabitOutcomeMetric
import com.baseline.app.domain.model.HabitsImpactAnalysis
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.SameDayMoodBucket
import com.baseline.app.domain.model.SameDayRecoveryMoodAnalysis
import com.baseline.app.domain.model.WorkdayFilter
import com.baseline.app.domain.scoring.ImpactConfidence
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

    @Test
    fun moodNextDay_correlatesPleasantVsUnpleasantOnDayDPlusOne() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..10).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                recoveryScore = if (i in 1..5) 82.0 else 50.0,
                hrvRmssdMs = if (i in 1..5) 72.0 else 52.0,
                restingHrBpm = if (i in 1..5) 53.0 else 59.0,
                sleepMinutes = if (i in 1..5) 460 else 400,
            )
        }
        val moods = (0..9).map { i ->
            MoodDaySnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                avgPleasantness = if (i in 0..4) 4.8 else 2.5,
                avgEnergy = 3.5,
                checkInCount = 2,
                dominantQuadrant = if (i in 0..4) "HIGH_PLEASANT" else "LOW_UNPLEASANT",
                lowPleasantnessCount = if (i in 0..4) 0 else 2,
            )
        }
        val group = ImpactsCalculator.analyzeMoodNextDay(days, moods)
        val pleasant = group.buckets.first { it.id == "mood_pleasant" }
        val unpleasant = group.buckets.first { it.id == "mood_unpleasant" }
        assertTrue(pleasant.isReady && unpleasant.isReady)
        assertEquals(82.0, pleasant.avgRecovery!!, 0.01)
        assertEquals(50.0, unpleasant.avgRecovery!!, 0.01)
        assertEquals(-32.0, unpleasant.deltaRecovery!!, 0.01)
        assertEquals(-20.0, unpleasant.deltaHrv!!, 0.01)
    }

    @Test
    fun sameDayRecoveryToMood_comparesHighVsLowRecoveryOnSameDay() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0 until 10).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                recoveryScore = if (i < 5) 78.0 else 42.0,
            )
        }
        val moods = (0 until 10).map { i ->
            MoodDaySnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                avgPleasantness = if (i < 5) 5.0 else 3.0,
                avgEnergy = if (i < 5) 4.5 else 2.5,
                checkInCount = 1,
                dominantQuadrant = "HIGH_PLEASANT",
                lowPleasantnessCount = 0,
            )
        }
        val analysis = ImpactsCalculator.analyzeSameDayRecoveryToMood(days, moods)
        val high = analysis.buckets.first { it.id == "rec_high" }
        val low = analysis.buckets.first { it.id == "rec_low" }
        assertTrue(high.isReady && low.isReady)
        assertEquals(-2.0, low.deltaPleasantness!!, 0.01)
        assertEquals(-2.0, low.deltaEnergy!!, 0.01)
    }

    @Test
    fun habitsNextDay_enforcesPreStartGuardAndTwoSidedContrastGuardrail() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..15).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                recoveryScore = if (i % 2 == 0) 80.0 else 60.0,
                hrvRmssdMs = if (i % 2 == 0) 70.0 else 55.0,
                restingHrBpm = if (i % 2 == 0) 53.0 else 58.0,
                sleepMinutes = 450,
            )
        }
        val habits = listOf(
            // Starts at day 5 -> days 0..4 MUST NOT count as Not Completed.
            // Logs completed on 5,7,9,11,13 (5 days -> D+1 even days 6,8,10,12,14 = 80 rec)
            // Missing on 6,8,10,12,14 (5 days -> D+1 odd days 7,9,11,13,15 = 60 rec)
            HabitInfo(1L, "Breathwork", "YES_NO", "DAILY", false, base.plusDays(5).toString()),
            // 100% completion (0 Not Completed) -> MUST go into warmingUpHabits (two-sided guardrail)
            HabitInfo(2L, "Always Done", "YES_NO", "DAILY", false, base.plusDays(5).toString()),
            // Archived -> excluded entirely
            HabitInfo(3L, "Archived", "YES_NO", "DAILY", true, base.toString()),
            // Hidden -> excluded and counted in hiddenActiveCount
            HabitInfo(4L, "Hidden", "YES_NO", "DAILY", false, base.toString(), hiddenInImpacts = true),
        )
        val logs = mutableListOf<HabitLogDay>()
        for (d in listOf(5, 7, 9, 11, 13)) {
            logs.add(HabitLogDay(1L, base.plusDays(d.toLong()).toString(), true, 1.0))
        }
        for (d in 5..14) {
            logs.add(HabitLogDay(2L, base.plusDays(d.toLong()).toString(), true, 1.0))
        }
        val exportMs = base.plusDays(15).atStartOfDay(zone).toInstant().toEpochMilli()

        val result = ImpactsCalculator.analyzeHabitsNextDay(
            days = days,
            habits = habits,
            habitLogs = logs,
            backupExportedAtMs = exportMs,
            zoneId = zone,
        )
        assertEquals(1, result.hiddenActiveCount)
        assertEquals(1, result.readyHabits.size)
        val breathwork = result.readyHabits.single()
        assertEquals(5, breathwork.completedBucket.sampleCount)
        assertEquals(5, breathwork.notCompletedBucket.sampleCount)
        assertEquals(20.0, breathwork.completedBucket.deltaRecovery!!, 0.01)
        assertEquals(1, result.warmingUpHabits.size)
        assertEquals("Always Done", result.warmingUpHabits.single().habit.name)
    }

    @Test
    fun soberDaysOnly_filtersDayDForNextDayAndDayDMinus1ForSameDayWhileKeepingAlcoholUnfiltered() {
        val base = LocalDate.of(2026, 10, 1)
        // Days 0..5 have alcohol = 2.0 on days 0..4, sober on days 5..15
        val days = (0..15).map { i ->
            val d = base.plusDays(i.toLong())
            DailyMetricSnapshot(
                dateIso = d.toString(),
                alcoholDrinks = if (i in 0..4) 2.0 else 0.0,
                steps = 5_000L,
                sleepStartEpochMs = epoch(d.minusDays(1), 23, 0),
                recoveryScore = 70.0,
                hrvRmssdMs = 60.0,
                restingHrBpm = 55.0,
                sleepMinutes = 450,
            )
        }
        val moods = (0..15).map { i ->
            MoodDaySnapshot(base.plusDays(i.toLong()).toString(), 4.5, 4.0, 1, "HIGH_PLEASANT", 0)
        }

        val unfiltered = ImpactsCalculator.analyze(days, zone, excludeAlcoholConfounders = false)
        val sober = ImpactsCalculator.analyze(days, zone, excludeAlcoholConfounders = true)

        // Alcohol card stays identical
        val alcUnf = unfiltered.first { it.category == ImpactCategory.ALCOHOL }
        val alcSob = sober.first { it.category == ImpactCategory.ALCOHOL }
        assertEquals(alcUnf.pairedDaysCount, alcSob.pairedDaysCount)

        // Activity (D -> D+1) excludes Day D 0..4 (5 pairs removed: 15 -> 10)
        val actUnf = unfiltered.first { it.category == ImpactCategory.ACTIVITY }
        val actSob = sober.first { it.category == ImpactCategory.ACTIVITY }
        assertEquals(15, actUnf.pairedDaysCount)
        assertEquals(10, actSob.pairedDaysCount)

        // Sleep Timing (morning D) excludes D when D-1 had alcohol or is missing/untracked (days 0..5 removed: 16 -> 10)
        val sleepUnf = unfiltered.first { it.category == ImpactCategory.SLEEP_TIMING }
        val sleepSob = sober.first { it.category == ImpactCategory.SLEEP_TIMING }
        assertEquals(16, sleepUnf.pairedDaysCount)
        assertEquals(10, sleepSob.pairedDaysCount)

        // Same-Day Recovery -> Mood (Day D) excludes D when D-1 had alcohol or is missing/untracked (days 0..5 removed: 16 -> 10)
        val sameUnf = ImpactsCalculator.analyzeSameDayRecoveryToMood(days, moods, excludeAlcoholConfounders = false)
        val sameSob = ImpactsCalculator.analyzeSameDayRecoveryToMood(days, moods, excludeAlcoholConfounders = true)
        assertEquals(16, sameUnf.pairedDaysCount)
        assertEquals(10, sameSob.pairedDaysCount)
    }

    @Test
    fun alcohol_excludesPreTrackingNullDaysAndRespectsConfiguredStartDate() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..6).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                alcoholDrinks = if (i == 4) 2.0 else null,
                steps = 5_000L,
                recoveryScore = 70.0,
            )
        }
        // Auto start = day 4 -> days 0..3 stay null; day 4 (2.0) and day 5 (inferred 0.0) pair with D+1.
        val autoAlc = ImpactsCalculator.analyze(days, zone).first { it.category == ImpactCategory.ALCOHOL }
        assertEquals(1, autoAlc.buckets.first { it.id == "alc_0" }.sampleCount)
        assertEquals(1, autoAlc.buckets.first { it.id == "alc_1_2" }.sampleCount)
        assertEquals(2, autoAlc.pairedDaysCount)

        // Configured start = day 2 -> days 2, 3, 5 count as 0 drinks; day 4 counts as 1-2 drinks.
        val configuredAlc = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            alcoholTrackingStartDate = base.plusDays(2),
        ).first { it.category == ImpactCategory.ALCOHOL }
        assertEquals(3, configuredAlc.buckets.first { it.id == "alc_0" }.sampleCount)
        assertEquals(1, configuredAlc.buckets.first { it.id == "alc_1_2" }.sampleCount)
        assertEquals(4, configuredAlc.pairedDaysCount)
    }

    @Test
    fun soberDaysOnly_excludesPreTrackingUntrackedAlcoholDays() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..6).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                alcoholDrinks = if (i == 4) 2.0 else null,
                steps = 5_000L,
                recoveryScore = 70.0,
            )
        }
        // Auto start = day 4 -> day 5 is inferred 0.0 (paired with day 6); days 0..3 untracked, day 4 drank.
        val actSober = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            excludeAlcoholConfounders = true,
        ).first { it.category == ImpactCategory.ACTIVITY }
        assertEquals(1, actSober.pairedDaysCount)
    }

    @Test
    fun soberDaysOnly_excludesMissingSnapshotForMoodAndPriorDayGap() {
        val base = LocalDate.of(2026, 10, 1)
        // Day 0: start date (0 drinks); Day 1: missing row (mid-window gap); Days 2..4: tracked sober days.
        val days = listOf(0, 2, 3, 4).map { i ->
            val d = base.plusDays(i.toLong())
            DailyMetricSnapshot(
                dateIso = d.toString(),
                alcoholDrinks = if (i == 0) 0.0 else null,
                steps = 5_000L,
                sleepStartEpochMs = epoch(d.minusDays(1), 23, 0),
                recoveryScore = 70.0,
                hrvRmssdMs = 60.0,
                restingHrBpm = 55.0,
                sleepMinutes = 450,
            )
        }
        val moods = (0..4).map { i ->
            MoodDaySnapshot(base.plusDays(i.toLong()).toString(), 4.5, 4.0, 1, "HIGH_PLEASANT", 0)
        }

        // analyzeMoodNextDay: Day 1 mood has no DailyMetricSnapshot row -> excluded; Day 0->1 is missing outcome;
        // Day 2->3 and Day 3->4 remain (2 pairs).
        val moodNextSob = ImpactsCalculator.analyzeMoodNextDay(
            days = days,
            moods = moods,
            excludeAlcoholConfounders = true,
        )
        assertEquals(2, moodNextSob.pairedDaysCount)

        // Sleep Duration, Sleep Timing, and Same-Day Recovery -> Mood:
        // Day 0 (D-1 missing) and Day 2 (D-1 gap day missing) are excluded; Days 3 and 4 remain (2 pairs).
        val groupsSob = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            excludeAlcoholConfounders = true,
        )
        val sleepDurSob = groupsSob.first { it.category == ImpactCategory.SLEEP_DURATION }
        val sleepTimSob = groupsSob.first { it.category == ImpactCategory.SLEEP_TIMING }
        val sameDaySob = ImpactsCalculator.analyzeSameDayRecoveryToMood(
            days = days,
            moods = moods,
            excludeAlcoholConfounders = true,
        )
        assertEquals(2, sleepDurSob.pairedDaysCount)
        assertEquals(2, sleepTimSob.pairedDaysCount)
        assertEquals(2, sameDaySob.pairedDaysCount)
    }

    @Test
    fun caffeineAndProtein_preserveExplicitZeroAndSkipNull() {
        val base = LocalDate.of(2026, 10, 1)
        val days = listOf(
            // Day 0: calories present, caffeine & protein null -> MUST NOT be inferred as 0
            DailyMetricSnapshot(dateIso = base.toString(), nutritionCaloriesKcal = 2000.0, recoveryScore = 70.0),
            // Day 1: explicit 0 mg caffeine and 0 g protein -> MUST count in low buckets
            DailyMetricSnapshot(
                dateIso = base.plusDays(1).toString(),
                caffeineMg = 0.0,
                nutritionProteinGrams = 0.0,
                recoveryScore = 70.0,
            ),
            // Day 2: high caffeine & high protein
            DailyMetricSnapshot(
                dateIso = base.plusDays(2).toString(),
                caffeineMg = 220.0,
                nutritionProteinGrams = 140.0,
                recoveryScore = 65.0,
            ),
            // Day 3: outcome day for Day 2
            DailyMetricSnapshot(dateIso = base.plusDays(3).toString(), recoveryScore = 68.0),
        )
        val groups = ImpactsCalculator.analyze(days, zone)
        val caf = groups.first { it.category == ImpactCategory.CAFFEINE }
        assertEquals(1, caf.buckets.first { it.id == "caf_low" }.sampleCount)
        assertEquals(1, caf.buckets.first { it.id == "caf_high" }.sampleCount)

        val pro = groups.first { it.category == ImpactCategory.PROTEIN }
        assertEquals(1, pro.buckets.first { it.id == "pro_low" }.sampleCount)
        assertEquals(1, pro.buckets.first { it.id == "pro_high" }.sampleCount)
    }

    @Test
    fun habitsNextDay_skipsUnloggedDatesButCountsExplicitFalseAndPartiallyLoggedDates() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..5).map { i ->
            DailyMetricSnapshot(dateIso = base.plusDays(i.toLong()).toString(), recoveryScore = 70.0)
        }
        val habits = listOf(
            HabitInfo(1L, "Meditate", "YES_NO", "DAILY", false, base.toString()),
            HabitInfo(2L, "Stretch", "YES_NO", "DAILY", false, base.toString()),
        )
        val logs = listOf(
            // Day 0: Meditate true (logged date)
            HabitLogDay(1L, base.toString(), true, 1.0),
            // Day 1: no active-habit logs -> MUST be skipped (untracked)
            // Day 2: explicit false for Meditate -> counts as Not Completed
            HabitLogDay(1L, base.plusDays(2).toString(), false, 0.0),
            // Day 3: only Stretch logged -> Meditate counts as Not Completed on logged date
            HabitLogDay(2L, base.plusDays(3).toString(), true, 1.0),
        )
        val exportMs = base.plusDays(5).atStartOfDay(zone).toInstant().toEpochMilli()
        val result = ImpactsCalculator.analyzeHabitsNextDay(
            days = days,
            habits = habits,
            habitLogs = logs,
            backupExportedAtMs = exportMs,
            zoneId = zone,
        )
        val meditate = result.warmingUpHabits.first { it.habit.habitId == 1L }
        assertEquals(1, meditate.completedBucket.sampleCount)
        assertEquals(2, meditate.notCompletedBucket.sampleCount)
    }

    @Test
    fun movementRhythm_comparesSteadyActiveHoursDaysAgainstFewerOnNextDay() {
        val base = LocalDate.of(2026, 10, 1)
        val days = (0..10).map { i ->
            val steady = i in 5..9
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                activeHours = if (steady) 10 else 4,
                recoveryScore = if (i in 1..5) 55.0 else 78.0,
                hrvRmssdMs = if (i in 1..5) 48.0 else 65.0,
                restingHrBpm = if (i in 1..5) 59.0 else 53.0,
                sleepMinutes = if (i in 1..5) 410 else 460,
            )
        }
        val group = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.MOVEMENT_RHYTHM }
        val low = group.buckets.first { it.id == "rhythm_low" }
        val steady = group.buckets.first { it.id == "rhythm_steady" }
        assertTrue(low.isReady)
        assertTrue(steady.isReady)
        assertEquals(5, low.sampleCount)
        assertEquals(5, steady.sampleCount)
        assertEquals(23.0, steady.deltaRecovery!!, 0.01)
    }

    @Test
    fun analyze_sortsGroupsByBestPValueWithIncompleteLast() {
        val base = LocalDate.of(2026, 10, 1)
        // 13 days -> 12 D -> D+1 pairs (indices 0..11 predicting outcomes on indices 1..12).
        // Alcohol: 0 drinks on days 0..9 (10 pairs), 1 drink on days 10..11 (2 pairs -> incomplete, pValue null).
        // Activity: alternating active/rest with identical outcome distribution (noise, p >= 0.15).
        // Caffeine: low (50mg) on days 0..5 -> high recovery (~80), high (250mg) on days 6..11 -> low recovery (~45) (strong, p < 0.05).
        // Sleep timing: all on-time (0 late -> incomplete, pValue null) with 13 pairedDaysCount > Alcohol's 12.
        val recoveries = listOf(
            70.0, // day 0 (no D-1)
            79.0, 81.0, 78.0, 82.0, 80.0, 80.0, // days 1..6 (preceded by caffeine low days 0..5)
            44.0, 46.0, 43.0, 47.0, 45.0, 45.0, // days 7..12 (preceded by caffeine high days 6..11)
        )
        val days = (0..12).map { i ->
            val d = base.plusDays(i.toLong())
            // Make Activity orthogonal to Caffeine split so both active & rest get 3 high + 3 low outcomes.
            val isActive = i in listOf(0, 1, 2, 6, 7, 8)
            DailyMetricSnapshot(
                dateIso = d.toString(),
                alcoholDrinks = if (i in 10..11) 1.0 else 0.0,
                steps = if (isActive) 12_000L else 3_000L,
                caffeineMg = if (i in 0..5) 50.0 else 250.0,
                sleepStartEpochMs = epoch(d.minusDays(1), 23, 0),
                recoveryScore = recoveries[i],
                hrvRmssdMs = recoveries[i],
                restingHrBpm = if (recoveries[i] > 60.0) 52.0 else 60.0,
                sleepMinutes = if (recoveries[i] > 60.0) 460 else 400,
            )
        }

        val groups = ImpactsCalculator.analyze(days, zone)
        val categories = groups.map { it.category }

        val caffeineIdx = categories.indexOf(ImpactCategory.CAFFEINE)
        val activityIdx = categories.indexOf(ImpactCategory.ACTIVITY)
        val sleepTimingIdx = categories.indexOf(ImpactCategory.SLEEP_TIMING)
        val alcoholIdx = categories.indexOf(ImpactCategory.ALCOHOL)

        val caffeineP = groups[caffeineIdx].bestPValue
        val activityP = groups[activityIdx].bestPValue
        assertNotNull(caffeineP)
        assertNotNull(activityP)
        assertTrue(caffeineP!! < 0.05)
        assertTrue(activityP!! >= 0.15)
        assertNull(groups[sleepTimingIdx].bestPValue)
        assertNull(groups[alcoholIdx].bestPValue)

        // Strong effect first, noise next, incomplete last (higher pairedDaysCount first).
        assertTrue(caffeineIdx < activityIdx)
        assertTrue(activityIdx < sleepTimingIdx)
        assertTrue(sleepTimingIdx < alcoholIdx)
    }

    @Test
    fun sortGroupsByPValue_usesLowestComparisonPValueForMultiBucketGroup() {
        val alcoholBuckets = listOf(
            ImpactBucket(id = "alc_0", label = "0 drinks", sampleCount = 10, isBaseline = true),
            ImpactBucket(id = "alc_1_2", label = "1–2 drinks", sampleCount = 3, isBaseline = false, pValue = null),
            ImpactBucket(id = "alc_3_plus", label = "3+ drinks", sampleCount = 8, isBaseline = false, confidence = ImpactConfidence.STRONG, pValue = 0.01),
        )
        val alcoholGroup = ImpactAnalysisGroup(
            category = ImpactCategory.ALCOHOL,
            baselineLabel = "0 drinks",
            buckets = alcoholBuckets,
            pairedDaysCount = 21,
        )
        val noiseGroup = ImpactAnalysisGroup(
            category = ImpactCategory.ACTIVITY,
            baselineLabel = "Rest / Light",
            buckets = listOf(
                ImpactBucket(id = "act_rest", label = "Rest / Light", sampleCount = 10, isBaseline = true),
                ImpactBucket(id = "act_high", label = "Workout / 10k+", sampleCount = 10, isBaseline = false, confidence = ImpactConfidence.NOISE, pValue = 0.50),
            ),
            pairedDaysCount = 20,
        )

        val sorted = ImpactsCalculator.sortGroupsByPValue(listOf(noiseGroup, alcoholGroup))
        assertEquals(listOf(ImpactCategory.ALCOHOL, ImpactCategory.ACTIVITY), sorted.map { it.category })
        assertEquals(0.01, sorted.first().bestPValue!!, 0.0001)
        // Internal bucket order must stay untouched.
        assertEquals(
            listOf("alc_0", "alc_1_2", "alc_3_plus"),
            sorted.first().buckets.map { it.id },
        )
    }

    @Test
    fun habitsNextDay_sortsReadyHabitsByPValueAndSupportsOutcomeSorting() {
        val base = LocalDate.of(2026, 10, 1)
        // D=0..19 predict D+1=1..20 (20 pairs): D=0..9 -> high recovery (~80), D=10..19 -> low recovery (~45).
        val highSet = (0..9).toSet()
        val recoveries = (0..20).map { i ->
            when {
                i == 0 -> 70.0
                (i - 1) in highSet -> 79.0 + (i % 3)
                else -> 44.0 + (i % 3)
            }
        }
        val days = (0..20).map { i ->
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                recoveryScore = recoveries[i],
                hrvRmssdMs = recoveries[i],
            )
        }
        // Recovery separation:
        //   Zeta  completed {0..9}         (10 high, 0 low -> strong)
        //   Beta  completed {0..3, 10, 11} (4 high, 2 low -> intermediate)
        //   Alpha completed {5..9, 15..19} (5 high, 5 low -> noise)
        val zetaCompleted = (0..9).toSet()
        val betaCompleted = setOf(0, 1, 2, 3, 10, 11)
        val alphaCompleted = setOf(5, 6, 7, 8, 9, 15, 16, 17, 18, 19)

        // Omit moods on D+1 for D in {0, 1, 2} so Beta has only 3 mood-paired completed days (< 5 -> null pValue),
        // while Alpha has n=10 completed (high mood) vs n=7 not completed (low mood) -> strong,
        // and Zeta has balanced high/low moods -> weak/noise.
        val droppedMoodPrevDays = setOf(0, 1, 2)
        val moods = (1..20).mapNotNull { i ->
            val d = i - 1
            if (d in droppedMoodPrevDays) return@mapNotNull null
            val isHighMood = d in alphaCompleted
            MoodDaySnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                avgPleasantness = if (isHighMood) 4.8 + (d % 2) * 0.4 else 2.0 + (d % 2) * 0.4,
                avgEnergy = 3.5,
                checkInCount = 1,
                dominantQuadrant = if (isHighMood) "HIGH_PLEASANT" else "LOW_UNPLEASANT",
                lowPleasantnessCount = if (isHighMood) 0 else 1,
            )
        }

        val habits = listOf(
            HabitInfo(1L, "Alpha", "YES_NO", "DAILY", false, base.toString()),
            HabitInfo(2L, "Beta", "YES_NO", "DAILY", false, base.toString()),
            HabitInfo(3L, "Zeta", "YES_NO", "DAILY", false, base.toString()),
        )

        val logs = mutableListOf<HabitLogDay>()
        for (d in 0..19) {
            val dateIso = base.plusDays(d.toLong()).toString()
            logs.add(HabitLogDay(1L, dateIso, completed = d in alphaCompleted, value = 1.0))
            logs.add(HabitLogDay(2L, dateIso, completed = d in betaCompleted, value = 1.0))
            logs.add(HabitLogDay(3L, dateIso, completed = d in zetaCompleted, value = 1.0))
        }
        val exportMs = base.plusDays(20).atStartOfDay(zone).toInstant().toEpochMilli()

        val result = ImpactsCalculator.analyzeHabitsNextDay(
            days = days,
            habits = habits,
            habitLogs = logs,
            backupExportedAtMs = exportMs,
            zoneId = zone,
            moods = moods,
        )

        // Default Recovery order: Zeta (strong) < Beta (moderate) < Alpha (noise)
        assertEquals(listOf("Zeta", "Beta", "Alpha"), result.readyHabits.map { it.habit.name })
        val recPs = result.readyHabits.map { it.pValueFor(HabitOutcomeMetric.RECOVERY)!! }
        assertTrue(recPs[0] < recPs[1])
        assertTrue(recPs[1] < recPs[2])

        // Re-sorted by Mood: Alpha (strong) < Zeta (weak/noise) < Beta (incomplete / null)
        val byMood = ImpactsCalculator.sortHabitsByPValue(result.readyHabits, HabitOutcomeMetric.MOOD)
        assertEquals(listOf("Alpha", "Zeta", "Beta"), byMood.map { it.habit.name })
        assertTrue(byMood[0].pValueFor(HabitOutcomeMetric.MOOD)!! < 0.05)
        assertTrue(byMood[1].pValueFor(HabitOutcomeMetric.MOOD)!! > byMood[0].pValueFor(HabitOutcomeMetric.MOOD)!!)
        assertNull(byMood[2].pValueFor(HabitOutcomeMetric.MOOD))
    }

    @Test
    fun extractTopFindings_collectsOnlyStrongAndLikelyAcrossSectionsSortedByPValue() {
        val coreStrong = ImpactAnalysisGroup(
            category = ImpactCategory.ALCOHOL,
            baselineLabel = "0 drinks",
            buckets = listOf(
                ImpactBucket(id = "alc_0", label = "0 drinks", sampleCount = 10, isBaseline = true),
                ImpactBucket(
                    id = "alc_3",
                    label = "3+ drinks",
                    sampleCount = 6,
                    deltaRecovery = -18.0,
                    confidence = ImpactConfidence.STRONG,
                    pValue = 0.02,
                ),
            ),
            pairedDaysCount = 16,
        )
        val coreNoise = ImpactAnalysisGroup(
            category = ImpactCategory.ACTIVITY,
            baselineLabel = "Rest",
            buckets = listOf(
                ImpactBucket(id = "rest", label = "Rest", sampleCount = 10, isBaseline = true),
                ImpactBucket(
                    id = "active",
                    label = "Active",
                    sampleCount = 10,
                    deltaRecovery = 2.0,
                    confidence = ImpactConfidence.NOISE,
                    pValue = 0.45,
                ),
            ),
            pairedDaysCount = 20,
        )
        val sameDayLikely = SameDayRecoveryMoodAnalysis(
            baselineLabel = "High",
            buckets = listOf(
                SameDayMoodBucket(id = "h", label = "High", sampleCount = 10, isBaseline = true),
                SameDayMoodBucket(
                    id = "l",
                    label = "Low (< 55%)",
                    sampleCount = 8,
                    deltaPleasantness = -0.65,
                    confidence = ImpactConfidence.LIKELY,
                    pValue = 0.08,
                ),
            ),
            pairedDaysCount = 18,
        )
        val bpHabit = HabitImpactResult(
            habit = HabitInfo(9L, "Walk", "YES_NO", "DAILY", false, "2026-10-01"),
            notCompletedBucket = ImpactBucket(id = "n", label = "Not Completed", sampleCount = 10, isBaseline = true),
            completedBucket = ImpactBucket(id = "y", label = "Completed", sampleCount = 10, isBaseline = false),
            bpOutcome = HabitBpOutcome(
                notCompletedBucket = HabitBpBucket(id = "bn", label = "Not Completed", sampleCount = 10, isBaseline = true),
                completedBucket = HabitBpBucket(
                    id = "by",
                    label = "Completed",
                    sampleCount = 10,
                    deltaSystolic = -6.5,
                    confidence = ImpactConfidence.STRONG,
                    pValue = 0.01,
                ),
            ),
        )
        val insufficientHabit = HabitImpactResult(
            habit = HabitInfo(10L, "Cold Plunge", "YES_NO", "DAILY", false, "2026-10-01"),
            notCompletedBucket = ImpactBucket(id = "cn", label = "Not Completed", sampleCount = 2, isBaseline = true),
            completedBucket = ImpactBucket(id = "cy", label = "Completed", sampleCount = 2, isBaseline = false),
        )
        val findings = ImpactsCalculator.extractTopFindings(
            coreGroups = listOf(coreStrong, coreNoise),
            moodNextDayGroup = null,
            sameDayRecoveryMood = sameDayLikely,
            habitsAnalysis = HabitsImpactAnalysis(
                readyHabits = listOf(bpHabit, insufficientHabit),
                warmingUpHabits = emptyList(),
                hiddenActiveCount = 0,
            ),
            habitOutcome = HabitOutcomeMetric.BLOOD_PRESSURE,
        )

        assertEquals(listOf("ALCOHOL", "habit_9", "same_day_recovery_mood"), findings.map { it.targetKey })
        assertEquals(false, findings[0].isPositive)
        assertTrue(findings[1].isPositive) // lower systolic BP is positive
        assertEquals(false, findings[2].isPositive)
        assertEquals(ImpactConfidence.STRONG, findings[0].confidence)
        assertEquals(ImpactConfidence.STRONG, findings[1].confidence)
        assertEquals(ImpactConfidence.LIKELY, findings[2].confidence)
        assertTrue(findings[0].impactMagnitude > findings[1].impactMagnitude)
    }

    @Test
    fun sortGroupsByPValue_tiersByConfidenceAndSortsByAbsoluteImpactWithinTier() {
        fun singleComparisonGroup(
            category: ImpactCategory,
            deltaRecovery: Double?,
            confidence: ImpactConfidence,
            pValue: Double?,
        ) = ImpactAnalysisGroup(
            category = category,
            baselineLabel = "Base",
            buckets = listOf(
                ImpactBucket(id = "base", label = "Base", sampleCount = 10, isBaseline = true),
                ImpactBucket(
                    id = "comp",
                    label = "Comp",
                    sampleCount = if (pValue != null) 10 else 2,
                    deltaRecovery = deltaRecovery,
                    confidence = confidence,
                    pValue = pValue,
                ),
            ),
            pairedDaysCount = if (pValue != null) 20 else 12,
        )

        val strongBig = singleComparisonGroup(ImpactCategory.ALCOHOL, -22.0, ImpactConfidence.STRONG, 0.03)
        val strongSmall = singleComparisonGroup(ImpactCategory.ACTIVITY, 4.0, ImpactConfidence.STRONG, 0.001)
        val likelyHuge = singleComparisonGroup(ImpactCategory.CAFFEINE, -28.0, ImpactConfidence.LIKELY, 0.07)
        val noiseBig = singleComparisonGroup(ImpactCategory.PROTEIN, -15.0, ImpactConfidence.NOISE, 0.40)
        val noiseSmall = singleComparisonGroup(ImpactCategory.SLEEP_TIMING, 2.0, ImpactConfidence.NOISE, 0.20)
        val insufficient = singleComparisonGroup(ImpactCategory.HIGH_STRAIN, null, ImpactConfidence.INSUFFICIENT, null)

        val sorted = ImpactsCalculator.sortGroupsByPValue(
            listOf(insufficient, noiseSmall, likelyHuge, strongSmall, noiseBig, strongBig),
        )
        assertEquals(
            listOf(
                ImpactCategory.ALCOHOL,     // STRONG, |-22|
                ImpactCategory.ACTIVITY,    // STRONG, |+4|
                ImpactCategory.CAFFEINE,    // LIKELY, |-28|
                ImpactCategory.PROTEIN,     // NOISE, |-15|
                ImpactCategory.SLEEP_TIMING,// NOISE, |+2|
                ImpactCategory.HIGH_STRAIN, // INSUFFICIENT
            ),
            sorted.map { it.category },
        )
    }

    @Test
    fun sortHabitsByPValue_sortsByAbsoluteImpactWithinConfidenceTierForEachOutcome() {
        fun habit(
            id: Long,
            name: String,
            recDelta: Double,
            recP: Double,
            moodDelta: Double,
            moodP: Double,
            sysDelta: Double,
            bpP: Double,
        ) = HabitImpactResult(
            habit = HabitInfo(id, name, "YES_NO", "DAILY", false, "2026-10-01"),
            notCompletedBucket = ImpactBucket(id = "n$id", label = "Not Completed", sampleCount = 10, isBaseline = true),
            completedBucket = ImpactBucket(
                id = "y$id",
                label = "Completed",
                sampleCount = 10,
                deltaRecovery = recDelta,
                confidence = ImpactConfidence.STRONG,
                pValue = recP,
            ),
            moodOutcome = HabitMoodOutcome(
                notCompletedBucket = SameDayMoodBucket(id = "mn$id", label = "Not Completed", sampleCount = 10, isBaseline = true),
                completedBucket = SameDayMoodBucket(
                    id = "my$id",
                    label = "Completed",
                    sampleCount = 10,
                    deltaPleasantness = moodDelta,
                    confidence = ImpactConfidence.STRONG,
                    pValue = moodP,
                ),
            ),
            bpOutcome = HabitBpOutcome(
                notCompletedBucket = HabitBpBucket(id = "bn$id", label = "Not Completed", sampleCount = 10, isBaseline = true),
                completedBucket = HabitBpBucket(
                    id = "by$id",
                    label = "Completed",
                    sampleCount = 10,
                    deltaSystolic = sysDelta,
                    confidence = ImpactConfidence.STRONG,
                    pValue = bpP,
                ),
            ),
        )

        val h1 = habit(1L, "SmallRecBigMood", recDelta = 5.0, recP = 0.001, moodDelta = 1.4, moodP = 0.04, sysDelta = -3.0, bpP = 0.002)
        val h2 = habit(2L, "BigRecSmallMood", recDelta = -18.0, recP = 0.03, moodDelta = 0.3, moodP = 0.001, sysDelta = -11.0, bpP = 0.02)

        assertEquals(
            listOf("BigRecSmallMood", "SmallRecBigMood"),
            ImpactsCalculator.sortHabitsByPValue(listOf(h1, h2), HabitOutcomeMetric.RECOVERY).map { it.habit.name },
        )
        assertEquals(
            listOf("SmallRecBigMood", "BigRecSmallMood"),
            ImpactsCalculator.sortHabitsByPValue(listOf(h1, h2), HabitOutcomeMetric.MOOD).map { it.habit.name },
        )
        assertEquals(
            listOf("BigRecSmallMood", "SmallRecBigMood"),
            ImpactsCalculator.sortHabitsByPValue(listOf(h1, h2), HabitOutcomeMetric.BLOOD_PRESSURE).map { it.habit.name },
        )
    }

    @Test
    fun consecutiveShortSleep_separatesMetSingleAndBackToBackNights() {
        val base = LocalDate.of(2026, 10, 1)
        val days = buildList {
            // Alternating short/long gives 1-short nights; trailing block of short nights gives 2+ consecutive short nights.
            for (i in 0 until 20) {
                val mins = when {
                    i in 0..5 -> 480 // met
                    i in 6..11 -> 380 // 6 short nights in a row: i=6 (skip? prev is met -> 1 short), i=7..11 (2+ short)
                    i % 2 == 0 -> 470 // met
                    else -> 390 // 1 short (prev was met)
                }
                val rec = when {
                    mins >= 450 -> 80.0
                    i in 7..11 -> 48.0 // back-to-back short
                    else -> 64.0 // single short
                }
                add(
                    DailyMetricSnapshot(
                        dateIso = base.plusDays(i.toLong()).toString(),
                        sleepMinutes = mins,
                        recoveryScore = rec,
                    ),
                )
            }
        }
        val group = ImpactsCalculator.analyze(days, zone, sleepTargetMinutes = 450)
            .first { it.category == ImpactCategory.CONSECUTIVE_SHORT_SLEEP }
        val met = group.buckets.first { it.id == "cons_sleep_met" }
        val single = group.buckets.first { it.id == "cons_sleep_1" }
        val backToBack = group.buckets.first { it.id == "cons_sleep_2_plus" }

        assertTrue(met.isReady)
        assertTrue(single.isReady)
        assertTrue(backToBack.isReady)
        assertEquals(-16.0, single.deltaRecovery!!, 0.01)
        assertEquals(-32.0, backToBack.deltaRecovery!!, 0.01)
    }

    @Test
    fun consecutiveHighStrain_separatesNormalSingleAndBackToBackDays() {
        val base = LocalDate.of(2026, 10, 1)
        val strains = listOf(
            40.0, 40.0, 40.0, 40.0, 40.0, // normal days 0..4
            75.0, 40.0, 75.0, 40.0, 75.0, 40.0, 75.0, 40.0, 75.0, // single high (5,7,9,11,13)
            75.0, 75.0, 75.0, 75.0, 75.0, 75.0, // back-to-back high (14..19)
            40.0, // outcome day 20
        )
        val days = strains.mapIndexed { i, strain ->
            val prevStrain = if (i > 0) strains[i - 1] else 40.0
            val prevPrevStrain = if (i > 1) strains[i - 2] else 40.0
            val rec = when {
                prevStrain < 65.0 -> 78.0
                prevPrevStrain >= 65.0 -> 50.0
                else -> 64.0
            }
            DailyMetricSnapshot(
                dateIso = base.plusDays(i.toLong()).toString(),
                strainScore = strain,
                recoveryScore = rec,
            )
        }
        val group = ImpactsCalculator.analyze(days, zone)
            .first { it.category == ImpactCategory.CONSECUTIVE_HIGH_STRAIN }
        val normal = group.buckets.first { it.id == "cons_strain_normal" }
        val single = group.buckets.first { it.id == "cons_strain_1" }
        val backToBack = group.buckets.first { it.id == "cons_strain_2_plus" }

        assertTrue(normal.isReady)
        assertTrue(single.isReady)
        assertTrue(backToBack.isReady)
        assertEquals(-14.0, single.deltaRecovery!!, 0.01)
        assertEquals(-28.0, backToBack.deltaRecovery!!, 0.01)
    }

    @Test
    fun alcohol48hTail_requiresSoberDayDPlus1AndMeasuresDayDPlus2() {
        val base = LocalDate.of(2026, 10, 1)
        val days = mutableListOf<DailyMetricSnapshot>()
        // Pattern:
        // Days 0..6: all 0 drinks -> D+2 recovery = 80
        // Days 7, 10, 13, 16, 19: drink=3.0 followed by sober D+1 -> D+2 recovery = 62
        // Day 22: drink=3.0 followed by DRINKING D+1 (day 23=2.0) -> MUST be excluded from 48h tail!
        val drinkingOnD = setOf(7, 10, 13, 16, 19, 22, 23)
        for (i in 0..24) {
            val drinks = when {
                i == 23 -> 2.0
                i in drinkingOnD -> 3.0
                else -> 0.0
            }
            val rec = when (i) {
                9, 12, 15, 18, 21 -> 62.0 // D+2 after sober D+1 following drink on D
                24 -> 20.0 // contaminated by drinking on day 23 -> must be ignored
                else -> 80.0
            }
            days.add(
                DailyMetricSnapshot(
                    dateIso = base.plusDays(i.toLong()).toString(),
                    alcoholDrinks = drinks,
                    recoveryScore = rec,
                ),
            )
        }
        val group = ImpactsCalculator.analyze(days, zone, alcoholTrackingStartDate = base)
            .first { it.category == ImpactCategory.ALCOHOL_48H_TAIL }
        val zero = group.buckets.first { it.id == "alc48_zero" }
        val any = group.buckets.first { it.id == "alc48_any" }

        assertTrue(zero.isReady)
        assertTrue(any.isReady)
        assertEquals(5, any.sampleCount)
        assertEquals(62.0, any.avgRecovery!!, 0.01)
        assertEquals(-18.0, any.deltaRecovery!!, 0.01)
    }

    @Test
    fun workday_computesNextDayAndNightBeforeWorkImpacts() {
        val base = LocalDate.of(2026, 12, 1)
        val days = mutableListOf<DailyMetricSnapshot>()
        val workdays = mutableMapOf<String, Boolean>()
        // Days 0..4: days off (morning rec 82, sleep 480)
        // Days 5..9: workdays (morning rec 64, sleep 420)
        // Day 10: day off (morning rec 64 because Day 9 was a workday!)
        for (i in 0..10) {
            val d = base.plusDays(i.toLong())
            val isWork = i in 5..9
            workdays[d.toString()] = isWork
            days.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    recoveryScore = if (i in 0..4) 82.0 else 64.0,
                    sleepMinutes = if (isWork) 420 else 480,
                ),
            )
        }
        val groups = ImpactsCalculator.analyze(days, zone, workdaysByDate = workdays)
        val afterWork = groups.first { it.category == ImpactCategory.WORKDAY }
        val workBucket = afterWork.buckets.first { it.id == "wd_next_work" }
        assertTrue(workBucket.isReady)
        assertEquals(5, workBucket.sampleCount)
        assertEquals(64.0, workBucket.avgRecovery!!, 0.01)

        val nightBefore = groups.first { it.category == ImpactCategory.WORK_TOMORROW }
        val workMorning = nightBefore.buckets.first { it.id == "wd_eve_work" }
        assertTrue(workMorning.isReady)
        assertEquals(5, workMorning.sampleCount)
        assertEquals(-60.0, workMorning.deltaSleepMinutes!!, 0.01)
    }

    @Test
    fun workday_sameDayMoodAndConfounderFilter() {
        val base = LocalDate.of(2026, 12, 1)
        val days = mutableListOf<DailyMetricSnapshot>()
        val moods = mutableListOf<MoodDaySnapshot>()
        val workdays = mutableMapOf<String, Boolean>()
        for (i in 0..11) {
            val d = base.plusDays(i.toLong())
            val isWork = i >= 6
            workdays[d.toString()] = isWork
            days.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    steps = if (i % 2 == 0) 12_000L else 3_000L,
                    recoveryScore = 70.0,
                ),
            )
            moods.add(
                MoodDaySnapshot(
                    dateIso = d.toString(),
                    avgPleasantness = if (isWork) 3.2 else 4.8,
                    avgEnergy = if (isWork) 3.5 else 4.2,
                    checkInCount = 2,
                    dominantQuadrant = if (isWork) "LOW_UNPLEASANT" else "HIGH_PLEASANT",
                    lowPleasantnessCount = if (isWork) 1 else 0,
                ),
            )
        }
        val wdMood = ImpactsCalculator.analyzeWorkdayToSameDayMood(days, moods, workdays)
        assertNotNull(wdMood)
        assertEquals("Workday → Mood", wdMood!!.title)
        val workBucket = wdMood.buckets.first { it.id == "wd_mood_work" }
        assertTrue(workBucket.isReady)
        assertEquals(-1.6, workBucket.deltaPleasantness!!, 0.01)

        // WorkdayFilter.WORKDAYS keeps only days 6..11 (paired D->D+1: 6->7, 7->8, 8->9, 9->10, 10->11 = 5 pairs)
        val filteredActivity = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            workdaysByDate = workdays,
            workdayFilter = WorkdayFilter.WORKDAYS,
        ).first { it.category == ImpactCategory.ACTIVITY }
        assertEquals(5, filteredActivity.pairedDaysCount)

        // Workday card itself is NEVER filtered out by WorkdayFilter.WORKDAYS
        val filteredWorkday = ImpactsCalculator.analyze(
            days = days,
            zoneId = zone,
            workdaysByDate = workdays,
            workdayFilter = WorkdayFilter.WORKDAYS,
        ).first { it.category == ImpactCategory.WORKDAY }
        assertEquals(11, filteredWorkday.pairedDaysCount)
    }
}
