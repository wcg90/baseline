package com.baseline.app.ui.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.MoodDaySnapshot
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.AlcoholTrackingPolicy
import java.time.LocalDate
import java.util.Locale

enum class GeminiExportRange(val label: String, val days: Int) {
    D14("14D", 14),
    D30("30D", 30),
    D90("90D", 90),
    D180("180D", 180),
}

enum class GeminiPromptPreset(val label: String) {
    GENERAL("General"),
    SLEEP_AUDIT("Sleep Audit"),
    WEIGHT_NUTRITION("Weight & Nutrition"),
    BP_REVIEW("BP Review"),
}

data class ExternalCsvContext(
    val valenceLinked: Boolean = false,
    val moodsByDate: Map<String, MoodDaySnapshot> = emptyMap(),
    val regimenLinked: Boolean = false,
    val habits: List<HabitInfo> = emptyList(),
    val habitLogsByDate: Map<String, List<HabitLogDay>> = emptyMap(),
    val regimenExportDate: LocalDate? = null,
    val alcoholTrackingStartDate: LocalDate? = null,
    val workdayLinked: Boolean = false,
    val workdaysByDate: Map<String, Boolean> = emptyMap(),
)

object GeminiShareLauncher {
    const val GEMINI_PACKAGE = "com.google.android.apps.bard"
    private const val CHOOSER_TITLE = "Analyze in Gemini"

    fun buildCsvPrompt(
        days: List<DailyMetricSnapshot>,
        range: GeminiExportRange = GeminiExportRange.D30,
        externalContext: ExternalCsvContext = ExternalCsvContext(),
        preset: GeminiPromptPreset = GeminiPromptPreset.GENERAL,
        weightUnit: WeightUnit = WeightUnit.LBS,
        impactsSummaryLines: List<String> = emptyList(),
    ): String {
        val slice = days.sortedBy { it.date }.takeLast(range.days)
        val effectiveAlcoholStart = externalContext.alcoholTrackingStartDate
            ?: AlcoholTrackingPolicy.resolveStartDate(days, null)
        val sb = StringBuilder()
        val extras = buildList {
            if (externalContext.valenceLinked) add("Valence mood")
            if (externalContext.regimenLinked) add("Regimen habit completion")
            if (externalContext.workdayLinked) add("workday schedule")
        }
        val extraPhrase = if (extras.isNotEmpty()) ", plus ${extras.joinToString(" and ")}" else ""

        sb.appendLine("Analyze my last ${slice.size} days of health metrics from Baseline (offline Android dashboard).")
        val instruction = when (preset) {
            GeminiPromptPreset.GENERAL ->
                "Summarize recovery trends, sleep debt, HRV/RHR deviations, EWMA weight velocity (${weightUnit.label}/wk), BP AHA zones, and alcohol/activity impacts on next-day recovery$extraPhrase."
            GeminiPromptPreset.SLEEP_AUDIT ->
                "Run a focused sleep audit: duration vs. consistency, sleep efficiency and REM/Deep stages (if present), caffeine/alcohol effects, and 3 concrete steps to reduce sleep debt$extraPhrase."
            GeminiPromptPreset.WEIGHT_NUTRITION ->
                "Review my EWMA weight trend (${weightUnit.label}/wk), body fat %, calorie/macro intake (protein/carbs/fat if present), and activity energy balance. Highlight sustainability and practical adjustments$extraPhrase."
            GeminiPromptPreset.BP_REVIEW ->
                "Review my blood pressure trends, AHA categories, variability across days, and potential correlations with sleep, alcohol, RHR/HRV, and activity$extraPhrase. Frame questions I can ask my clinician."
        }
        sb.appendLine("$instruction Express sleep durations and sleep debt in hours and minutes (e.g., 7h 30m), not raw minutes.")

        if (impactsSummaryLines.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("# Key Impacts")
            impactsSummaryLines.forEach { sb.appendLine("- $it") }
        }
        sb.appendLine()

        val includeSleepStages = slice.any { (it.sleepRemMinutes ?: 0) > 0 || (it.sleepDeepMinutes ?: 0) > 0 }
        val includeSleepEff = slice.any { it.sleepEfficiencyPct != null }
        val includeSpo2 = slice.any { it.spo2Pct != null }
        val includeResp = slice.any { it.respiratoryRateBpm != null }
        val includeNutrition = slice.any {
            it.nutritionCaloriesKcal != null || it.nutritionProteinGrams != null ||
                it.nutritionCarbsGrams != null || it.nutritionFatGrams != null || it.caffeineMg != null
        }

        val unitTag = weightUnit.label
        val headerCols = buildList {
            addAll(
                listOf(
                    "date", "recovery_pct", "strain_pct", "hrv_ms", "rhr_bpm", "sleep_hours",
                    "steps", "active_kcal", "workout_min", "weight_$unitTag", "ewma_weight_$unitTag",
                    "body_fat_pct", "bp_sys", "bp_dia", "alcohol_drinks",
                ),
            )
            if (includeSleepStages) {
                add("sleep_rem_hours")
                add("sleep_deep_hours")
            }
            if (includeSleepEff) add("sleep_eff_pct")
            if (includeSpo2) add("spo2_pct")
            if (includeResp) add("resp_rate_bpm")
            if (includeNutrition) {
                add("nutrition_kcal")
                add("protein_g")
                add("carbs_g")
                add("fat_g")
                add("caffeine_mg")
            }
            if (externalContext.valenceLinked) {
                add("mood_pleasantness")
                add("mood_energy")
            }
            if (externalContext.regimenLinked) {
                add("habits_completed_pct")
            }
            if (externalContext.workdayLinked) {
                add("is_workday")
            }
        }
        sb.appendLine(headerCols.joinToString(","))

        for (d in slice) {
            val row = buildList {
                add(d.dateIso)
                add(d.recoveryScore.fmt(0))
                add(d.strainScore.fmt(0))
                add(d.hrvRmssdMs.fmt(1))
                add(d.restingHrBpm.fmt(0))
                add(d.sleepMinutes?.let { it / 60.0 }.fmt(2))
                add(d.steps?.toString().orEmpty())
                add(d.activeCaloriesKcal.fmt(0))
                add(d.workoutMinutes?.toString().orEmpty())
                add(d.weightKg?.let { UnitConverter.convertWeight(it, weightUnit) }.fmt(1))
                add(d.ewmaWeightKg?.let { UnitConverter.convertWeight(it, weightUnit) }.fmt(1))
                add(d.bodyFatPct.fmt(1))
                add(d.bpSystolicAvg.fmt(0))
                add(d.bpDiastolicAvg.fmt(0))
                add(AlcoholTrackingPolicy.effectiveAlcoholDrinks(d, effectiveAlcoholStart).fmt(1))

                if (includeSleepStages) {
                    add(d.sleepRemMinutes?.let { it / 60.0 }.fmt(2))
                    add(d.sleepDeepMinutes?.let { it / 60.0 }.fmt(2))
                }
                if (includeSleepEff) add(d.sleepEfficiencyPct.fmt(0))
                if (includeSpo2) add(d.spo2Pct.fmt(1))
                if (includeResp) add(d.respiratoryRateBpm.fmt(1))
                if (includeNutrition) {
                    add(d.nutritionCaloriesKcal.fmt(0))
                    add(d.nutritionProteinGrams.fmt(0))
                    add(d.nutritionCarbsGrams.fmt(0))
                    add(d.nutritionFatGrams.fmt(0))
                    add(d.caffeineMg.fmt(0))
                }
                if (externalContext.valenceLinked) {
                    val mood = externalContext.moodsByDate[d.dateIso]
                    add(mood?.avgPleasantness.fmt(2))
                    add(mood?.avgEnergy.fmt(2))
                }
                if (externalContext.regimenLinked) {
                    val pct = computeHabitsCompletedPct(
                        date = d.date,
                        habits = externalContext.habits,
                        logsForDate = externalContext.habitLogsByDate[d.dateIso].orEmpty(),
                        regimenExportDate = externalContext.regimenExportDate,
                    )
                    add(pct.fmt(0))
                }
                if (externalContext.workdayLinked) {
                    val worked = externalContext.workdaysByDate[d.dateIso]
                    add(when (worked) {
                        true -> "1"
                        false -> "0"
                        null -> ""
                    })
                }
            }
            sb.appendLine(row.joinToString(","))
        }
        return sb.toString()
    }

