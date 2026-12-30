package com.example.data

import org.json.JSONArray
import org.json.JSONObject

enum class AiProviderId(val label: String, val subLabel: String) {
    DEFAULT("Default AI", "Current ERP AI"),
    NVIDIA_NEMOTRON("NVIDIA Nemotron", "OpenAI-Compatible API"),
    OPENROUTER("OpenRouter", "Free Ultra 550B")
}

data class NvidiaPresetModel(
    val id: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val supportsVision: Boolean
)

enum class NvidiaErrorCode {
    INVALID_CONFIG,
    INVALID_KEY_401,
    FORBIDDEN_403,
    MODEL_NOT_ENABLED_404,
    RATE_LIMIT_429,
    SERVER_ERROR,
    TIMEOUT,
    ABORTED,
    NETWORK_ERROR,
    BAD_REQUEST_400,
    UNKNOWN
}

data class NvidiaProviderConfig(
    val baseUrl: String = AiProviderEngine.DEFAULT_BASE_URL,
    val corsProxyUrl: String = "",
    val apiKey: String = "",
    val modelSelection: String = AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID,
    val customModelId: String = "",
    val temperature: Float = 1.0f,
    val topP: Float = 0.95f,
    val maxTokens: Int = 16384,
    val enableThinking: Boolean = true,
    val showThinkingProcess: Boolean = true,
    val autoFallbackToDefault: Boolean = true
)

data class AiProviderSettings(
    val activeProvider: AiProviderId = AiProviderId.DEFAULT,
    val nvidia: NvidiaProviderConfig = NvidiaProviderConfig(),
    val openRouter: NvidiaProviderConfig = AiProviderEngine.defaultOpenRouterConfig()
) {
    fun activeCompatConfig(): NvidiaProviderConfig =
        if (activeProvider == AiProviderId.OPENROUTER) openRouter else nvidia

    fun isOpenAiCompatActive(): Boolean =
        activeProvider == AiProviderId.NVIDIA_NEMOTRON || activeProvider == AiProviderId.OPENROUTER
}

data class NvidiaConfigValidation(
    val ok: Boolean,
    val errors: List<String>,
    val warnings: List<String>
)

data class NvidiaConnectionTestResult(
    val ok: Boolean,
    val message: String,
    val latencyMs: Long = 0L,
    val statusCode: Int = 0,
    val modelUsed: String = "",
    val errorCode: NvidiaErrorCode? = null
)

data class NvidiaParsedSseEvent(
    val done: Boolean,
    val contentDelta: String = "",
    val reasoningDelta: String = ""
)

data class NvidiaChatMessage(
    val role: String,
    val text: String,
    val imageDataUrl: String? = null
)

class NvidiaApiException(
    override val message: String,
    val code: NvidiaErrorCode,
    val statusCode: Int = 0
) : Exception(message)

/**
 * Pure Kotlin engine for Multi-AI Provider Switcher & NVIDIA Nemotron OpenAI-compatible payloads.
 * Zero Android dependencies so every path is JVM unit-testable.
 */
object AiProviderEngine {
    const val DEFAULT_BASE_URL = "https://integrate.api.nvidia.com/v1"
    const val DEFAULT_OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
    const val DEFAULT_OPENROUTER_MODEL = "nvidia/nemotron-3-ultra-550b-a55b:free"
    const val OPENROUTER_REFERER_HEADER = "https://gvpl-nexus-erp.local"
    const val OPENROUTER_TITLE_HEADER = "GVPL Nexus ERP"
    const val CUSTOM_MODEL_KEY = "CUSTOM"

    val MODEL_PRESETS: List<NvidiaPresetModel> = listOf(
        NvidiaPresetModel(
            id = "nvidia/nemotron-3-ultra-550b-a55b",
            label = "Nemotron 3 Ultra 550B",
            shortLabel = "Nemotron Ultra",
            description = "Flagship Reasoning & Agentic",
            supportsVision = false
        ),
        NvidiaPresetModel(
            id = "nvidia/nemotron-3.5-super-vl-120b-a12b",
            label = "Nemotron 3.5 Super VL 120B",
            shortLabel = "Nemotron Super",
            description = "Fast High-Accuracy Super (Vision)",
            supportsVision = true
        ),
        NvidiaPresetModel(
            id = "nvidia/nemotron-3-nano-omni-30b-a3b-reasoning",
            label = "Nemotron 3 Nano Omni 30B",
            shortLabel = "Nemotron Nano",
            description = "Lightweight Reasoning",
            supportsVision = false
        )
    )

