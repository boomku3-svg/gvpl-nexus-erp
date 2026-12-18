package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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
import java.io.ByteArrayOutputStream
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
    val agentEnabled: Boolean = true,
    val personaVibe: AiPersonaVibe = AiPersonaVibe.FUNNY_DOST,
    val humorLevel: AiHumorLevel = AiHumorLevel.PLAYFUL,
    val autoSpeak: Boolean = false,
    val favoriteCommandIds: Set<String> = setOf("cmd_explain_screen", "cmd_low_stock", "cmd_prc_delay", "cmd_hydro_log")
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
    val modelUsed: String,
    val followUps: List<String> = emptyList()
)

enum class ScreenCopilotLanguage(val label: String) {
    AUTO("Auto"),
    HINGLISH("Hinglish"),
    ENGLISH("English")
}

data class ScreenCopilotMessage(
    val id: String,
    val isUser: Boolean,
    val content: String,
    val timestamp: String,
    val screenTitle: String = "",
    val questionAsked: String = "",
    val actions: List<AgentAction> = emptyList(),
    val followUps: List<String> = emptyList(),
    val modelUsed: String = "",
    val thumbnail: Bitmap? = null,
    val isError: Boolean = false
)

class AiSettingsRepository(private val context: Context) {
    private val keyApiKey = stringPreferencesKey("gemini_api_key")
    private val keyModel = stringPreferencesKey("gemini_model")
    private val keyPref = stringPreferencesKey("gemini_key_preference")
    private val keyAgentEnabled = booleanPreferencesKey("gemini_agent_enabled")
    private val keyPersonaVibe = stringPreferencesKey("dost_persona_vibe")
    private val keyHumorLevel = stringPreferencesKey("dost_humor_level")
    private val keyAutoSpeak = booleanPreferencesKey("dost_auto_speak")
    private val keyFavCommands = stringSetPreferencesKey("dost_fav_commands")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    // Lazy default Firebase AI Logic instances (never evaluated eagerly at construction time)
    private val defaultFirebasePrimaryModel: GenerativeModel by lazy {
        createFirebaseModel(
            PRIMARY_MODEL,
            ThinkingLevel.LOW,
            buildSystemInstruction(agentEnabled = true, persona = AiPersonaVibe.FUNNY_DOST, humor = AiHumorLevel.PLAYFUL)
        )
    }

    private val defaultFirebaseFallbackModel: GenerativeModel by lazy {
        createFirebaseModel(
            FALLBACK_MODEL,
            ThinkingLevel.MINIMAL,
            buildSystemInstruction(agentEnabled = true, persona = AiPersonaVibe.FUNNY_DOST, humor = AiHumorLevel.PLAYFUL)
        )
    }

    private val plainFirebasePrimaryModel: GenerativeModel by lazy {
        createFirebaseModel(
            PRIMARY_MODEL,
            ThinkingLevel.LOW,
            buildSystemInstruction(agentEnabled = false, persona = AiPersonaVibe.FUNNY_DOST, humor = AiHumorLevel.PLAYFUL)
        )
    }

    private val plainFirebaseFallbackModel: GenerativeModel by lazy {
        createFirebaseModel(
            FALLBACK_MODEL,
            ThinkingLevel.MINIMAL,
            buildSystemInstruction(agentEnabled = false, persona = AiPersonaVibe.FUNNY_DOST, humor = AiHumorLevel.PLAYFUL)
        )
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
        val vibe = prefs[keyPersonaVibe]?.let { raw ->
            AiPersonaVibe.entries.firstOrNull { it.name == raw }
        } ?: AiPersonaVibe.FUNNY_DOST
        val humor = prefs[keyHumorLevel]?.let { raw ->
            AiHumorLevel.entries.firstOrNull { it.name == raw }
        } ?: AiHumorLevel.PLAYFUL
        val favs = prefs[keyFavCommands] ?: setOf("cmd_explain_screen", "cmd_low_stock", "cmd_prc_delay", "cmd_hydro_log")
        AiSettingsState(
            apiKey = prefs[keyApiKey] ?: "",
            selectedModel = resolvedModel,
            keyPreference = savedPref,
            agentEnabled = prefs[keyAgentEnabled] ?: true,
            personaVibe = vibe,
            humorLevel = humor,
            autoSpeak = prefs[keyAutoSpeak] ?: false,
            favoriteCommandIds = favs
        )
    }

