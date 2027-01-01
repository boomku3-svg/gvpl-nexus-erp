package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

data class Sf7StageDef(
    val bitIndex: Int,
    val sfCode: String,
    val stageName: String,
    val shortLabel: String,
    val requiresQcDocPerSerial: Boolean,
    val qcCategory: String,
    val defaultWarehouseAfter: WarehouseBucket
)

data class SerialGateCheckResult(
    val allowed: Boolean,
    val blockers: List<String>
)

data class GrnScOffsetEvaluation(
    val ok: Boolean,
    val totalAccountedQty: Double,
    val openDcBalance: Double,
    val remainingDcAfterOffset: Double,
    val errorMessage: String
)

data class SopDeskStageRow(
    val seq: Int,
    val stageName: String,
    val outsourcedQty: Double,
    val inQty: Double,
    val okQty: Double,
    val rejFoundQty: Double,
    val rejQty: Double,
    val pendingProdQty: Double,
    val stockQty: Double,
    val prodReqQty: Double
)

data class SopMaterialDetailCard(
    val itemName: String,
    val stageUsed: String,
    val uom: String,
    val roQty: Double,
    val soQty: Double,
    val urQty: Double,
    val rsQty: Double,
    val unitCost: Double,
    val rackBin: String = "BIN-GEN",
    val pickedBy: String = "",
    val pickedAt: String = ""
)

data class SoDispatchBucketRow(
    val soId: String,
    val soNo: String,
    val soDate: String,
    val deliveryDate: String,
    val customerName: String,
    val isIbrOrder: Boolean,
    val approvalState: String,
    val orderQty: Double,
    val invoicedQty: Double,
    val inProcessQty: Double,
    val closeShortQty: Double,
    val dueQty: Double,
    val fgAvailableSerialCount: Int,
    val dossierReady: Boolean,
    val dossierMissing: List<String>
)

data class TraceabilitySalesSection(
    val salesOrders: List<SalesDocRecord>,
    val customers: List<String>,
    val isIbr: Boolean
)

data class TraceabilityProcurementSection(
    val purchaseDocs: List<PurchaseDocRecord>,
    val storeTxns: List<StoreTxnRecord>,
    val ibrMtcs: List<IbrMtcRecord>,
    val ibrLogs: List<IbrLogRecord>,
    val heatNumbers: List<String>
)

data class TraceabilitySubcontractSection(
    val challans: List<OutsourceChallanRecord>,
    val vendors: List<String>,
    val dcCount: Int
)

data class TraceabilityMfgQaSection(
    val prcs: List<PrcRecord>,
    val processLogs: List<ProcessLogRecord>,
    val qcRecords: List<QcRecord>,
    val tpiRecords: List<QaComplianceRecord>
)

data class TraceabilityDispatchSection(
    val serials: List<ValveSerialRecord>,
    val dispatches: List<DispatchRecord>,
    val invoices: List<FinanceVoucherRecord>
)

data class TraceabilityDossier360(
    val query: String,
    val matchedType: String, // SERIAL | HEAT | SO | PRC | GRN | INVOICE | NONE
    val headline: String,
    val salesSection: TraceabilitySalesSection,
    val procurementAndRawSection: TraceabilityProcurementSection,
    val subcontractSection: TraceabilitySubcontractSection,
    val manufacturingAndQaSection: TraceabilityMfgQaSection,
    val fgAndDispatchSection: TraceabilityDispatchSection
)

data class DemoScenarioBundle(
    val items: List<Pair<String, ItemRecord>>,
    val boms: List<Pair<String, BomDefinitionRecord>>,
    val salesDocs: List<Pair<String, SalesDocRecord>>,
    val purchaseDocs: List<Pair<String, PurchaseDocRecord>>,
    val storeTxns: List<Pair<String, StoreTxnRecord>>,
    val outsourceChallans: List<Pair<String, OutsourceChallanRecord>>,
    val prcs: List<Pair<String, PrcRecord>>,
    val serials: List<Pair<String, ValveSerialRecord>>,
    val qcRecords: List<Pair<String, QcRecord>>,
    val qaRecords: List<Pair<String, QaComplianceRecord>>
)

object SerialSf7AndTraceEngine {

    val SF7_STAGE_DEFS: List<Sf7StageDef> = listOf(
        Sf7StageDef(0, "1000000", "Assembly & Heat Binding", "Assembly", false, "LINE_INSPECTION", WarehouseBucket.WIP),
        Sf7StageDef(1, "1100000", "Hydro-Pneumatic API 598 Lab", "API 598", true, "HYDRO_PNEUMATIC", WarehouseBucket.WIP),
        Sf7StageDef(2, "1110000", "Shot Blasting & Surface Prep", "Blasting", true, "LINE_INSPECTION", WarehouseBucket.WIP),
        Sf7StageDef(3, "1111000", "Painting & DFT Measurement", "Paint/DFT", true, "LINE_INSPECTION", WarehouseBucket.WIP),
        Sf7StageDef(4, "1111100", "SS Nameplate & Hard Punch", "Tagging", false, "LINE_INSPECTION", WarehouseBucket.WIP),
        Sf7StageDef(5, "1111110", "Final Inspection & TPI/IBR", "Final QC", true, "FINAL_INSPECTION", WarehouseBucket.WIP),
        Sf7StageDef(6, "1111111", "Seaworthy Packing & FG Stock", "FG Pack", false, "PDI", WarehouseBucket.FG)
    )

    fun sfCodeFromCompletedCount(stageCount: Int): String {
        val n = stageCount.coerceIn(1, 7)
        return "1".repeat(n).padEnd(7, '0')
    }

    fun completedStagesFromSfCode(sfCode: String): Int {
        val clean = EnterpriseUpgradeEngine.normalizeSf7Code(sfCode)
        var count = 0
        for (i in 0 until 7) {
            if (clean[i] == '1') count++ else break
        }
        return max(1, count)
    }

    fun evaluateSerialStageGate(
        serial: ValveSerialRecord,
        targetStageBitIndex: Int,
        salesDocs: List<SalesDocRecord>,
        qcRecords: List<QcRecord>,
        qaRecords: List<QaComplianceRecord>
    ): SerialGateCheckResult {
        val blockers = mutableListOf<String>()
        val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(serial)

        if (targetStageBitIndex >= 2) {
            val hasLinkedPassQc = qcRecords.any { q ->
                runCatching {
                    val d = JSONObject(q.detailsJson.ifBlank { "{}" })
                    d.optString("serialNo").equals(serial.serialNo, ignoreCase = true) &&
                        q.testCategory == "HYDRO_PNEUMATIC" &&
                        q.result == "PASS"
                }.getOrDefault(false)
            }
            if (serial.hydroResult == "FAIL" || (serial.hydroResult != "PASS" && !hasLinkedPassQc)) {
                blockers += "Serial ${serial.serialNo}: API 598 Hydro/Air test must be PASS before advancing past Testing."
            }
            if (serial.bodyHeatNo.isBlank()) {
                blockers += "Serial ${serial.serialNo}: Body Heat No. is mandatory before Testing completion."
            }
        }

        if (targetStageBitIndex >= 6) {
            val linkedSo = salesDocs.firstOrNull {
                it.docType == "SALES_ORDER" && (it.docNo == serial.soNo || it.docNo == sf7.salesOrderRef)
            }
            val gov = linkedSo?.let { EnterpriseUpgradeEngine.parseSalesGovernanceMeta(it) }
            val qap = linkedSo?.let { ValveLifecycleEngine.parseSalesQapMeta(it.remark) }
            val isIbrOrTpi = (gov?.isIbrOrder == true) ||
                (qap != null && qap.inspectionAgency.isNotBlank() && !qap.inspectionAgency.lowercase(Locale.US).contains("in-house"))

            val hasFinalPassQc = qcRecords.any { q ->
                runCatching {
                    val d = JSONObject(q.detailsJson.ifBlank { "{}" })
                    d.optString("serialNo").equals(serial.serialNo, ignoreCase = true) &&
                        q.testCategory == "FINAL_INSPECTION" &&
                        q.result == "PASS"
                }.getOrDefault(false)
            }
            if (serial.finalResult == "FAIL" || (serial.finalResult != "PASS" && !hasFinalPassQc)) {
                blockers += "Serial ${serial.serialNo}: Final Inspection must be PASS before FG Packing."
            }
            if (isIbrOrTpi) {
                val tpiDone = qaRecords.any { r ->
                    r.recordType == "TPI_INSPECTION" &&
                        (r.status == "WITNESSED" || r.status == "RELEASED") &&
                        ((serial.soNo.isNotBlank() && r.soNo == serial.soNo) || (serial.prcNo.isNotBlank() && r.prcNo == serial.prcNo))
                }
                if (!tpiDone) {
                    blockers += "Serial ${serial.serialNo}: External TPI / IBR Witness & IRN Release required before FG Packing."
                }
            }
        }

        return SerialGateCheckResult(allowed = blockers.isEmpty(), blockers = blockers)
    }

