package com.example.data

enum class UserMasterSection(val label: String, val shortLabel: String) {
    USER_MASTER("User Master", "Users"),
    USER_PERMISSION("User Permission", "Permission"),
    USER_CATEGORY("User Category", "Category"),
    DEPARTMENT("Departments", "Departments"),
    DESIGNATION("Designations", "Designations"),
    SHIFT("Shift", "Shift")
}

data class PermissionPageDef(
    val key: String,
    val label: String,
    val hasApprove: Boolean = false
)

data class PermissionModuleDef(
    val id: String,
    val label: String,
    val legacySummaryKey: String? = null,
    val pages: List<PermissionPageDef>
)

data class ReportPermissionDef(
    val key: String,
    val label: String
)

data class ReportModuleDef(
    val id: String,
    val label: String,
    val reports: List<ReportPermissionDef>
)

data class ShiftMetrics(
    val shiftMinutes: Int,
    val lunchMinutes: Int,
    val productionMinutes: Int,
    val shiftHourText: String,
    val lunchTimeText: String,
    val productionTimeText: String,
    val isValid: Boolean,
    val error: String? = null
)

object ShiftMath {
    fun parseTimeToMinutes(hhmm: String): Int? {
        val parts = hhmm.trim().split(":")
        if (parts.size != 2) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun formatMinutesHHMM(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return "%02d:%02d".format(h, m)
    }

    fun compute(startTime: String, endTime: String, lunchStart: String, lunchEnd: String): ShiftMetrics {
        val s = parseTimeToMinutes(startTime)
        val e = parseTimeToMinutes(endTime)
        val ls = parseTimeToMinutes(lunchStart)
        val le = parseTimeToMinutes(lunchEnd)

        if (s == null || e == null) {
            return ShiftMetrics(
                shiftMinutes = 0,
                lunchMinutes = 0,
                productionMinutes = 0,
                shiftHourText = "00:00",
                lunchTimeText = "00:00",
                productionTimeText = "00:00",
                isValid = false,
                error = "Enter valid 24-hour Start & End times (HH:mm)."
            )
        }

        var shiftMinutes = (e - s + 1440) % 1440
        if (shiftMinutes == 0) shiftMinutes = 1440

        val lunchMinutes = if (ls != null && le != null && ls != le) {
            (le - ls + 1440) % 1440
        } else {
            0
        }

        if (lunchMinutes >= shiftMinutes) {
            return ShiftMetrics(
                shiftMinutes = shiftMinutes,
                lunchMinutes = lunchMinutes,
                productionMinutes = 0,
                shiftHourText = formatMinutesHHMM(shiftMinutes),
                lunchTimeText = formatMinutesHHMM(lunchMinutes),
                productionTimeText = "00:00",
                isValid = false,
                error = "Lunch duration must be shorter than total shift duration."
            )
        }

        val productionMinutes = shiftMinutes - lunchMinutes
        return ShiftMetrics(
            shiftMinutes = shiftMinutes,
            lunchMinutes = lunchMinutes,
            productionMinutes = productionMinutes,
            shiftHourText = formatMinutesHHMM(shiftMinutes),
            lunchTimeText = formatMinutesHHMM(lunchMinutes),
            productionTimeText = formatMinutesHHMM(productionMinutes),
            isValid = true
        )
    }
}

object GvplUserCatalog {

    private val ACTION_ORDER = listOf('R', 'W', 'M', 'D', 'A')

