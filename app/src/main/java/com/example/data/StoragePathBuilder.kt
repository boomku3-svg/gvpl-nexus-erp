package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ErpTreeFolder(
    val relativePath: String,
    val label: String,
    val domain: String
) {
    STORE_INWARD("Store/Main_Storage/Inward", "Store Inward (GRN)", "Store"),
    STORE_OUTWARD("Store/Main_Storage/Outward", "Store Outward (Issue)", "Store"),
    STORE_REJECTION("Store/Main_Storage/Rejection", "Store Rejection & Scrap", "Store"),
    STORE_TOTAL_STOCK("Store/Main_Storage/Total_Stock", "Total Stock & Drawings", "Store"),
    STORE_JOB_WORK("Store/Job_Work", "Outsource & Job Work", "Store"),
    QC_MTC_3_1("Quality_Control/MTC_EN_10204_3_1", "EN 10204 3.1 MTC", "Quality_Control"),
    QC_IBR_III_G("Quality_Control/IBR_Form_III_G", "IBR Form III-G", "Quality_Control"),
    QC_NDT_REPORTS("Quality_Control/NDT_Reports", "NDT, TPI & Calibration", "Quality_Control"),
    PROD_CASTING("Production/Casting", "Production - Casting", "Production"),
    PROD_FORGING("Production/Forging", "Production - Forging", "Production"),
    PROD_MACHINING("Production/Machining", "Production - Machining & PRC", "Production"),
    PROD_TESTING("Production/Testing", "Production - Testing & Assembly", "Production"),
    DISPATCH_INVOICES_POS("Dispatch/Invoices_and_POs", "Invoices, POs & Dispatch", "Dispatch"),
    SYSTEM_BACKUPS_JSON("System_Backups/Database_JSON_Snapshots", "Database JSON Snapshots", "System_Backups");

    fun fullPath(rootFolder: String = StoragePathBuilder.DEFAULT_ROOT_FOLDER): String {
        val cleanRoot = StoragePathBuilder.sanitizeRootFolder(rootFolder)
        return "$cleanRoot/$relativePath"
    }
}

object StoragePathBuilder {
    const val DEFAULT_ROOT_FOLDER = "GVPL_ERP"

    val CANONICAL_FOLDERS: List<ErpTreeFolder> = ErpTreeFolder.entries.toList()

    fun sanitizeRootFolder(rootFolder: String?): String {
        val cleaned = rootFolder.orEmpty()
            .trim()
            .trim('/')
            .replace(Regex("[^a-zA-Z0-9._/-]+"), "_")
            .replace(Regex("/+"), "/")
            .trim('/')
        return cleaned.ifBlank { DEFAULT_ROOT_FOLDER }
    }

