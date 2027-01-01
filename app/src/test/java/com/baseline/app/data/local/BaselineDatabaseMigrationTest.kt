package com.baseline.app.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class BaselineDatabaseMigrationTest {

    private fun resolveSchemaFile(version: Int): File {
        val relative = "schemas/com.baseline.app.data.local.BaselineDatabase/$version.json"
        val direct = File(relative)
        if (direct.exists()) return direct
        return File("app/$relative")
    }

    @Test
    fun migration4To5_matchesExportedRoomSchema() {
        assertEquals(4, MIGRATION_4_5.startVersion)
        assertEquals(5, MIGRATION_4_5.endVersion)

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        MIGRATION_4_5.migrate(dbProxy)
        assertEquals(2, executedSql.size)

        val v4File = resolveSchemaFile(4)
        val v5File = resolveSchemaFile(5)
        assertTrue("Expected v4 schema file at ${v4File.path}", v4File.exists())
        assertTrue("Expected v5 schema file at ${v5File.path}", v5File.exists())

        val v4Db = JSONObject(v4File.readText()).getJSONObject("database")
        val v5Db = JSONObject(v5File.readText()).getJSONObject("database")
        assertEquals(4, v4Db.getInt("version"))
        assertEquals(5, v5Db.getInt("version"))

        val v4Tables = v4Db.getJSONArray("entities").let { arr ->
            (0 until arr.length()).associate {
                val obj = arr.getJSONObject(it)
                obj.getString("tableName") to obj.getString("createSql")
            }
        }
        val v5Tables = v5Db.getJSONArray("entities").let { arr ->
            (0 until arr.length()).associate {
                val obj = arr.getJSONObject(it)
                obj.getString("tableName") to obj
            }
        }

        // All v4 tables must remain unchanged in v5.
        for ((tableName, v4Sql) in v4Tables) {
            assertTrue("Missing v4 table $tableName in v5 schema", v5Tables.containsKey(tableName))
            assertEquals(v4Sql, v5Tables[tableName]!!.getString("createSql"))
        }

        // Verify morning_brief_insights table.
        val insightTable = v5Tables["morning_brief_insights"]
        assertTrue("Expected morning_brief_insights in v5 schema", insightTable != null)
        val expectedInsightSql = insightTable!!.getString("createSql")
            .replace("\${TABLE_NAME}", "morning_brief_insights")
        assertEquals(expectedInsightSql, executedSql[0])
        val insightFields = insightTable.getJSONArray("fields")
        assertEquals(
            setOf("dateIso", "headline", "notableTrend", "actionableTip", "model", "generatedAtEpochMs"),
            (0 until insightFields.length()).map { insightFields.getJSONObject(it).getString("columnName") }.toSet(),
        )
        assertEquals("dateIso", insightTable.getJSONObject("primaryKey").getJSONArray("columnNames").getString(0))

        // Verify ai_insight_cache table.
        val cacheTable = v5Tables["ai_insight_cache"]
        assertTrue("Expected ai_insight_cache in v5 schema", cacheTable != null)
        val expectedCacheSql = cacheTable!!.getString("createSql")
            .replace("\${TABLE_NAME}", "ai_insight_cache")
        assertEquals(expectedCacheSql, executedSql[1])
        val cacheFields = cacheTable.getJSONArray("fields")
        assertEquals(
            setOf("cacheKey", "kind", "payloadJson", "model", "generatedAtEpochMs"),
            (0 until cacheFields.length()).map { cacheFields.getJSONObject(it).getString("columnName") }.toSet(),
        )
        assertEquals("cacheKey", cacheTable.getJSONObject("primaryKey").getJSONArray("columnNames").getString(0))
    }

    @Test
    fun migration5To6_matchesExportedRoomSchema() {
        assertEquals(5, MIGRATION_5_6.startVersion)
        assertEquals(6, MIGRATION_5_6.endVersion)

        val executedSql = mutableListOf<String>()
        val dbProxy = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            if (method.name == "execSQL" && args != null && args.isNotEmpty()) {
                executedSql.add(args[0] as String)
            }
            null
        } as SupportSQLiteDatabase

        MIGRATION_5_6.migrate(dbProxy)
        assertEquals(1, executedSql.size)

        val v5File = resolveSchemaFile(5)
        val v6File = resolveSchemaFile(6)
        assertTrue("Expected v5 schema file at ${v5File.path}", v5File.exists())
        assertTrue("Expected v6 schema file at ${v6File.path}", v6File.exists())

        val v5Db = JSONObject(v5File.readText()).getJSONObject("database")
        val v6Db = JSONObject(v6File.readText()).getJSONObject("database")
        assertEquals(5, v5Db.getInt("version"))
        assertEquals(6, v6Db.getInt("version"))

        val v5Tables = v5Db.getJSONArray("entities").let { arr ->
            (0 until arr.length()).associate {
                val obj = arr.getJSONObject(it)
                obj.getString("tableName") to obj.getString("createSql")
            }
        }
        val v6Tables = v6Db.getJSONArray("entities").let { arr ->
            (0 until arr.length()).associate {
                val obj = arr.getJSONObject(it)
                obj.getString("tableName") to obj
            }
        }

        // All v5 tables must remain unchanged in v6.
        for ((tableName, v5Sql) in v5Tables) {
            assertTrue("Missing v5 table $tableName in v6 schema", v6Tables.containsKey(tableName))
            assertEquals(v5Sql, v6Tables[tableName]!!.getString("createSql"))
        }

        // Verify workday_daily table.
        val workdayTable = v6Tables["workday_daily"]
        assertTrue("Expected workday_daily in v6 schema", workdayTable != null)
        val expectedWorkdaySql = workdayTable!!.getString("createSql")
            .replace("\${TABLE_NAME}", "workday_daily")
        assertEquals(expectedWorkdaySql, executedSql[0])
        val workdayFields = workdayTable.getJSONArray("fields")
        assertEquals(
            setOf("dateIso", "isWorkday", "source", "updatedAtEpochMs"),
            (0 until workdayFields.length()).map { workdayFields.getJSONObject(it).getString("columnName") }.toSet(),
        )
        assertEquals("dateIso", workdayTable.getJSONObject("primaryKey").getJSONArray("columnNames").getString(0))
    }
}
