package com.baseline.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.baseline.app.domain.model.WorkdayDay
import com.baseline.app.domain.model.WorkdaySource

@Entity(tableName = "workday_daily")
data class WorkdayEntity(
    @PrimaryKey val dateIso: String,
    val isWorkday: Boolean,
    val source: String,
    val updatedAtEpochMs: Long,
) {
    fun toDomain(): WorkdayDay = WorkdayDay(
        dateIso = dateIso,
        isWorkday = isWorkday,
        source = runCatching { WorkdaySource.valueOf(source) }.getOrDefault(WorkdaySource.MANUAL),
        updatedAtEpochMs = updatedAtEpochMs,
    )

    companion object {
        fun fromDomain(day: WorkdayDay): WorkdayEntity = WorkdayEntity(
            dateIso = day.dateIso,
            isWorkday = day.isWorkday,
            source = day.source.name,
            updatedAtEpochMs = day.updatedAtEpochMs,
        )
    }
}
