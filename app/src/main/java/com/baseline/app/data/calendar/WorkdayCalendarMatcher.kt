package com.baseline.app.data.calendar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEventInstance(
    val calendarId: String,
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val declinedOrCanceled: Boolean = false,
)

data class ResolvedCalendarWorkdays(
    val earliestAnchorDate: LocalDate?,
    val daysByDate: Map<LocalDate, Boolean>,
)

/**
 * Pure Kotlin/JVM calendar event matcher for workday detection.
 * Handles whole-word keyword matching, UTC all-day timezone boundaries,
 * exclusion overrides, and earliest-anchor cache boundary protection.
 */
object WorkdayCalendarMatcher {

    fun parseKeywords(raw: String): List<String> = raw
        .split(',', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    fun matchesAnyKeyword(title: String, keywords: List<String>): Boolean {
        if (title.isBlank() || keywords.isEmpty()) return false
        return keywords.any { kw ->
            val pattern = Regex("(?i)(?:^|[^\\p{L}\\p{N}_])${Regex.escape(kw)}(?:$|[^\\p{L}\\p{N}_])")
            pattern.containsMatchIn(title)
        }
    }

    /**
     * Expands a calendar event instance into the local dates it occupies.
     *
     * CRITICAL: Android's CalendarContract stores ALL_DAY=1 events in UTC midnight boundaries.
     * Always convert all-day timestamps using [ZoneOffset.UTC] to avoid shifting dates in negative
     * or positive timezone offsets (e.g. America/New_York or Asia/Tokyo).
     */
    fun expandEventDates(
        instance: CalendarEventInstance,
        zoneId: ZoneId,
    ): List<LocalDate> {
        return if (instance.allDay) {
            val startDate = Instant.ofEpochMilli(instance.beginMs)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
            val endExclusive = Instant.ofEpochMilli(instance.endMs)
                .atZone(ZoneOffset.UTC)
                .toLocalDate()
            if (!endExclusive.isAfter(startDate)) {
                listOf(startDate)
            } else {
                buildList {
                    var cursor = startDate
                    while (cursor.isBefore(endExclusive)) {
                        add(cursor)
                        cursor = cursor.plusDays(1)
                    }
                }
            }
        } else {
            val startDate = Instant.ofEpochMilli(instance.beginMs)
                .atZone(zoneId)
                .toLocalDate()
            val adjustedEndMs = (instance.endMs - 1L).coerceAtLeast(instance.beginMs)
            val endDate = Instant.ofEpochMilli(adjustedEndMs)
                .atZone(zoneId)
                .toLocalDate()
            if (endDate.isBefore(startDate)) {
                listOf(startDate)
            } else {
                buildList {
                    var cursor = startDate
                    while (!cursor.isAfter(endDate)) {
                        add(cursor)
                        cursor = cursor.plusDays(1)
                    }
                }
            }
        }
    }

    fun resolve(
        instances: List<CalendarEventInstance>,
        startDate: LocalDate,
        endDate: LocalDate,
        workKeywords: List<String>,
        excludeKeywords: List<String>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ResolvedCalendarWorkdays {
        if (endDate.isBefore(startDate)) {
            return ResolvedCalendarWorkdays(earliestAnchorDate = null, daysByDate = emptyMap())
        }

        var earliestAnchor: LocalDate? = null
        val workDates = HashSet<LocalDate>()
        val excludedDates = HashSet<LocalDate>()

        for (instance in instances) {
            if (instance.declinedOrCanceled) continue
            val expanded = expandEventDates(instance, zoneId)
            val isExcluded = matchesAnyKeyword(instance.title, excludeKeywords)
            val isWork = matchesAnyKeyword(instance.title, workKeywords)

            for (date in expanded) {
                if (date.isBefore(startDate) || date.isAfter(endDate)) continue
                if (earliestAnchor == null || date.isBefore(earliestAnchor)) {
                    earliestAnchor = date
                }
                if (isExcluded) {
                    excludedDates.add(date)
                } else if (isWork) {
                    workDates.add(date)
                }
            }
        }

        val anchor = earliestAnchor ?: return ResolvedCalendarWorkdays(
            earliestAnchorDate = null,
            daysByDate = emptyMap(),
        )

        val resolved = LinkedHashMap<LocalDate, Boolean>()
        var cursor = anchor
        while (!cursor.isAfter(endDate)) {
            resolved[cursor] = (cursor in workDates) && (cursor !in excludedDates)
            cursor = cursor.plusDays(1)
        }

        return ResolvedCalendarWorkdays(
            earliestAnchorDate = anchor,
            daysByDate = resolved,
        )
    }
}
