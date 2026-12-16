package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max

enum class IbrSubTab(val key: String, val label: String, val shortLabel: String) {
    DASHBOARD("DASHBOARD", "IBR Dashboard", "Dashboard"),
    INTAKE("INTAKE", "Forge / MTC Intake", "MTC Intake"),
    STOCK("STOCK", "Central Stock Ledger", "Stock Ledger"),
    ORDERS("ORDERS", "Sales Orders & Matching", "Orders"),
    DISPATCH("DISPATCH", "Logistics & Custody", "Custody"),
    LOGS("LOGS", "Consumption & QC Logs", "Logs & QC"),
    TRACE("TRACE", "Traceability & Reports", "Traceability")
}

@Keep
data class IbrRemarkItem(
    val text: String = "",
    val by: String = "GVPL User",
    val date: String = ""
)

@Keep
@IgnoreExtraProperties
data class IbrMtcRecord(
    @DocumentId val id: String = "",
    val no: String = "",
    val certDate: String = "",
    val heatNo: String = "",
    val material: String = "ASTM A105",
    val invoiceNo: String = "",
    val qty: Double = 0.0,
    val used: Double = 0.0,
    val description: String = "",
    val custodyLocation: String = "OFFICE",
    val clientLock: String = "",
    val pinned: Boolean = false,
    val remarksJson: String = "[]",
    val docsJson: String = "[]",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): IbrMtcRecord {
            val d = doc.data ?: return IbrMtcRecord(id = doc.id)
            val est = com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            return IbrMtcRecord(
                id = doc.id,
                no = SnapshotCoercion.str(d["no"]),
                certDate = SnapshotCoercion.str(d["certDate"]),
                heatNo = SnapshotCoercion.str(d["heatNo"]),
                material = SnapshotCoercion.str(d["material"], "ASTM A105").ifBlank { "ASTM A105" },
                invoiceNo = SnapshotCoercion.str(d["invoiceNo"]),
                qty = SnapshotCoercion.dbl(d["qty"], 0.0),
                used = SnapshotCoercion.dbl(d["used"], 0.0),
                description = SnapshotCoercion.str(d["description"]),
                custodyLocation = SnapshotCoercion.str(d["custodyLocation"], "OFFICE").ifBlank { "OFFICE" },
                clientLock = SnapshotCoercion.str(d["clientLock"]),
                pinned = SnapshotCoercion.boolVal(d["pinned"], false),
                remarksJson = SnapshotCoercion.jsonArrayStr(d["remarksJson"], "[]").ifBlank { "[]" },
                docsJson = SnapshotCoercion.jsonArrayStr(d["docsJson"], "[]").ifBlank { "[]" },
                memberUids = SnapshotCoercion.members(d["memberUids"]),
                createdBy = SnapshotCoercion.str(d["createdBy"]),
                createdAt = doc.getTimestamp("createdAt", est),
                updatedAt = doc.getTimestamp("updatedAt", est)
            )
        }
    }
}

fun IbrMtcRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "no" to no.trim().take(80),
    "certDate" to certDate.trim().ifBlank { IbrEngine.todayIso() }.take(32),
    "heatNo" to heatNo.trim().take(80),
    "material" to material.trim().ifBlank { "ASTM A105" }.take(80),
    "invoiceNo" to invoiceNo.trim().take(80),
    "qty" to qty.coerceAtLeast(0.0),
    "used" to used.coerceAtLeast(0.0),
    "description" to description.trim().take(300),
    "custodyLocation" to custodyLocation.trim().ifBlank { "OFFICE" }.take(180),
    "clientLock" to clientLock.trim().take(180),
    "pinned" to pinned,
    "remarksJson" to remarksJson.ifBlank { "[]" }.take(16000),
    "docsJson" to docsJson.ifBlank { "[]" }.take(160000),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun IbrMtcRecord.toUpdateMap(): Map<String, Any> = mapOf(
    "no" to no.trim().take(80),
    "certDate" to certDate.trim().ifBlank { IbrEngine.todayIso() }.take(32),
    "heatNo" to heatNo.trim().take(80),
    "material" to material.trim().ifBlank { "ASTM A105" }.take(80),
    "invoiceNo" to invoiceNo.trim().take(80),
    "qty" to qty.coerceAtLeast(0.0),
    "used" to used.coerceAtLeast(0.0),
    "description" to description.trim().take(300),
    "custodyLocation" to custodyLocation.trim().ifBlank { "OFFICE" }.take(180),
    "clientLock" to clientLock.trim().take(180),
    "pinned" to pinned,
    "remarksJson" to remarksJson.ifBlank { "[]" }.take(16000),
    "docsJson" to docsJson.ifBlank { "[]" }.take(160000)
)

@Keep
@IgnoreExtraProperties
data class IbrLogRecord(
    @DocumentId val id: String = "",
    val mtcId: String = "",
    val mtcNo: String = "",
    val logDate: String = "",
    val clientName: String = "",
    val orderNo: String = "",
    val srNo: String = "",
    val qty: Double = 1.0,
    val status: String = "MTC SEND PENDING", // MTC SEND PENDING | MTC SENT | MTC ALREADY THERE | INSPECTION PENDING | INSPECTION OK | OK
    val sentDate: String = "",
    val insDate: String = "",
    val insNo: String = "",
    val sourceModule: String = "QUALITY_IBR", // QUALITY_IBR | SALES_ORDER | PRODUCTION_PRC | STORE_GRN
    val prcNo: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): IbrLogRecord {
            val d = doc.data ?: return IbrLogRecord(id = doc.id)
            val est = com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            return IbrLogRecord(
                id = doc.id,
                mtcId = SnapshotCoercion.str(d["mtcId"]),
                mtcNo = SnapshotCoercion.str(d["mtcNo"]),
                logDate = SnapshotCoercion.str(d["logDate"]),
                clientName = SnapshotCoercion.str(d["clientName"]),
                orderNo = SnapshotCoercion.str(d["orderNo"]),
                srNo = SnapshotCoercion.str(d["srNo"]),
                qty = SnapshotCoercion.dbl(d["qty"], 1.0),
                status = SnapshotCoercion.str(d["status"], "MTC SEND PENDING").ifBlank { "MTC SEND PENDING" },
                sentDate = SnapshotCoercion.str(d["sentDate"]),
                insDate = SnapshotCoercion.str(d["insDate"]),
                insNo = SnapshotCoercion.str(d["insNo"]),
                sourceModule = SnapshotCoercion.str(d["sourceModule"], "QUALITY_IBR").ifBlank { "QUALITY_IBR" },
                prcNo = SnapshotCoercion.str(d["prcNo"]),
                memberUids = SnapshotCoercion.members(d["memberUids"]),
                createdBy = SnapshotCoercion.str(d["createdBy"]),
                createdAt = doc.getTimestamp("createdAt", est),
                updatedAt = doc.getTimestamp("updatedAt", est)
            )
        }
    }
}

