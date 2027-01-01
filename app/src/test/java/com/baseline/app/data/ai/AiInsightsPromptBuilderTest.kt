package com.baseline.app.data.ai

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitOutcomeMetric
import com.baseline.app.domain.model.ImpactAnalysisGroup
import com.baseline.app.domain.model.ImpactBucket
import com.baseline.app.domain.model.ImpactCategory
import com.baseline.app.domain.model.TopImpactFinding
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.BpSummaryCalculator
import com.baseline.app.domain.scoring.ImpactConfidence
import com.baseline.app.domain.scoring.ImpactsStats
import com.baseline.app.ui.trends.DayOfWeekMetric
import com.baseline.app.ui.trends.DayOfWeekRhythmHelper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AiInsightsPromptBuilderTest {

    private val refDate = LocalDate.of(2026, 12, 27)
    private val zone = ZoneId.of("UTC")

    @Test
    fun impactsPlaybook_buildsCompactPayloadAndParsesValidResponse() {
        val findings = listOf(
            TopImpactFinding(
                targetKey = "ALCOHOL",
                title = "Alcohol",
                subtitle = "3+ drinks",
                deltaText = "-18% rec",
                isPositive = false,
                confidence = ImpactConfidence.STRONG,
                pValue = 0.004,
                impactMagnitude = 18.0,
            ),
        )
        val group = ImpactAnalysisGroup(
            category = ImpactCategory.ALCOHOL,
            baselineLabel = "0 drinks",
            buckets = listOf(
                ImpactBucket("alc_0", "0 drinks", 12, isBaseline = true, avgRecovery = 76.0),
                ImpactBucket(
                    "alc_3_plus",
                    "3+ drinks",
                    8,
                    avgRecovery = 58.0,
                    deltaRecovery = -18.0,
                    deltaSleepMinutes = -75.0,
                    confidence = ImpactConfidence.STRONG,
                    pValue = 0.004,
                ),
            ),
            pairedDaysCount = 20,
        )
        val json = AiInsightsPromptBuilder.buildImpactsPlaybookJson(
            windowLabel = "90D",
            syncedDaysCount = 60,
            soberDaysOnly = false,
            habitOutcome = HabitOutcomeMetric.RECOVERY,
            topFindings = findings,
            coreGroups = listOf(group),
            moodNextDayGroup = null,
            sameDayRecoveryMood = null,
            habitsAnalysis = null,
        )
        assertEquals("90D", json.getString("window"))
        assertEquals(false, json.getBoolean("sober_days_only"))
        assertEquals(1, json.getJSONArray("top_findings").length())
        assertEquals(1, json.getJSONArray("core_impacts").length())
        val comp = json.getJSONArray("core_impacts").getJSONObject(0)
            .getJSONArray("comparisons").getJSONObject(0)
        assertEquals("-1h 15m", comp.getString("delta_sleep"))
        assertFalse(comp.has("delta_sleep_min"))

        val parsed = AiInsightsPromptBuilder.parseImpactsPlaybook(
            json = JSONObject()
                .put("summary", "Alcohol is the clearest recovery drag.")
                .put("biggest_boosters", JSONArray().put("Consistent bedtime (+8% rec)"))
                .put("top_recovery_drags", JSONArray().put("3+ drinks (-18% rec)"))
                .put("weekly_experiment", "Try 5 sober days this week."),
            model = "gemini-3.5-flash-lite",
            generatedAtEpochMs = 123L,
        )
        assertNotNull(parsed)
        assertEquals(1, parsed!!.biggestBoosters.size)
        assertEquals(1, parsed.topRecoveryDrags.size)
        assertEquals("Try 5 sober days this week.", parsed.weeklyExperiment)

        assertNull(
            AiInsightsPromptBuilder.parseImpactsPlaybook(
                json = JSONObject().put("summary", "Missing experiment"),
                model = "gemini-3.5-flash-lite",
                generatedAtEpochMs = 123L,
            ),
        )
    }

    @Test
    fun trendsSummary_computesFirstVsSecondHalfAndParsesResponse() {
        val days = (13 downTo 0).map { offset ->
            val firstHalf = offset >= 7
            DailyMetricSnapshot(
                dateIso = refDate.minusDays(offset.toLong()).toString(),
                recoveryScore = if (firstHalf) 64.0 else 78.0,
                sleepMinutes = if (firstHalf) 420 else 460,
                hrvRmssdMs = if (firstHalf) 55.0 else 67.0,
                restingHrBpm = if (firstHalf) 57.0 else 53.0,
                weightKg = if (firstHalf) 80.0 else 79.0,
                ewmaWeightKg = if (firstHalf) 80.0 else 79.0,
                bpSystolicAvg = 118.0,
                bpDiastolicAvg = 76.0,
                bpReadingCount = 1,
            )
        }
        val corr = ImpactsStats.pearsonCorrelationTest(
            listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0),
            listOf(2.0, 4.0, 6.0, 8.0, 10.0, 12.0),
        )
        val json = AiInsightsPromptBuilder.buildTrendsSummaryJson(
            rangeLabel = "14D",
            days = days,
            weightUnit = WeightUnit.KG,
            bpSummary = BpSummaryCalculator.summarize(days),
            moodsByDate = emptyMap(),
            habitsPctByDate = emptyMap(),
            effectiveAlcoholStartDate = null,
            dayOfWeekRecovery = DayOfWeekRhythmHelper.compute(DayOfWeekMetric.RECOVERY, days, emptyMap(), null),
            dayOfWeekSleep = DayOfWeekRhythmHelper.compute(DayOfWeekMetric.SLEEP, days, emptyMap(), null),
            comparePrimaryLabel = "HRV",
            compareOverlayLabel = "Recovery",
            compareLagLabel = "Next Day (+1d)",
            compareCorrelation = corr,
        )
        assertEquals("kg", json.getString("weight_unit"))
        val shifts = json.getJSONObject("first_half_vs_second_half")
        val recShift = shifts.getJSONObject("recovery_pct")
        assertEquals(64.0, recShift.getDouble("first"), 0.01)
        assertEquals(78.0, recShift.getDouble("second"), 0.01)
        assertFalse(shifts.has("sleep_min"))
        assertEquals(7.0, shifts.getJSONObject("sleep_hours").getDouble("first"), 0.01)
        assertEquals(7.7, shifts.getJSONObject("sleep_hours").getDouble("second"), 0.01)
        assertEquals(-1.0, json.getJSONObject("weight").getDouble("delta"), 0.01)
        assertEquals("Next Day (+1d)", json.getJSONObject("compare_highlight").getString("lag"))

        val parsed = AiInsightsPromptBuilder.parseTrendsSummary(
            json = JSONObject()
                .put("headline", "Recovery jumped 14 points")
                .put("summary", "Second half showed stronger sleep and HRV.")
                .put("key_shift", "HRV rose from 55 to 67 ms."),
            model = "gemini-3.5-flash-lite",
            generatedAtEpochMs = 456L,
        )
        assertNotNull(parsed)
        assertEquals("Recovery jumped 14 points", parsed!!.headline)
    }

    @Test
    fun weeklyRecap_comparesPriorWeekVsThisWeekAndParsesResponse() {
        val days = (13 downTo 0).map { offset ->
            val thisWeek = offset < 7
            DailyMetricSnapshot(
                dateIso = refDate.minusDays(offset.toLong()).toString(),
                recoveryScore = if (thisWeek) 80.0 else 70.0,
                sleepMinutes = if (thisWeek) 465 else 430,
                alcoholDrinks = if (offset == 3) 2.0 else null,
            )
        }
        val json = AiInsightsPromptBuilder.buildWeeklyRecapJson(
            weekKey = "2026-W52",
            referenceDate = refDate,
            allDays = days,
            sleepTargetMinutes = 450,
            weightUnit = WeightUnit.LBS,
            zoneId = zone,
        )
        assertEquals("2026-W52", json.getString("week_key"))
        val wow = json.getJSONObject("prior_week_vs_this_week")
        val rec = wow.getJSONObject("recovery_pct")
        assertEquals(70.0, rec.getDouble("first"), 0.01)
        assertEquals(80.0, rec.getDouble("second"), 0.01)
        assertFalse(wow.has("sleep_min"))
        assertFalse(json.has("sleep_debt_7d_min"))
        assertEquals(7.2, wow.getJSONObject("sleep_hours").getDouble("first"), 0.01)
        assertEquals(7.8, wow.getJSONObject("sleep_hours").getDouble("second"), 0.01)
        assertEquals("1h 45m surplus", json.getString("sleep_balance_7d"))
        assertTrue(json.getJSONObject("alcohol_7d").getInt("sober_days") >= 1)

        val parsed = AiInsightsPromptBuilder.parseWeeklyRecap(
            weekKey = "2026-W52",
            json = JSONObject()
                .put("headline", "Stronger week across recovery and sleep")
                .put("summary", "Recovery averaged 80% vs 70% last week.")
                .put("next_week_focus", "Keep bedtime within 30 minutes."),
            model = "gemini-3.5-flash-lite",
            generatedAtEpochMs = 789L,
        )
        assertNotNull(parsed)
        assertEquals("2026-W52", parsed!!.weekKey)
        assertEquals("Keep bedtime within 30 minutes.", parsed.nextWeekFocus)
    }
}
