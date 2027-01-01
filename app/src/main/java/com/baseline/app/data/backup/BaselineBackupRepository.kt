package com.baseline.app.data.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.baseline.app.data.calendar.WorkdayRepository
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.repository.BaselineRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

sealed class BackupResult {
    data class Success(
        val daysCount: Int,
        val exportedAtMs: Long,
    ) : BackupResult()

    data class Error(
        val message: String,
        val permissionLost: Boolean = false,
    ) : BackupResult()
}

class BaselineBackupRepository(
    context: Context,
    private val baselineRepository: BaselineRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val workdayRepository: WorkdayRepository? = null,
) {
    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    private val mutex = Mutex()

    suspend fun configureAutoBackup(uri: Uri): BackupResult = mutex.withLock {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        val displayName = queryDisplayName(uri)
        val result = writeToUri(uri)
        if (result is BackupResult.Success) {
            preferencesRepository.setAutoBackupFile(uri.toString(), displayName)
            preferencesRepository.markAutoBackupExported(result.exportedAtMs)
        }
        result
    }

    suspend fun writeAutoBackupIfLinked(): BackupResult? = mutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val uriString = prefs.autoBackupUri ?: return@withLock null
        if (prefs.autoBackupPermissionLost) return@withLock null
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withLock null
        val result = writeToUri(uri)
        when (result) {
            is BackupResult.Success -> preferencesRepository.markAutoBackupExported(result.exportedAtMs)
            is BackupResult.Error -> if (result.permissionLost) {
                preferencesRepository.setAutoBackupPermissionLost(true)
            }
        }
        result
    }

    suspend fun writeAutoBackupNow(): BackupResult = mutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val uriString = prefs.autoBackupUri
            ?: return@withLock BackupResult.Error("Auto-backup file is not configured.")
        val uri = runCatching { Uri.parse(uriString) }.getOrNull()
            ?: return@withLock BackupResult.Error("Invalid auto-backup file URI.")
        val result = writeToUri(uri)
        when (result) {
            is BackupResult.Success -> preferencesRepository.markAutoBackupExported(result.exportedAtMs)
            is BackupResult.Error -> if (result.permissionLost) {
                preferencesRepository.setAutoBackupPermissionLost(true)
            }
        }
        result
    }

    suspend fun restoreFromUri(uri: Uri): BackupResult = mutex.withLock {
        val jsonText = try {
            withContext(Dispatchers.IO) {
                val stream = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("File stream returned null.")
                stream.use { input ->
                    BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
                }
            }
        } catch (_: SecurityException) {
            return@withLock BackupResult.Error(
                message = "Read permission denied for backup file.",
                permissionLost = true,
            )
        } catch (e: Throwable) {
            return@withLock BackupResult.Error(
                message = "Unable to read backup file: ${e.message ?: "unknown error"}",
            )
        }

        return@withLock try {
            val parsed = BaselineBackupCodec.decode(jsonText)
            parsed.settings.sleepTargetMinutes?.let { preferencesRepository.setSleepTargetMinutes(it) }
            parsed.settings.dayCutoffHour?.let { preferencesRepository.setDayCutoffHour(it) }
            parsed.settings.activeHourStepThreshold?.let { preferencesRepository.setActiveHourStepThreshold(it) }
            parsed.settings.weightUnit?.let { preferencesRepository.setWeightUnit(it) }
            parsed.settings.backfillDays?.let { preferencesRepository.setBackfillDays(it) }
            parsed.settings.sourcePriorities?.let { preferencesRepository.replaceSourcePriorities(it) }
            if (parsed.settings.hasAlcoholTrackingStartDate) {
                preferencesRepository.setAlcoholTrackingStartDate(parsed.settings.alcoholTrackingStartDateIso)
            }
            parsed.settings.workdayCalendarEnabled?.let { preferencesRepository.setWorkdayCalendarEnabled(it) }
            parsed.settings.workdayCalendarIds?.let { preferencesRepository.setWorkdayCalendarIds(it) }
            parsed.settings.workdayMatchKeywords?.let { preferencesRepository.setWorkdayMatchKeywords(it) }
            parsed.settings.workdayExcludeKeywords?.let { preferencesRepository.setWorkdayExcludeKeywords(it) }
            workdayRepository?.restoreFromBackup(parsed.workdayDays)
            baselineRepository.restoreSnapshots(parsed.days)
            BackupResult.Success(parsed.days.size, parsed.exportedAtMs)
        } catch (e: IllegalArgumentException) {
            BackupResult.Error(e.message ?: "Invalid Baseline backup file.")
        } catch (e: Throwable) {
            BackupResult.Error("Restore failed: ${e.message ?: "unknown error"}")
        }
    }

    suspend fun disconnectAutoBackup() = mutex.withLock {
        val prefs = preferencesRepository.preferencesFlow.first()
        val uriString = prefs.autoBackupUri
        if (!uriString.isNullOrBlank()) {
            runCatching {
                contentResolver.releasePersistableUriPermission(
                    Uri.parse(uriString),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
        preferencesRepository.clearAutoBackup()
    }

    private suspend fun writeToUri(uri: Uri): BackupResult {
        return try {
            val prefs = preferencesRepository.preferencesFlow.first()
            val days = baselineRepository.getAllDays()
            val workdayDays = workdayRepository?.getAllWorkdays().orEmpty()
            val nowMs = System.currentTimeMillis()
            val json = BaselineBackupCodec.encode(days, prefs, nowMs, workdayDays = workdayDays)
            withContext(Dispatchers.IO) {
                val stream = contentResolver.openOutputStream(uri, "wt")
                    ?: throw IllegalStateException("Output stream returned null.")
                stream.use { output ->
                    OutputStreamWriter(output, Charsets.UTF_8).use { writer ->
                        writer.write(json)
                        writer.flush()
                    }
                }
            }
            BackupResult.Success(days.size, nowMs)
        } catch (_: SecurityException) {
            BackupResult.Error(
                message = "Write permission lost. Tap Re-link Backup.",
                permissionLost = true,
            )
        } catch (e: Throwable) {
            BackupResult.Error("Backup failed: ${e.message ?: "unknown error"}")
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
