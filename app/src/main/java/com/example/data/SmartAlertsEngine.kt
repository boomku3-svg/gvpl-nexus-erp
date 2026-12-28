package com.example.data

import java.util.Locale

data class AlertTriageEntry(
    val mode: String = "ACK", // "ACK" | "SNOOZE"
    val untilMillis: Long = Long.MAX_VALUE
)

object SmartAlertsEngine {
    const val CAT_INVENTORY = "Inventory"
    const val CAT_PRODUCTION = "Production"
    const val CAT_QUALITY = "Quality"
    const val CAT_SALES_DISPATCH = "Sales & Dispatch"
    const val CAT_MAINTENANCE = "Maintenance"
    const val CAT_OUTSOURCE = "Outsource"
    const val CAT_TOOLING = "Tooling"
    const val CAT_BANKING = "Banking"
    const val CAT_SECURITY_STORE = "Security & Store"
    const val CAT_APPROVALS = "Approvals"

    val ALL_CATEGORIES: List<String> = listOf(
        CAT_INVENTORY,
        CAT_PRODUCTION,
        CAT_QUALITY,
        CAT_SALES_DISPATCH,
        CAT_MAINTENANCE,
        CAT_OUTSOURCE,
        CAT_TOOLING,
        CAT_BANKING,
        CAT_SECURITY_STORE,
        CAT_APPROVALS
    )

    const val SNOOZE_4H_MS: Long = 4L * 60L * 60L * 1000L
    const val SNOOZE_24H_MS: Long = 24L * 60L * 60L * 1000L

    fun isTriaged(entry: AlertTriageEntry?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (entry == null) return false
        return when (entry.mode.uppercase(Locale.US)) {
            "ACK" -> true
            "SNOOZE" -> entry.untilMillis > nowMs
            else -> false
        }
    }

