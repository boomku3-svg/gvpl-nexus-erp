package com.example.data

import com.example.viewmodel.ErpViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

data class AiActionExecutionOutcome(
    val ok: Boolean,
    val message: String,
    val docNo: String = "",
    val jumpDestination: ErpDestination? = null,
    val jumpSubSection: String? = null,
    val ctaLabel: String? = null
)

object AiActionExecutor {

    private val WRITE_ACTION_TYPES = setOf(
        "CREATE_PURCHASE_INDENT",
        "CREATE_RFQ_DRAFT",
        "CREATE_PO_DRAFT",
        "CREATE_ITEM_DRAFT",
        "UPDATE_ITEM_MIN_STOCK",
        "CREATE_PARTY_DRAFT",
        "LOG_STORE_GRN",
        "LOG_RM_ISSUE",
        "LOG_MANUAL_REJECTION",
        "LOG_OUT_CHALLAN",
        "PLAN_PRC_ORDER",
        "LOG_PRODUCTION_STAGE",
        "CREATE_OUTSOURCE_CHALLAN",
        "LOG_QC_INSPECTION",
        "LOG_HYDRO_TEST",
        "LOG_MACHINE_BREAKDOWN",
        "SCHEDULE_PM_TASK",
        "CREATE_SALES_ENQUIRY",
        "CREATE_QUOTATION_DRAFT",
        "LOG_CRM_FOLLOWUP",
        "LOG_WARRANTY_TICKET",
        "LOG_SHIFT_ATTENDANCE",
        "CREATE_FINANCE_VOUCHER_DRAFT",
        "SEND_TEAM_CHAT_MESSAGE"
    )

    fun isWriteAction(type: String): Boolean = type.trim().uppercase() in WRITE_ACTION_TYPES

    fun requiredModuleForAction(type: String): String? = when (type.trim().uppercase()) {
        "CREATE_PURCHASE_INDENT", "CREATE_RFQ_DRAFT", "CREATE_PO_DRAFT" -> "purchase"
        "CREATE_ITEM_DRAFT", "UPDATE_ITEM_MIN_STOCK" -> "item_master"
        "CREATE_PARTY_DRAFT" -> "account_master"
        "LOG_STORE_GRN", "LOG_RM_ISSUE", "LOG_MANUAL_REJECTION", "LOG_OUT_CHALLAN" -> "store"
        "PLAN_PRC_ORDER", "LOG_PRODUCTION_STAGE", "CREATE_OUTSOURCE_CHALLAN" -> "production"
        "LOG_QC_INSPECTION", "LOG_HYDRO_TEST" -> "quality"
        "LOG_MACHINE_BREAKDOWN", "SCHEDULE_PM_TASK" -> "maintenance"
        "CREATE_SALES_ENQUIRY", "CREATE_QUOTATION_DRAFT", "LOG_CRM_FOLLOWUP", "LOG_WARRANTY_TICKET" -> "sales"
        "LOG_SHIFT_ATTENDANCE", "CREATE_FINANCE_VOUCHER_DRAFT" -> "finance_payroll"
        "SEND_TEAM_CHAT_MESSAGE" -> null
        else -> null
    }

    fun moduleDisplayName(moduleKey: String?): String = when (moduleKey?.lowercase(Locale.US)) {
        "purchase" -> "Purchase"
        "item_master" -> "Item Master"
        "account_master" -> "Account Master"
        "store" -> "Store"
        "production" -> "Production"
        "quality" -> "Quality & NDT"
        "maintenance" -> "Maintenance"
        "sales" -> "Sales & Dispatch"
        "finance_payroll" -> "Finance & Payroll"
        else -> "Team Workspace"
    }

    fun canUserWrite(session: WorkspaceSession): Boolean =
        GvplUserCatalog.hasAnyWriteAccess(session.member, session.isAdmin)

    fun canExecuteAction(actionType: String, session: WorkspaceSession): Pair<Boolean, String> {
        val type = actionType.trim().uppercase(Locale.US)
        if (!isWriteAction(type)) return true to ""
        if (!canUserWrite(session)) {
            return false to "Read-Only Access: Your account cannot save new records. Ask GVPL Admin for write access."
        }
        val moduleKey = requiredModuleForAction(type) ?: return true to ""
        val allowed = GvplUserCatalog.canPerformModuleAction(session.member, session.isAdmin, moduleKey, 'W')
        return if (allowed) {
            true to ""
        } else {
            false to "Module Locked (${moduleDisplayName(moduleKey)}): You need Write permission in ${moduleDisplayName(moduleKey)} to run this AI action."
        }
    }