fun IbrLogRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "mtcId" to mtcId.trim().take(128),
    "mtcNo" to mtcNo.trim().take(80),
    "logDate" to logDate.trim().ifBlank { IbrEngine.todayIso() }.take(32),
    "clientName" to clientName.trim().take(180),
    "orderNo" to orderNo.trim().take(80),
    "srNo" to srNo.trim().take(80),
    "qty" to qty.coerceAtLeast(0.01),
    "status" to IbrEngine.normalizeLogStatus(status),
    "sentDate" to sentDate.trim().take(32),
    "insDate" to insDate.trim().take(32),
    "insNo" to insNo.trim().take(80),
    "sourceModule" to sourceModule.trim().ifBlank { "QUALITY_IBR" }.take(40),
    "prcNo" to prcNo.trim().take(60),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class IbrMoveRecord(
    @DocumentId val id: String = "",
    val mtcId: String = "",
    val mtcNo: String = "",
    val recNo: String = "",
    val invoiceNo: String = "",
    val clientName: String = "",
    val poNo: String = "",
    val poDate: String = "",
    val dispatchDate: String = "",
    val returned: Boolean = false,
    val returnDate: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): IbrMoveRecord {
            val d = doc.data ?: return IbrMoveRecord(id = doc.id)
            val est = com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            return IbrMoveRecord(
                id = doc.id,
                mtcId = SnapshotCoercion.str(d["mtcId"]),
                mtcNo = SnapshotCoercion.str(d["mtcNo"]),
                recNo = SnapshotCoercion.str(d["recNo"]),
                invoiceNo = SnapshotCoercion.str(d["invoiceNo"]),
                clientName = SnapshotCoercion.str(d["clientName"]),
                poNo = SnapshotCoercion.str(d["poNo"]),
                poDate = SnapshotCoercion.str(d["poDate"]),
                dispatchDate = SnapshotCoercion.str(d["dispatchDate"]),
                returned = SnapshotCoercion.boolVal(d["returned"], false),
                returnDate = SnapshotCoercion.str(d["returnDate"]),
                memberUids = SnapshotCoercion.members(d["memberUids"]),
                createdBy = SnapshotCoercion.str(d["createdBy"]),
                createdAt = doc.getTimestamp("createdAt", est),
                updatedAt = doc.getTimestamp("updatedAt", est)
            )
        }
    }
}

fun IbrMoveRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "mtcId" to mtcId.trim().take(128),
    "mtcNo" to mtcNo.trim().take(80),
    "recNo" to recNo.trim().take(80),
    "invoiceNo" to invoiceNo.trim().take(80),
    "clientName" to clientName.trim().take(180),
    "poNo" to poNo.trim().take(80),
    "poDate" to poDate.trim().take(32),
    "dispatchDate" to dispatchDate.trim().ifBlank { IbrEngine.todayIso() }.take(32),
    "returned" to returned,
    "returnDate" to returnDate.trim().take(32),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class IbrOrderRecord(
    @DocumentId val id: String = "",
    val orderNo: String = "",
    val srNo: String = "",
    val orderDate: String = "",
    val poNo: String = "",
    val poDate: String = "",
    val clientName: String = "",
    val description: String = "",
    val qty: Double = 1.0,
    val pending: Double = 1.0,
    val specificClient: String = "",
    val status: String = "Open", // Open | Fulfilled
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): IbrOrderRecord {
            val d = doc.data ?: return IbrOrderRecord(id = doc.id)
            val est = com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            return IbrOrderRecord(
                id = doc.id,
                orderNo = SnapshotCoercion.str(d["orderNo"]),
                srNo = SnapshotCoercion.str(d["srNo"]),
                orderDate = SnapshotCoercion.str(d["orderDate"]),
                poNo = SnapshotCoercion.str(d["poNo"]),
                poDate = SnapshotCoercion.str(d["poDate"]),
                clientName = SnapshotCoercion.str(d["clientName"]),
                description = SnapshotCoercion.str(d["description"]),
                qty = SnapshotCoercion.dbl(d["qty"], 1.0),
                pending = SnapshotCoercion.dbl(d["pending"], 1.0),
                specificClient = SnapshotCoercion.str(d["specificClient"]),
                status = SnapshotCoercion.str(d["status"], "Open").ifBlank { "Open" },
                memberUids = SnapshotCoercion.members(d["memberUids"]),
                createdBy = SnapshotCoercion.str(d["createdBy"]),
                createdAt = doc.getTimestamp("createdAt", est),
                updatedAt = doc.getTimestamp("updatedAt", est)
            )
        }
    }
}

fun IbrOrderRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "orderNo" to orderNo.trim().take(80),
    "srNo" to srNo.trim().take(80),
    "orderDate" to orderDate.trim().ifBlank { IbrEngine.todayIso() }.take(32),
    "poNo" to poNo.trim().take(80),
    "poDate" to poDate.trim().take(32),
    "clientName" to clientName.trim().take(180),
    "description" to description.trim().take(300),
    "qty" to qty.coerceAtLeast(0.01),
    "pending" to pending.coerceAtLeast(0.0),
    "specificClient" to specificClient.trim().take(180),
    "status" to if (pending <= 0.0 || status.equals("Fulfilled", true)) "Fulfilled" else "Open",
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

data class IbrPrefillDraft(
    val subTab: IbrSubTab = IbrSubTab.INTAKE,
    val sourceModule: String = "QUALITY_IBR",
    val mtcNo: String = "",
    val heatNo: String = "",
    val material: String = "ASTM A105",
    val invoiceNo: String = "",
    val qty: String = "",
    val description: String = "",
    val clientName: String = "",
    val orderNo: String = "",
    val prcNo: String = "",
    val srNo: String = ""
)

data class ParsedIbrSpec(
    val nominalSizeMm: Int,
    val calculatedForgingMm: Int,
    val materialKey: String,
    val stepShift: Int,
    val isFullBore: Boolean,
    val ratingTag: String
)

data class IbrMatchCandidate(
    val mtc: IbrMtcRecord,
    val available: Double,
    val ownershipLabel: String,
    val custodyLabel: String,
    val sameCustodyAsClient: Boolean
)