    val GENERAL_PERMISSION_MODULES: List<PermissionModuleDef> = listOf(
        PermissionModuleDef(
            id = "configuration",
            label = "Configuration",
            legacySummaryKey = "Configuration",
            pages = listOf(
                PermissionPageDef("gen:configuration:company_info", "Company Info"),
                PermissionPageDef("gen:configuration:terms", "Terms"),
                PermissionPageDef("gen:configuration:transport", "Transport"),
                PermissionPageDef("gen:configuration:hsn_master", "HSN Master"),
                PermissionPageDef("gen:configuration:tax_master", "Tax Master"),
                PermissionPageDef("gen:configuration:tax_class", "Tax Class"),
                PermissionPageDef("gen:configuration:expense_master", "Expense Master"),
                PermissionPageDef("gen:configuration:group_master", "Group Master"),
                PermissionPageDef("gen:configuration:test_type", "Test Type"),
                PermissionPageDef("gen:configuration:currency_master", "Currency Master"),
                PermissionPageDef("gen:configuration:machining_grade", "Machining Grade")
            )
        ),
        PermissionModuleDef(
            id = "account_master",
            label = "Account Master",
            legacySummaryKey = "Account Master",
            pages = listOf(
                PermissionPageDef("gen:account_master:customer", "Customer"),
                PermissionPageDef("gen:account_master:supplier", "Supplier"),
                PermissionPageDef("gen:account_master:vendor", "Vendor")
            )
        ),
        PermissionModuleDef(
            id = "item_master",
            label = "Item Master",
            legacySummaryKey = "Item Master",
            pages = listOf(
                PermissionPageDef("gen:item_master:item_category", "Item Category"),
                PermissionPageDef("gen:item_master:products", "Products"),
                PermissionPageDef("gen:item_master:product_group", "Product Group"),
                PermissionPageDef("gen:item_master:raw_material", "Raw Material"),
                PermissionPageDef("gen:item_master:consumable", "Consumable"),
                PermissionPageDef("gen:item_master:semi_finish", "Semi Finish"),
                PermissionPageDef("gen:item_master:packing_material", "Packing Material"),
                PermissionPageDef("gen:item_master:machine_master", "Machine Master"),
                PermissionPageDef("gen:item_master:gauge_instruments", "Gauge & Instruments"),
                PermissionPageDef("gen:item_master:material_grade", "Material Grade"),
                PermissionPageDef("gen:item_master:scrap_group", "Scrap Group")
            )
        ),
        PermissionModuleDef(
            id = "user_master",
            label = "User Master",
            legacySummaryKey = "User Master",
            pages = listOf(
                PermissionPageDef("gen:user_master:user_master", "User Master"),
                PermissionPageDef("gen:user_master:user_permission", "User Permission"),
                PermissionPageDef("gen:user_master:user_category", "User Category"),
                PermissionPageDef("gen:user_master:departments", "Departments"),
                PermissionPageDef("gen:user_master:designations", "Designations"),
                PermissionPageDef("gen:user_master:shift", "Shift")
            )
        ),
        PermissionModuleDef(
            id = "purchase",
            label = "Purchase",
            legacySummaryKey = "Purchase",
            pages = listOf(
                PermissionPageDef("gen:purchase:purchase_indent", "Purchase Indent"),
                PermissionPageDef("gen:purchase:purchase_rfq", "Purchase RFQ"),
                PermissionPageDef("gen:purchase:purchase_order", "Purchase Order")
            )
        ),
        PermissionModuleDef(
            id = "store",
            label = "Store",
            legacySummaryKey = "Store",
            pages = listOf(
                PermissionPageDef("gen:store:store_location", "Store Location"),
                PermissionPageDef("gen:store:stock_register", "Stock Register"),
                PermissionPageDef("gen:store:grn", "GRN"),
                PermissionPageDef("gen:store:rm_sf_issue", "RM/SF Issue"),
                PermissionPageDef("gen:store:tool_issue", "Tool Issue"),
                PermissionPageDef("gen:store:inspection", "Inspection"),
                PermissionPageDef("gen:store:purchase_request", "Purchase Request"),
                PermissionPageDef("gen:store:stock_verification", "Stock Verification"),
                PermissionPageDef("gen:store:manual_rejection", "Manual Rejection"),
                PermissionPageDef("gen:store:opening_stock", "Opening Stock"),
                PermissionPageDef("gen:store:out_challan", "Out Challan")
            )
        ),
        PermissionModuleDef(
            id = "production",
            label = "Production",
            legacySummaryKey = "Production",
            pages = listOf(
                PermissionPageDef("gen:production:order_demand", "Order Demand"),
                PermissionPageDef("gen:production:mrp", "MRP"),
                PermissionPageDef("gen:production:sop_desk", "SOP Desk"),
                PermissionPageDef("gen:production:production_log", "Production Log"),
                PermissionPageDef("gen:production:production_log_qr", "Production Log(QR)"),
                PermissionPageDef("gen:production:outsource", "Outsource"),
                PermissionPageDef("gen:production:process", "Process"),
                PermissionPageDef("gen:production:reason_master", "Reason Master")
            )
        ),
        PermissionModuleDef(
            id = "quality",
            label = "Quality",
            legacySummaryKey = "Quality & NDT",
            pages = listOf(
                PermissionPageDef("gen:quality:inward_qc", "Inward Qc"),
                PermissionPageDef("gen:quality:rejection_review", "Rejection Review"),
                PermissionPageDef("gen:quality:sar_ipr", "SAR/IPR"),
                PermissionPageDef("gen:quality:vendor_inspection", "Vendor Inspection"),
                PermissionPageDef("gen:quality:pdi", "PDI"),
                PermissionPageDef("gen:quality:final_inspection", "Final Inspection"),
                PermissionPageDef("gen:quality:gauges_inst_stock", "Gauges & Inst. Stock"),
                PermissionPageDef("gen:quality:qc_challan", "QC Challan"),
                PermissionPageDef("gen:quality:ibr", "IBR Forging & MTC")
            )
        ),
        PermissionModuleDef(
            id = "maintenance",
            label = "Maintenance",
            legacySummaryKey = "Maintenance",
            pages = listOf(
                PermissionPageDef("gen:maintenance:machine_breakdown", "Machine Breakdown", hasApprove = true),
                PermissionPageDef("gen:maintenance:preventive_activities", "Preventive Activities", hasApprove = true),
                PermissionPageDef("gen:maintenance:maintenance_plan", "Maintenance Plan", hasApprove = true),
                PermissionPageDef("gen:maintenance:production_request", "Production Request", hasApprove = true)
            )
        ),
        PermissionModuleDef(
            id = "sales",
            label = "Sales",
            legacySummaryKey = "Packing & Dispatch",
            pages = listOf(
                PermissionPageDef("gen:sales:sales_enquiry", "Sales Enquiry"),
                PermissionPageDef("gen:sales:sales_quotation", "Sales Quotation", hasApprove = true),
                PermissionPageDef("gen:sales:sales_order", "Sales Order"),
                PermissionPageDef("gen:sales:packing", "Packing"),
                PermissionPageDef("gen:sales:delivery_challan", "Delivery Challan")
            )
        ),
        PermissionModuleDef(
            id = "npd",
            label = "NPD",
            legacySummaryKey = "NPD",
            pages = listOf(
                PermissionPageDef("gen:npd:sales_enquiry", "Sales Enquiry", hasApprove = true)
            )
        ),
        PermissionModuleDef(
            id = "finance_payroll",
            label = "Finance & Payroll",
            legacySummaryKey = "Account Master",
            pages = listOf(
                PermissionPageDef("gen:finance:vouchers", "Accounts & Vouchers", hasApprove = true),
                PermissionPageDef("gen:finance:banking_tds", "Banking, PDC & TDS"),
                PermissionPageDef("gen:hr:payroll", "HR Payroll, OT & Upad", hasApprove = true),
                PermissionPageDef("gen:store:gate_audit", "Gate Pass, RGP & Stock Audit", hasApprove = true),
                PermissionPageDef("gen:prod:tooling", "Tooling, Patterns & Dies")
            )
        )
    )

