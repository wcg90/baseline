package com.baseline.app.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.testing.unit.hasRunCallbackClickAction
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasStartActivityClickAction
import androidx.glance.testing.unit.hasText
import androidx.glance.testing.unit.hasTextEqualTo
import com.baseline.app.MainActivity
import org.junit.Test

class BaselineWidgetContentTest {

    private fun sampleSnapshot(
        showNutrition: Boolean = true,
        hasRespiratoryVitals: Boolean = true,
    ): BaselineWidgetSnapshot = BaselineWidgetSnapshot(
        dateLabel = "Sat, Dec 26",
        shortDateLabel = "Dec 26",
        syncedTimeLabel = "2:15 PM",
        hasRecovery = true,
        recoveryPct = 78,
        warmupDaysRemaining = 0,
        hrvDisplay = "58 ms",
        rhrDisplay = "54 bpm",
        hasStrain = true,
        strainScore = 62,
        strainDisplay = "62",
        strainTargetDisplay = "Target 55–80",
        strainTargetShort = "55–80",
        activeCaloriesDisplay = "540 kcal",
        sleepDisplay = "7h 32m",
        sleepWindowDisplay = "11:05 PM – 6:37 AM",
        sleepDebtDisplay = "Balanced",
        sleepDebtSeverity = 1,
        sleepConsistencyDisplay = "88% Consistency",
        sleepAvg7dDisplay = "7h 20m",
        sleepEfficiencyDisplay = "91% Eff",
        sleepRemMinutes = 104,
        sleepDeepMinutes = 86,
        sleepLightMinutes = 242,
        sleepAwakeMinutes = 20,
        stepsDisplay = "9,420",
        workoutSummaryDisplay = "1 workout · 40m",
        workouts7dSummary = "4 workouts",
        avg7dStepsDisplay = "8,850",
        avg7dRecoveryDisplay = "72%",
        weightDisplay = "175.4 lbs",
        weeklyDeltaDisplay = "-0.45 lbs/wk",
        weightSubDisplay = "Last 7 weigh-ins",
        bodyCompDisplay = "17.8% BF · 144.2 lbs",
        bp7dDisplay = "118/76",
        bp30dDisplay = "119/77",
        bpZoneLabel = "Normal",
        bpZoneCode = "NORMAL",
        bpReadings7dLabel = "6 readings",
        bpAmPmDisplay = "AM 116/75 · PM 121/78",
        hasRespiratoryVitals = hasRespiratoryVitals,
        spo2Display = "97.6%",
        respRateDisplay = "14.4 br/m",
        showNutrition = showNutrition,
        nutritionCalDisplay = "2,150 kcal",
        nutritionMacrosDisplay = "P 155g · C 210g · F 70g",
        caffeineDisplay = "160 mg",
        healthMonitor = listOf(
            WidgetMonitorItem("HRV", "58 ms", "+4%", "NORMAL"),
            WidgetMonitorItem("RHR", "54 bpm", "-1%", "NORMAL"),
            WidgetMonitorItem("SPO2", "97.6%", "0%", "NORMAL"),
            WidgetMonitorItem("RESP", "14.4", "0%", "NORMAL"),
            WidgetMonitorItem("SLEEP", "7h 32m", "+12m", "NORMAL"),
        ),
        sevenDayTrend = listOf(
            WidgetDayTrend("M", false, recoveryPct = 68, sleepMinutes = 430, steps = 8200L),
            WidgetDayTrend("T", false, recoveryPct = 71, sleepMinutes = 445, steps = 9100L),
            WidgetDayTrend("W", false, recoveryPct = 65, sleepMinutes = 415, steps = 7600L),
            WidgetDayTrend("T", false, recoveryPct = 74, sleepMinutes = 460, steps = 10200L),
            WidgetDayTrend("F", false, recoveryPct = 70, sleepMinutes = 438, steps = 8800L),
            WidgetDayTrend("S", false, recoveryPct = 76, sleepMinutes = 450, steps = 9500L),
            WidgetDayTrend("S", true, recoveryPct = 78, sleepMinutes = 452, steps = 9420L),
        ),
    )

