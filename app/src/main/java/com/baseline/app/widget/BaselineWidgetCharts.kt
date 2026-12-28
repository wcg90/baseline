package com.baseline.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.createBitmap

data class SleepStageSegment(
    val colorArgb: Int,
    val fraction: Float,
)

private const val COLOR_SLEEP_DEEP = 0xFF4338CA.toInt()
private const val COLOR_SLEEP_REM = 0xFF8B5CF6.toInt()
private const val COLOR_SLEEP_LIGHT = 0xFF818CF8.toInt()
private const val COLOR_SLEEP_AWAKE = 0xFFE0A422.toInt()

fun computeSleepStageSegments(
    deep: Int,
    rem: Int,
    light: Int,
    awake: Int,
): List<SleepStageSegment> {
    val safeDeep = deep.coerceAtLeast(0)
    val safeRem = rem.coerceAtLeast(0)
    val safeLight = light.coerceAtLeast(0)
    val safeAwake = awake.coerceAtLeast(0)
    val total = safeDeep + safeRem + safeLight + safeAwake
    if (total <= 0) return emptyList()

    val totalFloat = total.toFloat()
    return buildList {
        if (safeDeep > 0) add(SleepStageSegment(COLOR_SLEEP_DEEP, safeDeep / totalFloat))
        if (safeRem > 0) add(SleepStageSegment(COLOR_SLEEP_REM, safeRem / totalFloat))
        if (safeLight > 0) add(SleepStageSegment(COLOR_SLEEP_LIGHT, safeLight / totalFloat))
        if (safeAwake > 0) add(SleepStageSegment(COLOR_SLEEP_AWAKE, safeAwake / totalFloat))
    }
}

fun renderSleepStagesBarBitmap(
    deep: Int,
    rem: Int,
    light: Int,
    awake: Int,
    widthPx: Int = 240,
    heightPx: Int = 14,
): Bitmap? {
    val segments = computeSleepStageSegments(deep, rem, light, awake)
    if (segments.isEmpty() || widthPx <= 0 || heightPx <= 0) return null

    return runCatching {
        val bitmap = createBitmap(widthPx, heightPx)
        val canvas = Canvas(bitmap)
        val radius = heightPx / 2f
        val clipPath = Path().apply {
            addRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        var cursorX = 0f
        segments.forEachIndexed { index, segment ->
            paint.color = segment.colorArgb
            val endX = if (index == segments.lastIndex) {
                widthPx.toFloat()
            } else {
                (cursorX + segment.fraction * widthPx).coerceAtMost(widthPx.toFloat())
            }
            canvas.drawRect(cursorX, 0f, endX, heightPx.toFloat(), paint)
            cursorX = endX
        }
        bitmap
    }.getOrNull()
}