    val REPORT_PERMISSION_MODULES: List<ReportModuleDef> = listOf(
        ReportModuleDef(
            id = "purchase",
            label = "Purchase",
            reports = listOf(
                ReportPermissionDef("rpt:purchase:enquiry_register", "Enquiry Register"),
                ReportPermissionDef("rpt:purchase:purchase_order_monitoring", "Purchase Order Monitoring"),
                ReportPermissionDef("rpt:purchase:purchase_inward", "Purchase Inward"),
                ReportPermissionDef("rpt:purchase:supplier_wise_item", "Supplier Wise Item & Item Wise Supplier"),
                ReportPermissionDef("rpt:purchase:incoming_rejection_short", "Incoming Rejection/Short")
            )
        ),
        ReportModuleDef(
            id = "store",
            label = "Store",
            reports = listOf(
                ReportPermissionDef("rpt:store:stock_register", "Stock Register"),
                ReportPermissionDef("rpt:store:issue_register", "Issue Register"),
                ReportPermissionDef("rpt:store:inventory_monitoring", "Inventory Monitoring"),
                ReportPermissionDef("rpt:store:bill_of_material", "Bill Of Material")
            )
        ),
        ReportModuleDef(
            id = "production",
            label = "Production",
            reports = listOf(
                ReportPermissionDef("rpt:production:prc_register", "PRC Register"),
                ReportPermissionDef("rpt:production:outsource_register", "Outsource Register"),
                ReportPermissionDef("rpt:production:stage_wise_production", "Stage Wise Production"),
                ReportPermissionDef("rpt:production:production_analysis", "Production Analysis"),
                ReportPermissionDef("rpt:production:production_log_sheet", "Production Log Sheet"),
                ReportPermissionDef("rpt:production:down_time_report", "Down Time Report"),
                ReportPermissionDef("rpt:production:oee_register", "OEE Register")
            )
        ),
        ReportModuleDef(
            id = "quality",
            label = "Quality",
            reports = listOf(
                ReportPermissionDef("rpt:quality:supplier_rating_summary", "Supplier Rating Summary"),
                ReportPermissionDef("rpt:quality:supplier_rating", "Supplier Rating"),
                ReportPermissionDef("rpt:quality:vendor_rating", "Vendor Rating"),
                ReportPermissionDef("rpt:quality:rejection_monitoring", "Rejection Monitoring"),
                ReportPermissionDef("rpt:quality:pareto_analysis_report", "Pareto Analysis Report"),
                ReportPermissionDef("rpt:quality:cost_of_poor_quality", "Cost Of Poor Quality")
            )
        ),
        ReportModuleDef(
            id = "maintenance",
            label = "Maintenance",
            reports = listOf(
                ReportPermissionDef("rpt:maintenance:machine_report", "Machine Report"),
                ReportPermissionDef("rpt:maintenance:maintenance_log_book", "Maintenance Log Book"),
                ReportPermissionDef("rpt:maintenance:breakdown_maintenance_register", "Breakdown Maintenance Register")
            )
        ),
        ReportModuleDef(
            id = "sales",
            label = "Sales & Dispatch",
            reports = listOf(
                ReportPermissionDef("rpt:sales:order_monitoring", "Order Monitoring"),
                ReportPermissionDef("rpt:sales:quotation_pipeline", "Quotation & Conversion"),
                ReportPermissionDef("rpt:sales:dispatch_pod_register", "Dispatch, Packing & POD")
            )
        ),
        ReportModuleDef(
            id = "accounts",
            label = "Accounts & GST",
            reports = listOf(
                ReportPermissionDef("rpt:accounts:gst_aging_register", "GST Sales, Purchase & Aging")
            )
        ),
        ReportModuleDef(
            id = "npd",
            label = "NPD",
            reports = listOf(
                ReportPermissionDef("rpt:npd:feasibility_pipeline", "NPD Feasibility & Samples")
            )
        )
    )

