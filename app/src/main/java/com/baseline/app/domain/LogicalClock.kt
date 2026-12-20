package com.baseline.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object LogicalClock {
    const val DEFAULT_CUTOFF_HOUR = 4

    fun logicalDate(dateTime: LocalDateTime, cutoffHour: Int = DEFAULT_CUTOFF_HOUR): LocalDate {
        val clampedCutoff = cutoffHour.coerceIn(0, 12)
        return if (dateTime.hour < clampedCutoff) {
            dateTime.toLocalDate().minusDays(1)
        } else {
            dateTime.toLocalDate()
        }
    }

    fun logicalDate(
        instant: Instant,
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR,
    ): LocalDate {
        return logicalDate(instant.atZone(zoneId).toLocalDateTime(), cutoffHour)
    }

    fun logicalDayWindow(
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault(),
        cutoffHour: Int = DEFAULT_CUTOFF_HOUR,
    ): Pair<Instant, Instant> {
        val clampedCutoff = cutoffHour.coerceIn(0, 12)
        val cutoffTime = LocalTime.of(clampedCutoff, 0)
        val start = date.atTime(cutoffTime).atZone(zoneId).toInstant()
        val end = date.plusDays(1).atTime(cutoffTime).atZone(zoneId).toInstant()
        return start to end
    }
}
