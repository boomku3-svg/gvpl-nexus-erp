package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BomDefinitionRecord
import com.example.data.ChallanBatchRow
import com.example.data.ComponentAvailabilityRow
import com.example.data.ConfigMasterRecord
import com.example.data.DispatchRecord
import com.example.data.ApprovalStateValues
import com.example.data.EnterpriseUpgradeEngine
import com.example.data.ErpValidation
import com.example.data.ExportCratingMeta
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplSalesCatalog
import com.example.data.ItemRecord
import com.example.data.ItemWorkbenchCatalog
import com.example.data.MachineDowntimeRecord
import com.example.data.PackingBatchRow
import com.example.data.PackingDispatchEngine
import com.example.data.ComplianceGateResult
import com.example.data.ConflictAnalysisResult
import com.example.data.ConflictDiffEngine
import com.example.data.QaComplianceRecord
import com.example.data.SalesGovernanceMeta
import com.example.data.SalesQapMeta
import com.example.data.Stage8DispatchMeta
import com.example.data.ValveLifecycleEngine
import com.example.data.ValveSerialRecord
import com.example.services.ShareAndLabelService
import com.example.data.PartyRecord
import com.example.data.Phase4Engines
import com.example.data.PodStatus
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesFeasibilityEngine
import com.example.data.SalesLineItem
import com.example.data.SalesOrderEngineeringMeta
import com.example.data.SalesValidation
import androidx.compose.ui.platform.LocalContext
import com.example.ui.components.BadgeTone
import com.example.ui.components.ConflictDiffDialog
import com.example.ui.components.DriveAttachmentPickerField
import com.example.ui.components.ErpDropdownField
import com.example.ui.components.ErpFormatters
import com.example.ui.components.ErpFormDialog
import com.example.ui.components.ErpSearchableDropdownField
import com.example.ui.components.ErpTextField
import com.example.ui.components.SearchableOption
import com.example.ui.components.StatusBadge
import com.example.ui.icons.GvplIcons
import com.example.ui.theme.LocalGvplTheme
import com.example.viewmodel.ErpViewModel
import java.util.Locale