    val TOTAL_GENERAL_PAGES: Int = GENERAL_PERMISSION_MODULES.sumOf { it.pages.size }
    val TOTAL_REPORT_PAGES: Int = REPORT_PERMISSION_MODULES.sumOf { it.reports.size }

    fun parsePermFlags(raw: String?): MutableSet<Char> {
        val out = mutableSetOf<Char>()
        raw.orEmpty().uppercase().forEach { ch ->
            if (ch in ACTION_ORDER) out.add(ch)
        }
        return out
    }

    fun serializePermFlags(flags: Set<Char>): String =
        ACTION_ORDER.filter { it in flags }.joinToString("")

    fun summarizeModulePermissions(rawMap: Map<String, String>): Map<String, String> {
        val clean = linkedMapOf<String, String>()
        rawMap.forEach { (k, v) ->
            if (k.startsWith("_")) return@forEach
            val serialized = serializePermFlags(parsePermFlags(v))
            if (serialized.isNotEmpty()) clean[k] = serialized
        }
        var anyRead = false
        var anyWriteOrModify = false
        GENERAL_PERMISSION_MODULES.forEach { mod ->
            val summaryKey = mod.legacySummaryKey ?: return@forEach
            val union = mutableSetOf<Char>()
            mod.pages.forEach { p -> union.addAll(parsePermFlags(clean[p.key])) }
            if ('R' in union) anyRead = true
            if (union.any { it == 'W' || it == 'M' || it == 'D' || it == 'A' }) anyWriteOrModify = true
            if (union.isNotEmpty()) {
                clean[summaryKey] = ACTION_ORDER.filter { it in union }.joinToString(",")
            } else {
                clean.remove(summaryKey)
            }
        }
        if (!anyRead) {
            anyRead = clean.any { (k, v) -> k.startsWith("rpt:") && 'R' in parsePermFlags(v) }
        }
        // Mark granular mode explicitly so Read-Only and Clear All are strictly enforced by client & Firestore rules
        clean["_granular"] = "1"
        clean["_mode"] = when {
            anyWriteOrModify -> "CUSTOM"
            anyRead -> "READ_ONLY"
            else -> "NONE"
        }
        return clean
    }

