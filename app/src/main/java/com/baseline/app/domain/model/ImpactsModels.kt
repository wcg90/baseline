package com.baseline.app.domain.model

import com.baseline.app.domain.scoring.ImpactConfidence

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
}

data class SameDayRecoveryMoodAnalysis(
    val baselineLabel: String,
    val buckets: List<SameDayMoodBucket>,
    val pairedDaysCount: Int,
) {
    val bestPValue: Double?
        get() = buckets
            .asSequence()
            .filter { !it.isBaseline }
            .mapNotNull { it.pValue?.takeIf { p -> p.isFinite() } }
            .minOrNull()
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
)
