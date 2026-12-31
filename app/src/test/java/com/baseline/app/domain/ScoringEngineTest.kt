package com.baseline.app.domain

import com.baseline.app.domain.model.AhaBloodPressureZone
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.scoring.ScoringEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScoringEngineTest {

    private fun buildHistory(
        days: Int,
        startDate: LocalDate = LocalDate.of(2026, 9, 1),
        hrv: (Int) -> Double? = { i -> 60.0 + ((i % 3) - 1) * 5.0 },
        rhr: (Int) -> Double? = { i -> 55.0 + ((i % 3) - 1) * 2.0 },
        sleepMin: (Int) -> Int? = { i -> 450 + ((i % 3) - 1) * 30 },
        activeCal: (Int) -> Double? = { i -> 500.0 + i * 5.0 },
        steps: (Int) -> Long? = { i -> 7000L + i * 100L },
        workoutMin: (Int) -> Int? = { i -> if (i % 2 == 0) 45 else 0 },
        bpSys: (Int) -> Double? = { i -> 118.0 + ((i % 3) - 1) * 2.0 },
        bpDia: (Int) -> Double? = { i -> 74.0 + ((i % 3) - 1) * 2.0 },
        weightKg: (Int) -> Double? = { i -> 80.0 + ((i % 3) - 1) * 0.4 },
    ): List<DailyMetricSnapshot> {
        return (0 until days).map { i ->
            DailyMetricSnapshot(
                dateIso = startDate.plusDays(i.toLong()).toString(),
                hrvRmssdMs = hrv(i),
                restingHrBpm = rhr(i),
                sleepMinutes = sleepMin(i),
                activeCaloriesKcal = activeCal(i),
                steps = steps(i),
                workoutMinutes = workoutMin(i),
                bpSystolicAvg = bpSys(i),
                bpDiastolicAvg = bpDia(i),
                bpReadingCount = 2,
                weightKg = weightKg(i),
            )
        }
    }

    @Test
    fun recoveryScore_returnsNullDuringWarmupUnder7Days() {
        val history = buildHistory(6)
        val today = DailyMetricSnapshot(
            dateIso = "2026-09-07",
            hrvRmssdMs = 60.0,
            restingHrBpm = 55.0,
            sleepMinutes = 450,
        )
        assertNull(ScoringEngine.computeRecoveryScore(today, history, 450))
    }

    @Test
    fun recoveryScore_centersAt70WhenAtBaselineAverage() {
        val history = buildHistory(15) // mean HRV=60, RHR=55, sleep=450
        val today = DailyMetricSnapshot(
            dateIso = "2026-09-20",
            hrvRmssdMs = 60.0,
            restingHrBpm = 55.0,
            sleepMinutes = 450,
        )
        val score = ScoringEngine.computeRecoveryScore(today, history, 450)
        assertNotNull(score)
        assertEquals(70.0, score!!, 0.5)
    }

    @Test
    fun recoveryScore_rewardsHigherHrvLowerRhrAndMoreSleep() {
        val history = buildHistory(30)
        val goodDay = DailyMetricSnapshot(
            dateIso = "2026-10-05",
            hrvRmssdMs = 70.0,
            restingHrBpm = 51.0,
            sleepMinutes = 510,
        )
        val poorDay = DailyMetricSnapshot(
            dateIso = "2026-10-05",
            hrvRmssdMs = 48.0,
            restingHrBpm = 60.0,
            sleepMinutes = 360,
        )
        val goodScore = ScoringEngine.computeRecoveryScore(goodDay, history, 450)!!
        val poorScore = ScoringEngine.computeRecoveryScore(poorDay, history, 450)!!
        assertTrue("Expected good score > 85, got $goodScore", goodScore > 85.0)
        assertTrue("Expected poor score < 55, got $poorScore", poorScore < 55.0)
    }

    @Test
    fun recoveryScore_reweightsGracefullyWhenSignalMissing() {
        val history = buildHistory(21)
        val onlyHrv = DailyMetricSnapshot(
            dateIso = "2026-09-25",
            hrvRmssdMs = 60.0,
            restingHrBpm = null,
            sleepMinutes = null,
        )
        val score = ScoringEngine.computeRecoveryScore(onlyHrv, history, 450)
        assertNotNull(score)
        assertEquals(70.0, score!!, 0.5)
    }

    @Test
    fun recoveryScore_clampsTo0To100Bounds() {
        val history = buildHistory(21)
        val extremeHigh = DailyMetricSnapshot(
            dateIso = "2026-09-25",
            hrvRmssdMs = 180.0,
            restingHrBpm = 35.0,
            sleepMinutes = 700,
        )
        val extremeLow = DailyMetricSnapshot(
            dateIso = "2026-09-25",
            hrvRmssdMs = 10.0,
            restingHrBpm = 90.0,
            sleepMinutes = 120,
        )
        assertEquals(100.0, ScoringEngine.computeRecoveryScore(extremeHigh, history, 450)!!, 0.001)
        assertEquals(0.0, ScoringEngine.computeRecoveryScore(extremeLow, history, 450)!!, 0.001)
    }

    @Test
    fun healthMonitor_flagsNormalWatchAndAlertThresholds() {
        val history = buildHistory(
            days = 30,
            hrv = { i -> 60.0 + if (i % 2 == 0) 4.0 else -4.0 }, // mean=60, sd≈4.07
            rhr = { i -> 55.0 + if (i % 2 == 0) 2.0 else -2.0 }, // mean=55, sd≈2.03
            sleepMin = { i -> 450 + if (i % 2 == 0) 20 else -20 }, // mean=450, sd≈20.3
            bpSys = { i -> 120.0 + if (i % 2 == 0) 4.0 else -4.0 }, // mean=120, sd≈4.07
            bpDia = { i -> 78.0 + if (i % 2 == 0) 2.0 else -2.0 }, // mean=78, sd≈2.03
            weightKg = { i -> 80.0 + if (i % 2 == 0) 0.5 else -0.5 }, // mean=80, sd≈0.51
        )
        val today = DailyMetricSnapshot(
            dateIso = "2026-10-01",
            hrvRmssdMs = 60.0,      // ~0.0 SD -> NORMAL
            restingHrBpm = 58.5,    // ~1.72 SD -> WATCH
            sleepMinutes = 390,     // ~-2.95 SD -> ALERT
            bpSystolicAvg = 122.0,  // ~0.49 SD -> NORMAL
            bpDiastolicAvg = 78.0,  // ~0.0 SD -> NORMAL
            ewmaWeightKg = 80.85,   // ~1.67 SD -> WATCH
        )
        val items = ScoringEngine.computeHealthMonitor(today, history).associateBy { it.kind }
        assertEquals(HealthFlagLevel.NORMAL, items[HealthMonitorKind.HRV]?.flag)
        assertEquals(HealthFlagLevel.WATCH, items[HealthMonitorKind.RHR]?.flag)
        assertEquals(HealthFlagLevel.ALERT, items[HealthMonitorKind.SLEEP]?.flag)
        assertEquals(HealthFlagLevel.NORMAL, items[HealthMonitorKind.BLOOD_PRESSURE]?.flag)
        assertEquals(HealthFlagLevel.WATCH, items[HealthMonitorKind.WEIGHT]?.flag)
    }

    @Test
    fun healthMonitor_sortsBySeverityAndPreservesCanonicalOrderForNormal() {
        val history = buildHistory(
            days = 30,
            hrv = { i -> 60.0 + if (i % 2 == 0) 4.0 else -4.0 }, // mean=60, sd≈4.07
            rhr = { i -> 55.0 + if (i % 2 == 0) 2.0 else -2.0 }, // mean=55, sd≈2.03
            sleepMin = { i -> 450 + if (i % 2 == 0) 20 else -20 }, // mean=450, sd≈20.3
            bpSys = { i -> 120.0 + if (i % 2 == 0) 4.0 else -4.0 }, // mean=120, sd≈4.07
            bpDia = { i -> 78.0 + if (i % 2 == 0) 2.0 else -2.0 }, // mean=78, sd≈2.03
            weightKg = { i -> 80.0 + if (i % 2 == 0) 0.5 else -0.5 }, // mean=80, sd≈0.51
        )
        val today = DailyMetricSnapshot(
            dateIso = "2026-10-01",
            hrvRmssdMs = 60.0,      // ~0.0 SD -> NORMAL (canonical ordinal 0)
            restingHrBpm = 58.9,    // ~1.92 SD -> WATCH (higher |z|)
            sleepMinutes = 390,     // ~-2.95 SD -> ALERT
            bpSystolicAvg = 122.0,  // ~0.49 SD -> NORMAL (canonical ordinal 3)
            bpDiastolicAvg = 78.0,  // ~0.0 SD -> NORMAL
            ewmaWeightKg = 80.85,   // ~1.67 SD -> WATCH (lower |z|)
            spo2Pct = 97.0,         // no history -> INSUFFICIENT_DATA (last)
        )
        val ordered = ScoringEngine.computeHealthMonitor(today, history)
        assertEquals(
            listOf(
                HealthMonitorKind.SLEEP,
                HealthMonitorKind.RHR,
                HealthMonitorKind.WEIGHT,
                HealthMonitorKind.HRV,
                HealthMonitorKind.BLOOD_PRESSURE,
                HealthMonitorKind.SPO2,
            ),
            ordered.map { it.kind },
        )
        assertEquals(HealthFlagLevel.ALERT, ordered.first().flag)
        assertEquals(HealthFlagLevel.INSUFFICIENT_DATA, ordered.last().flag)
    }

    @Test
    fun strainScore_scalesTo90thPercentileDay() {
        val history = buildHistory(
            days = 20,
            activeCal = { i -> (i + 1) * 50.0 },    // p90 ≈ 905
            steps = { i -> (i + 1) * 1000L },       // p90 ≈ 18100
            workoutMin = { i -> (i + 1) * 5 },      // p90 ≈ 90.5
        )
        val p90Day = DailyMetricSnapshot(
            dateIso = "2026-09-25",
            activeCaloriesKcal = 905.0,
            steps = 18100L,
            workoutMinutes = 90,
        )
        val lightDay = DailyMetricSnapshot(
            dateIso = "2026-09-25",
            activeCaloriesKcal = 250.0,
            steps = 4000L,
            workoutMinutes = 0,
        )
        val p90Score = ScoringEngine.computeStrainScore(p90Day, history)!!
        val lightScore = ScoringEngine.computeStrainScore(lightDay, history)!!
        assertEquals(85.0, p90Score, 2.0)
        assertTrue("Expected light score < 25, got $lightScore", lightScore < 25.0)
    }

    @Test
    fun bloodPressure_classifiesAhaZonesCorrectly() {
        assertEquals(AhaBloodPressureZone.NORMAL, ScoringEngine.classifyBloodPressure(115.0, 74.0))
        assertEquals(AhaBloodPressureZone.ELEVATED, ScoringEngine.classifyBloodPressure(125.0, 76.0))
        assertEquals(AhaBloodPressureZone.STAGE_1, ScoringEngine.classifyBloodPressure(132.0, 78.0))
        assertEquals(AhaBloodPressureZone.STAGE_1, ScoringEngine.classifyBloodPressure(118.0, 82.0))
        assertEquals(AhaBloodPressureZone.STAGE_2, ScoringEngine.classifyBloodPressure(144.0, 85.0))
        assertEquals(AhaBloodPressureZone.CRISIS, ScoringEngine.classifyBloodPressure(185.0, 121.0))
    }

    @Test
    fun recomputeSeries_usesStrictlyPrior60DaysAndPopulatesEwma() {
        val history = buildHistory(15)
        val recomputed = ScoringEngine.recomputeSeries(history, 450)
        assertEquals(15, recomputed.size)
        // First 7 days have < 7 prior days so no recovery score.
        for (i in 0 until 7) {
            assertNull("Day $i should have null recovery", recomputed[i].recoveryScore)
            assertNotNull("Day $i should have EWMA weight", recomputed[i].ewmaWeightKg)
        }
        // Day 7 onward should have computed recovery and strain scores.
        for (i in 7 until 15) {
            assertNotNull("Day $i should have recovery", recomputed[i].recoveryScore)
            assertNotNull("Day $i should have strain", recomputed[i].strainScore)
        }
    }
}
