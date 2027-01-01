package com.baseline.app.domain

import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.MorningBriefInsight
import com.baseline.app.notifications.MorningBriefPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class MorningBriefPolicyTest {

    private val sleepLanded = DailyMetricSnapshot(
        dateIso = "2026-10-10",
        sleepMinutes = 445,
        recoveryScore = 76.0,
        hrvRmssdMs = 64.0,
        restingHrBpm = 54.0,
    )

    @Test
    fun shouldSend_trueWhenInsideWindowSleepLandedAndNotYetSent() {
        assertTrue(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(8, 30),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = "2026-10-09",
                todayMetric = sleepLanded,
            ),
        )
    }

    @Test
    fun shouldSend_falseWhenAlreadySentToday() {
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(9, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = "2026-10-10",
                todayMetric = sleepLanded,
            ),
        )
    }

    @Test
    fun shouldSend_falseOutsideDeliveryWindow() {
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(6, 59),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded,
            ),
        )
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(11, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded,
            ),
        )
    }

    @Test
    fun shouldSend_falseBeforeSleepLandsOrWhenDisabledOrNoPermission() {
        val noSleep = sleepLanded.copy(sleepMinutes = null)
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(8, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = noSleep,
            ),
        )
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = false,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(8, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded,
            ),
        )
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = false,
                nowLocalTime = LocalTime.of(8, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded,
            ),
        )
    }

    @Test
    fun shouldSend_requiresAtLeast180MinutesOfOvernightSleep() {
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(8, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded.copy(sleepMinutes = 45),
            ),
        )
        assertFalse(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(8, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded.copy(sleepMinutes = 179),
            ),
        )
        assertTrue(
            MorningBriefPolicy.shouldSendBrief(
                enabled = true,
                hasNotificationPermission = true,
                nowLocalTime = LocalTime.of(8, 0),
                logicalTodayIso = "2026-10-10",
                windowStartHour = 7,
                windowEndHour = 11,
                lastBriefSentDateIso = null,
                todayMetric = sleepLanded.copy(sleepMinutes = 180),
            ),
        )
    }

    @Test
    fun buildBriefContent_includesRecoveryHrvRhrAndSleep() {
        val (title, body) = MorningBriefPolicy.buildBriefContent(sleepLanded, null, null)
        assertTrue(title.contains("76%"))
        assertTrue(body.contains("7h 25m"))
        assertTrue(body.contains("64 ms"))
        assertTrue(body.contains("54 bpm"))
    }

    @Test
    fun buildBriefContent_enrichesBodyWithAiInsightWhenPresent() {
        val insight = MorningBriefInsight(
            dateIso = "2026-10-10",
            headline = "Recovery climbed to 76%",
            notableTrend = "Your HRV beat your 14d average after a steady sleep week.",
            actionableTip = "Aim for a moderate-to-high aerobic session today.",
            model = "gemini-3.5-flash-lite",
            generatedAtEpochMs = 1_700_000_000_000L,
        )
        val (title, body) = MorningBriefPolicy.buildBriefContent(
            today = sleepLanded,
            sleepDebt = null,
            weightSummary = null,
            aiInsight = insight,
        )
        assertTrue(title.contains("76%"))
        assertTrue(body.contains("Recovery climbed to 76%"))
        assertTrue(body.contains("Your HRV beat your 14d average after a steady sleep week."))
        assertTrue(body.contains("Tip: Aim for a moderate-to-high aerobic session today."))
        assertTrue(body.contains("7h 25m"))
        assertTrue(body.contains("64 ms"))
    }
}
