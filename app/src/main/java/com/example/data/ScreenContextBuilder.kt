package com.example.data

import java.text.DecimalFormat

data class ScreenAnomalyTip(
    val id: String,
    val title: String,
    val fixPrompt: String
)

data class ScreenContextSnapshot(
    val screenKey: String,
    val screenTitle: String,
    val subTabLabel: String,
    val contextText: String,
    val quickPrompts: List<String>,
    val anomalyTips: List<ScreenAnomalyTip> = emptyList()
)

object ScreenContextBuilder {

    fun build(
        destination: ErpDestination,
        financialYear: String,
        companyInfo: CompanyInfo,
        subSectionHint: String,
        searchHint: String,
        extraSummaryHint: String,
        items: List<ItemRecord>,
        parties: List<PartyRecord>,
        configMasters: List<ConfigMasterRecord>,
        employees: List<EmployeeRecord>,
        members: List<WorkspaceMember>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        prcs: List<PrcRecord>,
        processLogs: List<ProcessLogRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        qcRecords: List<QcRecord>,
        salesDocs: List<SalesDocRecord>,
        dispatches: List<DispatchRecord>,
        shiftAttendance: List<ShiftAttendanceRecord>,
        machineDowntime: List<MachineDowntimeRecord>,
        diagnostics: List<DiagnosticIssue>,
        smartAlerts: List<ErpSmartAlert>
    ): ScreenContextSnapshot {
        val cleanSub = subSectionHint.trim()
        val screenTitle = if (cleanSub.isNotEmpty()) "${destination.title} ($cleanSub)" else destination.title
        val screenKey = "${destination.name}:${cleanSub.ifEmpty { "MAIN" }}:$financialYear"
        val fmt = DecimalFormat("#,##0.00")

        val sections = mutableListOf<String>()
        sections += "ACTIVE SCREEN: $screenTitle"
        sections += "MODULE: ${destination.name} | ACTIVE TAB/SUB-SECTION: ${cleanSub.ifEmpty { "Primary View" }} | ACTIVE FY: $financialYear"

        val guide = AiKnowledgeCatalog.resolveGuide(destination, cleanSub)
        sections += "ACTIVE SCREEN GUIDE:\nWhat it does: ${guide.whatItDoes}\nKey Fields: ${guide.keyFields.joinToString("; ") { "${it.label}: ${it.meaning}" }}"

        if (searchHint.isNotBlank()) {
            sections += "ACTIVE SEARCH / FILTER QUERY: \"${searchHint.trim()}\""
        }
        if (extraSummaryHint.isNotBlank()) {
            sections += "ON-SCREEN VISIBLE SUMMARY:\n${extraSummaryHint.trim().take(2400)}"
        }
        sections += "COMPANY: ${companyInfo.companyName} (${companyInfo.city}, ${companyInfo.state})"

        when (destination) {
            ErpDestination.DASHBOARD -> {
                val lowStock = items.filter { it.minStockQty > 0.0 && it.stockQty < it.minStockQty }
                val shortages = items.filter { it.netShortage > 0.0 }
                val openPrcs = prcs.filter { it.status !in listOf("COMPLETED", "SHORT_CLOSED") }
                val openPos = purchaseDocs.filter { it.docType == "PO" && it.status !in listOf("COMPLETED", "CLOSED") }
                val openSales = salesDocs.filter { it.docType == "SALES_ORDER" && it.status !in listOf("COMPLETED", "CANCELLED") }
                sections += "DASHBOARD KPIS: Items=${items.size}, LowStock=${lowStock.size}, NetShortages=${shortages.size}, OpenPOs=${openPos.size}, ActivePRCs=${openPrcs.size}, OpenSalesOrders=${openSales.size}, OpenOutsource=${outsourceChallans.count { it.status == "PENDING" }}, SmartAlerts=${smartAlerts.size}, Diagnostics=${diagnostics.size}"
                val topShort = (shortages + lowStock).distinctBy { it.id }.take(12).joinToString(" | ") {
                    "${it.itemName} (Stock=${it.stockQty}, Min=${it.minStockQty}, Shortage=${it.netShortage} ${it.uom})"
                }
                sections += "TOP LOW STOCK / SHORTAGE ITEMS: ${topShort.ifBlank { "None" }}"
            }

            ErpDestination.ITEM_MASTER -> {
                val sample = items.take(20).joinToString("\n") {
                    "${it.itemCode.ifBlank { "-" }} | ${it.itemName} | Type=${it.itemType} | Stock=${it.stockQty} ${it.uom} | Min=${it.minStockQty} | PO=${it.poQty} | WIP=${it.wipQty} | Demand=${it.demandQty} | Shortage=${it.netShortage}"
                }
                val missing = items.filter { it.itemCode.isBlank() || it.hsnCode.isBlank() || it.materialGrade.isBlank() }.take(10)
                sections += "ITEM MASTER (${items.size} items, ${configMasters.size} config masters):\n${sample.ifBlank { "No items" }}"
                sections += "ITEMS MISSING CODE/HSN/GRADE (${missing.size}): ${missing.joinToString(", ") { it.itemName }.ifBlank { "None" }}"
            }

            ErpDestination.PURCHASE -> {
                val scoped = when {
                    cleanSub.contains("INDENT", true) -> purchaseDocs.filter { it.docType == "INDENT" }
                    cleanSub.contains("RFQ", true) -> purchaseDocs.filter { it.docType == "RFQ" }
                    cleanSub.contains("PO", true) -> purchaseDocs.filter { it.docType == "PO" }
                    else -> purchaseDocs
                }
                val lines = scoped.take(20).joinToString("\n") {
                    "${it.docNo} (${it.docType}) | ${it.docDate} | ${it.partyName.ifBlank { "No Vendor" }} | Item=${it.itemName} | Ord=${it.orderQty} Rec=${it.receiveQty} Pend=${it.pendingQty} | Net=INR ${fmt.format(it.netAmount)} | Status=${it.status}"
                }
                sections += "PURCHASE DOCS (${scoped.size} in scope of ${purchaseDocs.size} total):\n${lines.ifBlank { "None" }}"
            }

            ErpDestination.STORE -> {
                val lowStock = items.filter { it.minStockQty > 0.0 && it.stockQty <= it.minStockQty }
                val lines = storeTxns.take(20).joinToString("\n") {
                    "${it.docNo} (${it.txnType}) | ${it.txnDate} | ${it.itemName} | Qty=${it.qty} ${it.uom} | Acc=${it.acceptedQty} Rej=${it.rejectedQty} | Status=${it.status} | Loc=${it.location}"
                }
                sections += "STORE TRANSACTIONS (${storeTxns.size} in FY $financialYear):\n${lines.ifBlank { "None" }}"
                sections += "LOW/CRITICAL STOCK (${lowStock.size}): ${lowStock.take(12).joinToString(", ") { "${it.itemName} (${it.stockQty}/${it.minStockQty})" }.ifBlank { "None" }}"
            }

            ErpDestination.PRODUCTION, ErpDestination.OUTSOURCE -> {
                val prcLines = prcs.take(18).joinToString("\n") {
                    "${it.prcNo} (${it.status}) | ${it.productName} | Cust=${it.customerName} | Stage=${it.currentStage} | Qty=${it.completedQty}/${it.qty} (Rej=${it.rejectedQty}, PendQC=${it.pendingQcQty}) | Target=${it.targetDate}"
                }
                val outLines = outsourceChallans.take(12).joinToString(" | ") {
                    "${it.challanNo} ${it.vendorName} (${it.processName}) Pend=${it.pendingQty}/${it.challanQty} [${it.status}]"
                }
                sections += "PRODUCTION ORDERS (${prcs.size} PRCs) | PROCESS LOGS (${processLogs.size}):\n${prcLines.ifBlank { "None" }}"
                sections += "OUTSOURCE CHALLANS (${outsourceChallans.size}): ${outLines.ifBlank { "None" }}"
            }

            ErpDestination.QUALITY_NDT -> {
                val pendingGrnQc = storeTxns.count { it.txnType == "GRN" && !it.status.equals("COMPLETED", true) && !it.status.equals("QC_DONE", true) }
                val firPending = prcs.count { it.pendingQcQty > 0.0 }
                val qcLines = qcRecords.take(18).joinToString("\n") {
                    "${it.reportNo} (${it.qcModule}) | ${it.inspectionDate} | ${it.productName} | PRC/Ref=${it.prcNo.ifBlank { it.refDocNo }} | Insp=${it.inspectedQty} Acc=${it.acceptedQty} Rej=${it.rejectedQty} | Result=${it.result} (${it.subStatus.ifBlank { "-" }})"
                }
                sections += "QUALITY & NDT (${qcRecords.size} reports, PendingGRN_QC=$pendingGrnQc, PendingFIR_PRCs=$firPending):\n${qcLines.ifBlank { "None" }}"
            }

            ErpDestination.SALES, ErpDestination.PACKING_DISPATCH -> {
                val salesLines = salesDocs.take(16).joinToString("\n") {
                    "${it.docNo} (${it.docType}) | ${it.docDate} | ${it.customerName} | Status=${it.status} | Feasible=${it.feasibleStatus} | Net=${it.currency} ${fmt.format(it.netAmount)} | Due=${it.deliveryDate.ifBlank { "-" }}"
                }
                val dispatchLines = dispatches.take(12).joinToString(" | ") {
                    "${it.dispatchNo} (${it.recordType}) | ${it.customerName} | Qty=${it.totalQty} Boxes=${it.boxCount} | SO=${it.soNo.ifBlank { "-" }} | Status=${it.status}"
                }
                sections += "SALES & DISPATCH (${salesDocs.size} SalesDocs, ${dispatches.size} Packing/DC):\n${salesLines.ifBlank { "None" }}"
                sections += "DISPATCH / PACKING: ${dispatchLines.ifBlank { "None" }}"
            }

            ErpDestination.NPD -> {
                val enquiries = salesDocs.filter { it.docType.equals("ENQUIRY", true) }
                val npdItems = items.filter { it.enquiryStatus.equals("NEW_ENQUIRY", true) }
                val lines = enquiries.take(18).joinToString("\n") { e ->
                    val samplePrc = prcs.firstOrNull { p -> p.soNo == e.docNo || p.remark.contains(e.docNo, true) }
                    "${e.docNo} | ${e.docDate} | ${e.customerName} | Feasible=${e.feasibleStatus} | SamplePrc=${samplePrc?.let { "${it.prcNo} (${it.status})" } ?: "NONE"} | Status=${e.status}"
                }
                sections += "NPD MODULE (${enquiries.size} Enquiries, ${npdItems.size} New Enquiry Items):\n${lines.ifBlank { "None" }}"
            }

            ErpDestination.MAINTENANCE -> {
                val lines = machineDowntime.take(18).joinToString("\n") {
                    "${it.logNo} (${it.recordType.ifBlank { "BREAKDOWN" }}) | ${it.machineName} | Activity/Cause=${it.activityName.ifBlank { it.rootCause }.ifBlank { "-" }} | Downtime=${it.downtimeMinutes} min | Due=${it.dueDate.ifBlank { "-" }} | Status=${it.status}"
                }
                sections += "MAINTENANCE & PM (${machineDowntime.size} logs):\n${lines.ifBlank { "None" }}"
            }

            ErpDestination.OPERATIONS_LOG -> {
                val attLines = shiftAttendance.take(10).joinToString("\n") {
                    "${it.attendanceDate} | ${it.employeeName} | ${it.shift} | ${it.department} | OT=${it.overtimeHours}h | ${it.status}"
                }
                val dtLines = machineDowntime.take(10).joinToString("\n") {
                    "${it.logNo} | ${it.logDate} | ${it.machineName} | ${it.downtimeMinutes}m | ${it.rootCause} | ${it.status}"
                }
                sections += "OPERATIONS LOG (Attendance=${shiftAttendance.size}, Downtime=${machineDowntime.size}):\n${attLines}\n${dtLines}"
            }

            ErpDestination.ALERTS_CENTER -> {
                val lines = smartAlerts.take(20).joinToString("\n") {
                    "[${it.severity}] ${it.category} — ${it.title}: ${it.message}"
                }
                sections += "SMART ALERTS (${smartAlerts.size}):\n${lines.ifBlank { "None" }}"
            }

            ErpDestination.ACCOUNT_MASTER -> {
                val lines = parties.take(18).joinToString("\n") {
                    "${it.partyType} | ${it.companyName} | ${it.city}, ${it.state} | GSTIN=${it.gstin.ifBlank { "MISSING" }} | Phone=${it.mobile.ifBlank { "-" }}"
                }
                sections += "ACCOUNT MASTER (${parties.size} parties):\n${lines.ifBlank { "None" }}"
            }

            ErpDestination.USER_MASTER -> {
                val memLines = members.take(15).joinToString("\n") {
                    "${it.displayName} (${it.email}) | Role=${it.role} | Dept=${it.department.ifBlank { "-" }} | Online=${it.online}"
                }
                val empNames = employees.take(12).joinToString(", ") { "${it.empCode} ${it.name} (${it.designation})" }
                sections += "USER MASTER (${members.size} cloud members, ${employees.size} employees):\n$memLines\nEMPLOYEES: $empNames"
            }

            else -> {
                sections += "WORKSPACE OVERVIEW: Items=${items.size}, Parties=${parties.size}, PurchaseDocs=${purchaseDocs.size}, StoreTxns=${storeTxns.size}, PRCs=${prcs.size}, QC=${qcRecords.size}, SalesDocs=${salesDocs.size}, Dispatches=${dispatches.size}"
            }
        }

        if (diagnostics.isNotEmpty()) {
            val diagText = diagnostics.take(8).joinToString("\n") {
                "- [${it.severity}] ${it.title}: ${it.beforeSummary} -> ${it.afterSummary}"
            }
            sections += "ACTIVE DIAGNOSTIC WARNINGS (${diagnostics.size}):\n$diagText"
        }

        if (smartAlerts.isNotEmpty() && destination != ErpDestination.ALERTS_CENTER) {
            val alertText = smartAlerts.take(6).joinToString("\n") {
                "- [${it.severity}] ${it.title}: ${it.message}"
            }
            sections += "TOP SMART ALERTS (${smartAlerts.size}):\n$alertText"
        }

        val anomalyTips = detectAnomalies(destination, items, parties, purchaseDocs, storeTxns, prcs, qcRecords, machineDowntime, diagnostics)

        return ScreenContextSnapshot(
            screenKey = screenKey,
            screenTitle = screenTitle,
            subTabLabel = cleanSub,
            contextText = sections.joinToString("\n\n"),
            quickPrompts = quickPromptsFor(destination, screenTitle),
            anomalyTips = anomalyTips
        )
    }