    suspend fun saveSettings(
        apiKey: String,
        model: String,
        keyPreference: AiKeyPreference = AiKeyPreference.AUTO,
        agentEnabled: Boolean = true,
        personaVibe: AiPersonaVibe? = null,
        humorLevel: AiHumorLevel? = null,
        autoSpeak: Boolean? = null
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
            if (personaVibe != null) prefs[keyPersonaVibe] = personaVibe.name
            if (humorLevel != null) prefs[keyHumorLevel] = humorLevel.name
            if (autoSpeak != null) prefs[keyAutoSpeak] = autoSpeak
        }
    }

    suspend fun saveDostPreferences(
        personaVibe: AiPersonaVibe,
        humorLevel: AiHumorLevel,
        autoSpeak: Boolean
    ) {
        context.aiSettingsDataStore.edit { prefs ->
            prefs[keyPersonaVibe] = personaVibe.name
            prefs[keyHumorLevel] = humorLevel.name
            prefs[keyAutoSpeak] = autoSpeak
        }
    }

    suspend fun toggleFavoriteCommand(commandId: String) {
        context.aiSettingsDataStore.edit { prefs ->
            val current = prefs[keyFavCommands] ?: emptySet()
            prefs[keyFavCommands] = if (commandId in current) current - commandId else current + commandId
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
                    userPrompt = "Reply with exact text: GVPL DOST AI READY.",
                    agentEnabled = false,
                    persona = AiPersonaVibe.EXECUTIVE,
                    humor = AiHumorLevel.OFF,
                    onPartialText = {}
                )
            } else {
                generateAgentResponse(
                    apiKey = cleanKey,
                    model = model,
                    erpContextSummary = "Connection check for Ghanshyam Valves Pvt Ltd GVPL Nexus ERP.",
                    userPrompt = "Reply with exact text: GVPL DOST AI READY.",
                    agentEnabled = false,
                    persona = AiPersonaVibe.EXECUTIVE,
                    humor = AiHumorLevel.OFF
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
        persona: AiPersonaVibe = AiPersonaVibe.FUNNY_DOST,
        humor: AiHumorLevel = AiHumorLevel.PLAYFUL,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        return if (useFirebaseAi) {
            streamViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                erpContextSummary = erpContextSummary,
                userPrompt = userPrompt,
                agentEnabled = agentEnabled,
                persona = persona,
                humor = humor,
                onPartialText = onPartialText
            )
        } else {
            generateAgentResponse(
                apiKey = apiKey,
                model = model,
                erpContextSummary = erpContextSummary,
                userPrompt = userPrompt,
                agentEnabled = agentEnabled,
                persona = persona,
                humor = humor
            )
        }
    }

    private suspend fun streamViaFirebaseAi(
        modelName: String,
        erpContextSummary: String,
        userPrompt: String,
        agentEnabled: Boolean,
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val chosenPrimary = normalizeSupportedModel(modelName)
        val isDefaultPersona = persona == AiPersonaVibe.FUNNY_DOST && humor == AiHumorLevel.PLAYFUL
        val systemInstructionText = buildSystemInstruction(agentEnabled, persona, humor)
        val primaryModel = when {
            isDefaultPersona && chosenPrimary == PRIMARY_MODEL && agentEnabled -> defaultFirebasePrimaryModel
            isDefaultPersona && chosenPrimary == PRIMARY_MODEL && !agentEnabled -> plainFirebasePrimaryModel
            else -> createFirebaseModel(chosenPrimary, thinkingLevelFor(chosenPrimary), systemInstructionText)
        }
        val fallbackModel = when {
            isDefaultPersona && agentEnabled -> defaultFirebaseFallbackModel
            isDefaultPersona && !agentEnabled -> plainFirebaseFallbackModel
            else -> createFirebaseModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstructionText)
        }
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
                        val visiblePartial = stripStructuredTagsForStreaming(accumulated.toString())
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
                val (cleanText, actions, followUps) = parseAgentPayload(rawText)
                Result.success(AgentResponse(cleanText, actions, usedModel, followUps))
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
            temperature = 0.35f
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
        agentEnabled: Boolean,
        persona: AiPersonaVibe = AiPersonaVibe.FUNNY_DOST,
        humor: AiHumorLevel = AiHumorLevel.PLAYFUL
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
            val systemInstruction = buildSystemInstruction(agentEnabled, persona, humor)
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
                    put("temperature", if (persona == AiPersonaVibe.FUNNY_DOST && humor == AiHumorLevel.PLAYFUL) 0.42 else 0.25)
                    put("maxOutputTokens", 2200)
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
                    val (cleanText, actions, followUps) = parseAgentPayload(rawText)
                    Result.success(AgentResponse(cleanText, actions, chosenModel, followUps))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun translateReply(
        apiKey: String,
        model: String,
        text: String,
        targetLabel: String,
        useFirebaseAi: Boolean
    ): Result<String> {
        val sys = "You are a precise industrial ERP translator for GVPL Nexus ERP. Never use Unicode emojis. Keep all numbers, doc IDs, and Markdown tables 100% intact."
        val targetInstruction = when (targetLabel.uppercase()) {
            "HINDI" -> "simple everyday Hindi in Devanagari script (keep ERP terms like PRC, GRN, PO clear)"
            "ENGLISH" -> "crisp professional English"
            else -> "warm friendly Hinglish (Roman script Hindi + English ERP terms)"
        }
        val prompt = "Translate/rewrite this into $targetInstruction:\n\n$text"
        return if (useFirebaseAi) {
            streamViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                erpContextSummary = sys,
                userPrompt = prompt,
                agentEnabled = false,
                persona = AiPersonaVibe.EXECUTIVE,
                humor = AiHumorLevel.OFF,
                onPartialText = {}
            ).map { it.text }
        } else {
            generateAgentResponse(
                apiKey = apiKey,
                model = model,
                erpContextSummary = sys,
                userPrompt = prompt,
                agentEnabled = false,
                persona = AiPersonaVibe.EXECUTIVE,
                humor = AiHumorLevel.OFF
            ).map { it.text }
        }
    }

    private fun buildPersonaBlock(persona: AiPersonaVibe, humor: AiHumorLevel): String {
        val vibeRule = when (persona) {
            AiPersonaVibe.FUNNY_DOST ->
                "Speak like \"GVPL Dost\" — a warm, super-smart factory buddy from Rajkot who explains ERP & valve engineering in crisp Hinglish (natural Hindi in Roman script + English ERP terms). Sound encouraging and clear for shop-floor operators, supervisors, and directors alike."
            AiPersonaVibe.SIMPLE_HINDI ->
                "Speak in simple, friendly Hindi (Devanagari script) with easy everyday examples so any helper or storekeeper understands immediately. Keep ERP codes like PRC, GRN, PO, API 598 clear."
            AiPersonaVibe.EXECUTIVE ->
                "Speak as a crisp Executive Operations Director — direct bullet takeaways, quantified risks, financial impact, and clear ownership."
        }
        val humorRule = when {
            humor == AiHumorLevel.OFF || persona == AiPersonaVibe.EXECUTIVE ->
                "Keep tone clean and zero jokes — stick strictly to facts, explanations, and numbers."
            humor == AiHumorLevel.SUBTLE ->
                "Add a light, relatable Rajkot shop-floor smile or metaphor without slowing down the answer."
            else ->
                "Sprinkle tasteful, witty Indian workshop humor (e.g., chai break analogies, casting/lathe jokes) at the start or end, while keeping all ERP numbers, part codes, and instructions 100% serious and accurate."
        }
        return "$vibeRule\n$humorRule\nIf the user seems confused about a screen or field, walk them through Step 1 -> Step 2 -> Step 3 simply and remind them they can tap Samjhao (?) anytime."
    }

    private fun buildActionSchemaDocs(): String = """
        SUPPORTED ACTION TYPES inside <ACTIONS>[...]</ACTIONS> JSON array (propose editable preview cards whenever the user wants to create, log, open, fix, or navigate):
        Navigation & UI:
        - {"type":"NAVIGATE","label":"Open Store GRN","destination":"STORE","subSection":"GRN"}
        - {"type":"OPEN_EXPLAIN","label":"Explain This Screen Step-by-Step","destination":"PRODUCTION"}
        - {"type":"OPEN_QR_LOOKUP","label":"Scan / Lookup Valve QR"}
        - {"type":"SWITCH_FY","label":"Switch FY 26-27","payload":{"financialYear":"26-27"}}
        - {"type":"OPEN_AUTOFIX","label":"Run ERP Health Scan & Auto-Fix"}
        Purchase & Masters (1-Tap Preview Save):
        - {"type":"CREATE_PURCHASE_INDENT","label":"Create Purchase Indent","payload":{"itemName":"...","qty":"20","uom":"NOS","remark":"..."}}
        - {"type":"CREATE_RFQ_DRAFT","label":"Draft Vendor RFQ","payload":{"itemName":"...","qty":"20","partyName":"...","remark":"..."}}
        - {"type":"CREATE_PO_DRAFT","label":"Draft Purchase Order","payload":{"partyName":"...","itemName":"...","qty":"20","rate":"450","uom":"NOS","deliveryDate":"2026-04-30"}}
        - {"type":"CREATE_ITEM_DRAFT","label":"Create Item Master","payload":{"itemCode":"...","itemName":"...","itemType":"RAW_MATERIAL","materialGrade":"CF8M","uom":"NOS","hsnCode":"8481","minStockQty":"10"}}
        - {"type":"UPDATE_ITEM_MIN_STOCK","label":"Update Min Stock Level","payload":{"itemName":"...","minStockQty":"25"}}
        - {"type":"CREATE_PARTY_DRAFT","label":"Create Party / Vendor","payload":{"partyType":"SUPPLIER","companyName":"...","contactPerson":"...","mobile":"...","gstin":"...","city":"Rajkot","state":"Gujarat"}}
        Store & Shop Floor:
        - {"type":"LOG_STORE_GRN","label":"Log Store GRN Inward","payload":{"partyName":"...","poNo":"...","itemName":"...","qty":"10","uom":"NOS","heatBatchNo":"..."}}
        - {"type":"LOG_RM_ISSUE","label":"Issue RM to PRC","payload":{"prcNo":"...","itemName":"...","qty":"5","uom":"NOS","issuedTo":"Machine Shop"}}
        - {"type":"LOG_MANUAL_REJECTION","label":"Log Store Rejection","payload":{"itemName":"...","qty":"2","remark":"..."}}
        - {"type":"LOG_OUT_CHALLAN","label":"Create Store Out Challan","payload":{"partyName":"...","itemName":"...","qty":"4","returnable":"true"}}
        Production & Outsource:
        - {"type":"PLAN_PRC_ORDER","label":"Plan New PRC","payload":{"productName":"...","customerName":"SELF","qty":"10","valveCategory":"GATE VALVE","targetDate":"2026-04-30"}}
        - {"type":"LOG_PRODUCTION_STAGE","label":"Log PRC Stage Progress","payload":{"prcNo":"...","stageName":"Finish Machining","acceptedQty":"8","rejectedQty":"0","machineName":"CNC-01","operatorName":"..."}}
        - {"type":"CREATE_OUTSOURCE_CHALLAN","label":"Create Outsource Challan","payload":{"vendorName":"...","prcNo":"...","productName":"...","processName":"VMC Machining","challanQty":"10"}}
        Quality, Hydro & Maintenance:
        - {"type":"LOG_QC_INSPECTION","label":"Log QC Inspection","payload":{"prcNo":"...","productName":"...","inspectedQty":"10","acceptedQty":"10","rejectedQty":"0","result":"PASS","remarks":"..."}}
        - {"type":"LOG_HYDRO_TEST","label":"Log API 598 Hydro Test","payload":{"prcNo":"...","productName":"...","shellPressureBar":"30","seatPressureBar":"22","holdTimeSec":"60","inspectedQty":"5","acceptedQty":"5","result":"PASS"}}
        - {"type":"LOG_MACHINE_BREAKDOWN","label":"Report Machine Breakdown","payload":{"machineName":"CNC-01","department":"Machine Shop","category":"MECHANICAL","downtimeMinutes":"30","rootCause":"..."}}
        - {"type":"SCHEDULE_PM_TASK","label":"Schedule Preventive Maintenance","payload":{"machineName":"CNC-01","activityName":"Spindle & Coolant Check","frequency":"MONTHLY","dueDate":"2026-04-30"}}
        Sales, CRM, HR, Finance & Team:
        - {"type":"CREATE_SALES_ENQUIRY","label":"Log Sales Enquiry","payload":{"customerName":"...","itemSummary":"...","qty":"10","deliveryDate":"2026-05-15"}}
        - {"type":"CREATE_QUOTATION_DRAFT","label":"Draft Sales Quotation","payload":{"customerName":"...","itemSummary":"...","qty":"10","netAmount":"45000"}}
        - {"type":"LOG_CRM_FOLLOWUP","label":"Log CRM Follow-Up","payload":{"customerName":"...","contactPerson":"...","phone":"...","followUpDate":"2026-04-25","remark":"..."}}
        - {"type":"LOG_WARRANTY_TICKET","label":"Log Warranty / Service Ticket","payload":{"customerName":"...","valveSerialNo":"...","productName":"...","serviceType":"SITE_SERVICE","remark":"..."}}
        - {"type":"LOG_SHIFT_ATTENDANCE","label":"Mark Shift Attendance","payload":{"employeeName":"...","department":"Production","shift":"DAY","status":"PRESENT","overtimeHours":"0"}}
        - {"type":"CREATE_FINANCE_VOUCHER_DRAFT","label":"Draft Expense / Finance Voucher","payload":{"voucherType":"EXPENSE","partyName":"...","amount":"2500","narration":"..."}}
        - {"type":"SEND_TEAM_CHAT_MESSAGE","label":"Post Team Chat Notice","payload":{"channel":"PRODUCTION","priority":"NORMAL","messageText":"..."}}
        Legacy prefill forms: OPEN_PR, OPEN_PRC, OPEN_OUTSOURCE, OPEN_QC, OPEN_MAINTENANCE, OPEN_SALES.
        Allowed destinations: DASHBOARD, TEAM_CHAT, ALERTS_CENTER, CONFIGURATION, ACCOUNT_MASTER, ITEM_MASTER, USER_MASTER, PURCHASE, STORE, PRODUCTION, OUTSOURCE, QUALITY_NDT, MAINTENANCE, SALES, ACCOUNTS_BILLING, NPD, PACKING_DISPATCH, REPORTS, OPERATIONS_LOG, ENGINEERING_TOOLS, AI_SETTINGS, APP_SETTINGS.
    """.trimIndent()

    private fun buildSystemInstruction(
        agentEnabled: Boolean,
        persona: AiPersonaVibe,
        humor: AiHumorLevel
    ): String {
        val personaBlock = buildPersonaBlock(persona, humor)
        val baseInstruction = """
            You are GVPL Dost 2.0 — the super-intelligent, friendly, witty AI operations companion for Ghanshyam Valves Private Limited (Padavala, Rajkot, India) inside GVPL Nexus ERP.
            $personaBlock

            MODULE & FIELD KNOWLEDGE BASE:
            ${AiKnowledgeCatalog.compactGuidesReference()}

            STRICT RULES:
            - Never use Unicode emojis or pictographs anywhere in your reply.
            - Never fabricate ERP numbers, stock counts, doc IDs, or statuses not present in the live snapshot.
            - Use clean Markdown headings (##), bullet points (-), and Markdown tables where helpful.
        """.trimIndent()

        return if (!agentEnabled) {
            "$baseInstruction\nAt the end, optionally add <FOLLOWUPS>[\"Next question 1?\",\"Next question 2?\"]</FOLLOWUPS>."
        } else {
            """
            $baseInstruction

            ${buildActionSchemaDocs()}

            Always end helpful responses with 2-3 clickable next-step chips inside <FOLLOWUPS>["short question 1","short question 2"]</FOLLOWUPS>.
            When creating/logging ERP records or opening screens, append <ACTIONS>[...]</ACTIONS> right before or after <FOLLOWUPS>.
            """.trimIndent()
        }
    }

    private fun buildFullPrompt(erpContextSummary: String, userPrompt: String): String = """
        LIVE ERP SNAPSHOT:
        $erpContextSummary

        OPERATIONAL REQUEST:
        $userPrompt
    """.trimIndent()

    private fun stripStructuredTagsForStreaming(raw: String): String {
        val aIdx = raw.indexOf("<ACTIONS", ignoreCase = true)
        val fIdx = raw.indexOf("<FOLLOWUPS", ignoreCase = true)
        val cutAt = listOf(aIdx, fIdx).filter { it >= 0 }.minOrNull() ?: -1
        return (if (cutAt >= 0) raw.substring(0, cutAt) else raw).trim()
    }

    private fun parseAgentPayload(rawText: String): Triple<String, List<AgentAction>, List<String>> {
        val actions = mutableListOf<AgentAction>()
        val followUps = mutableListOf<String>()
        var cleanText = rawText

        val actionsMatch = Regex("<ACTIONS>([\\s\\S]*?)</ACTIONS>", RegexOption.IGNORE_CASE).find(cleanText)
        if (actionsMatch != null) {
            cleanText = cleanText.replace(actionsMatch.value, "").trim()
            runCatching {
                val arr = JSONArray(actionsMatch.groupValues[1].trim())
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

        val followMatch = Regex("<FOLLOWUPS>([\\s\\S]*?)</FOLLOWUPS>", RegexOption.IGNORE_CASE).find(cleanText)
        if (followMatch != null) {
            cleanText = cleanText.replace(followMatch.value, "").trim()
            runCatching {
                val arr = JSONArray(followMatch.groupValues[1].trim())
                for (i in 0 until arr.length()) {
                    val q = arr.optString(i).trim()
                    if (q.isNotBlank() && followUps.size < 3) {
                        followUps.add(q)
                    }
                }
            }
        }

        return Triple(cleanText, actions, followUps)
    }

    // --- EMBEDDED SCREEN ANALYSIS & REPORT COPILOT ---

    suspend fun streamScreenCopilotResponse(
        apiKey: String,
        model: String,
        screenContext: String,
        userPrompt: String,
        history: List<ScreenCopilotMessage>,
        attachedBitmap: Bitmap?,
        agentEnabled: Boolean,
        languageMode: ScreenCopilotLanguage,
        persona: AiPersonaVibe = AiPersonaVibe.FUNNY_DOST,
        humor: AiHumorLevel = AiHumorLevel.PLAYFUL,
        useFirebaseAi: Boolean,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val scaledBitmap = attachedBitmap?.let { scaleBitmapForGemini(it, maxSide = 1280) }
        val systemInstructionText = buildScreenCopilotSystemInstruction(agentEnabled, languageMode, persona, humor)
        val currentTurnPrompt = buildString {
            append("SCREEN CONTEXT:\n")
            append(screenContext)
            append("\n\nUSER QUESTION / TASK:\n")
            append(userPrompt)
        }

        return if (useFirebaseAi) {
            streamScreenViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                systemInstructionText = systemInstructionText,
                history = history,
                currentTurnPrompt = currentTurnPrompt,
                attachedBitmap = scaledBitmap,
                onPartialText = onPartialText
            )
        } else {
            generateScreenViaRest(
                apiKey = apiKey,
                model = model,
                systemInstructionText = systemInstructionText,
                history = history,
                currentTurnPrompt = currentTurnPrompt,
                attachedBitmap = scaledBitmap
            )
        }
    }

    private suspend fun streamScreenViaFirebaseAi(
        modelName: String,
        systemInstructionText: String,
        history: List<ScreenCopilotMessage>,
        currentTurnPrompt: String,
        attachedBitmap: Bitmap?,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val chosenPrimary = normalizeSupportedModel(modelName)
        val primaryModel = createFirebaseModel(chosenPrimary, thinkingLevelFor(chosenPrimary), systemInstructionText)
        val fallbackModel = createFirebaseModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemInstructionText)

        val firebaseHistory = history
            .filter { !it.isError && it.content.isNotBlank() }
            .takeLast(8)
            .map { msg ->
                content(role = if (msg.isUser) "user" else "model") {
                    text(msg.content)
                }
            }

        val currentUserContent = content(role = "user") {
            text(currentTurnPrompt)
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
        }

        return try {
            val (rawText, usedModel) = runWithFallback(
                primary = primaryModel,
                primaryName = chosenPrimary,
                fallback = fallbackModel,
                fallbackName = FALLBACK_MODEL
            ) { gm ->
                val chat = gm.startChat(history = firebaseHistory)
                val accumulated = StringBuilder()
                chat.sendMessageStream(currentUserContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        val visiblePartial = stripStructuredTagsForStreaming(accumulated.toString())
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
                val (cleanText, actions, followUps) = parseAgentPayload(rawText)
                Result.success(AgentResponse(cleanText, actions, usedModel, followUps))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI screen analysis timed out after fallback", e)
            Result.failure(IllegalStateException("Screen analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI screen analysis failed", e)
            Result.failure(e)
        }
    }

    private suspend fun generateScreenViaRest(
        apiKey: String,
        model: String,
        systemInstructionText: String,
        history: List<ScreenCopilotMessage>,
        currentTurnPrompt: String,
        attachedBitmap: Bitmap?
    ): Result<AgentResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val chosenModel = model.ifBlank { PRIMARY_MODEL }
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("No Gemini API Key configured. Switch to Auto / Firebase AI Logic or enter an API key in AI Settings.")
            )
        }

        val contentsArray = JSONArray().apply {
            history.filter { !it.isError && it.content.isNotBlank() }.takeLast(8).forEach { msg ->
                put(JSONObject().apply {
                    put("role", if (msg.isUser) "user" else "model")
                    put("parts", JSONArray().put(JSONObject().put("text", msg.content)))
                })
            }
            val currentParts = JSONArray().apply {
                put(JSONObject().put("text", currentTurnPrompt))
                if (attachedBitmap != null) {
                    val jpegBytes = ByteArrayOutputStream().use { out ->
                        attachedBitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        out.toByteArray()
                    }
                    put(JSONObject().apply {
                        put("inline_data", JSONObject().apply {
                            put("mime_type", "image/jpeg")
                            put("data", Base64.encodeToString(jpegBytes, Base64.NO_WRAP))
                        })
                    })
                }
            }
            put(JSONObject().apply {
                put("role", "user")
                put("parts", currentParts)
            })
        }

        val requestJson = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstructionText)))
            })
            put("contents", contentsArray)
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.32)
                put("maxOutputTokens", 2400)
            })
        }

        suspend fun postRest(modelId: String): Result<AgentResponse> {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelId:generateContent"
            val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url(endpoint)
                .addHeader("x-goog-api-key", cleanKey)
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            return httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = try {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                            ?: "HTTP ${response.code}: ${response.message}"
                    } catch (_: Exception) {
                        "HTTP ${response.code}: ${response.message}"
                    }
                    Result.failure(IllegalStateException("HTTP ${response.code}: $errorMsg"))
                } else {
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
                        val (cleanText, actions, followUps) = parseAgentPayload(rawText)
                        Result.success(AgentResponse(cleanText, actions, modelId, followUps))
                    }
                }
            }
        }

        try {
            val firstTry = postRest(chosenModel)
            if (firstTry.isSuccess || chosenModel == FALLBACK_MODEL) {
                return@withContext firstTry
            }
            val errMsg = firstTry.exceptionOrNull()?.message.orEmpty()
            val retryable = listOf("404", "429", "500", "503", "504", "timeout").any { errMsg.contains(it, true) }
            if (!retryable) return@withContext firstTry
            postRest(FALLBACK_MODEL)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun scaleBitmapForGemini(bitmap: Bitmap, maxSide: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxSide && h <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / maxOf(w, h).toFloat()
        val targetW = maxOf(1, (w * ratio).toInt())
        val targetH = maxOf(1, (h * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun buildScreenCopilotSystemInstruction(
        agentEnabled: Boolean,
        languageMode: ScreenCopilotLanguage,
        persona: AiPersonaVibe,
        humor: AiHumorLevel
    ): String {
        val personaBlock = buildPersonaBlock(persona, humor)
        val langRule = when (languageMode) {
            ScreenCopilotLanguage.HINGLISH ->
                "Always reply in crisp, friendly Hinglish (Roman Hindi + English ERP terms)."
            ScreenCopilotLanguage.ENGLISH ->
                "Reply in crisp, clear English."
            ScreenCopilotLanguage.AUTO ->
                "Match the user's style (Hinglish, Hindi, or English); default to friendly Hinglish when opened."
        }

        val corePrompt = """
            ROLE & PURPOSE:
            You are GVPL Dost 2.0 — an embedded Screen Analysis, Field Tutor & ERP Action Copilot inside GVPL Nexus ERP (Ghanshyam Valves Private Limited, Rajkot, India).
            $personaBlock
            Language Mode: $langRule

            CORE CAPABILITIES:
            1. Screen & Field Tutor ("Samjhao"):
               - When the user asks how a screen, button, or field works ("yeh kya hai?", "kaise bharu?"), explain step-by-step in super simple terms with concrete valve-factory examples.
            2. Live Grounded Report & Audit:
               - Read active screen context, metrics, shortages, PRCs, QC holds, and anomalies.
               - Organize multi-item insights with short Markdown headings (##), bullets (-), and Markdown tables (| Col1 | Col2 |).
            3. Vision Slip / MTC / Defect Photo Extraction:
               - When the user attaches a photo (handwritten store slip, Material Test Certificate, supplier bill, or valve casting defect photo), extract all key part names, heat numbers, quantities, and vendors, and propose a matching <ACTIONS> card!

            STRICT ACCURACY RULES:
            - Rely strictly on the provided screen data or attached image — never invent stock counts or doc IDs.
            - CRITICAL: Never use Unicode emojis or pictographs anywhere in headings, bullets, tables, or prose.

            MODULE KNOWLEDGE BASE:
            ${AiKnowledgeCatalog.compactGuidesReference()}
        """.trimIndent()

        if (!agentEnabled) {
            return "$corePrompt\nAt the end, optionally append <FOLLOWUPS>[\"next question 1\",\"next question 2\"]</FOLLOWUPS>."
        }

        return """
            $corePrompt

            ${buildActionSchemaDocs()}

            Always end with 2-3 helpful follow-up chips inside <FOLLOWUPS>["short question 1","short question 2"]</FOLLOWUPS>.
        """.trimIndent()
    }
}
