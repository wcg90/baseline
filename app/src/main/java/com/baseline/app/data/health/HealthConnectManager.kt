package com.baseline.app.data.health

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.health.connect.HealthConnectException
import android.health.connect.LocalTimeRangeFilter
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.datatypes.AlcoholConsumptionRecord
import android.os.Build
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.domain.LogicalClock
import com.baseline.app.domain.model.DailyMetricSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

enum class HealthConnectAvailability {
    AVAILABLE,
    PROVIDER_UPDATE_REQUIRED,
    UNAVAILABLE,
}

data class HealthConnectStatus(
    val availability: HealthConnectAvailability,
    val grantedPermissions: Set<String> = emptySet(),
    val coreTotalCount: Int = 11,
    val coreGrantedCount: Int = 0,
    val hasHistoryPermission: Boolean = false,
    val hasBackgroundPermission: Boolean = false,
    val hasSpo2Permission: Boolean = false,
    val hasRespRatePermission: Boolean = false,
    val alcoholSupported: Boolean = Build.VERSION.SDK_INT >= HealthConnectManager.MIN_ALCOHOL_API,
    val alcoholGranted: Boolean = false,
) {
    val anyGranted: Boolean
        get() = coreGrantedCount > 0 || alcoholGranted || hasSpo2Permission || hasRespRatePermission

    val allCoreGranted: Boolean
        get() = coreGrantedCount >= coreTotalCount
}

data class HealthConnectSyncResult(
    val snapshotsByDate: Map<LocalDate, DailyMetricSnapshot>,
    val discoveredSources: Map<MetricSourceCategory, Set<String>>,
    val syncedPermissions: Set<String> = emptySet(),
)

class HealthConnectManager(private val context: Context) {