    fun validatePayload(actionType: String, payload: Map<String, String>): String? {
        val type = actionType.trim().uppercase(Locale.US)
        fun raw(k: String): String = payload[k]?.trim().orEmpty()
        fun checkPositiveQty(k: String = "qty", label: String = "Quantity"): String? {
            if (raw(k).isEmpty()) return null // allow action default when omitted
            val n = raw(k).toDoubleOrNull()
            return if (n == null || !n.isFinite() || n <= 0.0) "$label must be a positive number." else null
        }
        return when (type) {
            "CREATE_PURCHASE_INDENT", "CREATE_RFQ_DRAFT", "CREATE_PO_DRAFT" -> {
                if ("itemName" in payload && raw("itemName").isEmpty()) "Item Name cannot be blank."
                else checkPositiveQty("qty", "Order Qty")
            }
            "CREATE_ITEM_DRAFT" -> {
                if ("itemName" in payload && raw("itemName").isEmpty()) "Item Name cannot be blank."
                else null
            }
            "UPDATE_ITEM_MIN_STOCK" -> {
                if (raw("itemName").isEmpty()) "Item Name is required to update Min Stock."
                else {
                    val n = raw("minStockQty").toDoubleOrNull()
                    if (raw("minStockQty").isNotEmpty() && (n == null || !n.isFinite() || n < 0.0)) "Min Stock must be 0 or greater."
                    else null
                }
            }
            "CREATE_PARTY_DRAFT" -> {
                if ("companyName" in payload && raw("companyName").isEmpty()) "Company Name cannot be blank."
                else null
            }
            "LOG_STORE_GRN", "LOG_RM_ISSUE", "LOG_MANUAL_REJECTION", "LOG_OUT_CHALLAN" -> {
                if ("itemName" in payload && raw("itemName").isEmpty()) "Item Name cannot be blank."
                else checkPositiveQty("qty", "Quantity")
            }
            "PLAN_PRC_ORDER" -> {
                if ("productName" in payload && raw("productName").isEmpty()) "Product Name cannot be blank."
                else checkPositiveQty("qty", "PRC Qty")
            }
            "CREATE_OUTSOURCE_CHALLAN" -> {
                if ("vendorName" in payload && raw("vendorName").isEmpty()) "Vendor Name cannot be blank."
                else checkPositiveQty("challanQty", "Challan Qty")
            }
            "CREATE_FINANCE_VOUCHER_DRAFT" -> {
                val rawAmt = raw("amount")
                val n = rawAmt.toDoubleOrNull()
                if (rawAmt.isEmpty() || n == null || !n.isFinite() || n <= 0.0) {
                    "Amount must be a positive number."
                } else null
            }
            "SEND_TEAM_CHAT_MESSAGE" -> {
                val ch = raw("channel").uppercase(Locale.US)
                when {
                    ch == "DIRECT" -> "AI Action Cards can only post to group channels (#GENERAL, #PRODUCTION, #QUALITY, #DISPATCH)."
                    raw("messageText").isEmpty() -> "Message text cannot be blank."
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private val docSeqFallback = AtomicInteger(1)

    private fun nextDocNo(prefix: String, existingNos: List<String>, fy: String): String {
        val cleanFy = fy.trim().ifBlank { FinancialYearHelper.computeIndianFy() }
        val existingSet = existingNos
            .asSequence()
            .map { it.trim().uppercase(Locale.US) }
            .filter { it.isNotEmpty() }
            .toHashSet()
        var candidate = AccountsGstValidation.nextSequentialDocNo(prefix, cleanFy, existingNos, minDigits = 3)
        var attempts = 0
        while (candidate.uppercase(Locale.US) in existingSet && attempts < 50) {
            attempts++
            candidate = AccountsGstValidation.nextSequentialDocNo(
                prefix,
                cleanFy,
                existingSet.toList() + candidate,
                minDigits = 3
            )
        }
        if (candidate.uppercase(Locale.US) in existingSet) {
            val yr = SimpleDateFormat("yy", Locale.US).format(Date())
            candidate = "${prefix.trim().uppercase(Locale.US)}/$cleanFy/$yr${docSeqFallback.getAndIncrement()}"
        }
        return candidate
    }

    private fun Map<String, String>.str(key: String, fallback: String = ""): String =
        this[key]?.trim()?.takeIf { it.isNotBlank() } ?: fallback

    private fun Map<String, String>.dbl(key: String, fallback: Double = 0.0): Double =
        this[key]?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: fallback

    private fun Map<String, String>.intVal(key: String, fallback: Int = 0): Int =
        this[key]?.trim()?.toDoubleOrNull()?.toInt() ?: fallback

    fun normalizePrcValveCategory(
        rawCategory: String = "",
        itemCategory: String = "",
        productName: String = ""
    ): String {
        val combined = "$rawCategory $itemCategory $productName".lowercase()
        return if (combined.contains("cast")) "CAST" else "FORGED"
    }

    fun execute(
        action: AgentAction,
        editedPayload: Map<String, String>,
        viewModel: ErpViewModel,
        onOpenExplain: (ErpDestination?, String?) -> Unit = { _, _ -> },
        onOpenQrLookup: () -> Unit = {},
        onDismissAssistant: () -> Unit = {}
    ): AiActionExecutionOutcome {
        val type = action.type.trim().uppercase()
        val p = action.payload + editedPayload

        // Non-mutating UI / navigation actions
        when (type) {
            "OPEN_AUTOFIX" -> {
                onDismissAssistant()
                viewModel.openAutoFixDialog()
                return AiActionExecutionOutcome(true, "Opened ERP Auto-Fix Scanner.")
            }
            "RUN_AI_SELF_HEAL" -> {
                viewModel.runAiSelfHeal(
                    trigger = SelfHealTrigger.AI_DOST,
                    silent = false,
                    retryFailedListeners = true
                )
                return AiActionExecutionOutcome(
                    ok = true,
                    message = "Started AI Self-Heal & Sync Recovery. Review Auto-Fix History or Undo bar if repairs were applied."
                )
            }
            "OPEN_EXPLAIN" -> {
                onDismissAssistant()
                action.destination?.let { viewModel.navigateTo(it, action.subSection) }
                onOpenExplain(action.destination, action.subSection)
                return AiActionExecutionOutcome(true, "Opened Guideline (?) Section Guide.")
            }
            "OPEN_QR_LOOKUP" -> {
                onDismissAssistant()
                onOpenQrLookup()
                return AiActionExecutionOutcome(true, "Opened Universal QR Lookup.")
            }
            "SWITCH_FY" -> {
                val fy = p.str("financialYear", viewModel.selectedFinancialYear.value)
                viewModel.updateFinancialYear(fy)
                return AiActionExecutionOutcome(true, "Switched active Financial Year to FY $fy.")
            }
            "NAVIGATE" -> {
                onDismissAssistant()
                val dest = action.destination ?: ErpDestination.DASHBOARD
                viewModel.navigateTo(dest, action.subSection)
                return AiActionExecutionOutcome(true, "Navigated to ${dest.title}.")
            }
            "OPEN_PR", "OPEN_PRC", "OPEN_OUTSOURCE", "OPEN_QC", "OPEN_MAINTENANCE", "OPEN_SALES" -> {
                viewModel.executeAgentAction(action.copy(payload = p), onDismissAssistant)
                return AiActionExecutionOutcome(true, "Opened pre-filled workspace screen.")
            }
        }

        // Strict global + per-module RBAC guard
        val session = viewModel.session.value
        val (allowed, denyReason) = canExecuteAction(type, session)
        if (!allowed) {
            return AiActionExecutionOutcome(ok = false, message = denyReason)
        }

        // Required-field validation before submitting to Firestore
        val validationError = validatePayload(type, p)
        if (validationError != null) {
            return AiActionExecutionOutcome(ok = false, message = validationError)
        }

        val activeFy = viewModel.selectedFinancialYear.value.ifBlank { FinancialYearHelper.computeIndianFy() }

        return when (type) {
            "CREATE_PURCHASE_INDENT", "CREATE_RFQ_DRAFT", "CREATE_PO_DRAFT" -> {
                val docType = when (type) {
                    "CREATE_RFQ_DRAFT" -> "RFQ"
                    "CREATE_PO_DRAFT" -> "PO"
                    else -> "INDENT"
                }
                val prefix = when (docType) {
                    "RFQ" -> "RFQ"
                    "PO" -> "PO"
                    else -> "IND"
                }
                val docNo = nextDocNo(prefix, viewModel.allPurchaseDocs.value.map { it.docNo }, activeFy)
                val itemName = p.str("itemName", "2\" Class 150 Gate Valve Body")
                val qty = maxOf(1.0, p.dbl("qty", 10.0))
                val rate = maxOf(0.0, p.dbl("rate", 0.0))
                val subTotal = AccountsGstValidation.round2(qty * rate)
                val uom = p.str("uom", "NOS")
                viewModel.savePurchaseDoc(
                    PurchaseDocRecord(
                        docType = docType,
                        docNo = docNo,
                        docDate = todayIso(),
                        deliveryDate = p.str("deliveryDate"),
                        partyName = p.str("partyName"),
                        refNo = "GVPL-DOST",
                        itemName = itemName,
                        uom = uom,
                        orderQty = qty,
                        pendingQty = qty,
                        rate = rate,
                        subTotal = subTotal,
                        netAmount = subTotal,
                        status = "PENDING",
                        lineItemsText = "$itemName x $qty $uom",
                        remark = p.str("remark", "Drafted via GVPL Dost AI Action Card")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = docNo,
                    jumpDestination = ErpDestination.PURCHASE,
                    jumpSubSection = docType,
                    message = "Saved $docType $docNo ($itemName, Qty $qty)."
                )
            }

            "CREATE_ITEM_DRAFT" -> {
                val itemName = p.str("itemName", "New Valve Component")
                val itemCode = p.str("itemCode").ifBlank {
                    nextDocNo("GV", viewModel.items.value.map { it.itemCode }, activeFy)
                }
                val itemTypeRaw = p.str("itemType", "RAW_MATERIAL").uppercase()
                val itemType = if (itemTypeRaw in listOf("FINISH_GOODS", "RAW_MATERIAL", "SEMI_FINISH", "CONSUMABLE", "PACKING_MATERIAL", "PRODUCT_GROUP")) {
                    itemTypeRaw
                } else {
                    "RAW_MATERIAL"
                }
                val rawItem = ItemRecord(
                    itemType = itemType,
                    itemCode = itemCode,
                    itemName = itemName,
                    category = p.str("category", "Valve Components"),
                    groupName = p.str("groupName", "General"),
                    materialGrade = p.str("materialGrade", "CF8M"),
                    uom = p.str("uom", "NOS"),
                    hsnCode = p.str("hsnCode", "84818030"),
                    gstPercent = p.dbl("gstPercent", 18.0),
                    price = p.dbl("price", 0.0),
                    weightKg = p.dbl("weightKg", 0.0),
                    minStockQty = p.dbl("minStockQty", 10.0),
                    stockQty = p.dbl("stockQty", 0.0),
                    remark = p.str("remark", "Created via GVPL Dost AI Action Card")
                )
                val itemValidation = ItemValidation.validateAndNormalizeItem(
                    raw = rawItem,
                    existingItems = viewModel.items.value,
                    lockStockOnEdit = false
                )
                if (!itemValidation.isValid) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = itemValidation.hardErrors.first()
                    )
                }
                val savedItem = itemValidation.normalized
                viewModel.saveItem(savedItem)
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = savedItem.itemCode,
                    jumpDestination = ErpDestination.ITEM_MASTER,
                    message = "Saved Item ${savedItem.itemName} (${savedItem.itemCode}) to Item Master."
                )
            }

            "UPDATE_ITEM_MIN_STOCK" -> {
                val targetName = p.str("itemName")
                val minQty = maxOf(0.0, p.dbl("minStockQty", 10.0))
                val match = viewModel.items.value.firstOrNull {
                    it.itemName.equals(targetName, ignoreCase = true) || it.itemCode.equals(targetName, ignoreCase = true)
                }
                if (match == null) {
                    AiActionExecutionOutcome(
                        ok = false,
                        message = "Item \"$targetName\" not found in Item Master. Edit Item Name to match an existing record."
                    )
                } else {
                    viewModel.saveItem(match.copy(minStockQty = minQty))
                    AiActionExecutionOutcome(
                        ok = true,
                        docNo = match.itemCode.ifBlank { match.itemName },
                        jumpDestination = ErpDestination.ITEM_MASTER,
                        message = "Updated Min Stock for ${match.itemName} to $minQty ${match.uom}."
                    )
                }
            }

            "CREATE_PARTY_DRAFT" -> {
                val companyName = p.str("companyName", "New GVPL Partner")
                val partyTypeRaw = p.str("partyType", "SUPPLIER").uppercase()
                val partyType = if (partyTypeRaw in listOf("CUSTOMER", "LEAD", "SUPPLIER", "VENDOR", "BOTH")) partyTypeRaw else "SUPPLIER"
                val partyCode = p.str("partyCode").ifBlank {
                    nextDocNo("PTY", viewModel.parties.value.map { it.partyCode }, activeFy)
                }
                val gstin = p.str("gstin").uppercase()
                val regType = p.str("registrationType").ifBlank {
                    if (gstin.isNotBlank()) "Registered" else "Unregistered"
                }
                val rawParty = PartyRecord(
                    partyType = partyType,
                    partyCode = partyCode,
                    companyName = companyName,
                    contactPerson = p.str("contactPerson"),
                    mobile = p.str("mobile"),
                    whatsapp = p.str("whatsapp", p.str("mobile")),
                    email = p.str("email"),
                    registrationType = regType,
                    gstin = gstin,
                    creditDays = p.intVal("creditDays", 30),
                    state = p.str("state", "Gujarat"),
                    city = p.str("city", "Rajkot"),
                    address = p.str("address"),
                    vendorProcesses = p.str("vendorProcesses")
                )
                val partyValidation = AccountValidation.validateAndNormalizeParty(
                    raw = rawParty,
                    existingParties = viewModel.parties.value
                )
                if (!partyValidation.isValid) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = partyValidation.hardErrors.first()
                    )
                }
                val savedParty = partyValidation.normalized
                viewModel.saveParty(savedParty)
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = savedParty.partyCode,
                    jumpDestination = ErpDestination.ACCOUNT_MASTER,
                    message = "Saved ${savedParty.partyType} ${savedParty.companyName} (${savedParty.partyCode})."
                )
            }

            "LOG_STORE_GRN", "LOG_RM_ISSUE", "LOG_MANUAL_REJECTION", "LOG_OUT_CHALLAN" -> {
                val txnType = when (type) {
                    "LOG_STORE_GRN" -> "GRN"
                    "LOG_RM_ISSUE" -> "RM_ISSUE"
                    "LOG_MANUAL_REJECTION" -> "MANUAL_REJECTION"
                    else -> "OUT_CHALLAN"
                }
                val prefix = when (txnType) {
                    "GRN" -> "GRN"
                    "RM_ISSUE" -> "ISS"
                    "MANUAL_REJECTION" -> "REJ"
                    else -> "OCH"
                }
                val docNo = nextDocNo(prefix, viewModel.allStoreTxns.value.map { it.docNo }, activeFy)
                val itemName = p.str("itemName", "Raw Material Item")
                val qty = maxOf(0.01, p.dbl("qty", 10.0))
                val location = p.str("location", "Main Store")
                val rack = p.str("rack", "RM A-1")
                val heatBatchNo = p.str("heatBatchNo")
                if (txnType == "RM_ISSUE" || txnType == "OUT_CHALLAN") {
                    val stockError = StoreValidation.validateStoreStockIssue(
                        txnType = txnType,
                        entries = listOf(
                            StoreStockCheckLine(
                                itemName = itemName,
                                qty = qty,
                                location = location,
                                rack = rack,
                                heatBatchNo = heatBatchNo
                            )
                        ),
                        items = viewModel.items.value,
                        storeTxns = viewModel.allStoreTxns.value
                    )
                    if (stockError != null) {
                        return AiActionExecutionOutcome(
                            ok = false,
                            message = stockError
                        )
                    }
                }
                viewModel.saveStoreTxn(
                    StoreTxnRecord(
                        txnType = txnType,
                        docNo = docNo,
                        txnDate = todayIso(),
                        partyName = p.str("partyName"),
                        poNo = p.str("poNo"),
                        prcNo = p.str("prcNo"),
                        challanInvNo = p.str("challanInvNo"),
                        itemName = itemName,
                        itemCategory = p.str("itemCategory", "Raw Material"),
                        uom = p.str("uom", "NOS"),
                        location = location,
                        rack = rack,
                        heatBatchNo = heatBatchNo,
                        qty = qty,
                        acceptedQty = if (txnType == "MANUAL_REJECTION" || txnType == "GRN") 0.0 else qty,
                        rejectedQty = if (txnType == "MANUAL_REJECTION") qty else 0.0,
                        price = p.dbl("price", 0.0),
                        returnable = p.str("returnable").equals("true", ignoreCase = true),
                        issuedTo = p.str("issuedTo", if (txnType == "RM_ISSUE") "Shop Floor" else ""),
                        status = if (txnType == "GRN") "PENDING_INSPECTION" else "COMPLETED",
                        remark = p.str("remark", "Logged via GVPL Dost AI Action Card")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = docNo,
                    jumpDestination = ErpDestination.STORE,
                    jumpSubSection = txnType,
                    message = "Saved Store $txnType $docNo ($itemName, Qty $qty)."
                )
            }

            "PLAN_PRC_ORDER" -> {
                val prcNo = nextDocNo("PRC", viewModel.allPrcs.value.map { it.prcNo }, activeFy)
                val batchNo = p.str("batchNo").ifBlank {
                    nextDocNo("BCH", viewModel.allPrcs.value.map { it.batchNo }, activeFy)
                }
                val productName = p.str("productName", "2\" Class 150 Gate Valve")
                val qty = maxOf(1.0, p.dbl("qty", 10.0))
                val matchedItem = viewModel.items.value.firstOrNull {
                    it.itemName.trim().equals(productName.trim(), ignoreCase = true)
                }
                val normalizedValveCategory = normalizePrcValveCategory(
                    rawCategory = p.str("valveCategory"),
                    itemCategory = matchedItem?.category.orEmpty(),
                    productName = productName
                )
                viewModel.savePrc(
                    PrcRecord(
                        prcNo = prcNo,
                        prcDate = todayIso(),
                        targetDate = p.str("targetDate", todayIso()),
                        customerName = p.str("customerName", "SELF"),
                        soNo = p.str("soNo"),
                        productName = productName,
                        valveCategory = normalizedValveCategory,
                        batchNo = batchNo,
                        heatNo = p.str("heatNo"),
                        qty = qty,
                        stageStockQty = qty,
                        status = "PLANNING",
                        instruction = p.str("instruction", "Planned via GVPL Dost AI")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = prcNo,
                    jumpDestination = ErpDestination.PRODUCTION,
                    jumpSubSection = "SOP_DESK",
                    message = "Planned PRC $prcNo for $productName (Qty $qty)."
                )
            }

            "LOG_PRODUCTION_STAGE" -> {
                val prcNo = p.str("prcNo")
                val match = viewModel.prcs.value.firstOrNull { it.prcNo.equals(prcNo, ignoreCase = true) }
                if (match == null) {
                    AiActionExecutionOutcome(
                        ok = false,
                        message = "PRC \"$prcNo\" not found in active FY. Edit PRC No to match an existing order."
                    )
                } else {
                    val stageName = p.str("stageName", match.currentStage)
                    val acc = maxOf(0.0, p.dbl("acceptedQty", match.qty))
                    val rej = maxOf(0.0, p.dbl("rejectedQty", 0.0))
                    viewModel.recordStageLogAndAdvance(
                        prc = match,
                        actionType = "ACCEPT",
                        acceptedQty = acc,
                        rejectedQty = rej,
                        nextStage = stageName,
                        operatorName = p.str("operatorName", "Operator"),
                        machineName = p.str("machineName", "CNC-01"),
                        remark = p.str("remark", "Logged via GVPL Dost AI"),
                        stageNameOverride = stageName
                    )
                    AiActionExecutionOutcome(
                        ok = true,
                        docNo = match.prcNo,
                        jumpDestination = ErpDestination.PRODUCTION,
                        message = "Logged $stageName on ${match.prcNo} (OK=$acc, Rej=$rej)."
                    )
                }
            }

            "CREATE_OUTSOURCE_CHALLAN" -> {
                val challanNo = nextDocNo("OCH", viewModel.allOutsourceChallans.value.map { it.challanNo }, activeFy)
                val qty = maxOf(1.0, p.dbl("challanQty", 10.0))
                val vendorName = p.str("vendorName", "Jobwork Vendor")
                viewModel.saveOutsourceChallan(
                    OutsourceChallanRecord(
                        challanNo = challanNo,
                        challanDate = todayIso(),
                        deliveryDate = todayIso(),
                        vendorName = vendorName,
                        prcNo = p.str("prcNo"),
                        productName = p.str("productName", "Valve Body"),
                        processName = p.str("processName", "VMC Machining"),
                        batchNo = p.str("batchNo"),
                        challanQty = qty,
                        pendingQty = qty,
                        rate = p.dbl("rate", 0.0),
                        status = "PENDING",
                        remark = p.str("remark", "Created via GVPL Dost AI")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = challanNo,
                    jumpDestination = ErpDestination.PRODUCTION,
                    jumpSubSection = "OUTSOURCE",
                    message = "Created Outsource Challan $challanNo for $vendorName."
                )
            }

            "LOG_QC_INSPECTION", "LOG_HYDRO_TEST" -> {
                val isHydro = type == "LOG_HYDRO_TEST"
                val reportNo = nextDocNo(
                    if (isHydro) "HYD" else "QC",
                    viewModel.allQcRecords.value.map { it.reportNo },
                    activeFy
                )
                val rawProductName = p.str("productName")
                if (rawProductName.isBlank()) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = "Item / Product name is required. Select a valid item from Item Master before saving QC."
                    )
                }
                val matchedItem = viewModel.items.value.firstOrNull {
                    it.itemName.trim().equals(rawProductName, ignoreCase = true) ||
                        it.itemCode.trim().equals(rawProductName, ignoreCase = true) ||
                        it.id == rawProductName
                } ?: return AiActionExecutionOutcome(
                    ok = false,
                    message = "Item \"$rawProductName\" was not found in Item Master. Select an exact Item Master record before saving QC."
                )

                val productName = matchedItem.itemName
                val uom = matchedItem.uom.ifBlank { "NOS" }
                val insp = p.dbl("inspectedQty", 0.0)
                val acc = p.dbl("acceptedQty", insp)
                val rej = p.dbl("rejectedQty", 0.0)
                val shortQty = p.dbl("shortQty", 0.0)

                if (!insp.isFinite() || insp <= 0.0) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = "Inspected Qty must be greater than 0 $uom."
                    )
                }
                if (acc < 0.0 || rej < 0.0 || shortQty < 0.0) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = "Accepted, Rejected, and Short quantities cannot be negative."
                    )
                }

                val rawCat = p.str("testCategory", if (isHydro) "HYDRO_PNEUMATIC" else "LINE_INSPECTION").uppercase(Locale.US)
                val normalizedCategory = when {
                    isHydro || rawCat == "HYDROSTATIC_TEST" || rawCat == "HYDRO" || rawCat == "HYDRO_PNEUMATIC" -> "HYDRO_PNEUMATIC"
                    rawCat == "LINE_QC" || rawCat == "LINE_INSPECTION" -> "LINE_INSPECTION"
                    rawCat in setOf("INWARD_QC", "FINAL_INSPECTION", "NDT", "TP_QC", "REJECTION_REVIEW", "PDI", "SAR", "IPR", "VENDOR_INSPECTION", "GAUGE_STOCK", "QC_CHALLAN") -> rawCat
                    else -> "LINE_INSPECTION"
                }
                val qtySum = if (normalizedCategory == "INWARD_QC") acc + rej + shortQty else acc + rej
                if (abs(qtySum - insp) > 0.001) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = if (normalizedCategory == "INWARD_QC") {
                            "Accepted ($acc) + Rejected ($rej) + Short ($shortQty) must equal Inspected Qty ($insp)."
                        } else {
                            "Accepted ($acc) + Rejected ($rej) must equal Inspected Qty ($insp)."
                        }
                    )
                }

                val qcModule = when (normalizedCategory) {
                    "FINAL_INSPECTION" -> "FINAL_INSPECTION"
                    "INWARD_QC" -> "INWARD_QC"
                    "HYDRO_PNEUMATIC", "NDT" -> "HYDRO_NDT"
                    "TP_QC", "VENDOR_INSPECTION", "PDI", "REJECTION_REVIEW" -> normalizedCategory
                    else -> "LINE_QC"
                }

                val prcNo = p.str("prcNo")
                val grnNo = p.str("grnNo").ifBlank { p.str("refDocNo") }
                val prcList = viewModel.allPrcs.value
                val txnList = viewModel.allStoreTxns.value
                val existingQc = viewModel.allQcRecords.value

                val matchedPrc = prcNo.takeIf { it.isNotBlank() }?.let { no ->
                    prcList.firstOrNull { it.prcNo.trim().equals(no, ignoreCase = true) }
                }
                val matchedGrn = grnNo.takeIf { it.isNotBlank() }?.let { no ->
                    txnList.firstOrNull { it.docNo.trim().equals(no, ignoreCase = true) }
                }

                val maxInspectable = when {
                    normalizedCategory == "INWARD_QC" && matchedGrn != null -> {
                        val alreadyInspected = existingQc
                            .filter {
                                it.refDocNo.trim().equals(grnNo, ignoreCase = true) &&
                                    it.productName.trim().equals(productName, ignoreCase = true)
                            }
                            .sumOf { it.inspectedQty }
                        (matchedGrn.qty - alreadyInspected).coerceAtLeast(0.0)
                    }
                    matchedPrc != null -> {
                        val alreadyInspectedPrc = existingQc
                            .filter {
                                it.prcNo.trim().equals(matchedPrc.prcNo.trim(), ignoreCase = true) &&
                                    it.productName.trim().equals(productName, ignoreCase = true) &&
                                    (it.qcModule.equals(qcModule, ignoreCase = true) ||
                                        it.testCategory.equals(normalizedCategory, ignoreCase = true))
                            }
                            .sumOf { it.inspectedQty }
                        val baseMax = maxOf(0.0, matchedPrc.pendingQcQty, matchedPrc.completedQty, matchedPrc.qty)
                        (baseMax - alreadyInspectedPrc).coerceAtLeast(0.0)
                    }
                    else -> {
                        val itemStock = matchedItem.stockQty.coerceAtLeast(0.0)
                        val pendingPrcSum = prcList
                            .filter {
                                it.productName.trim().equals(productName, ignoreCase = true) &&
                                    !it.status.equals("CANCELLED", ignoreCase = true)
                            }
                            .sumOf { if (it.pendingQcQty > 0.0) it.pendingQcQty else it.completedQty.coerceAtLeast(0.0) }
                        val pendingGrnSum = txnList
                            .filter {
                                it.txnType.uppercase(Locale.US).contains("GRN") &&
                                    it.itemName.trim().equals(productName, ignoreCase = true) &&
                                    !it.status.equals("CANCELLED", ignoreCase = true)
                            }
                            .sumOf { it.qty.coerceAtLeast(0.0) }
                        maxOf(itemStock, pendingPrcSum, pendingGrnSum)
                    }
                }

                if (insp > maxInspectable + 0.001) {
                    val docCtx = when {
                        matchedGrn != null -> "GRN ${matchedGrn.docNo}"
                        matchedPrc != null -> "PRC ${matchedPrc.prcNo}"
                        else -> "this item"
                    }
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = "Cannot inspect $insp $uom — available/pending stock for $docCtx ($productName) is only $maxInspectable $uom."
                    )
                }

                val defaultRes = if (acc <= 0.0 && rej > 0.0) "FAIL" else "PASS"
                val resultRaw = p.str("result", defaultRes).uppercase(Locale.US)
                val res = if (resultRaw in listOf("PASS", "FAIL", "PENDING", "HOLD")) resultRaw else defaultRes
                val (subSec, ctaLabel) = when (qcModule) {
                    "FINAL_INSPECTION" -> "FINAL_INSPECTION" to "Open Quality - Final Inspection"
                    "INWARD_QC" -> "INWARD_QC" to "Open Quality - Inward QC"
                    "HYDRO_NDT" -> "HYDRO_NDT" to "Open Quality - Hydro & NDT"
                    "PDI" -> "PDI" to "Open Quality - PDI"
                    "REJECTION_REVIEW" -> "REJECTION_REVIEW" to "Open Quality - Rejection Review"
                    else -> "FINAL_INSPECTION" to "Open Quality - Final Inspection"
                }
                val defaultInspector = viewModel.signedInEmail.substringBefore("@").ifBlank { "GVPL QC Engineer" }
                val inspectorName = p.str("inspectorName", defaultInspector)
                val safeRemarks = p.str("remarks", "Logged via GVPL Dost AI").take(500)
                val shell = p.dbl("shellPressureBar", if (isHydro) 30.0 else 0.0).coerceIn(0.0, 2000.0)
                val seat = p.dbl("seatPressureBar", if (isHydro) 22.0 else 0.0).coerceIn(0.0, 2000.0)
                val pneu = p.dbl("pneumaticPressureBar", 0.0).coerceIn(0.0, 500.0)
                val holdSec = p.intVal("holdTimeSec", if (isHydro) 60 else 0).coerceIn(0, 86400)
                val detailsJson = when {
                    normalizedCategory == "INWARD_QC" && shortQty > 0.0 -> JSONObject().apply {
                        put("shortQty", shortQty)
                        matchedGrn?.id?.takeIf { it.isNotBlank() }?.let { put("grnId", it) }
                    }.toString()
                    matchedGrn?.id?.isNotBlank() == true -> JSONObject().put("grnId", matchedGrn.id).toString()
                    else -> ""
                }

                viewModel.saveQcRecord(
                    QcRecord(
                        reportNo = reportNo,
                        inspectionDate = todayIso(),
                        prcNo = matchedPrc?.prcNo ?: prcNo,
                        refDocNo = matchedGrn?.docNo ?: grnNo.ifBlank { matchedPrc?.prcNo ?: prcNo },
                        batchNo = p.str("batchNo", matchedPrc?.batchNo.orEmpty()),
                        heatNo = p.str("heatNo", matchedPrc?.heatNo.orEmpty().ifBlank { matchedGrn?.heatBatchNo.orEmpty() }),
                        productName = productName,
                        customerName = p.str("customerName"),
                        testCategory = normalizedCategory,
                        testMethod = if (isHydro || normalizedCategory == "HYDRO_PNEUMATIC") "API 598 Hydrostatic" else "Visual & Dimensional",
                        standardSpec = if (isHydro || normalizedCategory == "HYDRO_PNEUMATIC") "API 598 / ASME B16.34" else "GVPL QAP",
                        shellPressureBar = shell,
                        seatPressureBar = seat,
                        pneumaticPressureBar = pneu,
                        holdTimeSec = holdSec,
                        inspectedQty = insp,
                        acceptedQty = acc,
                        rejectedQty = rej,
                        inspectorName = inspectorName,
                        result = res,
                        remarks = safeRemarks,
                        qcModule = qcModule,
                        subStatus = if (res == "PASS" || res == "FAIL") "COMPLETED" else "INPROGRESS",
                        detailsJson = detailsJson
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = reportNo,
                    jumpDestination = ErpDestination.QUALITY_NDT,
                    jumpSubSection = subSec,
                    ctaLabel = ctaLabel,
                    message = "Saved ${if (normalizedCategory == "HYDRO_PNEUMATIC") "Hydro Test" else "QC Report"} $reportNo ($productName, $res)."
                )
            }

            "LOG_MACHINE_BREAKDOWN", "SCHEDULE_PM_TASK" -> {
                val isPm = type == "SCHEDULE_PM_TASK"
                val logNo = nextDocNo(
                    if (isPm) "PM" else "MNT",
                    viewModel.allMachineDowntime.value.map { it.logNo },
                    activeFy
                )
                val machineName = p.str("machineName", "CNC-01")
                val catRaw = p.str("category", if (isPm) "PREVENTIVE" else "MECHANICAL").uppercase()
                val category = if (catRaw in listOf("MECHANICAL", "ELECTRICAL", "TOOLING", "POWER", "PREVENTIVE")) catRaw else "MECHANICAL"
                viewModel.saveMachineDowntime(
                    MachineDowntimeRecord(
                        logNo = logNo,
                        logDate = todayIso(),
                        machineName = machineName,
                        department = p.str("department", "Machine Shop"),
                        category = category,
                        startTime = "09:00",
                        downtimeMinutes = if (isPm) 0 else maxOf(0, p.intVal("downtimeMinutes", 30)),
                        reportedBy = "GVPL Dost AI",
                        rootCause = if (isPm) "" else p.str("rootCause", "Breakdown reported"),
                        status = "OPEN",
                        recordType = if (isPm) "PM_PLAN" else "BREAKDOWN",
                        activityName = if (isPm) p.str("activityName", "Monthly Spindle & Lube Check") else "",
                        frequency = if (isPm) p.str("frequency", "Monthly") else "",
                        dueDate = if (isPm) p.str("dueDate", todayIso()) else "",
                        workflowStage = if (isPm) "PLANNED" else "",
                        assignedTo = p.str("assignedTo"),
                        remark = p.str("remark", "Logged via GVPL Dost AI")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = logNo,
                    jumpDestination = ErpDestination.MAINTENANCE,
                    message = "Saved ${if (isPm) "PM Schedule" else "Breakdown"} $logNo for $machineName."
                )
            }

            "CREATE_SALES_ENQUIRY", "CREATE_QUOTATION_DRAFT" -> {
                val isQuote = type == "CREATE_QUOTATION_DRAFT"
                val docType = if (isQuote) "QUOTATION" else "ENQUIRY"
                val docNo = nextDocNo(
                    if (isQuote) "SQ" else "SE",
                    viewModel.allSalesDocs.value.map { it.docNo },
                    activeFy
                )
                val customerName = p.str("customerName", "Valued Customer")
                val itemSummary = p.str("itemSummary", "Industrial Valve Requirement")
                val qty = maxOf(1.0, p.dbl("qty", 1.0))
                val rawNet = maxOf(0.0, p.dbl("netAmount", 0.0))
                val explicitPrice = maxOf(0.0, p.dbl("price", p.dbl("rate", 0.0)))
                val unitPrice = if (rawNet > 0.0) {
                    AccountsGstValidation.round2(rawNet / qty)
                } else {
                    AccountsGstValidation.round2(explicitPrice)
                }
                val resolvedNet = if (rawNet > 0.0) {
                    AccountsGstValidation.round2(rawNet)
                } else {
                    AccountsGstValidation.round2(qty * unitPrice)
                }
                val lineUom = p.str("uom", "NOS")
                val lineGst = p.dbl("gstPercent", 18.0).coerceIn(0.0, 100.0)
                val serializedItemsJson = JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("itemName", itemSummary)
                            put("qty", qty)
                            put("price", unitPrice)
                            put("gstPercent", lineGst)
                            put("uom", lineUom)
                        }
                    )
                }.toString()
                viewModel.saveSalesDoc(
                    SalesDocRecord(
                        docType = docType,
                        docNo = docNo,
                        docDate = todayIso(),
                        customerName = customerName,
                        gstType = if (p.str("gstType", "LOCAL").equals("INTERSTATE", true)) "INTERSTATE" else "LOCAL",
                        refNo = "GVPL-DOST",
                        refDate = todayIso(),
                        deliveryDate = p.str("deliveryDate"),
                        itemsJson = serializedItemsJson,
                        subTotal = resolvedNet,
                        netAmount = resolvedNet,
                        remark = itemSummary
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = docNo,
                    jumpDestination = ErpDestination.SALES,
                    message = "Created $docType $docNo for $customerName."
                )
            }

            "LOG_CRM_FOLLOWUP", "LOG_WARRANTY_TICKET" -> {
                val isWarranty = type == "LOG_WARRANTY_TICKET"
                val docNo = nextDocNo(
                    if (isWarranty) "SRV" else "CRM",
                    viewModel.crmServiceRecords.value.map { it.docNo },
                    activeFy
                )
                val customerName = p.str("customerName", "Customer")
                viewModel.saveCrmServiceRecord(
                    CrmServiceRecord(
                        recordType = if (isWarranty) "WARRANTY_SERVICE" else "CRM_FOLLOWUP",
                        docNo = docNo,
                        customerName = customerName,
                        contactPerson = p.str("contactPerson"),
                        phone = p.str("phone"),
                        valveSerialNo = p.str("valveSerialNo"),
                        productName = p.str("productName"),
                        stage = p.str("stage", if (isWarranty) "SERVICE_OPEN" else "LEAD"),
                        expectedValue = p.dbl("expectedValue", 0.0),
                        followUpDate = p.str("followUpDate", todayIso()),
                        lastContactDate = todayIso(),
                        serviceType = if (isWarranty) p.str("serviceType", "SITE_SERVICE") else "",
                        assignedTo = p.str("assignedTo"),
                        status = "OPEN",
                        remark = p.str("remark", "Logged via GVPL Dost AI")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = docNo,
                    jumpDestination = ErpDestination.SALES,
                    message = "Saved ${if (isWarranty) "Warranty Ticket" else "CRM Follow-Up"} $docNo."
                )
            }

            "LOG_SHIFT_ATTENDANCE" -> {
                val empName = p.str("employeeName", "Operator")
                val statusRaw = p.str("status", "PRESENT").uppercase()
                val status = if (statusRaw in listOf("PRESENT", "LATE", "HALF_DAY", "ABSENT", "OVERTIME")) statusRaw else "PRESENT"
                viewModel.saveShiftAttendance(
                    ShiftAttendanceRecord(
                        attendanceDate = todayIso(),
                        empCode = p.str("empCode"),
                        employeeName = empName,
                        department = p.str("department", "Production"),
                        shift = p.str("shift", "Day Shift"),
                        overtimeHours = maxOf(0.0, p.dbl("overtimeHours", 0.0)),
                        machineName = p.str("machineName"),
                        status = status,
                        remark = p.str("remark", "Logged via GVPL Dost AI")
                    )
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = empName,
                    jumpDestination = ErpDestination.OPERATIONS_LOG,
                    message = "Marked $empName as $status."
                )
            }

            "CREATE_FINANCE_VOUCHER_DRAFT" -> {
                val vType = p.str("voucherType", "PAYMENT").uppercase(Locale.US)
                val voucherNo = AccountsGstValidation.nextVoucherDocNo(
                    voucherType = vType,
                    fy = activeFy,
                    existingVouchers = viewModel.allFinanceVouchers.value
                )
                val amt = AccountsGstValidation.round2(p.dbl("amount", 0.0))
                val voucher = FinanceVoucherRecord(
                    voucherType = vType,
                    voucherNo = voucherNo,
                    voucherDate = todayIso(),
                    partyName = p.str("partyName", "Factory Expense"),
                    paymentMode = p.str("paymentMode", "BANK"),
                    refDocNo = p.str("refDocNo", "GVPL-DOST"),
                    subTotal = amt,
                    netAmount = amt,
                    balanceAmount = amt,
                    status = "UNPAID",
                    remark = p.str("narration", "Drafted via GVPL Dost AI")
                )
                val vCheck = AccountsGstValidation.validateVoucher(
                    voucher = voucher,
                    existingVouchers = viewModel.allFinanceVouchers.value,
                    purchaseDocs = viewModel.allPurchaseDocs.value,
                    storeTxns = viewModel.allStoreTxns.value,
                    isAdmin = session.isAdmin,
                    strictThreeWay = (vType == "PURCHASE_BILL")
                )
                if (!vCheck.isValid) {
                    return AiActionExecutionOutcome(
                        ok = false,
                        message = vCheck.hardErrors.first()
                    )
                }
                viewModel.saveFinanceVoucher(voucher)
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = voucherNo,
                    jumpDestination = ErpDestination.ACCOUNTS_BILLING,
                    message = "Saved Finance Voucher $voucherNo (INR $amt)."
                )
            }

            "SEND_TEAM_CHAT_MESSAGE" -> {
                val rawChan = p.str("channel", "GENERAL").uppercase()
                val channel = if (rawChan in listOf("GENERAL", "PRODUCTION", "QUALITY", "DISPATCH")) rawChan else "GENERAL"
                val priority = if (p.str("priority", "NORMAL").equals("URGENT", true)) "URGENT" else "NORMAL"
                val text = p.str("messageText", "GVPL Dost Update")
                viewModel.sendTeamMessage(
                    channel = channel,
                    recipientUid = "",
                    recipientName = "",
                    messageText = text,
                    priority = priority
                )
                AiActionExecutionOutcome(
                    ok = true,
                    docNo = "#$channel",
                    jumpDestination = ErpDestination.TEAM_CHAT,
                    message = "Posted message to #$channel Team Chat."
                )
            }

            else -> AiActionExecutionOutcome(
                ok = false,
                message = "Unsupported action type \"$type\"."
            )
        }
    }
}
