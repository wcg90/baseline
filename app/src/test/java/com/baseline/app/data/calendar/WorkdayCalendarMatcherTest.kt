package com.baseline.app.data.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class WorkdayCalendarMatcherTest {

    private val nyZone = ZoneId.of("America/New_York")
    private val tokyoZone = ZoneId.of("Asia/Tokyo")

    private fun utcMidnight(date: LocalDate): Long =
        date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun localTimeMs(date: LocalDate, hour: Int, minute: Int, zone: ZoneId): Long =
        date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun keywordMatching_wholeWordPreventsFalsePositives() {
        val workKw = WorkdayCalendarMatcher.parseKeywords("Work")
        assertTrue(WorkdayCalendarMatcher.matchesAnyKeyword("Work", workKw))
        assertTrue(WorkdayCalendarMatcher.matchesAnyKeyword("Work (Remote)", workKw))
        assertTrue(WorkdayCalendarMatcher.matchesAnyKeyword("work", workKw))
        assertFalse(WorkdayCalendarMatcher.matchesAnyKeyword("Workout", workKw))
        assertFalse(WorkdayCalendarMatcher.matchesAnyKeyword("Networking", workKw))

        val excludeKw = WorkdayCalendarMatcher.parseKeywords("Time Off, PTO, Vacation, OOO, Out of Office, Holiday, Sick")
        assertTrue(
            WorkdayCalendarMatcher.matchesAnyKeyword(
                "Time Off[Paid Time Off] William Clemens Gentry, Jr.. Hours: 8.00",
                excludeKw,
            ),
        )
        assertTrue(WorkdayCalendarMatcher.matchesAnyKeyword("PTO", excludeKw))
        assertTrue(WorkdayCalendarMatcher.matchesAnyKeyword("OOO - dentist", excludeKw))
        assertFalse(WorkdayCalendarMatcher.matchesAnyKeyword("Laptop pickup", excludeKw))
        assertFalse(WorkdayCalendarMatcher.matchesAnyKeyword("Smoothie run", excludeKw))
    }

    @Test
    fun allDayEvents_useUtcDatesAcrossTimezones() {
        val jan15 = LocalDate.of(2027, 1, 15)
        val instance = CalendarEventInstance(
            calendarId = "1",
            title = "Time Off[Paid Time Off] William Clemens Gentry, Jr.. Hours: 8.00",
            beginMs = utcMidnight(jan15),
            endMs = utcMidnight(jan15.plusDays(1)),
            allDay = true,
        )
        assertEquals(listOf(jan15), WorkdayCalendarMatcher.expandEventDates(instance, nyZone))
        assertEquals(listOf(jan15), WorkdayCalendarMatcher.expandEventDates(instance, tokyoZone))
    }

    @Test
    fun resolve_excludeOverridesWorkAndMultiDayAllDaySpansAllDays() {
        val mon = LocalDate.of(2027, 1, 4)
        val tue = mon.plusDays(1)
        val wed = mon.plusDays(2)
        val thu = mon.plusDays(3)
        val fri = mon.plusDays(4)
        val sat = mon.plusDays(5)
        val sun = mon.plusDays(6)

        val instances = listOf(
            // Mon-Fri 9-6 Work blocks
            CalendarEventInstance("1", "Work", localTimeMs(mon, 9, 0, nyZone), localTimeMs(mon, 18, 0, nyZone), false),
            CalendarEventInstance("1", "Work", localTimeMs(tue, 9, 0, nyZone), localTimeMs(tue, 18, 0, nyZone), false),
            CalendarEventInstance("1", "Work", localTimeMs(wed, 9, 0, nyZone), localTimeMs(wed, 18, 0, nyZone), false),
            CalendarEventInstance("1", "Work", localTimeMs(thu, 9, 0, nyZone), localTimeMs(thu, 18, 0, nyZone), false),
            CalendarEventInstance("1", "Work", localTimeMs(fri, 10, 0, nyZone), localTimeMs(fri, 18, 0, nyZone), false),
            // Multi-day all-day PTO covering Wed & Thu
            CalendarEventInstance("2", "Time Off[Paid Time Off] William Clemens Gentry, Jr.. Hours: 16.00", utcMidnight(wed), utcMidnight(fri), true),
            // Non-work event on Saturday
            CalendarEventInstance("1", "Workout", localTimeMs(sat, 10, 0, nyZone), localTimeMs(sat, 11, 0, nyZone), false),
        )

        val resolved = WorkdayCalendarMatcher.resolve(
            instances = instances,
            startDate = mon.minusDays(2),
            endDate = sun,
            workKeywords = WorkdayCalendarMatcher.parseKeywords("Work"),
            excludeKeywords = WorkdayCalendarMatcher.parseKeywords("Time Off, PTO"),
            zoneId = nyZone,
        )

        // Earliest anchor is Monday (no events on prior Sat/Sun -> omitted)
        assertEquals(mon, resolved.earliestAnchorDate)
        assertNull(resolved.daysByDate[mon.minusDays(1)])
        assertEquals(true, resolved.daysByDate[mon])
        assertEquals(true, resolved.daysByDate[tue])
        assertEquals(false, resolved.daysByDate[wed])
        assertEquals(false, resolved.daysByDate[thu])
        assertEquals(true, resolved.daysByDate[fri])
        assertEquals(false, resolved.daysByDate[sat])
        assertEquals(false, resolved.daysByDate[sun])
    }

    @Test
    fun resolve_ignoresDeclinedAndCanceledEvents() {
        val mon = LocalDate.of(2027, 1, 4)
        val instances = listOf(
            CalendarEventInstance("1", "Work", localTimeMs(mon, 9, 0, nyZone), localTimeMs(mon, 17, 0, nyZone), false, declinedOrCanceled = true),
            CalendarEventInstance("1", "Dinner", localTimeMs(mon.plusDays(1), 19, 0, nyZone), localTimeMs(mon.plusDays(1), 21, 0, nyZone), false),
        )
        val resolved = WorkdayCalendarMatcher.resolve(
            instances = instances,
            startDate = mon,
            endDate = mon.plusDays(1),
            workKeywords = listOf("Work"),
            excludeKeywords = listOf("PTO"),
            zoneId = nyZone,
        )
        assertEquals(mon.plusDays(1), resolved.earliestAnchorDate)
        assertNull(resolved.daysByDate[mon])
        assertEquals(false, resolved.daysByDate[mon.plusDays(1)])
    }
}
