package com.example.data

/**
 * Authoritative GVPL Account Master Catalog matching all 7 screenshots of gvpl.nbterp.com:
 * - 6 Customers (Customer + New Lead sub-tabs)
 * - 14 Suppliers
 * - 6 Jobwork Vendors
 * Plus Indian GSTIN verification (PAN & State auto-detection), currency formatting,
 * and structured helpers for Extra Contacts, GST Branch Details, and Vendor Processes.
 */
data class GstinVerifyResult(
    val valid: Boolean,
    val normalizedGstin: String,
    val extractedPan: String = "",
    val stateCode: String = "",
    val stateName: String = "",
    val message: String
)

data class PartyContactItem(
    val name: String,
    val designation: String = "",
    val mobile: String = "",
    val email: String = ""
)

data class PartyGstBranchItem(
    val gstin: String,
    val state: String = "Gujarat",
    val city: String = "",
    val pincode: String = "",
    val deliveryAddress: String = ""
)

data class VendorProcessRateItem(
    val processName: String,
    val ratePerUnit: String = "",
    val unit: String = "NOS",
    val remark: String = ""
)

object GvplAccountCatalog {

    val PRIMARY_ACCOUNT_SECTIONS: List<Pair<String, String>> = listOf(
        "CUSTOMER" to "Customer",
        "SUPPLIER" to "Supplier",
        "VENDOR" to "Vendor"
    )

    val CUSTOMER_SUB_TABS: List<Pair<String, String>> = listOf(
        "CUSTOMER" to "Customer",
        "LEAD" to "New Lead"
    )

    val REGISTRATION_TYPES: List<String> = listOf(
        "Registered",
        "Unregistered",
        "Composition",
        "SEZ",
        "Export",
        "UIN Holder"
    )

    private val GST_STATE_CODES: Map<String, String> = mapOf(
        "01" to "Jammu & Kashmir",
        "02" to "Himachal Pradesh",
        "03" to "Punjab",
        "04" to "Chandigarh",
        "05" to "Uttarakhand",
        "06" to "Haryana",
        "07" to "Delhi",
        "08" to "Rajasthan",
        "09" to "Uttar Pradesh",
        "10" to "Bihar",
        "18" to "Assam",
        "19" to "West Bengal",
        "20" to "Jharkhand",
        "21" to "Odisha",
        "22" to "Chhattisgarh",
        "23" to "Madhya Pradesh",
        "24" to "Gujarat",
        "26" to "Dadra & Nagar Haveli and Daman & Diu",
        "27" to "Maharashtra",
        "29" to "Karnataka",
        "30" to "Goa",
        "32" to "Kerala",
        "33" to "Tamil Nadu",
        "34" to "Puducherry",
        "36" to "Telangana",
        "37" to "Andhra Pradesh"
    )

    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")

    fun normalizeRegistrationType(raw: String): String = when (raw.trim().lowercase()) {
        "registerd", "registered", "" -> "Registered"
        "unregistered" -> "Unregistered"
        "composition" -> "Composition"
        "sez" -> "SEZ"
        "export" -> "Export"
        "uin holder", "uin" -> "UIN Holder"
        else -> raw.trim()
    }

    fun isGstinRequired(registrationType: String): Boolean {
        val norm = normalizeRegistrationType(registrationType)
        return norm != "Unregistered" && norm != "Export"
    }

    /**
     * Validates a 15-character Indian GSTIN format, checks state code, verifies mod-36 check digit,
     * and extracts the embedded 10-character PAN and Indian State name.
     */
    fun verifyIndianGstin(rawInput: String): GstinVerifyResult {
        val gstin = rawInput.trim().uppercase().replace(" ", "")
        if (gstin.isEmpty()) {
            return GstinVerifyResult(
                valid = false,
                normalizedGstin = "",
                message = "Enter a 15-character GSTIN to verify (e.g. 24AAKCG2599R1ZP)."
            )
        }
        if (gstin.length != 15) {
            return GstinVerifyResult(
                valid = false,
                normalizedGstin = gstin,
                message = "GSTIN must be exactly 15 characters (currently ${gstin.length})."
            )
        }
        if (!GSTIN_REGEX.matches(gstin)) {
            return GstinVerifyResult(
                valid = false,
                normalizedGstin = gstin,
                message = "Invalid GSTIN format. Expected 2-digit State + 10-char PAN + Entity + Z + Checksum."
            )
        }
        val stateCode = gstin.substring(0, 2)
        val pan = gstin.substring(2, 12)
        val stateName = GST_STATE_CODES[stateCode] ?: "Other / Outside India"
        val checksumOk = verifyGstinChecksum(gstin)
        val note = if (checksumOk) {
            "Verified GSTIN ($stateCode - $stateName). PAN $pan auto-filled."
        } else {
            "Format valid ($stateCode - $stateName, PAN $pan), but check digit mismatch — please double-check last character."
        }
        return GstinVerifyResult(
            valid = true,
            normalizedGstin = gstin,
            extractedPan = pan,
            stateCode = stateCode,
            stateName = stateName,
            message = note
        )
    }