    val DEFAULT_NVIDIA_MODEL_ID: String = MODEL_PRESETS[1].id // nvidia/nemotron-3.5-super-vl-120b-a12b

    val OPENROUTER_MODEL_PRESETS: List<NvidiaPresetModel> = listOf(
        NvidiaPresetModel(
            id = DEFAULT_OPENROUTER_MODEL,
            label = "Nemotron 3 Ultra 550B (Free)",
            shortLabel = "OR Ultra Free",
            description = "Flagship Free Reasoning via OpenRouter",
            supportsVision = false
        )
    )

    fun defaultOpenRouterConfig(): NvidiaProviderConfig = NvidiaProviderConfig(
        baseUrl = DEFAULT_OPENROUTER_BASE_URL,
        corsProxyUrl = "",
        apiKey = "",
        modelSelection = DEFAULT_OPENROUTER_MODEL,
        customModelId = "",
        temperature = 0.7f,
        topP = 0.95f,
        maxTokens = 16384,
        enableThinking = false,
        showThinkingProcess = true,
        autoFallbackToDefault = true
    )

    fun isOpenRouterEndpoint(rawUrl: String): Boolean {
        val clean = rawUrl.trim().lowercase()
        return try {
            val host = java.net.URI(clean).host?.lowercase().orEmpty()
            host == "openrouter.ai" || host.endsWith(".openrouter.ai")
        } catch (_: Exception) {
            clean.contains("openrouter.ai")
        }
    }

    fun isNvidiaEndpoint(rawUrl: String): Boolean {
        val clean = rawUrl.trim().lowercase()
        return try {
            val host = java.net.URI(clean).host?.lowercase().orEmpty()
            host == "nvidia.com" || host.endsWith(".nvidia.com")
        } catch (_: Exception) {
            clean.contains("nvidia.com")
        }
    }

