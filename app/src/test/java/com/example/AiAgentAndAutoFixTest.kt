package com.example

import com.example.data.AccessStatus
import com.example.data.AiActionExecutor
import com.example.data.DiagnosticCategory
import com.example.data.DiagnosticIssue
import com.example.data.DiagnosticPatch
import com.example.data.DiagnosticSeverity
import com.example.data.DispatchRecord
import com.example.data.ErpDiagnostics
import com.example.data.ItemRecord
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.QcRecord
import com.example.data.QueuedLegacySchemaPatch
import com.example.data.SalesDocRecord
import com.example.data.SelfHealActivityEntry
import com.example.data.SelfHealStatus
import com.example.data.SelfHealTrigger
import com.example.data.StoreTxnRecord
import com.example.data.WorkspaceIntegritySnapshot
import com.example.data.WorkspaceMember
import com.example.data.WorkspaceSession
import com.example.data.toCreateMap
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
class AiAgentAndAutoFixTest {

    private fun storeOnlySession(): WorkspaceSession = WorkspaceSession(
        status = AccessStatus.AUTHORIZED,
        member = WorkspaceMember(
            uid = "u_store",
            active = true,
            role = "staff",
            permissions = mapOf(
                "_mode" to "CUSTOM",
                "_granular" to "1",
                "Store" to "RW",
                "gen:store:grn" to "RW"
            )
        ),
        isAdmin = false
    )

    private fun adminSession(): WorkspaceSession = WorkspaceSession(
        status = AccessStatus.AUTHORIZED,
        member = WorkspaceMember(uid = "u_admin", active = true, role = "admin"),
        isAdmin = true
    )

    private fun readOnlySession(): WorkspaceSession = WorkspaceSession(
        status = AccessStatus.AUTHORIZED,
        member = WorkspaceMember(
            uid = "u_ro",
            active = true,
            role = "viewer",
            permissions = mapOf("_mode" to "READ_ONLY")
        ),
        isAdmin = false
    )

    @Test
    fun aiActionRbacEnforcesPerModuleWriteAndAdminBypass() {
        assertEquals("purchase", AiActionExecutor.requiredModuleForAction("CREATE_PO_DRAFT"))
        assertEquals("store", AiActionExecutor.requiredModuleForAction("LOG_STORE_GRN"))
        assertEquals("Quality & NDT", AiActionExecutor.moduleDisplayName("quality"))

        val storeSession = storeOnlySession()
        assertTrue(AiActionExecutor.canExecuteAction("LOG_STORE_GRN", storeSession).first)
        val blocked = AiActionExecutor.canExecuteAction("CREATE_PO_DRAFT", storeSession)
        assertFalse(blocked.first)
        assertTrue(blocked.second.contains("Purchase", ignoreCase = true))

        assertTrue(AiActionExecutor.canExecuteAction("NAVIGATE", readOnlySession()).first)
        assertFalse(AiActionExecutor.canExecuteAction("LOG_STORE_GRN", readOnlySession()).first)
        assertTrue(AiActionExecutor.canExecuteAction("CREATE_PO_DRAFT", adminSession()).first)
    }

