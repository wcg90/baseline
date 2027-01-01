package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.ui.share.ExternalCsvContext
import com.baseline.app.ui.share.GeminiExportRange
import com.baseline.app.ui.share.GeminiShareLauncher
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GeminiCsvExportTest {

    private val days = listOf(
        DailyMetricSnapshot(dateIso = "2026-12-18", recoveryScore = 72.0, strainScore = 54.0),
        DailyMetricSnapshot(dateIso = "2026-12-19", recoveryScore = 65.0, strainScore = 40.0),
    )

    @Test
    fun csv_omitsExternalColumnsWhenUnlinked() {
        val csv = GeminiShareLauncher.buildCsvPrompt(days, GeminiExportRange.D30, ExternalCsvContext())
        assertFalse(csv.contains("mood_pleasantness"))
        assertFalse(csv.contains("mood_energy"))
        assertFalse(csv.contains("habits_completed_pct"))
    }

    @Test
    fun csv_includesMoodAndHabitsWhenBothLinked() {
        val ctx = ExternalCsvContext(
            valenceLinked = true,
            moodsByDate = mapOf(
                "2026-12-18" to MoodDaySnapshot("2026-12-18", 4.5, 3.75, 2, "HIGH_PLEASANT", 0),
            ),
            regimenLinked = true,
            habits = listOf(
                HabitInfo(1L, "Meditate", "YES_NO", "DAILY", false, "2026-12-10"),
                HabitInfo(2L, "Stretch", "YES_NO", "DAILY", false, "2026-12-19"),
                HabitInfo(3L, "Archived", "YES_NO", "DAILY", true, "2026-12-01"),
            ),
            habitLogsByDate = mapOf(
                "2026-12-18" to listOf(HabitLogDay(1L, "2026-12-18", true, 1.0)),
                "2026-12-19" to listOf(HabitLogDay(1L, "2026-12-19", true, 1.0)),
            ),
            regimenExportDate = LocalDate.of(2026, 12, 20),
        )
        val csv = GeminiShareLauncher.buildCsvPrompt(days, GeminiExportRange.D30, ctx)
        assertTrue(csv.contains("mood_pleasantness,mood_energy,habits_completed_pct"))
        // Dec 18: 1 started active habit (Meditate) completed -> 100%
        assertTrue(csv.contains("2026-12-18,72,54,,,,,,,,,,,,,4.50,3.75,100"))
        // Dec 19: 2 started active habits (Meditate + Stretch), 1 completed -> 50%
        assertTrue(csv.contains("2026-12-19,65,40,,,,,,,,,,,,,,,50"))
    }

    @Test
    fun csv_blanksUnloggedHabitDayAndDistinguishesExplicitFalseZero() {
        val threeDays = listOf(
            DailyMetricSnapshot(dateIso = "2026-12-18", recoveryScore = 70.0),
            DailyMetricSnapshot(dateIso = "2026-12-19", recoveryScore = 71.0),
            DailyMetricSnapshot(dateIso = "2026-12-20", recoveryScore = 72.0),
        )
        val ctx = ExternalCsvContext(
            regimenLinked = true,
            habits = listOf(
                HabitInfo(1L, "Meditate", "YES_NO", "DAILY", false, "2026-12-18"),
            ),
            habitLogsByDate = mapOf(
                "2026-12-18" to listOf(HabitLogDay(1L, "2026-12-18", true, 1.0)),
                // 2026-12-19 has no logs -> blank (null), NOT 0
                "2026-12-20" to listOf(HabitLogDay(1L, "2026-12-20", false, 0.0)),
            ),
            regimenExportDate = LocalDate.of(2026, 12, 20),
        )
        val csv = GeminiShareLauncher.buildCsvPrompt(threeDays, GeminiExportRange.D30, ctx)
        val lines = csv.lines()
        assertTrue(lines.any { it.startsWith("2026-12-18,") && it.endsWith(",100") })
        assertTrue(lines.any { it.startsWith("2026-12-19,") && it.endsWith(",") })
        assertTrue(lines.any { it.startsWith("2026-12-20,") && it.endsWith(",0") })
    }

    @Test
    fun csv_leavesPreTrackingAlcoholBlankAndPostTrackingTrackedDayZero() {
        val threeDays = listOf(
            DailyMetricSnapshot(dateIso = "2026-12-17", steps = 5000L),
            DailyMetricSnapshot(dateIso = "2026-12-18", steps = 6000L),
            DailyMetricSnapshot(dateIso = "2026-12-19", steps = 7000L, alcoholDrinks = 2.0),
        )
        val ctx = ExternalCsvContext(
            alcoholTrackingStartDate = LocalDate.of(2026, 12, 18),
        )
        val csv = GeminiShareLauncher.buildCsvPrompt(threeDays, GeminiExportRange.D30, ctx)
        val rows = csv.lines().filter { it.startsWith("2026-12-") }.map { it.split(",") }
        val header = csv.lines().first { it.startsWith("date,") }.split(",")
        val alcIdx = header.indexOf("alcohol_drinks")
        assertTrue(rows[0][alcIdx].isEmpty())
        assertTrue(rows[1][alcIdx] == "0.0")
        assertTrue(rows[2][alcIdx] == "2.0")
    }

    @Test
    fun csv_exportsSleepDurationsAndStagesInHours() {
        val sleepDays = listOf(
            DailyMetricSnapshot(
                dateIso = "2026-12-20",
                sleepMinutes = 450,
                sleepRemMinutes = 90,
                sleepDeepMinutes = 75,
            ),
        )
        val csv = GeminiShareLauncher.buildCsvPrompt(sleepDays, GeminiExportRange.D30, ExternalCsvContext())
        assertTrue(csv.contains("Express sleep durations and sleep debt in hours and minutes"))
        val header = csv.lines().first { it.startsWith("date,") }.split(",")
        val row = csv.lines().first { it.startsWith("2026-12-20,") }.split(",")
        assertFalse(header.contains("sleep_min"))
        assertFalse(header.contains("sleep_rem_min"))
        assertFalse(header.contains("sleep_deep_min"))
        assertTrue(row[header.indexOf("sleep_hours")] == "7.50")
        assertTrue(row[header.indexOf("sleep_rem_hours")] == "1.50")
        assertTrue(row[header.indexOf("sleep_deep_hours")] == "1.25")
    }

    @Test
    fun csv_includesIsWorkdayColumnWhenLinked() {
        val threeDays = listOf(
            DailyMetricSnapshot(dateIso = "2026-12-18", recoveryScore = 70.0),
            DailyMetricSnapshot(dateIso = "2026-12-19", recoveryScore = 71.0),
            DailyMetricSnapshot(dateIso = "2026-12-20", recoveryScore = 72.0),
        )
        val ctx = ExternalCsvContext(
            workdayLinked = true,
            workdaysByDate = mapOf(
                "2026-12-18" to true,
                "2026-12-19" to false,
                // 2026-12-20 unknown -> blank
            ),
        )
        val csv = GeminiShareLauncher.buildCsvPrompt(threeDays, GeminiExportRange.D30, ctx)
        val header = csv.lines().first { it.startsWith("date,") }.split(",")
        val rows = csv.lines().filter { it.startsWith("2026-12-") }.map { it.split(",") }
        val idx = header.indexOf("is_workday")
        assertTrue(idx >= 0)
        assertTrue(rows[0][idx] == "1")
        assertTrue(rows[1][idx] == "0")
        assertTrue(rows[2][idx].isEmpty())
    }
}
