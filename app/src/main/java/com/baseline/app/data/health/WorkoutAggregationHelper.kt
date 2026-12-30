package com.baseline.app.data.health

import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.domain.LogicalClock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class WorkoutSpan(
    val startTime: Instant,
    val endTime: Instant,
    val packageName: String,
)

data class MergedWorkoutInterval(
    val startTime: Instant,
    val endTime: Instant,
)

data class DailyWorkoutSummary(
    val workoutCount: Int,
    val workoutMinutes: Int,
)

/**
 * Pure-Kotlin helpers for workout source filtering and overlapping-interval merging.
 */
object WorkoutAggregationHelper {

    /**
     * Merges strictly overlapping `(startTime, endTime)` intervals.
     * Back-to-back intervals where `next.startTime == current.endTime` stay distinct sessions.
     * Zero- or negative-duration spans are ignored.
     */
    fun mergeOverlappingIntervals(spans: List<WorkoutSpan>): List<MergedWorkoutInterval> {
        val valid = spans
            .filter { it.endTime.isAfter(it.startTime) }
            .sortedWith(compareBy<WorkoutSpan>({ it.startTime }, { it.endTime }))
        if (valid.isEmpty()) return emptyList()

        val merged = ArrayList<MergedWorkoutInterval>(valid.size)
        var currentStart = valid[0].startTime
        var currentEnd = valid[0].endTime

        for (i in 1 until valid.size) {
            val next = valid[i]
            if (next.startTime.isBefore(currentEnd)) {
                if (next.endTime.isAfter(currentEnd)) {
                    currentEnd = next.endTime
                }
            } else {
                merged.add(MergedWorkoutInterval(currentStart, currentEnd))
                currentStart = next.startTime
                currentEnd = next.endTime
            }
        }
        merged.add(MergedWorkoutInterval(currentStart, currentEnd))
        return merged
    }

    /**
     * Applies single-source selection, merges overlapping intervals across the whole range,
     * and maps each logical date to the merged intervals that overlap that logical day window.
     */
    fun mergedIntervalsByDate(
        spans: List<WorkoutSpan>,
        preferredPackage: String?,
        zoneId: ZoneId,
        cutoffHour: Int,
    ): Map<LocalDate, List<MergedWorkoutInterval>> {
        val valid = spans.filter { it.endTime.isAfter(it.startTime) }
        if (valid.isEmpty()) return emptyMap()

        val selected = HealthSourceSelector.filterPrimaryPerDateSingleSource(
            items = valid,
            category = MetricSourceCategory.WORKOUTS,
            preferredPackage = preferredPackage,
            packageOf = { it.packageName },
            dateOf = { LogicalClock.logicalDate(it.startTime, zoneId, cutoffHour) },
        ).values.flatten()
        if (selected.isEmpty()) return emptyMap()

        val merged = mergeOverlappingIntervals(selected)
        val byDate = LinkedHashMap<LocalDate, MutableList<MergedWorkoutInterval>>()
        for (interval in merged) {
            val startDate = LogicalClock.logicalDate(interval.startTime, zoneId, cutoffHour)
            val endDate = LogicalClock.logicalDate(
                interval.endTime.minusMillis(1),
                zoneId,
                cutoffHour,
            )
            var cursor = startDate
            while (!cursor.isAfter(endDate)) {
                byDate.getOrPut(cursor) { mutableListOf() }.add(interval)
                cursor = cursor.plusDays(1)
            }
        }
        return byDate
    }

    /**
     * Applies single-source selection (explicit [preferredPackage] or deterministic fallback),
     * merges overlapping intervals across the whole range, and aggregates per logical date.
     */
    fun aggregateByDate(
        spans: List<WorkoutSpan>,
        preferredPackage: String?,
        zoneId: ZoneId,
        cutoffHour: Int,
    ): Map<LocalDate, DailyWorkoutSummary> {
        val valid = spans.filter { it.endTime.isAfter(it.startTime) }
        if (valid.isEmpty()) return emptyMap()

        val selected = HealthSourceSelector.filterPrimaryPerDateSingleSource(
            items = valid,
            category = MetricSourceCategory.WORKOUTS,
            preferredPackage = preferredPackage,
            packageOf = { it.packageName },
            dateOf = { LogicalClock.logicalDate(it.startTime, zoneId, cutoffHour) },
        ).values.flatten()
        if (selected.isEmpty()) return emptyMap()

        return mergeOverlappingIntervals(selected)
            .groupBy { LogicalClock.logicalDate(it.startTime, zoneId, cutoffHour) }
            .mapValues { (_, intervals) ->
                DailyWorkoutSummary(
                    workoutCount = intervals.size,
                    workoutMinutes = intervals.sumOf {
                        Duration.between(it.startTime, it.endTime).toMinutes().toInt().coerceAtLeast(0)
                    },
                )
            }
    }
}
