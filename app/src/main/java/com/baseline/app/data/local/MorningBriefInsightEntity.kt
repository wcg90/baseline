package com.baseline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.baseline.app.domain.model.MorningBriefInsight

@Entity(tableName = "morning_brief_insights")
data class MorningBriefInsightEntity(
    @PrimaryKey val dateIso: String,
    val headline: String,
    val notableTrend: String,
    val actionableTip: String,
    val model: String,
    val generatedAtEpochMs: Long,
) {
    fun toDomain(): MorningBriefInsight = MorningBriefInsight(
        dateIso = dateIso,
        headline = headline,
        notableTrend = notableTrend,
        actionableTip = actionableTip,
        model = model,
        generatedAtEpochMs = generatedAtEpochMs,
    )

    companion object {
        fun fromDomain(insight: MorningBriefInsight): MorningBriefInsightEntity =
            MorningBriefInsightEntity(
                dateIso = insight.dateIso,
                headline = insight.headline,
                notableTrend = insight.notableTrend,
                actionableTip = insight.actionableTip,
                model = insight.model,
                generatedAtEpochMs = insight.generatedAtEpochMs,
            )
    }
}
