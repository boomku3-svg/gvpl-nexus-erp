package com.example

import com.example.data.AiProviderRepository
import com.example.data.ApiKeyWizardEngine
import com.example.data.WizardProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApiKeyWizardEngineTest {

    @Test
    fun normalizeUserScopeKey_prefersUidAndSanitizesEmail() {
        assertEquals("uid-abc-123", AiProviderRepository.normalizeUserScopeKey("uid-abc-123", "u@gvpl.in"))
        assertEquals("boom_user_gvpl_in", AiProviderRepository.normalizeUserScopeKey("", "Boom.User@GVPL.in"))
        assertEquals("", AiProviderRepository.normalizeUserScopeKey("", ""))
        assertEquals("", AiProviderRepository.normalizeUserScopeKey(null, null))
    }

    @Test
    fun sanitizePastedApiKey_stripsQuotesWhitespaceAndBearer() {
        assertEquals(
            "nvapi-1234567890abcdef",
            ApiKeyWizardEngine.sanitizePastedApiKey("  \"nvapi-1234567890abcdef\"\n")
        )
        assertEquals(
            "AIzaSy1234567890abcdef",
            ApiKeyWizardEngine.sanitizePastedApiKey("Bearer 'AIzaSy1234567890abcdef'")
        )
        assertEquals("", ApiKeyWizardEngine.sanitizePastedApiKey("   "))
    }

    @Test
    fun detectApiKeyProvider_handlesGeminiNvidiaIncompleteAndInvalid() {
        val g = ApiKeyWizardEngine.detectApiKeyProvider("AIzaSyABCDEF123456789012345")
        assertEquals(WizardProviderId.GEMINI, g.provider)
        assertTrue(g.isComplete)

        val n = ApiKeyWizardEngine.detectApiKeyProvider("nvapi-W6W7abcdef1234567890LMcr")
        assertEquals(WizardProviderId.NVIDIA_NEMOTRON, n.provider)
        assertTrue(n.isComplete)

        val orKey = ApiKeyWizardEngine.detectApiKeyProvider("sk-or-v1-1234567890abcdef9876")
        assertEquals(WizardProviderId.OPENROUTER, orKey.provider)
        assertTrue(orKey.isComplete)

        val shortOr = ApiKeyWizardEngine.detectApiKeyProvider("sk-or-short")
        assertEquals(WizardProviderId.OPENROUTER, shortOr.provider)
        assertFalse(shortOr.isComplete)

        val shortG = ApiKeyWizardEngine.detectApiKeyProvider("AIzaShort")
        assertEquals(WizardProviderId.GEMINI, shortG.provider)
        assertFalse(shortG.isComplete)

        val bad = ApiKeyWizardEngine.detectApiKeyProvider("sk-unknown-12345678901234")
        assertNull(bad.provider)
        assertFalse(bad.isComplete)

        val withSpace = ApiKeyWizardEngine.detectApiKeyProvider("nvapi-bad space 1234567890")
        assertNull(withSpace.provider)
        assertFalse(withSpace.isComplete)
    }

    @Test
    fun maskWizardApiKey_formatsCleanPreview() {
        assertEquals("nvapi-W6W7••••LMcr", ApiKeyWizardEngine.maskWizardApiKey("nvapi-W6W7abcdef1234567890LMcr"))
        assertEquals("sk-or-v1-••••9876", ApiKeyWizardEngine.maskWizardApiKey("sk-or-v1-1234567890abcdef9876"))
        assertEquals("AIzaSy••••2345", ApiKeyWizardEngine.maskWizardApiKey("AIzaSyABCDEF123456789012345"))
        assertEquals("Not set", ApiKeyWizardEngine.maskWizardApiKey(""))
        assertEquals("••••", ApiKeyWizardEngine.maskWizardApiKey("short"))
    }

    @Test
    fun parseGeminiModelsResponse_filtersAndRecommendsWorkingModel() {
        val json = """
            {
              "models": [
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-2.0-flash", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()
        val parsed = ApiKeyWizardEngine.parseGeminiModelsResponse(
            jsonText = json,
            preferredModels = listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite")
        )
        assertEquals("gemini-2.5-flash", parsed.recommendedModel)
        assertTrue(parsed.availableModels.contains("gemini-2.5-flash"))
        assertFalse(parsed.availableModels.contains("text-embedding-004"))
        assertTrue(parsed.fallbackNote?.contains("gemini-2.5-flash") == true)
    }

    @Test
    fun classifyGeminiHttpError_redactsKeyAndClassifiesCodes() {
        val secret = "AIzaSySECRETKEY1234567890"
        val (label400, msg400) = ApiKeyWizardEngine.classifyGeminiHttpError(
            status = 400,
            bodyText = """{"error":{"message":"API key not valid: $secret"}}""",
            secretKey = secret
        )
        assertEquals("400 Invalid Key", label400)
        assertFalse(msg400.contains(secret))

        assertEquals(
            "403 Forbidden",
            ApiKeyWizardEngine.classifyGeminiHttpError(403, """{"error":{"message":"Forbidden"}}""").first
        )
        assertEquals(
            "429 Rate Limit",
            ApiKeyWizardEngine.classifyGeminiHttpError(429, """{"error":{"message":"Quota exceeded"}}""").first
        )
    }
}