    private fun renderWidget(
        snapshot: BaselineWidgetSnapshot,
        widthDp: Float,
        heightDp: Float,
        block: androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest.() -> Unit,
    ) = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(widthDp.dp, heightDp.dp))
        provideComposable {
            BaselineGlanceTheme {
                BaselineWidgetContent(
                    snapshot = snapshot,
                    plan = resolveWidgetLayout(widthDp, heightDp),
                    trendsActionProvider = { actionStartActivity<MainActivity>() },
                )
            }
        }
        block()
    }

    @Test
    fun compact2x1_rendersRecoveryWeightAndActions() = renderWidget(sampleSnapshot(), 140f, 70f) {
        onNode(hasText("Baseline")).assertExists()
        onNode(hasText("78%")).assertExists()
        onNode(hasText("Primed")).assertExists()
        onNode(hasText("175.4 lbs")).assertExists()
        onNode(hasStartActivityClickAction<MainActivity>()).assertExists()
        onNode(hasRunCallbackClickAction<RefreshWidgetActionCallback>()).assertExists()
        onNode(hasText("SLEEP ARCHITECTURE")).assertDoesNotExist()
    }

    @Test
    fun standard2x2_rendersRecoveryAndEwmaWeight() = renderWidget(sampleSnapshot(), 150f, 150f) {
        onNode(hasText("RECOVERY")).assertExists()
        onNode(hasText("EWMA WEIGHT")).assertExists()
        onNode(hasText("78%")).assertExists()
        onNode(hasText("175.4 lbs")).assertExists()
    }

    @Test
    fun wide3x2_addsSleepColumn() = renderWidget(sampleSnapshot(), 220f, 150f) {
        onNode(hasText("RECOVERY")).assertExists()
        onNode(hasText("SLEEP")).assertExists()
        onNode(hasText("EWMA WEIGHT")).assertExists()
        onNode(hasText("STEPS")).assertDoesNotExist()
    }

    @Test
    fun wide4x2_addsStepsColumn() = renderWidget(sampleSnapshot(), 300f, 150f) {
        onNode(hasText("RECOVERY")).assertExists()
        onNode(hasText("SLEEP")).assertExists()
        onNode(hasText("STEPS")).assertExists()
        onNode(hasText("EWMA WEIGHT")).assertExists()
    }

    @Test
    fun narrowTall_6BoxesRendersVerticalStack() = renderWidget(sampleSnapshot(), 150f, 520f) {
        onNode(hasText("RECOVERY")).assertExists()
        onNode(hasText("SLEEP")).assertExists()
        onNode(hasText("WEIGHT")).assertExists()
        onNode(hasText("ACTIVITY")).assertExists()
        onNode(hasText("BLOOD PRESSURE")).assertExists()
        onNode(hasText("HEALTH MONITOR")).assertExists()
    }

    @Test
    fun dashboard5x3_rendersTopTwoBandsOnly() = renderWidget(sampleSnapshot(), 360f, 230f) {
        onNode(hasText("RECOVERY")).assertExists()
        onNode(hasText("STRAIN")).assertExists()
        onNode(hasText("SLEEP")).assertExists()
        onNode(hasText("ACTIVITY")).assertExists()
        onNode(hasText("WEIGHT")).assertDoesNotExist()
        onNode(hasText("HEALTH MONITOR")).assertDoesNotExist()
        onNode(hasText("SLEEP ARCHITECTURE")).assertDoesNotExist()
        onNode(hasText("7-DAY RECOVERY & SLEEP")).assertDoesNotExist()
    }

    @Test
    fun dashboardFull_rendersAllEightBands() = renderWidget(sampleSnapshot(), 380f, 700f) {
        onNode(hasTextEqualTo("Baseline")).assertExists()
        onNode(hasTextEqualTo("· 2:15 PM")).assertExists()
        onNode(hasTextEqualTo("RECOVERY")).assertExists()
        onNode(hasTextEqualTo("STRAIN")).assertExists()
        onNode(hasTextEqualTo("High")).assertExists()
        onNode(hasTextEqualTo("Target 55–80")).assertExists()
        onNode(hasTextEqualTo("55–80")).assertDoesNotExist()
        // Appears in both DashboardSleepCard and the 5th Health Monitor pill.
        onAllNodes(hasTextEqualTo("SLEEP")).assertCountEquals(2)
        onNode(hasTextEqualTo("ACTIVITY")).assertExists()
        onNode(hasTextEqualTo("steps")).assertExists()
        onNode(hasTextEqualTo("WEIGHT")).assertExists()
        onNode(hasTextEqualTo("BLOOD PRESSURE")).assertExists()
        onNode(hasTextEqualTo("HEALTH MONITOR")).assertExists()
        onNode(hasTextEqualTo("SLEEP ARCHITECTURE")).assertExists()
        onNode(hasText("Awake 20m")).assertExists()
        onNode(hasTextEqualTo("NUTRITION")).assertExists()
        onNode(hasTextEqualTo("RESPIRATORY & O₂")).assertExists()
        onNode(hasTextEqualTo("7-DAY RECOVERY & SLEEP")).assertExists()
        onNode(hasTextEqualTo("7-DAY ACTIVITY")).assertExists()
    }

    @Test
    fun dashboardFallbackRow6_rendersBodyCompAndBpWorkouts() = renderWidget(
        sampleSnapshot(showNutrition = false, hasRespiratoryVitals = false),
        380f,
        520f,
    ) {
        onNode(hasText("BODY COMPOSITION")).assertExists()
        onNode(hasText("BP AM/PM & 7D")).assertExists()
        onNode(hasText("NUTRITION")).assertDoesNotExist()
        onNode(hasText("RESPIRATORY & O₂")).assertDoesNotExist()
    }
}