    fun isGranularConfigured(perms: Map<String, String>?): Boolean {
        if (perms.isNullOrEmpty()) return false
        return perms["_granular"] == "1" || perms.keys.any { it.startsWith("gen:") || it.startsWith("rpt:") }
    }

    fun effectiveAccessMode(perms: Map<String, String>?, role: String? = null): String {
        if (role == "admin") return "FULL ADMIN"
        if (role == "viewer") return "READ ONLY"
        if (perms.isNullOrEmpty()) return if (role in setOf("manager", "staff", "operator", "qc")) "DEFAULT ROLE" else "READ ONLY"
        val mode = perms["_mode"]
        if (mode == "NONE") return "NO ACCESS"
        if (mode == "READ_ONLY") return "READ ONLY"
        val hasWrite = perms.entries.any { (k, v) ->
            !k.startsWith("_") && parsePermFlags(v).any { it == 'W' || it == 'M' || it == 'D' || it == 'A' }
        }
        val hasRead = perms.entries.any { (k, v) ->
            !k.startsWith("_") && 'R' in parsePermFlags(v)
        }
        return when {
            hasWrite -> "CUSTOM WRITE"
            hasRead -> "READ ONLY"
            else -> "NO ACCESS"
        }
    }

    fun countGranted(perms: Map<String, String>): Pair<Int, Int> {
        var gen = 0
        var rpt = 0
        perms.forEach { (k, v) ->
            if (v.isBlank() || k.startsWith("_")) return@forEach
            if (k.startsWith("gen:")) gen++
            else if (k.startsWith("rpt:")) rpt++
        }
        return gen to rpt
    }

