package com.baseline.app.domain.scoring

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

enum class ImpactConfidence(val label: String) {
    STRONG("Strong"),
    LIKELY("Likely"),
    NOISE("Noise"),
    INSUFFICIENT("Low n"),
}

data class WelchTestResult(
    val tStat: Double,
    val df: Double,
    val pValue: Double,
    val confidence: ImpactConfidence,
)

data class PearsonCorrelationResult(
    val r: Double,
    val n: Int,
    val pValue: Double,
    val confidence: ImpactConfidence,
)

/**
 * Pure Kotlin statistical helpers for Impacts confidence badges and Trends correlations.
 */
object ImpactsStats {

    fun confidenceForPValue(pValue: Double): ImpactConfidence = when {
        pValue < 0.05 -> ImpactConfidence.STRONG
        pValue < 0.15 -> ImpactConfidence.LIKELY
        else -> ImpactConfidence.NOISE
    }

    /**
     * Welch's two-sample unequal-variance t-test with Welch-Satterthwaite degrees of freedom
     * and exact two-tailed Student-t p-value via the regularized incomplete beta function.
     */
    fun welchTwoSampleTest(
        sampleA: List<Double>,
        sampleB: List<Double>,
        minN: Int = 5,
    ): WelchTestResult? {
        val a = sampleA.filter { it.isFinite() }
        val b = sampleB.filter { it.isFinite() }
        if (a.size < minN || b.size < minN) return null

        val meanA = a.average()
        val meanB = b.average()
        val varA = sampleVariance(a, meanA)
        val varB = sampleVariance(b, meanB)
        val seA = varA / a.size.toDouble()
        val seB = varB / b.size.toDouble()
        val seSum = seA + seB

        if (seSum <= 1e-12) {
            return if (abs(meanA - meanB) > 1e-9) {
                WelchTestResult(
                    tStat = if (meanA > meanB) Double.POSITIVE_INFINITY else Double.NEGATIVE_INFINITY,
                    df = (a.size + b.size - 2).toDouble(),
                    pValue = 0.0,
                    confidence = ImpactConfidence.STRONG,
                )
            } else {
                WelchTestResult(
                    tStat = 0.0,
                    df = (a.size + b.size - 2).toDouble(),
                    pValue = 1.0,
                    confidence = ImpactConfidence.NOISE,
                )
            }
        }

        val tStat = (meanA - meanB) / sqrt(seSum)
        val dfDenom = (seA * seA) / (a.size - 1).toDouble() + (seB * seB) / (b.size - 1).toDouble()
        val df = if (dfDenom > 0.0) (seSum * seSum) / dfDenom else (a.size + b.size - 2).toDouble()
        val safeDf = df.coerceAtLeast(1.0)
        val x = safeDf / (safeDf + tStat * tStat)
        val pValue = regularizedIncompleteBeta(x, safeDf / 2.0, 0.5).coerceIn(0.0, 1.0)

        return WelchTestResult(
            tStat = tStat,
            df = safeDf,
            pValue = pValue,
            confidence = confidenceForPValue(pValue),
        )
    }

