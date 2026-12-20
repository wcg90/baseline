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
    version = 2,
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
                .addMigrations(MIGRATION_1_2)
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
