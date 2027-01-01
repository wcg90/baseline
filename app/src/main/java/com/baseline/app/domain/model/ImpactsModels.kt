package com.baseline.app.domain.model

import com.baseline.app.domain.scoring.ImpactConfidence
import kotlin.math.abs

enum class ImpactsWindow(val label: String, val days: Int?) {
    D30("30D", 30),
    D90("90D", 90),
    Y1("1Y", 365),
    ALL("All", null),
}

enum class HabitOutcomeMetric(val label: String) {
    RECOVERY("Recovery"),
    MOOD("Mood"),
    BLOOD_PRESSURE("BP"),
}

enum class ImpactCategory(val title: String, val subtitle: String) {
    ALCOHOL(
        title = "Alcohol",
        subtitle = "Day D drinks vs. Day D+1 recovery & sleep",
    ),
    ACTIVITY(
        title = "Activity & Strain",
        subtitle = "Day D activity vs. Day D+1 recovery & sleep",
    ),
    MOVEMENT_RHYTHM(
        title = "Movement Rhythm",
        subtitle = "Steady movement (≥ 8 active hrs) vs. fewer → Day D+1 recovery & sleep",
    ),
    HIGH_STRAIN(
        title = "High Strain",
        subtitle = "Day D strain ≥ 65 vs. Day D+1 recovery & sleep",
    ),
    SLEEP_DURATION(
        title = "Sleep Duration",
        subtitle = "Night sleep vs. target and same-morning recovery",
    ),
    SLEEP_TIMING(
        title = "Sleep Timing",
        subtitle = "Bedtime vs. personal circular mean (same morning)",
    ),
    CAFFEINE(
        title = "Caffeine",
        subtitle = "Day D caffeine (≥ 150 mg) vs. Day D+1 sleep & recovery",
    ),
    PROTEIN(
        title = "Protein",
        subtitle = "Day D protein (≥ 100 g) vs. Day D+1 recovery & sleep",
    ),
    MOOD_NEXT_DAY(
        title = "Mood → Next-Day Recovery",
        subtitle = "Day D mood (Valence) vs. Day D+1 recovery & sleep",
    ),
    CONSECUTIVE_SHORT_SLEEP(
        title = "Back-to-Back Short Sleep",
        subtitle = "2+ consecutive nights under sleep target vs. well-rested mornings",
    ),
    CONSECUTIVE_HIGH_STRAIN(
        title = "Back-to-Back High Strain",
        subtitle = "2+ consecutive high-strain days (≥ 65) → next-day recovery & sleep",
    ),
    ALCOHOL_48H_TAIL(
        title = "Alcohol 48h Recovery Tail",
        subtitle = "Day D drinks vs. Day D+2 recovery & sleep (sober on D+1)",
    ),
    WORKDAY(
        title = "After a Workday",
        subtitle = "Day D worked vs. Day Off → Day D+1 recovery & sleep",
    ),
    WORK_TOMORROW(
        title = "Night Before Work",
        subtitle = "Waking up on a workday vs. day off → overnight sleep & morning recovery",
    ),
}

data class ImpactBucket(
    val id: String,
    val label: String,
    val sampleCount: Int,
    val minRequired: Int = 5,
    val isBaseline: Boolean = false,
    val avgRecovery: Double? = null,
    val avgHrv: Double? = null,
    val avgRhr: Double? = null,
    val avgSleepMinutes: Double? = null,
    val deltaRecovery: Double? = null,
    val deltaHrv: Double? = null,
    val deltaRhr: Double? = null,
    val deltaSleepMinutes: Double? = null,
    val confidence: ImpactConfidence = ImpactConfidence.INSUFFICIENT,
    val pValue: Double? = null,
) {
    val isReady: Boolean
        get() = sampleCount >= minRequired

    /** Normalized absolute effect size (roughly %-of-scale points) for sorting within a tier. */
    val primaryImpactMagnitude: Double?
        get() = when {
            deltaRecovery != null && deltaRecovery.isFinite() -> abs(deltaRecovery)
            deltaHrv != null && deltaHrv.isFinite() -> abs(deltaHrv)
            deltaSleepMinutes != null && deltaSleepMinutes.isFinite() -> abs(deltaSleepMinutes) / 4.5
            else -> null
        }
}

