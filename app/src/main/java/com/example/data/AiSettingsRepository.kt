package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
    val selectedModel: String = ErpConstants.AI_MODELS.first(),
    val keyPreference: AiKeyPreference = AiKeyPreference.AUTO,
    val agentEnabled: Boolean = true
)

data class ResolvedAiCredentials(
    val apiKey: String,
    val model: String,
    val sourceLabel: String
)

data class AiTestResult(
    val success: Boolean,
    val message: String,
    val latencyMs: Long = 0L
)

data class AgentResponse(
    val text: String,
    val actions: List<AgentAction>,
    val modelUsed: String
)

class AiSettingsRepository(private val context: Context) {
    private val keyApiKey = stringPreferencesKey("gemini_api_key")
    private val keyModel = stringPreferencesKey("gemini_model")
    private val keyPref = stringPreferencesKey("gemini_key_preference")
    private val keyAgentEnabled = booleanPreferencesKey("gemini_agent_enabled")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    val settingsFlow: Flow<AiSettingsState> = context.aiSettingsDataStore.data.map { prefs ->
        val savedModel = prefs[keyModel] ?: ErpConstants.AI_MODELS.first()
        val savedPref = prefs[keyPref]?.let { raw ->
            AiKeyPreference.entries.firstOrNull { it.name == raw }
        } ?: AiKeyPreference.AUTO
        AiSettingsState(
            apiKey = prefs[keyApiKey] ?: "",
            selectedModel = if (savedModel in ErpConstants.AI_MODELS) savedModel else ErpConstants.AI_MODELS.first(),
            keyPreference = savedPref,
            agentEnabled = prefs[keyAgentEnabled] ?: true
        )
    }

    suspend fun saveSettings(
        apiKey: String,
        model: String,
        keyPreference: AiKeyPreference = AiKeyPreference.AUTO,
        agentEnabled: Boolean = true
    ) {
        val validModel = if (model in ErpConstants.AI_MODELS) model else ErpConstants.AI_MODELS.first()
        context.aiSettingsDataStore.edit { prefs ->
            prefs[keyApiKey] = apiKey.trim()
            prefs[keyModel] = validModel
            prefs[keyPref] = keyPreference.name
            prefs[keyAgentEnabled] = agentEnabled
        }
    }

    suspend fun clearApiKey() {
        context.aiSettingsDataStore.edit { prefs ->
            prefs.remove(keyApiKey)
        }
    }

    fun resolveEffectiveCredentials(
        local: AiSettingsState,
        shared: SharedAiConfig?
    ): ResolvedAiCredentials {
        val personalKey = local.apiKey.trim()
        val sharedEnabled = shared?.workspaceKeyEnabled == true
        val sharedKey = if (sharedEnabled) shared?.sharedApiKey?.trim().orEmpty() else ""
        val fallbackModel = shared?.defaultModel?.takeIf { it in ErpConstants.AI_MODELS } ?: ErpConstants.AI_MODELS.first()
        val model = local.selectedModel.takeIf { it in ErpConstants.AI_MODELS } ?: fallbackModel

        return when (local.keyPreference) {
            AiKeyPreference.PERSONAL -> ResolvedAiCredentials(
                apiKey = personalKey,
                model = model,
                sourceLabel = if (personalKey.isNotBlank()) "Personal Device Key" else "No Personal Key"
            )
            AiKeyPreference.WORKSPACE -> ResolvedAiCredentials(
                apiKey = sharedKey,
                model = if (shared?.defaultModel in ErpConstants.AI_MODELS) shared!!.defaultModel else model,
                sourceLabel = if (sharedKey.isNotBlank()) "Workspace Shared Key" else "No Workspace Key"
            )
            AiKeyPreference.AUTO -> when {
                personalKey.isNotBlank() -> ResolvedAiCredentials(personalKey, model, "Personal Key (Auto)")
                sharedKey.isNotBlank() -> ResolvedAiCredentials(
                    sharedKey,
                    if (shared?.defaultModel in ErpConstants.AI_MODELS) shared!!.defaultModel else model,
                    "Workspace Shared Key (Auto)"
                )
                else -> ResolvedAiCredentials("", model, "Not Configured")
            }
        }
    }

