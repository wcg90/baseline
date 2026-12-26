package com.baseline.app.ui.trends

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Plot geometry inside a Canvas with optional left & right Y-axis label gutters.
 */
data class ChartPlotBounds(
    val left: Float,
    val right: Float,
    val top: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)

    fun xForIndex(index: Int, count: Int): Float {
        if (count <= 1) return left + width / 2f
        return left + (index.toFloat() / (count - 1).toFloat()) * width
    }

    fun yForValue(value: Double, minVal: Double, maxVal: Double): Float {
        val span = (maxVal - minVal).coerceAtLeast(1e-6)
        val frac = ((value - minVal) / span).toFloat().coerceIn(0f, 1f)
        return bottom - frac * height
    }
}

@Composable
fun InteractiveChartFrame(
    pointCount: Int,
    height: Dp = 196.dp,
    leftGutter: Dp = 40.dp,
    rightGutter: Dp = 6.dp,
    readoutText: ((Int) -> String)? = null,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    onDraw: DrawScope.(ChartPlotBounds, TextMeasurer, Int?) -> Unit,
) {
    val textMeasurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
    var canvasWidthPx by remember { mutableStateOf(1f) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val leftPx = with(density) { leftGutter.toPx() }
    val rightPx = with(density) { rightGutter.toPx() }

    fun indexFromX(x: Float): Int? {
        if (pointCount <= 0) return null
        if (pointCount == 1) return 0
        val plotWidth = (canvasWidthPx - leftPx - rightPx).coerceAtLeast(1f)
        val frac = ((x - leftPx) / plotWidth).coerceIn(0f, 1f)
        return (frac * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (selectedIndex != null && selectedIndex in 0 until pointCount && readoutText != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = readoutText(selectedIndex),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "Tap to clear",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(pointCount, leftPx, rightPx) {
                    detectTapGestures { offset ->
                        canvasWidthPx = size.width.toFloat()
                        val idx = indexFromX(offset.x)
                        onSelectIndex(if (idx == selectedIndex) null else idx)
                    }
                }
                .pointerInput(pointCount, leftPx, rightPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            canvasWidthPx = size.width.toFloat()
                            onSelectIndex(indexFromX(offset.x))
                        },
                        onHorizontalDrag = { change, _ ->
                            canvasWidthPx = size.width.toFloat()
                            onSelectIndex(indexFromX(change.position.x))
                        },
                    )
                },
        ) {
            canvasWidthPx = size.width
            val bounds = ChartPlotBounds(
                left = leftPx,
                right = (size.width - rightPx).coerceAtLeast(leftPx + 1f),
                top = 8.dp.toPx(),
                bottom = size.height - 8.dp.toPx(),
            )
            onDraw(bounds, textMeasurer, selectedIndex)

            if (selectedIndex != null && selectedIndex in 0 until pointCount) {
                val x = bounds.xForIndex(selectedIndex, pointCount)
                drawLine(
                    color = crosshairColor,
                    start = Offset(x, bounds.top),
                    end = Offset(x, bounds.bottom),
                    strokeWidth = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                )
            }
            // Suppress unused warning on axisColor while preserving theme reference
            @Suppress("UNUSED_EXPRESSION")
            axisColor
        }
    }
}

fun DrawScope.drawHorizontalGridAndYAxis(
    bounds: ChartPlotBounds,
    textMeasurer: TextMeasurer,
    minVal: Double,
    maxVal: Double,
    ticks: Int,
    gridColor: Color,
    labelColor: Color,
    formatLabel: (Double) -> String,
    rightSide: Boolean = false,
) {
    val style = TextStyle(color = labelColor, fontSize = 9.sp)
    val count = ticks.coerceAtLeast(2)
    for (i in 0 until count) {
        val frac = i.toFloat() / (count - 1).toFloat()
        val y = bounds.bottom - frac * bounds.height
        val value = minVal + (maxVal - minVal) * frac.toDouble()
        if (!rightSide) {
            drawLine(
                color = gridColor,
                start = Offset(bounds.left, y),
                end = Offset(bounds.right, y),
                strokeWidth = 0.8.dp.toPx(),
            )
        }
        val measured = textMeasurer.measure(formatLabel(value), style = style)
        val x = if (rightSide) {
            bounds.right + 4.dp.toPx()
        } else {
            (bounds.left - measured.size.width - 4.dp.toPx()).coerceAtLeast(0f)
        }
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(x, (y - measured.size.height / 2f).coerceIn(0f, size.height - measured.size.height)),
        )
    }
}
