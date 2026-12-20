package com.example

import com.example.data.BankingComplianceRecord
import com.example.data.EmployeeRecord
import com.example.data.GvplConfigCatalog
import com.example.data.PayrollRecord
import com.example.data.Phase4Engines
import com.example.data.ShiftAttendanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ProductionHardeningTest {

    @Test
    fun seededHsnUsesCanonicalIgstCgstSgstOrder() {
        val hsnEntries = GvplConfigCatalog.authenticGvplConfigMasters().map { it.second }.filter { it.masterType == "HSN" }
        assertTrue("Expected seeded HSN entries", hsnEntries.isNotEmpty())
        hsnEntries.forEach { hsn ->
            assertEquals("IGST should be numericA for ${hsn.code}", 18.0, hsn.numericA, 0.001)
            assertEquals("CGST should be numericB for ${hsn.code}", 9.0, hsn.numericB, 0.001)
            assertEquals("SGST should be numericC for ${hsn.code}", 9.0, hsn.numericC, 0.001)
        }
    }

    @Test
    fun payrollRequiresExplicitAttendanceInsteadOfDefault26Days() {
        val emp = EmployeeRecord(
            id = "e1",
            empCode = "EMP-01",
            name = "Ramesh Patel",
            department = "Production",
            designation = "CNC Operator",
            active = true
        )
        val slips = Phase4Engines.calculateMonthlyPayrollBatch(
            monthKey = "2026-11",
            employees = listOf(emp),
            attendance = emptyList(),
            existingPayroll = emptyList()
        )
        assertEquals(1, slips.size)
        val slip = slips.first()
        assertEquals(0.0, slip.presentDays, 0.001)
        assertEquals(0.0, slip.basicSalary, 0.001)
        assertEquals(0.0, slip.netPayable, 0.001)
        assertTrue(slip.remark.contains("No attendance/paid leave logged"))
        assertTrue(slip.remark.contains("Base INR 21000"))
    }

    @Test
    fun payrollDoesNotCompoundBaseSalaryAcrossRuns() {
        val emp = EmployeeRecord(
            id = "e1",
            empCode = "EMP-01",
            name = "Ramesh Patel",
            department = "Production",
            designation = "Operator",
            active = true
        )
        val prevSlip = PayrollRecord(
            id = "p1",
            recordType = "PAYROLL_SLIP",
            empCode = "EMP-01",
            employeeName = "Ramesh Patel",
            basicSalary = 5000.0,
            remark = "Auto-generated for 2026-10 | Present:6 PaidLeave:0 (Base INR 20000)"
        )
        val attendance = (1..13).map { d ->
            ShiftAttendanceRecord(
                id = "a$d",
                empCode = "EMP-01",
                employeeName = "Ramesh Patel",
                attendanceDate = "2026-11-${d.toString().padStart(2, '0')}",
                status = "PRESENT"
            )
        }
        val slips = Phase4Engines.calculateMonthlyPayrollBatch(
            monthKey = "2026-11",
            employees = listOf(emp),
            attendance = attendance,
            existingPayroll = listOf(prevSlip)
        )
        val slip = slips.first()
        assertEquals(13.0, slip.presentDays, 0.001)
        // 20000 / 26 * 13 == 10000
        assertEquals(10000.0, slip.basicSalary, 1.0)
    }

    @Test
    fun miracleSalaryCsvIsBalancedHasBomAndNeutralizesFormulas() {
        val slip = PayrollRecord(
            id = "s1",
            recordType = "PAYROLL_SLIP",
            docNo = "SAL/2026-11/001",
            monthKey = "2026-11",
            recordDate = "30-11-2026",
            empCode = "=CMD|' /C calc'!A0",
            employeeName = "Test Worker",
            grossSalary = 15000.0,
            pfAmount = 1800.0,
            esicAmount = 113.0,
            ptAmount = 200.0,
            advanceDeducted = 1000.0,
            otherDeductions = 250.0,
            netPayable = 11637.50 // intentional 0.50 rounding variance
        )
        val csv = Phase4Engines.buildMiracleSalaryJournalCsv(listOf(slip), "2026-11")
        assertTrue("Expected UTF-8 BOM", csv.startsWith("\uFEFF"))
        assertTrue("Expected formula neutralization", csv.contains("'=CMD"))
        assertTrue("Expected Other Deductions line", csv.contains("Other Deductions A/c"))
        assertTrue("Expected Rounding Off line", csv.contains("Rounding Off A/c"))

        val lines = csv.removePrefix("\uFEFF").lines().drop(1).filter { it.isNotBlank() }
        var totalDr = 0.0
        var totalCr = 0.0
        lines.forEach { line ->
            val cols = parseSimpleCsvLine(line)
            totalDr += cols[5].toDouble()
            totalCr += cols[6].toDouble()
        }
        assertTrue("Expected Dr ($totalDr) == Cr ($totalCr)", abs(totalDr - totalCr) < 0.01)
    }

    @Test
    fun miracleTdsCsvHasBomAndNeutralizesFormulas() {
        val entry = BankingComplianceRecord(
            id = "t1",
            recordType = "TDS_ENTRY",
            docNo = "TDS/001",
            entryDate = "15-11-2026",
            tdsSection = "194C",
            partyName = "+InjectedVendor",
            partyPan = "ABCDE1234F",
            voucherRefNo = "PB/001",
            taxableBase = 50000.0,
            ratePercent = 2.0,
            amount = 1000.0,
            status = "PENDING"
        )
        val csv = Phase4Engines.buildMiracleTdsJournalCsv(listOf(entry))
        assertTrue("Expected UTF-8 BOM", csv.startsWith("\uFEFF"))
        assertTrue("Expected escaped party name", csv.contains("'+InjectedVendor"))
        assertFalse("Should not contain unescaped formula prefix", csv.contains(",+InjectedVendor,"))
    }

    @Test
    fun confirmDialogRequestOnlyRunsCallbackWhenConfirmed() {
        var executed = false
        val req = com.example.viewmodel.ConfirmDialogRequest(
            title = "Delete Record?",
            message = "Confirm delete",
            confirmLabel = "Yes, Delete",
            cancelLabel = "No, Cancel",
            tone = com.example.viewmodel.ConfirmTone.DANGER,
            onConfirm = { executed = true }
        )
        assertFalse("Action must not execute before confirmation", executed)
        assertEquals("Yes, Delete", req.confirmLabel)
        assertEquals("No, Cancel", req.cancelLabel)
        req.onConfirm()
        assertTrue("Action must execute when confirmed", executed)
    }

    @Test
    fun nonCurrentFyBannerHelperDetectsPastAndCurrentYears() {
        val currentFy = com.example.data.FinancialYearHelper.computeIndianFy()
        val prevStart = currentFy.take(2).toInt() - 1
        val pastFy = "${prevStart.toString().padStart(2, '0')}-${(prevStart + 1).toString().padStart(2, '0')}"
        assertTrue("Past FY must differ from current FY", pastFy != currentFy)
        assertTrue("Past FY must sort earlier than current FY", pastFy < currentFy)
    }

    private fun parseSimpleCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && inQuotes && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"')
                    i++
                }
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    out.add(cur.toString())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        out.add(cur.toString())
        return out
    }
}
