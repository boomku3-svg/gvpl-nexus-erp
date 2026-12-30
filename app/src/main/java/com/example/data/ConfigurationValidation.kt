package com.example.data

import kotlin.math.abs

data class CompanyInfoValidationResult(
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class ConfigMasterValidationResult(
    val normalized: ConfigMasterRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>,
    val defaultIdsToClear: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

/**
 * Shared validation, canonical normalization, duplicate protection,
 * circular Group detection, and single-default exclusivity planner
 * for GVPL Configuration & Plant Masters.
 */
object ConfigurationValidation {

    private val GSTIN_REGEX = Regex("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$")
    private val PAN_REGEX = Regex("^[A-Z]{5}[0-9]{4}[A-Z]$")
    private val IFSC_REGEX = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val PINCODE_REGEX = Regex("^[0-9]{4,10}$")

    fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0

    fun isValidGstin(value: String): Boolean = GSTIN_REGEX.matches(value.trim().uppercase())
    fun isValidPan(value: String): Boolean = PAN_REGEX.matches(value.trim().uppercase())
    fun isValidIfsc(value: String): Boolean = IFSC_REGEX.matches(value.trim().uppercase())
    fun isValidEmail(value: String): Boolean = EMAIL_REGEX.matches(value.trim())

    /**
     * Resolves legacy inverted HSN rows where numericA=CGST, numericB=SGST, numericC=IGST
     * into canonical (igst, cgst, sgst).
     */
    fun canonicalHsnRates(rec: ConfigMasterRecord): Triple<Double, Double, Double> {
        val isLegacyInverted = rec.numericC > rec.numericA &&
            abs((rec.numericA + rec.numericB) - rec.numericC) < 0.01
        return if (isLegacyInverted) {
            Triple(round2(rec.numericC), round2(rec.numericA), round2(rec.numericB))
        } else {
            Triple(round2(rec.numericA), round2(rec.numericB), round2(rec.numericC))
        }
    }

    /**
     * Canonical Transporter GSTIN / ID, reading legacy refCode when code is blank.
     */
    fun canonicalTransportId(rec: ConfigMasterRecord): String =
        rec.code.trim().ifBlank { rec.refCode.trim() }.uppercase()

    fun deterministicConfigDocId(masterType: String, code: String, name: String): String {
        val mt = masterType.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_")
        val key = code.trim().ifBlank { name.trim() }
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(48)
        return "cfg_${mt}_$key"
    }

    fun validateCompanyInfo(info: CompanyInfo): CompanyInfoValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val coName = info.companyName.trim()
        val contact = info.contactPerson.trim()
        val email = info.email.trim()
        val city = info.city.trim()
        val pincode = info.pincode.trim()
        val address = info.address.trim()
        val gstin = info.gstin.trim().uppercase()
        val pan = info.panNo.trim().uppercase()
        val ifsc = info.ifscCode.trim().uppercase()
        val deliveryPin = info.deliveryPincode.trim()

        if (coName.length < 2) errors += "Company Name must be at least 2 characters."
        if (contact.isBlank()) errors += "Company Contact Person is required."
        if (!isValidEmail(email)) errors += "Enter a valid Company Email address."
        if (city.isBlank()) errors += "Company City is required."
        if (!PINCODE_REGEX.matches(pincode)) errors += "Company Pincode must be 4–10 digits."
        if (address.length < 4) errors += "Company Address must be at least 4 characters."

        if (gstin.isNotBlank()) {
            if (!isValidGstin(gstin)) {
                errors += "Invalid Company GSTIN format (expected 15-character Indian GSTIN, e.g., 24AABCG1234F1Z5)."
            } else if (!GvplAccountCatalog.verifyGstinChecksum(gstin)) {
                warnings += "Company GSTIN check digit mismatch — please double-check the 15th character."
            }
        }
        if (pan.isNotBlank() && !isValidPan(pan)) {
            errors += "Invalid PAN format (expected 10 characters, e.g., AABCG1234F)."
        }
        if (gstin.length == 15 && isValidGstin(gstin) && pan.length == 10 && isValidPan(pan)) {
            val embeddedPan = gstin.substring(2, 12)
            if (embeddedPan != pan) {
                warnings += "Company PAN ($pan) differs from GSTIN-embedded PAN ($embeddedPan)."
            }
        }
        if (ifsc.isNotBlank() && !isValidIfsc(ifsc)) {
            errors += "Invalid IFSC format (expected 11 characters, e.g., HDFC0001234)."
        }
        if (deliveryPin.isNotBlank() && !PINCODE_REGEX.matches(deliveryPin)) {
            errors += "Delivery Pincode must be 4–10 digits."
        }

        // Soft warnings for optional fields
        if (info.phone.trim().isBlank()) warnings += "Company Phone is blank."
        if (gstin.isBlank()) warnings += "GSTIN is not filled (recommended for tax invoices)."
        if (pan.isBlank()) warnings += "PAN No. is not filled."
        if (info.bankName.trim().isBlank() || info.accountNo.trim().isBlank() || ifsc.isBlank()) {
            warnings += "Bank details are incomplete (shown on Sales Invoices & POs)."
        }
        if (info.deliveryAddress.trim().isBlank()) {
            warnings += "Delivery / Plant address is blank."
        }
        if (info.cinNo.trim().isBlank() && info.msmeRegNo.trim().isBlank() && info.udyamRegNo.trim().isBlank()) {
            warnings += "No CIN / Udyam / MSME registration entered."
        }

        return CompanyInfoValidationResult(errors, warnings)
    }

    /**
     * Checks if assigning [candidateParent] to group [groupName] creates a circular ancestry loop.
     */
    fun hasCircularGroupParent(
        groupId: String,
        groupName: String,
        candidateParent: String,
        allGroups: List<ConfigMasterRecord>
    ): Boolean {
        val start = candidateParent.trim().lowercase()
        val selfName = groupName.trim().lowercase()
        if (start.isBlank() || start == "primary (top level)") return false
        if (selfName.isNotBlank() && start == selfName) return true

        val byName = allGroups
            .filter { it.masterType == "GROUP" && it.id != groupId }
            .associateBy { it.name.trim().lowercase() }

        val visited = mutableSetOf<String>()
        var current: String? = start
        while (!current.isNullOrBlank()) {
            if (current == selfName) return true
            if (!visited.add(current)) return true
            val next = byName[current]?.parentGroup?.trim()?.lowercase()
            current = if (next.isNullOrBlank() || next == "primary (top level)") null else next
        }
        return false
    }

    fun validateAndNormalizeConfigMaster(
        raw: ConfigMasterRecord,
        existingMasters: List<ConfigMasterRecord>
    ): ConfigMasterValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val mt = raw.masterType.trim().uppercase()

        var code = raw.code.trim()
        var name = raw.name.trim()
        var category = raw.category.trim()
        var refCode = raw.refCode.trim()
        var details = raw.details.trim()
        var entryType = raw.entryType.trim()
        var calcType = raw.calcType.trim()
        var calcOn = raw.calcOn.trim()
        var amountEffect = raw.amountEffect.trim()
        var position = raw.position.trim()
        var ledgerName = raw.ledgerName.trim()
        var parentGroup = raw.parentGroup.trim()
        var nature = raw.nature.trim()
        var effectIn = raw.effectIn.trim()
        var numericA = raw.numericA
        var numericB = raw.numericB
        var numericC = raw.numericC
        var flagA = raw.flagA
        var flagB = raw.flagB
        var subtitle = raw.subtitle.trim()
        var symbol = raw.symbol.trim()
        val status = if (raw.status.equals("INACTIVE", ignoreCase = true)) "INACTIVE" else "ACTIVE"

        if (name.isBlank()) {
            errors += "Name / Title is required."
        }

        when (mt) {
            "TERMS" -> {
                if (category.isBlank()) category = GvplConfigCatalog.TERMS_TYPES.first()
                if (details.isBlank()) errors += "Terms conditions cannot be blank."
            }

            "TRANSPORT" -> {
                val tid = canonicalTransportId(raw)
                code = tid
                refCode = tid
                if (tid.isBlank()) {
                    warnings += "Transporter ID (GSTIN) is blank (required for E-Way Bills)."
                } else if (!isValidGstin(tid)) {
                    errors += "Invalid Transport ID / GSTIN format (expected 15-character GSTIN, e.g., 24AJUPC6391H2ZV)."
                }
                if (details.isBlank()) warnings += "Transporter address / route is blank."
            }

            "HSN" -> {
                code = code.ifBlank { name }.uppercase()
                if (code.isBlank()) errors += "HSN Code is required."
                if (!numericA.isFinite() || numericA < 0.0 || numericA > 100.0) {
                    errors += "IGST % must be between 0 and 100."
                } else {
                    val igst = round2(numericA)
                    val half = round2(igst / 2.0)
                    numericA = igst
                    numericB = half
                    numericC = half
                    refCode = "${formatRateClean(igst)}% GST"
                }
                if (category.isBlank()) category = "Products"
                if (details.isBlank()) warnings += "HSN description is blank."
            }

            "TAX" -> {
                if (entryType.isBlank()) entryType = category.ifBlank { "Purchase" }
                category = entryType
                if (calcType.isBlank()) calcType = subtitle.ifBlank { "Basic Amount" }
                subtitle = calcType
                if (ledgerName.isBlank()) ledgerName = refCode
                refCode = ledgerName
                if (ledgerName.isBlank()) errors += "Ledger Name is required for Tax Master."
                if (amountEffect.isBlank()) amountEffect = if (flagB) "Add" else "Deduct"
                flagB = amountEffect.equals("Add", ignoreCase = true)
                if (numericA < 0.0 || !numericA.isFinite()) errors += "Tax rate cannot be negative."
            }

            "TAX_CLASS" -> {
                code = code.uppercase()
                if (entryType.isBlank()) entryType = category.ifBlank { "Purchase" }
                category = entryType
                if (ledgerName.isBlank()) ledgerName = refCode
                refCode = ledgerName
                if (ledgerName.isBlank()) errors += "Ledger Name is required for Tax Class."
                if (raw.taxNames.isBlank()) warnings += "No taxes linked to this Tax Class."
            }

            "EXPENSE" -> {
                if (entryType.isBlank()) entryType = category.ifBlank { "Sales" }
                category = entryType
                if (calcType.isBlank()) calcType = subtitle.ifBlank { "Fixed" }
                subtitle = calcType
                if (calcOn.isBlank()) calcOn = "Basic Amount"
                if (position.isBlank()) position = "Before Tax"
                if (ledgerName.isBlank()) ledgerName = refCode
                refCode = ledgerName
                if (ledgerName.isBlank()) errors += "Ledger Name is required for Expense Master."
                if (amountEffect.isBlank()) amountEffect = if (flagB) "Add" else "Deduct"
                flagB = amountEffect.equals("Add", ignoreCase = true)
                if (numericA < 0.0 || !numericA.isFinite()) errors += "Sequence cannot be negative."
                if (!numericB.isFinite() || numericB < 0.0) {
                    errors += "Default amount/percentage cannot be negative."
                } else if (calcType.equals("Percentage", true) && numericB > 100.0) {
                    errors += "Default percentage must be between 0 and 100."
                }
            }

            "GROUP" -> {
                code = code.uppercase()
                if (parentGroup.equals("Primary (Top Level)", ignoreCase = true)) parentGroup = ""
                if (nature.isBlank()) nature = category.ifBlank { "Liabilities" }
                category = nature
                if (effectIn.isBlank()) effectIn = refCode.ifBlank { "Balance Sheet" }
                refCode = effectIn
                if (hasCircularGroupParent(raw.id, name, parentGroup, existingMasters)) {
                    errors += "Circular Parent Group detected: \"$name\" cannot be an ancestor of itself."
                }
            }

            "TEST_TYPE" -> {
                code = code.uppercase()
                if (
                    !numericA.isFinite() || numericA < 0.0 ||
                    !numericB.isFinite() || numericB < 0.0 ||
                    !numericC.isFinite() || numericC < 0.0
                ) {
                    errors += "Tonnage sampling quantities must be finite non-negative numbers."
                }
            }

            "CURRENCY" -> {
                code = code.uppercase()
                if (code.isBlank()) errors += "Currency Code is required (e.g., USD, EUR)."
                if (!numericA.isFinite() || numericA < 0.0) errors += "Exchange Rate (INR) cannot be negative."
                if (symbol.isBlank()) symbol = subtitle
                subtitle = symbol
            }
        }

        // Duplicate checks within same masterType
        val peers = existingMasters.filter { it.masterType.equals(mt, ignoreCase = true) && it.id != raw.id }
        if (code.isNotBlank() && mt !in setOf("TERMS")) {
            val dupCode = peers.firstOrNull {
                val peerCode = if (mt == "TRANSPORT") canonicalTransportId(it) else it.code.trim().uppercase()
                peerCode.isNotBlank() && peerCode == code.uppercase()
            }
            if (dupCode != null) {
                errors += "Duplicate code \"$code\" already exists in $mt (${dupCode.name})."
            }
        }
        if (name.isNotBlank()) {
            val dupName = peers.firstOrNull {
                if (mt == "TAX" || mt == "EXPENSE" || mt == "TAX_CLASS") {
                    it.name.trim().equals(name, ignoreCase = true) &&
                        it.entryType.ifBlank { it.category }.equals(entryType, ignoreCase = true)
                } else {
                    it.name.trim().equals(name, ignoreCase = true)
                }
            }
            if (dupName != null) {
                val scope = if (mt == "TAX" || mt == "EXPENSE" || mt == "TAX_CLASS") " ($entryType)" else ""
                errors += "Duplicate entry \"$name\"$scope already exists in $mt."
            }
        }

        // Single-default exclusivity: clear prior default(s) of same type
        val defaultIdsToClear = if (flagA) {
            when (mt) {
                "TERMS" -> peers.filter {
                    it.flagA && it.category.equals(category, ignoreCase = true)
                }.map { it.id }

                "TAX_CLASS" -> peers.filter {
                    it.flagA && it.entryType.ifBlank { it.category }.equals(entryType, ignoreCase = true)
                }.map { it.id }

                else -> emptyList()
            }
        } else {
            emptyList()
        }

        val normalized = raw.copy(
            masterType = mt,
            code = code,
            name = name,
            subtitle = subtitle,
            category = category,
            status = status,
            numericA = numericA,
            numericB = numericB,
            numericC = numericC,
            flagA = flagA,
            flagB = flagB,
            refCode = refCode,
            details = details,
            entryType = entryType,
            calcType = calcType,
            calcOn = calcOn,
            amountEffect = amountEffect,
            position = position,
            ledgerName = ledgerName,
            parentGroup = parentGroup,
            nature = nature,
            effectIn = effectIn,
            symbol = symbol
        )

        return ConfigMasterValidationResult(normalized, errors, warnings, defaultIdsToClear)
    }

    fun validateCurrencyBatch(updates: List<Triple<String, ConfigMasterRecord, Double>>): String? {
        for ((_, rec, rate) in updates) {
            if (!rate.isFinite() || rate < 0.0) {
                return "Invalid exchange rate for ${rec.code.ifBlank { rec.name }}: must be 0 or greater."
            }
        }
        return null
    }

    private fun formatRateClean(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString() else round2(v).toString()
}
