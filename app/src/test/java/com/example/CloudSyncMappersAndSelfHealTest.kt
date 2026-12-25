package com.example

import com.example.data.AccessStatus
import com.example.data.DiagnosticIssue
import com.example.data.DiagnosticPatch
import com.example.data.DiagnosticSeverity
import com.example.data.DiagnosticCategory
import com.example.data.ErpDiagnostics
import com.example.data.ErpSnapshotMappers
import com.example.data.WorkspaceMember
import com.example.data.WorkspaceMeta
import com.example.data.WorkspaceSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncMappersAndSelfHealTest {

    @Test
    fun allThirtySnapshotMappersDecodeMixedLegacyTypesAndEmptyMapsSafely() {
        val mixedMap = mapOf<String, Any?>(
            "name" to 999,
            "financialYear" to "2026-2027",
            "seeded" to "true",
            "uid" to "u-1",
            "role" to "staff",
            "active" to 1L,
            "online" to "yes",
            "permissions" to mapOf("Store" to "RWM", "_granular" to 1),
            "workspaceKeyEnabled" to "1",
            "aiAgentEnabled" to "false",
            "legacyFeatureFlags" to mapOf("useLive" to "true", "max" to 5),
            "gstPercent" to "18",
            "price" to 125L,
            "stockQty" to "42.5",
            "minStockQty" to "10",
            "creditDays" to "45",
            "tdsApplicable" to "true",
            "returnable" to 1,
            "finalStore" to "yes",
            "lineItemsText" to listOf(mapOf("itemName" to "Body", "qty" to 4)),
            "requiredMaterialsJson" to listOf(mapOf("itemName" to "SS Rod", "qty" to 2)),
            "processRouteJson" to listOf("Cutting", "Machining"),
            "holdTimeSec" to "90",
            "consequenceApplied" to "true",
            "detailsJson" to mapOf("sourceType" to "GRN", "sourceDocId" to "g1"),
            "helpfulCount" to "12",
            "unhelpfulCount" to 3,
            "enabled" to "true",
            "contractRate" to "250.75",
            "itcEligible" to "1",
            "memberUids" to listOf("u-1", 42)
        )

        val meta = ErpSnapshotMappers.workspaceMetaFromMap("ws-1", mixedMap)
        assertEquals("999", meta.name)
        assertEquals("2026-2027", meta.financialYear)
        assertTrue(meta.seeded)
        assertEquals(listOf("u-1", "42"), meta.memberUids)

        val member = ErpSnapshotMappers.workspaceMemberFromMap("m-1", mixedMap)
        assertTrue(member.active)
        assertTrue(member.online)
        assertEquals("RWM", member.permissions["Store"])
        assertEquals("1", member.permissions["_granular"])

        val aiCfg = ErpSnapshotMappers.sharedAiConfigFromMap("cfg-1", mixedMap)
        assertTrue(aiCfg.workspaceKeyEnabled)
        assertFalse(aiCfg.aiAgentEnabled)

        val party = ErpSnapshotMappers.partyFromMap("p-1", mixedMap)
        assertEquals(45, party.creditDays)
        assertTrue(party.tdsApplicable)
        assertTrue(party.active)

        val item = ErpSnapshotMappers.itemFromMap("it-1", mixedMap)
        assertEquals(18.0, item.gstPercent, 0.001)
        assertEquals(125.0, item.price, 0.001)
        assertEquals(42.5, item.stockQty, 0.001)
        assertEquals(10.0, item.minStockQty, 0.001)

        val store = ErpSnapshotMappers.storeTxnFromMap("st-1", mixedMap)
        assertTrue(store.returnable)
        assertTrue(store.finalStore)
        assertTrue(store.lineItemsText.contains("Body"))

        val prc = ErpSnapshotMappers.prcFromMap("prc-1", mixedMap)
        assertTrue(prc.requiredMaterialsJson.contains("SS Rod"))
        assertTrue(prc.processRouteJson.contains("Machining"))

        val qc = ErpSnapshotMappers.qcFromMap("qc-1", mixedMap)
        assertEquals(90, qc.holdTimeSec)
        assertTrue(qc.consequenceApplied)
        assertTrue(qc.detailsJson.contains("GRN"))

        val rate = ErpSnapshotMappers.vendorRateFromMap("vr-1", mixedMap)
        assertEquals(250.75, rate.contractRate, 0.001)

        val exp = ErpSnapshotMappers.factoryExpenseFromMap("fe-1", mixedMap)
        assertTrue(exp.itcEligible)

        val rule = ErpSnapshotMappers.aiLearningRuleFromMap("rl-1", mixedMap)
        assertEquals(12L, rule.helpfulCount)
        assertEquals(3L, rule.unhelpfulCount)
        assertTrue(rule.enabled)

        // Invoke all remaining mappers on both mixed and empty maps to confirm zero deserialization throws
        val empty = emptyMap<String, Any?>()
        listOf(mixedMap, empty).forEach { sample ->
            assertNotNull(ErpSnapshotMappers.workspaceMetaFromMap("1", sample))
            assertNotNull(ErpSnapshotMappers.workspaceMemberFromMap("2", sample))
            assertNotNull(ErpSnapshotMappers.sharedAiConfigFromMap("3", sample))
            assertNotNull(ErpSnapshotMappers.companyInfoFromMap("4", sample))
            assertNotNull(ErpSnapshotMappers.configMasterFromMap("5", sample))
            assertNotNull(ErpSnapshotMappers.employeeFromMap("6", sample))
            assertNotNull(ErpSnapshotMappers.partyFromMap("7", sample))
            assertNotNull(ErpSnapshotMappers.itemFromMap("8", sample))
            assertNotNull(ErpSnapshotMappers.storeTxnFromMap("9", sample))
            assertNotNull(ErpSnapshotMappers.prcFromMap("10", sample))
            assertNotNull(ErpSnapshotMappers.processLogFromMap("11", sample))
            assertNotNull(ErpSnapshotMappers.outsourceChallanFromMap("12", sample))
            assertNotNull(ErpSnapshotMappers.qcFromMap("13", sample))
            assertNotNull(ErpSnapshotMappers.payrollFromMap("14", sample))
            assertNotNull(ErpSnapshotMappers.gateAuditFromMap("15", sample))
            assertNotNull(ErpSnapshotMappers.toolingAssetFromMap("16", sample))
            assertNotNull(ErpSnapshotMappers.qaComplianceFromMap("17", sample))
            assertNotNull(ErpSnapshotMappers.crmServiceFromMap("18", sample))
            assertNotNull(ErpSnapshotMappers.bankingComplianceFromMap("19", sample))
            assertNotNull(ErpSnapshotMappers.shiftAttendanceFromMap("20", sample))
            assertNotNull(ErpSnapshotMappers.machineDowntimeFromMap("21", sample))
            assertNotNull(ErpSnapshotMappers.auditLogFromMap("22", sample))
            assertNotNull(ErpSnapshotMappers.teamMessageFromMap("23", sample))
            assertNotNull(ErpSnapshotMappers.financeVoucherFromMap("24", sample))
            assertNotNull(ErpSnapshotMappers.valveSerialFromMap("25", sample))
            assertNotNull(ErpSnapshotMappers.bomDefinitionFromMap("26", sample))
            assertNotNull(ErpSnapshotMappers.capaFromMap("27", sample))
            assertNotNull(ErpSnapshotMappers.vendorRateFromMap("28", sample))
            assertNotNull(ErpSnapshotMappers.factoryExpenseFromMap("29", sample))
            assertNotNull(ErpSnapshotMappers.aiLearningRuleFromMap("30", sample))
        }
    }

    @Test
    fun selfHealEnforcesModifyPermissionsMappingsAndAdminOnlyProcessLogs() {
        assertEquals("purchase", ErpDiagnostics.collectionToModuleKey("vendor_rates"))
        assertEquals("finance_payroll", ErpDiagnostics.collectionToModuleKey("payroll_records"))

        val writeOnlyStore = WorkspaceSession(
            status = AccessStatus.AUTHORIZED,
            workspace = WorkspaceMeta(id = "gvpl_erp", name = "GVPL"),
            member = WorkspaceMember(
                id = "m-w",
                uid = "u-w",
                role = "staff",
                active = true,
                permissions = mapOf("_granular" to "1", "Store" to "RW", "Production" to "RWMD")
            ),
            isAdmin = false
        )
        val modifyStore = WorkspaceSession(
            status = AccessStatus.AUTHORIZED,
            workspace = WorkspaceMeta(id = "gvpl_erp", name = "GVPL"),
            member = WorkspaceMember(
                id = "m-m",
                uid = "u-m",
                role = "staff",
                active = true,
                permissions = mapOf("_granular" to "1", "Store" to "RWM", "Production" to "RWMD")
            ),
            isAdmin = false
        )
        val admin = WorkspaceSession(
            status = AccessStatus.AUTHORIZED,
            workspace = WorkspaceMeta(id = "gvpl_erp", name = "GVPL"),
            member = WorkspaceMember(id = "m-a", uid = "u-a", role = "admin", active = true),
            isAdmin = true
        )

        val storeIssue = DiagnosticIssue(
            id = "st-issue",
            severity = DiagnosticSeverity.WARNING,
            category = DiagnosticCategory.LEGACY_SCHEMA,
            title = "Normalize store txn",
            description = "",
            beforeSummary = "",
            afterSummary = "",
            autoFixable = true,
            patches = listOf(DiagnosticPatch("store_transactions", "st-1", "GRN-1", mapOf("qty" to 5.0), emptyMap())),
            safeAutoApply = true
        )
        val processLogIssue = DiagnosticIssue(
            id = "pl-issue",
            severity = DiagnosticSeverity.INFO,
            category = DiagnosticCategory.LEGACY_SCHEMA,
            title = "Normalize process log",
            description = "",
            beforeSummary = "",
            afterSummary = "",
            autoFixable = true,
            patches = listOf(DiagnosticPatch("process_logs", "pl-1", "PRC-1", mapOf("pendingQty" to 0.0), emptyMap())),
            safeAutoApply = true
        )

        assertFalse(ErpDiagnostics.canApplyIssue(storeIssue, writeOnlyStore))
        assertTrue(ErpDiagnostics.canApplyIssue(storeIssue, modifyStore))
        assertFalse(ErpDiagnostics.canApplyIssue(processLogIssue, modifyStore))
        assertTrue(ErpDiagnostics.canApplyIssue(processLogIssue, admin))
    }
}
