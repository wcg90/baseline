package com.baseline.app.data.health

import androidx.health.connect.client.records.SleepSessionRecord
import com.baseline.app.domain.LogicalClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SleepAggregationTest {

    private val zone = ZoneId.of("America/New_York")

    private fun instant(date: LocalDate, hour: Int, minute: Int = 0) =
        date.atTime(LocalTime.of(hour, minute)).atZone(zone).toInstant()

    @Test
    fun overnightSessionCrossing4AmCutoff_usesFullStartToEndWindowOnWakeDate() {
        val wakeDate = LocalDate.of(2026, 12, 20)
        val bedStart = instant(wakeDate.minusDays(1), 23, 0) // 11:00 PM Dec 19
        val wakeEnd = instant(wakeDate, 7, 0) // 7:00 AM Dec 20
        val cutoffStart = LogicalClock.logicalDayWindow(wakeDate, zone, cutoffHour = 4).first

        // Read start widened by 12 hours must include the 11:00 PM bedtime prior to 4:00 AM cutoff.
        val widenedReadStart = SleepAggregationHelper.widenReadStart(cutoffStart)
        assertTrue(
            "Expected widened readStart ($widenedReadStart) <= bedStart ($bedStart)",
            !widenedReadStart.isAfter(bedStart),
        )

        val session = SleepSessionSpan(startTime = bedStart, endTime = wakeEnd)
        val grouped = SleepAggregationHelper.groupByWakeDate(
            sessions = listOf(session),
            zoneId = zone,
            cutoffHour = 4,
        )

        // Attributed to wakeDate (Dec 20), not bedtime date (Dec 19).
        assertEquals(listOf(wakeDate), grouped.keys.toList())

        val window = SleepAggregationHelper.aggregateWindow(grouped.getValue(wakeDate))
        assertNotNull(window)
        assertEquals(bedStart, window!!.first)
        assertEquals(wakeEnd, window.second)
        // Must span the full 8 hours (480 min), NOT clipped to 4:00 AM -> 7:00 AM (180 min).
        assertEquals(480L, Duration.between(window.first, window.second).toMinutes())
        assertTrue(window.first.isBefore(cutoffStart))
    }

    @Test
    fun aggregateWindow_returnsNullWhenNoSessions() {
        assertNull(SleepAggregationHelper.aggregateWindow(emptyList()))
    }

    @Test
    fun fallbackDuration_prefersNonAwakeStagesOverTotalSessionDuration() {
        val wakeDate = LocalDate.of(2026, 12, 20)
        val s0 = instant(wakeDate.minusDays(1), 23, 0)
        val s1 = instant(wakeDate, 1, 0) // 2h light
        val s2 = instant(wakeDate, 1, 30) // 30m awake (excluded)
        val s3 = instant(wakeDate, 3, 30) // 2h deep
        val s4 = instant(wakeDate, 4, 0) // 30m awake in bed (excluded)
        val s5 = instant(wakeDate, 6, 45) // 2h 45m REM
        val s6 = instant(wakeDate, 7, 0) // 15m out of bed (excluded)

        val session = SleepSessionSpan(
            startTime = s0,
            endTime = s6, // 8h total wall clock
            stages = listOf(
                SleepStageSpan(s0, s1, SleepSessionRecord.STAGE_TYPE_LIGHT),
                SleepStageSpan(s1, s2, SleepSessionRecord.STAGE_TYPE_AWAKE),
                SleepStageSpan(s2, s3, SleepSessionRecord.STAGE_TYPE_DEEP),
                SleepStageSpan(s3, s4, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED),
                SleepStageSpan(s4, s5, SleepSessionRecord.STAGE_TYPE_REM),
                SleepStageSpan(s5, s6, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED),
            ),
        )

        // Expected non-awake sum: 120 + 120 + 165 = 405 min (6h 45m), not 480 min.
        assertEquals(405, SleepAggregationHelper.fallbackDurationMinutes(session))
    }

    @Test
    fun fallbackDuration_usesTotalDurationWhenStagesAbsent() {
        val wakeDate = LocalDate.of(2026, 12, 20)
        val session = SleepSessionSpan(
            startTime = instant(wakeDate.minusDays(1), 23, 0),
            endTime = instant(wakeDate, 7, 0),
            stages = emptyList(),
        )
        assertEquals(480, SleepAggregationHelper.fallbackDurationMinutes(session))
    }

    @Test
    fun aggregateWindow_spansMultipleSessionsSameWakeDate() {
        val wakeDate = LocalDate.of(2026, 12, 20)
        val overnight = SleepSessionSpan(
            startTime = instant(wakeDate.minusDays(1), 23, 15),
            endTime = instant(wakeDate, 6, 30),
        )
        val nap = SleepSessionSpan(
            startTime = instant(wakeDate, 14, 0),
            endTime = instant(wakeDate, 14, 45),
        )
        val grouped = SleepAggregationHelper.groupByWakeDate(
            sessions = listOf(overnight, nap),
            zoneId = zone,
            cutoffHour = 4,
        )
        val window = SleepAggregationHelper.aggregateWindow(grouped.getValue(wakeDate))!!
        assertEquals(overnight.startTime, window.first)
        assertEquals(nap.endTime, window.second)
    }
}