    @Test
    fun aiActionPayloadValidationGuardsBlankDirectChatAndBadNumbers() {
        assertNotNull(
            AiActionExecutor.validatePayload(
                "SEND_TEAM_CHAT_MESSAGE",
                mapOf("channel" to "DIRECT", "messageText" to "Hi")
            )
        )
        assertNotNull(
            AiActionExecutor.validatePayload(
                "SEND_TEAM_CHAT_MESSAGE",
                mapOf("channel" to "GENERAL", "messageText" to "   ")
            )
        )
        assertNull(
            AiActionExecutor.validatePayload(
                "SEND_TEAM_CHAT_MESSAGE",
                mapOf("channel" to "PRODUCTION", "messageText" to "Batch ready")
            )
        )
        assertNotNull(
            AiActionExecutor.validatePayload(
                "CREATE_PO_DRAFT",
                mapOf("itemName" to "SS Rod", "qty" to "0")
            )
        )
        assertNull(
            AiActionExecutor.validatePayload(
                "CREATE_PO_DRAFT",
                mapOf("itemName" to "SS Rod", "qty" to "25")
            )
        )
        assertNotNull(
            AiActionExecutor.validatePayload(
                "UPDATE_ITEM_MIN_STOCK",
                mapOf("itemName" to "Valve Body", "minStockQty" to "-1")
            )
        )
        // CREATE_FINANCE_VOUCHER_DRAFT rejects missing, zero, or negative amounts
        assertNotNull(
            AiActionExecutor.validatePayload(
                "CREATE_FINANCE_VOUCHER_DRAFT",
                mapOf("partyName" to "Alpha")
            )
        )
        assertNotNull(
            AiActionExecutor.validatePayload(
                "CREATE_FINANCE_VOUCHER_DRAFT",
                mapOf("partyName" to "Alpha", "amount" to "0")
            )
        )
        assertNotNull(
            AiActionExecutor.validatePayload(
                "CREATE_FINANCE_VOUCHER_DRAFT",
                mapOf("partyName" to "Alpha", "amount" to "-250")
            )
        )
        assertNull(
            AiActionExecutor.validatePayload(
                "CREATE_FINANCE_VOUCHER_DRAFT",
                mapOf("partyName" to "Alpha", "amount" to "1500", "voucherType" to "RECEIPT")
            )
        )
        assertEquals("RCPT", com.example.data.AccountsGstValidation.voucherPrefix("RECEIPT"))
        assertEquals("PAY", com.example.data.AccountsGstValidation.voucherPrefix("PAYMENT"))
    }

    @Test
    fun sanitizePatchFieldsAndCanApplyIssueProtectMetadataAndEnforceModules() {
        assertEquals("purchase", ErpDiagnostics.collectionToModuleKey("purchase_orders"))
        assertEquals("store", ErpDiagnostics.collectionToModuleKey("store_transactions"))
        assertNull(ErpDiagnostics.collectionToModuleKey("unknown_collection"))

        val sanitized = ErpDiagnostics.sanitizePatchFields(
            mapOf("id" to "bad", "createdAt" to "bad", "createdBy" to "bad", "stockQty" to 12.0)
        )
        assertEquals(mapOf("stockQty" to 12.0), sanitized)

        val multiModuleIssue = DiagnosticIssue(
            id = "i1",
            severity = DiagnosticSeverity.CRITICAL,
            category = DiagnosticCategory.PURCHASE_SYNC,
            title = "Cross module fix",
            description = "",
            beforeSummary = "",
            afterSummary = "",
            autoFixable = true,
            patches = listOf(
                DiagnosticPatch("purchase_orders", "p1", "PO-1", mapOf("pendingQty" to 0.0), mapOf("pendingQty" to 5.0)),
                DiagnosticPatch("store_transactions", "s1", "GRN-1", mapOf("qty" to 5.0), mapOf("qty" to 4.0))
            )
        )
        assertFalse(ErpDiagnostics.canApplyIssue(multiModuleIssue, storeOnlySession()))
        assertTrue(ErpDiagnostics.canApplyIssue(multiModuleIssue, adminSession()))
    }

    @Test
    fun normalizeFeasibleStrictParityMatchesDesktop() {
        assertEquals("NO", ErpDiagnostics.normalizeFeasibleStrict("false"))
        assertEquals("NO", ErpDiagnostics.normalizeFeasibleStrict("0"))
        assertEquals("NO", ErpDiagnostics.normalizeFeasibleStrict("no"))
        assertEquals("NO", ErpDiagnostics.normalizeFeasibleStrict("N"))
        assertEquals("NO", ErpDiagnostics.normalizeFeasibleStrict("not_feasible"))
        assertEquals("YES", ErpDiagnostics.normalizeFeasibleStrict("YES"))
        assertEquals("YES", ErpDiagnostics.normalizeFeasibleStrict("true"))
        assertEquals("YES", ErpDiagnostics.normalizeFeasibleStrict(""))
    }