    fun buildRolePreset(preset: String): Map<String, String> {
        if (preset == "clear") return summarizeModulePermissions(emptyMap())
        val map = linkedMapOf<String, String>()
        GENERAL_PERMISSION_MODULES.forEach { mod ->
            mod.pages.forEach { page ->
                val value = when (preset) {
                    "admin" -> if (page.hasApprove) "RWMDA" else "RWMD"
                    "manager" -> when {
                        mod.id == "user_master" && page.key.endsWith("user_permission") -> "R"
                        mod.id == "user_master" -> "RWM"
                        page.hasApprove -> "RWMDA"
                        else -> "RWM"
                    }
                    "staff" -> when (mod.id) {
                        "account_master", "item_master", "purchase", "store", "sales" -> "RWM"
                        "configuration", "production", "quality" -> "R"
                        else -> ""
                    }
                    "operator" -> when (mod.id) {
                        "production", "maintenance" -> "RW"
                        "item_master", "store" -> "R"
                        else -> ""
                    }
                    "qc" -> when (mod.id) {
                        "quality" -> "RWMD"
                        "item_master", "production", "store" -> "R"
                        else -> ""
                    }
                    "viewer" -> "R"
                    else -> ""
                }
                if (value.isNotEmpty()) map[page.key] = value
            }
        }
        REPORT_PERMISSION_MODULES.forEach { rMod ->
            rMod.reports.forEach { rpt ->
                val granted = when (preset) {
                    "admin", "manager", "viewer" -> true
                    "qc" -> rMod.id in setOf("quality", "production", "store")
                    "operator" -> rMod.id in setOf("production", "maintenance")
                    "staff" -> rMod.id in setOf("purchase", "store", "sales", "npd")
                    else -> false
                }
                if (granted) map[rpt.key] = "R"
            }
        }
        return summarizeModulePermissions(map)
    }

    fun hasPermission(
        member: WorkspaceMember?,
        isAdmin: Boolean,
        permKey: String,
        action: Char = 'R'
    ): Boolean {
        if (isAdmin) return true
        if (member == null || !member.active || member.role == "pending") return false
        val act = action.uppercaseChar()
        if (member.role == "viewer") return act == 'R'
        val perms = member.permissions
        if (perms["_mode"] == "NONE") return false
        if (perms["_mode"] == "READ_ONLY" && act != 'R') return false
        val hasGranular = isGranularConfigured(perms)
        if (permKey in perms) {
            return act in parsePermFlags(perms[permKey])
        }
        if (hasGranular) return false
        return when (act) {
            'R' -> true
            'D', 'A' -> member.role == "manager"
            else -> member.role in setOf("manager", "staff", "operator", "qc")
        }
    }

    fun canPerformModuleAction(
        member: WorkspaceMember?,
        isAdmin: Boolean,
        moduleSummaryKey: String,
        action: Char
    ): Boolean {
        if (isAdmin) return true
        if (member == null || !member.active || member.role == "pending") return false
        val act = action.uppercaseChar()
        if (member.role == "viewer") return act == 'R'
        val perms = member.permissions
        if (perms["_mode"] == "NONE") return false
        if (perms["_mode"] == "READ_ONLY" && act != 'R') return false

        val modDef = GENERAL_PERMISSION_MODULES.firstOrNull {
            it.legacySummaryKey.equals(moduleSummaryKey, ignoreCase = true) ||
                it.label.equals(moduleSummaryKey, ignoreCase = true) ||
                it.id.equals(moduleSummaryKey, ignoreCase = true)
        }
        val hasGranular = isGranularConfigured(perms)
        if (hasGranular) {
            if (modDef != null) {
                val pageHit = modDef.pages.any { p -> act in parsePermFlags(perms[p.key]) }
                if (pageHit) return true
            }
            val summaryRaw = perms[modDef?.legacySummaryKey ?: moduleSummaryKey]
            return act in parsePermFlags(summaryRaw)
        }
        val legacyRaw = perms[modDef?.legacySummaryKey ?: moduleSummaryKey]
        if (legacyRaw != null) {
            return act in parsePermFlags(legacyRaw)
        }
        return when (act) {
            'R' -> true
            'D', 'A' -> member.role == "manager"
            else -> member.role in setOf("manager", "staff", "operator", "qc")
        }
    }

    fun hasAnyWriteAccess(member: WorkspaceMember?, isAdmin: Boolean): Boolean {
        if (isAdmin) return true
        if (member == null || !member.active || member.role == "pending" || member.role == "viewer") return false
        val perms = member.permissions
        if (perms["_mode"] == "NONE" || perms["_mode"] == "READ_ONLY") return false
        if (isGranularConfigured(perms)) {
            return perms.entries.any { (k, v) ->
                !k.startsWith("_") && parsePermFlags(v).any { it == 'W' || it == 'M' || it == 'D' || it == 'A' }
            }
        }
        return member.role in setOf("manager", "staff", "operator", "qc")
    }

