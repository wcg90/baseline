package com.baseline.app.ui.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.core.content.FileProvider
import com.baseline.app.domain.UnitConverter
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.scoring.BpSummaryCalculator
import com.baseline.app.domain.scoring.WeightEwmaCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Generates an offline, clinician-ready Letter-sized Blood Pressure & Vitals PDF report
 * using [android.graphics.pdf.PdfDocument] and shares it via [FileProvider].
 */
object DoctorBpReportGenerator {
    private const val PAGE_WIDTH = 612
    private const val PAGE_HEIGHT = 792
    private const val MARGIN = 44f
    private const val BOTTOM_LIMIT = 740f

    private val dateFmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
    private val rowDateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

    suspend fun generateAndShare(
        context: Context,
        allDays: List<DailyMetricSnapshot>,
        windowDays: Int = 90,
        weightUnit: WeightUnit = WeightUnit.LBS,
    ): Boolean {
        val file = try {
            withContext(Dispatchers.IO) {
                generatePdfFile(context, allDays, windowDays, weightUnit)
            }
        } catch (t: Throwable) {
            Toast.makeText(
                context,
                "Failed to generate PDF: ${t.message ?: "unknown error"}",
                Toast.LENGTH_SHORT,
            ).show()
            return false
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Baseline Blood Pressure Report (${windowDays}D)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, "Share Blood Pressure Report").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app available to share PDF.", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun generatePdfFile(
        context: Context,
        allDays: List<DailyMetricSnapshot>,
        windowDays: Int,
        weightUnit: WeightUnit,
    ): File {
        val sorted = allDays.sortedBy { it.date }
        val slice = sorted.takeLast(windowDays)
        val bpDays = slice.filter { it.bpSystolicAvg != null && it.bpDiastolicAvg != null }
            .sortedByDescending { it.date }
        val bpSummary = BpSummaryCalculator.summarize(sorted)
        val refDate = sorted.lastOrNull()?.date ?: LocalDate.now()
        val weightSummary = WeightEwmaCalculator.summarize(sorted, refDate)

        val avgRhr = slice.mapNotNull { it.restingHrBpm }.takeIf { it.isNotEmpty() }?.average()
        val avgHrv = slice.mapNotNull { it.hrvRmssdMs }.takeIf { it.isNotEmpty() }?.average()

        val days7 = sorted.filter { !it.date.isBefore(refDate.minusDays(6)) }
        val days30 = sorted.filter { !it.date.isBefore(refDate.minusDays(29)) }
        val am7 = avgBpPair(days7, { it.bpAmSystolicAvg }, { it.bpAmDiastolicAvg })
        val pm7 = avgBpPair(days7, { it.bpPmSystolicAvg }, { it.bpPmDiastolicAvg })
        val am30 = avgBpPair(days30, { it.bpAmSystolicAvg }, { it.bpAmDiastolicAvg })
        val pm30 = avgBpPair(days30, { it.bpPmSystolicAvg }, { it.bpPmDiastolicAvg })

        val doc = PdfDocument()
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#006B5A")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 10.5f
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#222222")
            textSize = 10f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#444444")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F1F6F4")
            style = Paint.Style.FILL
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5DFDC")
            strokeWidth = 0.8f
        }

        var pageNum = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
        var canvas = page.canvas
        var y = MARGIN

        // Title
        canvas.drawText("Baseline — Blood Pressure & Vitals Report", MARGIN, y + 16f, titlePaint)
        y += 28f
        val spanText = if (slice.isNotEmpty()) {
            "${slice.first().date.format(dateFmt)} – ${slice.last().date.format(dateFmt)}"
        } else {
            "No synced data"
        }
        canvas.drawText(
            "Range: $spanText (${windowDays}D)  ·  Generated ${LocalDate.now().format(dateFmt)}  ·  Home Measurements (Health Connect)",
            MARGIN,
            y + 8f,
            subtitlePaint,
        )
        y += 24f

        // Summary Cards
        val colWidth = (PAGE_WIDTH - MARGIN * 2 - 12f) / 2f
        drawSummaryBox(
            canvas = canvas,
            x = MARGIN,
            y = y,
            w = colWidth,
            h = 56f,
            title = "7-DAY WEIGHTED AVERAGE",
            value = formatBp(bpSummary.window7d.avgSystolic, bpSummary.window7d.avgDiastolic),
            detail = "${bpSummary.window7d.zone?.label ?: "No data"} · n=${bpSummary.window7d.readingCount} readings",
            cardPaint = cardPaint,
            headerPaint = headerPaint,
            sectionPaint = sectionPaint,
            bodyPaint = bodyPaint,
        )
        drawSummaryBox(
            canvas = canvas,
            x = MARGIN + colWidth + 12f,
            y = y,
            w = colWidth,
            h = 56f,
            title = "30-DAY WEIGHTED AVERAGE",
            value = formatBp(bpSummary.window30d.avgSystolic, bpSummary.window30d.avgDiastolic),
            detail = "${bpSummary.window30d.zone?.label ?: "No data"} · n=${bpSummary.window30d.readingCount} readings",
            cardPaint = cardPaint,
            headerPaint = headerPaint,
            sectionPaint = sectionPaint,
            bodyPaint = bodyPaint,
        )
        y += 72f

        // AM / PM Split + Context Vitals
        canvas.drawText("AM vs. PM Averages", MARGIN, y + 10f, sectionPaint)
        y += 22f
        canvas.drawText(
            "AM (< 12:00):  7d ${formatPair(am7)}   ·   30d ${formatPair(am30)}",
            MARGIN,
            y,
            bodyPaint,
        )
        y += 15f
        canvas.drawText(
            "PM (≥ 12:00):  7d ${formatPair(pm7)}   ·   30d ${formatPair(pm30)}",
            MARGIN,
            y,
            bodyPaint,
        )
        y += 22f

