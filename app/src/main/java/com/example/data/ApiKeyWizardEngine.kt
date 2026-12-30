package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

enum class WizardProviderId(val label: String, val portalUrl: String) {
    GEMINI(
        label = "Google AI Studio (Gemini)",
        portalUrl = "https://aistudio.google.com/app/apikey"
    ),
    NVIDIA_NEMOTRON(
        label = "NVIDIA Nemotron",
        portalUrl = "https://build.nvidia.com/settings/api-keys"
    ),
    OPENROUTER(
        label = "OpenRouter Free (Ultra 550B)",
        portalUrl = "https://openrouter.ai/keys"
    )
}

data class DetectedWizardKey(
    val sanitized: String,
    val provider: WizardProviderId?,
    val isComplete: Boolean,
    val hint: String
)

data class ParsedGeminiModels(
    val availableModels: List<String>,
    val recommendedModel: String,
    val fallbackNote: String? = null
)

data class WizardKeyAnalysisResult(
    val ok: Boolean,
    val provider: WizardProviderId,
    val sanitizedKey: String,
    val maskedKey: String,
    val statusLabel: String,
    val message: String,
    val statusCode: Int? = null,
    val latencyMs: Long = 0L,
    val recommendedModel: String,
    val availableModels: List<String>,
    val fallbackNote: String? = null
)

/**
 * Pure Kotlin analyzer + OkHttp lightweight prober for the in-app Quick API Setup Wizard.
 * Never hardcodes keys, never logs raw keys, and never syncs keys to Firestore.
 */
