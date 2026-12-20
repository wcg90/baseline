package com.baseline.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Read-only cache of data imported from Valence and Regimen backups.
 * Clearing one source never touches the other source or `daily_metrics`.
 */
@Dao
abstract class ExternalBridgeDao {
    @Query("SELECT * FROM external_mood_daily ORDER BY dateIso ASC")
    abstract fun observeAllMood(): Flow<List<ExternalMoodEntity>>

    @Query("SELECT * FROM external_habit_meta ORDER BY name ASC")
    abstract fun observeAllHabitMeta(): Flow<List<ExternalHabitMetaEntity>>

    @Query("SELECT * FROM external_habit_daily ORDER BY dateIso ASC")
    abstract fun observeAllHabitDaily(): Flow<List<ExternalHabitDailyEntity>>

    @Upsert
    abstract suspend fun upsertMood(entities: List<ExternalMoodEntity>)

    @Upsert
    abstract suspend fun upsertHabitMeta(entities: List<ExternalHabitMetaEntity>)

    @Upsert
    abstract suspend fun upsertHabitDaily(entities: List<ExternalHabitDailyEntity>)

    @Query("UPDATE external_habit_meta SET hiddenInImpacts = :hidden WHERE habitId = :habitId")
    abstract suspend fun setHabitHidden(habitId: Long, hidden: Boolean)

    @Query("SELECT habitId FROM external_habit_meta WHERE hiddenInImpacts = 1")
    abstract suspend fun getHiddenHabitIds(): List<Long>

    @Query("DELETE FROM external_mood_daily")
    abstract suspend fun clearMood()

    @Query("DELETE FROM external_habit_meta")
    abstract suspend fun clearHabitMeta()

    @Query("DELETE FROM external_habit_daily")
    abstract suspend fun clearHabitDaily()

    @Transaction
    open suspend fun clearHabits() {
        clearHabitMeta()
        clearHabitDaily()
    }

    @Transaction
    open suspend fun replaceMood(entities: List<ExternalMoodEntity>) {
        clearMood()
        upsertMood(entities)
    }

    @Transaction
    open suspend fun replaceHabits(
        meta: List<ExternalHabitMetaEntity>,
        daily: List<ExternalHabitDailyEntity>,
    ) {
        clearHabits()
        upsertHabitMeta(meta)
        upsertHabitDaily(daily)
    }
}
