package com.example.data

data class UserValidationResult(
    val normalized: EmployeeRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class HrConfigValidationResult(
    val normalized: ConfigMasterRecord,
    val hardErrors: List<String>,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardErrors.isEmpty()
}

data class PermissionDriftInfo(
    val hasDrift: Boolean,
    val roleMismatch: Boolean,
    val activeMismatch: Boolean,
    val permsMismatch: Boolean,
    val summary: String,
    val details: List<String>
)

data class ShiftWindowCheck(
    val metrics: ShiftMetrics,
    val hardError: String?,
    val softWarnings: List<String>
) {
    val isValid: Boolean get() = hardError == null && metrics.isValid
}

/**
 * Shared validation, sequential codes, deterministic HR default IDs,
 * 24-hour shift lunch-window checks, and Employee <-> Cloud Member drift evaluation.
 */
object UserValidation {

    val HR_MASTER_TYPES = setOf("USER_CATEGORY", "DEPARTMENT", "DESIGNATION", "SHIFT")

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$")
    private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    fun isHrMasterType(masterType: String): Boolean =
        masterType.trim().uppercase() in HR_MASTER_TYPES

    fun normalizePhoneDigits(raw: String): String =
        raw.filter { it.isDigit() }

    fun isValidPhone(raw: String): Boolean {
        val digits = normalizePhoneDigits(raw)
        return digits.length in 10..15
    }

    fun isValidEmail(raw: String): Boolean =
        EMAIL_REGEX.matches(raw.trim())

    fun isValidIsoDate(raw: String): Boolean {
        val s = raw.trim()
        if (!ISO_DATE_REGEX.matches(s)) return false
        val parts = s.split("-")
        val y = parts[0].toIntOrNull() ?: return false
        val m = parts[1].toIntOrNull() ?: return false
        val d = parts[2].toIntOrNull() ?: return false
        if (y !in 1950..2100 || m !in 1..12 || d !in 1..31) return false
        val maxDay = when (m) {
            2 -> if ((y % 4 == 0 && y % 100 != 0) || (y % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
        return d <= maxDay
    }

    fun nextEmpCode(existingCodes: Collection<String>, prefix: String = "EMP", startAt: Int = 1): String {
        val cleanPrefix = prefix.trim().uppercase()
        val pattern = Regex("^${Regex.escape(cleanPrefix)}-(\\d+)$", RegexOption.IGNORE_CASE)
        var maxNum = startAt - 1
        for (c in existingCodes) {
            val m = pattern.matchEntire(c.trim()) ?: continue
            val n = m.groupValues[1].toIntOrNull() ?: continue
            if (n > maxNum) maxNum = n
        }
        return "$cleanPrefix-${(maxNum + 1).toString().padStart(3, '0')}"
    }

    fun nextHrConfigCode(masterType: String, existingCodes: Collection<String>): String {
        val prefix = when (masterType.trim().uppercase()) {
            "USER_CATEGORY" -> "CAT"
            "DEPARTMENT" -> "DEPT"
            "DESIGNATION" -> "DES"
            "SHIFT" -> "SHIFT"
            else -> "HR"
        }
        val pattern = Regex("^${Regex.escape(prefix)}-(\\d+)$", RegexOption.IGNORE_CASE)
        var maxNum = 0
        for (c in existingCodes) {
            val m = pattern.matchEntire(c.trim()) ?: continue
            val n = m.groupValues[1].toIntOrNull() ?: continue
            if (n > maxNum) maxNum = n
        }
        return "$prefix-${(maxNum + 1).toString().padStart(2, '0')}"
    }

    fun deterministicHrDefaultId(masterType: String, code: String): String {
        val normType = masterType.trim().uppercase()
        val cleanCode = code.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return when (normType) {
            "USER_CATEGORY" -> "usr_cat_${cleanCode.removePrefix("cat_")}"
            "DEPARTMENT" -> "usr_dept_${cleanCode.removePrefix("dept_")}"
            "DESIGNATION" -> "usr_des_${cleanCode.removePrefix("des_").trimStart('0').ifBlank { "0" }}"
            "SHIFT" -> "usr_shift_${cleanCode.removePrefix("shift_")}"
            else -> "usr_cfg_$cleanCode"
        }
    }

    fun findLinkedMember(emp: EmployeeRecord, members: List<WorkspaceMember>): WorkspaceMember? {
        val uid = emp.linkedUid.trim()
        if (uid.isNotBlank()) {
            members.firstOrNull { it.uid == uid || it.id == uid }?.let { return it }
        }
        val email = emp.email.trim()
        if (email.isNotBlank()) {
            members.firstOrNull { it.email.trim().equals(email, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun findLinkedEmployee(member: WorkspaceMember, employees: List<EmployeeRecord>): EmployeeRecord? {
        val targetUid = member.uid.trim()
        val targetId = member.id.trim()
        employees.firstOrNull { e ->
            e.linkedUid.isNotBlank() &&
                ((targetUid.isNotBlank() && e.linkedUid == targetUid) ||
                    (targetId.isNotBlank() && e.linkedUid == targetId))
        }?.let { return it }
        val email = member.email.trim()
        if (email.isNotBlank()) {
            employees.firstOrNull { it.email.trim().equals(email, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun permissionFingerprint(perms: Map<String, String>?): String {
        if (perms.isNullOrEmpty()) return ""
        return perms.entries
            .filter { !it.key.startsWith("_") && it.value.isNotBlank() }
            .sortedBy { it.key }
            .joinToString("|") { (k, v) ->
                "$k=${GvplUserCatalog.serializePermFlags(GvplUserCatalog.parsePermFlags(v))}"
            }
    }

    fun hasMeaningfulPermissions(perms: Map<String, String>?): Boolean {
        if (perms.isNullOrEmpty()) return false
        return perms.entries.any { (k, v) ->
            !k.startsWith("_") && GvplUserCatalog.parsePermFlags(v).isNotEmpty()
        }
    }

    fun evaluateSyncDrift(
        emp: EmployeeRecord?,
        member: WorkspaceMember?,
        overrideEmpRole: String? = null,
        overrideEmpActive: Boolean? = null,
        overrideEmpPerms: Map<String, String>? = null
    ): PermissionDriftInfo {
        if (emp == null || member == null) {
            return PermissionDriftInfo(false, false, false, false, "", emptyList())
        }
        val empRole = (overrideEmpRole ?: emp.role).trim().lowercase().ifBlank { "staff" }
        val memRole = member.role.trim().lowercase().ifBlank { "pending" }
        val empActive = overrideEmpActive ?: emp.active
        val memActive = member.active
        val empPerms = overrideEmpPerms ?: emp.permissions
        val memPerms = member.permissions

        val roleMismatch = empRole != memRole
        val activeMismatch = empActive != memActive
        val empFp = permissionFingerprint(empPerms)
        val memFp = permissionFingerprint(memPerms)
        val permsMismatch = empFp != memFp && (empFp.isNotEmpty() || memFp.isNotEmpty() || empPerms["_mode"] != memPerms["_mode"])

        val details = mutableListOf<String>()
        if (roleMismatch) details += "Role differs: Employee=${empRole.uppercase()} vs Cloud=${memRole.uppercase()}"
        if (activeMismatch) details += "Status differs: Employee=${if (empActive) "ACTIVE" else "INACTIVE"} vs Cloud=${if (memActive) "ACTIVE" else "INACTIVE"}"
        if (permsMismatch) {
            val (eg, er) = GvplUserCatalog.countGranted(empPerms)
            val (mg, mr) = GvplUserCatalog.countGranted(memPerms)
            details += "Permissions differ: Employee (${eg}P/${er}R) vs Cloud (${mg}P/${mr}R)"
        }
        val hasDrift = details.isNotEmpty()
        val summary = if (hasDrift) details.joinToString(" • ") else ""
        return PermissionDriftInfo(hasDrift, roleMismatch, activeMismatch, permsMismatch, summary, details)
    }

    fun validateShiftWindow(
        startTime: String,
        endTime: String,
        lunchStart: String,
        lunchEnd: String
    ): ShiftWindowCheck {
        val warnings = mutableListOf<String>()
        val s = ShiftMath.parseTimeToMinutes(startTime)
        val e = ShiftMath.parseTimeToMinutes(endTime)
        val lsRaw = lunchStart.trim()
        val leRaw = lunchEnd.trim()
        val metrics = ShiftMath.compute(startTime, endTime, lsRaw, leRaw)

        if (s == null || e == null) {
            return ShiftWindowCheck(metrics, metrics.error ?: "Enter valid 24-hour Start and End times (HH:mm).", warnings)
        }
        if (lsRaw.isBlank() && leRaw.isBlank()) {
            warnings += "No lunch break configured (00:00)."
        } else if (lsRaw.isBlank() || leRaw.isBlank()) {
            return ShiftWindowCheck(
                metrics.copy(isValid = false),
                "Enter both Lunch Start and Lunch End times, or leave both blank.",
                warnings
            )
        } else {
            val ls = ShiftMath.parseTimeToMinutes(lsRaw)
            val le = ShiftMath.parseTimeToMinutes(leRaw)
            if (ls == null || le == null) {
                return ShiftWindowCheck(
                    metrics.copy(isValid = false),
                    "Enter valid 24-hour Lunch Start and End times (HH:mm).",
                    warnings
                )
            }
            if (ls == le) {
                warnings += "Lunch Start equals Lunch End (00:00 lunch duration)."
            } else {
                val offsetStart = (ls - s + 1440) % 1440
                val offsetEnd = (le - s + 1440) % 1440
                val lunchDur = (le - ls + 1440) % 1440
                if (lunchDur >= metrics.shiftMinutes) {
                    return ShiftWindowCheck(
                        metrics.copy(isValid = false),
                        "Lunch duration must be shorter than total shift duration.",
                        warnings
                    )
                }
                if (offsetStart >= metrics.shiftMinutes || offsetEnd > metrics.shiftMinutes || offsetEnd <= offsetStart) {
                    return ShiftWindowCheck(
                        metrics.copy(isValid = false),
                        "Lunch break ($lsRaw–$leRaw) must fall inside shift window ($startTime–$endTime).",
                        warnings
                    )
                }
            }
        }
        if (!metrics.isValid) {
            return ShiftWindowCheck(metrics, metrics.error ?: "Invalid shift configuration.", warnings)
        }
        return ShiftWindowCheck(metrics, null, warnings)
    }

    fun validateAndNormalizeEmployee(
        raw: EmployeeRecord,
        existingEmployees: List<EmployeeRecord>,
        members: List<WorkspaceMember> = emptyList()
    ): UserValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val selfId = raw.id.trim()
        val cleanCode = raw.empCode.trim().uppercase()
        val cleanName = raw.name.trim()
        val cleanCat = raw.category.trim()
        val cleanDept = raw.department.trim()
        val cleanDesig = raw.designation.trim()
        val cleanShift = raw.shift.trim()
        val cleanPhone = raw.phone.trim()
        val cleanEmergency = raw.emergencyContact.trim()
        val cleanEmail = raw.email.trim().lowercase()
        val cleanJoinDate = raw.joiningDate.trim()
        val cleanGender = raw.gender.trim().ifBlank { "Male" }
        val cleanAddress = raw.address.trim()
        val cleanRole = raw.role.trim().lowercase().ifBlank { "staff" }

        val validRoles = setOf("admin", "manager", "staff", "operator", "qc", "viewer", "pending")
        val normalizedRole = if (cleanRole in validRoles) cleanRole else "staff"

        if (cleanCode.isBlank()) errors += "Emp. Code is required."
        if (cleanName.length < 2) errors += "Employee Name is required (at least 2 characters)."
        if (cleanDept.isBlank()) errors += "Department is required."
        if (cleanDesig.isBlank()) errors += "Designation is required."
        if (cleanPhone.isBlank()) {
            errors += "Phone No. (Login ID) is required."
        } else if (!isValidPhone(cleanPhone)) {
            errors += "Phone No. must contain 10 to 15 digits."
        }
        if (cleanEmergency.isNotBlank() && !isValidPhone(cleanEmergency)) {
            errors += "Emergency Contact must contain 10 to 15 digits."
        }
        if (cleanEmail.isNotBlank() && !isValidEmail(cleanEmail)) {
            errors += "Email ID format is invalid."
        }
        if (cleanJoinDate.isNotBlank() && !isValidIsoDate(cleanJoinDate)) {
            errors += "Joining Date must be a valid YYYY-MM-DD date."
        }

        val others = existingEmployees.filter { it.id != selfId }
        if (cleanCode.isNotBlank()) {
            others.firstOrNull { it.empCode.trim().equals(cleanCode, ignoreCase = true) }?.let {
                errors += "Duplicate Emp. Code \"$cleanCode\" is already used by ${it.name}."
            }
        }
        if (cleanPhone.isNotBlank() && isValidPhone(cleanPhone)) {
            val digits = normalizePhoneDigits(cleanPhone)
            val canon = if (digits.length >= 10) digits.takeLast(10) else digits
            others.firstOrNull {
                val ed = normalizePhoneDigits(it.phone)
                (if (ed.length >= 10) ed.takeLast(10) else ed) == canon
            }?.let {
                errors += "Duplicate Phone No. is already used by ${it.name} (${it.empCode})."
            }
        }
        if (cleanEmail.isNotBlank() && isValidEmail(cleanEmail)) {
            others.firstOrNull { it.email.trim().equals(cleanEmail, ignoreCase = true) }?.let {
                errors += "Duplicate Email ID \"$cleanEmail\" is already assigned to ${it.name}."
            }
        }

        val resolvedLinkedUid = raw.linkedUid.trim().ifBlank {
            if (cleanEmail.isNotBlank()) {
                members.firstOrNull { it.email.trim().equals(cleanEmail, ignoreCase = true) }?.uid.orEmpty()
            } else ""
        }
        if (resolvedLinkedUid.isNotBlank()) {
            others.firstOrNull { it.linkedUid.trim() == resolvedLinkedUid }?.let {
                errors += "This Google Cloud account is already linked to ${it.name} (${it.empCode})."
            }
        }

        // Soft warnings for optional blanks
        if (cleanCat.isBlank()) warnings += "Emp Category is blank."
        if (cleanShift.isBlank()) warnings += "Shift is blank."
        if (cleanEmergency.isBlank()) warnings += "Emergency Contact is blank."
        if (cleanEmail.isBlank()) warnings += "Email ID is blank (cannot match Google Sign-In automatically)."
        if (cleanAddress.isBlank()) warnings += "Address is blank."
        if (cleanJoinDate.isBlank()) warnings += "Joining Date is blank."
        if (resolvedLinkedUid.isBlank()) warnings += "Not linked to a Google Sign-In account yet."

        val normalized = raw.copy(
            empCode = cleanCode,
            name = cleanName,
            category = cleanCat,
            department = cleanDept,
            designation = cleanDesig,
            shift = cleanShift,
            phone = cleanPhone,
            emergencyContact = cleanEmergency,
            email = cleanEmail,
            joiningDate = cleanJoinDate,
            gender = cleanGender,
            address = cleanAddress,
            linkedUid = resolvedLinkedUid,
            role = normalizedRole
        )
        return UserValidationResult(normalized, errors, warnings)
    }

    fun validateHrConfigMaster(
        raw: ConfigMasterRecord,
        existingConfigs: List<ConfigMasterRecord>,
        lunchStart: String = raw.calcOn,
        lunchEnd: String = raw.amountEffect
    ): HrConfigValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        val masterType = raw.masterType.trim().uppercase()
        val cleanName = raw.name.trim()
        val cleanCode = raw.code.trim().uppercase()
        val selfId = raw.id.trim()
        val label = when (masterType) {
            "USER_CATEGORY" -> "User Category"
            "DEPARTMENT" -> "Department"
            "DESIGNATION" -> "Designation"
            "SHIFT" -> "Shift"
            else -> "HR Master"
        }

        if (cleanName.length < 2) errors += "$label Name is required (at least 2 characters)."

        val sameType = existingConfigs.filter {
            it.id != selfId && it.masterType.trim().equals(masterType, ignoreCase = true)
        }
        if (cleanName.isNotBlank()) {
            sameType.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }?.let {
                errors += "Duplicate $label: \"${it.name}\" already exists."
            }
        }
        if (cleanCode.isNotBlank()) {
            sameType.firstOrNull { it.code.trim().equals(cleanCode, ignoreCase = true) }?.let {
                errors += "Duplicate code \"$cleanCode\" is already used by \"${it.name}\"."
            }
        }

        var normalized = raw.copy(
            masterType = masterType,
            name = cleanName,
            code = cleanCode,
            status = raw.status.ifBlank { "ACTIVE" }
        )

        if (masterType == "SHIFT") {
            val check = validateShiftWindow(raw.entryType, raw.calcType, lunchStart, lunchEnd)
            check.hardError?.let { errors += it }
            warnings += check.softWarnings
            if (check.isValid) {
                val ls = lunchStart.trim()
                val le = lunchEnd.trim()
                normalized = normalized.copy(
                    subtitle = check.metrics.shiftHourText,
                    refCode = check.metrics.productionTimeText,
                    ledgerName = check.metrics.lunchTimeText,
                    numericA = check.metrics.shiftMinutes.toDouble(),
                    numericB = check.metrics.lunchMinutes.toDouble(),
                    numericC = check.metrics.productionMinutes.toDouble(),
                    entryType = raw.entryType.trim(),
                    calcType = raw.calcType.trim(),
                    calcOn = ls,
                    amountEffect = le,
                    details = if (ls.isNotBlank() && le.isNotBlank()) {
                        "${raw.entryType.trim()} to ${raw.calcType.trim()} (Lunch $ls-$le)"
                    } else {
                        "${raw.entryType.trim()} to ${raw.calcType.trim()} (No lunch break)"
                    }
                )
            }
        } else if (masterType == "USER_CATEGORY") {
            normalized = normalized.copy(
                details = "Overtime: ${if (raw.flagA) "Yes" else "No"}"
            )
        } else {
            normalized = normalized.copy(details = raw.details.trim())
            if (raw.details.trim().isBlank()) warnings += "Remark / description is blank."
        }

        return HrConfigValidationResult(normalized, errors, warnings)
    }
}
