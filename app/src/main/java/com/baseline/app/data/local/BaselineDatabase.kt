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
    ],
    version = 4,
    exportSchema = true,
)
abstract class BaselineDatabase : RoomDatabase() {
    abstract fun dailyMetricDao(): DailyMetricDao
    abstract fun externalBridgeDao(): ExternalBridgeDao

    companion object {
        const val DATABASE_NAME = "baseline.db"

        fun create(context: Context): BaselineDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                BaselineDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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