    private fun detectAnomalies(
        dest: ErpDestination,
        items: List<ItemRecord>,
        parties: List<PartyRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        machineDowntime: List<MachineDowntimeRecord>,
        diagnostics: List<DiagnosticIssue>
    ): List<ScreenAnomalyTip> {
        val tips = mutableListOf<ScreenAnomalyTip>()
        val missingHsn = items.count { it.itemCode.isBlank() || it.hsnCode.isBlank() || it.materialGrade.isBlank() }
        if (dest == ErpDestination.ITEM_MASTER && missingHsn > 0) {
            tips += ScreenAnomalyTip("itm_missing", "$missingHsn item(s) missing Code, HSN or Grade", "Kaunse items mein HSN Code ya Material Grade missing hai? List aur fix guide do.")
        }
        val lowStock = items.count { it.minStockQty > 0.0 && it.stockQty < it.minStockQty }
        if ((dest == ErpDestination.DASHBOARD || dest == ErpDestination.STORE || dest == ErpDestination.PURCHASE) && lowStock > 0) {
            tips += ScreenAnomalyTip("low_stock", "$lowStock item(s) Min Stock se neeche hain", "Low stock items ki list dikhao aur sabse urgent ke liye Purchase Indent Action Card banao.")
        }
        val pendGrn = storeTxns.count { it.txnType == "GRN" && it.status == "PENDING_INSPECTION" }
        if ((dest == ErpDestination.STORE || dest == ErpDestination.QUALITY_NDT) && pendGrn > 0) {
            tips += ScreenAnomalyTip("pend_grn", "$pendGrn GRN Inward QC ke liye pending hain", "Check the Pending Inspection GRN lots and explain the Inward QC logging steps.")
        }
        val failQc = qcRecords.count { it.result == "FAIL" || it.result == "HOLD" }
        if (dest == ErpDestination.QUALITY_NDT && failQc > 0) {
            tips += ScreenAnomalyTip("qc_hold", "$failQc QC / Hydro lots HOLD ya FAIL par hain", "HOLD aur FAIL QC lots ka breakdown aur next CAPA step batao.")
        }
        val openPrc = prcs.count { it.status == "PLANNING" }
        if (dest == ErpDestination.PRODUCTION && openPrc > 0) {
            tips += ScreenAnomalyTip("prc_plan", "$openPrc PRC abhi PLANNING mein ruke hain", "Planning PRCs ko shop floor par launch karne ke liye missing material ya next step check karo.")
        }
        val openBd = machineDowntime.count { it.status != "RESOLVED" }
        if (dest == ErpDestination.MAINTENANCE && openBd > 0) {
            tips += ScreenAnomalyTip("mnt_open", "$openBd machine breakdown / PM task open hai", "Open breakdowns aur due PM schedules ki priority list batao.")
        }
        val noGstin = parties.count { it.gstin.isBlank() }
        if (dest == ErpDestination.ACCOUNT_MASTER && noGstin > 0) {
            tips += ScreenAnomalyTip("pty_gst", "$noGstin party record mein GSTIN missing hai", "Missing GSTIN wale customers/vendors ki list do.")
        }
        if (purchaseDocs.isNotEmpty() && diagnostics.isNotEmpty() && tips.isEmpty()) {
            tips += ScreenAnomalyTip("diag_warn", "${diagnostics.size} ERP Health alert active hai", "Active ERP diagnostics scan karke Auto-Fix action suggest karo.")
        }
        return tips.take(2)
    }

