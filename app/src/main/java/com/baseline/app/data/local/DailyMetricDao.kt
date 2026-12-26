package com.baseline.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyMetricDao {
    @Query("SELECT * FROM daily_metrics ORDER BY dateIso ASC")
    fun observeAll(): Flow<List<DailyMetricEntity>>

    @Query("SELECT * FROM daily_metrics ORDER BY dateIso ASC")
    suspend fun getAll(): List<DailyMetricEntity>

    @Query("SELECT * FROM daily_metrics WHERE dateIso BETWEEN :startIso AND :endIso ORDER BY dateIso ASC")
    suspend fun getInRange(startIso: String, endIso: String): List<DailyMetricEntity>

    @Query("SELECT * FROM daily_metrics WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getByDate(dateIso: String): DailyMetricEntity?

    @Upsert
    suspend fun upsertAll(entities: List<DailyMetricEntity>)

    @Upsert
    suspend fun upsert(entity: DailyMetricEntity)

    @Query("DELETE FROM daily_metrics WHERE dateIso IN (:dateIsos)")
    suspend fun deleteByDates(dateIsos: List<String>)

    @Query("DELETE FROM daily_metrics")
    suspend fun clearAll()
}