    private fun verifyGstinChecksum(gstin: String): Boolean {
        val chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        var sum = 0
        for (i in 0 until 14) {
            val digit = chars.indexOf(gstin[i])
            if (digit < 0) return false
            val factor = if (i % 2 == 0) 1 else 2
            val product = digit * factor
            sum += (product / 36) + (product % 36)
        }
        val checkIdx = (36 - (sum % 36)) % 36
        return chars[checkIdx] == gstin[14]
    }

    fun formatCurrencyOption(code: String, symbol: String, name: String): String {
        val sym = symbol.trim()
        return if (sym.isBlank() || sym == "-") {
            "$code [ - $name ]"
        } else {
            "$code [ $sym - $name ]"
        }
    }

    fun extractCurrencyCode(displayOrCode: String): String {
        return displayOrCode.substringBefore("[").trim().uppercase().ifBlank { "INR" }
    }

    // --- Structured parsers / serializers for Row Action Popups ---

    fun parseExtraContacts(raw: String): List<PartyContactItem> = raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { line ->
            val parts = line.split("|")
            PartyContactItem(
                name = parts.getOrNull(0).orEmpty().trim(),
                designation = parts.getOrNull(1).orEmpty().trim(),
                mobile = parts.getOrNull(2).orEmpty().trim(),
                email = parts.getOrNull(3).orEmpty().trim()
            )
        }

    fun serializeExtraContacts(items: List<PartyContactItem>): String = items
        .filter { it.name.isNotBlank() || it.mobile.isNotBlank() }
        .joinToString("\n") {
            listOf(
                it.name.replace("|", " ").trim(),
                it.designation.replace("|", " ").trim(),
                it.mobile.replace("|", " ").trim(),
                it.email.replace("|", " ").trim()
            ).joinToString("|")
        }

    fun parseGstBranches(raw: String): List<PartyGstBranchItem> = raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { line ->
            val parts = line.split("|")
            PartyGstBranchItem(
                gstin = parts.getOrNull(0).orEmpty().trim(),
                state = parts.getOrNull(1).orEmpty().trim().ifBlank { "Gujarat" },
                city = parts.getOrNull(2).orEmpty().trim(),
                pincode = parts.getOrNull(3).orEmpty().trim(),
                deliveryAddress = parts.getOrNull(4).orEmpty().trim()
            )
        }

    fun serializeGstBranches(items: List<PartyGstBranchItem>): String = items
        .filter { it.gstin.isNotBlank() || it.deliveryAddress.isNotBlank() }
        .joinToString("\n") {
            listOf(
                it.gstin.replace("|", " ").trim().uppercase(),
                it.state.replace("|", " ").trim(),
                it.city.replace("|", " ").trim(),
                it.pincode.replace("|", " ").trim(),
                it.deliveryAddress.replace("|", " ").trim()
            ).joinToString("|")
        }

    fun parseVendorProcesses(raw: String): List<VendorProcessRateItem> = raw.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .map { line ->
            val parts = line.split("|")
            VendorProcessRateItem(
                processName = parts.getOrNull(0).orEmpty().trim(),
                ratePerUnit = parts.getOrNull(1).orEmpty().trim(),
                unit = parts.getOrNull(2).orEmpty().trim().ifBlank { "NOS" },
                remark = parts.getOrNull(3).orEmpty().trim()
            )
        }