    private fun quickPromptsFor(dest: ErpDestination, screenTitle: String): List<String> {
        val base = listOf(
            "Explain this $screenTitle screen step-by-step and highlight what to do next.",
            "Is screen ka live audit table aur next 3 action items batao."
        )
        val extra = when (dest) {
            ErpDestination.PURCHASE -> listOf(
                "Low stock items ke liye Purchase Indent Action Card banao.",
                "Open POs aur pending qty ka summary table do."
            )
            ErpDestination.STORE -> listOf(
                "Low stock items aur pending inspection GRNs ki list do.",
                "Main Store ke stock anomalies aur next steps batao."
            )
            ErpDestination.PRODUCTION, ErpDestination.OUTSOURCE -> listOf(
                "Kaunse PRCs delayed hain aur Outsource challan kitna pending hai?",
                "Naya PRC plan karne ka Action Preview Card banao."
            )
            ErpDestination.QUALITY_NDT -> listOf(
                "API 598 Hydro Test log karne ka 1-tap Action Card banao.",
                "Pending Inward QC, Rejection Review aur FIR lots ki report do."
            )
            ErpDestination.SALES, ErpDestination.PACKING_DISPATCH -> listOf(
                "Overdue Sales Orders aur dispatch bottlenecks batao.",
                "Nayi Sales Enquiry log karne ka Action Card banao."
            )
            ErpDestination.NPD -> listOf(
                "Pending NPD feasibility enquiries aur Sample PRC check karo."
            )
            ErpDestination.MAINTENANCE -> listOf(
                "Top machine breakdowns aur due PM plan batao.",
                "Preventive PM task schedule karne ka Action Card do."
            )
            ErpDestination.ITEM_MASTER -> listOf(
                "Items with Net Shortage ya missing HSN/Code list karo."
            )
            else -> listOf(
                "Subah ka Boss Brief aur urgent alerts dikhao."
            )
        }
        return base + extra
    }
}