    fun buildRequestHeaders(config: NvidiaProviderConfig): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Authorization"] = "Bearer ${config.apiKey.trim()}"
        map["Content-Type"] = "application/json"
        map["Accept"] = "application/json"
        if (isOpenRouterEndpoint(config.baseUrl)) {
            map["HTTP-Referer"] = OPENROUTER_REFERER_HEADER
            map["X-Title"] = OPENROUTER_TITLE_HEADER
        }
        return map
    }

    fun resolveModelId(config: NvidiaProviderConfig): String {
        return if (config.modelSelection == CUSTOM_MODEL_KEY) {
            config.customModelId.trim()
        } else {
            val fallback = if (isOpenRouterEndpoint(config.baseUrl)) DEFAULT_OPENROUTER_MODEL else DEFAULT_NVIDIA_MODEL_ID
            config.modelSelection.trim().ifBlank { fallback }
        }
    }

    fun getShortModelLabel(config: NvidiaProviderConfig): String {
        val id = resolveModelId(config)
        if (isOpenRouterEndpoint(config.baseUrl)) {
            OPENROUTER_MODEL_PRESETS.firstOrNull { it.id == id }?.let { return it.shortLabel }
        }
        MODEL_PRESETS.firstOrNull { it.id == id }?.let { return it.shortLabel }
        if (id.isBlank()) return if (isOpenRouterEndpoint(config.baseUrl)) "OpenRouter" else "Nemotron"
        val tail = id.substringAfterLast('/')
        return if (tail.length > 22) "${tail.take(19)}..." else tail
    }

    fun isModelVisionCapable(modelId: String): Boolean {
        val lower = modelId.trim().lowercase()
        MODEL_PRESETS.firstOrNull { it.id.lowercase() == lower }?.let { return it.supportsVision }
        return lower.contains("-vl-") || lower.contains("vision") || lower.contains("omni")
    }

    fun normalizeBaseUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        return clean.ifBlank { DEFAULT_BASE_URL }
    }

    fun resolveChatEndpoint(config: NvidiaProviderConfig): String {
        val base = normalizeBaseUrl(config.baseUrl)
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    fun maskKey(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Not set"
        if (clean.length <= 10) return "****"
        return "${clean.take(6)}...${clean.takeLast(4)}"
    }

    fun validateConfig(config: NvidiaProviderConfig): NvidiaConfigValidation {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val base = normalizeBaseUrl(config.baseUrl)
        if (!Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(base)) {
            errors += "Base URL must start with https:// or http:// and contain no spaces."
        } else if (base.startsWith("http://", ignoreCase = true) &&
            !Regex("^http://(localhost|127\\.0\\.0\\.1)(:\\d+)?(/|$)", RegexOption.IGNORE_CASE).containsMatchIn(base)
        ) {
            warnings += "Using plain HTTP for a remote endpoint. HTTPS is strongly recommended."
        }

        val isOr = isOpenRouterEndpoint(base)
        val key = config.apiKey.trim()
        if (key.isEmpty()) {
            errors += if (isOr) "Enter your OpenRouter API key first." else "Enter your NVIDIA API key first."
        } else if (key.any { it.isWhitespace() }) {
            errors += "API key cannot contain spaces or line breaks."
        } else if (key.length < 16) {
            errors += if (isOr) "API key looks too short. Verify your OpenRouter API key." else "API key looks too short. Verify your NVIDIA API key."
        } else if (isOr && !key.startsWith("sk-or-")) {
            warnings += "Key does not start with 'sk-or-'. Verify it is an OpenRouter API key."
        } else if (!isOr && !key.startsWith("nvapi-")) {
            warnings += "Key does not start with 'nvapi-'. Verify it matches your OpenAI-compatible provider."
        }

        val modelId = resolveModelId(config)
        if (modelId.isEmpty()) {
            errors += "Enter a valid Model ID."
        } else if (modelId.any { it.isWhitespace() }) {
            errors += "Model ID cannot contain spaces."
        }

        if (config.temperature.isNaN() || config.temperature < 0f || config.temperature > 2f) {
            errors += "Temperature must be between 0 and 2."
        }
        if (config.topP.isNaN() || config.topP < 0f || config.topP > 1f) {
            errors += "Top P must be between 0 and 1."
        }
        if (config.maxTokens < 64 || config.maxTokens > 131072) {
            errors += "Max Tokens must be between 64 and 131072."
        }

        return NvidiaConfigValidation(ok = errors.isEmpty(), errors = errors, warnings = warnings)
    }

    fun buildPayloadJson(
        config: NvidiaProviderConfig,
        messages: List<NvidiaChatMessage>,
        stream: Boolean = true,
        maxTokensOverride: Int? = null,
        enableThinkingOverride: Boolean? = null
    ): JSONObject {
        val msgArray = JSONArray()
        for (m in messages) {
            val obj = JSONObject()
            obj.put("role", m.role)
            if (!m.imageDataUrl.isNullOrBlank()) {
                val parts = JSONArray()
                parts.put(JSONObject().put("type", "text").put("text", m.text))
                parts.put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", m.imageDataUrl))
                )
                obj.put("content", parts)
            } else {
                obj.put("content", m.text)
            }
            msgArray.put(obj)
        }
        val useThinking = enableThinkingOverride ?: config.enableThinking
        return JSONObject().apply {
            put("model", resolveModelId(config))
            put("messages", msgArray)
            put("temperature", config.temperature.toDouble())
            put("top_p", config.topP.toDouble())
            put("max_tokens", maxTokensOverride ?: config.maxTokens)
            if (useThinking && isNvidiaEndpoint(config.baseUrl)) {
                put(
                    "chat_template_kwargs",
                    JSONObject().put("enable_thinking", true)
                )
            }
            put("stream", stream)
        }
    }

    fun parseSseLine(rawLine: String): NvidiaParsedSseEvent? {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith(":")) return null
        if (!line.startsWith("data:")) return null
        val payload = line.substring(5).trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return NvidiaParsedSseEvent(done = true)

        return try {
            val obj = JSONObject(payload)
            val choices = obj.optJSONArray("choices") ?: return null
            if (choices.length() == 0) return null
            val first = choices.optJSONObject(0) ?: return null
            val delta = first.optJSONObject("delta") ?: first.optJSONObject("message") ?: return null
            val contentDelta = if (delta.has("content") && !delta.isNull("content")) delta.optString("content", "") else ""
            val rc = if (delta.has("reasoning_content") && !delta.isNull("reasoning_content")) {
                delta.optString("reasoning_content", "")
            } else {
                ""
            }
            val reasoningDelta = rc.ifEmpty {
                if (delta.has("reasoning") && !delta.isNull("reasoning")) delta.optString("reasoning", "") else ""
            }
            if (contentDelta.isEmpty() && reasoningDelta.isEmpty()) null
            else NvidiaParsedSseEvent(done = false, contentDelta = contentDelta, reasoningDelta = reasoningDelta)
        } catch (_: Exception) {
            null
        }
    }

    fun classifyHttpError(
        status: Int,
        bodyText: String,
        modelId: String = "",
        baseUrl: String = DEFAULT_BASE_URL
    ): NvidiaApiException {
        val providerLabel = when {
            isOpenRouterEndpoint(baseUrl) -> "OpenRouter"
            isNvidiaEndpoint(baseUrl) -> "NVIDIA"
            else -> "AI Endpoint"
        }
        val detail = try {
            val obj = JSONObject(bodyText)
            when {
                obj.optJSONObject("error") != null -> obj.optJSONObject("error")!!.optString("message", "")
                obj.has("error") && !obj.isNull("error") -> obj.optString("error", "")
                obj.has("detail") -> obj.optString("detail", "")
                else -> obj.optString("message", "")
            }
        } catch (_: Exception) {
            bodyText.trim().take(160)
        }
        val suffix = if (detail.isNotBlank()) " (${detail.take(150)})" else ""
        return when (status) {
            401 -> NvidiaApiException("401 Invalid Key — check your $providerLabel API key in AI Provider Settings.$suffix", NvidiaErrorCode.INVALID_KEY_401, 401)
            403 -> NvidiaApiException("403 Forbidden — your API key lacks access to this endpoint or model.$suffix", NvidiaErrorCode.FORBIDDEN_403, 403)
            404 -> NvidiaApiException(
                "404 Model Not Enabled on Account${if (modelId.isNotBlank()) " ($modelId)" else ""} — enable this model or pick another preset.$suffix",
                NvidiaErrorCode.MODEL_NOT_ENABLED_404,
                404
            )
            429 -> NvidiaApiException("429 Rate Limit — $providerLabel quota exceeded. Retry shortly.$suffix", NvidiaErrorCode.RATE_LIMIT_429, 429)
            400, 415, 422 -> NvidiaApiException("$status Bad Request — check model ID, parameters, or image support.$suffix", NvidiaErrorCode.BAD_REQUEST_400, status)
            in 500..599 -> NvidiaApiException("$status $providerLabel Server Error — endpoint temporarily unavailable.$suffix", NvidiaErrorCode.SERVER_ERROR, status)
            else -> NvidiaApiException("HTTP $status error from $providerLabel endpoint.$suffix", NvidiaErrorCode.UNKNOWN, status)
        }
    }

    fun extractNonStreamingContent(jsonText: String): Pair<String, String> {
        return try {
            val obj = JSONObject(jsonText)
            val choices = obj.optJSONArray("choices") ?: return "" to ""
            if (choices.length() == 0) return "" to ""
            val msg = choices.optJSONObject(0)?.optJSONObject("message") ?: return "" to ""
            val content = if (msg.has("content") && !msg.isNull("content")) msg.optString("content", "") else ""
            val rc = if (msg.has("reasoning_content") && !msg.isNull("reasoning_content")) {
                msg.optString("reasoning_content", "")
            } else {
                ""
            }
            val reasoning = rc.ifEmpty {
                if (msg.has("reasoning") && !msg.isNull("reasoning")) msg.optString("reasoning", "") else ""
            }
            content to reasoning
        } catch (_: Exception) {
            "" to ""
        }
    }
}

class NvidiaSseAccumulator(
    private val onContentDelta: ((delta: String, fullContent: String) -> Unit)? = null,
    private val onReasoningDelta: ((delta: String, fullReasoning: String) -> Unit)? = null
) {
    private val contentBuf = StringBuilder()
    private val reasoningBuf = StringBuilder()
    var isDone: Boolean = false
        private set

    fun pushLine(rawLine: String) {
        if (isDone) return
        val ev = AiProviderEngine.parseSseLine(rawLine) ?: return
        if (ev.done) {
            isDone = true
            return
        }
        if (ev.reasoningDelta.isNotEmpty()) {
            reasoningBuf.append(ev.reasoningDelta)
            onReasoningDelta?.invoke(ev.reasoningDelta, reasoningBuf.toString())
        }
        if (ev.contentDelta.isNotEmpty()) {
            contentBuf.append(ev.contentDelta)
            onContentDelta?.invoke(ev.contentDelta, contentBuf.toString())
        }
    }

    fun content(): String = contentBuf.toString()
    fun reasoning(): String = reasoningBuf.toString()
}
