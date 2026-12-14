package com.example.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "AiSettingsRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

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
    val sourceLabel: String,
    val useFirebaseAi: Boolean = false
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

    // Lazy default Firebase AI Logic instances (never evaluated eagerly at construction time)
    private val defaultFirebasePrimaryModel: GenerativeModel by lazy {
        createFirebaseModel(PRIMARY_MODEL, ThinkingLevel.LOW, buildSystemInstruction(agentEnabled = true))
    }

    private val defaultFirebaseFallbackModel: GenerativeModel by lazy {
        createFirebaseModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, buildSystemInstruction(agentEnabled = true))
    }

    private val plainFirebasePrimaryModel: GenerativeModel by lazy {
        createFirebaseModel(PRIMARY_MODEL, ThinkingLevel.LOW, buildSystemInstruction(agentEnabled = false))
    }

    private val plainFirebaseFallbackModel: GenerativeModel by lazy {
        createFirebaseModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, buildSystemInstruction(agentEnabled = false))
    }

    val settingsFlow: Flow<AiSettingsState> = context.aiSettingsDataStore.data.map { prefs ->
        val savedModel = prefs[keyModel] ?: ErpConstants.AI_MODELS.first()
        val savedPref = prefs[keyPref]?.let { raw ->
            AiKeyPreference.entries.firstOrNull { it.name == raw }
        } ?: AiKeyPreference.AUTO
        val resolvedModel = when {
            savedModel in ErpConstants.AI_MODELS -> savedModel
            savedPref != AiKeyPreference.FIREBASE_AI && savedModel in ErpConstants.LEGACY_AI_MODELS -> savedModel
            else -> ErpConstants.AI_MODELS.first()
        }
        AiSettingsState(
            apiKey = prefs[keyApiKey] ?: "",
            selectedModel = resolvedModel,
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
        val validModel = when {
            model in ErpConstants.AI_MODELS -> model
            keyPreference != AiKeyPreference.FIREBASE_AI && model in ErpConstants.LEGACY_AI_MODELS -> model
            else -> normalizeSupportedModel(model)
        }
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
        val fallbackModel = normalizeSupportedModel(shared?.defaultModel.orEmpty())
        val model = if (local.selectedModel in ErpConstants.AI_MODELS) local.selectedModel else fallbackModel

        return when (local.keyPreference) {
            AiKeyPreference.FIREBASE_AI -> ResolvedAiCredentials(
                apiKey = "",
                model = normalizeSupportedModel(model),
                sourceLabel = "Firebase AI Logic (Built-in)",
                useFirebaseAi = true
            )
            AiKeyPreference.PERSONAL -> ResolvedAiCredentials(
                apiKey = personalKey,
                model = local.selectedModel.ifBlank { model },
                sourceLabel = if (personalKey.isNotBlank()) "Personal Device Key" else "No Personal Key",
                useFirebaseAi = false
            )
            AiKeyPreference.WORKSPACE -> ResolvedAiCredentials(
                apiKey = sharedKey,
                model = shared?.defaultModel?.takeIf { it.isNotBlank() } ?: model,
                sourceLabel = if (sharedKey.isNotBlank()) "Workspace Shared Key" else "No Workspace Key",
                useFirebaseAi = false
            )
            AiKeyPreference.AUTO -> when {
                personalKey.isNotBlank() -> ResolvedAiCredentials(
                    apiKey = personalKey,
                    model = local.selectedModel.ifBlank { model },
                    sourceLabel = "Personal Key (Auto)",
                    useFirebaseAi = false
                )
                sharedKey.isNotBlank() -> ResolvedAiCredentials(
                    apiKey = sharedKey,
                    model = shared?.defaultModel?.takeIf { it.isNotBlank() } ?: model,
                    sourceLabel = "Workspace Shared Key (Auto)",
                    useFirebaseAi = false
                )
                else -> ResolvedAiCredentials(
                    apiKey = "",
                    model = normalizeSupportedModel(model),
                    sourceLabel = "Firebase AI Logic (Built-in)",
                    useFirebaseAi = true
                )
            }
        }
    }

    suspend fun testConnection(
        apiKey: String,
        model: String,
        useFirebaseAi: Boolean = false
    ): AiTestResult {
        val cleanKey = apiKey.trim()
        val shouldUseFirebase = useFirebaseAi || cleanKey.isBlank()
        val start = System.currentTimeMillis()
        return try {
            val reply = if (shouldUseFirebase) {
                streamViaFirebaseAi(
                    modelName = normalizeSupportedModel(model),
                    erpContextSummary = "Connection check for Ghanshyam Valves Pvt Ltd GVPL Nexus ERP.",
                    userPrompt = "Reply with exact text: GVPL Nexus ERP AI link verified.",
                    agentEnabled = false,
                    onPartialText = {}
                )
            } else {
                generateAgentResponse(
                    apiKey = cleanKey,
                    model = model,
                    erpContextSummary = "Connection check for Ghanshyam Valves Pvt Ltd GVPL Nexus ERP.",
                    userPrompt = "Reply with exact text: GVPL Nexus ERP AI link verified.",
                    agentEnabled = false
                )
            }
            val elapsed = System.currentTimeMillis() - start
            reply.fold(
                onSuccess = { res ->
                    AiTestResult(true, "Connected (${res.modelUsed}) in ${elapsed}ms: ${res.text.take(120)}", elapsed)
                },
                onFailure = { err ->
                    Log.e(TAG, "Gemini connection test failed", err)
                    AiTestResult(false, err.localizedMessage ?: err.message ?: "Connection failed", elapsed)
                }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Gemini connection test error", e)
            AiTestResult(false, e.localizedMessage ?: "Error while testing Gemini AI")
        }
    }

    suspend fun generateOperationalResponse(
        apiKey: String,
        model: String,
        erpContextSummary: String,
        userPrompt: String,
        useFirebaseAi: Boolean = apiKey.isBlank()
    ): Result<String> = streamAgentResponse(
        apiKey = apiKey,
        model = model,
        erpContextSummary = erpContextSummary,
        userPrompt = userPrompt,
        agentEnabled = false,
        useFirebaseAi = useFirebaseAi,
        onPartialText = {}
    ).map { it.text }

    suspend fun streamAgentResponse(
        apiKey: String,
        model: String,
        erpContextSummary: String,
        userPrompt: String,
        agentEnabled: Boolean,
        useFirebaseAi: Boolean,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        return if (useFirebaseAi) {
            streamViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                erpContextSummary = erpContextSummary,
                userPrompt = userPrompt,
                agentEnabled = agentEnabled,
                onPartialText = onPartialText
            )
        } else {
            generateAgentResponse(
                apiKey = apiKey,
                model = model,
                erpContextSummary = erpContextSummary,
                userPrompt = userPrompt,
                agentEnabled = agentEnabled
            )
        }
    }

    private suspend fun streamViaFirebaseAi(
        modelName: String,
        erpContextSummary: String,
        userPrompt: String,
        agentEnabled: Boolean,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val chosenPrimary = normalizeSupportedModel(modelName)
        val systemInstructionText = buildSystemInstruction(agentEnabled)
        val primaryModel = when {
            chosenPrimary == PRIMARY_MODEL && agentEnabled -> defaultFirebasePrimaryModel
            chosenPrimary == PRIMARY_MODEL && !agentEnabled -> plainFirebasePrimaryModel
            else -> createFirebaseModel(chosenPrimary, thinkingLevelFor(chosenPrimary), systemInstructionText)
        }
        val fallbackModel = if (agentEnabled) defaultFirebaseFallbackModel else plainFirebaseFallbackModel
        val fullPrompt = buildFullPrompt(erpContextSummary, userPrompt)

        return try {
            val (rawText, usedModel) = runWithFallback(
                primary = primaryModel,
                primaryName = chosenPrimary,
                fallback = fallbackModel,
                fallbackName = FALLBACK_MODEL
            ) { model ->
                val accumulated = StringBuilder()
                model.generateContentStream(fullPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        val visiblePartial = stripActionsTagForStreaming(accumulated.toString())
                        if (visiblePartial.isNotEmpty()) {
                            onPartialText(visiblePartial)
                        }
                    }
                }
                accumulated.toString().trim()
            }

            if (rawText.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty response."))
            } else {
                val (cleanText, actions) = parseAgentActions(rawText)
                Result.success(AgentResponse(cleanText, actions, usedModel))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI generation timed out after fallback attempt", e)
            Result.failure(IllegalStateException("Gemini generation timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed", e)
            Result.failure(e)
        }
    }

    private fun normalizeSupportedModel(raw: String): String =
        if (raw in ErpConstants.AI_MODELS) raw else PRIMARY_MODEL

    private fun thinkingLevelFor(modelName: String): ThinkingLevel = when (modelName) {
        FALLBACK_MODEL -> ThinkingLevel.MINIMAL
        else -> ThinkingLevel.LOW // gemini-4-hydrogen, gemini-3.8-flash, gemini-4-argon reject MINIMAL with HTTP 400
    }

    private fun createFirebaseModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            temperature = 0.25f
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemInstructionText) }
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        primaryName: String,
        fallback: GenerativeModel,
        fallbackName: String,
        block: suspend (GenerativeModel) -> T
    ): Pair<T, String> {
        if (primaryName == fallbackName) {
            val result = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
            return result to fallbackName
        }
        try {
            val result = withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
            return result to primaryName
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($primaryName) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back to $fallbackName", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($primaryName) hit transient error; falling back to $fallbackName", e)
        }
        val fallbackResult = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        return fallbackResult to fallbackName
    }

    // Preserved legacy API-key REST path for users explicitly using Personal or Workspace keys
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
                IllegalStateException("No Gemini API Key configured. Switch to Auto / Firebase AI Logic or enter an API key in AI Settings.")
            )
        }
        try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$chosenModel:generateContent"
            val systemInstruction = buildSystemInstruction(agentEnabled)
            val fullPrompt = buildFullPrompt(erpContextSummary, userPrompt)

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

    private fun buildSystemInstruction(agentEnabled: Boolean): String {
        val baseInstruction = """
            You are the GVPL Nexus ERP Engineering & Operations Copilot for Ghanshyam Valves Private Limited (Padavala, Rajkot, India).
            Never use Unicode emojis or pictographs in your reply.
            Be crisp, factual, and grounded strictly in the live ERP metrics provided.
        """.trimIndent()

        return if (!agentEnabled) {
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
            {"type":"OPEN_MAINTENANCE","label":"Open Maintenance Suite","payload":{"machineName":"..."}},
            {"type":"OPEN_SALES","label":"Open Sales Suite","payload":{"customerName":"..."}},
            {"type":"OPEN_AUTOFIX","label":"Review & Apply ERP Auto-Fix Repairs"}.
            Allowed destinations: DASHBOARD, TEAM_CHAT, ALERTS_CENTER, CONFIGURATION, ACCOUNT_MASTER, ITEM_MASTER, USER_MASTER, PURCHASE, STORE, PRODUCTION, OUTSOURCE, QUALITY_NDT, MAINTENANCE, SALES, NPD, PACKING_DISPATCH, REPORTS, OPERATIONS_LOG, ENGINEERING_TOOLS, AI_SETTINGS, APP_SETTINGS.
            Never fabricate numbers not present in the live snapshot.
            """.trimIndent()
        }
    }

    private fun buildFullPrompt(erpContextSummary: String, userPrompt: String): String = """
        LIVE ERP SNAPSHOT:
        $erpContextSummary

        OPERATIONAL REQUEST:
        $userPrompt
    """.trimIndent()

    private fun stripActionsTagForStreaming(raw: String): String {
        val idx = raw.indexOf("<ACTIONS", ignoreCase = true)
        return (if (idx >= 0) raw.substring(0, idx) else raw).trim()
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
