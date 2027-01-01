package com.baseline.app.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class GeneratedMorningInsight(
    val headline: String,
    val notableTrend: String,
    val actionableTip: String,
    val model: String,
)

data class HttpResponse(
    val statusCode: Int,
    val body: String,
)

/**
 * Minimal stateless REST client for the Gemini Interactions API (`POST /v1/interactions`)
 * using `HttpURLConnection` with zero extra Gradle dependencies.
 */
class GeminiRestClient(
    val endpointUrl: String = DEFAULT_ENDPOINT,
    val model: String = DEFAULT_MODEL,
    private val transport: suspend (url: String, headers: Map<String, String>, body: String) -> HttpResponse? =
        ::defaultTransport,
) {
    fun buildRequestHeaders(apiKey: String): Map<String, String> = mapOf(
        "Content-Type" to "application/json",
        "x-goog-api-key" to apiKey,
        "Api-Revision" to API_REVISION,
    )

    fun buildRequestJsonWithSchema(
        systemInstruction: String,
        userInput: String,
        schema: JSONObject,
        modelOverride: String = model,
        thinkingLevel: String = DEFAULT_THINKING_LEVEL,
    ): JSONObject = JSONObject().apply {
        put("model", modelOverride)
        put("system_instruction", systemInstruction)
        put("input", userInput)
        put("store", false)
        put(
            "generation_config",
            JSONObject().apply {
                put("thinking_level", thinkingLevel)
            },
        )
        put(
            "response_format",
            JSONObject().apply {
                put("type", "text")
                put("mime_type", "application/json")
                put("schema", schema)
            },
        )
    }

    fun buildRequestJson(
        systemInstruction: String,
        userInput: String,
        modelOverride: String = model,
        thinkingLevel: String = DEFAULT_THINKING_LEVEL,
    ): JSONObject = buildRequestJsonWithSchema(
        systemInstruction = systemInstruction,
        userInput = userInput,
        schema = MORNING_BRIEF_SCHEMA,
        modelOverride = modelOverride,
        thinkingLevel = thinkingLevel,
    )

    fun extractOutputJson(rawResponse: String): JSONObject? = runCatching {
        val root = JSONObject(rawResponse)
        val steps = root.optJSONArray("steps") ?: return@runCatching null
        if (steps.length() == 0) return@runCatching null

        // Extract the last consecutive run of `model_output` steps.
        var endIdx = -1
        for (i in steps.length() - 1 downTo 0) {
            val step = steps.optJSONObject(i) ?: continue
            if (step.optString("type") == "model_output") {
                endIdx = i
                break
            }
        }
        if (endIdx < 0) return@runCatching null

        var startIdx = endIdx
        while (startIdx > 0) {
            val prev = steps.optJSONObject(startIdx - 1) ?: break
            if (prev.optString("type") != "model_output") break
            startIdx -= 1
        }

        val combined = buildString {
            for (i in startIdx..endIdx) {
                val content = steps.optJSONObject(i)?.optJSONArray("content") ?: continue
                for (j in 0 until content.length()) {
                    val item = content.optJSONObject(j) ?: continue
                    val type = item.optString("type", "")
                    if (type == "text" || (type.isEmpty() && item.has("text"))) {
                        append(item.optString("text", ""))
                    }
                }
            }
        }.trim()

        if (combined.isEmpty()) return@runCatching null
        JSONObject(stripMarkdownCodeFence(combined))
    }.getOrNull()

    fun parseResponseJson(
        rawResponse: String,
        modelName: String = model,
    ): GeneratedMorningInsight? {
        val payload = extractOutputJson(rawResponse) ?: return null
        val headline = payload.optString("headline", "").trim()
        val notableTrend = payload.optString("notable_trend", "").trim()
        val actionableTip = payload.optString("actionable_tip", "").trim()
        if (headline.isEmpty() || notableTrend.isEmpty() || actionableTip.isEmpty()) {
            return null
        }
        return GeneratedMorningInsight(
            headline = headline,
            notableTrend = notableTrend,
            actionableTip = actionableTip,
            model = modelName,
        )
    }

    suspend fun generateStructuredJson(
        apiKey: String,
        systemInstruction: String,
        userInput: String,
        schema: JSONObject,
        modelOverride: String = model,
        thinkingLevel: String = DEFAULT_THINKING_LEVEL,
    ): JSONObject? {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) return null
        val headers = buildRequestHeaders(trimmedKey)
        val body = buildRequestJsonWithSchema(
            systemInstruction = systemInstruction,
            userInput = userInput,
            schema = schema,
            modelOverride = modelOverride,
            thinkingLevel = thinkingLevel,
        ).toString()
        val response = runCatching { transport(endpointUrl, headers, body) }.getOrNull()
            ?: return null
        if (response.statusCode !in 200..299) return null
        return extractOutputJson(response.body)
    }

    suspend fun generateMorningInsight(
        apiKey: String,
        systemInstruction: String,
        userInput: String,
        modelOverride: String = model,
        thinkingLevel: String = DEFAULT_THINKING_LEVEL,
    ): GeneratedMorningInsight? {
        val payload = generateStructuredJson(
            apiKey = apiKey,
            systemInstruction = systemInstruction,
            userInput = userInput,
            schema = MORNING_BRIEF_SCHEMA,
            modelOverride = modelOverride,
            thinkingLevel = thinkingLevel,
        ) ?: return null
        val headline = payload.optString("headline", "").trim()
        val notableTrend = payload.optString("notable_trend", "").trim()
        val actionableTip = payload.optString("actionable_tip", "").trim()
        if (headline.isEmpty() || notableTrend.isEmpty() || actionableTip.isEmpty()) {
            return null
        }
        return GeneratedMorningInsight(
            headline = headline,
            notableTrend = notableTrend,
            actionableTip = actionableTip,
            model = modelOverride,
        )
    }

    private fun stripMarkdownCodeFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        if (firstNewline < 0) return trimmed
        val lastFence = trimmed.lastIndexOf("```")
        if (lastFence <= firstNewline) return trimmed
        return trimmed.substring(firstNewline + 1, lastFence).trim()
    }

    companion object {
        const val DEFAULT_ENDPOINT = "https://generativelanguage.googleapis.com/v1/interactions"
        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_THINKING_LEVEL = "minimal"
        const val API_REVISION = "2026-05-20"
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000

        private val MORNING_BRIEF_SCHEMA: JSONObject
            get() = JSONObject().apply {
                put("type", "object")
                put(
                    "properties",
                    JSONObject().apply {
                        put(
                            "headline",
                            JSONObject()
                                .put("type", "string")
                                .put("description", "Short one-line morning takeaway (<= 70 chars, plain text)"),
                        )
                        put(
                            "notable_trend",
                            JSONObject()
                                .put("type", "string")
                                .put("description", "1-2 concise sentences highlighting key 7d vs 14d pattern"),
                        )
                        put(
                            "actionable_tip",
                            JSONObject()
                                .put("type", "string")
                                .put("description", "1 concrete, practical action for today"),
                        )
                    },
                )
                put(
                    "required",
                    JSONArray()
                        .put("headline")
                        .put("notable_trend")
                        .put("actionable_tip"),
                )
                put("additionalProperties", false)
            }

        private suspend fun defaultTransport(
            url: String,
            headers: Map<String, String>,
            body: String,
        ): HttpResponse? = withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doOutput = true
                    useCaches = false
                    headers.forEach { (key, value) -> setRequestProperty(key, value) }
                }
                connection.outputStream.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                }
                val code = connection.responseCode
                if (code in 200..299) {
                    val responseBody = connection.inputStream.use { stream ->
                        BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
                    }
                    HttpResponse(code, responseBody)
                } else {
                    // Drain error stream quietly without logging headers, body, or credentials.
                    runCatching { connection.errorStream?.close() }
                    HttpResponse(code, "")
                }
            } catch (_: Throwable) {
                null
            } finally {
                connection?.disconnect()
            }
        }
    }
}
