package com.example

import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.GvplUserCatalog
import com.example.data.UserValidation
import com.example.data.WorkspaceMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UserValidationTest {

    private fun emp(
        id: String = "emp_1",
        code: String = "EMP-001",
        phone: String = "9876543210",
        emergency: String = "9876543211",
        email: String = "ramesh@gvpl.in",
        joiningDate: String = "2024-02-29",
        category: String = "Office Staff",
        shift: String = "Day Shift",
        address: String = "Rajkot",
        linkedUid: String = "",
        role: String = "staff",
        active: Boolean = true,
        perms: Map<String, String> = emptyMap()
    ) = EmployeeRecord(
        id = id,
        empCode = code,
        name = "Ramesh Patel",
        category = category,
        department = "Production",
        designation = "Production Supervisor",
        shift = shift,
        phone = phone,
        emergencyContact = emergency,
        email = email,
        joiningDate = joiningDate,
        gender = "Male",
        address = address,
        active = active,
        linkedUid = linkedUid,
        role = role,
        permissions = perms
    )

    private fun mem(
        uid: String = "uid_1",
        email: String = "ramesh@gvpl.in",
        role: String = "staff",
        active: Boolean = true,
        perms: Map<String, String> = emptyMap()
    ) = WorkspaceMember(
        id = uid,
        uid = uid,
        displayName = "Ramesh Patel",
        email = email,
        empCode = "EMP-001",
        department = "Production",
        designation = "Production Supervisor",
        role = role,
        active = active,
        online = true,
        permissions = perms
    )

    @Test
    fun recognizesAllFourHrMasterTypes() {
        assertTrue(UserValidation.isHrMasterType("USER_CATEGORY"))
        assertTrue(UserValidation.isHrMasterType("department"))
        assertTrue(UserValidation.isHrMasterType("DESIGNATION"))
        assertTrue(UserValidation.isHrMasterType("shift"))
        assertFalse(UserValidation.isHrMasterType("HSN_MASTER"))
    }

    @Test
    fun validatesPhoneEmailAndLeapYearIsoDates() {
        assertTrue(UserValidation.isValidPhone("+91 98765-43210"))
        assertFalse(UserValidation.isValidPhone("12345"))
        assertFalse(UserValidation.isValidPhone("1234567890123456"))

        assertTrue(UserValidation.isValidEmail("qc@gevalves.in"))
        assertFalse(UserValidation.isValidEmail("bad-email@"))

        assertTrue(UserValidation.isValidIsoDate("2024-02-29"))
        assertFalse(UserValidation.isValidIsoDate("2023-02-29"))
        assertFalse(UserValidation.isValidIsoDate("2025-13-01"))
        assertFalse(UserValidation.isValidIsoDate("29-02-2024"))
    }

    @Test
    fun generatesSequentialCodesAcrossGaps() {
        assertEquals("EMP-001", UserValidation.nextEmpCode(emptyList()))
        assertEquals("EMP-006", UserValidation.nextEmpCode(listOf("EMP-001", "EMP-005", "EMP-003")))
        assertEquals("CAT-05", UserValidation.nextHrConfigCode("USER_CATEGORY", listOf("CAT-01", "CAT-04")))
        assertEquals("DEPT-03", UserValidation.nextHrConfigCode("DEPARTMENT", listOf("DEPT-02")))
        assertEquals("DES-18", UserValidation.nextHrConfigCode("DESIGNATION", listOf("DES-09", "DES-17")))
        assertEquals("SHIFT-01", UserValidation.nextHrConfigCode("SHIFT", emptyList()))
    }

    @Test
    fun deterministicHrIdsMatchPcCatalog() {
        assertEquals("usr_cat_office", UserValidation.deterministicHrDefaultId("USER_CATEGORY", "CAT-OFFICE"))
        assertEquals("usr_dept_adm", UserValidation.deterministicHrDefaultId("DEPARTMENT", "DEPT-ADM"))
        assertEquals("usr_des_1", UserValidation.deterministicHrDefaultId("DESIGNATION", "DES-01"))
        assertEquals("usr_des_17", UserValidation.deterministicHrDefaultId("DESIGNATION", "DES-17"))
        assertEquals("usr_shift_day", UserValidation.deterministicHrDefaultId("SHIFT", "SHIFT-DAY"))
    }

    @Test
    fun validatesShiftLunchWindowsAndOvernightShifts() {
        val day = UserValidation.validateShiftWindow("08:00", "20:00", "13:00", "14:00")
        assertTrue(day.isValid)
        assertEquals("12:00", day.metrics.shiftHourText)
        assertEquals("01:00", day.metrics.lunchTimeText)
        assertEquals("11:00", day.metrics.productionTimeText)

        val night = UserValidation.validateShiftWindow("20:00", "08:00", "01:00", "02:00")
        assertTrue(night.isValid)
        assertEquals("11:00", night.metrics.productionTimeText)

        val noLunch = UserValidation.validateShiftWindow("09:00", "17:00", "", "")
        assertTrue(noLunch.isValid)
        assertEquals(1, noLunch.softWarnings.size)

        val halfLunch = UserValidation.validateShiftWindow("09:00", "17:00", "13:00", "")
        assertFalse(halfLunch.isValid)

        val outside = UserValidation.validateShiftWindow("08:00", "16:00", "17:00", "18:00")
        assertFalse(outside.isValid)

        val tooLong = UserValidation.validateShiftWindow("08:00", "10:00", "08:00", "10:30")
        assertFalse(tooLong.isValid)
    }

    @Test
    fun validatesEmployeesForDuplicatesFormatsSelfEditAndWarnings() {
        val existing = listOf(emp(id = "emp_1", code = "EMP-001", phone = "9876543210", email = "ramesh@gvpl.in", linkedUid = "uid_1"))

        val selfEdit = UserValidation.validateAndNormalizeEmployee(
            emp(id = "emp_1", code = "emp-001", phone = "9876543210", email = "RAMESH@GVPL.IN", linkedUid = "uid_1"),
            existing,
            listOf(mem(uid = "uid_1", email = "ramesh@gvpl.in"))
        )
        assertTrue(selfEdit.isValid)
        assertEquals("EMP-001", selfEdit.normalized.empCode)
        assertEquals("ramesh@gvpl.in", selfEdit.normalized.email)

        val dup = UserValidation.validateAndNormalizeEmployee(
            emp(id = "", code = "EMP-001", phone = "+91 9876543210", email = "ramesh@gvpl.in", linkedUid = "uid_1"),
            existing
        )
        assertFalse(dup.isValid)
        assertTrue(dup.hardErrors.any { it.contains("Duplicate Emp. Code") })
        assertTrue(dup.hardErrors.any { it.contains("Duplicate Phone No.") })
        assertTrue(dup.hardErrors.any { it.contains("Duplicate Email ID") })
        assertTrue(dup.hardErrors.any { it.contains("already linked") })

        val bad = UserValidation.validateAndNormalizeEmployee(
            emp(
                id = "",
                code = "EMP-002",
                phone = "123",
                emergency = "999",
                email = "invalid",
                joiningDate = "2023-02-29",
                category = "",
                shift = "",
                address = ""
            ),
            existing
        )
        assertFalse(bad.isValid)
        assertTrue(bad.hardErrors.any { it.contains("Phone No. must contain") })
        assertTrue(bad.hardErrors.any { it.contains("Emergency Contact must contain") })
        assertTrue(bad.hardErrors.any { it.contains("Email ID format") })
        assertTrue(bad.hardErrors.any { it.contains("Joining Date") })
        assertTrue(bad.softWarnings.any { it.contains("Emp Category") })
        assertTrue(bad.softWarnings.any { it.contains("Shift is blank") })
    }

    @Test
    fun validatesHrConfigMastersAndCategoryOvertime() {
        val existing = listOf(
            ConfigMasterRecord(id = "s1", masterType = "SHIFT", code = "SHIFT-01", name = "Day Shift")
        )
        val dup = UserValidation.validateHrConfigMaster(
            ConfigMasterRecord(masterType = "SHIFT", code = "SHIFT-01", name = "day shift", entryType = "08:00", calcType = "20:00", calcOn = "13:00", amountEffect = "14:00"),
            existing
        )
        assertFalse(dup.isValid)
        assertTrue(dup.hardErrors.any { it.contains("Duplicate Shift") })
        assertTrue(dup.hardErrors.any { it.contains("Duplicate code") })

        val cat = UserValidation.validateHrConfigMaster(
            ConfigMasterRecord(masterType = "USER_CATEGORY", code = "CAT-01", name = "Worker", flagA = true),
            existing
        )
        assertTrue(cat.isValid)
        assertEquals("Overtime: Yes", cat.normalized.details)
    }

    @Test
    fun evaluatesSyncDriftCleanly() {
        val basePerms = mapOf("gen:quality:inward_qc" to "R", "_granular" to "1", "_mode" to "READ_ONLY")
        val e = emp(role = "staff", active = true, perms = basePerms)
        val m = mem(role = "staff", active = true, perms = basePerms)

        assertFalse(UserValidation.evaluateSyncDrift(e, null).hasDrift)
        assertFalse(UserValidation.evaluateSyncDrift(null, m).hasDrift)
        assertFalse(UserValidation.evaluateSyncDrift(e, m).hasDrift)

        val drifted = UserValidation.evaluateSyncDrift(
            e,
            mem(role = "qc", active = false, perms = mapOf("gen:quality:inward_qc" to "RWMD", "_granular" to "1", "_mode" to "CUSTOM"))
        )
        assertTrue(drifted.hasDrift)
        assertTrue(drifted.roleMismatch)
        assertTrue(drifted.activeMismatch)
        assertTrue(drifted.permsMismatch)
    }

    @Test
    fun permissionCatalogMatchesPcTotalsAndPresets() {
        assertEquals(77, GvplUserCatalog.TOTAL_GENERAL_PAGES)
        assertEquals(30, GvplUserCatalog.TOTAL_REPORT_PAGES)

        val quality = GvplUserCatalog.GENERAL_PERMISSION_MODULES.first { it.id == "quality" }
        assertTrue(quality.pages.any { it.key == "gen:quality:ibr" })
        assertTrue(GvplUserCatalog.REPORT_PERMISSION_MODULES.any { m -> m.id == "accounts" && m.reports.any { it.key == "rpt:accounts:gst_aging_register" } })
        assertTrue(GvplUserCatalog.REPORT_PERMISSION_MODULES.any { m -> m.id == "npd" && m.reports.any { it.key == "rpt:npd:feasibility_pipeline" } })
        assertTrue(GvplUserCatalog.REPORT_PERMISSION_MODULES.any { m -> m.id == "sales" && m.reports.any { it.key == "rpt:sales:dispatch_pod_register" } })

        val cleared = GvplUserCatalog.buildRolePreset("clear")
        assertEquals("NONE", cleared["_mode"])
        assertEquals("1", cleared["_granular"])
        assertEquals("NO ACCESS", GvplUserCatalog.effectiveAccessMode(cleared, "staff"))
        assertFalse(UserValidation.hasMeaningfulPermissions(cleared))

        val staff = GvplUserCatalog.buildRolePreset("staff")
        assertFalse(staff.containsKey("gen:npd:npd_enquiry"))
        assertFalse(staff.containsKey("gen:maintenance:machine_breakdown"))
        assertTrue(UserValidation.hasMeaningfulPermissions(staff))

        val qc = GvplUserCatalog.buildRolePreset("qc")
        assertEquals("RWMD", qc["gen:quality:ibr"])
        assertFalse(qc.containsKey("gen:npd:npd_enquiry"))

        val operator = GvplUserCatalog.buildRolePreset("operator")
        assertEquals("RW", operator["gen:production:production_log"])
        assertEquals("RW", operator["gen:maintenance:machine_breakdown"])
        assertFalse(operator.containsKey("gen:npd:npd_enquiry"))
    }

    @Test
    fun `collectionToModuleKey maps gate_and_audit_records to Store and tooling_assets to Production`() {
        assertEquals("Store", GvplUserCatalog.collectionToModuleKey("gate_and_audit_records"))
        assertEquals("Production", GvplUserCatalog.collectionToModuleKey("tooling_assets"))
    }
}

