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
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

private val Context.aiProviderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "gvpl_ai_provider_settings"
)

data class NvidiaStreamResult(
    val content: String,
    val reasoning: String,
    val modelUsed: String
)

/**
 * Device-local DataStore repository + OkHttp SSE streaming client for NVIDIA Nemotron.
 * API keys are strictly isolated per signed-in user on this device, NEVER synced to Firestore,
 * NEVER hardcoded, and NEVER sent to Default AI.
 */
class AiProviderRepository(private val context: Context) {
    private val legacyActiveProvider = stringPreferencesKey("active_provider")
    private val legacyBaseUrl = stringPreferencesKey("nvidia_base_url")
    private val legacyCorsProxy = stringPreferencesKey("nvidia_cors_proxy_url")
    private val legacyApiKey = stringPreferencesKey("nvidia_api_key")
    private val legacyModelSelection = stringPreferencesKey("nvidia_model_selection")
    private val legacyCustomModel = stringPreferencesKey("nvidia_custom_model_id")
    private val legacyTemperature = floatPreferencesKey("nvidia_temperature")
    private val legacyTopP = floatPreferencesKey("nvidia_top_p")
    private val legacyMaxTokens = intPreferencesKey("nvidia_max_tokens")
    private val legacyEnableThinking = booleanPreferencesKey("nvidia_enable_thinking")
    private val legacyShowThinking = booleanPreferencesKey("nvidia_show_thinking")
    private val legacyAutoFallback = booleanPreferencesKey("nvidia_auto_fallback")
    private val legacyMigratedFlag = booleanPreferencesKey("legacy_nvidia_migrated_v1")

    private val activeScopeFlow = MutableStateFlow("")

    companion object {
        fun normalizeUserScopeKey(uid: String?, email: String?): String {
            val raw = uid?.trim().orEmpty().ifBlank { email?.trim()?.lowercase().orEmpty() }
            if (raw.isBlank()) return ""
            return raw
                .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                .replace(Regex("_+"), "_")
                .trim('_')
                .take(64)
        }
    }

    private fun keyActiveProvider(scope: String) =
        if (scope.isBlank()) legacyActiveProvider else stringPreferencesKey("active_provider_u_$scope")
    private fun keyBaseUrl(scope: String) =
        if (scope.isBlank()) legacyBaseUrl else stringPreferencesKey("nvidia_base_url_u_$scope")
    private fun keyCorsProxy(scope: String) =
        if (scope.isBlank()) legacyCorsProxy else stringPreferencesKey("nvidia_cors_proxy_url_u_$scope")
    private fun keyApiKey(scope: String) =
        if (scope.isBlank()) legacyApiKey else stringPreferencesKey("nvidia_api_key_u_$scope")
    private fun keyModelSelection(scope: String) =
        if (scope.isBlank()) legacyModelSelection else stringPreferencesKey("nvidia_model_selection_u_$scope")
    private fun keyCustomModel(scope: String) =
        if (scope.isBlank()) legacyCustomModel else stringPreferencesKey("nvidia_custom_model_id_u_$scope")
    private fun keyTemperature(scope: String) =
        if (scope.isBlank()) legacyTemperature else floatPreferencesKey("nvidia_temperature_u_$scope")
    private fun keyTopP(scope: String) =
        if (scope.isBlank()) legacyTopP else floatPreferencesKey("nvidia_top_p_u_$scope")
    private fun keyMaxTokens(scope: String) =
        if (scope.isBlank()) legacyMaxTokens else intPreferencesKey("nvidia_max_tokens_u_$scope")
    private fun keyEnableThinking(scope: String) =
        if (scope.isBlank()) legacyEnableThinking else booleanPreferencesKey("nvidia_enable_thinking_u_$scope")
    private fun keyShowThinking(scope: String) =
        if (scope.isBlank()) legacyShowThinking else booleanPreferencesKey("nvidia_show_thinking_u_$scope")
    private fun keyAutoFallback(scope: String) =
        if (scope.isBlank()) legacyAutoFallback else booleanPreferencesKey("nvidia_auto_fallback_u_$scope")

