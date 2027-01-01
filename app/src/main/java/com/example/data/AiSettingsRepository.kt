package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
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
import kotlinx.coroutines.delay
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
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private const val TAG = "AiSettingsRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private val FIREBASE_MODEL_CHAIN = listOf(
    "gemini-4-hydrogen",
    "gemini-3.8-flash",
    "gemini-3.5-flash-lite",
    "gemini-4-argon"
)
private const val PRIMARY_TIMEOUT_MS = 22_000L
private const val FALLBACK_TIMEOUT_MS = 28_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:404|429|500|503|504)\\b")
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
    "timeout",
    "timed out",
    "network",
    "try again later",
    "not found",
    "model_not_found",
    "not supported"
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
    val aiLanguage: ScreenCopilotLanguage = ScreenCopilotLanguage.AUTO,
    val autoSpeak: Boolean = false,
    val ttsSpeed: Float = 1.0f,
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
    val latencyMs: Long = 0L,
    val modelUsed: String = ""
)

data class AgentResponse(
    val text: String,
    val actions: List<AgentAction>,
    val modelUsed: String,
    val followUps: List<String> = emptyList(),
    val isFallbackOffline: Boolean = false,
    val fallbackReason: String = "",
    val modelsAttempted: List<String> = emptyList(),
    val reasoningContent: String = "",
    val providerUsed: String = "DEFAULT",
    val clarify: NexusClarifyRequest? = null,
    val nexusPlan: NexusPlan? = null
)

enum class ScreenCopilotLanguage(val label: String, val localeTag: String) {
    AUTO("Auto", "en-IN"),
    ENGLISH("English", "en-IN"),
    HINDI("Hindi", "hi-IN"),
    HINGLISH("Hinglish", "hi-IN"),
    GUJARATI("Gujarati", "gu-IN"),
    MARATHI("Marathi", "mr-IN"),
    TAMIL("Tamil", "ta-IN")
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
    val isError: Boolean = false,
    val isFallbackOffline: Boolean = false,
    val fallbackReason: String = "",
    val feedback: String? = null,
    val reasoningContent: String = "",
    val providerUsed: String = "DEFAULT"
)

class AiSettingsRepository(private val context: Context) {
    internal val appContext: Context get() = context.applicationContext
    private val keyApiKey = stringPreferencesKey("gemini_api_key")
    private val keyModel = stringPreferencesKey("gemini_model")
    private val keyPref = stringPreferencesKey("gemini_key_preference")
    private val keyLegacyMigrated = booleanPreferencesKey("legacy_gemini_migrated_v1")
    private val keyAgentEnabled = booleanPreferencesKey("gemini_agent_enabled")
    private val keyPersonaVibe = stringPreferencesKey("dost_persona_vibe")
    private val keyHumorLevel = stringPreferencesKey("dost_humor_level")
    private val keyAiLanguage = stringPreferencesKey("dost_ai_language")
    private val keyAutoSpeak = booleanPreferencesKey("dost_auto_speak")
    private val keyTtsSpeed = floatPreferencesKey("dost_tts_speed")
    private val keyFavCommands = stringSetPreferencesKey("dost_fav_commands")

    private val activeScopeFlow = kotlinx.coroutines.flow.MutableStateFlow("")

    private fun scopedApiKey(scope: String) =
        if (scope.isBlank()) keyApiKey else stringPreferencesKey("gemini_api_key_u_$scope")
    private fun scopedModel(scope: String) =
        if (scope.isBlank()) keyModel else stringPreferencesKey("gemini_model_u_$scope")
    private fun scopedPref(scope: String) =
        if (scope.isBlank()) keyPref else stringPreferencesKey("gemini_key_preference_u_$scope")

