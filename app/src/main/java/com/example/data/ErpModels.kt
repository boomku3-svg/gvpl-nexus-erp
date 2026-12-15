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
    NPD("NPD (Engineering)", "Commercial"),
    PACKING_DISPATCH("Packing & Dispatch", "Logistics"),
    REPORTS("Report Hub (26)", "Analytics & Reports"),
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
            val est = com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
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
                createdAt = doc.getTimestamp("createdAt", est),
                updatedAt = doc.getTimestamp("updatedAt", est)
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
    val stockBefore: Double = 0.0,
    val price: Double = 0.0,
    val returnable: Boolean = false,
    val finalStore: Boolean = false,
    val issuedTo: String = "",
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
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
    val remark: String = "",
    val memberUids: List<String> = emptyList(),
    val createdBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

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
    "memberUids" to members,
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
    "stockBefore" to stockBefore,
    "price" to price,
    "returnable" to returnable,
    "finalStore" to finalStore,
    "issuedTo" to issuedTo,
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
    "detailsJson" to detailsJson.take(16000),
    "reportImageThumb" to reportImageThumb.take(90000),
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
    "itemsJson" to itemsJson.take(24000),
    "batchDetailsJson" to batchDetailsJson.take(12000),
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
    "itemsJson" to itemsJson.take(32000),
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
    val remark: String = "",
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
    "sparesJson" to sparesJson.take(8000),
    "remark" to remark.trim().take(500),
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
    val badgeCode: String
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
    val links: List<LinkedRecordRef>
)

enum class DiagnosticSeverity { CRITICAL, WARNING, INFO }

enum class DiagnosticCategory {
    PURCHASE_SYNC,
    STOCK_LEDGER,
    PRC_MATH,
    BROKEN_LINK,
    DOC_NUMBERING,
    DUPLICATE_MASTER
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
    val patches: List<DiagnosticPatch>
)

data class AutoFixUndoEntry(
    val appliedAt: String,
    val patches: List<DiagnosticPatch>,
    val summary: String
)