    // Strictly separate per-user DataStore keys for OpenRouter so adding sk-or-... never overwrites nvapi-...
    private fun keyOrBaseUrl(scope: String) = stringPreferencesKey("openrouter_base_url_u_$scope")
    private fun keyOrCorsProxy(scope: String) = stringPreferencesKey("openrouter_cors_proxy_url_u_$scope")
    private fun keyOrApiKey(scope: String) = stringPreferencesKey("openrouter_api_key_u_$scope")
    private fun keyOrModelSelection(scope: String) = stringPreferencesKey("openrouter_model_selection_u_$scope")
    private fun keyOrCustomModel(scope: String) = stringPreferencesKey("openrouter_custom_model_id_u_$scope")
    private fun keyOrTemperature(scope: String) = floatPreferencesKey("openrouter_temperature_u_$scope")
    private fun keyOrTopP(scope: String) = floatPreferencesKey("openrouter_top_p_u_$scope")
    private fun keyOrMaxTokens(scope: String) = intPreferencesKey("openrouter_max_tokens_u_$scope")
    private fun keyOrEnableThinking(scope: String) = booleanPreferencesKey("openrouter_enable_thinking_u_$scope")
    private fun keyOrShowThinking(scope: String) = booleanPreferencesKey("openrouter_show_thinking_u_$scope")
    private fun keyOrAutoFallback(scope: String) = booleanPreferencesKey("openrouter_auto_fallback_u_$scope")

    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val testClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val activeCallRef = AtomicReference<Call?>(null)

    suspend fun setActiveUserScope(uid: String?, email: String?) {
        val nextScope = normalizeUserScopeKey(uid, email)
        if (nextScope.isNotBlank()) {
            context.aiProviderDataStore.edit { prefs ->
                if (prefs[legacyMigratedFlag] != true) {
                    val hasLegacy = !prefs[legacyApiKey].isNullOrBlank() ||
                        prefs[legacyActiveProvider] == AiProviderId.NVIDIA_NEMOTRON.name ||
                        (!prefs[legacyBaseUrl].isNullOrBlank() && prefs[legacyBaseUrl] != AiProviderEngine.DEFAULT_BASE_URL)
                    if (hasLegacy && prefs[keyApiKey(nextScope)] == null && prefs[keyActiveProvider(nextScope)] == null) {
                        prefs[legacyActiveProvider]?.let { prefs[keyActiveProvider(nextScope)] = it }
                        prefs[legacyBaseUrl]?.let { prefs[keyBaseUrl(nextScope)] = it }
                        prefs[legacyCorsProxy]?.let { prefs[keyCorsProxy(nextScope)] = it }
                        prefs[legacyApiKey]?.let { legacySecret ->
                            val plain = SecureSecretCipher.decryptSecret(context, legacySecret)
                            if (plain.isNotBlank()) {
                                prefs[keyApiKey(nextScope)] = SecureSecretCipher.encryptSecret(context, plain)
                            }
                        }
                        prefs[legacyModelSelection]?.let { prefs[keyModelSelection(nextScope)] = it }
                        prefs[legacyCustomModel]?.let { prefs[keyCustomModel(nextScope)] = it }
                        prefs[legacyTemperature]?.let { prefs[keyTemperature(nextScope)] = it }
                        prefs[legacyTopP]?.let { prefs[keyTopP(nextScope)] = it }
                        prefs[legacyMaxTokens]?.let { prefs[keyMaxTokens(nextScope)] = it }
                        prefs[legacyEnableThinking]?.let { prefs[keyEnableThinking(nextScope)] = it }
                        prefs[legacyShowThinking]?.let { prefs[keyShowThinking(nextScope)] = it }
                        prefs[legacyAutoFallback]?.let { prefs[keyAutoFallback(nextScope)] = it }
                    }
                    prefs.remove(legacyActiveProvider)
                    prefs.remove(legacyBaseUrl)
                    prefs.remove(legacyCorsProxy)
                    prefs.remove(legacyApiKey)
                    prefs.remove(legacyModelSelection)
                    prefs.remove(legacyCustomModel)
                    prefs.remove(legacyTemperature)
                    prefs.remove(legacyTopP)
                    prefs.remove(legacyMaxTokens)
                    prefs.remove(legacyEnableThinking)
                    prefs.remove(legacyShowThinking)
                    prefs.remove(legacyAutoFallback)
                    prefs[legacyMigratedFlag] = true
                }
            }
        }
        activeScopeFlow.value = nextScope
    }