    /**
     * Pearson correlation coefficient r in [-1, 1], requiring at least [minPairs] paired values
     * and non-zero variance in both series.
     */
    fun pearsonCorrelation(
        xs: List<Double>,
        ys: List<Double>,
        minPairs: Int = 5,
    ): Double? {
        if (xs.size != ys.size || xs.size < minPairs) return null
        val pairs = xs.zip(ys).filter { it.first.isFinite() && it.second.isFinite() }
        if (pairs.size < minPairs) return null
        val meanX = pairs.map { it.first }.average()
        val meanY = pairs.map { it.second }.average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for ((x, y) in pairs) {
            val dx = x - meanX
            val dy = y - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val denom = sqrt(denX * denY)
        if (denom <= 1e-12) return null
        return (num / denom).coerceIn(-1.0, 1.0)
    }

    /**
     * Pearson correlation coefficient with exact two-tailed Student-t p-value
     * (`df = n - 2`, using the identity `x = 1 - r^2` for `I_x(df/2, 1/2)`).
     */
    fun pearsonCorrelationTest(
        xs: List<Double>,
        ys: List<Double>,
        minPairs: Int = 5,
    ): PearsonCorrelationResult? {
        if (xs.size != ys.size) return null
        val pairs = xs.zip(ys).filter { it.first.isFinite() && it.second.isFinite() }
        val n = pairs.size
        if (n < minPairs || n < 3) return null
        val r = pearsonCorrelation(pairs.map { it.first }, pairs.map { it.second }, minPairs) ?: return null
        val oneMinusR2 = (1.0 - r * r).coerceIn(0.0, 1.0)
        val pValue = if (oneMinusR2 <= 1e-12) {
            0.0
        } else {
            regularizedIncompleteBeta(oneMinusR2, (n - 2).toDouble() / 2.0, 0.5).coerceIn(0.0, 1.0)
        }
        return PearsonCorrelationResult(
            r = r,
            n = n,
            pValue = pValue,
            confidence = confidenceForPValue(pValue),
        )
    }

    private fun sampleVariance(values: List<Double>, mean: Double): Double {
        if (values.size < 2) return 0.0
        var sumSq = 0.0
        for (v in values) {
            val d = v - mean
            sumSq += d * d
        }
        return sumSq / (values.size - 1).toDouble()
    }

    /**
     * Regularized incomplete beta function I_x(a, b) via symmetry + Lentz's continued fraction.
     */
    private fun regularizedIncompleteBeta(x: Double, a: Double, b: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        val bt = exp(
            logGamma(a + b) - logGamma(a) - logGamma(b) + a * ln(x) + b * ln(1.0 - x),
        )
        return if (x < (a + 1.0) / (a + b + 2.0)) {
            bt * betaContinuedFraction(x, a, b) / a
        } else {
            1.0 - bt * betaContinuedFraction(1.0 - x, b, a) / b
        }
    }

    private fun betaContinuedFraction(x: Double, a: Double, b: Double): Double {
        val maxIter = 200
        val eps = 1e-12
        val fpMin = 1e-30
        val qab = a + b
        val qap = a + 1.0
        val qam = a - 1.0
        var c = 1.0
        var d = 1.0 - qab * x / qap
        if (abs(d) < fpMin) d = fpMin
        d = 1.0 / d
        var h = d

        for (m in 1..maxIter) {
            val m2 = 2 * m
            var aa = m * (b - m) * x / ((qam + m2) * (a + m2))
            d = 1.0 + aa * d
            if (abs(d) < fpMin) d = fpMin
            c = 1.0 + aa / c
            if (abs(c) < fpMin) c = fpMin
            d = 1.0 / d
            h *= d * c

            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
            d = 1.0 + aa * d
            if (abs(d) < fpMin) d = fpMin
            c = 1.0 + aa / c
            if (abs(c) < fpMin) c = fpMin
            d = 1.0 / d
            val del = d * c
            h *= del
            if (abs(del - 1.0) < eps) break
        }
        return h
    }

    /**
     * Lanczos approximation for ln(Gamma(z)) accurate to ~15 digits for z > 0.
     */
    private fun logGamma(z: Double): Double {
        val coef = doubleArrayOf(
            76.18009172947146,
            -86.50532032941677,
            24.01409824083091,
            -1.231739572450155,
            0.001208650973866179,
            -0.000005395239384953,
        )
        var y = z
        var tmp = z + 5.5
        tmp -= (z + 0.5) * ln(tmp)
        var ser = 1.000000000190015
        for (c in coef) {
            y += 1.0
            ser += c / y
        }
        return -tmp + ln(2.5066282746310005 * ser / z)
    }
}