    private val DESTINATION_MODULE_PREFIX: Map<ErpDestination, Pair<String, String?>> = mapOf(
        ErpDestination.CONFIGURATION to ("gen:configuration:" to "Configuration"),
        ErpDestination.ACCOUNT_MASTER to ("gen:account_master:" to "Account Master"),
        ErpDestination.ITEM_MASTER to ("gen:item_master:" to "Item Master"),
        ErpDestination.USER_MASTER to ("gen:user_master:" to "User Master"),
        ErpDestination.PURCHASE to ("gen:purchase:" to "Purchase"),
        ErpDestination.STORE to ("gen:store:" to "Store"),
        ErpDestination.PRODUCTION to ("gen:production:" to "Production"),
        ErpDestination.OUTSOURCE to ("gen:production:" to "Production"),
        ErpDestination.QUALITY_NDT to ("gen:quality:" to "Quality & NDT"),
        ErpDestination.MAINTENANCE to ("gen:maintenance:" to "Maintenance"),
        ErpDestination.SALES to ("gen:sales:" to "Packing & Dispatch"),
        ErpDestination.ACCOUNTS_BILLING to ("gen:account_master:" to "Account Master"),
        ErpDestination.NPD to ("gen:npd:" to "NPD"),
        ErpDestination.PACKING_DISPATCH to ("gen:sales:" to "Packing & Dispatch"),
        ErpDestination.REPORTS to ("rpt:" to null),
        ErpDestination.COMPLETED_ARCHIVE to ("rpt:" to null)
    )

    fun canAccessDestination(
        member: WorkspaceMember?,
        isAdmin: Boolean,
        destination: ErpDestination
    ): Boolean {
        if (isAdmin) return true
        if (member == null || !member.active || member.role == "pending") return false
        val mapping = DESTINATION_MODULE_PREFIX[destination] ?: return true
        val perms = member.permissions
        if (perms["_mode"] == "NONE") return false
        val granularKeys = perms.keys.filter { it.startsWith("gen:") || it.startsWith("rpt:") }
        if (!isGranularConfigured(perms)) {
            val legacyKey = mapping.second
            if (legacyKey != null && perms.isNotEmpty()) {
                return 'R' in parsePermFlags(perms[legacyKey])
            }
            return true
        }
        return granularKeys.any { it.startsWith(mapping.first) && 'R' in parsePermFlags(perms[it]) }
    }

    fun collectionToModuleKey(collectionName: String): String = when (collectionName) {
        "company_info", "config_masters" -> "Configuration"
        "employees", "members" -> "User Master"
        "parties" -> "Account Master"
        "items", "bom_definitions" -> "Item Master"
        "purchase_orders", "vendor_rates" -> "Purchase"
        "store_transactions", "gate_and_audit_records" -> "Store"
        "prcs", "process_logs", "outsource_challans", "shift_attendance", "tooling_assets" -> "Production"
        "machine_downtime" -> "Maintenance"
        "qc_records", "qa_compliance_records", "valve_serials", "capa_records", "ibr_mtcs", "ibr_logs", "ibr_moves", "ibr_orders" -> "Quality & NDT"
        "dispatches", "sales_docs", "crm_and_service_records" -> "Packing & Dispatch"
        "finance_vouchers", "factory_expenses", "banking_compliance_records", "payroll_records" -> "Account Master"
        else -> "Configuration"
    }

