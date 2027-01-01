package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

object ErpConstants {
    const val WORKSPACE_ID = "gvpl-main"
    const val BOOTSTRAPPED_ADMIN_EMAIL = "boomku3@gmail.com"
    const val COLLECTION_AI_LEARNING_MEMORY = "ai_learning_memory"
    const val COLLECTION_STORAGE_CONFIG = "storage_config"

    val FINANCIAL_YEARS: List<String> get() = FinancialYearHelper.buildAvailableFys(emptyList(), null)

    val AI_MODELS = listOf(
        "gemini-4-hydrogen",
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-4-argon"
    )

    // Preserved disabled/legacy model IDs for backwards compatibility with manual key mode
    val LEGACY_AI_MODELS = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-3-flash-preview",
        "gemini-2.0-flash",
        "gemini-flash-latest"
    )

    val PROCESS_STAGES = listOf(
        "RM / Forging / Casting Inward",
        "Cutting",
        "Forging",
        "Shot Blasting",
        "Heat Treatment",
        "Electro Polishing",
        "Phosphating",
        "Ruff Machining",
        "Finish Machining",
        "Drilling",
        "VMC Machining",
        "Welding",
        "Radiography",
        "MPI",
        "UT",
        "DP",
        "PMI",
        "Line Inspection",
        "Final Inspection",
        "Assembly",
        "Testing"
    )

    val FORGED_VALVE_ROUTE = listOf(
        "RM / Forging / Casting Inward",
        "Cutting",
        "Forging",
        "Shot Blasting",
        "Heat Treatment",
        "Ruff Machining",
        "Finish Machining",
        "Drilling",
        "VMC Machining",
        "MPI",
        "PMI",
        "Line Inspection",
        "Assembly",
        "Testing",
        "Final Inspection"
    )

    val CAST_VALVE_ROUTE = listOf(
        "RM / Forging / Casting Inward",
        "Shot Blasting",
        "Radiography",
        "UT",
        "Ruff Machining",
        "Finish Machining",
        "Drilling",
        "VMC Machining",
        "Welding",
        "DP",
        "PMI",
        "Assembly",
        "Testing",
        "Final Inspection"
    )

    val PERMISSION_MODULES = listOf(
        "Configuration",
        "Account Master",
        "Item Master",
        "User Master",
        "Purchase",
        "Store",
        "Production",
        "Quality & NDT",
        "Maintenance",
        "NPD",
        "Packing & Dispatch"
    )

    val CONFIG_MASTER_TYPES = listOf(
        "HSN" to "HSN Master",
        "TAX" to "Tax Master",
        "TAX_CLASS" to "Tax Class",
        "EXPENSE" to "Expense Master",
        "GROUP" to "Group Master",
        "TRANSPORT" to "Transport",
        "TERMS" to "Terms",
        "TEST_TYPE" to "Test Type",
        "CURRENCY" to "Currency Master",
        "ITEM_CATEGORY" to "Item Category",
        "MATERIAL_GRADE" to "Material Grade",
        "SCRAP_GROUP" to "Scrap Group",
        "MACHINE" to "Machine Master",
        "GAUGE" to "Gauges & Instruments",
        "USER_CATEGORY" to "User Category",
        "DEPARTMENT" to "Departments",
        "DESIGNATION" to "Designations",
        "SHIFT" to "Shifts",
        "PROCESS_STAGE" to "Process Master",
        "REJECTION_REASON" to "Rejection Reason",
        "IDLE_REASON" to "Idle Reason",
        "REWORK_REASON" to "Rework Reason",
        "NON_FEASIBILITY_REASON" to "Non Feasibility Reason",
        "MAINTENANCE_ACTIVITY" to "Preventive Activity"
    )
}

