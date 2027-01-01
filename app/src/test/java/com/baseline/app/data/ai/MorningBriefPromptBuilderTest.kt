package com.baseline.app.data.ai

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.WeightUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class MorningBriefPromptBuilderTest {

    private val refDate = LocalDate.of(2026, 12, 31)
    private val zoneId = ZoneId.of("UTC")

    private fun buildHistoryDays(
        daysCount: Int = 20,
        lastDayOverrides: (DailyMetricSnapshot) -> DailyMetricSnapshot = { it },
    ): List<DailyMetricSnapshot> {
        return (daysCount - 1 downTo 0).map { offset ->
            val date = refDate.minusDays(offset.toLong())
            val isLast7 = offset < 7
            val base = DailyMetricSnapshot(
                dateIso = date.toString(),
                hrvRmssdMs = if (isLast7) 70.0 else 58.0,
                restingHrBpm = if (isLast7) 52.0 else 56.0,
                sleepMinutes = if (isLast7) 460 else 430,
                sleepDeepMinutes = 85,
                sleepRemMinutes = 95,
                sleepLightMinutes = 250,
                sleepAwakeMinutes = 30,
                sleepEfficiencyPct = 92.4,
                steps = if (isLast7) 10_000L else 8_000L,
                activeHours = if (isLast7) 10 else 8,
                weightKg = 80.0 - ((daysCount - 1 - offset) * 0.05),
                bpSystolicAvg = 118.0,
                bpDiastolicAvg = 76.0,
                bpReadingCount = 2,
                spo2Pct = 97.6,
                respiratoryRateBpm = 14.2,
                nutritionCaloriesKcal = 2200.0,
                nutritionProteinGrams = 160.0,
                nutritionCarbsGrams = 210.0,
                nutritionFatGrams = 70.0,
                caffeineMg = 150.0,
                recoveryScore = if (isLast7) 78.0 else 66.0,
                strainScore = if (isLast7) 64.0 else 54.0,
                alcoholDrinks = when (offset) {
                    5 -> 2.0
                    10 -> 1.0
                    else -> null
                },
            )
            if (offset == 0) lastDayOverrides(base) else base
        }
    }

    @Test
    fun buildSummaryJson_containsCompactAggregatesWithoutRawDailyRows() {
        val days = buildHistoryDays(lastDayOverrides = {
            // Force a sharp HRV drop on today relative to prior baseline to trigger WATCH/ALERT flag
            it.copy(hrvRmssdMs = 30.0)
        })
        val json = MorningBriefPromptBuilder.buildSummaryJson(
            MorningBriefPromptContext(
                referenceDate = refDate,
                allDays = days,
                sleepTargetMinutes = 450,
                weightUnit = WeightUnit.LBS,
                zoneId = zoneId,
            ),
        )

        assertFalse(json.has("dailyMetrics"))
        assertFalse(json.has("rows"))
        assertFalse(json.has("valence_mood"))
        assertFalse(json.has("regimen_habits"))

        val today = json.getJSONObject("today")
        assertEquals("2026-12-31", today.getString("date"))
        assertEquals(78, today.getInt("recovery_pct"))
        assertEquals("65–90 · Push", today.getString("strain_target"))
        assertEquals("7h 40m", today.getString("sleep"))
        assertEquals(7.7, today.getDouble("sleep_hours"), 0.01)
        assertEquals("7h 30m", today.getString("sleep_target"))
        assertFalse(today.has("sleep_min"))
        assertFalse(today.has("sleep_target_min"))
        assertFalse(today.has("sleep_stages_min"))
        assertEquals(92.4, today.getDouble("sleep_efficiency_pct"), 0.01)
        assertEquals("1h 25m", today.getJSONObject("sleep_stages").getString("deep"))
        assertEquals(30.0, today.getDouble("hrv_ms"), 0.01)
        assertEquals(52.0, today.getDouble("rhr_bpm"), 0.01)

        val flags = today.getJSONArray("active_health_flags")
        assertTrue(flags.length() >= 1)
        val firstFlag = flags.getJSONObject(0)
        assertTrue(firstFlag.getString("level") in setOf("WATCH", "ALERT"))
        // Ensure no NORMAL flags leaked into active_health_flags
        for (i in 0 until flags.length()) {
            val lvl = flags.getJSONObject(i).getString("level")
            assertTrue(lvl == "WATCH" || lvl == "ALERT")
        }

        val trends = json.getJSONObject("trends_7d_vs_14d")
        assertEquals("lbs", trends.getString("weight_unit"))
        assertTrue(trends.getDouble("weight_ewma") > 150.0)
        assertTrue(trends.getDouble("weight_weekly_rate") < 0.0)
        assertTrue(trends.getJSONObject("recovery_pct").getDouble("avg_7d") > trends.getJSONObject("recovery_pct").getDouble("avg_14d"))
        assertEquals(10_000L, trends.getJSONObject("steps").getLong("avg_7d"))
        assertEquals(9_000L, trends.getJSONObject("steps").getLong("avg_14d"))
        assertFalse(trends.has("sleep_min"))
        assertFalse(trends.has("sleep_debt_7d_min"))
        assertEquals(7.7, trends.getJSONObject("sleep_hours").getDouble("avg_7d"), 0.01)
        assertEquals("1h 10m surplus", trends.getString("sleep_balance_7d"))
        assertEquals(97.6, trends.getDouble("spo2_7d_avg_pct"), 0.01)
        assertEquals(14.2, trends.getDouble("resp_rate_7d_avg_bpm"), 0.01)
        assertEquals(2200, trends.getInt("calories_7d_avg_kcal"))
        assertEquals(150, trends.getInt("caffeine_7d_avg_mg"))

        val bp = json.getJSONObject("blood_pressure")
        assertEquals(118.0, bp.getDouble("avg_7d_sys"), 0.01)
        assertEquals(76.0, bp.getDouble("avg_7d_dia"), 0.01)
        assertEquals(14, bp.getInt("readings_7d"))
        assertEquals(40, bp.getInt("readings_30d"))
        assertEquals("Normal", bp.getString("aha_zone"))

        val alcohol = json.getJSONObject("alcohol_sober_stats")
        assertEquals(5, alcohol.getInt("current_sober_streak_days"))
        val alc7 = alcohol.getJSONObject("d7")
        assertEquals(7, alc7.getInt("tracked_days"))
        assertEquals(6, alc7.getInt("sober_days"))
        assertEquals(1, alc7.getInt("drinking_days"))
        assertEquals(2.0, alc7.getDouble("total_drinks"), 0.01)
        val alc14 = alcohol.getJSONObject("d14")
        assertEquals(11, alc14.getInt("tracked_days"))
        assertEquals(9, alc14.getInt("sober_days"))
        assertEquals(2, alc14.getInt("drinking_days"))
        assertEquals(3.0, alc14.getDouble("total_drinks"), 0.01)
    }

    @Test
    fun buildSummaryJson_respectsKgWeightUnit() {
        val json = MorningBriefPromptBuilder.buildSummaryJson(
            MorningBriefPromptContext(
                referenceDate = refDate,
                allDays = buildHistoryDays(),
                sleepTargetMinutes = 450,
                weightUnit = WeightUnit.KG,
                zoneId = zoneId,
            ),
        )
        val trends = json.getJSONObject("trends_7d_vs_14d")
        assertEquals("kg", trends.getString("weight_unit"))
        assertTrue(trends.getDouble("weight_ewma") in 78.0..81.0)
    }

    @Test
    fun buildSummaryJson_includesValenceMoodAndRegimenHabitsWhenLinked() {
        val moods = (0..13).map { offset ->
            MoodDaySnapshot(
                dateIso = refDate.minusDays(offset.toLong()).toString(),
                avgPleasantness = if (offset < 7) 4.8 else 3.8,
                avgEnergy = if (offset < 7) 4.2 else 3.4,
                checkInCount = 2,
                dominantQuadrant = if (offset < 7) "High Pleasant" else "Low Energy",
                lowPleasantnessCount = 0,
            )
        }
        val habits = listOf(
            HabitInfo(1L, "Walk", "BOOLEAN", "DAILY", false, refDate.minusDays(20).toString()),
            HabitInfo(2L, "Read", "BOOLEAN", "DAILY", false, refDate.minusDays(20).toString()),
            HabitInfo(3L, "Stretch", "BOOLEAN", "DAILY", false, refDate.minusDays(20).toString()),
            HabitInfo(4L, "Meditate", "BOOLEAN", "DAILY", false, refDate.minusDays(20).toString()),
            HabitInfo(5L, "Old Habit", "BOOLEAN", "DAILY", true, refDate.minusDays(20).toString()),
        )
        val habitLogs = buildList {
            for (offset in 0..13) {
                val dateIso = refDate.minusDays(offset.toLong()).toString()
                add(HabitLogDay(1L, dateIso, true, 1.0)) // 100%
                add(HabitLogDay(2L, dateIso, offset % 2 == 0, 1.0)) // 57% in 7d
                add(HabitLogDay(3L, dateIso, offset < 2, 1.0)) // 29% in 7d
                add(HabitLogDay(4L, dateIso, false, 0.0)) // 0%
                add(HabitLogDay(5L, dateIso, true, 1.0)) // archived, ignored
            }
        }

        val json = MorningBriefPromptBuilder.buildSummaryJson(
            MorningBriefPromptContext(
                referenceDate = refDate,
                allDays = buildHistoryDays(),
                sleepTargetMinutes = 450,
                weightUnit = WeightUnit.LBS,
                zoneId = zoneId,
                valenceLinked = true,
                moods = moods,
                regimenLinked = true,
                habits = habits,
                habitLogs = habitLogs,
            ),
        )

        val moodObj = json.getJSONObject("valence_mood")
        assertEquals(4.8, moodObj.getJSONObject("d7").getDouble("avg_pleasantness"), 0.01)
        assertEquals("High Pleasant", moodObj.getJSONObject("d7").getString("dominant_quadrant"))
        assertEquals(4.3, moodObj.getJSONObject("d14").getDouble("avg_pleasantness"), 0.01)

        val habitsObj = json.getJSONObject("regimen_habits")
        assertEquals(4, habitsObj.getInt("active_habit_count"))
        assertEquals("Walk", habitsObj.getJSONArray("top_habits_7d").getJSONObject(0).getString("name"))
        assertEquals(100, habitsObj.getJSONArray("top_habits_7d").getJSONObject(0).getInt("rate_7d_pct"))
        assertEquals("Meditate", habitsObj.getJSONArray("lowest_habits_7d").getJSONObject(0).getString("name"))
        assertEquals(0, habitsObj.getJSONArray("lowest_habits_7d").getJSONObject(0).getInt("rate_7d_pct"))
    }

    @Test
    fun buildSummaryJson_includesWorkdayFlagsWhenPresent() {
        val json = MorningBriefPromptBuilder.buildSummaryJson(
            MorningBriefPromptContext(
                referenceDate = refDate,
                allDays = buildHistoryDays(),
                sleepTargetMinutes = 450,
                weightUnit = WeightUnit.LBS,
                zoneId = zoneId,
                workdaysByDate = mapOf(
                    refDate.toString() to false,
                    refDate.minusDays(1).toString() to true,
                ),
            ),
        )
        val today = json.getJSONObject("today")
        assertFalse(today.getBoolean("is_workday"))
        assertTrue(today.getBoolean("worked_yesterday"))
    }
}
