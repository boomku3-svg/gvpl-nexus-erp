package com.example

import com.example.data.AuditLogRecord
import com.example.data.ConfigMasterRecord
import com.example.data.EmployeeRecord
import com.example.data.GvplUserCatalog
import com.example.data.MachineDowntimeRecord
import com.example.data.OperationsLogEngine
import com.example.data.PayrollRecord
import com.example.data.Phase4Engines
import com.example.data.ShiftAttendanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OperationsLogEngineTest {

    private fun makeShiftConfig(
        name: String = "General Shift",
        start: String = "08:00",
        end: String = "17:00",
        lunchStart: String = "13:00",
        lunchEnd: String = "13:45"
    ) = ConfigMasterRecord(
        id = "sh_1",
        masterType = "SHIFT",
        code = "SH-DAY",
        name = name,
        status = "ACTIVE",
        entryType = start,
        calcType = end,
        calcOn = lunchStart,
        amountEffect = lunchEnd,
        numericA = 540.0,
        numericB = 45.0,
        numericC = 495.0
    )

    private fun makeEmp(
        id: String = "emp_1",
        code: String = "GVPL-101",
        name: String = "Ramesh Patel",
        dept: String = "Machining",
        shift: String = "Day Shift",
        active: Boolean = true
    ) = EmployeeRecord(
        id = id,
        empCode = code,
        name = name,
        department = dept,
        shift = shift,
        active = active
    )

    private fun makeAtt(
        id: String = "att_1",
        date: String = "15-06-2026",
        code: String = "GVPL-101",
        name: String = "Ramesh Patel",
        shift: String = "Day Shift",
        checkIn: String = "08:00",
        checkOut: String = "17:00",
        ot: Double = 0.0,
        status: String = "PRESENT"
    ) = ShiftAttendanceRecord(
        id = id,
        attendanceDate = date,
        empCode = code,
        employeeName = name,
        department = "Machining",
        shift = shift,
        checkInTime = checkIn,
        checkOutTime = checkOut,
        overtimeHours = ot,
        status = status
    )

    @Test
    fun dateNormalizationAndRbacMapping() {
        assertEquals("2026-06-15", OperationsLogEngine.normalizeErpDateToIso("15-06-2026"))
        assertEquals("2026-06-15", OperationsLogEngine.normalizeErpDateToIso("15/06/2026"))
        assertEquals("2026-06-15", OperationsLogEngine.normalizeErpDateToIso("2026-06-15"))
        assertEquals("15-06-2026", OperationsLogEngine.normalizeErpDateToDmy("2026-06-15"))
        assertEquals("", OperationsLogEngine.normalizeErpDateToIso("31-02-2026"))
        assertEquals("Account Master", GvplUserCatalog.collectionToModuleKey("payroll_records"))
    }

    @Test
    fun shiftScheduleAndOvertimeMathHandleLunchAndOvernight() {
        val configs = listOf(makeShiftConfig())
        val sched = OperationsLogEngine.resolveShiftSchedule("General Shift", configs)
        assertEquals(540, sched.shiftMinutes)
        assertEquals(45, sched.lunchMinutes)
        assertEquals(495, sched.productionMinutes)

        val reg = OperationsLogEngine.computeAttendanceHours("08:00", "17:00", "General Shift", "PRESENT", configs)
        assertTrue(reg.valid)
        assertEquals(495, reg.workedMinutes)
        assertEquals(0.0, reg.suggestedOtHours, 0.001)

        val ot = OperationsLogEngine.computeAttendanceHours("08:00", "19:00", "General Shift", "OVERTIME", configs)
        assertTrue(ot.valid)
        assertEquals(2.0, ot.suggestedOtHours, 0.001)

        val night = OperationsLogEngine.computeAttendanceHours("20:00", "09:00", "Night Shift", "OVERTIME", emptyList())
        assertTrue(night.valid)
        assertEquals(1.0, night.suggestedOtHours, 0.001)

        val absent = OperationsLogEngine.computeAttendanceHours("08:00", "17:00", "General Shift", "ABSENT", configs)
        assertTrue(absent.valid)
        assertEquals(0.0, absent.workedHours, 0.001)
    }

    @Test
    fun validationPreventsDuplicatesAbsentOtAndExcessiveOt() {
        val existing = listOf(makeAtt(id = "att_1", date = "2026-06-15", code = "GVPL-101", shift = "Day Shift"))

        val dup = OperationsLogEngine.validateShiftAttendance(
            record = makeAtt(id = "", date = "15-06-2026", code = "GVPL-101", shift = "Day Shift"),
            existingRecords = existing
        )
        assertFalse(dup.valid)

        val selfEdit = OperationsLogEngine.validateShiftAttendance(
            record = makeAtt(id = "att_1", date = "15-06-2026", code = "GVPL-101", shift = "Day Shift", checkOut = "18:00", ot = 1.0, status = "OVERTIME"),
            existingRecords = existing,
            editingId = "att_1"
        )
        assertTrue(selfEdit.valid)

        val absentOt = OperationsLogEngine.validateShiftAttendance(
            record = makeAtt(id = "", date = "16-06-2026", code = "GVPL-102", name = "Suresh", checkIn = "", checkOut = "", ot = 2.0, status = "ABSENT"),
            existingRecords = existing
        )
        assertFalse(absentOt.valid)

        val overMax = OperationsLogEngine.validateShiftAttendance(
            record = makeAtt(id = "", date = "16-06-2026", code = "GVPL-102", name = "Suresh", ot = 18.0, status = "OVERTIME"),
            existingRecords = existing
        )
        assertFalse(overMax.valid)
    }

    @Test
    fun bulkRosterSkipsAlreadyLoggedAndFiltersDepartment() {
        val emps = listOf(
            makeEmp("e1", "GVPL-101", "Ramesh", "Machining"),
            makeEmp("e2", "GVPL-102", "Mahesh", "Machining"),
            makeEmp("e3", "GVPL-103", "Kiran", "Forging"),
            makeEmp("e4", "GVPL-104", "Old", "Machining", active = false)
        )
        val existing = listOf(makeAtt(date = "2026-06-15", code = "GVPL-101", name = "Ramesh", shift = "Day Shift"))
        val rows = OperationsLogEngine.buildBulkRosterRows("15-06-2026", "Day Shift", "Machining", emps, existing, emptyList())
        assertEquals(2, rows.size)
        val ramesh = rows.first { it.empCode == "GVPL-101" }
        val mahesh = rows.first { it.empCode == "GVPL-102" }
        assertTrue(ramesh.alreadyLogged)
        assertFalse(ramesh.selected)
        assertFalse(mahesh.alreadyLogged)
        assertTrue(mahesh.selected)
    }

    @Test
    fun filterBreakdownsAndPayrollBatchCrossFormatSync() {
        val mixed = listOf(
            MachineDowntimeRecord(id = "bd1", logNo = "BD/26-27/001", recordType = "BREAKDOWN", machineName = "CNC-01"),
            MachineDowntimeRecord(id = "pm1", logNo = "PM/26-27/001", recordType = "PM_PLAN", machineName = "CNC-01", activityName = "Oil")
        )
        val onlyBd = OperationsLogEngine.filterBreakdownsOnly(mixed)
        assertEquals(1, onlyBd.size)
        assertEquals("BD/26-27/001", onlyBd[0].logNo)

        val existingSlips = listOf(
            PayrollRecord(id = "p1", recordType = "PAYROLL_SLIP", docNo = "SAL/2026-06/002", monthKey = "2026-06")
        )
        assertEquals("SAL/2026-06/003", OperationsLogEngine.nextPayrollDocNo("SAL", "2026-06", existingSlips))

        val emps = listOf(makeEmp("e1", "GVPL-101", "Ramesh"))
        val att = listOf(
            makeAtt("a1", "01-06-2026", ot = 1.0),
            makeAtt("a2", "02/06/2026", ot = 2.0),
            makeAtt("a3", "2026-06-03", ot = 0.0)
        )
        val generated = Phase4Engines.calculateMonthlyPayrollBatch("2026-06", emps, att, existingSlips)
        assertEquals(1, generated.size)
        assertEquals("SAL/2026-06/003", generated[0].docNo)
        assertEquals(3.0, generated[0].presentDays, 0.001)
        assertEquals(3.0, generated[0].otHours, 0.001)
    }

    @Test
    fun auditSortingFilteringAndKpis() {
        val logs = listOf(
            AuditLogRecord(id = "z_old", logTime = "10-06-2026 09:00:00", actorName = "Ramesh", module = "Shift Attendance", action = "CREATE"),
            AuditLogRecord(id = "a_new", logTime = "15-06-2026 14:30:00", actorName = "Vikram", module = "Maintenance", action = "UPDATE", docRef = "BD/26-27/001"),
            AuditLogRecord(id = "m_mid", logTime = "12-06-2026 11:00:00", actorName = "Admin", module = "HR & Payroll", action = "DELETE", summary = "Removed slip")
        )
        val sorted = OperationsLogEngine.sortAuditLogsNewestFirst(logs)
        assertEquals(listOf("a_new", "m_mid", "z_old"), sorted.map { it.id })

        val byMod = OperationsLogEngine.filterAuditLogs(sorted, moduleFilter = "Maintenance")
        assertEquals(1, byMod.size)
        assertEquals("a_new", byMod[0].id)

        val byDate = OperationsLogEngine.filterAuditLogs(sorted, fromDate = "12-06-2026", toDate = "15-06-2026")
        assertEquals(listOf("a_new", "m_mid"), byDate.map { it.id })

        val kpis = OperationsLogEngine.computeAuditKpis(sorted)
        assertEquals(3, kpis.total)
        assertEquals(1, kpis.creates)
        assertEquals(1, kpis.updates)
        assertEquals(1, kpis.deletesAndApprovals)
    }
}
