package com.baseline.app.data.bridge

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class ValenceBackupParserTest {

    @Test
    fun parse_rollsUpMultipleCheckInsSameDayAndIgnoresUnknownKeys() {
        val json = """
            {
              "schema_version": 2,
              "app": "Valence",
              "exported_at_utc": "2026-12-20T15:00:00Z",
              "future_root_field": "ignored",
              "check_ins": [
                {
                  "id": "1",
                  "timestamp_utc": "2026-12-18T14:00:00Z",
                  "logical_date": "2026-12-18",
                  "pleasantness_score": 2,
                  "energy_score": 3,
                  "quadrant": "LOW_UNPLEASANT",
                  "extra_nested": 42
                },
                {
                  "id": "2",
                  "timestamp_utc": "2026-12-18T22:00:00Z",
                  "logical_date": "2026-12-18",
                  "pleasantness_score": 5,
                  "energy_score": 4,
                  "quadrant": "HIGH_PLEASANT"
                },
                {
                  "id": "3",
                  "timestamp_utc": "2026-12-19T12:00:00Z",
                  "logical_date": "2026-12-19",
                  "pleasantness_score": 1,
                  "energy_score": 2,
                  "quadrant": "LOW_UNPLEASANT"
                }
              ]
            }
        """.trimIndent()

        val result = ValenceBackupParser.parse(json)
        assertEquals(Instant.parse("2026-12-20T15:00:00Z").toEpochMilli(), result.exportedAtMs)
        assertEquals(3, result.totalCheckIns)
        assertEquals(2, result.dailyMoods.size)

        val dec18 = result.dailyMoods[0]
        assertEquals("2026-12-18", dec18.dateIso)
        assertEquals(3.5, dec18.avgPleasantness, 0.001)
        assertEquals(3.5, dec18.avgEnergy, 0.001)
        assertEquals(2, dec18.checkInCount)
        assertEquals(1, dec18.lowPleasantnessCount)
        // Tie-break by most recent check-in timestamp (22:00 -> HIGH_PLEASANT)
        assertEquals("HIGH_PLEASANT", dec18.dominantQuadrant)

        val dec19 = result.dailyMoods[1]
        assertEquals("2026-12-19", dec19.dateIso)
        assertEquals(1, dec19.lowPleasantnessCount)
        assertEquals("LOW_UNPLEASANT", dec19.dominantQuadrant)
    }

    @Test
    fun parse_dominantQuadrantFavorsFrequencyOverRecency() {
        val json = """
            {
              "app": "Valence",
              "exported_at_utc": "2026-12-20T15:00:00Z",
              "check_ins": [
                {"logical_date":"2026-12-18","timestamp_utc":"2026-12-18T08:00:00Z","pleasantness_score":5,"energy_score":4,"quadrant":"HIGH_PLEASANT"},
                {"logical_date":"2026-12-18","timestamp_utc":"2026-12-18T12:00:00Z","pleasantness_score":6,"energy_score":5,"quadrant":"HIGH_PLEASANT"},
                {"logical_date":"2026-12-18","timestamp_utc":"2026-12-18T22:00:00Z","pleasantness_score":2,"energy_score":2,"quadrant":"LOW_UNPLEASANT"}
              ]
            }
        """.trimIndent()
        val result = ValenceBackupParser.parse(json)
        assertEquals("HIGH_PLEASANT", result.dailyMoods.single().dominantQuadrant)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsWrongAppJson() {
        val regimenJson = """
            {
              "schemaVersion": 5,
              "exportedAt": 1797800000000,
              "habits": [],
              "habitLogs": []
            }
        """.trimIndent()
        ValenceBackupParser.parse(regimenJson)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsMissingCheckInsArray() {
        ValenceBackupParser.parse("""{"app":"Valence","exported_at_utc":"2026-12-20T15:00:00Z"}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsMissingExportedAtUtc() {
        ValenceBackupParser.parse("""{"app":"Valence","check_ins":[]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsInvalidExportedAtUtc() {
        ValenceBackupParser.parse("""{"app":"Valence","exported_at_utc":"not-a-timestamp","check_ins":[]}""")
    }
}
