package com.baseline.app.data.repository

import com.baseline.app.data.health.HealthConnectManager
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
            val lookbackDays = if (isFullBackfill) BACKFILL_DAYS else INCREMENTAL_DAYS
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

                for ((date, incoming) in result.snapshotsByDate) {
                    val existing = existingByDate[date]
                    existingByDate[date] = if (existing == null) {
                        incoming
                    } else {
                        mergeSnapshot(existing, incoming)
                    }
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

    suspend fun recomputeScoresOnly() = withContext(Dispatchers.IO) {
        val prefs = preferencesRepository.preferencesFlow.first()
        val existing = dao.getAll().map { it.toSnapshot() }
        if (existing.isEmpty()) return@withContext
        val recomputed = ScoringEngine.recomputeSeries(existing, prefs.sleepTargetMinutes)
        dao.upsertAll(recomputed.map { DailyMetricEntity.fromSnapshot(it) })
        runCatching { onSyncCompleted() }
    }

    private fun mergeSnapshot(
        existing: DailyMetricSnapshot,
        incoming: DailyMetricSnapshot,
    ): DailyMetricSnapshot = existing.copy(
        hrvRmssdMs = incoming.hrvRmssdMs ?: existing.hrvRmssdMs,
        restingHrBpm = incoming.restingHrBpm ?: existing.restingHrBpm,
        sleepMinutes = incoming.sleepMinutes ?: existing.sleepMinutes,
        sleepStartEpochMs = incoming.sleepStartEpochMs ?: existing.sleepStartEpochMs,
        sleepEndEpochMs = incoming.sleepEndEpochMs ?: existing.sleepEndEpochMs,
        steps = incoming.steps ?: existing.steps,
        activeCaloriesKcal = incoming.activeCaloriesKcal ?: existing.activeCaloriesKcal,
        workoutMinutes = incoming.workoutMinutes ?: existing.workoutMinutes,
        workoutCount = incoming.workoutCount ?: existing.workoutCount,
        weightKg = incoming.weightKg ?: existing.weightKg,
        bodyFatPct = incoming.bodyFatPct ?: existing.bodyFatPct,
        leanMassKg = incoming.leanMassKg ?: existing.leanMassKg,
        bpSystolicAvg = incoming.bpSystolicAvg ?: existing.bpSystolicAvg,
        bpDiastolicAvg = incoming.bpDiastolicAvg ?: existing.bpDiastolicAvg,
        bpReadingCount = incoming.bpReadingCount ?: existing.bpReadingCount,
        bpAmSystolicAvg = incoming.bpAmSystolicAvg ?: existing.bpAmSystolicAvg,
        bpAmDiastolicAvg = incoming.bpAmDiastolicAvg ?: existing.bpAmDiastolicAvg,
        bpPmSystolicAvg = incoming.bpPmSystolicAvg ?: existing.bpPmSystolicAvg,
        bpPmDiastolicAvg = incoming.bpPmDiastolicAvg ?: existing.bpPmDiastolicAvg,
        alcoholDrinks = incoming.alcoholDrinks ?: existing.alcoholDrinks,
        nutritionCaloriesKcal = incoming.nutritionCaloriesKcal ?: existing.nutritionCaloriesKcal,
        syncedAtEpochMs = incoming.syncedAtEpochMs,
    )

    companion object {
        const val BACKFILL_DAYS = 90
        const val INCREMENTAL_DAYS = 7
    }
}
