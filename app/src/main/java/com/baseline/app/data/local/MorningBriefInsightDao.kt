package com.baseline.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MorningBriefInsightDao {
    @Query("SELECT * FROM morning_brief_insights WHERE dateIso = :dateIso LIMIT 1")
    fun observeByDate(dateIso: String): Flow<MorningBriefInsightEntity?>

    @Query("SELECT * FROM morning_brief_insights WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getByDate(dateIso: String): MorningBriefInsightEntity?

    @Upsert
    suspend fun upsert(entity: MorningBriefInsightEntity)

    @Query("DELETE FROM morning_brief_insights WHERE dateIso = :dateIso")
    suspend fun deleteByDate(dateIso: String)

    @Query("DELETE FROM morning_brief_insights")
    suspend fun clearAll()
}