object ApiKeyWizardEngine {
    const val GEMINI_PORTAL_URL = "https://aistudio.google.com/app/apikey"
    const val NVIDIA_PORTAL_URL = "https://build.nvidia.com/settings/api-keys"
    const val OPENROUTER_PORTAL_URL = "https://openrouter.ai/keys"
    const val GEMINI_MODELS_ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models"
    val NVIDIA_PRIMARY_PROBE_MODEL: String = AiProviderEngine.MODEL_PRESETS[0].id
    val NVIDIA_FALLBACK_PROBE_MODEL: String = AiProviderEngine.MODEL_PRESETS[1].id

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(22, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun sanitizePastedApiKey(raw: String): String {
        var clean = raw.trim()
        if (clean.isEmpty()) return ""
        clean = clean.replace(Regex("^bearer\\s+", RegexOption.IGNORE_CASE), "").trim()
        while (
            clean.length >= 2 &&
            ((clean.startsWith("\"") && clean.endsWith("\"")) ||
                (clean.startsWith("'") && clean.endsWith("'")) ||
                (clean.startsWith("`") && clean.endsWith("`")))
        ) {
            clean = clean.substring(1, clean.length - 1).trim()
        }
        return clean
    }

    fun detectApiKeyProvider(raw: String): DetectedWizardKey {
        val sanitized = sanitizePastedApiKey(raw)
        if (sanitized.isEmpty()) {
            return DetectedWizardKey(
                sanitized = "",
                provider = null,
                isComplete = false,
                hint = "Paste your API key from Google AI Studio, NVIDIA Build, or OpenRouter."
            )
        }
        if (sanitized.any { it.isWhitespace() }) {
            return DetectedWizardKey(
                sanitized = sanitized,
                provider = null,
                isComplete = false,
                hint = "Key contains spaces or line breaks. Copy only the single API key string."
            )
        }
        if (sanitized.startsWith("AIza")) {
            return if (sanitized.length >= 20) {
                DetectedWizardKey(
                    sanitized = sanitized,
                    provider = WizardProviderId.GEMINI,
                    isComplete = true,
                    hint = "Detected Google AI Studio (Gemini) API key."
                )
            } else {
                DetectedWizardKey(
                    sanitized = sanitized,
                    provider = WizardProviderId.GEMINI,
                    isComplete = false,
                    hint = "Looks like a Gemini key, but appears incomplete. Copy the full key starting with \"AIza\"."
                )
            }
        }
        if (sanitized.startsWith("nvapi-")) {
            return if (sanitized.length >= 20) {
                DetectedWizardKey(
                    sanitized = sanitized,
                    provider = WizardProviderId.NVIDIA_NEMOTRON,
                    isComplete = true,
                    hint = "Detected NVIDIA Nemotron API key."
                )
            } else {
                DetectedWizardKey(
                    sanitized = sanitized,
                    provider = WizardProviderId.NVIDIA_NEMOTRON,
                    isComplete = false,
                    hint = "Looks like an NVIDIA key, but appears incomplete. Copy the full key starting with \"nvapi-\"."
                )
            }
        }
        if (sanitized.startsWith("sk-or-")) {
            return if (sanitized.length >= 20) {
                DetectedWizardKey(
                    sanitized = sanitized,
                    provider = WizardProviderId.OPENROUTER,
                    isComplete = true,
                    hint = "Detected OpenRouter API key."
                )
            } else {
                DetectedWizardKey(
                    sanitized = sanitized,
                    provider = WizardProviderId.OPENROUTER,
                    isComplete = false,
                    hint = "Looks like an OpenRouter key, but appears incomplete. Copy the full key starting with \"sk-or-\"."
                )
            }
        }
        return DetectedWizardKey(
            sanitized = sanitized,
            provider = null,
            isComplete = false,
            hint = "Unrecognized key format. Gemini starts with \"AIza\", NVIDIA with \"nvapi-\", and OpenRouter with \"sk-or-\"."
        )
    }

    fun maskWizardApiKey(raw: String): String {
        val clean = sanitizePastedApiKey(raw)
        if (clean.isEmpty()) return "Not set"
        if (clean.length <= 10) return "••••"
        if (clean.startsWith("sk-or-v1-") && clean.length > 14) {
            return "${clean.take(9)}••••${clean.takeLast(4)}"
        }
        if (clean.startsWith("sk-or-") && clean.length > 12) {
            return "${clean.take(6)}••••${clean.takeLast(4)}"
        }
        if (clean.startsWith("nvapi-") && clean.length > 14) {
            return "${clean.take(10)}••••${clean.takeLast(4)}"
        }
        if (clean.startsWith("AIza") && clean.length > 12) {
            return "${clean.take(6)}••••${clean.takeLast(4)}"
        }
        return "${clean.take(4)}••••${clean.takeLast(4)}"
    }

    fun redactKeyFromText(text: String, secretKey: String): String {
        var out = text
        if (secretKey.isNotBlank()) {
            out = out.replace(secretKey, "[redacted]")
        }
        return out.replace(Regex("key=[^&\\s\"']+", RegexOption.IGNORE_CASE), "key=[redacted]")
    }

    fun parseGeminiModelsResponse(
        jsonText: String,
        preferredModels: List<String> = ErpConstants.AI_MODELS,
        legacyModels: List<String> = ErpConstants.LEGACY_AI_MODELS
    ): ParsedGeminiModels {
        val defaultModel = preferredModels.firstOrNull() ?: "gemini-2.5-flash"
        return try {
            val root = JSONObject(jsonText)
            val arr = root.optJSONArray("models")
            val usable = LinkedHashSet<String>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val fullName = item.optString("name").trim()
                    if (fullName.isEmpty()) continue
                    val methods = item.optJSONArray("supportedGenerationMethods")
                    if (methods != null && methods.length() > 0) {
                        var supportsGenerate = false
                        for (j in 0 until methods.length()) {
                            if (methods.optString(j) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                        if (!supportsGenerate) continue
                    }
                    val shortName = fullName.removePrefix("models/").trim()
                    val lower = shortName.lowercase()
                    if (shortName.isEmpty() || lower.contains("embedding") || lower.contains("aqa") || lower.contains("imagen")) {
                        continue
                    }
                    usable.add(shortName)
                }
            }

            if (usable.isEmpty()) {
                return ParsedGeminiModels(
                    availableModels = preferredModels,
                    recommendedModel = defaultModel,
                    fallbackNote = "No generateContent models returned; defaulted to primary model."
                )
            }

            val ordered = ArrayList<String>()
            val seen = HashSet<String>()
            fun addIfUsable(id: String) {
                if (id in usable && seen.add(id)) ordered.add(id)
            }
            preferredModels.forEach(::addIfUsable)
            legacyModels.forEach(::addIfUsable)
            usable.filter { it !in seen && it.contains("gemini", true) && it.contains("flash", true) }
                .sorted()
                .forEach { if (seen.add(it)) ordered.add(it) }
            usable.filter { it !in seen && it.contains("gemini", true) }
                .sorted()
                .forEach { if (seen.add(it)) ordered.add(it) }

            val preferredMatch = preferredModels.firstOrNull { it in usable }
            if (preferredMatch != null) {
                return ParsedGeminiModels(ordered, preferredMatch)
            }
            val legacyMatch = legacyModels.firstOrNull { it in usable }
            if (legacyMatch != null) {
                return ParsedGeminiModels(
                    availableModels = ordered,
                    recommendedModel = legacyMatch,
                    fallbackNote = "Primary ERP models were not listed for this key — auto-selected $legacyMatch."
                )
            }
            val best = ordered.firstOrNull() ?: defaultModel
            ParsedGeminiModels(
                availableModels = ordered,
                recommendedModel = best,
                fallbackNote = "Auto-selected best active model ($best) from your Google AI Studio account."
            )
        } catch (_: Exception) {
            ParsedGeminiModels(preferredModels, defaultModel)
        }
    }

    fun classifyGeminiHttpError(
        status: Int,
        bodyText: String,
        secretKey: String = ""
    ): Pair<String, String> {
        val rawDetail = try {
            val errObj = JSONObject(bodyText).optJSONObject("error")
            errObj?.optString("message").orEmpty().ifBlank { errObj?.optString("status").orEmpty() }
        } catch (_: Exception) {
            bodyText.trim().take(180)
        }
        val safeDetail = redactKeyFromText(rawDetail, secretKey).take(180)
        val lower = safeDetail.lowercase()
        val suffix = if (safeDetail.isNotBlank()) " ($safeDetail)" else ""
        return when {
            status == 401 || (status == 400 && (lower.contains("api key not valid") || lower.contains("api_key_invalid"))) ->
                "$status Invalid Key" to "API key rejected by Google AI Studio.$suffix"
            status == 403 ->
                "403 Forbidden" to "This key lacks permission for the Gemini API.$suffix"
            status == 429 ->
                "429 Rate Limit" to "Google AI Studio quota or rate limit reached.$suffix"
            else ->
                "HTTP $status" to "Unexpected response from Google AI Studio.$suffix"
        }
    }

    fun formatNvidiaStatusLabel(code: NvidiaErrorCode, statusCode: Int): String = when (code) {
        NvidiaErrorCode.INVALID_KEY_401 -> "401 Invalid Key"
        NvidiaErrorCode.FORBIDDEN_403 -> "403 Forbidden"
        NvidiaErrorCode.MODEL_NOT_ENABLED_404 -> "404 Model Not Enabled"
        NvidiaErrorCode.RATE_LIMIT_429 -> "429 Rate Limit"
        NvidiaErrorCode.TIMEOUT -> "Timeout"
        NvidiaErrorCode.NETWORK_ERROR -> "Network Error"
        else -> if (statusCode >= 400) "HTTP $statusCode" else "Check Error"
    }

    suspend fun analyzeGeminiKey(
        rawKey: String,
        onProgress: (String) -> Unit = {}
    ): WizardKeyAnalysisResult = withContext(Dispatchers.IO) {
        val sanitizedKey = sanitizePastedApiKey(rawKey)
        val maskedKey = maskWizardApiKey(sanitizedKey)
        onProgress("Checking Google AI Studio key & available Gemini models...")
        val startNs = System.nanoTime()
        try {
            val req = Request.Builder()
                .url(GEMINI_MODELS_ENDPOINT)
                .header("x-goog-api-key", sanitizedKey)
                .get()
                .build()
            probeClient.newCall(req).execute().use { resp ->
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val bodyText = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val (label, msg) = classifyGeminiHttpError(resp.code, bodyText, sanitizedKey)
                    return@withContext WizardKeyAnalysisResult(
                        ok = false,
                        provider = WizardProviderId.GEMINI,
                        sanitizedKey = sanitizedKey,
                        maskedKey = maskedKey,
                        statusLabel = label,
                        message = msg,
                        statusCode = resp.code,
                        latencyMs = latencyMs,
                        recommendedModel = ErpConstants.AI_MODELS.first(),
                        availableModels = ErpConstants.AI_MODELS
                    )
                }
                val parsed = parseGeminiModelsResponse(bodyText)
                WizardKeyAnalysisResult(
                    ok = true,
                    provider = WizardProviderId.GEMINI,
                    sanitizedKey = sanitizedKey,
                    maskedKey = maskedKey,
                    statusLabel = "Valid & Ready",
                    message = "Key verified (${parsed.availableModels.size} compatible model${if (parsed.availableModels.size == 1) "" else "s"}) in $latencyMs ms.",
                    statusCode = 200,
                    latencyMs = latencyMs,
                    recommendedModel = parsed.recommendedModel,
                    availableModels = parsed.availableModels,
                    fallbackNote = parsed.fallbackNote
                )
            }
        } catch (_: SocketTimeoutException) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.GEMINI,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = "Timeout",
                message = "Request timed out contacting Google AI Studio.",
                latencyMs = latencyMs,
                recommendedModel = ErpConstants.AI_MODELS.first(),
                availableModels = ErpConstants.AI_MODELS
            )
        } catch (e: IOException) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.GEMINI,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = "Network Error",
                message = redactKeyFromText("Unable to reach Google AI Studio: ${e.message ?: "network error"}", sanitizedKey),
                latencyMs = latencyMs,
                recommendedModel = ErpConstants.AI_MODELS.first(),
                availableModels = ErpConstants.AI_MODELS
            )
        }
    }

    private fun probeNvidiaSingleModel(
        baseConfig: NvidiaProviderConfig,
        sanitizedKey: String,
        modelId: String
    ): Triple<Boolean, Int, String> {
        val cfg = baseConfig.copy(
            baseUrl = AiProviderEngine.normalizeBaseUrl(baseConfig.baseUrl),
            apiKey = sanitizedKey,
            modelSelection = modelId,
            customModelId = "",
            maxTokens = 32,
            enableThinking = false
        )
        val endpoint = AiProviderEngine.resolveChatEndpoint(cfg)
        val payload = AiProviderEngine.buildPayloadJson(
            config = cfg,
            messages = listOf(NvidiaChatMessage(role = "user", text = "hi")),
            stream = false,
            maxTokensOverride = 32,
            enableThinkingOverride = false
        )
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        AiProviderEngine.buildRequestHeaders(cfg).forEach { (k, v) ->
            reqBuilder.header(k, v)
        }
        probeClient.newCall(reqBuilder.build()).execute().use { resp ->
            val bodyText = resp.body?.string().orEmpty()
            return Triple(resp.isSuccessful, resp.code, bodyText)
        }
    }

    suspend fun analyzeNvidiaKey(
        rawKey: String,
        baseConfig: NvidiaProviderConfig = NvidiaProviderConfig(),
        onProgress: (String) -> Unit = {}
    ): WizardKeyAnalysisResult = withContext(Dispatchers.IO) {
        val sanitizedKey = sanitizePastedApiKey(rawKey)
        val maskedKey = maskWizardApiKey(sanitizedKey)
        val presetIds = AiProviderEngine.MODEL_PRESETS.map { it.id }
        val startNs = System.nanoTime()

        try {
            onProgress("Probing NVIDIA Nemotron 3 Ultra 550B...")
            val (ok1, code1, body1) = probeNvidiaSingleModel(baseConfig, sanitizedKey, NVIDIA_PRIMARY_PROBE_MODEL)
            if (ok1) {
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                return@withContext WizardKeyAnalysisResult(
                    ok = true,
                    provider = WizardProviderId.NVIDIA_NEMOTRON,
                    sanitizedKey = sanitizedKey,
                    maskedKey = maskedKey,
                    statusLabel = "Valid & Ready",
                    message = "Key verified on $NVIDIA_PRIMARY_PROBE_MODEL in $latencyMs ms.",
                    statusCode = 200,
                    latencyMs = latencyMs,
                    recommendedModel = NVIDIA_PRIMARY_PROBE_MODEL,
                    availableModels = presetIds
                )
            }

            if (code1 == 404) {
                onProgress("Ultra returned 404. Auto-probing Nemotron 3.5 Super VL 120B...")
                val (ok2, code2, body2) = probeNvidiaSingleModel(baseConfig, sanitizedKey, NVIDIA_FALLBACK_PROBE_MODEL)
                val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (ok2) {
                    val ordered = listOf(NVIDIA_FALLBACK_PROBE_MODEL) + presetIds.filter { it != NVIDIA_FALLBACK_PROBE_MODEL }
                    return@withContext WizardKeyAnalysisResult(
                        ok = true,
                        provider = WizardProviderId.NVIDIA_NEMOTRON,
                        sanitizedKey = sanitizedKey,
                        maskedKey = maskedKey,
                        statusLabel = "Valid & Ready",
                        message = "Key verified on $NVIDIA_FALLBACK_PROBE_MODEL in $latencyMs ms.",
                        statusCode = 200,
                        latencyMs = latencyMs,
                        recommendedModel = NVIDIA_FALLBACK_PROBE_MODEL,
                        availableModels = ordered,
                        fallbackNote = "Nemotron 3 Ultra 550B returned 404 for this account — auto-selected Nemotron 3.5 Super VL 120B."
                    )
                }
                val resolvedUrl = baseConfig.baseUrl.ifBlank { AiProviderEngine.DEFAULT_BASE_URL }
                val ex2 = AiProviderEngine.classifyHttpError(code2, body2, NVIDIA_FALLBACK_PROBE_MODEL, resolvedUrl)
                return@withContext WizardKeyAnalysisResult(
                    ok = false,
                    provider = WizardProviderId.NVIDIA_NEMOTRON,
                    sanitizedKey = sanitizedKey,
                    maskedKey = maskedKey,
                    statusLabel = formatNvidiaStatusLabel(ex2.code, code2),
                    message = redactKeyFromText(ex2.message, sanitizedKey),
                    statusCode = code2,
                    latencyMs = latencyMs,
                    recommendedModel = NVIDIA_FALLBACK_PROBE_MODEL,
                    availableModels = presetIds,
                    fallbackNote = "Both Ultra 550B and Super VL 120B probes failed on this key."
                )
            }

            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            val resolvedUrl = baseConfig.baseUrl.ifBlank { AiProviderEngine.DEFAULT_BASE_URL }
            val ex1 = AiProviderEngine.classifyHttpError(code1, body1, NVIDIA_PRIMARY_PROBE_MODEL, resolvedUrl)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.NVIDIA_NEMOTRON,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = formatNvidiaStatusLabel(ex1.code, code1),
                message = redactKeyFromText(ex1.message, sanitizedKey),
                statusCode = code1,
                latencyMs = latencyMs,
                recommendedModel = NVIDIA_PRIMARY_PROBE_MODEL,
                availableModels = presetIds
            )
        } catch (_: SocketTimeoutException) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.NVIDIA_NEMOTRON,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = "Timeout",
                message = "Request timed out waiting for NVIDIA API.",
                latencyMs = latencyMs,
                recommendedModel = NVIDIA_PRIMARY_PROBE_MODEL,
                availableModels = presetIds
            )
        } catch (e: IOException) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.NVIDIA_NEMOTRON,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = "Network Error",
                message = redactKeyFromText("Network error: ${e.message ?: "Unable to reach NVIDIA API."}", sanitizedKey),
                latencyMs = latencyMs,
                recommendedModel = NVIDIA_PRIMARY_PROBE_MODEL,
                availableModels = presetIds
            )
        }
    }

    suspend fun analyzeOpenRouterKey(
        rawKey: String,
        baseConfig: NvidiaProviderConfig = AiProviderEngine.defaultOpenRouterConfig(),
        onProgress: (String) -> Unit = {}
    ): WizardKeyAnalysisResult = withContext(Dispatchers.IO) {
        val sanitizedKey = sanitizePastedApiKey(rawKey)
        val maskedKey = maskWizardApiKey(sanitizedKey)
        val presetIds = AiProviderEngine.OPENROUTER_MODEL_PRESETS.map { it.id }
        val targetModel = AiProviderEngine.DEFAULT_OPENROUTER_MODEL
        val startNs = System.nanoTime()

        try {
            onProgress("Probing OpenRouter Free (Nemotron 3 Ultra 550B)...")
            val (ok, code, body) = probeNvidiaSingleModel(
                baseConfig = baseConfig.copy(
                    baseUrl = baseConfig.baseUrl.ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL }
                ),
                sanitizedKey = sanitizedKey,
                modelId = targetModel
            )
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            if (ok) {
                return@withContext WizardKeyAnalysisResult(
                    ok = true,
                    provider = WizardProviderId.OPENROUTER,
                    sanitizedKey = sanitizedKey,
                    maskedKey = maskedKey,
                    statusLabel = "Valid & Ready",
                    message = "Key verified on $targetModel in $latencyMs ms.",
                    statusCode = 200,
                    latencyMs = latencyMs,
                    recommendedModel = targetModel,
                    availableModels = presetIds
                )
            }
            val resolvedUrl = baseConfig.baseUrl.ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL }
            val ex = AiProviderEngine.classifyHttpError(code, body, targetModel, resolvedUrl)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.OPENROUTER,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = formatNvidiaStatusLabel(ex.code, code),
                message = redactKeyFromText(ex.message, sanitizedKey),
                statusCode = code,
                latencyMs = latencyMs,
                recommendedModel = targetModel,
                availableModels = presetIds
            )
        } catch (_: SocketTimeoutException) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.OPENROUTER,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = "Timeout",
                message = "Request timed out waiting for OpenRouter API.",
                latencyMs = latencyMs,
                recommendedModel = targetModel,
                availableModels = presetIds
            )
        } catch (e: IOException) {
            val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            WizardKeyAnalysisResult(
                ok = false,
                provider = WizardProviderId.OPENROUTER,
                sanitizedKey = sanitizedKey,
                maskedKey = maskedKey,
                statusLabel = "Network Error",
                message = redactKeyFromText("Network error: ${e.message ?: "Unable to reach OpenRouter API."}", sanitizedKey),
                latencyMs = latencyMs,
                recommendedModel = targetModel,
                availableModels = presetIds
            )
        }
    }
}
