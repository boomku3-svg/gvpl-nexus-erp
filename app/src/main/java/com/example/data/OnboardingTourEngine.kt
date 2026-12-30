package com.example.data

import android.content.Context
import java.util.Locale

enum class OnboardingTourProfile(val label: String, val summary: String) {
    ADMIN("Admin & Plant Head", "Governance, live telemetry, approvals, backups, and security controls."),
    STORE("Store & Inventory", "Stock ledgers, inward GRNs, material issues, and reorder thresholds."),
    PRODUCTION("Production & Shop Floor", "PRC routing, heat traceability, stage logs, and QR scanning."),
    QUALITY("Quality & NDT", "Inward QC, Hydro/Pneumatic testing, NDT reports, and NCR control."),
    ACCOUNTS("Accounts & GST Billing", "3-way match, GST invoicing, receivables, and FY reconciliation."),
    GENERAL("GVPL Operator", "Core navigation, universal QR lookup, command search, and alerts.")
}

enum class OnboardingIconKey {
    DASHBOARD,
    SHIELD_LOCK,
    STORE,
    PRODUCTION,
    QUALITY_NDT,
    ACCOUNTS,
    PURCHASE,
    PACKING_DISPATCH,
    QR_SCAN,
    SEARCH,
    BELL_ALERT,
    SETTINGS_GEAR,
    AI_ASSISTANT,
    AUDIT_HISTORY
}

data class OnboardingTourStep(
    val id: String,
    val title: String,
    val description: String,
    val targetDestination: ErpDestination,
    val shortcutHint: String,
    val iconKey: OnboardingIconKey,
    val actionLabel: String
)

object OnboardingTourEngine {
    const val PREFS_NAME = "gvpl_onboarding_prefs_v1"
    const val KEY_COMPLETED_UIDS = "completed_uids_csv"

    fun resolveTourProfile(
        role: String?,
        department: String?,
        isAdmin: Boolean = false
    ): OnboardingTourProfile {
        val normRole = role.orEmpty().trim().lowercase(Locale.US)
        val normDept = department.orEmpty().trim().lowercase(Locale.US)
        if (isAdmin || normRole == "admin" || normRole == "owner" || normRole == "superadmin") {
            return OnboardingTourProfile.ADMIN
        }
        return when {
            normRole.contains("store") || normRole.contains("inventory") ||
                normDept.contains("store") || normDept.contains("warehouse") ||
                normDept.contains("inventory") -> OnboardingTourProfile.STORE

            normRole.contains("qc") || normRole.contains("quality") || normRole.contains("ndt") ||
                normDept.contains("quality") || normDept.contains("qc") || normDept.contains("ndt") ||
                normDept.contains("testing") -> OnboardingTourProfile.QUALITY

            normRole.contains("account") || normRole.contains("finance") || normRole.contains("billing") ||
                normDept.contains("account") || normDept.contains("finance") || normDept.contains("gst") ||
                normDept.contains("billing") -> OnboardingTourProfile.ACCOUNTS

            normRole.contains("prod") || normRole.contains("operator") || normRole.contains("shop") ||
                normDept.contains("production") || normDept.contains("machin") ||
                normDept.contains("assembly") || normDept.contains("foundry") -> OnboardingTourProfile.PRODUCTION

            else -> OnboardingTourProfile.GENERAL
        }
    }

