package com.baseline.app.data.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.baseline.app.data.bridge.ExternalBridgeRepository
import com.baseline.app.data.calendar.WorkdayRepository
import com.baseline.app.data.local.AiInsightCacheDao
import com.baseline.app.data.local.AiInsightCacheEntity
import com.baseline.app.data.preferences.BaselinePreferences
import com.baseline.app.data.preferences.BaselinePreferencesRepository
import com.baseline.app.data.preferences.ExternalSource
import com.baseline.app.domain.model.DailyMetricSnapshot
import com.baseline.app.domain.model.ImpactsPlaybookInsight
import com.baseline.app.domain.model.TrendsPeriodInsight
import com.baseline.app.domain.model.WeeklyRecapInsight
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

sealed class AiGenerationResult<out T> {
    data class Success<T>(val data: T) : AiGenerationResult<T>()
    data class Error(val message: String) : AiGenerationResult<Nothing>()
}

/**
 * Caches and generates optional Gemini insights for Impacts Playbook, Trends Period Summary,
 * and Sunday Weekly Recap using the shared `ai_insight_cache` Room table.
 */
class AiInsightsRepository(
    context: Context,
    private val cacheDao: AiInsightCacheDao,
    private val apiKeyStore: GeminiApiKeyStore,
    private val externalBridgeRepository: ExternalBridgeRepository,
    private val preferencesRepository: BaselinePreferencesRepository,
    private val restClient: GeminiRestClient = GeminiRestClient(),
    private val workdayRepository: WorkdayRepository? = null,
    private val isOnline: () -> Boolean = { hasValidatedInternet(context.applicationContext) },
) {
    private val weeklyMutex = Mutex()

    fun observeImpactsPlaybook(cacheKey: String): Flow<ImpactsPlaybookInsight?> =
        cacheDao.observeByKey(cacheKey).map { entity ->
            entity?.let { decodeImpactsPlaybook(it) }
        }

    fun observeTrendsSummary(cacheKey: String): Flow<TrendsPeriodInsight?> =
        cacheDao.observeByKey(cacheKey).map { entity ->
            entity?.let { decodeTrendsSummary(it) }
        }

    suspend fun generateImpactsPlaybook(
        cacheKey: String,
        summaryJson: JSONObject,
        forceRefresh: Boolean = false,
    ): AiGenerationResult<ImpactsPlaybookInsight> {
        if (!forceRefresh) {
            cacheDao.getByKey(cacheKey)?.let(::decodeImpactsPlaybook)?.let {
                return AiGenerationResult.Success(it)
            }
        }
        val apiKey = apiKeyStore.readKey()
            ?: return AiGenerationResult.Error("Add a Gemini API key in Settings first.")
        if (!isOnline()) {
            return AiGenerationResult.Error("No internet connection. Try again when online.")
        }

        val selectedModel = preferencesRepository.preferencesFlow.first().geminiModel
        val responseJson = restClient.generateStructuredJson(
            apiKey = apiKey,
            systemInstruction = AiInsightsPromptBuilder.IMPACTS_SYSTEM_INSTRUCTION,
            userInput = "Synthesize my Baseline impacts playbook from this JSON:\n$summaryJson",
            schema = AiInsightsPromptBuilder.impactsResponseSchema(),
            modelOverride = selectedModel.modelId,
            thinkingLevel = selectedModel.thinkingLevel,
        ) ?: return AiGenerationResult.Error("Could not generate summary right now.")

        val nowMs = System.currentTimeMillis()
        val parsed = AiInsightsPromptBuilder.parseImpactsPlaybook(
            json = responseJson,
            model = selectedModel.modelId,
            generatedAtEpochMs = nowMs,
        ) ?: return AiGenerationResult.Error("Received an incomplete response.")

        cacheDao.upsert(
            AiInsightCacheEntity(
                cacheKey = cacheKey,
                kind = KIND_IMPACTS,
                payloadJson = responseJson.toString(),
                model = selectedModel.modelId,
                generatedAtEpochMs = nowMs,
            ),
        )
        return AiGenerationResult.Success(parsed)
    }

    suspend fun generateTrendsSummary(
        cacheKey: String,
        summaryJson: JSONObject,
        forceRefresh: Boolean = false,
    ): AiGenerationResult<TrendsPeriodInsight> {
        if (!forceRefresh) {
            cacheDao.getByKey(cacheKey)?.let(::decodeTrendsSummary)?.let {
                return AiGenerationResult.Success(it)
            }
        }
        val apiKey = apiKeyStore.readKey()
            ?: return AiGenerationResult.Error("Add a Gemini API key in Settings first.")
        if (!isOnline()) {
            return AiGenerationResult.Error("No internet connection. Try again when online.")
        }

        val selectedModel = preferencesRepository.preferencesFlow.first().geminiModel
        val responseJson = restClient.generateStructuredJson(
            apiKey = apiKey,
            systemInstruction = AiInsightsPromptBuilder.TRENDS_SYSTEM_INSTRUCTION,
            userInput = "Summarize this Baseline trend window (first half vs second half):\n$summaryJson",
            schema = AiInsightsPromptBuilder.trendsResponseSchema(),
            modelOverride = selectedModel.modelId,
            thinkingLevel = selectedModel.thinkingLevel,
        ) ?: return AiGenerationResult.Error("Could not generate period summary right now.")

        val nowMs = System.currentTimeMillis()
        val parsed = AiInsightsPromptBuilder.parseTrendsSummary(
            json = responseJson,
            model = selectedModel.modelId,
            generatedAtEpochMs = nowMs,
        ) ?: return AiGenerationResult.Error("Received an incomplete response.")

        cacheDao.upsert(
            AiInsightCacheEntity(
                cacheKey = cacheKey,
                kind = KIND_TRENDS,
                payloadJson = responseJson.toString(),
                model = selectedModel.modelId,
                generatedAtEpochMs = nowMs,
            ),
        )
        return AiGenerationResult.Success(parsed)
    }

    suspend fun getOrGenerateWeeklyRecap(
        weekKey: String,
        referenceDate: LocalDate,
        allDays: List<DailyMetricSnapshot>,
        prefs: BaselinePreferences,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): WeeklyRecapInsight? {
        val cacheKey = "weekly:$weekKey"
        cacheDao.getByKey(cacheKey)?.let { decodeWeeklyRecap(weekKey, it) }?.let { return it }

        return weeklyMutex.withLock {
            cacheDao.getByKey(cacheKey)?.let { decodeWeeklyRecap(weekKey, it) }?.let { return@withLock it }
            val apiKey = apiKeyStore.readKey() ?: return@withLock null
            if (!isOnline()) return@withLock null

            val valenceLinked = prefs.isLinked(ExternalSource.VALENCE)
            val regimenLinked = prefs.isLinked(ExternalSource.REGIMEN)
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

            val summaryJson = AiInsightsPromptBuilder.buildWeeklyRecapJson(
                weekKey = weekKey,
                referenceDate = referenceDate,
                allDays = allDays,
                sleepTargetMinutes = prefs.sleepTargetMinutes,
                weightUnit = prefs.weightUnit,
                alcoholTrackingStartDateIso = prefs.alcoholTrackingStartDateIso,
                zoneId = zoneId,
                valenceLinked = valenceLinked,
                moods = moods,
                regimenLinked = regimenLinked,
                habits = habits,
                habitLogs = habitLogs,
                workdaysByDate = workdaysByDate,
            )

            val selectedModel = prefs.geminiModel
            val responseJson = restClient.generateStructuredJson(
                apiKey = apiKey,
                systemInstruction = AiInsightsPromptBuilder.WEEKLY_RECAP_SYSTEM_INSTRUCTION,
                userInput = "Write my Baseline Sunday Weekly Recap from this JSON:\n$summaryJson",
                schema = AiInsightsPromptBuilder.weeklyRecapResponseSchema(),
                modelOverride = selectedModel.modelId,
                thinkingLevel = selectedModel.thinkingLevel,
            ) ?: return@withLock null

            val nowMs = System.currentTimeMillis()
            val parsed = AiInsightsPromptBuilder.parseWeeklyRecap(
                weekKey = weekKey,
                json = responseJson,
                model = selectedModel.modelId,
                generatedAtEpochMs = nowMs,
            ) ?: return@withLock null

            cacheDao.upsert(
                AiInsightCacheEntity(
                    cacheKey = cacheKey,
                    kind = KIND_WEEKLY,
                    payloadJson = responseJson.toString(),
                    model = selectedModel.modelId,
                    generatedAtEpochMs = nowMs,
                ),
            )
            parsed
        }
    }

    private fun decodeImpactsPlaybook(entity: AiInsightCacheEntity): ImpactsPlaybookInsight? =
        runCatching {
            AiInsightsPromptBuilder.parseImpactsPlaybook(
                json = JSONObject(entity.payloadJson),
                model = entity.model,
                generatedAtEpochMs = entity.generatedAtEpochMs,
            )
        }.getOrNull()

    private fun decodeTrendsSummary(entity: AiInsightCacheEntity): TrendsPeriodInsight? =
        runCatching {
            AiInsightsPromptBuilder.parseTrendsSummary(
                json = JSONObject(entity.payloadJson),
                model = entity.model,
                generatedAtEpochMs = entity.generatedAtEpochMs,
            )
        }.getOrNull()

    private fun decodeWeeklyRecap(weekKey: String, entity: AiInsightCacheEntity): WeeklyRecapInsight? =
        runCatching {
            AiInsightsPromptBuilder.parseWeeklyRecap(
                weekKey = weekKey,
                json = JSONObject(entity.payloadJson),
                model = entity.model,
                generatedAtEpochMs = entity.generatedAtEpochMs,
            )
        }.getOrNull()

    companion object {
        const val KIND_IMPACTS = "IMPACTS_PLAYBOOK"
        const val KIND_TRENDS = "TRENDS_SUMMARY"
        const val KIND_WEEKLY = "WEEKLY_RECAP"

        private fun hasValidatedInternet(context: Context): Boolean = runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(false)
    }
}
