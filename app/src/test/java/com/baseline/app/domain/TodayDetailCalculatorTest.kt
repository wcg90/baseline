package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HealthFlagLevel
import com.baseline.app.domain.model.HealthMonitorKind
import com.baseline.app.domain.scoring.ScoringEngine
import com.baseline.app.domain.scoring.SleepDebtCalculator
import com.baseline.app.domain.scoring.TodayDetailCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TodayDetailCalculatorTest {

    private val refDate = LocalDate.of(2026, 12, 20)
    private val zone = ZoneOffset.UTC

    private fun makeSeries(daysCount: Int): List<DailyMetricSnapshot> {
        val list = mutableListOf<DailyMetricSnapshot>()
        for (i in daysCount - 1 downTo 0) {
            val d = refDate.minusDays(i.toLong())
            val sleepStart = d.minusDays(1).atTime(23, (i % 3) * 15).toInstant(zone).toEpochMilli()
            val sleepEnd = d.atTime(6, 30).plusMinutes(((i % 3) * 15).toLong()).toInstant(zone).toEpochMilli()
            val offset = (i % 5) - 2
            list.add(
                DailyMetricSnapshot(
                    dateIso = d.toString(),
                    hrvRmssdMs = 50.0 + offset * 2.0,
                    restingHrBpm = 56.0 - offset * 0.5,
                    sleepMinutes = 450 + offset * 15,
                    sleepStartEpochMs = sleepStart,
                    sleepEndEpochMs = sleepEnd,
                    steps = 8000L + offset * 1000L,
                    activeCaloriesKcal = 500.0 + offset * 50.0,
                    workoutMinutes = 30 + offset * 10,
                    workoutCount = if (offset >= 0) 1 else 0,
                    weightKg = 80.0 + offset * 0.2,
                    bodyFatPct = 18.0,
                    leanMassKg = 65.6,
                    bpSystolicAvg = 118.0 + offset,
                    bpDiastolicAvg = 76.0 + offset,
                    bpReadingCount = 2,
                    bpAmSystolicAvg = 116.0,
                    bpAmDiastolicAvg = 75.0,
                    bpPmSystolicAvg = 122.0,
                    bpPmDiastolicAvg = 78.0,
                    nutritionCaloriesKcal = 2100.0,
                    alcoholDrinks = 1.0,
                ),
            )
        }
        return ScoringEngine.recomputeSeries(list, sleepTargetMinutes = 450)
    }

    @Test
    fun emptyInput_returnsSafeWarmupDefaults() {
        val bundle = TodayDetailCalculator.build(
            todayMetric = null,
            sortedDays = emptyList(),
            prior60Days = emptyList(),
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = SleepDebtCalculator.compute(emptyList(), 450, zone),
            weightSummary = WeightEwmaCalculator.summarize(emptyList(), refDate),
            bpSummary = ScoringEngine.summarizeBloodPressure(emptyList(), refDate),
            healthMonitor = emptyList(),
        )

        assertEquals(7, bundle.recovery.warmupDaysRemaining)
        assertEquals(7, bundle.strain.warmupDaysRemaining)
        assertTrue(bundle.recovery.takeaway.isNotBlank())
        assertTrue(bundle.strain.takeaway.isNotBlank())
        assertTrue(bundle.sleep.takeaway.isNotBlank())
        assertTrue(bundle.weight.takeaway.isNotBlank())
        assertTrue(bundle.bloodPressure.takeaway.isNotBlank())
        assertTrue(bundle.activity.takeaway.isNotBlank())
        assertTrue(bundle.healthMonitorByKind.isEmpty())
    }

    @Test
    fun recoveryContributors_reweightWhenSleepMissing() {
        val base = makeSeries(15)
        val prior = base.dropLast(1)
        val today = base.last().copy(sleepMinutes = null)

        val bundle = TodayDetailCalculator.build(
            todayMetric = today,
            sortedDays = prior + today,
            prior60Days = prior,
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = SleepDebtCalculator.compute(prior + today, 450, zone),
            weightSummary = WeightEwmaCalculator.summarize(prior + today, refDate),
            bpSummary = ScoringEngine.summarizeBloodPressure(prior + today, refDate),
            healthMonitor = ScoringEngine.computeHealthMonitor(today, prior),
        )

        val hrv = bundle.recovery.contributors.first { it.label == "HRV" }
        val rhr = bundle.recovery.contributors.first { it.label == "Resting HR" }
        val sleep = bundle.recovery.contributors.first { it.label == "Sleep" }

        assertEquals(45, hrv.nominalWeightPct)
        assertEquals(35, rhr.nominalWeightPct)
        assertEquals(20, sleep.nominalWeightPct)
        assertEquals(56, hrv.effectiveWeightPct) // 45 / 80 = 56.25%
        assertEquals(44, rhr.effectiveWeightPct) // 35 / 80 = 43.75%
        assertNull(sleep.effectiveWeightPct)
        assertNotNull(hrv.zScore)
        assertNotNull(rhr.zScore)
        assertNull(sleep.zScore)
    }

    @Test
    fun strainContributors_matchScoringEngineP90Scale() {
        val series = makeSeries(15)
        val prior = series.dropLast(1)
        val today = series.last()

        val bundle = TodayDetailCalculator.build(
            todayMetric = today,
            sortedDays = series,
            prior60Days = prior,
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = SleepDebtCalculator.compute(series, 450, zone),
            weightSummary = WeightEwmaCalculator.summarize(series, refDate),
            bpSummary = ScoringEngine.summarizeBloodPressure(series, refDate),
            healthMonitor = ScoringEngine.computeHealthMonitor(today, prior),
        )

        assertEquals(3, bundle.strain.contributors.size)
        val cal = bundle.strain.contributors.first { it.label == "Active Calories" }
        assertNotNull(cal.p90Display)
        assertNotNull(cal.avg60dDisplay)
        assertNotNull(cal.componentScore)
        assertTrue(cal.componentScore!! in 0.0..100.0)
        assertEquals(7, bundle.strain.recent7Days.size)
    }

    @Test
    fun sleepWeightBpActivityAndMonitorDetails_populateCorrectly() {
        val series = makeSeries(15)
        val prior = series.dropLast(1)
        val today = series.last().copy(
            hrvRmssdMs = 80.0, // Well above baseline -> ALERT
            nutritionCaloriesKcal = 2250.0,
            alcoholDrinks = 0.0, // Should be omitted when not positive
        )
        val updated = prior + today
        val sleepDebt = SleepDebtCalculator.compute(updated, 450, zone)
        val weightSummary = WeightEwmaCalculator.summarize(updated, refDate)
        val bpSummary = ScoringEngine.summarizeBloodPressure(updated, refDate)
        val monitor = ScoringEngine.computeHealthMonitor(today, prior)

        val bundle = TodayDetailCalculator.build(
            todayMetric = today,
            sortedDays = updated,
            prior60Days = prior,
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = sleepDebt,
            weightSummary = weightSummary,
            bpSummary = bpSummary,
            healthMonitor = monitor,
        )

        // Sleep: newest-first 7 nights + circular SDs surfaced
        assertEquals(7, bundle.sleep.recent7Nights.size)
        assertEquals(refDate, bundle.sleep.recent7Nights.first().date)
        assertNotNull(bundle.sleep.summary?.avgSleepMinutes7d)
        assertNotNull(bundle.sleep.summary?.bedtimeStdDevMinutes)
        assertNotNull(bundle.sleep.summary?.wakeTimeStdDevMinutes)

        // Health monitor: all 5 core kinds populated (SpO2 & Resp Rate omitted when absent)
        assertEquals(5, bundle.healthMonitorByKind.size)
        val hrvDetail = bundle.healthMonitorByKind.getValue(HealthMonitorKind.HRV)
        assertEquals(HealthFlagLevel.ALERT, hrvDetail.item.flag)
        assertEquals(14, hrvDetail.sampleCount)
        assertNotNull(hrvDetail.baselineMeanDisplay)
        assertNotNull(hrvDetail.baselineStdDevDisplay)
        assertEquals(7, hrvDetail.recent7Days.size)
        assertNotNull(bundle.healthMonitorByKind.getValue(HealthMonitorKind.BLOOD_PRESSURE).baselineMeanDisplay)

        // Weight: raw - ewma delta & lean mass
        assertEquals(
            weightSummary.latestRawKg!! - weightSummary.latestEwmaKg!!,
            bundle.weight.rawMinusEwmaKg!!,
            1e-6,
        )
        assertEquals(65.6, bundle.weight.summary?.latestLeanMassKg!!, 1e-6)
        assertEquals(7, bundle.weight.recentWeighIns.size)

        // BP: AM/PM 7d & 30d splits + today's reading
        assertEquals(116.0, bundle.bloodPressure.amAvg7d!!.first, 1e-6)
        assertEquals(75.0, bundle.bloodPressure.amAvg7d!!.second, 1e-6)
        assertEquals(122.0, bundle.bloodPressure.pmAvg30d!!.first, 1e-6)
        assertEquals(78.0, bundle.bloodPressure.pmAvg30d!!.second, 1e-6)
        assertEquals(today.bpSystolicAvg, bundle.bloodPressure.today?.bpSystolicAvg)

        // Activity: 7d averages, 60d p90s, nutrition shown, 0 alcohol omitted
        assertNotNull(bundle.activity.avg7dSteps)
        assertNotNull(bundle.activity.p90Steps60d)
        assertNotNull(bundle.activity.avg7dWorkoutMinutes)
        assertNotNull(bundle.activity.p90WorkoutMinutes60d)
        assertNotNull(bundle.activity.avg7dActiveCaloriesKcal)
        assertNotNull(bundle.activity.p90ActiveCalories60d)
        assertEquals(2250.0, bundle.activity.nutritionCaloriesToday!!, 1e-6)
        assertNull(bundle.activity.alcoholDrinksToday)
        assertEquals(7, bundle.activity.recent7Days.size)
    }

    @Test
    fun healthMonitor_weightFiltersNullWeighIns() {
        val series = makeSeries(10).mapIndexed { idx, d ->
            if (idx % 2 == 0) d.copy(weightKg = null, ewmaWeightKg = null) else d
        }
        val today = series.last()
        val weightSummary = WeightEwmaCalculator.summarize(series, refDate)
        val bundle = TodayDetailCalculator.build(
            todayMetric = today,
            sortedDays = series,
            prior60Days = series.dropLast(1),
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = SleepDebtCalculator.compute(series, 450, zone),
            weightSummary = weightSummary,
            bpSummary = ScoringEngine.summarizeBloodPressure(series, refDate),
            healthMonitor = ScoringEngine.computeHealthMonitor(today, series.dropLast(1)),
        )
        assertTrue(bundle.weight.recentWeighIns.all { it.weightKg != null })
        assertEquals(5, bundle.weight.recentWeighIns.size)
    }

    @Test
    fun nutrition_averagesIncludeExplicitZeroAndExcludeNull() {
        val days = listOf(
            DailyMetricSnapshot(
                dateIso = refDate.minusDays(2).toString(),
                nutritionCaloriesKcal = 2000.0,
                nutritionProteinGrams = 100.0,
                caffeineMg = 200.0,
            ),
            DailyMetricSnapshot(
                dateIso = refDate.minusDays(1).toString(),
                // Untracked day (all null) must NOT dilute averages
            ),
            DailyMetricSnapshot(
                dateIso = refDate.toString(),
                nutritionCaloriesKcal = 0.0,
                nutritionProteinGrams = 0.0,
                caffeineMg = 0.0,
            ),
        )
        val bundle = TodayDetailCalculator.build(
            todayMetric = days.last(),
            sortedDays = days,
            prior60Days = emptyList(),
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = SleepDebtCalculator.compute(days, 450, zone),
            weightSummary = WeightEwmaCalculator.summarize(days, refDate),
            bpSummary = ScoringEngine.summarizeBloodPressure(days, refDate),
            healthMonitor = emptyList(),
        )
        assertEquals(1000.0, bundle.nutrition.avg7dCalories!!, 1e-6)
        assertEquals(50.0, bundle.nutrition.avg7dProtein!!, 1e-6)
        assertEquals(100.0, bundle.nutrition.avg7dCaffeine!!, 1e-6)
        assertEquals(2, bundle.nutrition.recent7Days.size)
    }

    @Test
    fun activity_flagsHighOutputDayWithLongSedentaryStretch() {
        val today = DailyMetricSnapshot(
            dateIso = refDate.toString(),
            steps = 10_500L,
            workoutMinutes = 45,
            activeHours = 5,
            longestSedentaryMinutes = 240,
            hourlyStepsCsv = "0,0,0,0,0,0,0,0,300,5000,0,0,0,0,0,0,300,400,300,0,0,0,0,0",
            hourlyWorkoutMask = 1 shl 9,
        )
        val bundle = TodayDetailCalculator.build(
            todayMetric = today,
            sortedDays = listOf(today),
            prior60Days = emptyList(),
            referenceDate = refDate,
            sleepTargetMinutes = 450,
            sleepDebt = SleepDebtCalculator.compute(listOf(today), 450, zone),
            weightSummary = WeightEwmaCalculator.summarize(listOf(today), refDate),
            bpSummary = ScoringEngine.summarizeBloodPressure(listOf(today), refDate),
            healthMonitor = emptyList(),
            activeHourStepThreshold = 250,
        )
        assertEquals(5, bundle.activity.activeHoursToday)
        assertEquals(240, bundle.activity.longestSedentaryMinutesToday)
        assertNotNull(bundle.activity.hourlyStepsToday)
        assertTrue(bundle.activity.takeaway.contains("4h"))
    }
}
