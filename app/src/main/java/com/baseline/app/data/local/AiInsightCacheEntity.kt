package com.baseline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ai_insight_cache")
data class AiInsightCacheEntity(
    @PrimaryKey val cacheKey: String,
    val kind: String,
    val payloadJson: String,
    val model: String,
    val generatedAtEpochMs: Long,
)
