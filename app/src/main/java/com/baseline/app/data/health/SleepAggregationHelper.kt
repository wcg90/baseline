package com.baseline.app.data.health

import androidx.health.connect.client.records.SleepSessionRecord
import com.baseline.app.domain.LogicalClock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SleepStageSpan(
    val startTime: Instant,
    val endTime: Instant,
    val stageType: Int,
)

data class SleepSessionSpan(
    val startTime: Instant,
    val endTime: Instant,
    val stages: List<SleepStageSpan> = emptyList(),
)

/**
 * Pure Kotlin helpers for Health Connect sleep windowing and fallback duration calculation.
 */
object SleepAggregationHelper {
    const val READ_LOOKBACK_HOURS = 12L

    private val AWAKE_STAGE_TYPES: Set<Int> = setOf(
        SleepSessionRecord.STAGE_TYPE_AWAKE,
        SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
        SleepSessionRecord.STAGE_TYPE_OUT_OF_BED,
    )

    /**
     * Widens the initial record query start so overnight sessions beginning the evening
     * before [rangeStart] (e.g., 11:00 PM prior to a 4:00 AM cutoff) are always included.
     */
    fun widenReadStart(rangeStart: Instant): Instant {
        return rangeStart.minus(Duration.ofHours(READ_LOOKBACK_HOURS))
    }

    /**
     * Groups sleep sessions by their wake date using [LogicalClock.logicalDate].
     */
    fun groupByWakeDate(
        sessions: List<SleepSessionSpan>,
        zoneId: ZoneId,
        cutoffHour: Int,
    ): Map<LocalDate, List<SleepSessionSpan>> {
        return sessions.groupBy { LogicalClock.logicalDate(it.endTime, zoneId, cutoffHour) }
    }

    /**
     * Computes the exact aggregation bounds covering all [sessions] for a wake date,
     * preventing truncation at the logical-day cutoff boundary.
     * Returns null when [sessions] is empty so callers skip querying Health Connect.
     */
    fun aggregateWindow(sessions: List<SleepSessionSpan>): Pair<Instant, Instant>? {
        if (sessions.isEmpty()) return null
        val start = sessions.minOf { it.startTime }
        val end = sessions.maxOf { it.endTime }
        return if (end.isAfter(start)) start to end else null
    }

    /**
     * Fallback duration for a single session when Health Connect aggregation returns null.
     * Prefers the sum of non-awake [SleepStageSpan] durations when stages are present;
     * otherwise falls back to total session duration.
     */
    fun fallbackDurationMinutes(session: SleepSessionSpan): Int {
        if (session.stages.isNotEmpty()) {
            val nonAwakeMinutes = session.stages
                .filter { it.stageType !in AWAKE_STAGE_TYPES }
                .sumOf { stage ->
                    Duration.between(stage.startTime, stage.endTime)
                        .toMillis()
                        .coerceAtLeast(0L)
                } / 60_000L
            if (nonAwakeMinutes > 0L) {
                return nonAwakeMinutes.toInt()
            }
        }
        return Duration.between(session.startTime, session.endTime)
            .toMinutes()
            .coerceAtLeast(0L)
            .toInt()
    }

    /**
     * Picks the longest session's fallback duration for a wake date to avoid
     * double-counting overlapping multi-source records.
     */
    fun fallbackDurationMinutes(sessions: List<SleepSessionSpan>): Int? {
        return sessions.maxOfOrNull(::fallbackDurationMinutes)?.takeIf { it > 0 }
    }
}