    @Test
    fun multiItemPoPartialGrnDeletionResetsDeletedLineReceiveQtyToZero() {
        val po = PurchaseDocRecord(
            id = "po1",
            docType = "PO",
            docNo = "PO-26-001",
            itemName = "Body",
            orderQty = 20.0,
            receiveQty = 15.0,
            pendingQty = 5.0,
            status = "PENDING",
            lineItemsText = """[{"id":"1","itemName":"Body","qty":10,"receiveQty":10},{"id":"2","itemName":"Flange","qty":10,"receiveQty":5}]"""
        )
        val grn = StoreTxnRecord(
            id = "g1",
            txnType = "GRN",
            docNo = "GRN-26-001",
            poNo = "PO-26-001",
            itemName = "Body",
            qty = 10.0,
            lineItemsText = """[{"itemName":"Body","qty":10}]"""
        )
        val issues = ErpDiagnostics.scanErpHealth(
            WorkspaceIntegritySnapshot(purchaseDocs = listOf(po), storeTxns = listOf(grn))
        )
        val sync = issues.firstOrNull { it.id == "po-grn-sync-po1" }
        assertNotNull(sync)
        assertEquals(10.0, sync!!.patches[0].fields["receiveQty"])
        assertEquals(10.0, sync.patches[0].fields["pendingQty"])
        val patchedJson = sync.patches[0].fields["lineItemsText"] as String
        assertTrue(patchedJson.contains("\"itemName\":\"Flange\""))
        assertTrue(patchedJson.contains("\"receiveQty\":0"))
    }

    @Test
    fun duplicateDocsAndNegativeStockAndOverReturnAndOrphanLinksDetected() {
        val snapshot = WorkspaceIntegritySnapshot(
            items = listOf(
                ItemRecord(id = "it1", itemCode = "RM-1", itemName = "SS Rod", stockQty = -4.0, minStockQty = -2.0)
            ),
            purchaseDocs = listOf(
                PurchaseDocRecord(id = "p1", docType = "PO", docNo = "PO-10", orderQty = 10.0, receiveQty = 0.0, pendingQty = 10.0, status = "PENDING"),
                PurchaseDocRecord(id = "p2", docType = "PO", docNo = "po-10", orderQty = 5.0, receiveQty = 0.0, pendingQty = 5.0, status = "PENDING")
            ),
            salesDocs = listOf(
                SalesDocRecord(id = "so1", docType = "SO", docNo = "SO-22"),
                SalesDocRecord(id = "so2", docType = "SO", docNo = "SO-22")
            ),
            prcOrders = listOf(
                PrcRecord(id = "pr1", prcNo = "PRC-99", qty = 5.0),
                PrcRecord(id = "pr2", prcNo = "prc-99", qty = 3.0)
            ),
            outsourceChallans = listOf(
                OutsourceChallanRecord(
                    id = "oc1",
                    challanNo = "JW-01",
                    challanQty = 10.0,
                    okQty = 7.0,
                    rejQty = 3.0,
                    wpReturnQty = 2.0,
                    pendingQty = 0.0,
                    status = "COMPLETED"
                )
            ),
            qcRecords = listOf(
                QcRecord(id = "q1", reportNo = "QC-1", prcNo = "PRC-MISSING")
            ),
            dispatchRecords = listOf(
                DispatchRecord(id = "d1", dispatchNo = "DSP-7", prcNo = "PRC-GONE"),
                DispatchRecord(id = "d2", dispatchNo = "DSP-7", prcNo = "PRC-99")
            )
        )
        val issues = ErpDiagnostics.scanErpHealth(snapshot)

        val neg = issues.firstOrNull { it.id == "item-neg-it1" }
        assertNotNull(neg)
        assertTrue(neg!!.autoFixable)
        assertEquals(0.0, neg.patches[0].fields["stockQty"])
        assertEquals(0.0, neg.patches[0].fields["minStockQty"])

        val overReturn = issues.firstOrNull { it.id == "oc-overreturn-oc1" }
        assertNotNull(overReturn)
        assertEquals(DiagnosticSeverity.CRITICAL, overReturn!!.severity)
        assertFalse(overReturn.autoFixable)

        assertNotNull(issues.firstOrNull { it.id == "dup-po-PO::po-10" })
        assertNotNull(issues.firstOrNull { it.id == "dup-sales-SO::so-22" })
        assertNotNull(issues.firstOrNull { it.id == "dup-prc-prc-99" })
        assertNotNull(issues.firstOrNull { it.id == "dup-dsp-dsp-7" })
        assertNotNull(issues.firstOrNull { it.id == "orphan-qc-prc-q1" })
        assertNotNull(issues.firstOrNull { it.id == "orphan-dsp-prc-d1" })
    }

