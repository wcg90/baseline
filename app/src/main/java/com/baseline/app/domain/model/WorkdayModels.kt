package com.baseline.app.domain.model

enum class WorkdaySource {
    CALENDAR,
    MANUAL,
}

data class WorkdayDay(
    val dateIso: String,
    val isWorkday: Boolean,
    val source: WorkdaySource,
    val updatedAtEpochMs: Long = 0L,
)

data class DeviceCalendarInfo(
    val id: String,
    val displayName: String,
    val accountName: String,
    val colorInt: Int?,
    val isPrimary: Boolean,
    val isVisible: Boolean,
)

enum class WorkdayFilter(val label: String) {
    ALL("All days"),
    WORKDAYS("Workdays"),
    DAYS_OFF("Days off"),
}
