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
import java.util.Locale

enum class GeminiExportRange(val label: String, val days: Int) {
    D30("30D", 30),
    D90("90D", 90),
}

object GeminiShareLauncher {
    const val GEMINI_PACKAGE = "com.google.android.apps.bard"
    private const val CHOOSER_TITLE = "Analyze in Gemini"

    fun buildCsvPrompt(
        days: List<DailyMetricSnapshot>,
        range: GeminiExportRange = GeminiExportRange.D30,
    ): String {
        val slice = days.sortedBy { it.date }.takeLast(range.days)
        val sb = StringBuilder()
        sb.appendLine("Analyze my last ${slice.size} days of health metrics from Baseline (offline Android dashboard).")
        sb.appendLine("Summarize recovery trends, sleep debt, HRV/RHR deviations, EWMA weight velocity (lbs/wk), BP AHA zones, and alcohol/activity impacts on next-day recovery.")
        sb.appendLine()
        sb.appendLine("date,recovery_pct,strain_pct,hrv_ms,rhr_bpm,sleep_min,steps,active_kcal,workout_min,weight_lbs,ewma_weight_lbs,body_fat_pct,bp_sys,bp_dia,alcohol_drinks")
        for (d in slice) {
            sb.appendLine(
                listOf(
                    d.dateIso,
                    d.recoveryScore.fmt(0),
                    d.strainScore.fmt(0),
                    d.hrvRmssdMs.fmt(1),
                    d.restingHrBpm.fmt(0),
                    d.sleepMinutes?.toString().orEmpty(),
                    d.steps?.toString().orEmpty(),
                    d.activeCaloriesKcal.fmt(0),
                    d.workoutMinutes?.toString().orEmpty(),
                    d.weightKg?.let { UnitConverter.kgToLbs(it) }.fmt(1),
                    d.ewmaWeightKg?.let { UnitConverter.kgToLbs(it) }.fmt(1),
                    d.bodyFatPct.fmt(1),
                    d.bpSystolicAvg.fmt(0),
                    d.bpDiastolicAvg.fmt(0),
                    d.alcoholDrinks.fmt(1),
                ).joinToString(","),
            )
        }
        return sb.toString()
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