    suspend fun testConnection(apiKey: String, model: String): AiTestResult {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) {
            return AiTestResult(false, "Please enter a Gemini API Key or enable Workspace Shared Key first.")
        }
        val start = System.currentTimeMillis()
        return try {
            val reply = generateAgentResponse(
                apiKey = cleanKey,
                model = model,
                erpContextSummary = "Connection check for Ghanshyam Valves Pvt Ltd GVPL Nexus ERP.",
                userPrompt = "Reply with exact text: GVPL Nexus ERP AI link verified.",
                agentEnabled = false
            )
            val elapsed = System.currentTimeMillis() - start
            reply.fold(
                onSuccess = { res ->
                    AiTestResult(true, "Connected (${res.modelUsed}) in ${elapsed}ms: ${res.text.take(120)}", elapsed)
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
    ): Result<String> = generateAgentResponse(
        apiKey = apiKey,
        model = model,
        erpContextSummary = erpContextSummary,
        userPrompt = userPrompt,
        agentEnabled = false
    ).map { it.text }

    suspend fun generateAgentResponse(
        apiKey: String,
        model: String,
        erpContextSummary: String,
        userPrompt: String,
        agentEnabled: Boolean
    ): Result<AgentResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val chosenModel = model.ifBlank { ErpConstants.AI_MODELS.first() }
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("No Gemini API Key configured. Add a Personal Device Key or enable Workspace Shared Key in AI Settings.")
            )
        }
        try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$chosenModel:generateContent"
            val baseInstruction = """
                You are the GVPL Nexus ERP Engineering & Operations Copilot for Ghanshyam Valves Private Limited (Padavala, Rajkot, India).
                Never use Unicode emojis or pictographs in your reply.
                Be crisp, factual, and grounded strictly in the live ERP metrics provided.
            """.trimIndent()

            val systemInstruction = if (!agentEnabled) {
                "$baseInstruction\nProvide concise plain-text answers and operational recommendations."
            } else {
                """
                $baseInstruction
                When helpful, you may propose executable workspace actions at the very end of your response inside <ACTIONS>[...]</ACTIONS> JSON array.
                Supported action objects:
                {"type":"NAVIGATE","label":"Open Store GRN","destination":"STORE","subSection":"GRN"},
                {"type":"OPEN_PR","label":"Create Purchase Indent for item","payload":{"itemName":"...","qty":"10","remark":"..."}},
                {"type":"OPEN_PRC","label":"Open SOP Desk to plan PRC","payload":{"productName":"...","qty":"10"}},
                {"type":"OPEN_OUTSOURCE","label":"Create Outsource Challan","payload":{"prcNo":"...","processName":"..."}},
                {"type":"OPEN_QC","label":"Log QC / Hydro Test","payload":{"prcNo":"..."}},
                {"type":"OPEN_AUTOFIX","label":"Review & Apply ERP Auto-Fix Repairs"}.
                Allowed destinations: DASHBOARD, TEAM_CHAT, ALERTS_CENTER, CONFIGURATION, ACCOUNT_MASTER, ITEM_MASTER, USER_MASTER, PURCHASE, STORE, PRODUCTION, OUTSOURCE, QUALITY_NDT, PACKING_DISPATCH, OPERATIONS_LOG, ENGINEERING_TOOLS, AI_SETTINGS, APP_SETTINGS.
                Never fabricate numbers not present in the live snapshot.
                """.trimIndent()
            }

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
                    put("temperature", 0.25)
                    put("maxOutputTokens", 1400)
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
                val parts = candidates?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                val rawText = buildString {
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                            if (t.isNotBlank()) {
                                if (isNotEmpty()) append('\n')
                                append(t)
                            }
                        }
                    }
                }.trim()

                if (rawText.isBlank()) {
                    Result.failure(IllegalStateException("Model returned an empty response."))
                } else {
                    val (cleanText, actions) = parseAgentActions(rawText)
                    Result.success(AgentResponse(cleanText, actions, chosenModel))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseAgentActions(rawText: String): Pair<String, List<AgentAction>> {
        val actions = mutableListOf<AgentAction>()
        var cleanText = rawText
        val match = Regex("<ACTIONS>([\\s\\S]*?)</ACTIONS>", RegexOption.IGNORE_CASE).find(rawText)
        if (match != null) {
            cleanText = rawText.replace(match.value, "").trim()
            runCatching {
                val arr = JSONArray(match.groupValues[1].trim())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val type = obj.optString("type").trim()
                    val label = obj.optString("label").trim()
                    if (type.isNotBlank() && label.isNotBlank()) {
                        val destStr = obj.optString("destination").trim()
                        val dest = ErpDestination.entries.firstOrNull { it.name.equals(destStr, ignoreCase = true) }
                        val subSection = obj.optString("subSection").trim().ifBlank { null }
                        val payloadMap = mutableMapOf<String, String>()
                        val pObj = obj.optJSONObject("payload")
                        if (pObj != null) {
                            val keys = pObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                payloadMap[k] = pObj.opt(k)?.toString().orEmpty()
                            }
                        }
                        actions.add(AgentAction(type, label, dest, subSection, payloadMap))
                    }
                }
            }
        }
        return cleanText to actions
    }
}
