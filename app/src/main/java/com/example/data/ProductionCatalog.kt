package com.example.data

object ProductionCatalog {

    val STAGE_ORDER: List<String> = listOf(
        "Final Inspection",
        "Cutting",
        "Forging",
        "Shot Blasting",
        "Heat Treatment",
        "Electro Polishing",
        "Ruff Machining",
        "Finish Machining",
        "Drilling",
        "VMC Machining",
        "Welding",
        "Phosphating",
        "Radiography",
        "MPI",
        "UT",
        "DP",
        "PMI",
        "Assembly",
        "Testing"
    )

    data class OrderDemandRow(
        val id: String,
        val itemName: String,
        val itemCode: String,
        val itemType: String,
        val totalDemand: Double,
        val mrpQty: Double,
        val prodFinish: Double,
        val rtdQty: Double,
        val shortageQty: Double
    )

    data class MrpDemandBreakdownEntry(
        val sourceType: String,
        val refDoc: String,
        val label: String,
        val qty: Double
    )

    data class MrpForecastRow(
        val id: String,
        val itemName: String,
        val itemCode: String,
        val itemType: String,
        val uom: String,
        val materialGrade: String,
        val hsnCode: String,
        val price: Double,
        val directDemand: Double = 0.0,
        val bomDemand: Double = 0.0,
        val demand: Double,
        val availableStock: Double,
        val wipStock: Double,
        val prGenerated: Double,
        val pendingPo: Double,
        val netBalance: Double = 0.0,
        val netShortage: Double,
        val demandBreakdown: List<MrpDemandBreakdownEntry> = emptyList()
    )

    data class PrcRequiredMaterialLine(
        val itemName: String = "",
        val itemCode: String = "",
        val itemType: String = "RAW_MATERIAL",
        val uom: String = "NOS",
        val qtyPerPc: Double = 1.0,
        val requiredQty: Double = 0.0,
        val issuedQty: Double = 0.0,
        val heatBatchNo: String = "",
        val requiredInProcess: String = "Cutting",
        val remark: String = "",
        val rackBin: String = "",
        val pickedBy: String = "",
        val pickedAt: String = ""
    )

    data class PrcProcessStep(
        val seq: Int = 1,
        val processName: String = "",
        val isInitial: Boolean = false,
        val isOutsource: Boolean = false,
        val completedQty: Double = 0.0,
        val enabled: Boolean = true,
        val preferredVendor: String = "",
        val slaDays: Int = 0
    )

    data class StageBoardCard(
        val stageName: String,
        val inQty: Double = 0.0,
        val okQty: Double = 0.0,
        val pendingQc: Double,
        val pending: Double,
        val stock: Double,
        val activePrcCount: Int
    )

    fun parsePrcRequiredMaterials(rawJson: String): List<PrcRequiredMaterialLine> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(rawJson)
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                val name = o.optString("itemName").trim()
                if (name.isBlank()) return@mapNotNull null
                PrcRequiredMaterialLine(
                    itemName = name,
                    itemCode = o.optString("itemCode"),
                    itemType = o.optString("itemType", "RAW_MATERIAL"),
                    uom = o.optString("uom", "NOS").ifBlank { "NOS" },
                    qtyPerPc = o.optDouble("qtyPerPc", 1.0).coerceAtLeast(0.0),
                    requiredQty = o.optDouble("requiredQty", 0.0).coerceAtLeast(0.0),
                    issuedQty = o.optDouble("issuedQty", 0.0).coerceAtLeast(0.0),
                    heatBatchNo = o.optString("heatBatchNo"),
                    requiredInProcess = o.optString("requiredInProcess", "Cutting").ifBlank { "Cutting" },
                    remark = o.optString("remark"),
                    rackBin = o.optString("rackBin"),
                    pickedBy = o.optString("pickedBy"),
                    pickedAt = o.optString("pickedAt")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun serializePrcRequiredMaterials(lines: List<PrcRequiredMaterialLine>): String {
        val arr = org.json.JSONArray()
        lines.filter { it.itemName.isNotBlank() }.forEach { l ->
            arr.put(
                org.json.JSONObject().apply {
                    put("itemName", l.itemName.trim())
                    put("itemCode", l.itemCode.trim())
                    put("itemType", l.itemType.ifBlank { "RAW_MATERIAL" })
                    put("uom", l.uom.ifBlank { "NOS" })
                    put("qtyPerPc", StoreCatalog.round3(l.qtyPerPc))
                    put("requiredQty", StoreCatalog.round3(l.requiredQty))
                    put("issuedQty", StoreCatalog.round3(l.issuedQty))
                    put("heatBatchNo", l.heatBatchNo.trim())
                    put("requiredInProcess", l.requiredInProcess.ifBlank { "Cutting" })
                    put("remark", l.remark.trim())
                    if (l.rackBin.isNotBlank()) put("rackBin", l.rackBin.trim())
                    if (l.pickedBy.isNotBlank()) put("pickedBy", l.pickedBy.trim())
                    if (l.pickedAt.isNotBlank()) put("pickedAt", l.pickedAt.trim())
                }
            )
        }
        return arr.toString()
    }

    fun parsePrcProcessRoute(rawJson: String): List<PrcProcessStep> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(rawJson)
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                val name = o.optString("processName").trim()
                if (name.isBlank()) return@mapNotNull null
                PrcProcessStep(
                    seq = o.optInt("seq", idx + 1),
                    processName = name,
                    isInitial = o.optBoolean("isInitial", false),
                    isOutsource = o.optBoolean("isOutsource", false),
                    completedQty = o.optDouble("completedQty", 0.0).coerceAtLeast(0.0),
                    enabled = o.optBoolean("enabled", true),
                    preferredVendor = o.optString("preferredVendor", "").trim(),
                    slaDays = o.optInt("slaDays", 0).coerceAtLeast(0)
                )
            }.sortedBy { it.seq }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun serializePrcProcessRoute(steps: List<PrcProcessStep>): String {
        val arr = org.json.JSONArray()
        steps.filter { it.processName.isNotBlank() }.forEachIndexed { idx, s ->
            arr.put(
                org.json.JSONObject().apply {
                    put("seq", if (s.seq > 0) s.seq else idx + 1)
                    put("processName", s.processName.trim())
                    put("isInitial", s.isInitial)
                    put("isOutsource", s.isOutsource)
                    put("completedQty", StoreCatalog.round3(s.completedQty))
                    put("enabled", s.enabled)
                    put("preferredVendor", s.preferredVendor.trim())
                    put("slaDays", s.slaDays.coerceAtLeast(0))
                }
            )
        }
        return arr.toString()
    }