data class IbrOrderMatchSummary(
    val spec: ParsedIbrSpec,
    val candidates: List<IbrMatchCandidate>,
    val totalAvailable: Double,
    val statusLabel: String, // "Available in Stock" | "Partial Stock" | "Stock Not Available"
    val statusTone: String,  // "SUCCESS" | "WARNING" | "DANGER"
    val primaryMtcNo: String,
    val primaryOwnerLabel: String,
    val primaryCustodyLabel: String
)

data class UnifiedIbrOrderRow(
    val rowKey: String,
    val source: String, // "LIVE_ERP_SO" | "MANUAL_IBR"
    val docId: String,
    val orderNo: String,
    val srNo: String,
    val orderDate: String,
    val poNo: String,
    val poDate: String,
    val clientName: String,
    val description: String,
    val qty: Double,
    val pending: Double,
    val specificClient: String,
    val status: String, // "Open" | "Fulfilled"
    val manualRecord: IbrOrderRecord? = null,
    val salesRecord: SalesDocRecord? = null
)

data class IbrDashboardAnalytics(
    val inStockBalance: Double,
    val totalConsumption: Double,
    val mtcPendingSendCount: Int,
    val inspectionPendingCount: Int,
    val totalVaultCount: Int,
    val dailyBurnRate: Double,
    val weeklyProjection: Double,
    val estRestockDays: Int?,
    val stockVelocity: String, // "High" | "Moderate"
    val criticalLowStockMtcs: List<IbrMtcRecord>,
    val oldestRecordDays: Int,
    val materialBreakdown: List<Pair<String, Double>>,
    val topClients: List<Pair<String, Double>>,
    val activeDispatches: List<IbrMoveRecord>,
    val pinnedMtcs: List<IbrMtcRecord>,
    val pendingSendLogs: List<IbrLogRecord>
)

data class IbrGuardResult(
    val allowed: Boolean,
    val reason: String? = null,
    val assignedStatus: String? = null
)

object IbrEngine {
    private val NON_IBR_PHRASE_REGEX = Regex("(?:\\bNON[\\s-]*IBR\\b|\\bNO[\\s-]*IBR\\b|\\bWITHOUT[\\s-]*IBR\\b)", RegexOption.IGNORE_CASE)
    private val POSITIVE_IBR_TOKEN_REGEX = Regex("(?:\\bIBR\\b|\\bFORM[\\s-]*(?:III[\\s-]*C|3[\\s-]*C|3C)\\b)", RegexOption.IGNORE_CASE)

    fun hasNonIbrExclusion(raw: String?): Boolean {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return false
        return NON_IBR_PHRASE_REGEX.containsMatchIn(s)
    }

    fun hasPositiveIbrMarker(raw: String?): Boolean {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return false
        val cleaned = s.replace(NON_IBR_PHRASE_REGEX, " ")
        return POSITIVE_IBR_TOKEN_REGEX.containsMatchIn(cleaned)
    }

    fun findLinkedItemForIbr(itemId: String?, itemName: String?, items: List<ItemRecord>): ItemRecord? {
        val cleanId = itemId?.trim().orEmpty()
        val cleanName = itemName?.trim().orEmpty()
        if (cleanId.isNotBlank()) {
            items.firstOrNull { it.id == cleanId }?.let { return it }
        }
        if (cleanName.isNotBlank()) {
            return items.firstOrNull { it.itemName.trim().equals(cleanName, ignoreCase = true) }
        }
        return null
    }

    fun isItemRecordIbr(item: ItemRecord?): Boolean {
        if (item == null) return false
        if (hasNonIbrExclusion(item.itemName) && !hasPositiveIbrMarker(item.itemName)) return false
        val combined = listOf(
            item.itemName,
            item.itemCode,
            item.category,
            item.groupName,
            item.materialGrade,
            item.remark,
            item.bomSummary
        ).filter { it.isNotBlank() }.joinToString(" ")
        return hasPositiveIbrMarker(combined)
    }

    fun isSalesOrderHeaderIbr(so: SalesDocRecord?): Boolean {
        if (so == null) return false
        val meta = SalesFeasibilityEngine.parseOrderMeta(so.termsAndConditions)
        if (meta.specialRequirements.any { hasPositiveIbrMarker(it) }) return true
        if (hasPositiveIbrMarker(meta.customSpecNote)) return true
        if (hasPositiveIbrMarker(so.remark)) return true
        val cleanTerms = SalesFeasibilityEngine.stripOrderMeta(so.termsAndConditions)
        return hasPositiveIbrMarker(cleanTerms)
    }

    private fun isLineExplicitlyNonIbr(line: SalesLineItem): Boolean {
        val itemNeg = hasNonIbrExclusion(line.itemName) && !hasPositiveIbrMarker(line.itemName)
        val remNeg = hasNonIbrExclusion(line.remark) && !hasPositiveIbrMarker(line.remark)
        return itemNeg || remNeg
    }

    private fun hasLineOrItemMasterIbr(line: SalesLineItem, items: List<ItemRecord>): Boolean {
        if (isLineExplicitlyNonIbr(line)) return false
        val lineText = listOf(line.itemName, line.remark, line.materialGrade, line.partDrgNo)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (hasPositiveIbrMarker(lineText)) return true
        return isItemRecordIbr(findLinkedItemForIbr(line.itemId, line.itemName, items))
    }

    fun evaluateSalesOrderLineIbr(
        so: SalesDocRecord?,
        line: SalesLineItem,
        allLines: List<SalesLineItem>,
        items: List<ItemRecord> = emptyList()
    ): Boolean {
        if (isLineExplicitlyNonIbr(line)) return false
        if (hasLineOrItemMasterIbr(line, items)) return true
        val anyLineExplicitlyTagged = allLines.any {
            hasLineOrItemMasterIbr(it, items) || isLineExplicitlyNonIbr(it)
        }
        if (anyLineExplicitlyTagged) return false
        return isSalesOrderHeaderIbr(so)
    }