    data class Sf7StagedTransition(
        val serialId: String = "",
        val priorSfCode: String,
        val pendingSfCode: String,
        val priorWarehouse: WarehouseBucket,
        val pendingWarehouse: WarehouseBucket,
        val pendingHydroResult: String = "",
        val pendingNdtStatus: String = "",
        val pendingFinalResult: String = "",
        val pendingPackingNo: String = "",
        val priorHydroResult: String = "",
        val priorNdtStatus: String = "",
        val priorFinalResult: String = "",
        val priorPackingNo: String = ""
    )

    data class Sf7QcApprovalPatch(
        val result: String,
        val acceptedQty: Double,
        val rejectedQty: Double,
        val decision: String,
        val subStatus: String,
        val detailsJson: String,
        val remarks: String
    )

    data class Sf7SerialApprovalPatch(
        val hydroResult: String,
        val ndtStatus: String,
        val finalResult: String,
        val packingNo: String,
        val inspectorName: String,
        val remark: String
    )

    data class Sf7ApprovalResolution(
        val qcPatch: Sf7QcApprovalPatch,
        val serialPatch: Sf7SerialApprovalPatch?
    )

    fun buildPerSerialQcRecordPayload(
        serial: ValveSerialRecord,
        stageDef: Sf7StageDef,
        inspectorName: String,
        inspectionDate: String,
        reportNo: String,
        salesOrderRef: String,
        mrpRef: String,
        result: String, // PENDING | PASS | FAIL | HOLD
        paintDftMicrons: Double = 0.0,
        blastingStandard: String = "Sa 2.5",
        calibrationGaugeId: String = "",
        calibrationValidTill: String = "",
        tpiStampNo: String = "",
        defectReason: String = "",
        approvalState: String = ApprovalStateValues.APPROVED,
        stagedTransition: Sf7StagedTransition? = null
    ): QcRecord {
        val isStagedPending = approvalState == ApprovalStateValues.PENDING_APPROVAL && stagedTransition != null
        val persistedResult = if (isStagedPending) "PENDING" else result
        val detailsObj = JSONObject()
            .put("serialNo", serial.serialNo)
            .put("serialId", stagedTransition?.serialId?.ifBlank { serial.id } ?: serial.id)
            .put("stageBit", stageDef.sfCode)
            .put("stageIndex", stageDef.bitIndex + 1)
            .put("approvalState", approvalState)
            .put("paintDftMicrons", paintDftMicrons)
            .put("blastingStandard", blastingStandard.ifBlank { "Sa 2.5" })
            .put("calibrationGaugeId", calibrationGaugeId)
            .put("calibrationValidTill", calibrationValidTill)
            .put("tpiStampNo", tpiStampNo)
            .put("defectReason", defectReason)
            .put("salesOrderRef", salesOrderRef)
            .put("mrpRef", mrpRef)
        if (stagedTransition != null) {
            detailsObj
                .put("pendingResult", result)
                .put("pendingSfCode", stagedTransition.pendingSfCode)
                .put("pendingWarehouse", stagedTransition.pendingWarehouse.id)
                .put("priorSfCode", stagedTransition.priorSfCode)
                .put("priorWarehouse", stagedTransition.priorWarehouse.id)
                .put("pendingHydroResult", stagedTransition.pendingHydroResult)
                .put("pendingNdtStatus", stagedTransition.pendingNdtStatus)
                .put("pendingFinalResult", stagedTransition.pendingFinalResult)
                .put("pendingPackingNo", stagedTransition.pendingPackingNo)
                .put("priorHydroResult", stagedTransition.priorHydroResult)
                .put("priorNdtStatus", stagedTransition.priorNdtStatus)
                .put("priorFinalResult", stagedTransition.priorFinalResult)
                .put("priorPackingNo", stagedTransition.priorPackingNo)
                .put("pendingInspectorName", inspectorName)
        }
        val details = detailsObj.toString()

        val defectSuffix = if (defectReason.isNotBlank()) " | Defect: $defectReason" else ""
        return QcRecord(
            reportNo = reportNo,
            inspectionDate = inspectionDate,
            prcNo = serial.prcNo,
            batchNo = serial.serialNo,
            heatNo = serial.bodyHeatNo,
            productName = serial.productName,
            customerName = serial.customerName,
            testCategory = stageDef.qcCategory,
            testMethod = stageDef.stageName,
            standardSpec = "API 598 / ASME B16.34",
            shellPressureBar = serial.shellTestBar,
            seatPressureBar = serial.seatTestBar,
            pneumaticPressureBar = if (serial.airTestBar > 0.0) serial.airTestBar else 6.0,
            holdTimeSec = if (serial.holdTimeSec > 0) serial.holdTimeSec else 60,
            inspectedQty = 1.0,
            acceptedQty = if (persistedResult == "PASS") 1.0 else 0.0,
            rejectedQty = if (persistedResult == "FAIL") 1.0 else 0.0,
            inspectorName = inspectorName,
            result = persistedResult,
            remarks = "${stageDef.shortLabel} | Serial: ${serial.serialNo}$defectSuffix".take(480),
            qcModule = stageDef.qcCategory,
            subStatus = approvalState,
            refDocNo = serial.serialNo,
            partyName = serial.customerName,
            processName = stageDef.stageName,
            machineName = "API 598 Lab / QA Bay",
            operatorName = inspectorName,
            samplingQty = 1.0,
            decision = when (persistedResult) {
                "PASS" -> "ACCEPT"
                "FAIL" -> "REJECT"
                else -> "HOLD"
            },
            detailsJson = details
        )
    }

