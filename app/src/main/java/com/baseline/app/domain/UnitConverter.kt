package com.baseline.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

object UnitConverter {
    const val KG_TO_LBS = 2.20462262185
    const val METERS_TO_MILES = 0.000621371192
    const val CM_TO_FEET = 0.03280839895

    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun kgToLbs(kg: Double): Double = kg * KG_TO_LBS

    fun lbsToKg(lbs: Double): Double = lbs / KG_TO_LBS

    fun formatLbs(kg: Double, decimals: Int = 1): String {
        val lbs = kgToLbs(kg)
        return String.format(Locale.US, "%.${decimals}f lbs", lbs)
    }

    fun formatLbsValue(kg: Double, decimals: Int = 1): String {
        return String.format(Locale.US, "%.${decimals}f", kgToLbs(kg))
    }

    fun formatWeeklyLbsRate(kgPerWeek: Double): String {
        val lbsPerWeek = kgToLbs(kgPerWeek)
        val sign = if (lbsPerWeek >= 0.0) "+" else "-"
        return String.format(Locale.US, "%s%.2f lbs/wk", sign, abs(lbsPerWeek))
    }

    fun formatDurationMinutes(minutes: Int): String {
        val absMinutes = abs(minutes)
        val hours = absMinutes / 60
        val mins = absMinutes % 60
        val prefix = if (minutes < 0) "-" else ""
        return when {
            hours > 0 && mins > 0 -> "${prefix}${hours}h ${mins}m"
            hours > 0 -> "${prefix}${hours}h"
            else -> "${prefix}${mins}m"
        }
    }

    fun formatTimeOfDay(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String {
        return Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalTime().format(timeFormatter)
    }

    fun formatSigned(value: Double, decimals: Int = 1, unit: String = ""): String {
        val sign = if (value >= 0.0) "+" else "-"
        val formatted = String.format(Locale.US, "%s%.${decimals}f", sign, abs(value))
        return if (unit.isEmpty()) formatted else "$formatted $unit"
    }

    fun formatNumber(value: Long): String = String.format(Locale.US, "%,d", value)
}