    fun sanitizeSegment(raw: String?, fallback: String = "file"): String {
        val cleaned = raw.orEmpty()
            .trim()
            .replace(Regex("[^a-zA-Z0-9._-]+"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
        return cleaned.ifBlank { fallback }
    }

    fun resolveTreeFolder(
        categoryPrefix: String? = null,
        hint: String? = null
    ): ErpTreeFolder {
        val token = "${categoryPrefix.orEmpty()} ${hint.orEmpty()}".trim().uppercase(Locale.US)
        return when {
            token.contains("SNAPSHOT") || token.contains("BACKUP") || token.contains("JSON_EXPORT") ->
                ErpTreeFolder.SYSTEM_BACKUPS_JSON
            token.contains("IBR") || token.contains("FORM_III") || token.contains("III_G") ->
                ErpTreeFolder.QC_IBR_III_G
            token.contains("MTC") || token.contains("3_1") || token.contains("EN_10204") || token.contains("VALVE_SERIAL") ->
                ErpTreeFolder.QC_MTC_3_1
            token.contains("NDT") || token.contains("CALIBRATION") || token.contains("NABL") ||
                token.contains("TPI") || token.contains("CAPA") || token.contains("QC") || token.contains("PDI") ->
                ErpTreeFolder.QC_NDT_REPORTS
            token.contains("JOB_WORK") || token.contains("JOBWORK") || token.contains("OUTSOURCE") || token.contains("CHALLAN_OUT") ->
                ErpTreeFolder.STORE_JOB_WORK
            token.contains("REJECTION") || token.contains("SCRAP") ->
                ErpTreeFolder.STORE_REJECTION
            token.contains("OUTWARD") || token.contains("RM_ISSUE") || token.contains("TOOL_ISSUE") || token.contains("ISSUE") ->
                ErpTreeFolder.STORE_OUTWARD
            token.contains("INWARD") || token.contains("GRN") ->
                ErpTreeFolder.STORE_INWARD
            token.contains("CASTING") || token.contains("FOUNDRY") ->
                ErpTreeFolder.PROD_CASTING
            token.contains("FORGING") || token.contains("FORGE") ->
                ErpTreeFolder.PROD_FORGING
            token.contains("TESTING") || token.contains("HYDRO") || token.contains("PNEUMATIC") || token.contains("ASSEMBLY") ->
                ErpTreeFolder.PROD_TESTING
            token.contains("PRODUCTION") || token.contains("PRC") || token.contains("MACHIN") || token.contains("VMC") ->
                ErpTreeFolder.PROD_MACHINING
            token.contains("DISPATCH") || token.contains("INVOICE") || token.contains("PURCHASE") ||
                token.contains("PO_") || token.endsWith("_PO") || token == "PO" ||
                token.contains("BILL") || token.contains("SALES") || token.contains("CHALLAN") ->
                ErpTreeFolder.DISPATCH_INVOICES_POS
            token.contains("TOTAL_STOCK") || token.contains("STOCK") || token.contains("ITEM") ||
                token.contains("DRAWING") || token.contains("CAD") || token.contains("BOM") || token.contains("NPD") ->
                ErpTreeFolder.STORE_TOTAL_STOCK
            else -> ErpTreeFolder.STORE_TOTAL_STOCK
        }
    }

    fun resolveFolderForCollection(collectionName: String): ErpTreeFolder = when (collectionName.trim().lowercase(Locale.US)) {
        "store_transactions", "items", "bom_definitions", "gate_and_audit_records" -> ErpTreeFolder.STORE_TOTAL_STOCK
        "outsource_challans", "vendor_rates" -> ErpTreeFolder.STORE_JOB_WORK
        "ibr_mtcs", "ibr_logs", "ibr_moves", "ibr_orders" -> ErpTreeFolder.QC_IBR_III_G
        "valve_serials" -> ErpTreeFolder.QC_MTC_3_1
        "qc_records", "capa_records", "qa_compliance_records" -> ErpTreeFolder.QC_NDT_REPORTS
        "prcs", "process_logs", "machine_downtime", "tooling_assets", "shift_attendance" -> ErpTreeFolder.PROD_MACHINING
        "sales_docs", "dispatches", "purchase_orders", "finance_vouchers",
        "banking_compliance_records", "crm_and_service_records" -> ErpTreeFolder.DISPATCH_INVOICES_POS
        else -> ErpTreeFolder.SYSTEM_BACKUPS_JSON
    }

    fun buildFileName(
        originalFileName: String,
        categoryPrefix: String = "",
        refNo: String = ""
    ): String {
        val rawName = originalFileName.trim().ifBlank { "ERP_Document.pdf" }
        val dotIdx = rawName.lastIndexOf('.')
        val base = if (dotIdx > 0) rawName.substring(0, dotIdx) else rawName
        val ext = if (dotIdx > 0 && dotIdx < rawName.length - 1) {
            "." + rawName.substring(dotIdx + 1).replace(Regex("[^a-zA-Z0-9]+"), "").take(10)
        } else {
            ""
        }
        val prefix = listOf(categoryPrefix, refNo)
            .map { sanitizeSegment(it, "") }
            .filter { it.isNotBlank() }
            .joinToString("_")
        val cleanBase = sanitizeSegment(base, "ERP_Document")
        val combined = if (prefix.isNotBlank() && !cleanBase.startsWith(prefix, ignoreCase = true)) {
            "${prefix}_$cleanBase"
        } else {
            cleanBase
        }
        return (combined.take(140) + ext).take(160)
    }

    fun buildFilePath(
        rootFolder: String = DEFAULT_ROOT_FOLDER,
        categoryPrefix: String = "",
        refNo: String = "",
        originalFileName: String = "ERP_Document.pdf",
        hint: String = ""
    ): String {
        val folder = resolveTreeFolder(categoryPrefix, hint)
        val fileName = buildFileName(originalFileName, categoryPrefix, refNo)
        return "${folder.fullPath(rootFolder)}/$fileName"
    }

    fun folderSegmentsForFilePath(
        rootFolder: String = DEFAULT_ROOT_FOLDER,
        categoryPrefix: String = "",
        hint: String = ""
    ): List<String> {
        val fullFolder = resolveTreeFolder(categoryPrefix, hint).fullPath(rootFolder)
        return fullFolder.split('/').filter { it.isNotBlank() }
    }

    fun buildDatabaseSnapshotPath(
        rootFolder: String = DEFAULT_ROOT_FOLDER,
        timestampLabel: String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    ): String {
        val safeTs = sanitizeSegment(timestampLabel, "snapshot")
        return "${ErpTreeFolder.SYSTEM_BACKUPS_JSON.fullPath(rootFolder)}/GVPL_ERP_Snapshot_$safeTs.json"
    }

    fun buildCollectionMirrorPath(
        rootFolder: String = DEFAULT_ROOT_FOLDER,
        collectionName: String,
        docId: String = ""
    ): String {
        val safeCol = sanitizeSegment(collectionName, "collection")
        val base = "${ErpTreeFolder.SYSTEM_BACKUPS_JSON.fullPath(rootFolder)}/collections/$safeCol"
        return if (docId.isNotBlank()) {
            "$base/${sanitizeSegment(docId, "doc")}.json"
        } else {
            "$base.json"
        }
    }
}