    fun buildDefaultPrcMaterials(
        prc: PrcRecord,
        items: List<ItemRecord>,
        bomDefinitions: List<BomDefinitionRecord>
    ): List<PrcRequiredMaterialLine> {
        val existing = parsePrcRequiredMaterials(prc.requiredMaterialsJson)
        if (existing.isNotEmpty()) return existing
        val fgItem = items.firstOrNull { it.itemName.equals(prc.productName.trim(), ignoreCase = true) }
        val bom = fgItem?.let { ItemWorkbenchCatalog.findBomForItem(it, bomDefinitions) }
        val qty = prc.qty.coerceAtLeast(1.0)
        if (bom != null) {
            val wb = ItemWorkbenchCatalog.parse(bom.workbenchJson, fgItem, bom, items, emptyList())
            if (wb.bomMaterials.isNotEmpty()) {
                return wb.bomMaterials.filter { it.componentName.isNotBlank() }.map { m ->
                    val comp = items.firstOrNull { it.itemName.equals(m.componentName.trim(), ignoreCase = true) }
                    val perPc = m.requiredQty.coerceAtLeast(0.001)
                    PrcRequiredMaterialLine(
                        itemName = m.componentName.trim(),
                        itemCode = m.partCode.ifBlank { comp?.itemCode.orEmpty() },
                        itemType = comp?.itemType ?: "RAW_MATERIAL",
                        uom = m.uom.ifBlank { comp?.uom ?: "NOS" },
                        qtyPerPc = perPc,
                        requiredQty = StoreCatalog.round3(perPc * qty),
                        issuedQty = 0.0,
                        requiredInProcess = m.requiredInProcess.ifBlank { "Cutting" },
                        remark = m.remark
                    )
                }
            }
        }
        val directLines = BomSerializer.parse(fgItem?.bomSummary.orEmpty())
        val groupLines = if (fgItem != null) {
            BomSerializer.parseGroups(fgItem.groupName).flatMap { grpName ->
                val grp = items.firstOrNull { it.itemType == "PRODUCT_GROUP" && it.itemName.equals(grpName, true) }
                BomSerializer.parse(grp?.bomSummary.orEmpty())
            }
        } else emptyList()
        val combined = (directLines + groupLines).distinctBy { it.itemName.trim().lowercase() }
        return combined.map { ln ->
            val comp = items.firstOrNull { it.itemName.equals(ln.itemName.trim(), ignoreCase = true) }
            val perPc = ln.qty.coerceAtLeast(0.001)
            PrcRequiredMaterialLine(
                itemName = ln.itemName.trim(),
                itemCode = comp?.itemCode.orEmpty(),
                itemType = comp?.itemType ?: "RAW_MATERIAL",
                uom = comp?.uom?.ifBlank { "NOS" } ?: "NOS",
                qtyPerPc = perPc,
                requiredQty = StoreCatalog.round3(perPc * qty),
                issuedQty = 0.0,
                requiredInProcess = prc.currentStage.ifBlank { "Cutting" }
            )
        }
    }

    fun buildDefaultPrcRoute(
        prc: PrcRecord,
        items: List<ItemRecord>,
        bomDefinitions: List<BomDefinitionRecord>,
        configMasters: List<ConfigMasterRecord>
    ): List<PrcProcessStep> {
        val existing = parsePrcProcessRoute(prc.processRouteJson)
        if (existing.isNotEmpty()) return existing
        val fgItem = items.firstOrNull { it.itemName.equals(prc.productName.trim(), ignoreCase = true) }
        val bom = fgItem?.let { ItemWorkbenchCatalog.findBomForItem(it, bomDefinitions) }
        val stagesFromBom = if (bom != null && bom.workbenchJson.isNotBlank()) {
            ItemWorkbenchCatalog.parse(bom.workbenchJson, fgItem, bom, items, emptyList())
                .processes.map { it.processName.trim() }.filter { it.isNotBlank() }
        } else emptyList()
        val stageList = stagesFromBom.ifEmpty {
            listOf("Cutting", "Forging", "Ruff Machining", "Finish Machining", "Assembly", "Testing", "Final Inspection")
        }
        val preferredInitial = prc.currentStage.trim()
        val hasPreferred = stageList.any { it.equals(preferredInitial, ignoreCase = true) }
        val configByName = configMasters.filter { it.masterType == "PROCESS_STAGE" }
            .associateBy { it.name.trim().lowercase() }
        return stageList.mapIndexed { idx, sName ->
            val cfg = configByName[sName.lowercase()]
            PrcProcessStep(
                seq = idx + 1,
                processName = sName,
                isInitial = if (hasPreferred) sName.equals(preferredInitial, ignoreCase = true) else idx == 0,
                isOutsource = cfg?.category.equals("Forging", ignoreCase = true) || sName.contains("Heat", true) || sName.contains("Shot", true),
                completedQty = 0.0
            )
        }
    }

