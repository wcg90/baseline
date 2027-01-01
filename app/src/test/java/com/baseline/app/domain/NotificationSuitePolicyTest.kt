package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorItem
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.model.StrainTargetBand
import com.baseline.app.domain.model.StrainTargetZone
import com.baseline.app.domain.model.WeeklyRecapInsight
import com.baseline.app.domain.model.WeightTrendSummary
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.notifications.HealthAlertPolicy
import com.baseline.app.notifications.MorningBriefPolicy
import com.baseline.app.notifications.WeeklyRecapPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class NotificationSuitePolicyTest {

    @Test
    fun enrichedMorningBriefIncludesKgStrainTargetAndAlertFlag() {
        val today = DailyMetricSnapshot(
            dateIso = "2026-12-25",
            recoveryScore = 76.0,
            sleepMinutes = 460,
            hrvRmssdMs = 64.0,
            restingHrBpm = 53.0,
        )
        val (_, body) = MorningBriefPolicy.buildBriefContent(
            today = today,
            sleepDebt = null,
            weightSummary = WeightTrendSummary(80.0, 79.8, -0.4, -0.88, null, null),
            weightUnit = WeightUnit.KG,
            strainTarget = StrainTargetBand(65, 90, StrainTargetZone.HIGH, "65–90 · Push"),
            healthAlerts = listOf(
                HealthMonitorItem(HealthMonitorKind.HRV, HealthFlagLevel.ALERT, -2.5, "40 ms", "-20 ms"),
            ),
        )
        assertTrue(body.contains("Target Strain 65–90"))
        assertTrue(body.contains("kg"))
        assertTrue(body.contains("Alert: HRV"))
    }

    @Test
    fun weeklyRecapFiresOnlyOnSundayAndDeduplicatesByIsoWeek() {
        val sunday = LocalDateTime.of(2026, 12, 27, 10, 0)
        val monday = LocalDateTime.of(2026, 12, 28, 10, 0)
        assertTrue(WeeklyRecapPolicy.shouldSendRecap(true, true, sunday, null))
        assertFalse(WeeklyRecapPolicy.shouldSendRecap(true, true, sunday, WeeklyRecapPolicy.isoWeekKey(sunday.toLocalDate())))
        assertFalse(WeeklyRecapPolicy.shouldSendRecap(true, true, monday, null))
    }

    @Test
    fun healthAlertTriggersOnStage2BpOrAlertFlagAndDeduplicates() {
        val today = DailyMetricSnapshot(
            dateIso = "2026-12-25",
            bpSystolicAvg = 146.0,
            bpDiastolicAvg = 92.0,
        )
        val reasons = HealthAlertPolicy.findAlertReasons(today, emptyList())
        assertEquals(1, reasons.size)
        val key = HealthAlertPolicy.buildDedupeKey(today.dateIso, reasons)
        assertTrue(HealthAlertPolicy.shouldSendAlert(true, true, key, null, reasons))
        assertFalse(HealthAlertPolicy.shouldSendAlert(true, true, key, key, reasons))
    }

    @Test
    fun weeklyRecapEnrichesBodyWithAiInsightAndFallsBackWhenNull() {
        val sunday = LocalDate.of(2026, 12, 27)
        val days = (0..6).map { offset ->
            DailyMetricSnapshot(
                dateIso = sunday.minusDays(offset.toLong()).toString(),
                recoveryScore = 78.0,
                sleepMinutes = 460,
            )
        }
        val (_, plainBody) = WeeklyRecapPolicy.buildRecapContent(days, sunday)
        assertTrue(plainBody.contains("Avg Recovery 78%"))
        assertFalse(plainBody.contains("Focus:"))

        val ai = WeeklyRecapInsight(
            weekKey = "2026-W52",
            headline = "Solid recovery week",
            summary = "You averaged 78% recovery with consistent sleep.",
            nextWeekFocus = "Hold bedtime steady on Friday and Saturday.",
            model = "gemini-3.5-flash-lite",
            generatedAtEpochMs = 1L,
        )
        val (title, enrichedBody) = WeeklyRecapPolicy.buildRecapContent(days, sunday, aiInsight = ai)
        assertEquals("Weekly Recap · Baseline", title)
        assertTrue(enrichedBody.contains("Solid recovery week"))
        assertTrue(enrichedBody.contains("You averaged 78% recovery with consistent sleep."))
        assertTrue(enrichedBody.contains("Focus: Hold bedtime steady on Friday and Saturday."))
        assertTrue(enrichedBody.contains("Avg Recovery 78%"))
    }
}
