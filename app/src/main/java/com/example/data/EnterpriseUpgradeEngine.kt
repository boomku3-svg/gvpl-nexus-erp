package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.round
import kotlin.math.roundToLong

enum class WarehouseBucket(val id: String, val label: String, val shortLabel: String) {
    RAW("RAW", "RAW (Approved Raw Store)", "RAW"),
    QUARANTINE("QUARANTINE", "QUARANTINE (IQC Hold)", "QUARANTINE"),
    WIP("WIP", "WIP (Shop-Floor Machining)", "WIP"),
    SUBCONTRACT_VENDOR("SUBCONTRACT_VENDOR", "SUBCONTRACT VENDOR (Job-Work)", "SUBCON"),
    SFG("SFG", "SFG (Semi-Finished Store)", "SFG"),
    FG("FG", "FG (Finished Packed Valves)", "FG"),
    REJECTION("REJECTION", "REJECTION / SCRAP (RTV & Rej)", "REJECT"),
    DISPATCHED("DISPATCHED", "DISPATCHED (Delivered)", "DISPATCHED");

    companion object {
        val SEVEN_BUCKETS = listOf(RAW, QUARANTINE, WIP, SUBCONTRACT_VENDOR, SFG, FG, REJECTION)

        fun fromId(raw: String?): WarehouseBucket {
            val clean = raw.orEmpty().trim().uppercase(Locale.US)
            return entries.firstOrNull { it.id == clean } ?: RAW
        }
    }
}

object ApprovalStateValues {
    const val DRAFT = "DRAFT"
    const val PENDING_APPROVAL = "PENDING_APPROVAL"
    const val APPROVED = "APPROVED"
    const val REJECTED = "REJECTED"
    const val RELEASED = "RELEASED"
    const val COMPLETED = "COMPLETED"
}

data class ItemPolicyMeta(
    val procurementType: String = "PURCHASE", // MANUFACTURE | PURCHASE
    val trackingRule: String = "LOT_HEAT",    // NONE | LOT_HEAT | SERIALIZED
    val qcPolicy: String = "QC_REQUIRED",     // QC_REQUIRED | SELF_CERTIFIED
    val defaultSourceWarehouse: WarehouseBucket = WarehouseBucket.RAW,
    val lotPrefixRule: String = "LOT",
    val leadTimeDays: Int = 7
)

data class SalesGovernanceMeta(
    val subVoucherType: String = "DOMESTIC", // DOMESTIC | EXPORT | IBR_ORDER
    val incoterms: String = "EXW",
    val paymentTerms: String = "30 Days Net",
    val shipVia: String = "Road Transport",
    val cpcCode: String = "",
    val isIbrOrder: Boolean = false,
    val closeShortQty: Double = 0.0,
    val approvalState: String = ApprovalStateValues.APPROVED,
    val approvedBy: String = "",
    val approvedAt: String = "",
    val rejectedReason: String = "",
    val salesOrderRef: String = "",
    val firmed: Boolean = false,
    val held: Boolean = false,
    val heldReason: String = "",
    val progressPaymentsSummary: String = "",
    val deallocatedAt: String = ""
)

data class PurchaseGovernanceMeta(
    val salesOrderRef: String = "",
    val mrpRef: String = "",
    val preDispatchMtcRequired: Boolean = true,
    val approvalState: String = ApprovalStateValues.APPROVED,
    val approvedBy: String = "",
    val approvedAt: String = "",
    val rejectedReason: String = ""
)

data class StoreWarehouseMeta(
    val warehouseBucket: WarehouseBucket = WarehouseBucket.RAW,
    val mrNo: String = "",
    val mivNo: String = "",
    val receiverType: String = "", // WIP | SUBCONTRACTOR | STORE | CUSTOMER | ""
    val salesOrderRef: String = "",
    val mrpRef: String = "",
    val scoNo: String = "",
    val dcNo: String = "",
    val grnScNo: String = "",
    val testCertNo: String = "",
    val approvalState: String = ApprovalStateValues.APPROVED,
    val approvedBy: String = "",
    val approvedAt: String = "",
    val rejectedReason: String = "",
    val processedQty: Double? = null,
    val unprocessedQty: Double? = null,
    val declaredScrapQty: Double? = null,
    val cutSampleQty: Double? = null,
    val unprocessedStdQty: Double? = null,
    val transferToUnit: String = "",
    val transferAckBy: String = ""
)

data class OutsourceScoMeta(
    val scoNo: String = "",
    val sacCode: String = "998821",
    val conversionFactor: Double = 1.0,
    val gstPercent: Double = 18.0,
    val includeCost: Boolean = true,
    val salesOrderRef: String = "",
    val mrpRef: String = "",
    val dcNo: String = "",
    val grnScNo: String = "",
    val processedQty: Double = 0.0,
    val unprocessedQty: Double = 0.0,
    val declaredScrapQty: Double = 0.0,
    val cutSampleQty: Double = 0.0,
    val unprocessedStdQty: Double = 0.0,
    val approvalState: String = ApprovalStateValues.APPROVED,
    val lotHeatNo: String = ""
)

data class ProcessLogEnterpriseMeta(
    val startTime: String = "",
    val endTime: String = "",
    val wipHeatLot: String = "",
    val consumedMatCost: Double = 0.0,
    val unitCostRollup: Double = 0.0,
    val selectedSerials: String = "",
    val mrNo: String = "",
    val mivNo: String = "",
    val qcDocNo: String = ""
)

data class SerialSf7Meta(
    val sfCode: String = "1000000",
    val warehouse: WarehouseBucket = WarehouseBucket.WIP,
    val salesOrderRef: String = "",
    val mrpRef: String = ""
)

data class DossierChecklistState(
    val irnOrDispatchReady: Boolean = false,
    val api598TestCert: Boolean = false,
    val materialMtcBook: Boolean = false,
    val ibrFormsAttached: Boolean = false,
    val packingEwayReady: Boolean = false
)

data class InvoiceGovernanceMeta(
    val pickedSerials: List<String> = emptyList(),
    val invoicePrefix: String = "GVPL/INV/",
    val salesOrderRef: String = "",
    val mrpRef: String = "",
    val approvalState: String = ApprovalStateValues.APPROVED,
    val approvedBy: String = "",
    val approvedAt: String = "",
    val rejectedReason: String = "",
    val dossierChecklist: DossierChecklistState = DossierChecklistState()
)

data class ApprovalDecision(
    val approvalState: String,
    val approvedBy: String,
    val approvedAt: String
)

data class ApprovalInboxItem(
    val id: String,
    val collectionName: String,
    val category: String, // SALES_ORDER | MRP_RUN | PURCHASE | GRN_IQC | MR_MIV | SUBCONTRACT | QC_SERIAL | SALES_INVOICE
    val docNo: String,
    val docDate: String,
    val title: String,
    val subtitle: String,
    val salesOrderRef: String,
    val mrpRef: String,
    val statusLabel: String,
    val qtyOrAmountLabel: String,
    val requestedBy: String
)

data class WarehouseStockRow(
    val key: String,
    val itemName: String,
    val itemType: String,
    val uom: String,
    val warehouse: WarehouseBucket,
    val heatBatchNo: String,
    val salesOrderRef: String,
    val serialSummary: String,
    val qty: Double,
    val unitCost: Double,
    val totalValue: Double,
    val transferNote: String = ""
)

data class WarehouseSummaryTotals(
    val byWarehouse: Map<WarehouseBucket, Double>,
    val rows: List<WarehouseStockRow>
)

object EnterpriseUpgradeEngine {

    private const val POL_TAG = "@POL::"
    private const val SOGOV_TAG = "@SOGOV::"
    private const val PGOV_TAG = "@PGOV::"
    private const val WH_TAG = "@WH::"
    private const val SCO_TAG = "@SCO::"
    private const val PLOG_TAG = "@PLOG::"
    private const val SF7_TAG = "@SF7::"
    private const val INVGOV_TAG = "@INVGOV::"

