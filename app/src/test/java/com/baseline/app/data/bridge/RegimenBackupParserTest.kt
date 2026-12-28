package com.baseline.app.data.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RegimenBackupParserTest {

    @Test
    fun parse_validV5WithEarliestDateArchivedAndUnknownFields() {
        val d1 = LocalDate.of(2026, 12, 10)
        val d2 = LocalDate.of(2026, 12, 15)
        val json = """
            {
              "schemaVersion": 5,
              "exportedAt": 1797800000000,
              "unknownRoot": true,
              "habits": [
                {
                  "id": 10,
                  "name": "Meditate",
                  "type": "YES_NO",
                  "frequencyType": "DAILY",
                  "isArchived": false,
                  "extraHabitKey": "x"
                },
                {
                  "id": 20,
                  "name": "Old Habit",
                  "type": "NUMERIC",
                  "frequencyType": "DAILY",
                  "isArchived": true
                },
                {
                  "id": 30,
                  "name": "Never Logged",
                  "type": "YES_NO",
                  "frequencyType": "DAILY",
                  "isArchived": false
                }
              ],
              "habitLogs": [
                {
                  "id": 1,
                  "habitId": 10,
                  "dateEpochDay": ${d2.toEpochDay()},
                  "value": 1.0,
                  "completed": true,
                  "unknownLogKey": 99
                },
                {
                  "id": 2,
                  "habitId": 10,
                  "dateEpochDay": ${d1.toEpochDay()},
                  "value": 0.0,
                  "completed": false
                }
              ]
            }
        """.trimIndent()

        val result = RegimenBackupParser.parse(json)
        assertEquals(5, result.schemaVersion)
        assertEquals(1797800000000L, result.exportedAtMs)
        assertEquals(3, result.habits.size)
        assertEquals(2, result.habitLogs.size)

        val byId = result.habits.associateBy { it.habitId }
        assertEquals("2026-12-10", byId[10L]?.earliestLoggedDateIso)
        assertTrue(byId[20L]?.isArchived == true)
        assertNull(byId[30L]?.earliestLoggedDateIso)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsSchemaVersionUnder2() {
        val json = """
            {
              "schemaVersion": 1,
              "exportedAt": 1797800000000,
              "habits": [],
              "habitLogs": []
            }
        """.trimIndent()
        RegimenBackupParser.parse(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsValenceBackupFile() {
        val valenceJson = """
            {
              "app": "Valence",
              "exported_at_utc": "2026-12-20T15:00:00Z",
              "check_ins": []
            }
        """.trimIndent()
        RegimenBackupParser.parse(valenceJson)
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsMissingExportedAt() {
        RegimenBackupParser.parse("""{"schemaVersion":5,"habits":[],"habitLogs":[]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun parse_rejectsNonPositiveExportedAt() {
        RegimenBackupParser.parse("""{"schemaVersion":5,"exportedAt":0,"habits":[],"habitLogs":[]}""")
    }
}
