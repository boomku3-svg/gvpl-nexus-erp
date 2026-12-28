package com.example.data

import kotlin.math.max

data class ReverseSecondaryPatch(
    val collectionName: String,
    val docId: String,
    val docRef: String,
    val fields: Map<String, Any>
)

data class ReverseWorkflowSnapshot(
    val salesDocs: List<SalesDocRecord> = emptyList(),
    val purchaseDocs: List<PurchaseDocRecord> = emptyList(),
    val storeTxns: List<StoreTxnRecord> = emptyList(),
    val prcOrders: List<PrcRecord> = emptyList(),
    val processLogs: List<ProcessLogRecord> = emptyList(),
    val outsourceChallans: List<OutsourceChallanRecord> = emptyList(),
    val qcRecords: List<QcRecord> = emptyList(),
    val dispatchRecords: List<DispatchRecord> = emptyList(),
    val financeVouchers: List<FinanceVoucherRecord> = emptyList(),
    val gateAndAuditRecords: List<GateAndAuditRecord> = emptyList(),
    val items: List<ItemRecord> = emptyList(),
    val bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    val machineDowntime: List<MachineDowntimeRecord> = emptyList()
)

data class ReverseWorkflowPlan(
    val allowed: Boolean,
    val blockReason: String = "",
    val targetLabel: String,
    val docRef: String,
    val fromStage: String,
    val toStage: String,
    val links: List<LinkedRecordRef> = emptyList(),
    val primaryPatch: Map<String, Any> = emptyMap(),
    val secondaryPatches: List<ReverseSecondaryPatch> = emptyList(),
    val recomputePoNos: List<String> = emptyList(),
    val affectedItemNames: List<String> = emptyList(),
    val recalculateCounters: Boolean = false,
    val auditSummary: String = ""
)

/**
 * Pure Kotlin engine for safe Stage Rollback ("Reverse") vs Permanent Delete.
 * Never deletes documents; validates downstream links and returns strictly rules-valid status patches.
 */
object ReverseWorkflowEngine {

    private fun norm(v: String?): String = v.orEmpty().trim().lowercase()

    private fun eq(a: String?, b: String?): Boolean {
        val na = norm(a)
        val nb = norm(b)
        return na.isNotEmpty() && nb.isNotEmpty() && na == nb
    }

    private fun appendReverseRemark(existing: String, note: String): String {
        val base = existing.trim()
        if (base.isEmpty()) return note
        val combined = "$base | $note"
        return if (combined.length > 480) "${combined.take(477)}..." else combined
    }

