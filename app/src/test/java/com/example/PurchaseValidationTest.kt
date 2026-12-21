package com.example

import com.example.data.GvplPurchaseCatalog
import com.example.data.PartyRecord
import com.example.data.Phase3Engines
import com.example.data.PoBucketTab
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseValidation
import com.example.data.VendorRateRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PurchaseValidationTest {

    private fun makeParty(
        id: String = "party_1",
        name: String = "Bharat Forge & Castings",
        code: String = "GVPL-P-001",
        gstin: String = "24AAACB1234F1Z5",
        active: Boolean = true
    ) = PartyRecord(
        id = id,
        partyType = "SUPPLIER",
        partyCode = code,
        companyName = name,
        gstin = gstin,
        state = "Gujarat",
        active = active
    )

    private fun makeLine(
        id: String = "ln_1",
        itemName: String = "A105 Forged Body 2 Inch",
        qty: Double = 10.0,
        receiveQty: Double = 0.0,
        rate: Double = 1200.0,
        discPct: Double = 0.0,
        gstPct: Double = 18.0,
        shortClosed: Boolean = false
    ) = PurchaseLineItem(
        id = id,
        itemType = "Raw Material",
        itemName = itemName,
        hsnCode = "7307",
        materialGrade = "ASTM A105",
        uom = "NOS",
        qty = qty,
        receiveQty = receiveQty,
        rate = rate,
        discountPercent = discPct,
        gstPercent = gstPct,
        deliveryDate = "25-05-2026",
        shortClosed = shortClosed
    )

    private fun makeDoc(
        id: String = "po_1",
        docType: String = "PO",
        docNo: String = "PO/26-27/001",
        docDate: String = "20-05-2026",
        deliveryDate: String = "25-05-2026",
        partyName: String = "Bharat Forge & Castings",
        gstin: String = "24AAACB1234F1Z5",
        status: String = "PENDING",
        pendingQty: Double = 10.0,
        tcsPct: Double = 0.0,
        lines: List<PurchaseLineItem> = listOf(makeLine())
    ) = PurchaseDocRecord(
        id = id,
        docType = docType,
        docNo = docNo,
        docDate = docDate,
        deliveryDate = deliveryDate,
        partyName = partyName,
        gstin = gstin,
        itemName = "A105 Forged Body 2 Inch",
        uom = "NOS",
        orderQty = lines.sumOf { it.qty },
        receiveQty = lines.sumOf { it.receiveQty },
        pendingQty = pendingQty,
        rate = lines.firstOrNull()?.rate ?: 0.0,
        tcsPercent = tcsPct,
        status = status,
        lineItemsText = GvplPurchaseCatalog.serializePurchaseLineItems(lines)
    )

    private fun makeRate(
        id: String = "vr_1",
        vendorName: String = "Shreeji Machining Works",
        processName: String = "CNC Turning",
        itemName: String = "2\" Gate Valve Body",
        validFrom: String = "01-04-2026",
        validTo: String = "31-03-2027",
        status: String = "ACTIVE"
    ) = VendorRateRecord(
        id = id,
        vendorName = vendorName,
        processName = processName,
        itemName = itemName,
        uom = "NOS",
        contractRate = 145.0,
        scrapAllowancePct = 2.5,
        validFrom = validFrom,
        validTo = validTo,
        status = status
    )

    @Test
    fun validatesGstinDatesSampleIdsAndSequentialPartyCodes() {
        assertTrue(PurchaseValidation.isValidGstinSyntax(""))
        assertTrue(PurchaseValidation.isValidGstinSyntax("24AAKCG2599R1ZP"))
        assertFalse(PurchaseValidation.isValidGstinSyntax("24BAD"))

        assertTrue(PurchaseValidation.isValidPurchaseDate("29-02-2024"))
        assertFalse(PurchaseValidation.isValidPurchaseDate("29-02-2025"))
        assertTrue(PurchaseValidation.isValidPurchaseDate("2026-05-20"))
        assertTrue(PurchaseValidation.isEndDateBeforeStartDate("20-05-2026", "19-05-2026"))
        assertFalse(PurchaseValidation.isEndDateBeforeStartDate("20-05-2026", "25-05-2026"))

        assertEquals("sample_po_26_27_1", PurchaseValidation.deterministicPurchaseSampleId("PO/26-27/1"))
        assertEquals(
            "GVPL-P-015",
            PurchaseValidation.nextSequentialPartyCode(
                listOf(
                    makeParty(code = "GVPL-P-001"),
                    makeParty(code = "P-014"),
                    makeParty(code = "CUST-99")
                )
            )
        )
    }

    @Test
    fun summarizesSingleAndMixedTaxSlabs() {
        val singleIntra = PurchaseValidation.summarizePurchaseTaxSlabs(listOf(makeLine(gstPct = 18.0)), isInterstate = false)
        assertFalse(singleIntra.isMixedSlabs)
        assertEquals("CGST 9% + SGST 9%", singleIntra.slabLabel)

        val mixedInter = PurchaseValidation.summarizePurchaseTaxSlabs(
            listOf(makeLine(id = "ln_1", gstPct = 12.0), makeLine(id = "ln_2", gstPct = 18.0)),
            isInterstate = true
        )
        assertTrue(mixedInter.isMixedSlabs)
        assertEquals("IGST Mixed (12% / 18%)", mixedInter.slabLabel)
    }

    @Test
    fun matchesPoLineBucketsAcrossShortCloseAndPartialReceipt() {
        val openLine = makeLine(qty = 10.0, receiveQty = 4.0, shortClosed = false)
        val completedLine = makeLine(qty = 10.0, receiveQty = 10.0, shortClosed = false)
        val shortClosedLine = makeLine(qty = 10.0, receiveQty = 4.0, shortClosed = true)

        assertTrue(PurchaseValidation.poLineBucketMatches("APPROVED", openLine, PoBucketTab.APPROVED))
        assertFalse(PurchaseValidation.poLineBucketMatches("APPROVED", openLine, PoBucketTab.COMPLETED))
        assertTrue(PurchaseValidation.poLineBucketMatches("APPROVED", completedLine, PoBucketTab.COMPLETED))
        assertFalse(PurchaseValidation.poLineBucketMatches("APPROVED", completedLine, PoBucketTab.APPROVED))
        assertTrue(PurchaseValidation.poLineBucketMatches("APPROVED", shortClosedLine, PoBucketTab.SHORT_CLOSE))
        assertFalse(PurchaseValidation.poLineBucketMatches("APPROVED", shortClosedLine, PoBucketTab.APPROVED))
        assertFalse(PurchaseValidation.poLineBucketMatches("APPROVED", shortClosedLine, PoBucketTab.COMPLETED))
    }

    @Test
    fun enforcesPoApprovalRbacAndDowngradesHighValueNonAdminApprovals() {
        assertTrue(PurchaseValidation.canApprovePurchaseDoc("PO", 49999.0, hasApprovePerm = true, isAdmin = false))
        assertFalse(PurchaseValidation.canApprovePurchaseDoc("PO", 49999.0, hasApprovePerm = false, isAdmin = false))
        assertFalse(PurchaseValidation.canApprovePurchaseDoc("PO", 50001.0, hasApprovePerm = true, isAdmin = false))
        assertTrue(PurchaseValidation.canApprovePurchaseDoc("PO", 50001.0, hasApprovePerm = false, isAdmin = true))

        val downgraded = PurchaseValidation.evaluatePoApprovalState(
            docType = "PO",
            netAmount = 75000.0,
            requestedStatus = "APPROVED",
            isEditing = true,
            isAdmin = false,
            remark = "Urgent valve bodies"
        )
        assertTrue(downgraded.downgradedForMdApproval)
        assertEquals("PENDING", downgraded.status)
        assertTrue(downgraded.remark.startsWith("[APPROVAL_REQUIRED>50K]"))

        val mdApproved = PurchaseValidation.evaluatePoApprovalState(
            docType = "PO",
            netAmount = 75000.0,
            requestedStatus = "APPROVED",
            isEditing = true,
            isAdmin = true,
            remark = downgraded.remark
        )
        assertFalse(mdApproved.downgradedForMdApproval)
        assertEquals("APPROVED", mdApproved.status)
        assertEquals("Urgent valve bodies", mdApproved.remark)
    }

    @Test
    fun validatesPurchaseDocHardErrorsAndSoftWarnings() {
        val existing = listOf(makeDoc(id = "po_1", docNo = "PO/26-27/001"))
        val parties = listOf(
            makeParty(id = "party_1", name = "Bharat Forge & Castings", active = true),
            makeParty(id = "party_2", name = "Dormant Alloys", gstin = "", active = false)
        )

        val bad = PurchaseValidation.validateAndNormalizePurchaseDoc(
            raw = makeDoc(
                id = "",
                docNo = "PO/26-27/001",
                docDate = "20-05-2026",
                deliveryDate = "10-05-2026",
                partyName = "Dormant Alloys",
                gstin = "BADGSTIN",
                tcsPct = 120.0
            ),
            lines = listOf(makeLine(qty = 0.0, rate = -5.0, discPct = 110.0)),
            editingId = null,
            existingDocs = existing,
            parties = parties,
            companyGstin = "24AAKCG2599R1ZP",
            isAdmin = false,
            actorName = "Buyer"
        )
        assertFalse(bad.isValid)
        assertTrue(bad.hardErrors.any { it.contains("already exists") })
        assertTrue(bad.hardErrors.any { it.contains("earlier than the document date") })
        assertTrue(bad.hardErrors.any { it.contains("GSTIN format is invalid") })
        assertTrue(bad.hardErrors.any { it.contains("Order Qty must be greater than 0") })
        assertTrue(bad.hardErrors.any { it.contains("Rate cannot be negative") })
        assertTrue(bad.hardErrors.any { it.contains("Discount %") })
        assertTrue(bad.hardErrors.any { it.contains("TCS %") })

        val soft = PurchaseValidation.validateAndNormalizePurchaseDoc(
            raw = makeDoc(
                id = "po_new",
                docNo = "PO/26-27/099",
                partyName = "Dormant Alloys",
                gstin = "",
                status = "APPROVED"
            ),
            lines = listOf(
                makeLine(id = "ln_1", qty = 100.0, rate = 0.0),
                makeLine(id = "ln_2", qty = 100.0, rate = 600.0)
            ),
            editingId = "po_new",
            existingDocs = existing,
            parties = parties,
            companyGstin = "24AAKCG2599R1ZP",
            isAdmin = false,
            actorName = "Buyer"
        )
        assertTrue(soft.isValid)
        assertTrue(soft.downgradedForMdApproval)
        assertEquals("PENDING", soft.normalized.status)
        assertTrue(soft.softWarnings.any { it.contains("marked Inactive") })
        assertTrue(soft.softWarnings.any { it.contains("Supplier GSTIN is blank") })
        assertTrue(soft.softWarnings.any { it.contains("0.00 rate") })
        assertTrue(soft.softWarnings.any { it.contains("50,000") })
    }

    @Test
    fun restrictsManualPoReceiveToAdminsAndGuardsOverReceipt() {
        val lines = listOf(makeLine(id = "ln_1", qty = 20.0, receiveQty = 5.0))

        val nonAdmin = PurchaseValidation.validateManualPoReceive(lines, mapOf("ln_1" to "20"), isAdmin = false)
        assertFalse(nonAdmin.isValid)
        assertTrue(nonAdmin.hardErrors.first().contains("restricted to Admins"))

        val overRecv = PurchaseValidation.validateManualPoReceive(lines, mapOf("ln_1" to "25"), isAdmin = true)
        assertFalse(overRecv.isValid)
        assertTrue(overRecv.hardErrors.first().contains("cannot exceed Order Qty"))

        val valid = PurchaseValidation.validateManualPoReceive(lines, mapOf("ln_1" to "18.5"), isAdmin = true)
        assertTrue(valid.isValid)
        assertEquals(18.5, valid.updatedLines.first().receiveQty, 0.001)
    }

    @Test
    fun validatesVendorRateContractsAndDuplicateActiveWarnings() {
        val existing = listOf(makeRate(id = "vr_1"))

        val bad = PurchaseValidation.validateVendorRateContract(
            raw = makeRate(id = "", vendorName = "", validFrom = "10-05-2026", validTo = "01-05-2026"),
            contractRateText = "-10",
            scrapPctText = "105",
            editingId = null,
            existingRates = existing
        )
        assertFalse(bad.isValid)
        assertTrue(bad.hardErrors.any { it.contains("Vendor / Job-Worker Name") })
        assertTrue(bad.hardErrors.any { it.contains("non-negative number") })
        assertTrue(bad.hardErrors.any { it.contains("Scrap Allowance %") })
        assertTrue(bad.hardErrors.any { it.contains("earlier than Valid From") })

        val dupWarn = PurchaseValidation.validateVendorRateContract(
            raw = makeRate(
                id = "",
                vendorName = "shreeji machining works",
                processName = "cnc turning",
                itemName = "2\" gate valve body",
                status = "ACTIVE"
            ),
            contractRateText = "150",
            scrapPctText = "2",
            editingId = null,
            existingRates = existing
        )
        assertTrue(dupWarn.isValid)
        assertTrue(dupWarn.softWarnings.any { it.contains("Another ACTIVE contract") })
    }

    @Test
    fun deduplicatesVendorScorecardsCaseInsensitivelyAndTracksActiveFlag() {
        val parties = listOf(makeParty(name = "Apex Castings", gstin = "24AAAAA0000A1Z5", active = false))
        val docs = listOf(makeDoc(docNo = "PO/26-27/1", partyName = "apex castings", status = "COMPLETED", pendingQty = 0.0))

        val cards = Phase3Engines.computeVendorScorecards(parties, docs, emptyList(), emptyList())
        assertEquals(1, cards.size)
        assertEquals("Apex Castings", cards.first().vendorName)
        assertFalse(cards.first().isActive)
        assertEquals(1, cards.first().totalOrders)
        assertEquals(1, cards.first().completedOrders)
    }
}