    @Test
    fun selfHealSelectsSafeIssuesRespectsCooldownAndSupportsRunAiSelfHealAction() {
        assertEquals("sales", ErpDiagnostics.collectionToModuleKey("crm_and_service_records"))
        assertEquals("quality", ErpDiagnostics.collectionToModuleKey("ibr_mtcs"))
        assertFalse(AiActionExecutor.isWriteAction("RUN_AI_SELF_HEAL"))

        val legacyPatch = QueuedLegacySchemaPatch(
            key = "purchase_orders::po9",
            collectionName = "purchase_orders",
            docId = "po9",
            docRef = "PO-26-999",
            fields = mapOf("feasible" to "YES"),
            previousFields = mapOf("feasible" to "yes"),
            needsUpdatedAt = true,
            reason = "missing updatedAt, normalized feasible=YES"
        )
        val builtLegacy = ErpDiagnostics.buildLegacyDiagnosticIssues(listOf(legacyPatch))
        assertEquals(1, builtLegacy.size)
        assertEquals(DiagnosticCategory.LEGACY_SCHEMA, builtLegacy.first().category)
        assertTrue(builtLegacy.first().safeAutoApply)

        val overlapPoIssue = DiagnosticIssue(
            id = "po-overlap",
            severity = DiagnosticSeverity.WARNING,
            category = DiagnosticCategory.PURCHASE_SYNC,
            title = "Overlap PO",
            description = "",
            beforeSummary = "",
            afterSummary = "",
            autoFixable = true,
            patches = listOf(DiagnosticPatch("purchase_orders", "po9", "PO-26-999", mapOf("pendingQty" to 0.0), emptyMap())),
            safeAutoApply = true
        )
        val storeSafeIssue = DiagnosticIssue(
            id = "store-safe",
            severity = DiagnosticSeverity.WARNING,
            category = DiagnosticCategory.STOCK_LEDGER,
            title = "Safe store patch",
            description = "",
            beforeSummary = "",
            afterSummary = "",
            autoFixable = true,
            patches = listOf(DiagnosticPatch("store_transactions", "s9", "GRN-9", mapOf("qty" to 5.0), emptyMap())),
            safeAutoApply = true
        )
        val unsafeIssue = DiagnosticIssue(
            id = "unsafe-manual",
            severity = DiagnosticSeverity.CRITICAL,
            category = DiagnosticCategory.BROKEN_LINK,
            title = "Manual review only",
            description = "",
            beforeSummary = "",
            afterSummary = "",
            autoFixable = true,
            patches = listOf(DiagnosticPatch("store_transactions", "s10", "GRN-10", mapOf("qty" to 1.0), emptyMap())),
            safeAutoApply = false
        )

        val selectedAdmin = ErpDiagnostics.selectSafeAutoHealIssues(
            builtLegacy + overlapPoIssue + storeSafeIssue + unsafeIssue,
            adminSession()
        )
        assertEquals(listOf("legacy-purchase_orders-po9", "store-safe"), selectedAdmin.map { it.id })

        val selectedStoreWriteOnly = ErpDiagnostics.selectSafeAutoHealIssues(
            builtLegacy + storeSafeIssue + unsafeIssue,
            storeOnlySession()
        )
        assertEquals(emptyList<String>(), selectedStoreWriteOnly.map { it.id })

        val storeBase = storeOnlySession()
        val storeModify = storeBase.copy(
            member = storeBase.member?.copy(permissions = mapOf("_granular" to "1", "Store" to "RWM"))
        )
        val selectedStoreModify = ErpDiagnostics.selectSafeAutoHealIssues(
            builtLegacy + storeSafeIssue + unsafeIssue,
            storeModify
        )
        assertEquals(listOf("store-safe"), selectedStoreModify.map { it.id })

        assertFalse(
            ErpDiagnostics.canRunAutonomousHealSweep(
                nowMs = 200_000L,
                lastSweepAtMs = 150_000L,
                cooldownMs = 120_000L,
                inFlight = false,
                isDeviceOffline = false,
                canWrite = true,
                safeIssueCount = 1,
                erroredCollectionsCount = 0
            )
        )
        assertTrue(
            ErpDiagnostics.canRunAutonomousHealSweep(
                nowMs = 300_000L,
                lastSweepAtMs = 150_000L,
                cooldownMs = 120_000L,
                inFlight = false,
                isDeviceOffline = false,
                canWrite = false,
                safeIssueCount = 0,
                erroredCollectionsCount = 2
            )
        )

        var history = emptyList<SelfHealActivityEntry>()
        for (i in 0 until 35) {
            history = ErpDiagnostics.appendSelfHealLog(
                history,
                SelfHealActivityEntry(
                    id = "h-$i",
                    timestamp = "t-$i",
                    trigger = SelfHealTrigger.AUTO_SWEEP,
                    status = SelfHealStatus.APPLIED,
                    fixedIssues = 1,
                    repairedLegacyDocs = 0,
                    retriedCollections = 0,
                    summary = "Heal $i",
                    canUndo = true
                ),
                maxItems = 30
            )
        }
        assertEquals(30, history.size)
        assertEquals("Heal 34", history.first().summary)
    }

