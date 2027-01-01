package com.baseline.app.data.calendar

import com.baseline.app.data.local.WorkdayDao
import com.baseline.app.data.local.WorkdayEntity
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.domain.model.DeviceCalendarInfo
import com.baseline.app.domain.model.WorkdayDay
import com.baseline.app.domain.model.WorkdaySource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

sealed class WorkdaySyncResult {
    data class Success(
        val syncedDays: Int,
        val workdaysCount: Int,
        val daysOffCount: Int,
    ) : WorkdaySyncResult()

    data object PermissionMissing : WorkdaySyncResult()
    data object Disabled : WorkdaySyncResult()
    data class Error(val message: String) : WorkdaySyncResult()
}

class WorkdayRepository(
    private val workdayDao: WorkdayDao,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val syncManager: CalendarWorkdaySyncManager,
) {
    private val syncMutex = Mutex()

    val workdaysFlow: Flow<List<WorkdayDay>> = workdayDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val workdaysByDateFlow: Flow<Map<String, WorkdayDay>> = workdaysFlow.map { list ->
        list.associateBy { it.dateIso }
    }

    val workdayFlagsByDateFlow: Flow<Map<String, Boolean>> = workdaysFlow.map { list ->
        list.associate { it.dateIso to it.isWorkday }
    }

    suspend fun getAllWorkdays(): List<WorkdayDay> = withContext(Dispatchers.IO) {
        workdayDao.getAll().map { it.toDomain() }
    }

    suspend fun getWorkdayFlagsByDate(): Map<String, Boolean> = withContext(Dispatchers.IO) {
        workdayDao.getAll().associate { it.dateIso to it.isWorkday }
    }

    fun hasCalendarPermission(): Boolean = syncManager.hasCalendarPermission()

    suspend fun listDeviceCalendars(): List<DeviceCalendarInfo> = withContext(Dispatchers.IO) {
        syncManager.listCalendars()
    }

    suspend fun syncFromCalendar(
        earliestHealthDate: LocalDate? = null,
        today: LocalDate = LocalDate.now(ZoneId.systemDefault()),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WorkdaySyncResult = syncMutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        if (!prefs.workdayCalendarEnabled) return@withLock WorkdaySyncResult.Disabled
        if (!syncManager.hasCalendarPermission()) return@withLock WorkdaySyncResult.PermissionMissing

        return@withLock try {
            val endDate = today.plusDays(1)
            val candidateStart = listOfNotNull(
                earliestHealthDate,
                today.minusDays(prefs.backfillDays.toLong()),
            ).minOrNull() ?: today.minusDays(90)
            val startDate = candidateStart.coerceAtLeast(today.minusYears(3))

            val workKeywords = WorkdayCalendarMatcher.parseKeywords(prefs.workdayMatchKeywords)
            val excludeKeywords = WorkdayCalendarMatcher.parseKeywords(prefs.workdayExcludeKeywords)
            val instances = withContext(Dispatchers.IO) {
                syncManager.queryInstances(
                    startDate = startDate,
                    endDate = endDate,
                    calendarIds = prefs.workdayCalendarIds,
                    zoneId = zoneId,
                )
            }
            val resolved = WorkdayCalendarMatcher.resolve(
                instances = instances,
                startDate = startDate,
                endDate = endDate,
                workKeywords = workKeywords,
                excludeKeywords = excludeKeywords,
                zoneId = zoneId,
            )

            val nowMs = System.currentTimeMillis()
            val anchor = resolved.earliestAnchorDate
            var workdaysCount = 0
            var daysOffCount = 0
            var syncedDays = 0

            withContext(Dispatchers.IO) {
                if (anchor != null && resolved.daysByDate.isNotEmpty()) {
                    val existingManualDates = workdayDao.getAll()
                        .asSequence()
                        .filter { it.source == WorkdaySource.MANUAL.name }
                        .mapTo(HashSet()) { it.dateIso }

                    workdayDao.deleteCalendarInRange(anchor.toString(), endDate.toString())

                    val entities = resolved.daysByDate.entries
                        .sortedBy { it.key }
                        .mapNotNull { (date, isWorkday) ->
                            val iso = date.toString()
                            if (iso in existingManualDates) return@mapNotNull null
                            if (isWorkday) workdaysCount++ else daysOffCount++
                            WorkdayEntity(
                                dateIso = iso,
                                isWorkday = isWorkday,
                                source = WorkdaySource.CALENDAR.name,
                                updatedAtEpochMs = nowMs,
                            )
                        }
                    if (entities.isNotEmpty()) {
                        workdayDao.upsertAll(entities)
                    }
                    syncedDays = entities.size
                }
            }

            preferencesRepository.markWorkdaySynced(nowMs)
            WorkdaySyncResult.Success(
                syncedDays = syncedDays,
                workdaysCount = workdaysCount,
                daysOffCount = daysOffCount,
            )
        } catch (t: Throwable) {
            WorkdaySyncResult.Error(t.message ?: "Calendar sync failed")
        }
    }

    suspend fun setManualOverride(dateIso: String, isWorkday: Boolean) = withContext(Dispatchers.IO) {
        workdayDao.upsert(
            WorkdayEntity(
                dateIso = dateIso,
                isWorkday = isWorkday,
                source = WorkdaySource.MANUAL.name,
                updatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun clearManualOverride(dateIso: String) {
        withContext(Dispatchers.IO) {
            workdayDao.deleteByDate(dateIso)
        }
        runCatching { syncFromCalendar() }
    }

    suspend fun restoreFromBackup(days: List<WorkdayDay>) = withContext(Dispatchers.IO) {
        if (days.isEmpty()) return@withContext
        workdayDao.upsertAll(days.map { WorkdayEntity.fromDomain(it) })
    }
}