    val settingsFlow: Flow<AiProviderSettings> = combine(
        activeScopeFlow,
        context.aiProviderDataStore.data
    ) { scope, prefs ->
        if (scope.isBlank()) {
            return@combine AiProviderSettings()
        }
        val provider = prefs[keyActiveProvider(scope)]?.let { raw ->
            AiProviderId.entries.firstOrNull { it.name == raw }
        } ?: AiProviderId.DEFAULT
        val orDefaults = AiProviderEngine.defaultOpenRouterConfig()
        AiProviderSettings(
            activeProvider = provider,
            nvidia = NvidiaProviderConfig(
                baseUrl = prefs[keyBaseUrl(scope)]?.ifBlank { AiProviderEngine.DEFAULT_BASE_URL }
                    ?: AiProviderEngine.DEFAULT_BASE_URL,
                corsProxyUrl = prefs[keyCorsProxy(scope)] ?: "",
                apiKey = SecureSecretCipher.decryptSecret(context, prefs[keyApiKey(scope)]),
                modelSelection = prefs[keyModelSelection(scope)]?.ifBlank { AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID }
                    ?: AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID,
                customModelId = prefs[keyCustomModel(scope)] ?: "",
                temperature = (prefs[keyTemperature(scope)] ?: 1.0f).coerceIn(0f, 2f),
                topP = (prefs[keyTopP(scope)] ?: 0.95f).coerceIn(0f, 1f),
                maxTokens = (prefs[keyMaxTokens(scope)] ?: 16384).coerceIn(64, 131072),
                enableThinking = prefs[keyEnableThinking(scope)] ?: true,
                showThinkingProcess = prefs[keyShowThinking(scope)] ?: true,
                autoFallbackToDefault = prefs[keyAutoFallback(scope)] ?: true
            ),
            openRouter = NvidiaProviderConfig(
                baseUrl = prefs[keyOrBaseUrl(scope)]?.ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL }
                    ?: AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL,
                corsProxyUrl = prefs[keyOrCorsProxy(scope)] ?: "",
                apiKey = SecureSecretCipher.decryptSecret(context, prefs[keyOrApiKey(scope)]),
                modelSelection = prefs[keyOrModelSelection(scope)]?.ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_MODEL }
                    ?: AiProviderEngine.DEFAULT_OPENROUTER_MODEL,
                customModelId = prefs[keyOrCustomModel(scope)] ?: "",
                temperature = (prefs[keyOrTemperature(scope)] ?: orDefaults.temperature).coerceIn(0f, 2f),
                topP = (prefs[keyOrTopP(scope)] ?: orDefaults.topP).coerceIn(0f, 1f),
                maxTokens = (prefs[keyOrMaxTokens(scope)] ?: orDefaults.maxTokens).coerceIn(64, 131072),
                enableThinking = prefs[keyOrEnableThinking(scope)] ?: orDefaults.enableThinking,
                showThinkingProcess = prefs[keyOrShowThinking(scope)] ?: orDefaults.showThinkingProcess,
                autoFallbackToDefault = prefs[keyOrAutoFallback(scope)] ?: orDefaults.autoFallbackToDefault
            )
        )
    }

    private suspend fun ensureActiveScope(): String {
        val current = activeScopeFlow.value
        if (current.isNotBlank()) return current
        val authUser = runCatching {
            if (FirebaseApp.getApps(context).isNotEmpty()) Firebase.auth.currentUser else null
        }.getOrNull()
        if (authUser != null) {
            setActiveUserScope(authUser.uid, authUser.email)
        }
        return activeScopeFlow.value
    }

    suspend fun saveActiveProvider(provider: AiProviderId): Boolean {
        val scope = ensureActiveScope()
        if (scope.isBlank()) {
            Log.w("AiProviderRepo", "Skipped saveActiveProvider: no signed-in user scope available.")
            return false
        }
        context.aiProviderDataStore.edit { prefs ->
            prefs[keyActiveProvider(scope)] = provider.name
        }
        return true
    }

    suspend fun saveSettings(settings: AiProviderSettings): Boolean {
        val scope = ensureActiveScope()
        if (scope.isBlank()) {
            Log.w("AiProviderRepo", "Skipped saveSettings: no signed-in user scope available.")
            return false
        }
        context.aiProviderDataStore.edit { prefs ->
            prefs[keyActiveProvider(scope)] = settings.activeProvider.name
            prefs[keyBaseUrl(scope)] = AiProviderEngine.normalizeBaseUrl(settings.nvidia.baseUrl)
            prefs[keyCorsProxy(scope)] = settings.nvidia.corsProxyUrl.trim()
            prefs[keyApiKey(scope)] = SecureSecretCipher.encryptSecret(context, settings.nvidia.apiKey.trim())
            prefs[keyModelSelection(scope)] = settings.nvidia.modelSelection.trim()
                .ifBlank { AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID }
            prefs[keyCustomModel(scope)] = settings.nvidia.customModelId.trim()
            prefs[keyTemperature(scope)] = settings.nvidia.temperature.coerceIn(0f, 2f)
            prefs[keyTopP(scope)] = settings.nvidia.topP.coerceIn(0f, 1f)
            prefs[keyMaxTokens(scope)] = settings.nvidia.maxTokens.coerceIn(64, 131072)
            prefs[keyEnableThinking(scope)] = settings.nvidia.enableThinking
            prefs[keyShowThinking(scope)] = settings.nvidia.showThinkingProcess
            prefs[keyAutoFallback(scope)] = settings.nvidia.autoFallbackToDefault

            prefs[keyOrBaseUrl(scope)] = settings.openRouter.baseUrl.trim().trimEnd('/')
                .ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL }
            prefs[keyOrCorsProxy(scope)] = settings.openRouter.corsProxyUrl.trim()
            prefs[keyOrApiKey(scope)] = SecureSecretCipher.encryptSecret(context, settings.openRouter.apiKey.trim())
            prefs[keyOrModelSelection(scope)] = settings.openRouter.modelSelection.trim()
                .ifBlank { AiProviderEngine.DEFAULT_OPENROUTER_MODEL }
            prefs[keyOrCustomModel(scope)] = settings.openRouter.customModelId.trim()
            prefs[keyOrTemperature(scope)] = settings.openRouter.temperature.coerceIn(0f, 2f)
            prefs[keyOrTopP(scope)] = settings.openRouter.topP.coerceIn(0f, 1f)
            prefs[keyOrMaxTokens(scope)] = settings.openRouter.maxTokens.coerceIn(64, 131072)
            prefs[keyOrEnableThinking(scope)] = settings.openRouter.enableThinking
            prefs[keyOrShowThinking(scope)] = settings.openRouter.showThinkingProcess
            prefs[keyOrAutoFallback(scope)] = settings.openRouter.autoFallbackToDefault
        }
        return true
    }

    fun cancelActiveStream() {
        activeCallRef.getAndSet(null)?.cancel()
    }

    fun bitmapToDataUrl(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }

    suspend fun testConnection(config: NvidiaProviderConfig): NvidiaConnectionTestResult =
        withContext(Dispatchers.IO) {
            val validation = AiProviderEngine.validateConfig(config)
            if (!validation.ok) {
                return@withContext NvidiaConnectionTestResult(
                    ok = false,
                    message = validation.errors.first(),
                    latencyMs = 0L,
                    errorCode = NvidiaErrorCode.INVALID_CONFIG
                )
            }
            val modelId = AiProviderEngine.resolveModelId(config)
            val endpoint = AiProviderEngine.resolveChatEndpoint(config)
            val payload = AiProviderEngine.buildPayloadJson(
                config = config,
                messages = listOf(NvidiaChatMessage(role = "user", text = "hi")),
                stream = false,
                maxTokensOverride = 50,
                enableThinkingOverride = false
            )
            val reqBuilder = Request.Builder()
                .url(endpoint)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            AiProviderEngine.buildRequestHeaders(config).forEach { (k, v) -> reqBuilder.header(k, v) }
            val req = reqBuilder.build()

            val providerLabel = when {
                AiProviderEngine.isOpenRouterEndpoint(config.baseUrl) -> "OpenRouter"
                AiProviderEngine.isNvidiaEndpoint(config.baseUrl) -> "NVIDIA"
                else -> "AI Endpoint"
            }
            val startNs = System.nanoTime()
            val call = testClient.newCall(req)
            val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause is CancellationException) call.cancel()
            }
            try {
                call.execute().use { resp ->
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val bodyText = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val ex = AiProviderEngine.classifyHttpError(resp.code, bodyText, modelId, config.baseUrl)
                        return@withContext NvidiaConnectionTestResult(
                            ok = false,
                            message = ex.message,
                            latencyMs = latencyMs,
                            statusCode = resp.code,
                            modelUsed = modelId,
                            errorCode = ex.code
                        )
                    }
                    val (content, reasoning) = AiProviderEngine.extractNonStreamingContent(bodyText)
                    val preview = content.ifBlank { reasoning }.trim().take(60)
                    return@withContext NvidiaConnectionTestResult(
                        ok = true,
                        message = "Connected ($modelId) in $latencyMs ms${if (preview.isNotBlank()) ": $preview" else ""}",
                        latencyMs = latencyMs,
                        statusCode = resp.code,
                        modelUsed = modelId
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SocketTimeoutException) {
                NvidiaConnectionTestResult(
                    ok = false,
                    message = "Request timed out waiting for $providerLabel API.",
                    latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L),
                    modelUsed = modelId,
                    errorCode = NvidiaErrorCode.TIMEOUT
                )
            } catch (e: IOException) {
                NvidiaConnectionTestResult(
                    ok = false,
                    message = if (call.isCanceled()) "Request stopped by user." else "Network error: ${e.message ?: "Unable to reach endpoint."}",
                    latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L),
                    modelUsed = modelId,
                    errorCode = if (call.isCanceled()) NvidiaErrorCode.ABORTED else NvidiaErrorCode.NETWORK_ERROR
                )
            } finally {
                cancelHandle?.dispose()
            }
        }

    suspend fun streamChatCompletion(
        config: NvidiaProviderConfig,
        messages: List<NvidiaChatMessage>,
        onContentDelta: ((delta: String, fullContent: String) -> Unit)? = null,
        onReasoningDelta: ((delta: String, fullReasoning: String) -> Unit)? = null
    ): Result<NvidiaStreamResult> = withContext(Dispatchers.IO) {
        val validation = AiProviderEngine.validateConfig(config)
        if (!validation.ok) {
            return@withContext Result.failure(
                NvidiaApiException(validation.errors.first(), NvidiaErrorCode.INVALID_CONFIG, 0)
            )
        }
        val providerLabel = when {
            AiProviderEngine.isOpenRouterEndpoint(config.baseUrl) -> "OpenRouter"
            AiProviderEngine.isNvidiaEndpoint(config.baseUrl) -> "NVIDIA"
            else -> "AI Endpoint"
        }
        val modelId = AiProviderEngine.resolveModelId(config)
        val endpoint = AiProviderEngine.resolveChatEndpoint(config)
        val payload = AiProviderEngine.buildPayloadJson(config, messages, stream = true)
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        AiProviderEngine.buildRequestHeaders(config).forEach { (k, v) -> reqBuilder.header(k, v) }
        val req = reqBuilder.build()

        val call = streamClient.newCall(req)
        activeCallRef.getAndSet(call)?.cancel()
        val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) call.cancel()
        }

        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errText = resp.body?.string().orEmpty()
                    return@withContext Result.failure(
                        AiProviderEngine.classifyHttpError(resp.code, errText, modelId, config.baseUrl)
                    )
                }
                val body = resp.body
                    ?: return@withContext Result.failure(
                        NvidiaApiException("Empty response body from $providerLabel API.", NvidiaErrorCode.UNKNOWN, resp.code)
                    )

                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("application/json")) {
                    val jsonText = body.string()
                    val (content, reasoning) = AiProviderEngine.extractNonStreamingContent(jsonText)
                    if (reasoning.isNotEmpty()) onReasoningDelta?.invoke(reasoning, reasoning)
                    if (content.isNotEmpty()) onContentDelta?.invoke(content, content)
                    return@withContext Result.success(
                        NvidiaStreamResult(content = content, reasoning = reasoning, modelUsed = modelId)
                    )
                }

                val accumulator = NvidiaSseAccumulator(
                    onContentDelta = onContentDelta,
                    onReasoningDelta = onReasoningDelta
                )
                val source = body.source()
                while (!source.exhausted() && !accumulator.isDone) {
                    val line = source.readUtf8Line() ?: break
                    accumulator.pushLine(line)
                }
                Result.success(
                    NvidiaStreamResult(
                        content = accumulator.content(),
                        reasoning = accumulator.reasoning(),
                        modelUsed = modelId
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            Result.failure(NvidiaApiException("Request timed out waiting for $providerLabel API.", NvidiaErrorCode.TIMEOUT, 0))
        } catch (e: InterruptedIOException) {
            if (call.isCanceled()) {
                Result.failure(NvidiaApiException("Request stopped by user.", NvidiaErrorCode.ABORTED, 0))
            } else {
                Result.failure(NvidiaApiException("Connection interrupted.", NvidiaErrorCode.NETWORK_ERROR, 0))
            }
        } catch (e: IOException) {
            if (call.isCanceled()) {
                Result.failure(NvidiaApiException("Request stopped by user.", NvidiaErrorCode.ABORTED, 0))
            } else {
                Result.failure(
                    NvidiaApiException(
                        "Network error: ${e.message ?: "Unable to reach $providerLabel API."}",
                        NvidiaErrorCode.NETWORK_ERROR,
                        0
                    )
                )
            }
        } finally {
            cancelHandle?.dispose()
            activeCallRef.compareAndSet(call, null)
        }
    }
}