data class ImpactAnalysisGroup(
    val category: ImpactCategory,
    val baselineLabel: String,
    val buckets: List<ImpactBucket>,
    val pairedDaysCount: Int,
) {
    val bestPValue: Double?
        get() = buckets
            .asSequence()
            .filter { !it.isBaseline }
            .mapNotNull { it.pValue?.takeIf { p -> p.isFinite() } }
            .minOrNull()

    val bestConfidence: ImpactConfidence
        get() = buckets
            .asSequence()
            .filter { !it.isBaseline && it.pValue?.isFinite() == true }
            .minByOrNull { it.confidence.ordinal }
            ?.confidence
            ?: ImpactConfidence.INSUFFICIENT

    val bestTierBucket: ImpactBucket?
        get() {
            val tier = bestConfidence
            if (tier == ImpactConfidence.INSUFFICIENT) return null
            return buckets
                .asSequence()
                .filter { !it.isBaseline && it.pValue?.isFinite() == true && it.confidence == tier }
                .sortedWith(
                    compareBy<ImpactBucket>(
                        { -(it.primaryImpactMagnitude ?: -1.0) },
                        { it.pValue ?: Double.POSITIVE_INFINITY },
                    ),
                )
                .firstOrNull()
        }

    val bestImpactMagnitude: Double?
        get() = bestTierBucket?.primaryImpactMagnitude
}

data class SameDayMoodBucket(
    val id: String,
    val label: String,
    val sampleCount: Int,
    val minRequired: Int = 5,
    val isBaseline: Boolean = false,
    val avgPleasantness: Double? = null,
    val avgEnergy: Double? = null,
    val deltaPleasantness: Double? = null,
    val deltaEnergy: Double? = null,
    val confidence: ImpactConfidence = ImpactConfidence.INSUFFICIENT,
    val pValue: Double? = null,
) {
    val isReady: Boolean
        get() = sampleCount >= minRequired

    /** Normalized absolute effect size (1–6 scale -> roughly %-of-scale points). */
    val primaryImpactMagnitude: Double?
        get() = when {
            deltaPleasantness != null && deltaPleasantness.isFinite() -> abs(deltaPleasantness) * 20.0
            deltaEnergy != null && deltaEnergy.isFinite() -> abs(deltaEnergy) * 20.0
            else -> null
        }
}

data class SameDayRecoveryMoodAnalysis(
    val baselineLabel: String,
    val buckets: List<SameDayMoodBucket>,
    val pairedDaysCount: Int,
    val title: String = "Same-Day Recovery → Mood",
    val subtitle: String = "Morning recovery vs. same-day Valence pleasantness & energy (1–6)",
) {
    val bestPValue: Double?
        get() = buckets
            .asSequence()
            .filter { !it.isBaseline }
            .mapNotNull { it.pValue?.takeIf { p -> p.isFinite() } }
            .minOrNull()

    val bestConfidence: ImpactConfidence
        get() = buckets
            .asSequence()
            .filter { !it.isBaseline && it.pValue?.isFinite() == true }
            .minByOrNull { it.confidence.ordinal }
            ?.confidence
            ?: ImpactConfidence.INSUFFICIENT

    val bestImpactMagnitude: Double?
        get() {
            val tier = bestConfidence
            if (tier == ImpactConfidence.INSUFFICIENT) return null
            return buckets
                .asSequence()
                .filter { !it.isBaseline && it.pValue?.isFinite() == true && it.confidence == tier }
                .sortedWith(
                    compareBy<SameDayMoodBucket>(
                        { -(it.primaryImpactMagnitude ?: -1.0) },
                        { it.pValue ?: Double.POSITIVE_INFINITY },
                    ),
                )
                .firstOrNull()
                ?.primaryImpactMagnitude
        }
}