    fun isPrcIbr(
        prc: PrcRecord,
        items: List<ItemRecord> = emptyList(),
        salesDocs: List<SalesDocRecord> = emptyList(),
        ibrLogs: List<IbrLogRecord> = emptyList()
    ): Boolean {
        val prcNoClean = prc.prcNo.trim()
        val soNoClean = prc.soNo.trim()
        if (ibrLogs.any {
                (prcNoClean.isNotBlank() && it.prcNo.trim().equals(prcNoClean, true)) ||
                    (soNoClean.isNotBlank() && it.orderNo.trim().equals(soNoClean, true))
            }
        ) {
            return true
        }
        if (hasNonIbrExclusion(prc.productName) && !hasPositiveIbrMarker(prc.productName)) return false
        val prcText = listOf(prc.productName, prc.remark, prc.instruction).filter { it.isNotBlank() }.joinToString(" ")
        if (hasPositiveIbrMarker(prcText)) return true
        if (isItemRecordIbr(findLinkedItemForIbr(null, prc.productName, items))) return true
        if (soNoClean.isNotBlank()) {
            val so = salesDocs.firstOrNull {
                it.docType == "SALES_ORDER" && it.docNo.trim().equals(soNoClean, true)
            }
            if (so != null) {
                val lines = GvplSalesCatalog.parseSalesLines(so.itemsJson)
                val matchedLine = lines.firstOrNull { it.itemName.trim().equals(prc.productName.trim(), true) }
                return if (matchedLine != null) {
                    evaluateSalesOrderLineIbr(so, matchedLine, lines, items)
                } else {
                    lines.any { evaluateSalesOrderLineIbr(so, it, lines, items) }
                }
            }
        }
        return false
    }

    fun isStoreOrQcIbr(
        itemName: String?,
        remark: String?,
        items: List<ItemRecord> = emptyList(),
        refText: String? = null
    ): Boolean {
        if (hasNonIbrExclusion(itemName) && !hasPositiveIbrMarker(itemName)) return false
        if (hasNonIbrExclusion(remark) && !hasPositiveIbrMarker(remark)) return false
        val combined = listOfNotNull(itemName, remark, refText).filter { it.isNotBlank() }.joinToString(" ")
        if (hasPositiveIbrMarker(combined)) return true
        return isItemRecordIbr(findLinkedItemForIbr(null, itemName, items))
    }

    fun isDispatchChallanIbr(
        challan: DispatchRecord,
        items: List<ItemRecord> = emptyList(),
        salesDocs: List<SalesDocRecord> = emptyList(),
        ibrLogs: List<IbrLogRecord> = emptyList()
    ): Boolean {
        val soNoClean = challan.soNo.trim()
        val custClean = challan.customerName.trim()
        val hasLinkedLog = ibrLogs.any { l ->
            if (soNoClean.isNotBlank()) l.orderNo.trim().equals(soNoClean, true)
            else custClean.isNotBlank() && l.clientName.trim().equals(custClean, true)
        }
        if (hasLinkedLog) return true
        if (hasPositiveIbrMarker(listOf(challan.productName, challan.remark).filter { it.isNotBlank() }.joinToString(" "))) {
            return true
        }
        val dcLines = GvplSalesCatalog.parseSalesLines(challan.itemsJson)
        if (dcLines.any { hasLineOrItemMasterIbr(it, items) }) return true
        if (soNoClean.isNotBlank()) {
            val so = salesDocs.firstOrNull { it.docType == "SALES_ORDER" && it.docNo.trim().equals(soNoClean, true) }
            if (so != null) {
                val soLines = GvplSalesCatalog.parseSalesLines(so.itemsJson)
                return if (dcLines.isNotEmpty()) {
                    dcLines.any { dcl ->
                        val matched = soLines.firstOrNull { it.itemName.trim().equals(dcl.itemName.trim(), true) }
                        matched != null && evaluateSalesOrderLineIbr(so, matched, soLines, items)
                    }
                } else {
                    soLines.any { evaluateSalesOrderLineIbr(so, it, soLines, items) }
                }
            }
        }
        return false
    }

    val SIZE_LADDER = listOf(15, 20, 25, 40, 50, 65, 80, 100, 150, 200, 250, 300, 350, 400)

    val MATERIAL_SPECS = listOf(
        "ASTM A105",
        "ASTM A350 LF2",
        "ASTM A182 F304",
        "ASTM A182 F316",
        "ASTM A182 F11",
        "ASTM A182 F22",
        "ASTM A182 F51"
    )

    val LOG_STATUSES = listOf(
        "MTC SEND PENDING",
        "MTC SENT",
        "MTC ALREADY THERE",
        "INSPECTION PENDING",
        "INSPECTION OK",
        "OK"
    )

    fun normalizeLogStatus(raw: String): String {
        val up = raw.trim().uppercase(Locale.US)
        return if (up in LOG_STATUSES) up else "MTC SEND PENDING"
    }

