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
}
