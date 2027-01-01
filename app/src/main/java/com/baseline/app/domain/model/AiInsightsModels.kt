package com.baseline.app.domain.model

data class ImpactsPlaybookInsight(
    val summary: String,
    val biggestBoosters: List<String>,
    val topRecoveryDrags: List<String>,
    val weeklyExperiment: String,
    val model: String,
    val generatedAtEpochMs: Long,
)

data class TrendsPeriodInsight(
    val headline: String,
    val summary: String,
    val keyShift: String,
    val model: String,
    val generatedAtEpochMs: Long,
)

data class WeeklyRecapInsight(
    val weekKey: String,
    val headline: String,
    val summary: String,
    val nextWeekFocus: String,
    val model: String,
    val generatedAtEpochMs: Long,
)