    fun defaultProcesses(): List<Pair<String, ConfigMasterRecord>> = listOf(
        "proc_cutting" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-01", name = "Cutting", category = "Other", flagA = false, subtitle = "Raw bar cutting", details = "Raw bar cutting", status = "ACTIVE"),
        "proc_forging" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-02", name = "Forging", category = "Forging", flagA = true, subtitle = "Closed die forging", details = "Closed die forging", status = "ACTIVE"),
        "proc_shot_blasting" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-03", name = "Shot Blasting", category = "Other", flagA = false, subtitle = "Surface descaling", details = "Surface descaling", status = "ACTIVE"),
        "proc_heat_treatment" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-04", name = "Heat Treatment", category = "Other", flagA = true, subtitle = "Normalizing / solution annealing", details = "Normalizing / solution annealing", status = "ACTIVE"),
        "proc_electro_polishing" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-05", name = "Electro Polishing", category = "Other", flagA = false, subtitle = "Surface finishing", details = "Surface finishing", status = "ACTIVE"),
        "proc_ruff_machining" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-06", name = "Ruff Machining", category = "Machining", flagA = true, subtitle = "CNC rough turning", details = "CNC rough turning", status = "ACTIVE"),
        "proc_finish_machining" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-07", name = "Finish Machining", category = "Machining", flagA = true, subtitle = "CNC precision finish", details = "CNC precision finish", status = "ACTIVE"),
        "proc_drilling" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-08", name = "Drilling", category = "Machining", flagA = true, subtitle = "Flange / bonnet hole drilling", details = "Flange / bonnet hole drilling", status = "ACTIVE"),
        "proc_vmc_machining" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-09", name = "VMC Machining", category = "Machining", flagA = true, subtitle = "Multi-axis VMC profiling", details = "Multi-axis VMC profiling", status = "ACTIVE"),
        "proc_welding" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-10", name = "Welding", category = "Other", flagA = true, subtitle = "Stellite / hardfacing / BW weld", details = "Stellite / hardfacing / BW weld", status = "ACTIVE"),
        "proc_phosphating" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-11", name = "Phosphating", category = "Other", flagA = false, subtitle = "Anti-rust coating", details = "Anti-rust coating", status = "ACTIVE"),
        "proc_radiography" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-12", name = "Radiography", category = "Other", flagA = true, subtitle = "NDT RT examination", details = "NDT RT examination", status = "ACTIVE"),
        "proc_mpi" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-13", name = "MPI", category = "Other", flagA = true, subtitle = "Magnetic particle NDT", details = "Magnetic particle NDT", status = "ACTIVE"),
        "proc_ut" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-14", name = "UT", category = "Other", flagA = true, subtitle = "Ultrasonic NDT", details = "Ultrasonic NDT", status = "ACTIVE"),
        "proc_dp" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-15", name = "DP", category = "Other", flagA = true, subtitle = "Dye penetrant NDT", details = "Dye penetrant NDT", status = "ACTIVE"),
        "proc_pmi" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-16", name = "PMI", category = "Other", flagA = true, subtitle = "Positive material identification", details = "Positive material identification", status = "ACTIVE"),
        "proc_assembly" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-17", name = "Assembly", category = "Other", flagA = true, subtitle = "Valve sub-assembly & torque", details = "Valve sub-assembly & torque", status = "ACTIVE"),
        "proc_testing" to ConfigMasterRecord(masterType = "PROCESS_STAGE", code = "PRC-18", name = "Testing", category = "Other", flagA = true, subtitle = "API 598 hydro & pneumatic test", details = "API 598 hydro & pneumatic test", status = "ACTIVE")
    )

    fun defaultReasons(): List<Pair<String, ConfigMasterRecord>> = listOf(
        "rsn_rj_001" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 001", name = "U/S", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_002" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 002", name = "O/S", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_003" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 003", name = "Dent", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_004" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 004", name = "Scratch", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_005" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 005", name = "Crack", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_006" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 006", name = "Dented", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_007" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 007", name = "Material", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_008" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 008", name = "Scaling", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_009" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 009", name = "Flat/Thinness", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_010" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 010", name = "Bending", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_011" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 011", name = "Out Round", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_012" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 012", name = "Cutting Damage", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_013" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 013", name = "Shrinkage - Forging", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_014" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 014", name = "Finish N/G", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_015" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 015", name = "Weight U/S", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_016" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 016", name = "Thread N/G", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_rj_017" to ConfigMasterRecord(masterType = "REJECTION_REASON", code = "RJ - 017", name = "Porosity / Blow Hole", category = "REJECTION_REASON", status = "ACTIVE"),
        "rsn_idl_001" to ConfigMasterRecord(masterType = "IDLE_REASON", code = "ID - 001", name = "Power Failure", category = "IDLE_REASON", status = "ACTIVE"),
        "rsn_idl_002" to ConfigMasterRecord(masterType = "IDLE_REASON", code = "ID - 002", name = "Tool Change / Setting", category = "IDLE_REASON", status = "ACTIVE"),
        "rsn_idl_003" to ConfigMasterRecord(masterType = "IDLE_REASON", code = "ID - 003", name = "Material Waiting", category = "IDLE_REASON", status = "ACTIVE"),
        "rsn_idl_004" to ConfigMasterRecord(masterType = "IDLE_REASON", code = "ID - 004", name = "Machine Breakdown", category = "IDLE_REASON", status = "ACTIVE"),
        "rsn_rwk_001" to ConfigMasterRecord(masterType = "REWORK_REASON", code = "RW - 001", name = "Seat Lapping Rework", category = "REWORK_REASON", status = "ACTIVE"),
        "rsn_rwk_002" to ConfigMasterRecord(masterType = "REWORK_REASON", code = "RW - 002", name = "Thread Chasing", category = "REWORK_REASON", status = "ACTIVE"),
        "rsn_rwk_003" to ConfigMasterRecord(masterType = "REWORK_REASON", code = "RW - 003", name = "Hydro Leak Re-Assembly", category = "REWORK_REASON", status = "ACTIVE"),
        "rsn_nf_001" to ConfigMasterRecord(masterType = "NON_FEASIBILITY_REASON", code = "NF - 001", name = "Manufacturing facility not available.", category = "NON_FEASIBILITY_REASON", status = "ACTIVE"),
        "rsn_nf_002" to ConfigMasterRecord(masterType = "NON_FEASIBILITY_REASON", code = "NF - 002", name = "Critical Parts", category = "NON_FEASIBILITY_REASON", status = "ACTIVE"),
        "rsn_nf_003" to ConfigMasterRecord(masterType = "NON_FEASIBILITY_REASON", code = "NF - 003", name = "Customer's stringent requirement", category = "NON_FEASIBILITY_REASON", status = "ACTIVE"),
        "rsn_nf_004" to ConfigMasterRecord(masterType = "NON_FEASIBILITY_REASON", code = "NF - 004", name = "Not suitable for our machines.", category = "NON_FEASIBILITY_REASON", status = "ACTIVE")
    )

