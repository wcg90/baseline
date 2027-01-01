package com.baseline.app.data.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.baseline.app.domain.model.DeviceCalendarInfo
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarWorkdaySyncManager(context: Context) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver

    fun hasCalendarPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED

    fun listCalendars(): List<DeviceCalendarInfo> {
        if (!hasCalendarPermission()) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        return try {
            val result = mutableListOf<DeviceCalendarInfo>()
            contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accountIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val colorIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_COLOR)
                val visibleIdx = cursor.getColumnIndex(CalendarContract.Calendars.VISIBLE)
                val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx).toString() else continue
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().ifBlank { "Calendar $id" } else "Calendar $id"
                    val accountName = if (accountIdx >= 0) cursor.getString(accountIdx).orEmpty() else ""
                    val colorInt = if (colorIdx >= 0 && !cursor.isNull(colorIdx)) cursor.getInt(colorIdx) else null
                    val isVisible = if (visibleIdx >= 0) cursor.getInt(visibleIdx) == 1 else true
                    val isPrimary = if (primaryIdx >= 0) cursor.getInt(primaryIdx) == 1 else false
                    result.add(
                        DeviceCalendarInfo(
                            id = id,
                            displayName = displayName,
                            accountName = accountName,
                            colorInt = colorInt,
                            isPrimary = isPrimary,
                            isVisible = isVisible,
                        ),
                    )
                }
            }
            result.sortedWith(
                compareByDescending<DeviceCalendarInfo> { it.isPrimary }
                    .thenByDescending { it.isVisible }
                    .thenBy { it.displayName.lowercase() },
            )
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun queryInstances(
        startDate: LocalDate,
        endDate: LocalDate,
        calendarIds: Set<String>,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<CalendarEventInstance> {
        if (!hasCalendarPermission()) return emptyList()

        val allowedCalendarIds = if (calendarIds.isNotEmpty()) {
            calendarIds
        } else {
            listCalendars().filter { it.isVisible }.map { it.id }.toSet()
        }
        if (allowedCalendarIds.isEmpty()) return emptyList()

        // Pad query bounds by ±1 day so UTC all-day events at timezone boundaries are never clipped.
        val queryStartMs = startDate.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val queryEndMs = endDate.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, queryStartMs)
        ContentUris.appendId(builder, queryEndMs)

        val projection = arrayOf(
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.STATUS,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        )

        return try {
            val result = mutableListOf<CalendarEventInstance>()
            contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                null,
            )?.use { cursor ->
                val calIdIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val statusIdx = cursor.getColumnIndex(CalendarContract.Instances.STATUS)
                val selfStatusIdx = cursor.getColumnIndex(CalendarContract.Instances.SELF_ATTENDEE_STATUS)

                while (cursor.moveToNext()) {
                    val calId = if (calIdIdx >= 0) cursor.getLong(calIdIdx).toString() else continue
                    if (calId !in allowedCalendarIds) continue
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                    val beginMs = if (beginIdx >= 0 && !cursor.isNull(beginIdx)) cursor.getLong(beginIdx) else continue
                    val endMs = if (endIdx >= 0 && !cursor.isNull(endIdx)) cursor.getLong(endIdx) else beginMs
                    val allDay = if (allDayIdx >= 0) cursor.getInt(allDayIdx) == 1 else false
                    val status = if (statusIdx >= 0 && !cursor.isNull(statusIdx)) cursor.getInt(statusIdx) else CalendarContract.Events.STATUS_CONFIRMED
                    val selfStatus = if (selfStatusIdx >= 0 && !cursor.isNull(selfStatusIdx)) cursor.getInt(selfStatusIdx) else CalendarContract.Attendees.ATTENDEE_STATUS_NONE
                    val declinedOrCanceled = status == CalendarContract.Events.STATUS_CANCELED ||
                        selfStatus == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED

                    result.add(
                        CalendarEventInstance(
                            calendarId = calId,
                            title = title,
                            beginMs = beginMs,
                            endMs = endMs,
                            allDay = allDay,
                            declinedOrCanceled = declinedOrCanceled,
                        ),
                    )
                }
            }
            result
        } catch (_: SecurityException) {
            emptyList()
        }
    }
}
