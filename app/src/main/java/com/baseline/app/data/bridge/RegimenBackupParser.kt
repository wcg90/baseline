package com.baseline.app.data.bridge

import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import org.json.JSONObject
import java.time.LocalDate

data class ParsedRegimenBackup(
    val schemaVersion: Int,
    val exportedAtMs: Long,
    val habits: List<HabitInfo>,
    val habitLogs: List<HabitLogDay>,
)

/**
 * Lenient parser for Regimen auto-backup JSON.
 * Validates schemaVersion >= 2 and presence of `habits` and `habitLogs`.
 * Ignores unknown keys for forward compatibility.
 */
object RegimenBackupParser {

    fun parse(jsonText: String): ParsedRegimenBackup {
        val root = try {
            JSONObject(jsonText)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON file: ${e.message}", e)
        }

        require(root.optString("app", "") != "Valence") {
            "This looks like a Valence backup. Select your Regimen auto-backup JSON instead."
        }

        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion >= 2) {
            "Not a supported Regimen backup (expected schemaVersion >= 2, got $schemaVersion)."
        }

        val habitsArray = root.optJSONArray("habits")
            ?: throw IllegalArgumentException("Regimen backup is missing the 'habits' array.")
        val habitLogsArray = root.optJSONArray("habitLogs")
            ?: throw IllegalArgumentException("Regimen backup is missing the 'habitLogs' array.")

        val exportedAtMs = root.optLong("exportedAt", 0L)
        require(exportedAtMs > 0L) {
            "Regimen backup is missing a valid 'exportedAt' timestamp."
        }

        val validHabitIds = LinkedHashSet<Long>(habitsArray.length())
        val rawHabits = ArrayList<HabitInfo>(habitsArray.length())
        for (i in 0 until habitsArray.length()) {
            val obj = habitsArray.optJSONObject(i) ?: continue
            val id = obj.optLong("id", -1L)
            if (id <= 0L) continue
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val type = obj.optString("type", "YES_NO").trim().ifEmpty { "YES_NO" }
            val frequencyType = obj.optString("frequencyType", "DAILY").trim().ifEmpty { "DAILY" }
            val isArchived = obj.optBoolean("isArchived", false)

            validHabitIds.add(id)
            rawHabits.add(
                HabitInfo(
                    habitId = id,
                    name = name,
                    type = type,
                    frequencyType = frequencyType,
                    isArchived = isArchived,
                    earliestLoggedDateIso = null,
                    sourceExportedAtMs = exportedAtMs,
                ),
            )
        }

        // Deduplicate by (habitId, dateIso), keeping the latest entry in the array.
        val dedupedLogs = LinkedHashMap<Pair<Long, String>, HabitLogDay>(habitLogsArray.length())
        for (i in 0 until habitLogsArray.length()) {
            val obj = habitLogsArray.optJSONObject(i) ?: continue
            val habitId = obj.optLong("habitId", -1L)
            if (habitId !in validHabitIds) continue
            if (!obj.has("dateEpochDay") || obj.isNull("dateEpochDay")) continue
            val dateEpochDay = obj.optLong("dateEpochDay", Long.MIN_VALUE)
            if (dateEpochDay == Long.MIN_VALUE) continue
            val dateIso = runCatching { LocalDate.ofEpochDay(dateEpochDay).toString() }.getOrNull()
                ?: continue
            val completed = obj.optBoolean("completed", false)
            val value = obj.optDouble("value", 0.0).let { if (it.isFinite()) it else 0.0 }

            dedupedLogs[habitId to dateIso] = HabitLogDay(
                habitId = habitId,
                dateIso = dateIso,
                completed = completed,
                value = value,
            )
        }

        val habitLogs = dedupedLogs.values.sortedWith(compareBy({ it.dateIso }, { it.habitId }))
        val earliestByHabit = habitLogs
            .groupBy { it.habitId }
            .mapValues { (_, logs) -> logs.minOfOrNull { it.dateIso } }

        val habits = rawHabits.map { info ->
            info.copy(earliestLoggedDateIso = earliestByHabit[info.habitId])
        }

        return ParsedRegimenBackup(
            schemaVersion = schemaVersion,
            exportedAtMs = exportedAtMs,
            habits = habits,
            habitLogs = habitLogs,
        )
    }
}