    fun getAvailability(): HealthConnectAvailability {
        return when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                HealthConnectAvailability.PROVIDER_UPDATE_REQUIRED
            else -> HealthConnectAvailability.UNAVAILABLE
        }
    }

    private fun getClientOrNull(): HealthConnectClient? {
        return if (getAvailability() == HealthConnectAvailability.AVAILABLE) {
            runCatching { HealthConnectClient.getOrCreate(context) }.getOrNull()
        } else {
            null
        }
    }

    fun openPermissionsOrSettings(targetContext: Context = context): Boolean {
        val addNewTask = targetContext !is Activity
        val candidates = listOf(
            Intent(ACTION_MANAGE_HEALTH_PERMISSIONS).apply {
                putExtra(Intent.EXTRA_PACKAGE_NAME, targetContext.packageName)
                if (addNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(ACTION_HEALTH_HOME_SETTINGS).apply {
                if (addNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS).apply {
                if (addNewTask) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        for (intent in candidates) {
            try {
                targetContext.startActivity(intent)
                return true
            } catch (_: ActivityNotFoundException) {
                // Try next fallback intent.
            } catch (_: SecurityException) {
                // Try next fallback intent.
            }
        }
        return false
    }

    fun createRequestPermissionsContract() =
        PermissionController.createRequestPermissionResultContract()

    suspend fun getStatus(): HealthConnectStatus {
        val availability = getAvailability()
        val alcoholSupported = Build.VERSION.SDK_INT >= MIN_ALCOHOL_API
        if (availability != HealthConnectAvailability.AVAILABLE) {
            return HealthConnectStatus(
                availability = availability,
                coreTotalCount = CORE_READ_PERMISSIONS.size,
                alcoholSupported = alcoholSupported,
            )
        }
        val client = getClientOrNull()
            ?: return HealthConnectStatus(
                availability = HealthConnectAvailability.UNAVAILABLE,
                coreTotalCount = CORE_READ_PERMISSIONS.size,
                alcoholSupported = alcoholSupported,
            )
        val granted = runCatching {
            client.permissionController.getGrantedPermissions()
        }.getOrDefault(emptySet())

        val coreGranted = CORE_READ_PERMISSIONS.count { it in granted }
        val alcoholGranted = if (alcoholSupported) {
            READ_ALCOHOL_PERMISSION in granted ||
                ContextCompat.checkSelfPermission(
                    context,
                    READ_ALCOHOL_PERMISSION,
                ) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }

        return HealthConnectStatus(
            availability = availability,
            grantedPermissions = granted,
            coreTotalCount = CORE_READ_PERMISSIONS.size,
            coreGrantedCount = coreGranted,
            hasHistoryPermission = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted,
            hasBackgroundPermission = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND in granted,
            hasSpo2Permission = PERM_SPO2 in granted,
            hasRespRatePermission = PERM_RESP_RATE in granted,
            alcoholSupported = alcoholSupported,
            alcoholGranted = alcoholGranted,
        )
    }

    suspend fun syncDateRange(
        startDate: LocalDate,
        endDate: LocalDate,
        prefs: BaselinePreferences,
        zoneId: ZoneId = ZoneId.systemDefault(),
        nowEpochMs: Long = System.currentTimeMillis(),
    ): HealthConnectSyncResult {
        val client = getClientOrNull()
            ?: return HealthConnectSyncResult(emptyMap(), emptyMap())
        val granted = runCatching {
            client.permissionController.getGrantedPermissions()
        }.getOrDefault(emptySet())

        val alcoholGranted = Build.VERSION.SDK_INT >= MIN_ALCOHOL_API && (
            READ_ALCOHOL_PERMISSION in granted ||
                ContextCompat.checkSelfPermission(
                    context,
                    READ_ALCOHOL_PERMISSION,
                ) == PackageManager.PERMISSION_GRANTED
            )

        if (granted.isEmpty() && !alcoholGranted) {
            return HealthConnectSyncResult(emptyMap(), emptyMap())
        }

        val cutoffHour = prefs.dayCutoffHour
        val rangeStart = LogicalClock.logicalDayWindow(startDate, zoneId, cutoffHour).first
        val rangeEnd = LogicalClock.logicalDayWindow(endDate, zoneId, cutoffHour).second
        val discovered = MetricSourceCategory.entries.associateWith { linkedSetOf<String>() }
        val syncedPermissions = linkedSetOf<String>()

        val days = generateSequence(startDate) { d ->
            d.plusDays(1).takeIf { !it.isAfter(endDate) }
        }.toList()

        val accumulators = days.associateWith { MutableDayAccumulator(it) }

        // 1. Sleep (widen readStart by 12h, group by wake date, aggregate over full session bounds)
        if (PERM_SLEEP in granted) {
            val preferredSleep = prefs.preferredPackageFor(MetricSourceCategory.SLEEP)
            val sleepOriginFilter = originFilter(preferredSleep)
            val sleepReadStart = SleepAggregationHelper.widenReadStart(rangeStart)
            val sleepRecords = readAllRecordsOrNull<SleepSessionRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(sleepReadStart, rangeEnd),
            )
            if (sleepRecords != null) {
                syncedPermissions.add(PERM_SLEEP)
                sleepRecords.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.SLEEP).add(rec.metadata.dataOrigin.packageName)
                }

                val filteredSleep = if (preferredSleep != null) {
                    sleepRecords.filter { it.metadata.dataOrigin.packageName == preferredSleep }
                } else {
                    sleepRecords
                }

                val sessionsByWakeDate = filteredSleep.groupBy {
                    LogicalClock.logicalDate(it.endTime, zoneId, cutoffHour)
                }

                for ((date, sessions) in sessionsByWakeDate) {
                    val acc = accumulators[date] ?: continue
                    val primary = sessions.maxByOrNull {
                        Duration.between(it.startTime, it.endTime).toMinutes()
                    }
                    if (primary != null) {
                        acc.sleepStartEpochMs = primary.startTime.toEpochMilli()
                        acc.sleepEndEpochMs = primary.endTime.toEpochMilli()
                    }

                    val sessionSpans = sessions.map { rec ->
                        SleepSessionSpan(
                            startTime = rec.startTime,
                            endTime = rec.endTime,
                            stages = rec.stages.map { stage ->
                                SleepStageSpan(
                                    startTime = stage.startTime,
                                    endTime = stage.endTime,
                                    stageType = stage.stage,
                                )
                            },
                        )
                    }

                    val aggWindow = SleepAggregationHelper.aggregateWindow(sessionSpans) ?: continue
                    val aggregatedMinutes = runCatching {
                        val agg = client.aggregate(
                            AggregateRequest(
                                metrics = setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL),
                                timeRangeFilter = TimeRangeFilter.between(aggWindow.first, aggWindow.second),
                                dataOriginFilter = sleepOriginFilter,
                            ),
                        )
                        agg[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes()?.toInt()?.takeIf { it > 0 }
                    }.getOrNull()

                    val resolvedMinutes = aggregatedMinutes
                        ?: SleepAggregationHelper.fallbackDurationMinutes(sessionSpans)
                    if (resolvedMinutes != null) {
                        acc.sleepMinutes = resolvedMinutes
                    }

                    SleepAggregationHelper.computeStageBreakdown(sessionSpans, resolvedMinutes)?.let { brk ->
                        if (brk.remMinutes > 0 || brk.deepMinutes > 0 || brk.lightMinutes > 0 || brk.awakeMinutes > 0) {
                            acc.sleepRemMinutes = brk.remMinutes
                            acc.sleepDeepMinutes = brk.deepMinutes
                            acc.sleepLightMinutes = brk.lightMinutes
                            acc.sleepAwakeMinutes = brk.awakeMinutes
                        }
                        acc.sleepEfficiencyPct = brk.efficiencyPct
                    }
                }
            }
        }

        // 2. Steps (batched aggregateGroupByPeriod with LocalDateTime, fallback to per-day aggregate)
        if (PERM_STEPS in granted) {
            val preferredSteps = prefs.preferredPackageFor(MetricSourceCategory.STEPS)
            val stepsOriginFilter = originFilter(preferredSteps)
            val stepRecords = readAllRecordsOrNull<StepsRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            stepRecords?.forEach { rec ->
                discovered.getValue(MetricSourceCategory.STEPS).add(rec.metadata.dataOrigin.packageName)
            }
            val periodStepsOk = runCatching {
                val periodStart = startDate.atTime(cutoffHour, 0)
                val periodEnd = endDate.plusDays(1).atTime(cutoffHour, 0)
                val results = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(StepsRecord.COUNT_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(periodStart, periodEnd),
                        timeRangeSlicer = Period.ofDays(1),
                        dataOriginFilter = stepsOriginFilter,
                    ),
                )
                for (bucket in results) {
                    val day = bucket.startTime.toLocalDate()
                    val total = bucket.result[StepsRecord.COUNT_TOTAL]
                    if (total != null) {
                        accumulators[day]?.steps = total
                    }
                }
                true
            }.getOrDefault(false)
            if (periodStepsOk) {
                syncedPermissions.add(PERM_STEPS)
            } else {
                var anyOk = stepRecords != null
                for (day in days) {
                    val (dayStart, dayEnd) = LogicalClock.logicalDayWindow(day, zoneId, cutoffHour)
                    val totalResult = runCatching {
                        val agg = client.aggregate(
                            AggregateRequest(
                                metrics = setOf(StepsRecord.COUNT_TOTAL),
                                timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                                dataOriginFilter = stepsOriginFilter,
                            ),
                        )
                        agg[StepsRecord.COUNT_TOTAL]
                    }
                    if (totalResult.isSuccess) anyOk = true
                    totalResult.getOrNull()?.let { accumulators[day]?.steps = it }
                }
                if (anyOk) syncedPermissions.add(PERM_STEPS)
            }
        }

        // 3. Active Calories Burned (batched aggregateGroupByPeriod with LocalDateTime, fallback to per-day)
        if (PERM_ACTIVE_CALORIES in granted) {
            val periodCalOk = runCatching {
                val periodStart = startDate.atTime(cutoffHour, 0)
                val periodEnd = endDate.plusDays(1).atTime(cutoffHour, 0)
                val results = client.aggregateGroupByPeriod(
                    AggregateGroupByPeriodRequest(
                        metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                        timeRangeFilter = TimeRangeFilter.between(periodStart, periodEnd),
                        timeRangeSlicer = Period.ofDays(1),
                    ),
                )
                for (bucket in results) {
                    val day = bucket.startTime.toLocalDate()
                    val kcal = bucket.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                    if (kcal != null && kcal >= 0.0) {
                        accumulators[day]?.activeCaloriesKcal = kcal
                    }
                }
                true
            }.getOrDefault(false)
            if (periodCalOk) {
                syncedPermissions.add(PERM_ACTIVE_CALORIES)
            } else {
                var anyOk = false
                for (day in days) {
                    val (dayStart, dayEnd) = LogicalClock.logicalDayWindow(day, zoneId, cutoffHour)
                    val calResult = runCatching {
                        val agg = client.aggregate(
                            AggregateRequest(
                                metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                                timeRangeFilter = TimeRangeFilter.between(dayStart, dayEnd),
                            ),
                        )
                        agg[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
                    }
                    if (calResult.isSuccess) anyOk = true
                    calResult.getOrNull()?.takeIf { it >= 0.0 }?.let {
                        accumulators[day]?.activeCaloriesKcal = it
                    }
                }
                if (anyOk) syncedPermissions.add(PERM_ACTIVE_CALORIES)
            }
        }

        // 4. Exercise Sessions (workouts count & duration)
        if (PERM_EXERCISE in granted) {
            val workouts = readAllRecordsOrNull<ExerciseSessionRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (workouts != null) {
                syncedPermissions.add(PERM_EXERCISE)
                workouts
                    .groupBy { LogicalClock.logicalDate(it.startTime, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        val acc = accumulators[date] ?: return@forEach
                        acc.workoutCount = list.size
                        acc.workoutMinutes = list.sumOf {
                            Duration.between(it.startTime, it.endTime).toMinutes().toInt().coerceAtLeast(0)
                        }
                    }
            }
        }

        // 5. HRV (RMSSD)
        if (PERM_HRV in granted) {
            val preferred = prefs.preferredPackageFor(MetricSourceCategory.HRV)
            val records = readAllRecordsOrNull<HeartRateVariabilityRmssdRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_HRV)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.HRV).add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferred)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.hrvRmssdMs = list.map { it.heartRateVariabilityMillis }.average()
                    }
            }
        }

        // 6. Resting Heart Rate
        if (PERM_RESTING_HR in granted) {
            val preferred = prefs.preferredPackageFor(MetricSourceCategory.RESTING_HR)
            val records = readAllRecordsOrNull<RestingHeartRateRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_RESTING_HR)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.RESTING_HR).add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferred)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.restingHrBpm = list.map { it.beatsPerMinute.toDouble() }.average()
                    }
            }
        }

        // 7. Weight, Body Fat, Lean Body Mass (share WEIGHT_BODY_COMP source preference)
        val preferredBodyComp = prefs.preferredPackageFor(MetricSourceCategory.WEIGHT_BODY_COMP)
        if (PERM_WEIGHT in granted) {
            val records = readAllRecordsOrNull<WeightRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_WEIGHT)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.WEIGHT_BODY_COMP)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredBodyComp)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.weightKg = list.maxByOrNull { it.time }?.weight?.inKilograms
                    }
            }
        }
        if (PERM_BODY_FAT in granted) {
            val records = readAllRecordsOrNull<BodyFatRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_BODY_FAT)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.WEIGHT_BODY_COMP)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredBodyComp)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.bodyFatPct = list.maxByOrNull { it.time }?.percentage?.value
                    }
            }
        }
        if (PERM_LEAN_BODY_MASS in granted) {
            val records = readAllRecordsOrNull<LeanBodyMassRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_LEAN_BODY_MASS)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.WEIGHT_BODY_COMP)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredBodyComp)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.leanMassKg = list.maxByOrNull { it.time }?.mass?.inKilograms
                    }
            }
        }

        // 8. Blood Pressure (daily avg + AM/PM split)
        if (PERM_BLOOD_PRESSURE in granted) {
            val preferredBp = prefs.preferredPackageFor(MetricSourceCategory.BLOOD_PRESSURE)
            val records = readAllRecordsOrNull<BloodPressureRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_BLOOD_PRESSURE)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.BLOOD_PRESSURE)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredBp)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        val acc = accumulators[date] ?: return@forEach
                        acc.bpSystolicAvg = list.map { it.systolic.inMillimetersOfMercury }.average()
                        acc.bpDiastolicAvg = list.map { it.diastolic.inMillimetersOfMercury }.average()
                        acc.bpReadingCount = list.size

                        val am = list.filter { it.time.atZone(zoneId).hour < 12 }
                        val pm = list.filter { it.time.atZone(zoneId).hour >= 12 }
                        if (am.isNotEmpty()) {
                            acc.bpAmSystolicAvg = am.map { it.systolic.inMillimetersOfMercury }.average()
                            acc.bpAmDiastolicAvg = am.map { it.diastolic.inMillimetersOfMercury }.average()
                        }
                        if (pm.isNotEmpty()) {
                            acc.bpPmSystolicAvg = pm.map { it.systolic.inMillimetersOfMercury }.average()
                            acc.bpPmDiastolicAvg = pm.map { it.diastolic.inMillimetersOfMercury }.average()
                        }
                    }
            }
        }

        // 9. Nutrition (calories, macros, caffeine + alcohol fallback heuristic if API 37 absent)
        if (PERM_NUTRITION in granted) {
            val preferredNutrition = prefs.preferredPackageFor(MetricSourceCategory.NUTRITION)
            val records = readAllRecordsOrNull<NutritionRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_NUTRITION)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.NUTRITION)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredNutrition)
                    .groupBy { LogicalClock.logicalDate(it.startTime, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        val acc = accumulators[date] ?: return@forEach
                        val energySum = list.mapNotNull { it.energy?.inKilocalories }.sum()
                        if (energySum > 0.0) {
                            acc.nutritionCaloriesKcal = energySum
                        }
                        val proteinSum = list.mapNotNull { it.protein?.inGrams }.sum()
                        if (proteinSum > 0.0) {
                            acc.nutritionProteinGrams = proteinSum
                        }
                        val carbsSum = list.mapNotNull { it.totalCarbohydrate?.inGrams }.sum()
                        if (carbsSum > 0.0) {
                            acc.nutritionCarbsGrams = carbsSum
                        }
                        val fatSum = list.mapNotNull { it.totalFat?.inGrams }.sum()
                        if (fatSum > 0.0) {
                            acc.nutritionFatGrams = fatSum
                        }
                        val caffeineSum = list.mapNotNull { it.caffeine?.inMilligrams }.sum()
                        if (caffeineSum > 0.0) {
                            acc.caffeineMg = caffeineSum
                        }
                        val alcoholEntries = list.count { isAlcoholNutritionEntry(it.name) }
                        if (alcoholEntries > 0) {
                            acc.alcoholDrinks = alcoholEntries.toDouble()
                        }
                    }
            }
        }

        // 10. Optional overnight vitals: SpO2 & Respiratory Rate
        if (PERM_SPO2 in granted) {
            val preferredSpo2 = prefs.preferredPackageFor(MetricSourceCategory.SPO2)
            val records = readAllRecordsOrNull<OxygenSaturationRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_SPO2)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.SPO2)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredSpo2)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.spo2Pct = list.map { it.percentage.value }.average()
                    }
            }
        }

        if (PERM_RESP_RATE in granted) {
            val preferredResp = prefs.preferredPackageFor(MetricSourceCategory.RESPIRATORY_RATE)
            val records = readAllRecordsOrNull<RespiratoryRateRecord>(
                client = client,
                timeRange = TimeRangeFilter.between(rangeStart, rangeEnd),
            )
            if (records != null) {
                syncedPermissions.add(PERM_RESP_RATE)
                records.forEach { rec ->
                    discovered.getValue(MetricSourceCategory.RESPIRATORY_RATE)
                        .add(rec.metadata.dataOrigin.packageName)
                }
                filterBySource(records, preferredResp)
                    .groupBy { LogicalClock.logicalDate(it.time, zoneId, cutoffHour) }
                    .forEach { (date, list) ->
                        accumulators[date]?.respiratoryRateBpm = list.map { it.rate }.average()
                    }
            }
        }

        // 11. Android 17+ AlcoholConsumptionRecord (overrides nutrition heuristic when present)
        if (Build.VERSION.SDK_INT >= MIN_ALCOHOL_API && alcoholGranted) {
            val alcoholCounts = readAlcoholCountsByDateOrNull(startDate, endDate, zoneId)
            if (alcoholCounts != null) {
                syncedPermissions.add(READ_ALCOHOL_PERMISSION)
                for ((date, count) in alcoholCounts) {
                    accumulators[date]?.alcoholDrinks = count.toDouble()
                }
            }
        }

        val snapshots = accumulators
            .mapValues { (_, acc) -> acc.toSnapshot(nowEpochMs) }
            .filterValues { it.hasAnyData() }

        return HealthConnectSyncResult(
            snapshotsByDate = snapshots,
            discoveredSources = discovered.mapValues { it.value.toSet() },
            syncedPermissions = syncedPermissions.toSet(),
        )
    }

    private fun originFilter(preferredPackage: String?): Set<DataOrigin> {
        return if (preferredPackage.isNullOrBlank()) emptySet() else setOf(DataOrigin(preferredPackage))
    }

    private fun <T : Record> filterBySource(records: List<T>, preferredPackage: String?): List<T> {
        return if (preferredPackage.isNullOrBlank()) {
            records
        } else {
            records.filter { it.metadata.dataOrigin.packageName == preferredPackage }
        }
    }

    private fun isAlcoholNutritionEntry(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.lowercase()
        return ALCOHOL_KEYWORDS.any { it in lower }
    }

    private suspend inline fun <reified T : Record> readAllRecordsOrNull(
        client: HealthConnectClient,
        timeRange: TimeRangeFilter,
    ): List<T>? = runCatching {
        val all = ArrayList<T>()
        var pageToken: String? = null
        var pages = 0
        while (pages < MAX_PAGES) {
            val response = client.readRecords(
                ReadRecordsRequest(
                    recordType = T::class,
                    timeRangeFilter = timeRange,
                    pageSize = PAGE_SIZE,
                    pageToken = pageToken,
                ),
            )
            all.addAll(response.records)
            pages += 1
            val next = response.pageToken
            if (next.isNullOrEmpty() || next == pageToken) break
            pageToken = next
        }
        all
    }.getOrNull()

    @RequiresApi(MIN_ALCOHOL_API)
    private suspend fun readAlcoholCountsByDateOrNull(
        startDate: LocalDate,
        endDate: LocalDate,
        zoneId: ZoneId,
    ): Map<LocalDate, Int>? = runCatching {
        val platformManager =
            context.getSystemService(android.health.connect.HealthConnectManager::class.java)
                ?: return@runCatching null
        val timeFilter = LocalTimeRangeFilter.Builder()
            .setStartTime(startDate.atStartOfDay())
            .setEndTime(endDate.plusDays(1).atStartOfDay())
            .build()
        val executor = Dispatchers.IO.asExecutor()
        val records = ArrayList<AlcoholConsumptionRecord>()
        var pageToken: Long? = null
        var pages = 0
        while (pages < MAX_PAGES) {
            val reqBuilder = ReadRecordsRequestUsingFilters.Builder(AlcoholConsumptionRecord::class.java)
                .setTimeRangeFilter(timeFilter)
                .setPageSize(PAGE_SIZE)
            if (pageToken == null) {
                reqBuilder.setAscending(true)
            } else {
                reqBuilder.setPageToken(pageToken)
            }
            val response = awaitPlatformOutcome { receiver ->
                platformManager.readRecords(reqBuilder.build(), executor, receiver)
            }
            records.addAll(response.records)
            pages += 1
            val next = response.nextPageToken
            if (next <= 0L || next == pageToken) break
            pageToken = next
        }
        val counts = LinkedHashMap<LocalDate, Int>()
        for (rec in records) {
            val d = if (rec.temporalType == AlcoholConsumptionRecord.RECORD_TEMPORAL_TYPE_LOCAL_DATE) {
                runCatching { rec.date }.getOrNull()
            } else {
                runCatching { rec.date }.getOrNull()
                    ?: runCatching { rec.startTime.atZone(zoneId).toLocalDate() }.getOrNull()
            } ?: continue
            counts[d] = (counts[d] ?: 0) + 1
        }
        counts
    }.getOrNull()

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private suspend fun <T> awaitPlatformOutcome(
        block: (OutcomeReceiver<T, HealthConnectException>) -> Unit,
    ): T = suspendCancellableCoroutine { continuation ->
        val receiver = object : OutcomeReceiver<T, HealthConnectException> {
            override fun onResult(result: T) {
                if (continuation.isActive) continuation.resume(result)
            }

            override fun onError(error: HealthConnectException) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
        block(receiver)
    }

    private class MutableDayAccumulator(val date: LocalDate) {
        var hrvRmssdMs: Double? = null
        var restingHrBpm: Double? = null
        var sleepMinutes: Int? = null
        var sleepStartEpochMs: Long? = null
        var sleepEndEpochMs: Long? = null
        var sleepRemMinutes: Int? = null
        var sleepDeepMinutes: Int? = null
        var sleepLightMinutes: Int? = null
        var sleepAwakeMinutes: Int? = null
        var sleepEfficiencyPct: Double? = null
        var steps: Long? = null
        var activeCaloriesKcal: Double? = null
        var workoutMinutes: Int? = null
        var workoutCount: Int? = null
        var weightKg: Double? = null
        var bodyFatPct: Double? = null
        var leanMassKg: Double? = null
        var bpSystolicAvg: Double? = null
        var bpDiastolicAvg: Double? = null
        var bpReadingCount: Int? = null
        var bpAmSystolicAvg: Double? = null
        var bpAmDiastolicAvg: Double? = null
        var bpPmSystolicAvg: Double? = null
        var bpPmDiastolicAvg: Double? = null
        var alcoholDrinks: Double? = null
        var nutritionCaloriesKcal: Double? = null
        var nutritionProteinGrams: Double? = null
        var nutritionCarbsGrams: Double? = null
        var nutritionFatGrams: Double? = null
        var caffeineMg: Double? = null
        var spo2Pct: Double? = null
        var respiratoryRateBpm: Double? = null

        fun toSnapshot(nowEpochMs: Long): DailyMetricSnapshot = DailyMetricSnapshot(
            dateIso = date.toString(),
            hrvRmssdMs = hrvRmssdMs,
            restingHrBpm = restingHrBpm,
            sleepMinutes = sleepMinutes,
            sleepStartEpochMs = sleepStartEpochMs,
            sleepEndEpochMs = sleepEndEpochMs,
            sleepRemMinutes = sleepRemMinutes,
            sleepDeepMinutes = sleepDeepMinutes,
            sleepLightMinutes = sleepLightMinutes,
            sleepAwakeMinutes = sleepAwakeMinutes,
            sleepEfficiencyPct = sleepEfficiencyPct,
            steps = steps,
            activeCaloriesKcal = activeCaloriesKcal,
            workoutMinutes = workoutMinutes,
            workoutCount = workoutCount,
            weightKg = weightKg,
            bodyFatPct = bodyFatPct,
            leanMassKg = leanMassKg,
            bpSystolicAvg = bpSystolicAvg,
            bpDiastolicAvg = bpDiastolicAvg,
            bpReadingCount = bpReadingCount,
            bpAmSystolicAvg = bpAmSystolicAvg,
            bpAmDiastolicAvg = bpAmDiastolicAvg,
            bpPmSystolicAvg = bpPmSystolicAvg,
            bpPmDiastolicAvg = bpPmDiastolicAvg,
            alcoholDrinks = alcoholDrinks,
            nutritionCaloriesKcal = nutritionCaloriesKcal,
            nutritionProteinGrams = nutritionProteinGrams,
            nutritionCarbsGrams = nutritionCarbsGrams,
            nutritionFatGrams = nutritionFatGrams,
            caffeineMg = caffeineMg,
            spo2Pct = spo2Pct,
            respiratoryRateBpm = respiratoryRateBpm,
            syncedAtEpochMs = nowEpochMs,
        )
    }

    private fun DailyMetricSnapshot.hasAnyData(): Boolean {
        return hrvRmssdMs != null ||
            restingHrBpm != null ||
            sleepMinutes != null ||
            sleepRemMinutes != null ||
            sleepDeepMinutes != null ||
            sleepLightMinutes != null ||
            steps != null ||
            activeCaloriesKcal != null ||
            workoutMinutes != null ||
            workoutCount != null ||
            weightKg != null ||
            bodyFatPct != null ||
            leanMassKg != null ||
            bpSystolicAvg != null ||
            alcoholDrinks != null ||
            nutritionCaloriesKcal != null ||
            nutritionProteinGrams != null ||
            nutritionCarbsGrams != null ||
            nutritionFatGrams != null ||
            caffeineMg != null ||
            spo2Pct != null ||
            respiratoryRateBpm != null
    }

    companion object {
        const val MIN_ALCOHOL_API = 37
        const val READ_ALCOHOL_PERMISSION = "android.permission.health.READ_ALCOHOL_CONSUMPTION"
        private const val ACTION_MANAGE_HEALTH_PERMISSIONS =
            "android.health.connect.action.MANAGE_HEALTH_PERMISSIONS"
        private const val ACTION_HEALTH_HOME_SETTINGS =
            "android.health.connect.action.HEALTH_HOME_SETTINGS"
        private const val PAGE_SIZE = 500
        private const val MAX_PAGES = 40

        private val ALCOHOL_KEYWORDS = listOf(
            "beer", "wine", "vodka", "whiskey", "bourbon", "scotch", "tequila",
            "gin", "rum", "cocktail", "margarita", "martini", "cider", "seltzer",
            "alcohol", "ipa", "lager", "ale", "champagne", "prosecco",
        )

        val PERM_HRV: String = HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class)
        val PERM_RESTING_HR: String = HealthPermission.getReadPermission(RestingHeartRateRecord::class)
        val PERM_SLEEP: String = HealthPermission.getReadPermission(SleepSessionRecord::class)
        val PERM_STEPS: String = HealthPermission.getReadPermission(StepsRecord::class)
        val PERM_ACTIVE_CALORIES: String = HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
        val PERM_EXERCISE: String = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
        val PERM_WEIGHT: String = HealthPermission.getReadPermission(WeightRecord::class)
        val PERM_BODY_FAT: String = HealthPermission.getReadPermission(BodyFatRecord::class)
        val PERM_LEAN_BODY_MASS: String = HealthPermission.getReadPermission(LeanBodyMassRecord::class)
        val PERM_BLOOD_PRESSURE: String = HealthPermission.getReadPermission(BloodPressureRecord::class)
        val PERM_NUTRITION: String = HealthPermission.getReadPermission(NutritionRecord::class)
        val PERM_SPO2: String = HealthPermission.getReadPermission(OxygenSaturationRecord::class)
        val PERM_RESP_RATE: String = HealthPermission.getReadPermission(RespiratoryRateRecord::class)

        val CORE_READ_PERMISSIONS: Set<String> = setOf(
            PERM_HRV,
            PERM_RESTING_HR,
            PERM_SLEEP,
            PERM_STEPS,
            PERM_ACTIVE_CALORIES,
            PERM_EXERCISE,
            PERM_WEIGHT,
            PERM_BODY_FAT,
            PERM_LEAN_BODY_MASS,
            PERM_BLOOD_PRESSURE,
            PERM_NUTRITION,
        )

        val OPTIONAL_VITALS_PERMISSIONS: Set<String> = setOf(
            PERM_SPO2,
            PERM_RESP_RATE,
        )

        fun allRequestedPermissions(): Set<String> = buildSet {
            addAll(CORE_READ_PERMISSIONS)
            addAll(OPTIONAL_VITALS_PERMISSIONS)
            add(HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY)
            add(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND)
            if (Build.VERSION.SDK_INT >= MIN_ALCOHOL_API) {
                add(READ_ALCOHOL_PERMISSION)
            }
        }
    }
}
