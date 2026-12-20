package com.baseline.app.data.bridge

import com.baseline.app.domain.model.MoodDaySnapshot
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

data class ParsedValenceBackup(
    val exportedAtMs: Long,
    val dailyMoods: List<MoodDaySnapshot>,
    val totalCheckIns: Int,
)

/**
 * Lenient parser for Valence backup JSON (`valence_backup.json`).
 * Ignores unknown keys for forward compatibility.
 */
object ValenceBackupParser {

    private data class RawCheckIn(
        val logicalDate: String,
        val pleasantnessScore: Int,
        val energyScore: Int,
        val quadrant: String,
        val sortTimestampMs: Long,
        val orderIndex: Int,
    )

    fun parse(jsonText: String): ParsedValenceBackup {
        val root = try {
            JSONObject(jsonText)
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON file: ${e.message}", e)
        }

        val appName = root.optString("app", "")
        require(appName == "Valence") {
            "Not a Valence backup file (expected app=\"Valence\")."
        }

        val checkInsArray = root.optJSONArray("check_ins")
            ?: throw IllegalArgumentException("Valence backup is missing the 'check_ins' array.")

        val exportedAtStr = root.optString("exported_at_utc", "").trim()
        val exportedAtMs = if (exportedAtStr.isNotEmpty()) {
            try {
                Instant.parse(exportedAtStr).toEpochMilli()
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid 'exported_at_utc' timestamp: $exportedAtStr", e)
            }
        } else {
            throw IllegalArgumentException("Valence backup is missing 'exported_at_utc'.")
        }

        val parsed = ArrayList<RawCheckIn>(checkInsArray.length())
        for (i in 0 until checkInsArray.length()) {
            val obj = checkInsArray.optJSONObject(i) ?: continue
            val logicalDateRaw = obj.optString("logical_date", "").trim()
            if (logicalDateRaw.isEmpty()) continue
            val validDate = runCatching { LocalDate.parse(logicalDateRaw).toString() }.getOrNull()
                ?: continue

            if (!obj.has("pleasantness_score") || obj.isNull("pleasantness_score")) continue
            if (!obj.has("energy_score") || obj.isNull("energy_score")) continue
            val pleasantness = obj.optInt("pleasantness_score", -1)
            val energy = obj.optInt("energy_score", -1)
            if (pleasantness !in 1..6 || energy !in 1..6) continue

            val quadrant = obj.optString("quadrant", "").trim()
            if (quadrant.isEmpty()) continue

            val tsStr = obj.optString("timestamp_utc", "").trim()
            val tsMs = if (tsStr.isNotEmpty()) {
                runCatching { Instant.parse(tsStr).toEpochMilli() }.getOrDefault(i.toLong())
            } else {
                i.toLong()
            }

            parsed.add(
                RawCheckIn(
                    logicalDate = validDate,
                    pleasantnessScore = pleasantness,
                    energyScore = energy,
                    quadrant = quadrant,
                    sortTimestampMs = tsMs,
                    orderIndex = i,
                ),
            )
        }

        val rollups = parsed
            .groupBy { it.logicalDate }
            .entries
            .sortedBy { it.key }
            .map { (dateIso, entries) ->
                val avgPleasantness = entries.map { it.pleasantnessScore.toDouble() }.average()
                val avgEnergy = entries.map { it.energyScore.toDouble() }.average()
                val lowPleasantnessCount = entries.count { it.pleasantnessScore <= 2 }
                val dominantQuadrant = resolveDominantQuadrant(entries)
                MoodDaySnapshot(
                    dateIso = dateIso,
                    avgPleasantness = avgPleasantness,
                    avgEnergy = avgEnergy,
                    checkInCount = entries.size,
                    dominantQuadrant = dominantQuadrant,
                    lowPleasantnessCount = lowPleasantnessCount,
                )
            }

        return ParsedValenceBackup(
            exportedAtMs = exportedAtMs,
            dailyMoods = rollups,
            totalCheckIns = parsed.size,
        )
    }

    private fun resolveDominantQuadrant(entries: List<RawCheckIn>): String {
        val grouped = entries.groupBy { it.quadrant }
        return grouped.entries
            .maxWith(
                compareBy<Map.Entry<String, List<RawCheckIn>>> { it.value.size }
                    .thenBy { entry -> entry.value.maxOf { it.sortTimestampMs } }
                    .thenBy { entry -> entry.value.maxOf { it.orderIndex } },
            )
            .key
    }
}
