package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import com.example.data.ConfigMasterRecord
import com.example.data.ConflictAnalysisResult
import com.example.data.ConflictDiffEngine
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpDestination
import com.example.data.ErpValidation
import com.example.data.ItemRecord
import com.example.data.OutsourceChallanLineInput
import com.example.data.OutsourceChallanRecord
import com.example.data.OutsourceScoMeta
import com.example.data.PartyRecord
import com.example.data.PrcRecord
import com.example.data.ProductionCatalog
import com.example.data.ProductionValidation
import com.example.data.V2vTransferEngine
import com.example.data.VendorRateRecord
import com.example.ui.components.ConflictDiffDialog
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.theme.LocalGvplTheme

@Composable
fun PrcEditorDialog(
    initial: PrcRecord?,
    nextPrcNo: String,
    today: String,
    itemsList: List<ItemRecord>,
    parties: List<PartyRecord>,
    stageOptions: List<String>,
    existingPrcs: List<PrcRecord> = emptyList(),
    configMasters: List<ConfigMasterRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (PrcRecord) -> Unit
) {
    val isEdit = initial != null && initial.id.isNotBlank()
    var prcNo by remember { mutableStateOf(initial?.prcNo?.ifBlank { nextPrcNo } ?: nextPrcNo) }
    var prcDate by remember { mutableStateOf(initial?.prcDate?.ifBlank { today } ?: today) }
    var targetDate by remember { mutableStateOf(initial?.targetDate?.ifBlank { today } ?: today) }
    var customerName by remember { mutableStateOf(initial?.customerName?.ifBlank { "SELF" } ?: "SELF") }
    var soNo by remember { mutableStateOf(initial?.soNo ?: "") }
    var allocationTarget by remember {
        mutableStateOf(initial?.allocationTarget?.ifBlank { if (!initial.soNo.isNullOrBlank()) "SALES_ORDER" else "GENERAL_STOCK" } ?: "GENERAL_STOCK")
    }
    var soLineKey by remember { mutableStateOf(initial?.soLineKey ?: "") }
    var allocatedSerials by remember { mutableStateOf(initial?.allocatedSerials ?: "") }
    var soDate by remember { mutableStateOf(initial?.soDate ?: "") }
    var custPoNo by remember { mutableStateOf(initial?.custPoNo ?: "") }
    var productName by remember { mutableStateOf(initial?.productName ?: "") }
    var valveCategory by remember { mutableStateOf(initial?.valveCategory?.ifBlank { "FORGED" } ?: "FORGED") }
    var mfgRoute by remember { mutableStateOf(initial?.mfgRoute?.ifBlank { "REGULAR" } ?: "REGULAR") }
    var prcType by remember { mutableStateOf(initial?.prcType?.ifBlank { "REGULAR" } ?: "REGULAR") }
    var batchNo by remember { mutableStateOf(initial?.batchNo ?: "") }
    var heatNo by remember { mutableStateOf(initial?.heatNo ?: "") }
    var qty by remember { mutableStateOf(if ((initial?.qty ?: 0.0) > 0.0) initial!!.qty.toString() else "100") }
    var completedQty by remember { mutableStateOf((initial?.completedQty ?: 0.0).toString()) }
    var currentStage by remember { mutableStateOf(initial?.currentStage?.ifBlank { "Cutting" } ?: "Cutting") }
    var status by remember { mutableStateOf(initial?.status?.ifBlank { "PLANNING" } ?: "PLANNING") }
    var revisionNo by remember { mutableStateOf(initial?.revisionNo?.ifBlank { "R0" } ?: "R0") }
    var instruction by remember { mutableStateOf(initial?.instruction ?: "") }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val conflictBaseline = remember(initial?.id) {
        initial?.takeIf { it.id.isNotBlank() }?.let {
            ConflictDiffEngine.createBaseline(
                entityType = "PRC",
                entityId = it.id,
                label = it.prcNo.ifBlank { it.id },
                recordFields = ConflictDiffEngine.prcToConflictFields(it)
            )
        }
    }
    var conflictAnalysis by remember { mutableStateOf<ConflictAnalysisResult?>(null) }
    var pendingConflictPrc by remember { mutableStateOf<PrcRecord?>(null) }

    val customerOptions = remember(parties) {
        buildList {
            add(SearchableOption("SELF", "SELF (Stock Production)", "Internal stock batch", "SELF"))
            parties.filter { it.partyType == "CUSTOMER" || it.partyType == "BOTH" }.forEach { p ->
                add(
                    SearchableOption(
                        value = p.companyName,
                        label = p.companyName,
                        sublabel = listOf(p.city, p.gstin).filter { it.isNotBlank() }.joinToString(" • "),
                        badge = p.partyCode.ifBlank { "CUST" }
                    )
                )
            }
        }
    }

    val itemOptions = remember(itemsList) {
        itemsList.filter { it.itemType != "PRODUCT_GROUP" }.map { i ->
            SearchableOption(
                value = i.itemName,
                label = i.itemName,
                sublabel = listOf(i.itemCode, i.materialGrade, i.category).filter { it.isNotBlank() }.joinToString(" • "),
                badge = "Stk: ${i.stockQty.toInt()} ${i.uom.ifBlank { "NOS" }}"
            )
        }
    }

    ErpFormDialog(
        title = if (isEdit) "Edit PRC ${initial?.prcNo}" else "Create Production Route Card",
        confirmLabel = if (isEdit) "Update PRC" else "Create PRC",
        onDismiss = onDismiss,
        confirmEnabled = prcNo.isNotBlank() && productName.isNotBlank(),
        onConfirm = {
            val qVal = qty.toDoubleOrNull() ?: -1.0
            val doneVal = if (completedQty.isBlank()) 0.0 else completedQty.toDoubleOrNull() ?: -1.0
            val resolvedPrcDate = prcDate.trim().ifBlank { today }
            val resolvedTargetDate = targetDate.trim().ifBlank { today }
            val matchedItem = itemsList.firstOrNull { it.itemName.equals(productName.trim(), ignoreCase = true) }
            val computedOrderVal = if ((initial?.orderValue ?: 0.0) > 0.0) initial!!.orderValue else (matchedItem?.price ?: 0.0) * qVal.coerceAtLeast(0.0)
            val check = ProductionValidation.validatePrcRecord(
                prcNo = prcNo.trim(),
                prcDate = resolvedPrcDate,
                targetDate = resolvedTargetDate,
                soDate = soDate.trim(),
                productName = productName.trim(),
                qty = qVal,
                completedQty = doneVal,
                orderValue = computedOrderVal,
                status = status,
                existingPrcs = existingPrcs,
                editingId = initial?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            val candidate = (initial ?: PrcRecord()).copy(
                prcNo = prcNo.trim(),
                prcDate = prcDate.trim().ifBlank { today },
                targetDate = targetDate.trim().ifBlank { today },
                customerName = customerName.trim().ifBlank { "SELF" },
                soNo = soNo.trim(),
                soDate = soDate.trim(),
                custPoNo = custPoNo.trim(),
                productName = productName.trim(),
                valveCategory = valveCategory,
                mfgRoute = mfgRoute,
                prcType = prcType,
                batchNo = batchNo.trim(),
                heatNo = heatNo.trim(),
                qty = qVal,
                completedQty = doneVal,
                currentStage = currentStage,
                stageStockQty = if (isEdit) initial!!.stageStockQty else qVal,
                status = status,
                revisionNo = revisionNo.trim().ifBlank { "R0" },
                instruction = instruction.trim(),
                remark = remark.trim(),
                orderValue = if ((initial?.orderValue ?: 0.0) > 0.0) initial!!.orderValue else (matchedItem?.price ?: 0.0) * qVal,
                allocationTarget = allocationTarget.ifBlank { if (soNo.isNotBlank()) "SALES_ORDER" else "GENERAL_STOCK" },
                soLineKey = soLineKey.trim(),
                allocatedSerials = allocatedSerials.trim()
            )
            if (isEdit && conflictBaseline != null) {
                val liveServer = existingPrcs.firstOrNull { it.id == initial!!.id }
                if (liveServer != null) {
                    val analysis = ConflictDiffEngine.analyze(
                        baseline = conflictBaseline,
                        localFields = ConflictDiffEngine.prcToConflictFields(candidate),
                        serverFields = ConflictDiffEngine.prcToConflictFields(liveServer),
                        specs = ConflictDiffEngine.PRC_ORDER_FIELDS
                    )
                    if (analysis.hasConflict) {
                        pendingConflictPrc = candidate
                        conflictAnalysis = analysis
                        return@ErpFormDialog
                    }
                }
            }
            onSave(candidate)
        }
    ) {
        ProductionDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(prcNo, { prcNo = it; errorText = null }, "PRC No. *", modifier = Modifier.weight(1f))
            ErpTextField(prcDate, { prcDate = it; errorText = null }, "PRC Date *", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(targetDate, { targetDate = it; errorText = null }, "Target Delivery Date", modifier = Modifier.weight(1f))
            ErpTextField(soDate, { soDate = it; errorText = null }, "SO Date", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Customer *",
            selectedValue = customerName,
            options = customerOptions,
            onSelect = { customerName = it },
            allowCustom = true,
            addNewLabel = "+ Add Customer Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("CUSTOMER", q) },
            testTag = "prc_customer_picker"
        )
        ErpSearchableDropdownField(
            label = "Product / Valve Item (Item Master) *",
            selectedValue = productName,
            options = itemOptions,
            onSelect = { selected ->
                productName = selected
                val m = itemsList.firstOrNull { it.itemName.equals(selected, ignoreCase = true) }
                if (m?.category?.uppercase()?.contains("CAST") == true) valveCategory = "CAST"
            },
            allowCustom = true,
            addNewLabel = "+ Add New Item to Item Master",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.SubItem("FINISH_GOODS", q) },
            testTag = "prc_product_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(qty, { qty = it; errorText = null }, "Order Qty *", modifier = Modifier.weight(1f))
            ErpTextField(completedQty, { completedQty = it; errorText = null }, "Done Qty", modifier = Modifier.weight(1f))
            ErpTextField(revisionNo, { revisionNo = it }, "Rev.", modifier = Modifier.weight(0.7f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(soNo, { soNo = it }, "SO No.", modifier = Modifier.weight(1f))
            ErpTextField(custPoNo, { custPoNo = it }, "Cust. PO", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpDropdownField("Allocation", allocationTarget, listOf("SALES_ORDER", "GENERAL_STOCK"), { allocationTarget = it }, modifier = Modifier.weight(1f))
            ErpTextField(soLineKey, { soLineKey = it }, "SO Line Key", placeholder = "SO/...#L1", modifier = Modifier.weight(1f))
        }
        ErpTextField(allocatedSerials, { allocatedSerials = it }, "Allocated Valve Serials", placeholder = "G260001, G260002")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(batchNo, { batchNo = it }, "Batch No.", modifier = Modifier.weight(1f))
            ErpTextField(heatNo, { heatNo = it }, "Heat No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpDropdownField("Mfg. Route", mfgRoute, listOf("REGULAR", "NPD"), { mfgRoute = it }, modifier = Modifier.weight(1f))
            ErpDropdownField("PRC Type", prcType, listOf("REGULAR", "REWORK"), { prcType = it }, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpDropdownField("Category", valveCategory, listOf("FORGED", "CAST"), { valveCategory = it }, modifier = Modifier.weight(1f))
            ErpSearchableDropdownField(
                label = "Stage",
                selectedValue = currentStage,
                options = remember(stageOptions) { stageOptions.map { SearchableOption(it, it) } },
                onSelect = { currentStage = it },
                allowCustom = true,
                addNewLabel = "+ Add Process Stage",
                onAddNew = { onNavigateToCreator("PRC Form", ErpDestination.PRODUCTION, "PROCESS") },
                modifier = Modifier.weight(1f),
                testTag = "prc_stage_picker"
            )
        }
        ErpDropdownField("Status", status, listOf("PLANNING", "IN_PROGRESS", "ON_HOLD", "COMPLETED", "SHORT_CLOSED"), { status = it })
        ErpTextField(instruction, { instruction = it }, "Production Instruction", singleLine = false, minLines = 2)
        ErpTextField(remark, { remark = it }, "Remark")
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ ->
                when (target) {
                    is QuickAddTarget.SubItem -> productName = created
                    is QuickAddTarget.Customer -> customerName = created
                    else -> Unit
                }
            },
            onDismiss = { quickTarget = null }
        )
    }

    conflictAnalysis?.let { activeAnalysis ->
        val pending = pendingConflictPrc
        val editId = initial?.id.orEmpty()
        ConflictDiffDialog(
            analysis = activeAnalysis,
            onApplyMerge = { resolvedItems ->
                val liveServer = existingPrcs.firstOrNull { it.id == editId } ?: initial
                if (pending != null && liveServer != null) {
                    val merged = ConflictDiffEngine.applyPrcResolutions(
                        server = liveServer,
                        localCandidate = pending,
                        resolvedItems = resolvedItems
                    )
                    onSave(merged)
                }
                conflictAnalysis = null
                pendingConflictPrc = null
            },
            onDismiss = {
                conflictAnalysis = null
                pendingConflictPrc = null
            }
        )
    }
}

@Composable
fun OutsourceChallanEditorDialog(
    initial: OutsourceChallanRecord?,
    prefillPrc: PrcRecord?,
    nextChallanNo: String,
    today: String,
    parties: List<PartyRecord>,
    prcs: List<PrcRecord>,
    itemsList: List<ItemRecord>,
    configMasters: List<ConfigMasterRecord>,
    stageOptions: List<String>,
    existingChallans: List<OutsourceChallanRecord> = emptyList(),
    vendorRates: List<VendorRateRecord> = emptyList(),
    onQuickAddItem: (ItemRecord) -> Unit = {},
    onQuickAddParty: (PartyRecord) -> Unit = {},
    onQuickAddConfig: (ConfigMasterRecord) -> Unit = {},
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onSave: (OutsourceChallanRecord) -> Unit
) {
    val isEdit = initial != null && initial.id.isNotBlank()
    val seedItem = remember(prefillPrc, itemsList) {
        prefillPrc?.let { p -> itemsList.firstOrNull { it.itemName.equals(p.productName, ignoreCase = true) } }
    }

    var challanNo by remember { mutableStateOf(initial?.challanNo?.ifBlank { nextChallanNo } ?: nextChallanNo) }
    var challanDate by remember { mutableStateOf(initial?.challanDate?.ifBlank { today } ?: today) }
    var deliveryDate by remember { mutableStateOf(initial?.deliveryDate?.ifBlank { today } ?: today) }
    var vendorName by remember { mutableStateOf(initial?.vendorName ?: "") }
    var prcNo by remember { mutableStateOf(initial?.prcNo ?: prefillPrc?.prcNo ?: "") }
    var productName by remember { mutableStateOf(initial?.productName ?: prefillPrc?.productName ?: "") }
    val initProcess = initial?.processName?.ifBlank { "Forging" } ?: prefillPrc?.currentStage ?: "Forging"
    var processName by remember { mutableStateOf(initProcess) }
    var batchNo by remember { mutableStateOf(initial?.batchNo ?: prefillPrc?.batchNo ?: "") }
    var hsnCode by remember { mutableStateOf(initial?.hsnCode?.ifBlank { "73261990" } ?: seedItem?.hsnCode?.ifBlank { "73261990" } ?: "73261990") }
    var materialGrade by remember { mutableStateOf(initial?.materialGrade?.ifBlank { "ASTM A 105" } ?: seedItem?.materialGrade?.ifBlank { "ASTM A 105" } ?: "ASTM A 105") }
    var challanQty by remember {
        mutableStateOf(
            when {
                initial != null -> initial.challanQty.toString()
                prefillPrc != null -> ProductionValidation.computeOpenChallanCapacityForPrcProcess(
                    prc = prefillPrc,
                    processName = initProcess,
                    existingChallans = existingChallans
                ).coerceAtLeast(1.0).toString()
                else -> "100"
            }
        )
    }
    var rate by remember { mutableStateOf((initial?.rate ?: 0.0).toString()) }
    var materialWeight by remember { mutableStateOf((initial?.materialWeight ?: seedItem?.weightKg ?: 0.996).toString()) }
    var materialPrice by remember { mutableStateOf((initial?.materialPrice ?: seedItem?.price ?: 77.0).toString()) }
    var preProcessCost by remember { mutableStateOf((initial?.preProcessCost ?: 0.0).toString()) }
    val initialSco = remember(initial?.id, initial?.remark) {
        if (initial != null) EnterpriseUpgradeEngine.parseOutsourceScoMeta(initial) else OutsourceScoMeta()
    }
    var scoNo by remember { mutableStateOf(initialSco.scoNo.ifBlank { initial?.challanNo ?: nextChallanNo }) }
    var dcNo by remember { mutableStateOf(initialSco.dcNo.ifBlank { initial?.challanNo ?: nextChallanNo }) }
    var sacCode by remember { mutableStateOf(initialSco.sacCode.ifBlank { "998821" }) }
    var scoGstPercent by remember { mutableStateOf(initialSco.gstPercent.toString()) }
    var conversionFactor by remember { mutableStateOf(initialSco.conversionFactor.toString()) }
    var salesOrderRef by remember { mutableStateOf(initialSco.salesOrderRef.ifBlank { prefillPrc?.soNo.orEmpty() }) }
    var mrpRef by remember { mutableStateOf(initialSco.mrpRef) }
    var lotHeatNo by remember { mutableStateOf(initialSco.lotHeatNo.ifBlank { prefillPrc?.heatNo.orEmpty() }) }
    var includeCost by remember { mutableStateOf(initialSco.includeCost) }

    var transportName by remember { mutableStateOf(initial?.transportName?.ifBlank { "CHAUDHARY PARCEL" } ?: "CHAUDHARY PARCEL") }
    var vehicleNo by remember { mutableStateOf(initial?.vehicleNo ?: "") }
    var remark by remember { mutableStateOf(EnterpriseUpgradeEngine.stripOutsourceScoMeta(initial?.remark)) }
    var quickTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val conflictBaseline = remember(initial?.id) {
        initial?.takeIf { it.id.isNotBlank() }?.let {
            ConflictDiffEngine.createBaseline(
                entityType = "OUTSOURCE_CHALLAN",
                entityId = it.id,
                label = it.challanNo.ifBlank { it.id },
                recordFields = ConflictDiffEngine.challanToConflictFields(it)
            )
        }
    }
    var conflictAnalysis by remember { mutableStateOf<ConflictAnalysisResult?>(null) }
    var pendingConflictChallan by remember { mutableStateOf<OutsourceChallanRecord?>(null) }

    val tryAutoFillRate: (String, String, String) -> Unit = { v, proc, prod ->
        val contract = ProductionValidation.resolveVendorContractRate(v, proc, prod, vendorRates)
        if (contract != null && (rate.toDoubleOrNull() ?: 0.0) <= 0.0) {
            rate = contract.contractRate.toString()
        }
    }

    val vendorOptions = remember(parties) {
        val list = parties.filter { it.partyType in listOf("VENDOR", "SUPPLIER", "BOTH") }.ifEmpty { parties }
        list.map { p ->
            SearchableOption(
                value = p.companyName,
                label = p.companyName,
                sublabel = listOf(p.city, p.gstin).filter { it.isNotBlank() }.joinToString(" • "),
                badge = p.partyType
            )
        }
    }

    val prcOptions = remember(prcs) {
        prcs.filter { it.status != "SHORT_CLOSED" }.map { p ->
            SearchableOption(
                value = p.prcNo,
                label = "${p.prcNo} — ${p.productName}",
                sublabel = "Stage: ${p.currentStage} • Batch: ${p.batchNo.ifBlank { "-" }}",
                badge = "Qty: ${p.qty.toInt()}"
            )
        }
    }

    val transportOptions = remember(configMasters) {
        buildList {
            add(SearchableOption("CHAUDHARY PARCEL", "CHAUDHARY PARCEL", "Default GVPL Carrier", "TR"))
            configMasters.filter { it.masterType == "TRANSPORT" && it.status == "ACTIVE" }.forEach { t ->
                if (!t.name.equals("CHAUDHARY PARCEL", ignoreCase = true)) {
                    add(SearchableOption(t.name, t.name, t.subtitle, t.code))
                }
            }
        }
    }
    val hsnOptions = remember(configMasters) {
        configMasters.filter { it.masterType == "HSN" && it.code.isNotBlank() }
            .map { SearchableOption(it.code, it.code, it.details.ifBlank { it.name }, "${it.numericA.toInt()}%") }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label }
    }
    val gradeOptions = remember(configMasters) {
        configMasters.filter { it.masterType == "MATERIAL_GRADE" && it.name.isNotBlank() }
            .map { SearchableOption(it.name, it.name, it.parentGroup, it.colorCode.ifBlank { it.code }) }
            .distinctBy { it.value.lowercase() }
            .sortedBy { it.label }
    }

    ErpFormDialog(
        title = if (isEdit) "Edit Challan ${initial?.challanNo}" else "Add Outsource Challan (GST Sec 143)",
        confirmLabel = if (isEdit) "Update Challan" else "Save Challan",
        onDismiss = onDismiss,
        confirmEnabled = challanNo.isNotBlank() && vendorName.isNotBlank() && prcNo.isNotBlank(),
        onConfirm = {
            val q = challanQty.toDoubleOrNull() ?: -1.0
            val r = rate.toDoubleOrNull() ?: -1.0
            val wt = materialWeight.toDoubleOrNull() ?: -1.0
            val mp = materialPrice.toDoubleOrNull() ?: -1.0
            val pre = preProcessCost.toDoubleOrNull() ?: -1.0
            val resolvedChallanDate = challanDate.trim().ifBlank { today }
            val resolvedDeliveryDate = deliveryDate.trim().ifBlank { today }
            val check = ProductionValidation.validateOutsourceChallan(
                challanNo = challanNo.trim(),
                challanDate = resolvedChallanDate,
                deliveryDate = resolvedDeliveryDate,
                vendorName = vendorName.trim(),
                lines = listOf(
                    OutsourceChallanLineInput(
                        prcNo = prcNo.trim(),
                        processName = processName.trim(),
                        challanQty = q,
                        rate = r,
                        materialWeight = wt,
                        materialPrice = mp,
                        preProcessCost = pre
                    )
                ),
                existingChallans = existingChallans,
                prcs = prcs,
                editingId = initial?.id.orEmpty()
            )
            if (!check.valid) {
                errorText = check.errors.first()
                return@ErpFormDialog
            }
            errorText = null
            val mergedRemark = EnterpriseUpgradeEngine.mergeOutsourceScoMeta(
                plainRemark = remark.trim(),
                meta = initialSco.copy(
                    scoNo = scoNo.trim().ifBlank { challanNo.trim() },
                    dcNo = dcNo.trim().ifBlank { challanNo.trim() },
                    sacCode = sacCode.trim().ifBlank { "998821" },
                    gstPercent = scoGstPercent.toDoubleOrNull()?.coerceIn(0.0, 28.0) ?: 18.0,
                    conversionFactor = conversionFactor.toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0,
                    salesOrderRef = salesOrderRef.trim(),
                    mrpRef = mrpRef.trim(),
                    lotHeatNo = lotHeatNo.trim(),
                    includeCost = includeCost
                )
            )
            val candidate = (initial ?: OutsourceChallanRecord()).copy(
                challanNo = challanNo.trim(),
                challanDate = resolvedChallanDate,
                deliveryDate = resolvedDeliveryDate,
                vendorName = vendorName.trim(),
                prcNo = prcNo.trim(),
                productName = productName.trim().ifBlank { "Valve Component" },
                processName = processName.trim(),
                batchNo = batchNo.trim(),
                hsnCode = hsnCode.trim().ifBlank { "73261990" },
                materialGrade = materialGrade.trim().ifBlank { "ASTM A 105" },
                challanQty = q,
                rate = r,
                approxRate = q * r,
                materialWeight = wt,
                materialPrice = mp,
                preProcessCost = pre,
                netWeightBefore = q * wt,
                transportName = transportName.trim(),
                vehicleNo = vehicleNo.trim(),
                remark = mergedRemark
            )
            if (isEdit && conflictBaseline != null) {
                val liveServer = existingChallans.firstOrNull { it.id == initial!!.id }
                if (liveServer != null) {
                    val analysis = ConflictDiffEngine.analyze(
                        baseline = conflictBaseline,
                        localFields = ConflictDiffEngine.challanToConflictFields(candidate),
                        serverFields = ConflictDiffEngine.challanToConflictFields(liveServer),
                        specs = ConflictDiffEngine.OUTSOURCE_CHALLAN_FIELDS
                    )
                    if (analysis.hasConflict) {
                        pendingConflictChallan = candidate
                        conflictAnalysis = analysis
                        return@ErpFormDialog
                    }
                }
            }
            onSave(candidate)
        }
    ) {
        ProductionDialogErrorBanner(errorText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(challanNo, { challanNo = it; errorText = null }, "Challan No. *", modifier = Modifier.weight(1f))
            ErpTextField(challanDate, { challanDate = it; errorText = null }, "Challan Date *", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Jobwork Vendor *",
            selectedValue = vendorName,
            options = vendorOptions,
            onSelect = {
                vendorName = it
                errorText = null
                tryAutoFillRate(it, processName, productName)
            },
            allowCustom = true,
            addNewLabel = "+ Add Vendor Inline",
            onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Customer("VENDOR", q) },
            testTag = "challan_vendor_picker"
        )
        ErpSearchableDropdownField(
            label = "Select PRC *",
            selectedValue = prcNo,
            options = prcOptions,
            onSelect = { selected ->
                prcNo = selected
                errorText = null
                val p = prcs.firstOrNull { it.prcNo.equals(selected, ignoreCase = true) }
                if (p != null) {
                    productName = p.productName
                    batchNo = p.batchNo
                    val nextProc = if (p.currentStage != "Final Inspection") p.currentStage else processName
                    processName = nextProc
                    val cap = ProductionValidation.computeOpenChallanCapacityForPrcProcess(
                        prc = p,
                        processName = nextProc,
                        existingChallans = existingChallans,
                        excludeChallanId = initial?.id.orEmpty()
                    )
                    challanQty = (if (cap > 0.0) cap else ProductionValidation.computeOpenChallanCapacityForPrcProcess(p, nextProc, existingChallans)).toString()
                    val m = itemsList.firstOrNull { it.itemName.equals(p.productName, ignoreCase = true) }
                    if (m != null) {
                        if (m.hsnCode.isNotBlank()) hsnCode = m.hsnCode
                        if (m.materialGrade.isNotBlank()) materialGrade = m.materialGrade
                        if (m.weightKg > 0.0) materialWeight = m.weightKg.toString()
                        if (m.price > 0.0) materialPrice = m.price.toString()
                    }
                    tryAutoFillRate(vendorName, nextProc, p.productName)
                }
            },
            allowCustom = true,
            addNewLabel = "+ Create PRC in SOP Desk",
            onAddNew = { onNavigateToCreator("Outsource Challan", ErpDestination.PRODUCTION, "SOP_DESK") },
            testTag = "challan_prc_picker"
        )
        ErpTextField(productName, { productName = it }, "Item / Product Name")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpSearchableDropdownField(
                label = "Challan Process",
                selectedValue = processName,
                options = remember(stageOptions) { stageOptions.map { SearchableOption(it, it) } },
                onSelect = { proc ->
                    processName = proc
                    errorText = null
                    val matchedPrc = prcs.firstOrNull { it.prcNo.equals(prcNo.trim(), ignoreCase = true) }
                    if (matchedPrc != null && !isEdit) {
                        val cap = ProductionValidation.computeOpenChallanCapacityForPrcProcess(
                            prc = matchedPrc,
                            processName = proc,
                            existingChallans = existingChallans
                        )
                        challanQty = cap.toString()
                    }
                    tryAutoFillRate(vendorName, proc, productName)
                },
                allowCustom = true,
                addNewLabel = "+ Add Process Stage",
                onAddNew = { onNavigateToCreator("Outsource Challan", ErpDestination.PRODUCTION, "PROCESS") },
                modifier = Modifier.weight(1f),
                testTag = "challan_process_picker"
            )
            ErpTextField(challanQty, { challanQty = it; errorText = null }, "Challan Qty *", modifier = Modifier.weight(0.8f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpSearchableDropdownField(
                label = "HSN Code",
                selectedValue = hsnCode,
                options = hsnOptions,
                onSelect = { hsnCode = it },
                allowCustom = true,
                addNewLabel = "+ Add HSN Code",
                onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.Hsn(q) },
                modifier = Modifier.weight(1f),
                testTag = "challan_hsn_picker"
            )
            ErpSearchableDropdownField(
                label = "Grade",
                selectedValue = materialGrade,
                options = gradeOptions,
                onSelect = { materialGrade = it },
                allowCustom = true,
                addNewLabel = "+ Add Material Grade",
                onAddNewWithQuery = { q -> quickTarget = QuickAddTarget.MaterialGrade(q) },
                modifier = Modifier.weight(1f),
                testTag = "challan_grade_picker"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(materialWeight, { materialWeight = it }, "Unit Wt (Kg)", modifier = Modifier.weight(1f))
            ErpTextField(rate, { rate = it }, "Process Rate", modifier = Modifier.weight(1f))
            ErpTextField(materialPrice, { materialPrice = it }, "Mat. Price/Kg", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Transport",
            selectedValue = transportName,
            options = transportOptions,
            onSelect = { transportName = it },
            allowCustom = true,
            addNewLabel = "+ Add Transporter in Config",
            onAddNew = { onNavigateToCreator("Outsource Challan", ErpDestination.CONFIGURATION, "TRANSPORT") },
            testTag = "challan_transport_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No.", modifier = Modifier.weight(1f))
            ErpTextField(deliveryDate, { deliveryDate = it }, "Delivery Date", modifier = Modifier.weight(1f))
        }
        HorizontalDivider()
        Text("SCO Governance & Returnable DC Metadata", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(scoNo, { scoNo = it }, "SCO Order No.", modifier = Modifier.weight(1f))
            ErpTextField(dcNo, { dcNo = it }, "Returnable DC No.", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(sacCode, { sacCode = it }, "SAC Code", modifier = Modifier.weight(1f))
            ErpTextField(scoGstPercent, { scoGstPercent = it }, "GST %", modifier = Modifier.weight(0.8f))
            ErpTextField(conversionFactor, { conversionFactor = it }, "Conv. Factor", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(salesOrderRef, { salesOrderRef = it }, "Linked SO Ref", modifier = Modifier.weight(1f))
            ErpTextField(mrpRef, { mrpRef = it }, "MRP Ref", modifier = Modifier.weight(1f))
            ErpTextField(lotHeatNo, { lotHeatNo = it }, "Lot / Heat No", modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Include Job-Work Cost in Rollup", style = MaterialTheme.typography.bodySmall)
            Switch(checked = includeCost, onCheckedChange = { includeCost = it })
        }
        ErpTextField(remark, { remark = it }, "Remark")
    }

    quickTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = configMasters,
            allItems = itemsList,
            allParties = parties,
            onSaveConfig = onQuickAddConfig,
            onSaveItem = onQuickAddItem,
            onSaveParty = onQuickAddParty,
            onCreated = { created, _ ->
                when (target) {
                    is QuickAddTarget.Customer -> vendorName = created
                    is QuickAddTarget.Hsn -> hsnCode = created
                    is QuickAddTarget.MaterialGrade -> materialGrade = created
                    else -> Unit
                }
            },
            onDismiss = { quickTarget = null }
        )
    }

    conflictAnalysis?.let { activeAnalysis ->
        val pending = pendingConflictChallan
        val editId = initial?.id.orEmpty()
        ConflictDiffDialog(
            analysis = activeAnalysis,
            onApplyMerge = { resolvedItems ->
                val liveServer = existingChallans.firstOrNull { it.id == editId } ?: initial
                if (pending != null && liveServer != null) {
                    val merged = ConflictDiffEngine.applyChallanResolutions(
                        server = liveServer,
                        localCandidate = pending,
                        resolvedItems = resolvedItems
                    )
                    onSave(merged)
                }
                conflictAnalysis = null
                pendingConflictChallan = null
            },
            onDismiss = {
                conflictAnalysis = null
                pendingConflictChallan = null
            }
        )
    }
}

@Composable
fun ReceiveJobworkDialog(
    challan: OutsourceChallanRecord,
    today: String,
    stageOptions: List<String>,
    parties: List<PartyRecord> = emptyList(),
    onNavigateToCreator: (label: String, dest: ErpDestination, sub: String?) -> Unit = { _, _, _ -> },
    onDismiss: () -> Unit,
    onConfirm: (
        inwardDate: String,
        okQty: Double,
        rejQty: Double,
        wpReturnQty: Double,
        nextProcess: String,
        netWtBefore: Double,
        scrapWt: Double,
        processLost: Double,
        netWtAfter: Double,
        remark: String
    ) -> Unit,
    onConfirmV2v: ((
        transferDate: String,
        transferQty: Double,
        rejQty: Double,
        wpReturnQty: Double,
        toVendorName: String,
        nextProcess: String,
        expectedReturnDate: String,
        nextRate: Double,
        netWtBefore: Double,
        scrapWt: Double,
        processLost: Double,
        netWtAfter: Double,
        remark: String
    ) -> Unit)? = null
) {
    val suggestedNext = remember(challan, stageOptions) {
        val idx = ProductionCatalog.STAGE_ORDER.indexOfFirst { it.equals(challan.processName, ignoreCase = true) }
        if (idx >= 0 && idx < ProductionCatalog.STAGE_ORDER.lastIndex) ProductionCatalog.STAGE_ORDER[idx + 1] else "Final Inspection"
    }
    var isV2vMode by remember(challan.id) { mutableStateOf(false) }
    var inwardDate by remember { mutableStateOf(today.ifBlank { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) }) }
    var okQty by remember { mutableStateOf(challan.pendingQty.coerceAtLeast(0.0).toString()) }
    var rejQty by remember { mutableStateOf("0") }
    var wpReturn by remember { mutableStateOf("0") }
    var nextProcess by remember { mutableStateOf(challan.nextProcess.ifBlank { suggestedNext }) }
    var v2vVendorName by remember(challan.id) { mutableStateOf("") }
    var v2vExpectedReturn by remember(challan.id) { mutableStateOf(challan.expectedReturnDate.ifBlank { challan.deliveryDate }) }
    var v2vNextRate by remember(challan.id) { mutableStateOf("0") }
    val initWt = if (challan.netWeightBefore > 0.0) challan.netWeightBefore else challan.challanQty * challan.materialWeight
    var netWtBefore by remember { mutableStateOf(String.format(java.util.Locale.US, "%.2f", initWt)) }
    var scrapWt by remember { mutableStateOf(challan.scrapWeight.toString()) }
    var netWtAfter by remember { mutableStateOf(String.format(java.util.Locale.US, "%.2f", initWt)) }
    var remark by remember { mutableStateOf("") }
    var errorText by remember(challan.id) { mutableStateOf<String?>(null) }

    val vendorOptions = remember(parties) {
        parties.filter { it.companyName.isNotBlank() }.map { SearchableOption(it.companyName, it.companyName) }
    }

    val wtBeforeRaw = if (netWtBefore.isBlank()) 0.0 else netWtBefore.toDoubleOrNull() ?: -1.0
    val wtAfterRaw = if (netWtAfter.isBlank()) 0.0 else netWtAfter.toDoubleOrNull() ?: -1.0
    val bhukkiRaw = if (scrapWt.isBlank()) 0.0 else scrapWt.toDoubleOrNull() ?: -1.0
    val wtBeforeNum = wtBeforeRaw.coerceAtLeast(0.0)
    val wtAfterNum = wtAfterRaw.coerceAtLeast(0.0)
    val bhukkiNum = bhukkiRaw.coerceAtLeast(0.0)
    val computedLossKg = (wtBeforeNum - wtAfterNum - bhukkiNum).coerceAtLeast(0.0)
    val lossPct = if (wtBeforeNum > 0.0) (computedLossKg / wtBeforeNum) * 100.0 else 0.0
    val okVal = if (okQty.isBlank()) 0.0 else okQty.toDoubleOrNull() ?: -1.0
    val rejVal = if (rejQty.isBlank()) 0.0 else rejQty.toDoubleOrNull() ?: -1.0
    val wpVal = if (wpReturn.isBlank()) 0.0 else wpReturn.toDoubleOrNull() ?: -1.0
    val okNum = okVal.coerceAtLeast(0.0)
    val rejNum = rejVal.coerceAtLeast(0.0)
    val yieldPct = if ((okNum + rejNum) > 0.0) (okNum / (okNum + rejNum)) * 100.0 else 100.0
    val highLossAlert = wtBeforeNum > 0.0 && lossPct > 5.0
    val v2vCalc = remember(challan, okNum) {
        V2vTransferEngine.computeCarriedMaterialValue(challan, okNum)
    }

    ErpFormDialog(
        title = if (isV2vMode) "Direct V2V Transfer — ${challan.challanNo}" else "Receive Jobwork — ${challan.challanNo}",
        confirmLabel = if (isV2vMode) "Create V2V Challan" else "Record Inward & Queue QC",
        onDismiss = onDismiss,
        confirmEnabled = true,
        onConfirm = {
            val err = ProductionValidation.validateReceiveJobworkInput(
                inwardDate = inwardDate.trim(),
                okQty = okVal,
                rejQty = rejVal,
                wpReturnQty = wpVal,
                pendingCap = challan.pendingQty,
                netWeightBefore = wtBeforeRaw,
                netWeightAfter = wtAfterRaw,
                scrapWeight = bhukkiRaw
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            if (isV2vMode) {
                if (v2vVendorName.trim().isBlank()) {
                    errorText = "Select target Vendor B for direct V2V transfer."
                    return@ErpFormDialog
                }
                if (v2vVendorName.trim().equals(challan.vendorName.trim(), ignoreCase = true)) {
                    errorText = "Target Vendor B must be different from current Vendor A."
                    return@ErpFormDialog
                }
                if (okVal <= 0.0) {
                    errorText = "Transfer OK Qty must be greater than 0."
                    return@ErpFormDialog
                }
                errorText = null
                val nextRateNum = v2vNextRate.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                onConfirmV2v?.invoke(
                    inwardDate.trim(),
                    okVal,
                    rejVal,
                    wpVal,
                    v2vVendorName.trim(),
                    nextProcess,
                    v2vExpectedReturn.trim(),
                    nextRateNum,
                    wtBeforeNum,
                    bhukkiNum,
                    kotlin.math.round(computedLossKg * 1000.0) / 1000.0,
                    wtAfterNum,
                    remark.trim()
                )
            } else {
                errorText = null
                onConfirm(
                    inwardDate.trim(),
                    okVal,
                    rejVal,
                    wpVal,
                    nextProcess,
                    wtBeforeNum,
                    bhukkiNum,
                    kotlin.math.round(computedLossKg * 1000.0) / 1000.0,
                    wtAfterNum,
                    remark.trim()
                )
            }
        }
    ) {
        val t = LocalGvplTheme.current
        ProductionDialogErrorBanner(errorText)
        Text(
            "${challan.vendorName} • ${challan.prcNo} (${challan.processName}) • Pending: ${challan.pendingQty.toInt()}",
            style = MaterialTheme.typography.labelMedium
        )
        if (onConfirmV2v != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (!isV2vMode) t.accentPrimary else t.headerSurface,
                    border = BorderStroke(1.dp, if (!isV2vMode) t.accentPrimary else t.border),
                    onClick = { isV2vMode = false; errorText = null },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Receive In-House",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (!isV2vMode) t.cardSurface else t.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isV2vMode) t.accentPrimary else t.headerSurface,
                    border = BorderStroke(1.dp, if (isV2vMode) t.accentPrimary else t.border),
                    onClick = { isV2vMode = true; errorText = null },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Direct V2V Transfer",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isV2vMode) t.cardSurface else t.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
            }
        }
        ErpTextField(inwardDate, { inwardDate = it; errorText = null }, if (isV2vMode) "Transfer Date *" else "Inward Date *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(okQty, { okQty = it; errorText = null }, if (isV2vMode) "Transfer Qty *" else "OK Qty *", modifier = Modifier.weight(1f))
            ErpTextField(rejQty, { rejQty = it; errorText = null }, "Rej Qty", modifier = Modifier.weight(1f))
            ErpTextField(wpReturn, { wpReturn = it; errorText = null }, "W.P. Ret", modifier = Modifier.weight(1f))
        }
        if (isV2vMode) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.accentContainer,
                border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Vendor A (${challan.vendorName}) to Vendor B — Linked Child Challan",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                    ErpSearchableDropdownField(
                        label = "Target Vendor B *",
                        selectedValue = v2vVendorName,
                        options = vendorOptions,
                        onSelect = { v2vVendorName = it; errorText = null },
                        allowCustom = true,
                        testTag = "v2v_target_vendor_picker"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ErpTextField(v2vExpectedReturn, { v2vExpectedReturn = it }, "Expected Return (YYYY-MM-DD)", modifier = Modifier.weight(1f))
                        ErpTextField(v2vNextRate, { v2vNextRate = it }, "Next JW Rate (INR)", modifier = Modifier.weight(1f))
                    }
                    Text(
                        "Carried Value: INR ${String.format(java.util.Locale.US, "%.2f", v2vCalc.carriedMaterialValue)} (Base ${String.format(java.util.Locale.US, "%.2f", v2vCalc.incomingMaterialValue)} + Vendor A JW ${String.format(java.util.Locale.US, "%.2f", v2vCalc.jobWorkCost)})",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.textPrimary
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(netWtBefore, { netWtBefore = it; errorText = null }, "Issued Wt Before (Kg)", modifier = Modifier.weight(1f))
            ErpTextField(netWtAfter, { netWtAfter = it; errorText = null }, "Received Wt After (Kg)", modifier = Modifier.weight(1f))
        }
        ErpTextField(scrapWt, { scrapWt = it; errorText = null }, "Recoverable Scrap / Bhukki Returned (Kg) — Auto-posts to Scrap Stock")

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (highLossAlert) t.dangerBg else t.headerSurface,
            border = BorderStroke(1.dp, if (highLossAlert) t.dangerInk else t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Live Mass-Balance & Forging/Machining Yield",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (highLossAlert) t.dangerInk else t.accentPrimary
                )
                Text(
                    "Kerf / Burning Loss: ${String.format(java.util.Locale.US, "%.2f", computedLossKg)} kg (${String.format(java.util.Locale.US, "%.1f", lossPct)}%) • Vendor Yield: ${String.format(java.util.Locale.US, "%.1f", yieldPct)}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (highLossAlert) t.dangerInk else t.textPrimary
                )
                if (highLossAlert) {
                    Text(
                        "WARNING: Process loss exceeds 5% tolerance! Verify vendor Bhukki scrap return before approving.",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = t.dangerInk
                    )
                }
                Text(
                    if (isV2vMode) "Creates a linked V2V_TRANSFER child challan with carried GST valuation and updates parent challan."
                    else "Strict QC Gate: Received OK qty will automatically open a Vendor Inspection QC ticket.",
                    style = MaterialTheme.typography.labelSmall,
                    color = t.textMeta
                )
            }
        }

        ErpSearchableDropdownField(
            label = if (isV2vMode) "Next Process at Vendor B" else "Move PRC To Next Process",
            selectedValue = nextProcess,
            options = remember(stageOptions) { stageOptions.map { SearchableOption(it, it) } },
            onSelect = { nextProcess = it },
            allowCustom = true,
            addNewLabel = "+ Add Process Stage",
            onAddNew = { onNavigateToCreator("Receive Jobwork", ErpDestination.PRODUCTION, "PROCESS") },
            testTag = "receive_next_process_picker"
        )
        ErpTextField(remark, { remark = it }, if (isV2vMode) "V2V Transfer Remark" else "Inward Remark")
    }
}