    fun serializeVendorProcesses(items: List<VendorProcessRateItem>): String = items
        .filter { it.processName.isNotBlank() }
        .joinToString("\n") {
            listOf(
                it.processName.replace("|", " ").trim(),
                it.ratePerUnit.replace("|", " ").trim(),
                it.unit.replace("|", " ").trim().ifBlank { "NOS" },
                it.remark.replace("|", " ").trim()
            ).joinToString("|")
        }

    /**
     * All 26 authentic GVPL accounts directly captured from the production ERP screenshots:
     * 6 Customers + 14 Suppliers + 6 Jobwork Vendors.
     */
    fun authenticGvplParties(): List<Pair<String, PartyRecord>> = listOf(
        // 6 Customers (Customer.png)
        "acct_cust_1" to PartyRecord(
            partyType = "CUSTOMER",
            partyCode = "NBTL",
            companyName = "NATIVEBIT TECHNOLOGIES LLP",
            contactPerson = "ANKIT SAVSANI",
            mobile = "9978985775",
            whatsapp = "9978985775",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360004"
        ),
        "acct_cust_2" to PartyRecord(
            partyType = "CUSTOMER",
            partyCode = "",
            companyName = "Ghanshyam Engineering",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_cust_3" to PartyRecord(
            partyType = "CUSTOMER",
            partyCode = "",
            companyName = "HAWA ENGINEERS LTD.",
            contactPerson = "Mr. ABDULABHAI",
            mobile = "9979882386",
            whatsapp = "9979882386",
            creditDays = 45,
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Ahmedabad",
            pincode = "382445",
            address = "Plot 129, Phase-II, GIDC Vatva, Ahmedabad, Gujarat"
        ),
        "acct_cust_4" to PartyRecord(
            partyType = "CUSTOMER",
            partyCode = "",
            companyName = "JSN ENTERPRISE",
            contactPerson = "Mr. RUSHI JANI",
            mobile = "9374275997",
            whatsapp = "9374275997",
            creditDays = 30,
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Vadodara",
            pincode = "390010",
            address = "Makarpura GIDC Estate, Vadodara, Gujarat"
        ),
        "acct_cust_5" to PartyRecord(
            partyType = "CUSTOMER",
            partyCode = "",
            companyName = "J G VALVES & FITTINGS (I) PVT. LTD.",
            contactPerson = "Mr. SUNIL CHAVAN",
            mobile = "9449596935",
            whatsapp = "9449596935",
            creditDays = 45,
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Maharashtra",
            city = "Pune",
            pincode = "411026",
            address = "MIDC Bhosari Industrial Area, Pune, Maharashtra"
        ),
        "acct_cust_6" to PartyRecord(
            partyType = "CUSTOMER",
            partyCode = "",
            companyName = "CESARE BONETTI INTERNATIONAL PRIVATE LIMITED",
            contactPerson = "GANESH GOVAVI",
            mobile = "7888001294",
            whatsapp = "7888001294",
            creditDays = 60,
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Maharashtra",
            city = "Mumbai",
            pincode = "400072",
            address = "Andheri East Industrial Estate, Mumbai, Maharashtra"
        ),

        // 14 Suppliers (Supplier.png)
        "acct_sup_1" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "STELLOY TECHNOCAST PVT. LTD.",
            mobile = "7698221076",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_2" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "NEON TECHNOCAST PVT.LTD.",
            mobile = "9737331133",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_3" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "ANANDMAYEE FORGINGS PVT. LTD.",
            mobile = "8860517655",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_4" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "JAIN STEEL INDUSTRIES",
            mobile = "9904400506",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Ahmedabad",
            pincode = "380024"
        ),
        "acct_sup_5" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "Jalaram Printpack",
            contactPerson = "Dhruvin Chandubhai Khunt",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_6" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "Multi Pack Packaging",
            contactPerson = "Hasmukhbhai Bharatbhai Jiyani",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_7" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "PACKLON INDUSTRIES",
            contactPerson = "Sachin Ghanshyambhai Patel",
            mobile = "8866732051",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_8" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "R.D. FORGE",
            mobile = "9427237105",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_9" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "MAXICON STEEL INDUSTRIES",
            contactPerson = "Anasi Devi Ishwar Lal",
            mobile = "98204 47851",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Maharashtra",
            city = "Mumbai",
            pincode = "400004"
        ),
        "acct_sup_10" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "STEAM SEAL PRODUCTS",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_11" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "MADHAV ENTERPRISE",
            mobile = "8000124800",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024"
        ),
        "acct_sup_12" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "MEHTA METAL CORPORATION",
            contactPerson = "Chhaganlal Siremal Mehta",
            mobile = "9820722080",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Maharashtra",
            city = "Mumbai",
            pincode = "400004"
        ),
        "acct_sup_13" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "Suraj Metal Corporation",
            mobile = "9869557111",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Maharashtra",
            city = "Mumbai",
            pincode = "400004"
        ),
        "acct_sup_14" to PartyRecord(
            partyType = "SUPPLIER",
            companyName = "LAXCON STEELS LIMITED",
            contactPerson = "ajay salunkhe",
            mobile = "8655470399",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Ahmedabad",
            pincode = "382210"
        ),

        // 6 Jobwork Vendors (Vendor.png)
        "acct_vnd_1" to PartyRecord(
            partyType = "VENDOR",
            companyName = "RADHARAMAN INDUTRIES",
            contactPerson = "NARENDRABHAI",
            mobile = "9722260041",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024",
            address = "SURVEY NO.- 59/1, PLOT NO.- 6, NEAR SHREE AMBIKA RING FORGE, SIDC ROAD, AT.- VERAVAL - SHAPAR-360024",
            vendorProcesses = "Forging|40|NOS|Hot die forging"
        ),
        "acct_vnd_2" to PartyRecord(
            partyType = "VENDOR",
            companyName = "HARIKRUSHNA TECHNO FORGE",
            contactPerson = "RENISHBHAI",
            mobile = "+91 99980 18565",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024",
            address = "Survey No.-64, Plot No.-11, SIDC Main Road, Nr. Sanjivani Casting, Ta. Kotda Sangani, Dist. Rajkot(Guj.)INDIA.",
            vendorProcesses = "Forging|42|NOS|Valve body & bonnet forging"
        ),
        "acct_vnd_3" to PartyRecord(
            partyType = "VENDOR",
            companyName = "SHIV SHAKTI ENGINEERING",
            contactPerson = "MILANBHAI",
            mobile = "8000090134",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024",
            address = "Jaydev Ind. Area, opp. INNOVA CAST, Veraval, Shapar, Gujarat 360024",
            vendorProcesses = "Ruff Machining|25|NOS|CNC roughing\nFinish Machining|35|NOS|CNC finishing"
        ),
        "acct_vnd_4" to PartyRecord(
            partyType = "VENDOR",
            companyName = "SIDDHESHWAR TECHNOFORGE PVT. LTD.",
            contactPerson = "UTTAM BHAI",
            mobile = "8140038097",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024",
            address = "Survey No.120/1, Plot No.4, B/H. Ishwar Weighbridge, Padavala Veraval Road, Padvala, Tal. Kotdasangani, RAJKOT - 360 024",
            vendorProcesses = "Heat Treatment|35|KG|Normalizing & Solution Annealing"
        ),
        "acct_vnd_5" to PartyRecord(
            partyType = "VENDOR",
            companyName = "KRISHNA ENGINEERING",
            contactPerson = "BHARAT BHAI",
            mobile = "9925611107",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024",
            address = "SOPAN INDUSTRIES-4, VERAVAL PADAVALA ROAD, VERAVAL, RAJKOT-360024",
            vendorProcesses = "VMC Machining|45|NOS|Flange & bonnet drilling"
        ),
        "acct_vnd_6" to PartyRecord(
            partyType = "VENDOR",
            companyName = "AASHUTOSH ENGINEERING COMPANY",
            contactPerson = "KAUSHIK BHAI",
            mobile = "8000699317",
            currency = "INR",
            registrationType = "Registered",
            country = "India",
            state = "Gujarat",
            city = "Rajkot",
            pincode = "360024",
            address = "PLOT NO.-6, SURNO. 231, SHED NO-3, OPP. AVINASH STEEL, VERAVAL (SHAPAR) DIST. RAJKOT. (GUJARAT) - 360024",
            vendorProcesses = "Cutting|18|NOS|Band saw billet cutting"
        )
    )
}