    fun authenticUserMasterDefaults(): List<Pair<String, ConfigMasterRecord>> {
        val list = mutableListOf<Pair<String, ConfigMasterRecord>>()

        // 3 User Categories
        list += "usr_cat_office" to ConfigMasterRecord(
            masterType = "USER_CATEGORY",
            code = "CAT-OFFICE",
            name = "Office Staff",
            flagA = false,
            details = "Overtime: No"
        )
        list += "usr_cat_worker" to ConfigMasterRecord(
            masterType = "USER_CATEGORY",
            code = "CAT-WORKER",
            name = "Worker",
            flagA = true,
            details = "Overtime: Yes"
        )
        list += "usr_cat_qc" to ConfigMasterRecord(
            masterType = "USER_CATEGORY",
            code = "CAT-QC",
            name = "Quality Inspector",
            flagA = true,
            details = "Overtime: Yes"
        )

        // 8 Departments starting with Administration
        val departments = listOf(
            Triple("usr_dept_admin", "DEPT-ADM", "Administration" to "Management & ERP Governance"),
            Triple("usr_dept_prod", "DEPT-PRD", "Production" to "CNC, VMC & Valve Machining Floor"),
            Triple("usr_dept_qc", "DEPT-QC", "Quality Control" to "Inward QC, NDT, Hydro Testing & Lab"),
            Triple("usr_dept_store", "DEPT-STR", "Store" to "Raw Material, Tooling & Inventory"),
            Triple("usr_dept_purchase", "DEPT-PUR", "Purchase" to "Procurement, RFQ & Vendor Coordination"),
            Triple("usr_dept_sales", "DEPT-SLS", "Sales" to "Customer Enquiries, Quotations & Orders"),
            Triple("usr_dept_maint", "DEPT-MNT", "Maintenance" to "Preventive & Breakdown Maintenance"),
            Triple("usr_dept_dispatch", "DEPT-DSP", "Dispatch" to "Packing, Logistics & Delivery Challans")
        )
        departments.forEach { (id, code, pair) ->
            list += id to ConfigMasterRecord(
                masterType = "DEPARTMENT",
                code = code,
                name = pair.first,
                details = pair.second
            )
        }

        // Exact 17 authentic designations from GVPL ERP screenshot
        val designations = listOf(
            "Managing Director",
            "Sales Executive",
            "Purchase Executive",
            "Jr. QC Engineer",
            "QA-QC/QMS Incharge",
            "Production Supervisor",
            "QA/NPD Engineer",
            "Dispatch Executive",
            "Store Executive",
            "QC Manager",
            "Operational Director",
            "Sr. QC Engineer",
            "Lab Engineer",
            "Lab Incharge",
            "Operator",
            "Helper",
            "Setter"
        )
        designations.forEachIndexed { idx, name ->
            list += "usr_des_${idx + 1}" to ConfigMasterRecord(
                masterType = "DESIGNATION",
                code = "DES-%02d".format(idx + 1),
                name = name,
                details = ""
            )
        }

        // 2 Shifts with fixed 24-hour math
        val day = ShiftMath.compute("08:00", "20:00", "13:00", "14:00")
        val night = ShiftMath.compute("20:00", "08:00", "01:00", "02:00")

        list += "usr_shift_day" to ConfigMasterRecord(
            masterType = "SHIFT",
            code = "SHIFT-DAY",
            name = "Day Shift",
            entryType = "08:00",
            calcType = "20:00",
            calcOn = "13:00",
            amountEffect = "14:00",
            refCode = day.productionTimeText,
            ledgerName = day.lunchTimeText,
            subtitle = day.shiftHourText,
            numericA = day.shiftMinutes.toDouble(),
            numericB = day.lunchMinutes.toDouble(),
            numericC = day.productionMinutes.toDouble(),
            details = "08:00 to 20:00 (Lunch 13:00-14:00)"
        )
        list += "usr_shift_night" to ConfigMasterRecord(
            masterType = "SHIFT",
            code = "SHIFT-NIGHT",
            name = "Night Shift",
            entryType = "20:00",
            calcType = "08:00",
            calcOn = "01:00",
            amountEffect = "02:00",
            refCode = night.productionTimeText,
            ledgerName = night.lunchTimeText,
            subtitle = night.shiftHourText,
            numericA = night.shiftMinutes.toDouble(),
            numericB = night.lunchMinutes.toDouble(),
            numericC = night.productionMinutes.toDouble(),
            details = "20:00 to 08:00 (Lunch 01:00-02:00)"
        )

        return list
    }
}
