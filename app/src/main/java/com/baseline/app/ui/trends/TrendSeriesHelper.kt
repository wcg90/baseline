package com.baseline.app.ui.trends

import com.baseline.app.domain.model.DailyMetricSnapshot

data class SeriesPoint(
    val index: Int,
    val value: Double,
)

/**
 * Pads missing calendar dates inside `[maxOf(first, last - (rangeDays - 1)), last]`
 * with empty snapshots so charts and line paths never collapse across untracked days.
 */
fun buildCalendarWindow(
    sortedDays: List<DailyMetricSnapshot>,
    rangeDays: Int,
): List<DailyMetricSnapshot> {
    if (sortedDays.isEmpty() || rangeDays <= 0) return emptyList()
    val byDate = sortedDays.associateBy { it.date }
    val lastDate = sortedDays.maxOf { it.date }
    val earliest = sortedDays.minOf { it.date }
    val minAllowed = lastDate.minusDays((rangeDays - 1).toLong())
    val firstDate = if (earliest.isAfter(minAllowed)) earliest else minAllowed
    return generateSequence(firstDate) { d ->
        d.plusDays(1).takeIf { !it.isAfter(lastDate) }
    }.map { date ->
        byDate[date] ?: DailyMetricSnapshot(dateIso = date.toString())
    }.toList()
}

/**
 * Splits a nullable series into contiguous finite runs, breaking on `null` or non-finite values
 * while preserving explicit `0.0` values and keeping isolated points as 1-element runs.
 */
fun splitNonNullRuns(values: List<Double?>): List<List<SeriesPoint>> {
    val runs = mutableListOf<List<SeriesPoint>>()
    var current = mutableListOf<SeriesPoint>()
    values.forEachIndexed { idx, value ->
        if (value != null && value.isFinite()) {
            current.add(SeriesPoint(index = idx, value = value))
        } else if (current.isNotEmpty()) {
            runs.add(current)
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) {
        runs.add(current)
    }
    return runs
}

/**
 * Computes padded Y-axis bounds for Compare Any 2 charts.
 * Clamps non-negative metrics at `0.0` and maps all-`0.0` series to `0.0 to 1.0`.
 */
fun computeCompareAxisBounds(
    nonNullValues: List<Double>,
    allowNegative: Boolean = false,
): Pair<Double, Double> {
    if (nonNullValues.isEmpty()) return 0.0 to 1.0
    val minVal = nonNullValues.minOrNull()!!
    val maxVal = nonNullValues.maxOrNull()!!
    if (!allowNegative && minVal == 0.0 && maxVal == 0.0) {
        return 0.0 to 1.0
    }
    val pad = ((maxVal - minVal) * 0.1).coerceAtLeast(0.5)
    val lower = if (allowNegative) minVal - pad else (minVal - pad).coerceAtLeast(0.0)
    val upper = maxVal + pad
    return lower to upper
}
