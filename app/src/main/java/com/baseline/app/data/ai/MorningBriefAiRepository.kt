package com.baseline.app.data.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.calendar.WorkdayRepository
import com.baseline.app.data.local.MorningBriefInsightDao
import com.baseline.app.data.local.MorningBriefInsightEntity
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.data.repository.BaselineRepository
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.MorningBriefInsight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId

/**
 * Coordinates the once-per-day Gemini Morning Brief insight:
 * Room cache lookup first (max 1 API call/day), API key + validated internet check,
 * compact summary build, REST call, and cache persistence.
 */
class MorningBriefAiRepository(
    context: Context,
    private val insightDao: MorningBriefInsightDao,
    private val apiKeyStore: GeminiApiKeyStore,
    private val baselineRepository: BaselineRepository,
    private val externalBridgeRepository: ExternalBridgeRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val restClient: GeminiRestClient = GeminiRestClient(),
    private val workdayRepository: WorkdayRepository? = null,
    private val isOnline: () -> Boolean = { hasValidatedInternet(context.applicationContext) },
) {
    private val generationMutex = Mutex()

    fun observeInsightForDate(dateIso: String): Flow<MorningBriefInsight?> =
        insightDao.observeByDate(dateIso).map { it?.toDomain() }

    suspend fun getOrGenerateInsight(
        dateIso: String,
        allDays: List<DailyMetricSnapshot>? = null,
        prefs: BaselinePreferences? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
        forceRefresh: Boolean = false,
    ): MorningBriefInsight? {
        if (!forceRefresh) {
            insightDao.getByDate(dateIso)?.toDomain()?.let { return it }
        }

        return generationMutex.withLock {
            val existingCached = insightDao.getByDate(dateIso)?.toDomain()
            if (!forceRefresh && existingCached != null) return@withLock existingCached

            val apiKey = apiKeyStore.readKey() ?: return@withLock existingCached
            if (!isOnline()) return@withLock existingCached

            val referenceDate = runCatching { LocalDate.parse(dateIso) }.getOrNull()
                ?: return@withLock existingCached
            val effectivePrefs = prefs ?: preferencesRepository.preferencesFlow.first()
            val effectiveDays = allDays ?: baselineRepository.getAllDays()
            if (effectiveDays.none { it.date == referenceDate }) return@withLock existingCached

            val valenceLinked = effectivePrefs.isLinked(ExternalSource.VALENCE)
            val regimenLinked = effectivePrefs.isLinked(ExternalSource.REGIMEN)
            val moods = if (valenceLinked) {
                runCatching { externalBridgeRepository.getAllMood() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val habits = if (regimenLinked) {
                runCatching { externalBridgeRepository.getAllHabitMeta() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val habitLogs = if (regimenLinked) {
                runCatching { externalBridgeRepository.getAllHabitDaily() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val workdaysByDate = workdayRepository?.let {
                runCatching { it.getWorkdayFlagsByDate() }.getOrDefault(emptyMap())
            }.orEmpty()

            val promptContext = MorningBriefPromptContext(
                referenceDate = referenceDate,
                allDays = effectiveDays,
                sleepTargetMinutes = effectivePrefs.sleepTargetMinutes,
                weightUnit = effectivePrefs.weightUnit,
                alcoholTrackingStartDateIso = effectivePrefs.alcoholTrackingStartDateIso,
                zoneId = zoneId,
                valenceLinked = valenceLinked,
                moods = moods,
                regimenLinked = regimenLinked,
                habits = habits,
                habitLogs = habitLogs,
                workdaysByDate = workdaysByDate,
            )
            val summaryJson = MorningBriefPromptBuilder.buildSummaryJson(promptContext)
            val userInput = MorningBriefPromptBuilder.buildUserInput(summaryJson)
            val selectedModel = effectivePrefs.geminiModel

            val generated = restClient.generateMorningInsight(
                apiKey = apiKey,
                systemInstruction = MorningBriefPromptBuilder.SYSTEM_INSTRUCTION,
                userInput = userInput,
                modelOverride = selectedModel.modelId,
                thinkingLevel = selectedModel.thinkingLevel,
            ) ?: return@withLock existingCached

            val entity = MorningBriefInsightEntity(
                dateIso = dateIso,
                headline = generated.headline,
                notableTrend = generated.notableTrend,
                actionableTip = generated.actionableTip,
                model = generated.model,
                generatedAtEpochMs = System.currentTimeMillis(),
            )
            insightDao.upsert(entity)
            entity.toDomain()
        }
    }

    companion object {
        private fun hasValidatedInternet(context: Context): Boolean = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(false)
    }
}
