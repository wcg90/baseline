package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.scoring.ImpactConfidence
import com.baseline.app.domain.scoring.ImpactsCalculator
import com.baseline.app.domain.scoring.ImpactsStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ImpactsStatsTest {

    @Test
    fun welchTestDetectsStrongDifferenceAndNoise() {
        val strong = ImpactsStats.welchTwoSampleTest(
            listOf(75.0, 78.0, 74.0, 77.0, 76.0, 79.0),
            listOf(48.0, 50.0, 47.0, 49.0, 51.0, 46.0),
        )
        assertNotNull(strong)
        assertEquals(ImpactConfidence.STRONG, strong!!.confidence)
        assertTrue(strong.pValue < 0.001)

        val noise = ImpactsStats.welchTwoSampleTest(
            listOf(70.0, 72.0, 68.0, 74.0, 66.0, 70.0),
            listOf(71.0, 69.0, 73.0, 67.0, 70.0, 70.0),
        )
        assertNotNull(noise)
        assertEquals(ImpactConfidence.NOISE, noise!!.confidence)
    }

    @Test
    fun pearsonCorrelationMatchesExactLinearRelationship() {
        val rPos = ImpactsStats.pearsonCorrelation(
            listOf(1.0, 2.0, 3.0, 4.0, 5.0),
            listOf(2.0, 4.0, 6.0, 8.0, 10.0),
        )
        assertEquals(1.0, rPos!!, 0.0001)

        val rNeg = ImpactsStats.pearsonCorrelation(
            listOf(1.0, 2.0, 3.0, 4.0, 5.0),
            listOf(10.0, 8.0, 6.0, 4.0, 2.0),
        )
        assertEquals(-1.0, rNeg!!, 0.0001)
    }

    @Test
    fun analyzesNewStrainSleepCaffeineProteinAndHabitOutcomes() {
        val start = LocalDate.of(2026, 11, 1)
        val days = (0 until 20).map { i ->
            val high = i % 2 == 0
            DailyMetricSnapshot(
                dateIso = start.plusDays(i.toLong()).toString(),
                hrvRmssdMs = if (high) 65.0 else 50.0,
                restingHrBpm = if (high) 52.0 else 58.0,
                sleepMinutes = if (high) 460 else 380,
                strainScore = if (high) 75.0 else 35.0,
                recoveryScore = if (high) 78.0 else 48.0,
                caffeineMg = if (high) 220.0 else 60.0,
                nutritionProteinGrams = if (high) 140.0 else 70.0,
                bpSystolicAvg = if (high) 118.0 else 128.0,
                bpDiastolicAvg = if (high) 76.0 else 82.0,
            )
        }
        val groups = ImpactsCalculator.analyze(days, sleepTargetMinutes = 420)
        assertTrue(groups.any { it.category == ImpactCategory.HIGH_STRAIN })
        assertTrue(groups.any { it.category == ImpactCategory.SLEEP_DURATION })
        assertTrue(groups.any { it.category == ImpactCategory.CAFFEINE })
        assertTrue(groups.any { it.category == ImpactCategory.PROTEIN })

        val habit = HabitInfo(
            habitId = 1L,
            name = "Stretch",
            type = "YES_NO",
            frequencyType = "DAILY",
            isArchived = false,
            earliestLoggedDateIso = start.toString(),
            sourceExportedAtMs = 0L,
        )
        val logs = (0 until 19).map { i ->
            HabitLogDay(1L, start.plusDays(i.toLong()).toString(), completed = i % 2 == 0, value = 1.0)
        }
        val moods = (0 until 20).map { i ->
            MoodDaySnapshot(start.plusDays(i.toLong()).toString(), if (i % 2 == 0) 5.0 else 3.0, 4.0, 1, "Q1", 0)
        }
        val habitsRes = ImpactsCalculator.analyzeHabitsNextDay(
            days = days,
            habits = listOf(habit),
            habitLogs = logs,
            backupExportedAtMs = null,
            moods = moods,
        )
        assertEquals(1, habitsRes.readyHabits.size)
        val result = habitsRes.readyHabits.first()
        assertNotNull(result.moodOutcome)
        assertTrue(result.moodOutcome!!.isReady)
        assertNotNull(result.bpOutcome)
        assertTrue(result.bpOutcome!!.isReady)
    }

    @Test
    fun pearsonCorrelationTest_accountsForSampleSizeAndExtremeValues() {
        // Strong linear trend with n=12 -> STRONG, p < 0.05
        val strong = ImpactsStats.pearsonCorrelationTest(
            xs = (1..12).map { it.toDouble() },
            ys = listOf(1.1, 1.9, 3.2, 4.0, 4.8, 6.2, 6.9, 8.1, 8.8, 10.2, 11.1, 11.9),
        )
        assertNotNull(strong)
        assertEquals(12, strong!!.n)
        assertEquals(ImpactConfidence.STRONG, strong.confidence)
        assertTrue(strong.pValue < 0.05)

        // Moderate r (~0.50) with tiny n=5 -> NOISE, p >= 0.15
        val smallSample = ImpactsStats.pearsonCorrelationTest(
            xs = listOf(1.0, 2.0, 3.0, 4.0, 5.0),
            ys = listOf(2.0, 1.0, 4.0, 3.0, 3.0),
        )
        assertNotNull(smallSample)
        assertEquals(5, smallSample!!.n)
        assertEquals(ImpactConfidence.NOISE, smallSample.confidence)
        assertTrue(smallSample.pValue >= 0.15)

        // Perfect linear relationship -> r = 1.0, p = 0.0, STRONG
        val perfect = ImpactsStats.pearsonCorrelationTest(
            xs = listOf(1.0, 2.0, 3.0, 4.0, 5.0),
            ys = listOf(3.0, 6.0, 9.0, 12.0, 15.0),
        )
        assertNotNull(perfect)
        assertEquals(1.0, perfect!!.r, 1e-6)
        assertEquals(0.0, perfect.pValue, 1e-9)
        assertEquals(ImpactConfidence.STRONG, perfect.confidence)

        // Fewer than minPairs -> null
        assertEquals(
            null,
            ImpactsStats.pearsonCorrelationTest(
                xs = listOf(1.0, 2.0, 3.0, 4.0),
                ys = listOf(2.0, 4.0, 6.0, 8.0),
            ),
        )
    }
}
