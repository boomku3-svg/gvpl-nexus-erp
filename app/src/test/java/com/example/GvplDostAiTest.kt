package com.example

import com.example.data.AiActionExecutor
import com.example.data.AiKnowledgeCatalog
import com.example.data.ErpDestination
import com.example.data.ScreenCopilotLanguage
import com.example.data.WorkspaceMember
import com.example.data.WorkspaceSession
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
}
