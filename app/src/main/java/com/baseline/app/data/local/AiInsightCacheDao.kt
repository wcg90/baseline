package com.baseline.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AiInsightCacheDao {
    @Query("SELECT * FROM ai_insight_cache WHERE cacheKey = :cacheKey LIMIT 1")
    fun observeByKey(cacheKey: String): Flow<AiInsightCacheEntity?>

    @Query("SELECT * FROM ai_insight_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByKey(cacheKey: String): AiInsightCacheEntity?

    @Upsert
    suspend fun upsert(entity: AiInsightCacheEntity)

    @Query("DELETE FROM ai_insight_cache WHERE cacheKey = :cacheKey")
    suspend fun deleteByKey(cacheKey: String)

    @Query("DELETE FROM ai_insight_cache WHERE kind = :kind")
    suspend fun deleteByKind(kind: String)
}
