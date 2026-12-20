package com.baseline.app.domain.scoring

import com.baseline.app.domain.model.RollingBaseline
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

object RollingStats {
    const val MIN_WARMUP_DAYS = 7
    const val BASELINE_WINDOW_DAYS = 60
    const val MIN_SIGMA = 1e-6

    fun computeBaseline(
        values: List<Double>,
        minSamples: Int = MIN_WARMUP_DAYS,
    ): RollingBaseline? {
        val clean = values.filter { it.isFinite() }
        if (clean.size < minSamples) return null
        val n = clean.size
        val mean = clean.sum() / n.toDouble()
        val variance = if (n >= 2) {
            clean.sumOf { (it - mean).pow(2) } / (n - 1).toDouble()
        } else {
            0.0
        }
        val stdDev = sqrt(variance.coerceAtLeast(0.0))
        val p90 = percentile(clean, 0.90)
        return RollingBaseline(
            mean = mean,
            stdDev = stdDev,
            sampleCount = n,
            percentile90 = p90,
        )
    }

    fun percentile(values: List<Double>, q: Double): Double? {
        val clean = values.filter { it.isFinite() }.sorted()
        if (clean.isEmpty()) return null
        if (clean.size == 1) return clean.first()
        val clampedQ = q.coerceIn(0.0, 1.0)
        val pos = clampedQ * (clean.size - 1)
        val lower = floor(pos).toInt()
        val upper = ceil(pos).toInt()
        if (lower == upper) return clean[lower]
        val fraction = pos - lower
        return clean[lower] + fraction * (clean[upper] - clean[lower])
    }
}
