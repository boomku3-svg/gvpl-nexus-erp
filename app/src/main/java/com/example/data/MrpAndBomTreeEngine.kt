package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class MultiLevelBomHeaderMeta(
    val bomNumber: String = "BOM-NEW",
    val bomType: String = "MAIN_VALVE", // MAIN_VALVE | SUB_ASSEMBLY | MACHINING
    val effectiveFromDate: String = "",
    val effectiveToDate: String = "",
    val gadRef: String = "",
    val qapRef: String = "",
    val leadTimeDays: Int = 7
)

data class MultiLevelBomStep(
    val seq: Int = 1,
    val processNo: String = "OP-01",
    val processName: String = "",
    val workCenter: String = "In-House Machine Shop",
    val executionType: String = "INSIDE", // INSIDE | SUBCONTRACT
    val requiresQcInspection: Boolean = false,
    val leadTimeDays: Int = 1,
    val processCost: Double = 0.0
)

data class BomTreeNode(
    val nodeId: String,
    val level: Int,
    val itemName: String,
    val partCode: String,
    val componentType: String,
    val procurementType: String, // MANUFACTURE | PURCHASE
    val qtyPerParent: Double,
    val cumulativeQty: Double,
    val uom: String,
    val unitCost: Double,
    val stageUsed: String,
    val executionType: String, // INSIDE | SUBCONTRACT | PURCHASE
    val childBomId: String,
    val childBomNo: String,
    val leadTimeDays: Int,
    val isCycle: Boolean,
    val children: List<BomTreeNode>
)

data class MrpDemandLine(
    val soId: String,
    val soNo: String,
    val soDate: String,
    val customerName: String,
    val deliveryDate: String,
    val isIbrOrder: Boolean,
    val itemName: String,
    val qty: Double,
    val selected: Boolean = true
)

data class MrpExceptionItem(
    val severity: String, // ERROR | WARNING
    val soNo: String,
    val itemName: String,
    val code: String,
    val message: String
)

data class MrpPlannedLine(
    val id: String,
    val demandCategory: String, // INDEPENDENT | DEPENDENT
    val segregation: String,    // PO | MFG
    val executionType: String,  // PURCHASE | INSIDE | SUBCONTRACT
    val salesOrderRef: String,
    val customerName: String,
    val itemName: String,
    val itemCode: String,
    val uom: String,
    val grossReqQty: Double,
    val freeStockQty: Double,
    val openPoQty: Double,
    val netShortageQty: Double,
    val leadTimeDays: Int,
    val requiredDate: String,
    val plannedStartDate: String,
    val unitCost: Double,
    val estTotalCost: Double,
    val childBomNo: String,
    val releasedDocNo: String = ""
)

data class MrpRunSnapshot(
    val mrpNo: String,
    val unitName: String,
    val runDate: String,
    val cutOffDate: String,
    val soRefsSummary: String,
    val exceptionsChecked: Boolean,
    val exceptionCount: Int,
    val approvalState: String,
    val approvedBy: String,
    val approvedAt: String,
    val released: Boolean,
    val releasedPrNos: List<String>,
    val releasedPrcNos: List<String>,
    val plannedLines: List<MrpPlannedLine>,
    val adminOverrideReason: String = ""
)

data class RecentPoBrief(
    val docNo: String,
    val docDate: String,
    val partyName: String,
    val qty: Double,
    val rate: Double,
    val pendingQty: Double,
    val soRef: String
)

data class RecentGrnBrief(
    val docNo: String,
    val txnDate: String,
    val partyName: String,
    val qty: Double,
    val acceptedQty: Double,
    val heatNo: String
)

data class PrHistoryIntelligence(
    val itemName: String,
    val lastPoNo: String,
    val lastPoDate: String,
    val lastSupplier: String,
    val lastPoQty: Double,
    val lastUnitRate: Double,
    val lastGrnNo: String,
    val lastGrnDate: String,
    val lastGrnAcceptedQty: Double,
    val lastHeatNos: String,
    val openPrQty: Double,
    val openPoQty: Double,
    val recentPos: List<RecentPoBrief>,
    val recentGrns: List<RecentGrnBrief>
)

object MrpAndBomTreeEngine {

