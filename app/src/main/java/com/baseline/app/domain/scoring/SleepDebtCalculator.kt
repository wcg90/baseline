package com.baseline.app.domain.scoring

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.SleepDebtSummary
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object SleepDebtCalculator {
    const val DEFAULT_TARGET_MINUTES = 450 // 7h 30m
    private const val MINUTES_PER_DAY = 1440.0

    fun compute(
        recentDays: List<DailyMetricSnapshot>,
        targetMinutes: Int = DEFAULT_TARGET_MINUTES,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): SleepDebtSummary {
        val last7 = recentDays
            .sortedBy { it.date }
            .takeLast(7)

        val sleepDurations = last7.mapNotNull { it.sleepMinutes?.takeIf { m -> m > 0 } }
        val debtMinutes7d = sleepDurations.sumOf { targetMinutes - it }
        val avgSleepMinutes7d = if (sleepDurations.isNotEmpty()) {
            sleepDurations.average().roundToInt()
        } else {
            null
        }

        val bedtimeMinutes = last7.mapNotNull { day ->
            day.sleepStartEpochMs?.let { epochToMinuteOfDay(it, zoneId) }
        }
        val wakeMinutes = last7.mapNotNull { day ->
            day.sleepEndEpochMs?.let { epochToMinuteOfDay(it, zoneId) }
        }

        val bedtimeStdDev = circularStdDevMinutes(bedtimeMinutes)
        val wakeTimeStdDev = circularStdDevMinutes(wakeMinutes)

        val consistencyScore = when {
            bedtimeStdDev != null && wakeTimeStdDev != null -> {
                val avgSd = (bedtimeStdDev + wakeTimeStdDev) / 2.0
                // 0 min SD -> 100, 90 min SD -> ~40, 150 min SD -> 0
                (100.0 - (avgSd / 1.5)).roundToInt().coerceIn(0, 100)
            }
            bedtimeStdDev != null -> (100.0 - (bedtimeStdDev / 1.5)).roundToInt().coerceIn(0, 100)
            wakeTimeStdDev != null -> (100.0 - (wakeTimeStdDev / 1.5)).roundToInt().coerceIn(0, 100)
            else -> null
        }

        return SleepDebtSummary(
            debtMinutes7d = debtMinutes7d,
            avgSleepMinutes7d = avgSleepMinutes7d,
            targetMinutes = targetMinutes,
            validDaysCount = sleepDurations.size,
            bedtimeStdDevMinutes = bedtimeStdDev,
            wakeTimeStdDevMinutes = wakeTimeStdDev,
            consistencyScore = consistencyScore,
        )
    }

    internal fun epochToMinuteOfDay(epochMs: Long, zoneId: ZoneId): Double {
        val localTime = Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalTime()
        return localTime.hour * 60.0 + localTime.minute + localTime.second / 60.0
    }

    /**
     * Circular standard deviation in minutes for time-of-day values `[0, 1440)`.
     * Handles midnight wraparound accurately (e.g., 23:30 and 00:15 are 45m apart, not 23h 15m).
     */
    internal fun circularStdDevMinutes(minutesOfDay: List<Double>): Double? {
        if (minutesOfDay.size < 2) return null
        val scale = (2.0 * PI) / MINUTES_PER_DAY
        var sumSin = 0.0
        var sumCos = 0.0
        for (m in minutesOfDay) {
            val angle = m * scale
            sumSin += sin(angle)
            sumCos += cos(angle)
        }
        val n = minutesOfDay.size.toDouble()
        val meanSin = sumSin / n
        val meanCos = sumCos / n
        val r = sqrt(meanSin * meanSin + meanCos * meanCos).coerceIn(1e-9, 1.0)
        // Circular standard deviation: sqrt(-2 ln(R)) radians, converted back to minutes.
        val radSd = sqrt((-2.0 * ln(r)).coerceAtLeast(0.0))
        return radSd / scale
    }
}