    fun samplePrcs(): List<Pair<String, PrcRecord>> = listOf(
        "prc_gvpl_16" to PrcRecord(prcNo = "PRC/26-27/16", prcDate = "11-12-2026", targetDate = "25-12-2026", customerName = "SELF", productName = "25MM GLOBE BONNET A-105", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CE005", heatNo = "HT-A105-16", qty = 500.0, completedQty = 0.0, currentStage = "Cutting", stageStockQty = 500.0, status = "PLANNING", revisionNo = "R0", instruction = "Standard A-105 forging route", orderValue = 85000.0),
        "prc_gvpl_15" to PrcRecord(prcNo = "PRC/26-27/15", prcDate = "11-12-2026", targetDate = "25-12-2026", customerName = "SELF", productName = "25MM GLOBE BODY 800# A-105 SOCKET WELD", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CE004", heatNo = "HT-A105-15", qty = 500.0, completedQty = 0.0, currentStage = "Cutting", stageStockQty = 500.0, status = "PLANNING", revisionNo = "R0", instruction = "SW Ends ASME B16.11", orderValue = 120000.0),
        "prc_gvpl_14" to PrcRecord(prcNo = "PRC/26-27/14", prcDate = "11-12-2026", targetDate = "25-12-2026", customerName = "SELF", productName = "25MM RB GLOBE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+ST6, B/N, H/W", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CG002", heatNo = "HT-A105-14", qty = 500.0, completedQty = 0.0, currentStage = "Assembly", stageStockQty = 500.0, status = "PLANNING", revisionNo = "R0", instruction = "API 602 / API 598 testing mandatory", orderValue = 425000.0),
        "prc_gvpl_11" to PrcRecord(prcNo = "PRC/26-27/11", prcDate = "22-07-2026", targetDate = "22-07-2026", customerName = "JAIN ENTERPRISE", soNo = "SO/26-27/11", soDate = "18-07-2026", custPoNo = "JE-2026-88", productName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+ST6, B/N, H/W", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CG002", heatNo = "HT-A105-11", qty = 480.0, completedQty = 190.0, currentStage = "Assembly", pendingQcQty = 190.0, stageStockQty = 290.0, status = "IN_PROGRESS", revisionNo = "R0", instruction = "PACKING LOOSE", remark = "PACKING LOOSE", orderValue = 384000.0),
        "prc_gvpl_9" to PrcRecord(prcNo = "PRC/26-27/9", prcDate = "24-06-2026", targetDate = "24-06-2026", customerName = "HAWA ENGINEERS LTD.", soNo = "SO/26-27/09", soDate = "20-06-2026", custPoNo = "HEL/26/401", productName = "15MM RB GATE VALVE 800# A-105 SOCKET WELD, TRIM-SS316+ST6, B/N, H/W", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CE002", heatNo = "HT-A105-09", qty = 102.0, completedQty = 0.0, currentStage = "Cutting", stageStockQty = 102.0, status = "PLANNING", revisionNo = "R0", instruction = "IBR Witness required", orderValue = 96000.0),
        "prc_gvpl_6" to PrcRecord(prcNo = "PRC/26-27/6", prcDate = "23-06-2026", targetDate = "23-06-2026", customerName = "SELF", productName = "15MM BODY 800# A-105", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CE002", heatNo = "HT-A105-06", qty = 600.0, completedQty = 418.0, currentStage = "Cutting", stageStockQty = 182.0, status = "IN_PROGRESS", revisionNo = "R0", instruction = "Cutting -> Forging -> Shot Blasting", orderValue = 92000.0),
        "prc_gvpl_5" to PrcRecord(prcNo = "PRC/26-27/5", prcDate = "23-06-2026", targetDate = "23-06-2026", customerName = "SELF", productName = "25MM BONNET 800# A-105", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CE001", heatNo = "HT-A105-05", qty = 600.0, completedQty = 600.0, currentStage = "Shot Blasting", stageStockQty = 600.0, status = "IN_PROGRESS", revisionNo = "R0", instruction = "Drop forging at Siddheshwar Technoforge", orderValue = 47625.0),
        "prc_gvpl_2" to PrcRecord(prcNo = "PRC/26-27/2", prcDate = "19-05-2026", targetDate = "19-05-2026", customerName = "SELF", productName = "25MM BONNET 800# A-105", valveCategory = "FORGED", mfgRoute = "REGULAR", prcType = "REGULAR", batchNo = "CE001", heatNo = "HT-A105-02", qty = 100.0, completedQty = 100.0, currentStage = "Final Inspection", stageStockQty = 100.0, status = "COMPLETED", revisionNo = "R0", instruction = "Completed stock batch", orderValue = 18000.0)
    )

    fun sampleChallans(): List<Pair<String, OutsourceChallanRecord>> = listOf(
        "vc_gvpl_5" to OutsourceChallanRecord(challanNo = "VC/26-27/5", challanDate = "23-07-2026", deliveryDate = "28-07-2026", vendorName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.", prcNo = "PRC/26-27/6", productName = "15MM BODY 800# A-105", processName = "Forging", batchNo = "CE002", hsnCode = "73261990", materialGrade = "ASTM A 105", descriptionOfGoods = "Forged Artical", challanQty = 600.0, okQty = 600.0, pendingQty = 0.0, materialWeight = 0.996, materialValue = 47625.0, nextProcess = "Shot Blasting", nextProcessQty = 600.0, transportName = "CHAUDHARY PARCEL", status = "COMPLETED"),
        "vc_gvpl_4" to OutsourceChallanRecord(challanNo = "VC/26-27/4", challanDate = "23-07-2026", deliveryDate = "28-07-2026", vendorName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.", prcNo = "PRC/26-27/5", productName = "25MM BONNET 800# A-105", processName = "Forging", batchNo = "CE001", hsnCode = "73261990", materialGrade = "ASTM A 105", descriptionOfGoods = "Forged Artical", challanQty = 600.0, okQty = 600.0, pendingQty = 0.0, materialWeight = 0.996, materialValue = 47625.0, nextProcess = "Shot Blasting", nextProcessQty = 600.0, transportName = "CHAUDHARY PARCEL", status = "COMPLETED"),
        "vc_gvpl_3" to OutsourceChallanRecord(challanNo = "VC/26-27/3", challanDate = "23-06-2026", deliveryDate = "28-06-2026", vendorName = "RADHARAMAN INDUTRIES", prcNo = "PRC/26-27/6", productName = "15MM BODY 800# A-105", processName = "Cutting", batchNo = "CE002", hsnCode = "73261990", materialGrade = "ASTM A 105", descriptionOfGoods = "Forged Artical", challanQty = 600.0, okQty = 600.0, pendingQty = 0.0, rate = 2.25, approxRate = 1350.0, materialWeight = 0.996, materialPrice = 77.0, preProcessCost = 1350.0, materialValue = 50003.8, nextProcess = "Forging", nextProcessQty = 600.0, netWeightBefore = 597.6, netWeightAfter = 597.6, transportName = "CHAUDHARY PARCEL", status = "COMPLETED")
    )

    private fun computeLiveOpenDemandDetails(
        salesDocs: List<SalesDocRecord>,
        dispatches: List<DispatchRecord> = emptyList()
    ): Pair<Map<String, Double>, Map<String, List<MrpDemandBreakdownEntry>>> {
        val dispatchedBySoItem = mutableMapOf<String, Double>()
        dispatches.forEach { dc ->
            if (GvplSalesCatalog.effectiveDispatchType(dc) != "DELIVERY_CHALLAN") return@forEach
            if (dc.soNo.isBlank() || dc.status.equals("CANCELLED", true)) return@forEach
            val soKey = dc.soNo.trim().lowercase()
            val lines = GvplSalesCatalog.parseSalesLines(dc.itemsJson)
            if (lines.isNotEmpty()) {
                lines.forEach { ln ->
                    val k = "$soKey::${ln.itemName.trim().lowercase()}"
                    dispatchedBySoItem[k] = (dispatchedBySoItem[k] ?: 0.0) + ln.qty.coerceAtLeast(0.0)
                }
            } else if (dc.productName.isNotBlank() && dc.totalQty > 0.0) {
                val k = "$soKey::${dc.productName.trim().lowercase()}"
                dispatchedBySoItem[k] = (dispatchedBySoItem[k] ?: 0.0) + dc.totalQty.coerceAtLeast(0.0)
            }
        }

        val totals = mutableMapOf<String, Double>()
        val entries = mutableMapOf<String, MutableList<MrpDemandBreakdownEntry>>()
        salesDocs.forEach { so ->
            if (!so.docType.equals("SALES_ORDER", true)) return@forEach
            val st = so.status.trim().uppercase()
            if (st != "PENDING" && st != "APPROVED" && st != "OPEN") return@forEach
            val soKey = so.docNo.trim().lowercase()
            val orderedByItem = mutableMapOf<String, Double>()
            GvplSalesCatalog.parseSalesLines(so.itemsJson).forEach { ln ->
                val iKey = ln.itemName.trim().lowercase()
                if (iKey.isNotBlank()) {
                    orderedByItem[iKey] = (orderedByItem[iKey] ?: 0.0) + ln.qty.coerceAtLeast(0.0)
                }
            }
            orderedByItem.forEach { (iKey, orderedQty) ->
                val dispQty = dispatchedBySoItem["$soKey::$iKey"] ?: 0.0
                val openQty = (orderedQty - dispQty).coerceAtLeast(0.0)
                if (openQty > 0.001) {
                    totals[iKey] = (totals[iKey] ?: 0.0) + openQty
                    entries.getOrPut(iKey) { mutableListOf() }.add(
                        MrpDemandBreakdownEntry(
                            sourceType = "DIRECT_SO",
                            refDoc = so.docNo,
                            label = "Direct Sales Order ${so.docNo}",
                            qty = openQty
                        )
                    )
                }
            }
        }
        return totals to entries
    }

    fun computeLiveOpenDemandByItem(
        salesDocs: List<SalesDocRecord>,
        dispatches: List<DispatchRecord> = emptyList()
    ): Map<String, Double> = computeLiveOpenDemandDetails(salesDocs, dispatches).first

    fun computeOrderDemandRows(
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        salesDocs: List<SalesDocRecord>? = null,
        dispatches: List<DispatchRecord> = emptyList()
    ): List<OrderDemandRow> {
        val liveOpenDemandByItem = if (salesDocs != null) computeLiveOpenDemandByItem(salesDocs, dispatches) else null
        val packedByBatch = ErpValidation.computePackedQtyByBatch(dispatches)
        val dispatchedByBatch = ErpValidation.computeDispatchedQtyByBatch(dispatches)

        fun openPrcRemaining(p: PrcRecord): Double {
            if (p.status !in listOf("PLANNING", "IN_PROGRESS", "ON_HOLD")) return 0.0
            val prcKey = p.prcNo.trim().lowercase()
            val batchKey = p.batchNo.trim().lowercase()
            val packed = maxOf(
                packedByBatch[prcKey] ?: 0.0,
                if (batchKey.isNotBlank()) packedByBatch[batchKey] ?: 0.0 else 0.0
            )
            val dispatched = maxOf(
                dispatchedByBatch[prcKey] ?: 0.0,
                if (batchKey.isNotBlank()) dispatchedByBatch[batchKey] ?: 0.0 else 0.0
            )
            val fulfilled = maxOf(p.completedQty, packed, dispatched)
            return (p.qty - fulfilled).coerceAtLeast(0.0)
        }

        return items.filter { it.itemType == "FINISH_GOODS" || it.itemType == "SEMI_FINISH" }.map { it ->
            val key = it.itemName.trim().lowercase()
            val matching = prcs.filter { p -> p.productName.trim().lowercase() == key }
            val activeWip = matching.sumOf { p -> openPrcRemaining(p) }
            val prodFinish = matching.sumOf { p -> p.completedQty }
            val rtdQty = it.stockQty
            val openSoDemand = if (liveOpenDemandByItem != null) liveOpenDemandByItem[key] ?: 0.0 else it.demandQty
            val totalDemand = maxOf(openSoDemand, it.minStockQty)
            val shortage = (totalDemand - (rtdQty + activeWip)).coerceAtLeast(0.0)
            OrderDemandRow(
                id = it.id,
                itemName = it.itemName,
                itemCode = it.itemCode,
                itemType = it.itemType,
                totalDemand = totalDemand,
                mrpQty = activeWip,
                prodFinish = prodFinish,
                rtdQty = rtdQty,
                shortageQty = shortage
            )
        }
    }

    fun computeMrpRows(
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        legacySubstringMatch: Boolean = false,
        salesDocs: List<SalesDocRecord>? = null,
        dispatches: List<DispatchRecord> = emptyList(),
        bomDefinitions: List<BomDefinitionRecord> = emptyList()
    ): List<MrpForecastRow> {
        fun matchItem(candidate: String, targetKey: String): Boolean {
            val c = candidate.trim().lowercase()
            if (c.isBlank() || targetKey.isBlank()) return false
            return if (legacySubstringMatch) c.contains(targetKey) else c == targetKey
        }

        // Live open Sales Order demand (strictly 0 for COMPLETED / SHORT_CLOSED / CANCELLED SOs)
        val liveDemandDetails = if (salesDocs != null) {
            computeLiveOpenDemandDetails(salesDocs, dispatches)
        } else {
            emptyMap<String, Double>() to emptyMap()
        }
        val liveOpenDemandByItem = liveDemandDetails.first
        val liveSoEntriesByItem = liveDemandDetails.second

        val packedByBatch = ErpValidation.computePackedQtyByBatch(dispatches)
        val dispatchedByBatch = ErpValidation.computeDispatchedQtyByBatch(dispatches)

        fun openPrcRemaining(p: PrcRecord): Double {
            if (p.status !in listOf("PLANNING", "IN_PROGRESS", "ON_HOLD")) return 0.0
            val prcKey = p.prcNo.trim().lowercase()
            val batchKey = p.batchNo.trim().lowercase()
            val packed = maxOf(
                packedByBatch[prcKey] ?: 0.0,
                if (batchKey.isNotBlank()) packedByBatch[batchKey] ?: 0.0 else 0.0
            )
            val dispatched = maxOf(
                dispatchedByBatch[prcKey] ?: 0.0,
                if (batchKey.isNotBlank()) dispatchedByBatch[batchKey] ?: 0.0 else 0.0
            )
            val fulfilled = maxOf(p.completedQty, packed, dispatched)
            return (p.qty - fulfilled).coerceAtLeast(0.0)
        }

        val bomByGroup = items
            .filter { it.itemType == "PRODUCT_GROUP" && it.bomSummary.isNotBlank() }
            .associate { it.itemName.trim().lowercase() to BomSerializer.parse(it.bomSummary) }

        val bomComponentDemand = mutableMapOf<String, Double>()
        val bomBreakdownByComp = mutableMapOf<String, MutableList<MrpDemandBreakdownEntry>>()

        items.filter { it.itemType == "FINISH_GOODS" || it.itemType == "SEMI_FINISH" }.forEach { fg ->
            val groupLines = BomSerializer.parseGroups(fg.groupName)
                .flatMap { grp -> bomByGroup[grp.lowercase()].orEmpty() }
            val directLines = BomSerializer.parse(fg.bomSummary)
            val wbLines = if (bomDefinitions.isNotEmpty()) {
                ItemWorkbenchCatalog.findBomForItem(fg, bomDefinitions)?.let { wbBom ->
                    ItemWorkbenchCatalog.parse(wbBom.workbenchJson, fg, wbBom, items, emptyList())
                        .bomMaterials
                        .map { BomLine(it.componentName.trim(), it.requiredQty) }
                        .filter { it.itemName.isNotBlank() }
                }.orEmpty()
            } else {
                emptyList()
            }
            val seenComponents = HashSet<String>()
            val combinedLines = buildList {
                (wbLines.ifEmpty { directLines }).forEach { ln ->
                    val k = ln.itemName.trim().lowercase()
                    if (k.isNotEmpty() && seenComponents.add(k)) add(ln)
                }
                groupLines.forEach { ln ->
                    val k = ln.itemName.trim().lowercase()
                    if (k.isNotEmpty() && seenComponents.add(k)) add(ln)
                }
            }
            if (combinedLines.isNotEmpty()) {
                val fgKey = fg.itemName.trim().lowercase()
                val fgWip = prcs
                    .filter { p -> p.productName.trim().lowercase() == fgKey }
                    .sumOf { p -> openPrcRemaining(p) }
                val fgOpenSoDemand = if (salesDocs != null) liveOpenDemandByItem[fgKey] ?: 0.0 else fg.demandQty
                val baseDemand = maxOf(fgOpenSoDemand, fg.minStockQty)
                val parentNetNeed = maxOf(fgWip, (baseDemand - fg.stockQty).coerceAtLeast(0.0))
                if (parentNetNeed > 0.0) {
                    combinedLines.forEach { ln ->
                        val compKey = ln.itemName.trim().lowercase()
                        val perUnit = ln.qty.coerceAtLeast(0.0)
                        if (compKey.isNotEmpty() && perUnit > 0.0) {
                            val explodedQty = parentNetNeed * perUnit
                            bomComponentDemand[compKey] = (bomComponentDemand[compKey] ?: 0.0) + explodedQty
                            bomBreakdownByComp.getOrPut(compKey) { mutableListOf() }.add(
                                MrpDemandBreakdownEntry(
                                    sourceType = "BOM_EXPLOSION",
                                    refDoc = fg.itemCode.ifBlank { fg.itemName },
                                    label = "BOM for ${fg.itemName} ($parentNetNeed x $perUnit)",
                                    qty = explodedQty
                                )
                            )
                        }
                    }
                }
            }
        }

        return items.filter { it.itemType != "PRODUCT_GROUP" }.map { it ->
            val key = it.itemName.trim().lowercase()
            val wipStock = prcs
                .filter { p -> p.productName.trim().lowercase() == key }
                .sumOf { p -> openPrcRemaining(p) }

            val prGen = purchaseDocs
                .filter { d -> d.docType == "INDENT" && d.status == "PENDING" }
                .sumOf { d ->
                    val lines = GvplPurchaseCatalog.parsePurchaseLineItems(d)
                    if (lines.isNotEmpty()) {
                        lines.filter { ln -> matchItem(ln.itemName, key) }.sumOf { ln -> ln.qty }
                    } else if (matchItem(d.itemName, key)) {
                        d.orderQty
                    } else 0.0
                }

            val pendingPo = purchaseDocs
                .filter { d -> d.docType == "PO" && d.status in listOf("PENDING", "APPROVED") }
                .sumOf { d ->
                    val lines = GvplPurchaseCatalog.parsePurchaseLineItems(d)
                    if (lines.isNotEmpty()) {
                        lines.filter { ln -> matchItem(ln.itemName, key) && !ln.shortClosed }
                            .sumOf { ln -> (ln.qty - ln.receiveQty).coerceAtLeast(0.0) }
                    } else if (matchItem(d.itemName, key)) {
                        (if (d.pendingQty > 0.0) d.pendingQty else (d.orderQty - d.receiveQty)).coerceAtLeast(0.0)
                    } else 0.0
                }

            val avail = it.stockQty.coerceAtLeast(0.0)
            val itemOpenSoDemand = if (salesDocs != null) liveOpenDemandByItem[key] ?: 0.0 else it.demandQty
            val minStock = it.minStockQty.coerceAtLeast(0.0)
            val directDemand = maxOf(itemOpenSoDemand, minStock)
            val bomDemand = bomComponentDemand[key] ?: 0.0
            val demand = directDemand + bomDemand
            val totalSupply = avail + wipStock + prGen + pendingPo
            val netBalance = totalSupply - demand
            val netShortage = (-netBalance).coerceAtLeast(0.0)

            val breakdown = buildList {
                if (salesDocs != null && itemOpenSoDemand >= minStock) {
                    addAll(liveSoEntriesByItem[key].orEmpty())
                } else if (salesDocs == null && itemOpenSoDemand > 0.0 && itemOpenSoDemand >= minStock) {
                    add(
                        MrpDemandBreakdownEntry(
                            sourceType = "DIRECT_SO",
                            refDoc = it.itemCode.ifBlank { it.itemName },
                            label = "Direct Item Demand",
                            qty = itemOpenSoDemand
                        )
                    )
                } else if (minStock > 0.0) {
                    add(
                        MrpDemandBreakdownEntry(
                            sourceType = "MIN_STOCK",
                            refDoc = it.itemCode.ifBlank { "MIN" },
                            label = "Minimum Safety Stock Level",
                            qty = minStock
                        )
                    )
                }
                addAll(bomBreakdownByComp[key].orEmpty())
            }

            MrpForecastRow(
                id = it.id,
                itemName = it.itemName,
                itemCode = it.itemCode,
                itemType = it.itemType,
                uom = it.uom.ifBlank { "NOS" },
                materialGrade = it.materialGrade,
                hsnCode = it.hsnCode,
                price = it.price,
                directDemand = directDemand,
                bomDemand = bomDemand,
                demand = demand,
                availableStock = avail,
                wipStock = wipStock,
                prGenerated = prGen,
                pendingPo = pendingPo,
                netBalance = netBalance,
                netShortage = netShortage,
                demandBreakdown = breakdown
            )
        }
    }

    fun computeStageBoardCards(
        configMasters: List<ConfigMasterRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        processLogs: List<ProcessLogRecord> = emptyList()
    ): List<StageBoardCard> {
        val custom = configMasters
            .filter { it.masterType == "PROCESS_STAGE" && it.status == "ACTIVE" }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
        val stages = linkedSetOf<String>().apply {
            addAll(STAGE_ORDER)
            addAll(custom)
        }.toList()
        fun roundQty(v: Double): Double = kotlin.math.round(v * 1000.0) / 1000.0

        val prcByKey = mutableMapOf<String, PrcRecord>()
        val activePrcs = mutableListOf<PrcRecord>()
        prcs.forEach { p ->
            val idK = p.id.trim().lowercase()
            val noK = p.prcNo.trim().lowercase()
            if (idK.isNotBlank()) prcByKey[idK] = p
            if (noK.isNotBlank()) prcByKey[noK] = p
            if (p.status in listOf("IN_PROGRESS", "PLANNING")) activePrcs += p
        }
        fun canonicalKey(p: PrcRecord): String = p.id.ifBlank { p.prcNo }.trim().lowercase()

        data class FlowAcc(var entered: Double = 0.0, var out: Double = 0.0, var rej: Double = 0.0, var matched: PrcRecord? = null)

        return stages.map { stage ->
            val stageLower = stage.trim().lowercase()
            var totalIn = 0.0
            var totalOk = 0.0
            val perPrcFlow = linkedMapOf<String, FlowAcc>()

            for (l in processLogs) {
                val action = l.actionType.trim().uppercase()
                val sName = l.stageName.trim().lowercase()
                val nStage = l.nextStage.trim().lowercase()
                val matched = l.prcId.trim().lowercase().takeIf { it.isNotBlank() }?.let { prcByKey[it] }
                    ?: l.prcNo.trim().lowercase().takeIf { it.isNotBlank() }?.let { prcByKey[it] }
                val pKey = matched?.let { canonicalKey(it) }
                    ?: l.prcId.ifBlank { l.prcNo }.ifBlank { "__orphan__" }.trim().lowercase()
                val flow = perPrcFlow.getOrPut(pKey) { FlowAcc(matched = matched) }.also {
                    if (it.matched == null && matched != null) it.matched = matched
                }

                if ((action == "MOVEMENT" && nStage == stageLower) || (action in listOf("LOG", "ADD_LOG") && sName == stageLower)) {
                    val q = l.acceptedQty.coerceAtLeast(0.0)
                    totalIn += q
                    flow.entered += q
                }
                if (action == "ACCEPT" && sName == stageLower) {
                    totalOk += l.acceptedQty.coerceAtLeast(0.0)
                }
                if (action == "MOVEMENT" && sName == stageLower && nStage.isNotBlank() && nStage != stageLower) {
                    flow.out += l.acceptedQty.coerceAtLeast(0.0)
                }
                if (sName == stageLower && l.rejectedQty > 0.0) {
                    flow.rej += l.rejectedQty.coerceAtLeast(0.0)
                }
            }

            val stageCurrentPrcs = activePrcs.filter { it.currentStage.trim().equals(stage, ignoreCase = true) }
            stageCurrentPrcs.forEach { p ->
                val pKey = canonicalKey(p)
                val flow = perPrcFlow.getOrPut(pKey) { FlowAcc(matched = p) }
                if (flow.entered <= 0.0001 && p.stageStockQty > 0.0) {
                    val legacyIn = p.stageStockQty.coerceAtLeast(0.0)
                    flow.entered += legacyIn
                    totalIn += legacyIn
                }
            }

            var stock = 0.0
            val activeAtStage = stageCurrentPrcs.map { canonicalKey(it) }.toMutableSet()
            perPrcFlow.forEach { (pKey, flow) ->
                val linked = flow.matched
                val isClosed = linked != null && linked.status in listOf("COMPLETED", "SHORT_CLOSED")
                if (isClosed) return@forEach
                val firDone = if (stageLower == "final inspection" && linked != null) linked.completedQty.coerceAtLeast(0.0) else 0.0
                val wip = roundQty((flow.entered - flow.out - flow.rej - firDone).coerceAtLeast(0.0))
                stock += wip
                if (linked != null && wip > 0.001) {
                    activeAtStage += pKey
                }
            }

            val pending = stageCurrentPrcs.sumOf { (it.qty - it.completedQty).coerceAtLeast(0.0) }
            var pendingQc = stageCurrentPrcs.sumOf { it.pendingQcQty }
            if (stage.equals("Final Inspection", ignoreCase = true)) {
                val qcPending = qcRecords
                    .filter {
                        GvplQualityCatalog.effectiveModule(it) == "FINAL_INSPECTION" &&
                            !it.subStatus.equals("COMPLETED", ignoreCase = true)
                    }
                    .sumOf { (it.inspectedQty - it.acceptedQty).coerceAtLeast(0.0) }
                pendingQc = maxOf(pendingQc, qcPending)
            }
            StageBoardCard(
                stageName = stage,
                inQty = roundQty(totalIn),
                okQty = roundQty(totalOk),
                pendingQc = roundQty(pendingQc),
                pending = roundQty(pending),
                stock = roundQty(stock),
                activePrcCount = activeAtStage.size
            )
        }
    }

    fun nextPrcNumber(prcs: List<PrcRecord>, fy: String = FinancialYearHelper.computeIndianFy()): String {
        return FinancialYearHelper.nextFyScopedDocNo("PRC", fy, prcs.map { it.prcNo })
    }

    fun nextOutsourceChallanNumber(
        challans: List<OutsourceChallanRecord>,
        fy: String = FinancialYearHelper.computeIndianFy()
    ): String {
        return FinancialYearHelper.nextFyScopedDocNo("VC", fy, challans.map { it.challanNo })
    }
}
