package com.baseline.app.data.backup

import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.MetricSourceCategory
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.WeightUnit
import com.baseline.app.domain.model.WorkdayDay
import com.baseline.app.domain.model.WorkdaySource
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

data class ParsedBackupSettings(
    val sleepTargetMinutes: Int? = null,
    val dayCutoffHour: Int? = null,
    val activeHourStepThreshold: Int? = null,
    val weightUnit: WeightUnit? = null,
    val backfillDays: Int? = null,
    val sourcePriorities: Map<MetricSourceCategory, String>? = null,
    val alcoholTrackingStartDateIso: String? = null,
    val hasAlcoholTrackingStartDate: Boolean = false,
    val workdayCalendarEnabled: Boolean? = null,
    val workdayCalendarIds: Set<String>? = null,
    val workdayMatchKeywords: String? = null,
    val workdayExcludeKeywords: String? = null,
)

data class ParsedBaselineBackup(
    val schemaVersion: Int,
    val exportedAtMs: Long,
    val days: List<DailyMetricSnapshot>,
    val settings: ParsedBackupSettings,
    val workdayDays: List<WorkdayDay> = emptyList(),
)

/**
 * Reflection-free JSON codec for Baseline's SAF auto-backup file (`baseline_backup.json`).
 * Safe under R8/ProGuard minification.
 */
object BaselineBackupCodec {
    const val APP_NAME = "Baseline"
    const val SCHEMA_VERSION = 1

    fun encode(
        days: List<DailyMetricSnapshot>,
        prefs: BaselinePreferences,
        exportedAtMs: Long = System.currentTimeMillis(),
        workdayDays: List<WorkdayDay> = emptyList(),
    ): String {
        val root = JSONObject().apply {
            put("app", APP_NAME)
            put("schemaVersion", SCHEMA_VERSION)
            put("exportedAt", exportedAtMs)
            put("exportedAtUtc", Instant.ofEpochMilli(exportedAtMs).toString())
            put(
                "settings",
                JSONObject().apply {
                    put("sleepTargetMinutes", prefs.sleepTargetMinutes)
                    put("dayCutoffHour", prefs.dayCutoffHour)
                    put("activeHourStepThreshold", prefs.activeHourStepThreshold)
                    put("weightUnit", prefs.weightUnit.name)
                    put("backfillDays", prefs.backfillDays)
                    val prioritiesObj = JSONObject()
                    prefs.sourcePriorities.entries
                        .sortedBy { it.key.name }
                        .forEach { (category, pkg) ->
                            val trimmed = pkg.trim()
                            if (trimmed.isNotEmpty()) {
                                prioritiesObj.put(category.name, trimmed)
                            }
                        }
                    put("sourcePriorities", prioritiesObj)
                    val alcoholStart = prefs.alcoholTrackingStartDateIso
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    put("alcoholTrackingStartDateIso", alcoholStart ?: JSONObject.NULL)
                    put("workdayCalendarEnabled", prefs.workdayCalendarEnabled)
                    put(
                        "workdayCalendarIds",
                        JSONArray().apply {
                            prefs.workdayCalendarIds.sorted().forEach { put(it) }
                        },
                    )
                    put("workdayMatchKeywords", prefs.workdayMatchKeywords)
                    put("workdayExcludeKeywords", prefs.workdayExcludeKeywords)
                },
            )
            val arr = JSONArray()
            days.sortedBy { it.dateIso }.forEach { d ->
                arr.put(encodeSnapshot(d))
            }
            put("dailyMetrics", arr)
            if (workdayDays.isNotEmpty()) {
                val wdArr = JSONArray()
                workdayDays.sortedBy { it.dateIso }.forEach { wd ->
                    wdArr.put(
                        JSONObject().apply {
                            put("dateIso", wd.dateIso)
                            put("isWorkday", wd.isWorkday)
                            put("source", wd.source.name)
                            put("updatedAtEpochMs", wd.updatedAtEpochMs)
                        },
                    )
                }
                put("workdayDays", wdArr)
            }
        }
        return root.toString(2)
    }

    fun decode(jsonText: String): ParsedBaselineBackup {
        val root = try {
            JSONObject(jsonText)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON file: ${e.message}", e)
        }

        val appName = root.optString("app", "")
        require(appName == APP_NAME) {
            "Not a Baseline backup file (expected app=\"$APP_NAME\")."
        }

        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion >= 1) {
            "Unsupported Baseline backup schemaVersion: $schemaVersion."
        }