    private fun extractTagLine(text: String?, tagPrefix: String): String? {
        val txt = text.orEmpty()
        val idx = txt.indexOf(tagPrefix)
        if (idx < 0) return null
        return txt.substring(idx + tagPrefix.length).lineSequence().firstOrNull()?.trim()
    }

    private fun stripTagLines(text: String?, tagPrefix: String): String =
        text.orEmpty().lines().filterNot { it.trim().startsWith(tagPrefix) }.joinToString("\n").trim()

    private fun appendBoundedTag(cleanText: String, tagLine: String, maxChars: Int): String {
        val combined = listOf(cleanText, tagLine).filter { it.isNotBlank() }.joinToString("\n")
        if (combined.length <= maxChars) return combined
        val maxClean = max(0, maxChars - tagLine.length - 1)
        return if (maxClean > 0) "${cleanText.take(maxClean)}\n$tagLine" else tagLine.take(maxChars)
    }

    private fun inrFmt(amount: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale("en", "IN"))
        return "INR ${nf.format(round(amount).toLong())}"
    }

    // --- 1. Item Policy Codec (items.bomSummary) ---

    fun defaultPolicyForItemType(itemType: String?): ItemPolicyMeta {
        return when (itemType.orEmpty().uppercase(Locale.US)) {
            "FINISH_GOODS" -> ItemPolicyMeta(
                procurementType = "MANUFACTURE",
                trackingRule = "SERIALIZED",
                qcPolicy = "QC_REQUIRED",
                defaultSourceWarehouse = WarehouseBucket.FG,
                lotPrefixRule = "GV",
                leadTimeDays = 14
            )
            "SEMI_FINISH" -> ItemPolicyMeta(
                procurementType = "MANUFACTURE",
                trackingRule = "LOT_HEAT",
                qcPolicy = "QC_REQUIRED",
                defaultSourceWarehouse = WarehouseBucket.SFG,
                lotPrefixRule = "SF",
                leadTimeDays = 7
            )
            "CONSUMABLE", "PACKING_MATERIAL" -> ItemPolicyMeta(
                procurementType = "PURCHASE",
                trackingRule = "NONE",
                qcPolicy = "SELF_CERTIFIED",
                defaultSourceWarehouse = WarehouseBucket.RAW,
                lotPrefixRule = "CON",
                leadTimeDays = 3
            )
            else -> ItemPolicyMeta()
        }
    }

    fun parseItemPolicyMeta(item: ItemRecord): ItemPolicyMeta {
        val base = defaultPolicyForItemType(item.itemType)
        val raw = extractTagLine(item.bomSummary, POL_TAG) ?: return base
        return runCatching {
            val o = JSONObject(raw)
            val pt = o.optString("pt").let { if (it == "MANUFACTURE" || it == "PURCHASE") it else base.procurementType }
            val tr = o.optString("tr").let { if (it in listOf("SERIALIZED", "NONE", "LOT_HEAT")) it else base.trackingRule }
            val qp = o.optString("qp").let { if (it == "SELF_CERTIFIED" || it == "QC_REQUIRED") it else base.qcPolicy }
            val wh = o.optString("wh").takeIf { it.isNotBlank() }?.let { WarehouseBucket.fromId(it) } ?: base.defaultSourceWarehouse
            ItemPolicyMeta(
                procurementType = pt,
                trackingRule = tr,
                qcPolicy = qp,
                defaultSourceWarehouse = wh,
                lotPrefixRule = o.optString("lp", base.lotPrefixRule).ifBlank { base.lotPrefixRule },
                leadTimeDays = max(0, o.optInt("lt", base.leadTimeDays))
            )
        }.getOrDefault(base)
    }

    fun stripItemPolicyMeta(bomSummary: String?): String = stripTagLines(bomSummary, POL_TAG)

    fun mergeItemPolicyMeta(bomSummary: String, policy: ItemPolicyMeta): String {
        val clean = stripItemPolicyMeta(bomSummary)
        val tag = "$POL_TAG" + JSONObject()
            .put("pt", policy.procurementType)
            .put("tr", policy.trackingRule)
            .put("qp", policy.qcPolicy)
            .put("wh", policy.defaultSourceWarehouse.id)
            .put("lp", policy.lotPrefixRule.trim().take(12))
            .put("lt", max(0, policy.leadTimeDays))
            .toString()
        return appendBoundedTag(clean, tag, 7950)
    }

    // --- 2. Sales Governance Codec (sales_docs.termsAndConditions) ---

    fun parseSalesGovernanceMeta(doc: SalesDocRecord): SalesGovernanceMeta {
        val fallbackState = when (doc.status) {
            "PENDING" -> ApprovalStateValues.PENDING_APPROVAL
            "REGRETTED", "CANCELLED" -> ApprovalStateValues.REJECTED
            else -> ApprovalStateValues.APPROVED
        }
        val raw = extractTagLine(doc.termsAndConditions, SOGOV_TAG)
            ?: return SalesGovernanceMeta(approvalState = fallbackState, salesOrderRef = doc.docNo)
        return runCatching {
            val o = JSONObject(raw)
            val sv = o.optString("sv", "DOMESTIC").ifBlank { "DOMESTIC" }
            SalesGovernanceMeta(
                subVoucherType = sv,
                incoterms = o.optString("ic", "EXW").ifBlank { "EXW" },
                paymentTerms = o.optString("pt", "30 Days Net").ifBlank { "30 Days Net" },
                shipVia = o.optString("sh", "Road Transport").ifBlank { "Road Transport" },
                cpcCode = o.optString("cp", ""),
                isIbrOrder = o.optInt("ib", 0) == 1 || o.optBoolean("ib", false) || sv == "IBR_ORDER",
                closeShortQty = max(0.0, o.optDouble("cs", 0.0).takeIf { it.isFinite() } ?: 0.0),
                approvalState = o.optString("ap", fallbackState).ifBlank { fallbackState },
                approvedBy = o.optString("ab", ""),
                approvedAt = o.optString("aa", ""),
                rejectedReason = o.optString("rr", ""),
                salesOrderRef = o.optString("sr", doc.docNo).ifBlank { doc.docNo },
                firmed = o.optInt("fm", 0) == 1 || o.optBoolean("fm", false),
                held = o.optInt("hd", 0) == 1 || o.optBoolean("hd", false),
                heldReason = o.optString("hr", ""),
                progressPaymentsSummary = o.optString("pp", ""),
                deallocatedAt = o.optString("da", "")
            )
        }.getOrDefault(SalesGovernanceMeta(approvalState = fallbackState, salesOrderRef = doc.docNo))
    }

    fun stripSalesGovernanceMeta(terms: String?): String = stripTagLines(terms, SOGOV_TAG)

    fun mergeSalesGovernanceMeta(terms: String, meta: SalesGovernanceMeta): String {
        val clean = stripSalesGovernanceMeta(terms)
        val obj = JSONObject()
            .put("sv", meta.subVoucherType)
            .put("ic", meta.incoterms.take(24))
            .put("pt", meta.paymentTerms.take(60))
            .put("sh", meta.shipVia.take(48))
            .put("cp", meta.cpcCode.take(24))
            .put("ib", if (meta.isIbrOrder) 1 else 0)
            .put("cs", meta.closeShortQty)
            .put("ap", meta.approvalState)
            .put("ab", meta.approvedBy.take(40))
            .put("aa", meta.approvedAt.take(24))
            .put("rr", meta.rejectedReason.take(80))
            .put("sr", meta.salesOrderRef.take(40))
        if (meta.firmed) obj.put("fm", 1)
        if (meta.held) obj.put("hd", 1)
        if (meta.heldReason.isNotBlank()) obj.put("hr", meta.heldReason.take(80))
        if (meta.progressPaymentsSummary.isNotBlank()) obj.put("pp", meta.progressPaymentsSummary.take(260))
        if (meta.deallocatedAt.isNotBlank()) obj.put("da", meta.deallocatedAt.take(24))
        return appendBoundedTag(clean, "$SOGOV_TAG$obj", 7950)
    }

    // --- 3. Purchase Governance Codec (purchase_orders.termsText) ---

    fun parsePurchaseGovernanceMeta(doc: PurchaseDocRecord): PurchaseGovernanceMeta {
        val fallbackState = when (doc.status) {
            "PENDING" -> ApprovalStateValues.PENDING_APPROVAL
            "REJECTED" -> ApprovalStateValues.REJECTED
            else -> ApprovalStateValues.APPROVED
        }
        val raw = extractTagLine(doc.termsText, PGOV_TAG)
            ?: return PurchaseGovernanceMeta(
                salesOrderRef = if (doc.refNo.startsWith("SO")) doc.refNo else "",
                approvalState = fallbackState
            )
        return runCatching {
            val o = JSONObject(raw)
            PurchaseGovernanceMeta(
                salesOrderRef = o.optString("so", ""),
                mrpRef = o.optString("mr", ""),
                preDispatchMtcRequired = o.optInt("mt", 1) != 0,
                approvalState = o.optString("ap", fallbackState).ifBlank { fallbackState },
                approvedBy = o.optString("ab", ""),
                approvedAt = o.optString("aa", ""),
                rejectedReason = o.optString("rr", "")
            )
        }.getOrDefault(PurchaseGovernanceMeta(approvalState = fallbackState))
    }

    fun stripPurchaseGovernanceMeta(termsText: String?): String = stripTagLines(termsText, PGOV_TAG)

    fun mergePurchaseGovernanceMeta(termsText: String, meta: PurchaseGovernanceMeta): String {
        val clean = stripPurchaseGovernanceMeta(termsText)
        val tag = "$PGOV_TAG" + JSONObject()
            .put("so", meta.salesOrderRef.take(40))
            .put("mr", meta.mrpRef.take(40))
            .put("mt", if (meta.preDispatchMtcRequired) 1 else 0)
            .put("ap", meta.approvalState)
            .put("ab", meta.approvedBy.take(40))
            .put("aa", meta.approvedAt.take(24))
            .put("rr", meta.rejectedReason.take(80))
            .toString()
        return appendBoundedTag(clean, tag, 3950)
    }

    // --- 4. Store Warehouse Codec (store_transactions.lineItemsText) ---

    fun inferWarehouseBucketFromStoreTxn(txn: StoreTxnRecord): WarehouseBucket {
        val loc = txn.location.uppercase(Locale.US).trim()
        return when {
            loc == "QUARANTINE" || loc.contains("IQC_HOLD") || loc.contains("HOLD") -> WarehouseBucket.QUARANTINE
            loc == "WIP" || loc.contains("SHOP FLOOR") || loc.contains("MACHIN") -> WarehouseBucket.WIP
            loc == "SUBCONTRACT_VENDOR" || loc.contains("SUBCON") || loc.contains("JOBWORK") -> WarehouseBucket.SUBCONTRACT_VENDOR
            loc == "SFG" || loc.contains("SEMI FINISH") -> WarehouseBucket.SFG
            loc == "FG" || loc.contains("FINISH") -> WarehouseBucket.FG
            loc == "REJECTION" || loc.contains("REJECT") || loc.contains("SCRAP") || txn.txnType == "MANUAL_REJECTION" -> WarehouseBucket.REJECTION
            txn.txnType == "GRN" && txn.acceptedQty <= 0.0 && txn.qty > 0.0 && txn.status == "PENDING" -> WarehouseBucket.QUARANTINE
            txn.txnType == "OUT_CHALLAN" -> WarehouseBucket.SUBCONTRACT_VENDOR
            txn.txnType == "RM_ISSUE" -> WarehouseBucket.WIP
            else -> WarehouseBucket.RAW
        }
    }

    fun parseStoreWarehouseMeta(txn: StoreTxnRecord): StoreWarehouseMeta {
        val inferred = inferWarehouseBucketFromStoreTxn(txn)
        val fallbackState = when (txn.status) {
            "PENDING" -> ApprovalStateValues.PENDING_APPROVAL
            "REJECTED" -> ApprovalStateValues.REJECTED
            else -> ApprovalStateValues.APPROVED
        }
        val raw = extractTagLine(txn.lineItemsText, WH_TAG)
            ?: return StoreWarehouseMeta(warehouseBucket = inferred, approvalState = fallbackState)
        return runCatching {
            val o = JSONObject(raw)
            val wh = o.optString("wh").takeIf { it.isNotBlank() }?.let { WarehouseBucket.fromId(it) } ?: inferred
            StoreWarehouseMeta(
                warehouseBucket = wh,
                mrNo = o.optString("mr", ""),
                mivNo = o.optString("mv", ""),
                receiverType = o.optString("rt", ""),
                salesOrderRef = o.optString("so", ""),
                mrpRef = o.optString("mp", ""),
                scoNo = o.optString("sc", ""),
                dcNo = o.optString("dc", ""),
                grnScNo = o.optString("gs", ""),
                testCertNo = o.optString("tc", ""),
                approvalState = o.optString("ap", fallbackState).ifBlank { fallbackState },
                approvedBy = o.optString("ab", ""),
                approvedAt = o.optString("aa", ""),
                rejectedReason = o.optString("rr", ""),
                processedQty = if (o.has("pq")) o.optDouble("pq", 0.0) else null,
                unprocessedQty = if (o.has("uq")) o.optDouble("uq", 0.0) else null,
                declaredScrapQty = if (o.has("dq")) o.optDouble("dq", 0.0) else null,
                cutSampleQty = if (o.has("cq")) o.optDouble("cq", 0.0) else null,
                unprocessedStdQty = if (o.has("us")) o.optDouble("us", 0.0) else null,
                transferToUnit = o.optString("tu", ""),
                transferAckBy = o.optString("ta", "")
            )
        }.getOrDefault(StoreWarehouseMeta(warehouseBucket = inferred, approvalState = fallbackState))
    }

    fun stripStoreWarehouseMeta(lineItemsText: String?): String = stripTagLines(lineItemsText, WH_TAG)

    fun mergeStoreWarehouseMeta(lineItemsText: String, meta: StoreWarehouseMeta): String {
        val clean = stripStoreWarehouseMeta(lineItemsText)
        val o = JSONObject()
            .put("wh", meta.warehouseBucket.id)
            .put("mr", meta.mrNo.take(32))
            .put("mv", meta.mivNo.take(32))
            .put("rt", meta.receiverType)
            .put("so", meta.salesOrderRef.take(32))
            .put("mp", meta.mrpRef.take(32))
            .put("sc", meta.scoNo.take(32))
            .put("dc", meta.dcNo.take(32))
            .put("gs", meta.grnScNo.take(32))
            .put("tc", meta.testCertNo.take(40))
            .put("ap", meta.approvalState)
            .put("ab", meta.approvedBy.take(32))
            .put("aa", meta.approvedAt.take(24))
            .put("rr", meta.rejectedReason.take(80))
        meta.processedQty?.let { o.put("pq", it) }
        meta.unprocessedQty?.let { o.put("uq", it) }
        meta.declaredScrapQty?.let { o.put("dq", it) }
        meta.cutSampleQty?.let { o.put("cq", it) }
        meta.unprocessedStdQty?.let { o.put("us", it) }
        if (meta.transferToUnit.isNotBlank()) o.put("tu", meta.transferToUnit.take(24))
        if (meta.transferAckBy.isNotBlank()) o.put("ta", meta.transferAckBy.take(32))
        return appendBoundedTag(clean, "$WH_TAG$o", 15900)
    }

    // --- 5. Outsource SCO / GRN-SC Codec (outsource_challans.remark <= 400) ---

    fun parseOutsourceScoMeta(ch: OutsourceChallanRecord): OutsourceScoMeta {
        val fallbackState = if (ch.status == "PENDING") ApprovalStateValues.PENDING_APPROVAL else ApprovalStateValues.COMPLETED
        val raw = extractTagLine(ch.remark, SCO_TAG)
            ?: return OutsourceScoMeta(
                scoNo = ch.challanNo,
                processedQty = ch.okQty,
                unprocessedQty = ch.wpReturnQty,
                approvalState = fallbackState
            )
        return runCatching {
            val o = JSONObject(raw)
            OutsourceScoMeta(
                scoNo = o.optString("sc", ch.challanNo).ifBlank { ch.challanNo },
                sacCode = o.optString("sa", "998821").ifBlank { "998821" },
                conversionFactor = o.optDouble("cf", 1.0).takeIf { it > 0.0 && it.isFinite() } ?: 1.0,
                gstPercent = o.optDouble("gs", 18.0).takeIf { it.isFinite() } ?: 18.0,
                includeCost = o.optInt("ic", 1) != 0,
                salesOrderRef = o.optString("so", ""),
                mrpRef = o.optString("mr", ""),
                dcNo = o.optString("dc", ""),
                grnScNo = o.optString("gr", ""),
                processedQty = o.optDouble("pr", ch.okQty).takeIf { it.isFinite() } ?: 0.0,
                unprocessedQty = o.optDouble("un", ch.wpReturnQty).takeIf { it.isFinite() } ?: 0.0,
                declaredScrapQty = o.optDouble("ds", 0.0).takeIf { it.isFinite() } ?: 0.0,
                cutSampleQty = o.optDouble("cs", 0.0).takeIf { it.isFinite() } ?: 0.0,
                unprocessedStdQty = o.optDouble("usd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                approvalState = o.optString("ap", fallbackState).ifBlank { fallbackState },
                lotHeatNo = o.optString("hl", "")
            )
        }.getOrDefault(OutsourceScoMeta(scoNo = ch.challanNo, approvalState = fallbackState))
    }

    fun stripOutsourceScoMeta(remark: String?): String = stripTagLines(remark, SCO_TAG)

    fun mergeOutsourceScoMeta(plainRemark: String, meta: OutsourceScoMeta): String {
        val clean = stripOutsourceScoMeta(plainRemark).take(120)
        val obj = JSONObject()
            .put("sc", meta.scoNo.take(22))
            .put("sa", meta.sacCode.take(10))
            .put("cf", meta.conversionFactor)
            .put("gs", meta.gstPercent)
            .put("ic", if (meta.includeCost) 1 else 0)
            .put("so", meta.salesOrderRef.take(22))
            .put("mr", meta.mrpRef.take(22))
            .put("dc", meta.dcNo.take(22))
            .put("gr", meta.grnScNo.take(22))
            .put("pr", meta.processedQty)
            .put("un", meta.unprocessedQty)
            .put("ds", meta.declaredScrapQty)
            .put("cs", meta.cutSampleQty)
            .put("ap", meta.approvalState.take(16))
            .put("hl", meta.lotHeatNo.take(24))
        if (meta.unprocessedStdQty > 0.0) obj.put("usd", meta.unprocessedStdQty)
        return appendBoundedTag(clean, "$SCO_TAG$obj", 395)
    }

    // --- 6. Process Log Enterprise Codec (process_logs.remark <= 400) ---

    fun parseProcessLogMeta(remark: String?): ProcessLogEnterpriseMeta {
        val raw = extractTagLine(remark, PLOG_TAG) ?: return ProcessLogEnterpriseMeta()
        return runCatching {
            val o = JSONObject(raw)
            ProcessLogEnterpriseMeta(
                startTime = o.optString("st", ""),
                endTime = o.optString("et", ""),
                wipHeatLot = o.optString("hl", ""),
                consumedMatCost = o.optDouble("mc", 0.0).takeIf { it.isFinite() } ?: 0.0,
                unitCostRollup = o.optDouble("uc", 0.0).takeIf { it.isFinite() } ?: 0.0,
                selectedSerials = o.optString("sr", ""),
                mrNo = o.optString("mn", ""),
                mivNo = o.optString("mv", ""),
                qcDocNo = o.optString("qc", "")
            )
        }.getOrDefault(ProcessLogEnterpriseMeta())
    }

    fun stripProcessLogMeta(remark: String?): String = stripTagLines(remark, PLOG_TAG)

    fun mergeProcessLogMeta(plainRemark: String, meta: ProcessLogEnterpriseMeta): String {
        val clean = stripProcessLogMeta(plainRemark).take(140)
        val tag = "$PLOG_TAG" + JSONObject()
            .put("st", meta.startTime.take(10))
            .put("et", meta.endTime.take(10))
            .put("hl", meta.wipHeatLot.take(24))
            .put("mc", round(meta.consumedMatCost * 100.0) / 100.0)
            .put("uc", round(meta.unitCostRollup * 100.0) / 100.0)
            .put("sr", meta.selectedSerials.take(60))
            .put("mn", meta.mrNo.take(20))
            .put("mv", meta.mivNo.take(20))
            .put("qc", meta.qcDocNo.take(22))
            .toString()
        return appendBoundedTag(clean, tag, 395)
    }

    // --- 7. 7-Bit Binary SF-Code Serial Codec (valve_serials.remark <= 500) ---

    fun normalizeSf7Code(raw: String?): String {
        val clean = raw.orEmpty().filter { it == '0' || it == '1' }
        return if (clean.length == 7 && clean[0] == '1') clean else "1000000"
    }

    fun inferSf7FromSerial(s: ValveSerialRecord): SerialSf7Meta {
        val line = extractTagLine(s.remark, SF7_TAG)
        if (line != null) {
            val parts = line.split("|")
            val whRaw = parts.getOrNull(1)?.trim()
            val inferredWh = if (!whRaw.isNullOrBlank()) {
                WarehouseBucket.fromId(whRaw)
            } else {
                when {
                    s.invoiceNo.isNotBlank() || s.dcNo.isNotBlank() -> WarehouseBucket.DISPATCHED
                    s.packingNo.isNotBlank() -> WarehouseBucket.FG
                    else -> WarehouseBucket.WIP
                }
            }
            return SerialSf7Meta(
                sfCode = normalizeSf7Code(parts.getOrNull(0)),
                warehouse = inferredWh,
                salesOrderRef = parts.getOrNull(2).orEmpty().trim(),
                mrpRef = parts.getOrNull(3).orEmpty().trim()
            )
        }
        var bits = 1
        if (s.hydroResult == "PASS") bits = 2
        if (s.ndtStatus.uppercase(Locale.US).contains("BLAST") || s.hydroResult == "PASS") {
            bits = max(bits, if (s.finalResult == "PASS") 6 else bits)
        }
        if (s.finalResult == "PASS") bits = max(bits, 6)
        if (s.packingNo.isNotBlank() || s.invoiceNo.isNotBlank()) bits = 7
        val sfCode = "1".repeat(bits).padEnd(7, '0')
        val warehouse = when {
            s.invoiceNo.isNotBlank() || s.dcNo.isNotBlank() -> WarehouseBucket.DISPATCHED
            s.packingNo.isNotBlank() -> WarehouseBucket.FG
            s.hydroResult == "FAIL" || s.finalResult == "FAIL" -> WarehouseBucket.REJECTION
            else -> WarehouseBucket.WIP
        }
        return SerialSf7Meta(sfCode = sfCode, warehouse = warehouse)
    }

    fun stripSf7Meta(remark: String?): String = stripTagLines(remark, SF7_TAG)

    fun mergeSf7Meta(existingRemark: String, meta: SerialSf7Meta): String {
        val clean = stripSf7Meta(existingRemark)
        val tag = "$SF7_TAG${normalizeSf7Code(meta.sfCode)}|${meta.warehouse.id}|${meta.salesOrderRef.replace("|", "").take(22)}|${meta.mrpRef.replace("|", "").take(22)}"
        return appendBoundedTag(clean, tag, 495)
    }

    // --- 8. Invoice Governance Codec (finance_vouchers.packingCratesJson <= 16000) ---

    fun parseInvoiceGovernanceMeta(voucher: FinanceVoucherRecord): InvoiceGovernanceMeta {
        val fallbackState = if (voucher.status == "CANCELLED") ApprovalStateValues.REJECTED else ApprovalStateValues.APPROVED
        val raw = extractTagLine(voucher.packingCratesJson, INVGOV_TAG)
            ?: return InvoiceGovernanceMeta(salesOrderRef = voucher.soOrPoNo, approvalState = fallbackState)
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("ps")
            val picked = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val dc = o.optJSONObject("dc")
            InvoiceGovernanceMeta(
                pickedSerials = picked,
                invoicePrefix = o.optString("px", "GVPL/INV/").ifBlank { "GVPL/INV/" },
                salesOrderRef = o.optString("so", voucher.soOrPoNo).ifBlank { voucher.soOrPoNo },
                mrpRef = o.optString("mr", ""),
                approvalState = o.optString("ap", fallbackState).ifBlank { fallbackState },
                approvedBy = o.optString("ab", ""),
                approvedAt = o.optString("aa", ""),
                rejectedReason = o.optString("rr", ""),
                dossierChecklist = DossierChecklistState(
                    irnOrDispatchReady = dc?.optInt("ir", 0) == 1,
                    api598TestCert = dc?.optInt("ap", 0) == 1,
                    materialMtcBook = dc?.optInt("mt", 0) == 1,
                    ibrFormsAttached = dc?.optInt("ib", 0) == 1,
                    packingEwayReady = dc?.optInt("pk", 0) == 1
                )
            )
        }.getOrDefault(InvoiceGovernanceMeta(salesOrderRef = voucher.soOrPoNo, approvalState = fallbackState))
    }

    fun stripInvoiceGovernanceMeta(packingCratesJson: String?): String = stripTagLines(packingCratesJson, INVGOV_TAG)

    fun mergeInvoiceGovernanceMeta(packingCratesJson: String, meta: InvoiceGovernanceMeta): String {
        val cleanBase = stripInvoiceGovernanceMeta(packingCratesJson).ifBlank { "[]" }
        val psArr = JSONArray().apply { meta.pickedSerials.forEach { put(it) } }
        val dcObj = JSONObject()
            .put("ir", if (meta.dossierChecklist.irnOrDispatchReady) 1 else 0)
            .put("ap", if (meta.dossierChecklist.api598TestCert) 1 else 0)
            .put("mt", if (meta.dossierChecklist.materialMtcBook) 1 else 0)
            .put("ib", if (meta.dossierChecklist.ibrFormsAttached) 1 else 0)
            .put("pk", if (meta.dossierChecklist.packingEwayReady) 1 else 0)
        val tag = "$INVGOV_TAG" + JSONObject()
            .put("ps", psArr)
            .put("px", meta.invoicePrefix.take(24))
            .put("so", meta.salesOrderRef.take(32))
            .put("mr", meta.mrpRef.take(32))
            .put("ap", meta.approvalState)
            .put("ab", meta.approvedBy.take(32))
            .put("aa", meta.approvedAt.take(24))
            .put("rr", meta.rejectedReason.take(80))
            .put("dc", dcObj)
            .toString()
        return appendBoundedTag(cleanBase, tag, 15900)
    }

    // --- ENGINE A: GLOBAL MAKER-CHECKER & APPROVALS INBOX ---

    fun resolveTransactionApproval(
        strictMakerCheckerEnabled: Boolean,
        operatorMode: String, // "MAKER" | "APPROVER"
        actorName: String,
        nowStamp: String,
        highValueRequiresApproval: Boolean = false
    ): ApprovalDecision {
        val isMaker = operatorMode.equals("MAKER", ignoreCase = true)
        val needsHold = (strictMakerCheckerEnabled && isMaker) || (highValueRequiresApproval && isMaker)
        return if (needsHold) {
            ApprovalDecision(ApprovalStateValues.PENDING_APPROVAL, "", "")
        } else {
            ApprovalDecision(ApprovalStateValues.APPROVED, actorName.ifBlank { "Auto-Approved" }, nowStamp)
        }
    }

    fun buildApprovalsInboxItems(
        salesDocs: List<SalesDocRecord>,
        bomDefinitions: List<BomDefinitionRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        qcRecords: List<QcRecord>,
        financeVouchers: List<FinanceVoucherRecord>
    ): List<ApprovalInboxItem> {
        val out = mutableListOf<ApprovalInboxItem>()

        salesDocs.filter { it.docType == "SALES_ORDER" }.forEach { so ->
            val meta = parseSalesGovernanceMeta(so)
            if (so.status == "PENDING" || meta.approvalState == ApprovalStateValues.PENDING_APPROVAL || meta.approvalState == ApprovalStateValues.DRAFT) {
                out += ApprovalInboxItem(
                    id = so.id,
                    collectionName = "sales_docs",
                    category = "SALES_ORDER",
                    docNo = so.docNo,
                    docDate = so.docDate,
                    title = "Sales Order ${so.docNo} - ${so.customerName}",
                    subtitle = "${meta.subVoucherType}${if (meta.isIbrOrder) " (IBR)" else ""} | Delivery: ${so.deliveryDate.ifBlank { "-" }}",
                    salesOrderRef = so.docNo,
                    mrpRef = "",
                    statusLabel = meta.approvalState,
                    qtyOrAmountLabel = inrFmt(so.netAmount),
                    requestedBy = so.createdByName.ifBlank { "Sales" }
                )
            }
        }

        bomDefinitions.filter { it.drawingRev.trim().equals("MRP_RUN", true) }.forEach { mrp ->
            var approvalState = when (mrp.status) {
                "DRAFT" -> ApprovalStateValues.PENDING_APPROVAL
                "OBSOLETE" -> ApprovalStateValues.REJECTED
                else -> ApprovalStateValues.APPROVED
            }
            var soRef = ""
            var demandCount = 0
            runCatching {
                val wb = JSONObject(mrp.workbenchJson.ifBlank { "{}" })
                if (wb.optString("approvalState").isNotBlank()) approvalState = wb.optString("approvalState")
                soRef = wb.optString("soRefsSummary", "")
                demandCount = wb.optInt("plannedOrdersCount", 0)
            }
            if (approvalState == ApprovalStateValues.PENDING_APPROVAL || approvalState == ApprovalStateValues.DRAFT) {
                out += ApprovalInboxItem(
                    id = mrp.id,
                    collectionName = "bom_definitions",
                    category = "MRP_RUN",
                    docNo = mrp.drawingNo,
                    docDate = mrp.revisionDate,
                    title = "MRP Run ${mrp.drawingNo}",
                    subtitle = "Cut-off: ${mrp.parentItemCode.ifBlank { "-" }} | Planned Orders: $demandCount",
                    salesOrderRef = soRef,
                    mrpRef = mrp.drawingNo,
                    statusLabel = approvalState,
                    qtyOrAmountLabel = "$demandCount Planned Lines",
                    requestedBy = "Planner"
                )
            }
        }

        purchaseDocs.forEach { p ->
            val meta = parsePurchaseGovernanceMeta(p)
            if (p.status == "PENDING" && (p.docType == "PO" || p.docType == "INDENT")) {
                val amt = if (p.netAmount > 0.0) p.netAmount else p.orderQty * p.rate
                out += ApprovalInboxItem(
                    id = p.id,
                    collectionName = "purchase_orders",
                    category = "PURCHASE",
                    docNo = p.docNo,
                    docDate = p.docDate,
                    title = "${p.docType} ${p.docNo} - ${p.itemName}",
                    subtitle = "Party: ${p.partyName.ifBlank { "Pending" }} | Qty: ${p.orderQty} ${p.uom}",
                    salesOrderRef = meta.salesOrderRef,
                    mrpRef = meta.mrpRef,
                    statusLabel = if (meta.approvalState == ApprovalStateValues.APPROVED) ApprovalStateValues.PENDING_APPROVAL else meta.approvalState,
                    qtyOrAmountLabel = inrFmt(amt),
                    requestedBy = p.createdByName.ifBlank { "Procurement" }
                )
            }
        }

        storeTxns.forEach { t ->
            val wh = parseStoreWarehouseMeta(t)
            val isPending = t.status == "PENDING" || wh.approvalState == ApprovalStateValues.PENDING_APPROVAL
            if (!isPending) return@forEach
            if (t.txnType == "RM_ISSUE" && (wh.mrNo.isNotBlank() || t.status == "PENDING")) {
                out += ApprovalInboxItem(
                    id = t.id,
                    collectionName = "store_transactions",
                    category = "MR_MIV",
                    docNo = wh.mrNo.ifBlank { t.docNo },
                    docDate = t.txnDate,
                    title = "Material Request ${wh.mrNo.ifBlank { t.docNo }} - ${t.itemName}",
                    subtitle = "Issue to: ${t.issuedTo.ifBlank { wh.receiverType.ifBlank { "WIP" } }} | PRC: ${t.prcNo.ifBlank { "-" }}",
                    salesOrderRef = wh.salesOrderRef,
                    mrpRef = wh.mrpRef,
                    statusLabel = wh.approvalState,
                    qtyOrAmountLabel = "${t.qty} ${t.uom.ifBlank { "NOS" }}",
                    requestedBy = "Shop Floor"
                )
            } else if (t.txnType == "GRN" && wh.warehouseBucket == WarehouseBucket.QUARANTINE) {
                out += ApprovalInboxItem(
                    id = t.id,
                    collectionName = "store_transactions",
                    category = "GRN_IQC",
                    docNo = t.docNo,
                    docDate = t.txnDate,
                    title = "Quarantine GRN ${t.docNo} - ${t.itemName}",
                    subtitle = "Heat/Lot: ${t.heatBatchNo.ifBlank { "Pending" }} | Supplier: ${t.partyName}",
                    salesOrderRef = wh.salesOrderRef,
                    mrpRef = wh.mrpRef,
                    statusLabel = "IQC_HOLD",
                    qtyOrAmountLabel = "${t.qty} ${t.uom.ifBlank { "NOS" }}",
                    requestedBy = "Storekeeper"
                )
            }
        }

        outsourceChallans.forEach { ch ->
            val meta = parseOutsourceScoMeta(ch)
            if (ch.status == "PENDING" && meta.approvalState == ApprovalStateValues.PENDING_APPROVAL) {
                out += ApprovalInboxItem(
                    id = ch.id,
                    collectionName = "outsource_challans",
                    category = "SUBCONTRACT",
                    docNo = meta.scoNo.ifBlank { ch.challanNo },
                    docDate = ch.challanDate,
                    title = "Subcontract ${meta.scoNo.ifBlank { ch.challanNo }} - ${ch.processName}",
                    subtitle = "Vendor: ${ch.vendorName} | Item: ${ch.productName}",
                    salesOrderRef = meta.salesOrderRef,
                    mrpRef = meta.mrpRef,
                    statusLabel = meta.approvalState,
                    qtyOrAmountLabel = "${ch.challanQty} NOS",
                    requestedBy = "Outsource Desk"
                )
            }
        }

        qcRecords.forEach { qc ->
            var serialNo = ""
            var approvalState = if (qc.result == "PENDING") ApprovalStateValues.PENDING_APPROVAL else ApprovalStateValues.APPROVED
            var soRef = ""
            var mrpRef = ""
            runCatching {
                val d = JSONObject(qc.detailsJson.ifBlank { "{}" })
                serialNo = d.optString("serialNo", "")
                if (d.optString("approvalState").isNotBlank()) approvalState = d.optString("approvalState")
                soRef = d.optString("salesOrderRef", "")
                mrpRef = d.optString("mrpRef", "")
            }
            if (qc.result == "PENDING" || qc.result == "HOLD" || approvalState == ApprovalStateValues.PENDING_APPROVAL) {
                out += ApprovalInboxItem(
                    id = qc.id,
                    collectionName = "qc_records",
                    category = if (serialNo.isNotBlank()) "QC_SERIAL" else "GRN_IQC",
                    docNo = qc.reportNo,
                    docDate = qc.inspectionDate,
                    title = "${qc.testCategory} ${qc.reportNo}${if (serialNo.isNotBlank()) " ($serialNo)" else ""}",
                    subtitle = "${qc.productName} | Heat: ${qc.heatNo.ifBlank { "-" }} | Result: ${qc.result}",
                    salesOrderRef = soRef,
                    mrpRef = mrpRef,
                    statusLabel = if (qc.result == "HOLD") "IBR_IQC_HOLD" else approvalState,
                    qtyOrAmountLabel = "${qc.inspectedQty} NOS",
                    requestedBy = qc.inspectorName.ifBlank { "QA Lab" }
                )
            }
        }

        financeVouchers
            .filter { (it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE") && it.status != "CANCELLED" }
            .forEach { inv ->
                val meta = parseInvoiceGovernanceMeta(inv)
                if (meta.approvalState == ApprovalStateValues.PENDING_APPROVAL || meta.approvalState == ApprovalStateValues.DRAFT) {
                    out += ApprovalInboxItem(
                        id = inv.id,
                        collectionName = "finance_vouchers",
                        category = "SALES_INVOICE",
                        docNo = inv.voucherNo,
                        docDate = inv.voucherDate,
                        title = "Sales Invoice ${inv.voucherNo} - ${inv.partyName}",
                        subtitle = "Serials Picked: ${meta.pickedSerials.size} | SO: ${meta.salesOrderRef.ifBlank { inv.soOrPoNo.ifBlank { "-" } }}",
                        salesOrderRef = meta.salesOrderRef.ifBlank { inv.soOrPoNo },
                        mrpRef = meta.mrpRef,
                        statusLabel = meta.approvalState,
                        qtyOrAmountLabel = inrFmt(inv.netAmount),
                        requestedBy = "Accounts & Billing"
                    )
                }
            }

        return out
    }

    // --- ENGINE B: 7-WAREHOUSE LIVE INVENTORY LEDGER ---

    fun computeSevenWarehouseLedger(
        items: List<ItemRecord>,
        storeTxns: List<StoreTxnRecord>,
        prcOrders: List<PrcRecord>,
        outsourceChallans: List<OutsourceChallanRecord> = emptyList(),
        valveSerials: List<ValveSerialRecord> = emptyList(),
        financeVouchers: List<FinanceVoucherRecord> = emptyList()
    ): WarehouseSummaryTotals {
        val byWh = WarehouseBucket.entries.associateWith { 0.0 }.toMutableMap()
        val itemMap = items.associateBy { it.itemName.trim().lowercase(Locale.US) }
        val bucketMap = linkedMapOf<String, WarehouseStockRow>()

        fun addQty(
            itemName: String,
            warehouse: WarehouseBucket,
            heatBatchNo: String,
            salesOrderRef: String,
            deltaQty: Double,
            serialNote: String = "",
            transferNote: String = ""
        ) {
            val cleanName = itemName.trim()
            if (cleanName.isBlank() || abs(deltaQty) < 0.0001) return
            val item = itemMap[cleanName.lowercase(Locale.US)]
            val heat = heatBatchNo.trim().ifBlank { "GENERAL" }
            val so = salesOrderRef.trim()
            val key = "${cleanName.lowercase(Locale.US)}|${warehouse.id}|${heat.lowercase(Locale.US)}|${so.lowercase(Locale.US)}"
            val unitCost = item?.price ?: 0.0
            val existing = bucketMap[key]
            if (existing != null) {
                val nextQty = existing.qty + deltaQty
                val nextSerial = if (serialNote.isNotBlank() && !existing.serialSummary.contains(serialNote)) {
                    listOf(existing.serialSummary, serialNote).filter { it.isNotBlank() }.take(4).joinToString(", ")
                } else existing.serialSummary
                val nextTransfer = transferNote.ifBlank { existing.transferNote }
                bucketMap[key] = existing.copy(
                    qty = nextQty,
                    totalValue = max(0.0, nextQty) * existing.unitCost,
                    serialSummary = nextSerial,
                    transferNote = nextTransfer
                )
            } else {
                bucketMap[key] = WarehouseStockRow(
                    key = key,
                    itemName = cleanName,
                    itemType = item?.itemType ?: "RAW_MATERIAL",
                    uom = item?.uom?.ifBlank { "NOS" } ?: "NOS",
                    warehouse = warehouse,
                    heatBatchNo = heat,
                    salesOrderRef = so,
                    serialSummary = serialNote,
                    qty = deltaQty,
                    unitCost = unitCost,
                    totalValue = max(0.0, deltaQty) * unitCost,
                    transferNote = transferNote
                )
            }
        }

        val storeTouched = mutableSetOf<String>()
        storeTxns.forEach { t ->
            if (t.status == "REJECTED" || t.status == "CANCELLED") return@forEach
            val whMeta = parseStoreWarehouseMeta(t)
            val lines = StoreCatalog.parseStoreLineItems(t)
            val effLines = if (lines.isNotEmpty()) lines else if (t.itemName.isNotBlank()) {
                listOf(StoreLineItem(itemName = t.itemName, qty = t.qty, heatBatchNo = t.heatBatchNo))
            } else emptyList()

            effLines.forEach { ln ->
                val name = ln.itemName.trim()
                if (name.isBlank()) return@forEach
                if (t.txnType != "STOCK_ADJUSTMENT") {
                    storeTouched += name.lowercase(Locale.US)
                }
                val q = if (t.txnType == "STOCK_ADJUSTMENT") t.qty else if (ln.qty > 0.0) ln.qty else t.qty
                val heat = ln.heatBatchNo.ifBlank { t.heatBatchNo }.ifBlank { "GENERAL" }
                when (t.txnType) {
                    "OPENING_STOCK", "STOCK_VERIFICATION" -> {
                        val dest = if (whMeta.warehouseBucket == WarehouseBucket.QUARANTINE) WarehouseBucket.QUARANTINE else WarehouseBucket.RAW
                        addQty(name, dest, heat, whMeta.salesOrderRef, q)
                    }
                    "GRN" -> {
                        val isGrnSc = t.grnType.uppercase(Locale.US).contains("SUBCONTRACT") || whMeta.grnScNo.isNotBlank()
                        if (isGrnSc) {
                            val proc = whMeta.processedQty ?: (if (t.acceptedQty > 0.0) t.acceptedQty else q)
                            val unproc = whMeta.unprocessedQty ?: 0.0
                            val unprocStd = whMeta.unprocessedStdQty ?: 0.0
                            val scrap = whMeta.declaredScrapQty ?: t.scrapQty
                            val cut = whMeta.cutSampleQty ?: 0.0
                            if (whMeta.warehouseBucket == WarehouseBucket.SFG && t.status == "COMPLETED") {
                                addQty(name, WarehouseBucket.SFG, heat, whMeta.salesOrderRef, proc)
                            } else {
                                addQty(name, WarehouseBucket.QUARANTINE, heat, whMeta.salesOrderRef, proc)
                            }
                            if (unproc + unprocStd > 0.0) addQty(name, WarehouseBucket.RAW, heat, whMeta.salesOrderRef, unproc + unprocStd)
                            if (scrap + cut > 0.0) addQty(name, WarehouseBucket.REJECTION, heat, whMeta.salesOrderRef, scrap + cut)
                            addQty(name, WarehouseBucket.SUBCONTRACT_VENDOR, heat, whMeta.salesOrderRef, -(proc + unproc + unprocStd + scrap + cut))
                        } else {
                            val acc = t.acceptedQty.coerceAtLeast(0.0)
                            val rej = t.rejectedQty.coerceAtLeast(0.0)
                            val pendingQuar = max(0.0, q - acc - rej)
                            if (acc > 0.0) {
                                val dest = when (whMeta.warehouseBucket) {
                                    WarehouseBucket.SFG -> WarehouseBucket.SFG
                                    WarehouseBucket.FG -> WarehouseBucket.FG
                                    else -> WarehouseBucket.RAW
                                }
                                addQty(name, dest, heat, whMeta.salesOrderRef, acc)
                            }
                            if (pendingQuar > 0.0) addQty(name, WarehouseBucket.QUARANTINE, heat, whMeta.salesOrderRef, pendingQuar)
                            if (rej > 0.0) addQty(name, WarehouseBucket.REJECTION, heat, whMeta.salesOrderRef, rej)
                        }
                    }
                    "RM_ISSUE" -> if (t.status == "ISSUED" || t.status == "COMPLETED") {
                        val net = max(0.0, q - t.returnQty.coerceAtLeast(0.0))
                        val srcItem = itemMap[name.lowercase(Locale.US)]
                        val srcWh = if (srcItem?.itemType == "SEMI_FINISH") WarehouseBucket.SFG else WarehouseBucket.RAW
                        addQty(name, srcWh, heat, whMeta.salesOrderRef, -net)
                        val targetWh = if (whMeta.receiverType == "SUBCONTRACTOR") WarehouseBucket.SUBCONTRACT_VENDOR else WarehouseBucket.WIP
                        addQty(name, targetWh, heat, whMeta.salesOrderRef, net)
                    }
                    "OUT_CHALLAN" -> if (t.status in listOf("ISSUED", "PENDING_RETURN", "COMPLETED") && whMeta.mivNo.isBlank()) {
                        addQty(name, WarehouseBucket.WIP, heat, whMeta.salesOrderRef, -q)
                        addQty(name, WarehouseBucket.SUBCONTRACT_VENDOR, heat, whMeta.salesOrderRef, q)
                    }
                    "MANUAL_REJECTION" -> addQty(name, WarehouseBucket.REJECTION, heat, whMeta.salesOrderRef, q)
                    "STOCK_ADJUSTMENT" -> {
                        val tNote = listOfNotNull(
                            whMeta.transferToUnit.takeIf { it.isNotBlank() },
                            whMeta.transferAckBy.takeIf { it.isNotBlank() }?.let { "Ack: $it" }
                        ).joinToString(" • ")
                        addQty(name, whMeta.warehouseBucket, heat, whMeta.salesOrderRef, q, transferNote = tNote)
                    }
                }
            }
        }

        items.forEach { it ->
            val low = it.itemName.trim().lowercase(Locale.US)
            if (low !in storeTouched && it.stockQty > 0.0) {
                val defWh = when (it.itemType) {
                    "FINISH_GOODS" -> WarehouseBucket.FG
                    "SEMI_FINISH" -> WarehouseBucket.SFG
                    else -> WarehouseBucket.RAW
                }
                addQty(it.itemName, defWh, "OPENING-LOT", "", it.stockQty)
            }
            if (low !in storeTouched && it.pendingQcQty > 0.0) {
                addQty(it.itemName, WarehouseBucket.QUARANTINE, "IQC-PENDING", "", it.pendingQcQty)
            }
        }

        val serializedProducts = mutableSetOf<String>()
        valveSerials.forEach { s ->
            val sf7 = inferSf7FromSerial(s)
            if (sf7.warehouse == WarehouseBucket.DISPATCHED) return@forEach
            if (s.productName.isNotBlank()) serializedProducts += s.productName.trim().lowercase(Locale.US)
            val heat = listOf(s.bodyHeatNo, s.bonnetHeatNo).filter { it.isNotBlank() }.joinToString("/").ifBlank { "SERIALIZED" }
            addQty(s.productName.ifBlank { "Industrial Valve" }, sf7.warehouse, heat, sf7.salesOrderRef.ifBlank { s.soNo }, 1.0, s.serialNo)
        }

        prcOrders.filter { it.status == "IN_PROGRESS" || it.status == "PLANNING" }.forEach { prc ->
            if (prc.productName.trim().lowercase(Locale.US) in serializedProducts) return@forEach
            val wipRem = max(0.0, prc.qty - prc.completedQty - prc.rejectedQty)
            if (wipRem > 0.0) {
                addQty(prc.productName, WarehouseBucket.WIP, prc.heatNo.ifBlank { prc.batchNo.ifBlank { prc.prcNo } }, prc.soNo, wipRem)
            }
        }

        val rows = mutableListOf<WarehouseStockRow>()
        bucketMap.values.forEach { row ->
            val cleanQty = round(row.qty * 1000.0) / 1000.0
            if (cleanQty <= 0.0) return@forEach
            val finalRow = row.copy(qty = cleanQty, totalValue = cleanQty * row.unitCost)
            byWh[row.warehouse] = (byWh[row.warehouse] ?: 0.0) + cleanQty
            rows += finalRow
        }

        return WarehouseSummaryTotals(
            byWarehouse = byWh,
            rows = rows.sortedBy { it.itemName.lowercase(Locale.US) }
        )
    }

    fun generateLotHeatNumber(prefix: String = "HT", existingCount: Int = 0): String {
        val clean = prefix.filter { it.isLetterOrDigit() }.uppercase(Locale.US).take(6).ifBlank { "HT" }
        val ym = SimpleDateFormat("yyMM", Locale.US).format(Date())
        val seq = (existingCount + 1).toString().padStart(3, '0')
        return "$clean-$ym-$seq"
    }

    fun buildNextMrOrMivDocNo(prefix: String, fy: String, existingDocs: List<String>): String {
        val normPrefix = "$prefix/$fy/"
        var maxSeq = 0
        existingDocs.forEach { d ->
            val s = d.trim()
            if (s.uppercase(Locale.US).startsWith(normPrefix.uppercase(Locale.US))) {
                val tail = s.drop(normPrefix.length).filter { it.isDigit() }.toIntOrNull()
                if (tail != null && tail > maxSeq) maxSeq = tail
            }
        }
        return "$normPrefix${(maxSeq + 1).toString().padStart(3, '0')}"
    }

    // --- Export Crating & CMM Dimensional QC Additive Codecs ---

    private const val CRATE_TAG = "@CRATE::"

    fun parseExportCratingMeta(boxDetailsText: String?): ExportCratingMeta {
        val raw = extractTagLine(boxDetailsText, CRATE_TAG) ?: return ExportCratingMeta()
        return runCatching {
            val o = JSONObject(raw)
            ExportCratingMeta(
                ispm15Certified = o.optInt("ispm", 0) == 1 || o.optBoolean("ispm", false),
                moistureBarrierPoly = o.optInt("poly", 0) == 1 || o.optBoolean("poly", false),
                silicaGelPacked = o.optInt("sil", 0) == 1 || o.optBoolean("sil", false),
                dimensionsLwh = o.optString("dim", ""),
                shippingMarks = o.optString("mk", ""),
                exportBundleReady = o.optInt("exp", 0) == 1 || o.optBoolean("exp", false)
            )
        }.getOrDefault(ExportCratingMeta())
    }

    fun stripExportCratingMeta(boxDetailsText: String?): String = stripTagLines(boxDetailsText, CRATE_TAG)

    fun mergeExportCratingMeta(boxDetailsText: String, meta: ExportCratingMeta): String {
        val clean = stripExportCratingMeta(boxDetailsText)
        val tag = "$CRATE_TAG" + JSONObject()
            .put("ispm", if (meta.ispm15Certified) 1 else 0)
            .put("poly", if (meta.moistureBarrierPoly) 1 else 0)
            .put("sil", if (meta.silicaGelPacked) 1 else 0)
            .put("dim", meta.dimensionsLwh.take(40))
            .put("mk", meta.shippingMarks.take(80))
            .put("exp", if (meta.exportBundleReady) 1 else 0)
            .toString()
        return appendBoundedTag(clean, tag, 1480)
    }

    fun parseCmmCheckMeta(detailsJson: String?): CmmDimensionalCheckMeta {
        if (detailsJson.isNullOrBlank()) return CmmDimensionalCheckMeta()
        return runCatching {
            val root = JSONObject(detailsJson)
            val cmm = root.optJSONObject("cmm") ?: root
            val disp = cmm.optString("defectDisposition", root.optString("defectDisposition", "NONE")).uppercase(Locale.US)
            CmmDimensionalCheckMeta(
                flangeOdMm = cmm.optString("flangeOdMm", ""),
                pcdMm = cmm.optString("pcdMm", ""),
                boreIdMm = cmm.optString("boreIdMm", ""),
                faceToFaceMm = cmm.optString("faceToFaceMm", ""),
                surfaceFinishRa = cmm.optString("surfaceFinishRa", ""),
                tolerancePass = cmm.optBoolean("tolerancePass", true),
                testBenchStation = cmm.optString("testBenchStation", "Station-1 (API 598)"),
                gaugeCalStatus = cmm.optString("gaugeCalStatus", "VALID"),
                defectDisposition = if (disp in listOf("REWORK", "SCRAP", "USE_AS_IS")) disp else "NONE"
            )
        }.getOrDefault(CmmDimensionalCheckMeta())
    }

    fun mergeCmmCheckMeta(existingDetailsJson: String?, meta: CmmDimensionalCheckMeta): String {
        val base = runCatching {
            if (!existingDetailsJson.isNullOrBlank()) JSONObject(existingDetailsJson) else JSONObject()
        }.getOrDefault(JSONObject())
        val cmmObj = JSONObject()
            .put("flangeOdMm", meta.flangeOdMm.trim())
            .put("pcdMm", meta.pcdMm.trim())
            .put("boreIdMm", meta.boreIdMm.trim())
            .put("faceToFaceMm", meta.faceToFaceMm.trim())
            .put("surfaceFinishRa", meta.surfaceFinishRa.trim())
            .put("tolerancePass", meta.tolerancePass)
            .put("testBenchStation", meta.testBenchStation.trim())
            .put("gaugeCalStatus", meta.gaugeCalStatus.trim())
            .put("defectDisposition", meta.defectDisposition)
        base.put("cmm", cmmObj)
        return base.toString().take(15800)
    }
}

data class ExportCratingMeta(
    val ispm15Certified: Boolean = false,
    val moistureBarrierPoly: Boolean = false,
    val silicaGelPacked: Boolean = false,
    val dimensionsLwh: String = "",
    val shippingMarks: String = "",
    val exportBundleReady: Boolean = false
)

data class CmmDimensionalCheckMeta(
    val flangeOdMm: String = "",
    val pcdMm: String = "",
    val boreIdMm: String = "",
    val faceToFaceMm: String = "",
    val surfaceFinishRa: String = "",
    val tolerancePass: Boolean = true,
    val testBenchStation: String = "Station-1 (API 598)",
    val gaugeCalStatus: String = "VALID",
    val defectDisposition: String = "NONE" // NONE | REWORK | SCRAP | USE_AS_IS
)