    fun buildTourSteps(profile: OnboardingTourProfile): List<OnboardingTourStep> {
        return when (profile) {
            OnboardingTourProfile.ADMIN -> listOf(
                OnboardingTourStep(
                    id = "admin_command",
                    title = "Plant Command Dashboard",
                    description = "Monitor live production KPIs, pending approvals, sync health, and low-stock risk across your active financial year.",
                    targetDestination = ErpDestination.DASHBOARD,
                    shortcutHint = "Ctrl+K to jump anywhere",
                    iconKey = OnboardingIconKey.DASHBOARD,
                    actionLabel = "Open Dashboard"
                ),
                OnboardingTourStep(
                    id = "admin_users",
                    title = "RBAC & Approval Governance",
                    description = "Approve newly signed-in staff, assign role permissions, and enforce strict admin re-authentication before escalating privileges.",
                    targetDestination = ErpDestination.USER_MASTER,
                    shortcutHint = "Sensitive changes require re-auth",
                    iconKey = OnboardingIconKey.SHIELD_LOCK,
                    actionLabel = "Open User Master"
                ),
                OnboardingTourStep(
                    id = "admin_alerts",
                    title = "Smart Alerts & Approvals",
                    description = "Review stockout warnings, overdue POs, QC holds, and pending multi-module approvals from a single prioritized queue.",
                    targetDestination = ErpDestination.ALERTS_CENTER,
                    shortcutHint = "Review alerts before shift handoff",
                    iconKey = OnboardingIconKey.BELL_ALERT,
                    actionLabel = "Open Smart Alerts"
                ),
                OnboardingTourStep(
                    id = "admin_audit",
                    title = "Immutable Operations Audit",
                    description = "Trace shift logs, downtime events, and signed admin overrides across the entire plant ledger with timestamped provenance.",
                    targetDestination = ErpDestination.OPERATIONS_LOG,
                    shortcutHint = "Filter by FY, user, or action",
                    iconKey = OnboardingIconKey.AUDIT_HISTORY,
                    actionLabel = "Open Operations Log"
                ),
                OnboardingTourStep(
                    id = "admin_settings",
                    title = "Security, Sessions & Backups",
                    description = "Manage PBKDF2 app PIN lock, revoke active devices remotely, run verified JSON backups, and replay this tour anytime.",
                    targetDestination = ErpDestination.APP_SETTINGS,
                    shortcutHint = "App Settings -> Security / Display",
                    iconKey = OnboardingIconKey.SETTINGS_GEAR,
                    actionLabel = "Open App Settings"
                )
            )

            OnboardingTourProfile.STORE -> listOf(
                OnboardingTourStep(
                    id = "store_hub",
                    title = "Store & Inventory Control",
                    description = "Track live raw material, WIP, and finished goods balances by bin, grade, heat number, and reorder level.",
                    targetDestination = ErpDestination.STORE,
                    shortcutHint = "Check stock before issuing material",
                    iconKey = OnboardingIconKey.STORE,
                    actionLabel = "Open Store"
                ),
                OnboardingTourStep(
                    id = "store_purchase",
                    title = "PO & Inward GRN Workflow",
                    description = "Receive vendor deliveries against approved Purchase Orders with automatic lot and inward QC tracking.",
                    targetDestination = ErpDestination.PURCHASE,
                    shortcutHint = "Verify challan quantity and heat no.",
                    iconKey = OnboardingIconKey.PURCHASE,
                    actionLabel = "Open Purchase"
                ),
                OnboardingTourStep(
                    id = "store_qr",
                    title = "Instant QR Part Lookup",
                    description = "Scan any bin, material tag, or PRC barcode to inspect live stock, movement history, and linked orders immediately.",
                    targetDestination = ErpDestination.DASHBOARD,
                    shortcutHint = "Tap QR button in top header",
                    iconKey = OnboardingIconKey.QR_SCAN,
                    actionLabel = "Go to Header"
                ),
                OnboardingTourStep(
                    id = "store_dispatch",
                    title = "Packing & Dispatch Readiness",
                    description = "Stage cleared valve assemblies for packing lists, challans, and serial-number verified outward dispatch.",
                    targetDestination = ErpDestination.PACKING_DISPATCH,
                    shortcutHint = "Confirm QC release before dispatch",
                    iconKey = OnboardingIconKey.PACKING_DISPATCH,
                    actionLabel = "Open Dispatch"
                )
            )

            OnboardingTourProfile.PRODUCTION -> listOf(
                OnboardingTourStep(
                    id = "prod_prc",
                    title = "Production Route Cards (PRC)",
                    description = "Follow active valve manufacturing batches through machining, assembly, and stage completions with heat traceability.",
                    targetDestination = ErpDestination.PRODUCTION,
                    shortcutHint = "Keep screen awake in Display settings",
                    iconKey = OnboardingIconKey.PRODUCTION,
                    actionLabel = "Open Production"
                ),
                OnboardingTourStep(
                    id = "prod_qr",
                    title = "Shop-Floor QR Scanning",
                    description = "Scan a PRC traveler sheet to jump straight to stage updates, material consumption, and linked quality status.",
                    targetDestination = ErpDestination.DASHBOARD,
                    shortcutHint = "Top-bar QR icon",
                    iconKey = OnboardingIconKey.QR_SCAN,
                    actionLabel = "Go to Header"
                ),
                OnboardingTourStep(
                    id = "prod_quality",
                    title = "Handoff to Quality & NDT",
                    description = "Submit completed machining and assembly lots to inward, hydro, or NDT inspection queues without paper slips.",
                    targetDestination = ErpDestination.QUALITY_NDT,
                    shortcutHint = "Attach heat and serial references",
                    iconKey = OnboardingIconKey.QUALITY_NDT,
                    actionLabel = "Open Quality"
                ),
                OnboardingTourStep(
                    id = "prod_alerts",
                    title = "Material & Downtime Alerts",
                    description = "Spot missing BOM components, delayed outsource returns, and equipment maintenance holds before shift bottlenecks hit.",
                    targetDestination = ErpDestination.ALERTS_CENTER,
                    shortcutHint = "Log downtime under Operations",
                    iconKey = OnboardingIconKey.BELL_ALERT,
                    actionLabel = "Open Smart Alerts"
                )
            )

            OnboardingTourProfile.QUALITY -> listOf(
                OnboardingTourStep(
                    id = "qc_hub",
                    title = "Quality, NDT & Pressure Testing",
                    description = "Record dimensional checks, hydro/pneumatic shell and seat tests, radiography/DPI results, and NCR dispositions.",
                    targetDestination = ErpDestination.QUALITY_NDT,
                    shortcutHint = "Verify gauge calibration dates",
                    iconKey = OnboardingIconKey.QUALITY_NDT,
                    actionLabel = "Open Quality"
                ),
                OnboardingTourStep(
                    id = "qc_prc",
                    title = "Trace Lots Back to PRC",
                    description = "Inspect upstream heat numbers, vendor certificates, and stage operator logs directly from each linked route card.",
                    targetDestination = ErpDestination.PRODUCTION,
                    shortcutHint = "Use QR scan for instant lot lookup",
                    iconKey = OnboardingIconKey.PRODUCTION,
                    actionLabel = "Open Production"
                ),
                OnboardingTourStep(
                    id = "qc_dispatch",
                    title = "Release Gate for Dispatch",
                    description = "Only cleared serial numbers advance to packing lists and customer dispatch certificates for full auditability.",
                    targetDestination = ErpDestination.PACKING_DISPATCH,
                    shortcutHint = "NCR holds block premature dispatch",
                    iconKey = OnboardingIconKey.PACKING_DISPATCH,
                    actionLabel = "Open Dispatch"
                ),
                OnboardingTourStep(
                    id = "qc_reports",
                    title = "Audit-Ready History & Logs",
                    description = "Review historical inspection records and completed order archives across active and prior financial years.",
                    targetDestination = ErpDestination.OPERATIONS_LOG,
                    shortcutHint = "Replay tour in App Settings",
                    iconKey = OnboardingIconKey.AUDIT_HISTORY,
                    actionLabel = "Open Operations Log"
                )
            )

            OnboardingTourProfile.ACCOUNTS -> listOf(
                OnboardingTourStep(
                    id = "acc_billing",
                    title = "Accounts & GST Billing",
                    description = "Manage sales tax invoices, purchase vouchers, GST reconciliation, and payment tracking inside the active FY.",
                    targetDestination = ErpDestination.ACCOUNTS_BILLING,
                    shortcutHint = "Check FY selector in top header",
                    iconKey = OnboardingIconKey.ACCOUNTS,
                    actionLabel = "Open Accounts"
                ),
                OnboardingTourStep(
                    id = "acc_purchase",
                    title = "3-Way Match Verification",
                    description = "Cross-check Purchase Order rates, received GRN quantities, and vendor bills to prevent overpayment or duplicate entries.",
                    targetDestination = ErpDestination.PURCHASE,
                    shortcutHint = "Resolve quantity variances before posting",
                    iconKey = OnboardingIconKey.PURCHASE,
                    actionLabel = "Open Purchase"
                ),
                OnboardingTourStep(
                    id = "acc_search",
                    title = "Global Command & Ledger Search",
                    description = "Jump directly to customers, suppliers, invoices, or reports using universal search without drilling through menus.",
                    targetDestination = ErpDestination.DASHBOARD,
                    shortcutHint = "Ctrl+K / Search button",
                    iconKey = OnboardingIconKey.SEARCH,
                    actionLabel = "Go to Dashboard"
                ),
                OnboardingTourStep(
                    id = "acc_audit",
                    title = "Period Controls & Audit Trail",
                    description = "Verify every voucher edit, reversal, and backup snapshot before monthly GST filing or year-end rollover.",
                    targetDestination = ErpDestination.OPERATIONS_LOG,
                    shortcutHint = "Export safe CSVs anytime",
                    iconKey = OnboardingIconKey.AUDIT_HISTORY,
                    actionLabel = "Open Operations Log"
                )
            )

            OnboardingTourProfile.GENERAL -> listOf(
                OnboardingTourStep(
                    id = "gen_dashboard",
                    title = "GVPL Nexus Workspace",
                    description = "Your live workspace surfaces tasks, sync status, and department KPIs tailored to your assigned ERP permissions.",
                    targetDestination = ErpDestination.DASHBOARD,
                    shortcutHint = "Top-left menu opens all modules",
                    iconKey = OnboardingIconKey.DASHBOARD,
                    actionLabel = "Open Dashboard"
                ),
                OnboardingTourStep(
                    id = "gen_search",
                    title = "Universal Search & Shortcuts",
                    description = "Find items, orders, PRCs, or screens instantly with global search and quick QR scanning from the top toolbar.",
                    targetDestination = ErpDestination.DASHBOARD,
                    shortcutHint = "Use Ctrl+K on keyboard",
                    iconKey = OnboardingIconKey.SEARCH,
                    actionLabel = "Go to Header"
                ),
                OnboardingTourStep(
                    id = "gen_alerts",
                    title = "Alerts & Live Team Updates",
                    description = "Stay ahead of action items, approvals, and critical plant notifications directly inside Smart Alerts.",
                    targetDestination = ErpDestination.ALERTS_CENTER,
                    shortcutHint = "Filter unread operational alerts",
                    iconKey = OnboardingIconKey.BELL_ALERT,
                    actionLabel = "Open Smart Alerts"
                ),
                OnboardingTourStep(
                    id = "gen_settings",
                    title = "Display, Theme & Tour Replay",
                    description = "Switch light/dark mode, adjust density or zoom for shop-floor visibility, and replay this walkthrough anytime.",
                    targetDestination = ErpDestination.APP_SETTINGS,
                    shortcutHint = "App Settings -> Display",
                    iconKey = OnboardingIconKey.SETTINGS_GEAR,
                    actionLabel = "Open App Settings"
                )
            )
        }
    }

