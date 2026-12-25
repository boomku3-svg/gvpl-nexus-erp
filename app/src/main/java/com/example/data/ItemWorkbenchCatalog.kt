package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ItemWorkbenchCatalog {

    data class ProcessRow(
        val seq: Int = 1,
        val processNo: String = "P01",
        val processName: String = "Cutting"
    )

    data class ProcessDetailRow(
        val processNo: String = "P01",
        val processName: String = "Cutting",
        val cycleTimeSec: Double = 60.0,
        val finishWeightKg: Double = 0.0,
        val processCost: Double = 0.0,
        val costPerUnit: Double = 0.0,
        val outputQty: Double = 1.0,
        val wpsNo: String = "",
        val drawingAttachment: String = ""
    )

    data class MaterialRow(
        val partCode: String = "",
        val componentName: String = "",
        val requiredQty: Double = 1.0,
        val uom: String = "NOS",
        val unitCost: Double = 0.0,
        val requiredInProcess: String = "Cutting",
        val alternativeOf: String = "",
        val remark: String = ""
    )

    data class PackingRow(
        val packingType: String = "Corrugated Box",
        val qtyPerBox: Double = 10.0,
        val boxDimensions: String = "18 x 11 x 12 inch",
        val netWeightKg: Double = 0.0,
        val grossWeightKg: Double = 0.0,
        val remark: String = ""
    )

    data class RevisionRow(
        val revNo: String = "Rev 00",
        val revDate: String = "",
        val changeRemark: String = "",
        val customerDrgFile: String = "",
        val companyDrgFile: String = ""
    )

    data class InspectionParamRow(
        val paramName: String = "",
        val specification: String = "",
        val tolerance: String = "",
        val checkMethod: String = "Digital Vernier",
        val sampleFreq: String = "5 Pcs / Lot",
        val stageName: String = "Final QC",
        val remark: String = ""
    )

    data class WorkbenchData(
        val processes: List<ProcessRow> = emptyList(),
        val processDetails: List<ProcessDetailRow> = emptyList(),
        val bomMaterials: List<MaterialRow> = emptyList(),
        val packingStandards: List<PackingRow> = emptyList(),
        val revisions: List<RevisionRow> = emptyList(),
        val inspectionParams: List<InspectionParamRow> = emptyList()
    )

    private fun todayDmy(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    fun extractProcessStages(configs: List<ConfigMasterRecord>): List<String> {
        val custom = configs
            .filter { it.masterType == "PROCESS_STAGE" || it.masterType == "OPERATION" }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
        val defaults = listOf(
            "Cutting", "Forging", "Heat Treatment", "Ruff Machining",
            "CNC Machining", "Drilling & Tapping", "Lapping", "Assembly",
            "Hydro Testing", "NDT Inspection", "Painting & Marking", "Final QC & Packing"
        )
        return (custom + defaults).distinct()
    }

    fun findBomForItem(item: ItemRecord, boms: List<BomDefinitionRecord>): BomDefinitionRecord? {
        return boms.firstOrNull { it.parentItemId.isNotBlank() && it.parentItemId == item.id }
            ?: boms.firstOrNull { it.parentItemName.equals(item.itemName.trim(), ignoreCase = true) }
    }

    fun buildDefault(
        item: ItemRecord?,
        bom: BomDefinitionRecord?,
        allItems: List<ItemRecord>,
        processStages: List<String>
    ): WorkbenchData {
        val stages = (if (processStages.isNotEmpty()) processStages else listOf(
            "Cutting", "Forging", "CNC Machining", "Drilling & Tapping", "Assembly", "Hydro Testing"
        )).take(6)

        val processes = stages.mapIndexed { idx, name ->
            ProcessRow(seq = idx + 1, processNo = "P${String.format(Locale.US, "%02d", idx + 1)}", processName = name)
        }
        val processDetails = processes.map { p ->
            ProcessDetailRow(
                processNo = p.processNo,
                processName = p.processName,
                cycleTimeSec = 60.0,
                finishWeightKg = item?.weightKg ?: 0.0
            )
        }
        val existingLines = Phase3Engines.parseBomLines(bom?.bomLinesJson.orEmpty())
        val bomMaterials = if (existingLines.isNotEmpty()) {
            existingLines.map { l ->
                MaterialRow(
                    partCode = l.partCode,
                    componentName = l.partName,
                    requiredQty = l.qtyPerValve,
                    uom = l.uom,
                    unitCost = l.unitCost,
                    requiredInProcess = l.stageUsed.ifBlank { processes.firstOrNull()?.processName ?: "Cutting" },
                    alternativeOf = "",
                    remark = l.remark
                )
            }
        } else {
            BomSerializer.parse(item?.bomSummary.orEmpty()).mapIndexed { idx, line ->
                val matched = allItems.firstOrNull { it.itemName.equals(line.itemName, true) }
                MaterialRow(
                    partCode = matched?.itemCode?.ifBlank { "PRT-${idx + 1}" } ?: "PRT-${idx + 1}",
                    componentName = line.itemName,
                    requiredQty = line.qty,
                    uom = matched?.uom?.ifBlank { "NOS" } ?: "NOS",
                    unitCost = matched?.price ?: 0.0,
                    requiredInProcess = "Assembly"
                )
            }
        }
        val wt = (item?.weightKg ?: 1.0).coerceAtLeast(0.1)
        val packingStandards = listOf(
            PackingRow(
                packingType = item?.packingType?.takeIf { it.isNotBlank() && !it.equals("No", true) } ?: "Corrugated Box",
                qtyPerBox = 10.0,
                boxDimensions = "18 x 11 x 12 inch",
                netWeightKg = wt * 10.0,
                grossWeightKg = wt * 10.0 + 1.2,
                remark = "VCI poly bag + bubble protection"
            )
        )
        val revisions = listOf(
            RevisionRow(
                revNo = bom?.drawingRev?.ifBlank { "Rev 00" } ?: "Rev 00",
                revDate = bom?.revisionDate?.ifBlank { todayDmy() } ?: todayDmy(),
                changeRemark = bom?.remark?.ifBlank { "Initial production standard release" } ?: "Initial production standard release"
            )
        )
        val inspectionParams = listOf(
            InspectionParamRow(
                paramName = "Hydrostatic Shell Test Pressure",
                specification = "207 Bar (API 598)",
                tolerance = "Zero Visible Leakage",
                checkMethod = "Hydro Test Bench",
                sampleFreq = "100%",
                stageName = "Hydro Testing"
            ),
            InspectionParamRow(
                paramName = "Thread / End Connection Go-NoGo",
                specification = "ASME B1.20.1 / B16.11",
                tolerance = "Gauge Fit",
                checkMethod = "Thread Plug & Ring Gauge",
                sampleFreq = "5 Pcs / Lot",
                stageName = "CNC Machining"
            )
        )
        return WorkbenchData(
            processes = processes,
            processDetails = processDetails,
            bomMaterials = bomMaterials,
            packingStandards = packingStandards,
            revisions = revisions,
            inspectionParams = inspectionParams
        )
    }

    fun parse(
        rawJson: String,
        item: ItemRecord?,
        bom: BomDefinitionRecord?,
        allItems: List<ItemRecord>,
        processStages: List<String>
    ): WorkbenchData {
        val fallback = buildDefault(item, bom, allItems, processStages)
        if (rawJson.isBlank()) return fallback
        return try {
            val o = JSONObject(rawJson)
            val procsArr = o.optJSONArray("processes")
            val processes = if (procsArr != null && procsArr.length() > 0) {
                (0 until procsArr.length()).map { i ->
                    val r = procsArr.getJSONObject(i)
                    ProcessRow(
                        seq = r.optInt("seq", i + 1),
                        processNo = r.optString("processNo", "P${String.format(Locale.US, "%02d", i + 1)}"),
                        processName = r.optString("processName")
                    )
                }
            } else fallback.processes

            val detArr = o.optJSONArray("processDetails")
            val processDetails = if (detArr != null) {
                (0 until detArr.length()).mapNotNull { i ->
                    val r = detArr.optJSONObject(i) ?: return@mapNotNull null
                    ProcessDetailRow(
                        processNo = r.optString("processNo"),
                        processName = r.optString("processName"),
                        cycleTimeSec = r.optDouble("cycleTimeSec", 60.0),
                        finishWeightKg = r.optDouble("finishWeightKg", 0.0),
                        processCost = r.optDouble("processCost", 0.0),
                        costPerUnit = r.optDouble("costPerUnit", 0.0),
                        outputQty = r.optDouble("outputQty", 1.0),
                        wpsNo = r.optString("wpsNo"),
                        drawingAttachment = r.optString("drawingAttachment")
                    )
                }
            } else fallback.processDetails

            val matArr = o.optJSONArray("bomMaterials")
            val bomMaterials = if (matArr != null) {
                (0 until matArr.length()).mapNotNull { i ->
                    val r = matArr.optJSONObject(i) ?: return@mapNotNull null
                    MaterialRow(
                        partCode = r.optString("partCode"),
                        componentName = r.optString("componentName"),
                        requiredQty = r.optDouble("requiredQty", 1.0),
                        uom = r.optString("uom", "NOS"),
                        unitCost = r.optDouble("unitCost", 0.0),
                        requiredInProcess = r.optString("requiredInProcess", "Assembly"),
                        alternativeOf = r.optString("alternativeOf"),
                        remark = r.optString("remark")
                    )
                }
            } else fallback.bomMaterials

            val packArr = o.optJSONArray("packingStandards")
            val packingStandards = if (packArr != null) {
                (0 until packArr.length()).mapNotNull { i ->
                    val r = packArr.optJSONObject(i) ?: return@mapNotNull null
                    PackingRow(
                        packingType = r.optString("packingType"),
                        qtyPerBox = r.optDouble("qtyPerBox", 10.0),
                        boxDimensions = r.optString("boxDimensions"),
                        netWeightKg = r.optDouble("netWeightKg", 0.0),
                        grossWeightKg = r.optDouble("grossWeightKg", 0.0),
                        remark = r.optString("remark")
                    )
                }
            } else fallback.packingStandards

            val revArr = o.optJSONArray("revisions")
            val revisions = if (revArr != null) {
                (0 until revArr.length()).mapNotNull { i ->
                    val r = revArr.optJSONObject(i) ?: return@mapNotNull null
                    RevisionRow(
                        revNo = r.optString("revNo"),
                        revDate = r.optString("revDate"),
                        changeRemark = r.optString("changeRemark"),
                        customerDrgFile = r.optString("customerDrgFile"),
                        companyDrgFile = r.optString("companyDrgFile")
                    )
                }
            } else fallback.revisions

            val inspArr = o.optJSONArray("inspectionParams")
            val inspectionParams = if (inspArr != null) {
                (0 until inspArr.length()).mapNotNull { i ->
                    val r = inspArr.optJSONObject(i) ?: return@mapNotNull null
                    InspectionParamRow(
                        paramName = r.optString("paramName"),
                        specification = r.optString("specification"),
                        tolerance = r.optString("tolerance"),
                        checkMethod = r.optString("checkMethod"),
                        sampleFreq = r.optString("sampleFreq"),
                        stageName = r.optString("stageName"),
                        remark = r.optString("remark")
                    )
                }
            } else fallback.inspectionParams

            WorkbenchData(
                processes = processes,
                processDetails = processDetails,
                bomMaterials = bomMaterials,
                packingStandards = packingStandards,
                revisions = revisions,
                inspectionParams = inspectionParams
            )
        } catch (_: Exception) {
            fallback
        }
    }

    fun serialize(data: WorkbenchData): String {
        val root = JSONObject()
        root.put("processes", JSONArray().apply {
            data.processes.forEach { p ->
                put(JSONObject().apply {
                    put("seq", p.seq)
                    put("processNo", p.processNo)
                    put("processName", p.processName)
                })
            }
        })
        root.put("processDetails", JSONArray().apply {
            data.processDetails.forEach { pd ->
                put(JSONObject().apply {
                    put("processNo", pd.processNo)
                    put("processName", pd.processName)
                    put("cycleTimeSec", pd.cycleTimeSec)
                    put("finishWeightKg", pd.finishWeightKg)
                    put("processCost", pd.processCost)
                    put("costPerUnit", pd.costPerUnit)
                    put("outputQty", pd.outputQty)
                    put("wpsNo", pd.wpsNo)
                    put("drawingAttachment", pd.drawingAttachment)
                })
            }
        })
        root.put("bomMaterials", JSONArray().apply {
            data.bomMaterials.forEach { m ->
                put(JSONObject().apply {
                    put("partCode", m.partCode)
                    put("componentName", m.componentName)
                    put("requiredQty", m.requiredQty)
                    put("uom", m.uom)
                    put("unitCost", m.unitCost)
                    put("requiredInProcess", m.requiredInProcess)
                    put("alternativeOf", m.alternativeOf)
                    put("remark", m.remark)
                })
            }
        })
        root.put("packingStandards", JSONArray().apply {
            data.packingStandards.forEach { pk ->
                put(JSONObject().apply {
                    put("packingType", pk.packingType)
                    put("qtyPerBox", pk.qtyPerBox)
                    put("boxDimensions", pk.boxDimensions)
                    put("netWeightKg", pk.netWeightKg)
                    put("grossWeightKg", pk.grossWeightKg)
                    put("remark", pk.remark)
                })
            }
        })
        root.put("revisions", JSONArray().apply {
            data.revisions.forEach { rv ->
                put(JSONObject().apply {
                    put("revNo", rv.revNo)
                    put("revDate", rv.revDate)
                    put("changeRemark", rv.changeRemark)
                    put("customerDrgFile", rv.customerDrgFile)
                    put("companyDrgFile", rv.companyDrgFile)
                })
            }
        })
        root.put("inspectionParams", JSONArray().apply {
            data.inspectionParams.forEach { ip ->
                put(JSONObject().apply {
                    put("paramName", ip.paramName)
                    put("specification", ip.specification)
                    put("tolerance", ip.tolerance)
                    put("checkMethod", ip.checkMethod)
                    put("sampleFreq", ip.sampleFreq)
                    put("stageName", ip.stageName)
                    put("remark", ip.remark)
                })
            }
        })
        return root.toString()
    }

    fun toBomLinesJson(materials: List<MaterialRow>, allItems: List<ItemRecord>): String {
        val lines = materials.filter { it.componentName.isNotBlank() }.mapIndexed { idx, m ->
            val matched = allItems.firstOrNull { it.itemName.equals(m.componentName.trim(), true) }
            val compType = when (matched?.itemType) {
                "SEMI_FINISH", "CONSUMABLE", "PACKING_MATERIAL" -> matched.itemType
                else -> "RAW_MATERIAL"
            }
            Phase3Engines.BomLine(
                partCode = m.partCode.ifBlank { matched?.itemCode ?: "PRT-${idx + 1}" },
                partName = m.componentName.trim(),
                componentType = compType,
                materialGrade = matched?.materialGrade.orEmpty(),
                qtyPerValve = m.requiredQty.coerceAtLeast(0.001),
                uom = m.uom.ifBlank { matched?.uom ?: "NOS" },
                unitCost = if (m.unitCost > 0.0) m.unitCost else (matched?.price ?: 0.0),
                stageUsed = m.requiredInProcess.ifBlank { "Assembly" },
                remark = listOfNotNull(
                    m.alternativeOf.takeIf { it.isNotBlank() }?.let { "Alt: $it" },
                    m.remark.takeIf { it.isNotBlank() }
                ).joinToString(" | ")
            )
        }
        return Phase3Engines.serializeBomLines(lines)
    }

    fun resolveWorkbench(
        productName: String,
        allItems: List<ItemRecord>,
        boms: List<BomDefinitionRecord>,
        configs: List<ConfigMasterRecord> = emptyList()
    ): WorkbenchData? {
        val target = productName.trim()
        if (target.isBlank()) return null
        val item = allItems.firstOrNull { it.itemName.trim().equals(target, ignoreCase = true) }
            ?: allItems.firstOrNull { it.itemCode.trim().equals(target, ignoreCase = true) }
        val bom = item?.let { findBomForItem(it, boms) }
            ?: boms.firstOrNull { it.parentItemName.trim().equals(target, ignoreCase = true) }
        if (item == null && bom == null) return null
        return parse(
            rawJson = bom?.workbenchJson.orEmpty(),
            item = item,
            bom = bom,
            allItems = allItems,
            processStages = extractProcessStages(configs)
        )
    }

    fun toQcParameterRows(
        params: List<InspectionParamRow>,
        stageNameFilter: String = ""
    ): List<QcParameterRow> {
        if (params.isEmpty()) return emptyList()
        val stageKey = stageNameFilter.trim()
        val stageMatched = if (stageKey.isBlank()) {
            params
        } else {
            val hits = params.filter {
                val st = it.stageName.trim()
                st.equals(stageKey, ignoreCase = true) ||
                    st.contains(stageKey, ignoreCase = true) ||
                    stageKey.contains(st, ignoreCase = true)
            }
            hits.ifEmpty { params }
        }
        return stageMatched.map { ip ->
            val tolRaw = ip.tolerance.trim()
            val (tolMin, tolMax) = when {
                tolRaw.startsWith("±") || tolRaw.startsWith("+/-") -> {
                    val mag = tolRaw.removePrefix("±").removePrefix("+/-").trim()
                    "-$mag" to "+$mag"
                }
                tolRaw.contains("/") -> {
                    val parts = tolRaw.split("/", limit = 2)
                    parts[0].trim() to parts.getOrElse(1) { "" }.trim()
                }
                else -> "" to tolRaw
            }
            QcParameterRow(
                parameter = ip.paramName,
                specification = ip.specification,
                tolMin = tolMin,
                tolMax = tolMax,
                instrument = ip.checkMethod,
                frequency = ip.sampleFreq.ifBlank { "100%" },
                result = "OK",
                remark = ip.remark
            )
        }
    }
}
