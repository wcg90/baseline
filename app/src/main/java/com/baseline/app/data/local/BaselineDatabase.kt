package com.baseline.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DailyMetricEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class BaselineDatabase : RoomDatabase() {
    abstract fun dailyMetricDao(): DailyMetricDao

    companion object {
        const val DATABASE_NAME = "baseline.db"

        fun create(context: Context): BaselineDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                BaselineDatabase::class.java,
                DATABASE_NAME,
            ).build()
        }
    }
}