    fun nextStepIndex(currentIndex: Int, totalSteps: Int): Int {
        if (totalSteps <= 0) return 0
        return (currentIndex + 1).coerceAtMost(totalSteps - 1)
    }

    fun prevStepIndex(currentIndex: Int): Int = (currentIndex - 1).coerceAtLeast(0)

    fun parseCompletedUids(rawCsv: String?): Set<String> {
        if (rawCsv.isNullOrBlank()) return emptySet()
        return rawCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun serializeCompletedUids(uids: Set<String>): String =
        uids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")

    fun isTourCompleted(context: Context, uid: String?): Boolean {
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isEmpty()) return true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return parseCompletedUids(prefs.getString(KEY_COMPLETED_UIDS, "")).contains(cleanUid)
    }

    fun markTourCompleted(context: Context, uid: String?) {
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = parseCompletedUids(prefs.getString(KEY_COMPLETED_UIDS, "")).toMutableSet()
        updated.add(cleanUid)
        prefs.edit().putString(KEY_COMPLETED_UIDS, serializeCompletedUids(updated)).apply()
    }

    fun resetTourForReplay(context: Context, uid: String?) {
        val cleanUid = uid?.trim().orEmpty()
        if (cleanUid.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = parseCompletedUids(prefs.getString(KEY_COMPLETED_UIDS, "")).toMutableSet()
        updated.remove(cleanUid)
        prefs.edit().putString(KEY_COMPLETED_UIDS, serializeCompletedUids(updated)).apply()
    }
}
