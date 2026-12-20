package com.baseline.app.domain.scoring

import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.DailyMetricSnapshot
import java.time.LocalDate

data class BpWindowSummary(
    val windowDays: Int,
    val avgSystolic: Double?,
    val avgDiastolic: Double?,
    val readingCount: Int,
    val zone: AhaBloodPressureZone?,
)

data class BpTwoWindowSummary(
    val window7d: BpWindowSummary,
    val window30d: BpWindowSummary,
)

object BpSummaryCalculator {

    /**
     * Classifies blood pressure into standard AHA zones:
     * - Normal:   < 120 AND < 80
     * - Elevated: 120–129 AND < 80
     * - Stage 1:  130–139 OR 80–89
     * - Stage 2:  >= 140 OR >= 90
     */
    fun classifyAhaZone(systolic: Double, diastolic: Double): AhaBloodPressureZone {
        return when {
            systolic >= 140.0 || diastolic >= 90.0 -> AhaBloodPressureZone.STAGE_2
            systolic >= 130.0 || diastolic >= 80.0 -> AhaBloodPressureZone.STAGE_1
            systolic >= 120.0 && diastolic < 80.0 -> AhaBloodPressureZone.ELEVATED
            else -> AhaBloodPressureZone.NORMAL
        }
    }

    fun summarize(
        days: List<DailyMetricSnapshot>,
        referenceDate: LocalDate? = days.maxOfOrNull { it.date },
    ): BpTwoWindowSummary {
        return BpTwoWindowSummary(
            window7d = computeWindow(days, referenceDate, 7),
            window30d = computeWindow(days, referenceDate, 30),
        )
    }

    private fun computeWindow(
        days: List<DailyMetricSnapshot>,
        referenceDate: LocalDate?,
        windowDays: Int,
    ): BpWindowSummary {
        if (referenceDate == null) {
            return BpWindowSummary(windowDays, null, null, 0, null)
        }
        val windowStart = referenceDate.minusDays((windowDays - 1).toLong())
        var sysWeighted = 0.0
        var diaWeighted = 0.0
        var totalReadings = 0

        for (day in days) {
            if (day.date.isBefore(windowStart) || day.date.isAfter(referenceDate)) continue
            val sys = day.bpSystolicAvg ?: continue
            val dia = day.bpDiastolicAvg ?: continue
            val count = (day.bpReadingCount ?: 1).coerceAtLeast(1)
            sysWeighted += sys * count
            diaWeighted += dia * count
            totalReadings += count
        }

        if (totalReadings == 0) {
            return BpWindowSummary(windowDays, null, null, 0, null)
        }

        val avgSys = sysWeighted / totalReadings
        val avgDia = diaWeighted / totalReadings
        return BpWindowSummary(
            windowDays = windowDays,
            avgSystolic = avgSys,
            avgDiastolic = avgDia,
            readingCount = totalReadings,
            zone = classifyAhaZone(avgSys, avgDia),
        )
    }
}
