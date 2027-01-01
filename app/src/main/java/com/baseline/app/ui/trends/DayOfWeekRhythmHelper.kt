package com.baseline.app.ui.trends

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

enum class DayOfWeekMetric(val label: String) {
    RECOVERY("Recovery"),
    SLEEP("Sleep"),
    STRAIN("Strain"),
    ALCOHOL("Alcohol"),
    MOOD("Mood"),
}

data class DayOfWeekPoint(
    val dayOfWeek: DayOfWeek,
    val shortLabel: String,
    val average: Double?,
    val sampleCount: Int,
)

data class DayOfWeekRhythmSummary(
    val metric: DayOfWeekMetric,
    val points: List<DayOfWeekPoint>,
    val highestDay: DayOfWeekPoint?,
    val lowestDay: DayOfWeekPoint?,
    val overallAverage: Double?,
)

object DayOfWeekRhythmHelper {
    private val orderedDays = listOf(
        DayOfWeek.MONDAY to "Mon",
        DayOfWeek.TUESDAY to "Tue",
        DayOfWeek.WEDNESDAY to "Wed",
        DayOfWeek.THURSDAY to "Thu",
        DayOfWeek.FRIDAY to "Fri",
        DayOfWeek.SATURDAY to "Sat",
        DayOfWeek.SUNDAY to "Sun",
    )

    fun availableMetrics(
        days: List<DailyMetricSnapshot>,
        moodsByDate: Map<String, MoodDaySnapshot>,
        effectiveAlcoholStartDate: LocalDate?,
    ): List<DayOfWeekMetric> = DayOfWeekMetric.entries.filter { metric ->
        days.any { extract(metric, it, moodsByDate, effectiveAlcoholStartDate) != null }
    }

    fun compute(
        metric: DayOfWeekMetric,
        days: List<DailyMetricSnapshot>,
        moodsByDate: Map<String, MoodDaySnapshot>,
        effectiveAlcoholStartDate: LocalDate?,
    ): DayOfWeekRhythmSummary? {
        val valuesByDow = HashMap<DayOfWeek, MutableList<Double>>(7)
        val allValues = ArrayList<Double>()
        for (day in days) {
            val v = extract(metric, day, moodsByDate, effectiveAlcoholStartDate) ?: continue
            if (!v.isFinite()) continue
            valuesByDow.getOrPut(day.date.dayOfWeek) { mutableListOf() }.add(v)
            allValues.add(v)
        }
        if (allValues.isEmpty()) return null

        val points = orderedDays.map { (dow, label) ->
            val list = valuesByDow[dow].orEmpty()
            DayOfWeekPoint(
                dayOfWeek = dow,
                shortLabel = label,
                average = if (list.isNotEmpty()) list.average() else null,
                sampleCount = list.size,
            )
        }
        val populated = points.filter { it.average != null }
        val highest = populated.maxByOrNull { it.average!! }
        val lowest = populated.minByOrNull { it.average!! }
        return DayOfWeekRhythmSummary(
            metric = metric,
            points = points,
            highestDay = highest,
            lowestDay = lowest,
            overallAverage = allValues.average(),
        )
    }

    fun formatValue(metric: DayOfWeekMetric, value: Double): String = when (metric) {
        DayOfWeekMetric.RECOVERY -> "${value.roundToInt()}%"
        DayOfWeekMetric.SLEEP -> String.format(Locale.US, "%.1fh", value)
        DayOfWeekMetric.STRAIN -> "${value.roundToInt()}"
        DayOfWeekMetric.ALCOHOL -> String.format(Locale.US, "%.1f dr", value)
        DayOfWeekMetric.MOOD -> String.format(Locale.US, "%.1f", value)
    }

    private fun extract(
        metric: DayOfWeekMetric,
        day: DailyMetricSnapshot,
        moodsByDate: Map<String, MoodDaySnapshot>,
        effectiveAlcoholStartDate: LocalDate?,
    ): Double? = when (metric) {
        DayOfWeekMetric.RECOVERY -> day.recoveryScore
        DayOfWeekMetric.SLEEP -> day.sleepMinutes?.takeIf { it > 0 }?.let { it / 60.0 }
        DayOfWeekMetric.STRAIN -> day.strainScore
        DayOfWeekMetric.ALCOHOL -> AlcoholTrackingPolicy.effectiveAlcoholDrinks(day, effectiveAlcoholStartDate)
        DayOfWeekMetric.MOOD -> moodsByDate[day.dateIso]?.avgPleasantness
    }
}
