package com.example.data

import kotlin.math.roundToInt

data class AccountValidationResult(
    val normalized: PartyRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class SubModalValidationResult(
    val hardErrors: List<String>,
    val softWarnings: List<String> = emptyList()
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

/**
 * Unified Account Master validation, canonical normalization, duplicate protection,
 * Lead-to-Customer conversion validation, and sub-modal validation (Contacts,
 * GST Branches, Vendor Processes, Party Settings).
 */
object AccountValidation {

    private val PAN_REGEX = Regex("^[A-Z]{5}[0-9]{4}[A-Z]$")
    private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    private val PINCODE_REGEX = Regex("^[0-9]{4,10}$")

    fun normalizeRegistrationType(raw: String): String = when (raw.trim().lowercase()) {
        "registerd", "registered", "" -> "Registered"
        "un-registerd", "un-registered", "unregistered", "un registerd", "un registered" -> "Unregistered"
        "composition" -> "Composition"
        "sez" -> "SEZ"
        "export" -> "Export"
        "overseas" -> "Overseas"
        "uin holder", "uin" -> "UIN Holder"
        else -> raw.trim()
    }

    fun isGstinRequired(registrationType: String): Boolean {
        val norm = normalizeRegistrationType(registrationType)
        return norm != "Unregistered" && norm != "Export" && norm != "Overseas"
    }

    fun isValidMobileOrPhone(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return true
        val digits = trimmed.filter { it.isDigit() }
        return digits.length in 7..15
    }

    fun validateAndNormalizeParty(
        raw: PartyRecord,
        existingParties: List<PartyRecord>,
        creditDaysText: String? = null,
        distanceKmText: String? = null
    ): AccountValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val partyType = raw.partyType.trim().uppercase().ifBlank { "CUSTOMER" }
        val isCustomerOrLead = partyType == "CUSTOMER" || partyType == "LEAD"
        val companyName = raw.companyName.trim()
        val partyCode = raw.partyCode.trim().uppercase()
        val salesExecutive = raw.salesExecutive.trim().let { if (it.equals("None", true)) "" else it }
        val contactPerson = raw.contactPerson.trim()
        val designation = if (isCustomerOrLead) raw.designation.trim() else ""
        val mobile = raw.mobile.trim()
        val whatsapp = raw.whatsapp.trim()
        val email = raw.email.trim()
        val regType = normalizeRegistrationType(raw.registrationType)
        val gstin = raw.gstin.trim().uppercase().replace(" ", "")
        val pan = raw.pan.trim().uppercase().replace(" ", "")
        val currency = raw.currency.trim().uppercase().ifBlank { "INR" }
        val country = raw.country.trim().ifBlank { "India" }
        val state = raw.state.trim()
        val city = raw.city.trim()
        val pincode = raw.pincode.trim()
        val address = raw.address.trim()

        // Numeric parsing with strict NaN/negative protection
        val creditDays = if (creditDaysText != null) {
            val trimmed = creditDaysText.trim()
            if (trimmed.isEmpty()) {
                0
            } else {
                val parsed = trimmed.toDoubleOrNull()
                if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 3650.0) {
                    errors += "Credit Days must be a valid number between 0 and 3650."
                    0
                } else {
                    parsed.roundToInt()
                }
            }
        } else {
            if (raw.creditDays < 0 || raw.creditDays > 3650) {
                errors += "Credit Days must be between 0 and 3650."
                0
            } else {
                raw.creditDays
            }
        }

        val distanceKm = if (isCustomerOrLead) {
            if (distanceKmText != null) {
                val trimmed = distanceKmText.trim()
                if (trimmed.isEmpty()) {
                    0.0
                } else {
                    val parsed = trimmed.toDoubleOrNull()
                    if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 50000.0) {
                        errors += "Distance (Km) must be a valid non-negative number."
                        0.0
                    } else {
                        parsed
                    }
                }
            } else {
                if (!raw.distanceKm.isFinite() || raw.distanceKm < 0.0 || raw.distanceKm > 50000.0) {
                    errors += "Distance (Km) must be a valid non-negative number."
                    0.0
                } else {
                    raw.distanceKm
                }
            }
        } else {
            0.0
        }

        // Core required checks
        if (companyName.length < 2) {
            errors += "Company Name is required (at least 2 characters)."
        }

        // Format checks
        val gstRequired = isGstinRequired(regType)
        if (gstRequired && gstin.isBlank()) {
            errors += "GSTIN is required for $regType accounts (switch Registration Type to Unregistered/Export/Overseas if not applicable)."
        } else if (gstin.isNotBlank()) {
            val verify = GvplAccountCatalog.verifyIndianGstin(gstin)
            if (!verify.valid) {
                errors += verify.message
            } else if (!GvplAccountCatalog.verifyGstinChecksum(gstin)) {
                warnings += "GSTIN check digit mismatch — please double-check the 15th character of $gstin."
            }
            if (pan.isNotBlank() && verify.valid && verify.extractedPan.isNotBlank() && !pan.equals(verify.extractedPan, ignoreCase = true)) {
                warnings += "Party PAN ($pan) does not match the PAN embedded in GSTIN (${verify.extractedPan})."
            }
        }

        if (pan.isNotBlank() && !PAN_REGEX.matches(pan)) {
            errors += "Invalid PAN format (expected 10 characters, e.g., AAKCG2599R)."
        }
        if (email.isNotBlank() && !EMAIL_REGEX.matches(email)) {
            errors += "Enter a valid Party Email address."
        }
        if (mobile.isNotBlank() && !isValidMobileOrPhone(mobile)) {
            errors += "Mobile No. must contain 7 to 15 digits."
        }
        if (whatsapp.isNotBlank() && !isValidMobileOrPhone(whatsapp)) {
            errors += "WhatsApp No. must contain 7 to 15 digits."
        }
        if (pincode.isNotBlank() && !PINCODE_REGEX.matches(pincode)) {
            errors += "Pincode must be 4 to 10 digits."
        }

        // Duplicate checks (excluding self)
        val selfId = raw.id.trim()
        if (companyName.isNotBlank()) {
            val dupName = existingParties.firstOrNull {
                it.id != selfId &&
                    it.partyType.equals(partyType, ignoreCase = true) &&
                    it.companyName.trim().equals(companyName, ignoreCase = true)
            }
            if (dupName != null) {
                errors += "Duplicate $partyType account: \"$companyName\" already exists."
            }
        }
        if (partyCode.isNotBlank()) {
            val dupCode = existingParties.firstOrNull {
                it.id != selfId &&
                    it.partyCode.trim().equals(partyCode, ignoreCase = true)
            }
            if (dupCode != null) {
                errors += "Duplicate Party Code \"$partyCode\" is already used by ${dupCode.companyName}."
            }
        }

        // Soft warnings for recommended optional blanks
        if (contactPerson.isBlank()) warnings += "Contact Person is blank."
        if (mobile.isBlank() && whatsapp.isBlank()) warnings += "Mobile / WhatsApp number is blank."
        if (email.isBlank()) warnings += "Party Email is blank."
        if (gstRequired && pan.isBlank() && gstin.isBlank()) warnings += "PAN No. is blank."
        if (state.isBlank()) warnings += "State is not selected."
        if (city.isBlank()) warnings += "City is blank."
        if (pincode.isBlank()) warnings += "Pincode is blank."
        if (address.isBlank()) warnings += "Address is blank."
        if (isCustomerOrLead && salesExecutive.isBlank()) warnings += "No Sales Executive assigned."

        val ledgerGroup = raw.ledgerGroup.trim().ifBlank {
            ErpValidation.defaultLedgerGroupForPartyType(partyType)
        }
        val tdsPct = if (raw.tdsApplicable) (raw.tdsPercent.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 100.0) else 0.0
        val tcsPct = if (raw.tcsApplicable) (raw.tcsPercent.takeIf { it.isFinite() } ?: 0.0).coerceIn(0.0, 100.0) else 0.0

        val normalized = raw.copy(
            partyType = partyType,
            partyCode = partyCode,
            companyName = companyName,
            salesExecutive = salesExecutive,
            contactPerson = contactPerson,
            designation = designation,
            mobile = mobile,
            whatsapp = whatsapp,
            email = email,
            creditDays = creditDays,
            registrationType = regType,
            gstin = gstin,
            pan = pan,
            currency = currency,
            distanceKm = distanceKm,
            country = country,
            state = state,
            city = city,
            pincode = pincode,
            address = address,
            ledgerGroup = ledgerGroup,
            tdsPercent = tdsPct,
            tcsPercent = tcsPct
        )
        return AccountValidationResult(normalized, errors, warnings)
    }

    fun validateLeadConversion(
        lead: PartyRecord,
        existingParties: List<PartyRecord>
    ): AccountValidationResult {
        val dup = existingParties.firstOrNull {
            it.id != lead.id &&
                it.partyType.equals("CUSTOMER", ignoreCase = true) &&
                it.companyName.trim().equals(lead.companyName.trim(), ignoreCase = true)
        }
        val currentGroup = lead.ledgerGroup.trim()
        val updatedGroup = if (currentGroup.isBlank() || currentGroup.equals("Sundry Creditors", ignoreCase = true)) {
            "Sundry Debtors"
        } else {
            currentGroup
        }
        val converted = lead.copy(
            partyType = "CUSTOMER",
            ledgerGroup = updatedGroup,
            active = true
        )
        if (dup != null) {
            return AccountValidationResult(
                normalized = converted,
                hardErrors = listOf("Cannot convert: Customer \"${lead.companyName}\" already exists."),
                softWarnings = emptyList()
            )
        }
        return AccountValidationResult(converted, emptyList(), emptyList())
    }

    fun validateContactToAdd(
        candidate: PartyContactItem,
        existing: List<PartyContactItem>
    ): SubModalValidationResult {
        val errors = mutableListOf<String>()
        val name = candidate.name.trim()
        val mobile = candidate.mobile.trim()
        val email = candidate.email.trim()

        if (name.isBlank() && mobile.isBlank()) {
            errors += "Enter at least a Contact Name or Mobile No."
        }
        if (mobile.isNotBlank() && !isValidMobileOrPhone(mobile)) {
            errors += "Contact Mobile No. must contain 7 to 15 digits."
        }
        if (email.isNotBlank() && !EMAIL_REGEX.matches(email)) {
            errors += "Enter a valid Contact Email address."
        }
        val isDuplicate = existing.any {
            (name.isNotBlank() && it.name.trim().equals(name, ignoreCase = true) &&
                (mobile.isBlank() || it.mobile.trim() == mobile)) ||
                (name.isBlank() && mobile.isNotBlank() && it.mobile.trim() == mobile)
        }
        if (isDuplicate) {
            errors += "Contact \"${name.ifBlank { mobile }}\" is already added."
        }
        return SubModalValidationResult(errors)
    }

    fun validateGstBranchToAdd(
        candidate: PartyGstBranchItem,
        existing: List<PartyGstBranchItem>,
        primaryGstin: String = ""
    ): SubModalValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val gstin = candidate.gstin.trim().uppercase().replace(" ", "")
        val pincode = candidate.pincode.trim()
        val addr = candidate.deliveryAddress.trim()

        if (gstin.isBlank() && addr.isBlank()) {
            errors += "Enter a Branch GSTIN or Delivery Address."
        }
        if (gstin.isNotBlank()) {
            val verify = GvplAccountCatalog.verifyIndianGstin(gstin)
            if (!verify.valid) {
                errors += verify.message
            } else if (!GvplAccountCatalog.verifyGstinChecksum(gstin)) {
                warnings += "Branch GSTIN check digit mismatch — please double-check."
            }
            if (primaryGstin.isNotBlank() && primaryGstin.trim().equals(gstin, ignoreCase = true)) {
                errors += "Branch GSTIN matches the Primary GSTIN already saved on this account."
            }
            if (existing.any { it.gstin.trim().equals(gstin, ignoreCase = true) }) {
                errors += "Branch GSTIN $gstin is already listed."
            }
        }
        if (pincode.isNotBlank() && !PINCODE_REGEX.matches(pincode)) {
            errors += "Branch Pincode must be 4 to 10 digits."
        }
        return SubModalValidationResult(errors, warnings)
    }

    fun validateVendorProcessToAdd(
        candidate: VendorProcessRateItem,
        existing: List<VendorProcessRateItem>
    ): SubModalValidationResult {
        val errors = mutableListOf<String>()
        val stage = candidate.processName.trim()
        val rateText = candidate.ratePerUnit.trim()

        if (stage.isBlank()) {
            errors += "Select or enter a Process Stage name."
        } else if (existing.any { it.processName.trim().equals(stage, ignoreCase = true) }) {
            errors += "Process stage \"$stage\" is already assigned to this vendor."
        }
        if (rateText.isNotBlank()) {
            val parsed = rateText.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed < 0.0) {
                errors += "Jobwork rate must be a valid non-negative number."
            }
        }
        return SubModalValidationResult(errors)
    }

    fun validatePartySettings(
        ledgerGroup: String,
        tdsApplicable: Boolean,
        tdsPercentText: String,
        tcsApplicable: Boolean,
        tcsPercentText: String
    ): Triple<SubModalValidationResult, Double, Double> {
        val errors = mutableListOf<String>()
        if (ledgerGroup.trim().isBlank()) {
            errors += "Unit Ledger Group is required."
        }
        val tdsVal = if (tdsApplicable) {
            val parsed = tdsPercentText.trim().toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 100.0) {
                errors += "Enter a valid TDS % between 0 and 100."
                0.0
            } else parsed
        } else 0.0

        val tcsVal = if (tcsApplicable) {
            val parsed = tcsPercentText.trim().toDoubleOrNull()
            if (parsed == null || !parsed.isFinite() || parsed < 0.0 || parsed > 100.0) {
                errors += "Enter a valid TCS % between 0 and 100."
                0.0
            } else parsed
        } else 0.0

        return Triple(SubModalValidationResult(errors), tdsVal, tcsVal)
    }
}