    @Test
    fun prcValveCategoryNormalizesToRuleEnumAndMaintenanceIndentAndAiHubExist() {
        assertEquals("FORGED", AiActionExecutor.normalizePrcValveCategory("Gate Valve", "", "2in Class 800 Gate"))
        assertEquals("FORGED", AiActionExecutor.normalizePrcValveCategory("", "Forged Steel", "25mm Globe"))
        assertEquals("CAST", AiActionExecutor.normalizePrcValveCategory("Cast Carbon Steel", "", "4in Ball Valve"))
        assertEquals("CAST", AiActionExecutor.normalizePrcValveCategory("", "CAST", "80mm Check Valve"))
        assertEquals("CAST", AiActionExecutor.normalizePrcValveCategory("", "", "150# Cast Steel Globe"))

        // Verify ErpDestination includes full-screen AI_ASSISTANT hub parity
        assertTrue(com.example.data.ErpDestination.entries.any { it == com.example.data.ErpDestination.AI_ASSISTANT })

        // Verify Maintenance Dept INDENT record preserves expected rule fields in toCreateMap
        val maintIndent = PurchaseDocRecord(
            docType = "INDENT",
            docNo = "IND/MNT/26-27/001",
            docDate = "25-12-2026",
            partyName = "Maintenance Dept",
            refNo = "BD/26-27/001",
            itemName = "SKF 6205 Bearing",
            uom = "NOS",
            orderQty = 2.0,
            pendingQty = 2.0,
            status = "PENDING"
        )
        val createMap = maintIndent.toCreateMap("maint_uid_001", listOf("maint_uid_001"))
        assertEquals("INDENT", createMap["docType"])
        assertEquals("Maintenance Dept", createMap["partyName"])
        assertEquals("BD/26-27/001", createMap["refNo"])
    }
}

