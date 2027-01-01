package com.baseline.app.data.backup

import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.model.WorkdayDay
import com.baseline.app.domain.model.WorkdaySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineBackupCodecTest {

    @Test
    fun roundTripsV3SnapshotAndSettings() {
        val day = DailyMetricSnapshot(
            dateIso = "2026-12-21",
            hrvRmssdMs = 64.5,
            restingHrBpm = 53.0,
            sleepMinutes = 450,
            sleepRemMinutes = 95,
            sleepDeepMinutes = 85,
            sleepLightMinutes = 240,
            sleepAwakeMinutes = 30,
            sleepEfficiencyPct = 93.3,
            steps = 11234L,
            activeHours = 9,
            longestSedentaryMinutes = 150,
            hourlyStepsCsv = "0,0,0,0,0,0,0,100,400,300,350,280,500,320,260,120,400,300,100,0,0,0,0,0",
            hourlyWorkoutMask = 1 shl 18,
            nutritionCaloriesKcal = 2250.0,
            nutritionProteinGrams = 155.0,
            nutritionCarbsGrams = 220.0,
            nutritionFatGrams = 70.0,
            caffeineMg = 180.0,
            spo2Pct = 97.8,
            respiratoryRateBpm = 14.2,
            weightKg = 78.4,
        )
        val prefs = BaselinePreferences(
            sleepTargetMinutes = 465,
            dayCutoffHour = 5,
            weightUnit = WeightUnit.KG,
            backfillDays = 180,
            activeHourStepThreshold = 200,
        )
        val json = BaselineBackupCodec.encode(listOf(day), prefs, exportedAtMs = 1700000000000L)
        val decoded = BaselineBackupCodec.decode(json)

        assertEquals(1, decoded.days.size)
        val out = decoded.days.first()
        assertEquals(9, out.activeHours)
        assertEquals(150, out.longestSedentaryMinutes)
        assertEquals(1 shl 18, out.hourlyWorkoutMask)
        assertEquals(200, decoded.settings.activeHourStepThreshold)
        assertEquals(95, out.sleepRemMinutes)
        assertEquals(85, out.sleepDeepMinutes)
        assertEquals(93.3, out.sleepEfficiencyPct!!, 0.01)
        assertEquals(155.0, out.nutritionProteinGrams!!, 0.01)
        assertEquals(180.0, out.caffeineMg!!, 0.01)
        assertEquals(97.8, out.spo2Pct!!, 0.01)
        assertEquals(14.2, out.respiratoryRateBpm!!, 0.01)
        assertEquals(WeightUnit.KG, decoded.settings.weightUnit)
        assertEquals(180, decoded.settings.backfillDays)
        assertEquals(465, decoded.settings.sleepTargetMinutes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonBaselineBackup() {
        BaselineBackupCodec.decode("""{"app":"Valence","check_ins":[]}""")
    }

    @Test
    fun ignoresUnknownFutureFields() {
        val json = """
            {
              "app": "Baseline",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "futureTopLevelField": true,
              "dailyMetrics": [
                {"dateIso": "2026-12-22", "hrvRmssdMs": 58.0, "unknownMetric": 99}
              ]
            }
        """.trimIndent()
        val decoded = BaselineBackupCodec.decode(json)
        assertEquals(1, decoded.days.size)
        assertEquals(58.0, decoded.days.first().hrvRmssdMs!!, 0.001)
    }

    @Test
    fun roundTripsSourcePriorities() {
        val priorities = mapOf(
            MetricSourceCategory.WORKOUTS to "com.fitbit.FitbitMobile",
            MetricSourceCategory.HRV to "com.ouraring.oura",
            MetricSourceCategory.WEIGHT_BODY_COMP to "com.withings.wiscale2",
            MetricSourceCategory.ALCOHOL to "com.wcg90.drinktracker",
            MetricSourceCategory.RESPIRATORY_RATE to "com.fitbit.FitbitMobile",
        )
        val prefs = BaselinePreferences(sourcePriorities = priorities)
        val json = BaselineBackupCodec.encode(emptyList(), prefs, exportedAtMs = 1700000000000L)
        val decoded = BaselineBackupCodec.decode(json)
        assertEquals(priorities, decoded.settings.sourcePriorities)
    }

    @Test
    fun legacyBackupWithoutSourcePriorities_decodesAsNull() {
        val json = """
            {
              "app": "Baseline",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "settings": {
                "sleepTargetMinutes": 450,
                "dayCutoffHour": 4,
                "weightUnit": "LBS",
                "backfillDays": 90
              },
              "dailyMetrics": []
            }
        """.trimIndent()
        val decoded = BaselineBackupCodec.decode(json)
        assertNull(decoded.settings.sourcePriorities)
        assertEquals(450, decoded.settings.sleepTargetMinutes)
    }

    @Test
    fun unknownCategoryInSourcePriorities_isIgnored() {
        val json = """
            {
              "app": "Baseline",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "settings": {
                "sourcePriorities": {
                  "WORKOUTS": "com.fitbit.FitbitMobile",
                  "FUTURE_UNKNOWN_CATEGORY": "com.example.app"
                }
              },
              "dailyMetrics": []
            }
        """.trimIndent()
        val decoded = BaselineBackupCodec.decode(json)
        assertEquals(
            mapOf(MetricSourceCategory.WORKOUTS to "com.fitbit.FitbitMobile"),
            decoded.settings.sourcePriorities,
        )
    }

    @Test
    fun roundTripsAlcoholTrackingStartDate() {
        val prefs = BaselinePreferences(alcoholTrackingStartDateIso = "2026-11-15")
        val json = BaselineBackupCodec.encode(emptyList(), prefs, exportedAtMs = 1700000000000L)
        val decoded = BaselineBackupCodec.decode(json)
        assertTrue(decoded.settings.hasAlcoholTrackingStartDate)
        assertEquals("2026-11-15", decoded.settings.alcoholTrackingStartDateIso)
    }

    @Test
    fun roundTripsAutoAlcoholTrackingStartDate() {
        val prefs = BaselinePreferences(alcoholTrackingStartDateIso = null)
        val json = BaselineBackupCodec.encode(emptyList(), prefs, exportedAtMs = 1700000000000L)
        val decoded = BaselineBackupCodec.decode(json)
        assertTrue(decoded.settings.hasAlcoholTrackingStartDate)
        assertNull(decoded.settings.alcoholTrackingStartDateIso)
    }

    @Test
    fun legacyBackupWithoutAlcoholTrackingStartDate_decodesAsNull() {
        val json = """
            {
              "app": "Baseline",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "settings": {
                "sleepTargetMinutes": 450
              },
              "dailyMetrics": []
            }
        """.trimIndent()
        val decoded = BaselineBackupCodec.decode(json)
        assertFalse(decoded.settings.hasAlcoholTrackingStartDate)
        assertNull(decoded.settings.alcoholTrackingStartDateIso)
    }

    @Test
    fun malformedAlcoholTrackingStartDate_isIgnored() {
        val json = """
            {
              "app": "Baseline",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "settings": {
                "alcoholTrackingStartDateIso": "not-a-date"
              },
              "dailyMetrics": []
            }
        """.trimIndent()
        val decoded = BaselineBackupCodec.decode(json)
        assertFalse(decoded.settings.hasAlcoholTrackingStartDate)
        assertNull(decoded.settings.alcoholTrackingStartDateIso)
    }

    @Test
    fun roundTripsWorkdayDaysAndSettings() {
        val prefs = BaselinePreferences(
            workdayCalendarEnabled = true,
            workdayCalendarIds = setOf("2", "5"),
            workdayMatchKeywords = "Work, Shift",
            workdayExcludeKeywords = "Time Off, PTO",
        )
        val workdayDays = listOf(
            WorkdayDay("2027-01-04", true, WorkdaySource.CALENDAR, 1700000000000L),
            WorkdayDay("2027-01-05", false, WorkdaySource.MANUAL, 1700000001000L),
        )
        val json = BaselineBackupCodec.encode(
            days = emptyList(),
            prefs = prefs,
            exportedAtMs = 1700000002000L,
            workdayDays = workdayDays,
        )
        val decoded = BaselineBackupCodec.decode(json)
        assertEquals(true, decoded.settings.workdayCalendarEnabled)
        assertEquals(setOf("2", "5"), decoded.settings.workdayCalendarIds)
        assertEquals("Work, Shift", decoded.settings.workdayMatchKeywords)
        assertEquals("Time Off, PTO", decoded.settings.workdayExcludeKeywords)
        assertEquals(workdayDays, decoded.workdayDays)
    }

    @Test
    fun legacyBackupWithoutWorkdayFields_defaultsCleanly() {
        val json = """
            {
              "app": "Baseline",
              "schemaVersion": 1,
              "exportedAt": 1700000000000,
              "settings": { "sleepTargetMinutes": 450 },
              "dailyMetrics": []
            }
        """.trimIndent()
        val decoded = BaselineBackupCodec.decode(json)
        assertNull(decoded.settings.workdayCalendarEnabled)
        assertNull(decoded.settings.workdayCalendarIds)
        assertNull(decoded.settings.workdayMatchKeywords)
        assertNull(decoded.settings.workdayExcludeKeywords)
        assertTrue(decoded.workdayDays.isEmpty())
    }
}