    fun planReverseTransition(
        collectionName: String,
        recordId: String,
        snapshot: ReverseWorkflowSnapshot,
        isAdmin: Boolean = false,
        reason: String = ""
    ): ReverseWorkflowPlan {
        val reasonTag = reason.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
        val links = mutableListOf<LinkedRecordRef>()
        val secondaryPatches = mutableListOf<ReverseSecondaryPatch>()
        val recomputePoNos = mutableListOf<String>()
        val affectedItems = linkedSetOf<String>()

        fun pushLink(ref: LinkedRecordRef) {
            if (links.none { it.collectionName == ref.collectionName && it.recordId == ref.recordId }) {
                links.add(ref)
            }
        }

        fun deny(targetLabel: String, docRef: String, fromStage: String, msg: String) = ReverseWorkflowPlan(
            allowed = false,
            blockReason = msg,
            targetLabel = targetLabel,
            docRef = docRef,
            fromStage = fromStage,
            toStage = fromStage,
            links = links.toList()
        )

        when (collectionName) {
            "sales_docs" -> {
                val sd = snapshot.salesDocs.firstOrNull { it.id == recordId }
                    ?: return deny("Sales Document", recordId, "", "Sales record not found.")
                val targetLabel = "${sd.docType}: ${sd.docNo}"
                val cur = sd.status.ifBlank { "PENDING" }.uppercase()
                if (cur == "PENDING") {
                    return deny(targetLabel, sd.docNo, cur, "${sd.docNo} is already at initial PENDING stage.")
                }

                snapshot.salesDocs.forEach { other ->
                    if (other.id == sd.id) return@forEach
                    val ost = other.status.uppercase()
                    if (ost == "CANCELLED" || ost == "REGRETTED") return@forEach
                    if (other.sourceDocId == sd.id || eq(other.sourceDocNo, sd.docNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Sales ${other.docType}",
                                collectionName = "sales_docs",
                                recordId = other.id,
                                docRef = other.docNo,
                                summary = "Downstream ${other.docType} ${other.docNo} (${other.status}) created from ${sd.docNo}",
                                targetDestination = ErpDestination.SALES
                            )
                        )
                    }
                }
                snapshot.prcOrders.forEach { p ->
                    if (eq(p.soNo, sd.docNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Production (PRC)",
                                collectionName = "prcs",
                                recordId = p.id,
                                docRef = p.prcNo,
                                summary = "PRC ${p.prcNo} (${p.status}) linked to ${sd.docNo}",
                                targetDestination = ErpDestination.PRODUCTION,
                                targetSubSection = "SOP_DESK"
                            )
                        )
                    }
                }
                snapshot.storeTxns.forEach { st ->
                    if (eq(st.soNo, sd.docNo) && !st.status.equals("PENDING", ignoreCase = true)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Store",
                                collectionName = "store_transactions",
                                recordId = st.id,
                                docRef = st.docNo,
                                summary = "Store ${st.txnType} ${st.docNo} allocated to ${sd.docNo}",
                                targetDestination = ErpDestination.STORE
                            )
                        )
                    }
                }
                snapshot.dispatchRecords.forEach { d ->
                    if (eq(d.soNo, sd.docNo) && !d.status.equals("CANCELLED", ignoreCase = true)) {
                        pushLink(
                            LinkedRecordRef(
                                module = if (d.recordType == "PACKING") "Packing" else "Delivery Challan",
                                collectionName = "dispatches",
                                recordId = d.id,
                                docRef = d.dispatchNo,
                                summary = "${d.recordType} ${d.dispatchNo} (${d.status}) linked to ${sd.docNo}",
                                targetDestination = ErpDestination.PACKING_DISPATCH
                            )
                        )
                    }
                }
                snapshot.financeVouchers.forEach { v ->
                    if (!v.status.equals("CANCELLED", ignoreCase = true) && (eq(v.soOrPoNo, sd.docNo) || eq(v.refDocNo, sd.docNo))) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Accounts & Billing",
                                collectionName = "finance_vouchers",
                                recordId = v.id,
                                docRef = v.voucherNo,
                                summary = "${v.voucherType} ${v.voucherNo} references ${sd.docNo}",
                                targetDestination = ErpDestination.ACCOUNTS_BILLING
                            )
                        )
                    }
                }
                if (links.isNotEmpty()) {
                    return deny(targetLabel, sd.docNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                }

                val nextStatus = if (sd.docType == "SALES_ORDER" && cur == "COMPLETED") "APPROVED" else "PENDING"
                GvplSalesCatalog.parseSalesLines(sd.itemsJson).forEach { ln ->
                    if (ln.itemName.isNotBlank()) affectedItems += ln.itemName.trim()
                }
                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = sd.docNo,
                    fromStage = cur,
                    toStage = nextStatus,
                    primaryPatch = mapOf(
                        "status" to nextStatus,
                        "remark" to appendReverseRemark(sd.remark, "[REVERSED $cur -> $nextStatus$reasonTag]")
                    ),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed ${sd.docType} ${sd.docNo} stage from $cur to $nextStatus$reasonTag"
                )
            }

            "purchase_orders" -> {
                val po = snapshot.purchaseDocs.firstOrNull { it.id == recordId }
                    ?: return deny("Purchase Document", recordId, "", "Purchase record not found.")
                val targetLabel = "${po.docType}: ${po.docNo}"
                val cur = po.status.ifBlank { "PENDING" }.uppercase()
                if (cur == "PENDING") {
                    return deny(targetLabel, po.docNo, cur, "${po.docNo} is already at initial PENDING stage.")
                }

                snapshot.purchaseDocs.forEach { other ->
                    if (other.id == po.id) return@forEach
                    val ost = other.status.uppercase()
                    if (ost == "REJECTED" || ost == "CLOSED") return@forEach
                    if (eq(other.indentRefNo, po.docNo) || eq(other.refNo, po.docNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Purchase ${other.docType}",
                                collectionName = "purchase_orders",
                                recordId = other.id,
                                docRef = other.docNo,
                                summary = "${other.docType} ${other.docNo} (${other.status}) created from ${po.docNo}",
                                targetDestination = ErpDestination.PURCHASE
                            )
                        )
                    }
                }
                snapshot.storeTxns.forEach { st ->
                    if (st.txnType == "GRN" && eq(st.poNo, po.docNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Store GRN",
                                collectionName = "store_transactions",
                                recordId = st.id,
                                docRef = st.docNo,
                                summary = "GRN ${st.docNo} (${st.status}) received against ${po.docNo}",
                                targetDestination = ErpDestination.STORE,
                                targetSubSection = "GRN"
                            )
                        )
                    }
                }
                snapshot.financeVouchers.forEach { v ->
                    if (!v.status.equals("CANCELLED", ignoreCase = true) && (eq(v.soOrPoNo, po.docNo) || eq(v.refDocNo, po.docNo))) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Accounts & Billing",
                                collectionName = "finance_vouchers",
                                recordId = v.id,
                                docRef = v.voucherNo,
                                summary = "${v.voucherType} ${v.voucherNo} billed against ${po.docNo}",
                                targetDestination = ErpDestination.ACCOUNTS_BILLING
                            )
                        )
                    }
                }
                if (links.isNotEmpty()) {
                    return deny(targetLabel, po.docNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                }

                val nextStatus = if (po.docType == "PO" && cur in listOf("COMPLETED", "SHORT_CLOSE", "CLOSED")) {
                    "APPROVED"
                } else {
                    "PENDING"
                }
                GvplPurchaseCatalog.parsePurchaseLineItems(po).forEach { ln ->
                    if (ln.itemName.isNotBlank()) affectedItems += ln.itemName.trim()
                }
                if (po.itemName.isNotBlank()) affectedItems += po.itemName.trim()

                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = po.docNo,
                    fromStage = cur,
                    toStage = nextStatus,
                    primaryPatch = mapOf(
                        "status" to nextStatus,
                        "remark" to appendReverseRemark(po.remark, "[REVERSED $cur -> $nextStatus$reasonTag]")
                    ),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed ${po.docType} ${po.docNo} stage from $cur to $nextStatus$reasonTag"
                )
            }

            "store_transactions" -> {
                val st = snapshot.storeTxns.firstOrNull { it.id == recordId }
                    ?: return deny("Store Transaction", recordId, "", "Store transaction not found.")
                val targetLabel = "${st.txnType}: ${st.docNo}"
                val cur = st.status.ifBlank { "PENDING" }.uppercase()
                if (st.txnType in listOf("STORE_LOCATION", "OPENING_STOCK", "STOCK_ADJUSTMENT")) {
                    return deny(targetLabel, st.docNo, cur, "Stage rollback is not supported for ${st.txnType}. Use Edit or Delete.")
                }
                if (cur == "PENDING") {
                    return deny(targetLabel, st.docNo, cur, "${st.docNo} is already at initial PENDING stage.")
                }

                StoreCatalog.parseStoreLineItems(st).forEach { ln ->
                    if (ln.itemName.isNotBlank()) affectedItems += ln.itemName.trim()
                }
                if (st.itemName.isNotBlank()) affectedItems += st.itemName.trim()

                val docKey = norm(st.docNo)
                val iirKey = "iir/${docKey.removePrefix("gi/")}"

                when (st.txnType) {
                    "GRN" -> {
                        snapshot.storeTxns.forEach { other ->
                            if (other.id != st.id && other.txnType == "INSPECTION" &&
                                (eq(other.challanInvNo, st.docNo) || norm(other.docNo) == iirKey) &&
                                !other.status.equals("PENDING", ignoreCase = true)
                            ) {
                                pushLink(
                                    LinkedRecordRef(
                                        module = "Store Inspection",
                                        collectionName = "store_transactions",
                                        recordId = other.id,
                                        docRef = other.docNo,
                                        summary = "Inspection ${other.docNo} (${other.status}) linked to ${st.docNo}",
                                        targetDestination = ErpDestination.STORE,
                                        targetSubSection = "INSPECTION"
                                    )
                                )
                            }
                        }
                        snapshot.qcRecords.forEach { q ->
                            if (GvplQualityCatalog.effectiveModule(q) != "INWARD_QC") return@forEach
                            val grnId = GvplQualityCatalog.parseDetails(q.detailsJson).grnId
                            if ((eq(q.refDocNo, st.docNo) || grnId == st.id) && !q.result.equals("PENDING", ignoreCase = true)) {
                                pushLink(
                                    LinkedRecordRef(
                                        module = "Inward QC",
                                        collectionName = "qc_records",
                                        recordId = q.id,
                                        docRef = q.reportNo,
                                        summary = "Inward QC ${q.reportNo} (${q.result}) evaluated ${st.docNo}",
                                        targetDestination = ErpDestination.QUALITY_NDT,
                                        targetSubSection = "INWARD_QC"
                                    )
                                )
                            }
                        }
                        snapshot.financeVouchers.forEach { v ->
                            if (!v.status.equals("CANCELLED", ignoreCase = true) && eq(v.refDocNo, st.docNo)) {
                                pushLink(
                                    LinkedRecordRef(
                                        module = "Accounts & Billing",
                                        collectionName = "finance_vouchers",
                                        recordId = v.id,
                                        docRef = v.voucherNo,
                                        summary = "${v.voucherType} ${v.voucherNo} references ${st.docNo}",
                                        targetDestination = ErpDestination.ACCOUNTS_BILLING
                                    )
                                )
                            }
                        }
                        snapshot.gateAndAuditRecords.forEach { g ->
                            if (g.recordType == "SCRAP_REGISTER" && eq(g.refDocNo, st.docNo)) {
                                pushLink(
                                    LinkedRecordRef(
                                        module = "Scrap Register",
                                        collectionName = "gate_and_audit_records",
                                        recordId = g.id,
                                        docRef = g.docNo,
                                        summary = "Scrap ${g.docNo} originated from ${st.docNo}",
                                        targetDestination = ErpDestination.STORE
                                    )
                                )
                            }
                        }
                        if (links.isNotEmpty()) {
                            return deny(targetLabel, st.docNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                        }
                        if (st.poNo.isNotBlank()) recomputePoNos += st.poNo.trim()
                    }

                    "INSPECTION" -> {
                        snapshot.gateAndAuditRecords.forEach { g ->
                            if (g.recordType == "SCRAP_REGISTER" && (eq(g.refDocNo, st.docNo) || eq(g.refDocNo, st.challanInvNo))) {
                                pushLink(
                                    LinkedRecordRef(
                                        module = "Scrap Register",
                                        collectionName = "gate_and_audit_records",
                                        recordId = g.id,
                                        docRef = g.docNo,
                                        summary = "Scrap ${g.docNo} generated from inspection ${st.docNo}",
                                        targetDestination = ErpDestination.STORE
                                    )
                                )
                            }
                        }
                        snapshot.qcRecords.forEach { q ->
                            if (GvplQualityCatalog.effectiveModule(q) == "INWARD_QC" &&
                                st.challanInvNo.isNotBlank() &&
                                eq(q.refDocNo, st.challanInvNo) &&
                                !q.result.equals("PENDING", ignoreCase = true)
                            ) {
                                pushLink(
                                    LinkedRecordRef(
                                        module = "Inward QC",
                                        collectionName = "qc_records",
                                        recordId = q.id,
                                        docRef = q.reportNo,
                                        summary = "Inward QC ${q.reportNo} (${q.result}) linked to GRN ${st.challanInvNo}",
                                        targetDestination = ErpDestination.QUALITY_NDT,
                                        targetSubSection = "INWARD_QC"
                                    )
                                )
                            }
                        }
                        if (links.isNotEmpty()) {
                            return deny(targetLabel, st.docNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                        }
                        if (st.challanInvNo.isNotBlank()) {
                            val parentGrn = snapshot.storeTxns.firstOrNull {
                                it.txnType == "GRN" && eq(it.docNo, st.challanInvNo) && !it.status.equals("PENDING", ignoreCase = true)
                            }
                            if (parentGrn != null) {
                                StoreCatalog.parseStoreLineItems(parentGrn).forEach { ln ->
                                    if (ln.itemName.isNotBlank()) affectedItems += ln.itemName.trim()
                                }
                                if (parentGrn.itemName.isNotBlank()) affectedItems += parentGrn.itemName.trim()
                                secondaryPatches += ReverseSecondaryPatch(
                                    collectionName = "store_transactions",
                                    docId = parentGrn.id,
                                    docRef = parentGrn.docNo,
                                    fields = mapOf(
                                        "status" to "PENDING",
                                        "acceptedQty" to 0.0,
                                        "rejectedQty" to 0.0,
                                        "missedQty" to 0.0,
                                        "scrapQty" to 0.0,
                                        "remark" to appendReverseRemark(parentGrn.remark, "[GRN RETURNED TO PENDING VIA INSPECTION REVERSAL ${st.docNo}]")
                                    )
                                )
                                if (parentGrn.poNo.isNotBlank()) recomputePoNos += parentGrn.poNo.trim()
                            }
                        }
                    }

                    "RM_ISSUE" -> {
                        if (st.prcNo.isNotBlank()) {
                            val linkedPrc = snapshot.prcOrders.firstOrNull { eq(it.prcNo, st.prcNo) }
                            if (linkedPrc != null) {
                                snapshot.processLogs.forEach { l ->
                                    if (l.prcId == linkedPrc.id || eq(l.prcNo, linkedPrc.prcNo)) {
                                        pushLink(
                                            LinkedRecordRef(
                                                module = "Production Log",
                                                collectionName = "process_logs",
                                                recordId = l.id,
                                                docRef = l.prcNo,
                                                summary = "Production log (${l.stageName}: ${l.acceptedQty} OK) uses RM issued to ${linkedPrc.prcNo}",
                                                targetDestination = ErpDestination.PRODUCTION,
                                                targetSubSection = "PRODUCTION_LOG"
                                            )
                                        )
                                    }
                                }
                                snapshot.outsourceChallans.forEach { oc ->
                                    if (eq(oc.prcNo, linkedPrc.prcNo)) {
                                        pushLink(
                                            LinkedRecordRef(
                                                module = "Outsource",
                                                collectionName = "outsource_challans",
                                                recordId = oc.id,
                                                docRef = oc.challanNo,
                                                summary = "Outsource Challan ${oc.challanNo} issued under ${linkedPrc.prcNo}",
                                                targetDestination = ErpDestination.OUTSOURCE
                                            )
                                        )
                                    }
                                }
                                if (linkedPrc.status.equals("COMPLETED", ignoreCase = true)) {
                                    pushLink(
                                        LinkedRecordRef(
                                            module = "Production (PRC)",
                                            collectionName = "prcs",
                                            recordId = linkedPrc.id,
                                            docRef = linkedPrc.prcNo,
                                            summary = "PRC ${linkedPrc.prcNo} is COMPLETED — reverse PRC first",
                                            targetDestination = ErpDestination.PRODUCTION,
                                            targetSubSection = "SOP_DESK"
                                        )
                                    )
                                }
                                if (links.isNotEmpty()) {
                                    return deny(targetLabel, st.docNo, cur, "Reverse blocked: ${links.size} downstream production entry(s) exist.")
                                }

                                val baseMats = ProductionCatalog.buildDefaultPrcMaterials(
                                    linkedPrc,
                                    snapshot.items,
                                    snapshot.bomDefinitions
                                ).toMutableList()
                                val parsedLines = StoreCatalog.parseStoreLineItems(st)
                                val linesToReverse = parsedLines.ifEmpty {
                                    listOf(StoreLineItem(itemName = st.itemName, qty = st.qty))
                                }
                                var changed = false
                                linesToReverse.forEach { ln ->
                                    val idx = baseMats.indexOfFirst { eq(it.itemName, ln.itemName) }
                                    if (idx >= 0) {
                                        baseMats[idx] = baseMats[idx].copy(
                                            issuedQty = max(0.0, StoreCatalog.round3(baseMats[idx].issuedQty - ln.qty))
                                        )
                                        changed = true
                                    }
                                }
                                if (changed) {
                                    secondaryPatches += ReverseSecondaryPatch(
                                        collectionName = "prcs",
                                        docId = linkedPrc.id,
                                        docRef = linkedPrc.prcNo,
                                        fields = mapOf(
                                            "requiredMaterialsJson" to ProductionCatalog.serializePrcRequiredMaterials(baseMats),
                                            "issuedQty" to StoreCatalog.round3(baseMats.sumOf { it.issuedQty })
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = st.docNo,
                    fromStage = cur,
                    toStage = "PENDING",
                    primaryPatch = mapOf(
                        "status" to "PENDING",
                        "acceptedQty" to 0.0,
                        "rejectedQty" to 0.0,
                        "missedQty" to 0.0,
                        "scrapQty" to 0.0,
                        "remark" to appendReverseRemark(st.remark, "[REVERSED $cur -> PENDING$reasonTag]")
                    ),
                    secondaryPatches = secondaryPatches.toList(),
                    recomputePoNos = recomputePoNos.toList(),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed Store ${st.txnType} ${st.docNo} from $cur to PENDING & recalculated stock$reasonTag"
                )
            }

            "prcs" -> {
                val prc = snapshot.prcOrders.firstOrNull { it.id == recordId }
                    ?: return deny("PRC", recordId, "", "PRC record not found.")
                val targetLabel = "PRC: ${prc.prcNo}"
                val cur = prc.status.ifBlank { "PLANNING" }.uppercase()
                if (cur == "PLANNING") {
                    return deny(targetLabel, prc.prcNo, cur, "${prc.prcNo} is already at initial PLANNING stage.")
                }

                val nextStatus = if (cur == "COMPLETED" || cur == "SHORT_CLOSED") "IN_PROGRESS" else "PLANNING"

                snapshot.qcRecords.forEach { q ->
                    if (eq(q.prcNo, prc.prcNo) && !q.result.equals("PENDING", ignoreCase = true)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Quality & NDT",
                                collectionName = "qc_records",
                                recordId = q.id,
                                docRef = q.reportNo,
                                summary = "QC Report ${q.reportNo} (${q.result}) linked to ${prc.prcNo}",
                                targetDestination = ErpDestination.QUALITY_NDT
                            )
                        )
                    }
                }
                snapshot.dispatchRecords.forEach { d ->
                    if (eq(d.prcNo, prc.prcNo) && !d.status.equals("CANCELLED", ignoreCase = true)) {
                        pushLink(
                            LinkedRecordRef(
                                module = if (d.recordType == "PACKING") "Packing" else "Dispatch",
                                collectionName = "dispatches",
                                recordId = d.id,
                                docRef = d.dispatchNo,
                                summary = "${d.dispatchNo} (${d.status}) linked to ${prc.prcNo}",
                                targetDestination = ErpDestination.PACKING_DISPATCH
                            )
                        )
                    }
                }

                if (nextStatus == "PLANNING") {
                    snapshot.processLogs.forEach { l ->
                        if (l.prcId == prc.id || eq(l.prcNo, prc.prcNo)) {
                            pushLink(
                                LinkedRecordRef(
                                    module = "Production Log",
                                    collectionName = "process_logs",
                                    recordId = l.id,
                                    docRef = l.prcNo,
                                    summary = "Log (${l.stageName}: ${l.acceptedQty} OK) recorded against ${prc.prcNo}",
                                    targetDestination = ErpDestination.PRODUCTION,
                                    targetSubSection = "PRODUCTION_LOG"
                                )
                            )
                        }
                    }
                    snapshot.outsourceChallans.forEach { oc ->
                        if (eq(oc.prcNo, prc.prcNo)) {
                            pushLink(
                                LinkedRecordRef(
                                    module = "Outsource",
                                    collectionName = "outsource_challans",
                                    recordId = oc.id,
                                    docRef = oc.challanNo,
                                    summary = "Outsource Challan ${oc.challanNo} (${oc.status}) under ${prc.prcNo}",
                                    targetDestination = ErpDestination.OUTSOURCE
                                )
                            )
                        }
                    }
                    snapshot.storeTxns.forEach { st ->
                        if (st.txnType == "RM_ISSUE" && eq(st.prcNo, prc.prcNo) && !st.status.equals("PENDING", ignoreCase = true)) {
                            pushLink(
                                LinkedRecordRef(
                                    module = "Store RM Issue",
                                    collectionName = "store_transactions",
                                    recordId = st.id,
                                    docRef = st.docNo,
                                    summary = "RM Issue ${st.docNo} issued to ${prc.prcNo}",
                                    targetDestination = ErpDestination.STORE
                                )
                            )
                        }
                    }
                }

                if (links.isNotEmpty()) {
                    return deny(targetLabel, prc.prcNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                }

                if (prc.productName.isNotBlank()) affectedItems += prc.productName.trim()
                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = prc.prcNo,
                    fromStage = cur,
                    toStage = nextStatus,
                    primaryPatch = mapOf(
                        "status" to nextStatus,
                        "remark" to appendReverseRemark(prc.remark, "[REVERSED $cur -> $nextStatus$reasonTag]")
                    ),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed PRC ${prc.prcNo} stage from $cur to $nextStatus$reasonTag"
                )
            }

            "outsource_challans" -> {
                val oc = snapshot.outsourceChallans.firstOrNull { it.id == recordId }
                    ?: return deny("Outsource Challan", recordId, "", "Outsource challan not found.")
                val targetLabel = "Outsource Challan: ${oc.challanNo}"
                val cur = oc.status.ifBlank { "PENDING" }.uppercase()
                if (cur == "PENDING") {
                    return deny(targetLabel, oc.challanNo, cur, "${oc.challanNo} is already PENDING.")
                }

                snapshot.outsourceChallans.forEach { child ->
                    if (child.id != oc.id && (child.sourceChallanId == oc.id || eq(child.sourceChallanNo, oc.challanNo))) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Outsource V2V Transfer",
                                collectionName = "outsource_challans",
                                recordId = child.id,
                                docRef = child.challanNo,
                                summary = "Next Vendor Challan ${child.challanNo} (${child.vendorName}) transferred from ${oc.challanNo}",
                                targetDestination = ErpDestination.OUTSOURCE
                            )
                        )
                    }
                }
                snapshot.qcRecords.forEach { q ->
                    if (GvplQualityCatalog.effectiveModule(q) != "VENDOR_INSPECTION") return@forEach
                    val done = q.subStatus.equals("COMPLETED", ignoreCase = true) || !q.result.equals("PENDING", ignoreCase = true)
                    if (eq(q.refDocNo, oc.challanNo) && done) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Vendor QC",
                                collectionName = "qc_records",
                                recordId = q.id,
                                docRef = q.reportNo,
                                summary = "Vendor QC ${q.reportNo} (${q.result}) evaluated ${oc.challanNo}",
                                targetDestination = ErpDestination.QUALITY_NDT,
                                targetSubSection = "VENDOR_INSPECTION"
                            )
                        )
                    }
                }
                snapshot.gateAndAuditRecords.forEach { g ->
                    if (g.recordType == "SCRAP_REGISTER" && eq(g.refDocNo, oc.challanNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Scrap Register",
                                collectionName = "gate_and_audit_records",
                                recordId = g.id,
                                docRef = g.docNo,
                                summary = "Scrap ${g.docNo} recorded against ${oc.challanNo}",
                                targetDestination = ErpDestination.STORE
                            )
                        )
                    }
                }
                if (links.isNotEmpty()) {
                    return deny(targetLabel, oc.challanNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                }

                if (oc.productName.isNotBlank()) affectedItems += oc.productName.trim()
                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = oc.challanNo,
                    fromStage = cur,
                    toStage = "PENDING",
                    primaryPatch = mapOf(
                        "status" to "PENDING",
                        "okQty" to 0.0,
                        "rejQty" to 0.0,
                        "wpReturnQty" to 0.0,
                        "pendingQty" to oc.challanQty,
                        "nextChallanId" to "",
                        "nextChallanNo" to "",
                        "remark" to appendReverseRemark(oc.remark, "[REVERSED $cur -> PENDING$reasonTag]")
                    ),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed Outsource Challan ${oc.challanNo} from $cur to PENDING$reasonTag"
                )
            }

            "qc_records" -> {
                val qc = snapshot.qcRecords.firstOrNull { it.id == recordId }
                    ?: return deny("QC Report", recordId, "", "QC record not found.")
                val targetLabel = "QC Report: ${qc.reportNo}"
                val cur = qc.result.ifBlank { "PENDING" }.uppercase()
                val curSub = qc.subStatus.uppercase()
                if (cur == "PENDING" && curSub != "COMPLETED") {
                    return deny(targetLabel, qc.reportNo, cur, "${qc.reportNo} is already at initial PENDING stage.")
                }

                val qMod = GvplQualityCatalog.effectiveModule(qc)
                snapshot.gateAndAuditRecords.forEach { g ->
                    if (g.recordType == "SCRAP_REGISTER" && eq(g.refDocNo, qc.reportNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Scrap Register",
                                collectionName = "gate_and_audit_records",
                                recordId = g.id,
                                docRef = g.docNo,
                                summary = "Scrap ${g.docNo} linked to QC ${qc.reportNo}",
                                targetDestination = ErpDestination.STORE
                            )
                        )
                    }
                }
                snapshot.prcOrders.forEach { p ->
                    if (p.prcType == "REWORK" && p.instruction.lowercase().contains(norm(qc.reportNo))) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Rework PRC",
                                collectionName = "prcs",
                                recordId = p.id,
                                docRef = p.prcNo,
                                summary = "Rework PRC ${p.prcNo} created from ${qc.reportNo}",
                                targetDestination = ErpDestination.PRODUCTION
                            )
                        )
                    }
                }
                if (qMod == "FINAL_INSPECTION" && curSub == "COMPLETED" && qc.prcNo.isNotBlank()) {
                    snapshot.dispatchRecords.forEach { d ->
                        if (eq(d.prcNo, qc.prcNo) && !d.status.equals("CANCELLED", ignoreCase = true)) {
                            pushLink(
                                LinkedRecordRef(
                                    module = if (d.recordType == "PACKING") "Packing" else "Delivery Challan",
                                    collectionName = "dispatches",
                                    recordId = d.id,
                                    docRef = d.dispatchNo,
                                    summary = "${d.dispatchNo} (${d.status}) dispatched after Final QC ${qc.reportNo}",
                                    targetDestination = ErpDestination.PACKING_DISPATCH
                                )
                            )
                        }
                    }
                }
                if (links.isNotEmpty()) {
                    return deny(targetLabel, qc.reportNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                }

                when {
                    qMod == "INWARD_QC" -> {
                        val grnId = GvplQualityCatalog.parseDetails(qc.detailsJson).grnId
                        val parentGrn = snapshot.storeTxns.firstOrNull { t ->
                            t.txnType == "GRN" && ((grnId.isNotBlank() && t.id == grnId) || (qc.refDocNo.isNotBlank() && eq(t.docNo, qc.refDocNo)))
                        }
                        if (parentGrn != null && !parentGrn.status.equals("PENDING", ignoreCase = true)) {
                            StoreCatalog.parseStoreLineItems(parentGrn).forEach { ln ->
                                if (ln.itemName.isNotBlank()) affectedItems += ln.itemName.trim()
                            }
                            if (parentGrn.itemName.isNotBlank()) affectedItems += parentGrn.itemName.trim()
                            secondaryPatches += ReverseSecondaryPatch(
                                collectionName = "store_transactions",
                                docId = parentGrn.id,
                                docRef = parentGrn.docNo,
                                fields = mapOf(
                                    "status" to "PENDING",
                                    "acceptedQty" to 0.0,
                                    "rejectedQty" to 0.0,
                                    "missedQty" to 0.0,
                                    "scrapQty" to 0.0
                                )
                            )
                        }
                    }
                    qMod == "FINAL_INSPECTION" && curSub == "COMPLETED" && qc.prcNo.isNotBlank() -> {
                        val parentPrc = snapshot.prcOrders.firstOrNull { eq(it.prcNo, qc.prcNo) }
                        if (parentPrc != null) {
                            val nextCompleted = max(0.0, StoreCatalog.round3(parentPrc.completedQty - qc.acceptedQty))
                            val nextRejected = max(0.0, StoreCatalog.round3(parentPrc.rejectedQty - qc.rejectedQty))
                            val nextPendingQc = max(0.0, StoreCatalog.round3(parentPrc.pendingQcQty + qc.acceptedQty + qc.rejectedQty))
                            val stillDone = parentPrc.qty > 0 && nextCompleted + nextRejected >= parentPrc.qty && nextPendingQc <= 0.001
                            val nextPrcStatus = if (parentPrc.status == "COMPLETED" && !stillDone) "IN_PROGRESS" else parentPrc.status
                            secondaryPatches += ReverseSecondaryPatch(
                                collectionName = "prcs",
                                docId = parentPrc.id,
                                docRef = parentPrc.prcNo,
                                fields = mapOf(
                                    "completedQty" to nextCompleted,
                                    "rejectedQty" to nextRejected,
                                    "pendingQcQty" to nextPendingQc,
                                    "status" to nextPrcStatus
                                )
                            )
                        }
                    }
                    qMod == "VENDOR_INSPECTION" && qc.refDocNo.isNotBlank() -> {
                        val parentOc = snapshot.outsourceChallans.firstOrNull { eq(it.challanNo, qc.refDocNo) }
                        if (parentOc != null && parentOc.status.equals("COMPLETED", ignoreCase = true)) {
                            secondaryPatches += ReverseSecondaryPatch(
                                collectionName = "outsource_challans",
                                docId = parentOc.id,
                                docRef = parentOc.challanNo,
                                fields = mapOf(
                                    "status" to "PENDING",
                                    "okQty" to 0.0,
                                    "rejQty" to 0.0,
                                    "wpReturnQty" to 0.0,
                                    "pendingQty" to parentOc.challanQty
                                )
                            )
                        }
                    }
                }

                if (qc.productName.isNotBlank()) affectedItems += qc.productName.trim()
                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = qc.reportNo,
                    fromStage = cur,
                    toStage = "PENDING",
                    primaryPatch = mapOf(
                        "result" to "PENDING",
                        "subStatus" to "PENDING",
                        "acceptedQty" to 0.0,
                        "rejectedQty" to 0.0,
                        "consequenceApplied" to false,
                        "remarks" to appendReverseRemark(qc.remarks, "[REVERSED $cur -> PENDING$reasonTag]")
                    ),
                    secondaryPatches = secondaryPatches.toList(),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed QC ${qc.reportNo} ($qMod) from $cur to PENDING$reasonTag"
                )
            }

            "dispatches" -> {
                val dsp = snapshot.dispatchRecords.firstOrNull { it.id == recordId }
                    ?: return deny("Dispatch", recordId, "", "Dispatch record not found.")
                val rType = if (dsp.recordType == "PACKING") "PACKING" else "DELIVERY_CHALLAN"
                val targetLabel = "${if (rType == "PACKING") "Packing" else "Delivery Challan"}: ${dsp.dispatchNo}"
                val cur = dsp.status.ifBlank { "PACKING" }.uppercase()
                if (cur == "PACKING") {
                    return deny(targetLabel, dsp.dispatchNo, cur, "${dsp.dispatchNo} is already at initial PACKING stage.")
                }

                snapshot.financeVouchers.forEach { v ->
                    if (!v.status.equals("CANCELLED", ignoreCase = true) && eq(v.refDocNo, dsp.dispatchNo)) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Accounts Invoice",
                                collectionName = "finance_vouchers",
                                recordId = v.id,
                                docRef = v.voucherNo,
                                summary = "${v.voucherType} ${v.voucherNo} billed from ${dsp.dispatchNo}",
                                targetDestination = ErpDestination.ACCOUNTS_BILLING
                            )
                        )
                    }
                }
                if (rType == "PACKING") {
                    snapshot.dispatchRecords.forEach { other ->
                        if (other.id != dsp.id && other.recordType != "PACKING" &&
                            !other.status.equals("CANCELLED", ignoreCase = true) &&
                            !other.status.equals("PACKING", ignoreCase = true) &&
                            other.remark.lowercase().contains(norm(dsp.dispatchNo))
                        ) {
                            pushLink(
                                LinkedRecordRef(
                                    module = "Delivery Challan",
                                    collectionName = "dispatches",
                                    recordId = other.id,
                                    docRef = other.dispatchNo,
                                    summary = "DC ${other.dispatchNo} (${other.status}) links packing ${dsp.dispatchNo}",
                                    targetDestination = ErpDestination.PACKING_DISPATCH
                                )
                            )
                        }
                    }
                }
                if (links.isNotEmpty()) {
                    return deny(targetLabel, dsp.dispatchNo, cur, "Reverse blocked: ${links.size} downstream entry(s) must be reversed first.")
                }

                val nextStatus = when {
                    rType == "PACKING" -> "PACKING"
                    cur == "COMPLETED" -> "DISPATCHED"
                    cur == "DISPATCHED" -> "READY"
                    else -> "PACKING"
                }
                GvplSalesCatalog.parseSalesLines(dsp.itemsJson).forEach { ln ->
                    if (ln.itemName.isNotBlank()) affectedItems += ln.itemName.trim()
                }
                if (dsp.productName.isNotBlank()) affectedItems += dsp.productName.trim()

                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = dsp.dispatchNo,
                    fromStage = cur,
                    toStage = nextStatus,
                    primaryPatch = mapOf(
                        "status" to nextStatus,
                        "remark" to appendReverseRemark(dsp.remark, "[REVERSED $cur -> $nextStatus$reasonTag]")
                    ),
                    affectedItemNames = affectedItems.toList(),
                    recalculateCounters = true,
                    auditSummary = "Reversed $rType ${dsp.dispatchNo} from $cur to $nextStatus$reasonTag"
                )
            }

            "finance_vouchers" -> {
                val v = snapshot.financeVouchers.firstOrNull { it.id == recordId }
                    ?: return deny("Voucher", recordId, "", "Finance voucher not found.")
                val targetLabel = "${v.voucherType}: ${v.voucherNo}"
                val cur = v.status.ifBlank { "UNPAID" }.uppercase()
                if (cur == "UNPAID") {
                    return deny(targetLabel, v.voucherNo, cur, "${v.voucherNo} is already at initial UNPAID stage.")
                }
                if (AccountsGstValidation.isVoucherLocked(v) && !isAdmin) {
                    return deny(
                        targetLabel,
                        v.voucherNo,
                        cur,
                        "Voucher ${v.voucherNo} is locked (${AccountsGstValidation.voucherLockReason(v)}). Admin access required."
                    )
                }
                snapshot.financeVouchers.forEach { other ->
                    if (other.id != v.id && !other.status.equals("CANCELLED", ignoreCase = true) &&
                        other.voucherType in listOf("CREDIT_NOTE", "DEBIT_NOTE") &&
                        eq(other.refDocNo, v.voucherNo)
                    ) {
                        pushLink(
                            LinkedRecordRef(
                                module = "Accounts Adjustment Note",
                                collectionName = "finance_vouchers",
                                recordId = other.id,
                                docRef = other.voucherNo,
                                summary = "${other.voucherType} ${other.voucherNo} adjusts ${v.voucherNo}",
                                targetDestination = ErpDestination.ACCOUNTS_BILLING
                            )
                        )
                    }
                }
                if (links.isNotEmpty()) {
                    return deny(targetLabel, v.voucherNo, cur, "Reverse blocked: ${links.size} adjustment note(s) must be reversed first.")
                }
                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = v.voucherNo,
                    fromStage = cur,
                    toStage = "UNPAID",
                    primaryPatch = mapOf(
                        "status" to "UNPAID",
                        "paidAmount" to 0.0,
                        "balanceAmount" to v.netAmount,
                        "remark" to appendReverseRemark(v.remark, "[REVERSED $cur -> UNPAID$reasonTag]")
                    ),
                    recalculateCounters = false,
                    auditSummary = "Reversed ${v.voucherType} ${v.voucherNo} settlement from $cur to UNPAID$reasonTag"
                )
            }

            "machine_downtime" -> {
                val dt = snapshot.machineDowntime.firstOrNull { it.id == recordId }
                    ?: return deny("Breakdown Log", recordId, "", "Machine downtime record not found.")
                val docRef = dt.logNo.ifBlank { dt.machineName }
                val targetLabel = "Maintenance: $docRef"
                val cur = dt.status.ifBlank { "OPEN" }.uppercase()
                if (cur == "OPEN") {
                    return deny(targetLabel, docRef, cur, "$docRef is already at initial OPEN stage.")
                }
                return ReverseWorkflowPlan(
                    allowed = true,
                    targetLabel = targetLabel,
                    docRef = docRef,
                    fromStage = cur,
                    toStage = "OPEN",
                    primaryPatch = mapOf(
                        "status" to "OPEN",
                        "remark" to appendReverseRemark(dt.remark, "[REVERSED $cur -> OPEN$reasonTag]")
                    ),
                    recalculateCounters = false,
                    auditSummary = "Reopened $docRef from $cur to OPEN$reasonTag"
                )
            }
        }

        return deny("Record", recordId, "", "Stage reversal is not supported for collection \"$collectionName\".")
    }
}