        canvas.drawText("Context Vitals (${windowDays}D)", MARGIN, y + 10f, sectionPaint)
        y += 22f
        val weightText = weightSummary.latestEwmaKg?.let { ewma ->
            val rate = weightSummary.weeklyRateKg?.let { " (${UnitConverter.formatWeeklyWeightRate(it, weightUnit)})" }.orEmpty()
            UnitConverter.formatWeight(ewma, weightUnit) + rate
        } ?: "—"
        canvas.drawText(
            "Avg RHR: ${avgRhr?.let { "${it.roundToInt()} bpm" } ?: "—"}   ·   " +
                "Avg HRV: ${avgHrv?.let { "${it.roundToInt()} ms" } ?: "—"}   ·   " +
                "EWMA Weight: $weightText",
            MARGIN,
            y,
            bodyPaint,
        )
        y += 24f

        // Daily Reading Log Table
        canvas.drawText("Daily Blood Pressure Log (${bpDays.size} days)", MARGIN, y + 10f, sectionPaint)
        y += 24f

        fun drawTableHeader() {
            canvas.drawText("Date", MARGIN, y, headerPaint)
            canvas.drawText("Avg BP", MARGIN + 130f, y, headerPaint)
            canvas.drawText("AM", MARGIN + 225f, y, headerPaint)
            canvas.drawText("PM", MARGIN + 305f, y, headerPaint)
            canvas.drawText("Count", MARGIN + 385f, y, headerPaint)
            canvas.drawText("AHA Zone", MARGIN + 440f, y, headerPaint)
            y += 6f
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
            y += 14f
        }

        drawTableHeader()
        if (bpDays.isEmpty()) {
            canvas.drawText("No blood pressure readings recorded in this window.", MARGIN, y, bodyPaint)
        } else {
            for (d in bpDays) {
                if (y > BOTTOM_LIMIT) {
                    doc.finishPage(page)
                    pageNum += 1
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
                    canvas = page.canvas
                    y = MARGIN
                    drawTableHeader()
                }
                val sys = d.bpSystolicAvg ?: continue
                val dia = d.bpDiastolicAvg ?: continue
                val zone = com.baseline.app.domain.scoring.ScoringEngine.classifyBloodPressure(sys, dia)
                canvas.drawText(d.date.format(rowDateFmt), MARGIN, y, bodyPaint)
                canvas.drawText("${sys.roundToInt()}/${dia.roundToInt()} mmHg", MARGIN + 130f, y, bodyPaint)
                canvas.drawText(formatPair(d.bpAmSystolicAvg, d.bpAmDiastolicAvg), MARGIN + 225f, y, bodyPaint)
                canvas.drawText(formatPair(d.bpPmSystolicAvg, d.bpPmDiastolicAvg), MARGIN + 305f, y, bodyPaint)
                canvas.drawText((d.bpReadingCount ?: 1).toString(), MARGIN + 385f, y, bodyPaint)
                canvas.drawText(zone.label, MARGIN + 440f, y, bodyPaint)
                y += 16f
            }
        }

        // Footer disclaimer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textSize = 8f
        }
        canvas.drawText(
            "Informational personal log generated offline by Baseline. AHA categories: Normal <120/<80, Elevated 120–129/<80, Stage 1 130–139/80–89, Stage 2 ≥140/≥90.",
            MARGIN,
            PAGE_HEIGHT - 24f,
            footerPaint,
        )

        doc.finishPage(page)

        val reportsDir = File(context.cacheDir, "reports").apply { mkdirs() }
        val outFile = File(reportsDir, "baseline_bp_report_${LocalDate.now()}.pdf")
        FileOutputStream(outFile).use { fos ->
            doc.writeTo(fos)
        }
        doc.close()
        return outFile
    }

    private fun drawSummaryBox(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        title: String,
        value: String,
        detail: String,
        cardPaint: Paint,
        headerPaint: Paint,
        sectionPaint: Paint,
        bodyPaint: Paint,
    ) {
        canvas.drawRoundRect(x, y, x + w, y + h, 8f, 8f, cardPaint)
        canvas.drawText(title, x + 12f, y + 16f, headerPaint)
        canvas.drawText(value, x + 12f, y + 34f, sectionPaint)
        canvas.drawText(detail, x + 12f, y + 48f, bodyPaint)
    }

    private fun formatBp(sys: Double?, dia: Double?): String =
        if (sys != null && dia != null) "${sys.roundToInt()}/${dia.roundToInt()} mmHg" else "—"

    private fun formatPair(sys: Double?, dia: Double?): String =
        if (sys != null && dia != null) "${sys.roundToInt()}/${dia.roundToInt()}" else "—"

    private fun formatPair(pair: Pair<Double, Double>?): String =
        if (pair != null) "${pair.first.roundToInt()}/${pair.second.roundToInt()}" else "—"

    private fun avgBpPair(
        days: List<DailyMetricSnapshot>,
        sysSel: (DailyMetricSnapshot) -> Double?,
        diaSel: (DailyMetricSnapshot) -> Double?,
    ): Pair<Double, Double>? {
        val pairs = days.mapNotNull { d ->
            val s = sysSel(d)
            val dia = diaSel(d)
            if (s != null && dia != null) s to dia else null
        }
        if (pairs.isEmpty()) return null
        return pairs.map { it.first }.average() to pairs.map { it.second }.average()
    }
}