@Composable
fun SalesLineItemEditorDialog(
    mode: String, // ENQUIRY | QUOTATION | SALES_ORDER | DELIVERY_CHALLAN
    initial: SalesLineItem?,
    items: List<ItemRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allParties: List<PartyRecord>,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onSave: (SalesLineItem) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var itemId by remember { mutableStateOf(initial?.itemId ?: "") }
    var itemCode by remember { mutableStateOf(initial?.itemCode ?: "") }
    var itemName by remember { mutableStateOf(initial?.itemName ?: "") }
    var partDrgNo by remember { mutableStateOf(initial?.partDrgNo ?: "") }
    var materialGrade by remember { mutableStateOf(initial?.materialGrade ?: "") }
    var hsnCode by remember { mutableStateOf(initial?.hsnCode ?: "84818030") }
    var uom by remember { mutableStateOf(initial?.uom ?: "NOS") }
    var fgWeightText by remember { mutableStateOf(if ((initial?.fgWeightKg ?: 0.0) > 0.0) initial!!.fgWeightKg.toString() else "") }
    var annualVolText by remember { mutableStateOf(if ((initial?.annualVol ?: 0.0) > 0.0) initial!!.annualVol.toString() else "0") }
    var moqText by remember { mutableStateOf((initial?.moqQty ?: initial?.qty ?: 1.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }) }
    var qtyText by remember { mutableStateOf((initial?.qty ?: initial?.moqQty ?: 1.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }) }
    var priceText by remember { mutableStateOf((initial?.price ?: 0.0).let { if (it == 0.0) "" else it.toString() }) }
    var toolCostText by remember { mutableStateOf((initial?.toolCost ?: 0.0).let { if (it == 0.0) "0" else it.toString() }) }
    var discText by remember { mutableStateOf((initial?.discPercent ?: 0.0).let { if (it == 0.0) "0" else it.toString() }) }
    var gstText by remember { mutableStateOf((initial?.gstPercent ?: 18.0).let { if (it == it.toInt().toDouble()) it.toInt().toString() else it.toString() }) }
    var revisionNo by remember { mutableStateOf(initial?.revisionNo ?: "") }
    var drawingReceipt by remember { mutableStateOf(initial?.drawingReceipt ?: "NO") }
    var deliveryDate by remember { mutableStateOf(initial?.deliveryDate ?: "") }
    var serialMode by remember {
        mutableStateOf(
            when (initial?.serialMode?.uppercase()) {
                "AUTO", "CUSTOM", "NONE" -> initial.serialMode.uppercase()
                else -> if (mode == "SALES_ORDER") "AUTO" else "NONE"
            }
        )
    }
    var customSerials by remember { mutableStateOf(initial?.customSerials ?: "") }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }
    var quickAddTarget by remember { mutableStateOf<QuickAddTarget?>(null) }

    val itemOptions = remember(items) {
        val fg = items.filter { it.itemType == "FINISH_GOODS" }
        val others = items.filter { it.itemType != "FINISH_GOODS" }
        (fg + others).map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "${it.itemCode.ifBlank { it.itemType }} | Grade: ${it.materialGrade.ifBlank { "-" }} | Stock: ${ErpFormatters.qty(it.stockQty)} ${it.uom}",
                badge = "Rs ${it.price.toInt()}"
            )
        }
    }

    val applyMatchedItem: (String) -> Unit = { selectedName ->
        itemName = selectedName
        val m = items.firstOrNull { it.itemName.equals(selectedName, true) }
        if (m != null) {
            itemId = m.id
            itemCode = m.itemCode
            if (partDrgNo.isBlank()) partDrgNo = m.itemCode
            if (m.materialGrade.isNotBlank()) materialGrade = m.materialGrade
            if (m.hsnCode.isNotBlank()) hsnCode = m.hsnCode
            if (m.uom.isNotBlank()) uom = m.uom
            if (m.weightKg > 0.0 && fgWeightText.isBlank()) fgWeightText = m.weightKg.toString()
            if (m.price > 0.0 && (priceText.isBlank() || priceText == "0")) priceText = m.price.toString()
            if (m.gstPercent > 0.0) gstText = if (m.gstPercent == m.gstPercent.toInt().toDouble()) m.gstPercent.toInt().toString() else m.gstPercent.toString()
        }
    }

    val parsedLineQty = (if (mode == "ENQUIRY") moqText.toDoubleOrNull() else qtyText.toDoubleOrNull()) ?: 0.0

    ErpFormDialog(
        title = if (initial == null) "Add Item Line" else "Update Item Line",
        confirmLabel = "Save Item",
        onDismiss = onDismiss,
        confirmEnabled = itemName.isNotBlank() && parsedLineQty > 0.0,
        onConfirm = {
            val qVal = parsedLineQty
            onSave(
                SalesLineItem(
                    itemId = itemId,
                    itemCode = itemCode.trim(),
                    itemName = itemName.trim(),
                    partDrgNo = partDrgNo.trim(),
                    materialGrade = materialGrade.trim(),
                    hsnCode = hsnCode.trim().ifBlank { "84818030" },
                    uom = uom.trim().ifBlank { "NOS" },
                    fgWeightKg = fgWeightText.toDoubleOrNull() ?: 0.0,
                    annualVol = annualVolText.toDoubleOrNull() ?: 0.0,
                    moqQty = (moqText.toDoubleOrNull() ?: qVal).coerceAtLeast(0.0),
                    qty = qVal.coerceAtLeast(0.0),
                    price = (priceText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
                    toolCost = (toolCostText.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0),
                    discPercent = (discText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0),
                    gstPercent = (gstText.toDoubleOrNull() ?: 18.0).coerceAtLeast(0.0),
                    revisionNo = revisionNo.trim(),
                    drawingReceipt = drawingReceipt,
                    deliveryDate = deliveryDate.trim(),
                    remark = remark.trim(),
                    serialMode = if (mode == "SALES_ORDER") serialMode else (initial?.serialMode ?: "NONE"),
                    customSerials = if (mode == "SALES_ORDER" && serialMode == "CUSTOM") customSerials.trim() else ""
                )
            )
            onDismiss()
        }
    ) {
        ErpSearchableDropdownField(
            label = "Product / Item Name *",
            selectedValue = itemName,
            options = itemOptions,
            onSelect = applyMatchedItem,
            placeholder = "Search Finish Goods / Valves...",
            allowCustom = true,
            addNewLabel = "+ Add New Finish Goods Item",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.SubItem("FINISH_GOODS", q) },
            testTag = "sales_line_item_picker"
        )
        if (mode == "ENQUIRY") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(moqText, { moqText = it; qtyText = it }, "MOQ / Lot Qty *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(annualVolText, { annualVolText = it }, "Annual Vol", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(partDrgNo, { partDrgNo = it }, "Part / Drg No.", modifier = Modifier.weight(1f))
                ErpTextField(fgWeightText, { fgWeightText = it }, "FG Weight (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(materialGrade, { materialGrade = it }, "Material Grade", modifier = Modifier.weight(1.2f))
                ErpDropdownField("Drawing Receipt", drawingReceipt, listOf("NO", "YES"), { drawingReceipt = it }, modifier = Modifier.weight(0.8f))
            }
        } else if (mode == "DELIVERY_CHALLAN") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(qtyText, { qtyText = it }, "Qty *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(priceText, { priceText = it }, "Price", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(hsnCode, { hsnCode = it }, "HSN / SAC", modifier = Modifier.weight(1f))
                ErpTextField(uom, { uom = it }, "UOM", modifier = Modifier.weight(0.8f))
            }
        } else {
            // QUOTATION or SALES_ORDER
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(qtyText, { qtyText = it; moqText = it }, "Quantity *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(priceText, { priceText = it }, "Price / Rate *", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(discText, { discText = it }, "Disc (%)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.9f))
                ErpDropdownField(
                    label = "GST (%)",
                    selectedValue = if (gstText == "0") "NILL" else "$gstText%",
                    options = GvplSalesCatalog.GST_RATES.map { r -> if (r == 0.0) "NILL" else if (r == r.toInt().toDouble()) "${r.toInt()}%" else "$r%" },
                    onSelect = { sel -> gstText = if (sel == "NILL") "0" else sel.removeSuffix("%") },
                    modifier = Modifier.weight(1.1f)
                )
            }
            if (mode == "QUOTATION") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(annualVolText, { annualVolText = it }, "Annual Vol", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    ErpTextField(toolCostText, { toolCostText = it }, "Tool Cost", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(partDrgNo, { partDrgNo = it }, "Part / Drg No.", modifier = Modifier.weight(1f))
                    ErpTextField(revisionNo, { revisionNo = it }, "Revision No.", modifier = Modifier.weight(0.8f))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErpTextField(deliveryDate, { deliveryDate = it }, "Delivery Date", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(1.2f))
                    ErpTextField(revisionNo, { revisionNo = it }, "Rev. No.", modifier = Modifier.weight(0.8f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(materialGrade, { materialGrade = it }, "Material Grade", modifier = Modifier.weight(1.2f))
                ErpTextField(hsnCode, { hsnCode = it }, "HSN", modifier = Modifier.weight(0.8f))
            }
            if (mode == "SALES_ORDER") {
                ErpDropdownField(
                    label = "Valve Serial Mode",
                    selectedValue = serialMode,
                    options = listOf("AUTO", "CUSTOM", "NONE"),
                    onSelect = { serialMode = it },
                    modifier = Modifier.fillMaxWidth()
                )
                if (serialMode == "CUSTOM") {
                    ErpTextField(
                        value = customSerials,
                        onValueChange = { customSerials = it },
                        label = "Custom Valve Serials (comma/newline)",
                        placeholder = "e.g., CUST-001, CUST-002",
                        singleLine = false,
                        minLines = 2
                    )
                }
            }
        }
        ErpTextField(remark, { remark = it }, "Line Remark", singleLine = false, minLines = 2)
    }

    quickAddTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = allConfigs,
            allItems = items,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { createdName, _ ->
                itemName = createdName
                quickAddTarget = null
            },
            onDismiss = { quickAddTarget = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalesDocumentFormDialog(
    docType: String, // ENQUIRY | QUOTATION | SALES_ORDER
    initial: SalesDocRecord?,
    prefillSource: SalesDocRecord?,
    allSalesDocs: List<SalesDocRecord>,
    customers: List<PartyRecord>,
    items: List<ItemRecord>,
    allConfigs: List<ConfigMasterRecord>,
    allParties: List<PartyRecord>,
    allPurchaseDocs: List<PurchaseDocRecord> = emptyList(),
    downtimeRecords: List<MachineDowntimeRecord> = emptyList(),
    allFinanceVouchers: List<FinanceVoucherRecord> = emptyList(),
    allDispatches: List<DispatchRecord> = emptyList(),
    isAdmin: Boolean = false,
    strictMakerCheckerEnabled: Boolean = false,
    operatorMode: String = "APPROVER",
    actorName: String = "Sales",
    fyShort: String,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onGenerateShortageIndents: ((String, String, List<ComponentAvailabilityRow>, SalesOrderEngineeringMeta) -> Unit)? = null,
    onCreatePrcsFromOrder: ((String, String, List<SalesLineItem>, SalesOrderEngineeringMeta, String) -> Unit)? = null,
    onSave: (SalesDocRecord, String?) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    var docFormError by remember { mutableStateOf<String?>(null) }
    val prefix = when (docType) {
        "QUOTATION" -> "SQ"
        "SALES_ORDER" -> "SO"
        else -> "SE"
    }
    val seedDoc = initial ?: prefillSource
    var docNo by remember {
        mutableStateOf(
            initial?.docNo?.ifBlank { GvplSalesCatalog.nextSalesDocNo(prefix, fyShort, allSalesDocs) }
                ?: GvplSalesCatalog.nextSalesDocNo(prefix, fyShort, allSalesDocs)
        )
    }
    var docDate by remember { mutableStateOf(initial?.docDate?.ifBlank { GvplSalesCatalog.todayIso() } ?: GvplSalesCatalog.todayIso()) }
    var revNo by remember { mutableStateOf(initial?.revNo?.ifBlank { "00" } ?: "00") }
    var customerName by remember { mutableStateOf(seedDoc?.customerName ?: "") }
    var customerGstin by remember { mutableStateOf(seedDoc?.customerGstin ?: "") }
    var currency by remember { mutableStateOf(seedDoc?.currency?.ifBlank { "INR" } ?: "INR") }
    var gstType by remember { mutableStateOf(seedDoc?.gstType?.ifBlank { "LOCAL" } ?: "LOCAL") }
    var refNo by remember {
        mutableStateOf(
            initial?.refNo ?: if (prefillSource != null && docType == "QUOTATION") prefillSource.docNo else ""
        )
    }
    var refDate by remember { mutableStateOf(initial?.refDate?.ifBlank { GvplSalesCatalog.todayIso() } ?: GvplSalesCatalog.todayIso()) }
    var deliveryDate by remember { mutableStateOf(seedDoc?.deliveryDate ?: "") }
    var sourceDocId by remember { mutableStateOf(initial?.sourceDocId ?: prefillSource?.id ?: "") }
    var sourceDocNo by remember { mutableStateOf(initial?.sourceDocNo ?: prefillSource?.docNo ?: "") }
    var feasibleStatus by remember { mutableStateOf(initial?.feasibleStatus?.ifBlank { "PENDING" } ?: "PENDING") }
    var lines by remember { mutableStateOf(GvplSalesCatalog.parseSalesLines(seedDoc?.itemsJson)) }
    var freightText by remember { mutableStateOf((seedDoc?.freightAmount ?: 0.0).let { if (it == 0.0) "0" else it.toString() }) }
    var packingText by remember { mutableStateOf((seedDoc?.packingAmount ?: 0.0).let { if (it == 0.0) "0" else it.toString() }) }
    val initialOrderMeta = remember(seedDoc?.termsAndConditions) {
        SalesFeasibilityEngine.parseOrderMeta(seedDoc?.termsAndConditions)
    }
    var orderMode by remember { mutableStateOf(initialOrderMeta.orderMode) }
    var specialReqs by remember { mutableStateOf(initialOrderMeta.specialRequirements) }
    var customSpecNote by remember { mutableStateOf(initialOrderMeta.customSpecNote) }
    var clientSuppliedItems by remember { mutableStateOf(initialOrderMeta.clientSuppliedItems) }
    var autoActionNotice by remember { mutableStateOf<String?>(null) }

    val initialGovMeta = remember(seedDoc?.termsAndConditions, seedDoc?.status, seedDoc?.docNo) {
        EnterpriseUpgradeEngine.parseSalesGovernanceMeta(seedDoc ?: SalesDocRecord())
    }
    var docStatus by remember { mutableStateOf(initial?.status?.ifBlank { "PENDING" } ?: "PENDING") }
    var govSubVoucherType by remember { mutableStateOf(initialGovMeta.subVoucherType) }
    var govIncoterms by remember { mutableStateOf(initialGovMeta.incoterms) }
    var govPaymentTerms by remember { mutableStateOf(initialGovMeta.paymentTerms) }
    var govShipVia by remember { mutableStateOf(initialGovMeta.shipVia) }
    var govCpcCode by remember { mutableStateOf(initialGovMeta.cpcCode) }
    var govIsIbrOrder by remember { mutableStateOf(initialGovMeta.isIbrOrder) }
    var govFirmed by remember { mutableStateOf(initialGovMeta.firmed) }
    var govHeld by remember { mutableStateOf(initialGovMeta.held) }
    var govHeldReason by remember { mutableStateOf(initialGovMeta.heldReason) }
    var govProgressPayments by remember { mutableStateOf(initialGovMeta.progressPaymentsSummary) }
    var govDeallocatedAt by remember { mutableStateOf(initialGovMeta.deallocatedAt) }
    var govCloseShortQty by remember { mutableStateOf(initialGovMeta.closeShortQty) }
    var showPayRow by remember { mutableStateOf(false) }
    var payMilestone by remember { mutableStateOf("Advance 30%") }
    var payAmountText by remember { mutableStateOf("") }
    var showRevHistory by remember { mutableStateOf(false) }
    var govActionNotice by remember { mutableStateOf<String?>(null) }

    var terms by remember {
        mutableStateOf(
            SalesFeasibilityEngine.stripOrderMeta(
                EnterpriseUpgradeEngine.stripSalesGovernanceMeta(
                    initial?.termsAndConditions?.ifBlank {
                        if (docType == "ENQUIRY") "" else GvplSalesCatalog.DEFAULT_QUOTATION_TERMS
                    } ?: if (docType == "ENQUIRY") "" else (prefillSource?.termsAndConditions?.ifBlank { GvplSalesCatalog.DEFAULT_QUOTATION_TERMS } ?: GvplSalesCatalog.DEFAULT_QUOTATION_TERMS)
                )
            )
        )
    }
    var remark by remember { mutableStateOf(ValveLifecycleEngine.stripSalesQapMeta(initial?.remark ?: "")) }
    var qapMeta by remember { mutableStateOf(ValveLifecycleEngine.parseSalesQapMeta(initial?.remark)) }
    var pendingQapGate by remember { mutableStateOf<ComplianceGateResult?>(null) }
    val conflictBaseline = remember(initial?.id) {
        initial?.takeIf { it.id.isNotBlank() }?.let {
            ConflictDiffEngine.createBaseline(
                entityType = docType,
                entityId = it.id,
                label = it.docNo.ifBlank { it.id },
                recordFields = ConflictDiffEngine.salesDocToConflictFields(it)
            )
        }
    }
    var conflictAnalysis by remember { mutableStateOf<ConflictAnalysisResult?>(null) }
    var pendingConflictRecord by remember { mutableStateOf<Pair<SalesDocRecord, String?>?>(null) }

    var editingLineIndex by remember { mutableStateOf<Int?>(null) }
    var showLineEditor by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showQuoteImportPicker by remember { mutableStateOf(false) }
    var quickAddTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var creditOverrideApproved by remember { mutableStateOf(false) }

    val currentOrderMeta = remember(orderMode, specialReqs, customSpecNote, clientSuppliedItems) {
        SalesOrderEngineeringMeta(
            orderMode = orderMode,
            specialRequirements = specialReqs,
            customSpecNote = customSpecNote,
            clientSuppliedItems = clientSuppliedItems
        )
    }

    val feasibility = remember(
        lines, items, allSalesDocs, allPurchaseDocs, downtimeRecords, initial?.id, currentOrderMeta, allDispatches
    ) {
        SalesFeasibilityEngine.evaluate(
            lines = lines,
            allItems = items,
            allSalesDocs = allSalesDocs,
            allPurchaseDocs = allPurchaseDocs,
            downtimeRecords = downtimeRecords,
            currentOrderId = initial?.id ?: "",
            meta = currentOrderMeta,
            allDispatches = allDispatches
        )
    }

    val customerOptions = remember(customers) {
        customers.map {
            SearchableOption(
                value = it.companyName,
                label = it.companyName,
                sublabel = listOfNotNull(it.city.takeIf { c -> c.isNotBlank() }, it.gstin.takeIf { g -> g.isNotBlank() }).joinToString(" | "),
                badge = it.currency.ifBlank { "INR" }
            )
        }
    }

    val approvedQuotes = remember(allSalesDocs) {
        allSalesDocs.filter { it.docType == "QUOTATION" && it.status in listOf("APPROVED", "PENDING") }
    }

    val taxSummary = remember(lines, freightText, packingText, gstType) {
        GvplSalesCatalog.calculateTaxSummary(
            lines = lines,
            freightAmount = freightText.toDoubleOrNull() ?: 0.0,
            packingAmount = packingText.toDoubleOrNull() ?: 0.0,
            gstType = gstType
        )
    }

    val creditStatus = remember(customerName, allParties, allFinanceVouchers, taxSummary.netAmount, docType) {
        if (docType != "SALES_ORDER" || customerName.isBlank()) null
        else Phase4Engines.evaluatePartyCreditStatus(
            partyName = customerName,
            parties = allParties,
            vouchers = allFinanceVouchers,
            newOrderAmount = taxSummary.netAmount
        )
    }

    val title = when (docType) {
        "QUOTATION" -> if (initial == null) "Add Sales Quotation" else "Edit Sales Quotation (${initial.docNo})"
        "SALES_ORDER" -> if (initial == null) "Add Sales Order" else "Edit Sales Order (${initial.docNo})"
        else -> if (initial == null) "Add Sales Enquiry" else "Edit Sales Enquiry (${initial.docNo})"
    }

    ErpFormDialog(
        title = title,
        confirmLabel = "Save ${docType.replace('_', ' ')}",
        onDismiss = onDismiss,
        confirmEnabled = customerName.isNotBlank() && lines.isNotEmpty(),
        onConfirm = {
            val firstDel = deliveryDate.ifBlank { lines.firstOrNull { it.deliveryDate.isNotBlank() }?.deliveryDate ?: "" }
            val metaWithLead = currentOrderMeta.copy(
                estMinDays = feasibility.minTotalDays,
                estMaxDays = feasibility.maxTotalDays,
                estMinDate = feasibility.minDeliveryDate,
                estMaxDate = feasibility.maxDeliveryDate
            )
            val breached = creditStatus?.isBreached == true
            val creditTag = when {
                !breached -> ""
                isAdmin && creditOverrideApproved -> "[ADMIN CREDIT OVERRIDE]"
                isAdmin -> "[ADMIN CREDIT WARNING ACKNOWLEDGED]"
                else -> "[CREDIT HOLD — PENDING ADMIN APPROVAL]"
            }
            val plainFinalRemark = listOf(ValveLifecycleEngine.stripSalesQapMeta(remark.trim()), creditTag).filter { it.isNotBlank() }.joinToString(" | ")
            val finalRemark = ValveLifecycleEngine.mergeSalesQapMeta(plainFinalRemark, qapMeta)
            val approval = EnterpriseUpgradeEngine.resolveTransactionApproval(
                strictMakerCheckerEnabled = strictMakerCheckerEnabled,
                operatorMode = operatorMode,
                actorName = actorName,
                nowStamp = GvplSalesCatalog.todayIso()
            )
            val finalStatus = when {
                docStatus == "SHORT_CLOSED" -> "SHORT_CLOSED"
                breached && !(isAdmin && creditOverrideApproved) -> "PENDING"
                docType == "SALES_ORDER" && initial == null && approval.approvalState == ApprovalStateValues.PENDING_APPROVAL -> "PENDING"
                docType == "SALES_ORDER" && initial == null && approval.approvalState == ApprovalStateValues.APPROVED && !strictMakerCheckerEnabled -> "APPROVED"
                else -> docStatus.ifBlank { "PENDING" }
            }
            val nextGovMeta = SalesGovernanceMeta(
                subVoucherType = if (govIsIbrOrder) "IBR_ORDER" else govSubVoucherType,
                incoterms = govIncoterms.trim().ifBlank { "EXW" },
                paymentTerms = govPaymentTerms.trim().ifBlank { "30 Days Net" },
                shipVia = govShipVia.trim().ifBlank { "Road Transport" },
                cpcCode = govCpcCode.trim(),
                isIbrOrder = govIsIbrOrder || govSubVoucherType == "IBR_ORDER",
                closeShortQty = govCloseShortQty,
                approvalState = when {
                    finalStatus == "SHORT_CLOSED" -> ApprovalStateValues.COMPLETED
                    initial != null && initial.status == "APPROVED" -> initialGovMeta.approvalState
                    finalStatus == "APPROVED" -> ApprovalStateValues.APPROVED
                    else -> ApprovalStateValues.PENDING_APPROVAL
                },
                approvedBy = if (finalStatus == "APPROVED") initial?.approvedBy?.ifBlank { approval.approvedBy } ?: approval.approvedBy else initial?.approvedBy.orEmpty(),
                approvedAt = if (finalStatus == "APPROVED") initial?.approvedDate?.ifBlank { approval.approvedAt } ?: approval.approvedAt else initial?.approvedDate.orEmpty(),
                rejectedReason = initialGovMeta.rejectedReason,
                salesOrderRef = docNo.trim(),
                firmed = govFirmed,
                held = govHeld,
                heldReason = govHeldReason.trim(),
                progressPaymentsSummary = govProgressPayments.trim(),
                deallocatedAt = govDeallocatedAt.trim()
            )
            val termsWithOrderMeta = SalesFeasibilityEngine.serializeTermsWithMeta(terms, metaWithLead)
            val finalTerms = if (docType == "SALES_ORDER") {
                EnterpriseUpgradeEngine.mergeSalesGovernanceMeta(termsWithOrderMeta, nextGovMeta)
            } else {
                termsWithOrderMeta
            }
            val record = (initial ?: SalesDocRecord()).copy(
                docType = docType,
                docNo = docNo.trim(),
                docDate = docDate.trim(),
                revNo = revNo.trim().ifBlank { "00" },
                customerName = customerName.trim(),
                customerGstin = customerGstin.trim(),
                currency = currency.trim().ifBlank { "INR" },
                gstType = gstType,
                refNo = refNo.trim(),
                refDate = refDate.trim(),
                deliveryDate = firstDel.ifBlank { feasibility.maxDeliveryDate },
                sourceDocId = sourceDocId,
                sourceDocNo = sourceDocNo,
                feasibleStatus = feasibleStatus,
                status = finalStatus,
                itemsJson = GvplSalesCatalog.serializeSalesLines(lines),
                subTotal = taxSummary.subTotal,
                freightAmount = taxSummary.freightAmount,
                packingAmount = taxSummary.packingAmount,
                cgstAmount = taxSummary.cgstAmount,
                sgstAmount = taxSummary.sgstAmount,
                igstAmount = taxSummary.igstAmount,
                roundOffAmount = taxSummary.roundOffAmount,
                netAmount = taxSummary.netAmount,
                termsAndConditions = finalTerms,
                approvedBy = nextGovMeta.approvedBy,
                approvedDate = nextGovMeta.approvedAt,
                remark = finalRemark
            )
            val valRes = SalesValidation.validateSalesDocSave(
                doc = record,
                lines = lines,
                existingDocs = allSalesDocs,
                previousDoc = initial
            )
            if (!valRes.valid) {
                docFormError = valRes.errors.joinToString("\n")
                return@ErpFormDialog
            }
            docFormError = null
            val markCompletedId = if (initial == null && sourceDocId.isNotBlank()) sourceDocId else null
            if (initial?.id?.isNotBlank() == true && conflictBaseline != null) {
                val liveServer = allSalesDocs.firstOrNull { it.id == initial.id }
                if (liveServer != null) {
                    val analysis = ConflictDiffEngine.analyze(
                        baseline = conflictBaseline,
                        localFields = ConflictDiffEngine.salesDocToConflictFields(record),
                        serverFields = ConflictDiffEngine.salesDocToConflictFields(liveServer),
                        specs = ConflictDiffEngine.SALES_ORDER_FIELDS
                    )
                    if (analysis.hasConflict) {
                        pendingConflictRecord = record to markCompletedId
                        conflictAnalysis = analysis
                        return@ErpFormDialog
                    }
                }
            }
            onSave(record, markCompletedId)
            onDismiss()
        }
    ) {
        docFormError?.let { err ->
            Surface(
                color = t.dangerInk.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, t.dangerInk.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth().testTag("sales_doc_form_error")
            ) {
                Text(
                    err,
                    color = t.dangerInk,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        if (docType == "SALES_ORDER" && approvedQuotes.isNotEmpty() && initial == null) {
            OutlinedButton(
                onClick = { showQuoteImportPicker = true },
                modifier = Modifier.fillMaxWidth().testTag("so_import_quotation_btn")
            ) {
                Icon(GvplIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (sourceDocNo.isBlank()) "+ Import from Sales Quotation" else "Imported from $sourceDocNo (Change)")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(docNo, { docNo = it }, "$prefix No. *", modifier = Modifier.weight(1f))
            ErpTextField(docDate, { docDate = it }, "$prefix Date *", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(1f))
        }

        ErpSearchableDropdownField(
            label = "Customer Name *",
            selectedValue = customerName,
            options = customerOptions,
            onSelect = { chosen ->
                customerName = chosen
                customers.firstOrNull { it.companyName.equals(chosen, true) }?.let { p ->
                    customerGstin = p.gstin
                    currency = p.currency.ifBlank { "INR" }
                    if (gstType != "WITHOUT_GST") {
                        val isGujarat = p.state.equals("Gujarat", true) || p.gstin.startsWith("24")
                        val hasStateInfo = p.state.isNotBlank() || p.gstin.length >= 2
                        gstType = if (hasStateInfo && !isGujarat) "INTERSTATE" else "LOCAL"
                    }
                }
            },
            placeholder = "Search Customer...",
            allowCustom = true,
            addNewLabel = "+ Add New Customer",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.Customer("CUSTOMER", q) },
            testTag = "sales_customer_picker"
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(currency, { currency = it }, "Currency", modifier = Modifier.weight(0.75f))
            if (docType != "ENQUIRY") {
                ErpTextField(customerGstin, { customerGstin = it }, "GST No.", modifier = Modifier.weight(1.25f))
            } else {
                ErpDropdownField("Feasible Status", feasibleStatus, GvplSalesCatalog.FEASIBILITY_OPTIONS, { feasibleStatus = it }, modifier = Modifier.weight(1.25f))
            }
        }

        if (creditStatus != null && (creditStatus.isBreached || creditStatus.currentOutstanding > 0.0)) {
            CreditLimitWarningBanner(
                status = creditStatus,
                isAdmin = isAdmin,
                overrideApproved = creditOverrideApproved,
                onToggleOverride = { creditOverrideApproved = it },
                testTag = "so_credit_override_switch"
            )
        }

        if (docType == "SALES_ORDER") {
            ErpDropdownField(
                label = "GST Type",
                selectedValue = GvplSalesCatalog.GST_TYPES.firstOrNull { it.first == gstType }?.second ?: "Local (CGST + SGST)",
                options = GvplSalesCatalog.GST_TYPES.map { it.second },
                onSelect = { sel -> gstType = GvplSalesCatalog.GST_TYPES.firstOrNull { it.second == sel }?.first ?: "LOCAL" }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(refNo, { refNo = it }, "Cust. PO No.", modifier = Modifier.weight(1.1f))
                ErpTextField(refDate, { refDate = it }, "Cust. PO Date", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(0.9f))
            }
            ErpTextField(deliveryDate, { deliveryDate = it }, "Target Delivery Date", placeholder = "yyyy-MM-dd")
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "SO Governance, Incoterms & IBR Boiler Mandate",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpDropdownField(
                            label = "Sub Voucher Type",
                            selectedValue = govSubVoucherType,
                            options = listOf("DOMESTIC", "EXPORT", "IBR_ORDER"),
                            onSelect = {
                                govSubVoucherType = it
                                if (it == "IBR_ORDER") govIsIbrOrder = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                        ErpDropdownField(
                            label = "Incoterms",
                            selectedValue = govIncoterms,
                            options = listOf("EXW", "FOB", "CIF", "DDP", "DAP", "FCA"),
                            onSelect = { govIncoterms = it },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpTextField(govPaymentTerms, { govPaymentTerms = it }, "Payment Terms", modifier = Modifier.weight(1f))
                        ErpTextField(govShipVia, { govShipVia = it }, "Ship Via", modifier = Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ErpTextField(govCpcCode, { govCpcCode = it }, "CPC / Boiler Code", modifier = Modifier.weight(1f))
                        Spacer(Modifier.size(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text("IBR Order", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                            Switch(
                                checked = govIsIbrOrder,
                                onCheckedChange = {
                                    govIsIbrOrder = it
                                    if (it) govSubVoucherType = "IBR_ORDER"
                                },
                                modifier = Modifier.testTag("so_gov_ibr_switch")
                            )
                        }
                    }

                    HorizontalDivider(color = t.border)
                    Text(
                        "SO Lifecycle Governance Actions",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = t.textPrimary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (govFirmed) StatusBadge("FIRMED", BadgeTone.SUCCESS)
                        if (govHeld) StatusBadge("HELD", BadgeTone.DANGER)
                        if (govDeallocatedAt.isNotBlank()) StatusBadge("DE-ALLOCATED", BadgeTone.WARNING)
                        if (docStatus == "SHORT_CLOSED") StatusBadge("SHORT CLOSED", BadgeTone.NEUTRAL)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                govFirmed = !govFirmed
                                govActionNotice = if (govFirmed) "Order marked FIRMED." else "Firm lock cleared."
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("so_gov_firm_btn")
                        ) {
                            Text(if (govFirmed) "Firmed" else "Firm Order")
                        }
                        OutlinedButton(
                            onClick = {
                                govHeld = !govHeld
                                govActionNotice = if (govHeld) "Order placed ON HOLD." else "Hold released."
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("so_gov_hold_btn")
                        ) {
                            Text(if (govHeld) "Release Hold" else "Set Held")
                        }
                        OutlinedButton(
                            onClick = { showPayRow = !showPayRow },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("so_gov_payment_btn")
                        ) {
                            Text("+ Payment")
                        }
                        OutlinedButton(
                            onClick = {
                                val ordered = lines.sumOf { it.qty }
                                val dispMap = ErpValidation.computeAlreadyDispatchedForSo(docNo.trim(), allDispatches)
                                val disp = lines.sumOf { dispMap[SalesValidation.normKey(it.itemName)] ?: 0.0 }
                                val rem = (ordered - disp).coerceAtLeast(0.0)
                                docStatus = "SHORT_CLOSED"
                                govCloseShortQty = rem
                                govActionNotice = "Remainder (${ErpFormatters.qty(rem)} qty) marked Short-Closed."
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("so_gov_short_close_btn")
                        ) {
                            Text("Cancel Remainder")
                        }
                        OutlinedButton(
                            onClick = {
                                govDeallocatedAt = GvplSalesCatalog.todayIso()
                                govActionNotice = "Reserved stock marked de-allocated ($govDeallocatedAt)."
                            },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("so_gov_dealloc_btn")
                        ) {
                            Text("De-allocate Stock")
                        }
                        OutlinedButton(
                            onClick = { showRevHistory = !showRevHistory },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("so_gov_rev_history_btn")
                        ) {
                            Text("Revision History")
                        }
                    }
                    if (govHeld) {
                        ErpTextField(
                            value = govHeldReason,
                            onValueChange = { govHeldReason = it },
                            label = "Hold Reason *",
                            placeholder = "e.g. Pending GAD approval / Advance LC"
                        )
                    }
                    if (showPayRow) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                            ErpTextField(payMilestone, { payMilestone = it }, "Milestone", modifier = Modifier.weight(1f))
                            ErpTextField(payAmountText, { payAmountText = it }, "Amt ($currency)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(0.9f))
                            Button(
                                onClick = {
                                    val amt = payAmountText.toDoubleOrNull() ?: 0.0
                                    if (amt > 0.0) {
                                        val entry = "${payMilestone.trim().ifBlank { "Payment" }}: $currency ${amt.toInt()} (${GvplSalesCatalog.todayIso()})"
                                        govProgressPayments = listOf(govProgressPayments, entry).filter { it.isNotBlank() }.joinToString(" | ").take(260)
                                        payAmountText = ""
                                        showPayRow = false
                                        govActionNotice = "Recorded payment: $entry"
                                    }
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Add") }
                        }
                    }
                    if (govProgressPayments.isNotBlank()) {
                        Text("Payments: $govProgressPayments", style = MaterialTheme.typography.labelSmall, color = t.textSecondary)
                    }
                    if (showRevHistory) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = t.cardSurface,
                            border = BorderStroke(1.dp, t.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Revision & Approval Audit", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                Text("Rev: $revNo | Status: $docStatus | Approval: ${initialGovMeta.approvalState}", style = MaterialTheme.typography.labelSmall)
                                Text("Approved By: ${initial?.approvedBy.orEmpty().ifBlank { "Pending" }} ${initial?.approvedDate.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                if (govCloseShortQty > 0.0) {
                                    Text("Short-Closed Remainder Qty: ${ErpFormatters.qty(govCloseShortQty)}", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                    govActionNotice?.let { note ->
                        Text(note, style = MaterialTheme.typography.labelSmall, color = t.successInk, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (docType == "QUOTATION") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(refNo, { refNo = it }, "Your Reference", modifier = Modifier.weight(1.1f))
                ErpTextField(refDate, { refDate = it }, "Ref. Date", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(0.9f))
            }
            ErpDropdownField(
                label = "GST Type",
                selectedValue = GvplSalesCatalog.GST_TYPES.firstOrNull { it.first == gstType }?.second ?: "Local (CGST + SGST)",
                options = GvplSalesCatalog.GST_TYPES.map { it.second },
                onSelect = { sel -> gstType = GvplSalesCatalog.GST_TYPES.firstOrNull { it.second == sel }?.first ?: "LOCAL" }
            )
        } else {
            ErpTextField(refNo, { refNo = it }, "Reference By", placeholder = "Email / IndiaMART / Direct")
        }

        HorizontalDivider(color = t.border)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Item Details (${lines.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = t.textPrimary
            )
            Button(
                onClick = { editingLineIndex = null; showLineEditor = true },
                colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                modifier = Modifier.testTag("sales_add_line_btn")
            ) {
                Icon(GvplIcons.PlusAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Add Item")
            }
        }

        if (lines.isEmpty()) {
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "No items added yet. Tap + Add Item to select Finish Goods.",
                    style = MaterialTheme.typography.bodySmall,
                    color = t.textMeta,
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            lines.forEachIndexed { idx, line ->
                Surface(
                    color = t.headerSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, t.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${idx + 1}. ${line.itemName}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = t.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = if (docType == "ENQUIRY") {
                                "MOQ: ${line.moqQty.toInt()} | Annual: ${line.annualVol.toInt()} | Drg: ${line.drawingReceipt} | Grade: ${line.materialGrade.ifBlank { "-" }}"
                            } else {
                                "Qty: ${line.qty} ${line.uom} × ${line.price} | GST ${line.gstPercent}% | Amt: ${String.format(Locale.US, "%.2f", line.taxableAmount)}"
                            }
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                        }
                        IconButton(onClick = { editingLineIndex = idx; showLineEditor = true }) {
                            Icon(GvplIcons.EditPen, contentDescription = "Edit line", tint = t.warningInk, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { lines = lines.filterIndexed { i, _ -> i != idx } }) {
                            Icon(GvplIcons.TrashDelete, contentDescription = "Remove line", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Special Order Modes, Special Requirements & Live BOM Store Stock / Lead-Time Feasibility
        if (docType == "SALES_ORDER" || docType == "QUOTATION") {
            HorizontalDivider(color = t.border)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = t.headerSurface,
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Order Execution Mode & Special Customer Requirements",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = t.accentPrimary
                    )
                    ErpDropdownField(
                        label = "Order Supply Mode",
                        selectedValue = SalesFeasibilityEngine.ORDER_MODES.firstOrNull { it.first == orderMode }?.second
                            ?: "Standard Make-to-Order",
                        options = SalesFeasibilityEngine.ORDER_MODES.map { it.second },
                        onSelect = { label ->
                            orderMode = SalesFeasibilityEngine.ORDER_MODES.firstOrNull { it.second == label }?.first ?: "STANDARD"
                        }
                    )
                    if (orderMode == "FORGING_SUPPLY_CLIENT") {
                        ErpTextField(
                            value = clientSuppliedItems,
                            onValueChange = { clientSuppliedItems = it },
                            label = "Client-Supplied Forging / Casting Items",
                            placeholder = "e.g. Forged Body, Bonnet, Casting (excluded from GVPL purchase shortage)"
                        )
                    }
                    Text(
                        "Special PO Requirements (carried to Purchase, PRC & QC):",
                        style = MaterialTheme.typography.labelSmall,
                        color = t.textSecondary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        SalesFeasibilityEngine.SPECIAL_REQUIREMENTS_OPTIONS.forEach { req ->
                            val checked = req in specialReqs
                            Surface(
                                onClick = {
                                    specialReqs = if (checked) specialReqs - req else specialReqs + req
                                },
                                shape = RoundedCornerShape(6.dp),
                                color = if (checked) t.accentContainer else t.cardSurface,
                                border = BorderStroke(1.dp, if (checked) t.accentPrimary else t.border)
                            ) {
                                Text(
                                    text = (if (checked) "[x] " else "[ ] ") + req,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (checked) t.accentPrimary else t.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    ErpTextField(
                        value = customSpecNote,
                        onValueChange = { customSpecNote = it },
                        label = "Custom Inspection / Paint / Tagging Note",
                        placeholder = "e.g. RAL 5015 Blue, IBR Form III-C, BV Witness"
                    )
                }
            }

            if (lines.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = t.cardSurface,
                    border = BorderStroke(1.dp, if (feasibility.shortageCount > 0) t.warningInk else t.successInk),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Live Store Stock & Min/Max Lead Time",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = t.textPrimary
                            )
                            StatusBadge(
                                label = "${feasibility.minTotalDays}-${feasibility.maxTotalDays} Days",
                                tone = if (feasibility.shortageCount > 0) BadgeTone.WARNING else BadgeTone.SUCCESS
                            )
                        }
                        Text(
                            "Est. Delivery Window: ${feasibility.minDeliveryDate} (Best) to ${feasibility.maxDeliveryDate} (Safe)",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.accentPrimary
                        )
                        if (feasibility.maxDeliveryDate.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    deliveryDate = feasibility.maxDeliveryDate
                                    autoActionNotice = "Suggested delivery date (${feasibility.maxDeliveryDate}) applied."
                                },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("sales_apply_suggested_date_btn")
                            ) {
                                Text("Apply Suggested Date (${feasibility.maxDeliveryDate})")
                            }
                        }
                        if (feasibility.activeBreakdowns.isNotEmpty()) {
                            Text(
                                "Maintenance Buffer Active: ${feasibility.activeBreakdowns.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.dangerInk
                            )
                        }
                        feasibility.stages.forEach { st ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(st.stageName, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
                                    Text(st.note, style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                                }
                                Text("${st.minDays}-${st.maxDays}d", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                            }
                        }
                        HorizontalDivider(color = t.border)
                        Text(
                            "Exploded BOM Stock Check (${feasibility.readyCount}/${feasibility.totalComponents} Ready | ${feasibility.shortageCount} Short | ${feasibility.quarantineCount} In QC)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = t.textPrimary
                        )
                        feasibility.components.take(10).forEach { comp ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(comp.itemName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "Req ${ErpFormatters.qty(comp.requiredQty)} ${comp.uom} | Free ${ErpFormatters.qty(comp.freeStockQty)} | QC ${ErpFormatters.qty(comp.pendingQcQty)} | Short ${ErpFormatters.qty(comp.shortageQty)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = t.textMeta
                                    )
                                }
                                StatusBadge(
                                    label = comp.status.replace('_', ' '),
                                    tone = when (comp.status) {
                                        "AVAILABLE", "CLIENT_SUPPLIED" -> BadgeTone.SUCCESS
                                        "IN_QC" -> BadgeTone.INFO
                                        else -> BadgeTone.DANGER
                                    }
                                )
                            }
                        }
                        if (docType == "SALES_ORDER" && customerName.isNotBlank()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (feasibility.shortageRows.isNotEmpty() && onGenerateShortageIndents != null) {
                                    Button(
                                        onClick = {
                                            onGenerateShortageIndents(docNo.trim(), customerName.trim(), feasibility.shortageRows, currentOrderMeta)
                                            autoActionNotice = "Created ${feasibility.shortageRows.size} shortage Purchase Indent(s) for $docNo."
                                        },
                                        modifier = Modifier.weight(1f).testTag("so_auto_indent_btn")
                                    ) {
                                        Text("Generate ${feasibility.shortageRows.size} Indents", maxLines = 1)
                                    }
                                }
                                if (onCreatePrcsFromOrder != null) {
                                    OutlinedButton(
                                        onClick = {
                                            val previewDoc = (initial ?: SalesDocRecord()).copy(
                                                docType = docType,
                                                docNo = docNo.trim(),
                                                remark = ValveLifecycleEngine.mergeSalesQapMeta(remark, qapMeta)
                                            )
                                            val gate = ValveLifecycleEngine.evaluateQapGadGate(previewDoc)
                                            if (!gate.allowed) {
                                                pendingQapGate = gate
                                                return@OutlinedButton
                                            }
                                            onCreatePrcsFromOrder(
                                                docNo.trim(),
                                                customerName.trim(),
                                                lines,
                                                currentOrderMeta,
                                                deliveryDate.ifBlank { feasibility.maxDeliveryDate }
                                            )
                                            autoActionNotice = "Created ${lines.size} Production PRC(s) carrying Special PO Requirements."
                                        },
                                        modifier = Modifier.weight(1f).testTag("so_auto_prc_btn")
                                    ) {
                                        Text("Create PRC(s)", maxLines = 1)
                                    }
                                }
                            }
                        }
                        autoActionNotice?.let { msg ->
                            Text(msg, style = MaterialTheme.typography.labelSmall, color = t.successInk, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (docType != "ENQUIRY") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ErpTextField(freightText, { freightText = it }, "Freight", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                ErpTextField(packingText, { packingText = it }, "Packing & Fwd", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            }
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Sub Total", style = MaterialTheme.typography.labelMedium, color = t.textMeta)
                        Text(String.format(Locale.US, "%.2f", taxSummary.subTotal), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                    if (gstType == "LOCAL") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("CGST + SGST", style = MaterialTheme.typography.labelMedium, color = t.textMeta)
                            Text(String.format(Locale.US, "%.2f + %.2f", taxSummary.cgstAmount, taxSummary.sgstAmount), style = MaterialTheme.typography.labelMedium)
                        }
                    } else if (gstType == "INTERSTATE") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("IGST", style = MaterialTheme.typography.labelMedium, color = t.textMeta)
                            Text(String.format(Locale.US, "%.2f", taxSummary.igstAmount), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    HorizontalDivider(color = t.border)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Net Amount ($currency)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.textPrimary)
                        Text(String.format(Locale.US, "%.2f", taxSummary.netAmount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = t.accentPrimary)
                    }
                }
            }
            OutlinedButton(
                onClick = { showTermsDialog = true },
                modifier = Modifier.fillMaxWidth().testTag("sales_terms_btn")
            ) {
                Icon(GvplIcons.DescriptionDoc, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(6.dp))
                Text("Edit Terms & Conditions (${terms.lines().count { it.isNotBlank() }} clauses)")
            }
        }

        ErpTextField(remark, { remark = it }, "Remark / Note", singleLine = false, minLines = 2)
        if (docType == "SALES_ORDER" || docType == "QUOTATION") {
            SalesQapSectionPanel(
                meta = qapMeta,
                onChange = { qapMeta = it },
                configMasters = allConfigs,
                selectedValveName = lines.firstOrNull()?.itemName.orEmpty()
            )
        }
    }

    pendingQapGate?.let { gate ->
        ComplianceGateDialog(
            title = "QAP / GAD Approval Gate",
            gate = gate,
            isAdmin = isAdmin,
            onDismiss = { pendingQapGate = null },
            onConfirmOverride = { reason ->
                remark = listOf(ValveLifecycleEngine.stripSalesQapMeta(remark), "QAP ADMIN OVERRIDE: $reason")
                    .filter { it.isNotBlank() }
                    .joinToString(" | ")
                pendingQapGate = null
                onCreatePrcsFromOrder?.invoke(
                    docNo.trim(),
                    customerName.trim(),
                    lines,
                    currentOrderMeta.copy(customSpecNote = listOf(currentOrderMeta.customSpecNote, "QAP OVERRIDE: $reason").filter { it.isNotBlank() }.joinToString(" | ")),
                    deliveryDate.ifBlank { feasibility.maxDeliveryDate }
                )
                autoActionNotice = "Created ${lines.size} PRC(s) with audited Admin Override."
            }
        )
    }

    if (showLineEditor) {
        SalesLineItemEditorDialog(
            mode = docType,
            initial = editingLineIndex?.let { lines.getOrNull(it) },
            items = items,
            allConfigs = allConfigs,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onSave = { updatedLine ->
                lines = if (editingLineIndex != null) {
                    lines.mapIndexed { i, l -> if (i == editingLineIndex) updatedLine else l }
                } else {
                    lines + updatedLine
                }
            },
            onDismiss = { showLineEditor = false }
        )
    }

    if (showTermsDialog) {
        ErpFormDialog(
            title = "Terms & Conditions",
            confirmLabel = "Save Terms",
            onDismiss = { showTermsDialog = false },
            onConfirm = { showTermsDialog = false }
        ) {
            ErpTextField(
                value = terms,
                onValueChange = { terms = it },
                label = "Commercial Terms & Clauses",
                singleLine = false,
                minLines = 10
            )
            OutlinedButton(
                onClick = { terms = GvplSalesCatalog.DEFAULT_QUOTATION_TERMS },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Reset to Standard GVPL 14-Clause Terms")
            }
        }
    }

    if (showQuoteImportPicker) {
        ErpFormDialog(
            title = "Import from Sales Quotation",
            confirmLabel = "Close",
            onDismiss = { showQuoteImportPicker = false },
            onConfirm = { showQuoteImportPicker = false }
        ) {
            approvedQuotes.forEach { sq ->
                Surface(
                    onClick = {
                        customerName = sq.customerName
                        customerGstin = sq.customerGstin
                        currency = sq.currency.ifBlank { "INR" }
                        gstType = sq.gstType.ifBlank { "LOCAL" }
                        sourceDocId = sq.id
                        sourceDocNo = sq.docNo
                        lines = GvplSalesCatalog.parseSalesLines(sq.itemsJson)
                        freightText = sq.freightAmount.toString()
                        packingText = sq.packingAmount.toString()
                        if (sq.termsAndConditions.isNotBlank()) terms = sq.termsAndConditions
                        showQuoteImportPicker = false
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, t.border),
                    color = t.headerSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${sq.docNo} (Rev ${sq.revNo})", fontWeight = FontWeight.Bold, color = t.textPrimary)
                            StatusBadge(sq.status, if (sq.status == "APPROVED") BadgeTone.SUCCESS else BadgeTone.WARNING)
                        }
                        Text("${sq.customerName} | Net: ${sq.currency} ${String.format(Locale.US, "%.2f", sq.netAmount)}", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                    }
                }
            }
        }
    }

    quickAddTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = allConfigs,
            allItems = items,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { createdName, _ ->
                customerName = createdName
                quickAddTarget = null
            },
            onDismiss = { quickAddTarget = null }
        )
    }

    conflictAnalysis?.let { activeAnalysis ->
        val pendingPair = pendingConflictRecord
        val editId = initial?.id.orEmpty()
        ConflictDiffDialog(
            analysis = activeAnalysis,
            onApplyMerge = { resolvedItems ->
                val liveServer = allSalesDocs.firstOrNull { it.id == editId } ?: initial
                if (pendingPair != null && liveServer != null) {
                    val merged = ConflictDiffEngine.applySalesDocResolutions(
                        server = liveServer,
                        localCandidate = pendingPair.first,
                        resolvedItems = resolvedItems
                    )
                    onSave(merged, pendingPair.second)
                }
                conflictAnalysis = null
                pendingConflictRecord = null
                onDismiss()
            },
            onDismiss = {
                conflictAnalysis = null
                pendingConflictRecord = null
            }
        )
    }
}

@Composable
fun SalesPackingFormDialog(
    initial: DispatchRecord?,
    allDispatches: List<DispatchRecord>,
    items: List<ItemRecord>,
    prcs: List<PrcRecord>,
    salesOrders: List<SalesDocRecord>,
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    allConfigs: List<ConfigMasterRecord> = emptyList(),
    qcRecords: List<com.example.data.QcRecord> = emptyList(),
    allFinanceVouchers: List<FinanceVoucherRecord> = emptyList(),
    isAdmin: Boolean = false,
    fyShort: String,
    onSave: (DispatchRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val isEditing = !initial?.id.isNullOrBlank()
    var packingNo by remember {
        mutableStateOf(
            initial?.dispatchNo?.ifBlank { GvplSalesCatalog.nextDispatchDocNo("PP", fyShort, allDispatches) }
                ?: GvplSalesCatalog.nextDispatchDocNo("PP", fyShort, allDispatches)
        )
    }
    var packingDate by remember { mutableStateOf(initial?.dispatchDate?.ifBlank { GvplSalesCatalog.todayIso() } ?: GvplSalesCatalog.todayIso()) }
    var status by remember { mutableStateOf(initial?.status?.ifBlank { "PACKED" } ?: "PACKED") }
    var productName by remember { mutableStateOf(initial?.productName ?: "") }
    var soNo by remember { mutableStateOf(initial?.soNo ?: "") }
    var customerName by remember { mutableStateOf(initial?.customerName ?: "") }
    var packingMaterial by remember { mutableStateOf(initial?.packingMaterial?.ifBlank { "18*11*12 inch Box" } ?: "18*11*12 inch Box") }
    var packingStandard by remember { mutableStateOf(initial?.packingStandard?.ifBlank { "Standard Corrugated Box" } ?: "Standard Corrugated Box") }
    var qtyPerBoxText by remember { mutableStateOf((initial?.qtyPerBox ?: 20.0).let { if (it <= 0.0) "20" else if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() }) }
    var totalBoxText by remember { mutableStateOf((initial?.boxCount ?: 1).toString()) }
    var netWeightText by remember { mutableStateOf((initial?.netWeightKg ?: 0.0).let { if (it == 0.0) "" else String.format(Locale.US, "%.2f", it) }) }
    var grossWeightText by remember { mutableStateOf((initial?.grossWeightKg ?: 0.0).let { if (it == 0.0) "" else String.format(Locale.US, "%.2f", it) }) }
    var unitNetWeight by remember { mutableStateOf(0.0) }
    var tarePerBox by remember { mutableStateOf(1.2) }
    var batches by remember { mutableStateOf(GvplSalesCatalog.parsePackingBatches(initial?.batchDetailsJson)) }
    var exportCrating by remember(initial?.id) {
        mutableStateOf(EnterpriseUpgradeEngine.parseExportCratingMeta(initial?.boxDetailsText))
    }
    var cratingExpanded by remember { mutableStateOf(false) }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }
    var gateError by remember(initial?.id) { mutableStateOf<String?>(null) }

    val pkClosedLock = isEditing && SalesValidation.isClosedDispatchStatus("PACKING", initial?.status.orEmpty())
    val soRemToPack = remember(soNo, productName, salesOrders, allDispatches, initial?.id) {
        val so = salesOrders.firstOrNull { it.docType == "SALES_ORDER" && it.docNo.equals(soNo.trim(), true) } ?: return@remember null
        if (productName.isBlank()) return@remember null
        val line = GvplSalesCatalog.parseSalesLines(so.itemsJson).firstOrNull { it.itemName.equals(productName.trim(), true) } ?: return@remember null
        val packed = SalesValidation.computeAlreadyPackedForSo(so.docNo, allDispatches, initial?.id.orEmpty())[SalesValidation.normKey(productName)] ?: 0.0
        val disp = ErpValidation.computeAlreadyDispatchedForSo(so.docNo, allDispatches)[SalesValidation.normKey(productName)] ?: 0.0
        (line.qty - maxOf(packed, disp)).coerceAtLeast(0.0)
    }

    val resolvedWorkbench = remember(productName, items, bomDefinitions, allConfigs) {
        ItemWorkbenchCatalog.resolveWorkbench(productName, items, bomDefinitions, allConfigs)
    }

    val fgOptions = remember(items) {
        items.filter { it.itemType == "FINISH_GOODS" || it.stockQty > 0.0 }.map {
            SearchableOption(
                value = it.itemName,
                label = it.itemName,
                sublabel = "Stock: ${it.stockQty.toInt()} ${it.uom} | Packing: ${it.packingType.ifBlank { "Box" }}",
                badge = it.itemCode
            )
        }
    }
    val soOptions = remember(salesOrders) {
        salesOrders.filter { it.docType == "SALES_ORDER" }.map {
            SearchableOption(it.docNo, "${it.docNo} - ${it.customerName}", it.deliveryDate, it.status)
        }
    }

    val qtyPerBox = qtyPerBoxText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val totalBox = totalBoxText.toIntOrNull()?.coerceAtLeast(0) ?: 0
    val batchTotal = batches.sumOf { it.packingQty }
    val computedTotalQty = if (batchTotal > 0.0) batchTotal else qtyPerBox * totalBox

    fun recalcWeights(totalQ: Double, boxes: Int, uNet: Double, tare: Double) {
        if (uNet > 0.0 && totalQ > 0.0) {
            val net = uNet * totalQ
            val gross = net + (tare.coerceAtLeast(0.0) * boxes.coerceAtLeast(1))
            netWeightText = String.format(Locale.US, "%.2f", net)
            grossWeightText = String.format(Locale.US, "%.2f", gross)
        }
    }

    fun applyProductWorkbench(chosen: String) {
        val wb = ItemWorkbenchCatalog.resolveWorkbench(chosen, items, bomDefinitions, allConfigs)
        val item = items.firstOrNull { it.itemName.equals(chosen.trim(), true) }
        val soDoc = if (soNo.isNotBlank()) salesOrders.firstOrNull { it.docType == "SALES_ORDER" && it.docNo.equals(soNo.trim(), true) } else null
        val soLine = soDoc?.let { GvplSalesCatalog.parseSalesLines(it.itemsJson).firstOrNull { ln -> ln.itemName.equals(chosen.trim(), true) } }
        val uNet = when {
            (item?.weightKg ?: 0.0) > 0.0 -> item?.weightKg ?: 0.0
            (soLine?.fgWeightKg ?: 0.0) > 0.0 -> soLine?.fgWeightKg ?: 0.0
            else -> 0.0
        }
        val std = wb?.packingStandards?.firstOrNull()
        if (std != null) {
            if (std.packingType.isNotBlank()) packingStandard = std.packingType
            if (std.boxDimensions.isNotBlank()) {
                packingMaterial = "${std.packingType.ifBlank { "Box" }} (${std.boxDimensions})"
            }
            val nextQpb = if (std.qtyPerBox > 0.0) std.qtyPerBox else qtyPerBox
            if (std.qtyPerBox > 0.0) {
                qtyPerBoxText = if (std.qtyPerBox % 1.0 == 0.0) std.qtyPerBox.toInt().toString() else std.qtyPerBox.toString()
            }
            val tare = if (std.grossWeightKg > std.netWeightKg && std.netWeightKg > 0.0) {
                std.grossWeightKg - std.netWeightKg
            } else {
                1.2
            }
            unitNetWeight = uNet
            tarePerBox = tare
            val bCount = if (batchTotal > 0.0 && nextQpb > 0.0) kotlin.math.ceil(batchTotal / nextQpb).toInt() else totalBox.coerceAtLeast(1)
            if (batchTotal > 0.0 && nextQpb > 0.0) totalBoxText = bCount.toString()
            val tQty = if (batchTotal > 0.0) batchTotal else nextQpb * bCount
            if (uNet > 0.0 && tQty > 0.0) {
                recalcWeights(tQty, bCount, uNet, tare)
            } else if (uNet <= 0.0) {
                netWeightText = ""
                grossWeightText = ""
            }
        } else {
            if (item != null && item.packingType.isNotBlank()) packingStandard = item.packingType
            unitNetWeight = uNet
            tarePerBox = 1.2
            if (uNet > 0.0 && computedTotalQty > 0.0) {
                recalcWeights(computedTotalQty, totalBox.coerceAtLeast(1), uNet, 1.2)
            } else {
                netWeightText = ""
                grossWeightText = ""
            }
        }
    }

    val livePackingGateError = remember(productName, computedTotalQty, batches, items, prcs, qcRecords, allDispatches, initial?.id) {
        if (productName.isBlank()) null
        else ErpValidation.evaluatePackingGate(
            productName = productName,
            packingQty = computedTotalQty,
            batches = batches,
            items = items,
            prcs = prcs,
            qcRecords = qcRecords,
            dispatches = allDispatches,
            excludeDispatchId = initial?.id.orEmpty()
        )
    }
    val packingQcSummary = remember(productName, qcRecords, items) {
        ErpValidation.computeFinalQcPassSummary(productName, qcRecords, items)
    }

    ErpFormDialog(
        title = if (!isEditing) "Add Packing" else "Edit Packing (${initial?.dispatchNo})",
        confirmLabel = "Save Packing",
        onDismiss = onDismiss,
        confirmEnabled = productName.isNotBlank() && computedTotalQty > 0.0 && livePackingGateError == null,
        onConfirm = {
            val netWt = netWeightText.toDoubleOrNull() ?: 0.0
            val grossWt = grossWeightText.toDoubleOrNull() ?: if (netWt > 0.0) netWt * 1.05 else 0.0
            val baseBoxDetails = initial?.boxDetailsText?.takeIf { it.isNotBlank() }
                ?: "${totalBox.coerceAtLeast(1)} Box x $qtyPerBox = $computedTotalQty ($packingStandard)"
            val candidate = (initial ?: DispatchRecord()).copy(
                recordType = "PACKING",
                dispatchNo = packingNo.trim(),
                dispatchDate = packingDate.trim(),
                productName = productName.trim(),
                soNo = soNo.trim(),
                customerName = customerName.trim().ifBlank { "FG Store Stock" },
                packingMaterial = packingMaterial.trim(),
                packingStandard = packingStandard.trim(),
                qtyPerBox = qtyPerBox,
                boxCount = totalBox.coerceAtLeast(1),
                totalQty = computedTotalQty,
                netWeightKg = netWt,
                grossWeightKg = grossWt,
                boxDetailsText = EnterpriseUpgradeEngine.mergeExportCratingMeta(baseBoxDetails, exportCrating),
                batchDetailsJson = GvplSalesCatalog.serializePackingBatches(batches),
                status = status,
                remark = remark.trim()
            )
            val valRes = SalesValidation.validateDispatchSave(
                dsp = candidate,
                existingDispatches = allDispatches,
                allSalesDocs = salesOrders,
                items = items,
                prcs = prcs,
                qcRecords = qcRecords,
                previousDispatch = initial,
                financeVouchers = allFinanceVouchers
            )
            if (!valRes.valid) {
                gateError = valRes.errors.joinToString("\n")
                return@ErpFormDialog
            }
            gateError = null
            onSave(candidate)
            onDismiss()
        }
    ) {
        if (pkClosedLock) {
            Surface(
                color = t.warningBg,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isAdmin) {
                        "Admin Lock Override active on closed Packing entry (${initial?.status})."
                    } else {
                        "Packing entry is ${initial?.status} and locked. Only Admin can modify closed records."
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = t.warningInk,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(packingNo, { packingNo = it }, "Packing No. *", modifier = Modifier.weight(1f))
            ErpTextField(packingDate, { packingDate = it }, "Packing Date *", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(1f))
        }
        ErpDropdownField(
            label = "Status",
            selectedValue = status,
            options = listOf("PACKING", "PACKED", "COMPLETED", "CANCELLED"),
            onSelect = { status = it },
            modifier = Modifier.testTag("packing_status_dropdown")
        )
        if (soRemToPack != null) {
            Surface(
                color = t.accentContainer.copy(alpha = 0.4f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.accentBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Sales Order $soNo remaining balance to pack for $productName: ${ErpFormatters.qty(soRemToPack)} NOS",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = t.accentPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        ErpSearchableDropdownField(
            label = "Product (Finish Goods) *",
            selectedValue = productName,
            options = fgOptions,
            onSelect = { chosen ->
                productName = chosen
                applyProductWorkbench(chosen)
            },
            placeholder = "Search Finish Goods...",
            allowCustom = true,
            testTag = "packing_product_picker"
        )
        if (resolvedWorkbench?.packingStandards?.isNotEmpty() == true) {
            val std = resolvedWorkbench.packingStandards.first()
            Surface(
                color = t.accentContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, t.accentPrimary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Workbench Std: ${std.packingType} (${std.boxDimensions.ifBlank { "Std" }})", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = t.accentPrimary)
                        Text("Std Qty/Box: ${ErpFormatters.qty(std.qtyPerBox)} | Net ${ErpFormatters.qty(std.netWeightKg)} kg", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                    }
                    OutlinedButton(
                        onClick = { applyProductWorkbench(productName) },
                        modifier = Modifier.testTag("packing_apply_workbench_btn")
                    ) {
                        Text("Apply Std", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (productName.isNotBlank()) {
            val activeErr = gateError ?: livePackingGateError
            val blocked = !activeErr.isNullOrBlank()
            Surface(
                color = if (blocked) t.dangerBg else t.successBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, if (blocked) t.dangerBorder else t.successInk.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth().testTag("packing_gate_banner")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (blocked) {
                            "Packing Gate Blocked"
                        } else {
                            "Packing Gate Verified - Final QC PASS Qty: ${ErpFormatters.qty(packingQcSummary.second)}"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (blocked) t.dangerInk else t.successInk
                    )
                    if (blocked) {
                        Text(activeErr.orEmpty(), style = MaterialTheme.typography.labelSmall, color = t.dangerInk)
                    }
                }
            }
        }
        OutlinedButton(
            onClick = {
                val loaded = ErpValidation.computeUnpackedPrcBatches(
                    productName = productName,
                    items = items,
                    prcs = prcs,
                    dispatches = allDispatches,
                    excludeDispatchId = initial?.id.orEmpty()
                )
                if (loaded.isEmpty()) {
                    batches = emptyList()
                    gateError = "0 unpacked Finish Goods / completed PRC stock available for $productName. Complete production and Final QC first."
                } else {
                    var rem = computedTotalQty.coerceAtLeast(0.0)
                    batches = loaded.map { row ->
                        if (rem <= 0.0) row
                        else {
                            val take = minOf(row.currentStock, rem)
                            rem = ErpValidation.roundQty(rem - take)
                            row.copy(packingQty = take)
                        }
                    }
                    gateError = null
                }
            },
            enabled = productName.isNotBlank(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("packing_load_batches_btn")
        ) {
            Text("Load Batch Stock Detail")
        }
        if (batches.isNotEmpty()) {
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Stock Detail (${batches.size} batches)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    batches.forEachIndexed { idx, row ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(row.batchNo, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                Text("Stock: ${ErpFormatters.qty(row.currentStock)}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            }
                            ErpTextField(
                                value = if (row.packingQty == 0.0) "" else row.packingQty.toInt().toString(),
                                onValueChange = { v ->
                                    val q = v.toDoubleOrNull() ?: 0.0
                                    val nextBatches = batches.mapIndexed { i, b -> if (i == idx) b.copy(packingQty = q) else b }
                                    batches = nextBatches
                                    val sum = nextBatches.sumOf { it.packingQty }
                                    val nextBoxes = if (qtyPerBox > 0.0 && sum > 0.0) kotlin.math.ceil(sum / qtyPerBox).toInt() else totalBox
                                    if (qtyPerBox > 0.0 && sum > 0.0) {
                                        totalBoxText = nextBoxes.toString()
                                    }
                                    recalcWeights(if (sum > 0.0) sum else qtyPerBox * nextBoxes, nextBoxes, unitNetWeight, tarePerBox)
                                },
                                label = "Pack Qty",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(
                value = qtyPerBoxText,
                onValueChange = { v ->
                    qtyPerBoxText = v
                    val qpb = v.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val nextTotal = if (batchTotal > 0.0) batchTotal else qpb * totalBox
                    recalcWeights(nextTotal, totalBox, unitNetWeight, tarePerBox)
                },
                label = "Qty Per Box *",
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.weight(1f)
            )
            ErpTextField(
                value = totalBoxText,
                onValueChange = { v ->
                    totalBoxText = v
                    val boxes = v.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val nextTotal = if (batchTotal > 0.0) batchTotal else qtyPerBox * boxes
                    recalcWeights(nextTotal, boxes, unitNetWeight, tarePerBox)
                },
                label = "Total Box *",
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f)
            )
        }
        Surface(
            color = t.headerSurface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Total Qty (Nos)", fontWeight = FontWeight.Bold, color = t.textPrimary)
                Text("${ErpFormatters.qty(computedTotalQty)} NOS", fontWeight = FontWeight.Bold, color = t.accentPrimary)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(packingStandard, { packingStandard = it }, "Packing Standard", modifier = Modifier.weight(1f))
            ErpTextField(packingMaterial, { packingMaterial = it }, "Packing Material", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(netWeightText, { netWeightText = it }, "Net Wt (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            ErpTextField(grossWeightText, { grossWeightText = it }, "Gross Wt (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Link Sales Order (Optional)",
            selectedValue = soNo,
            options = soOptions,
            onSelect = { chosen ->
                soNo = chosen
                salesOrders.firstOrNull { it.docNo.equals(chosen, true) }?.let { so ->
                    customerName = so.customerName
                    val firstLine = GvplSalesCatalog.parseSalesLines(so.itemsJson).firstOrNull()
                    if (firstLine != null && productName.isBlank()) {
                        productName = firstLine.itemName
                        applyProductWorkbench(firstLine.itemName)
                    }
                }
            },
            allowCustom = true,
            testTag = "packing_so_picker"
        )
        Surface(
            color = t.headerSurface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, t.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = { cratingExpanded = !cratingExpanded },
                    color = t.cardSurface,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("packing_export_crating_toggle")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Export Crating & Moisture-Barrier Checklist",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = t.textPrimary
                            )
                            val checkedCount = listOf(
                                exportCrating.ispm15Certified,
                                exportCrating.moistureBarrierPoly,
                                exportCrating.silicaGelPacked,
                                exportCrating.exportBundleReady
                            ).count { it }
                            Text(
                                "$checkedCount/4 compliance checks | Dim: ${exportCrating.dimensionsLwh.ifBlank { "-" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.textMeta
                            )
                        }
                        Text(
                            if (cratingExpanded) "HIDE" else "OPEN",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = t.accentPrimary
                        )
                    }
                }
                if (cratingExpanded) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ISPM-15 Fumigated Wood / Certified Crate", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = exportCrating.ispm15Certified,
                            onCheckedChange = { exportCrating = exportCrating.copy(ispm15Certified = it) },
                            modifier = Modifier.testTag("crating_ispm15_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("VCI / Moisture-Barrier Poly Liner Sealed", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = exportCrating.moistureBarrierPoly,
                            onCheckedChange = { exportCrating = exportCrating.copy(moistureBarrierPoly = it) },
                            modifier = Modifier.testTag("crating_poly_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Silica Gel Desiccant & Flange End-Caps", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = exportCrating.silicaGelPacked,
                            onCheckedChange = { exportCrating = exportCrating.copy(silicaGelPacked = it) },
                            modifier = Modifier.testTag("crating_silica_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Export Bundle Docs (Packing List / COO / MTC)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Switch(
                            checked = exportCrating.exportBundleReady,
                            onCheckedChange = { exportCrating = exportCrating.copy(exportBundleReady = it) },
                            modifier = Modifier.testTag("crating_export_bundle_switch")
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErpTextField(
                            value = exportCrating.dimensionsLwh,
                            onValueChange = { exportCrating = exportCrating.copy(dimensionsLwh = it) },
                            label = "Crate L x W x H",
                            placeholder = "e.g. 120x100x95 cm",
                            modifier = Modifier.weight(1f)
                        )
                        ErpTextField(
                            value = exportCrating.shippingMarks,
                            onValueChange = { exportCrating = exportCrating.copy(shippingMarks = it) },
                            label = "Shipping Marks / Port",
                            placeholder = "e.g. GVPL-EXP-01 / JEBEL ALI",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeliveryChallanFormDialog(
    viewModel: ErpViewModel? = null,
    initial: DispatchRecord?,
    allDispatches: List<DispatchRecord>,
    salesOrders: List<SalesDocRecord>,
    customers: List<PartyRecord>,
    items: List<ItemRecord>,
    allPrcs: List<PrcRecord> = emptyList(),
    bomDefinitions: List<BomDefinitionRecord> = emptyList(),
    allConfigs: List<ConfigMasterRecord>,
    allParties: List<PartyRecord>,
    qcRecords: List<com.example.data.QcRecord> = emptyList(),
    qaComplianceRecords: List<QaComplianceRecord> = emptyList(),
    valveSerials: List<ValveSerialRecord> = emptyList(),
    companyName: String = "Ghanshyam Valves Pvt. Ltd.",
    allFinanceVouchers: List<FinanceVoucherRecord> = emptyList(),
    isAdmin: Boolean = false,
    fyShort: String,
    onSaveConfig: (ConfigMasterRecord) -> Unit,
    onSaveItem: (ItemRecord) -> Unit,
    onSaveParty: (PartyRecord) -> Unit,
    onSave: (DispatchRecord) -> Unit,
    onDismiss: () -> Unit
) {
    val t = LocalGvplTheme.current
    val context = LocalContext.current
    val isEditing = !initial?.id.isNullOrBlank()
    val initMeta = remember(initial?.boxDetailsText) {
        PackingDispatchEngine.parseLogisticsMeta(initial?.boxDetailsText)
    }

    var dcNo by remember {
        mutableStateOf(
            initial?.dispatchNo?.ifBlank { GvplSalesCatalog.nextDispatchDocNo("DC", fyShort, allDispatches) }
                ?: GvplSalesCatalog.nextDispatchDocNo("DC", fyShort, allDispatches)
        )
    }
    var dcDate by remember { mutableStateOf(initial?.dispatchDate?.ifBlank { GvplSalesCatalog.todayIso() } ?: GvplSalesCatalog.todayIso()) }
    var status by remember { mutableStateOf(initial?.status?.ifBlank { "DISPATCHED" } ?: "DISPATCHED") }
    var customerName by remember { mutableStateOf(initial?.customerName ?: "") }
    var customerGstin by remember { mutableStateOf(initial?.customerGstin ?: "") }
    var soNo by remember { mutableStateOf(initial?.soNo ?: "") }
    var linkedPackingNo by remember { mutableStateOf(initMeta.packingNo) }
    var poNo by remember { mutableStateOf(initial?.poNo ?: "") }
    var poDate by remember { mutableStateOf(initial?.poDate ?: GvplSalesCatalog.todayIso()) }
    var transportName by remember { mutableStateOf(initial?.transportName ?: "") }
    var vehicleNo by remember { mutableStateOf(initial?.vehicleNo ?: "") }
    var lrNo by remember { mutableStateOf(initial?.lrNo ?: "") }
    var lrDate by remember { mutableStateOf(initMeta.lrDate) }
    var ewayBillNo by remember { mutableStateOf(initMeta.ewayBillNo) }
    var driverPhone by remember { mutableStateOf(initMeta.driverPhone) }
    var podStatus by remember { mutableStateOf(initMeta.podStatus) }
    var podDate by remember { mutableStateOf(initMeta.podDate) }
    var receivedBy by remember { mutableStateOf(initMeta.receivedBy) }
    var boxNotes by remember {
        mutableStateOf(
            ValveLifecycleEngine.stripStage8DispatchMeta(
                PackingDispatchEngine.stripLogisticsMeta(initial?.boxDetailsText)
            )
        )
    }
    var stage8Meta by remember(initial?.id) {
        mutableStateOf(ValveLifecycleEngine.parseStage8DispatchMeta(initial?.boxDetailsText))
    }
    var dispatchGateState by remember { mutableStateOf<ComplianceGateResult?>(null) }
    var nameplatePreviewText by remember { mutableStateOf<String?>(null) }
    var photoProofDataUrl by remember { mutableStateOf(initial?.photoProofDataUrl ?: "") }
    var shipTo by remember { mutableStateOf(initial?.shipTo ?: "") }
    var boxCountText by remember { mutableStateOf((initial?.boxCount ?: 1).toString()) }
    var netWeightText by remember { mutableStateOf((initial?.netWeightKg ?: 0.0).let { if (it == 0.0) "" else String.format(Locale.US, "%.2f", it) }) }
    var grossWeightText by remember { mutableStateOf((initial?.grossWeightKg ?: 0.0).let { if (it == 0.0) "" else String.format(Locale.US, "%.2f", it) }) }
    var packingStandard by remember { mutableStateOf(initial?.packingStandard ?: "") }
    var packingMaterial by remember { mutableStateOf(initial?.packingMaterial ?: "") }
    var qtyPerBox by remember { mutableStateOf(initial?.qtyPerBox ?: 0.0) }
    var lines by remember { mutableStateOf(GvplSalesCatalog.parseSalesLines(initial?.itemsJson)) }
    var batchRows by remember { mutableStateOf(GvplSalesCatalog.parseChallanBatches(initial?.batchDetailsJson)) }
    var manualBoxes by remember(initial?.id) { mutableStateOf(false) }
    var manualNetWeight by remember(initial?.id) { mutableStateOf(false) }
    var manualGrossWeight by remember(initial?.id) { mutableStateOf(false) }
    var manualBatchKeys by remember(initial?.id) { mutableStateOf<Set<String>>(emptySet()) }
    var remark by remember { mutableStateOf(initial?.remark ?: "") }

    var editingLineIndex by remember { mutableStateOf<Int?>(null) }
    var showLineEditor by remember { mutableStateOf(false) }
    var showSoImportPicker by remember { mutableStateOf(false) }
    var showPackingImportPicker by remember { mutableStateOf(false) }
    var quickAddTarget by remember { mutableStateOf<QuickAddTarget?>(null) }
    var creditOverrideApproved by remember { mutableStateOf(false) }
    var errorText by remember(initial?.id) { mutableStateOf<String?>(null) }

    val challanOrderEst = remember(lines) { lines.sumOf { it.qty * it.price } }
    val creditStatus = remember(customerName, allParties, allFinanceVouchers, challanOrderEst) {
        if (customerName.isBlank()) null
        else Phase4Engines.evaluatePartyCreditStatus(
            partyName = customerName,
            parties = allParties,
            vouchers = allFinanceVouchers,
            newOrderAmount = challanOrderEst
        )
    }

    val customerOptions = remember(customers) {
        customers.map {
            SearchableOption(it.companyName, it.companyName, "${it.city} | ${it.gstin}", it.currency)
        }
    }
    val transportOptions = remember(allConfigs) {
        val fromMaster = allConfigs.filter { it.masterType == "TRANSPORT" }.map {
            SearchableOption(it.name, it.name, it.subtitle.ifBlank { it.details }, it.code)
        }
        val defaults = listOf("CHAUDHARY PARCEL", "VRL LOGISTICS", "TCI EXPRESS")
            .filter { def -> fromMaster.none { it.value.equals(def, true) } }
            .map { SearchableOption(it, it, "Standard Transport") }
        fromMaster + defaults
    }
    val openOrders = remember(salesOrders) {
        salesOrders.filter { it.docType == "SALES_ORDER" && it.status in listOf("APPROVED", "PENDING") }
    }
    val availablePackings = remember(allDispatches, initial?.id) {
        allDispatches
            .filter { GvplSalesCatalog.effectiveDispatchType(it) == "PACKING" && !it.status.equals("CANCELLED", true) }
            .map { pk -> pk to PackingDispatchEngine.computePackingSlipConsumption(pk, allDispatches, initial?.id.orEmpty()) }
            .filter { it.second.remainingQty > 0.001 }
    }
    val dcClosedLock = isEditing && (
        SalesValidation.isClosedDispatchStatus("DELIVERY_CHALLAN", initial?.status.orEmpty()) ||
            initMeta.podStatus == PodStatus.DELIVERED ||
            !initial?.invoiceNo.isNullOrBlank()
        )

    fun executeSaveChallan(overrideReason: String? = null) {
        val totalQty = lines.sumOf { it.qty }
        val breached = creditStatus?.isBreached == true
        val creditTag = when {
            !breached -> ""
            isAdmin && creditOverrideApproved -> "[ADMIN CREDIT OVERRIDE]"
            isAdmin -> "[ADMIN CREDIT WARNING ACKNOWLEDGED]"
            else -> "[CREDIT HOLD — PENDING ADMIN APPROVAL]"
        }
        val overrideTag = if (!overrideReason.isNullOrBlank()) {
            "[ADMIN DISPATCH OVERRIDE: ${overrideReason.take(120)}]"
        } else ""
        val finalRemark = listOf(remark.trim(), creditTag, overrideTag).filter { it.isNotBlank() }.joinToString(" | ")
        val effectivePodStatus = if (podStatus == PodStatus.DELIVERED || status == "COMPLETED") PodStatus.DELIVERED else podStatus
        val finalStatus = when {
            breached && !(isAdmin && creditOverrideApproved) -> "READY"
            effectivePodStatus == PodStatus.DELIVERED && !status.equals("CANCELLED", true) -> "COMPLETED"
            else -> status
        }
        val effectiveStage8 = if (!overrideReason.isNullOrBlank()) {
            stage8Meta.copy(adminOverrideReason = overrideReason)
        } else stage8Meta
        val hasStage8Data = effectiveStage8.dftMicrons > 0.0 ||
            effectiveStage8.primerCoat.isNotBlank() ||
            effectiveStage8.intermediateCoat.isNotBlank() ||
            effectiveStage8.finishCoat.isNotBlank() ||
            effectiveStage8.ralCode.isNotBlank() ||
            effectiveStage8.adhesionOk ||
            effectiveStage8.nameplateVerified ||
            effectiveStage8.flowArrowVerified ||
            effectiveStage8.monogramVerified ||
            effectiveStage8.adminOverrideReason.isNotBlank()
        val rawBoxSummary = boxNotes.trim().ifBlank {
            lines.joinToString("; ") { "${it.itemName} x ${ErpFormatters.qty(it.qty)} ${it.uom}" }
        }.take(600)
        val boxWithStage8 = if (hasStage8Data) {
            ValveLifecycleEngine.mergeStage8DispatchMeta(rawBoxSummary, effectiveStage8)
        } else rawBoxSummary
        val encodedBoxDetails = PackingDispatchEngine.serializeBoxDetailsWithLogistics(
            boxWithStage8,
            com.example.data.DispatchLogisticsMeta(
                packingNo = linkedPackingNo.trim(),
                ewayBillNo = ewayBillNo.trim(),
                lrDate = lrDate.trim(),
                driverPhone = driverPhone.trim(),
                podStatus = effectivePodStatus,
                podDate = podDate.trim(),
                receivedBy = receivedBy.trim()
            )
        )
        val candidate = (initial ?: DispatchRecord()).copy(
            recordType = "DELIVERY_CHALLAN",
            dispatchNo = dcNo.trim(),
            dispatchDate = dcDate.trim(),
            targetDate = dcDate.trim(),
            prcNo = batchRows.firstOrNull()?.batchNo ?: initial?.prcNo.orEmpty(),
            customerName = customerName.trim(),
            customerGstin = customerGstin.trim().uppercase(Locale.US),
            soNo = soNo.trim(),
            poNo = poNo.trim(),
            poDate = poDate.trim(),
            transportName = transportName.trim(),
            vehicleNo = vehicleNo.trim().uppercase(Locale.US),
            lrNo = lrNo.trim(),
            shipTo = shipTo.trim(),
            boxDetailsText = encodedBoxDetails,
            photoProofDataUrl = photoProofDataUrl.trim(),
            itemsJson = GvplSalesCatalog.serializeSalesLines(lines),
            productName = lines.firstOrNull()?.itemName ?: "",
            packingStandard = packingStandard.trim(),
            packingMaterial = packingMaterial.trim(),
            qtyPerBox = qtyPerBox,
            totalQty = totalQty,
            boxCount = (boxCountText.toIntOrNull() ?: 1).coerceAtLeast(1),
            netWeightKg = netWeightText.toDoubleOrNull() ?: (initial?.netWeightKg ?: 0.0),
            grossWeightKg = grossWeightText.toDoubleOrNull() ?: (initial?.grossWeightKg ?: 0.0),
            batchDetailsJson = GvplSalesCatalog.serializeChallanBatches(batchRows),
            status = finalStatus,
            remark = finalRemark
        )
        val valRes = SalesValidation.validateDispatchSave(
            dsp = candidate,
            existingDispatches = allDispatches,
            allSalesDocs = salesOrders,
            items = items,
            prcs = allPrcs,
            qcRecords = qcRecords,
            previousDispatch = initial,
            financeVouchers = allFinanceVouchers
        )
        if (!valRes.valid) {
            errorText = valRes.errors.joinToString("\n")
            return
        }
        errorText = null
        onSave(candidate)
        onDismiss()
    }

    ErpFormDialog(
        title = if (!isEditing) "Add Delivery Challan" else "Edit Delivery Challan (${initial?.dispatchNo})",
        confirmLabel = "Save Delivery Challan",
        onDismiss = onDismiss,
        confirmEnabled = customerName.isNotBlank() && lines.isNotEmpty(),
        onConfirm = {
            val isReleaseAttempt = status != "CANCELLED" && status != "READY" && status != "DELAYED"
            val gate = ValveLifecycleEngine.evaluateDispatchComplianceGate(
                soNo = soNo.trim(),
                prcNo = batchRows.firstOrNull()?.batchNo ?: initial?.prcNo.orEmpty(),
                salesDocs = salesOrders,
                qcRecords = qcRecords,
                qaRecords = qaComplianceRecords,
                valveSerials = valveSerials,
                stage8 = stage8Meta,
                requireStage8Checks = isReleaseAttempt
            )
            if (!gate.allowed && status != "CANCELLED") {
                dispatchGateState = gate
                return@ErpFormDialog
            }
            executeSaveChallan()
        }
    ) {
        if (dcClosedLock) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = t.warningBg,
                border = BorderStroke(1.dp, t.warningBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isAdmin) {
                        "Admin Lock Override active on closed / billed / POD-delivered Challan (${initial?.dispatchNo})."
                    } else {
                        "Delivery Challan ${initial?.dispatchNo} is locked. Only Admin can modify."
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = t.warningInk,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
        if (!errorText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = t.dangerBg,
                border = BorderStroke(1.dp, t.dangerBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = t.dangerInk,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
        if (openOrders.isNotEmpty() || availablePackings.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (openOrders.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showSoImportPicker = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dc_import_so_btn")
                    ) {
                        Icon(GvplIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(if (soNo.isBlank()) "Import SO Rem" else "SO: $soNo")
                    }
                }
                if (availablePackings.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { showPackingImportPicker = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("dc_import_packing_btn")
                    ) {
                        Icon(GvplIcons.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Import Packing (${availablePackings.size})")
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(dcNo, { dcNo = it }, "DC No. *", modifier = Modifier.weight(1f))
            ErpTextField(dcDate, { dcDate = it }, "DC Date *", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "Status",
                selectedValue = status,
                options = listOf("READY", "DISPATCHED", "COMPLETED", "DELAYED", "CANCELLED"),
                onSelect = { status = it },
                modifier = Modifier.weight(1f).testTag("dc_status_dropdown")
            )
            ErpTextField(linkedPackingNo, { linkedPackingNo = it }, "Linked Packing No.", modifier = Modifier.weight(1f))
        }
        ErpSearchableDropdownField(
            label = "Customer Name *",
            selectedValue = customerName,
            options = customerOptions,
            onSelect = { chosen ->
                customerName = chosen
                customers.firstOrNull { it.companyName.equals(chosen, true) }?.let { p ->
                    customerGstin = p.gstin
                    if (shipTo.isBlank()) shipTo = listOfNotNull(p.address.takeIf { it.isNotBlank() }, p.city.takeIf { it.isNotBlank() }, p.state.takeIf { it.isNotBlank() }).joinToString(", ")
                }
            },
            allowCustom = true,
            addNewLabel = "+ Add New Customer",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.Customer("CUSTOMER", q) },
            testTag = "dc_customer_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(customerGstin, { customerGstin = it }, "GST No.", modifier = Modifier.weight(1.1f))
            ErpTextField(soNo, { soNo = it }, "SO Ref.", modifier = Modifier.weight(0.9f))
        }
        if (creditStatus != null && (creditStatus.isBreached || creditStatus.currentOutstanding > 0.0)) {
            CreditLimitWarningBanner(
                status = creditStatus,
                isAdmin = isAdmin,
                overrideApproved = creditOverrideApproved,
                onToggleOverride = { creditOverrideApproved = it },
                testTag = "dc_credit_override_switch"
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(poNo, { poNo = it }, "PO No.", modifier = Modifier.weight(1.1f))
            ErpTextField(poDate, { poDate = it }, "PO Date", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(0.9f))
        }
        ErpSearchableDropdownField(
            label = "Transport Name",
            selectedValue = transportName,
            options = transportOptions,
            onSelect = { transportName = it },
            allowCustom = true,
            addNewLabel = "+ Add New Transport",
            onAddNewWithQuery = { q -> quickAddTarget = QuickAddTarget.Transport(q) },
            testTag = "dc_transport_picker"
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(vehicleNo, { vehicleNo = it }, "Vehicle No.", modifier = Modifier.weight(1f))
            ErpTextField(driverPhone, { driverPhone = it }, "Driver Phone", keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(lrNo, { lrNo = it }, "LR No.", modifier = Modifier.weight(1f))
            ErpTextField(lrDate, { lrDate = it }, "LR Date", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(1f))
        }
        ErpTextField(ewayBillNo, { ewayBillNo = it }, "E-Way Bill No. (12 Digits)", keyboardType = KeyboardType.Number)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpDropdownField(
                label = "POD Status",
                selectedValue = podStatus.name,
                options = PodStatus.entries.map { it.name },
                onSelect = { podStatus = PodStatus.valueOf(it) },
                modifier = Modifier.weight(1f).testTag("dc_pod_status_dropdown")
            )
            ErpTextField(podDate, { podDate = it }, "POD Date", placeholder = "yyyy-MM-dd", modifier = Modifier.weight(1f))
        }
        ErpTextField(receivedBy, { receivedBy = it }, "Receiver Name (POD Consignee)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ErpTextField(boxCountText, { manualBoxes = true; boxCountText = it }, "Total Boxes", keyboardType = KeyboardType.Number, modifier = Modifier.weight(0.8f))
            ErpTextField(netWeightText, { manualNetWeight = true; netWeightText = it }, "Net Wt (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1.1f))
            ErpTextField(grossWeightText, { manualGrossWeight = true; grossWeightText = it }, "Gross Wt (Kg)", keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1.1f))
        }
        ErpTextField(shipTo, { shipTo = it }, "Ship To Address", singleLine = false, minLines = 2)

        // Final Valve Testing QC Gate, Stock & Batch Check
        val linkedSo = remember(soNo, salesOrders) {
            salesOrders.firstOrNull { it.docType == "SALES_ORDER" && it.docNo.equals(soNo.trim(), true) }
        }
        val soMeta = remember(linkedSo) {
            SalesFeasibilityEngine.parseOrderMeta(linkedSo?.termsAndConditions)
        }
        val dcGateErrors = remember(lines, batchRows, items, allPrcs, qcRecords, allDispatches, initial?.id) {
            if (lines.isEmpty()) emptyList()
            else ErpValidation.evaluateDeliveryChallanGate(
                dcLines = lines.map { it.itemName to it.qty },
                dcBatches = batchRows,
                items = items,
                prcs = allPrcs,
                qcRecords = qcRecords,
                dispatches = allDispatches,
                excludeDispatchId = initial?.id.orEmpty()
            )
        }
        val passedFinalReports = remember(lines, qcRecords, items) {
            lines.flatMap { ln -> ErpValidation.computeFinalQcPassSummary(ln.itemName, qcRecords, items).first }
                .distinctBy { it.id.ifBlank { it.reportNo } }
        }
        if (lines.isNotEmpty() || linkedSo != null) {
            val gatePassed = lines.isNotEmpty() && dcGateErrors.isEmpty()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (gatePassed) t.successBg else t.dangerBg,
                border = BorderStroke(1.dp, if (gatePassed) t.successInk.copy(alpha = 0.45f) else t.dangerBorder),
                modifier = Modifier.fillMaxWidth().testTag("dc_gate_banner")
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when {
                            gatePassed -> "Dispatch Gate Verified - FG Stock, Batch & Final QC PASS Confirmed"
                            lines.isEmpty() -> "Add Finish Goods items to verify stock & Final QC PASS gate."
                            else -> "Dispatch Gate Blocked (${dcGateErrors.size} issue(s))"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (gatePassed) t.successInk else t.dangerInk
                    )
                    if (gatePassed && passedFinalReports.isNotEmpty()) {
                        Text(
                            text = "Certificates: ${passedFinalReports.take(4).joinToString(", ") { it.reportNo }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = t.textPrimary
                        )
                    } else {
                        dcGateErrors.forEach { errMsg ->
                            Text(
                                text = "- $errMsg",
                                style = MaterialTheme.typography.labelSmall,
                                color = t.dangerInk
                            )
                        }
                    }
                    if (soMeta.specialRequirements.isNotEmpty() || soMeta.customSpecNote.isNotBlank()) {
                        Text(
                            text = "Special PO Checklist (${linkedSo?.docNo}): ${(soMeta.specialRequirements + listOfNotNull(soMeta.customSpecNote.takeIf { it.isNotBlank() })).joinToString(" | ")}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.accentPrimary
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = t.border)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Challan Items (${lines.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Button(
                onClick = { editingLineIndex = null; showLineEditor = true },
                colors = ButtonDefaults.buttonColors(containerColor = t.successInk),
                modifier = Modifier.heightIn(min = 48.dp).testTag("dc_add_item_btn")
            ) {
                Icon(GvplIcons.PlusAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("Add Item")
            }
        }
        lines.forEachIndexed { idx, line ->
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${idx + 1}. ${line.itemName}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        Text("Qty: ${line.qty} ${line.uom} | HSN: ${line.hsnCode}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                    }
                    IconButton(onClick = { editingLineIndex = idx; showLineEditor = true }) {
                        Icon(GvplIcons.EditPen, contentDescription = "Edit line", tint = t.warningInk, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = {
                        val prevLines = lines
                        val nextLines = prevLines.filterIndexed { i, _ -> i != idx }
                        val delta = PackingDispatchEngine.recomputeChallanDeltaForLineChange(
                            previousLines = prevLines,
                            nextLines = nextLines,
                            oldLine = line,
                            newLine = null,
                            currentBoxCount = boxCountText.toIntOrNull() ?: 1,
                            currentNetWeightKg = netWeightText.toDoubleOrNull() ?: 0.0,
                            currentGrossWeightKg = grossWeightText.toDoubleOrNull() ?: 0.0,
                            currentPackingStandard = packingStandard,
                            currentPackingMaterial = packingMaterial,
                            currentQtyPerBox = qtyPerBox,
                            currentBatches = batchRows,
                            manualBoxes = manualBoxes,
                            manualNetWeight = manualNetWeight,
                            manualGrossWeight = manualGrossWeight,
                            manualBatchKeys = manualBatchKeys,
                            items = items,
                            prcs = allPrcs,
                            dispatches = allDispatches,
                            bomDefinitions = bomDefinitions,
                            allConfigs = allConfigs,
                            excludeDispatchId = initial?.id.orEmpty()
                        )
                        lines = nextLines
                        batchRows = delta.batches
                        if (!manualBoxes) boxCountText = delta.boxCount.toString()
                        if (!manualNetWeight) netWeightText = if (delta.netWeightKg > 0.0) String.format(Locale.US, "%.2f", delta.netWeightKg) else ""
                        if (!manualGrossWeight) grossWeightText = if (delta.grossWeightKg > 0.0) String.format(Locale.US, "%.2f", delta.grossWeightKg) else ""
                    }) {
                        Icon(GvplIcons.TrashDelete, contentDescription = "Remove line", tint = t.dangerInk, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        if (batchRows.isNotEmpty()) {
            Surface(
                color = t.headerSurface,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, t.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Batch Allocation (${batchRows.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    batchRows.forEachIndexed { idx, b ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(b.batchNo, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                Text("${b.location} | Avail: ${ErpFormatters.qty(b.stock)}", style = MaterialTheme.typography.labelSmall, color = t.textMeta)
                            }
                            ErpTextField(
                                value = if (b.boxQty == 0.0) "" else ErpFormatters.qty(b.boxQty).replace(",", ""),
                                onValueChange = { v ->
                                    val q = v.toDoubleOrNull() ?: 0.0
                                    val bk = SalesValidation.normKey(b.batchNo)
                                    if (bk.isNotBlank()) manualBatchKeys = manualBatchKeys + bk
                                    batchRows = batchRows.mapIndexed { i, row -> if (i == idx) row.copy(boxQty = q) else row }
                                },
                                label = "Dispatch Qty",
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier.weight(0.8f)
                            )
                        }
                    }
                }
            }
        }

        ErpTextField(boxNotes, { boxNotes = it }, "Box / Crate Markings", singleLine = false, minLines = 2)
        ErpTextField(remark, { remark = it }, "Remark", singleLine = false, minLines = 2)
        Stage8PaintNameplateSection(
            meta = stage8Meta,
            onChange = { stage8Meta = it },
            onPreviewNameplate = {
                val prcKey = (batchRows.firstOrNull()?.batchNo ?: initial?.prcNo.orEmpty()).trim().lowercase()
                val matched = if (prcKey.isNotEmpty()) {
                    valveSerials.filter { it.prcNo.trim().lowercase() == prcKey }
                } else emptyList()
                if (matched.isEmpty()) {
                    errorText = "No valve serial records found for the linked PRC lot to preview SS Nameplates."
                } else {
                    nameplatePreviewText = matched.joinToString("\n\n--------------------------------\n\n") { serial ->
                        ValveLifecycleEngine.buildSsNameplateText(
                            companyName = companyName.ifBlank { "Ghanshyam Valves Pvt. Ltd." },
                            serial = serial,
                            asm = ValveLifecycleEngine.parseSerialAssemblyMeta(serial.remark)
                        )
                    }
                }
            }
        )
        if (viewModel != null) {
            DriveAttachmentPickerField(
                viewModel = viewModel,
                value = photoProofDataUrl,
                onValueChange = { photoProofDataUrl = it },
                categoryPrefix = "DISPATCH_LR",
                refNo = dcNo,
                label = "Attach Crate / LR / Signed POD Photo or PDF (5 TB Drive)",
                testTagPrefix = "dc_lr_proof"
            )
        }
    }

    dispatchGateState?.let { gate ->
        ComplianceGateDialog(
            title = "Pre-Dispatch Compliance Gate Blocked",
            gate = gate,
            isAdmin = isAdmin,
            onDismiss = { dispatchGateState = null },
            onConfirmOverride = { reason ->
                dispatchGateState = null
                executeSaveChallan(reason)
            }
        )
    }

    nameplatePreviewText?.let { body ->
        TextPreviewShareDialog(
            title = "SS Nameplate Preview",
            bodyText = body,
            onDismiss = { nameplatePreviewText = null },
            onShare = {
                ShareAndLabelService.shareViaWhatsApp(context, "", body)
                nameplatePreviewText = null
            }
        )
    }

    if (showLineEditor) {
        SalesLineItemEditorDialog(
            mode = "DELIVERY_CHALLAN",
            initial = editingLineIndex?.let { lines.getOrNull(it) },
            items = items,
            allConfigs = allConfigs,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onSave = { updatedLine ->
                errorText = null
                val prevLines = lines
                val oldLine = editingLineIndex?.let { prevLines.getOrNull(it) }
                val nextLines = if (editingLineIndex != null) {
                    prevLines.mapIndexed { i, l -> if (i == editingLineIndex) updatedLine else l }
                } else {
                    prevLines + updatedLine
                }
                val delta = PackingDispatchEngine.recomputeChallanDeltaForLineChange(
                    previousLines = prevLines,
                    nextLines = nextLines,
                    oldLine = oldLine,
                    newLine = updatedLine,
                    currentBoxCount = boxCountText.toIntOrNull() ?: 1,
                    currentNetWeightKg = netWeightText.toDoubleOrNull() ?: 0.0,
                    currentGrossWeightKg = grossWeightText.toDoubleOrNull() ?: 0.0,
                    currentPackingStandard = packingStandard,
                    currentPackingMaterial = packingMaterial,
                    currentQtyPerBox = qtyPerBox,
                    currentBatches = batchRows,
                    manualBoxes = manualBoxes,
                    manualNetWeight = manualNetWeight,
                    manualGrossWeight = manualGrossWeight,
                    manualBatchKeys = manualBatchKeys,
                    items = items,
                    prcs = allPrcs,
                    dispatches = allDispatches,
                    bomDefinitions = bomDefinitions,
                    allConfigs = allConfigs,
                    excludeDispatchId = initial?.id.orEmpty()
                )
                lines = nextLines
                batchRows = delta.batches
                if (!manualBoxes) boxCountText = delta.boxCount.toString()
                if (!manualNetWeight) netWeightText = if (delta.netWeightKg > 0.0) String.format(Locale.US, "%.2f", delta.netWeightKg) else ""
                if (!manualGrossWeight) grossWeightText = if (delta.grossWeightKg > 0.0) String.format(Locale.US, "%.2f", delta.grossWeightKg) else ""
                if (delta.packingStandard != packingStandard) packingStandard = delta.packingStandard
                if (delta.packingMaterial != packingMaterial) packingMaterial = delta.packingMaterial
                if (delta.qtyPerBox != qtyPerBox) qtyPerBox = delta.qtyPerBox
            },
            onDismiss = { showLineEditor = false }
        )
    }

    if (showSoImportPicker) {
        ErpFormDialog(
            title = "Import Remaining SO Lines",
            confirmLabel = "Close",
            onDismiss = { showSoImportPicker = false },
            onConfirm = { showSoImportPicker = false }
        ) {
            openOrders.forEach { so ->
                Surface(
                    onClick = {
                        val plan = PackingDispatchEngine.buildChallanPrefillFromSoRemaining(
                            so = so,
                            dispatches = allDispatches,
                            items = items,
                            prcs = allPrcs,
                            excludeDispatchId = initial?.id.orEmpty(),
                            bomDefinitions = bomDefinitions
                        )
                        if (plan.lines.isEmpty()) {
                            errorText = "Sales Order ${so.docNo} has 0 remaining undispatched quantity."
                            showSoImportPicker = false
                        } else {
                            errorText = null
                            soNo = so.docNo
                            linkedPackingNo = ""
                            customerName = so.customerName
                            customerGstin = so.customerGstin
                            poNo = so.refNo
                            poDate = so.refDate
                            lines = plan.lines
                            batchRows = plan.batches
                            boxCountText = plan.boxCount.coerceAtLeast(1).toString()
                            netWeightText = if (plan.netWeightKg > 0.0) String.format(Locale.US, "%.2f", plan.netWeightKg) else ""
                            grossWeightText = if (plan.grossWeightKg > 0.0) String.format(Locale.US, "%.2f", plan.grossWeightKg) else ""
                            manualBoxes = false
                            manualNetWeight = false
                            manualGrossWeight = false
                            manualBatchKeys = emptySet()
                            if (plan.packingStandard.isNotBlank()) packingStandard = plan.packingStandard
                            if (plan.packingMaterial.isNotBlank()) packingMaterial = plan.packingMaterial
                            if (plan.qtyPerBox > 0.0) qtyPerBox = plan.qtyPerBox
                            customers.firstOrNull { it.companyName.equals(so.customerName, true) }?.let { p ->
                                if (shipTo.isBlank()) shipTo = listOfNotNull(p.address.takeIf { it.isNotBlank() }, p.city.takeIf { it.isNotBlank() }).joinToString(", ")
                            }
                            showSoImportPicker = false
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, t.border),
                    color = t.headerSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(so.docNo, fontWeight = FontWeight.Bold)
                            StatusBadge(so.status, if (so.status == "APPROVED") BadgeTone.SUCCESS else BadgeTone.WARNING)
                        }
                        Text("${so.customerName} | PO: ${so.refNo.ifBlank { "-" }} | Net: ${so.currency} ${String.format(Locale.US, "%.2f", so.netAmount)}", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                    }
                }
            }
        }
    }

    if (showPackingImportPicker) {
        ErpFormDialog(
            title = "Import from Packing Slip",
            confirmLabel = "Close",
            onDismiss = { showPackingImportPicker = false },
            onConfirm = { showPackingImportPicker = false }
        ) {
            availablePackings.forEach { (pk, cons) ->
                Surface(
                    onClick = {
                        val res = PackingDispatchEngine.buildChallanPrefillFromPacking(
                            packing = pk,
                            allDispatches = allDispatches,
                            allSalesDocs = salesOrders,
                            items = items,
                            prcs = allPrcs
                        )
                        errorText = null
                        linkedPackingNo = pk.dispatchNo
                        soNo = res.prefill.soNo
                        val cleanCust = if (pk.customerName == "SELF STOCK" || pk.customerName == "FG Store Stock") {
                            res.prefill.customerName
                        } else {
                            pk.customerName
                        }
                        if (cleanCust.isNotBlank() && cleanCust != "SELF STOCK" && cleanCust != "FG Store Stock") {
                            customerName = cleanCust
                            customers.firstOrNull { it.companyName.equals(cleanCust, true) }?.let { p ->
                                customerGstin = p.gstin
                                if (shipTo.isBlank()) shipTo = listOfNotNull(p.address.takeIf { it.isNotBlank() }, p.city.takeIf { it.isNotBlank() }).joinToString(", ")
                            }
                        }
                        if (res.prefill.customerGstin.isNotBlank()) customerGstin = res.prefill.customerGstin
                        if (res.prefill.poNo.isNotBlank()) poNo = res.prefill.poNo
                        if (res.prefill.poDate.isNotBlank()) poDate = res.prefill.poDate
                        boxCountText = res.prefill.boxCount.toString()
                        netWeightText = if (res.prefill.netWeightKg > 0) String.format(Locale.US, "%.2f", res.prefill.netWeightKg) else ""
                        grossWeightText = if (res.prefill.grossWeightKg > 0) String.format(Locale.US, "%.2f", res.prefill.grossWeightKg) else ""
                        manualBoxes = false
                        manualNetWeight = false
                        manualGrossWeight = false
                        manualBatchKeys = emptySet()
                        if (res.prefill.packingStandard.isNotBlank()) packingStandard = res.prefill.packingStandard
                        if (res.prefill.packingMaterial.isNotBlank()) packingMaterial = res.prefill.packingMaterial
                        if (res.prefill.qtyPerBox > 0.0) qtyPerBox = res.prefill.qtyPerBox
                        boxNotes = ValveLifecycleEngine.stripStage8DispatchMeta(
                            PackingDispatchEngine.stripLogisticsMeta(res.prefill.boxDetailsText)
                        )
                        lines = GvplSalesCatalog.parseSalesLines(res.prefill.itemsJson)
                        batchRows = GvplSalesCatalog.parseChallanBatches(res.prefill.batchDetailsJson)
                        if (remark.isBlank()) remark = "From Packing ${pk.dispatchNo}"
                        showPackingImportPicker = false
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, t.border),
                    color = t.headerSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(pk.dispatchNo, fontWeight = FontWeight.Bold)
                            StatusBadge("Rem: ${ErpFormatters.qty(cons.remainingQty)} NOS", BadgeTone.SUCCESS)
                        }
                        Text("${pk.productName} | ${pk.customerName} ${if (pk.soNo.isNotBlank()) "| SO: ${pk.soNo}" else ""}", style = MaterialTheme.typography.bodySmall, color = t.textMeta)
                    }
                }
            }
        }
    }

    quickAddTarget?.let { target ->
        QuickAddMasterDialog(
            target = target,
            allConfigs = allConfigs,
            allItems = items,
            allParties = allParties,
            onSaveConfig = onSaveConfig,
            onSaveItem = onSaveItem,
            onSaveParty = onSaveParty,
            onCreated = { createdName, _ ->
                when (target) {
                    is QuickAddTarget.Transport -> transportName = createdName
                    else -> customerName = createdName
                }
                quickAddTarget = null
            },
            onDismiss = { quickAddTarget = null }
        )
    }
}

@Composable
private fun CreditLimitWarningBanner(
    status: Phase4Engines.PartyCreditStatus,
    isAdmin: Boolean,
    overrideApproved: Boolean,
    onToggleOverride: (Boolean) -> Unit,
    testTag: String
) {
    val t = LocalGvplTheme.current
    val bg = if (status.isBreached) t.dangerBg else t.warningBg
    val ink = if (status.isBreached) t.dangerInk else t.warningInk
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        border = BorderStroke(1.dp, ink.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (status.isBreached) "Credit Limit / 90+ Days Overdue Alert" else "Customer Receivable Exposure",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = ink
                )
                Text(
                    text = "O/S: INR ${Phase4Engines.fmtInr(status.currentOutstanding)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = ink
                )
            }
            Text(
                text = "Credit Limit: INR ${Phase4Engines.fmtInr(status.creditLimitInr)} | Credit Days: ${status.creditDays}d",
                style = MaterialTheme.typography.labelSmall,
                color = t.textPrimary
            )
            if (status.warningReason.isNotBlank()) {
                Text(
                    text = status.warningReason,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ink
                )
            }
            if (status.isBreached) {
                if (isAdmin) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Admin Override: Allow despite credit/overdue alert",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = t.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = overrideApproved,
                            onCheckedChange = onToggleOverride,
                            modifier = Modifier.testTag(testTag)
                        )
                    }
                } else {
                    Text(
                        text = "Credit Hold Notice: Saves as PENDING / READY awaiting GVPL Admin override approval.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ink
                    )
                }
            }
        }
    }
}

