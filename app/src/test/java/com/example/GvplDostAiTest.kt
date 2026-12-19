package com.example

import com.example.data.AiActionExecutor
import com.example.data.AiHumorLevel
import com.example.data.AiKnowledgeCatalog
import com.example.data.AiLearningCategory
import com.example.data.AiLearningRuleRecord
import com.example.data.AiPersonaVibe
import com.example.data.ErpDestination
import com.example.data.ErpRemarkDomain
import com.example.data.ItemRecord
import com.example.data.OfflineBrainInput
import com.example.data.OfflineErpBrain
import com.example.data.ScreenCopilotLanguage
import com.example.data.WorkspaceMember
import com.example.data.WorkspaceSession
import com.example.data.toCreateMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GvplDostAiTest {

    @Test
    fun `AiKnowledgeCatalog exposes 108 commands, 12 categories, and comprehensive module guides`() {
        assertEquals(12, AiKnowledgeCatalog.commandCategories.size)
        assertTrue("Expected >= 100 commands, got ${AiKnowledgeCatalog.powerCommands.size}", AiKnowledgeCatalog.powerCommands.size >= 100)
        assertTrue("Expected >= 20 module guides, got ${AiKnowledgeCatalog.moduleExplainGuides.size}", AiKnowledgeCatalog.moduleExplainGuides.size >= 20)
        assertTrue("Expected >= 24 glossary terms", AiKnowledgeCatalog.valveGlossary.size >= 24)

        val uniqueIds = AiKnowledgeCatalog.powerCommands.map { it.id }.toSet()
        assertEquals(AiKnowledgeCatalog.powerCommands.size, uniqueIds.size)

        val outGuide = AiKnowledgeCatalog.resolveGuide(ErpDestination.PRODUCTION, "OUTSOURCE")
        assertEquals("OUTSOURCE", outGuide.key)
        assertTrue(AiKnowledgeCatalog.compactGuidesReference().contains("DASHBOARD"))

        val guidelineCmd = AiKnowledgeCatalog.powerCommands.firstOrNull { it.id == "exp_screen" }
        assertEquals("/guideline", guidelineCmd?.slash)
        assertEquals("Guideline: Active Screen", guidelineCmd?.title)
        assertTrue(AiKnowledgeCatalog.powerCommands.none {
            "${it.slash} ${it.title} ${it.description} ${it.prompt}".contains("samjhao", ignoreCase = true)
        })
    }

    @Test
    fun `ScreenCopilotLanguage exposes 7 languages with regional speech locales`() {
        assertEquals(
            listOf(
                ScreenCopilotLanguage.AUTO,
                ScreenCopilotLanguage.ENGLISH,
                ScreenCopilotLanguage.HINDI,
                ScreenCopilotLanguage.HINGLISH,
                ScreenCopilotLanguage.GUJARATI,
                ScreenCopilotLanguage.MARATHI,
                ScreenCopilotLanguage.TAMIL,
            ),
            ScreenCopilotLanguage.entries
        )
        assertEquals("gu-IN", ScreenCopilotLanguage.GUJARATI.localeTag)
        assertEquals("mr-IN", ScreenCopilotLanguage.MARATHI.localeTag)
        assertEquals("ta-IN", ScreenCopilotLanguage.TAMIL.localeTag)
        assertEquals("hi-IN", ScreenCopilotLanguage.HINDI.localeTag)
        assertEquals("en-IN", ScreenCopilotLanguage.ENGLISH.localeTag)
    }

    @Test
    fun `AiActionExecutor distinguishes write actions and enforces RBAC write permission`() {
        assertTrue(AiActionExecutor.isWriteAction("CREATE_PURCHASE_INDENT"))
        assertTrue(AiActionExecutor.isWriteAction("LOG_HYDRO_TEST"))
        assertFalse(AiActionExecutor.isWriteAction("NAVIGATE"))
        assertFalse(AiActionExecutor.isWriteAction("OPEN_EXPLAIN"))

        val viewer = WorkspaceSession(
            member = WorkspaceMember(uid = "v1", role = "viewer", active = true),
            isAdmin = false
        )
        assertFalse(AiActionExecutor.canUserWrite(viewer))

        val readOnlyStaff = WorkspaceSession(
            member = WorkspaceMember(uid = "r1", role = "staff", active = true, permissions = mapOf("_mode" to "READ_ONLY")),
            isAdmin = false
        )
        assertFalse(AiActionExecutor.canUserWrite(readOnlyStaff))

        val activeStaff = WorkspaceSession(
            member = WorkspaceMember(uid = "s1", role = "staff", active = true, permissions = mapOf("_mode" to "STANDARD")),
            isAdmin = false
        )
        assertTrue(AiActionExecutor.canUserWrite(activeStaff))

        val admin = WorkspaceSession(member = null, isAdmin = true)
        assertTrue(AiActionExecutor.canUserWrite(admin))
    }

    @Test
    fun `OfflineErpBrain detects remark with voice intent and answers strictly in selected language`() {
        val intent = OfflineErpBrain.detectRemarkVoiceIntent("QC hydro test ka remark ke satha bol na he")
        assertTrue(intent.isRemarkRequest)
        assertTrue(intent.wantsSpeech)
        assertEquals(ErpRemarkDomain.QC, intent.domain)

        val reply = OfflineErpBrain.generateOfflineBrainReply(
            OfflineBrainInput(
                prompt = "Generate a QC hydro remark",
                screenTitle = "Quality, NDT & Testing",
                destination = ErpDestination.QUALITY_NDT,
                items = listOf(ItemRecord(id = "i1", itemName = "2in Ball Valve CF8M", stockQty = 2.0, minStockQty = 10.0, uom = "NOS")),
                persona = AiPersonaVibe.EXECUTIVE,
                humor = AiHumorLevel.OFF,
                languageMode = ScreenCopilotLanguage.ENGLISH,
                learningRules = listOf(
                    AiLearningRuleRecord(
                        id = "r1",
                        recordType = "RULE",
                        category = AiLearningCategory.SOP_RULE.id,
                        title = "API 598 Hold",
                        instruction = "Hold Class 300 shell test for 60s.",
                        moduleScope = "QUALITY_NDT",
                        enabled = true
                    )
                )
            )
        )
        assertTrue(reply.isFallbackOffline)
        assertTrue(reply.text.contains("Executive Summary"))
        assertTrue(reply.text.contains("QC & Hydro Test Remark"))
        assertTrue(reply.text.contains("Applied Learned Rules"))
        assertFalse(reply.text.contains("Arre", ignoreCase = true))
        assertTrue(reply.actions.isNotEmpty())
    }

    @Test
    fun `OfflineErpBrain builds learning prompt block and calculates valve, GST, and bar metrics accurately`() {
        val rules = listOf(
            AiLearningRuleRecord(id = "r1", recordType = "RULE", title = "IBR Form", instruction = "Check Form III-C", moduleScope = "QUALITY_NDT", enabled = true),
            AiLearningRuleRecord(id = "r2", recordType = "RULE", title = "Disabled", instruction = "Ignore", moduleScope = "ALL", enabled = false),
            AiLearningRuleRecord(id = "r3", recordType = "FEEDBACK", title = "FB", instruction = "Helpful", moduleScope = "ALL", enabled = false)
        )
        val block = OfflineErpBrain.buildLearningMemoryPromptBlock(rules, ErpDestination.QUALITY_NDT)
        assertTrue(block.contains("IBR Form"))
        assertFalse(block.contains("Disabled"))
        assertFalse(block.contains("Helpful"))

        val api300 = OfflineErpBrain.calculateApi598Pressure(300, 4.0)
        assertEquals(76.7, api300.shellTestBar, 0.2)
        assertEquals(56.2, api300.seatHydroBar, 0.2)
        assertEquals(60, api300.recommendedHoldSec)

        val gst = OfflineErpBrain.calculateGstSplit(10000.0, 18.0, isInterstate = false, isInclusive = false)
        assertEquals(900.0, gst.cgst, 0.01)
        assertEquals(900.0, gst.sgst, 0.01)
        assertEquals(11800.0, gst.total, 0.01)

        val roundKg = OfflineErpBrain.estimateSteelBarWeightKg("ROUND_BAR", 50.0, 1000.0)
        assertTrue(roundKg in 15.3..15.5)

        val createMap = rules.first().toCreateMap("uid1", listOf("uid1"), "Engineer")
        assertEquals("RULE", createMap["recordType"])
        assertEquals("SOP_RULE", createMap["category"])
    }
}
