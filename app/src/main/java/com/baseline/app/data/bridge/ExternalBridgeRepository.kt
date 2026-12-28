package com.baseline.app.data.bridge

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.baseline.app.data.local.BaselineDatabase
import com.baseline.app.data.local.ExternalHabitDailyEntity
import com.baseline.app.data.local.ExternalHabitMetaEntity
import com.baseline.app.data.local.ExternalMoodEntity
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.domain.model.HabitInfo
import com.baseline.app.domain.model.HabitLogDay
import com.baseline.app.domain.model.MoodDaySnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.FileNotFoundException
import java.io.InputStreamReader

sealed class BridgeImportResult {
    data class Success(
        val count: Int,
        val exportedAtMs: Long,
        val skippedUnchanged: Boolean = false,
    ) : BridgeImportResult()

    data class Error(
        val message: String,
        val permissionLost: Boolean = false,
    ) : BridgeImportResult()
}

class ExternalBridgeRepository(
    context: Context,
    database: BaselineDatabase,
    private val preferencesRepository: BaselinePreferencesRepository,
) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    private val dao = database.externalBridgeDao()
    private val importMutex = Mutex()

    val moodFlow: Flow<List<MoodDaySnapshot>> = dao.observeAllMood().map { list ->
        list.map { it.toSnapshot() }
    }

    val moodExportedAtMsFlow: Flow<Long?> = dao.observeAllMood().map { list ->
        list.maxOfOrNull { it.sourceExportedAtMs }
    }

    val habitMetaFlow: Flow<List<HabitInfo>> = dao.observeAllHabitMeta().map { list ->
        list.map { it.toInfo() }
    }

    val habitDailyFlow: Flow<List<HabitLogDay>> = dao.observeAllHabitDaily().map { list ->
        list.map { it.toLogDay() }
    }

    suspend fun getAllMood(): List<MoodDaySnapshot> = withContext(Dispatchers.IO) {
        moodFlow.first()
    }

    suspend fun getAllHabitMeta(): List<HabitInfo> = withContext(Dispatchers.IO) {
        habitMetaFlow.first()
    }

    suspend fun getAllHabitDaily(): List<HabitLogDay> = withContext(Dispatchers.IO) {
        habitDailyFlow.first()
    }

    suspend fun setHabitHidden(habitId: Long, hidden: Boolean) = withContext(Dispatchers.IO) {
        dao.setHabitHidden(habitId, hidden)
    }

    /**
     * Validates the picked document BEFORE persisting the URI to DataStore.
     * If parsing fails, returns [BridgeImportResult.Error] and leaves preferences untouched.
     */
    suspend fun linkAndImport(source: ExternalSource, uri: Uri): BridgeImportResult = importMutex.withLock {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }

        val jsonText = try {
            readText(uri)
        } catch (e: SecurityException) {
            return@withLock BridgeImportResult.Error(
                message = "Read permission denied for ${source.label} file.",
                permissionLost = true,
            )
        } catch (e: Throwable) {
            return@withLock BridgeImportResult.Error(
                message = "Unable to read file: ${e.message ?: "unknown error"}",
            )
        }

        val displayName = queryDisplayName(uri)
        return@withLock try {
            when (source) {
                ExternalSource.VALENCE -> {
                    val parsed = ValenceBackupParser.parse(jsonText)
                    withContext(Dispatchers.IO) {
                        dao.replaceMood(
                            parsed.dailyMoods.map { ExternalMoodEntity.from(it, parsed.exportedAtMs) },
                        )
                    }
                    preferencesRepository.linkExternalSource(source, uri.toString(), displayName)
                    preferencesRepository.markExternalImported(source, parsed.exportedAtMs)
                    BridgeImportResult.Success(parsed.dailyMoods.size, parsed.exportedAtMs)
                }

                ExternalSource.REGIMEN -> {
                    val parsed = RegimenBackupParser.parse(jsonText)
                    withContext(Dispatchers.IO) {
                        val hiddenIds = dao.getHiddenHabitIds().toSet()
                        val metaEntities = parsed.habits.map { info ->
                            ExternalHabitMetaEntity.from(
                                info = info,
                                exportedAtMs = parsed.exportedAtMs,
                                hidden = info.habitId in hiddenIds,
                            )
                        }
                        val dailyEntities = parsed.habitLogs.map { ExternalHabitDailyEntity.from(it) }
                        dao.replaceHabits(metaEntities, dailyEntities)
                    }
                    preferencesRepository.linkExternalSource(source, uri.toString(), displayName)
                    preferencesRepository.markExternalImported(source, parsed.exportedAtMs)
                    BridgeImportResult.Success(parsed.habits.size, parsed.exportedAtMs)
                }
            }
        } catch (e: IllegalArgumentException) {
            BridgeImportResult.Error(e.message ?: "Invalid ${source.label} backup file.")
        } catch (e: Throwable) {
            BridgeImportResult.Error("Import failed: ${e.message ?: "unknown error"}")
        }
    }

    suspend fun refreshIfChanged(force: Boolean = false) {
        for (source in ExternalSource.entries) {
            runCatching { refreshSource(source, force = force) }
        }
    }

    suspend fun refreshSource(source: ExternalSource, force: Boolean = true): BridgeImportResult = importMutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val uriString = prefs.uriFor(source)
            ?: return@withLock BridgeImportResult.Error("${source.label} is not linked.")
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withLock BridgeImportResult.Error("Invalid ${source.label} file URI.")
        val lastImportedMs = prefs.lastImportedFor(source)

        val jsonText = try {
            readText(uri)
        } catch (_: SecurityException) {
            preferencesRepository.setExternalPermissionLost(source, true)
            return@withLock BridgeImportResult.Error(
                message = "File access lost. Tap Re-link file for ${source.label}.",
                permissionLost = true,
            )
        } catch (_: FileNotFoundException) {
            preferencesRepository.setExternalPermissionLost(source, true)
            return@withLock BridgeImportResult.Error(
                message = "File unavailable or moved. Tap Re-link file for ${source.label}.",
                permissionLost = true,
            )
        } catch (_: IllegalStateException) {
            preferencesRepository.setExternalPermissionLost(source, true)
            return@withLock BridgeImportResult.Error(
                message = "File unavailable or moved. Tap Re-link file for ${source.label}.",
                permissionLost = true,
            )
        } catch (e: Throwable) {
            return@withLock BridgeImportResult.Error(
                message = "Could not read ${source.label} file: ${e.message ?: "unavailable"}",
            )
        }

        return@withLock try {
            when (source) {
                ExternalSource.VALENCE -> {
                    val parsed = ValenceBackupParser.parse(jsonText)
                    if (!force && lastImportedMs == parsed.exportedAtMs) {
                        preferencesRepository.setExternalPermissionLost(source, false)
                        return@withLock BridgeImportResult.Success(
                            count = parsed.dailyMoods.size,
                            exportedAtMs = parsed.exportedAtMs,
                            skippedUnchanged = true,
                        )
                    }
                    withContext(Dispatchers.IO) {
                        dao.replaceMood(
                            parsed.dailyMoods.map { ExternalMoodEntity.from(it, parsed.exportedAtMs) },
                        )
                    }
                    preferencesRepository.markExternalImported(source, parsed.exportedAtMs)
                    BridgeImportResult.Success(parsed.dailyMoods.size, parsed.exportedAtMs)
                }

                ExternalSource.REGIMEN -> {
                    val parsed = RegimenBackupParser.parse(jsonText)
                    if (!force && lastImportedMs == parsed.exportedAtMs) {
                        preferencesRepository.setExternalPermissionLost(source, false)
                        return@withLock BridgeImportResult.Success(
                            count = parsed.habits.size,
                            exportedAtMs = parsed.exportedAtMs,
                            skippedUnchanged = true,
                        )
                    }
                    withContext(Dispatchers.IO) {
                        val hiddenIds = dao.getHiddenHabitIds().toSet()
                        val metaEntities = parsed.habits.map { info ->
                            ExternalHabitMetaEntity.from(
                                info = info,
                                exportedAtMs = parsed.exportedAtMs,
                                hidden = info.habitId in hiddenIds,
                            )
                        }
                        val dailyEntities = parsed.habitLogs.map { ExternalHabitDailyEntity.from(it) }
                        dao.replaceHabits(metaEntities, dailyEntities)
                    }
                    preferencesRepository.markExternalImported(source, parsed.exportedAtMs)
                    BridgeImportResult.Success(parsed.habits.size, parsed.exportedAtMs)
                }
            }
        } catch (e: IllegalArgumentException) {
            BridgeImportResult.Error(e.message ?: "Invalid ${source.label} backup schema.")
        } catch (e: Throwable) {
            BridgeImportResult.Error("Refresh failed: ${e.message ?: "unknown error"}")
        }
    }

    suspend fun disconnect(source: ExternalSource) = importMutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val uriString = prefs.uriFor(source)
        if (!uriString.isNullOrBlank()) {
            runCatching {
                contentResolver.releasePersistableUriPermission(
                    Uri.parse(uriString),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        withContext(Dispatchers.IO) {
            when (source) {
                ExternalSource.VALENCE -> dao.clearMood()
                ExternalSource.REGIMEN -> dao.clearHabits()
            }
        }
        preferencesRepository.clearExternalSource(source)
    }

    private suspend fun readText(uri: Uri): String = withContext(Dispatchers.IO) {
        val stream = contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("File stream returned null.")
        stream.use { input ->
            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
        }
    }

    private suspend fun queryDisplayName(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else {
                        null
                    }
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }
}
