package com.baseline.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DailyMetricEntity::class,
        ExternalMoodEntity::class,
        ExternalHabitMetaEntity::class,
        ExternalHabitDailyEntity::class,
        MorningBriefInsightEntity::class,
        AiInsightCacheEntity::class,
        WorkdayEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class BaselineDatabase : RoomDatabase() {
    abstract fun dailyMetricDao(): DailyMetricDao
    abstract fun externalBridgeDao(): ExternalBridgeDao
    abstract fun morningBriefInsightDao(): MorningBriefInsightDao
    abstract fun aiInsightCacheDao(): AiInsightCacheDao
    abstract fun workdayDao(): WorkdayDao

    companion object {
        const val DATABASE_NAME = "baseline.db"

        fun create(context: Context): BaselineDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                BaselineDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()
        }
    }
}

/**
 * v1 -> v2: adds read-only cache tables for the optional Valence / Regimen bridge.
 * `daily_metrics` is untouched and stays strictly Health Connect data.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `external_mood_daily` (" +
                "`dateIso` TEXT NOT NULL, " +
                "`avgPleasantness` REAL NOT NULL, " +
                "`avgEnergy` REAL NOT NULL, " +
                "`checkInCount` INTEGER NOT NULL, " +
                "`dominantQuadrant` TEXT NOT NULL, " +
                "`lowPleasantnessCount` INTEGER NOT NULL, " +
                "`sourceExportedAtMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`dateIso`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `external_habit_meta` (" +
                "`habitId` INTEGER NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`type` TEXT NOT NULL, " +
                "`frequencyType` TEXT NOT NULL, " +
                "`isArchived` INTEGER NOT NULL, " +
                "`earliestLoggedDateIso` TEXT, " +
                "`sourceExportedAtMs` INTEGER NOT NULL, " +
                "`hiddenInImpacts` INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY(`habitId`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `external_habit_daily` (" +
                "`habitId` INTEGER NOT NULL, " +
                "`dateIso` TEXT NOT NULL, " +
                "`completed` INTEGER NOT NULL, " +
                "`value` REAL NOT NULL, " +
                "PRIMARY KEY(`habitId`, `dateIso`))",
        )
    }
}

/**
 * v2 -> v3: adds nullable sleep stages, efficiency, nutrition macros, caffeine, SpO2,
 * and respiratory rate columns to `daily_metrics`.
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `sleepRemMinutes` INTEGER")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `sleepDeepMinutes` INTEGER")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `sleepLightMinutes` INTEGER")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `sleepAwakeMinutes` INTEGER")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `sleepEfficiencyPct` REAL")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `nutritionProteinGrams` REAL")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `nutritionCarbsGrams` REAL")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `nutritionFatGrams` REAL")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `caffeineMg` REAL")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `spo2Pct` REAL")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `respiratoryRateBpm` REAL")
    }
}

/**
 * v3 -> v4: adds nullable Movement Rhythm columns to `daily_metrics`.
 */
val MIGRATION_3_4: Migration = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `activeHours` INTEGER")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `longestSedentaryMinutes` INTEGER")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `hourlyStepsCsv` TEXT")
        db.execSQL("ALTER TABLE `daily_metrics` ADD COLUMN `hourlyWorkoutMask` INTEGER")
    }
}

/**
 * v4 -> v5: adds cached AI-generated Morning Brief insight and generic AI insight cache tables.
 */
val MIGRATION_4_5: Migration = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `morning_brief_insights` (" +
                "`dateIso` TEXT NOT NULL, " +
                "`headline` TEXT NOT NULL, " +
                "`notableTrend` TEXT NOT NULL, " +
                "`actionableTip` TEXT NOT NULL, " +
                "`model` TEXT NOT NULL, " +
                "`generatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`dateIso`))",
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `ai_insight_cache` (" +
                "`cacheKey` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`payloadJson` TEXT NOT NULL, " +
                "`model` TEXT NOT NULL, " +
                "`generatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`cacheKey`))",
        )
    }
}

/**
 * v5 -> v6: adds workday_daily table for CalendarContract-synced and manual workday overrides.
 * `daily_metrics` remains strictly Health Connect data.
 */
val MIGRATION_5_6: Migration = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `workday_daily` (" +
                "`dateIso` TEXT NOT NULL, " +
                "`isWorkday` INTEGER NOT NULL, " +
                "`source` TEXT NOT NULL, " +
                "`updatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`dateIso`))",
        )
    }
}