    fun isMrpRunBomDoc(bom: BomDefinitionRecord): Boolean =
        bom.drawingRev.trim().equals("MRP_RUN", ignoreCase = true)

    fun extractEngineeringBoms(boms: List<BomDefinitionRecord>): List<BomDefinitionRecord> =
        boms.filterNot { isMrpRunBomDoc(it) }

    fun parseMultiLevelHeaderMeta(bom: BomDefinitionRecord?): MultiLevelBomHeaderMeta {
        val defaultNo = if (bom != null) "BOM-${bom.drawingNo.ifBlank { bom.parentItemCode.ifBlank { "001" } }}" else "BOM-NEW"
        val defaults = MultiLevelBomHeaderMeta(
            bomNumber = defaultNo,
            effectiveFromDate = bom?.revisionDate.orEmpty(),
            gadRef = bom?.drawingNo.orEmpty()
        )
        val raw = bom?.workbenchJson.orEmpty()
        if (raw.isBlank()) return defaults
        return runCatching {
            val o = JSONObject(raw)
            val hdr = o.optJSONObject("multiLevelHeader") ?: return defaults
            MultiLevelBomHeaderMeta(
                bomNumber = hdr.optString("bomNumber", defaults.bomNumber).ifBlank { defaults.bomNumber },
                bomType = hdr.optString("bomType", "MAIN_VALVE").ifBlank { "MAIN_VALVE" },
                effectiveFromDate = hdr.optString("effectiveFromDate", defaults.effectiveFromDate),
                effectiveToDate = hdr.optString("effectiveToDate", ""),
                gadRef = hdr.optString("gadRef", defaults.gadRef),
                qapRef = hdr.optString("qapRef", ""),
                leadTimeDays = max(1, hdr.optInt("leadTimeDays", 7))
            )
        }.getOrDefault(defaults)
    }