@Composable
fun ProcessMasterDialog(
    initial: ConfigMasterRecord?,
    nextCode: String,
    existingMasters: List<ConfigMasterRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var code by remember { mutableStateOf(initial?.code?.ifBlank { nextCode } ?: nextCode) }
    var category by remember { mutableStateOf(initial?.category?.ifBlank { "Machining" } ?: "Machining") }
    var lineInspection by remember { mutableStateOf(initial?.flagA ?: true) }
    var remark by remember { mutableStateOf(initial?.subtitle ?: initial?.details ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = if (initial == null) "Add Production Process" else "Edit Process",
        confirmLabel = "Save Process",
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            val resolvedCode = code.trim().ifBlank { nextCode }
            val err = ProductionValidation.validateProcessMaster(
                name = name.trim(),
                code = resolvedCode,
                existingMasters = existingMasters,
                editingId = initial?.id.orEmpty()
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            errorText = null
            onSave(
                (initial ?: ConfigMasterRecord(masterType = "PROCESS_STAGE")).copy(
                    masterType = "PROCESS_STAGE",
                    code = resolvedCode,
                    name = name.trim(),
                    category = category,
                    flagA = lineInspection,
                    subtitle = remark.trim(),
                    details = remark.trim(),
                    status = "ACTIVE"
                )
            )
        }
    ) {
        ProductionDialogErrorBanner(errorText)
        ErpTextField(name, { name = it; errorText = null }, "Process Name *")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            ErpTextField(code, { code = it; errorText = null }, "Code", modifier = Modifier.weight(1f))
            ErpDropdownField("Type", category, listOf("Machining", "Forging", "Other"), { category = it }, modifier = Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Line Inspection Required", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = lineInspection, onCheckedChange = { lineInspection = it })
        }
        ErpTextField(remark, { remark = it }, "Remark")
    }
}

@Composable
fun ReasonMasterDialog(
    initial: ConfigMasterRecord?,
    defaultType: String,
    nextCode: String,
    existingMasters: List<ConfigMasterRecord> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (ConfigMasterRecord) -> Unit
) {
    var masterType by remember { mutableStateOf(initial?.masterType?.ifBlank { defaultType } ?: defaultType) }
    var code by remember { mutableStateOf(initial?.code?.ifBlank { nextCode } ?: nextCode) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }

    ErpFormDialog(
        title = if (initial == null) "Add Reason Master" else "Edit Reason",
        confirmLabel = "Save Reason",
        onDismiss = onDismiss,
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            val resolvedCode = code.trim().ifBlank { nextCode }
            val err = ProductionValidation.validateReasonMaster(
                masterType = masterType,
                code = resolvedCode,
                name = name.trim(),
                existingMasters = existingMasters,
                editingId = initial?.id.orEmpty()
            )
            if (err != null) {
                errorText = err
                return@ErpFormDialog
            }
            errorText = null
            onSave(
                (initial ?: ConfigMasterRecord(masterType = masterType)).copy(
                    masterType = masterType,
                    code = resolvedCode,
                    name = name.trim(),
                    category = masterType,
                    status = "ACTIVE"
                )
            )
        }
    ) {
        ProductionDialogErrorBanner(errorText)
        ErpDropdownField(
            label = "Reason Type",
            selectedValue = masterType,
            options = listOf("REJECTION_REASON", "IDLE_REASON", "REWORK_REASON", "NON_FEASIBILITY_REASON"),
            onSelect = { masterType = it; errorText = null }
        )
        ErpTextField(code, { code = it; errorText = null }, "Reason Code *")
        ErpTextField(name, { name = it; errorText = null }, "Reason Description *")
    }
}

@Composable
private fun ProductionDialogErrorBanner(message: String?) {
    if (message.isNullOrBlank()) return
    val t = LocalGvplTheme.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = t.dangerBg,
        border = BorderStroke(1.dp, t.dangerBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = t.dangerInk,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
