package com.baseline.app.data.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MovementRhythmHelperTest {
    private val zone: ZoneId = ZoneId.of("America/New_York")
    private val date: LocalDate = LocalDate.of(2026, 6, 15)

    private fun instantAt(day: LocalDate, hour: Int, minute: Int = 0): Instant =
        day.atTime(hour, minute).atZone(zone).toInstant()

    @Test
    fun emptyDayReturnsNull() {
        val summary = MovementRhythmHelper.summarizeDay(
            date = date,
            halfHourSteps48 = IntArray(48),
            workoutIntervals = emptyList(),
            sleepEndEpochMs = null,
            nowInstant = instantAt(date.plusDays(1), 9, 0),
            zoneId = zone,
            cutoffHour = 4,
        )
        assertNull(summary)
    }

    @Test
    fun aggregatesHalfHourBucketsAndCountsActiveHours() {
        val slots = IntArray(48)
        // 8:00-9:00 -> 120 + 130 = 250 (active)
        slots[8 * 2] = 120
        slots[8 * 2 + 1] = 130
        // 10:00-11:00 -> 200 (inactive at 250, active at 200)
        slots[10 * 2] = 200
        // 12:00-13:00 -> 600 (active)
        slots[12 * 2] = 600
        // 16:00-17:00 -> 300 (active)
        slots[16 * 2 + 1] = 300

        val summary = MovementRhythmHelper.summarizeDay(
            date = date,
            halfHourSteps48 = slots,
            workoutIntervals = emptyList(),
            sleepEndEpochMs = instantAt(date, 7, 30).toEpochMilli(),
            nowInstant = instantAt(date.plusDays(1), 10, 0),
            zoneId = zone,
            cutoffHour = 4,
            activeHourStepThreshold = 250,
        )

        assertNotNull(summary)
        assertEquals(3, summary!!.activeHours)
        assertEquals(250, summary.hourlySteps[8])
        assertEquals(200, summary.hourlySteps[10])
        assertEquals(600, summary.hourlySteps[12])
        assertEquals(300, summary.hourlySteps[16])
        assertEquals(0, summary.hourlyWorkoutMask)
        // Longest sit between 12:30 and 16:30 -> 8 half-hour slots = 240 min
        assertEquals(240, summary.longestSedentaryMinutes)
    }

    @Test
    fun workoutOverlapCreditsZeroStepHourWhenAtLeastFiveMinutes() {
        val slots = IntArray(48)
        slots[9 * 2] = 300 // 1 step-active hour

        val workouts = listOf(
            // 11:10-11:50 (40 min indoor cycling) -> credits hour 11
            MergedWorkoutInterval(instantAt(date, 11, 10), instantAt(date, 11, 50)),
            // 14:00-14:04 (4 min) -> too short, does NOT credit hour 14
            MergedWorkoutInterval(instantAt(date, 14, 0), instantAt(date, 14, 4)),
        )

        val summary = MovementRhythmHelper.summarizeDay(
            date = date,
            halfHourSteps48 = slots,
            workoutIntervals = workouts,
            sleepEndEpochMs = instantAt(date, 8, 0).toEpochMilli(),
            nowInstant = instantAt(date.plusDays(1), 9, 0),
            zoneId = zone,
            cutoffHour = 4,
        )!!

        assertEquals(2, summary.activeHours)
        assertTrue((summary.hourlyWorkoutMask and (1 shl 11)) != 0)
        assertEquals(0, summary.hourlyWorkoutMask and (1 shl 14))
    }

    @Test
    fun todaySedentaryStretchCapsAtCurrentTime() {
        val slots = IntArray(48)
        slots[8 * 2] = 400 // active 8:00-8:30

        val summary = MovementRhythmHelper.summarizeDay(
            date = date,
            halfHourSteps48 = slots,
            workoutIntervals = emptyList(),
            sleepEndEpochMs = instantAt(date, 7, 30).toEpochMilli(),
            nowInstant = instantAt(date, 11, 15), // current slot = 11:00
            zoneId = zone,
            cutoffHour = 4,
        )!!

        // Awake inactive slots from 8:30 to 11:00 -> 5 slots = 150 min
        assertEquals(150, summary.longestSedentaryMinutes)
    }

    @Test
    fun lumpSumMidnightSourceSuppressesSedentaryMinutes() {
        val slots = IntArray(48)
        slots[0] = 8500 // all steps dumped at midnight

        val summary = MovementRhythmHelper.summarizeDay(
            date = date,
            halfHourSteps48 = slots,
            workoutIntervals = emptyList(),
            sleepEndEpochMs = null,
            nowInstant = instantAt(date.plusDays(1), 9, 0),
            zoneId = zone,
            cutoffHour = 4,
        )!!

        assertEquals(1, summary.activeHours)
        assertNull(summary.longestSedentaryMinutes)
    }

    @Test
    fun csvRoundTripAndThresholdRecomputation() {
        val hourly = IntArray(24)
        hourly[8] = 160
        hourly[9] = 210
        hourly[10] = 260
        hourly[11] = 310
        val workoutMask = 1 shl 18 // 6 PM workout with 0 steps

        val csv = MovementRhythmHelper.encodeHourlyStepsCsv(hourly)
        val decoded = MovementRhythmHelper.decodeHourlyStepsCsv(csv)
        assertNotNull(decoded)
        assertTrue(hourly.contentEquals(decoded!!))

        assertEquals(5, MovementRhythmHelper.recomputeActiveHours(csv, workoutMask, 150))
        assertEquals(4, MovementRhythmHelper.recomputeActiveHours(csv, workoutMask, 200))
        assertEquals(3, MovementRhythmHelper.recomputeActiveHours(csv, workoutMask, 250))
        assertEquals(2, MovementRhythmHelper.recomputeActiveHours(csv, workoutMask, 300))
    }
}
