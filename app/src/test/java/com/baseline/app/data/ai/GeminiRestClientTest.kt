package com.baseline.app.data.ai

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class GeminiRestClientTest {

    @Test
    fun buildRequestHeaders_andEndpoint_useHeaderAuthAndApiRevision() {
        val client = GeminiRestClient()
        assertFalse(client.endpointUrl.contains("?"))
        assertEquals("https://generativelanguage.googleapis.com/v1/interactions", client.endpointUrl)

        val headers = client.buildRequestHeaders("test-api-key")
        assertEquals("application/json", headers["Content-Type"])
        assertEquals("test-api-key", headers["x-goog-api-key"])
        assertEquals("2026-05-20", headers["Api-Revision"])
    }

    @Test
    fun buildRequestJson_setsStatelessMinimalThinkingAndStructuredSchema() {
        val client = GeminiRestClient()
        val req = client.buildRequestJson(
            systemInstruction = "sys",
            userInput = "user",
        )

        assertEquals("gemini-3.5-flash-lite", req.getString("model"))
        assertEquals("sys", req.getString("system_instruction"))
        assertEquals("user", req.getString("input"))
        assertFalse(req.getBoolean("store"))

        val genCfg = req.getJSONObject("generation_config")
        assertEquals("minimal", genCfg.getString("thinking_level"))
        assertFalse(genCfg.has("temperature"))
        assertFalse(genCfg.has("top_p"))
        assertFalse(genCfg.has("top_k"))

        val rf = req.getJSONObject("response_format")
        assertEquals("text", rf.getString("type"))
        assertEquals("application/json", rf.getString("mime_type"))
        val schema = rf.getJSONObject("schema")
        val props = schema.getJSONObject("properties")
        assertTrue(props.has("headline"))
        assertTrue(props.has("notable_trend"))
        assertTrue(props.has("actionable_tip"))
        val required = schema.getJSONArray("required")
        assertEquals(3, required.length())
    }

    @Test
    fun parseResponseJson_readsTrailingModelOutputAndConcatenatesParts() {
        val client = GeminiRestClient()
        val response = """
            {
              "steps": [
                {
                  "type": "model_output",
                  "content": [{"type": "text", "text": "stale earlier output"}]
                },
                {
                  "type": "thought",
                  "summary": "checking trends"
                },
                {
                  "type": "model_output",
                  "content": [
                    {"type": "text", "text": "{\"headline\":\"Recovery steady at 78%\","},
                    {"type": "text", "text": "\"notable_trend\":\"HRV rose this week vs 14d.\",\"actionable_tip\":\"Push today within target strain.\"}"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = client.parseResponseJson(response)
        assertNotNull(parsed)
        assertEquals("Recovery steady at 78%", parsed!!.headline)
        assertEquals("HRV rose this week vs 14d.", parsed.notableTrend)
        assertEquals("Push today within target strain.", parsed.actionableTip)
        assertEquals("gemini-3.5-flash-lite", parsed.model)
    }

    @Test
    fun parseResponseJson_handlesMarkdownCodeFence() {
        val client = GeminiRestClient()
        val inner = """{"headline":"Good recovery","notable_trend":"Sleep consistency improved.","actionable_tip":"Keep bedtime steady."}"""
        val response = JSONObject()
            .put(
                "steps",
                org.json.JSONArray().put(
                    JSONObject()
                        .put("type", "model_output")
                        .put(
                            "content",
                            org.json.JSONArray().put(
                                JSONObject().put("type", "text").put("text", "```json\n$inner\n```"),
                            ),
                        ),
                ),
            )
            .toString()

        val parsed = client.parseResponseJson(response)
        assertNotNull(parsed)
        assertEquals("Good recovery", parsed!!.headline)
    }

    @Test
    fun generateMorningInsight_returnsNullOnBlankKeyErrorsAndMalformedPayloads() = runBlocking {
        var capturedUrl: String? = null
        val blankKeyClient = GeminiRestClient { url, _, _ ->
            capturedUrl = url
            HttpResponse(200, "{}")
        }
        assertNull(blankKeyClient.generateMorningInsight("   ", "sys", "in"))
        assertNull(capturedUrl)

        val httpErrorClient = GeminiRestClient { _, _, _ ->
            HttpResponse(401, """{"error":"unauthorized"}""")
        }
        assertNull(httpErrorClient.generateMorningInsight("secret", "sys", "in"))

        val serverErrorClient = GeminiRestClient { _, _, _ ->
            HttpResponse(500, "")
        }
        assertNull(serverErrorClient.generateMorningInsight("secret", "sys", "in"))

        val timeoutClient = GeminiRestClient { _, _, _ ->
            throw IOException("timeout")
        }
        assertNull(timeoutClient.generateMorningInsight("secret", "sys", "in"))

        val missingStepClient = GeminiRestClient { _, _, _ ->
            HttpResponse(200, """{"steps":[{"type":"thought","summary":"only thought"}]}""")
        }
        assertNull(missingStepClient.generateMorningInsight("secret", "sys", "in"))

        val missingFieldClient = GeminiRestClient { _, _, _ ->
            HttpResponse(
                200,
                """{"steps":[{"type":"model_output","content":[{"type":"text","text":"{\"headline\":\"Hi\",\"notable_trend\":\"Trend\"}"}]}]}""",
            )
        }
        assertNull(missingFieldClient.generateMorningInsight("secret", "sys", "in"))

        val malformedClient = GeminiRestClient { _, _, _ ->
            HttpResponse(200, "not-json")
        }
        assertNull(malformedClient.generateMorningInsight("secret", "sys", "in"))
    }

    @Test
    fun generateStructuredJson_sendsCustomSchemaAndParsesTrailingModelOutput() = runBlocking {
        var capturedHeaders: Map<String, String> = emptyMap()
        var capturedBody = ""
        val customSchema = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject().put("summary", JSONObject().put("type", "string")),
            )
            .put("required", org.json.JSONArray().put("summary"))

        val client = GeminiRestClient { _, headers, body ->
            capturedHeaders = headers
            capturedBody = body
            HttpResponse(
                200,
                """{"steps":[{"type":"thought","summary":"thinking"},{"type":"model_output","content":[{"type":"text","text":"{\"summary\":\"All clear\"}"}]}]}""",
            )
        }
        val result = client.generateStructuredJson(
            apiKey = "test-key",
            systemInstruction = "custom sys",
            userInput = "custom in",
            schema = customSchema,
        )
        assertNotNull(result)
        assertEquals("All clear", result!!.getString("summary"))
        assertEquals("2026-05-20", capturedHeaders["Api-Revision"])
        val bodyJson = JSONObject(capturedBody)
        assertFalse(bodyJson.getBoolean("store"))
        assertEquals("minimal", bodyJson.getJSONObject("generation_config").getString("thinking_level"))
        assertEquals(
            "summary",
            bodyJson.getJSONObject("response_format").getJSONObject("schema").getJSONArray("required").getString(0),
        )
    }

    @Test
    fun generateMorningInsight_respectsModelOverrideAndThinkingLevel() = runBlocking {
        var capturedBody = ""
        val client = GeminiRestClient { _, _, body ->
            capturedBody = body
            HttpResponse(
                200,
                """{"steps":[{"type":"model_output","content":[{"type":"text","text":"{\"headline\":\"Solid\",\"notable_trend\":\"Sleep averaged 7.5h.\",\"actionable_tip\":\"Stay steady.\"}"}]}]}""",
            )
        }
        val result = client.generateMorningInsight(
            apiKey = "test-key",
            systemInstruction = "sys",
            userInput = "in",
            modelOverride = "gemini-4-neon",
            thinkingLevel = "low",
        )
        assertNotNull(result)
        assertEquals("gemini-4-neon", result!!.model)
        val req = JSONObject(capturedBody)
        assertEquals("gemini-4-neon", req.getString("model"))
        assertEquals("low", req.getJSONObject("generation_config").getString("thinking_level"))
    }
}
