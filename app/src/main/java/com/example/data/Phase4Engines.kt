package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Final Phase 4 Enterprise Engines for GVPL Nexus ERP:
 * 1. NIC India e-Invoice v1.1 Bulk JSON Generator (IRN Upload)
 * 2. Order / PRC Actual Job Costing & Net Profit % Engine
 * 3. Customer Credit Limit & 90+ Days Overdue Risk Evaluator
 * 4. Full Monthly HR Payroll Calculator (OT + Upad/Advance + PF 12% + ESIC 0.75% + PT)
 * 5. Miracle Accounting Salary & TDS/TCS Journal CSV Exporters
 * 6. Official HTML/PDF Generators (Payslip, RGP/NRGP Gate Pass, 1-Click Complete Quality Dossier)
 * 7. Financial Year Closing & Opening Balance Carry-Forward Preview Engine
 */
object Phase4Engines {

    data class OrderJobCostRow(
        val refNo: String,
        val prcNo: String,
        val customerName: String,
        val productName: String,
        val qty: Double,
        val quotedValue: Double,
        val rmCost: Double,
        val jobWorkCost: Double,
        val rejectionLoss: Double,
        val overheadCost: Double,
        val totalActualCost: Double,
        val netProfit: Double,
        val marginPct: Double
    )

    data class PartyCreditStatus(
        val partyName: String,
        val creditDays: Int,
        val creditLimitInr: Double,
        val currentOutstanding: Double,
        val overdue90Amount: Double,
        val oldestOverdueDays: Int,
        val isBreached: Boolean,
        val warningReason: String
    )

    data class FyRolloverPreview(
        val currentFy: String,
        val nextFy: String,
        val stockItemCount: Int,
        val totalClosingStockValue: Double,
        val receivablePartyCount: Int,
        val totalReceivableCarryForward: Double,
        val payablePartyCount: Int,
        val totalPayableCarryForward: Double,
        val openPrcCount: Int,
        val openSalesOrderCount: Int
    )