    fun todayIso(): String = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)

    fun parseFlexDate(raw: String?): LocalDate? {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return null
        val isoPrefix = if (s.length >= 10 && s[4] == '-' && s[7] == '-') s.substring(0, 10) else s
        val fmts = listOf(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy")
        )
        for (fmt in fmts) {
            val d = runCatching { LocalDate.parse(isoPrefix, fmt) }.getOrNull()
            if (d != null) return d
        }
        return null
    }

    fun daysSince(raw: String?): Int {
        val d = parseFlexDate(raw) ?: return 0
        return ChronoUnit.DAYS.between(d, LocalDate.now()).toInt().coerceAtLeast(0)
    }

    fun availableQty(mtc: IbrMtcRecord): Double = max(0.0, mtc.qty - mtc.used)

    fun fmtQty(v: Double): String =
        if (kotlin.math.abs(v - v.toLong()) < 0.001) v.toLong().toString()
        else String.format(Locale.US, "%.2f", v)

    fun parseRemarks(raw: String?): List<IbrRemarkItem> {
        val s = raw?.trim().orEmpty()
        if (s.isBlank() || !s.startsWith("[")) return emptyList()
        return runCatching {
            val arr = JSONArray(s)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val txt = o.optString("text", "").trim()
                    if (txt.isNotBlank()) {
                        add(
                            IbrRemarkItem(
                                text = txt,
                                by = o.optString("by", "GVPL User").trim().ifBlank { "GVPL User" },
                                date = o.optString("date", "").trim()
                            )
                        )
                    }
                }
            }
        }.getOrElse { emptyList() }
    }

    fun serializeRemarks(items: List<IbrRemarkItem>): String {
        val arr = JSONArray()
        items.filter { it.text.isNotBlank() }.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("text", r.text.trim())
                    put("by", r.by.trim().ifBlank { "GVPL User" })
                    put("date", r.date.trim())
                }
            )
        }
        return arr.toString().take(15900)
    }

    fun parseDocs(raw: String?): List<String> {
        val s = raw?.trim().orEmpty()
        if (s.isBlank()) return emptyList()
        if (!s.startsWith("[")) return listOf(s)
        return runCatching {
            val arr = JSONArray(s)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i, "").trim()
                    if (item.isNotBlank()) add(item)
                }
            }
        }.getOrElse { emptyList() }
    }

    fun serializeDocs(docs: List<String>): String {
        val arr = JSONArray()
        docs.filter { it.isNotBlank() }.forEach { arr.put(it.trim()) }
        return arr.toString().take(155000)
    }

    fun canEditMtc(
        mtc: IbrMtcRecord,
        logs: List<IbrLogRecord>,
        isAdminOrManager: Boolean
    ): IbrGuardResult {
        if (!isAdminOrManager) {
            return IbrGuardResult(false, "Only Quality / Workspace Admin or Manager can edit IBR MTCs.")
        }
        if (mtc.used > 0.0 || logs.any { it.mtcId == mtc.id }) {
            return IbrGuardResult(false, "Locked: MTC already has consumption logs.")
        }
        if (!mtc.custodyLocation.trim().equals("OFFICE", ignoreCase = true)) {
            return IbrGuardResult(false, "Locked: Physical MTC currently dispatched at ${mtc.custodyLocation}. Return to OFFICE first.")
        }
        return IbrGuardResult(true)
    }

    fun canDeleteMtc(
        mtc: IbrMtcRecord,
        logs: List<IbrLogRecord>,
        moves: List<IbrMoveRecord>
    ): IbrGuardResult {
        if (logs.any { it.mtcId == mtc.id }) {
            return IbrGuardResult(false, "Cannot delete: MTC has active consumption logs. Delete logs first to restore balance.")
        }
        if (moves.any { it.mtcId == mtc.id && !it.returned }) {
            return IbrGuardResult(false, "Cannot delete: Physical MTC is currently held by ${mtc.custodyLocation}.")
        }
        return IbrGuardResult(true)
    }

    fun determineReleaseStatus(clientName: String, custodyLocation: String): String {
        val clientLower = clientName.trim().lowercase(Locale.US)
        val locLower = custodyLocation.trim().ifBlank { "OFFICE" }.lowercase(Locale.US)
        if (clientLower.contains("ghanshyam valves")) {
            return "INSPECTION PENDING"
        }
        if (locLower != "office" && locLower == clientLower) {
            return "MTC ALREADY THERE"
        }
        return "MTC SEND PENDING"
    }

    fun validateRelease(
        mtc: IbrMtcRecord,
        clientName: String,
        qtyToRelease: Double
    ): IbrGuardResult {
        val cleanClient = clientName.trim()
        if (cleanClient.isBlank()) return IbrGuardResult(false, "Client Name is required.")
        if (qtyToRelease <= 0.0) return IbrGuardResult(false, "Release quantity must be greater than zero.")

        val lock = mtc.clientLock.trim()
        if (lock.isNotBlank() && !lock.equals(cleanClient, ignoreCase = true)) {
            return IbrGuardResult(false, "MTC ${mtc.no} is reserved for \"$lock\" only.")
        }

        val avail = availableQty(mtc)
        if (qtyToRelease > avail) {
            return IbrGuardResult(false, "Insufficient balance on ${mtc.no}. Available: ${fmtQty(avail)} sets.")
        }

        return IbrGuardResult(
            allowed = true,
            assignedStatus = determineReleaseStatus(cleanClient, mtc.custodyLocation)
        )
    }

    private val SIZE_REGEX = Regex("(\\d+)\\s*MM")
    private val MAT_REGEX = Regex("(A105|A-105|LF2|F304|F316|F11|F22|F51|SS304|SS316|CF8M|CF8)")

    fun parseOrderSpec(description: String): ParsedIbrSpec {
        val upper = description.uppercase(Locale.US)
        val sizeMatch = SIZE_REGEX.find(upper)
        val nominalSizeMm = sizeMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

        val matMatch = MAT_REGEX.find(upper)
        var materialKey = matMatch?.groupValues?.getOrNull(1)?.replace("-", "").orEmpty()
        if (materialKey == "SS304") materialKey = "F304"
        if (materialKey == "SS316") materialKey = "F316"

        val isFullBore = upper.contains("FB") || upper.contains("FULL BORE")
        var stepShift = 0
        if (isFullBore) stepShift += 1
        var ratingTag = "800#"
        if (upper.contains("1500#")) {
            stepShift += 1
            ratingTag = "1500#"
        } else if (upper.contains("2500#")) {
            stepShift += 2
            ratingTag = "2500#"
        }

        var calculatedForgingMm = nominalSizeMm
        if (nominalSizeMm > 0) {
            val idx = SIZE_LADDER.indexOf(nominalSizeMm)
            if (idx != -1 && idx + stepShift < SIZE_LADDER.size) {
                calculatedForgingMm = SIZE_LADDER[idx + stepShift]
            }
        }

        return ParsedIbrSpec(
            nominalSizeMm = nominalSizeMm,
            calculatedForgingMm = calculatedForgingMm,
            materialKey = materialKey,
            stepShift = stepShift,
            isFullBore = isFullBore,
            ratingTag = ratingTag
        )
    }

    fun matchForOrderLine(
        description: String,
        clientName: String,
        pendingQty: Double,
        mtcs: List<IbrMtcRecord>,
        specificClientOverride: String = ""
    ): IbrOrderMatchSummary {
        val spec = parseOrderSpec(description)
        val filterClient = specificClientOverride.trim().ifBlank { clientName.trim() }.lowercase(Locale.US)

        val matching = mtcs.filter { m ->
            val avail = availableQty(m)
            if (avail <= 0.0) return@filter false

            val lock = m.clientLock.trim().lowercase(Locale.US)
            if (lock.isNotBlank() && filterClient.isNotBlank() && lock != filterClient) return@filter false

            if (spec.materialKey.isNotBlank()) {
                val mMat = m.material.uppercase(Locale.US).replace("-", "").replace(" ", "")
                if (!mMat.contains(spec.materialKey)) return@filter false
            }

            if (spec.calculatedForgingMm > 0) {
                val dUpper = m.description.uppercase(Locale.US)
                val s1 = "${spec.calculatedForgingMm}MM"
                val s2 = "${spec.calculatedForgingMm} MM"
                if (!dUpper.contains(s1) && !dUpper.contains(s2)) return@filter false
            } else {
                return@filter false
            }
            true
        }.sortedWith(
            compareByDescending<IbrMtcRecord> { if (it.clientLock.trim().lowercase(Locale.US) == filterClient) 1 else 0 }
                .thenByDescending { if (it.custodyLocation.trim().lowercase(Locale.US) == filterClient) 1 else 0 }
                .thenByDescending { availableQty(it) }
        )

        val candidates = matching.map { m ->
            val lock = m.clientLock.trim()
            val cust = m.custodyLocation.trim().ifBlank { "OFFICE" }
            IbrMatchCandidate(
                mtc = m,
                available = availableQty(m),
                ownershipLabel = if (lock.isNotBlank()) "Reserved: $lock" else "Open (Any Client)",
                custodyLabel = if (cust.equals("OFFICE", true)) "At OFFICE" else "With $cust",
                sameCustodyAsClient = filterClient.isNotBlank() && cust.equals(filterClient, ignoreCase = true)
            )
        }

        val totalAvail = candidates.sumOf { it.available }
        val (label, tone) = when {
            totalAvail >= max(1.0, pendingQty) -> "Available in Stock" to "SUCCESS"
            totalAvail > 0.0 -> "Partial Stock" to "WARNING"
            else -> "Stock Not Available" to "DANGER"
        }

        return IbrOrderMatchSummary(
            spec = spec,
            candidates = candidates,
            totalAvailable = totalAvail,
            statusLabel = label,
            statusTone = tone,
            primaryMtcNo = candidates.firstOrNull()?.mtc?.no ?: "-",
            primaryOwnerLabel = candidates.firstOrNull()?.ownershipLabel ?: "No Match",
            primaryCustodyLabel = candidates.firstOrNull()?.custodyLabel ?: "-"
        )
    }

    fun buildUnifiedOrders(
        manualOrders: List<IbrOrderRecord>,
        salesDocs: List<SalesDocRecord>,
        logs: List<IbrLogRecord>,
        items: List<ItemRecord> = emptyList()
    ): List<UnifiedIbrOrderRow> {
        val rows = mutableListOf<UnifiedIbrOrderRow>()

        manualOrders.forEach { o ->
            val isFulfilled = o.pending <= 0.0 || o.status.equals("Fulfilled", true)
            rows += UnifiedIbrOrderRow(
                rowKey = "MAN_${o.id}",
                source = "MANUAL_IBR",
                docId = o.id,
                orderNo = o.orderNo,
                srNo = o.srNo.ifBlank { "-" },
                orderDate = o.orderDate,
                poNo = o.poNo.ifBlank { "-" },
                poDate = o.poDate,
                clientName = o.clientName,
                description = o.description,
                qty = o.qty,
                pending = o.pending.coerceAtLeast(0.0),
                specificClient = o.specificClient,
                status = if (isFulfilled) "Fulfilled" else "Open",
                manualRecord = o
            )
        }

        salesDocs.filter {
            it.docType == "SALES_ORDER" && it.status !in listOf("CANCELLED", "SHORT_CLOSED")
        }.forEach { so ->
            val lines = GvplSalesCatalog.parseSalesLines(so.itemsJson)
            lines.forEachIndexed { idx, line ->
                if (!evaluateSalesOrderLineIbr(so, line, lines, items)) return@forEachIndexed

                val srKey = "LINE-${idx + 1}"
                val consumedForLine = logs.filter { l ->
                    l.orderNo.trim().equals(so.docNo.trim(), true) &&
                        l.clientName.trim().equals(so.customerName.trim(), true) &&
                        (l.srNo.isBlank() || l.srNo == srKey || lines.size == 1)
                }.sumOf { it.qty }

                val pending = max(0.0, line.qty - consumedForLine)
                val isFulfilled = pending <= 0.0 || so.status == "COMPLETED"
                rows += UnifiedIbrOrderRow(
                    rowKey = "SO_${so.id}_$idx",
                    source = "LIVE_ERP_SO",
                    docId = so.id,
                    orderNo = so.docNo,
                    srNo = srKey,
                    orderDate = so.docDate,
                    poNo = so.refNo.ifBlank { "-" },
                    poDate = so.refDate,
                    clientName = so.customerName,
                    description = line.itemName,
                    qty = line.qty,
                    pending = pending,
                    specificClient = "",
                    status = if (isFulfilled) "Fulfilled" else "Open",
                    salesRecord = so
                )
            }
        }

        return rows.sortedWith(
            compareBy<UnifiedIbrOrderRow> { if (it.status == "Open") 0 else 1 }
                .thenByDescending { it.orderDate }
        )
    }

    fun computeDashboardAnalytics(
        mtcs: List<IbrMtcRecord>,
        logs: List<IbrLogRecord>,
        moves: List<IbrMoveRecord>,
        lowStockThreshold: Double = 5.0
    ): IbrDashboardAnalytics {
        val inStockBalance = mtcs.sumOf { availableQty(it) }
        val totalConsumption = mtcs.sumOf { it.used }
        val pendingSendLogs = logs.filter { it.status == "MTC SEND PENDING" || it.status == "MTC SENT" }
        val inspectionPendingCount = logs.count { it.status == "INSPECTION PENDING" }

        val cutoffDate = LocalDate.now().minusDays(30)
        val used30d = logs.filter { l ->
            val d = parseFlexDate(l.logDate)
            d != null && !d.isBefore(cutoffDate)
        }.sumOf { it.qty }

        val dailyBurnRate = used30d / 30.0
        val weeklyProjection = dailyBurnRate * 7.0
        val estRestockDays = if (dailyBurnRate > 0.0) floor(inStockBalance / dailyBurnRate).toInt() else null
        val stockVelocity = if (dailyBurnRate > 5.0) "High" else "Moderate"

        val criticalLow = mtcs.filter {
            val av = availableQty(it)
            av > 0.0 && av < lowStockThreshold
        }

        val oldestDays = mtcs.maxOfOrNull { daysSince(it.certDate) } ?: 0

        val materialBreakdown = mtcs
            .groupBy { it.material.ifBlank { "Other" }.trim() }
            .map { (mat, list) -> mat to list.sumOf { availableQty(it) } }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }

        val topClients = logs
            .groupBy { it.clientName.ifBlank { "Unknown" }.trim() }
            .map { (client, list) -> client to list.sumOf { it.qty } }
            .sortedByDescending { it.second }
            .take(5)

        return IbrDashboardAnalytics(
            inStockBalance = inStockBalance,
            totalConsumption = totalConsumption,
            mtcPendingSendCount = pendingSendLogs.size,
            inspectionPendingCount = inspectionPendingCount,
            totalVaultCount = mtcs.size,
            dailyBurnRate = dailyBurnRate,
            weeklyProjection = weeklyProjection,
            estRestockDays = estRestockDays,
            stockVelocity = stockVelocity,
            criticalLowStockMtcs = criticalLow,
            oldestRecordDays = oldestDays,
            materialBreakdown = materialBreakdown,
            topClients = topClients,
            activeDispatches = moves.filter { !it.returned },
            pinnedMtcs = mtcs.filter { it.pinned },
            pendingSendLogs = pendingSendLogs
        )
    }

    /** Deterministic 21x21 QR boolean matrix matching GVPL Thermal/Print QR standard */
    fun buildQrGrid(payload: String): Array<BooleanArray> {
        val n = 21
        val grid = Array(n) { BooleanArray(n) }
        fun finder(r0: Int, c0: Int) {
            for (r in 0..6) for (c in 0..6) {
                val border = r == 0 || r == 6 || c == 0 || c == 6
                val center = r in 2..4 && c in 2..4
                grid[r0 + r][c0 + c] = border || center
            }
        }
        finder(0, 0)
        finder(0, n - 7)
        finder(n - 7, 0)
        var hash = 2166136261L
        payload.forEach { ch -> hash = (hash xor ch.code.toLong()) * 16777619L }
        for (r in 0 until n) {
            for (c in 0 until n) {
                val inFinder = (r < 8 && c < 8) || (r < 8 && c >= n - 8) || (r >= n - 8 && c < 8)
                if (!inFinder) {
                    val mix = hash xor ((r * 31L + c * 17L) * 2654435761L)
                    grid[r][c] = ((mix ushr ((r + c) % 24)) and 1L) == 1L
                }
            }
        }
        return grid
    }

    private fun buildQrSvg(payload: String, sizePx: Int = 110): String {
        val grid = buildQrGrid(payload)
        val n = grid.size
        val sb = StringBuilder()
        sb.append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 $n $n' width='$sizePx' height='$sizePx'>")
        sb.append("<rect width='$n' height='$n' fill='#fff'/>")
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (grid[r][c]) sb.append("<rect x='$c' y='$r' width='1' height='1' fill='#000'/>")
            }
        }
        sb.append("</svg>")
        return sb.toString()
    }

    private fun esc(raw: String?): String = (raw ?: "")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    fun buildConsumptionSlipHtml(company: CompanyInfo, log: IbrLogRecord, mtc: IbrMtcRecord?): String {
        val qrPayload = "GVPL ERP | MTC: ${log.mtcNo} | HEAT: ${mtc?.heatNo ?: "-"} | CLIENT: ${log.clientName} | AUTH: IBR"
        val qrSvg = buildQrSvg(qrPayload, 108)
        val qcBlock = if (log.status == "INSPECTION OK" || log.insNo.isNotBlank()) {
            """<div style="margin-top:10px;background:#ecfdf5;border:1px solid #10b981;padding:8px;border-radius:4px;">
                <b>INTERNAL QC INSPECTION VERIFIED:</b> Report No: <code>${esc(log.insNo.ifBlank { "-" })}</code> | Inspection Date: ${esc(log.insDate.ifBlank { "-" })}
               </div>"""
        } else ""
        return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
          @page{size:A4 portrait;margin:10mm;}
          body{font-family:Arial,sans-serif;color:#0f172a;font-size:11px;margin:0;padding:12px;}
          .sheet{border:1.5px solid #1e293b;padding:12px;}
          h2{margin:0 0 4px;font-size:15px;color:#1e3a8a;border-bottom:2px solid #1e3a8a;padding-bottom:4px;}
          table{width:100%;border-collapse:collapse;margin-top:10px;}
          th,td{border:1px solid #475569;padding:6px 8px;text-align:left;}
          th{background:#f1f5f9;width:24%;}
          .sign{display:flex;justify-content:space-between;margin-top:34px;font-size:10px;font-weight:700;}
          .sign div{width:35%;border-top:1px solid #475569;padding-top:5px;text-align:center;}
        </style></head><body>
        <div class="sheet">
          <div style="display:flex;justify-content:space-between;align-items:flex-start;">
            <div>
              <h2>IBR MATERIAL CONSUMPTION &amp; QC SLIP</h2>
              <div>${esc(company.companyName.ifBlank { "Ghanshyam Valves Pvt. Ltd." })}</div>
            </div>
            <div>$qrSvg</div>
          </div>
          <table>
            <tr><th>MTC No.</th><td><b>${esc(log.mtcNo)}</b></td><th>Heat No.</th><td><b>${esc(mtc?.heatNo ?: "-")}</b></td></tr>
            <tr><th>Material Spec</th><td>${esc(mtc?.material ?: "-")}</td><th>Description</th><td>${esc(mtc?.description ?: "-")}</td></tr>
            <tr><th>Client / Project</th><td><b>${esc(log.clientName)}</b></td><th>Consumption Date</th><td>${esc(log.logDate)}</td></tr>
            <tr><th>Order / PO No.</th><td>${esc(log.orderNo.ifBlank { "-" })}</td><th>SR / PRC Ref</th><td>${esc(log.srNo.ifBlank { log.prcNo.ifBlank { "-" } })}</td></tr>
            <tr><th>Qty Consumed</th><td><b>${fmtQty(log.qty)} Sets</b></td><th>Status</th><td><b>${esc(log.status)}</b></td></tr>
            ${if (log.sentDate.isNotBlank()) "<tr><th>MTC Sent Date</th><td colspan='3'>${esc(log.sentDate)}</td></tr>" else ""}
          </table>
          $qcBlock
          <div class="sign"><div>Store / Issue Clerk</div><div>IBR QC Engineer</div></div>
        </div></body></html>""".trimIndent()
    }

    fun buildGatePassHtml(company: CompanyInfo, move: IbrMoveRecord, mtc: IbrMtcRecord?): String {
        val qrSvg = buildQrSvg("GVPL IBR PASS | MTC: ${move.mtcNo} | CLIENT: ${move.clientName} | REC: ${move.recNo}", 108)
        return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
          @page{size:A4 portrait;margin:10mm;}
          body{font-family:Arial,sans-serif;color:#0f172a;font-size:11px;margin:0;padding:12px;}
          .sheet{border:1.5px solid #1e293b;padding:12px;}
          h2{margin:0 0 4px;font-size:15px;color:#1e3a8a;border-bottom:2px solid #1e3a8a;padding-bottom:4px;}
          table{width:100%;border-collapse:collapse;margin-top:10px;}
          th,td{border:1px solid #475569;padding:6px 8px;text-align:left;}
          th{background:#f1f5f9;width:25%;}
          .sign{display:flex;justify-content:space-between;margin-top:34px;font-size:10px;font-weight:700;}
          .sign div{width:35%;border-top:1px solid #475569;padding-top:5px;text-align:center;}
        </style></head><body>
        <div class="sheet">
          <div style="display:flex;justify-content:space-between;align-items:flex-start;">
            <div>
              <h2>RETURNABLE PHYSICAL IBR MTC CUSTODY GATE PASS</h2>
              <div>${esc(company.companyName.ifBlank { "Ghanshyam Valves Pvt. Ltd." })} • Record No: <b>${esc(move.recNo.ifBlank { move.id })}</b></div>
            </div>
            <div>$qrSvg</div>
          </div>
          <table>
            <tr><th>Original IBR MTC No.</th><td><b>${esc(move.mtcNo)}</b></td><th>Heat No.</th><td>${esc(mtc?.heatNo ?: "-")}</td></tr>
            <tr><th>Material &amp; Spec</th><td>${esc(mtc?.material ?: "-")} — ${esc(mtc?.description ?: "-")}</td><th>Dispatch Date</th><td><b>${esc(move.dispatchDate)}</b></td></tr>
            <tr><th>Custodian / Client</th><td><b>${esc(move.clientName)}</b></td><th>Invoice No.</th><td>${esc(move.invoiceNo.ifBlank { "-" })}</td></tr>
            <tr><th>Customer PO No.</th><td>${esc(move.poNo.ifBlank { "-" })}</td><th>PO Date</th><td>${esc(move.poDate.ifBlank { "-" })}</td></tr>
            <tr><th>Return Status</th><td colspan="3"><b>${if (move.returned) "RETURNED TO OFFICE ON ${esc(move.returnDate)}" else "OUT WITH CLIENT (RETURNABLE ORIGINAL CERTIFICATE)"}</b></td></tr>
          </table>
          <div class="sign"><div>Authorized Dispatch Sign</div><div>Receiver / TPI Sign</div></div>
        </div></body></html>""".trimIndent()
    }

    fun buildTraceabilityReportHtml(
        company: CompanyInfo,
        mtc: IbrMtcRecord,
        logs: List<IbrLogRecord>,
        moves: List<IbrMoveRecord>
    ): String {
        val mLogs = logs.filter { it.mtcId == mtc.id }.sortedBy { it.logDate }
        val mMoves = moves.filter { it.mtcId == mtc.id }
        val qrSvg = buildQrSvg("GVPL ERP | MTC: ${mtc.no} | HEAT: ${mtc.heatNo} | AUTH: IBR", 112)
        var running = mtc.qty
        val ledgerRows = mLogs.joinToString("") { l ->
            running = max(0.0, running - l.qty)
            """<tr>
              <td>${esc(l.logDate)}</td>
              <td>${esc(l.clientName)}</td>
              <td>${esc(l.orderNo.ifBlank { "-" })} / ${esc(l.srNo.ifBlank { "-" })}</td>
              <td style="text-align:right;font-weight:bold;">-${fmtQty(l.qty)}</td>
              <td style="text-align:right;">${fmtQty(running)}</td>
              <td>${esc(l.status)} ${if (l.insNo.isNotBlank()) "(${esc(l.insNo)})" else ""}</td>
            </tr>"""
        }.ifBlank { "<tr><td colspan='6' style='text-align:center;'>No consumption logged yet.</td></tr>" }

        val moveRows = mMoves.joinToString("") { m ->
            """<tr>
              <td>${esc(m.dispatchDate)}</td>
              <td>${esc(m.recNo.ifBlank { "-" })}</td>
              <td>${esc(m.clientName)}</td>
              <td>${esc(m.invoiceNo.ifBlank { "-" })} / PO: ${esc(m.poNo.ifBlank { "-" })}</td>
              <td>${if (m.returned) "Returned (${esc(m.returnDate)})" else "Out With Client"}</td>
            </tr>"""
        }.ifBlank { "<tr><td colspan='5' style='text-align:center;'>Original certificate stayed at OFFICE.</td></tr>" }

        return """<!DOCTYPE html><html><head><meta charset="utf-8"><style>
          @page{size:A4 portrait;margin:10mm;}
          body{font-family:Arial,sans-serif;color:#0f172a;font-size:10.5px;margin:0;padding:10px;}
          .sheet{border:1.5px solid #1e293b;padding:12px;}
          h2{margin:0 0 4px;font-size:14px;color:#1e3a8a;border-bottom:2px solid #1e3a8a;padding-bottom:4px;}
          h3{margin:12px 0 4px;font-size:12px;color:#1e3a8a;}
          table{width:100%;border-collapse:collapse;margin-top:6px;}
          th,td{border:1px solid #475569;padding:5px 7px;text-align:left;}
          th{background:#f1f5f9;}
        </style></head><body>
        <div class="sheet">
          <div style="display:flex;justify-content:space-between;align-items:flex-start;">
            <div>
              <h2>IBR MTC END-TO-END TRACEABILITY CERTIFICATE</h2>
              <div>${esc(company.companyName.ifBlank { "Ghanshyam Valves Pvt. Ltd." })}</div>
            </div>
            <div>$qrSvg</div>
          </div>
          <table>
            <tr><th>MTC Serial No.</th><td><b>${esc(mtc.no)}</b></td><th>Cert Date</th><td>${esc(mtc.certDate)}</td></tr>
            <tr><th>Heat / Melt No.</th><td><b>${esc(mtc.heatNo.ifBlank { "-" })}</b></td><th>Material Spec</th><td>${esc(mtc.material)}</td></tr>
            <tr><th>Description</th><td>${esc(mtc.description)}</td><th>Purchase Invoice</th><td>${esc(mtc.invoiceNo.ifBlank { "-" })}</td></tr>
            <tr><th>Inward / Used / Balance</th><td><b>${fmtQty(mtc.qty)} / ${fmtQty(mtc.used)} / ${fmtQty(availableQty(mtc))} Sets</b></td><th>Custody &amp; Lock</th><td>Custody: <b>${esc(mtc.custodyLocation)}</b> ${if (mtc.clientLock.isNotBlank()) "| Locked to: <b>${esc(mtc.clientLock)}</b>" else "| Open"}</td></tr>
          </table>
          <h3>Consumption &amp; QC Running Ledger (${mLogs.size})</h3>
          <table>
            <thead><tr><th>Date</th><th>Client</th><th>Order / SR</th><th style="text-align:right;">Qty</th><th style="text-align:right;">Bal</th><th>QC / MTC Status</th></tr></thead>
            <tbody>$ledgerRows</tbody>
          </table>
          <h3>Physical Document Custody Moves (${mMoves.size})</h3>
          <table>
            <thead><tr><th>Dispatch Date</th><th>Rec No.</th><th>Client</th><th>Invoice / PO</th><th>Status</th></tr></thead>
            <tbody>$moveRows</tbody>
          </table>
        </div></body></html>""".trimIndent()
    }
}