enum class ErpDestination(val title: String, val group: String) {
    DASHBOARD("Dashboard", "Core"),
    TEAM_CHAT("Team Chat", "Core"),
    ALERTS_CENTER("Smart Alerts", "Core"),
    AI_ASSISTANT("AI ERP Agent & Auto-Fix", "Core"),
    CONFIGURATION("Configuration", "Masters"),
    ACCOUNT_MASTER("Account Master", "Masters"),
    ITEM_MASTER("Item Master", "Masters"),
    USER_MASTER("User Master", "Masters"),
    PURCHASE("Purchase", "Supply Chain"),
    STORE("Store & Inventory", "Supply Chain"),
    PRODUCTION("Production (PRC)", "Manufacturing"),
    OUTSOURCE("Outsource Challans", "Manufacturing"),
    QUALITY_NDT("Quality, NDT & Testing", "Quality"),
    MAINTENANCE("Maintenance", "Maintenance"),
    SALES("Sales", "Commercial"),
    ACCOUNTS_BILLING("Accounts & GST Billing", "Commercial"),
    NPD("NPD (Engineering)", "Commercial"),
    PACKING_DISPATCH("Packing & Dispatch", "Logistics"),
    REPORTS("Report Hub (30)", "Analytics & Reports"),
    COMPLETED_ARCHIVE("360° Completed Archive", "Analytics & Reports"),
    OPERATIONS_LOG("Shift, Downtime & Audit", "Operations"),
    ENGINEERING_TOOLS("Valve Engineering Tools", "Tools"),
    AI_SETTINGS("AI Settings", "Intelligence"),
    APP_SETTINGS("App Settings & Updates", "System")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class WorkspaceMeta(
    @DocumentId val id: String = "",
    val name: String = "Ghanshyam Valves Private Limited",
    val companyCode: String = "GVPL",
    val financialYear: String = FinancialYearHelper.computeIndianFy(),
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val seeded: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WorkspaceMember(
    @DocumentId val id: String = "",
    val uid: String = "",
    val empCode: String = "",
    val displayName: String = "",
    val email: String = "",
    val role: String = "pending",
    val department: String = "",
    val designation: String = "",
    val active: Boolean = false,
    val online: Boolean = false,
    val lastSeenText: String = "",
    val permissions: Map<String, String> = emptyMap(),
    val memberUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CompanyInfo(
    @DocumentId val id: String = "",
    val companyName: String = "Ghanshyam Valves Private Limited",
    val slogan: String = "GVPL",
    val contactPerson: String = "Mr. Hiren Korat",
    val email: String = "sales@gevalves.in",
    val phone: String = "9327907910",
    val country: String = "India",
    val state: String = "Gujarat",
    val city: String = "Padavala - Rajkot",
    val pincode: String = "360024",
    val address: String = "Survey No. 707, Plot No. 1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat",
    val deliveryCountry: String = "India",
    val deliveryState: String = "Gujarat",
    val deliveryCity: String = "Padavala - Rajkot",
    val deliveryPincode: String = "360024",
    val deliveryAddress: String = "Survey No. 707, Plot No. 1, Opp Captain Tractors, Veraval, Main Road, Padavala, Shapar, Gujarat",
    val udyamRegNo: String = "UDYAM-GJ-20-0107365",
    val cinNo: String = "U29100GJ2020PTC114820",
    val msmeRegNo: String = "MSME-GJ-RJT-0107365",
    val iecNo: String = "AAKCG2599R",
    val gstin: String = "24AAKCG2599R1ZP",
    val panNo: String = "AAKCG2599R",
    val bankName: String = "HDFC Bank Ltd.",
    val bankBranch: String = "Shapar Veraval Industrial Area, Rajkot",
    val accountName: String = "Ghanshyam Valves Private Limited",
    val accountNo: String = "50200048921044",
    val ifscCode: String = "HDFC0004821",
    val swiftCode: String = "HDFCINBBXXX",
    val financialYear: String = FinancialYearHelper.computeIndianFy(),
    val authorizedSignatoryName: String = "Mr. Hiren Korat",
    val authorizedSignatoryTitle: String = "Managing Director",
    val signatureImageDataUrl: String = "",
    val stampImageDataUrl: String = "",
    val useBuiltInDigitalSeal: Boolean = true,
    val exportLutNo: String = "",
    val defaultPortOfLoading: String = "Mundra Port, Gujarat, India",
    val driveRelayUrl: String = "",
    val driveRelaySecret: String = "",
    val driveRelayOwnerEmail: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ConfigMasterRecord(
    @DocumentId val id: String = "",
    val masterType: String = "HSN",
    val code: String = "",
    val name: String = "",
    val subtitle: String = "",
    val category: String = "",
    val status: String = "ACTIVE",
    val numericA: Double = 0.0,
    val numericB: Double = 0.0,
    val numericC: Double = 0.0,
    val flagA: Boolean = false,
    val flagB: Boolean = false,
    val colorCode: String = "",
    val refCode: String = "",
    val details: String = "",
    val entryType: String = "",
    val calcType: String = "",
    val calcOn: String = "",
    val amountEffect: String = "",
    val position: String = "",
    val ledgerName: String = "",
    val parentGroup: String = "",
    val nature: String = "",
    val effectIn: String = "",
    val taxNames: String = "",
    val expenseNames: String = "",
    val symbol: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmployeeRecord(
    @DocumentId val id: String = "",
    val empCode: String = "",
    val name: String = "",
    val category: String = "Office Staff",
    val department: String = "Administration",
    val designation: String = "",
    val shift: String = "Day Shift",
    val phone: String = "",
    val emergencyContact: String = "",
    val email: String = "",
    val joiningDate: String = "",
    val gender: String = "Male",
    val address: String = "",
    val active: Boolean = true,
    val linkedUid: String = "",
    val role: String = "staff",
    val permissions: Map<String, String> = emptyMap(),
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PartyRecord(
    @DocumentId val id: String = "",
    val partyType: String = "CUSTOMER", // CUSTOMER | LEAD | SUPPLIER | VENDOR
    val partyCode: String = "",
    val companyName: String = "",
    val salesExecutive: String = "",
    val contactPerson: String = "",
    val designation: String = "",
    val mobile: String = "",
    val whatsapp: String = "",
    val email: String = "",
    val gstin: String = "",
    val pan: String = "",
    val creditDays: Int = 30,
    val registrationType: String = "Registered",
    val currency: String = "INR",
    val distanceKm: Double = 0.0,
    val country: String = "India",
    val state: String = "Gujarat",
    val city: String = "Rajkot",
    val pincode: String = "360024",
    val address: String = "",
    val extraContacts: String = "",
    val gstDetails: String = "",
    val vendorProcesses: String = "",
    val ledgerGroup: String = "",
    val tdsApplicable: Boolean = false,
    val tdsPercent: Double = 0.0,
    val tcsApplicable: Boolean = false,
    val tcsPercent: Double = 0.0,
    val active: Boolean = true,
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ItemRecord(
    @DocumentId val id: String = "",
    val itemType: String = "FINISH_GOODS",
    val itemCode: String = "",
    val itemName: String = "",
    val category: String = "",
    val groupName: String = "",
    val customerName: String = "",
    val enquiryStatus: String = "EXISTING",
    val materialGrade: String = "",
    val uom: String = "NOS",
    val hsnCode: String = "84818030",
    val gstPercent: Double = 18.0,
    val price: Double = 0.0,
    val weightKg: Double = 0.0,
    val minStockQty: Double = 0.0,
    val stockQty: Double = 0.0,
    val wipQty: Double = 0.0,
    val demandQty: Double = 0.0,
    val poQty: Double = 0.0,
    val pendingQcQty: Double = 0.0,
    val mfgStatus: String = "Regular",
    val makeBrand: String = "",
    val packingType: String = "Box",
    val bomSummary: String = "",
    val imageThumb: String = "",
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val netShortage: Double
        get() = maxOf(0.0, demandQty - (stockQty + wipQty + poQty + pendingQcQty))
}

@Keep
@IgnoreExtraProperties
data class PurchaseDocRecord(
    @DocumentId val id: String = "",
    val docType: String = "PO",
    val docNo: String = "",
    val docDate: String = "",
    val deliveryDate: String = "",
    val partyName: String = "",
    val gstin: String = "",
    val refNo: String = "",
    val refDate: String = "",
    val indentRefNo: String = "",
    val deliveryAddress: String = "",
    val deliveryPincode: String = "",
    val itemName: String = "",
    val uom: String = "NOS",
    val orderQty: Double = 0.0,
    val receiveQty: Double = 0.0,
    val pendingQty: Double = 0.0,
    val rate: Double = 0.0,
    val discount: Double = 0.0,
    val cgstPercent: Double = 9.0,
    val sgstPercent: Double = 9.0,
    val igstPercent: Double = 0.0,
    val tcsPercent: Double = 0.0,
    val tcsAmount: Double = 0.0,
    val tdsPercent: Double = 0.0,
    val tdsAmount: Double = 0.0,
    val roundOff: Double = 0.0,
    val subTotal: Double = 0.0,
    val netAmount: Double = 0.0,
    val leadTimeDays: Int = 7,
    val moq: Double = 1.0,
    val quotNo: String = "",
    val quotDate: String = "",
    val feasible: String = "",
    val quotRemark: String = "",
    val termsText: String = "",
    val status: String = "PENDING",
    val lineItemsText: String = "",
    val remark: String = "",
    val createdByName: String = "",
    val updatedByName: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun normalizeFeasible(raw: Any?): String = when (raw) {
            is Boolean -> if (raw) "YES" else "NO"
            is String -> {
                val t = raw.trim()
                when (t.lowercase()) {
                    "true", "yes", "y" -> "YES"
                    "false", "no", "n" -> "NO"
                    else -> t
                }
            }
            is Number -> if (raw.toDouble() != 0.0) "YES" else "NO"
            else -> ""
        }

        private fun Any?.asSafeString(default: String = ""): String = when (this) {
            null -> default
            is String -> this
            is Boolean -> if (this) "YES" else "NO"
            is Number -> this.toString()
            else -> this.toString()
        }

        private fun Any?.asSafeDouble(default: Double = 0.0): Double = when (this) {
            is Number -> this.toDouble().takeIf { it.isFinite() } ?: default
            is String -> this.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
            else -> default
        }

        private fun Any?.asSafeInt(default: Int = 0): Int = when (this) {
            is Number -> this.toInt()
            is String -> this.trim().toDoubleOrNull()?.toInt() ?: default
            else -> default
        }

        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): PurchaseDocRecord {
            val d = doc.data ?: return PurchaseDocRecord(id = doc.id)
            @Suppress("UNCHECKED_CAST")
            val members = (d["memberUids"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
            return PurchaseDocRecord(
                id = doc.id,
                docType = d["docType"].asSafeString("PO").ifBlank { "PO" },
                docNo = d["docNo"].asSafeString(),
                docDate = d["docDate"].asSafeString(),
                deliveryDate = d["deliveryDate"].asSafeString(),
                partyName = d["partyName"].asSafeString(),
                gstin = d["gstin"].asSafeString(),
                refNo = d["refNo"].asSafeString(),
                refDate = d["refDate"].asSafeString(),
                indentRefNo = d["indentRefNo"].asSafeString(),
                deliveryAddress = d["deliveryAddress"].asSafeString(),
                deliveryPincode = d["deliveryPincode"].asSafeString(),
                itemName = d["itemName"].asSafeString(),
                uom = d["uom"].asSafeString("NOS").ifBlank { "NOS" },
                orderQty = d["orderQty"].asSafeDouble(0.0),
                receiveQty = d["receiveQty"].asSafeDouble(0.0),
                pendingQty = d["pendingQty"].asSafeDouble(0.0),
                rate = d["rate"].asSafeDouble(0.0),
                discount = d["discount"].asSafeDouble(0.0),
                cgstPercent = d["cgstPercent"].asSafeDouble(9.0),
                sgstPercent = d["sgstPercent"].asSafeDouble(9.0),
                igstPercent = d["igstPercent"].asSafeDouble(0.0),
                tcsPercent = d["tcsPercent"].asSafeDouble(0.0),
                tcsAmount = d["tcsAmount"].asSafeDouble(0.0),
                tdsPercent = d["tdsPercent"].asSafeDouble(0.0),
                tdsAmount = d["tdsAmount"].asSafeDouble(0.0),
                roundOff = d["roundOff"].asSafeDouble(0.0),
                subTotal = d["subTotal"].asSafeDouble(0.0),
                netAmount = d["netAmount"].asSafeDouble(0.0),
                leadTimeDays = d["leadTimeDays"].asSafeInt(7),
                moq = d["moq"].asSafeDouble(1.0),
                quotNo = d["quotNo"].asSafeString(),
                quotDate = d["quotDate"].asSafeString(),
                feasible = normalizeFeasible(d["feasible"]),
                quotRemark = d["quotRemark"].asSafeString(),
                termsText = d["termsText"].asSafeString(),
                status = d["status"].asSafeString("PENDING").ifBlank { "PENDING" },
                lineItemsText = d["lineItemsText"].asSafeString(),
                remark = d["remark"].asSafeString(),
                createdByName = d["createdByName"].asSafeString(),
                updatedByName = d["updatedByName"].asSafeString(),
                memberUids = members,
                createdBy = d["createdBy"].asSafeString(),
                createdAt = SnapshotCoercion.ts(doc, "createdAt"),
                updatedAt = SnapshotCoercion.ts(doc, "updatedAt")
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class StoreTxnRecord(
    @DocumentId val id: String = "",
    val txnType: String = "GRN",
    val docNo: String = "",
    val txnDate: String = "",
    val grnType: String = "",
    val partyName: String = "",
    val poNo: String = "",
    val prcNo: String = "",
    val challanInvNo: String = "",
    val challanInvDate: String = "",
    val itemName: String = "",
    val itemCategory: String = "",
    val uom: String = "NOS",
    val location: String = "Main Store",
    val rack: String = "RM A-1",
    val heatBatchNo: String = "",
    val qty: Double = 0.0,
    val returnQty: Double = 0.0,
    val acceptedQty: Double = 0.0,
    val rejectedQty: Double = 0.0,
    val missedQty: Double = 0.0,
    val scrapQty: Double = 0.0,
    val returnedDate: String = "",
    val stockBefore: Double = 0.0,
    val price: Double = 0.0,
    val returnable: Boolean = false,
    val finalStore: Boolean = false,
    val issuedTo: String = "",
    val allocationTarget: String = "",
    val soNo: String = "",
    val soLineKey: String = "",
    val allocatedSerials: String = "",
    val lineItemsText: String = "",
    val status: String = "COMPLETED",
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PrcRecord(
    @DocumentId val id: String = "",
    val prcNo: String = "",
    val prcDate: String = "",
    val targetDate: String = "",
    val customerName: String = "SELF",
    val soNo: String = "",
    val soDate: String = "",
    val custPoNo: String = "",
    val productName: String = "",
    val valveCategory: String = "FORGED",
    val mfgRoute: String = "REGULAR",
    val prcType: String = "REGULAR",
    val batchNo: String = "",
    val heatNo: String = "",
    val qty: Double = 0.0,
    val completedQty: Double = 0.0,
    val rejectedQty: Double = 0.0,
    val currentStage: String = "Cutting",
    val pendingQcQty: Double = 0.0,
    val stageStockQty: Double = 0.0,
    val status: String = "PLANNING",
    val revisionNo: String = "R0",
    val instruction: String = "",
    val remark: String = "",
    val orderValue: Double = 0.0,
    val requiredMaterialsJson: String = "",
    val processRouteJson: String = "",
    val issuedQty: Double = 0.0,
    val allocationTarget: String = "",
    val soLineKey: String = "",
    val allocatedSerials: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ProcessLogRecord(
    @DocumentId val id: String = "",
    val prcId: String = "",
    val prcNo: String = "",
    val productName: String = "",
    val batchNo: String = "",
    val stageName: String = "Cutting",
    val processFrom: String = "",
    val nextStage: String = "",
    val actionType: String = "ACCEPT",
    val logDate: String = "",
    val acceptedQty: Double = 0.0,
    val rejectedQty: Double = 0.0,
    val pendingQty: Double = 0.0,
    val operatorName: String = "",
    val machineName: String = "",
    val shiftName: String = "",
    val reasonCode: String = "",
    val reasonText: String = "",
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OutsourceChallanRecord(
    @DocumentId val id: String = "",
    val challanNo: String = "",
    val challanDate: String = "",
    val deliveryDate: String = "",
    val vendorName: String = "",
    val prcNo: String = "",
    val productName: String = "",
    val processName: String = "Cutting",
    val batchNo: String = "",
    val hsnCode: String = "73261990",
    val materialGrade: String = "ASTM A 105",
    val descriptionOfGoods: String = "Forged Artical",
    val challanQty: Double = 0.0,
    val okQty: Double = 0.0,
    val rejQty: Double = 0.0,
    val wpReturnQty: Double = 0.0,
    val pendingQty: Double = 0.0,
    val rate: Double = 0.0,
    val approxRate: Double = 0.0,
    val materialWeight: Double = 0.0,
    val materialPrice: Double = 0.0,
    val preProcessCost: Double = 0.0,
    val materialValue: Double = 0.0,
    val nextProcess: String = "",
    val nextProcessQty: Double = 0.0,
    val netWeightBefore: Double = 0.0,
    val scrapWeight: Double = 0.0,
    val processLost: Double = 0.0,
    val netWeightAfter: Double = 0.0,
    val transportName: String = "",
    val vehicleNo: String = "",
    val status: String = "PENDING",
    val remark: String = "",
    val allocationTarget: String = "",
    val soNo: String = "",
    val soLineKey: String = "",
    val allocatedSerials: String = "",
    val transferType: String = "", // "" | DIRECT | V2V_TRANSFER
    val sourceChallanId: String = "",
    val sourceChallanNo: String = "",
    val fromVendorName: String = "",
    val nextChallanId: String = "",
    val nextChallanNo: String = "",
    val expectedReturnDate: String = "",
    val carriedMaterialValue: Double = 0.0,
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class QcRecord(
    @DocumentId val id: String = "",
    val reportNo: String = "",
    val inspectionDate: String = "",
    val prcNo: String = "",
    val batchNo: String = "",
    val heatNo: String = "",
    val productName: String = "",
    val customerName: String = "",
    val testCategory: String = "HYDRO_PNEUMATIC",
    val testMethod: String = "HYDROSTATIC_SHELL",
    val standardSpec: String = "API 598 / ASME B16.34",
    val shellPressureBar: Double = 207.0,
    val seatPressureBar: Double = 152.0,
    val pneumaticPressureBar: Double = 6.0,
    val holdTimeSec: Int = 60,
    val inspectedQty: Double = 0.0,
    val acceptedQty: Double = 0.0,
    val rejectedQty: Double = 0.0,
    val inspectorName: String = "",
    val result: String = "PASS",
    val remarks: String = "",
    // Quality Suite extended fields (Inward QC, Rejection Review, SAR/IPR, Vendor, PDI, Final, Gauges, QC Challan)
    val qcModule: String = "HYDRO_NDT",
    val subStatus: String = "",
    val refDocNo: String = "",
    val partyName: String = "",
    val processName: String = "",
    val machineName: String = "",
    val operatorName: String = "",
    val inspectionTime: String = "",
    val samplingQty: Double = 0.0,
    val decision: String = "",
    val detailsJson: String = "",
    val reportImageThumb: String = "",
    val photoProofDataUrl: String = "",
    val photoCaption: String = "",
    val consequenceApplied: Boolean = false,
    val allocatedSerials: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DispatchRecord(
    @DocumentId val id: String = "",
    val dispatchNo: String = "",
    val dispatchDate: String = "",
    val targetDate: String = "",
    val prcNo: String = "",
    val customerName: String = "",
    val soNo: String = "",
    val invoiceNo: String = "",
    val packingMaterial: String = "18*11*12 inch Box",
    val boxCount: Int = 1,
    val totalQty: Double = 0.0,
    val netWeightKg: Double = 0.0,
    val grossWeightKg: Double = 0.0,
    val transportName: String = "CHAUDHARY PARCEL",
    val vehicleNo: String = "",
    val lrNo: String = "",
    val boxDetailsText: String = "",
    val status: String = "PACKING",
    val remark: String = "",
    // Sales Packing & Delivery Challan extended fields
    val recordType: String = "DELIVERY_CHALLAN", // PACKING | DELIVERY_CHALLAN
    val productName: String = "",
    val qtyPerBox: Double = 0.0,
    val packingStandard: String = "",
    val customerGstin: String = "",
    val poNo: String = "",
    val poDate: String = "",
    val shipTo: String = "",
    val itemsJson: String = "",
    val batchDetailsJson: String = "",
    val allocatedSerials: String = "",
    val photoProofDataUrl: String = "",
    val photoCaption: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): DispatchRecord {
            val d = doc.data ?: return DispatchRecord(id = doc.id)
            return DispatchRecord(
                id = doc.id,
                dispatchNo = SnapshotCoercion.str(d["dispatchNo"]),
                dispatchDate = SnapshotCoercion.str(d["dispatchDate"]),
                targetDate = SnapshotCoercion.str(d["targetDate"]),
                prcNo = SnapshotCoercion.str(d["prcNo"]),
                customerName = SnapshotCoercion.str(d["customerName"]),
                soNo = SnapshotCoercion.str(d["soNo"]),
                invoiceNo = SnapshotCoercion.str(d["invoiceNo"]),
                packingMaterial = SnapshotCoercion.str(d["packingMaterial"], "18*11*12 inch Box"),
                boxCount = SnapshotCoercion.intVal(d["boxCount"], 1),
                totalQty = SnapshotCoercion.dbl(d["totalQty"], 0.0),
                netWeightKg = SnapshotCoercion.dbl(d["netWeightKg"], 0.0),
                grossWeightKg = SnapshotCoercion.dbl(d["grossWeightKg"], 0.0),
                transportName = SnapshotCoercion.str(d["transportName"], "CHAUDHARY PARCEL"),
                vehicleNo = SnapshotCoercion.str(d["vehicleNo"]),
                lrNo = SnapshotCoercion.str(d["lrNo"]),
                boxDetailsText = SnapshotCoercion.str(d["boxDetailsText"]),
                status = SnapshotCoercion.str(d["status"], "PACKING").ifBlank { "PACKING" },
                remark = SnapshotCoercion.str(d["remark"]),
                recordType = SnapshotCoercion.str(d["recordType"], "DELIVERY_CHALLAN").ifBlank { "DELIVERY_CHALLAN" },
                productName = SnapshotCoercion.str(d["productName"]),
                qtyPerBox = SnapshotCoercion.dbl(d["qtyPerBox"], 0.0),
                packingStandard = SnapshotCoercion.str(d["packingStandard"]),
                customerGstin = SnapshotCoercion.str(d["customerGstin"]),
                poNo = SnapshotCoercion.str(d["poNo"]),
                poDate = SnapshotCoercion.str(d["poDate"]),
                shipTo = SnapshotCoercion.str(d["shipTo"]),
                itemsJson = SnapshotCoercion.jsonArrayStr(d["itemsJson"]),
                batchDetailsJson = SnapshotCoercion.jsonArrayStr(d["batchDetailsJson"]),
                allocatedSerials = SnapshotCoercion.str(d["allocatedSerials"]),
                photoProofDataUrl = SnapshotCoercion.str(d["photoProofDataUrl"]),
                photoCaption = SnapshotCoercion.str(d["photoCaption"]),
                memberUids = SnapshotCoercion.members(d["memberUids"]),
                createdBy = SnapshotCoercion.str(d["createdBy"]),
                createdAt = SnapshotCoercion.ts(doc, "createdAt"),
                updatedAt = SnapshotCoercion.ts(doc, "updatedAt")
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class SalesDocRecord(
    @DocumentId val id: String = "",
    val docType: String = "ENQUIRY", // ENQUIRY | QUOTATION | SALES_ORDER
    val docNo: String = "",
    val docDate: String = "",
    val revNo: String = "00",
    val customerName: String = "",
    val customerGstin: String = "",
    val currency: String = "INR",
    val gstType: String = "LOCAL", // LOCAL | INTERSTATE | WITHOUT_GST
    val refNo: String = "",
    val refDate: String = "",
    val deliveryDate: String = "",
    val sourceDocId: String = "",
    val sourceDocNo: String = "",
    val feasibleStatus: String = "PENDING", // PENDING | FEASIBLE | NOT_FEASIBLE
    val status: String = "PENDING", // PENDING | APPROVED | COMPLETED | REGRETTED | CANCELLED | SHORT_CLOSED
    val itemsJson: String = "",
    val subTotal: Double = 0.0,
    val freightAmount: Double = 0.0,
    val packingAmount: Double = 0.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val roundOffAmount: Double = 0.0,
    val netAmount: Double = 0.0,
    val termsAndConditions: String = "",
    val approvedBy: String = "",
    val approvedDate: String = "",
    val createdByName: String = "",
    val updatedByName: String = "",
    val serialMode: String = "", // "" | AUTO | CUSTOM | NONE
    val serialSummary: String = "",
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        fun fromSnapshot(doc: com.google.firebase.firestore.DocumentSnapshot): SalesDocRecord {
            val d = doc.data ?: return SalesDocRecord(id = doc.id)
            return SalesDocRecord(
                id = doc.id,
                docType = SnapshotCoercion.str(d["docType"], "ENQUIRY").ifBlank { "ENQUIRY" },
                docNo = SnapshotCoercion.str(d["docNo"]),
                docDate = SnapshotCoercion.str(d["docDate"]),
                revNo = SnapshotCoercion.str(d["revNo"], "00").ifBlank { "00" },
                customerName = SnapshotCoercion.str(d["customerName"]),
                customerGstin = SnapshotCoercion.str(d["customerGstin"]),
                currency = SnapshotCoercion.str(d["currency"], "INR").ifBlank { "INR" },
                gstType = SnapshotCoercion.str(d["gstType"], "LOCAL").ifBlank { "LOCAL" },
                refNo = SnapshotCoercion.str(d["refNo"]),
                refDate = SnapshotCoercion.str(d["refDate"]),
                deliveryDate = SnapshotCoercion.str(d["deliveryDate"]),
                sourceDocId = SnapshotCoercion.str(d["sourceDocId"]),
                sourceDocNo = SnapshotCoercion.str(d["sourceDocNo"]),
                feasibleStatus = SnapshotCoercion.str(d["feasibleStatus"], "PENDING").ifBlank { "PENDING" },
                status = SnapshotCoercion.str(d["status"], "PENDING").ifBlank { "PENDING" },
                itemsJson = SnapshotCoercion.jsonArrayStr(d["itemsJson"]),
                subTotal = SnapshotCoercion.dbl(d["subTotal"], 0.0),
                freightAmount = SnapshotCoercion.dbl(d["freightAmount"], 0.0),
                packingAmount = SnapshotCoercion.dbl(d["packingAmount"], 0.0),
                cgstAmount = SnapshotCoercion.dbl(d["cgstAmount"], 0.0),
                sgstAmount = SnapshotCoercion.dbl(d["sgstAmount"], 0.0),
                igstAmount = SnapshotCoercion.dbl(d["igstAmount"], 0.0),
                roundOffAmount = SnapshotCoercion.dbl(d["roundOffAmount"], 0.0),
                netAmount = SnapshotCoercion.dbl(d["netAmount"], 0.0),
                termsAndConditions = SnapshotCoercion.str(d["termsAndConditions"]),
                approvedBy = SnapshotCoercion.str(d["approvedBy"]),
                approvedDate = SnapshotCoercion.str(d["approvedDate"]),
                createdByName = SnapshotCoercion.str(d["createdByName"]),
                updatedByName = SnapshotCoercion.str(d["updatedByName"]),
                serialMode = SnapshotCoercion.str(d["serialMode"]),
                serialSummary = SnapshotCoercion.str(d["serialSummary"]),
                remark = SnapshotCoercion.str(d["remark"]),
                memberUids = SnapshotCoercion.members(d["memberUids"]),
                createdBy = SnapshotCoercion.str(d["createdBy"]),
                createdAt = SnapshotCoercion.ts(doc, "createdAt"),
                updatedAt = SnapshotCoercion.ts(doc, "updatedAt")
            )
        }
    }
}

object SnapshotCoercion {
    fun ts(
        doc: com.google.firebase.firestore.DocumentSnapshot,
        field: String
    ): Timestamp? = try {
        doc.getTimestamp(field, com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
    } catch (_: RuntimeException) {
        null
    }

    fun str(raw: Any?, default: String = ""): String = when (raw) {
        null -> default
        is String -> raw
        is Boolean -> if (raw) "true" else "false"
        is Number -> raw.toString()
        else -> runCatching { raw.toString() }.getOrDefault(default)
    }

    fun dbl(raw: Any?, default: Double = 0.0): Double = when (raw) {
        is Number -> raw.toDouble().takeIf { it.isFinite() } ?: default
        is String -> raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: default
        is Boolean -> if (raw) 1.0 else 0.0
        else -> default
    }

    fun intVal(raw: Any?, default: Int = 0): Int = when (raw) {
        is Number -> raw.toInt()
        is String -> raw.trim().toDoubleOrNull()?.toInt() ?: default
        is Boolean -> if (raw) 1 else 0
        else -> default
    }

    fun longVal(raw: Any?, default: Long = 0L): Long = when (raw) {
        is Number -> raw.toLong()
        is String -> raw.trim().toDoubleOrNull()?.toLong() ?: default
        is Boolean -> if (raw) 1L else 0L
        else -> default
    }

    fun boolVal(raw: Any?, default: Boolean = false): Boolean = when (raw) {
        is Boolean -> raw
        is String -> when (raw.trim().lowercase()) {
            "true", "1", "yes" -> true
            "false", "0", "no" -> false
            else -> default
        }
        is Number -> raw.toDouble() != 0.0
        else -> default
    }

    private fun appendJsonEscaped(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(java.util.Locale.US, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private fun appendJsonValue(sb: StringBuilder, raw: Any?) {
        when (raw) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (raw) "true" else "false")
            is Number -> {
                val d = raw.toDouble()
                if (!d.isFinite()) sb.append("null")
                else if (raw is Int || raw is Long || raw is Short || raw is Byte) sb.append(raw.toString())
                else if (d == d.toLong().toDouble()) sb.append(d.toLong().toString())
                else sb.append(raw.toString())
            }
            is String -> appendJsonEscaped(sb, raw)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                raw.forEach { (k, v) ->
                    val ks = k?.toString()?.takeIf { it.isNotBlank() } ?: return@forEach
                    if (!first) sb.append(',')
                    first = false
                    appendJsonEscaped(sb, ks)
                    sb.append(':')
                    appendJsonValue(sb, v)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                raw.forEach { item ->
                    if (!first) sb.append(',')
                    first = false
                    appendJsonValue(sb, item)
                }
                sb.append(']')
            }
            else -> appendJsonEscaped(sb, raw.toString())
        }
    }

    fun jsonArrayStr(raw: Any?, default: String = ""): String = when (raw) {
        null -> default
        is String -> raw
        is List<*>, is Map<*, *> -> StringBuilder().apply { appendJsonValue(this, raw) }.toString()
        else -> default
    }

    fun strMap(raw: Any?): Map<String, String> {
        val m = raw as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, String>(m.size)
        m.forEach { (k, v) ->
            val keyStr = k?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
            val valStr = when (v) {
                null -> ""
                is String -> v
                else -> v.toString()
            }
            out[keyStr] = valStr
        }
        return out
    }

    fun legacyFlags(raw: Any?): LegacyFeatureFlags {
        val m = raw as? Map<*, *> ?: return LegacyFeatureFlags()
        return LegacyFeatureFlags(
            legacyAllYearsUnfiltered = boolVal(m["legacyAllYearsUnfiltered"], false),
            legacySubstringMrpMatch = boolVal(m["legacySubstringMrpMatch"], false),
            legacyAdminDeleteBypass = boolVal(m["legacyAdminDeleteBypass"], false),
            legacyStaticAiMode = boolVal(m["legacyStaticAiMode"], false)
        )
    }

    fun members(raw: Any?): List<String> =
        (raw as? List<*>)?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } } ?: emptyList()
}

// Helper extensions for strict 1:1 rules-aligned create payloads (never include "id")
fun CompanyInfo.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "companyName" to companyName,
    "slogan" to slogan,
    "contactPerson" to contactPerson,
    "email" to email,
    "phone" to phone,
    "country" to country,
    "state" to state,
    "city" to city,
    "pincode" to pincode,
    "address" to address,
    "deliveryCountry" to deliveryCountry,
    "deliveryState" to deliveryState,
    "deliveryCity" to deliveryCity,
    "deliveryPincode" to deliveryPincode,
    "deliveryAddress" to deliveryAddress,
    "udyamRegNo" to udyamRegNo,
    "cinNo" to cinNo,
    "msmeRegNo" to msmeRegNo,
    "iecNo" to iecNo,
    "gstin" to gstin,
    "panNo" to panNo,
    "bankName" to bankName,
    "bankBranch" to bankBranch,
    "accountName" to accountName,
    "accountNo" to accountNo,
    "ifscCode" to ifscCode,
    "swiftCode" to swiftCode,
    "financialYear" to financialYear,
    "authorizedSignatoryName" to authorizedSignatoryName.trim().take(120),
    "authorizedSignatoryTitle" to authorizedSignatoryTitle.trim().take(120),
    "signatureImageDataUrl" to signatureImageDataUrl,
    "stampImageDataUrl" to stampImageDataUrl,
    "useBuiltInDigitalSeal" to useBuiltInDigitalSeal,
    "exportLutNo" to exportLutNo.trim().take(80),
    "defaultPortOfLoading" to defaultPortOfLoading.trim().take(100),
    "driveRelayUrl" to driveRelayUrl.trim().take(500),
    "driveRelaySecret" to driveRelaySecret.trim().take(160),
    "driveRelayOwnerEmail" to driveRelayOwnerEmail.trim().take(160),
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class PayrollRecord(
    @DocumentId val id: String = "",
    val recordType: String = "PAYROLL_SLIP", // PAYROLL_SLIP | ADVANCE_UPAD | LEAVE_ENTRY | HOLIDAY
    val docNo: String = "",
    val monthKey: String = "", // YYYY-MM
    val recordDate: String = "",
    val empCode: String = "",
    val employeeName: String = "",
    val department: String = "",
    val presentDays: Double = 0.0,
    val absentDays: Double = 0.0,
    val leaveDays: Double = 0.0,
    val otHours: Double = 0.0,
    val basicSalary: Double = 0.0,
    val otAmount: Double = 0.0,
    val allowances: Double = 0.0,
    val grossSalary: Double = 0.0,
    val advanceAmount: Double = 0.0,
    val advanceDeducted: Double = 0.0,
    val pfAmount: Double = 0.0,
    val esicAmount: Double = 0.0,
    val ptAmount: Double = 0.0,
    val otherDeductions: Double = 0.0,
    val netPayable: Double = 0.0,
    val paymentMode: String = "BANK",
    val paymentRef: String = "",
    val leaveType: String = "",
    val fromDate: String = "",
    val toDate: String = "",
    val status: String = "GENERATED", // GENERATED | PAID | APPROVED | OPEN | REJECTED | CLOSED
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun PayrollRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "recordType" to recordType.trim().ifBlank { "PAYROLL_SLIP" },
    "docNo" to docNo.trim().take(60),
    "monthKey" to monthKey.trim().take(16),
    "recordDate" to recordDate.trim().take(32),
    "empCode" to empCode.trim().take(40),
    "employeeName" to employeeName.trim().take(140),
    "department" to department.trim().take(80),
    "presentDays" to presentDays,
    "absentDays" to absentDays,
    "leaveDays" to leaveDays,
    "otHours" to otHours,
    "basicSalary" to basicSalary,
    "otAmount" to otAmount,
    "allowances" to allowances,
    "grossSalary" to grossSalary,
    "advanceAmount" to advanceAmount,
    "advanceDeducted" to advanceDeducted,
    "pfAmount" to pfAmount,
    "esicAmount" to esicAmount,
    "ptAmount" to ptAmount,
    "otherDeductions" to otherDeductions,
    "netPayable" to netPayable,
    "paymentMode" to paymentMode.trim().take(40),
    "paymentRef" to paymentRef.trim().take(80),
    "leaveType" to leaveType.trim().take(40),
    "fromDate" to fromDate.trim().take(32),
    "toDate" to toDate.trim().take(32),
    "status" to status.trim().ifBlank { "GENERATED" },
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class GateAndAuditRecord(
    @DocumentId val id: String = "",
    val recordType: String = "GATE_INWARD", // GATE_INWARD | GATE_OUTWARD | VISITOR | RGP | NRGP | STOCK_AUDIT | SCRAP_REGISTER
    val docNo: String = "",
    val entryDate: String = "",
    val entryTime: String = "",
    val partyName: String = "",
    val vehicleNo: String = "",
    val driverName: String = "",
    val driverPhone: String = "",
    val lrNo: String = "",
    val refDocNo: String = "",
    val itemName: String = "",
    val alloyGrade: String = "",
    val qty: Double = 0.0,
    val uom: String = "NOS",
    val grossWeightKg: Double = 0.0,
    val tareWeightKg: Double = 0.0,
    val netWeightKg: Double = 0.0,
    val ratePerUnit: Double = 0.0,
    val totalValue: Double = 0.0,
    val expectedReturnDate: String = "",
    val actualReturnDate: String = "",
    val systemQty: Double = 0.0,
    val physicalQty: Double = 0.0,
    val varianceQty: Double = 0.0,
    val approvalStatus: String = "NA", // NA | PENDING | APPROVED | REJECTED
    val approvedBy: String = "",
    val status: String = "OPEN", // OPEN | IN_PLANT | OUT | RETURNED | CLOSED | SOLD
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun GateAndAuditRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "recordType" to recordType.trim().ifBlank { "GATE_INWARD" },
    "docNo" to docNo.trim().take(60),
    "entryDate" to entryDate.trim().take(32),
    "entryTime" to entryTime.trim().take(24),
    "partyName" to partyName.trim().take(180),
    "vehicleNo" to vehicleNo.trim().take(40),
    "driverName" to driverName.trim().take(120),
    "driverPhone" to driverPhone.trim().take(32),
    "lrNo" to lrNo.trim().take(60),
    "refDocNo" to refDocNo.trim().take(80),
    "itemName" to itemName.trim().take(220),
    "alloyGrade" to alloyGrade.trim().take(80),
    "qty" to qty,
    "uom" to uom.trim().ifBlank { "NOS" }.take(24),
    "grossWeightKg" to grossWeightKg,
    "tareWeightKg" to tareWeightKg,
    "netWeightKg" to netWeightKg,
    "ratePerUnit" to ratePerUnit,
    "totalValue" to totalValue,
    "expectedReturnDate" to expectedReturnDate.trim().take(32),
    "actualReturnDate" to actualReturnDate.trim().take(32),
    "systemQty" to systemQty,
    "physicalQty" to physicalQty,
    "varianceQty" to varianceQty,
    "approvalStatus" to approvalStatus.trim().ifBlank { "NA" },
    "approvedBy" to approvedBy.trim().take(120),
    "status" to status.trim().ifBlank { "OPEN" },
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class ToolingAssetRecord(
    @DocumentId val id: String = "",
    val assetType: String = "FOUNDRY_PATTERN", // FOUNDRY_PATTERN | FORGING_DIE | FIXTURE_MOULD | TOOL_CONSUMPTION
    val assetCode: String = "",
    val assetName: String = "",
    val valveSizeRating: String = "",
    val alloyGrade: String = "",
    val locationType: String = "IN_PLANT", // IN_PLANT | VENDOR_FOUNDRY | TOOL_ROOM | UNDER_REPAIR
    val custodianVendor: String = "",
    val currentShots: Double = 0.0,
    val maxLifeShots: Double = 5000.0,
    val qty: Double = 1.0,
    val uom: String = "NOS",
    val unitCost: Double = 0.0,
    val machineName: String = "",
    val operatorName: String = "",
    val prcNo: String = "",
    val lastMaintDate: String = "",
    val nextMaintDate: String = "",
    val status: String = "ACTIVE", // ACTIVE | MAINTENANCE_DUE | RE_SINK_REQUIRED | SCRAPPED
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun ToolingAssetRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "assetType" to assetType.trim().ifBlank { "FOUNDRY_PATTERN" },
    "assetCode" to assetCode.trim().take(60),
    "assetName" to assetName.trim().take(200),
    "valveSizeRating" to valveSizeRating.trim().take(80),
    "alloyGrade" to alloyGrade.trim().take(80),
    "locationType" to locationType.trim().ifBlank { "IN_PLANT" }.take(40),
    "custodianVendor" to custodianVendor.trim().take(180),
    "currentShots" to kotlin.math.max(0, kotlin.math.round(currentShots).toInt()),
    "maxLifeShots" to kotlin.math.max(0, kotlin.math.round(maxLifeShots).toInt()),
    "qty" to qty,
    "uom" to uom.trim().ifBlank { "NOS" }.take(24),
    "unitCost" to unitCost,
    "machineName" to machineName.trim().take(100),
    "operatorName" to operatorName.trim().take(120),
    "prcNo" to prcNo.trim().take(60),
    "lastMaintDate" to lastMaintDate.trim().take(32),
    "nextMaintDate" to nextMaintDate.trim().take(32),
    "status" to status.trim().ifBlank { "ACTIVE" },
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class QaComplianceRecord(
    @DocumentId val id: String = "",
    val recordType: String = "CALIBRATION", // CALIBRATION | TPI_INSPECTION | DOC_VAULT
    val docNo: String = "",
    val title: String = "",
    val category: String = "",
    val gaugeCode: String = "",
    val nablCertNo: String = "",
    val agencyName: String = "",
    val lastDate: String = "",
    val dueDate: String = "",
    val prcNo: String = "",
    val soNo: String = "",
    val customerName: String = "",
    val valveSerialNo: String = "",
    val qapStage: String = "",
    val releaseNoteNo: String = "",
    val drawingRev: String = "",
    val docCategory: String = "",
    val effectiveDate: String = "",
    val ownerName: String = "",
    val photoProofDataUrl: String = "",
    val status: String = "VALID", // VALID | DUE_SOON | OVERDUE | SCHEDULED | WITNESSED | RELEASED | HOLD | ACTIVE | OBSOLETE
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun QaComplianceRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "recordType" to recordType.trim().ifBlank { "CALIBRATION" },
    "docNo" to docNo.trim().take(60),
    "title" to title.trim().take(200),
    "category" to category.trim().take(80),
    "gaugeCode" to gaugeCode.trim().take(60),
    "nablCertNo" to nablCertNo.trim().take(80),
    "agencyName" to agencyName.trim().take(120),
    "lastDate" to lastDate.trim().take(32),
    "dueDate" to dueDate.trim().take(32),
    "prcNo" to prcNo.trim().take(60),
    "soNo" to soNo.trim().take(60),
    "customerName" to customerName.trim().take(180),
    "valveSerialNo" to valveSerialNo.trim().take(80),
    "qapStage" to qapStage.trim().take(100),
    "releaseNoteNo" to releaseNoteNo.trim().take(80),
    "drawingRev" to drawingRev.trim().take(32),
    "docCategory" to docCategory.trim().take(60),
    "effectiveDate" to effectiveDate.trim().take(32),
    "ownerName" to ownerName.trim().take(120),
    "photoProofDataUrl" to photoProofDataUrl,
    "status" to status.trim().ifBlank { "VALID" },
    "remark" to remark.trim().take(600),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class CrmServiceRecord(
    @DocumentId val id: String = "",
    val recordType: String = "CRM_FOLLOWUP", // CRM_FOLLOWUP | WARRANTY_SERVICE
    val docNo: String = "",
    val customerName: String = "",
    val contactPerson: String = "",
    val phone: String = "",
    val quotationNo: String = "",
    val soNo: String = "",
    val valveSerialNo: String = "",
    val productName: String = "",
    val stage: String = "LEAD", // LEAD | QUOTED | NEGOTIATION | WON | LOST | UNDER_WARRANTY | AMC_ACTIVE | SERVICE_OPEN | RESOLVED
    val expectedValue: Double = 0.0,
    val followUpDate: String = "",
    val lastContactDate: String = "",
    val lostReason: String = "",
    val warrantyStartDate: String = "",
    val warrantyEndDate: String = "",
    val serviceType: String = "",
    val assignedTo: String = "",
    val serviceCost: Double = 0.0,
    val status: String = "OPEN", // OPEN | WON | LOST | ACTIVE | EXPIRED | CLOSED
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun CrmServiceRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "recordType" to recordType.trim().ifBlank { "CRM_FOLLOWUP" },
    "docNo" to docNo.trim().take(60),
    "customerName" to customerName.trim().take(180),
    "contactPerson" to contactPerson.trim().take(120),
    "phone" to phone.trim().take(32),
    "quotationNo" to quotationNo.trim().take(60),
    "soNo" to soNo.trim().take(60),
    "valveSerialNo" to valveSerialNo.trim().take(80),
    "productName" to productName.trim().take(200),
    "stage" to stage.trim().ifBlank { "LEAD" }.take(40),
    "expectedValue" to expectedValue,
    "followUpDate" to followUpDate.trim().take(32),
    "lastContactDate" to lastContactDate.trim().take(32),
    "lostReason" to lostReason.trim().take(200),
    "warrantyStartDate" to warrantyStartDate.trim().take(32),
    "warrantyEndDate" to warrantyEndDate.trim().take(32),
    "serviceType" to serviceType.trim().take(80),
    "assignedTo" to assignedTo.trim().take(120),
    "serviceCost" to serviceCost,
    "status" to status.trim().ifBlank { "OPEN" },
    "remark" to remark.trim().take(600),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class BankingComplianceRecord(
    @DocumentId val id: String = "",
    val recordType: String = "PDC_CHEQUE", // PDC_CHEQUE | BANK_RECON | TDS_ENTRY
    val docNo: String = "",
    val entryDate: String = "",
    val chequeDate: String = "",
    val chequeNo: String = "",
    val bankName: String = "",
    val partyName: String = "",
    val partyPan: String = "",
    val voucherRefNo: String = "",
    val direction: String = "INWARD", // INWARD | OUTWARD | TDS_DEDUCTED | TCS_COLLECTED
    val tdsSection: String = "", // 194C | 194J | 194Q | 206C
    val taxableBase: Double = 0.0,
    val ratePercent: Double = 0.0,
    val amount: Double = 0.0,
    val challanNo: String = "",
    val clearedDate: String = "",
    val status: String = "PENDING", // PENDING | DEPOSITED | CLEARED | BOUNCED | RECONCILED | FILED
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun BankingComplianceRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "recordType" to recordType.trim().ifBlank { "PDC_CHEQUE" },
    "docNo" to docNo.trim().take(60),
    "entryDate" to entryDate.trim().take(32),
    "chequeDate" to chequeDate.trim().take(32),
    "chequeNo" to chequeNo.trim().take(40),
    "bankName" to bankName.trim().take(120),
    "partyName" to partyName.trim().take(180),
    "partyPan" to partyPan.trim().take(20),
    "voucherRefNo" to voucherRefNo.trim().take(80),
    "direction" to direction.trim().ifBlank { "INWARD" }.take(32),
    "tdsSection" to tdsSection.trim().take(24),
    "taxableBase" to taxableBase,
    "ratePercent" to ratePercent,
    "amount" to amount,
    "challanNo" to challanNo.trim().take(60),
    "clearedDate" to clearedDate.trim().take(32),
    "status" to status.trim().ifBlank { "PENDING" },
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)


fun ConfigMasterRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "masterType" to masterType,
    "code" to code,
    "name" to name,
    "subtitle" to subtitle,
    "category" to category,
    "status" to status,
    "numericA" to numericA,
    "numericB" to numericB,
    "numericC" to numericC,
    "flagA" to flagA,
    "flagB" to flagB,
    "colorCode" to colorCode,
    "refCode" to refCode,
    "details" to details,
    "entryType" to entryType,
    "calcType" to calcType,
    "calcOn" to calcOn,
    "amountEffect" to amountEffect,
    "position" to position,
    "ledgerName" to ledgerName,
    "parentGroup" to parentGroup,
    "nature" to nature,
    "effectIn" to effectIn,
    "taxNames" to taxNames,
    "expenseNames" to expenseNames,
    "symbol" to symbol,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun EmployeeRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "empCode" to empCode,
    "name" to name,
    "category" to category,
    "department" to department,
    "designation" to designation,
    "shift" to shift,
    "phone" to phone,
    "emergencyContact" to emergencyContact,
    "email" to email,
    "joiningDate" to joiningDate,
    "gender" to gender,
    "address" to address,
    "active" to active,
    "linkedUid" to linkedUid,
    "role" to role,
    "permissions" to permissions,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun PartyRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "partyType" to partyType,
    "partyCode" to partyCode,
    "companyName" to companyName,
    "salesExecutive" to salesExecutive,
    "contactPerson" to contactPerson,
    "designation" to designation,
    "mobile" to mobile,
    "whatsapp" to whatsapp,
    "email" to email,
    "gstin" to gstin,
    "pan" to pan,
    "creditDays" to creditDays,
    "registrationType" to registrationType,
    "currency" to currency,
    "distanceKm" to distanceKm,
    "country" to country,
    "state" to state,
    "city" to city,
    "pincode" to pincode,
    "address" to address,
    "extraContacts" to extraContacts,
    "gstDetails" to gstDetails,
    "vendorProcesses" to vendorProcesses,
    "ledgerGroup" to ledgerGroup.ifBlank { ErpValidation.defaultLedgerGroupForPartyType(partyType) },
    "tdsApplicable" to tdsApplicable,
    "tdsPercent" to tdsPercent.coerceIn(0.0, 100.0),
    "tcsApplicable" to tcsApplicable,
    "tcsPercent" to tcsPercent.coerceIn(0.0, 100.0),
    "active" to active,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun ItemRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "itemType" to itemType,
    "itemCode" to itemCode,
    "itemName" to itemName,
    "category" to category,
    "groupName" to groupName,
    "customerName" to customerName,
    "enquiryStatus" to enquiryStatus.ifBlank { "EXISTING" },
    "materialGrade" to materialGrade,
    "uom" to uom,
    "hsnCode" to hsnCode,
    "gstPercent" to gstPercent,
    "price" to price,
    "weightKg" to weightKg,
    "minStockQty" to minStockQty,
    "stockQty" to stockQty,
    "wipQty" to wipQty,
    "demandQty" to demandQty,
    "poQty" to poQty,
    "pendingQcQty" to pendingQcQty,
    "mfgStatus" to mfgStatus,
    "makeBrand" to makeBrand,
    "packingType" to packingType,
    "bomSummary" to bomSummary,
    "imageThumb" to imageThumb,
    "remark" to remark,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun PurchaseDocRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "docType" to docType,
    "docNo" to docNo,
    "docDate" to docDate,
    "deliveryDate" to deliveryDate,
    "partyName" to partyName,
    "gstin" to gstin,
    "refNo" to refNo,
    "refDate" to refDate,
    "indentRefNo" to indentRefNo,
    "deliveryAddress" to deliveryAddress,
    "deliveryPincode" to deliveryPincode,
    "itemName" to itemName,
    "uom" to uom,
    "orderQty" to orderQty,
    "receiveQty" to receiveQty,
    "pendingQty" to pendingQty,
    "rate" to rate,
    "discount" to discount,
    "cgstPercent" to cgstPercent,
    "sgstPercent" to sgstPercent,
    "igstPercent" to igstPercent,
    "tcsPercent" to tcsPercent,
    "tcsAmount" to tcsAmount,
    "tdsPercent" to tdsPercent,
    "tdsAmount" to tdsAmount,
    "roundOff" to roundOff,
    "subTotal" to subTotal,
    "netAmount" to netAmount,
    "leadTimeDays" to leadTimeDays,
    "moq" to moq,
    "quotNo" to quotNo,
    "quotDate" to quotDate,
    "feasible" to feasible,
    "quotRemark" to quotRemark,
    "termsText" to termsText,
    "status" to status,
    "lineItemsText" to lineItemsText,
    "remark" to remark,
    "createdByName" to createdByName,
    "updatedByName" to updatedByName,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun StoreTxnRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "txnType" to txnType,
    "docNo" to docNo,
    "txnDate" to txnDate,
    "grnType" to grnType,
    "partyName" to partyName,
    "poNo" to poNo,
    "prcNo" to prcNo,
    "challanInvNo" to challanInvNo,
    "challanInvDate" to challanInvDate,
    "itemName" to itemName,
    "itemCategory" to itemCategory,
    "uom" to uom,
    "location" to location,
    "rack" to rack,
    "heatBatchNo" to heatBatchNo,
    "qty" to qty,
    "returnQty" to returnQty,
    "acceptedQty" to acceptedQty,
    "rejectedQty" to rejectedQty,
    "missedQty" to missedQty,
    "scrapQty" to scrapQty,
    "returnedDate" to returnedDate.trim().take(32),
    "stockBefore" to stockBefore,
    "price" to price,
    "returnable" to returnable,
    "finalStore" to finalStore,
    "issuedTo" to issuedTo,
    "allocationTarget" to allocationTarget.trim().take(24),
    "soNo" to soNo.trim().take(60),
    "soLineKey" to soLineKey.trim().take(80),
    "allocatedSerials" to allocatedSerials.trim().take(2000),
    "lineItemsText" to lineItemsText,
    "status" to status,
    "remark" to remark,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun PrcRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "prcNo" to prcNo,
    "prcDate" to prcDate,
    "targetDate" to targetDate,
    "customerName" to customerName,
    "soNo" to soNo,
    "soDate" to soDate,
    "custPoNo" to custPoNo,
    "productName" to productName,
    "valveCategory" to valveCategory,
    "mfgRoute" to mfgRoute,
    "prcType" to prcType,
    "batchNo" to batchNo,
    "heatNo" to heatNo,
    "qty" to qty,
    "completedQty" to completedQty,
    "rejectedQty" to rejectedQty,
    "currentStage" to currentStage,
    "pendingQcQty" to pendingQcQty,
    "stageStockQty" to stageStockQty,
    "status" to status,
    "revisionNo" to revisionNo,
    "instruction" to instruction,
    "remark" to remark,
    "orderValue" to orderValue,
    "requiredMaterialsJson" to requiredMaterialsJson,
    "processRouteJson" to processRouteJson,
    "issuedQty" to issuedQty,
    "allocationTarget" to allocationTarget.trim().take(24),
    "soLineKey" to soLineKey.trim().take(80),
    "allocatedSerials" to allocatedSerials.trim().take(2000),
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun ProcessLogRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "prcId" to prcId,
    "prcNo" to prcNo,
    "productName" to productName,
    "batchNo" to batchNo,
    "stageName" to stageName,
    "processFrom" to processFrom,
    "nextStage" to nextStage,
    "actionType" to actionType,
    "logDate" to logDate,
    "acceptedQty" to acceptedQty,
    "rejectedQty" to rejectedQty,
    "pendingQty" to pendingQty,
    "operatorName" to operatorName,
    "machineName" to machineName,
    "shiftName" to shiftName,
    "reasonCode" to reasonCode,
    "reasonText" to reasonText,
    "remark" to remark,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun OutsourceChallanRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "challanNo" to challanNo,
    "challanDate" to challanDate,
    "deliveryDate" to deliveryDate,
    "vendorName" to vendorName,
    "prcNo" to prcNo,
    "productName" to productName,
    "processName" to processName,
    "batchNo" to batchNo,
    "hsnCode" to hsnCode,
    "materialGrade" to materialGrade,
    "descriptionOfGoods" to descriptionOfGoods,
    "challanQty" to challanQty,
    "okQty" to okQty,
    "rejQty" to rejQty,
    "wpReturnQty" to wpReturnQty,
    "pendingQty" to pendingQty,
    "rate" to rate,
    "approxRate" to approxRate,
    "materialWeight" to materialWeight,
    "materialPrice" to materialPrice,
    "preProcessCost" to preProcessCost,
    "materialValue" to materialValue,
    "nextProcess" to nextProcess,
    "nextProcessQty" to nextProcessQty,
    "netWeightBefore" to netWeightBefore,
    "scrapWeight" to scrapWeight,
    "processLost" to processLost,
    "netWeightAfter" to netWeightAfter,
    "transportName" to transportName,
    "vehicleNo" to vehicleNo,
    "status" to status,
    "remark" to remark,
    "allocationTarget" to allocationTarget.trim().take(24),
    "soNo" to soNo.trim().take(60),
    "soLineKey" to soLineKey.trim().take(80),
    "allocatedSerials" to allocatedSerials.trim().take(2000),
    "transferType" to transferType.trim().take(24),
    "sourceChallanId" to sourceChallanId.trim().take(128),
    "sourceChallanNo" to sourceChallanNo.trim().take(60),
    "fromVendorName" to fromVendorName.trim().take(180),
    "nextChallanId" to nextChallanId.trim().take(128),
    "nextChallanNo" to nextChallanNo.trim().take(60),
    "expectedReturnDate" to expectedReturnDate.trim().take(32),
    "carriedMaterialValue" to carriedMaterialValue,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun QcRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "reportNo" to reportNo.trim().take(60),
    "inspectionDate" to inspectionDate.trim().take(32),
    "prcNo" to prcNo.trim().take(60),
    "batchNo" to batchNo.trim().take(60),
    "heatNo" to heatNo.trim().take(60),
    "productName" to productName.trim().take(220),
    "customerName" to customerName.trim().take(180),
    "testCategory" to testCategory,
    "testMethod" to testMethod.trim().take(80),
    "standardSpec" to standardSpec.trim().take(120),
    "shellPressureBar" to shellPressureBar,
    "seatPressureBar" to seatPressureBar,
    "pneumaticPressureBar" to pneumaticPressureBar,
    "holdTimeSec" to holdTimeSec,
    "inspectedQty" to inspectedQty,
    "acceptedQty" to acceptedQty,
    "rejectedQty" to rejectedQty,
    "inspectorName" to inspectorName.trim().take(120),
    "result" to result,
    "remarks" to remarks.trim().take(500),
    "qcModule" to qcModule.trim().ifBlank { "HYDRO_NDT" }.take(40),
    "subStatus" to subStatus.trim().take(40),
    "refDocNo" to refDocNo.trim().take(80),
    "partyName" to partyName.trim().take(180),
    "processName" to processName.trim().take(80),
    "machineName" to machineName.trim().take(100),
    "operatorName" to operatorName.trim().take(120),
    "inspectionTime" to inspectionTime.trim().take(24),
    "samplingQty" to samplingQty,
    "decision" to decision.trim().take(60),
    "detailsJson" to detailsJson,
    "reportImageThumb" to reportImageThumb,
    "photoProofDataUrl" to photoProofDataUrl,
    "photoCaption" to photoCaption.trim().take(200),
    "consequenceApplied" to consequenceApplied,
    "allocatedSerials" to allocatedSerials.trim().take(2000),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun DispatchRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "dispatchNo" to dispatchNo,
    "dispatchDate" to dispatchDate,
    "targetDate" to targetDate,
    "prcNo" to prcNo,
    "customerName" to customerName,
    "soNo" to soNo,
    "invoiceNo" to invoiceNo,
    "packingMaterial" to packingMaterial,
    "boxCount" to boxCount,
    "totalQty" to totalQty,
    "netWeightKg" to netWeightKg,
    "grossWeightKg" to grossWeightKg,
    "transportName" to transportName,
    "vehicleNo" to vehicleNo,
    "lrNo" to lrNo,
    "boxDetailsText" to boxDetailsText,
    "status" to status,
    "remark" to remark,
    "recordType" to recordType.trim().ifBlank { "DELIVERY_CHALLAN" }.take(24),
    "productName" to productName.trim().take(220),
    "qtyPerBox" to qtyPerBox.coerceAtLeast(0.0),
    "packingStandard" to packingStandard.trim().take(160),
    "customerGstin" to customerGstin.trim().take(32),
    "poNo" to poNo.trim().take(80),
    "poDate" to poDate.trim().take(32),
    "shipTo" to shipTo.trim().take(300),
    "itemsJson" to itemsJson,
    "batchDetailsJson" to batchDetailsJson,
    "allocatedSerials" to allocatedSerials.trim().take(2000),
    "photoProofDataUrl" to photoProofDataUrl,
    "photoCaption" to photoCaption.trim().take(200),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun SalesDocRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "docType" to docType.trim().ifBlank { "ENQUIRY" },
    "docNo" to docNo.trim().take(60),
    "docDate" to docDate.trim().take(32),
    "revNo" to revNo.trim().ifBlank { "00" }.take(16),
    "customerName" to customerName.trim().take(180),
    "customerGstin" to customerGstin.trim().take(32),
    "currency" to currency.trim().ifBlank { "INR" }.take(16),
    "gstType" to gstType.trim().ifBlank { "LOCAL" }.take(24),
    "refNo" to refNo.trim().take(120),
    "refDate" to refDate.trim().take(32),
    "deliveryDate" to deliveryDate.trim().take(32),
    "sourceDocId" to sourceDocId.trim().take(128),
    "sourceDocNo" to sourceDocNo.trim().take(60),
    "feasibleStatus" to feasibleStatus.trim().take(32),
    "status" to status.trim().ifBlank { "PENDING" },
    "itemsJson" to itemsJson,
    "subTotal" to subTotal,
    "freightAmount" to freightAmount,
    "packingAmount" to packingAmount,
    "cgstAmount" to cgstAmount,
    "sgstAmount" to sgstAmount,
    "igstAmount" to igstAmount,
    "roundOffAmount" to roundOffAmount,
    "netAmount" to netAmount,
    "termsAndConditions" to termsAndConditions.take(8000),
    "approvedBy" to approvedBy.trim().take(120),
    "approvedDate" to approvedDate.trim().take(32),
    "createdByName" to createdByName.trim().take(120),
    "updatedByName" to updatedByName.trim().take(120),
    "serialMode" to serialMode.trim().take(16),
    "serialSummary" to serialSummary.trim().take(1000),
    "remark" to remark.trim().take(600),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class ShiftAttendanceRecord(
    @DocumentId val id: String = "",
    val attendanceDate: String = "",
    val empCode: String = "",
    val employeeName: String = "",
    val department: String = "Production",
    val shift: String = "Day Shift",
    val checkInTime: String = "08:00",
    val checkOutTime: String = "17:00",
    val overtimeHours: Double = 0.0,
    val machineName: String = "",
    val status: String = "PRESENT", // PRESENT | LATE | HALF_DAY | ABSENT | OVERTIME
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun ShiftAttendanceRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "attendanceDate" to attendanceDate,
    "empCode" to empCode,
    "employeeName" to employeeName,
    "department" to department,
    "shift" to shift,
    "checkInTime" to checkInTime,
    "checkOutTime" to checkOutTime,
    "overtimeHours" to overtimeHours,
    "machineName" to machineName,
    "status" to status,
    "remark" to remark,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class MachineDowntimeRecord(
    @DocumentId val id: String = "",
    val logNo: String = "",
    val logDate: String = "",
    val machineName: String = "",
    val department: String = "Machining",
    val category: String = "MECHANICAL", // MECHANICAL | ELECTRICAL | TOOLING | POWER | PREVENTIVE
    val startTime: String = "",
    val endTime: String = "",
    val downtimeMinutes: Int = 0,
    val reportedBy: String = "",
    val rootCause: String = "",
    val actionTaken: String = "",
    val status: String = "OPEN", // OPEN | IN_REPAIR | RESOLVED
    // Maintenance Suite extended fields (Machine Breakdown, Preventive Activities, Maintenance Plan, Production Request)
    val recordType: String = "BREAKDOWN", // BREAKDOWN | PM_PLAN
    val prcNo: String = "",
    val idleReason: String = "",
    val activityName: String = "",
    val frequency: String = "", // Daily | Monthly | Quarterly | Half Yearly | Yearly
    val lastMaintenanceDate: String = "",
    val dueDate: String = "",
    val scheduleDate: String = "",
    val workflowStage: String = "", // DUE | PLANNED | PLAN_REQUEST | HANDOVER | ACCEPTANCE | COMPLETED
    val assignedTo: String = "",
    val vendorName: String = "",
    val sparesJson: String = "",
    val spareCostTotal: Double = 0.0,
    val remark: String = "",
    val linkedGaugeCode: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun MachineDowntimeRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "logNo" to logNo.trim().take(60),
    "logDate" to logDate.trim().take(32),
    "machineName" to machineName.trim().take(100),
    "department" to department.trim().take(80),
    "category" to category,
    "startTime" to startTime.trim().take(40),
    "endTime" to endTime.trim().take(40),
    "downtimeMinutes" to downtimeMinutes.coerceAtLeast(0),
    "reportedBy" to reportedBy.trim().take(120),
    "rootCause" to rootCause.trim().take(400),
    "actionTaken" to actionTaken.trim().take(400),
    "status" to status,
    "recordType" to recordType.trim().ifBlank { "BREAKDOWN" }.take(24),
    "prcNo" to prcNo.trim().take(60),
    "idleReason" to idleReason.trim().take(140),
    "activityName" to activityName.trim().take(160),
    "frequency" to frequency.trim().take(40),
    "lastMaintenanceDate" to lastMaintenanceDate.trim().take(32),
    "dueDate" to dueDate.trim().take(32),
    "scheduleDate" to scheduleDate.trim().take(32),
    "workflowStage" to workflowStage.trim().take(32),
    "assignedTo" to assignedTo.trim().take(120),
    "vendorName" to vendorName.trim().take(180),
    "sparesJson" to sparesJson,
    "spareCostTotal" to spareCostTotal,
    "remark" to remark.trim().take(500),
    "linkedGaugeCode" to linkedGaugeCode.trim().take(60),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class AuditLogRecord(
    @DocumentId val id: String = "",
    val logTime: String = "",
    val actorEmail: String = "",
    val actorName: String = "",
    val module: String = "",
    val action: String = "CREATE", // CREATE | UPDATE | DELETE | APPROVE | EXPORT | SETTINGS
    val docRef: String = "",
    val summary: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun AuditLogRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "logTime" to logTime,
    "actorEmail" to actorEmail,
    "actorName" to actorName,
    "module" to module,
    "action" to action,
    "docRef" to docRef,
    "summary" to summary,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

enum class AlertSeverity { CRITICAL, WARNING, INFO }

data class ErpSmartAlert(
    val id: String,
    val title: String,
    val message: String,
    val category: String,
    val severity: AlertSeverity,
    val targetDestination: ErpDestination,
    val badgeCode: String,
    val targetItemId: String = "",
    val targetPoId: String = "",
    val adminOnly: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class TeamMessageRecord(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderEmail: String = "",
    val senderRole: String = "staff",
    val recipientUid: String = "ALL", // "ALL" for group channels or target member UID for 1-to-1 DM
    val recipientName: String = "All Staff",
    val channel: String = "GENERAL", // GENERAL | PRODUCTION | QUALITY | DISPATCH | DIRECT
    val messageText: String = "",
    val sentTimeText: String = "",
    val priority: String = "NORMAL", // NORMAL | URGENT
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun TeamMessageRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "senderUid" to senderUid,
    "senderName" to senderName,
    "senderEmail" to senderEmail,
    "senderRole" to senderRole,
    "recipientUid" to recipientUid,
    "recipientName" to recipientName,
    "channel" to channel,
    "messageText" to messageText,
    "sentTimeText" to sentTimeText,
    "priority" to priority,
    "memberUids" to members,
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class LegacyFeatureFlags(
    val legacyAllYearsUnfiltered: Boolean = false,
    val legacySubstringMrpMatch: Boolean = false,
    val legacyAdminDeleteBypass: Boolean = false,
    val legacyStaticAiMode: Boolean = false
)

fun LegacyFeatureFlags.toMap(): Map<String, Any> = mapOf(
    "legacyAllYearsUnfiltered" to legacyAllYearsUnfiltered,
    "legacySubstringMrpMatch" to legacySubstringMrpMatch,
    "legacyAdminDeleteBypass" to legacyAdminDeleteBypass,
    "legacyStaticAiMode" to legacyStaticAiMode
)

@Keep
@IgnoreExtraProperties
data class SharedAiConfig(
    @DocumentId val id: String = "main",
    val sharedApiKey: String = "",
    val defaultModel: String = ErpConstants.AI_MODELS.first(),
    val workspaceKeyEnabled: Boolean = false,
    val aiAgentEnabled: Boolean = true,
    val legacyFeatureFlags: LegacyFeatureFlags = LegacyFeatureFlags(),
    val updatedByName: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun SharedAiConfig.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "sharedApiKey" to sharedApiKey.trim().take(256),
    "defaultModel" to defaultModel.trim().ifBlank { ErpConstants.AI_MODELS.first() }.take(80),
    "workspaceKeyEnabled" to workspaceKeyEnabled,
    "aiAgentEnabled" to aiAgentEnabled,
    "legacyFeatureFlags" to legacyFeatureFlags.toMap(),
    "updatedByName" to updatedByName.trim().take(120),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

enum class AiKeyPreference(val label: String) {
    AUTO("Auto (Personal / Workspace / Firebase AI)"),
    FIREBASE_AI("Firebase AI Logic (Built-in, No Key)"),
    PERSONAL("Personal Key Only"),
    WORKSPACE("Workspace Key Only")
}

data class AgentAction(
    val type: String, // NAVIGATE | OPEN_PR | OPEN_PRC | OPEN_OUTSOURCE | OPEN_QC | OPEN_AUTOFIX
    val label: String,
    val destination: ErpDestination? = null,
    val subSection: String? = null,
    val payload: Map<String, String> = emptyMap()
)

data class ReturnJumpContext(
    val fromLabel: String,
    val fromDestination: ErpDestination,
    val subSection: String? = null
)

data class IndentPrefillDraft(
    val itemName: String = "",
    val itemType: String = "Raw Material",
    val uom: String = "NOS",
    val qty: Double = 10.0,
    val remark: String = "",
    val sourceLabel: String = "Item Master"
)

data class LinkedRecordRef(
    val module: String,
    val collectionName: String,
    val recordId: String,
    val docRef: String,
    val summary: String,
    val targetDestination: ErpDestination,
    val targetSubSection: String? = null
)

data class DeleteBlockerState(
    val collectionName: String,
    val recordId: String,
    val targetLabel: String,
    val links: List<LinkedRecordRef>,
    val docRefLabel: String = "",
    val mode: String = "DELETE"
)

enum class DiagnosticSeverity { CRITICAL, WARNING, INFO }

enum class DiagnosticCategory {
    PURCHASE_SYNC,
    STOCK_LEDGER,
    PRC_MATH,
    BROKEN_LINK,
    DOC_NUMBERING,
    DUPLICATE_MASTER,
    LEGACY_SCHEMA,
    SYNC_RECOVERY
}

data class DiagnosticPatch(
    val collectionName: String,
    val docId: String,
    val docRef: String,
    val fields: Map<String, Any>,
    val previousFields: Map<String, Any>
)

data class DiagnosticIssue(
    val id: String,
    val severity: DiagnosticSeverity,
    val category: DiagnosticCategory,
    val title: String,
    val description: String,
    val beforeSummary: String,
    val afterSummary: String,
    val autoFixable: Boolean,
    val patches: List<DiagnosticPatch>,
    val safeAutoApply: Boolean = true,
    val source: String = "INTEGRITY_SCAN"
)

data class AutoFixUndoEntry(
    val appliedAt: String,
    val patches: List<DiagnosticPatch>,
    val summary: String
)

enum class SelfHealTrigger { AUTO_SWEEP, MANUAL, SYNC_RECOVERY, AI_DOST }

enum class SelfHealStatus { APPLIED, NO_ISSUES, PARTIAL }

data class SelfHealActivityEntry(
    val id: String,
    val timestamp: String,
    val trigger: SelfHealTrigger,
    val status: SelfHealStatus,
    val fixedIssues: Int,
    val repairedLegacyDocs: Int,
    val retriedCollections: Int,
    val summary: String,
    val canUndo: Boolean
)

data class QueuedLegacySchemaPatch(
    val key: String,
    val collectionName: String,
    val docId: String,
    val docRef: String,
    val fields: Map<String, Any>,
    val previousFields: Map<String, Any>,
    val needsUpdatedAt: Boolean,
    val reason: String
)

@Keep
@IgnoreExtraProperties
data class FinanceVoucherRecord(
    @DocumentId val id: String = "",
    val voucherType: String = "SALES_INVOICE", // SALES_INVOICE | PURCHASE_BILL | RECEIPT | PAYMENT | CREDIT_NOTE | DEBIT_NOTE
    val voucherNo: String = "",
    val voucherDate: String = "",
    val dueDate: String = "",
    val partyName: String = "",
    val partyGstin: String = "",
    val partyType: String = "CUSTOMER",
    val gstType: String = "CGST_SGST", // CGST_SGST | IGST | EXEMPT
    val refDocNo: String = "",
    val soOrPoNo: String = "",
    val ewayBillNo: String = "",
    val vehicleNo: String = "",
    val transportName: String = "",
    val itemsJson: String = "",
    val subTotal: Double = 0.0,
    val freightAmount: Double = 0.0,
    val packingAmount: Double = 0.0,
    val cgstAmount: Double = 0.0,
    val sgstAmount: Double = 0.0,
    val igstAmount: Double = 0.0,
    val tcsAmount: Double = 0.0,
    val tdsAmount: Double = 0.0,
    val roundOffAmount: Double = 0.0,
    val netAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val balanceAmount: Double = 0.0,
    val paymentMode: String = "",
    val paymentRef: String = "",
    val isExport: Boolean = false,
    val currency: String = "INR",
    val exchangeRate: Double = 1.0,
    val incoterms: String = "",
    val portOfLoading: String = "",
    val portOfDischarge: String = "",
    val shippingBillNo: String = "",
    val lutOrIgstType: String = "",
    val packingCratesJson: String = "",
    val irnNo: String = "",
    val ackNo: String = "",
    val ackDate: String = "",
    val signedQrText: String = "",
    val status: String = "UNPAID", // UNPAID | PARTIAL | PAID | CANCELLED
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun FinanceVoucherRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "voucherType" to voucherType.trim().ifBlank { "SALES_INVOICE" },
    "voucherNo" to voucherNo.trim().take(60),
    "voucherDate" to voucherDate.trim().take(32),
    "dueDate" to dueDate.trim().take(32),
    "partyName" to partyName.trim().take(180),
    "partyGstin" to partyGstin.trim().take(32),
    "partyType" to partyType.trim().take(32),
    "gstType" to gstType.trim().take(24),
    "refDocNo" to refDocNo.trim().take(80),
    "soOrPoNo" to soOrPoNo.trim().take(80),
    "ewayBillNo" to ewayBillNo.trim().take(40),
    "vehicleNo" to vehicleNo.trim().take(40),
    "transportName" to transportName.trim().take(120),
    "itemsJson" to itemsJson.take(32000),
    "subTotal" to subTotal,
    "freightAmount" to freightAmount,
    "packingAmount" to packingAmount,
    "cgstAmount" to cgstAmount,
    "sgstAmount" to sgstAmount,
    "igstAmount" to igstAmount,
    "tcsAmount" to tcsAmount,
    "tdsAmount" to tdsAmount,
    "roundOffAmount" to roundOffAmount,
    "netAmount" to netAmount,
    "paidAmount" to paidAmount,
    "balanceAmount" to balanceAmount,
    "paymentMode" to paymentMode.trim().take(40),
    "paymentRef" to paymentRef.trim().take(120),
    "isExport" to isExport,
    "currency" to currency.trim().ifBlank { "INR" }.take(16),
    "exchangeRate" to if (exchangeRate > 0.0) exchangeRate else 1.0,
    "incoterms" to incoterms.trim().take(40),
    "portOfLoading" to portOfLoading.trim().take(100),
    "portOfDischarge" to portOfDischarge.trim().take(100),
    "shippingBillNo" to shippingBillNo.trim().take(60),
    "lutOrIgstType" to lutOrIgstType.trim().take(40),
    "packingCratesJson" to packingCratesJson.take(16000),
    "irnNo" to irnNo.trim().take(128),
    "ackNo" to ackNo.trim().take(80),
    "ackDate" to ackDate.trim().take(40),
    "signedQrText" to signedQrText.trim().take(2000),
    "status" to status.trim().ifBlank { "UNPAID" },
    "remark" to remark.trim().take(600),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class ValveSerialRecord(
    @DocumentId val id: String = "",
    val serialNo: String = "",
    val prcNo: String = "",
    val soNo: String = "",
    val customerName: String = "",
    val productName: String = "",
    val valveType: String = "",
    val sizeRating: String = "",
    val materialGrade: String = "",
    val bodyHeatNo: String = "",
    val bonnetHeatNo: String = "",
    val trimHeatNo: String = "",
    val chemicalSpec: String = "",
    val mechanicalSpec: String = "",
    val shellTestBar: Double = 207.0,
    val seatTestBar: Double = 152.0,
    val airTestBar: Double = 6.0,
    val holdTimeSec: Int = 60,
    val hydroResult: String = "PENDING", // PENDING | PASS | FAIL
    val ndtStatus: String = "PENDING",
    val finalResult: String = "PENDING", // PENDING | PASS | FAIL
    val mtcNo: String = "",
    val mtcDate: String = "",
    val packingNo: String = "",
    val dcNo: String = "",
    val invoiceNo: String = "",
    val inspectorName: String = "",
    val serialMode: String = "", // "" | AUTO | CUSTOM | NONE
    val soLineKey: String = "",
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SystemCounterRecord(
    @DocumentId val id: String = "",
    val counterType: String = "VALVE_SERIAL", // VALVE_SERIAL | DOC_SEQUENCE
    val prefix: String = "G26",
    val padLength: Int = 4,
    val lastSeq: Long = 0L,
    val updatedByName: String = "",
    val overrideAuditReason: String = "",
    val lastReservedRange: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun SystemCounterRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "counterType" to if (counterType == "DOC_SEQUENCE") "DOC_SEQUENCE" else "VALVE_SERIAL",
    "prefix" to prefix.trim().ifBlank { "G26" }.take(24),
    "padLength" to padLength.coerceIn(2, 8),
    "lastSeq" to lastSeq.coerceAtLeast(0L),
    "updatedByName" to updatedByName.trim().take(120),
    "overrideAuditReason" to overrideAuditReason.trim().take(300),
    "lastReservedRange" to lastReservedRange.trim().take(120),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun ValveSerialRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "serialNo" to serialNo.trim().take(80),
    "prcNo" to prcNo.trim().take(60),
    "soNo" to soNo.trim().take(60),
    "customerName" to customerName.trim().take(180),
    "productName" to productName.trim().take(220),
    "valveType" to valveType.trim().take(80),
    "sizeRating" to sizeRating.trim().take(80),
    "materialGrade" to materialGrade.trim().take(120),
    "bodyHeatNo" to bodyHeatNo.trim().take(60),
    "bonnetHeatNo" to bonnetHeatNo.trim().take(60),
    "trimHeatNo" to trimHeatNo.trim().take(60),
    "chemicalSpec" to chemicalSpec.trim().take(500),
    "mechanicalSpec" to mechanicalSpec.trim().take(500),
    "shellTestBar" to shellTestBar,
    "seatTestBar" to seatTestBar,
    "airTestBar" to airTestBar,
    "holdTimeSec" to holdTimeSec,
    "hydroResult" to hydroResult.trim().ifBlank { "PENDING" },
    "ndtStatus" to ndtStatus.trim().take(60),
    "finalResult" to finalResult.trim().ifBlank { "PENDING" },
    "mtcNo" to mtcNo.trim().take(60),
    "mtcDate" to mtcDate.trim().take(32),
    "packingNo" to packingNo.trim().take(60),
    "dcNo" to dcNo.trim().take(60),
    "invoiceNo" to invoiceNo.trim().take(60),
    "inspectorName" to inspectorName.trim().take(120),
    "serialMode" to serialMode.trim().take(16),
    "soLineKey" to soLineKey.trim().take(80),
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class BomDefinitionRecord(
    @DocumentId val id: String = "",
    val parentItemId: String = "",
    val parentItemCode: String = "",
    val parentItemName: String = "",
    val drawingNo: String = "",
    val drawingRev: String = "R0",
    val revisionDate: String = "",
    val bomLinesJson: String = "[]",
    val workbenchJson: String = "",
    val totalEstCost: Double = 0.0,
    val status: String = "ACTIVE", // ACTIVE | OBSOLETE | DRAFT
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun BomDefinitionRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "parentItemId" to parentItemId.trim().take(128),
    "parentItemCode" to parentItemCode.trim().take(60),
    "parentItemName" to parentItemName.trim().take(220),
    "drawingNo" to drawingNo.trim().take(80),
    "drawingRev" to drawingRev.trim().ifBlank { "R0" }.take(24),
    "revisionDate" to revisionDate.trim().take(32),
    "bomLinesJson" to bomLinesJson,
    "workbenchJson" to workbenchJson,
    "totalEstCost" to totalEstCost,
    "status" to status.trim().ifBlank { "ACTIVE" },
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class CapaRecord(
    @DocumentId val id: String = "",
    val capaNo: String = "",
    val recordType: String = "COMPLAINT", // COMPLAINT | RMA_RETURN | INTERNAL_NCR
    val complaintDate: String = "",
    val customerName: String = "",
    val valveSerialNo: String = "",
    val prcNo: String = "",
    val heatNo: String = "",
    val productName: String = "",
    val returnQty: Double = 0.0,
    val defectCategory: String = "LEAKAGE",
    val severity: String = "MAJOR", // CRITICAL | MAJOR | MINOR
    val containmentAction: String = "",
    val rootCause5Why: String = "",
    val correctiveAction: String = "",
    val preventiveAction: String = "",
    val ownerName: String = "",
    val targetDate: String = "",
    val closedDate: String = "",
    val status: String = "OPEN", // OPEN | INVESTIGATING | VERIFIED | CLOSED
    val photoProofDataUrl: String = "",
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun CapaRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "capaNo" to capaNo.trim().take(60),
    "recordType" to recordType.trim().ifBlank { "COMPLAINT" }.take(24),
    "complaintDate" to complaintDate.trim().take(32),
    "customerName" to customerName.trim().take(180),
    "valveSerialNo" to valveSerialNo.trim().take(80),
    "prcNo" to prcNo.trim().take(60),
    "heatNo" to heatNo.trim().take(60),
    "productName" to productName.trim().take(220),
    "returnQty" to returnQty,
    "defectCategory" to defectCategory.trim().take(80),
    "severity" to severity.trim().ifBlank { "MAJOR" },
    "containmentAction" to containmentAction.trim().take(1000),
    "rootCause5Why" to rootCause5Why.trim().take(1500),
    "correctiveAction" to correctiveAction.trim().take(1500),
    "preventiveAction" to preventiveAction.trim().take(1500),
    "ownerName" to ownerName.trim().take(120),
    "targetDate" to targetDate.trim().take(32),
    "closedDate" to closedDate.trim().take(32),
    "status" to status.trim().ifBlank { "OPEN" },
    "photoProofDataUrl" to photoProofDataUrl,
    "remark" to remark.trim().take(600),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class VendorRateRecord(
    @DocumentId val id: String = "",
    val vendorName: String = "",
    val processName: String = "",
    val itemName: String = "",
    val uom: String = "NOS",
    val contractRate: Double = 0.0,
    val scrapAllowancePct: Double = 2.0,
    val validFrom: String = "",
    val validTo: String = "",
    val status: String = "ACTIVE", // ACTIVE | EXPIRED
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun VendorRateRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "vendorName" to vendorName.trim().take(180),
    "processName" to processName.trim().take(100),
    "itemName" to itemName.trim().take(220),
    "uom" to uom.trim().ifBlank { "NOS" }.take(24),
    "contractRate" to contractRate,
    "scrapAllowancePct" to scrapAllowancePct,
    "validFrom" to validFrom.trim().take(32),
    "validTo" to validTo.trim().take(32),
    "status" to status.trim().ifBlank { "ACTIVE" },
    "remark" to remark.trim().take(400),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

@Keep
@IgnoreExtraProperties
data class FactoryExpenseRecord(
    @DocumentId val id: String = "",
    val expenseNo: String = "",
    val expenseDate: String = "",
    val category: String = "ELECTRICITY", // ELECTRICITY | DIESEL | FREIGHT | TOOLING | MAINTENANCE | CONSUMABLES | PETTY_CASH | JOBWORK
    val ledgerName: String = "",
    val vendorName: String = "",
    val gstin: String = "",
    val taxableAmount: Double = 0.0,
    val gstPercent: Double = 0.0,
    val gstAmount: Double = 0.0,
    val totalAmount: Double = 0.0,
    val paymentMode: String = "BANK",
    val refNo: String = "",
    val itcEligible: Boolean = false,
    val status: String = "PAID", // PAID | PENDING
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun FactoryExpenseRecord.toCreateMap(uid: String, members: List<String>): Map<String, Any> = mapOf(
    "expenseNo" to expenseNo.trim().take(60),
    "expenseDate" to expenseDate.trim().take(32),
    "category" to category.trim().ifBlank { "PETTY_CASH" }.take(80),
    "ledgerName" to ledgerName.trim().take(120),
    "vendorName" to vendorName.trim().take(180),
    "gstin" to gstin.trim().take(32),
    "taxableAmount" to taxableAmount,
    "gstPercent" to gstPercent,
    "gstAmount" to gstAmount,
    "totalAmount" to totalAmount,
    "paymentMode" to paymentMode.trim().take(40),
    "refNo" to refNo.trim().take(80),
    "itcEligible" to itcEligible,
    "status" to status.trim().ifBlank { "PAID" },
    "remark" to remark.trim().take(500),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

enum class AiLearningCategory(val id: String, val label: String) {
    SOP_RULE("SOP_RULE", "Company / Plant SOP Rule"),
    TERMINOLOGY("TERMINOLOGY", "Valve Terminology & Grades"),
    REMARK_TEMPLATE("REMARK_TEMPLATE", "ERP Remark Template"),
    WORKFLOW_SHORTCUT("WORKFLOW_SHORTCUT", "Workflow Shortcut"),
    CORRECTION("CORRECTION", "AI Correction Note"),
    FEEDBACK_LOG("FEEDBACK_LOG", "Feedback Signal");

    companion object {
        fun fromId(raw: String): AiLearningCategory =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) } ?: SOP_RULE
    }
}

@Keep
@IgnoreExtraProperties
data class AiLearningRuleRecord(
    @DocumentId val id: String = "",
    val recordType: String = "RULE", // RULE | FEEDBACK
    val category: String = "SOP_RULE",
    val title: String = "",
    val instruction: String = "",
    val moduleScope: String = "ALL",
    val languageHint: String = "AUTO",
    val enabled: Boolean = true,
    val helpfulCount: Long = 0L,
    val unhelpfulCount: Long = 0L,
    val createdByName: String = "",
    val updatedByName: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun AiLearningRuleRecord.toCreateMap(uid: String, members: List<String>, actorName: String): Map<String, Any> = mapOf(
    "recordType" to if (recordType == "FEEDBACK") "FEEDBACK" else "RULE",
    "category" to AiLearningCategory.fromId(category).id,
    "title" to title.trim().ifBlank { "GVPL SOP Rule" }.take(160),
    "instruction" to instruction.trim().ifBlank { title.trim().ifBlank { "Follow GVPL plant SOP." } }.take(1500),
    "moduleScope" to moduleScope.trim().ifBlank { "ALL" }.take(80),
    "languageHint" to languageHint.trim().ifBlank { "AUTO" }.take(40),
    "enabled" to enabled,
    "helpfulCount" to helpfulCount.coerceAtLeast(0L),
    "unhelpfulCount" to unhelpfulCount.coerceAtLeast(0L),
    "createdByName" to createdByName.ifBlank { actorName }.trim().take(120),
    "updatedByName" to actorName.trim().take(120),
    "memberUids" to members.ifEmpty { listOf(uid) },
    "createdBy" to uid,
    "createdAt" to FieldValue.serverTimestamp(),
    "updatedAt" to FieldValue.serverTimestamp()
)

fun AiLearningRuleRecord.toUpdateMap(actorName: String): Map<String, Any> = mapOf(
    "recordType" to if (recordType == "FEEDBACK") "FEEDBACK" else "RULE",
    "category" to AiLearningCategory.fromId(category).id,
    "title" to title.trim().ifBlank { "GVPL SOP Rule" }.take(160),
    "instruction" to instruction.trim().ifBlank { title.trim().ifBlank { "Follow GVPL plant SOP." } }.take(1500),
    "moduleScope" to moduleScope.trim().ifBlank { "ALL" }.take(80),
    "languageHint" to languageHint.trim().ifBlank { "AUTO" }.take(40),
    "enabled" to enabled,
    "helpfulCount" to helpfulCount.coerceAtLeast(0L),
    "unhelpfulCount" to unhelpfulCount.coerceAtLeast(0L),
    "updatedByName" to actorName.trim().take(120)
)

/**
 * Null-safe & type-tolerant snapshot decoders for EVERY ERP collection and workspace document.
 * Prevents Android's Firestore `.toObject(...)` from silently dropping Web/legacy docs on minor type
 * variances (Long vs Double, Boolean vs String, List vs JSON string, Timestamp vs blank, null values).
 */
object ErpSnapshotMappers {
    fun workspaceMeta(doc: com.google.firebase.firestore.DocumentSnapshot): WorkspaceMeta {
        val d = doc.data ?: return WorkspaceMeta(id = doc.id)
        return workspaceMetaFromMap(doc.id, d, SnapshotCoercion.ts(doc, "createdAt"), SnapshotCoercion.ts(doc, "updatedAt"))
    }

    fun workspaceMetaFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): WorkspaceMeta = WorkspaceMeta(
        id = id,
        name = SnapshotCoercion.str(d["name"], "Ghanshyam Valves Private Limited").ifBlank { "Ghanshyam Valves Private Limited" },
        companyCode = SnapshotCoercion.str(d["companyCode"], "GVPL").ifBlank { "GVPL" },
        financialYear = SnapshotCoercion.str(d["financialYear"], FinancialYearHelper.computeIndianFy()).ifBlank { FinancialYearHelper.computeIndianFy() },
        ownerUid = SnapshotCoercion.str(d["ownerUid"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        seeded = SnapshotCoercion.boolVal(d["seeded"], false),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun workspaceMember(doc: com.google.firebase.firestore.DocumentSnapshot): WorkspaceMember {
        val d = doc.data ?: return WorkspaceMember(id = doc.id)
        return workspaceMemberFromMap(doc.id, d, SnapshotCoercion.ts(doc, "createdAt"), SnapshotCoercion.ts(doc, "updatedAt"))
    }

    fun workspaceMemberFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): WorkspaceMember = WorkspaceMember(
        id = id,
        uid = SnapshotCoercion.str(d["uid"], id).ifBlank { id },
        empCode = SnapshotCoercion.str(d["empCode"]),
        displayName = SnapshotCoercion.str(d["displayName"]),
        email = SnapshotCoercion.str(d["email"]),
        role = SnapshotCoercion.str(d["role"], "pending").ifBlank { "pending" },
        department = SnapshotCoercion.str(d["department"]),
        designation = SnapshotCoercion.str(d["designation"]),
        active = SnapshotCoercion.boolVal(d["active"], false),
        online = SnapshotCoercion.boolVal(d["online"], false),
        lastSeenText = SnapshotCoercion.str(d["lastSeenText"]),
        permissions = SnapshotCoercion.strMap(d["permissions"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun sharedAiConfig(doc: com.google.firebase.firestore.DocumentSnapshot): SharedAiConfig {
        val d = doc.data ?: return SharedAiConfig(id = doc.id)
        return sharedAiConfigFromMap(doc.id, d, SnapshotCoercion.ts(doc, "createdAt"), SnapshotCoercion.ts(doc, "updatedAt"))
    }

    fun sharedAiConfigFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): SharedAiConfig = SharedAiConfig(
        id = id,
        sharedApiKey = SnapshotCoercion.str(d["sharedApiKey"]),
        defaultModel = SnapshotCoercion.str(d["defaultModel"], ErpConstants.AI_MODELS.first()).ifBlank { ErpConstants.AI_MODELS.first() },
        workspaceKeyEnabled = SnapshotCoercion.boolVal(d["workspaceKeyEnabled"], false),
        aiAgentEnabled = SnapshotCoercion.boolVal(d["aiAgentEnabled"], true),
        legacyFeatureFlags = SnapshotCoercion.legacyFlags(d["legacyFeatureFlags"]),
        updatedByName = SnapshotCoercion.str(d["updatedByName"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun companyInfoFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): CompanyInfo {
        val def = CompanyInfo()
        return CompanyInfo(
            id = id,
            companyName = SnapshotCoercion.str(d["companyName"], def.companyName).ifBlank { def.companyName },
            slogan = SnapshotCoercion.str(d["slogan"], def.slogan),
            contactPerson = SnapshotCoercion.str(d["contactPerson"], def.contactPerson),
            email = SnapshotCoercion.str(d["email"], def.email),
            phone = SnapshotCoercion.str(d["phone"], def.phone),
            country = SnapshotCoercion.str(d["country"], def.country),
            state = SnapshotCoercion.str(d["state"], def.state),
            city = SnapshotCoercion.str(d["city"], def.city),
            pincode = SnapshotCoercion.str(d["pincode"], def.pincode),
            address = SnapshotCoercion.str(d["address"], def.address),
            deliveryCountry = SnapshotCoercion.str(d["deliveryCountry"], def.deliveryCountry),
            deliveryState = SnapshotCoercion.str(d["deliveryState"], def.deliveryState),
            deliveryCity = SnapshotCoercion.str(d["deliveryCity"], def.deliveryCity),
            deliveryPincode = SnapshotCoercion.str(d["deliveryPincode"], def.deliveryPincode),
            deliveryAddress = SnapshotCoercion.str(d["deliveryAddress"], def.deliveryAddress),
            udyamRegNo = SnapshotCoercion.str(d["udyamRegNo"], def.udyamRegNo),
            cinNo = SnapshotCoercion.str(d["cinNo"], def.cinNo),
            msmeRegNo = SnapshotCoercion.str(d["msmeRegNo"], def.msmeRegNo),
            iecNo = SnapshotCoercion.str(d["iecNo"], def.iecNo),
            gstin = SnapshotCoercion.str(d["gstin"], def.gstin),
            panNo = SnapshotCoercion.str(d["panNo"], def.panNo),
            bankName = SnapshotCoercion.str(d["bankName"], def.bankName),
            bankBranch = SnapshotCoercion.str(d["bankBranch"], def.bankBranch),
            accountName = SnapshotCoercion.str(d["accountName"], def.accountName),
            accountNo = SnapshotCoercion.str(d["accountNo"], def.accountNo),
            ifscCode = SnapshotCoercion.str(d["ifscCode"], def.ifscCode),
            swiftCode = SnapshotCoercion.str(d["swiftCode"], def.swiftCode),
            financialYear = SnapshotCoercion.str(d["financialYear"], def.financialYear).ifBlank { def.financialYear },
            authorizedSignatoryName = SnapshotCoercion.str(d["authorizedSignatoryName"], def.authorizedSignatoryName),
            authorizedSignatoryTitle = SnapshotCoercion.str(d["authorizedSignatoryTitle"], def.authorizedSignatoryTitle),
            signatureImageDataUrl = SnapshotCoercion.str(d["signatureImageDataUrl"]),
            stampImageDataUrl = SnapshotCoercion.str(d["stampImageDataUrl"]),
            useBuiltInDigitalSeal = SnapshotCoercion.boolVal(d["useBuiltInDigitalSeal"], true),
            exportLutNo = SnapshotCoercion.str(d["exportLutNo"]),
            defaultPortOfLoading = SnapshotCoercion.str(d["defaultPortOfLoading"], def.defaultPortOfLoading),
            driveRelayUrl = SnapshotCoercion.str(d["driveRelayUrl"]),
            driveRelaySecret = SnapshotCoercion.str(d["driveRelaySecret"]),
            driveRelayOwnerEmail = SnapshotCoercion.str(d["driveRelayOwnerEmail"]),
            memberUids = SnapshotCoercion.members(d["memberUids"]),
            createdBy = SnapshotCoercion.str(d["createdBy"]),
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    fun configMasterFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): ConfigMasterRecord = ConfigMasterRecord(
        id = id,
        masterType = SnapshotCoercion.str(d["masterType"], "HSN").ifBlank { "HSN" },
        code = SnapshotCoercion.str(d["code"]),
        name = SnapshotCoercion.str(d["name"]),
        subtitle = SnapshotCoercion.str(d["subtitle"]),
        category = SnapshotCoercion.str(d["category"]),
        status = SnapshotCoercion.str(d["status"], "ACTIVE").ifBlank { "ACTIVE" },
        numericA = SnapshotCoercion.dbl(d["numericA"], 0.0),
        numericB = SnapshotCoercion.dbl(d["numericB"], 0.0),
        numericC = SnapshotCoercion.dbl(d["numericC"], 0.0),
        flagA = SnapshotCoercion.boolVal(d["flagA"], false),
        flagB = SnapshotCoercion.boolVal(d["flagB"], false),
        colorCode = SnapshotCoercion.str(d["colorCode"]),
        refCode = SnapshotCoercion.str(d["refCode"]),
        details = SnapshotCoercion.str(d["details"]),
        entryType = SnapshotCoercion.str(d["entryType"]),
        calcType = SnapshotCoercion.str(d["calcType"]),
        calcOn = SnapshotCoercion.str(d["calcOn"]),
        amountEffect = SnapshotCoercion.str(d["amountEffect"]),
        position = SnapshotCoercion.str(d["position"]),
        ledgerName = SnapshotCoercion.str(d["ledgerName"]),
        parentGroup = SnapshotCoercion.str(d["parentGroup"]),
        nature = SnapshotCoercion.str(d["nature"]),
        effectIn = SnapshotCoercion.str(d["effectIn"]),
        taxNames = SnapshotCoercion.str(d["taxNames"]),
        expenseNames = SnapshotCoercion.str(d["expenseNames"]),
        symbol = SnapshotCoercion.str(d["symbol"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun employeeFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): EmployeeRecord = EmployeeRecord(
        id = id,
        empCode = SnapshotCoercion.str(d["empCode"]),
        name = SnapshotCoercion.str(d["name"]),
        category = SnapshotCoercion.str(d["category"], "Office Staff").ifBlank { "Office Staff" },
        department = SnapshotCoercion.str(d["department"], "Administration").ifBlank { "Administration" },
        designation = SnapshotCoercion.str(d["designation"]),
        shift = SnapshotCoercion.str(d["shift"], "Day Shift").ifBlank { "Day Shift" },
        phone = SnapshotCoercion.str(d["phone"]),
        emergencyContact = SnapshotCoercion.str(d["emergencyContact"]),
        email = SnapshotCoercion.str(d["email"]),
        joiningDate = SnapshotCoercion.str(d["joiningDate"]),
        gender = SnapshotCoercion.str(d["gender"], "Male").ifBlank { "Male" },
        address = SnapshotCoercion.str(d["address"]),
        active = SnapshotCoercion.boolVal(d["active"], true),
        linkedUid = SnapshotCoercion.str(d["linkedUid"]),
        role = SnapshotCoercion.str(d["role"], "staff").ifBlank { "staff" },
        permissions = SnapshotCoercion.strMap(d["permissions"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun partyFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): PartyRecord = PartyRecord(
        id = id,
        partyType = SnapshotCoercion.str(d["partyType"], "CUSTOMER").ifBlank { "CUSTOMER" },
        partyCode = SnapshotCoercion.str(d["partyCode"]),
        companyName = SnapshotCoercion.str(d["companyName"]),
        salesExecutive = SnapshotCoercion.str(d["salesExecutive"]),
        contactPerson = SnapshotCoercion.str(d["contactPerson"]),
        designation = SnapshotCoercion.str(d["designation"]),
        mobile = SnapshotCoercion.str(d["mobile"]),
        whatsapp = SnapshotCoercion.str(d["whatsapp"]),
        email = SnapshotCoercion.str(d["email"]),
        gstin = SnapshotCoercion.str(d["gstin"]),
        pan = SnapshotCoercion.str(d["pan"]),
        creditDays = SnapshotCoercion.intVal(d["creditDays"], 30),
        registrationType = SnapshotCoercion.str(d["registrationType"], "Registered").ifBlank { "Registered" },
        currency = SnapshotCoercion.str(d["currency"], "INR").ifBlank { "INR" },
        distanceKm = SnapshotCoercion.dbl(d["distanceKm"], 0.0),
        country = SnapshotCoercion.str(d["country"], "India").ifBlank { "India" },
        state = SnapshotCoercion.str(d["state"], "Gujarat").ifBlank { "Gujarat" },
        city = SnapshotCoercion.str(d["city"], "Rajkot").ifBlank { "Rajkot" },
        pincode = SnapshotCoercion.str(d["pincode"], "360024"),
        address = SnapshotCoercion.str(d["address"]),
        extraContacts = SnapshotCoercion.jsonArrayStr(d["extraContacts"]),
        gstDetails = SnapshotCoercion.jsonArrayStr(d["gstDetails"]),
        vendorProcesses = SnapshotCoercion.jsonArrayStr(d["vendorProcesses"]),
        ledgerGroup = SnapshotCoercion.str(d["ledgerGroup"]),
        tdsApplicable = SnapshotCoercion.boolVal(d["tdsApplicable"], false),
        tdsPercent = SnapshotCoercion.dbl(d["tdsPercent"], 0.0),
        tcsApplicable = SnapshotCoercion.boolVal(d["tcsApplicable"], false),
        tcsPercent = SnapshotCoercion.dbl(d["tcsPercent"], 0.0),
        active = SnapshotCoercion.boolVal(d["active"], true),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun itemFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): ItemRecord = ItemRecord(
        id = id,
        itemType = SnapshotCoercion.str(d["itemType"], "FINISH_GOODS").ifBlank { "FINISH_GOODS" },
        itemCode = SnapshotCoercion.str(d["itemCode"]),
        itemName = SnapshotCoercion.str(d["itemName"]),
        category = SnapshotCoercion.str(d["category"]),
        groupName = SnapshotCoercion.str(d["groupName"]),
        customerName = SnapshotCoercion.str(d["customerName"]),
        enquiryStatus = SnapshotCoercion.str(d["enquiryStatus"], "EXISTING").ifBlank { "EXISTING" },
        materialGrade = SnapshotCoercion.str(d["materialGrade"]),
        uom = SnapshotCoercion.str(d["uom"], "NOS").ifBlank { "NOS" },
        hsnCode = SnapshotCoercion.str(d["hsnCode"], "84818030"),
        gstPercent = SnapshotCoercion.dbl(d["gstPercent"], 18.0),
        price = SnapshotCoercion.dbl(d["price"], 0.0),
        weightKg = SnapshotCoercion.dbl(d["weightKg"], 0.0),
        minStockQty = SnapshotCoercion.dbl(d["minStockQty"], 0.0),
        stockQty = SnapshotCoercion.dbl(d["stockQty"], 0.0),
        wipQty = SnapshotCoercion.dbl(d["wipQty"], 0.0),
        demandQty = SnapshotCoercion.dbl(d["demandQty"], 0.0),
        poQty = SnapshotCoercion.dbl(d["poQty"], 0.0),
        pendingQcQty = SnapshotCoercion.dbl(d["pendingQcQty"], 0.0),
        mfgStatus = SnapshotCoercion.str(d["mfgStatus"], "Regular").ifBlank { "Regular" },
        makeBrand = SnapshotCoercion.str(d["makeBrand"]),
        packingType = SnapshotCoercion.str(d["packingType"], "Box").ifBlank { "Box" },
        bomSummary = SnapshotCoercion.str(d["bomSummary"]),
        imageThumb = SnapshotCoercion.str(d["imageThumb"]),
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun storeTxnFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): StoreTxnRecord = StoreTxnRecord(
        id = id,
        txnType = SnapshotCoercion.str(d["txnType"], "GRN").ifBlank { "GRN" },
        docNo = SnapshotCoercion.str(d["docNo"]),
        txnDate = SnapshotCoercion.str(d["txnDate"]),
        grnType = SnapshotCoercion.str(d["grnType"]),
        partyName = SnapshotCoercion.str(d["partyName"]),
        poNo = SnapshotCoercion.str(d["poNo"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        challanInvNo = SnapshotCoercion.str(d["challanInvNo"]),
        challanInvDate = SnapshotCoercion.str(d["challanInvDate"]),
        itemName = SnapshotCoercion.str(d["itemName"]),
        itemCategory = SnapshotCoercion.str(d["itemCategory"]),
        uom = SnapshotCoercion.str(d["uom"], "NOS").ifBlank { "NOS" },
        location = SnapshotCoercion.str(d["location"], "Main Store").ifBlank { "Main Store" },
        rack = SnapshotCoercion.str(d["rack"], "RM A-1"),
        heatBatchNo = SnapshotCoercion.str(d["heatBatchNo"]),
        qty = SnapshotCoercion.dbl(d["qty"], 0.0),
        returnQty = SnapshotCoercion.dbl(d["returnQty"], 0.0),
        acceptedQty = SnapshotCoercion.dbl(d["acceptedQty"], 0.0),
        rejectedQty = SnapshotCoercion.dbl(d["rejectedQty"], 0.0),
        missedQty = SnapshotCoercion.dbl(d["missedQty"], 0.0),
        scrapQty = SnapshotCoercion.dbl(d["scrapQty"], 0.0),
        returnedDate = SnapshotCoercion.str(d["returnedDate"]),
        stockBefore = SnapshotCoercion.dbl(d["stockBefore"], 0.0),
        price = SnapshotCoercion.dbl(d["price"], 0.0),
        returnable = SnapshotCoercion.boolVal(d["returnable"], false),
        finalStore = SnapshotCoercion.boolVal(d["finalStore"], false),
        issuedTo = SnapshotCoercion.str(d["issuedTo"]),
        allocationTarget = SnapshotCoercion.str(d["allocationTarget"]),
        soNo = SnapshotCoercion.str(d["soNo"]),
        soLineKey = SnapshotCoercion.str(d["soLineKey"]),
        allocatedSerials = SnapshotCoercion.str(d["allocatedSerials"]),
        lineItemsText = SnapshotCoercion.jsonArrayStr(d["lineItemsText"]),
        status = SnapshotCoercion.str(d["status"], "COMPLETED").ifBlank { "COMPLETED" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun prcFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): PrcRecord = PrcRecord(
        id = id,
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        prcDate = SnapshotCoercion.str(d["prcDate"]),
        targetDate = SnapshotCoercion.str(d["targetDate"]),
        customerName = SnapshotCoercion.str(d["customerName"], "SELF").ifBlank { "SELF" },
        soNo = SnapshotCoercion.str(d["soNo"]),
        soDate = SnapshotCoercion.str(d["soDate"]),
        custPoNo = SnapshotCoercion.str(d["custPoNo"]),
        productName = SnapshotCoercion.str(d["productName"]),
        valveCategory = SnapshotCoercion.str(d["valveCategory"], "FORGED").ifBlank { "FORGED" },
        mfgRoute = SnapshotCoercion.str(d["mfgRoute"], "REGULAR").ifBlank { "REGULAR" },
        prcType = SnapshotCoercion.str(d["prcType"], "REGULAR").ifBlank { "REGULAR" },
        batchNo = SnapshotCoercion.str(d["batchNo"]),
        heatNo = SnapshotCoercion.str(d["heatNo"]),
        qty = SnapshotCoercion.dbl(d["qty"], 0.0),
        completedQty = SnapshotCoercion.dbl(d["completedQty"], 0.0),
        rejectedQty = SnapshotCoercion.dbl(d["rejectedQty"], 0.0),
        currentStage = SnapshotCoercion.str(d["currentStage"], "Cutting").ifBlank { "Cutting" },
        pendingQcQty = SnapshotCoercion.dbl(d["pendingQcQty"], 0.0),
        stageStockQty = SnapshotCoercion.dbl(d["stageStockQty"], 0.0),
        status = SnapshotCoercion.str(d["status"], "PLANNING").ifBlank { "PLANNING" },
        revisionNo = SnapshotCoercion.str(d["revisionNo"], "R0").ifBlank { "R0" },
        instruction = SnapshotCoercion.str(d["instruction"]),
        remark = SnapshotCoercion.str(d["remark"]),
        orderValue = SnapshotCoercion.dbl(d["orderValue"], 0.0),
        requiredMaterialsJson = SnapshotCoercion.jsonArrayStr(d["requiredMaterialsJson"]),
        processRouteJson = SnapshotCoercion.jsonArrayStr(d["processRouteJson"]),
        issuedQty = SnapshotCoercion.dbl(d["issuedQty"], 0.0),
        allocationTarget = SnapshotCoercion.str(d["allocationTarget"]),
        soLineKey = SnapshotCoercion.str(d["soLineKey"]),
        allocatedSerials = SnapshotCoercion.str(d["allocatedSerials"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun processLogFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): ProcessLogRecord = ProcessLogRecord(
        id = id,
        prcId = SnapshotCoercion.str(d["prcId"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        productName = SnapshotCoercion.str(d["productName"]),
        batchNo = SnapshotCoercion.str(d["batchNo"]),
        stageName = SnapshotCoercion.str(d["stageName"], "Cutting").ifBlank { "Cutting" },
        processFrom = SnapshotCoercion.str(d["processFrom"]),
        nextStage = SnapshotCoercion.str(d["nextStage"]),
        actionType = SnapshotCoercion.str(d["actionType"], "ACCEPT").ifBlank { "ACCEPT" },
        logDate = SnapshotCoercion.str(d["logDate"]),
        acceptedQty = SnapshotCoercion.dbl(d["acceptedQty"], 0.0),
        rejectedQty = SnapshotCoercion.dbl(d["rejectedQty"], 0.0),
        pendingQty = SnapshotCoercion.dbl(d["pendingQty"], 0.0),
        operatorName = SnapshotCoercion.str(d["operatorName"]),
        machineName = SnapshotCoercion.str(d["machineName"]),
        shiftName = SnapshotCoercion.str(d["shiftName"]),
        reasonCode = SnapshotCoercion.str(d["reasonCode"]),
        reasonText = SnapshotCoercion.str(d["reasonText"]),
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun outsourceChallanFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): OutsourceChallanRecord = OutsourceChallanRecord(
        id = id,
        challanNo = SnapshotCoercion.str(d["challanNo"]),
        challanDate = SnapshotCoercion.str(d["challanDate"]),
        deliveryDate = SnapshotCoercion.str(d["deliveryDate"]),
        vendorName = SnapshotCoercion.str(d["vendorName"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        productName = SnapshotCoercion.str(d["productName"]),
        processName = SnapshotCoercion.str(d["processName"], "Cutting").ifBlank { "Cutting" },
        batchNo = SnapshotCoercion.str(d["batchNo"]),
        hsnCode = SnapshotCoercion.str(d["hsnCode"], "73261990"),
        materialGrade = SnapshotCoercion.str(d["materialGrade"], "ASTM A 105"),
        descriptionOfGoods = SnapshotCoercion.str(d["descriptionOfGoods"], "Forged Artical"),
        challanQty = SnapshotCoercion.dbl(d["challanQty"], 0.0),
        okQty = SnapshotCoercion.dbl(d["okQty"], 0.0),
        rejQty = SnapshotCoercion.dbl(d["rejQty"], 0.0),
        wpReturnQty = SnapshotCoercion.dbl(d["wpReturnQty"], 0.0),
        pendingQty = SnapshotCoercion.dbl(d["pendingQty"], 0.0),
        rate = SnapshotCoercion.dbl(d["rate"], 0.0),
        approxRate = SnapshotCoercion.dbl(d["approxRate"], 0.0),
        materialWeight = SnapshotCoercion.dbl(d["materialWeight"], 0.0),
        materialPrice = SnapshotCoercion.dbl(d["materialPrice"], 0.0),
        preProcessCost = SnapshotCoercion.dbl(d["preProcessCost"], 0.0),
        materialValue = SnapshotCoercion.dbl(d["materialValue"], 0.0),
        nextProcess = SnapshotCoercion.str(d["nextProcess"]),
        nextProcessQty = SnapshotCoercion.dbl(d["nextProcessQty"], 0.0),
        netWeightBefore = SnapshotCoercion.dbl(d["netWeightBefore"], 0.0),
        scrapWeight = SnapshotCoercion.dbl(d["scrapWeight"], 0.0),
        processLost = SnapshotCoercion.dbl(d["processLost"], 0.0),
        netWeightAfter = SnapshotCoercion.dbl(d["netWeightAfter"], 0.0),
        transportName = SnapshotCoercion.str(d["transportName"]),
        vehicleNo = SnapshotCoercion.str(d["vehicleNo"]),
        status = SnapshotCoercion.str(d["status"], "PENDING").ifBlank { "PENDING" },
        remark = SnapshotCoercion.str(d["remark"]),
        allocationTarget = SnapshotCoercion.str(d["allocationTarget"]),
        soNo = SnapshotCoercion.str(d["soNo"]),
        soLineKey = SnapshotCoercion.str(d["soLineKey"]),
        allocatedSerials = SnapshotCoercion.str(d["allocatedSerials"]),
        transferType = SnapshotCoercion.str(d["transferType"]),
        sourceChallanId = SnapshotCoercion.str(d["sourceChallanId"]),
        sourceChallanNo = SnapshotCoercion.str(d["sourceChallanNo"]),
        fromVendorName = SnapshotCoercion.str(d["fromVendorName"]),
        nextChallanId = SnapshotCoercion.str(d["nextChallanId"]),
        nextChallanNo = SnapshotCoercion.str(d["nextChallanNo"]),
        expectedReturnDate = SnapshotCoercion.str(d["expectedReturnDate"]),
        carriedMaterialValue = SnapshotCoercion.dbl(d["carriedMaterialValue"], 0.0),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun qcFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): QcRecord = QcRecord(
        id = id,
        reportNo = SnapshotCoercion.str(d["reportNo"]),
        inspectionDate = SnapshotCoercion.str(d["inspectionDate"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        batchNo = SnapshotCoercion.str(d["batchNo"]),
        heatNo = SnapshotCoercion.str(d["heatNo"]),
        productName = SnapshotCoercion.str(d["productName"]),
        customerName = SnapshotCoercion.str(d["customerName"]),
        testCategory = SnapshotCoercion.str(d["testCategory"], "HYDRO_PNEUMATIC").ifBlank { "HYDRO_PNEUMATIC" },
        testMethod = SnapshotCoercion.str(d["testMethod"], "HYDROSTATIC_SHELL").ifBlank { "HYDROSTATIC_SHELL" },
        standardSpec = SnapshotCoercion.str(d["standardSpec"], "API 598 / ASME B16.34"),
        shellPressureBar = SnapshotCoercion.dbl(d["shellPressureBar"], 207.0),
        seatPressureBar = SnapshotCoercion.dbl(d["seatPressureBar"], 152.0),
        pneumaticPressureBar = SnapshotCoercion.dbl(d["pneumaticPressureBar"], 6.0),
        holdTimeSec = SnapshotCoercion.intVal(d["holdTimeSec"], 60),
        inspectedQty = SnapshotCoercion.dbl(d["inspectedQty"], 0.0),
        acceptedQty = SnapshotCoercion.dbl(d["acceptedQty"], 0.0),
        rejectedQty = SnapshotCoercion.dbl(d["rejectedQty"], 0.0),
        inspectorName = SnapshotCoercion.str(d["inspectorName"]),
        result = SnapshotCoercion.str(d["result"], "PASS").ifBlank { "PASS" },
        remarks = SnapshotCoercion.str(d["remarks"]),
        qcModule = SnapshotCoercion.str(d["qcModule"], "HYDRO_NDT").ifBlank { "HYDRO_NDT" },
        subStatus = SnapshotCoercion.str(d["subStatus"]),
        refDocNo = SnapshotCoercion.str(d["refDocNo"]),
        partyName = SnapshotCoercion.str(d["partyName"]),
        processName = SnapshotCoercion.str(d["processName"]),
        machineName = SnapshotCoercion.str(d["machineName"]),
        operatorName = SnapshotCoercion.str(d["operatorName"]),
        inspectionTime = SnapshotCoercion.str(d["inspectionTime"]),
        samplingQty = SnapshotCoercion.dbl(d["samplingQty"], 0.0),
        decision = SnapshotCoercion.str(d["decision"]),
        detailsJson = SnapshotCoercion.jsonArrayStr(d["detailsJson"]),
        reportImageThumb = SnapshotCoercion.str(d["reportImageThumb"]),
        photoProofDataUrl = SnapshotCoercion.str(d["photoProofDataUrl"]),
        photoCaption = SnapshotCoercion.str(d["photoCaption"]),
        consequenceApplied = SnapshotCoercion.boolVal(d["consequenceApplied"], false),
        allocatedSerials = SnapshotCoercion.str(d["allocatedSerials"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun payrollFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): PayrollRecord = PayrollRecord(
        id = id,
        recordType = SnapshotCoercion.str(d["recordType"], "PAYROLL_SLIP").ifBlank { "PAYROLL_SLIP" },
        docNo = SnapshotCoercion.str(d["docNo"]),
        monthKey = SnapshotCoercion.str(d["monthKey"]),
        recordDate = SnapshotCoercion.str(d["recordDate"]),
        empCode = SnapshotCoercion.str(d["empCode"]),
        employeeName = SnapshotCoercion.str(d["employeeName"]),
        department = SnapshotCoercion.str(d["department"]),
        presentDays = SnapshotCoercion.dbl(d["presentDays"], 0.0),
        absentDays = SnapshotCoercion.dbl(d["absentDays"], 0.0),
        leaveDays = SnapshotCoercion.dbl(d["leaveDays"], 0.0),
        otHours = SnapshotCoercion.dbl(d["otHours"], 0.0),
        basicSalary = SnapshotCoercion.dbl(d["basicSalary"], 0.0),
        otAmount = SnapshotCoercion.dbl(d["otAmount"], 0.0),
        allowances = SnapshotCoercion.dbl(d["allowances"], 0.0),
        grossSalary = SnapshotCoercion.dbl(d["grossSalary"], 0.0),
        advanceAmount = SnapshotCoercion.dbl(d["advanceAmount"], 0.0),
        advanceDeducted = SnapshotCoercion.dbl(d["advanceDeducted"], 0.0),
        pfAmount = SnapshotCoercion.dbl(d["pfAmount"], 0.0),
        esicAmount = SnapshotCoercion.dbl(d["esicAmount"], 0.0),
        ptAmount = SnapshotCoercion.dbl(d["ptAmount"], 0.0),
        otherDeductions = SnapshotCoercion.dbl(d["otherDeductions"], 0.0),
        netPayable = SnapshotCoercion.dbl(d["netPayable"], 0.0),
        paymentMode = SnapshotCoercion.str(d["paymentMode"], "BANK").ifBlank { "BANK" },
        paymentRef = SnapshotCoercion.str(d["paymentRef"]),
        leaveType = SnapshotCoercion.str(d["leaveType"]),
        fromDate = SnapshotCoercion.str(d["fromDate"]),
        toDate = SnapshotCoercion.str(d["toDate"]),
        status = SnapshotCoercion.str(d["status"], "GENERATED").ifBlank { "GENERATED" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun gateAuditFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): GateAndAuditRecord = GateAndAuditRecord(
        id = id,
        recordType = SnapshotCoercion.str(d["recordType"], "GATE_INWARD").ifBlank { "GATE_INWARD" },
        docNo = SnapshotCoercion.str(d["docNo"]),
        entryDate = SnapshotCoercion.str(d["entryDate"]),
        entryTime = SnapshotCoercion.str(d["entryTime"]),
        partyName = SnapshotCoercion.str(d["partyName"]),
        vehicleNo = SnapshotCoercion.str(d["vehicleNo"]),
        driverName = SnapshotCoercion.str(d["driverName"]),
        driverPhone = SnapshotCoercion.str(d["driverPhone"]),
        lrNo = SnapshotCoercion.str(d["lrNo"]),
        refDocNo = SnapshotCoercion.str(d["refDocNo"]),
        itemName = SnapshotCoercion.str(d["itemName"]),
        alloyGrade = SnapshotCoercion.str(d["alloyGrade"]),
        qty = SnapshotCoercion.dbl(d["qty"], 0.0),
        uom = SnapshotCoercion.str(d["uom"], "NOS").ifBlank { "NOS" },
        grossWeightKg = SnapshotCoercion.dbl(d["grossWeightKg"], 0.0),
        tareWeightKg = SnapshotCoercion.dbl(d["tareWeightKg"], 0.0),
        netWeightKg = SnapshotCoercion.dbl(d["netWeightKg"], 0.0),
        ratePerUnit = SnapshotCoercion.dbl(d["ratePerUnit"], 0.0),
        totalValue = SnapshotCoercion.dbl(d["totalValue"], 0.0),
        expectedReturnDate = SnapshotCoercion.str(d["expectedReturnDate"]),
        actualReturnDate = SnapshotCoercion.str(d["actualReturnDate"]),
        systemQty = SnapshotCoercion.dbl(d["systemQty"], 0.0),
        physicalQty = SnapshotCoercion.dbl(d["physicalQty"], 0.0),
        varianceQty = SnapshotCoercion.dbl(d["varianceQty"], 0.0),
        approvalStatus = SnapshotCoercion.str(d["approvalStatus"], "NA").ifBlank { "NA" },
        approvedBy = SnapshotCoercion.str(d["approvedBy"]),
        status = SnapshotCoercion.str(d["status"], "OPEN").ifBlank { "OPEN" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun toolingAssetFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): ToolingAssetRecord = ToolingAssetRecord(
        id = id,
        assetType = SnapshotCoercion.str(d["assetType"], "FOUNDRY_PATTERN").ifBlank { "FOUNDRY_PATTERN" },
        assetCode = SnapshotCoercion.str(d["assetCode"]),
        assetName = SnapshotCoercion.str(d["assetName"]),
        valveSizeRating = SnapshotCoercion.str(d["valveSizeRating"]),
        alloyGrade = SnapshotCoercion.str(d["alloyGrade"]),
        locationType = SnapshotCoercion.str(d["locationType"], "IN_PLANT").ifBlank { "IN_PLANT" },
        custodianVendor = SnapshotCoercion.str(d["custodianVendor"]),
        currentShots = SnapshotCoercion.dbl(d["currentShots"], 0.0),
        maxLifeShots = SnapshotCoercion.dbl(d["maxLifeShots"], 5000.0),
        qty = SnapshotCoercion.dbl(d["qty"], 1.0),
        uom = SnapshotCoercion.str(d["uom"], "NOS").ifBlank { "NOS" },
        unitCost = SnapshotCoercion.dbl(d["unitCost"], 0.0),
        machineName = SnapshotCoercion.str(d["machineName"]),
        operatorName = SnapshotCoercion.str(d["operatorName"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        lastMaintDate = SnapshotCoercion.str(d["lastMaintDate"]),
        nextMaintDate = SnapshotCoercion.str(d["nextMaintDate"]),
        status = SnapshotCoercion.str(d["status"], "ACTIVE").ifBlank { "ACTIVE" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun qaComplianceFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): QaComplianceRecord = QaComplianceRecord(
        id = id,
        recordType = SnapshotCoercion.str(d["recordType"], "CALIBRATION").ifBlank { "CALIBRATION" },
        docNo = SnapshotCoercion.str(d["docNo"]),
        title = SnapshotCoercion.str(d["title"]),
        category = SnapshotCoercion.str(d["category"]),
        gaugeCode = SnapshotCoercion.str(d["gaugeCode"]),
        nablCertNo = SnapshotCoercion.str(d["nablCertNo"]),
        agencyName = SnapshotCoercion.str(d["agencyName"]),
        lastDate = SnapshotCoercion.str(d["lastDate"]),
        dueDate = SnapshotCoercion.str(d["dueDate"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        soNo = SnapshotCoercion.str(d["soNo"]),
        customerName = SnapshotCoercion.str(d["customerName"]),
        valveSerialNo = SnapshotCoercion.str(d["valveSerialNo"]),
        qapStage = SnapshotCoercion.str(d["qapStage"]),
        releaseNoteNo = SnapshotCoercion.str(d["releaseNoteNo"]),
        drawingRev = SnapshotCoercion.str(d["drawingRev"]),
        docCategory = SnapshotCoercion.str(d["docCategory"]),
        effectiveDate = SnapshotCoercion.str(d["effectiveDate"]),
        ownerName = SnapshotCoercion.str(d["ownerName"]),
        photoProofDataUrl = SnapshotCoercion.str(d["photoProofDataUrl"]),
        status = SnapshotCoercion.str(d["status"], "VALID").ifBlank { "VALID" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun crmServiceFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): CrmServiceRecord = CrmServiceRecord(
        id = id,
        recordType = SnapshotCoercion.str(d["recordType"], "CRM_FOLLOWUP").ifBlank { "CRM_FOLLOWUP" },
        docNo = SnapshotCoercion.str(d["docNo"]),
        customerName = SnapshotCoercion.str(d["customerName"]),
        contactPerson = SnapshotCoercion.str(d["contactPerson"]),
        phone = SnapshotCoercion.str(d["phone"]),
        quotationNo = SnapshotCoercion.str(d["quotationNo"]),
        soNo = SnapshotCoercion.str(d["soNo"]),
        valveSerialNo = SnapshotCoercion.str(d["valveSerialNo"]),
        productName = SnapshotCoercion.str(d["productName"]),
        stage = SnapshotCoercion.str(d["stage"], "LEAD").ifBlank { "LEAD" },
        expectedValue = SnapshotCoercion.dbl(d["expectedValue"], 0.0),
        followUpDate = SnapshotCoercion.str(d["followUpDate"]),
        lastContactDate = SnapshotCoercion.str(d["lastContactDate"]),
        lostReason = SnapshotCoercion.str(d["lostReason"]),
        warrantyStartDate = SnapshotCoercion.str(d["warrantyStartDate"]),
        warrantyEndDate = SnapshotCoercion.str(d["warrantyEndDate"]),
        serviceType = SnapshotCoercion.str(d["serviceType"]),
        assignedTo = SnapshotCoercion.str(d["assignedTo"]),
        serviceCost = SnapshotCoercion.dbl(d["serviceCost"], 0.0),
        status = SnapshotCoercion.str(d["status"], "OPEN").ifBlank { "OPEN" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun bankingComplianceFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): BankingComplianceRecord = BankingComplianceRecord(
        id = id,
        recordType = SnapshotCoercion.str(d["recordType"], "PDC_CHEQUE").ifBlank { "PDC_CHEQUE" },
        docNo = SnapshotCoercion.str(d["docNo"]),
        entryDate = SnapshotCoercion.str(d["entryDate"]),
        chequeDate = SnapshotCoercion.str(d["chequeDate"]),
        chequeNo = SnapshotCoercion.str(d["chequeNo"]),
        bankName = SnapshotCoercion.str(d["bankName"]),
        partyName = SnapshotCoercion.str(d["partyName"]),
        partyPan = SnapshotCoercion.str(d["partyPan"]),
        voucherRefNo = SnapshotCoercion.str(d["voucherRefNo"]),
        direction = SnapshotCoercion.str(d["direction"], "INWARD").ifBlank { "INWARD" },
        tdsSection = SnapshotCoercion.str(d["tdsSection"]),
        taxableBase = SnapshotCoercion.dbl(d["taxableBase"], 0.0),
        ratePercent = SnapshotCoercion.dbl(d["ratePercent"], 0.0),
        amount = SnapshotCoercion.dbl(d["amount"], 0.0),
        challanNo = SnapshotCoercion.str(d["challanNo"]),
        clearedDate = SnapshotCoercion.str(d["clearedDate"]),
        status = SnapshotCoercion.str(d["status"], "PENDING").ifBlank { "PENDING" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun shiftAttendanceFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): ShiftAttendanceRecord = ShiftAttendanceRecord(
        id = id,
        attendanceDate = SnapshotCoercion.str(d["attendanceDate"]),
        empCode = SnapshotCoercion.str(d["empCode"]),
        employeeName = SnapshotCoercion.str(d["employeeName"]),
        department = SnapshotCoercion.str(d["department"], "Production").ifBlank { "Production" },
        shift = SnapshotCoercion.str(d["shift"], "Day Shift").ifBlank { "Day Shift" },
        checkInTime = SnapshotCoercion.str(d["checkInTime"], "08:00"),
        checkOutTime = SnapshotCoercion.str(d["checkOutTime"], "17:00"),
        overtimeHours = SnapshotCoercion.dbl(d["overtimeHours"], 0.0),
        machineName = SnapshotCoercion.str(d["machineName"]),
        status = SnapshotCoercion.str(d["status"], "PRESENT").ifBlank { "PRESENT" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun machineDowntimeFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): MachineDowntimeRecord = MachineDowntimeRecord(
        id = id,
        logNo = SnapshotCoercion.str(d["logNo"]),
        logDate = SnapshotCoercion.str(d["logDate"]),
        machineName = SnapshotCoercion.str(d["machineName"]),
        department = SnapshotCoercion.str(d["department"], "Machining").ifBlank { "Machining" },
        category = SnapshotCoercion.str(d["category"], "MECHANICAL").ifBlank { "MECHANICAL" },
        startTime = SnapshotCoercion.str(d["startTime"]),
        endTime = SnapshotCoercion.str(d["endTime"]),
        downtimeMinutes = SnapshotCoercion.intVal(d["downtimeMinutes"], 0),
        reportedBy = SnapshotCoercion.str(d["reportedBy"]),
        rootCause = SnapshotCoercion.str(d["rootCause"]),
        actionTaken = SnapshotCoercion.str(d["actionTaken"]),
        status = SnapshotCoercion.str(d["status"], "OPEN").ifBlank { "OPEN" },
        recordType = SnapshotCoercion.str(d["recordType"], "BREAKDOWN").ifBlank { "BREAKDOWN" },
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        idleReason = SnapshotCoercion.str(d["idleReason"]),
        activityName = SnapshotCoercion.str(d["activityName"]),
        frequency = SnapshotCoercion.str(d["frequency"]),
        lastMaintenanceDate = SnapshotCoercion.str(d["lastMaintenanceDate"]),
        dueDate = SnapshotCoercion.str(d["dueDate"]),
        scheduleDate = SnapshotCoercion.str(d["scheduleDate"]),
        workflowStage = SnapshotCoercion.str(d["workflowStage"]),
        assignedTo = SnapshotCoercion.str(d["assignedTo"]),
        vendorName = SnapshotCoercion.str(d["vendorName"]),
        sparesJson = SnapshotCoercion.jsonArrayStr(d["sparesJson"]),
        spareCostTotal = SnapshotCoercion.dbl(d["spareCostTotal"], 0.0),
        remark = SnapshotCoercion.str(d["remark"]),
        linkedGaugeCode = SnapshotCoercion.str(d["linkedGaugeCode"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun auditLogFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): AuditLogRecord = AuditLogRecord(
        id = id,
        logTime = SnapshotCoercion.str(d["logTime"]),
        actorEmail = SnapshotCoercion.str(d["actorEmail"]),
        actorName = SnapshotCoercion.str(d["actorName"]),
        module = SnapshotCoercion.str(d["module"]),
        action = SnapshotCoercion.str(d["action"], "CREATE").ifBlank { "CREATE" },
        docRef = SnapshotCoercion.str(d["docRef"]),
        summary = SnapshotCoercion.str(d["summary"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun teamMessageFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): TeamMessageRecord = TeamMessageRecord(
        id = id,
        senderUid = SnapshotCoercion.str(d["senderUid"]),
        senderName = SnapshotCoercion.str(d["senderName"]),
        senderEmail = SnapshotCoercion.str(d["senderEmail"]),
        senderRole = SnapshotCoercion.str(d["senderRole"], "staff").ifBlank { "staff" },
        recipientUid = SnapshotCoercion.str(d["recipientUid"], "ALL").ifBlank { "ALL" },
        recipientName = SnapshotCoercion.str(d["recipientName"], "All Staff"),
        channel = SnapshotCoercion.str(d["channel"], "GENERAL").ifBlank { "GENERAL" },
        messageText = SnapshotCoercion.str(d["messageText"]),
        sentTimeText = SnapshotCoercion.str(d["sentTimeText"]),
        priority = SnapshotCoercion.str(d["priority"], "NORMAL").ifBlank { "NORMAL" },
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun financeVoucherFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): FinanceVoucherRecord = FinanceVoucherRecord(
        id = id,
        voucherType = SnapshotCoercion.str(d["voucherType"], "SALES_INVOICE").ifBlank { "SALES_INVOICE" },
        voucherNo = SnapshotCoercion.str(d["voucherNo"]),
        voucherDate = SnapshotCoercion.str(d["voucherDate"]),
        dueDate = SnapshotCoercion.str(d["dueDate"]),
        partyName = SnapshotCoercion.str(d["partyName"]),
        partyGstin = SnapshotCoercion.str(d["partyGstin"]),
        partyType = SnapshotCoercion.str(d["partyType"], "CUSTOMER").ifBlank { "CUSTOMER" },
        gstType = SnapshotCoercion.str(d["gstType"], "CGST_SGST").ifBlank { "CGST_SGST" },
        refDocNo = SnapshotCoercion.str(d["refDocNo"]),
        soOrPoNo = SnapshotCoercion.str(d["soOrPoNo"]),
        ewayBillNo = SnapshotCoercion.str(d["ewayBillNo"]),
        vehicleNo = SnapshotCoercion.str(d["vehicleNo"]),
        transportName = SnapshotCoercion.str(d["transportName"]),
        itemsJson = SnapshotCoercion.jsonArrayStr(d["itemsJson"]),
        subTotal = SnapshotCoercion.dbl(d["subTotal"], 0.0),
        freightAmount = SnapshotCoercion.dbl(d["freightAmount"], 0.0),
        packingAmount = SnapshotCoercion.dbl(d["packingAmount"], 0.0),
        cgstAmount = SnapshotCoercion.dbl(d["cgstAmount"], 0.0),
        sgstAmount = SnapshotCoercion.dbl(d["sgstAmount"], 0.0),
        igstAmount = SnapshotCoercion.dbl(d["igstAmount"], 0.0),
        tcsAmount = SnapshotCoercion.dbl(d["tcsAmount"], 0.0),
        tdsAmount = SnapshotCoercion.dbl(d["tdsAmount"], 0.0),
        roundOffAmount = SnapshotCoercion.dbl(d["roundOffAmount"], 0.0),
        netAmount = SnapshotCoercion.dbl(d["netAmount"], 0.0),
        paidAmount = SnapshotCoercion.dbl(d["paidAmount"], 0.0),
        balanceAmount = SnapshotCoercion.dbl(d["balanceAmount"], 0.0),
        paymentMode = SnapshotCoercion.str(d["paymentMode"]),
        paymentRef = SnapshotCoercion.str(d["paymentRef"]),
        isExport = SnapshotCoercion.boolVal(d["isExport"], false),
        currency = SnapshotCoercion.str(d["currency"], "INR").ifBlank { "INR" },
        exchangeRate = SnapshotCoercion.dbl(d["exchangeRate"], 1.0),
        incoterms = SnapshotCoercion.str(d["incoterms"]),
        portOfLoading = SnapshotCoercion.str(d["portOfLoading"]),
        portOfDischarge = SnapshotCoercion.str(d["portOfDischarge"]),
        shippingBillNo = SnapshotCoercion.str(d["shippingBillNo"]),
        lutOrIgstType = SnapshotCoercion.str(d["lutOrIgstType"]),
        packingCratesJson = SnapshotCoercion.jsonArrayStr(d["packingCratesJson"]),
        irnNo = SnapshotCoercion.str(d["irnNo"]),
        ackNo = SnapshotCoercion.str(d["ackNo"]),
        ackDate = SnapshotCoercion.str(d["ackDate"]),
        signedQrText = SnapshotCoercion.str(d["signedQrText"]),
        status = SnapshotCoercion.str(d["status"], "UNPAID").ifBlank { "UNPAID" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun valveSerialFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): ValveSerialRecord = ValveSerialRecord(
        id = id,
        serialNo = SnapshotCoercion.str(d["serialNo"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        soNo = SnapshotCoercion.str(d["soNo"]),
        customerName = SnapshotCoercion.str(d["customerName"]),
        productName = SnapshotCoercion.str(d["productName"]),
        valveType = SnapshotCoercion.str(d["valveType"]),
        sizeRating = SnapshotCoercion.str(d["sizeRating"]),
        materialGrade = SnapshotCoercion.str(d["materialGrade"]),
        bodyHeatNo = SnapshotCoercion.str(d["bodyHeatNo"]),
        bonnetHeatNo = SnapshotCoercion.str(d["bonnetHeatNo"]),
        trimHeatNo = SnapshotCoercion.str(d["trimHeatNo"]),
        chemicalSpec = SnapshotCoercion.str(d["chemicalSpec"]),
        mechanicalSpec = SnapshotCoercion.str(d["mechanicalSpec"]),
        shellTestBar = SnapshotCoercion.dbl(d["shellTestBar"], 207.0),
        seatTestBar = SnapshotCoercion.dbl(d["seatTestBar"], 152.0),
        airTestBar = SnapshotCoercion.dbl(d["airTestBar"], 6.0),
        holdTimeSec = SnapshotCoercion.intVal(d["holdTimeSec"], 60),
        hydroResult = SnapshotCoercion.str(d["hydroResult"], "PENDING").ifBlank { "PENDING" },
        ndtStatus = SnapshotCoercion.str(d["ndtStatus"], "PENDING").ifBlank { "PENDING" },
        finalResult = SnapshotCoercion.str(d["finalResult"], "PENDING").ifBlank { "PENDING" },
        mtcNo = SnapshotCoercion.str(d["mtcNo"]),
        mtcDate = SnapshotCoercion.str(d["mtcDate"]),
        packingNo = SnapshotCoercion.str(d["packingNo"]),
        dcNo = SnapshotCoercion.str(d["dcNo"]),
        invoiceNo = SnapshotCoercion.str(d["invoiceNo"]),
        inspectorName = SnapshotCoercion.str(d["inspectorName"]),
        serialMode = SnapshotCoercion.str(d["serialMode"]),
        soLineKey = SnapshotCoercion.str(d["soLineKey"]),
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun presenceSessionFromMap(
        id: String,
        d: Map<String, Any?>,
        lastSeen: Timestamp? = null,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): PresenceSessionRecord = PresenceSessionRecord(
        id = id,
        uid = SnapshotCoercion.str(d["uid"]),
        deviceId = SnapshotCoercion.str(d["deviceId"]),
        sessionId = SnapshotCoercion.str(d["sessionId"]),
        platform = SnapshotCoercion.str(d["platform"], "web").ifBlank { "web" },
        status = SnapshotCoercion.str(d["status"], "offline").ifBlank { "offline" },
        displayName = SnapshotCoercion.str(d["displayName"]),
        role = SnapshotCoercion.str(d["role"], "staff").ifBlank { "staff" },
        appVersion = SnapshotCoercion.str(d["appVersion"]),
        lastSeen = lastSeen,
        clientHeartbeatMs = SnapshotCoercion.longVal(d["clientHeartbeatMs"], 0L),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun systemCounterFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): SystemCounterRecord = SystemCounterRecord(
        id = id,
        counterType = SnapshotCoercion.str(d["counterType"], "VALVE_SERIAL").ifBlank { "VALVE_SERIAL" },
        prefix = SnapshotCoercion.str(d["prefix"], "G26").ifBlank { "G26" },
        padLength = SnapshotCoercion.intVal(d["padLength"], 4).coerceIn(2, 8),
        lastSeq = SnapshotCoercion.longVal(d["lastSeq"], 0L).coerceAtLeast(0L),
        updatedByName = SnapshotCoercion.str(d["updatedByName"]),
        overrideAuditReason = SnapshotCoercion.str(d["overrideAuditReason"]),
        lastReservedRange = SnapshotCoercion.str(d["lastReservedRange"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun bomDefinitionFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): BomDefinitionRecord = BomDefinitionRecord(
        id = id,
        parentItemId = SnapshotCoercion.str(d["parentItemId"]),
        parentItemCode = SnapshotCoercion.str(d["parentItemCode"]),
        parentItemName = SnapshotCoercion.str(d["parentItemName"]),
        drawingNo = SnapshotCoercion.str(d["drawingNo"]),
        drawingRev = SnapshotCoercion.str(d["drawingRev"], "R0").ifBlank { "R0" },
        revisionDate = SnapshotCoercion.str(d["revisionDate"]),
        bomLinesJson = SnapshotCoercion.jsonArrayStr(d["bomLinesJson"], "[]").ifBlank { "[]" },
        workbenchJson = SnapshotCoercion.jsonArrayStr(d["workbenchJson"]),
        totalEstCost = SnapshotCoercion.dbl(d["totalEstCost"], 0.0),
        status = SnapshotCoercion.str(d["status"], "ACTIVE").ifBlank { "ACTIVE" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun capaFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): CapaRecord = CapaRecord(
        id = id,
        capaNo = SnapshotCoercion.str(d["capaNo"]),
        recordType = SnapshotCoercion.str(d["recordType"], "COMPLAINT").ifBlank { "COMPLAINT" },
        complaintDate = SnapshotCoercion.str(d["complaintDate"]),
        customerName = SnapshotCoercion.str(d["customerName"]),
        valveSerialNo = SnapshotCoercion.str(d["valveSerialNo"]),
        prcNo = SnapshotCoercion.str(d["prcNo"]),
        heatNo = SnapshotCoercion.str(d["heatNo"]),
        productName = SnapshotCoercion.str(d["productName"]),
        returnQty = SnapshotCoercion.dbl(d["returnQty"], 0.0),
        defectCategory = SnapshotCoercion.str(d["defectCategory"], "LEAKAGE").ifBlank { "LEAKAGE" },
        severity = SnapshotCoercion.str(d["severity"], "MAJOR").ifBlank { "MAJOR" },
        containmentAction = SnapshotCoercion.str(d["containmentAction"]),
        rootCause5Why = SnapshotCoercion.str(d["rootCause5Why"]),
        correctiveAction = SnapshotCoercion.str(d["correctiveAction"]),
        preventiveAction = SnapshotCoercion.str(d["preventiveAction"]),
        ownerName = SnapshotCoercion.str(d["ownerName"]),
        targetDate = SnapshotCoercion.str(d["targetDate"]),
        closedDate = SnapshotCoercion.str(d["closedDate"]),
        status = SnapshotCoercion.str(d["status"], "OPEN").ifBlank { "OPEN" },
        photoProofDataUrl = SnapshotCoercion.str(d["photoProofDataUrl"]),
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun vendorRateFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): VendorRateRecord = VendorRateRecord(
        id = id,
        vendorName = SnapshotCoercion.str(d["vendorName"]),
        processName = SnapshotCoercion.str(d["processName"]),
        itemName = SnapshotCoercion.str(d["itemName"]),
        uom = SnapshotCoercion.str(d["uom"], "NOS").ifBlank { "NOS" },
        contractRate = SnapshotCoercion.dbl(d["contractRate"], 0.0),
        scrapAllowancePct = SnapshotCoercion.dbl(d["scrapAllowancePct"], 2.0),
        validFrom = SnapshotCoercion.str(d["validFrom"]),
        validTo = SnapshotCoercion.str(d["validTo"]),
        status = SnapshotCoercion.str(d["status"], "ACTIVE").ifBlank { "ACTIVE" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun factoryExpenseFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): FactoryExpenseRecord = FactoryExpenseRecord(
        id = id,
        expenseNo = SnapshotCoercion.str(d["expenseNo"]),
        expenseDate = SnapshotCoercion.str(d["expenseDate"]),
        category = SnapshotCoercion.str(d["category"], "ELECTRICITY").ifBlank { "ELECTRICITY" },
        ledgerName = SnapshotCoercion.str(d["ledgerName"]),
        vendorName = SnapshotCoercion.str(d["vendorName"]),
        gstin = SnapshotCoercion.str(d["gstin"]),
        taxableAmount = SnapshotCoercion.dbl(d["taxableAmount"], 0.0),
        gstPercent = SnapshotCoercion.dbl(d["gstPercent"], 0.0),
        gstAmount = SnapshotCoercion.dbl(d["gstAmount"], 0.0),
        totalAmount = SnapshotCoercion.dbl(d["totalAmount"], 0.0),
        paymentMode = SnapshotCoercion.str(d["paymentMode"], "BANK").ifBlank { "BANK" },
        refNo = SnapshotCoercion.str(d["refNo"]),
        itcEligible = SnapshotCoercion.boolVal(d["itcEligible"], false),
        status = SnapshotCoercion.str(d["status"], "PAID").ifBlank { "PAID" },
        remark = SnapshotCoercion.str(d["remark"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    fun aiLearningRuleFromMap(
        id: String,
        d: Map<String, Any?>,
        createdAt: Timestamp? = null,
        updatedAt: Timestamp? = null
    ): AiLearningRuleRecord = AiLearningRuleRecord(
        id = id,
        recordType = SnapshotCoercion.str(d["recordType"], "RULE").ifBlank { "RULE" },
        category = SnapshotCoercion.str(d["category"], "SOP_RULE").ifBlank { "SOP_RULE" },
        title = SnapshotCoercion.str(d["title"]),
        instruction = SnapshotCoercion.str(d["instruction"]),
        moduleScope = SnapshotCoercion.str(d["moduleScope"], "ALL").ifBlank { "ALL" },
        languageHint = SnapshotCoercion.str(d["languageHint"], "AUTO").ifBlank { "AUTO" },
        enabled = SnapshotCoercion.boolVal(d["enabled"], true),
        helpfulCount = SnapshotCoercion.longVal(d["helpfulCount"], 0L),
        unhelpfulCount = SnapshotCoercion.longVal(d["unhelpfulCount"], 0L),
        createdByName = SnapshotCoercion.str(d["createdByName"]),
        updatedByName = SnapshotCoercion.str(d["updatedByName"]),
        memberUids = SnapshotCoercion.members(d["memberUids"]),
        createdBy = SnapshotCoercion.str(d["createdBy"]),
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> decodeByClass(
        clazz: Class<T>,
        doc: com.google.firebase.firestore.DocumentSnapshot
    ): T? {
        val d = doc.data ?: emptyMap<String, Any?>()
        val cAt = SnapshotCoercion.ts(doc, "createdAt")
        val uAt = SnapshotCoercion.ts(doc, "updatedAt")
        return when (clazz) {
            WorkspaceMeta::class.java -> workspaceMetaFromMap(doc.id, d, cAt, uAt) as T
            WorkspaceMember::class.java -> workspaceMemberFromMap(doc.id, d, cAt, uAt) as T
            SharedAiConfig::class.java -> sharedAiConfigFromMap(doc.id, d, cAt, uAt) as T
            CompanyInfo::class.java -> companyInfoFromMap(doc.id, d, cAt, uAt) as T
            ConfigMasterRecord::class.java -> configMasterFromMap(doc.id, d, cAt, uAt) as T
            EmployeeRecord::class.java -> employeeFromMap(doc.id, d, cAt, uAt) as T
            PartyRecord::class.java -> partyFromMap(doc.id, d, cAt, uAt) as T
            ItemRecord::class.java -> itemFromMap(doc.id, d, cAt, uAt) as T
            PurchaseDocRecord::class.java -> PurchaseDocRecord.fromSnapshot(doc) as T
            StoreTxnRecord::class.java -> storeTxnFromMap(doc.id, d, cAt, uAt) as T
            PrcRecord::class.java -> prcFromMap(doc.id, d, cAt, uAt) as T
            ProcessLogRecord::class.java -> processLogFromMap(doc.id, d, cAt, uAt) as T
            OutsourceChallanRecord::class.java -> outsourceChallanFromMap(doc.id, d, cAt, uAt) as T
            QcRecord::class.java -> qcFromMap(doc.id, d, cAt, uAt) as T
            SalesDocRecord::class.java -> SalesDocRecord.fromSnapshot(doc) as T
            DispatchRecord::class.java -> DispatchRecord.fromSnapshot(doc) as T
            ShiftAttendanceRecord::class.java -> shiftAttendanceFromMap(doc.id, d, cAt, uAt) as T
            MachineDowntimeRecord::class.java -> machineDowntimeFromMap(doc.id, d, cAt, uAt) as T
            AuditLogRecord::class.java -> auditLogFromMap(doc.id, d, cAt, uAt) as T
            TeamMessageRecord::class.java -> teamMessageFromMap(doc.id, d, cAt, uAt) as T
            FinanceVoucherRecord::class.java -> financeVoucherFromMap(doc.id, d, cAt, uAt) as T
            ValveSerialRecord::class.java -> valveSerialFromMap(doc.id, d, cAt, uAt) as T
            BomDefinitionRecord::class.java -> bomDefinitionFromMap(doc.id, d, cAt, uAt) as T
            CapaRecord::class.java -> capaFromMap(doc.id, d, cAt, uAt) as T
            VendorRateRecord::class.java -> vendorRateFromMap(doc.id, d, cAt, uAt) as T
            FactoryExpenseRecord::class.java -> factoryExpenseFromMap(doc.id, d, cAt, uAt) as T
            PayrollRecord::class.java -> payrollFromMap(doc.id, d, cAt, uAt) as T
            GateAndAuditRecord::class.java -> gateAuditFromMap(doc.id, d, cAt, uAt) as T
            ToolingAssetRecord::class.java -> toolingAssetFromMap(doc.id, d, cAt, uAt) as T
            QaComplianceRecord::class.java -> qaComplianceFromMap(doc.id, d, cAt, uAt) as T
            CrmServiceRecord::class.java -> crmServiceFromMap(doc.id, d, cAt, uAt) as T
            BankingComplianceRecord::class.java -> bankingComplianceFromMap(doc.id, d, cAt, uAt) as T
            IbrMtcRecord::class.java -> IbrMtcRecord.fromSnapshot(doc) as T
            IbrLogRecord::class.java -> IbrLogRecord.fromSnapshot(doc) as T
            IbrMoveRecord::class.java -> IbrMoveRecord.fromSnapshot(doc) as T
            IbrOrderRecord::class.java -> IbrOrderRecord.fromSnapshot(doc) as T
            AiLearningRuleRecord::class.java -> aiLearningRuleFromMap(doc.id, d, cAt, uAt) as T
            PresenceSessionRecord::class.java -> presenceSessionFromMap(doc.id, d, SnapshotCoercion.ts(doc, "lastSeen"), cAt, uAt) as T
            SystemCounterRecord::class.java -> systemCounterFromMap(doc.id, d, cAt, uAt) as T
            else -> doc.toObject(clazz, com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        }
    }
}