        val exportedAtMs = root.optLong("exportedAt", 0L).let { ms ->
            if (ms > 0L) {
                ms
            } else {
                val utc = root.optString("exportedAtUtc", "").trim()
                if (utc.isNotEmpty()) {
                    runCatching { Instant.parse(utc).toEpochMilli() }.getOrDefault(System.currentTimeMillis())
                } else {
                    System.currentTimeMillis()
                }
            }
        }

        val settingsObj = root.optJSONObject("settings")
        val spObj = settingsObj?.optJSONObject("sourcePriorities")
        val parsedPriorities: Map<MetricSourceCategory, String>? = spObj?.let { obj ->
            buildMap {
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val category = runCatching { MetricSourceCategory.valueOf(key) }.getOrNull() ?: continue
                    val pkg = obj.optString(key, "").trim()
                    if (pkg.isNotEmpty()) {
                        put(category, pkg)
                    }
                }
            }
        }
        val alcoholStartPresent = settingsObj?.has("alcoholTrackingStartDateIso") == true
        val alcoholStartIsExplicitAuto = alcoholStartPresent && (
            settingsObj!!.isNull("alcoholTrackingStartDateIso") ||
                settingsObj.optString("alcoholTrackingStartDateIso", "").trim().isEmpty()
            )
        val parsedAlcoholStart = if (alcoholStartPresent && !alcoholStartIsExplicitAuto) {
            settingsObj!!.optString("alcoholTrackingStartDateIso", "")
                .trim()
                .let { raw -> runCatching { LocalDate.parse(raw).toString() }.getOrNull() }
        } else {
            null
        }
        val hasAlcoholStartSetting = alcoholStartIsExplicitAuto || parsedAlcoholStart != null
        val workdayCalendarEnabled = if (settingsObj?.has("workdayCalendarEnabled") == true &&
            !settingsObj.isNull("workdayCalendarEnabled")
        ) {
            settingsObj.optBoolean("workdayCalendarEnabled")
        } else {
            null
        }
        val workdayCalendarIds = settingsObj?.optJSONArray("workdayCalendarIds")?.let { idArr ->
            buildSet {
                for (i in 0 until idArr.length()) {
                    val id = idArr.optString(i, "").trim()
                    if (id.isNotEmpty()) add(id)
                }
            }
        }
        val workdayMatchKeywords = if (settingsObj?.has("workdayMatchKeywords") == true &&
            !settingsObj.isNull("workdayMatchKeywords")
        ) {
            settingsObj.optString("workdayMatchKeywords", "")
        } else {
            null
        }
        val workdayExcludeKeywords = if (settingsObj?.has("workdayExcludeKeywords") == true &&
            !settingsObj.isNull("workdayExcludeKeywords")
        ) {
            settingsObj.optString("workdayExcludeKeywords", "")
        } else {
            null
        }
        val settings = ParsedBackupSettings(
            sleepTargetMinutes = settingsObj.optNullableInt("sleepTargetMinutes"),
            dayCutoffHour = settingsObj.optNullableInt("dayCutoffHour"),
            activeHourStepThreshold = settingsObj.optNullableInt("activeHourStepThreshold"),
            weightUnit = settingsObj?.optString("weightUnit", "")
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { WeightUnit.valueOf(raw) }.getOrNull() },
            backfillDays = settingsObj.optNullableInt("backfillDays"),
            sourcePriorities = parsedPriorities,
            alcoholTrackingStartDateIso = parsedAlcoholStart,
            hasAlcoholTrackingStartDate = hasAlcoholStartSetting,
            workdayCalendarEnabled = workdayCalendarEnabled,
            workdayCalendarIds = workdayCalendarIds,
            workdayMatchKeywords = workdayMatchKeywords,
            workdayExcludeKeywords = workdayExcludeKeywords,
        )

        val arr = root.optJSONArray("dailyMetrics")
            ?: throw IllegalArgumentException("Baseline backup is missing 'dailyMetrics'.")

        val days = ArrayList<DailyMetricSnapshot>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val dateIso = obj.optString("dateIso", "").trim()
            if (dateIso.isEmpty()) continue
            if (runCatching { LocalDate.parse(dateIso) }.isFailure) continue
            days.add(decodeSnapshot(obj, dateIso))
        }

        val workdayDays = root.optJSONArray("workdayDays")?.let { wdArr ->
            buildList {
                for (i in 0 until wdArr.length()) {
                    val obj = wdArr.optJSONObject(i) ?: continue
                    val dateIso = obj.optString("dateIso", "").trim()
                    if (dateIso.isEmpty()) continue
                    if (runCatching { LocalDate.parse(dateIso) }.isFailure) continue
                    if (!obj.has("isWorkday") || obj.isNull("isWorkday")) continue
                    val isWorkday = obj.optBoolean("isWorkday", false)
                    val source = obj.optString("source", WorkdaySource.MANUAL.name)
                        .let { raw -> runCatching { WorkdaySource.valueOf(raw) }.getOrDefault(WorkdaySource.MANUAL) }
                    val updatedAt = obj.optLong("updatedAtEpochMs", 0L)
                    add(
                        WorkdayDay(
                            dateIso = dateIso,
                            isWorkday = isWorkday,
                            source = source,
                            updatedAtEpochMs = updatedAt,
                        ),
                    )
                }
            }.sortedBy { it.dateIso }
        }.orEmpty()

        return ParsedBaselineBackup(
            schemaVersion = schemaVersion,
            exportedAtMs = exportedAtMs,
            days = days.sortedBy { it.dateIso },
            settings = settings,
            workdayDays = workdayDays,
        )
    }

    private fun encodeSnapshot(d: DailyMetricSnapshot): JSONObject = JSONObject().apply {
        put("dateIso", d.dateIso)
        putOptDouble("hrvRmssdMs", d.hrvRmssdMs)
        putOptDouble("restingHrBpm", d.restingHrBpm)
        putOptInt("sleepMinutes", d.sleepMinutes)
        putOptLong("sleepStartEpochMs", d.sleepStartEpochMs)
        putOptLong("sleepEndEpochMs", d.sleepEndEpochMs)
        putOptInt("sleepRemMinutes", d.sleepRemMinutes)
        putOptInt("sleepDeepMinutes", d.sleepDeepMinutes)
        putOptInt("sleepLightMinutes", d.sleepLightMinutes)
        putOptInt("sleepAwakeMinutes", d.sleepAwakeMinutes)
        putOptDouble("sleepEfficiencyPct", d.sleepEfficiencyPct)
        putOptLong("steps", d.steps)
        putOptInt("activeHours", d.activeHours)
        putOptInt("longestSedentaryMinutes", d.longestSedentaryMinutes)
        if (!d.hourlyStepsCsv.isNullOrBlank()) put("hourlyStepsCsv", d.hourlyStepsCsv)
        putOptInt("hourlyWorkoutMask", d.hourlyWorkoutMask)
        putOptDouble("activeCaloriesKcal", d.activeCaloriesKcal)
        putOptInt("workoutMinutes", d.workoutMinutes)
        putOptInt("workoutCount", d.workoutCount)
        putOptDouble("weightKg", d.weightKg)
        putOptDouble("bodyFatPct", d.bodyFatPct)
        putOptDouble("leanMassKg", d.leanMassKg)
        putOptDouble("bpSystolicAvg", d.bpSystolicAvg)
        putOptDouble("bpDiastolicAvg", d.bpDiastolicAvg)
        putOptInt("bpReadingCount", d.bpReadingCount)
        putOptDouble("bpAmSystolicAvg", d.bpAmSystolicAvg)
        putOptDouble("bpAmDiastolicAvg", d.bpAmDiastolicAvg)
        putOptDouble("bpPmSystolicAvg", d.bpPmSystolicAvg)
        putOptDouble("bpPmDiastolicAvg", d.bpPmDiastolicAvg)
        putOptDouble("alcoholDrinks", d.alcoholDrinks)
        putOptDouble("nutritionCaloriesKcal", d.nutritionCaloriesKcal)
        putOptDouble("nutritionProteinGrams", d.nutritionProteinGrams)
        putOptDouble("nutritionCarbsGrams", d.nutritionCarbsGrams)
        putOptDouble("nutritionFatGrams", d.nutritionFatGrams)
        putOptDouble("caffeineMg", d.caffeineMg)
        putOptDouble("spo2Pct", d.spo2Pct)
        putOptDouble("respiratoryRateBpm", d.respiratoryRateBpm)
        putOptDouble("recoveryScore", d.recoveryScore)
        putOptDouble("strainScore", d.strainScore)
        putOptDouble("ewmaWeightKg", d.ewmaWeightKg)
        put("syncedAtEpochMs", d.syncedAtEpochMs)
    }

    private fun decodeSnapshot(obj: JSONObject, dateIso: String): DailyMetricSnapshot = DailyMetricSnapshot(
        dateIso = dateIso,
        hrvRmssdMs = obj.optNullableDouble("hrvRmssdMs"),
        restingHrBpm = obj.optNullableDouble("restingHrBpm"),
        sleepMinutes = obj.optNullableInt("sleepMinutes"),
        sleepStartEpochMs = obj.optNullableLong("sleepStartEpochMs"),
        sleepEndEpochMs = obj.optNullableLong("sleepEndEpochMs"),
        sleepRemMinutes = obj.optNullableInt("sleepRemMinutes"),
        sleepDeepMinutes = obj.optNullableInt("sleepDeepMinutes"),
        sleepLightMinutes = obj.optNullableInt("sleepLightMinutes"),
        sleepAwakeMinutes = obj.optNullableInt("sleepAwakeMinutes"),
        sleepEfficiencyPct = obj.optNullableDouble("sleepEfficiencyPct"),
        steps = obj.optNullableLong("steps"),
        activeHours = obj.optNullableInt("activeHours"),
        longestSedentaryMinutes = obj.optNullableInt("longestSedentaryMinutes"),
        hourlyStepsCsv = obj.optNullableString("hourlyStepsCsv"),
        hourlyWorkoutMask = obj.optNullableInt("hourlyWorkoutMask"),
        activeCaloriesKcal = obj.optNullableDouble("activeCaloriesKcal"),
        workoutMinutes = obj.optNullableInt("workoutMinutes"),
        workoutCount = obj.optNullableInt("workoutCount"),
        weightKg = obj.optNullableDouble("weightKg"),
        bodyFatPct = obj.optNullableDouble("bodyFatPct"),
        leanMassKg = obj.optNullableDouble("leanMassKg"),
        bpSystolicAvg = obj.optNullableDouble("bpSystolicAvg"),
        bpDiastolicAvg = obj.optNullableDouble("bpDiastolicAvg"),
        bpReadingCount = obj.optNullableInt("bpReadingCount"),
        bpAmSystolicAvg = obj.optNullableDouble("bpAmSystolicAvg"),
        bpAmDiastolicAvg = obj.optNullableDouble("bpAmDiastolicAvg"),
        bpPmSystolicAvg = obj.optNullableDouble("bpPmSystolicAvg"),
        bpPmDiastolicAvg = obj.optNullableDouble("bpPmDiastolicAvg"),
        alcoholDrinks = obj.optNullableDouble("alcoholDrinks"),
        nutritionCaloriesKcal = obj.optNullableDouble("nutritionCaloriesKcal"),
        nutritionProteinGrams = obj.optNullableDouble("nutritionProteinGrams"),
        nutritionCarbsGrams = obj.optNullableDouble("nutritionCarbsGrams"),
        nutritionFatGrams = obj.optNullableDouble("nutritionFatGrams"),
        caffeineMg = obj.optNullableDouble("caffeineMg"),
        spo2Pct = obj.optNullableDouble("spo2Pct"),
        respiratoryRateBpm = obj.optNullableDouble("respiratoryRateBpm"),
        recoveryScore = obj.optNullableDouble("recoveryScore"),
        strainScore = obj.optNullableDouble("strainScore"),
        ewmaWeightKg = obj.optNullableDouble("ewmaWeightKg"),
        syncedAtEpochMs = obj.optLong("syncedAtEpochMs", 0L),
    )

    private fun JSONObject.putOptDouble(key: String, value: Double?) {
        if (value != null && value.isFinite()) put(key, value)
    }

    private fun JSONObject.putOptInt(key: String, value: Int?) {
        if (value != null) put(key, value)
    }

    private fun JSONObject.putOptLong(key: String, value: Long?) {
        if (value != null) put(key, value)
    }

    private fun JSONObject?.optNullableDouble(key: String): Double? {
        if (this == null || !has(key) || isNull(key)) return null
        val v = optDouble(key, Double.NaN)
        return if (v.isFinite()) v else null
    }

    private fun JSONObject?.optNullableInt(key: String): Int? {
        if (this == null || !has(key) || isNull(key)) return null
        return runCatching { getInt(key) }.getOrNull()
    }

    private fun JSONObject?.optNullableLong(key: String): Long? {
        if (this == null || !has(key) || isNull(key)) return null
        return runCatching { getLong(key) }.getOrNull()
    }

    private fun JSONObject?.optNullableString(key: String): String? {
        if (this == null || !has(key) || isNull(key)) return null
        return optString(key, "").takeIf { it.isNotBlank() }
    }
}
