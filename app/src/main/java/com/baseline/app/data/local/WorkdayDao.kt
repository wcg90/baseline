package com.baseline.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkdayDao {
    @Query("SELECT * FROM workday_daily ORDER BY dateIso ASC")
    fun observeAll(): Flow<List<WorkdayEntity>>

    @Query("SELECT * FROM workday_daily ORDER BY dateIso ASC")
    suspend fun getAll(): List<WorkdayEntity>

    @Query("SELECT * FROM workday_daily WHERE dateIso = :dateIso LIMIT 1")
    suspend fun getByDate(dateIso: String): WorkdayEntity?

    @Upsert
    suspend fun upsert(entity: WorkdayEntity)

    @Upsert
    suspend fun upsertAll(entities: List<WorkdayEntity>)

    @Query("DELETE FROM workday_daily WHERE source = 'CALENDAR' AND dateIso BETWEEN :startIso AND :endIso")
    suspend fun deleteCalendarInRange(startIso: String, endIso: String)

    @Query("DELETE FROM workday_daily WHERE dateIso = :dateIso")
    suspend fun deleteByDate(dateIso: String)

    @Query("DELETE FROM workday_daily WHERE source = 'CALENDAR'")
    suspend fun clearCalendarSynced()

    @Query("DELETE FROM workday_daily")
    suspend fun clearAll()
}
