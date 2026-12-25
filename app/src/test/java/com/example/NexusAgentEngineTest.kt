package com.example

import com.example.data.EmployeeRecord
import com.example.data.NexusAgentEngine
import com.example.data.NexusPlanStatus
import com.example.data.NexusRiskLevel
import com.example.data.NexusStepKind
import com.example.data.NexusVaultState
import com.example.data.PartyRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NexusAgentEngineTest {

    @Test
    fun parseNexusAgentBlocksExtractsClarifyAndPlanAndStripsTags() {
        val raw = """
            Here is your setup check.
            <NEXUS_CLARIFY>
            {
              "id": "cl_1",
              "title": "GitHub PAT Needed",
              "rationale": "Need token",
              "storeKeyTarget": "GITHUB_TOKEN",
              "fields": [
                {"key": "githubToken", "label": "Token", "type": "password", "required": true}
              ]
            }
            </NEXUS_CLARIFY>
            <NEXUS_PLAN>
            {
              "id": "pl_1",
              "title": "Discover TV & Open YouTube",
              "summary": "Scan and launch",
              "steps": [
                {"id": "s1", "kind": "TV_DISCOVER", "title": "Find TV", "risk": "SAFE"},
                {"id": "s2", "kind": "TV_OPEN_YOUTUBE", "title": "Launch YouTube", "risk": "SYSTEM", "param": "valve tour"}
              ]
            }
            </NEXUS_PLAN>
        """.trimIndent()

        val parsed = NexusAgentEngine.parseNexusAgentBlocks(raw)
        assertEquals("Here is your setup check.", parsed.cleanText)
        assertNotNull(parsed.clarify)
        assertEquals("GitHub PAT Needed", parsed.clarify?.title)
        assertEquals("GITHUB_TOKEN", parsed.clarify?.storeKeyTarget)
        assertNotNull(parsed.plan)
        assertEquals(NexusPlanStatus.AWAITING_APPROVAL, parsed.plan?.status)
        assertEquals(2, parsed.plan?.steps?.size)
        assertEquals(NexusStepKind.TV_DISCOVER, parsed.plan?.steps?.get(0)?.kind)
        assertEquals(NexusRiskLevel.SYSTEM, parsed.plan?.steps?.get(1)?.risk)
        assertEquals("valve tour", parsed.plan?.steps?.get(1)?.param)
    }

    @Test
    fun stripNexusStructuredTagsForStreamingHidesIncompleteBlocks() {
        val streaming = "Scanning network...\n<NEXUS_PLAN>{\"title\":\"Incomplete"
        assertEquals("Scanning network...", NexusAgentEngine.stripNexusStructuredTagsForStreaming(streaming))
    }

    @Test
    fun parseGithubRepoSlugAndAnalyzeRepoManifestsWorkCleanly() {
        assertEquals("octocat/hello-world", NexusAgentEngine.parseGithubRepoSlug("https://github.com/octocat/hello-world.git"))
        assertEquals("gvpl/nexus-erp", NexusAgentEngine.parseGithubRepoSlug("gvpl/nexus-erp"))
        assertNull(NexusAgentEngine.parseGithubRepoSlug("not a slug"))

        val recipe = NexusAgentEngine.analyzeRepoManifests(
            mapOf(
                "package.json" to """{"scripts":{"dev":"vite","test":"node --test"}}""",
                "requirements.txt" to "fastapi\nuvicorn\n"
            )
        )
        assertTrue(recipe.detectedStacks.contains("Node.js / JavaScript"))
        assertTrue(recipe.detectedStacks.contains("Python"))
        assertTrue(recipe.installCommands.any { it.second.contains("npm install") })
        assertTrue(recipe.installCommands.any { it.second.contains("pip install -r requirements.txt") })
        assertNotNull(recipe.startCommand)
        assertNotNull(recipe.testCommand)
    }

    @Test
    fun diagnoseCliFailureProducesSelfHealingStepsForMissingModulesAndPorts() {
        val nodeDiag = NexusAgentEngine.diagnoseCliFailure("node server.js", "Error: Cannot find module 'express'")
        assertTrue(nodeDiag.summary.contains("express"))
        assertEquals("npm install express", nodeDiag.suggestedFixSteps.first().command)

        val pyDiag = NexusAgentEngine.diagnoseCliFailure("python app.py", "ModuleNotFoundError: No module named 'requests'")
        assertTrue(pyDiag.summary.contains("requests"))
        assertEquals("pip install requests", pyDiag.suggestedFixSteps.first().command)

        val portDiag = NexusAgentEngine.diagnoseCliFailure("npm run dev", "Error: listen EADDRINUSE: address already in use :::3000")
        assertEquals(NexusStepKind.ONLINE_SEARCH, portDiag.suggestedFixSteps.first().kind)
    }

    @Test
    fun resolvePhoneForCallMatchesEmployeesPartiesAndDirectNumbers() {
        val employees = listOf(EmployeeRecord(id = "e1", name = "Ramesh Patel", department = "CNC", phone = "+919876543210"))
        val parties = listOf(PartyRecord(id = "p1", companyName = "Shakti Casting", contactPerson = "Kiranbhai", mobile = "9825011223"))

        val empHit = NexusAgentEngine.resolvePhoneForCall("call Ramesh", employees, parties)
        assertEquals(1, empHit.size)
        assertEquals("+919876543210", empHit.first().phone)

        val partyHit = NexusAgentEngine.resolvePhoneForCall("dial Shakti", employees, parties)
        assertEquals(1, partyHit.size)
        assertEquals("9825011223", partyHit.first().phone)

        val numHit = NexusAgentEngine.resolvePhoneForCall("call +91 99887 76655", employees, parties)
        assertEquals("+919988776655", numHit.first().phone)
    }

    @Test
    fun tryBuildLocalNexusIntentDetectsTvLanGithubAndWifiSafely() {
        val tv = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Open YouTube on my Smart TV",
            vault = NexusVaultState(),
            employees = emptyList(),
            parties = emptyList()
        )
        assertNotNull(tv?.plan)
        assertEquals(NexusStepKind.TV_DISCOVER, tv?.plan?.steps?.first()?.kind)

        val lan = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Mere WiFi network se kitane devices jude hue he list nikalo",
            vault = NexusVaultState(),
            employees = emptyList(),
            parties = emptyList()
        )
        assertNotNull(lan?.plan)
        assertEquals(NexusStepKind.LAN_SCAN, lan?.plan?.steps?.first()?.kind)

        val ghNoTok = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Connect my GitHub account",
            vault = NexusVaultState(githubToken = ""),
            employees = emptyList(),
            parties = emptyList()
        )
        assertNotNull(ghNoTok?.clarify)
        assertEquals("GITHUB_TOKEN", ghNoTok?.clarify?.storeKeyTarget)

        val wifi = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Change my hotspot password",
            vault = NexusVaultState(),
            employees = emptyList(),
            parties = emptyList()
        )
        assertNotNull(wifi?.plan)
        assertEquals(NexusStepKind.OS_WIFI_HOTSPOT, wifi?.plan?.steps?.first()?.kind)
    }

    @Test
    fun lookupOuiVendorAndXmlTagParsingWork() {
        assertEquals("Samsung Smart TV / Mobile", NexusAgentEngine.lookupOuiVendor("CC:6E:A4:11:22:33"))
        assertEquals("LG Living Room TV", NexusAgentEngine.parseXmlTag("<root><friendlyName>LG Living Room TV</friendlyName></root>", "friendlyName"))
    }

    @Test
    fun industrialValveAndDirectoryQueriesAreNotHijackedAsPhoneCallsAndCalculatorWorks() {
        val employees = listOf(EmployeeRecord(id = "e1", name = "Ramesh Patel", department = "CNC", phone = "+919876543210"))
        val parties = emptyList<PartyRecord>()

        val valveQuery = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Ring joint flange stock check",
            vault = NexusVaultState(),
            employees = employees,
            parties = parties
        )
        assertNull(valveQuery)

        val dirQuery = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Phone directory report for suppliers",
            vault = NexusVaultState(),
            employees = employees,
            parties = parties
        )
        assertNull(dirQuery)

        val directCall = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Call 9876543210",
            vault = NexusVaultState(),
            employees = employees,
            parties = parties
        )
        assertEquals(NexusStepKind.OS_CALL, directCall?.plan?.steps?.first()?.kind)

        val hindiCall = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Ramesh ko call karo",
            vault = NexusVaultState(),
            employees = employees,
            parties = parties
        )
        assertEquals(NexusStepKind.OS_CALL, hindiCall?.plan?.steps?.first()?.kind)

        val calcApp = NexusAgentEngine.tryBuildLocalNexusIntent(
            prompt = "Open calculator",
            vault = NexusVaultState(),
            employees = employees,
            parties = parties
        )
        assertEquals(NexusStepKind.OS_OPEN_APP, calcApp?.plan?.steps?.first()?.kind)
        assertEquals("calculator", calcApp?.plan?.steps?.first()?.target?.lowercase())
    }
}
