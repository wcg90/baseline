package com.baseline.app.data.repository

import com.baseline.app.data.health.HealthConnectManager
import com.baseline.app.data.health.MovementRhythmHelper
import com.baseline.app.data.local.BaselineDatabase
import com.baseline.app.data.local.DailyMetricEntity
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.scoring.ScoringEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

data class SyncState(
    val isSyncing: Boolean = false,
    val lastSyncedDays: Int = 0,
    val lastError: String? = null,
)

class BaselineRepository(
    private val database: BaselineDatabase,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val healthConnectManager: HealthConnectManager,
    private val onSyncCompleted: suspend () -> Unit = {},
    private val onRefreshExternalBridge: suspend () -> Unit = {},
) {
    private val dao = database.dailyMetricDao()
    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    val allDaysFlow: Flow<List<DailyMetricSnapshot>> = dao.observeAll().map { entities ->
        entities.map { it.toSnapshot() }
    }

    suspend fun getAllDays(): List<DailyMetricSnapshot> = withContext(Dispatchers.IO) {
        dao.getAll().map { it.toSnapshot() }
    }

    suspend fun syncInitialOrIncremental(
        forceFullBackfill: Boolean = false,
    ): Boolean = syncMutex.withLock {
        _syncState.value = _syncState.value.copy(isSyncing = true, lastError = null)
        return@withLock try {
            val prefs = preferencesRepository.preferencesFlow.first()
            val status = healthConnectManager.getStatus()
            if (!status.anyGranted) {
                runCatching { onRefreshExternalBridge() }
                _syncState.value = SyncState(isSyncing = false, lastSyncedDays = 0)
                return@withLock false
            }

            val zoneId = ZoneId.systemDefault()
            val today = LogicalClock.logicalDate(LocalDateTime.now(zoneId), prefs.dayCutoffHour)
            val isFullBackfill = forceFullBackfill || !prefs.initialBackfillCompleted
            val lookbackDays = if (isFullBackfill) prefs.backfillDays else INCREMENTAL_DAYS
            val startDate = today.minusDays(lookbackDays - 1L)
            val nowMs = System.currentTimeMillis()

            val result = withContext(Dispatchers.IO) {
                healthConnectManager.syncDateRange(
                    startDate = startDate,
                    endDate = today,
                    prefs = prefs,
                    zoneId = zoneId,
                    nowEpochMs = nowMs,
                )
            }

            preferencesRepository.mergeDiscoveredSources(result.discoveredSources)

            withContext(Dispatchers.IO) {
                val existingByDate = dao.getAll()
                    .associate { LocalDate.parse(it.dateIso) to it.toSnapshot() }
                    .toMutableMap()
                val datesToDelete = mutableListOf<String>()

                val windowDays = generateSequence(startDate) { d ->
                    d.plusDays(1).takeIf { !it.isAfter(today) }
                }
                for (date in windowDays) {
                    val existing = existingByDate[date]
                    val incoming = result.snapshotsByDate[date]
                    if (existing == null && incoming == null) continue
                    val merged = SnapshotMergePolicy.mergeForSyncedWindow(
                        existing = existing,
                        incoming = incoming,
                        syncedPermissions = result.syncedPermissions,
                        dateIso = date.toString(),
                        nowEpochMs = nowMs,
                    )
                    if (merged == null) {
                        existingByDate.remove(date)
                        if (existing != null) datesToDelete.add(date.toString())
                    } else {
                        existingByDate[date] = merged
                    }
                }

                if (datesToDelete.isNotEmpty()) {
                    dao.deleteByDates(datesToDelete)
                }

                val recomputed = ScoringEngine.recomputeSeries(
                    sortedDays = existingByDate.values.toList(),
                    sleepTargetMinutes = prefs.sleepTargetMinutes,
                )
                if (recomputed.isNotEmpty()) {
                    dao.upsertAll(recomputed.map { DailyMetricEntity.fromSnapshot(it) })
                }
            }

            preferencesRepository.markSyncCompleted(
                epochMs = nowMs,
                backfillCompleted = isFullBackfill || prefs.initialBackfillCompleted,
            )
            _syncState.value = SyncState(
                isSyncing = false,
                lastSyncedDays = result.snapshotsByDate.size,
                lastError = null,
            )
            runCatching { onRefreshExternalBridge() }
            runCatching { onSyncCompleted() }
            true
        } catch (t: Throwable) {
            _syncState.value = SyncState(
                isSyncing = false,
                lastError = t.message ?: "Sync failed",
            )
            false
        }
    }

    suspend fun restoreSnapshots(snapshots: List<DailyMetricSnapshot>) = syncMutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        withContext(Dispatchers.IO) {
            val merged = dao.getAll()
                .associate { LocalDate.parse(it.dateIso) to it.toSnapshot() }
                .toMutableMap()
            for (incoming in snapshots) {
                val date = runCatching { LocalDate.parse(incoming.dateIso) }.getOrNull() ?: continue
                merged[date] = incoming
            }
            val recomputed = ScoringEngine.recomputeSeries(
                sortedDays = merged.values.toList(),
                sleepTargetMinutes = prefs.sleepTargetMinutes,
            )
            if (recomputed.isNotEmpty()) {
                dao.upsertAll(recomputed.map { DailyMetricEntity.fromSnapshot(it) })
            }
        }
        runCatching { onSyncCompleted() }
    }

    suspend fun recomputeScoresOnly() = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferencesFlow.first()
        val existing = dao.getAll().map { it.toSnapshot() }
        if (existing.isEmpty()) return@withContext
        val recomputed = ScoringEngine.recomputeSeries(existing, prefs.sleepTargetMinutes)
        dao.upsertAll(recomputed.map { DailyMetricEntity.fromSnapshot(it) })
        runCatching { onSyncCompleted() }
    }

    suspend fun recomputeMovementRhythmForThreshold(threshold: Int) = withContext(Dispatchers.IO) {
        val safeThreshold = MovementRhythmHelper.sanitizeThreshold(threshold)
        val existing = dao.getAll().map { it.toSnapshot() }
        if (existing.isEmpty()) return@withContext
        val updated = existing.mapNotNull { day ->
            val recomputed = MovementRhythmHelper.recomputeActiveHours(
                hourlyStepsCsv = day.hourlyStepsCsv,
                hourlyWorkoutMask = day.hourlyWorkoutMask,
                threshold = safeThreshold,
            ) ?: return@mapNotNull null
            if (recomputed == day.activeHours) null else day.copy(activeHours = recomputed)
        }
        if (updated.isNotEmpty()) {
            dao.upsertAll(updated.map { DailyMetricEntity.fromSnapshot(it) })
            runCatching { onSyncCompleted() }
        }
    }

    companion object {
        const val BACKFILL_DAYS = 90
        const val INCREMENTAL_DAYS = 7
    }
}