    suspend fun setActiveUserScope(uid: String?, email: String?) {
        val nextScope = AiProviderRepository.normalizeUserScopeKey(uid, email)
        if (nextScope.isNotBlank()) {
            context.aiSettingsDataStore.edit { prefs ->
                if (prefs[keyLegacyMigrated] != true) {
                    val legacyKeyVal = SecureSecretCipher.decryptSecret(appContext, prefs[keyApiKey]).trim()
                    if (legacyKeyVal.isNotBlank() && prefs[scopedApiKey(nextScope)] == null) {
                        prefs[scopedApiKey(nextScope)] = SecureSecretCipher.encryptSecret(appContext, legacyKeyVal)
                        prefs[keyModel]?.let { prefs[scopedModel(nextScope)] = it }
                        prefs[keyPref]?.let { prefs[scopedPref(nextScope)] = it }
                    }
                    prefs.remove(keyApiKey)
                    prefs.remove(keyModel)
                    prefs.remove(keyPref)
                    prefs[keyLegacyMigrated] = true
                }
            }
        }
        activeScopeFlow.value = nextScope
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    val settingsFlow: Flow<AiSettingsState> = kotlinx.coroutines.flow.combine(
        activeScopeFlow,
        context.aiSettingsDataStore.data
    ) { scope, prefs ->
        val rawStoredKey = if (scope.isBlank()) "" else prefs[scopedApiKey(scope)] ?: ""
        val apiKeyVal = if (rawStoredKey.isBlank()) "" else SecureSecretCipher.decryptSecret(appContext, rawStoredKey)
        val savedModel = (if (scope.isBlank()) null else prefs[scopedModel(scope)]) ?: ErpConstants.AI_MODELS.first()
        val savedPref = (if (scope.isBlank()) null else prefs[scopedPref(scope)])?.let { raw ->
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
        val language = prefs[keyAiLanguage]?.let { raw ->
            ScreenCopilotLanguage.entries.firstOrNull { it.name == raw }
        } ?: ScreenCopilotLanguage.AUTO
        val favs = prefs[keyFavCommands] ?: setOf("cmd_explain_screen", "cmd_low_stock", "cmd_prc_delay", "cmd_hydro_log")
        AiSettingsState(
            apiKey = apiKeyVal,
            selectedModel = resolvedModel,
            keyPreference = savedPref,
            agentEnabled = prefs[keyAgentEnabled] ?: true,
            personaVibe = vibe,
            humorLevel = humor,
            aiLanguage = language,
            autoSpeak = prefs[keyAutoSpeak] ?: false,
            ttsSpeed = (prefs[keyTtsSpeed] ?: 1.0f).coerceIn(0.6f, 2.0f),
            favoriteCommandIds = favs
        )
    }

    fun loadCachedLearningRules(): List<AiLearningRuleRecord> =
        AiLearningLocalCache.load(context)

    fun saveCachedLearningRules(rules: List<AiLearningRuleRecord>) {
        AiLearningLocalCache.save(context, rules)
    }

    suspend fun saveSettings(
        apiKey: String,
        model: String,
        keyPreference: AiKeyPreference = AiKeyPreference.AUTO,
        agentEnabled: Boolean = true,
        personaVibe: AiPersonaVibe? = null,
        humorLevel: AiHumorLevel? = null,
        aiLanguage: ScreenCopilotLanguage? = null,
        autoSpeak: Boolean? = null,
        ttsSpeed: Float? = null
    ) {
        val validModel = when {
            model in ErpConstants.AI_MODELS -> model
            keyPreference != AiKeyPreference.FIREBASE_AI && model in ErpConstants.LEGACY_AI_MODELS -> model
            else -> normalizeSupportedModel(model)
        }
        val scope = activeScopeFlow.value
        context.aiSettingsDataStore.edit { prefs ->
            if (scope.isNotBlank()) {
                prefs[scopedApiKey(scope)] = SecureSecretCipher.encryptSecret(appContext, apiKey.trim())
                prefs[scopedModel(scope)] = validModel
                prefs[scopedPref(scope)] = keyPreference.name
            }
            prefs[keyAgentEnabled] = agentEnabled
            if (personaVibe != null) prefs[keyPersonaVibe] = personaVibe.name
            if (humorLevel != null) prefs[keyHumorLevel] = humorLevel.name
            if (aiLanguage != null) prefs[keyAiLanguage] = aiLanguage.name
            if (autoSpeak != null) prefs[keyAutoSpeak] = autoSpeak
            if (ttsSpeed != null) prefs[keyTtsSpeed] = ttsSpeed.coerceIn(0.6f, 2.0f)
        }
    }

    suspend fun saveDostPreferences(
        personaVibe: AiPersonaVibe,
        humorLevel: AiHumorLevel,
        aiLanguage: ScreenCopilotLanguage? = null,
        autoSpeak: Boolean,
        ttsSpeed: Float? = null
    ) {
        context.aiSettingsDataStore.edit { prefs ->
            prefs[keyPersonaVibe] = personaVibe.name
            prefs[keyHumorLevel] = humorLevel.name
            if (aiLanguage != null) prefs[keyAiLanguage] = aiLanguage.name
            prefs[keyAutoSpeak] = autoSpeak
            if (ttsSpeed != null) prefs[keyTtsSpeed] = ttsSpeed.coerceIn(0.6f, 2.0f)
        }
    }

    suspend fun saveTtsSpeed(speed: Float) {
        context.aiSettingsDataStore.edit { prefs ->
            prefs[keyTtsSpeed] = speed.coerceIn(0.6f, 2.0f)
        }
    }

    suspend fun toggleFavoriteCommand(commandId: String) {
        context.aiSettingsDataStore.edit { prefs ->
            val current = prefs[keyFavCommands] ?: emptySet()
            prefs[keyFavCommands] = if (commandId in current) current - commandId else current + commandId
        }
    }

    suspend fun clearApiKey() {
        val scope = activeScopeFlow.value
        if (scope.isBlank()) return
        context.aiSettingsDataStore.edit { prefs ->
            prefs.remove(scopedApiKey(scope))
        }
    }

    fun resolveEffectiveCredentials(
        local: AiSettingsState,
        shared: SharedAiConfig?,
        adminSharedKey: String = ""
    ): ResolvedAiCredentials = AiSettingsEngine.resolveCredentials(local, shared, adminSharedKey)

    suspend fun testConnection(
        apiKey: String,
        model: String,
        useFirebaseAi: Boolean = false
    ): AiTestResult {
        val cleanKey = apiKey.trim()
        val shouldUseFirebase = useFirebaseAi
        if (!shouldUseFirebase) {
            val check = AiSettingsEngine.validateApiKeyFormat(cleanKey)
            if (check.isBlank) {
                return AiTestResult(false, "Enter a Gemini API key first, or switch to Auto / Firebase AI Logic.")
            }
            if (!check.isValid) {
                return AiTestResult(false, check.message)
            }
        }
        val start = System.currentTimeMillis()
        val probeInstruction = "You are a connectivity check for GVPL Nexus ERP. Reply briefly without emojis."
        val probePrompt = "Reply with exact text: GVPL DOST AI READY"
        return try {
            val reply = if (shouldUseFirebase) {
                val candidates = buildCandidateChain(normalizeSupportedModel(model), firebaseOnly = true)
                try {
                    val (rawText, usedModel, attempted) = runChainWithBackoff(
                        candidates = candidates,
                        systemInstructionText = probeInstruction,
                        temperatureValue = 0.0f
                    ) { gm ->
                        val res = gm.generateContent(probePrompt)
                        res.text.orEmpty().trim()
                    }
                    if (rawText.isBlank()) {
                        Result.failure(IllegalStateException("Gemini returned an empty probe response."))
                    } else {
                        Result.success(AgentResponse(rawText, emptyList(), usedModel, modelsAttempted = attempted))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            } else {
                generateProbeViaRest(cleanKey, model, probeInstruction, probePrompt)
            }
            val elapsed = System.currentTimeMillis() - start
            reply.fold(
                onSuccess = { res ->
                    AiTestResult(
                        success = true,
                        message = "Connected (${res.modelUsed}) in ${elapsed} ms: ${res.text.take(100)}",
                        latencyMs = elapsed,
                        modelUsed = res.modelUsed
                    )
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
            AiTestResult(false, e.localizedMessage ?: "Error while testing Gemini AI", System.currentTimeMillis() - start)
        }
    }

    private suspend fun generateProbeViaRest(
        apiKey: String,
        model: String,
        systemInstruction: String,
        prompt: String
    ): Result<AgentResponse> = withContext(Dispatchers.IO) {
        val requestJson = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.0)
                put("maxOutputTokens", 48)
            })
        }
        val candidates = buildCandidateChain(model, firebaseOnly = false)
        var lastError: Throwable = IllegalStateException("No response from Gemini")
        val attempted = mutableListOf<String>()
        for (candidateId in candidates) {
            attempted += candidateId
            try {
                val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$candidateId:generateContent"
                val request = Request.Builder()
                    .url(endpoint)
                    .addHeader("x-goog-api-key", apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                val outcome = httpClient.newCall(request).execute().use { response ->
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
                        val text = JSONObject(rawBody)
                            .optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts")
                            ?.optJSONObject(0)?.optString("text").orEmpty().trim()
                        if (text.isBlank()) {
                            Result.failure(IllegalStateException("Model returned empty probe text."))
                        } else {
                            Result.success(AgentResponse(text, emptyList(), candidateId, modelsAttempted = attempted))
                        }
                    }
                }
                if (outcome.isSuccess) return@withContext outcome
                val err = outcome.exceptionOrNull() ?: IllegalStateException("REST probe error")
                lastError = err
                if (!isTransientAiFailure(err)) return@withContext outcome
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isTransientAiFailure(e)) return@withContext Result.failure(e)
            }
        }
        Result.failure(lastError)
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
        languageMode: ScreenCopilotLanguage = ScreenCopilotLanguage.AUTO,
        learningMemoryBlock: String = "",
        extraSystemInstruction: String = "",
        offlineFallbackInput: OfflineBrainInput? = null,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val cloudResult = if (useFirebaseAi) {
            streamViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                erpContextSummary = erpContextSummary,
                userPrompt = userPrompt,
                agentEnabled = agentEnabled,
                persona = persona,
                humor = humor,
                languageMode = languageMode,
                learningMemoryBlock = learningMemoryBlock,
                extraSystemInstruction = extraSystemInstruction,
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
                humor = humor,
                languageMode = languageMode,
                learningMemoryBlock = learningMemoryBlock,
                extraSystemInstruction = extraSystemInstruction
            )
        }
        if (cloudResult.isSuccess || offlineFallbackInput == null) {
            return cloudResult
        }
        val errMsg = cloudResult.exceptionOrNull()?.localizedMessage ?: "Cloud Gemini unavailable"
        Log.w(TAG, "Cloud AI failed across chain ($errMsg); serving Offline ERP Brain reply.")
        return Result.success(
            OfflineErpBrain.generateOfflineBrainReply(
                offlineFallbackInput.copy(fallbackReason = errMsg)
            )
        )
    }

