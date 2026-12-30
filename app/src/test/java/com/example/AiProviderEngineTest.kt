package com.example

import com.example.data.AiProviderEngine
import com.example.data.AiProviderId
import com.example.data.AiProviderSettings
import com.example.data.NvidiaChatMessage
import com.example.data.NvidiaErrorCode
import com.example.data.NvidiaProviderConfig
import com.example.data.NvidiaSseAccumulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AiProviderEngineTest {

    @Test
    fun defaultSettingsPreserveExistingDefaultAi() {
        val defaults = AiProviderSettings()
        assertEquals(AiProviderId.DEFAULT, defaults.activeProvider)
        assertEquals(AiProviderEngine.DEFAULT_BASE_URL, defaults.nvidia.baseUrl)
        assertEquals("nvidia/nemotron-3.5-super-vl-120b-a12b", AiProviderEngine.DEFAULT_NVIDIA_MODEL_ID)
        assertEquals("nvidia/nemotron-3.5-super-vl-120b-a12b", defaults.nvidia.modelSelection)
        assertEquals(AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL, defaults.openRouter.baseUrl)
        assertEquals(AiProviderEngine.DEFAULT_OPENROUTER_MODEL, defaults.openRouter.modelSelection)
        assertFalse(defaults.openRouter.enableThinking)
        assertEquals(1.0f, defaults.nvidia.temperature, 0.0001f)
        assertEquals(0.95f, defaults.nvidia.topP, 0.0001f)
        assertEquals(16384, defaults.nvidia.maxTokens)
        assertTrue(defaults.nvidia.enableThinking)
        assertTrue(defaults.nvidia.showThinkingProcess)
        assertTrue(defaults.nvidia.autoFallbackToDefault)
    }

    @Test
    fun resolveChatEndpointNormalizesTrailingSlashesAndPath() {
        val base1 = NvidiaProviderConfig(baseUrl = "https://integrate.api.nvidia.com/v1///")
        assertEquals(
            "https://integrate.api.nvidia.com/v1/chat/completions",
            AiProviderEngine.resolveChatEndpoint(base1)
        )
        val base2 = NvidiaProviderConfig(baseUrl = "https://example.com/v1/chat/completions")
        assertEquals(
            "https://example.com/v1/chat/completions",
            AiProviderEngine.resolveChatEndpoint(base2)
        )
    }

    @Test
    fun validateConfigAndMaskKeyEnforceCleanInputs() {
        val missingKey = AiProviderEngine.validateConfig(NvidiaProviderConfig(apiKey = ""))
        assertFalse(missingKey.ok)
        assertTrue(missingKey.errors.any { it.contains("API key", ignoreCase = true) })

        val valid = AiProviderEngine.validateConfig(
            NvidiaProviderConfig(apiKey = "nvapi-1234567890abcdef123456")
        )
        assertTrue(valid.ok)
        assertTrue(valid.errors.isEmpty())

        val badCustomModel = AiProviderEngine.validateConfig(
            NvidiaProviderConfig(
                apiKey = "nvapi-1234567890abcdef123456",
                modelSelection = AiProviderEngine.CUSTOM_MODEL_KEY,
                customModelId = "   "
            )
        )
        assertFalse(badCustomModel.ok)

        assertEquals("Not set", AiProviderEngine.maskKey(""))
        assertEquals("****", AiProviderEngine.maskKey("short"))
        assertEquals("nvapi-...9876", AiProviderEngine.maskKey("nvapi-1234567890abcdef9876"))
    }

    @Test
    fun buildPayloadJsonOmitsThinkingFlagWhenDisabledAndIncludesWhenEnabled() {
        val cfg = NvidiaProviderConfig(
            modelSelection = AiProviderEngine.CUSTOM_MODEL_KEY,
            customModelId = "meta/llama-custom-test"
        )
        assertEquals("meta/llama-custom-test", AiProviderEngine.resolveModelId(cfg))

        val probePayload = AiProviderEngine.buildPayloadJson(
            config = cfg,
            messages = listOf(NvidiaChatMessage(role = "user", text = "hi")),
            stream = false,
            maxTokensOverride = 50,
            enableThinkingOverride = false
        )
        assertEquals("meta/llama-custom-test", probePayload.getString("model"))
        assertEquals(false, probePayload.getBoolean("stream"))
        assertEquals(50, probePayload.getInt("max_tokens"))
        assertFalse(probePayload.has("chat_template_kwargs"))

        val thinkingPayload = AiProviderEngine.buildPayloadJson(
            config = cfg,
            messages = listOf(NvidiaChatMessage(role = "user", text = "plan")),
            stream = true,
            enableThinkingOverride = true
        )
        assertTrue(thinkingPayload.has("chat_template_kwargs"))
        assertTrue(thinkingPayload.getJSONObject("chat_template_kwargs").getBoolean("enable_thinking"))
    }

    @Test
    fun sseParserAndAccumulatorHandleCommentsEmptyChoicesAndDone() {
        assertNull(AiProviderEngine.parseSseLine(""))
        assertNull(AiProviderEngine.parseSseLine(": ping"))
        assertNull(AiProviderEngine.parseSseLine("data: {\"choices\":[]}"))
        assertNull(AiProviderEngine.parseSseLine("data: {bad-json"))

        val doneEv = AiProviderEngine.parseSseLine("data: [DONE]")
        assertNotNull(doneEv)
        assertTrue(doneEv!!.done)

        val reasoningParts = mutableListOf<String>()
        val contentParts = mutableListOf<String>()
        val acc = NvidiaSseAccumulator(
            onContentDelta = { _, full -> contentParts += full },
            onReasoningDelta = { _, full -> reasoningParts += full }
        )
        acc.pushLine(": keep-alive")
        acc.pushLine("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Step \"}}]}")
        acc.pushLine("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"1.\"}}]}")
        acc.pushLine("data: {\"choices\":[]}")
        acc.pushLine("data: {\"choices\":[{\"delta\":{\"content\":\"Final \"}}]}")
        acc.pushLine("data: {\"choices\":[{\"delta\":{\"content\":\"answer\"}}]}")
        acc.pushLine("data: [DONE]")
        acc.pushLine("data: {\"choices\":[{\"delta\":{\"content\":\" ignored\"}}]}")

        assertTrue(acc.isDone)
        assertEquals("Step 1.", acc.reasoning())
        assertEquals("Final answer", acc.content())
        assertEquals(listOf("Step ", "Step 1."), reasoningParts)
        assertEquals(listOf("Final ", "Final answer"), contentParts)
    }

    @Test
    fun httpErrorClassifierAndVisionDetectionWorkAsExpected() {
        assertEquals(
            NvidiaErrorCode.INVALID_KEY_401,
            AiProviderEngine.classifyHttpError(401, "{\"error\":{\"message\":\"bad\"}}").code
        )
        assertEquals(
            NvidiaErrorCode.FORBIDDEN_403,
            AiProviderEngine.classifyHttpError(403, "").code
        )
        val e404 = AiProviderEngine.classifyHttpError(404, "", "nvidia/nemotron-3-ultra-550b-a55b")
        assertEquals(NvidiaErrorCode.MODEL_NOT_ENABLED_404, e404.code)
        assertTrue(e404.message.contains("Model Not Enabled"))
        assertEquals(
            NvidiaErrorCode.RATE_LIMIT_429,
            AiProviderEngine.classifyHttpError(429, "").code
        )

        assertTrue(AiProviderEngine.isModelVisionCapable("nvidia/nemotron-3.5-super-vl-120b-a12b"))
        assertFalse(AiProviderEngine.isModelVisionCapable("nvidia/nemotron-3-ultra-550b-a55b"))
        assertTrue(AiProviderEngine.isModelVisionCapable("custom/my-vision-model"))
    }

    @Test
    fun openRouterHeadersPayloadGatingAndSlotIsolationWorkStrictly() {
        val orCfg = AiProviderEngine.defaultOpenRouterConfig().copy(apiKey = "sk-or-v1-1234567890abcdef1234")
        val nvCfg = NvidiaProviderConfig(apiKey = "nvapi-1234567890abcdef1234")

        val orHeaders = AiProviderEngine.buildRequestHeaders(orCfg)
        assertEquals(AiProviderEngine.OPENROUTER_REFERER_HEADER, orHeaders["HTTP-Referer"])
        assertEquals(AiProviderEngine.OPENROUTER_TITLE_HEADER, orHeaders["X-Title"])

        val nvHeaders = AiProviderEngine.buildRequestHeaders(nvCfg)
        assertFalse(nvHeaders.containsKey("HTTP-Referer"))
        assertFalse(nvHeaders.containsKey("X-Title"))

        val orPayload = AiProviderEngine.buildPayloadJson(
            config = orCfg.copy(enableThinking = true),
            messages = listOf(NvidiaChatMessage(role = "user", text = "hi")),
            stream = true,
            enableThinkingOverride = true
        )
        assertFalse(orPayload.has("chat_template_kwargs"))

        val settings = AiProviderSettings(
            activeProvider = AiProviderId.OPENROUTER,
            nvidia = nvCfg,
            openRouter = orCfg
        )
        assertTrue(settings.isOpenAiCompatActive())
        assertEquals(orCfg.apiKey, settings.activeCompatConfig().apiKey)
        assertEquals(nvCfg.apiKey, settings.nvidia.apiKey)

        // OpenRouter reasoning field fallback in both SSE and non-streaming responses
        val orAcc = NvidiaSseAccumulator()
        orAcc.pushLine("data: {\"choices\":[{\"delta\":{\"reasoning\":\"Step OR\"}}]}")
        orAcc.pushLine("data: {\"choices\":[{\"delta\":{\"content\":\"Done\"}}]}")
        orAcc.pushLine("data: [DONE]")
        assertEquals("Step OR", orAcc.reasoning())
        assertEquals("Done", orAcc.content())

        val (nsContent, nsReasoning) = AiProviderEngine.extractNonStreamingContent(
            """{"choices":[{"message":{"content":"OK","reasoning":"Because A"}}]}"""
        )
        assertEquals("OK", nsContent)
        assertEquals("Because A", nsReasoning)

        val or401 = AiProviderEngine.classifyHttpError(
            status = 401,
            bodyText = "",
            baseUrl = AiProviderEngine.DEFAULT_OPENROUTER_BASE_URL
        )
        assertTrue(or401.message.contains("OpenRouter"))
        val nv429 = AiProviderEngine.classifyHttpError(
            status = 429,
            bodyText = "",
            baseUrl = AiProviderEngine.DEFAULT_BASE_URL
        )
        assertTrue(nv429.message.contains("NVIDIA"))
    }
}
