package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.model.StrainTargetZone
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.ScoringEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScoringEnginePhase4Test {

    @Test
    fun sleepQualityBlendRaisesScoreForHighEfficiencyAndRestorativeSleep() {
        val start = LocalDate.of(2026, 10, 1)
        val prior = (0 until 14).map { i ->
            DailyMetricSnapshot(
                dateIso = start.plusDays(i.toLong()).toString(),
                hrvRmssdMs = 60.0 + (i % 3),
                restingHrBpm = 55.0 + (i % 2),
                sleepMinutes = 450,
            )
        }
        val goodQuality = DailyMetricSnapshot(
            dateIso = start.plusDays(14).toString(),
            hrvRmssdMs = 61.0,
            restingHrBpm = 55.0,
            sleepMinutes = 450,
            sleepRemMinutes = 110,
            sleepDeepMinutes = 105,
            sleepEfficiencyPct = 95.0,
        )
        val poorQuality = goodQuality.copy(
            sleepRemMinutes = 45,
            sleepDeepMinutes = 35,
            sleepEfficiencyPct = 70.0,
        )
        val scoreGood = ScoringEngine.computeRecoveryScore(goodQuality, prior, 450)!!
        val scorePoor = ScoringEngine.computeRecoveryScore(poorQuality, prior, 450)!!
        assertTrue("Expected high-quality sleep ($scoreGood) > poor-quality sleep ($scorePoor)", scoreGood > scorePoor)
    }

    @Test
    fun strainTargetMapsToRecoveryZones() {
        assertEquals(StrainTargetZone.HIGH, ScoringEngine.computeStrainTarget(78.0)!!.zone)
        assertEquals(StrainTargetZone.MODERATE, ScoringEngine.computeStrainTarget(50.0)!!.zone)
        assertEquals(StrainTargetZone.RECOVERY, ScoringEngine.computeStrainTarget(22.0)!!.zone)
    }

    @Test
    fun healthMonitorIncludesSpo2AndRespRateWhenPresentAndRespectsKg() {
        val start = LocalDate.of(2026, 10, 1)
        val prior = (0 until 10).map { i ->
            DailyMetricSnapshot(
                dateIso = start.plusDays(i.toLong()).toString(),
                weightKg = 80.0,
                spo2Pct = 97.5,
                respiratoryRateBpm = 14.0,
            )
        }
        val today = DailyMetricSnapshot(
            dateIso = start.plusDays(10).toString(),
            weightKg = 79.0,
            spo2Pct = 97.2,
            respiratoryRateBpm = 14.5,
        )
        val items = ScoringEngine.computeHealthMonitor(today, prior, WeightUnit.KG)
        assertNotNull(items.find { it.kind == HealthMonitorKind.SPO2 })
        assertNotNull(items.find { it.kind == HealthMonitorKind.RESPIRATORY_RATE })
        val weightItem = items.first { it.kind == HealthMonitorKind.WEIGHT }
        assertTrue(weightItem.currentValueDisplay!!.endsWith("kg"))
    }
}
