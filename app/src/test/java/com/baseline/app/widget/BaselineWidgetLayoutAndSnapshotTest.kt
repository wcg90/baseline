package com.baseline.app.widget

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.ScoringEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.math.abs

class BaselineWidgetLayoutAndSnapshotTest {

    private val refDate = LocalDate.of(2026, 12, 26)
    private val refNow = LocalDateTime.of(2026, 12, 26, 14, 30)
    private val zone = ZoneOffset.UTC

    private fun makeSeries(daysCount: Int): List<DailyMetricSnapshot> {
        val list = mutableListOf<DailyMetricSnapshot>()
        for (i in daysCount - 1 downTo 0) {
            val d = refDate.minusDays(i.toLong())
            val sleepStart = d.minusDays(1).atTime(23, (i % 3) * 10).toInstant(zone).toEpochMilli()
            val sleepEnd = d.atTime(6, 45).plusMinutes(((i % 3) * 10).toLong()).toInstant(zone).toEpochMilli()
            val offset = (i % 5) - 2
            list.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    hrvRmssdMs = 52.0 + offset * 3.0,
                    restingHrBpm = 56.0 - offset * 0.5,
                    sleepMinutes = 450 + offset * 20,
                    sleepStartEpochMs = sleepStart,
                    sleepEndEpochMs = sleepEnd,
                    sleepDeepMinutes = 80 + offset * 5,
                    sleepRemMinutes = 100 + offset * 5,
                    sleepLightMinutes = 250 + offset * 8,
                    sleepAwakeMinutes = 20 + (i % 3) * 5,
                    sleepEfficiencyPct = 90.0 + offset,
                    steps = 8200L + offset * 900L,
                    activeHours = 8 + offset,
                    activeCaloriesKcal = 520.0 + offset * 40.0,
                    workoutMinutes = 35 + offset * 10,
                    workoutCount = if (offset >= 0) 1 else 0,
                    weightKg = 80.5 - (daysCount - i) * 0.05 + offset * 0.1,
                    bodyFatPct = 17.8,
                    leanMassKg = 66.0,
                    bpSystolicAvg = 118.0 + offset,
                    bpDiastolicAvg = 76.0 + offset,
                    bpReadingCount = 2,
                    bpAmSystolicAvg = 116.0,
                    bpAmDiastolicAvg = 75.0,
                    bpPmSystolicAvg = 121.0,
                    bpPmDiastolicAvg = 78.0,
                    spo2Pct = 97.5 + (offset * 0.1),
                    respiratoryRateBpm = 14.5 + (offset * 0.2),
                    nutritionCaloriesKcal = 2150.0,
                    nutritionProteinGrams = 155.0,
                    nutritionCarbsGrams = 210.0,
                    nutritionFatGrams = 70.0,
                    caffeineMg = 160.0,
                ),
            )
        }
        return ScoringEngine.recomputeSeries(list, sleepTargetMinutes = 450)
    }

    @Test
    fun resolveWidgetLayout_compactModes() {
        assertEquals(WidgetLayoutMode.COMPACT_2X1, resolveWidgetLayout(140f, 70f).mode)
        assertEquals(WidgetLayoutMode.STANDARD_2X2, resolveWidgetLayout(150f, 150f).mode)
        assertEquals(WidgetLayoutMode.WIDE_3X2, resolveWidgetLayout(220f, 150f).mode)
        assertEquals(WidgetLayoutMode.WIDE_4X2, resolveWidgetLayout(300f, 150f).mode)
    }

    @Test
    fun resolveWidgetLayout_narrowTallEscalatesBoxCount() {
        val b3 = resolveWidgetLayout(150f, 240f)
        assertEquals(WidgetLayoutMode.NARROW_TALL, b3.mode)
        assertEquals(3, b3.narrowBoxCount)

        val b4 = resolveWidgetLayout(150f, 330f)
        assertEquals(WidgetLayoutMode.NARROW_TALL, b4.mode)
        assertEquals(4, b4.narrowBoxCount)

        val b5 = resolveWidgetLayout(150f, 420f)
        assertEquals(WidgetLayoutMode.NARROW_TALL, b5.mode)
        assertEquals(5, b5.narrowBoxCount)

        val b6 = resolveWidgetLayout(150f, 520f)
        assertEquals(WidgetLayoutMode.NARROW_TALL, b6.mode)
        assertEquals(6, b6.narrowBoxCount)
    }

    @Test
    fun resolveWidgetLayout_dashboardProgressiveExpansion() {
        val d5x3 = resolveWidgetLayout(360f, 230f)
        assertEquals(WidgetLayoutMode.DASHBOARD, d5x3.mode)
        assertFalse(d5x3.showBodyAndBpRow)
        assertFalse(d5x3.showHealthMonitorStrip)
        assertFalse(d5x3.showSleepDetailsCard)
        assertFalse(d5x3.showVitalsAndNutritionRow)
        assertFalse(d5x3.showSevenDayRecoveryCard)
        assertFalse(d5x3.showSevenDayActivityCard)

        val d5x4 = resolveWidgetLayout(360f, 340f)
        assertEquals(WidgetLayoutMode.DASHBOARD, d5x4.mode)
        assertTrue(d5x4.showBodyAndBpRow)
        assertTrue(d5x4.showHealthMonitorStrip)
        assertEquals(5, d5x4.maxMonitorPills)
        assertFalse(d5x4.showSleepDetailsCard)
        assertFalse(d5x4.showVitalsAndNutritionRow)
        assertFalse(d5x4.showSevenDayRecoveryCard)
        assertFalse(d5x4.showSevenDayActivityCard)

        val dNarrowDash = resolveWidgetLayout(280f, 340f)
        assertEquals(WidgetLayoutMode.DASHBOARD, dNarrowDash.mode)
        assertEquals(4, dNarrowDash.maxMonitorPills)
        assertFalse(dNarrowDash.showSyncedTime)

        val d5x5 = resolveWidgetLayout(360f, 430f)
        assertTrue(d5x5.showSleepDetailsCard)
        assertFalse(d5x5.showVitalsAndNutritionRow)

        val d5x6 = resolveWidgetLayout(360f, 520f)
        assertTrue(d5x6.showVitalsAndNutritionRow)
        assertFalse(d5x6.showSevenDayRecoveryCard)

        val d5x7 = resolveWidgetLayout(360f, 610f)
        assertTrue(d5x7.showSevenDayRecoveryCard)
        assertFalse(d5x7.showSevenDayActivityCard)

        val d5x8 = resolveWidgetLayout(380f, 700f)
        assertTrue(d5x8.showSevenDayRecoveryCard)
        assertTrue(d5x8.showSevenDayActivityCard)
    }

    @Test
    fun snapshotBuilder_emptyInputReturnsSafeDefaults() {
        val snapshot = BaselineWidgetSnapshotBuilder.build(
            allDays = emptyList(),
            prefs = BaselinePreferences(),
            now = refNow,
            zoneId = zone,
        )

        assertFalse(snapshot.hasRecovery)
        assertFalse(snapshot.hasStrain)
        assertEquals("—", snapshot.weightDisplay)
        assertEquals("—", snapshot.sleepDisplay)
        assertEquals("—", snapshot.stepsDisplay)
        assertEquals("—", snapshot.bp7dDisplay)
        assertFalse(snapshot.showNutrition)
        assertFalse(snapshot.hasRespiratoryVitals)
        assertTrue(snapshot.sevenDayTrend.isEmpty())
    }

    @Test
    fun snapshotBuilder_fullSeriesPopulatesAllDashboardSections() {
        val days = makeSeries(20)
        val syncEpochMs = refNow.minusMinutes(15).toInstant(zone).toEpochMilli()
        val prefs = BaselinePreferences(
            weightUnit = WeightUnit.LBS,
            sleepTargetMinutes = 450,
            lastSyncEpochMs = syncEpochMs,
        )

        val snapshot = BaselineWidgetSnapshotBuilder.build(
            allDays = days,
            prefs = prefs,
            now = refNow,
            zoneId = zone,
        )

        assertTrue(snapshot.hasRecovery)
        assertTrue(snapshot.recoveryPct in 0..100)
        assertEquals(0, snapshot.warmupDaysRemaining)
        assertTrue(snapshot.hasStrain)
        assertTrue(snapshot.strainScore in 0..100)
        assertTrue(snapshot.strainTargetDisplay.startsWith("Target "))
        assertTrue(snapshot.hrvDisplay.endsWith("ms"))
        assertTrue(snapshot.rhrDisplay.endsWith("bpm"))
        assertTrue(snapshot.sleepDisplay.contains("h"))
        assertTrue(snapshot.sleepWindowDisplay.contains("–"))
        assertTrue(snapshot.sleepConsistencyDisplay.contains("Consistency"))
        assertTrue(snapshot.sleepEfficiencyDisplay.contains("Eff"))
        assertTrue(snapshot.sleepDeepMinutes > 0)
        assertTrue(snapshot.sleepRemMinutes > 0)
        assertTrue(snapshot.weightDisplay.endsWith("lbs"))
        assertTrue(snapshot.weeklyDeltaDisplay.contains("lbs/wk"))
        assertTrue(snapshot.bodyCompDisplay.contains("BF"))
        assertTrue(snapshot.bp7dDisplay.contains("/"))
        assertTrue(snapshot.bp30dDisplay.contains("/"))
        assertTrue(snapshot.bpZoneLabel.isNotBlank())
        assertTrue(snapshot.bpAmPmDisplay.contains("AM"))
        assertTrue(snapshot.bpAmPmDisplay.contains("PM"))
        assertTrue(snapshot.showNutrition)
        assertTrue(snapshot.nutritionCalDisplay.contains("kcal"))
        assertTrue(snapshot.nutritionMacrosDisplay.contains("P "))
        assertTrue(snapshot.caffeineDisplay.contains("mg"))
        assertTrue(snapshot.hasRespiratoryVitals)
        assertTrue(snapshot.spo2Display.contains("%"))
        assertTrue(snapshot.respRateDisplay.contains("br/m"))
        assertTrue(snapshot.syncedTimeLabel.isNotBlank())
        assertTrue(snapshot.healthMonitor.size >= 5)
        assertEquals(7, snapshot.sevenDayTrend.size)
        assertTrue(snapshot.sevenDayTrend.last().isToday)
        assertTrue(snapshot.sevenDayTrend.dropLast(1).none { it.isToday })
        assertTrue(snapshot.avg7dStepsDisplay != "—")
        assertTrue(snapshot.avg7dRecoveryDisplay != "—")
    }

    @Test
    fun snapshotBuilder_respectsKgWeightUnit() {
        val days = makeSeries(12)
        val snapshot = BaselineWidgetSnapshotBuilder.build(
            allDays = days,
            prefs = BaselinePreferences(weightUnit = WeightUnit.KG),
            now = refNow,
            zoneId = zone,
        )

        assertTrue(snapshot.weightDisplay.endsWith("kg"))
        assertTrue(snapshot.weeklyDeltaDisplay.contains("kg/wk"))
    }

    @Test
    fun widgetState_jsonCodecRoundTripAndFallback() {
        val days = makeSeries(12)
        val original = BaselineWidgetSnapshotBuilder.build(
            allDays = days,
            prefs = BaselinePreferences(weightUnit = WeightUnit.LBS),
            now = refNow,
            zoneId = zone,
        )

        val encoded = BaselineWidgetState.encodeSnapshot(original)
        val decoded = BaselineWidgetState.decodeSnapshotJson(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)

        assertNull(BaselineWidgetState.decodeSnapshotJson(null))
        assertNull(BaselineWidgetState.decodeSnapshotJson(""))
        assertNull(BaselineWidgetState.decodeSnapshotJson("{not valid json"))

        val fallback = BaselineWidgetState.decodeSnapshot(emptyPreferences())
        assertEquals("—", fallback.weightDisplay)
        assertFalse(fallback.hasRecovery)

        val legacyPrefs = mutablePreferencesOf(
            BaselineWidgetState.KEY_DATE_LABEL to "Dec 26",
            BaselineWidgetState.KEY_HAS_RECOVERY to true,
            BaselineWidgetState.KEY_RECOVERY_PCT to 82,
            BaselineWidgetState.KEY_WEIGHT_DISPLAY to "175.0 lbs",
            BaselineWidgetState.KEY_WEEKLY_DELTA_DISPLAY to "-0.50 lbs/wk",
            BaselineWidgetState.KEY_SLEEP_DISPLAY to "7h 30m",
            BaselineWidgetState.KEY_STRAIN_DISPLAY to "64",
            BaselineWidgetState.KEY_STRAIN_TARGET_DISPLAY to "Target 55–80",
            BaselineWidgetState.KEY_STEPS_DISPLAY to "9,200",
        )
        val fromLegacy = BaselineWidgetState.decodeSnapshot(legacyPrefs)
        assertEquals("Dec 26", fromLegacy.dateLabel)
        assertTrue(fromLegacy.hasRecovery)
        assertEquals(82, fromLegacy.recoveryPct)
        assertEquals("175.0 lbs", fromLegacy.weightDisplay)
        assertEquals("9,200", fromLegacy.stepsDisplay)
    }

    @Test
    fun computeSleepStageSegments_handlesEmptyAndSumsToOne() {
        assertTrue(computeSleepStageSegments(0, 0, 0, 0).isEmpty())

        val segments = computeSleepStageSegments(deep = 90, rem = 110, light = 240, awake = 20)
        assertEquals(4, segments.size)
        assertTrue(segments.all { it.fraction > 0f })
        val sum = segments.sumOf { it.fraction.toDouble() }
        assertTrue(abs(sum - 1.0) < 0.001)

        val partial = computeSleepStageSegments(deep = 60, rem = 0, light = 180, awake = 0)
        assertEquals(2, partial.size)
        val partialSum = partial.sumOf { it.fraction.toDouble() }
        assertTrue(abs(partialSum - 1.0) < 0.001)
    }

    @Test
    fun snapshotBuilder_populatesActiveHoursDisplay() {
        val series = makeSeries(10)
        val snap = BaselineWidgetSnapshotBuilder.build(series, BaselinePreferences(), refNow, zone)
        assertEquals("${series.last().activeHours} active hrs", snap.activeHoursDisplay)
    }
}