    fun resolveSf7QcApprovalUpdate(
        qc: QcRecord,
        serial: ValveSerialRecord?,
        actorName: String,
        timestamp: String,
        reason: String = ""
    ): Sf7ApprovalResolution {
        val details = runCatching { JSONObject(qc.detailsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val rawPendingResult = details.optString("pendingResult", "").ifBlank { qc.result }.trim().uppercase(Locale.US)
        val nextResult = when (rawPendingResult) {
            "FAIL" -> "FAIL"
            "HOLD" -> "HOLD"
            else -> "PASS"
        }
        val qty = if (qc.inspectedQty > 0.0) qc.inspectedQty else 1.0
        val acceptedQty = if (nextResult == "PASS") (if (qc.acceptedQty > 0.0) qc.acceptedQty else qty) else 0.0
        val rejectedQty = if (nextResult == "FAIL") qty else 0.0

        details.put("approvalState", ApprovalStateValues.APPROVED)
        details.put("approvedBy", actorName)
        details.put("approvedAt", timestamp)
        details.put("rejectedReason", "")

        val suffix = "Approved by $actorName${if (reason.isNotBlank()) ": $reason" else ""}"
        val nextRemarks = (if (qc.remarks.isNotBlank()) "${qc.remarks} | $suffix" else suffix).take(400)

        val serialPatch = if (
            serial != null &&
            (details.optString("pendingSfCode").isNotBlank() ||
                details.optString("stageBit").isNotBlank() ||
                details.optString("pendingWarehouse").isNotBlank())
        ) {
            val curSf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(serial)
            val stageIdxZero = ((details.optInt("stageIndex", 1)) - 1).coerceIn(0, 6)
            val stageDef = SF7_STAGE_DEFS.getOrElse(stageIdxZero) { SF7_STAGE_DEFS[1] }
            val curDone = completedStagesFromSfCode(curSf7.sfCode)
            val fallbackSf = if (nextResult == "PASS") sfCodeFromCompletedCount(max(curDone, stageDef.bitIndex + 1)) else curSf7.sfCode
            val nextSfCode = details.optString("pendingSfCode").takeIf { it.isNotBlank() }?.let {
                EnterpriseUpgradeEngine.normalizeSf7Code(it)
            } ?: fallbackSf
            val fallbackWh = when (nextResult) {
                "FAIL" -> WarehouseBucket.REJECTION
                "PASS" -> stageDef.defaultWarehouseAfter
                else -> curSf7.warehouse
            }
            val pendingWhRaw = details.optString("pendingWarehouse").trim()
            val nextWh = if (pendingWhRaw.isNotBlank() && WarehouseBucket.entries.any { it.id.equals(pendingWhRaw, ignoreCase = true) }) {
                WarehouseBucket.fromId(pendingWhRaw)
            } else {
                fallbackWh
            }
            val mergedRemark = EnterpriseUpgradeEngine.mergeSf7Meta(
                existingRemark = serial.remark,
                meta = SerialSf7Meta(
                    sfCode = nextSfCode,
                    warehouse = nextWh,
                    salesOrderRef = details.optString("salesOrderRef").ifBlank { serial.soNo }.ifBlank { curSf7.salesOrderRef },
                    mrpRef = details.optString("mrpRef").ifBlank { curSf7.mrpRef }
                )
            )
            val nextHydro = if (details.has("pendingHydroResult")) details.optString("pendingHydroResult") else serial.hydroResult
            val nextNdt = if (details.has("pendingNdtStatus")) details.optString("pendingNdtStatus") else serial.ndtStatus
            val nextFinal = if (details.has("pendingFinalResult")) details.optString("pendingFinalResult") else serial.finalResult
            val nextPacking = if (details.has("pendingPackingNo")) details.optString("pendingPackingNo") else serial.packingNo
            val inspector = details.optString("pendingInspectorName").ifBlank { actorName }
            Sf7SerialApprovalPatch(
                hydroResult = nextHydro,
                ndtStatus = nextNdt,
                finalResult = nextFinal,
                packingNo = nextPacking,
                inspectorName = inspector,
                remark = mergedRemark
            )
        } else {
            null
        }

        return Sf7ApprovalResolution(
            qcPatch = Sf7QcApprovalPatch(
                result = nextResult,
                acceptedQty = acceptedQty,
                rejectedQty = rejectedQty,
                decision = when (nextResult) {
                    "PASS" -> "ACCEPT"
                    "FAIL" -> "REJECT"
                    else -> "HOLD"
                },
                subStatus = ApprovalStateValues.APPROVED,
                detailsJson = details.toString(),
                remarks = nextRemarks
            ),
            serialPatch = serialPatch
        )
    }

    fun resolveSf7QcRejectionUpdate(
        qc: QcRecord,
        serial: ValveSerialRecord?,
        actorName: String,
        timestamp: String,
        cleanReason: String
    ): Sf7ApprovalResolution {
        val details = runCatching { JSONObject(qc.detailsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val qty = if (qc.inspectedQty > 0.0) qc.inspectedQty else 1.0
        details.put("approvalState", ApprovalStateValues.REJECTED)
        details.put("approvedBy", actorName)
        details.put("approvedAt", timestamp)
        details.put("rejectedReason", cleanReason)

        val serialPatch = if (serial != null) {
            val curSf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(serial)
            val stageIndex = details.optInt("stageIndex", 0)
            val priorSfCode = details.optString("priorSfCode").takeIf { it.isNotBlank() }?.let {
                EnterpriseUpgradeEngine.normalizeSf7Code(it)
            } ?: curSf7.sfCode
            val mergedRemark = EnterpriseUpgradeEngine.mergeSf7Meta(
                existingRemark = serial.remark,
                meta = SerialSf7Meta(
                    sfCode = priorSfCode,
                    warehouse = WarehouseBucket.REJECTION,
                    salesOrderRef = details.optString("salesOrderRef").ifBlank { serial.soNo }.ifBlank { curSf7.salesOrderRef },
                    mrpRef = details.optString("mrpRef").ifBlank { curSf7.mrpRef }
                )
            )
            val priorHydro = if (details.has("priorHydroResult")) details.optString("priorHydroResult") else serial.hydroResult
            val priorNdt = if (details.has("priorNdtStatus")) details.optString("priorNdtStatus") else serial.ndtStatus
            val priorFinal = if (details.has("priorFinalResult")) details.optString("priorFinalResult") else serial.finalResult
            val priorPacking = if (details.has("priorPackingNo")) details.optString("priorPackingNo") else serial.packingNo
            Sf7SerialApprovalPatch(
                hydroResult = if (stageIndex == 2) "FAIL" else priorHydro,
                ndtStatus = priorNdt,
                finalResult = if (stageIndex >= 6) "FAIL" else priorFinal,
                packingNo = priorPacking,
                inspectorName = actorName,
                remark = mergedRemark
            )
        } else {
            null
        }

        return Sf7ApprovalResolution(
            qcPatch = Sf7QcApprovalPatch(
                result = "FAIL",
                acceptedQty = 0.0,
                rejectedQty = qty,
                decision = "REJECT",
                subStatus = ApprovalStateValues.REJECTED,
                detailsJson = details.toString(),
                remarks = "Rejected by $actorName: $cleanReason".take(400)
            ),
            serialPatch = serialPatch
        )
    }

    fun evaluateGrnScOffset(
        sentQty: Double,
        alreadyReceivedQty: Double,
        processedQty: Double,
        unprocessedQty: Double,
        declaredScrapQty: Double,
        cutSampleQty: Double,
        unprocessedStdQty: Double = 0.0
    ): GrnScOffsetEvaluation {
        val openDcBalance = max(0.0, sentQty - alreadyReceivedQty)
        val total = max(0.0, processedQty) + max(0.0, unprocessedQty) + max(0.0, declaredScrapQty) + max(0.0, cutSampleQty) + max(0.0, unprocessedStdQty)
        if (total <= 0.0) {
            return GrnScOffsetEvaluation(
                ok = false,
                totalAccountedQty = total,
                openDcBalance = openDcBalance,
                remainingDcAfterOffset = openDcBalance,
                errorMessage = "Enter at least one quantity across Processed, Unprocessed, Declared Scrap, Cut Sample, or Unprocessed Std Material."
            )
        }
        if (total > openDcBalance + 0.001) {
            return GrnScOffsetEvaluation(
                ok = false,
                totalAccountedQty = total,
                openDcBalance = openDcBalance,
                remainingDcAfterOffset = 0.0,
                errorMessage = "Accounted total ($total) exceeds Open DC Balance ($openDcBalance)."
            )
        }
        return GrnScOffsetEvaluation(
            ok = true,
            totalAccountedQty = total,
            openDcBalance = openDcBalance,
            remainingDcAfterOffset = max(0.0, round((openDcBalance - total) * 1000.0) / 1000.0),
            errorMessage = ""
        )
    }

    fun buildSopDeskStageRows(
        prc: PrcRecord,
        processLogs: List<ProcessLogRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        qcRecords: List<QcRecord>,
        defaultStages: List<String>
    ): List<SopDeskStageRow> {
        val logs = processLogs.filter { it.prcNo == prc.prcNo }
        val challans = outsourceChallans.filter { it.prcNo == prc.prcNo }
        val qcs = qcRecords.filter { it.prcNo == prc.prcNo }

        val stages = runCatching {
            val arr = JSONArray(prc.processRouteJson)
            val parsed = (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i)
                val name = obj?.optString("processName")?.trim() ?: arr.optString(i).trim()
                name.takeIf { it.isNotBlank() }
            }
            parsed.ifEmpty { defaultStages }
        }.getOrDefault(defaultStages)

        return stages.mapIndexed { idx, st ->
            val low = st.trim().lowercase(Locale.US)
            val stLogs = logs.filter { it.stageName.trim().lowercase(Locale.US) == low }
            val inQty = stLogs
                .filter { it.actionType in listOf("LOG", "ADD_LOG", "MOVEMENT") }
                .sumOf { it.acceptedQty }
            val okQty = stLogs
                .filter { it.actionType == "ACCEPT" }
                .sumOf { it.acceptedQty }
            val rejLogs = stLogs.sumOf { it.rejectedQty }
            val rejQcs = qcs.filter { it.processName.trim().lowercase(Locale.US) == low }.sumOf { it.rejectedQty }
            val outsourced = challans.filter { it.processName.trim().lowercase(Locale.US) == low }.sumOf { it.pendingQty }
            val target = prc.qty
            val doneTotal = okQty + rejLogs
            val pendingProd = max(0.0, inQty - doneTotal)
            val stock = max(0.0, okQty)
            val prodReq = max(0.0, target - doneTotal - outsourced)
            SopDeskStageRow(
                seq = idx + 1,
                stageName = st,
                outsourcedQty = outsourced,
                inQty = inQty,
                okQty = okQty,
                rejFoundQty = rejQcs,
                rejQty = rejLogs,
                pendingProdQty = pendingProd,
                stockQty = stock,
                prodReqQty = prodReq
            )
        }
    }

    fun buildSopMaterialCards(
        prc: PrcRecord,
        items: List<ItemRecord>,
        storeTxns: List<StoreTxnRecord>,
        bomMaterials: List<ItemWorkbenchCatalog.MaterialRow>,
        prcMaterials: List<ProductionCatalog.PrcRequiredMaterialLine> = emptyList()
    ): List<SopMaterialDetailCard> {
        val mult = max(1.0, prc.qty)
        val issuedByItem = mutableMapOf<String, Double>()
        val binByItem = mutableMapOf<String, String>()
        storeTxns.forEach { t ->
            val k = t.itemName.trim().lowercase(Locale.US)
            if (k.isBlank()) return@forEach
            if ((t.txnType == "STORE_LOCATION" || t.txnType == "GRN") && (t.rack.isNotBlank() || t.location.isNotBlank())) {
                val binLabel = listOf(t.rack.trim(), t.location.trim()).filter { it.isNotBlank() }.joinToString(" • ")
                if (binLabel.isNotBlank() && (!binByItem.containsKey(k) || t.txnType == "STORE_LOCATION")) {
                    binByItem[k] = binLabel
                }
            }
            if (t.txnType == "RM_ISSUE" && t.prcNo == prc.prcNo && (t.status == "ISSUED" || t.status == "COMPLETED")) {
                issuedByItem[k] = (issuedByItem[k] ?: 0.0) + t.qty
            }
        }
        val prcLineByItem = prcMaterials.associateBy { it.itemName.trim().lowercase(Locale.US) }

        return bomMaterials.map { m ->
            val key = m.componentName.trim().lowercase(Locale.US)
            val it = items.firstOrNull { it.itemName.trim().equals(m.componentName.trim(), ignoreCase = true) }
            val prcLn = prcLineByItem[key]
            val roQty = round(m.requiredQty * mult * 1000.0) / 1000.0
            val rsQty = round((issuedByItem[key] ?: 0.0) * 1000.0) / 1000.0
            val urQty = max(0.0, round((roQty - rsQty) * 1000.0) / 1000.0)
            val rackBin = prcLn?.rackBin?.ifBlank { null } ?: binByItem[key] ?: "BIN-GEN"
            SopMaterialDetailCard(
                itemName = m.componentName,
                stageUsed = m.requiredInProcess.ifBlank { "Cutting" },
                uom = m.uom.ifBlank { it?.uom ?: "NOS" },
                roQty = roQty,
                soQty = it?.stockQty ?: 0.0,
                urQty = urQty,
                rsQty = rsQty,
                unitCost = if (m.unitCost > 0.0) m.unitCost else (it?.price ?: 0.0),
                rackBin = rackBin,
                pickedBy = prcLn?.pickedBy.orEmpty(),
                pickedAt = prcLn?.pickedAt.orEmpty()
            )
        }.sortedWith(compareBy<SopMaterialDetailCard> { it.rackBin.lowercase(Locale.US) }.thenBy { it.itemName.lowercase(Locale.US) })
    }

    // --- 3. 5-BUCKET PENDING SO DISPATCH DASHBOARD ---

    fun computePendingSoDispatchBuckets(
        salesDocs: List<SalesDocRecord>,
        financeVouchers: List<FinanceVoucherRecord>,
        prcOrders: List<PrcRecord>,
        valveSerials: List<ValveSerialRecord>,
        qaRecords: List<QaComplianceRecord>
    ): List<SoDispatchBucketRow> {
        return salesDocs
            .filter { it.docType == "SALES_ORDER" && it.status != "CANCELLED" && it.status != "REGRETTED" }
            .map { so ->
                val gov = EnterpriseUpgradeEngine.parseSalesGovernanceMeta(so)
                val qap = ValveLifecycleEngine.parseSalesQapMeta(so.remark)
                val lines = GvplSalesCatalog.parseSalesLines(so.itemsJson)
                val orderQty = lines.sumOf { it.qty }

                val linkedInvs = financeVouchers.filter { v ->
                    (v.voucherType == "SALES_INVOICE" || v.voucherType == "EXPORT_INVOICE") &&
                        v.status != "CANCELLED" &&
                        (v.soOrPoNo == so.docNo || EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(v).salesOrderRef == so.docNo)
                }
                val invoicedQty = linkedInvs.sumOf { inv ->
                    val invMeta = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(inv)
                    if (invMeta.pickedSerials.isNotEmpty()) invMeta.pickedSerials.size.toDouble()
                    else EnterpriseEngines.parseVoucherLines(inv.itemsJson).sumOf { it.qty }
                }

                val closeShortQty = if (so.status == "SHORT_CLOSED") max(0.0, orderQty - invoicedQty) else gov.closeShortQty
                val dueQty = max(0.0, orderQty - invoicedQty - closeShortQty)
                val inProcessQty = prcOrders
                    .filter { it.soNo == so.docNo && (it.status == "IN_PROGRESS" || it.status == "PLANNING") }
                    .sumOf { max(0.0, it.qty - it.completedQty - it.rejectedQty) }

                val fgSerials = valveSerials.filter { s ->
                    val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
                    (s.soNo == so.docNo || sf7.salesOrderRef == so.docNo) && sf7.warehouse == WarehouseBucket.FG
                }

                val dossierMissing = mutableListOf<String>()
                val allSerials = valveSerials.filter { it.soNo == so.docNo || EnterpriseUpgradeEngine.inferSf7FromSerial(it).salesOrderRef == so.docNo }
                if (allSerials.isNotEmpty() && allSerials.none { it.hydroResult == "PASS" }) {
                    dossierMissing += "API 598 Hydro/Seat Cert"
                }
                if (allSerials.isNotEmpty() && allSerials.any { it.mtcNo.isBlank() }) {
                    dossierMissing += "EN 10204 MTC Book"
                }
                if (gov.isIbrOrder || (qap.inspectionAgency.isNotBlank() && !qap.inspectionAgency.lowercase(Locale.US).contains("in-house"))) {
                    val tpiOk = qaRecords.any { it.recordType == "TPI_INSPECTION" && it.soNo == so.docNo && it.status == "RELEASED" }
                    if (!tpiOk) dossierMissing += "TPI / IBR Release Note (IRN)"
                }

                SoDispatchBucketRow(
                    soId = so.id,
                    soNo = so.docNo,
                    soDate = so.docDate,
                    deliveryDate = so.deliveryDate,
                    customerName = so.customerName,
                    isIbrOrder = gov.isIbrOrder,
                    approvalState = gov.approvalState,
                    orderQty = orderQty,
                    invoicedQty = invoicedQty,
                    inProcessQty = inProcessQty,
                    closeShortQty = closeShortQty,
                    dueQty = dueQty,
                    fgAvailableSerialCount = fgSerials.size,
                    dossierReady = dossierMissing.isEmpty(),
                    dossierMissing = dossierMissing
                )
            }
    }

    // --- 4. 360-DEGREE GLOBAL TRACEABILITY EXPLORER ---

    fun build360TraceabilityDossier(
        rawQuery: String,
        salesDocs: List<SalesDocRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        prcOrders: List<PrcRecord>,
        processLogs: List<ProcessLogRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        qcRecords: List<QcRecord>,
        qaComplianceRecords: List<QaComplianceRecord>,
        valveSerials: List<ValveSerialRecord>,
        dispatchRecords: List<DispatchRecord>,
        financeVouchers: List<FinanceVoucherRecord>,
        ibrMtcs: List<IbrMtcRecord>,
        ibrLogs: List<IbrLogRecord>
    ): TraceabilityDossier360 {
        val q = rawQuery.trim().lowercase(Locale.US)
        if (q.isBlank()) {
            return TraceabilityDossier360(
                query = "",
                matchedType = "NONE",
                headline = "Enter a Valve Serial, Heat No., SO No., PRC No., GRN No., or Invoice No.",
                salesSection = TraceabilitySalesSection(emptyList(), emptyList(), false),
                procurementAndRawSection = TraceabilityProcurementSection(emptyList(), emptyList(), emptyList(), emptyList(), emptyList()),
                subcontractSection = TraceabilitySubcontractSection(emptyList(), emptyList(), 0),
                manufacturingAndQaSection = TraceabilityMfgQaSection(emptyList(), emptyList(), emptyList(), emptyList()),
                fgAndDispatchSection = TraceabilityDispatchSection(emptyList(), emptyList(), emptyList())
            )
        }

        val serialHits = valveSerials.filter {
            it.serialNo.lowercase(Locale.US).contains(q) ||
                it.bodyHeatNo.lowercase(Locale.US).contains(q) ||
                it.bonnetHeatNo.lowercase(Locale.US).contains(q) ||
                it.trimHeatNo.lowercase(Locale.US).contains(q) ||
                it.soNo.lowercase(Locale.US).contains(q) ||
                it.prcNo.lowercase(Locale.US).contains(q) ||
                it.invoiceNo.lowercase(Locale.US).contains(q) ||
                it.dcNo.lowercase(Locale.US).contains(q)
        }
        val soHitsDirect = salesDocs.filter { it.docType == "SALES_ORDER" && it.docNo.lowercase(Locale.US).contains(q) }
        val prcHitsDirect = prcOrders.filter {
            it.prcNo.lowercase(Locale.US).contains(q) || it.heatNo.lowercase(Locale.US).contains(q) || it.soNo.lowercase(Locale.US).contains(q)
        }
        val storeHitsDirect = storeTxns.filter {
            it.docNo.lowercase(Locale.US).contains(q) ||
                it.heatBatchNo.lowercase(Locale.US).contains(q) ||
                it.poNo.lowercase(Locale.US).contains(q) ||
                it.prcNo.lowercase(Locale.US).contains(q)
        }
        val invHitsDirect = financeVouchers.filter {
            it.voucherNo.lowercase(Locale.US).contains(q) || it.soOrPoNo.lowercase(Locale.US).contains(q)
        }

        val soSet = linkedSetOf<String>()
        val prcSet = linkedSetOf<String>()
        val heatSet = linkedSetOf<String>()
        val poSet = linkedSetOf<String>()
        val invSet = linkedSetOf<String>()

        serialHits.forEach { s ->
            if (s.soNo.isNotBlank()) soSet += s.soNo
            val sf7 = EnterpriseUpgradeEngine.inferSf7FromSerial(s)
            if (sf7.salesOrderRef.isNotBlank()) soSet += sf7.salesOrderRef
            if (s.prcNo.isNotBlank()) prcSet += s.prcNo
            if (s.bodyHeatNo.isNotBlank()) heatSet += s.bodyHeatNo
            if (s.bonnetHeatNo.isNotBlank()) heatSet += s.bonnetHeatNo
            if (s.trimHeatNo.isNotBlank()) heatSet += s.trimHeatNo
            if (s.invoiceNo.isNotBlank()) invSet += s.invoiceNo
        }
        soHitsDirect.forEach { soSet += it.docNo }
        prcHitsDirect.forEach { p ->
            prcSet += p.prcNo
            if (p.soNo.isNotBlank()) soSet += p.soNo
            if (p.heatNo.isNotBlank()) heatSet += p.heatNo
        }
        storeHitsDirect.forEach { t ->
            if (t.prcNo.isNotBlank()) prcSet += t.prcNo
            if (t.heatBatchNo.isNotBlank()) heatSet += t.heatBatchNo
            if (t.poNo.isNotBlank()) poSet += t.poNo
            val wh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(t)
            if (wh.salesOrderRef.isNotBlank()) soSet += wh.salesOrderRef
        }
        invHitsDirect.forEach { inv ->
            invSet += inv.voucherNo
            if (inv.soOrPoNo.isNotBlank()) soSet += inv.soOrPoNo
            val im = EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(inv)
            if (im.salesOrderRef.isNotBlank()) soSet += im.salesOrderRef
        }

        val prcs = prcOrders.filter { it.prcNo in prcSet || (it.soNo.isNotBlank() && it.soNo in soSet) || (it.heatNo.isNotBlank() && it.heatNo in heatSet) }
        prcs.forEach { p ->
            prcSet += p.prcNo
            if (p.soNo.isNotBlank()) soSet += p.soNo
            if (p.heatNo.isNotBlank()) heatSet += p.heatNo
        }

        val serialHitIds = serialHits.map { it.id }.toSet()
        val serials = valveSerials.filter { s ->
            s.id in serialHitIds ||
                s.prcNo in prcSet ||
                s.soNo in soSet ||
                EnterpriseUpgradeEngine.inferSf7FromSerial(s).salesOrderRef in soSet ||
                s.bodyHeatNo in heatSet ||
                s.invoiceNo in invSet
        }
        val salesOrders = salesDocs.filter { it.docType == "SALES_ORDER" && it.docNo in soSet }
        val storeHitIds = storeHitsDirect.map { it.id }.toSet()
        val storeTxnsMatched = storeTxns.filter { t ->
            val wh = EnterpriseUpgradeEngine.parseStoreWarehouseMeta(t)
            t.id in storeHitIds || t.prcNo in prcSet || t.heatBatchNo in heatSet || wh.salesOrderRef in soSet || t.poNo in poSet
        }
        storeTxnsMatched.forEach { t ->
            if (t.poNo.isNotBlank()) poSet += t.poNo
            if (t.heatBatchNo.isNotBlank()) heatSet += t.heatBatchNo
        }

        val purchaseDocsMatched = purchaseDocs.filter {
            it.docNo in poSet || it.docNo.lowercase(Locale.US).contains(q) || (it.refNo.isNotBlank() && it.refNo in soSet)
        }
        val challans = outsourceChallans.filter {
            it.prcNo in prcSet || EnterpriseUpgradeEngine.parseOutsourceScoMeta(it).salesOrderRef in soSet || it.challanNo.lowercase(Locale.US).contains(q)
        }
        val pLogs = processLogs.filter { it.prcNo in prcSet }
        val serialNosSet = serials.map { it.serialNo }.toSet()
        val qcs = qcRecords.filter { qc ->
            val ser = runCatching { JSONObject(qc.detailsJson.ifBlank { "{}" }).optString("serialNo", "") }.getOrDefault("")
            qc.prcNo in prcSet || qc.heatNo in heatSet || (ser.isNotBlank() && ser in serialNosSet) || qc.reportNo.lowercase(Locale.US).contains(q)
        }
        val tpis = qaComplianceRecords.filter {
            it.soNo in soSet || it.prcNo in prcSet || it.docNo.lowercase(Locale.US).contains(q)
        }
        val disps = dispatchRecords.filter {
            it.soNo in soSet || it.prcNo in prcSet || it.invoiceNo in invSet || it.dispatchNo.lowercase(Locale.US).contains(q)
        }
        val invs = financeVouchers.filter { v ->
            (v.voucherType == "SALES_INVOICE" || v.voucherType == "EXPORT_INVOICE") &&
                (v.voucherNo in invSet || v.soOrPoNo in soSet || EnterpriseUpgradeEngine.parseInvoiceGovernanceMeta(v).salesOrderRef in soSet)
        }
        val mtcs = ibrMtcs.filter { it.heatNo in heatSet || it.no.lowercase(Locale.US).contains(q) }
        val ilogs = ibrLogs.filter { it.orderNo in soSet || (it.prcNo.isNotBlank() && it.prcNo in prcSet) || it.srNo.lowercase(Locale.US).contains(q) }

        val matchedType = when {
            serialHits.isNotEmpty() -> "SERIAL"
            soHitsDirect.isNotEmpty() -> "SO"
            prcHitsDirect.isNotEmpty() -> "PRC"
            invHitsDirect.isNotEmpty() -> "INVOICE"
            storeHitsDirect.isNotEmpty() -> if (storeHitsDirect.first().heatBatchNo.lowercase(Locale.US).contains(q)) "HEAT" else "GRN"
            else -> "NONE"
        }

        val headline = if (matchedType == "NONE") {
            "No linked records found for \"$rawQuery\"."
        } else {
            "$matchedType Traceability: ${salesOrders.size} SO | ${serials.size} Serials | ${heatSet.size} Heats | ${qcs.size} QC Docs | ${invs.size} Invoices"
        }

        return TraceabilityDossier360(
            query = rawQuery,
            matchedType = matchedType,
            headline = headline,
            salesSection = TraceabilitySalesSection(
                salesOrders = salesOrders,
                customers = salesOrders.map { it.customerName }.filter { it.isNotBlank() }.distinct(),
                isIbr = salesOrders.any { EnterpriseUpgradeEngine.parseSalesGovernanceMeta(it).isIbrOrder }
            ),
            procurementAndRawSection = TraceabilityProcurementSection(
                purchaseDocs = purchaseDocsMatched,
                storeTxns = storeTxnsMatched,
                ibrMtcs = mtcs,
                ibrLogs = ilogs,
                heatNumbers = heatSet.toList()
            ),
            subcontractSection = TraceabilitySubcontractSection(
                challans = challans,
                vendors = challans.map { it.vendorName }.filter { it.isNotBlank() }.distinct(),
                dcCount = storeTxnsMatched.count { it.txnType == "OUT_CHALLAN" }
            ),
            manufacturingAndQaSection = TraceabilityMfgQaSection(
                prcs = prcs,
                processLogs = pLogs,
                qcRecords = qcs,
                tpiRecords = tpis
            ),
            fgAndDispatchSection = TraceabilityDispatchSection(
                serials = serials,
                dispatches = disps,
                invoices = invs
            )
        )
    }

    // --- 5. OPT-IN DUAL ENTERPRISE DEMO SCENARIO GENERATOR ---

    fun buildDualEnterpriseDemoBundle(fy: String, actorName: String): DemoScenarioBundle {
        val today = "26-12-2026"
        val deliv1 = "15-01-2027"
        val deliv2 = "25-01-2027"

        val items = listOf(
            "demo_fg_gate_6_wcb" to ItemRecord(
                itemType = "FINISH_GOODS",
                itemCode = "FG-GV150-6WCB",
                itemName = "6\" 150# GATE VALVE WCB FLANGED RF (IBR)",
                category = "GATE VALVE",
                groupName = "CAST GATE VALVE 150# WCB",
                materialGrade = "ASTM A216 WCB",
                uom = "NOS",
                hsnCode = "84818030",
                gstPercent = 18.0,
                price = 28500.0,
                weightKg = 84.0,
                minStockQty = 2.0,
                stockQty = 0.0,
                wipQty = 5.0,
                demandQty = 5.0,
                mfgStatus = "Order Specific",
                makeBrand = "GVPL",
                packingType = "Wooden Crate",
                bomSummary = EnterpriseUpgradeEngine.mergeItemPolicyMeta(
                    "6\" 150# WCB MACHINED BODY (SFG)|1\n6\" 150# WCB BONNET & WEDGE SET|1",
                    ItemPolicyMeta("MANUFACTURE", "SERIALIZED", "QC_REQUIRED", WarehouseBucket.FG, "GV6", 14)
                ),
                remark = "IBR Boiler Service Valve"
            ),
            "demo_sfg_body_6_wcb" to ItemRecord(
                itemType = "SEMI_FINISH",
                itemCode = "SF-BD150-6WCB",
                itemName = "6\" 150# WCB MACHINED BODY (SFG)",
                category = "SEMI FINISH",
                materialGrade = "ASTM A216 WCB",
                uom = "NOS",
                hsnCode = "73259999",
                gstPercent = 18.0,
                price = 11200.0,
                weightKg = 48.0,
                minStockQty = 5.0,
                stockQty = 3.0,
                wipQty = 5.0,
                demandQty = 5.0,
                mfgStatus = "Regular",
                makeBrand = "GVPL",
                packingType = "Pallet",
                bomSummary = EnterpriseUpgradeEngine.mergeItemPolicyMeta(
                    "6\" 150# WCB RAW BODY CASTING|1",
                    ItemPolicyMeta("MANUFACTURE", "LOT_HEAT", "QC_REQUIRED", WarehouseBucket.SFG, "SF6", 7)
                ),
                remark = "Sub-assembly Machined Body"
            ),
            "demo_rm_cast_6_wcb" to ItemRecord(
                itemType = "RAW_MATERIAL",
                itemCode = "RM-CST150-6WCB",
                itemName = "6\" 150# WCB RAW BODY CASTING",
                category = "CASTING",
                materialGrade = "ASTM A216 WCB",
                uom = "NOS",
                hsnCode = "73259999",
                gstPercent = 18.0,
                price = 6800.0,
                weightKg = 54.0,
                minStockQty = 4.0,
                stockQty = 5.0,
                demandQty = 5.0,
                pendingQcQty = 2.0,
                mfgStatus = "Regular",
                makeBrand = "Foundry",
                packingType = "Loose",
                bomSummary = EnterpriseUpgradeEngine.mergeItemPolicyMeta(
                    "",
                    ItemPolicyMeta("PURCHASE", "LOT_HEAT", "QC_REQUIRED", WarehouseBucket.RAW, "HTWCB", 10)
                ),
                remark = "IBR Form III-C mandatory foundry casting"
            ),
            "demo_fg_gate_2_a105" to ItemRecord(
                itemType = "FINISH_GOODS",
                itemCode = "FG-GV300-2A105",
                itemName = "2\" 300# FORGED GATE VALVE A-105 RF",
                category = "GATE VALVE",
                groupName = "FORGED GATE VALVE 300# A105",
                materialGrade = "ASTM A 105",
                uom = "NOS",
                hsnCode = "84818030",
                gstPercent = 18.0,
                price = 6400.0,
                weightKg = 11.5,
                minStockQty = 10.0,
                demandQty = 10.0,
                mfgStatus = "Regular",
                makeBrand = "GVPL",
                packingType = "Wooden Box",
                bomSummary = EnterpriseUpgradeEngine.mergeItemPolicyMeta(
                    "90MM ROUND BAR ASTM A105|12",
                    ItemPolicyMeta("MANUFACTURE", "SERIALIZED", "QC_REQUIRED", WarehouseBucket.FG, "GV2", 10)
                ),
                remark = "Non-IBR API 602 Ready for MRP Demo"
            ),
            "demo_rm_bar_90_a105" to ItemRecord(
                itemType = "RAW_MATERIAL",
                itemCode = "RM-BAR90-A105",
                itemName = "90MM ROUND BAR ASTM A105",
                category = "ROUND BAR",
                materialGrade = "ASTM A 105",
                uom = "KGS",
                hsnCode = "72141090",
                gstPercent = 18.0,
                price = 82.0,
                weightKg = 1.0,
                minStockQty = 100.0,
                stockQty = 40.0,
                demandQty = 120.0,
                mfgStatus = "Regular",
                makeBrand = "Mill",
                packingType = "Bundle",
                bomSummary = EnterpriseUpgradeEngine.mergeItemPolicyMeta(
                    "",
                    ItemPolicyMeta("PURCHASE", "LOT_HEAT", "QC_REQUIRED", WarehouseBucket.RAW, "HTA105", 5)
                ),
                remark = "Net shortage 80 KGS for Non-IBR 2\" SO"
            )
        )

        val boms = listOf(
            "demo_bom_sfg_6wcb" to BomDefinitionRecord(
                parentItemId = "demo_sfg_body_6_wcb",
                parentItemCode = "SF-BD150-6WCB",
                parentItemName = "6\" 150# WCB MACHINED BODY (SFG)",
                drawingNo = "DRG-SFG-6WCB-01",
                drawingRev = "R1",
                revisionDate = today,
                bomLinesJson = JSONArray().put(JSONObject().apply {
                    put("partCode", "RM-CST150-6WCB")
                    put("partName", "6\" 150# WCB RAW BODY CASTING")
                    put("componentType", "RAW_MATERIAL")
                    put("materialGrade", "ASTM A216 WCB")
                    put("qtyPerValve", 1.0)
                    put("uom", "NOS")
                    put("unitCost", 6800.0)
                    put("stageUsed", "VMC Machining")
                    put("remark", "Subcontract CNC Turning + In-House VMC")
                }).toString(),
                workbenchJson = JSONObject().apply {
                    put("multiLevelHeader", JSONObject().apply {
                        put("bomNumber", "BOM-SFG-6WCB")
                        put("bomType", "SUB_ASSEMBLY")
                        put("effectiveFromDate", "01-04-2026")
                        put("effectiveToDate", "31-03-2028")
                        put("gadRef", "GAD-6WCB-150")
                        put("qapRef", "QAP-IBR-6WCB")
                        put("leadTimeDays", 7)
                    })
                    put("routingSteps", JSONArray().apply {
                        put(JSONObject().put("seq", 1).put("processNo", "OP-10").put("processName", "CNC Machining").put("workCenter", "Rajkot Job-Work Vendor").put("executionType", "SUBCONTRACT").put("requiresQcInspection", true).put("leadTimeDays", 4).put("processCost", 950.0))
                        put(JSONObject().put("seq", 2).put("processNo", "OP-20").put("processName", "VMC Machining").put("workCenter", "In-House VMC-01").put("executionType", "INSIDE").put("requiresQcInspection", true).put("leadTimeDays", 3).put("processCost", 650.0))
                    })
                }.toString(),
                totalEstCost = 8400.0,
                status = "ACTIVE",
                remark = "Sub-Assembly BOM for 6\" WCB Body"
            ),
            "demo_bom_fg_6wcb" to BomDefinitionRecord(
                parentItemId = "demo_fg_gate_6_wcb",
                parentItemCode = "FG-GV150-6WCB",
                parentItemName = "6\" 150# GATE VALVE WCB FLANGED RF (IBR)",
                drawingNo = "GAD-6WCB-150",
                drawingRev = "R2",
                revisionDate = today,
                bomLinesJson = JSONArray().put(JSONObject().apply {
                    put("partCode", "SF-BD150-6WCB")
                    put("partName", "6\" 150# WCB MACHINED BODY (SFG)")
                    put("componentType", "SEMI_FINISH")
                    put("materialGrade", "ASTM A216 WCB")
                    put("qtyPerValve", 1.0)
                    put("uom", "NOS")
                    put("unitCost", 11200.0)
                    put("stageUsed", "Assembly")
                    put("childBomId", "demo_bom_sfg_6wcb")
                    put("childBomNo", "BOM-SFG-6WCB")
                    put("remark", "Linked Multi-Level SFG Child BOM")
                }).toString(),
                workbenchJson = JSONObject().apply {
                    put("multiLevelHeader", JSONObject().apply {
                        put("bomNumber", "BOM-FG-6WCB-IBR")
                        put("bomType", "MAIN_VALVE")
                        put("effectiveFromDate", "01-04-2026")
                        put("effectiveToDate", "31-03-2028")
                        put("gadRef", "GAD-6WCB-150")
                        put("qapRef", "QAP-IBR-6WCB")
                        put("leadTimeDays", 14)
                    })
                }.toString(),
                totalEstCost = 12720.0,
                status = "ACTIVE",
                remark = "Multi-Level IBR 6\" Gate Valve BOM"
            ),
            "demo_bom_fg_2a105" to BomDefinitionRecord(
                parentItemId = "demo_fg_gate_2_a105",
                parentItemCode = "FG-GV300-2A105",
                parentItemName = "2\" 300# FORGED GATE VALVE A-105 RF",
                drawingNo = "GAD-2A105-300",
                drawingRev = "R0",
                revisionDate = today,
                bomLinesJson = JSONArray().put(JSONObject().apply {
                    put("partCode", "RM-BAR90-A105")
                    put("partName", "90MM ROUND BAR ASTM A105")
                    put("componentType", "RAW_MATERIAL")
                    put("materialGrade", "ASTM A 105")
                    put("qtyPerValve", 12.0)
                    put("uom", "KGS")
                    put("unitCost", 82.0)
                    put("stageUsed", "Cutting")
                }).toString(),
                workbenchJson = JSONObject().apply {
                    put("multiLevelHeader", JSONObject().apply {
                        put("bomNumber", "BOM-FG-2A105")
                        put("bomType", "MAIN_VALVE")
                        put("effectiveFromDate", "01-04-2026")
                        put("gadRef", "GAD-2A105-300")
                        put("qapRef", "QAP-API602-STD")
                        put("leadTimeDays", 10)
                    })
                }.toString(),
                totalEstCost = 1480.0,
                status = "ACTIVE",
                remark = "Non-IBR Forged Gate Valve BOM"
            )
        )

        val so1No = "SO/$fy/901"
        val so2No = "SO/$fy/902"
        val salesDocs = listOf(
            "demo_so_ibr_901" to SalesDocRecord(
                docType = "SALES_ORDER",
                docNo = so1No,
                docDate = today,
                customerName = "HAWA ENGINEERS LTD.",
                customerGstin = "24AAACH1234F1Z5",
                currency = "INR",
                gstType = "LOCAL",
                refNo = "PO-HAWA-IBR-601",
                refDate = today,
                deliveryDate = deliv1,
                feasibleStatus = "FEASIBLE",
                status = "APPROVED",
                itemsJson = GvplSalesCatalog.serializeSalesLines(
                    listOf(SalesLineItem(itemName = "6\" 150# GATE VALVE WCB FLANGED RF (IBR)", uom = "NOS", qty = 5.0, price = 28500.0, gstPercent = 18.0, hsnCode = "84818030", deliveryDate = deliv1))
                ),
                subTotal = 142500.0,
                cgstAmount = 12825.0,
                sgstAmount = 12825.0,
                netAmount = 168150.0,
                termsAndConditions = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                    "IBR Form III-C + TUV Witness mandatory.",
                    SalesGovernanceMeta("IBR_ORDER", "EXW", "30 Days Against Dispatch", "Dedicated Truck", "IBR-BLR-06", true, 0.0, ApprovalStateValues.APPROVED, actorName, today, "", so1No)
                ),
                approvedBy = actorName,
                approvedDate = today,
                createdByName = actorName,
                updatedByName = actorName,
                remark = ValveLifecycleEngine.mergeSalesQapMeta(
                    "Enterprise Demo Scenario 1: IBR 6\" Gate Valve",
                    SalesQapMeta("API 600", "150#", "6\" / DN150", "Flanged RF", "IBR (Indian Boiler Regulations)", "APPROVED", "QAP-IBR-6WCB", "APPROVED", "GAD-6WCB-150")
                )
            ),
            "demo_so_nonibr_902" to SalesDocRecord(
                docType = "SALES_ORDER",
                docNo = so2No,
                docDate = today,
                customerName = "JAIN ENTERPRISE",
                customerGstin = "24AABCJ9988D1Z2",
                currency = "INR",
                gstType = "LOCAL",
                refNo = "PO-JE-300-20",
                refDate = today,
                deliveryDate = deliv2,
                feasibleStatus = "FEASIBLE",
                status = "APPROVED",
                itemsJson = GvplSalesCatalog.serializeSalesLines(
                    listOf(SalesLineItem(itemName = "2\" 300# FORGED GATE VALVE A-105 RF", uom = "NOS", qty = 10.0, price = 6400.0, gstPercent = 18.0, hsnCode = "84818030", deliveryDate = deliv2))
                ),
                subTotal = 64000.0,
                cgstAmount = 5760.0,
                sgstAmount = 5760.0,
                netAmount = 75520.0,
                termsAndConditions = EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(
                    "Standard Non-IBR API 602 order ready for live MRP testing.",
                    SalesGovernanceMeta("DOMESTIC", "EXW", "45 Days Net", "Road Transport", "", false, 0.0, ApprovalStateValues.APPROVED, actorName, today, "", so2No)
                ),
                approvedBy = actorName,
                approvedDate = today,
                createdByName = actorName,
                updatedByName = actorName,
                remark = "Enterprise Demo Scenario 2: Non-IBR 2\" Forged Gate Valve (Ready for MRP Run)"
            )
        )

        val poNo = "PO/$fy/901"
        val prNo = "PR/$fy/901"
        val mrpNo = "MRP/$fy/901"
        val prcNo = "PRC/$fy/901"
        val scoNo = "VC/$fy/901"

        val purchaseDocs = listOf(
            "demo_pr_wcb_901" to PurchaseDocRecord(
                docType = "INDENT",
                docNo = prNo,
                docDate = today,
                deliveryDate = deliv1,
                partyName = "MRP AUTO INDENT",
                refNo = so1No,
                indentRefNo = mrpNo,
                itemName = "6\" 150# WCB RAW BODY CASTING",
                uom = "NOS",
                orderQty = 7.0,
                receiveQty = 7.0,
                pendingQty = 0.0,
                rate = 6800.0,
                subTotal = 47600.0,
                netAmount = 56168.0,
                leadTimeDays = 10,
                termsText = EnterpriseUpgradeEngine.mergePurchaseGovernanceMeta(
                    "Linked to IBR SO.",
                    PurchaseGovernanceMeta(so1No, mrpNo, true, ApprovalStateValues.APPROVED, actorName, today, "")
                ),
                status = "COMPLETED",
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(
                    listOf(PurchaseLineItem(itemName = "6\" 150# WCB RAW BODY CASTING", hsnCode = "73259999", uom = "NOS", qty = 7.0, receiveQty = 7.0, rate = 6800.0, gstPercent = 18.0))
                ),
                remark = "MRP Auto Indent | SO: $so1No"
            ),
            "demo_po_wcb_901" to PurchaseDocRecord(
                docType = "PO",
                docNo = poNo,
                docDate = today,
                deliveryDate = deliv1,
                partyName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.",
                gstin = "24AAACS5521L1Z8",
                refNo = so1No,
                indentRefNo = prNo,
                itemName = "6\" 150# WCB RAW BODY CASTING",
                uom = "NOS",
                orderQty = 7.0,
                receiveQty = 7.0,
                pendingQty = 0.0,
                rate = 6800.0,
                subTotal = 47600.0,
                netAmount = 56168.0,
                leadTimeDays = 10,
                termsText = EnterpriseUpgradeEngine.mergePurchaseGovernanceMeta(
                    "EN 10204 3.1 + IBR Form III-C required with delivery.",
                    PurchaseGovernanceMeta(so1No, mrpNo, true, ApprovalStateValues.APPROVED, actorName, today, "")
                ),
                status = "COMPLETED",
                lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(
                    listOf(PurchaseLineItem(itemName = "6\" 150# WCB RAW BODY CASTING", hsnCode = "73259999", uom = "NOS", qty = 7.0, receiveQty = 7.0, rate = 6800.0, gstPercent = 18.0))
                ),
                remark = "SO: $so1No | MRP: $mrpNo"
            )
        )

        val storeTxns = listOf(
            "demo_grn_wcb_pass_901" to StoreTxnRecord(
                txnType = "GRN",
                docNo = "GRN/$fy/901",
                txnDate = today,
                grnType = "Purchase",
                partyName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.",
                poNo = poNo,
                prcNo = prcNo,
                challanInvNo = "STF/26/901",
                itemName = "6\" 150# WCB RAW BODY CASTING",
                itemCategory = "RAW_MATERIAL",
                uom = "NOS",
                location = "RAW",
                rack = "IBR-A1",
                heatBatchNo = "HT-WCB-901",
                qty = 5.0,
                acceptedQty = 5.0,
                price = 6800.0,
                finalStore = true,
                issuedTo = "RAW",
                lineItemsText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                    "[]",
                    StoreWarehouseMeta(WarehouseBucket.RAW, "", "", "STORE", so1No, mrpNo, "", "", "", "IBR-IIIC-901 / MTC-3.1", ApprovalStateValues.APPROVED, actorName, today)
                ),
                status = "COMPLETED",
                remark = "IBR Form III-C + MTC 3.1 Verified"
            ),
            "demo_grn_wcb_hold_902" to StoreTxnRecord(
                txnType = "GRN",
                docNo = "GRN/$fy/902",
                txnDate = today,
                grnType = "Purchase",
                partyName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.",
                poNo = poNo,
                challanInvNo = "STF/26/902",
                itemName = "6\" 150# WCB RAW BODY CASTING",
                itemCategory = "RAW_MATERIAL",
                uom = "NOS",
                location = "QUARANTINE",
                rack = "IQC-HOLD",
                heatBatchNo = "HT-WCB-902",
                qty = 2.0,
                stockBefore = 5.0,
                price = 6800.0,
                issuedTo = "QUARANTINE",
                lineItemsText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                    "[]",
                    StoreWarehouseMeta(WarehouseBucket.QUARANTINE, "", "", "STORE", so1No, mrpNo, "", "", "", "", ApprovalStateValues.PENDING_APPROVAL)
                ),
                status = "PENDING",
                remark = "Quarantine IQC Hold - Pending IBR Form III-C Verification"
            ),
            "demo_miv_wcb_subcon_901" to StoreTxnRecord(
                txnType = "RM_ISSUE",
                docNo = "MIV/$fy/901",
                txnDate = today,
                partyName = "RADHARAMAN INDUTRIES",
                prcNo = prcNo,
                challanInvNo = "DC/$fy/901",
                itemName = "6\" 150# WCB RAW BODY CASTING",
                itemCategory = "RAW_MATERIAL",
                uom = "NOS",
                location = "SUBCONTRACT_VENDOR",
                rack = "JOBWORK",
                heatBatchNo = "HT-WCB-901",
                qty = 5.0,
                acceptedQty = 5.0,
                stockBefore = 5.0,
                price = 6800.0,
                returnable = true,
                issuedTo = "SUBCONTRACTOR",
                lineItemsText = EnterpriseUpgradeEngine.mergeStoreWarehouseMeta(
                    "[]",
                    StoreWarehouseMeta(WarehouseBucket.SUBCONTRACT_VENDOR, "MR/$fy/901", "MIV/$fy/901", "SUBCONTRACTOR", so1No, mrpNo, scoNo, "DC/$fy/901", "", "IBR-IIIC-901", ApprovalStateValues.APPROVED, actorName, today)
                ),
                status = "ISSUED",
                remark = "Issued via MIV to Subcontractor with Returnable DC"
            )
        )

        val outsourceChallans = listOf(
            "demo_sco_wcb_901" to OutsourceChallanRecord(
                challanNo = scoNo,
                challanDate = today,
                deliveryDate = "05-01-2027",
                vendorName = "RADHARAMAN INDUTRIES",
                prcNo = prcNo,
                productName = "6\" 150# WCB MACHINED BODY (SFG)",
                processName = "CNC Machining",
                batchNo = "HT-WCB-901",
                hsnCode = "73259999",
                materialGrade = "ASTM A216 WCB",
                descriptionOfGoods = "6\" 150# WCB Body Casting Machining",
                challanQty = 5.0,
                pendingQty = 5.0,
                rate = 950.0,
                approxRate = 950.0,
                materialWeight = 54.0,
                materialPrice = 6800.0,
                preProcessCost = 4750.0,
                materialValue = 34000.0,
                nextProcess = "VMC Machining",
                nextProcessQty = 5.0,
                transportName = "CHAUDHARY PARCEL",
                vehicleNo = "GJ03BW9012",
                status = "PENDING",
                remark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(
                    "Open Returnable Conversion DC - Ready for GRN-SC Offset",
                    OutsourceScoMeta(
                        scoNo = scoNo,
                        sacCode = "998821",
                        conversionFactor = 1.0,
                        gstPercent = 18.0,
                        includeCost = true,
                        salesOrderRef = so1No,
                        mrpRef = mrpNo,
                        dcNo = "DC/$fy/901",
                        grnScNo = "",
                        processedQty = 0.0,
                        unprocessedQty = 0.0,
                        declaredScrapQty = 0.0,
                        cutSampleQty = 0.0,
                        unprocessedStdQty = 0.0,
                        approvalState = ApprovalStateValues.APPROVED,
                        lotHeatNo = "HT-WCB-901"
                    )
                )
            )
        )

        val prcs = listOf(
            "demo_prc_ibr_901" to PrcRecord(
                prcNo = prcNo,
                prcDate = today,
                targetDate = deliv1,
                customerName = "HAWA ENGINEERS LTD.",
                soNo = so1No,
                soDate = today,
                custPoNo = "PO-HAWA-IBR-601",
                productName = "6\" 150# GATE VALVE WCB FLANGED RF (IBR)",
                valveCategory = "CAST",
                mfgRoute = "REGULAR",
                prcType = "REGULAR",
                batchNo = "B-IBR-901",
                heatNo = "HT-WCB-901",
                qty = 5.0,
                currentStage = "Testing",
                pendingQcQty = 2.0,
                stageStockQty = 3.0,
                status = "IN_PROGRESS",
                revisionNo = "R2",
                instruction = "IBR Witness & API 598 Hydro Test per Serial",
                remark = "SO: $so1No | MRP: $mrpNo",
                orderValue = 142500.0
            )
        )

        val serials = (1..5).map { idx ->
            val sNo = "GV/$fy/90$idx"
            val isPastTest = idx <= 3
            val sfCode = if (isPastTest) "1110000" else "1100000"
            "demo_ser_ibr_90$idx" to ValveSerialRecord(
                serialNo = sNo,
                prcNo = prcNo,
                soNo = so1No,
                customerName = "HAWA ENGINEERS LTD.",
                productName = "6\" 150# GATE VALVE WCB FLANGED RF (IBR)",
                valveType = "GATE VALVE",
                sizeRating = "6\" 150#",
                materialGrade = "ASTM A216 WCB",
                bodyHeatNo = "HT-WCB-901",
                bonnetHeatNo = "HT-WCB-BN901",
                trimHeatNo = "HT-SS410-901",
                chemicalSpec = "C 0.22%, Mn 0.85%, Si 0.42%",
                mechanicalSpec = "UTS 515 MPa, YS 275 MPa",
                shellTestBar = 30.0,
                seatTestBar = 22.0,
                airTestBar = 6.0,
                holdTimeSec = 60,
                hydroResult = if (isPastTest) "PASS" else "PENDING",
                ndtStatus = if (isPastTest) "BLASTED_SA25" else "MPI_PASS",
                finalResult = "PENDING",
                mtcNo = "MTC/$fy/90$idx",
                mtcDate = today,
                inspectorName = actorName,
                remark = EnterpriseUpgradeEngine.mergeSf7Meta(
                    ValveLifecycleEngine.mergeSerialAssemblyMeta(
                        "",
                        SerialAssemblyMeta("HT-SS410-ST1", "Stellite 6", "Spiral Wound SS316+Graphite", "Graphite", "B7/2H")
                    ),
                    SerialSf7Meta(sfCode, WarehouseBucket.WIP, so1No, mrpNo)
                )
            )
        }

        val qcRecords = listOf(
            "demo_qc_iqc_hold_902" to QcRecord(
                reportNo = "IQC/$fy/902",
                inspectionDate = today,
                batchNo = "HT-WCB-902",
                heatNo = "HT-WCB-902",
                productName = "6\" 150# WCB RAW BODY CASTING",
                customerName = "HAWA ENGINEERS LTD.",
                testCategory = "INWARD_QC",
                testMethod = "IBR Form III-C + PMI Verification",
                standardSpec = "IBR 1950 / EN 10204 3.1",
                inspectedQty = 2.0,
                inspectorName = actorName,
                result = "HOLD",
                remarks = "Awaiting IBR Form III-C endorsement for Heat HT-WCB-902",
                qcModule = "INWARD_QC",
                subStatus = "IBR_IQC_HOLD",
                refDocNo = "GRN/$fy/902",
                partyName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.",
                detailsJson = JSONObject()
                    .put("approvalState", ApprovalStateValues.PENDING_APPROVAL)
                    .put("ibrFormStatus", "MISSING")
                    .put("salesOrderRef", so1No)
                    .put("mrpRef", mrpNo)
                    .toString()
            )
        )

        val qaRecords = listOf(
            "demo_tpi_ibr_901" to QaComplianceRecord(
                recordType = "TPI_INSPECTION",
                docNo = "TPI/$fy/901",
                title = "IBR Witness Inspection - 6\" 150# WCB Gate Valve (5 Nos)",
                category = "IBR Witness",
                gaugeCode = "GG-03",
                nablCertNo = "NABL-PR-400B-26",
                agencyName = "IBR (Indian Boiler Regulations)",
                lastDate = today,
                dueDate = deliv1,
                prcNo = prcNo,
                soNo = so1No,
                customerName = "HAWA ENGINEERS LTD.",
                valveSerialNo = "GV/$fy/901..905",
                qapStage = "2. Hydro / Air Seat Test Witness",
                drawingRev = "R2",
                docCategory = "IBR",
                effectiveDate = today,
                ownerName = actorName,
                status = "SCHEDULED",
                remark = ValveLifecycleEngine.mergeTpiWitnessMeta(
                    "Scheduled for IBR Boiler Inspector hydro witness",
                    TpiWitnessMeta(listOf("APPROVED", "PENDING", "PENDING", "PENDING"), "CALL/$fy/901", today, true, false)
                )
            )
        )

        return DemoScenarioBundle(items, boms, salesDocs, purchaseDocs, storeTxns, outsourceChallans, prcs, serials, qcRecords, qaRecords)
    }
}
