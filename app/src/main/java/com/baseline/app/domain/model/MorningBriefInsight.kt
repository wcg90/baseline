package com.baseline.app.domain.model

data class MorningBriefInsight(
    val dateIso: String,
    val headline: String,
    val notableTrend: String,
    val actionableTip: String,
    val model: String,
    val generatedAtEpochMs: Long,
)