    internal fun computeHabitsCompletedPct(
        date: LocalDate,
        habits: List<HabitInfo>,
        logsForDate: List<HabitLogDay>,
        regimenExportDate: LocalDate?,
    ): Double? {
        if (regimenExportDate != null && date.isAfter(regimenExportDate)) return null
        val eligible = habits.filter { habit ->
            if (habit.isArchived) return@filter false
            val earliest = habit.earliestLoggedDateIso?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
            } ?: return@filter false
            !date.isBefore(earliest)
        }
        if (eligible.isEmpty()) return null
        val eligibleIds = eligible.mapTo(HashSet()) { it.habitId }
        val relevantLogs = logsForDate.filter { it.habitId in eligibleIds }
        if (relevantLogs.isEmpty()) return null
        val completedIds = relevantLogs.filter { it.completed }.map { it.habitId }.toSet()
        val done = eligible.count { it.habitId in completedIds }
        return (done.toDouble() / eligible.size.toDouble()) * 100.0
    }

    fun launch(context: Context, payload: String): Boolean {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, payload)
            setPackage(GEMINI_PACKAGE)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return try {
            context.startActivity(sendIntent)
            true
        } catch (_: ActivityNotFoundException) {
            sendIntent.setPackage(null)
            val chooser = Intent.createChooser(sendIntent, CHOOSER_TITLE).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            try {
                context.startActivity(chooser)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }

    fun launchOrToast(context: Context, payload: String) {
        if (!launch(context, payload)) {
            Toast.makeText(context, "No app available to share text.", Toast.LENGTH_SHORT).show()
        }
    }

    fun copyToClipboard(context: Context, payload: String): Boolean {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("Baseline Gemini Prompt", payload))
        return true
    }

    fun copyOrToast(context: Context, payload: String) {
        val copied = copyToClipboard(context, payload)
        if (!copied) {
            Toast.makeText(context, "Unable to copy to clipboard.", Toast.LENGTH_SHORT).show()
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
        }
    }

    private fun Double?.fmt(decimals: Int): String {
        if (this == null) return ""
        return String.format(Locale.US, "%.${decimals}f", this)
    }
}
