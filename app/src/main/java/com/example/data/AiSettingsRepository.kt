package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private val Context.aiSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gvpl_ai_settings"
)

data class AiSettingsState(
    val apiKey: String = "",
    val selectedModel: String = ErpConstants.AI_MODELS.first()
)

data class AiTestResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

class AiSettingsRepository(private val context: Context) {
    private val keyApiKey = stringPreferencesKey("gemini_api_key")
    private val keyModel = stringPreferencesKey("gemini_model")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    val settingsFlow: Flow<AiSettingsState> = context.aiSettingsDataStore.data.map { prefs ->
        val savedModel = prefs[keyModel] ?: ErpConstants.AI_MODELS.first()
        AiSettingsState(
            apiKey = prefs[keyApiKey] ?: "",
            selectedModel = if (savedModel in ErpConstants.AI_MODELS) savedModel else ErpConstants.AI_MODELS.first()
        )
    }

    suspend fun saveSettings(apiKey: String, model: String) {
        val validModel = if (model in ErpConstants.AI_MODELS) model else ErpConstants.AI_MODELS.first()
        context.aiSettingsDataStore.edit { prefs ->
            prefs[keyApiKey] = apiKey.trim()
            prefs[keyModel] = validModel
        }
    }

    suspend fun clearApiKey() {
        context.aiSettingsDataStore.edit { prefs ->
            prefs.remove(keyApiKey)
        }
    }

    suspend fun testConnection(apiKey: String, model: String): AiTestResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return AiTestResult(false, "Please enter a Gemini API Key first.")
        }
        val start = System.currentTimeMillis()
        return try {
            val reply = generateOperationalResponse(
                apiKey = cleanKey,
                model = model,
                erpContextSummary = "Connection check for Ghanshyam Valves Pvt Ltd GVPL Nexus ERP.",
                userPrompt = "Reply with exactly: GVPL Nexus ERP AI link verified."
            )
            val elapsed = System.currentTimeMillis() - start
            reply.fold(
                onSuccess = { text ->
                    AiTestResult(true, "Connected ($model) in ${elapsed}ms: ${text.take(120)}", elapsed)
                },
                onFailure = { err ->
                    AiTestResult(false, err.message ?: "Connection failed", elapsed)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AiTestResult(false, e.localizedMessage ?: "Network error while testing Gemini API")
        }
    }

    suspend fun generateOperationalResponse(
        apiKey: String,
        model: String,
        erpContextSummary: String,
        userPrompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Gemini API Key is not configured. Open AI Settings to enter and save your key.")
            )
        }
        try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            val systemInstruction = """
                You are the GVPL Nexus ERP Operational Assistant for Ghanshyam Valves Pvt Ltd (Padavala, Rajkot, India).
                Use strictly factual figures from the live ERP snapshot provided.
                Keep responses structured with crisp industrial headings, tabular alignment, and actionable next steps.
                Never use Unicode emojis.
            """.trimIndent()

            val fullPrompt = """
                LIVE ERP SNAPSHOT:
                $erpContextSummary

                OPERATIONAL REQUEST:
                $userPrompt
            """.trimIndent()

            val requestJson = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", fullPrompt)))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 1024)
                })
            }

            val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(endpoint)
                .addHeader("x-goog-api-key", cleanKey)
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = try {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                            ?: "HTTP ${response.code}: ${response.message}"
                    } catch (_: Exception) {
                        "HTTP ${response.code}: ${response.message}"
                    }
                    return@withContext Result.failure(IllegalStateException(errorMsg))
                }
                val json = JSONObject(rawBody)
                val candidates = json.optJSONArray("candidates")
                val text = candidates
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    ?.trim()
                if (text.isNullOrBlank()) {
                    Result.failure(IllegalStateException("Model returned an empty response."))
                } else {
                    Result.success(text)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