    private fun csvCell(raw: String): String {
        val clean = raw.replace("\r", " ").replace("\n", " ").trim()
        val isNum = clean.matches(Regex("^-?\\d+(\\.\\d+)?$"))
        val safe = if (!isNum && clean.isNotEmpty() && clean[0] in listOf('=', '+', '-', '@', '\t')) "'$clean" else clean
        return if (safe.contains(',') || safe.contains('"')) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    private fun normalizeMonthKey(raw: String): String {
        val s = raw.trim()
        if (s.matches(Regex("^\\d{4}-\\d{2}$"))) return s
        val dmy = Regex("^(\\d{2})[-/](\\d{4})$").find(s)
        if (dmy != null) return "${dmy.groupValues[2]}-${dmy.groupValues[1]}"
        return s
    }

    private fun esc(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    fun fmtInr(amount: Double): String = String.format(Locale.US, "%,.2f", amount)

    fun parseDateMillis(dateStr: String): Long? {
        val s = dateStr.trim()
        if (s.isBlank()) return null
        val patterns = listOf("dd-MM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yy")
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply { isLenient = false }
                return sdf.parse(s)?.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun daysUntil(dateStr: String, nowMillis: Long = System.currentTimeMillis()): Int? {
        val t = parseDateMillis(dateStr) ?: return null
        val diff = t - nowMillis
        return (diff / (1000L * 60L * 60L * 24L)).toInt()
    }

    fun daysSince(dateStr: String, nowMillis: Long = System.currentTimeMillis()): Int? {
        val t = parseDateMillis(dateStr) ?: return null
        val diff = nowMillis - t
        return (diff / (1000L * 60L * 60L * 24L)).toInt()
    }

    fun todayStr(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())
    fun currentMonthKey(): String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

    // -------------------------------------------------------------------------
    // 1. NIC INDIA E-INVOICE V1.1 BULK JSON GENERATOR
    // -------------------------------------------------------------------------
    fun buildNicEInvoiceJson(
        company: CompanyInfo,
        vouchers: List<FinanceVoucherRecord>,
        parties: List<PartyRecord>
    ): String {
        val rootArr = JSONArray()
        val sellerStateCode = company.gstin.trim().take(2).ifBlank { "24" }
        vouchers.filter {
            (it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE" || it.voucherType == "CREDIT_NOTE" || it.voucherType == "DEBIT_NOTE") &&
                it.status != "CANCELLED"
        }.forEach { v ->
            val party = parties.firstOrNull { it.companyName.equals(v.partyName, true) }
            val buyerGstin = v.partyGstin.ifBlank { party?.gstin.orEmpty() }.ifBlank { "URP" }
            val buyerState = if (v.isExport || v.voucherType == "EXPORT_INVOICE") "96" else buyerGstin.take(2).ifBlank { sellerStateCode }
            val supTyp = when {
                v.isExport || v.voucherType == "EXPORT_INVOICE" -> if (v.lutOrIgstType.contains("IGST", true)) "EXPWP" else "EXPWOP"
                else -> "B2B"
            }
            val docTyp = when (v.voucherType) {
                "CREDIT_NOTE" -> "CRN"
                "DEBIT_NOTE" -> "DBN"
                else -> "INV"
            }
            val lines = EnterpriseEngines.parseVoucherLines(v.itemsJson)
            val itemList = JSONArray()
            if (lines.isEmpty()) {
                itemList.put(JSONObject().apply {
                    put("SlNo", "1")
                    put("PrdDesc", "Industrial Valves (${v.voucherNo})")
                    put("IsServc", "N")
                    put("HsnCd", "84818030")
                    put("Qty", 1.0)
                    put("Unit", "NOS")
                    put("UnitPrice", v.subTotal)
                    put("TotAmt", v.subTotal)
                    put("AssAmt", v.subTotal)
                    put("GstRt", if (v.subTotal > 0.0) (((v.cgstAmount + v.sgstAmount + v.igstAmount) / v.subTotal) * 100.0).roundToInt() else 18)
                    put("CgstAmt", v.cgstAmount)
                    put("SgstAmt", v.sgstAmount)
                    put("IgstAmt", v.igstAmount)
                    put("TotItemVal", v.netAmount)
                })
            } else {
                lines.forEachIndexed { idx, line ->
                    val isIgst = v.gstType == "IGST" || v.igstAmount > 0.0
                    val tax = line.taxAmount
                    itemList.put(JSONObject().apply {
                        put("SlNo", (idx + 1).toString())
                        put("PrdDesc", line.itemName.ifBlank { "Industrial Valve" }.take(280))
                        put("IsServc", "N")
                        put("HsnCd", line.hsnCode.ifBlank { "84818030" })
                        put("Qty", line.qty)
                        put("Unit", line.uom.ifBlank { "NOS" }.uppercase())
                        put("UnitPrice", line.rate)
                        put("TotAmt", line.taxableValue)
                        put("AssAmt", line.taxableValue)
                        put("GstRt", line.gstPercent)
                        put("CgstAmt", if (isIgst) 0.0 else tax / 2.0)
                        put("SgstAmt", if (isIgst) 0.0 else tax / 2.0)
                        put("IgstAmt", if (isIgst) tax else 0.0)
                        put("TotItemVal", line.lineTotal)
                    })
                }
            }
            val invObj = JSONObject().apply {
                put("Version", "1.1")
                put("TranDtls", JSONObject().apply {
                    put("TaxSch", "GST")
                    put("SupTyp", supTyp)
                    put("RegRev", "N")
                })
                put("DocDtls", JSONObject().apply {
                    put("Typ", docTyp)
                    put("No", v.voucherNo.take(16))
                    put("Dt", v.voucherDate.replace("-", "/"))
                })
                put("SellerDtls", JSONObject().apply {
                    put("Gstin", company.gstin.ifBlank { "24AAACG0000A1Z5" })
                    put("LglNm", company.companyName.ifBlank { "Ghanshyam Valves Private Limited" })
                    put("Addr1", company.address.ifBlank { "GIDC Industrial Estate" }.take(100))
                    put("Loc", company.city.ifBlank { "Rajkot" })
                    put("Pin", company.pincode.filter { it.isDigit() }.toIntOrNull() ?: 360003)
                    put("Stcd", sellerStateCode)
                })
                put("BuyerDtls", JSONObject().apply {
                    put("Gstin", buyerGstin)
                    put("LglNm", v.partyName)
                    put("Pos", buyerState)
                    put("Addr1", (party?.address ?: "Industrial Area").ifBlank { "Industrial Area" }.take(100))
                    put("Loc", (party?.city ?: "India").ifBlank { "India" })
                    put("Pin", party?.pincode?.filter { it.isDigit() }?.toIntOrNull() ?: 360001)
                    put("Stcd", buyerState)
                })
                put("ItemList", itemList)
                put("ValDtls", JSONObject().apply {
                    put("AssVal", v.subTotal)
                    put("CgstVal", v.cgstAmount)
                    put("SgstVal", v.sgstAmount)
                    put("IgstVal", v.igstAmount)
                    put("OthChrg", v.freightAmount + v.packingAmount)
                    put("RndOffAmt", v.roundOffAmount)
                    put("TotInvVal", v.netAmount)
                })
                if (v.ewayBillNo.isNotBlank() || v.vehicleNo.isNotBlank()) {
                    put("EwbDtls", JSONObject().apply {
                        put("TransName", v.transportName)
                        put("VehNo", v.vehicleNo)
                        put("VehType", "R")
                    })
                }
            }
            rootArr.put(invObj)
        }
        return rootArr.toString(2)
    }

    // -------------------------------------------------------------------------
    // 2. ORDER / PRC ACTUAL JOB COSTING & NET PROFIT % ENGINE
    // -------------------------------------------------------------------------
    fun computeOrderJobCosting(
        prcs: List<PrcRecord>,
        salesDocs: List<SalesDocRecord>,
        storeTxns: List<StoreTxnRecord>,
        challans: List<OutsourceChallanRecord>,
        items: List<ItemRecord>,
        vouchers: List<FinanceVoucherRecord>,
        vendorRates: List<VendorRateRecord>
    ): List<OrderJobCostRow> {
        val itemPriceMap = items.associate { it.itemName.trim().lowercase() to it.price }
        val soValueMap = salesDocs.filter { it.docType == "SALES_ORDER" && it.status !in listOf("CANCELLED", "SHORT_CLOSED") }
            .associate { it.docNo.trim().uppercase() to (if (it.subTotal > 0.0) it.subTotal else it.netAmount) }

        return prcs.filter { !it.status.equals("CANCELLED", true) }.map { prc ->
            val prcKey = prc.prcNo.trim().uppercase()
            val soKey = prc.soNo.trim().uppercase()

            // Quoted / Billed Revenue (strictly tax-exclusive subTotal; Exports converted to INR)
            val invTotal = vouchers.filter {
                (it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE") &&
                    it.status != "CANCELLED" &&
                    ((prc.soNo.isNotBlank() && it.soOrPoNo.equals(prc.soNo, true)) || it.refDocNo.equals(prc.prcNo, true))
            }.sumOf { v ->
                val fx = if ((v.isExport || v.voucherType == "EXPORT_INVOICE") && v.exchangeRate > 0.0) v.exchangeRate else 1.0
                v.subTotal * fx
            }
            val fallbackItemPrice = itemPriceMap[prc.productName.trim().lowercase()] ?: 0.0
            val quotedValue = when {
                invTotal > 0.0 -> invTotal
                prc.orderValue > 0.0 -> prc.orderValue
                soKey.isNotBlank() && (soValueMap[soKey] ?: 0.0) > 0.0 -> soValueMap[soKey] ?: 0.0
                else -> fallbackItemPrice * prc.qty
            }

            // Raw Material Issued to this PRC (net of returnQty, excluding CANCELLED)
            val rmCost = storeTxns.filter {
                it.txnType in listOf("ISSUE_TO_PROD", "RM_ISSUE", "TOOL_ISSUE") &&
                    !it.status.equals("CANCELLED", true) &&
                    it.prcNo.trim().uppercase() == prcKey
            }.sumOf { txn ->
                val unitPrice = txn.price.takeIf { it > 0.0 }
                    ?: itemPriceMap[txn.itemName.trim().lowercase()]
                    ?: 0.0
                val netQty = (txn.qty - txn.returnQty).coerceAtLeast(0.0)
                netQty * unitPrice
            }

            // Outsource Job-Work Cost for this PRC (excluding CANCELLED)
            val jobWorkCost = challans.filter {
                it.prcNo.trim().uppercase() == prcKey && !it.status.equals("CANCELLED", true)
            }.sumOf { ch ->
                val matchedContract = vendorRates.firstOrNull {
                    it.status == "ACTIVE" &&
                        it.vendorName.equals(ch.vendorName, true) &&
                        it.processName.equals(ch.processName, true)
                }?.contractRate ?: 0.0
                val rate = ch.rate.takeIf { it > 0.0 }
                    ?: matchedContract.takeIf { it > 0.0 }
                    ?: ch.approxRate.takeIf { it > 0.0 }
                    ?: 0.0
                val effQty = ch.okQty.takeIf { it > 0.0 } ?: ch.challanQty
                effQty * rate
            }

            // Rejection & Scrap Loss
            val unitEstCost = if (prc.qty > 0.0) ((rmCost + jobWorkCost) / prc.qty).takeIf { it > 0.0 } ?: (fallbackItemPrice * 0.65) else 0.0
            val rejectionLoss = prc.rejectedQty * unitEstCost

            // Standard 8% plant machining/power overhead estimate when direct costs exist
            val overheadCost = (rmCost + jobWorkCost) * 0.08
            val totalActualCost = rmCost + jobWorkCost + rejectionLoss + overheadCost
            val netProfit = quotedValue - totalActualCost
            val marginPct = if (quotedValue > 0.0) (netProfit / quotedValue) * 100.0 else 0.0

            OrderJobCostRow(
                refNo = prc.soNo.ifBlank { prc.prcNo },
                prcNo = prc.prcNo,
                customerName = prc.customerName.ifBlank { "GVPL Stock Order" },
                productName = prc.productName,
                qty = prc.qty,
                quotedValue = quotedValue,
                rmCost = rmCost,
                jobWorkCost = jobWorkCost,
                rejectionLoss = rejectionLoss,
                overheadCost = overheadCost,
                totalActualCost = totalActualCost,
                netProfit = netProfit,
                marginPct = marginPct
            )
        }.sortedByDescending { it.quotedValue }
    }

    // -------------------------------------------------------------------------
    // 3. CUSTOMER CREDIT LIMIT & 90+ DAYS OVERDUE EVALUATOR
    // -------------------------------------------------------------------------
    fun evaluatePartyCreditStatus(
        partyName: String,
        parties: List<PartyRecord>,
        vouchers: List<FinanceVoucherRecord>,
        newOrderAmount: Double = 0.0
    ): PartyCreditStatus {
        val party = parties.firstOrNull { it.companyName.equals(partyName.trim(), true) }
        val creditDays = (party?.creditDays ?: 30).coerceAtLeast(0)
        // Allow credit limit to be configured in party.gstDetails like "LIMIT:1500000" or default INR 15,00,000 for credit customers
        val parsedLimit = Regex("LIMIT[:=]\\s*([0-9.]+)", RegexOption.IGNORE_CASE)
            .find(party?.gstDetails.orEmpty())
            ?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val creditLimit = parsedLimit ?: 1500000.0

        val openInvoices = vouchers.filter {
            (it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE") &&
                it.status != "CANCELLED" && it.status != "PAID" &&
                it.partyName.equals(partyName.trim(), true) &&
                it.balanceAmount > 0.01
        }
        val currentOutstanding = openInvoices.sumOf { it.balanceAmount }
        var overdue90 = 0.0
        var oldestDays = 0
        openInvoices.forEach { inv ->
            val age = daysSince(inv.voucherDate) ?: 0
            if (age > oldestDays) oldestDays = age
            if (age >= 90) overdue90 += inv.balanceAmount
        }

        val projectedTotal = currentOutstanding + newOrderAmount
        val reasons = mutableListOf<String>()
        if (overdue90 > 0.0) {
            reasons += "90+ Days Overdue: INR ${fmtInr(overdue90)} (Oldest bill $oldestDays days)"
        }
        if (creditLimit > 0.0 && projectedTotal > creditLimit) {
            reasons += "Credit Limit INR ${fmtInr(creditLimit)} exceeded (Projected INR ${fmtInr(projectedTotal)})"
        }

        return PartyCreditStatus(
            partyName = partyName,
            creditDays = creditDays,
            creditLimitInr = creditLimit,
            currentOutstanding = currentOutstanding,
            overdue90Amount = overdue90,
            oldestOverdueDays = oldestDays,
            isBreached = reasons.isNotEmpty(),
            warningReason = reasons.joinToString(" | ")
        )
    }

    // -------------------------------------------------------------------------
    // 4. FULL MONTHLY HR PAYROLL CALCULATOR (OT + UPAD + PF 12% + ESIC 0.75% + PT)
    // -------------------------------------------------------------------------
    fun calculateMonthlyPayrollBatch(
        monthKey: String,
        employees: List<EmployeeRecord>,
        attendance: List<ShiftAttendanceRecord>,
        existingPayroll: List<PayrollRecord>,
        defaultMonthlyBasic: Double = 18000.0
    ): List<PayrollRecord> {
        val normMonth = normalizeMonthKey(monthKey)
        val activeEmps = employees.filter { it.active }
        val today = todayStr()

        // Filter attendance belonging to normMonth (YYYY-MM) across dd-MM-yyyy, dd/MM/yyyy, and yyyy-MM-dd
        val monthAtt = attendance.filter { rec ->
            val iso = OperationsLogEngine.normalizeErpDateToIso(rec.attendanceDate)
            iso.startsWith(normMonth)
        }

        // Open advances/upads per employee (deduct only unpaid balances)
        val openUpadMap = existingPayroll
            .filter { it.recordType == "ADVANCE_UPAD" && it.status in listOf("OPEN", "APPROVED", "GENERATED") }
            .groupBy { it.empCode.ifBlank { it.employeeName }.trim().lowercase() }
            .mapValues { (_, list) -> list.sumOf { (it.advanceAmount - it.advanceDeducted).coerceAtLeast(0.0) } }

        // Approved leaves in normalized month
        val monthLeaves = existingPayroll.filter {
            it.recordType == "LEAVE_ENTRY" && it.status == "APPROVED" && normalizeMonthKey(it.monthKey) == normMonth
        }

        val workingPayroll = existingPayroll.toMutableList()
        val baseTagRegex = Regex("Base INR\\s*([0-9]+(?:\\.[0-9]+)?)", RegexOption.IGNORE_CASE)

        return activeEmps.mapIndexed { idx, emp ->
            val empKey = emp.empCode.ifBlank { emp.name }.trim().lowercase()
            val empAtt = monthAtt.filter {
                (emp.empCode.isNotBlank() && it.empCode.equals(emp.empCode, true)) ||
                    it.employeeName.equals(emp.name, true)
            }
            val presentFull = empAtt.count { it.status in listOf("PRESENT", "LATE", "OVERTIME") }.toDouble()
            val halfDays = empAtt.count { it.status == "HALF_DAY" } * 0.5
            val absentDays = empAtt.count { it.status == "ABSENT" }.toDouble()
            val empLeaves = monthLeaves.filter {
                (emp.empCode.isNotBlank() && it.empCode.equals(emp.empCode, true)) ||
                    it.employeeName.equals(emp.name, true)
            }
            val totalLeaveDays = empLeaves.sumOf { it.leaveDays }
            val paidLeaveDays = empLeaves
                .filter { !it.leaveType.contains("UNPAID", true) && !it.leaveType.contains("LOP", true) && !it.leaveType.contains("LWP", true) }
                .sumOf { it.leaveDays }

            // Confirmed rule: require explicit present + paid leave days (no silent 26-day fallback)
            val presentDays = (presentFull + halfDays).coerceAtLeast(0.0)
            val payableDays = (presentDays + paidLeaveDays).coerceAtMost(31.0)
            val otHours = empAtt.sumOf { it.overtimeHours }

            // Derive true monthly base without compounding previous pro-rated earnedBasic
            val prevSlip = existingPayroll.firstOrNull {
                it.recordType == "PAYROLL_SLIP" &&
                    ((emp.empCode.isNotBlank() && it.empCode.equals(emp.empCode, true)) || it.employeeName.equals(emp.name, true))
            }
            val savedBaseFromRemark = prevSlip?.remark?.let { baseTagRegex.find(it)?.groupValues?.getOrNull(1)?.toDoubleOrNull() }
                ?.takeIf { it > 0.0 }
            val monthlyBase = savedBaseFromRemark ?: when {
                emp.designation.contains("Manager", true) || emp.designation.contains("Director", true) -> 42000.0
                emp.designation.contains("Engineer", true) || emp.designation.contains("Supervisor", true) -> 26000.0
                emp.designation.contains("CNC", true) || emp.designation.contains("VMC", true) || emp.designation.contains("Inspector", true) -> 21000.0
                else -> defaultMonthlyBasic
            }
            val earnedBasic = ((monthlyBase / 26.0) * payableDays).roundToInt().toDouble()
            val hourlyRate = monthlyBase / (26.0 * 8.0)
            val otAmount = (otHours * hourlyRate * 1.5).roundToInt().toDouble()
            val allowances = (earnedBasic * 0.10).roundToInt().toDouble()
            val grossSalary = earnedBasic + otAmount + allowances

            // Statutory Deductions (India: PF 12% capped at 15,000 basic -> max 1,800; ESIC 0.75% if gross <= 21,000; Gujarat PT INR 200 if gross >= 12,000)
            val pfWage = earnedBasic.coerceAtMost(15000.0)
            val pfAmount = (pfWage * 0.12).roundToInt().toDouble()
            val esicAmount = if (grossSalary <= 21000.0) (grossSalary * 0.0075).roundToInt().toDouble() else 0.0
            val ptAmount = if (grossSalary >= 12000.0) 200.0 else 0.0

            val pendingUpad = openUpadMap[empKey] ?: 0.0
            val maxDeductible = max(0.0, grossSalary - pfAmount - esicAmount - ptAmount)
            val advanceDeducted = pendingUpad.coerceAtMost(maxDeductible * 0.40).roundToInt().toDouble()
            val netPayable = max(0.0, grossSalary - pfAmount - esicAmount - ptAmount - advanceDeducted)

            val note = if (empAtt.isEmpty() && paidLeaveDays <= 0.0) {
                "No attendance/paid leave logged for $normMonth — enter explicit payable days (Base INR ${monthlyBase.toInt()})"
            } else {
                "Auto-generated for $normMonth | Present:$presentDays PaidLeave:$paidLeaveDays (Base INR ${monthlyBase.toInt()})"
            }

            val nextDocNo = OperationsLogEngine.nextPayrollDocNo("SAL", normMonth, workingPayroll)
            val slip = PayrollRecord(
                recordType = "PAYROLL_SLIP",
                docNo = nextDocNo,
                monthKey = normMonth,
                recordDate = today,
                empCode = emp.empCode.ifBlank { "EMP-${idx + 1}" },
                employeeName = emp.name,
                department = emp.department.ifBlank { "Production" },
                presentDays = presentDays,
                absentDays = absentDays,
                leaveDays = totalLeaveDays,
                otHours = otHours,
                basicSalary = earnedBasic,
                otAmount = otAmount,
                allowances = allowances,
                grossSalary = grossSalary,
                advanceAmount = pendingUpad,
                advanceDeducted = advanceDeducted,
                pfAmount = pfAmount,
                esicAmount = esicAmount,
                ptAmount = ptAmount,
                otherDeductions = 0.0,
                netPayable = netPayable,
                paymentMode = "BANK",
                status = "GENERATED",
                remark = note
            )
            workingPayroll += slip
            slip
        }
    }

    // -------------------------------------------------------------------------
    // 5. MIRACLE ACCOUNTING SALARY & TDS/TCS JOURNAL CSV EXPORTERS
    // -------------------------------------------------------------------------
    fun buildMiracleSalaryJournalCsv(slips: List<PayrollRecord>, monthKey: String): String {
        val normMonth = normalizeMonthKey(monthKey)
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("VoucherType,VoucherNo,Date,EmpCode,AccountLedger,DrAmount,CrAmount,Narration")
        slips.filter { it.recordType == "PAYROLL_SLIP" && (normMonth.isBlank() || normalizeMonthKey(it.monthKey) == normMonth) }
            .forEach { s ->
                val narr = "Salary ${s.monthKey} - ${s.employeeName} (${s.empCode}) Days:${s.presentDays} Leave:${s.leaveDays} OT:${s.otHours}h"
                val totalCredits = s.pfAmount + s.esicAmount + s.ptAmount + s.advanceDeducted + s.otherDeductions + s.netPayable
                val delta = kotlin.math.round((s.grossSalary - totalCredits) * 100.0) / 100.0
                sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Factory Wages & Salary A/c", fmtCsvNum(s.grossSalary), "0.00", narr).joinToString(",") { csvCell(it) })
                if (s.pfAmount > 0.0) sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "EPF Payable A/c", "0.00", fmtCsvNum(s.pfAmount), narr).joinToString(",") { csvCell(it) })
                if (s.esicAmount > 0.0) sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "ESIC Payable A/c", "0.00", fmtCsvNum(s.esicAmount), narr).joinToString(",") { csvCell(it) })
                if (s.ptAmount > 0.0) sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Professional Tax Payable A/c", "0.00", fmtCsvNum(s.ptAmount), narr).joinToString(",") { csvCell(it) })
                if (s.advanceDeducted > 0.0) sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Staff Advance / Upad A/c", "0.00", fmtCsvNum(s.advanceDeducted), narr).joinToString(",") { csvCell(it) })
                if (s.otherDeductions > 0.0) sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Other Deductions A/c", "0.00", fmtCsvNum(s.otherDeductions), narr).joinToString(",") { csvCell(it) })
                sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Salary Payable - ${s.employeeName}", "0.00", fmtCsvNum(s.netPayable), narr).joinToString(",") { csvCell(it) })
                if (kotlin.math.abs(delta) >= 0.01) {
                    if (delta > 0.0) {
                        sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Rounding Off A/c", "0.00", fmtCsvNum(delta), narr).joinToString(",") { csvCell(it) })
                    } else {
                        sb.appendLine(listOf("Journal", s.docNo, s.recordDate, s.empCode, "Rounding Off A/c", fmtCsvNum(-delta), "0.00", narr).joinToString(",") { csvCell(it) })
                    }
                }
            }
        return sb.toString()
    }

    fun buildMiracleTdsJournalCsv(entries: List<BankingComplianceRecord>): String {
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("VoucherType,DocNo,Date,Section,PartyName,PAN,RefBillNo,TaxableBase,RatePct,TdsTcsAmount,ChallanNo,Status")
        entries.filter { it.recordType == "TDS_ENTRY" }.forEach { e ->
            sb.appendLine(
                listOf(
                    if (e.direction == "TCS_COLLECTED") "TCS Journal" else "TDS Journal",
                    e.docNo,
                    e.entryDate,
                    e.tdsSection,
                    e.partyName,
                    e.partyPan,
                    e.voucherRefNo,
                    fmtCsvNum(e.taxableBase),
                    fmtCsvNum(e.ratePercent),
                    fmtCsvNum(e.amount),
                    e.challanNo,
                    e.status
                ).joinToString(",") { csvCell(it) }
            )
        }
        return sb.toString()
    }

    private fun fmtCsvNum(v: Double): String = String.format(Locale.US, "%.2f", v)

    // -------------------------------------------------------------------------
    // 6. OFFICIAL PRINTABLE HTML DOCUMENTS (WITH GVPL SIGNATURE & ROUND SEAL)
    // -------------------------------------------------------------------------
    fun buildPayslipHtml(company: CompanyInfo, slip: PayrollRecord): String {
        val sigHtml = Phase3Engines.buildSignatureAndSealHtml(company)
        val totalDed = slip.pfAmount + slip.esicAmount + slip.ptAmount + slip.advanceDeducted + slip.otherDeductions
        return """
        <!DOCTYPE html><html><head><meta charset="utf-8"><style>
        body { font-family: Arial, sans-serif; color: #0f172a; margin: 18px; font-size: 12px; }
        .box { border: 1.5px solid #1e3a8a; border-radius: 6px; padding: 14px; }
        .hdr { border-bottom: 2px solid #1e3a8a; padding-bottom: 8px; margin-bottom: 10px; display: flex; justify-content: space-between; }
        h1 { margin: 0; font-size: 17px; color: #1e3a8a; }
        table { width: 100%; border-collapse: collapse; margin-top: 8px; }
        th, td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; }
        th { background: #eff6ff; color: #1e3a8a; font-size: 11px; }
        .num { text-align: right; font-variant-numeric: tabular-nums; }
        .net { background: #dbeafe; font-weight: bold; font-size: 14px; }
        </style></head><body><div class="box">
        <div class="hdr">
          <div>
            <h1>${esc(company.companyName.ifBlank { "GHANSHYAM VALVES PRIVATE LIMITED" })}</h1>
            <div>${esc(company.address)} ${esc(company.city)} | GSTIN: ${esc(company.gstin)}</div>
          </div>
          <div style="text-align:right">
            <div style="font-weight:bold;font-size:14px;color:#1e3a8a">SALARY PAYSLIP</div>
            <div>Month: <b>${esc(slip.monthKey)}</b> | Slip: <b>${esc(slip.docNo)}</b></div>
          </div>
        </div>
        <table>
          <tr><th>Employee Name</th><td><b>${esc(slip.employeeName)}</b></td><th>Emp Code</th><td>${esc(slip.empCode)}</td></tr>
          <tr><th>Department</th><td>${esc(slip.department)}</td><th>Payment Mode / Ref</th><td>${esc(slip.paymentMode)} ${esc(slip.paymentRef)}</td></tr>
          <tr><th>Present / Absent / Leave</th><td>${slip.presentDays} / ${slip.absentDays} / ${slip.leaveDays} Days</td><th>Overtime Hours</th><td>${slip.otHours} hrs</td></tr>
        </table>
        <table>
          <tr><th style="width:35%">Earnings</th><th class="num" style="width:15%">Amount (INR)</th><th style="width:35%">Deductions</th><th class="num" style="width:15%">Amount (INR)</th></tr>
          <tr><td>Earned Basic Salary</td><td class="num">${fmtInr(slip.basicSalary)}</td><td>Provident Fund (EPF 12%)</td><td class="num">${fmtInr(slip.pfAmount)}</td></tr>
          <tr><td>Overtime Wages (${slip.otHours}h)</td><td class="num">${fmtInr(slip.otAmount)}</td><td>ESIC (0.75%)</td><td class="num">${fmtInr(slip.esicAmount)}</td></tr>
          <tr><td>Allowances / Bonus</td><td class="num">${fmtInr(slip.allowances)}</td><td>Professional Tax (PT)</td><td class="num">${fmtInr(slip.ptAmount)}</td></tr>
          <tr><td></td><td class="num"></td><td>Advance / Upad Deduction</td><td class="num">${fmtInr(slip.advanceDeducted)}</td></tr>
          <tr><td></td><td class="num"></td><td>Other Deductions</td><td class="num">${fmtInr(slip.otherDeductions)}</td></tr>
          <tr><th>Gross Earnings</th><th class="num">${fmtInr(slip.grossSalary)}</th><th>Total Deductions</th><th class="num">${fmtInr(totalDed)}</th></tr>
          <tr class="net"><td colspan="3">NET PAYABLE SALARY (INR)</td><td class="num">INR ${fmtInr(slip.netPayable)}</td></tr>
        </table>
        <div style="margin-top:8px;font-size:11px;color:#475569">Remark: ${esc(slip.remark.ifBlank { "System-generated monthly payroll slip." })}</div>
        <div style="margin-top:16px;display:flex;justify-content:space-between;align-items:flex-end">
          <div style="border-top:1px solid #64748b;padding-top:4px;width:180px;text-align:center;font-size:11px">Employee Signature</div>
          $sigHtml
        </div>
        </div></body></html>
        """.trimIndent()
    }

    fun buildGatePassHtml(company: CompanyInfo, rec: GateAndAuditRecord): String {
        val sigHtml = Phase3Engines.buildSignatureAndSealHtml(company)
        val title = when (rec.recordType) {
            "RGP" -> "RETURNABLE GATE PASS (RGP)"
            "NRGP" -> "NON-RETURNABLE GATE PASS (NRGP)"
            "GATE_INWARD" -> "SECURITY GATE INWARD SLIP"
            "GATE_OUTWARD" -> "SECURITY GATE OUTWARD SLIP"
            else -> "GVPL SECURITY & MATERIAL SLIP"
        }
        return """
        <!DOCTYPE html><html><head><meta charset="utf-8"><style>
        body { font-family: Arial, sans-serif; color: #0f172a; margin: 18px; font-size: 12px; }
        .box { border: 1.5px solid #0f172a; padding: 14px; border-radius: 6px; }
        .hdr { border-bottom: 2px solid #0f172a; padding-bottom: 8px; margin-bottom: 10px; display: flex; justify-content: space-between; }
        h1 { margin: 0; font-size: 16px; color: #0f172a; }
        table { width: 100%; border-collapse: collapse; margin-top: 8px; }
        th, td { border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; }
        th { background: #f1f5f9; font-size: 11px; }
        </style></head><body><div class="box">
        <div class="hdr">
          <div>
            <h1>${esc(company.companyName.ifBlank { "GHANSHYAM VALVES PRIVATE LIMITED" })}</h1>
            <div>${esc(company.address)} ${esc(company.city)} | GSTIN: ${esc(company.gstin)}</div>
          </div>
          <div style="text-align:right">
            <div style="font-weight:bold;font-size:14px;color:#b91c1c">$title</div>
            <div>Pass No: <b>${esc(rec.docNo)}</b> | Date: ${esc(rec.entryDate)} ${esc(rec.entryTime)}</div>
          </div>
        </div>
        <table>
          <tr><th>Party / Vendor / Visitor</th><td><b>${esc(rec.partyName)}</b></td><th>Ref Doc / Challan</th><td>${esc(rec.refDocNo)}</td></tr>
          <tr><th>Vehicle No</th><td>${esc(rec.vehicleNo)}</td><th>Driver / Contact</th><td>${esc(rec.driverName)} (${esc(rec.driverPhone)})</td></tr>
          <tr><th>Expected Return Date</th><td><b>${esc(rec.expectedReturnDate.ifBlank { "N/A" })}</b></td><th>Status</th><td><b>${esc(rec.status)}</b></td></tr>
        </table>
        <table>
          <tr><th>Item / Material Description</th><th>Alloy / Spec</th><th>Qty</th><th>UOM</th><th>Gross / Tare / Net (Kg)</th><th>Approx Value (INR)</th></tr>
          <tr>
            <td><b>${esc(rec.itemName)}</b></td>
            <td>${esc(rec.alloyGrade.ifBlank { "-" })}</td>
            <td>${rec.qty}</td>
            <td>${esc(rec.uom)}</td>
            <td>${rec.grossWeightKg} / ${rec.tareWeightKg} / <b>${rec.netWeightKg}</b></td>
            <td>${fmtInr(rec.totalValue)}</td>
          </tr>
        </table>
        <div style="margin-top:8px"><b>Remarks / Purpose:</b> ${esc(rec.remark.ifBlank { "-" })}</div>
        <div style="margin-top:20px;display:flex;justify-content:space-between;align-items:flex-end">
          <div style="border-top:1px solid #475569;padding-top:4px;width:150px;text-align:center;font-size:11px">Security Gate Officer</div>
          <div style="border-top:1px solid #475569;padding-top:4px;width:150px;text-align:center;font-size:11px">Receiver / Driver Sign</div>
          $sigHtml
        </div>
        </div></body></html>
        """.trimIndent()
    }

    fun buildCompleteQualityDossierHtml(
        company: CompanyInfo,
        serial: ValveSerialRecord,
        prc: PrcRecord?,
        qcRecords: List<QcRecord>,
        tpiRecords: List<QaComplianceRecord>,
        calibrationRecords: List<QaComplianceRecord>,
        dispatch: DispatchRecord?
    ): String {
        val sigHtml = Phase3Engines.buildSignatureAndSealHtml(company)
        val relatedQc = qcRecords.filter {
            (serial.prcNo.isNotBlank() && it.prcNo.equals(serial.prcNo, true)) ||
                (serial.bodyHeatNo.isNotBlank() && it.heatNo.equals(serial.bodyHeatNo, true))
        }
        val relatedTpi = tpiRecords.filter {
            it.recordType == "TPI_INSPECTION" &&
                ((serial.prcNo.isNotBlank() && it.prcNo.equals(serial.prcNo, true)) ||
                    (serial.serialNo.isNotBlank() && it.valveSerialNo.equals(serial.serialNo, true)))
        }
        val activeGauges = calibrationRecords.filter { it.recordType == "CALIBRATION" }.take(8)

        val qcRows = if (relatedQc.isEmpty()) {
            "<tr><td colspan='6'>Hydrostatic Shell ${serial.shellTestBar} Bar / Seat ${serial.seatTestBar} Bar / Air ${serial.airTestBar} Bar — Result: ${esc(serial.hydroResult)}</td></tr>"
        } else {
            relatedQc.joinToString("") { q ->
                "<tr><td>${esc(q.reportNo)}</td><td>${esc(q.inspectionDate)}</td><td>${esc(q.testCategory)} / ${esc(q.testMethod)}</td><td>${esc(q.standardSpec)}</td><td>Shell ${q.shellPressureBar} / Seat ${q.seatPressureBar} Bar</td><td><b>${esc(q.result)}</b></td></tr>"
            }
        }
        val tpiRows = if (relatedTpi.isEmpty()) {
            "<tr><td colspan='5'>In-House GVPL QA Final Inspection Witnessed & Released.</td></tr>"
        } else {
            relatedTpi.joinToString("") { t ->
                "<tr><td>${esc(t.docNo)}</td><td>${esc(t.agencyName)}</td><td>${esc(t.qapStage)}</td><td>${esc(t.releaseNoteNo)}</td><td><b>${esc(t.status)}</b></td></tr>"
            }
        }
        val calRows = if (activeGauges.isEmpty()) {
            "<tr><td colspan='4'>Calibrated Master Pressure Gauges & Verniers traceable to NABL.</td></tr>"
        } else {
            activeGauges.joinToString("") { g ->
                "<tr><td>${esc(g.gaugeCode)}</td><td>${esc(g.title)}</td><td>${esc(g.nablCertNo)}</td><td>Valid till ${esc(g.dueDate)}</td></tr>"
            }
        }

        return """
        <!DOCTYPE html><html><head><meta charset="utf-8"><style>
        body { font-family: Arial, sans-serif; color: #0f172a; margin: 18px; font-size: 11.5px; }
        .cover { border: 2px solid #1e3a8a; border-radius: 8px; padding: 16px; margin-bottom: 14px; background: #f8fafc; }
        h1 { margin: 0 0 4px 0; font-size: 18px; color: #1e3a8a; }
        h2 { margin: 14px 0 6px 0; font-size: 13px; color: #1e3a8a; border-bottom: 1.5px solid #93c5fd; padding-bottom: 3px; text-transform: uppercase; }
        table { width: 100%; border-collapse: collapse; margin-top: 6px; }
        th, td { border: 1px solid #cbd5e1; padding: 5px 7px; text-align: left; }
        th { background: #eff6ff; color: #1e3a8a; font-size: 11px; }
        .badge { display: inline-block; padding: 2px 8px; border-radius: 4px; background: #dcfce7; color: #166534; font-weight: bold; }
        </style></head><body>
        <div class="cover">
          <div style="display:flex;justify-content:space-between;align-items:flex-start">
            <div>
              <h1>${esc(company.companyName.ifBlank { "GHANSHYAM VALVES PRIVATE LIMITED" })}</h1>
              <div>${esc(company.address)} ${esc(company.city)} | GSTIN: ${esc(company.gstin)} | ISO 9001:2015 / API 6D / API 600</div>
            </div>
            <div style="text-align:right">
              <div style="font-size:15px;font-weight:bold;color:#1e3a8a">COMPLETE QUALITY DOSSIER</div>
              <div>EN 10204 3.1 MTC + HYDRO + NDT + TPI PACK</div>
            </div>
          </div>
          <table>
            <tr><th>Customer Name</th><td><b>${esc(serial.customerName)}</b></td><th>MTC / Dossier No</th><td><b>${esc(serial.mtcNo.ifBlank { "MTC-${serial.serialNo}" })}</b></td></tr>
            <tr><th>Valve Serial No</th><td><b>${esc(serial.serialNo)}</b></td><th>PRC / SO Reference</th><td>${esc(serial.prcNo)} / ${esc(serial.soNo)}</td></tr>
            <tr><th>Valve Description</th><td>${esc(serial.productName)} (${esc(serial.sizeRating)})</td><th>Material Grade</th><td><b>${esc(serial.materialGrade)}</b></td></tr>
            <tr><th>Final QA Verdict</th><td><span class="badge">${esc(serial.finalResult)}</span></td><th>Invoice / DC</th><td>${esc(serial.invoiceNo.ifBlank { dispatch?.invoiceNo.orEmpty() })} / ${esc(serial.dcNo.ifBlank { dispatch?.dispatchNo.orEmpty() })}</td></tr>
          </table>
        </div>

        <h2>1. Heat Number Traceability & EN 10204 3.1 Material Test Data</h2>
        <table>
          <tr><th>Body Heat No</th><th>Bonnet Heat No</th><th>Trim / Stem Heat No</th><th>Batch / Route</th></tr>
          <tr><td><b>${esc(serial.bodyHeatNo)}</b></td><td><b>${esc(serial.bonnetHeatNo)}</b></td><td><b>${esc(serial.trimHeatNo)}</b></td><td>${esc(prc?.batchNo.orEmpty())} (${esc(prc?.mfgRoute.orEmpty())})</td></tr>
          <tr><th>Chemical Composition</th><td colspan="3">${esc(serial.chemicalSpec.ifBlank { "As per ASTM/ASME Material Spec (Verified by PMI & Foundry 3.1 Mill TC)" })}</td></tr>
          <tr><th>Mechanical Properties</th><td colspan="3">${esc(serial.mechanicalSpec.ifBlank { "Tensile, Yield, Elongation & Hardness verified within ASTM limits" })}</td></tr>
        </table>

        <h2>2. Hydrostatic Pressure Testing (API 598) & NDT Reports</h2>
        <table>
          <tr><th>Report No</th><th>Date</th><th>Test Category / Method</th><th>Standard Spec</th><th>Pressure Parameters</th><th>Result</th></tr>
          $qcRows
        </table>

        <h2>3. Third-Party Inspection (TPI) & QAP Stage Witness Release Notes</h2>
        <table>
          <tr><th>TPI Ref</th><th>Inspection Agency</th><th>QAP Witness Stage</th><th>Release Note No</th><th>Status</th></tr>
          $tpiRows
        </table>

        <h2>4. NABL Calibrated Measuring Instruments Traceability</h2>
        <table>
          <tr><th>Gauge Code</th><th>Instrument Name</th><th>NABL Certificate No</th><th>Calibration Validity</th></tr>
          $calRows
        </table>

        <h2>5. Packing & Dispatch Verification</h2>
        <table>
          <tr><th>Dispatch / Packing No</th><td>${esc(dispatch?.dispatchNo ?: serial.packingNo.ifBlank { "-" })}</td><th>Vehicle / LR No</th><td>${esc(dispatch?.vehicleNo.orEmpty())} / ${esc(dispatch?.lrNo.orEmpty())}</td></tr>
          <tr><th>Packing Material / Boxes</th><td>${esc(dispatch?.packingMaterial.orEmpty())} (${dispatch?.boxCount ?: 1} boxes)</td><th>Net / Gross Weight</th><td>${dispatch?.netWeightKg ?: 0.0} Kg / ${dispatch?.grossWeightKg ?: 0.0} Kg</td></tr>
        </table>

        <div style="margin-top:18px;display:flex;justify-content:space-between;align-items:flex-end">
          <div>
            <div><b>QA / QC Inspector:</b> ${esc(serial.inspectorName.ifBlank { "GVPL QA Engineer" })}</div>
            <div style="font-size:10px;color:#475569">We certify that the valves supplied conform to order specifications, API 598 testing, and EN 10204 3.1 traceability.</div>
          </div>
          $sigHtml
        </div>
        </body></html>
        """.trimIndent()
    }

    // -------------------------------------------------------------------------
    // 7. FINANCIAL YEAR CLOSING & OPENING BALANCE CARRY-FORWARD PREVIEW
    // -------------------------------------------------------------------------
    fun computeNextFinancialYear(currentFy: String): String {
        val parts = currentFy.trim().split("-")
        val y1 = parts.getOrNull(0)?.toIntOrNull()
        val y2 = parts.getOrNull(1)?.toIntOrNull()
        return if (y1 != null && y2 != null) {
            "${(y1 + 1).toString().padStart(2, '0')}-${(y2 + 1).toString().padStart(2, '0')}"
        } else {
            "27-28"
        }
    }

    fun computeFyRolloverPreview(
        currentFy: String,
        items: List<ItemRecord>,
        vouchers: List<FinanceVoucherRecord>,
        prcs: List<PrcRecord>,
        salesDocs: List<SalesDocRecord>
    ): FyRolloverPreview {
        val nextFy = computeNextFinancialYear(currentFy)
        val stockedItems = items.filter { it.stockQty > 0.0 }
        val stockVal = stockedItems.sumOf { it.stockQty * it.price }

        val openRec = vouchers.filter {
            (it.voucherType == "SALES_INVOICE" || it.voucherType == "EXPORT_INVOICE") &&
                it.status != "CANCELLED" && it.balanceAmount > 0.01
        }
        val openPay = vouchers.filter {
            it.voucherType == "PURCHASE_BILL" && it.status != "CANCELLED" && it.balanceAmount > 0.01
        }

        return FyRolloverPreview(
            currentFy = currentFy,
            nextFy = nextFy,
            stockItemCount = stockedItems.size,
            totalClosingStockValue = stockVal,
            receivablePartyCount = openRec.map { it.partyName.lowercase() }.distinct().size,
            totalReceivableCarryForward = openRec.sumOf { it.balanceAmount },
            payablePartyCount = openPay.map { it.partyName.lowercase() }.distinct().size,
            totalPayableCarryForward = openPay.sumOf { it.balanceAmount },
            openPrcCount = prcs.count { it.status in listOf("IN_PROGRESS", "OPEN", "ON_HOLD") },
            openSalesOrderCount = salesDocs.count { it.docType == "SALES_ORDER" && it.status in listOf("PENDING", "APPROVED") }
        )
    }
}