    private suspend fun streamViaFirebaseAi(
        modelName: String,
        erpContextSummary: String,
        userPrompt: String,
        agentEnabled: Boolean,
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        languageMode: ScreenCopilotLanguage,
        learningMemoryBlock: String = "",
        extraSystemInstruction: String = "",
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val chosenPrimary = normalizeSupportedModel(modelName)
        val systemInstructionText = buildSystemInstruction(
            agentEnabled = agentEnabled,
            persona = persona,
            humor = humor,
            languageMode = languageMode,
            learningMemoryBlock = learningMemoryBlock,
            extraSystemInstruction = extraSystemInstruction
        )
        val temp = resolveTemperature(persona, humor)
        val candidates = buildCandidateChain(chosenPrimary, firebaseOnly = true)
        val fullPrompt = buildFullPrompt(erpContextSummary, userPrompt, persona, humor, languageMode)

        return try {
            val (rawText, usedModel, attempted) = runChainWithBackoff(
                candidates = candidates,
                systemInstructionText = systemInstructionText,
                temperatureValue = temp
            ) { gm ->
                val accumulated = StringBuilder()
                gm.generateContentStream(fullPrompt).collect { chunk ->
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
                val nexusParsed = NexusAgentEngine.parseNexusAgentBlocks(rawText)
                val (cleanText, actions, followUps) = parseAgentPayload(nexusParsed.cleanText)
                Result.success(
                    AgentResponse(
                        text = cleanText,
                        actions = actions,
                        modelUsed = usedModel,
                        followUps = followUps,
                        modelsAttempted = attempted,
                        clarify = nexusParsed.clarify,
                        nexusPlan = nexusParsed.plan
                    )
                )
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI generation timed out across fallback chain", e)
            Result.failure(IllegalStateException("Cloud models timed out under high demand."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed across fallback chain", e)
            Result.failure(e)
        }
    }

    private fun normalizeSupportedModel(raw: String): String =
        AiSettingsEngine.normalizeSupportedModel(raw)

    private fun thinkingLevelFor(modelName: String): ThinkingLevel = when (modelName) {
        FALLBACK_MODEL -> ThinkingLevel.MINIMAL
        else -> ThinkingLevel.LOW // gemini-4-hydrogen, gemini-3.8-flash, gemini-4-argon reject MINIMAL with HTTP 400
    }

    private fun resolveTemperature(persona: AiPersonaVibe, humor: AiHumorLevel): Float = when {
        humor == AiHumorLevel.OFF || persona == AiPersonaVibe.EXECUTIVE -> 0.15f
        persona == AiPersonaVibe.FUNNY_DOST && humor == AiHumorLevel.PLAYFUL -> 0.40f
        else -> 0.25f
    }

    private fun createFirebaseModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstructionText: String,
        temperatureValue: Float = 0.25f
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            temperature = temperatureValue
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemInstructionText) }
    )

    private fun buildCandidateChain(primaryModel: String, firebaseOnly: Boolean): List<String> =
        AiSettingsEngine.buildCandidateChain(primaryModel, firebaseOnly)

    private fun isTransientAiFailure(e: Throwable): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is TimeoutCancellationException || e is IOException) {
            return true
        }
        val message = e.message.orEmpty().lowercase()
        if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
            return false
        }
        if (e is ServerException) {
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
            TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
    }

    private data class ChainResult<T>(val value: T, val modelUsed: String, val attempted: List<String>)

    private suspend fun <T> runChainWithBackoff(
        candidates: List<String>,
        systemInstructionText: String,
        temperatureValue: Float,
        block: suspend (GenerativeModel) -> T
    ): ChainResult<T> {
        var lastError: Exception? = null
        val attempted = mutableListOf<String>()
        for ((modelIdx, candidateName) in candidates.withIndex()) {
            attempted += candidateName
            val gm = createFirebaseModel(
                modelName = candidateName,
                level = thinkingLevelFor(candidateName),
                systemInstructionText = systemInstructionText,
                temperatureValue = temperatureValue
            )
            val maxAttemptsForModel = if (modelIdx == 0) 2 else 1
            for (attempt in 0 until maxAttemptsForModel) {
                try {
                    val timeoutMs = if (modelIdx == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
                    val res = withTimeout(timeoutMs) { block(gm) }
                    return ChainResult(res, candidateName, attempted)
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) {
                        currentCoroutineContext().ensureActive()
                        lastError = e
                        Log.w(TAG, "Model $candidateName timed out (attempt ${attempt + 1})", e)
                    } else {
                        throw e
                    }
                } catch (e: Exception) {
                    lastError = e
                    Log.w(TAG, "Model $candidateName failed (attempt ${attempt + 1}): ${e.message}", e)
                    if (!isTransientAiFailure(e)) {
                        throw e
                    }
                }
                if (attempt + 1 < maxAttemptsForModel) {
                    val backoffMs = (350L shl attempt) + Random.nextLong(40L, 200L)
                    delay(backoffMs)
                }
            }
        }
        throw (lastError ?: IllegalStateException("All Gemini models are currently unavailable."))
    }

    // Preserved API-key REST path with multi-model fallback + backoff
    suspend fun generateAgentResponse(
        apiKey: String,
        model: String,
        erpContextSummary: String,
        userPrompt: String,
        agentEnabled: Boolean,
        persona: AiPersonaVibe = AiPersonaVibe.FUNNY_DOST,
        humor: AiHumorLevel = AiHumorLevel.PLAYFUL,
        languageMode: ScreenCopilotLanguage = ScreenCopilotLanguage.AUTO,
        learningMemoryBlock: String = "",
        extraSystemInstruction: String = ""
    ): Result<AgentResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val chosenModel = model.ifBlank { ErpConstants.AI_MODELS.first() }
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("No Gemini API Key configured. Switch to Auto / Firebase AI Logic or enter an API key in AI Settings.")
            )
        }
        val systemInstruction = buildSystemInstruction(
            agentEnabled = agentEnabled,
            persona = persona,
            humor = humor,
            languageMode = languageMode,
            learningMemoryBlock = learningMemoryBlock,
            extraSystemInstruction = extraSystemInstruction
        )
        val fullPrompt = buildFullPrompt(erpContextSummary, userPrompt, persona, humor, languageMode)
        val requestJson = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", fullPrompt)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", resolveTemperature(persona, humor).toDouble())
                put("maxOutputTokens", 2200)
            })
        }

        val candidates = buildCandidateChain(chosenModel, firebaseOnly = false)
        var lastError: Throwable = IllegalStateException("No response from Gemini")
        val attempted = mutableListOf<String>()

        for ((idx, candidateId) in candidates.withIndex()) {
            attempted += candidateId
            val maxTries = if (idx == 0) 2 else 1
            for (attempt in 0 until maxTries) {
                try {
                    val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$candidateId:generateContent"
                    val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                    val request = Request.Builder()
                        .url(endpoint)
                        .addHeader("x-goog-api-key", cleanKey)
                        .addHeader("Content-Type", "application/json")
                        .post(body)
                        .build()

                    val outcome = httpClient.newCall(request).execute().use { response ->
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
                            val candidatesArr = json.optJSONArray("candidates")
                            val parts = candidatesArr?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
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
                                val nexusParsed = NexusAgentEngine.parseNexusAgentBlocks(rawText)
                                val (cleanText, actions, followUps) = parseAgentPayload(nexusParsed.cleanText)
                                Result.success(
                                    AgentResponse(
                                        text = cleanText,
                                        actions = actions,
                                        modelUsed = candidateId,
                                        followUps = followUps,
                                        modelsAttempted = attempted,
                                        clarify = nexusParsed.clarify,
                                        nexusPlan = nexusParsed.plan
                                    )
                                )
                            }
                        }
                    }
                    if (outcome.isSuccess) return@withContext outcome
                    val err = outcome.exceptionOrNull() ?: IllegalStateException("REST error")
                    lastError = err
                    if (!isTransientAiFailure(err)) return@withContext outcome
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    if (!isTransientAiFailure(e)) return@withContext Result.failure(e)
                }
                if (attempt + 1 < maxTries) {
                    delay((350L shl attempt) + Random.nextLong(40L, 180L))
                }
            }
        }
        Result.failure(lastError)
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
            "GUJARATI" -> "clear everyday Gujarati in Gujarati script (keep ERP terms like PRC, GRN, PO clear)"
            "MARATHI" -> "clear everyday Marathi in Devanagari script (keep ERP terms like PRC, GRN, PO clear)"
            "TAMIL" -> "clear everyday Tamil in Tamil script (keep ERP terms like PRC, GRN, PO clear)"
            else -> "warm friendly Hinglish (Roman script Hindi + English ERP terms)"
        }
        val targetLangMode = ScreenCopilotLanguage.entries.firstOrNull {
            it.name.equals(targetLabel, ignoreCase = true)
        } ?: ScreenCopilotLanguage.ENGLISH
        val prompt = "Translate/rewrite this into $targetInstruction:\n\n$text"
        return if (useFirebaseAi) {
            streamViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                erpContextSummary = sys,
                userPrompt = prompt,
                agentEnabled = false,
                persona = AiPersonaVibe.EXECUTIVE,
                humor = AiHumorLevel.OFF,
                languageMode = targetLangMode,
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
                humor = AiHumorLevel.OFF,
                languageMode = targetLangMode
            ).map { it.text }
        }
    }

    private fun buildLanguageDirective(
        languageMode: ScreenCopilotLanguage,
        persona: AiPersonaVibe
    ): String = when (languageMode) {
        ScreenCopilotLanguage.ENGLISH ->
            "LANGUAGE LOCK (MANDATORY): Reply 100% in clear, natural English ONLY. Do NOT use Hindi, Hinglish, or phrases like 'Arre', 'Boss', 'Dost Quick Take', 'kya', 'hain', or 'karo'. Use English headings only."
        ScreenCopilotLanguage.HINDI ->
            "LANGUAGE LOCK (MANDATORY): Reply in simple, clear Hindi using Devanagari script (keep technical codes like PRC, GRN, PO, API 598, IBR in Latin/uppercase for clarity). Use Hindi headings."
        ScreenCopilotLanguage.HINGLISH ->
            "LANGUAGE LOCK (MANDATORY): Reply in natural Hinglish (conversational Hindi in Roman script + English ERP terms)."
        ScreenCopilotLanguage.GUJARATI ->
            "LANGUAGE LOCK (MANDATORY): Reply in clear, natural Gujarati using Gujarati script (ગુજરાતી), keeping technical codes like PRC, GRN, PO, API 598, IBR in Latin/uppercase for clarity. Use Gujarati headings."
        ScreenCopilotLanguage.MARATHI ->
            "LANGUAGE LOCK (MANDATORY): Reply in clear, natural Marathi using Devanagari script (मराठी), keeping technical codes like PRC, GRN, PO, API 598, IBR in Latin/uppercase for clarity. Use Marathi headings."
        ScreenCopilotLanguage.TAMIL ->
            "LANGUAGE LOCK (MANDATORY): Reply in clear, natural Tamil using Tamil script (தமிழ்), keeping technical codes like PRC, GRN, PO, API 598, IBR in Latin/uppercase for clarity. Use Tamil headings."
        ScreenCopilotLanguage.AUTO -> when (persona) {
            AiPersonaVibe.EXECUTIVE ->
                "LANGUAGE RULE: Match the language of the user's current request (default to crisp English when unclear)."
            AiPersonaVibe.SIMPLE_HINDI ->
                "LANGUAGE RULE: Reply in simple everyday Hindi (Devanagari) unless the user explicitly writes in another language."
            AiPersonaVibe.FUNNY_DOST ->
                "LANGUAGE RULE: Match the user's current message language (English, Hindi, Hinglish, Gujarati, Marathi, or Tamil); default to friendly Hinglish when unclear."
        }
    }

    private fun buildPersonaBlock(
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        languageMode: ScreenCopilotLanguage
    ): String {
        val vibeRule = when (persona) {
            AiPersonaVibe.EXECUTIVE ->
                "PERSONA (BOSS BRIEF): Act as a crisp Executive Operations Director — lead with direct bullet takeaways, quantified risks, financial impact, and clear ownership. Never use casual greetings or buddy slang."
            AiPersonaVibe.SIMPLE_HINDI ->
                "PERSONA (SIMPLE GUIDE): Act as a patient, respectful shop-floor guide who explains ERP controls and valve operations in clear, easy-to-follow steps for helpers, operators, and storekeepers."
            AiPersonaVibe.FUNNY_DOST ->
                "PERSONA (GVPL DOST): Act as GVPL Dost — a warm, smart factory colleague from Rajkot who explains ERP & valve workflows clearly for operators, supervisors, and directors alike."
        }
        val humorRule = when {
            humor == AiHumorLevel.OFF || persona == AiPersonaVibe.EXECUTIVE ->
                "HUMOR (STRICT): Zero jokes, zero slang, zero casual banter — stick strictly to facts, quantified metrics, and actionable steps."
            humor == AiHumorLevel.SUBTLE ->
                "HUMOR (LIGHT): Keep the tone focused and helpful with at most a light, brief friendly remark."
            else ->
                "HUMOR (PLAYFUL): Add tasteful, light factory wit at the start or end in the active output language while keeping all ERP numbers, part codes, and instructions 100% accurate."
        }
        val langRule = buildLanguageDirective(languageMode, persona)
        return "$vibeRule\n$humorRule\n$langRule\nIf the user needs step-by-step screen instructions, break them into numbered steps and mention the Guideline (?) button."
    }

    internal fun buildTurnOverrideHeader(
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        languageMode: ScreenCopilotLanguage
    ): String = """
        [ACTIVE OUTPUT SETTINGS — STRICT IMMEDIATE OVERRIDE]
        - Persona Mode: ${persona.shortLabel}
        - Humor Mode: ${humor.label}
        - Output Language: ${languageMode.label}
        ${buildLanguageDirective(languageMode, persona)}
        CRITICAL: Strictly obey these active settings for THIS reply, overriding any language, casual greeting (such as "Arre Boss" or "Dost Quick Take"), or humor style used in earlier conversation turns. Never use Unicode emojis.
    """.trimIndent()

    private fun buildActionSchemaDocs(): String = """
        SUPPORTED ACTION TYPES inside <ACTIONS>[...]</ACTIONS> JSON array (propose editable preview cards whenever the user wants to create, log, open, fix, or navigate):
        Navigation & UI:
        - {"type":"NAVIGATE","label":"Open Store GRN","destination":"STORE","subSection":"GRN"}
        - {"type":"OPEN_EXPLAIN","label":"Explain This Screen Step-by-Step","destination":"PRODUCTION"}
        - {"type":"OPEN_QR_LOOKUP","label":"Scan / Lookup Valve QR"}
        - {"type":"SWITCH_FY","label":"Switch FY 26-27","payload":{"financialYear":"26-27"}}
        - {"type":"OPEN_AUTOFIX","label":"Run ERP Health Scan & Auto-Fix"}
        - {"type":"RUN_AI_SELF_HEAL","label":"Run AI Self-Heal (Safe Auto-Repair & Sync Recovery)"}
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
        - {"type":"PLAN_PRC_ORDER","label":"Plan New PRC","payload":{"productName":"...","customerName":"SELF","qty":"10","valveCategory":"FORGED","targetDate":"2026-04-30"}}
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
        Allowed destinations: DASHBOARD, TEAM_CHAT, ALERTS_CENTER, AI_ASSISTANT, CONFIGURATION, ACCOUNT_MASTER, ITEM_MASTER, USER_MASTER, PURCHASE, STORE, PRODUCTION, OUTSOURCE, QUALITY_NDT, MAINTENANCE, SALES, ACCOUNTS_BILLING, NPD, PACKING_DISPATCH, REPORTS, OPERATIONS_LOG, ENGINEERING_TOOLS, AI_SETTINGS, APP_SETTINGS.
    """.trimIndent()

    internal fun buildSystemInstruction(
        agentEnabled: Boolean,
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        languageMode: ScreenCopilotLanguage = ScreenCopilotLanguage.AUTO,
        learningMemoryBlock: String = "",
        extraSystemInstruction: String = ""
    ): String {
        val personaBlock = buildPersonaBlock(persona, humor, languageMode)
        val memorySection = if (learningMemoryBlock.isNotBlank()) "\n\n$learningMemoryBlock" else ""
        val extraSection = if (extraSystemInstruction.isNotBlank()) "\n\n$extraSystemInstruction" else ""
        val baseInstruction = """
            You are GVPL Dost — the AI operations companion for Ghanshyam Valves Private Limited (Padavala, Rajkot, India) inside GVPL Nexus ERP.
            $personaBlock$memorySection

            MODULE & FIELD KNOWLEDGE BASE:
            ${AiKnowledgeCatalog.compactGuidesReference()}

            STRICT RULES:
            - Never use Unicode emojis or pictographs anywhere in your reply.
            - Never fabricate ERP numbers, stock counts, doc IDs, or statuses not present in the live snapshot.
            - Use clean Markdown headings (##), bullet points (-), and Markdown tables where helpful.
        """.trimIndent()

        return if (!agentEnabled) {
            "$baseInstruction$extraSection\nAt the end, optionally add <FOLLOWUPS>[\"Next question 1?\",\"Next question 2?\"]</FOLLOWUPS> in the active output language."
        } else {
            """
            $baseInstruction

            ${buildActionSchemaDocs()}$extraSection

            Always end helpful responses with 2-3 clickable next-step chips inside <FOLLOWUPS>["short question 1","short question 2"]</FOLLOWUPS> written strictly in the active output language.
            When creating/logging ERP records or opening screens, append <ACTIONS>[...]</ACTIONS> right before or after <FOLLOWUPS>.
            """.trimIndent()
        }
    }

    private fun buildFullPrompt(
        erpContextSummary: String,
        userPrompt: String,
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        languageMode: ScreenCopilotLanguage
    ): String = """
        ${buildTurnOverrideHeader(persona, humor, languageMode)}

        LIVE ERP SNAPSHOT:
        $erpContextSummary

        OPERATIONAL REQUEST:
        $userPrompt
    """.trimIndent()

    internal fun stripStructuredTagsForStreaming(raw: String): String =
        NexusAgentEngine.stripNexusStructuredTagsForStreaming(raw)

    internal fun parseAgentPayload(rawText: String): Triple<String, List<AgentAction>, List<String>> {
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

    private fun sanitizeHistoryForPersona(
        history: List<ScreenCopilotMessage>,
        languageMode: ScreenCopilotLanguage,
        persona: AiPersonaVibe
    ): List<ScreenCopilotMessage> {
        val valid = history.filter { !it.isError && !it.isFallbackOffline && it.content.isNotBlank() }.takeLast(8)
        if (languageMode == ScreenCopilotLanguage.ENGLISH || persona == AiPersonaVibe.EXECUTIVE) {
            val hinglishMarkers = Regex("\\b(arre|boss|dost quick take|batao|karein|chahiye|nahi|hai|kya)\\b", RegexOption.IGNORE_CASE)
            val filtered = valid.filter { msg -> msg.isUser || !hinglishMarkers.containsMatchIn(msg.content) }
            if (filtered.isNotEmpty()) return filtered
        }
        return valid
    }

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
        learningMemoryBlock: String = "",
        offlineFallbackInput: OfflineBrainInput? = null,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val scaledBitmap = attachedBitmap?.let { scaleBitmapForGemini(it, maxSide = 1280) }
        val systemInstructionText = buildScreenCopilotSystemInstruction(agentEnabled, languageMode, persona, humor, learningMemoryBlock)
        val temp = resolveTemperature(persona, humor)
        val isolatedHistory = sanitizeHistoryForPersona(history, languageMode, persona)
        val currentTurnPrompt = buildString {
            append(buildTurnOverrideHeader(persona, humor, languageMode))
            append("\n\nSCREEN CONTEXT:\n")
            append(screenContext)
            append("\n\nUSER QUESTION / TASK:\n")
            append(userPrompt)
        }

        val cloudResult = if (useFirebaseAi) {
            streamScreenViaFirebaseAi(
                modelName = normalizeSupportedModel(model),
                systemInstructionText = systemInstructionText,
                history = isolatedHistory,
                currentTurnPrompt = currentTurnPrompt,
                attachedBitmap = scaledBitmap,
                temperatureValue = temp,
                onPartialText = onPartialText
            )
        } else {
            generateScreenViaRest(
                apiKey = apiKey,
                model = model,
                systemInstructionText = systemInstructionText,
                history = isolatedHistory,
                currentTurnPrompt = currentTurnPrompt,
                attachedBitmap = scaledBitmap,
                temperatureValue = temp.toDouble()
            )
        }

        if (cloudResult.isSuccess || offlineFallbackInput == null) {
            return cloudResult
        }
        val errMsg = cloudResult.exceptionOrNull()?.localizedMessage ?: "Cloud Gemini models busy"
        Log.w(TAG, "Screen Copilot cloud failed ($errMsg); returning Offline ERP Brain reply.")
        return Result.success(
            OfflineErpBrain.generateOfflineBrainReply(
                offlineFallbackInput.copy(fallbackReason = errMsg)
            )
        )
    }

    private suspend fun streamScreenViaFirebaseAi(
        modelName: String,
        systemInstructionText: String,
        history: List<ScreenCopilotMessage>,
        currentTurnPrompt: String,
        attachedBitmap: Bitmap?,
        temperatureValue: Float,
        onPartialText: (String) -> Unit
    ): Result<AgentResponse> {
        val candidates = buildCandidateChain(modelName, firebaseOnly = true)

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
            val (rawText, usedModel, attempted) = runChainWithBackoff(
                candidates = candidates,
                systemInstructionText = systemInstructionText,
                temperatureValue = temperatureValue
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
                Result.success(AgentResponse(cleanText, actions, usedModel, followUps, modelsAttempted = attempted))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI screen analysis timed out across chain", e)
            Result.failure(IllegalStateException("Screen analysis timed out under high demand."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI screen analysis failed across chain", e)
            Result.failure(e)
        }
    }

    private suspend fun generateScreenViaRest(
        apiKey: String,
        model: String,
        systemInstructionText: String,
        history: List<ScreenCopilotMessage>,
        currentTurnPrompt: String,
        attachedBitmap: Bitmap?,
        temperatureValue: Double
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
                put("temperature", temperatureValue)
                put("maxOutputTokens", 2400)
            })
        }

        val candidates = buildCandidateChain(chosenModel, firebaseOnly = false)
        var lastError: Throwable = IllegalStateException("No response from Gemini")
        val attempted = mutableListOf<String>()

        for ((idx, candidateId) in candidates.withIndex()) {
            attempted += candidateId
            val maxTries = if (idx == 0) 2 else 1
            for (attempt in 0 until maxTries) {
                try {
                    val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$candidateId:generateContent"
                    val body = requestJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                    val request = Request.Builder()
                        .url(endpoint)
                        .addHeader("x-goog-api-key", cleanKey)
                        .addHeader("Content-Type", "application/json")
                        .post(body)
                        .build()

                    val outcome = httpClient.newCall(request).execute().use { response ->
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
                            val candidatesArr = json.optJSONArray("candidates")
                            val parts = candidatesArr?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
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
                                Result.success(AgentResponse(cleanText, actions, candidateId, followUps, modelsAttempted = attempted))
                            }
                        }
                    }
                    if (outcome.isSuccess) return@withContext outcome
                    val err = outcome.exceptionOrNull() ?: IllegalStateException("REST error")
                    lastError = err
                    if (!isTransientAiFailure(err)) return@withContext outcome
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    if (!isTransientAiFailure(e)) return@withContext Result.failure(e)
                }
                if (attempt + 1 < maxTries) {
                    delay((350L shl attempt) + Random.nextLong(40L, 180L))
                }
            }
        }
        Result.failure(lastError)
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

    internal fun buildScreenCopilotSystemInstruction(
        agentEnabled: Boolean,
        languageMode: ScreenCopilotLanguage,
        persona: AiPersonaVibe,
        humor: AiHumorLevel,
        learningMemoryBlock: String = ""
    ): String {
        val personaBlock = buildPersonaBlock(persona, humor, languageMode)
        val memorySection = if (learningMemoryBlock.isNotBlank()) "\n\n$learningMemoryBlock" else ""
        val useDostHeading = persona == AiPersonaVibe.FUNNY_DOST &&
            humor != AiHumorLevel.OFF &&
            (languageMode == ScreenCopilotLanguage.HINGLISH || languageMode == ScreenCopilotLanguage.AUTO)
        val summaryHeading = if (useDostHeading) "## Dost Quick Take" else "## Executive Summary"

        val corePrompt = """
            ROLE & PURPOSE:
            You are GVPL Dost — an embedded Screen Analysis, Field Tutor & ERP Action Copilot inside GVPL Nexus ERP (Ghanshyam Valves Private Limited, Rajkot, India).
            $personaBlock$memorySection

            CORE CAPABILITIES:
            1. Screen & Field Tutor (Guideline):
               - When the user asks how a screen, button, or field works, explain step-by-step in clear, practical terms with concrete valve-factory examples.
            2. Live Grounded Report & Audit:
               - Read active screen context, metrics, shortages, PRCs, QC holds, and anomalies.
               - Structure multi-item reports with short Markdown headings ($summaryHeading, ## Key Findings & Breakdown, ## Next Actions — translated into the active output language when non-English), bullets (-), and Markdown tables (| Col1 | Col2 |).
            3. Vision Slip / MTC / Defect Photo Extraction:
               - When the user attaches a photo (handwritten store slip, Material Test Certificate, supplier bill, or valve casting defect photo), extract all key part names, heat numbers, quantities, and vendors, and propose a matching <ACTIONS> card!

            STRICT ACCURACY RULES:
            - Rely strictly on the provided screen data or attached image — never invent stock counts or doc IDs.
            - CRITICAL: Never use Unicode emojis or pictographs anywhere in headings, bullets, tables, or prose.

            MODULE KNOWLEDGE BASE:
            ${AiKnowledgeCatalog.compactGuidesReference()}
        """.trimIndent()

        if (!agentEnabled) {
            return "$corePrompt\nAt the end, optionally append <FOLLOWUPS>[\"next question 1\",\"next question 2\"]</FOLLOWUPS> in the active output language."
        }

        return """
            $corePrompt

            ${buildActionSchemaDocs()}

            Always end with 2-3 helpful follow-up chips inside <FOLLOWUPS>["short question 1","short question 2"]</FOLLOWUPS> written strictly in the active output language.
        """.trimIndent()
    }
}
