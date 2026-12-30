package com.example

import com.example.data.AiConfigReadiness
import com.example.data.AiKeyPreference
import com.example.data.AiLearningRuleRecord
import com.example.data.AiSettingsEngine
import com.example.data.AiSettingsState
import com.example.data.LegacyFeatureFlags
import com.example.data.ScreenCopilotLanguage
import com.example.data.SharedAiConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiSettingsEngineTest {

    private val validKey = "AIzaSyTestKeyValueForUnitTests1234567890"
    private val wsKey = "AIzaSyWorkspaceSharedKeyValue1234567890"

    @Test
    fun maskApiKeyHidesMiddleCharactersAndHandlesShortOrBlankValues() {
        assertEquals("Not set", AiSettingsEngine.maskApiKey(""))
        assertEquals("Not set", AiSettingsEngine.maskApiKey("   "))
        assertEquals("****", AiSettingsEngine.maskApiKey("12345678"))
        assertEquals("AIza...7890", AiSettingsEngine.maskApiKey(validKey))
    }

    @Test
    fun validateApiKeyFormatChecksBlankSpacesLengthAndPrefix() {
        val blank = AiSettingsEngine.validateApiKeyFormat("  ")
        assertTrue(blank.isBlank)
        assertTrue(blank.isValid)

        val spaces = AiSettingsEngine.validateApiKeyFormat("AIzaSy 12345678901234567890")
        assertFalse(spaces.isValid)

        val shortKey = AiSettingsEngine.validateApiKeyFormat("AIzaTooShort")
        assertFalse(shortKey.isValid)

        val tooLong = AiSettingsEngine.validateApiKeyFormat("AIza" + "x".repeat(260))
        assertFalse(tooLong.isValid)

        val nonAiza = AiSettingsEngine.validateApiKeyFormat("sk-12345678901234567890123456")
        assertTrue(nonAiza.isValid)
        assertTrue(nonAiza.isWarningOnly)

        val ok = AiSettingsEngine.validateApiKeyFormat(validKey)
        assertTrue(ok.isValid)
        assertFalse(ok.isWarningOnly)
    }

    @Test
    fun buildCandidateChainHandlesNormalAndLegacyModelsWithoutDuplicates() {
        val firebaseChain = AiSettingsEngine.buildCandidateChain("unknown-legacy-model", firebaseOnly = true)
        assertEquals(AiSettingsEngine.PRIMARY_MODEL, firebaseChain.first())
        assertEquals(firebaseChain.distinct(), firebaseChain)

        val restChain = AiSettingsEngine.buildCandidateChain("gemini-2.5-flash", firebaseOnly = false)
        assertEquals("gemini-2.5-flash", restChain.first())
        assertTrue(restChain.contains(AiSettingsEngine.PRIMARY_MODEL))
        assertEquals(restChain.distinct(), restChain)
    }

    @Test
    fun resolveCredentialsSupportsSplitAdminVaultAndFirebaseFallback() {
        val publicEnabled = SharedAiConfig(
            id = AiSettingsEngine.PUBLIC_CONFIG_DOC_ID,
            sharedApiKey = "",
            defaultModel = "gemini-3.5-flash-lite",
            workspaceKeyEnabled = true
        )

        // Staff (non-admin) on AUTO with no personal key falls back cleanly to Firebase AI Logic
        val staffAuto = AiSettingsEngine.resolveCredentials(
            local = AiSettingsState(apiKey = "", keyPreference = AiKeyPreference.AUTO),
            sharedPublic = publicEnabled,
            adminSharedKey = ""
        )
        assertTrue(staffAuto.useFirebaseAi)
        assertEquals("", staffAuto.apiKey)

        // Admin on AUTO with no personal key picks up the Admin-only vault key
        val adminAuto = AiSettingsEngine.resolveCredentials(
            local = AiSettingsState(apiKey = "", keyPreference = AiKeyPreference.AUTO),
            sharedPublic = publicEnabled,
            adminSharedKey = wsKey
        )
        assertFalse(adminAuto.useFirebaseAi)
        assertEquals(wsKey, adminAuto.apiKey)

        // Explicit FIREBASE_AI ignores keys
        val explicitFirebase = AiSettingsEngine.resolveCredentials(
            local = AiSettingsState(apiKey = validKey, keyPreference = AiKeyPreference.FIREBASE_AI),
            sharedPublic = publicEnabled,
            adminSharedKey = wsKey
        )
        assertTrue(explicitFirebase.useFirebaseAi)
        assertEquals("", explicitFirebase.apiKey)

        // Explicit PERSONAL without key reports NEEDS_KEY warning
        val personalStatus = AiSettingsEngine.evaluateStatus(
            local = AiSettingsState(apiKey = "", keyPreference = AiKeyPreference.PERSONAL),
            sharedPublic = publicEnabled,
            adminSharedKey = wsKey,
            isAdmin = false
        )
        assertEquals(AiConfigReadiness.NEEDS_KEY, personalStatus.readiness)
        assertTrue(personalStatus.warnings.any { it.contains("Personal Key Only") })

        // Explicit WORKSPACE for non-admin explains Admin-only vault
        val staffWsStatus = AiSettingsEngine.evaluateStatus(
            local = AiSettingsState(apiKey = "", keyPreference = AiKeyPreference.WORKSPACE),
            sharedPublic = publicEnabled,
            adminSharedKey = "",
            isAdmin = false
        )
        assertEquals(AiConfigReadiness.NEEDS_KEY, staffWsStatus.readiness)
        assertTrue(staffWsStatus.warnings.any { it.contains("Admin-only vault") })
    }

    @Test
    fun legacyFlagHelpersToggleExactKeys() {
        val base = LegacyFeatureFlags()
        assertFalse(AiSettingsEngine.isLegacyFlagEnabled(base, "legacyStaticAiMode"))
        val updated = AiSettingsEngine.setLegacyFlag(base, "legacyStaticAiMode", true)
        assertTrue(AiSettingsEngine.isLegacyFlagEnabled(updated, "legacyStaticAiMode"))
        assertFalse(AiSettingsEngine.isLegacyFlagEnabled(updated, "legacyAllYearsUnfiltered"))
        assertFalse(AiSettingsEngine.isLegacyFlagEnabled(updated, "nonexistentFlag"))
    }

    @Test
    fun sampleVoicePhraseReturnsNonEmptyCleanTextForAllLanguages() {
        for (lang in ScreenCopilotLanguage.entries) {
            val phrase = AiSettingsEngine.sampleVoicePhrase(lang)
            assertTrue("Empty phrase for $lang", phrase.isNotBlank())
        }
    }

    @Test
    fun duplicateDetectionExportAndImportRoundTripWorkCleanly() {
        val existing = listOf(
            AiLearningRuleRecord(
                id = "r1",
                recordType = "RULE",
                category = "SOP_RULE",
                title = "IBR MTC Heat Check",
                instruction = "Match CF8M Heat Number before dispatch.",
                moduleScope = "QUALITY_NDT",
                enabled = true
            ),
            AiLearningRuleRecord(
                id = "fb1",
                recordType = "FEEDBACK",
                category = "FEEDBACK_LOG",
                title = "Feedback: Hydro check",
                instruction = "User marked helpful.",
                moduleScope = "QUALITY_NDT"
            )
        )

        assertNotNull(AiSettingsEngine.findDuplicateRule(existing, "  ibr mtc   heat check ", "quality_ndt"))
        assertNull(AiSettingsEngine.findDuplicateRule(existing, "IBR MTC Heat Check", "QUALITY_NDT", excludeId = "r1"))
        assertNull(AiSettingsEngine.findDuplicateRule(existing, "IBR MTC Heat Check", "STORE"))

        val exportJson = AiSettingsEngine.buildRulesExportJson(existing, "2026-12-22T00:00:00Z")
        // Feedback logs must not be included in exported rule backups
        assertFalse(exportJson.contains("Feedback: Hydro check"))

        val roundTrip = AiSettingsEngine.parseRulesImportJson(exportJson, existing)
        assertTrue(roundTrip.ok)
        assertEquals(1, roundTrip.duplicateCount)
        assertEquals(0, roundTrip.newCount)
        assertEquals("r1", roundTrip.candidates.first().existingId)

        val mixedJson = """
        {
          "version": 1,
          "rules": [
            {"category": "INVALID_CAT", "title": "Quote Followup", "instruction": "Follow up after 3 days.", "moduleScope": "sales", "enabled": true},
            {"category": "SOP_RULE", "title": "IBR MTC Heat Check", "instruction": "Updated instruction.", "moduleScope": "QUALITY_NDT"},
            {"category": "SOP_RULE", "title": "", "instruction": "Missing title should be skipped"}
          ]
        }
        """.trimIndent()
        val mixed = AiSettingsEngine.parseRulesImportJson(mixedJson, existing)
        assertTrue(mixed.ok)
        assertEquals(1, mixed.newCount)
        assertEquals(1, mixed.duplicateCount)
        assertEquals(1, mixed.invalidCount)
        val newCandidate = mixed.candidates.first { !it.isDuplicate }
        assertEquals("SOP_RULE", newCandidate.record.category)
        assertEquals("SALES", newCandidate.record.moduleScope)

        val invalidJson = AiSettingsEngine.parseRulesImportJson("{not valid json", existing)
        assertFalse(invalidJson.ok)
    }

    @Test
    fun adminWithInvalidWorkspaceKeyProducesWarningReadiness() {
        val publicEnabled = SharedAiConfig(
            id = AiSettingsEngine.PUBLIC_CONFIG_DOC_ID,
            sharedApiKey = "",
            defaultModel = "gemini-3.5-flash-lite",
            workspaceKeyEnabled = true
        )
        val status = AiSettingsEngine.evaluateStatus(
            local = AiSettingsState(apiKey = "", keyPreference = AiKeyPreference.WORKSPACE),
            sharedPublic = publicEnabled,
            adminSharedKey = "bad short",
            isAdmin = true
        )
        assertEquals(AiConfigReadiness.WARNING, status.readiness)
        assertTrue(status.warnings.any { it.contains("Workspace Key:", ignoreCase = true) })
    }
}