data class HabitBpBucket(
    val id: String,
    val label: String,
    val sampleCount: Int,
    val minRequired: Int = 5,
    val isBaseline: Boolean = false,
    val avgSystolic: Double? = null,
    val avgDiastolic: Double? = null,
    val deltaSystolic: Double? = null,
    val deltaDiastolic: Double? = null,
    val confidence: ImpactConfidence = ImpactConfidence.INSUFFICIENT,
    val pValue: Double? = null,
) {
    val isReady: Boolean
        get() = sampleCount >= minRequired

    /** Normalized absolute effect size (mmHg -> roughly %-of-scale points). */
    val primaryImpactMagnitude: Double?
        get() = when {
            deltaSystolic != null && deltaSystolic.isFinite() -> abs(deltaSystolic) * 2.0
            deltaDiastolic != null && deltaDiastolic.isFinite() -> abs(deltaDiastolic) * 2.0
            else -> null
        }
}

data class HabitMoodOutcome(
    val notCompletedBucket: SameDayMoodBucket,
    val completedBucket: SameDayMoodBucket,
) {
    val isReady: Boolean
        get() = completedBucket.isReady && notCompletedBucket.isReady
}

data class HabitBpOutcome(
    val notCompletedBucket: HabitBpBucket,
    val completedBucket: HabitBpBucket,
) {
    val isReady: Boolean
        get() = completedBucket.isReady && notCompletedBucket.isReady
}

data class HabitImpactResult(
    val habit: HabitInfo,
    val completedBucket: ImpactBucket,
    val notCompletedBucket: ImpactBucket,
    val minRequired: Int = 5,
    val moodOutcome: HabitMoodOutcome? = null,
    val bpOutcome: HabitBpOutcome? = null,
) {
    /** Two-sided contrast guardrail: BOTH buckets must meet minimum sample size. */
    val isReady: Boolean
        get() = completedBucket.sampleCount >= minRequired &&
            notCompletedBucket.sampleCount >= minRequired

    fun pValueFor(metric: HabitOutcomeMetric): Double? = when (metric) {
        HabitOutcomeMetric.RECOVERY -> completedBucket.pValue
        HabitOutcomeMetric.MOOD -> moodOutcome?.completedBucket?.pValue
        HabitOutcomeMetric.BLOOD_PRESSURE -> bpOutcome?.completedBucket?.pValue
    }?.takeIf { it.isFinite() }

    fun confidenceFor(metric: HabitOutcomeMetric): ImpactConfidence {
        if (pValueFor(metric) == null) return ImpactConfidence.INSUFFICIENT
        return when (metric) {
            HabitOutcomeMetric.RECOVERY -> completedBucket.confidence
            HabitOutcomeMetric.MOOD -> moodOutcome?.completedBucket?.confidence ?: ImpactConfidence.INSUFFICIENT
            HabitOutcomeMetric.BLOOD_PRESSURE -> bpOutcome?.completedBucket?.confidence ?: ImpactConfidence.INSUFFICIENT
        }
    }

    fun impactMagnitudeFor(metric: HabitOutcomeMetric): Double? = when (metric) {
        HabitOutcomeMetric.RECOVERY -> completedBucket.primaryImpactMagnitude
        HabitOutcomeMetric.MOOD -> moodOutcome?.completedBucket?.primaryImpactMagnitude
        HabitOutcomeMetric.BLOOD_PRESSURE -> bpOutcome?.completedBucket?.primaryImpactMagnitude
    }

    fun sampleCountFor(metric: HabitOutcomeMetric): Int = when (metric) {
        HabitOutcomeMetric.RECOVERY -> completedBucket.sampleCount + notCompletedBucket.sampleCount
        HabitOutcomeMetric.MOOD -> moodOutcome?.let {
            it.completedBucket.sampleCount + it.notCompletedBucket.sampleCount
        } ?: 0
        HabitOutcomeMetric.BLOOD_PRESSURE -> bpOutcome?.let {
            it.completedBucket.sampleCount + it.notCompletedBucket.sampleCount
        } ?: 0
    }
}

data class HabitsImpactAnalysis(
    val readyHabits: List<HabitImpactResult>,
    val warmingUpHabits: List<HabitImpactResult>,
    val hiddenActiveCount: Int,
)

data class TopImpactFinding(
    val targetKey: String,
    val title: String,
    val subtitle: String,
    val deltaText: String,
    val isPositive: Boolean,
    val confidence: ImpactConfidence,
    val pValue: Double,
    val impactMagnitude: Double = 0.0,
)
