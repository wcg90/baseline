package com.baseline.app.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.MoodDaySnapshot

@Entity(tableName = "external_mood_daily")
data class ExternalMoodEntity(
    @PrimaryKey val dateIso: String,
    val avgPleasantness: Double,
    val avgEnergy: Double,
    val checkInCount: Int,
    val dominantQuadrant: String,
    val lowPleasantnessCount: Int,
    val sourceExportedAtMs: Long,
) {
    fun toSnapshot() = MoodDaySnapshot(
        dateIso = dateIso,
        avgPleasantness = avgPleasantness,
        avgEnergy = avgEnergy,
        checkInCount = checkInCount,
        dominantQuadrant = dominantQuadrant,
        lowPleasantnessCount = lowPleasantnessCount,
    )

    companion object {
        fun from(snapshot: MoodDaySnapshot, exportedAtMs: Long) = ExternalMoodEntity(
            dateIso = snapshot.dateIso,
            avgPleasantness = snapshot.avgPleasantness,
            avgEnergy = snapshot.avgEnergy,
            checkInCount = snapshot.checkInCount,
            dominantQuadrant = snapshot.dominantQuadrant,
            lowPleasantnessCount = snapshot.lowPleasantnessCount,
            sourceExportedAtMs = exportedAtMs,
        )
    }
}

@Entity(tableName = "external_habit_meta")
data class ExternalHabitMetaEntity(
    @PrimaryKey val habitId: Long,
    val name: String,
    val type: String,
    val frequencyType: String,
    val isArchived: Boolean,
    val earliestLoggedDateIso: String?,
    val sourceExportedAtMs: Long,
    @ColumnInfo(defaultValue = "0") val hiddenInImpacts: Boolean = false,
) {
    fun toInfo() = HabitInfo(
        habitId = habitId,
        name = name,
        type = type,
        frequencyType = frequencyType,
        isArchived = isArchived,
        earliestLoggedDateIso = earliestLoggedDateIso,
        hiddenInImpacts = hiddenInImpacts,
        sourceExportedAtMs = sourceExportedAtMs,
    )

    companion object {
        fun from(info: HabitInfo, exportedAtMs: Long, hidden: Boolean) = ExternalHabitMetaEntity(
            habitId = info.habitId,
            name = info.name,
            type = info.type,
            frequencyType = info.frequencyType,
            isArchived = info.isArchived,
            earliestLoggedDateIso = info.earliestLoggedDateIso,
            sourceExportedAtMs = exportedAtMs,
            hiddenInImpacts = hidden,
        )
    }
}

@Entity(tableName = "external_habit_daily", primaryKeys = ["habitId", "dateIso"])
data class ExternalHabitDailyEntity(
    val habitId: Long,
    val dateIso: String,
    val completed: Boolean,
    val value: Double,
) {
    fun toLogDay() = HabitLogDay(habitId, dateIso, completed, value)

    companion object {
        fun from(log: HabitLogDay) = ExternalHabitDailyEntity(
            habitId = log.habitId,
            dateIso = log.dateIso,
            completed = log.completed,
            value = log.value,
        )
    }
}