    fun formatSnoozeRemaining(untilMillis: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = untilMillis - nowMs
        if (diff <= 0L) return "Expired"
        val totalMinutes = (diff / 60_000L).coerceAtLeast(1L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
    }

    fun isCategoryEnabled(category: String, settings: AppSettingsState): Boolean {
        if (!settings.alertsEnabled) return false
        return when (category) {
            CAT_INVENTORY -> settings.alertLowStock
            CAT_PRODUCTION, CAT_SALES_DISPATCH -> settings.alertDelayedPrcDispatch
            CAT_QUALITY -> settings.alertQcHoldReject
            CAT_OUTSOURCE -> settings.alertPendingOutsource
            CAT_MAINTENANCE -> settings.alertMachineDowntime
            CAT_APPROVALS, CAT_SECURITY_STORE -> settings.alertPendingApprovals
            else -> true
        }
    }

    fun computeAlerts(
        items: List<ItemRecord>,
        prcs: List<PrcRecord>,
        qcRecords: List<QcRecord>,
        configMasters: List<ConfigMasterRecord>,
        outsourceChallans: List<OutsourceChallanRecord>,
        dispatches: List<DispatchRecord>,
        machineDowntime: List<MachineDowntimeRecord>,
        members: List<WorkspaceMember>,
        salesDocs: List<SalesDocRecord>,
        purchaseDocs: List<PurchaseDocRecord>,
        qaComplianceRecords: List<QaComplianceRecord>,
        gateAndAuditRecords: List<GateAndAuditRecord>,
        toolingAssets: List<ToolingAssetRecord>,
        bankingComplianceRecords: List<BankingComplianceRecord>,
        isAdmin: Boolean,
        lowStockMultiplier: Float = 1.0f
    ): List<ErpSmartAlert> {
        val alerts = mutableListOf<ErpSmartAlert>()
        val mult = lowStockMultiplier.coerceIn(0.5f, 3.0f).toDouble()

        // 1. Low Stock (only when minStockQty > 0!) or Live MRP Net Shortage
        items.forEach { item ->
            val threshold = if (item.minStockQty > 0.0) item.minStockQty * mult else 0.0
            val isBelowMin = item.minStockQty > 0.0 && item.stockQty <= threshold
            val hasShortage = item.netShortage > 0.0
            if (isBelowMin || hasShortage) {
                val critical = item.stockQty <= 0.0 || hasShortage
                alerts += ErpSmartAlert(
                    id = "stock_${item.id}",
                    title = "Low Stock: ${item.itemName}",
                    message = "Available ${item.stockQty} ${item.uom} (Min ${item.minStockQty}, Shortage ${item.netShortage})",
                    category = CAT_INVENTORY,
                    severity = if (critical) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                    targetDestination = ErpDestination.ITEM_MASTER,
                    badgeCode = item.itemCode.ifBlank { "STOCK" },
                    targetItemId = item.id
                )
            }
        }

        // 2. On-Hold PRCs
        prcs.filter { it.status.equals("ON_HOLD", ignoreCase = true) }.forEach { prc ->
            alerts += ErpSmartAlert(
                id = "prc_${prc.id}",
                title = "PRC On Hold: ${prc.prcNo}",
                message = "${prc.productName} for ${prc.customerName} is halted at ${prc.currentStage}.",
                category = CAT_PRODUCTION,
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.PRODUCTION,
                badgeCode = prc.prcNo
            )
        }

        // 3. QC Failures / Holds
        qcRecords.filter { it.result == "FAIL" || it.result == "HOLD" }.forEach { qc ->
            alerts += ErpSmartAlert(
                id = "qc_${qc.id}",
                title = "QC ${qc.result}: ${qc.reportNo}",
                message = "${qc.productName} (${qc.testMethod}) — ${qc.rejectedQty.toInt()} rejected on ${qc.prcNo}.",
                category = CAT_QUALITY,
                severity = if (qc.result == "FAIL") AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.QUALITY_NDT,
                badgeCode = qc.reportNo
            )
        }

        // 4. NABL Gauge Calibration Overdue
        qaComplianceRecords.filter { it.recordType == "CALIBRATION" }.forEach { g ->
            val leftDays = Phase4Engines.daysUntil(g.dueDate)
            if (g.status == "OVERDUE" || (leftDays != null && leftDays < 0)) {
                alerts += ErpSmartAlert(
                    id = "cal_${g.id}",
                    title = "NABL Calibration Overdue: ${g.gaugeCode.ifBlank { g.title }}",
                    message = "${g.title} calibration expired on ${g.dueDate}. Re-calibrate before inspection use.",
                    category = CAT_QUALITY,
                    severity = AlertSeverity.CRITICAL,
                    targetDestination = ErpDestination.QUALITY_NDT,
                    badgeCode = "NABL DUE"
                )
            }
        }

        // 5. Delayed Dispatches
        dispatches.filter { it.status.equals("DELAYED", ignoreCase = true) }.forEach { dsp ->
            alerts += ErpSmartAlert(
                id = "dsp_${dsp.id}",
                title = "Delayed Dispatch: ${dsp.dispatchNo}",
                message = "${dsp.customerName} (${dsp.boxCount} boxes) target ${dsp.targetDate}.",
                category = CAT_SALES_DISPATCH,
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.PACKING_DISPATCH,
                badgeCode = dsp.dispatchNo
            )
        }

        // 6. Overdue Sales Orders
        salesDocs.filter { it.docType == "SALES_ORDER" && it.status in listOf("PENDING", "APPROVED") }.forEach { so ->
            val due = GvplSalesCatalog.computeDueDays(so.deliveryDate)
            if (due != null && due < 0) {
                alerts += ErpSmartAlert(
                    id = "so_due_${so.id}",
                    title = "Overdue Sales Order: ${so.docNo}",
                    message = "${so.customerName} delivery was due ${-due} day(s) ago (${so.deliveryDate}).",
                    category = CAT_SALES_DISPATCH,
                    severity = AlertSeverity.CRITICAL,
                    targetDestination = ErpDestination.SALES,
                    badgeCode = "OVERDUE"
                )
            }
        }

        // 7. Pending Quotations
        salesDocs.filter { it.docType == "QUOTATION" && it.status == "PENDING" }.forEach { sq ->
            alerts += ErpSmartAlert(
                id = "sq_pend_${sq.id}",
                title = "Pending Quotation: ${sq.docNo}",
                message = "${sq.customerName} (Rev ${sq.revNo}) awaiting approval.",
                category = CAT_SALES_DISPATCH,
                severity = AlertSeverity.WARNING,
                targetDestination = ErpDestination.SALES,
                badgeCode = sq.docNo
            )
        }

        // 8. Open Machine Breakdowns (excluding RESOLVED / COMPLETED / PM_PLAN)
        machineDowntime.filter {
            GvplMaintenanceCatalog.effectiveRecordType(it) == "BREAKDOWN" &&
                it.status != "RESOLVED" && it.status != "COMPLETED"
        }.forEach { dt ->
            alerts += ErpSmartAlert(
                id = "dt_${dt.id}",
                title = "Machine Breakdown: ${dt.machineName}",
                message = "${dt.idleReason.ifBlank { dt.category }} (${dt.downtimeMinutes} min) — ${dt.remark.ifBlank { dt.rootCause.ifBlank { "Maintenance required" } }}",
                category = CAT_MAINTENANCE,
                severity = if (dt.status == "OPEN") AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.MAINTENANCE,
                badgeCode = dt.logNo.ifBlank { "MAINT" }
            )
        }

        // 9. Overdue Preventive Maintenance
        val machines = configMasters.filter { it.masterType == "MACHINE" }
        val activities = configMasters.filter { it.masterType == "MAINTENANCE_ACTIVITY" }
        GvplMaintenanceCatalog
            .computeAutoDuePmRows(machines, activities, machineDowntime)
            .filter { it.isOverdue }
            .forEach { pm ->
                alerts += ErpSmartAlert(
                    id = "pm_due_${pm.key}",
                    title = "Overdue PM: ${pm.machineName}",
                    message = "${pm.activityName} (${pm.frequency}) due on ${pm.dueDate}. Schedule in Maintenance Plan.",
                    category = CAT_MAINTENANCE,
                    severity = AlertSeverity.WARNING,
                    targetDestination = ErpDestination.MAINTENANCE,
                    badgeCode = "PM DUE"
                )
            }

        // 10. Pending / Overdue SLA Outsource Challans
        val todayIso = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
        outsourceChallans.filter { it.status == "PENDING" && it.pendingQty > 0.0 }.forEach { vc ->
            val overdue = V2vTransferEngine.isChallanOverdue(vc, todayIso)
            alerts += ErpSmartAlert(
                id = "vc_${vc.id}",
                title = if (overdue) "Overdue Vendor SLA: ${vc.challanNo}" else "Pending Outsource: ${vc.challanNo}",
                message = "${vc.vendorName} (${vc.processName}) — ${vc.pendingQty.toInt()} pcs pending${if (overdue) ", due ${vc.expectedReturnDate.ifBlank { vc.deliveryDate }}" else " return"}.",
                category = CAT_OUTSOURCE,
                severity = if (overdue) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.OUTSOURCE,
                badgeCode = if (overdue) "SLA DUE" else vc.challanNo
            )
        }

        // 10b. Sales Order FG + WIP Shortage Alerts ("SO Short by X pcs")
        val fgStockByItem = mutableMapOf<String, Double>()
        items.forEach { item ->
            val k = item.itemName.trim().uppercase(Locale.US)
            if (k.isNotEmpty()) {
                fgStockByItem[k] = (fgStockByItem[k] ?: 0.0) + item.stockQty.coerceAtLeast(0.0)
            }
        }
        OrderTracking360Engine.computeSalesOrderShortages(
            salesDocs = salesDocs,
            prcs = prcs,
            dispatches = dispatches,
            fgStockByItem = fgStockByItem
        ).forEach { sh ->
            val cleanKey = sh.itemName.replace(Regex("[^a-zA-Z0-9]"), "_")
            alerts += ErpSmartAlert(
                id = "so_short_${sh.soNo}_$cleanKey",
                title = "SO Short by ${sh.shortageQty.toInt()} pcs: ${sh.soNo}",
                message = "${sh.customerName} — ${sh.itemName} (Open ${sh.openOrderQty.toInt()}, FG ${sh.availableFgQty.toInt()}, WIP ${sh.inProductionWipQty.toInt()}).",
                category = CAT_SALES_DISPATCH,
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.SALES,
                badgeCode = "SHORT ${sh.shortageQty.toInt()}"
            )
        }

        // 11. Tooling Die / Pattern / Fixture Life >= 85%
        toolingAssets.filter {
            it.assetType in listOf("FOUNDRY_PATTERN", "FORGING_DIE", "FIXTURE_MOULD") &&
                it.maxLifeShots > 0.0 && (it.currentShots / it.maxLifeShots) >= 0.85
        }.forEach { die ->
            val pct = ((die.currentShots / die.maxLifeShots) * 100.0).toInt()
            alerts += ErpSmartAlert(
                id = "die_${die.id}",
                title = "Die/Pattern Life Alert ($pct%): ${die.assetCode.ifBlank { die.assetName }}",
                message = "${die.assetName} at ${die.currentShots.toInt()}/${die.maxLifeShots.toInt()} shots. Schedule re-sinking.",
                category = CAT_TOOLING,
                severity = if (pct >= 100) AlertSeverity.CRITICAL else AlertSeverity.WARNING,
                targetDestination = ErpDestination.PRODUCTION,
                badgeCode = "DIE $pct%"
            )
        }

        // 12. Bounced PDC Cheques
        bankingComplianceRecords.filter { it.recordType == "PDC_CHEQUE" && it.status == "BOUNCED" }.forEach { pdc ->
            alerts += ErpSmartAlert(
                id = "pdc_${pdc.id}",
                title = "Cheque Bounced: ${pdc.chequeNo}",
                message = "${pdc.partyName} cheque INR ${Phase4Engines.fmtInr(pdc.amount)} marked BOUNCED.",
                category = CAT_BANKING,
                severity = AlertSeverity.CRITICAL,
                targetDestination = ErpDestination.ACCOUNTS_BILLING,
                badgeCode = "BOUNCED"
            )
        }

        // 13. Overdue Returnable Gate Passes (RGP)
        gateAndAuditRecords.filter { it.recordType == "RGP" && it.status != "RETURNED" && it.status != "CLOSED" }.forEach { rgp ->
            val leftDays = Phase4Engines.daysUntil(rgp.expectedReturnDate)
            if (leftDays != null && leftDays < 0) {
                alerts += ErpSmartAlert(
                    id = "rgp_${rgp.id}",
                    title = "Overdue Returnable Gate Pass: ${rgp.docNo}",
                    message = "${rgp.itemName} at ${rgp.partyName} was due back on ${rgp.expectedReturnDate}.",
                    category = CAT_SECURITY_STORE,
                    severity = AlertSeverity.WARNING,
                    targetDestination = ErpDestination.STORE,
                    badgeCode = "RGP DUE"
                )
            }
        }

        // 14. Admin-only Approvals (hidden from regular non-admin staff)
        if (isAdmin) {
            members.filter { !it.active || it.role == "pending" }.forEach { mem ->
                alerts += ErpSmartAlert(
                    id = "mem_${mem.uid}",
                    title = "Approval Request: ${mem.displayName.ifBlank { mem.email }}",
                    message = "${mem.email} is waiting for Admin approval in User Master & RBAC.",
                    category = CAT_APPROVALS,
                    severity = AlertSeverity.CRITICAL,
                    targetDestination = ErpDestination.USER_MASTER,
                    badgeCode = "APPROVE",
                    adminOnly = true
                )
            }
            purchaseDocs.filter { EnterpriseEngines.requiresManagementApproval(it) }.forEach { po ->
                alerts += ErpSmartAlert(
                    id = "po_approval_${po.id}",
                    title = "PO Approval Required: ${po.docNo}",
                    message = "${po.partyName} — INR ${String.format(Locale.US, "%,.0f", po.netAmount)} exceeds 50,000 threshold. Requires Admin/MD sign-off.",
                    category = CAT_APPROVALS,
                    severity = AlertSeverity.CRITICAL,
                    targetDestination = ErpDestination.PURCHASE,
                    badgeCode = ">50K PO",
                    targetPoId = po.id,
                    adminOnly = true
                )
            }
            gateAndAuditRecords.filter { it.recordType == "STOCK_AUDIT" && it.approvalStatus == "PENDING" }.forEach { aud ->
                alerts += ErpSmartAlert(
                    id = "stkaud_${aud.id}",
                    title = "Stock Audit Pending Admin Approval: ${aud.docNo}",
                    message = "${aud.itemName}: Variance ${aud.varianceQty} ${aud.uom} requires Admin review.",
                    category = CAT_APPROVALS,
                    severity = AlertSeverity.WARNING,
                    targetDestination = ErpDestination.STORE,
                    badgeCode = "AUDIT",
                    adminOnly = true
                )
            }
        }

        return alerts.sortedWith(
            compareBy<ErpSmartAlert> { it.severity.ordinal }
                .thenBy { it.category }
                .thenBy { it.title }
        )
    }

    fun filterAlerts(
        alerts: List<ErpSmartAlert>,
        triageMap: Map<String, AlertTriageEntry>,
        showTriaged: Boolean,
        categoryFilter: String,
        severityFilter: String,
        searchQuery: String,
        nowMs: Long = System.currentTimeMillis()
    ): List<ErpSmartAlert> {
        val needle = searchQuery.trim().lowercase(Locale.US)
        return alerts.filter { alert ->
            val triaged = isTriaged(triageMap[alert.id], nowMs)
            if (showTriaged != triaged) return@filter false
            if (categoryFilter != "ALL" && !alert.category.equals(categoryFilter, ignoreCase = true)) return@filter false
            if (severityFilter != "ALL" && !alert.severity.name.equals(severityFilter, ignoreCase = true)) return@filter false
            if (needle.isNotEmpty()) {
                val hay = "${alert.title} ${alert.message} ${alert.badgeCode} ${alert.category}".lowercase(Locale.US)
                if (!hay.contains(needle)) return@filter false
            }
            true
        }
    }
}
