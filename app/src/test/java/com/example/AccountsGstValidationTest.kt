package com.example

import com.example.data.AccountsGstCapabilities
import com.example.data.AccountsGstValidation
import com.example.data.BankingComplianceRecord
import com.example.data.CompanyInfo
import com.example.data.DispatchRecord
import com.example.data.EnterpriseEngines
import com.example.data.FactoryExpenseRecord
import com.example.data.FinanceVoucherRecord
import com.example.data.GvplUserCatalog
import com.example.data.ItemRecord
import com.example.data.Phase3Engines
import com.example.data.Phase4Engines
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.data.StoreTxnRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccountsGstValidationTest {

    private val gstinChars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    private fun computeValidGstin(prefix14: String): String {
        var sum = 0
        for (i in 0 until 14) {
            val v = gstinChars.indexOf(prefix14[i])
            val prod = v * (if (i % 2 == 0) 1 else 2)
            sum += (prod / 36) + (prod % 36)
        }
        return prefix14 + gstinChars[(36 - (sum % 36)) % 36]
    }

    private val validGjGstin = computeValidGstin("24AAKCG2599R1Z")
    private val validMhGstin = computeValidGstin("27AABCU9603R1Z")
    private val validIrn = "a".repeat(64)

    private val staffCaps = AccountsGstCapabilities(canWrite = true, canModify = true, canDelete = false, isAdmin = false)
    private val adminCaps = AccountsGstCapabilities(canWrite = true, canModify = true, canDelete = true, isAdmin = true)

    private fun makeVoucher(
        id: String = "v1",
        voucherType: String = "SALES_INVOICE",
        voucherNo: String = "INV/25-26/001",
        voucherDate: String = "2026-04-10",
        dueDate: String = "2026-05-10",
        partyName: String = "Alpha Valves Pvt Ltd",
        partyGstin: String = validGjGstin,
        gstType: String = "CGST_SGST",
        refDocNo: String = "",
        soOrPoNo: String = "SO/25-26/001",
        itemsJson: String = """[{"itemName":"Gate Valve","hsnCode":"84818030","uom":"NOS","qty":10,"price":1000,"rate":1000,"gstPercent":18}]""",
        subTotal: Double = 10000.0,
        cgstAmount: Double = 900.0,
        sgstAmount: Double = 900.0,
        igstAmount: Double = 0.0,
        tcsAmount: Double = 0.0,
        tdsAmount: Double = 0.0,
        roundOffAmount: Double = 0.0,
        netAmount: Double = 11800.0,
        paidAmount: Double = 0.0,
        balanceAmount: Double = 11800.0,
        status: String = "UNPAID",
        isExport: Boolean = false,
        currency: String = "INR",
        exchangeRate: Double = 1.0,
        lutOrIgstType: String = "",
        portOfLoading: String = "",
        portOfDischarge: String = "",
        incoterms: String = "",
        irnNo: String = ""
    ) = FinanceVoucherRecord(
        id = id,
        voucherType = voucherType,
        voucherNo = voucherNo,
        voucherDate = voucherDate,
        dueDate = dueDate,
        partyName = partyName,
        partyGstin = partyGstin,
        gstType = gstType,
        refDocNo = refDocNo,
        soOrPoNo = soOrPoNo,
        itemsJson = itemsJson,
        subTotal = subTotal,
        cgstAmount = cgstAmount,
        sgstAmount = sgstAmount,
        igstAmount = igstAmount,
        tcsAmount = tcsAmount,
        tdsAmount = tdsAmount,
        roundOffAmount = roundOffAmount,
        netAmount = netAmount,
        paidAmount = paidAmount,
        balanceAmount = balanceAmount,
        status = status,
        isExport = isExport,
        currency = currency,
        exchangeRate = exchangeRate,
        lutOrIgstType = lutOrIgstType,
        portOfLoading = portOfLoading,
        portOfDischarge = portOfDischarge,
        incoterms = incoterms,
        irnNo = irnNo
    )

    @Test
    fun rbacMapping_bankingComplianceMapsToAccountMaster() {
        assertEquals("Account Master", GvplUserCatalog.collectionToModuleKey("banking_compliance_records"))
        assertEquals("Account Master", GvplUserCatalog.collectionToModuleKey("finance_vouchers"))
        assertEquals("Account Master", GvplUserCatalog.collectionToModuleKey("factory_expenses"))
    }

    @Test
    fun numbering_usesMaxNumericSuffixAcrossTypes() {
        val existing = listOf(
            makeVoucher(voucherNo = "INV/25-26/002"),
            makeVoucher(voucherNo = "INV/25-26/009"),
            makeVoucher(voucherType = "EXPORT_INVOICE", voucherNo = "EXP/25-26/004"),
            makeVoucher(voucherType = "RECEIPT", voucherNo = "RCPT/25-26/003")
        )
        assertEquals("INV/25-26/010", AccountsGstValidation.nextVoucherDocNo("SALES_INVOICE", "25-26", existing))
        assertEquals("EXP/25-26/005", AccountsGstValidation.nextVoucherDocNo("EXPORT_INVOICE", "25-26", existing))
        assertEquals("RCPT/25-26/004", EnterpriseEngines.nextVoucherNo(existing, "RECEIPT", "25-26"))

        val exps = listOf(
            FactoryExpenseRecord(expenseNo = "FEX/25-26/001"),
            FactoryExpenseRecord(expenseNo = "FEX/25-26/007")
        )
        assertEquals("FEX/25-26/008", AccountsGstValidation.nextFactoryExpenseNo("25-26", exps))

        val bank = listOf(
            BankingComplianceRecord(docNo = "PDC/25-26/003"),
            BankingComplianceRecord(docNo = "BRS/25-26/002"),
            BankingComplianceRecord(docNo = "TDS/25-26/011")
        )
        assertEquals("PDC/25-26/004", AccountsGstValidation.nextBankingDocNo("PDC_CHEQUE", "25-26", bank))
        assertEquals("BRS/25-26/003", AccountsGstValidation.nextBankingDocNo("BANK_RECON", "25-26", bank))
        assertEquals("TDS/25-26/012", AccountsGstValidation.nextBankingDocNo("TDS_ENTRY", "25-26", bank))
    }

    @Test
    fun computeVoucherTotals_tcsBaseIsGstInclusive() {
        val t = AccountsGstValidation.computeVoucherTotals(
            subTotal = 10000.0,
            freightAmount = 1000.0,
            packingAmount = 500.0,
            gstType = "CGST_SGST",
            gstPercent = 18.0,
            tcsPercent = 0.1,
            tdsAmount = 0.0,
            applyRoundOff = false
        )
        assertEquals(11500.0, t.taxableTotal, 0.001)
        assertEquals(1035.0, t.cgstAmount, 0.001)
        assertEquals(1035.0, t.sgstAmount, 0.001)
        assertEquals(13570.0, t.tcsBase, 0.001)
        assertEquals(13.57, t.tcsAmount, 0.001)
        assertEquals(13583.57, t.netAmount, 0.001)
    }

    @Test
    fun gstinPanAndSlabValidation() {
        assertTrue(AccountsGstValidation.validateGstinField(validGjGstin, "GSTIN", required = true).first.isEmpty())
        assertTrue(AccountsGstValidation.validateGstinField("24AAKCG2599R1Z0", "GSTIN", required = true).first.isNotEmpty())
        assertTrue(AccountsGstValidation.validatePanField("AAKCG2599R", validGjGstin, required = true).first.isEmpty())
        assertTrue(AccountsGstValidation.validatePanField("BADPAN", "", required = true).first.isNotEmpty())
        assertTrue(AccountsGstValidation.validatePanField("AABCU9603R", validGjGstin, required = true).second.isNotEmpty())

        val badSlab = AccountsGstValidation.validateVoucher(
            voucher = makeVoucher(id = ""),
            existingVouchers = emptyList(),
            gstPercent = 15.0
        )
        assertFalse(badSlab.isValid)
        assertTrue(badSlab.hardErrors.any { it.contains("15") })
    }

    @Test
    fun threeWayMatch_validatesPoGrnQtyAmountAndDuplicate() {
        val bill = makeVoucher(
            id = "pb1",
            voucherType = "PURCHASE_BILL",
            voucherNo = "PB/25-26/001",
            partyName = "Beta Castings",
            refDocNo = "VINV-101",
            soOrPoNo = "PO/25-26/001",
            itemsJson = """[{"itemName":"Valve Body","qty":10,"rate":1000,"gstPercent":18}]""",
            netAmount = 11800.0
        )
        val po = PurchaseDocRecord(
            id = "po1", docType = "PO", docNo = "PO/25-26/001",
            partyName = "Beta Castings", netAmount = 11800.0, status = "APPROVED"
        )
        val grn = StoreTxnRecord(
            id = "grn1", txnType = "GRN", docNo = "GRN/25-26/001",
            itemName = "Valve Body", qty = 10.0, acceptedQty = 10.0, poNo = "PO/25-26/001", status = "APPROVED"
        )

        assertTrue(AccountsGstValidation.evaluateThreeWayMatch(bill, listOf(po), listOf(grn), emptyList()).isMatched)
        assertEquals(
            "NO_PO",
            AccountsGstValidation.evaluateThreeWayMatch(bill, listOf(po.copy(status = "CANCELLED")), listOf(grn), emptyList()).status
        )
        assertEquals(
            "MISMATCH",
            AccountsGstValidation.evaluateThreeWayMatch(
                bill.copy(itemsJson = """[{"itemName":"Valve Body","qty":15,"rate":1000}]"""),
                listOf(po), listOf(grn), emptyList()
            ).status
        )
        assertEquals(
            "DUPLICATE_BILL",
            AccountsGstValidation.evaluateThreeWayMatch(
                bill, listOf(po), listOf(grn), listOf(bill.copy(id = "pb-old", voucherNo = "PB/25-26/000"))
            ).status
        )
    }

    @Test
    fun invoiceFromDc_multiLineNo1250FallbackAndBlocksInvalid() {
        val dc = DispatchRecord(
            id = "dc1",
            recordType = "CHALLAN",
            dispatchNo = "DC/25-26/001",
            customerName = "Alpha Valves Pvt Ltd",
            customerGstin = validGjGstin,
            soNo = "SO/25-26/001",
            itemsJson = """[{"itemCode":"V1","itemName":"Gate Valve","qty":2,"price":500,"gstPercent":18},{"itemCode":"V2","itemName":"Globe Valve","qty":3,"price":0,"gstPercent":18}]""",
            totalQty = 5.0,
            status = "DISPATCHED"
        )
        val so = SalesDocRecord(
            id = "so1", docType = "SALES_ORDER", docNo = "SO/25-26/001", gstType = "LOCAL",
            itemsJson = """[{"itemCode":"V1","itemName":"Gate Valve","qty":2,"price":500,"gstPercent":18},{"itemCode":"V2","itemName":"Globe Valve","qty":3,"price":800,"gstPercent":18}]"""
        )

        val ok = AccountsGstValidation.buildInvoiceFromDispatchPlan(dc, listOf(so), emptyList(), "2026-04-12", "2026-05-12")
        assertTrue(ok.isValid)
        assertEquals(3400.0, ok.voucher!!.subTotal, 0.001)

        val noRate = AccountsGstValidation.buildInvoiceFromDispatchPlan(
            dc.copy(soNo = "", itemsJson = """[{"itemName":"Unknown","qty":2,"price":0,"gstPercent":18}]"""),
            emptyList(), emptyList(), "2026-04-12", "2026-05-12"
        )
        assertFalse(noRate.isValid)
        assertFalse(AccountsGstValidation.buildInvoiceFromDispatchPlan(dc.copy(status = "CANCELLED"), listOf(so), emptyList(), "2026-04-12", "2026-05-12").isValid)
        assertFalse(AccountsGstValidation.buildInvoiceFromDispatchPlan(dc, listOf(so), listOf(makeVoucher(refDocNo = "DC/25-26/001")), "2026-04-12", "2026-05-12").isValid)
    }

    @Test
    fun settlement_blocksOverSettlementAndInvalidStatuses() {
        val v = makeVoucher(netAmount = 10000.0, paidAmount = 4000.0, balanceAmount = 6000.0, status = "PARTIAL")
        val over = AccountsGstValidation.validateSettlement(v, 7000.0, "NEFT", "UTR1")
        assertFalse(over.isValid)

        val ok = AccountsGstValidation.validateSettlement(v, 6000.0, "NEFT", "UTR1")
        assertTrue(ok.isValid)
        assertEquals("PAID", ok.newStatus)
        assertEquals(0.0, ok.newBalanceAmount, 0.001)

        assertFalse(AccountsGstValidation.validateSettlement(makeVoucher(status = "CANCELLED"), 100.0, "CASH", "").isValid)
        assertFalse(AccountsGstValidation.validateSettlement(makeVoucher(voucherType = "RECEIPT"), 100.0, "CASH", "").isValid)
    }

    @Test
    fun lockingRbacAndAdminOverrides() {
        val irnInv = makeVoucher(irnNo = validIrn, status = "UNPAID")
        assertTrue(AccountsGstValidation.isVoucherLocked(irnInv))
        assertFalse(AccountsGstValidation.canEditVoucher(irnInv, staffCaps))
        assertFalse(AccountsGstValidation.canDeleteVoucher(irnInv, staffCaps))
        assertFalse(AccountsGstValidation.canCancelVoucher(irnInv, staffCaps))
        assertTrue(AccountsGstValidation.canEditVoucher(irnInv, adminCaps))

        val cancelled = makeVoucher(status = "CANCELLED")
        assertFalse(AccountsGstValidation.canReopenVoucher(cancelled, staffCaps))
        assertTrue(AccountsGstValidation.canReopenVoucher(cancelled, adminCaps))

        assertFalse(AccountsGstValidation.validateEInvoiceIrn(irnInv, "b".repeat(64), "123", "2026-04-12", isAdmin = true, overrideReason = "").isValid)
        assertTrue(AccountsGstValidation.validateEInvoiceIrn(irnInv, "b".repeat(64), "123", "2026-04-12", isAdmin = true, overrideReason = "Reissued").isValid)
        assertFalse(AccountsGstValidation.validateEInvoiceIrn(makeVoucher(irnNo = ""), "short", "123", "2026-04-12").isValid)
    }

    @Test
    fun exportPdcTdsExpenseAndMiracleValidations() {
        val badExp = AccountsGstValidation.validateExportInvoice(
            voucher = makeVoucher(
                id = "", voucherType = "EXPORT_INVOICE", isExport = true,
                currency = "INR", exchangeRate = 0.0, lutOrIgstType = "INVALID"
            ),
            existingVouchers = emptyList()
        )
        assertFalse(badExp.isValid)

        val bounced = BankingComplianceRecord(
            id = "pdc1", recordType = "PDC_CHEQUE", docNo = "PDC/25-26/001",
            entryDate = "2026-04-01", chequeDate = "2026-04-10", chequeNo = "123456",
            bankName = "HDFC Bank", partyName = "Alpha", amount = 5000.0, status = "BOUNCED"
        )
        assertFalse(AccountsGstValidation.validatePdcBankEntry(bounced, listOf(bounced), isEdit = true, previousRecord = bounced, isAdmin = false).isValid)

        val filedNoChallan = BankingComplianceRecord(
            id = "tds1", recordType = "TDS_ENTRY", docNo = "TDS/25-26/001",
            entryDate = "2026-04-01", partyName = "Alpha", partyPan = "AAKCG2599R",
            tdsSection = "194C", taxableBase = 10000.0, ratePercent = 2.0, amount = 200.0,
            status = "FILED", challanNo = ""
        )
        assertFalse(AccountsGstValidation.validateTdsTcsEntry(filedNoChallan, emptyList()).isValid)

        val badFex = FactoryExpenseRecord(
            id = "f1", expenseNo = "FEX/25-26/001", expenseDate = "2026-04-10",
            category = "ELECTRICITY", vendorName = "DGVCL", gstin = "",
            taxableAmount = 5000.0, gstPercent = 18.0, gstAmount = 900.0, totalAmount = 5900.0, itcEligible = true
        )
        assertFalse(AccountsGstValidation.validateFactoryExpense(badFex, emptyList()).isValid)
        assertFalse(AccountsGstValidation.validateMiracleImportVoucherRow(makeVoucher(), listOf(makeVoucher())).isValid)
    }

    @Test
    fun ageingTallyGstrMiracleAndJobCostingParity() {
        val expInv = makeVoucher(
            id = "e1", voucherType = "EXPORT_INVOICE", voucherNo = "EXP/25-26/001",
            partyName = "Gulf Oil LLC", partyGstin = "OVERSEAS", gstType = "IGST",
            isExport = true, currency = "USD", exchangeRate = 84.0, lutOrIgstType = "IGST",
            subTotal = 1000.0, cgstAmount = 0.0, sgstAmount = 0.0, igstAmount = 180.0,
            netAmount = 1180.0, balanceAmount = 1180.0
        )
        val saleWithTcsTds = makeVoucher(
            id = "s1", voucherNo = "INV/25-26/001",
            subTotal = 10000.0, cgstAmount = 900.0, sgstAmount = 900.0,
            tcsAmount = 11.8, tdsAmount = 10.0, roundOffAmount = 0.2,
            netAmount = 11802.0, balanceAmount = 11802.0
        )
        val cn = makeVoucher(
            id = "cn1", voucherType = "CREDIT_NOTE", voucherNo = "CN/25-26/001",
            partyGstin = "", subTotal = 1000.0, cgstAmount = 90.0, sgstAmount = 90.0, netAmount = 1180.0
        )

        val ageing = EnterpriseEngines.computePartyAgeingLedger(listOf(expInv), emptyList())
        assertEquals(1180.0 * 84.0, ageing[0].netBalance, 0.01)

        val xml = EnterpriseEngines.generateTallyPrimeXml(CompanyInfo(companyName = "GVPL"), listOf(expInv, saleWithTcsTds))
        assertTrue(xml.contains("Export Sales Account"))
        assertTrue(xml.contains("TCS Payable"))
        assertTrue(xml.contains("TDS Receivable"))
        assertTrue(xml.contains("Round Off"))
        val amountRegex = Regex("""<AMOUNT>(-?[\d.]+)</AMOUNT>""")
        xml.split("<VOUCHER ").drop(1).forEach { blk ->
            val sum = amountRegex.findAll(blk).sumOf { it.groupValues[1].toDouble() }
            assertTrue("Expected balanced Tally voucher, got $sum", abs(sum) < 0.05)
        }

        val g1 = EnterpriseEngines.generateGstr1Csv(listOf(expInv, saleWithTcsTds, cn), validMhGstin)
        assertTrue(g1.contains("\"EXPWP\""))
        assertTrue(g1.contains("\"CDNUR\""))
        assertTrue(g1.contains("\"27-Maharashtra\""))

        val g3b = EnterpriseEngines.generateGstr3bCsv(listOf(expInv, saleWithTcsTds))
        assertTrue(g3b.contains("3.1(b)"))

        val mSales = Phase3Engines.buildMiracleSalesCsv(listOf(expInv), CompanyInfo(state = "Gujarat"))
        assertTrue(mSales.contains("18.00"))

        val interExp = FactoryExpenseRecord(
            id = "fe1", expenseNo = "FEX/25-26/001", expenseDate = "2026-04-10",
            category = "FREIGHT", vendorName = "MH Carrier", gstin = validMhGstin,
            taxableAmount = 1000.0, gstPercent = 18.0, gstAmount = 180.0, totalAmount = 1180.0, itcEligible = true
        )
        val m2b = Phase3Engines.buildMiracleGstr2bItcCsv(emptyList(), listOf(interExp), validGjGstin)
        assertTrue(m2b.contains("0.00,0.00,180.00,180.00"))

        val costRows = Phase4Engines.computeOrderJobCosting(
            prcs = listOf(
                PrcRecord(prcNo = "PRC-1", soNo = "SO-1", customerName = "Gulf Oil LLC", productName = "Gate Valve", qty = 10.0, status = "OPEN"),
                PrcRecord(prcNo = "PRC-C", soNo = "SO-1", customerName = "X", productName = "Y", qty = 10.0, status = "CANCELLED")
            ),
            salesDocs = emptyList(),
            storeTxns = listOf(
                StoreTxnRecord(txnType = "ISSUE_TO_PROD", prcNo = "PRC-1", itemName = "Body", qty = 10.0, returnQty = 2.0, status = "APPROVED")
            ),
            challans = emptyList(),
            items = listOf(ItemRecord(itemName = "Body", price = 100.0)),
            vouchers = listOf(expInv.copy(soOrPoNo = "SO-1")),
            vendorRates = emptyList()
        )
        assertEquals(1, costRows.size)
        assertEquals(1000.0 * 84.0, costRows[0].quotedValue, 0.01)
        assertEquals(800.0, costRows[0].rmCost, 0.01)
    }
}
