package com.baseline.app.domain.model

enum class ImpactCategory(val title: String, val subtitle: String) {
    ALCOHOL(
        title = "Alcohol",
        subtitle = "Day D drinks vs. Day D+1 recovery & sleep",
    ),
    ACTIVITY(
        title = "Activity & Strain",
        subtitle = "Day D activity vs. Day D+1 recovery & sleep",
    ),
    SLEEP_TIMING(
        title = "Sleep Timing",
        subtitle = "Bedtime vs. personal circular mean (same morning)",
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
) {
    val isReady: Boolean
        get() = sampleCount >= minRequired
}

data class ImpactAnalysisGroup(
    val category: ImpactCategory,
    val baselineLabel: String,
    val buckets: List<ImpactBucket>,
    val pairedDaysCount: Int,
)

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
) {
    val isReady: Boolean
        get() = sampleCount >= minRequired
}

data class SameDayRecoveryMoodAnalysis(
    val baselineLabel: String,
    val buckets: List<SameDayMoodBucket>,
    val pairedDaysCount: Int,
)

data class HabitImpactResult(
    val habit: HabitInfo,
    val completedBucket: ImpactBucket,
    val notCompletedBucket: ImpactBucket,
    val minRequired: Int = 5,
) {
    /** Two-sided contrast guardrail: BOTH buckets must meet minimum sample size. */
    val isReady: Boolean
        get() = completedBucket.sampleCount >= minRequired &&
            notCompletedBucket.sampleCount >= minRequired
}

data class HabitsImpactAnalysis(
    val readyHabits: List<HabitImpactResult>,
    val warmingUpHabits: List<HabitImpactResult>,
    val hiddenActiveCount: Int,
)