    fun extractRoutingStepsFromBom(bom: BomDefinitionRecord?, item: ItemRecord?, allItems: List<ItemRecord> = emptyList()): List<MultiLevelBomStep> {
        val raw = bom?.workbenchJson.orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("routingSteps")
            if (arr != null && arr.length() > 0) {
                return@runCatching (0 until arr.length()).mapNotNull { idx ->
                    val s = arr.optJSONObject(idx) ?: return@mapNotNull null
                    MultiLevelBomStep(
                        seq = s.optInt("seq", idx + 1),
                        processNo = s.optString("processNo", "OP-${(idx + 1).toString().padStart(2, '0')}"),
                        processName = s.optString("processName", ""),
                        workCenter = s.optString("workCenter", "Machine Shop"),
                        executionType = if (s.optString("executionType") == "SUBCONTRACT") "SUBCONTRACT" else "INSIDE",
                        requiresQcInspection = s.optBoolean("requiresQcInspection", false),
                        leadTimeDays = max(1, s.optInt("leadTimeDays", 1)),
                        processCost = max(0.0, s.optDouble("processCost", 0.0))
                    )
                }
            }
            val wb = ItemWorkbenchCatalog.parse(raw, item, bom, allItems, emptyList())
            val subRegex = Regex("forging|heat|electropolish|phosphating|radiography|shot", RegexOption.IGNORE_CASE)
            val qcRegex = Regex("inspection|testing|mpi|ut|dp|pmi|radiography", RegexOption.IGNORE_CASE)
            wb.processes.mapIndexed { idx, p ->
                val det = wb.processDetails.firstOrNull { it.processName == p.processName }
                val isSub = subRegex.containsMatchIn(p.processName)
                MultiLevelBomStep(
                    seq = if (p.seq > 0) p.seq else idx + 1,
                    processNo = p.processNo.ifBlank { "OP-${(idx + 1).toString().padStart(2, '0')}" },
                    processName = p.processName,
                    workCenter = if (isSub) "Approved Subcontractor" else "In-House Machine Shop",
                    executionType = if (isSub) "SUBCONTRACT" else "INSIDE",
                    requiresQcInspection = qcRegex.containsMatchIn(p.processName),
                    leadTimeDays = 2,
                    processCost = det?.processCost ?: 0.0
                )
            }
        }.getOrDefault(emptyList())
    }

    fun findBomForTarget(
        targetName: String,
        targetCode: String,
        items: List<ItemRecord>,
        boms: List<BomDefinitionRecord>,
        preferredChildBomId: String = ""
    ): BomDefinitionRecord? {
        val engBoms = extractEngineeringBoms(boms).filter { it.status != "OBSOLETE" }
        if (preferredChildBomId.isNotBlank()) {
            engBoms.firstOrNull { it.id == preferredChildBomId }?.let { return it }
        }
        val nLow = targetName.trim().lowercase(Locale.US)
        val cLow = targetCode.trim().lowercase(Locale.US)
        val matchedItem = items.firstOrNull {
            it.itemName.trim().lowercase(Locale.US) == nLow || (cLow.isNotBlank() && it.itemCode.trim().lowercase(Locale.US) == cLow)
        }
        if (matchedItem != null) {
            engBoms.firstOrNull { it.parentItemId == matchedItem.id }?.let { return it }
        }
        return engBoms.firstOrNull { it.parentItemName.trim().lowercase(Locale.US) == nLow }
            ?: if (cLow.isNotBlank()) engBoms.firstOrNull { it.parentItemCode.trim().lowercase(Locale.US) == cLow } else null
    }

    fun buildMultiLevelBomTree(
        rootItemName: String,
        rootQty: Double = 1.0,
        items: List<ItemRecord>,
        bomDefinitions: List<BomDefinitionRecord>
    ): BomTreeNode {
        val engBoms = extractEngineeringBoms(bomDefinitions)
        var nodeSeq = 0

        fun buildNode(
            name: String,
            code: String,
            level: Int,
            qtyPerParent: Double,
            cumQty: Double,
            stageUsed: String,
            preferredBomId: String,
            ancestorPath: Set<String>
        ): BomTreeNode {
            val normKey = name.trim().lowercase(Locale.US)
            val item = items.firstOrNull {
                it.itemName.trim().lowercase(Locale.US) == normKey ||
                    (code.isNotBlank() && it.itemCode.trim().lowercase(Locale.US) == code.trim().lowercase(Locale.US))
            }
            val policy = item?.let { EnterpriseUpgradeEngine.parseItemPolicyMeta(it) }
            val bom = findBomForTarget(name, code, items, engBoms, preferredBomId)
            val hdr = parseMultiLevelHeaderMeta(bom)
            val steps = extractRoutingStepsFromBom(bom, item, items)
            val hasSub = steps.any { it.executionType == "SUBCONTRACT" }
            val isCycle = normKey in ancestorPath
            val nextPath = ancestorPath + normKey

            val children = if (bom != null && !isCycle && level < 6) {
                val lines = Phase3Engines.parseBomLines(bom.bomLinesJson)
                val rawArr = runCatching { JSONArray(bom.bomLinesJson.ifBlank { "[]" }) }.getOrNull()
                lines.mapIndexed { idx, ln ->
                    val childBomId = rawArr?.optJSONObject(idx)?.optString("childBomId", "").orEmpty()
                    buildNode(
                        name = ln.partName,
                        code = ln.partCode,
                        level = level + 1,
                        qtyPerParent = ln.qtyPerValve,
                        cumQty = cumQty * ln.qtyPerValve,
                        stageUsed = ln.stageUsed,
                        preferredBomId = childBomId,
                        ancestorPath = nextPath
                    )
                }
            } else emptyList()

            val procType = when {
                children.isNotEmpty() -> "MANUFACTURE"
                policy != null -> policy.procurementType
                item?.itemType == "RAW_MATERIAL" -> "PURCHASE"
                else -> "MANUFACTURE"
            }
            val execType = when {
                procType == "PURCHASE" -> "PURCHASE"
                hasSub -> "SUBCONTRACT"
                else -> "INSIDE"
            }

            nodeSeq++
            return BomTreeNode(
                nodeId = "${level}_${normKey}_$nodeSeq",
                level = level,
                itemName = item?.itemName ?: name,
                partCode = item?.itemCode?.ifBlank { code } ?: code.ifBlank { "-" },
                componentType = item?.itemType ?: if (level == 0) "FINISH_GOODS" else "RAW_MATERIAL",
                procurementType = procType,
                qtyPerParent = qtyPerParent,
                cumulativeQty = cumQty,
                uom = item?.uom?.ifBlank { "NOS" } ?: "NOS",
                unitCost = item?.price ?: 0.0,
                stageUsed = stageUsed,
                executionType = execType,
                childBomId = bom?.id.orEmpty(),
                childBomNo = if (bom != null) hdr.bomNumber else "",
                leadTimeDays = policy?.leadTimeDays ?: hdr.leadTimeDays,
                isCycle = isCycle,
                children = children
            )
        }

        return buildNode(rootItemName, "", 0, 1.0, max(1.0, rootQty), "Final Assembly", "", emptySet())
    }

    // --- 2. BACKWARD-SCHEDULED ORDER-WISE MRP ENGINE ---

    fun parseDmyToEpoch(dateStr: String?): Long {
        val s = dateStr.orEmpty().trim()
        if (s.isBlank()) return 0L
        val dmy = Regex("^(\\d{1,2})[-/](\\d{1,2})[-/](\\d{2,4})$").matchEntire(s)
        if (dmy != null) {
            val d = dmy.groupValues[1].toInt()
            val m = dmy.groupValues[2].toInt()
            val rawY = dmy.groupValues[3].toInt()
            val y = if (rawY < 100) 2000 + rawY else rawY
            return Calendar.getInstance().apply {
                clear()
                set(y, m - 1, d)
            }.timeInMillis
        }
        val ymd = Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})$").matchEntire(s)
        if (ymd != null) {
            return Calendar.getInstance().apply {
                clear()
                set(ymd.groupValues[1].toInt(), ymd.groupValues[2].toInt() - 1, ymd.groupValues[3].toInt())
            }.timeInMillis
        }
        return 0L
    }

    fun shiftDateDmy(dateStr: String, deltaDays: Int): String {
        val epoch = parseDmyToEpoch(dateStr).let { if (it > 0L) it else System.currentTimeMillis() }
        val cal = Calendar.getInstance().apply {
            timeInMillis = epoch
            add(Calendar.DAY_OF_YEAR, deltaDays)
        }
        return SimpleDateFormat("dd-MM-yyyy", Locale.US).format(cal.time)
    }

    fun loadMrpDemandLines(salesDocs: List<SalesDocRecord>, cutOffDateDmy: String): List<MrpDemandLine> {
        val cutOffMs = parseDmyToEpoch(cutOffDateDmy)
        val out = mutableListOf<MrpDemandLine>()
        salesDocs
            .filter { it.docType == "SALES_ORDER" && (it.status == "APPROVED" || it.status == "PENDING") }
            .forEach { so ->
                val gov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(so)
                if (gov.approvalState == ApprovalStateValues.REJECTED) return@forEach
                val delivMs = parseDmyToEpoch(so.deliveryDate)
                if (cutOffMs > 0L && delivMs > 0L && delivMs > cutOffMs) return@forEach
                GvplSalesCatalog.parseSalesLines(so.itemsJson).forEach { ln ->
                    if (ln.itemName.isBlank() || ln.qty <= 0.0) return@forEach
                    out += MrpDemandLine(
                        soId = so.id,
                        soNo = so.docNo,
                        soDate = so.docDate,
                        customerName = so.customerName,
                        deliveryDate = so.deliveryDate.ifBlank { cutOffDateDmy },
                        isIbrOrder = gov.isIbrOrder,
                        itemName = ln.itemName.trim(),
                        qty = ln.qty,
                        selected = true
                    )
                }
            }
        return out
    }

    fun checkMrpExceptions(
        demandLines: List<MrpDemandLine>,
        items: List<ItemRecord>,
        bomDefinitions: List<BomDefinitionRecord>
    ): List<MrpExceptionItem> {
        val out = mutableListOf<MrpExceptionItem>()
        val engBoms = extractEngineeringBoms(bomDefinitions)
        val todayMs = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        demandLines.filter { it.selected }.forEach { dl ->
            val item = items.firstOrNull { it.itemName.trim().equals(dl.itemName.trim(), ignoreCase = true) }
            if (item == null) {
                out += MrpExceptionItem("ERROR", dl.soNo, dl.itemName, "ITEM_UNMAPPED", "Item \"${dl.itemName}\" not found in Item Master.")
                return@forEach
            }
            val bom = findBomForTarget(item.itemName, item.itemCode, items, engBoms)
            if (bom == null && item.itemType != "RAW_MATERIAL") {
                out += MrpExceptionItem("ERROR", dl.soNo, dl.itemName, "BOM_MISSING", "No Active Engineering BOM defined for \"${dl.itemName}\". Create/activate BOM or use Admin Override.")
                return@forEach
            }
            if (bom != null) {
                val hdr = parseMultiLevelHeaderMeta(bom)
                val effToMs = if (hdr.effectiveToDate.isNotBlank()) parseDmyToEpoch(hdr.effectiveToDate) else 0L
                if (effToMs > 0L && effToMs < todayMs) {
                    out += MrpExceptionItem("ERROR", dl.soNo, dl.itemName, "BOM_EXPIRED", "BOM \"${hdr.bomNumber}\" expired on ${hdr.effectiveToDate}. Extend validity date before running MRP.")
                }
                val steps = extractRoutingStepsFromBom(bom, item, items)
                if (steps.isEmpty() && item.itemType != "RAW_MATERIAL") {
                    out += MrpExceptionItem("ERROR", dl.soNo, dl.itemName, "NO_ROUTING", "No Manufacturing Routing / Work Center stages found on \"${dl.itemName}\". Define routing in BOM.")
                }
            }
            if (item.hsnCode.isBlank() || item.price <= 0.0) {
                out += MrpExceptionItem("WARNING", dl.soNo, dl.itemName, "COST_HSN_INCOMPLETE", "Item \"${dl.itemName}\" is missing HSN code or base rate (pricing rollout will use fallback).")
            }
            val tree = buildMultiLevelBomTree(dl.itemName, dl.qty, items, engBoms)
            fun scan(node: BomTreeNode) {
                if (node.isCycle) {
                    out += MrpExceptionItem("ERROR", dl.soNo, node.itemName, "BOM_CYCLE", "Circular BOM dependency detected on \"${node.itemName}\". Break loop before MRP release.")
                }
                node.children.forEach(::scan)
            }
            scan(tree)
        }
        return out
    }

    fun executeBackwardMrpRun(
        mrpNo: String,
        unitName: String,
        runDate: String,
        cutOffDate: String,
        demandLines: List<MrpDemandLine>,
        items: List<ItemRecord>,
        bomDefinitions: List<BomDefinitionRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>
    ): MrpRunSnapshot {
        val ledger = EnterpriseUpgradeEngine.computeSevenWarehouseLedger(items, storeTxns, emptyList())
        val freeStockByItem = mutableMapOf<String, Double>()
        ledger.rows.forEach { r ->
            if (r.warehouse == WarehouseBucket.RAW || r.warehouse == WarehouseBucket.SFG || r.warehouse == WarehouseBucket.FG) {
                val k = r.itemName.trim().lowercase(Locale.US)
                freeStockByItem[k] = (freeStockByItem[k] ?: 0.0) + r.qty
            }
        }

        val openPoByItem = mutableMapOf<String, Double>()
        purchaseDocs
            .filter { (it.docType == "PO" || it.docType == "INDENT") && (it.status == "APPROVED" || it.status == "PENDING") }
            .forEach { p ->
                GvplPurchaseCatalog.parsePurchaseLineItems(p).forEach { ln ->
                    val k = ln.itemName.trim().lowercase(Locale.US)
                    val pending = max(0.0, ln.qty - ln.receiveQty)
                    openPoByItem[k] = (openPoByItem[k] ?: 0.0) + if (pending > 0.0) pending else ln.qty
                }
            }

        val plannedLines = mutableListOf<MrpPlannedLine>()
        val engBoms = extractEngineeringBoms(bomDefinitions)
        val selected = demandLines.filter { it.selected && it.qty > 0.0 }
        var seq = 1

        fun consumeVirtualStock(itemName: String, reqQty: Double): Triple<Double, Double, Double> {
            val k = itemName.trim().lowercase(Locale.US)
            val avail = freeStockByItem[k] ?: 0.0
            val freeUsed = min(avail, reqQty)
            freeStockByItem[k] = max(0.0, avail - freeUsed)
            val rem = max(0.0, reqQty - freeUsed)
            val openPo = openPoByItem[k] ?: 0.0
            val poUsed = min(openPo, rem)
            openPoByItem[k] = max(0.0, openPo - poUsed)
            val netShort = max(0.0, round((reqQty - freeUsed - poUsed) * 1000.0) / 1000.0)
            return Triple(freeUsed, poUsed, netShort)
        }

        selected.forEach { dl ->
            val tree = buildMultiLevelBomTree(dl.itemName, dl.qty, items, engBoms)
            fun walk(node: BomTreeNode, dueDate: String) {
                val startDate = shiftDateDmy(dueDate, -max(1, node.leadTimeDays))
                val (freeUsed, poUsed, netShort) = consumeVirtualStock(node.itemName, node.cumulativeQty)
                val isPo = node.procurementType == "PURCHASE"
                plannedLines += MrpPlannedLine(
                    id = "mrp_ln_${seq++}",
                    demandCategory = if (node.level == 0) "INDEPENDENT" else "DEPENDENT",
                    segregation = if (isPo) "PO" else "MFG",
                    executionType = node.executionType,
                    salesOrderRef = dl.soNo,
                    customerName = dl.customerName,
                    itemName = node.itemName,
                    itemCode = node.partCode,
                    uom = node.uom,
                    grossReqQty = node.cumulativeQty,
                    freeStockQty = freeUsed,
                    openPoQty = poUsed,
                    netShortageQty = netShort,
                    leadTimeDays = node.leadTimeDays,
                    requiredDate = dueDate,
                    plannedStartDate = startDate,
                    unitCost = node.unitCost,
                    estTotalCost = netShort * node.unitCost,
                    childBomNo = node.childBomNo
                )
                if (netShort > 0.0 && node.children.isNotEmpty()) {
                    node.children.forEach { ch ->
                        walk(ch.copy(cumulativeQty = netShort * ch.qtyPerParent), startDate)
                    }
                }
            }
            walk(tree, dl.deliveryDate.ifBlank { cutOffDate })
        }

        val soRefs = selected.map { it.soNo }.distinct().joinToString(", ")
        val exceptions = checkMrpExceptions(selected, items, engBoms)
        return MrpRunSnapshot(
            mrpNo = mrpNo,
            unitName = unitName,
            runDate = runDate,
            cutOffDate = cutOffDate,
            soRefsSummary = soRefs,
            exceptionsChecked = true,
            exceptionCount = exceptions.size,
            approvalState = ApprovalStateValues.DRAFT,
            approvedBy = "",
            approvedAt = "",
            released = false,
            releasedPrNos = emptyList(),
            releasedPrcNos = emptyList(),
            plannedLines = plannedLines
        )
    }

    fun serializeMrpRunToBomRecord(run: MrpRunSnapshot): BomDefinitionRecord {
        val status = when (run.approvalState) {
            ApprovalStateValues.REJECTED -> "OBSOLETE"
            ApprovalStateValues.APPROVED, ApprovalStateValues.RELEASED -> "ACTIVE"
            else -> "DRAFT"
        }
        val linesArr = JSONArray().apply {
            run.plannedLines.forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("demandCategory", l.demandCategory)
                    put("segregation", l.segregation)
                    put("executionType", l.executionType)
                    put("salesOrderRef", l.salesOrderRef)
                    put("customerName", l.customerName)
                    put("itemName", l.itemName)
                    put("itemCode", l.itemCode)
                    put("uom", l.uom)
                    put("grossReqQty", l.grossReqQty)
                    put("freeStockQty", l.freeStockQty)
                    put("openPoQty", l.openPoQty)
                    put("netShortageQty", l.netShortageQty)
                    put("leadTimeDays", l.leadTimeDays)
                    put("requiredDate", l.requiredDate)
                    put("plannedStartDate", l.plannedStartDate)
                    put("unitCost", l.unitCost)
                    put("estTotalCost", l.estTotalCost)
                    put("childBomNo", l.childBomNo)
                    put("releasedDocNo", l.releasedDocNo)
                })
            }
        }
        val wbObj = JSONObject().apply {
            put("mrpNo", run.mrpNo)
            put("unitName", run.unitName)
            put("runDate", run.runDate)
            put("cutOffDate", run.cutOffDate)
            put("soRefsSummary", run.soRefsSummary)
            put("exceptionsChecked", run.exceptionsChecked)
            put("exceptionCount", run.exceptionCount)
            put("approvalState", run.approvalState)
            put("approvedBy", run.approvedBy)
            put("approvedAt", run.approvedAt)
            put("released", run.released)
            put("releasedPrNos", JSONArray(run.releasedPrNos))
            put("releasedPrcNos", JSONArray(run.releasedPrcNos))
            put("adminOverrideReason", run.adminOverrideReason)
            put("plannedOrdersCount", run.plannedLines.count { it.netShortageQty > 0.0 })
        }
        return BomDefinitionRecord(
            parentItemId = run.unitName,
            parentItemCode = run.cutOffDate,
            parentItemName = "MRP RUN ${run.mrpNo} (${run.soRefsSummary.ifBlank { "Demand" }})".take(180),
            drawingNo = run.mrpNo,
            drawingRev = "MRP_RUN",
            revisionDate = run.runDate,
            bomLinesJson = linesArr.toString().take(63500),
            workbenchJson = wbObj.toString().take(63500),
            totalEstCost = run.plannedLines.sumOf { it.estTotalCost },
            status = status,
            remark = "${run.soRefsSummary} | ${run.approvalState}".take(400)
        )
    }

    fun parseMrpRunFromBomRecord(bom: BomDefinitionRecord): MrpRunSnapshot? {
        if (!isMrpRunBomDoc(bom)) return null
        return runCatching {
            val wb = JSONObject(bom.workbenchJson.ifBlank { "{}" })
            val arr = JSONArray(bom.bomLinesJson.ifBlank { "[]" })
            val lines = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                MrpPlannedLine(
                    id = o.optString("id", "mrp_ln_${i + 1}"),
                    demandCategory = o.optString("demandCategory", "INDEPENDENT"),
                    segregation = o.optString("segregation", "MFG"),
                    executionType = o.optString("executionType", "INSIDE"),
                    salesOrderRef = o.optString("salesOrderRef", ""),
                    customerName = o.optString("customerName", ""),
                    itemName = o.optString("itemName", ""),
                    itemCode = o.optString("itemCode", ""),
                    uom = o.optString("uom", "NOS"),
                    grossReqQty = o.optDouble("grossReqQty", 0.0),
                    freeStockQty = o.optDouble("freeStockQty", 0.0),
                    openPoQty = o.optDouble("openPoQty", 0.0),
                    netShortageQty = o.optDouble("netShortageQty", 0.0),
                    leadTimeDays = o.optInt("leadTimeDays", 7),
                    requiredDate = o.optString("requiredDate", ""),
                    plannedStartDate = o.optString("plannedStartDate", ""),
                    unitCost = o.optDouble("unitCost", 0.0),
                    estTotalCost = o.optDouble("estTotalCost", 0.0),
                    childBomNo = o.optString("childBomNo", ""),
                    releasedDocNo = o.optString("releasedDocNo", "")
                )
            }
            fun strList(key: String): List<String> {
                val a = wb.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
            }
            MrpRunSnapshot(
                mrpNo = wb.optString("mrpNo", bom.drawingNo),
                unitName = wb.optString("unitName", bom.parentItemId.ifBlank { "Unit-1" }),
                runDate = wb.optString("runDate", bom.revisionDate),
                cutOffDate = wb.optString("cutOffDate", bom.parentItemCode),
                soRefsSummary = wb.optString("soRefsSummary", ""),
                exceptionsChecked = wb.optBoolean("exceptionsChecked", false),
                exceptionCount = wb.optInt("exceptionCount", 0),
                approvalState = wb.optString("approvalState", if (bom.status == "ACTIVE") ApprovalStateValues.APPROVED else ApprovalStateValues.DRAFT),
                approvedBy = wb.optString("approvedBy", ""),
                approvedAt = wb.optString("approvedAt", ""),
                released = wb.optBoolean("released", false),
                releasedPrNos = strList("releasedPrNos"),
                releasedPrcNos = strList("releasedPrcNos"),
                plannedLines = lines,
                adminOverrideReason = wb.optString("adminOverrideReason", "")
            )
        }.getOrNull()
    }

    // --- 3. PR PO / GRN HISTORY INTELLIGENCE ---

    fun buildPrHistoryIntelligence(
        itemName: String,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>
    ): PrHistoryIntelligence {
        val key = itemName.trim().lowercase(Locale.US)
        val matchedPos = purchaseDocs
            .filter { p -> p.docType == "PO" && GvplPurchaseCatalog.parsePurchaseLineItems(p).any { it.itemName.trim().lowercase(Locale.US) == key } }
            .sortedByDescending { parseDmyToEpoch(it.docDate) }

        val matchedIndents = purchaseDocs
            .filter { p -> p.docType == "INDENT" && (p.status == "PENDING" || p.status == "APPROVED") && GvplPurchaseCatalog.parsePurchaseLineItems(p).any { it.itemName.trim().lowercase(Locale.US) == key } }

        val matchedGrns = storeTxns
            .filter { it.txnType == "GRN" && it.itemName.trim().lowercase(Locale.US) == key }
            .sortedByDescending { parseDmyToEpoch(it.txnDate) }

        val recentPos = matchedPos.take(6).map { p ->
            val ln = GvplPurchaseCatalog.parsePurchaseLineItems(p).firstOrNull { it.itemName.trim().lowercase(Locale.US) == key }
            val gov = EnterpriseUpgradeEngine.parsePurchaseGovernanceMeta(p)
            val ordQty = ln?.qty ?: p.orderQty
            val recQty = ln?.receiveQty ?: p.receiveQty
            RecentPoBrief(
                docNo = p.docNo,
                docDate = p.docDate,
                partyName = p.partyName,
                qty = ordQty,
                rate = ln?.rate ?: p.rate,
                pendingQty = max(0.0, ordQty - recQty),
                soRef = gov.salesOrderRef
            )
        }

        val recentGrns = matchedGrns.take(6).map { g ->
            RecentGrnBrief(
                docNo = g.docNo,
                txnDate = g.txnDate,
                partyName = g.partyName,
                qty = g.qty,
                acceptedQty = g.acceptedQty,
                heatNo = g.heatBatchNo.ifBlank { "-" }
            )
        }

        val openPrQty = matchedIndents.sumOf { p ->
            val ln = GvplPurchaseCatalog.parsePurchaseLineItems(p).firstOrNull { it.itemName.trim().lowercase(Locale.US) == key }
            if (ln != null) max(0.0, ln.qty - ln.receiveQty).let { if (it > 0.0) it else ln.qty } else max(0.0, p.pendingQty)
        }

        val openPoQty = matchedPos
            .filter { it.status != "COMPLETED" && it.status != "CLOSED" && it.status != "REJECTED" }
            .sumOf { p ->
                val ln = GvplPurchaseCatalog.parsePurchaseLineItems(p).firstOrNull { it.itemName.trim().lowercase(Locale.US) == key }
                if (ln != null) max(0.0, ln.qty - ln.receiveQty) else max(0.0, p.pendingQty)
            }

        val topPo = recentPos.firstOrNull()
        val topGrn = recentGrns.firstOrNull()
        return PrHistoryIntelligence(
            itemName = itemName,
            lastPoNo = topPo?.docNo ?: "-",
            lastPoDate = topPo?.docDate ?: "-",
            lastSupplier = topPo?.partyName ?: "-",
            lastPoQty = topPo?.qty ?: 0.0,
            lastUnitRate = topPo?.rate ?: 0.0,
            lastGrnNo = topGrn?.docNo ?: "-",
            lastGrnDate = topGrn?.txnDate ?: "-",
            lastGrnAcceptedQty = topGrn?.acceptedQty ?: 0.0,
            lastHeatNos = recentGrns.map { it.heatNo }.filter { it.isNotBlank() && it != "-" }.distinct().take(4).joinToString(", ").ifBlank { "-" },
            openPrQty = openPrQty,
            openPoQty = openPoQty,
            recentPos = recentPos,
            recentGrns = recentGrns
        )
    }
}
