package com.example

import com.example.data.DispatchRecord
import com.example.data.ErpDiagnostics
import com.example.data.ErpValidation
import com.example.data.ItemCountersSync
import com.example.data.ItemRecord
import com.example.data.PartyRecord
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.QcRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import com.example.data.StoreTxnRecord
import com.example.data.WorkspaceIntegritySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ErpValidationTest {

    @Test
    fun breakdownValidationRejectsGrnOverInspectionLike5000In500Grn() {
        val result = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf(
                "OK Qty" to 5000.0,
                "Rejected Qty" to 100.0,
                "Short Qty" to 200.0
            ),
            maxQty = 500.0,
            docLabel = "GRN Qty"
        )
        assertFalse(result.valid)
        assertNotNull(result.error)
        assertTrue(result.error?.contains("5300.0") == true)
        assertTrue(result.error?.contains("500.0") == true)
    }

    @Test
    fun breakdownValidationRejectsNegativeAndZeroTotalsAndAllowsExactMatch() {
        val negative = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf("OK Qty" to 400.0, "Rejected Qty" to -10.0),
            maxQty = 500.0
        )
        assertFalse(negative.valid)
        assertTrue(negative.error?.contains("negative") == true)

        val zero = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf("OK Qty" to 0.0, "Rejected Qty" to 0.0, "Short Qty" to 0.0),
            maxQty = 500.0
        )
        assertFalse(zero.valid)

        val valid = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf("OK Qty" to 470.0, "Rejected Qty" to 20.0, "Short Qty" to 10.0),
            maxQty = 500.0
        )
        assertTrue(valid.valid)
        assertNull(valid.error)
        assertEquals(500.0, valid.sum, 0.001)
        assertEquals(0.0, valid.remaining, 0.001)
    }

    @Test
    fun singleQtyAndGrnPoAndDeliveryChallanCapsEnforced() {
        assertNotNull(ErpValidation.validateSingleQtyWithinCap(0.0, 100.0))
        assertNotNull(ErpValidation.validateSingleQtyWithinCap(120.0, 100.0))
        assertNull(ErpValidation.validateSingleQtyWithinCap(100.0, 100.0))

        val po = PurchaseDocRecord(id = "po-1", docNo = "PO/26-27/1", orderQty = 500.0, receiveQty = 200.0, pendingQty = 300.0, status = "PARTIAL")
        val poLines = listOf(PurchaseLineItem(itemName = "25MM BODY A105", qty = 500.0, receiveQty = 200.0))
        assertNotNull(ErpValidation.validateGrnAgainstPo(listOf("25MM BODY A105" to 350.0), po, poLines))
        assertNull(ErpValidation.validateGrnAgainstPo(listOf("25MM BODY A105" to 300.0), po, poLines))

        val so = SalesDocRecord(id = "so-1", docNo = "SO/26-27/1", status = "APPROVED")
        val soLines = listOf(SalesLineItem(itemName = "15MM GATE VALVE", qty = 100.0, price = 1000.0))
        val prevDc = listOf(
            DispatchRecord(
                id = "dc-1",
                dispatchNo = "DC/26-27/1",
                soNo = "SO/26-27/1",
                productName = "15MM GATE VALVE",
                totalQty = 60.0,
                status = "DISPATCHED"
            )
        )
        val alreadyDispatched = ErpValidation.computeAlreadyDispatchedForSo("SO/26-27/1", prevDc)
        assertNotNull(ErpValidation.validateDeliveryChallanAgainstSo(listOf("15MM GATE VALVE" to 50.0), so, soLines, alreadyDispatched))
        assertNull(ErpValidation.validateDeliveryChallanAgainstSo(listOf("15MM GATE VALVE" to 40.0), so, soLines, alreadyDispatched))
    }

    @Test
    fun partyTaxDefaultsAndRegistrationTypoSanitizerWorkCorrectly() {
        val supplier = PartyRecord(
            id = "p-1",
            partyType = "SUPPLIER",
            companyName = "Neon Technocast",
            ledgerGroup = "",
            tdsApplicable = true,
            tdsPercent = 2.0,
            tcsApplicable = false,
            tcsPercent = 1.0
        )
        val defaults = ErpValidation.resolvePartyTaxDefaults(supplier)
        assertEquals("Sundry Creditors", defaults.ledgerGroup)
        assertTrue(defaults.tdsApplicable)
        assertEquals(2.0, defaults.tdsPercent, 0.001)
        assertFalse(defaults.tcsApplicable)
        assertEquals(0.0, defaults.tcsPercent, 0.001)

        val customer = PartyRecord(
            id = "p-2",
            partyType = "CUSTOMER",
            companyName = "Hawa Engineers",
            ledgerGroup = "Sundry Debtors",
            tdsApplicable = false,
            tdsPercent = 0.0,
            tcsApplicable = true,
            tcsPercent = 0.1
        )
        val custDefaults = ErpValidation.resolvePartyTaxDefaults(customer)
        assertEquals("Sundry Debtors", custDefaults.ledgerGroup)
        assertTrue(custDefaults.tcsApplicable)
        assertEquals(0.1, custDefaults.tcsPercent, 0.001)

        assertEquals("Registered", ErpValidation.sanitizeRegistrationType("Registerd"))
        assertEquals("Unregistered", ErpValidation.sanitizeRegistrationType("Un-Registerd"))
        assertEquals("Composition", ErpValidation.sanitizeRegistrationType("Composition"))
    }

    @Test
    fun authoritativeStockRecalculationRespectsQuarantineAndResetsDeletedPhantomStock() {
        val txns = listOf(
            StoreTxnRecord(
                id = "grn-q",
                txnType = "GRN",
                docNo = "GRN/26-27/1",
                itemName = "15MM BODY A105",
                qty = 500.0,
                acceptedQty = 0.0,
                status = "PENDING"
            ),
            StoreTxnRecord(
                id = "grn-v",
                txnType = "GRN",
                docNo = "GRN/26-27/2",
                itemName = "15MM BODY A105",
                qty = 500.0,
                acceptedQty = 480.0,
                status = "VERIFIED"
            ),
            StoreTxnRecord(
                id = "iss-1",
                txnType = "RM_ISSUE",
                docNo = "ISS/26-27/1",
                itemName = "15MM BODY A105",
                qty = 100.0,
                returnQty = 20.0,
                status = "COMPLETED"
            ),
            StoreTxnRecord(
                id = "adj-1",
                txnType = "STOCK_ADJUSTMENT",
                docNo = "ADJ/26-27/1",
                itemName = "15MM BODY A105",
                qty = 10.0,
                status = "COMPLETED"
            )
        )
        val qcs = listOf(
            QcRecord(
                id = "fir-1",
                qcModule = "FINAL_INSPECTION",
                testCategory = "FINAL_INSPECTION",
                subStatus = "COMPLETED",
                productName = "15MM GATE VALVE",
                acceptedQty = 25.0
            )
        )
        val dcs = listOf(
            DispatchRecord(
                id = "dc-1",
                recordType = "DELIVERY_CHALLAN",
                status = "DISPATCHED",
                productName = "15MM GATE VALVE",
                totalQty = 10.0
            )
        )

        val stockMap = ItemCountersSync.computeExpectedStockByItem(txns, qcs, dcs)
        assertEquals(410.0, stockMap["15mm body a105"] ?: 0.0, 0.001)
        assertEquals(15.0, stockMap["15mm gate valve"] ?: 0.0, 0.001)

        // When all store entries are deleted, ErpDiagnostics must flag phantom stock (e.g. 1081.0) and patch to 0.0
        val emptyMap = ItemCountersSync.computeExpectedStockByItem(emptyList(), emptyList(), emptyList())
        assertEquals(0.0, emptyMap["25mm round bar"] ?: 0.0, 0.001)

        val issues = ErpDiagnostics.scanErpHealth(
            WorkspaceIntegritySnapshot(
                items = listOf(
                    ItemRecord(
                        id = "item-phantom",
                        itemCode = "RM-1081",
                        itemName = "25MM ROUND BAR",
                        uom = "NOS",
                        stockQty = 1081.0
                    )
                )
            )
        )
        val drift = issues.firstOrNull { it.id == "stock-drift-item-phantom" }
        assertNotNull(drift)
        assertTrue(drift!!.autoFixable)
        assertEquals(0.0, drift.patches.first().fields["stockQty"] as Double, 0.001)
    }

    @Test
    fun payloadSizeGuardRejectsOversizedJsonAndImagesWithoutTruncating() {
        val hugeLines = (1..250).map { idx ->
            PurchaseLineItem(
                id = "ln_$idx",
                itemName = "Custom Stainless Steel Valve Body Component Number $idx",
                qty = 10.0,
                rate = 250.0,
                remark = "Material heat certification required per EN 10204 3.1 batch"
            )
        }
        val fullJson = com.example.data.GvplPurchaseCatalog.serializePurchaseLineItems(hugeLines)
        assertTrue(fullJson.length > 16000)
        assertTrue(fullJson.endsWith("]"))

        val poErr = ErpValidation.validatePayloadFieldSizes("purchase_orders", mapOf("lineItemsText" to fullJson))
        assertNotNull(poErr)
        assertTrue(poErr!!.contains("too large", ignoreCase = true))

        val prcErr = ErpValidation.validatePayloadFieldSizes("prcs", mapOf("requiredMaterialsJson" to "a".repeat(24001)))
        assertNotNull(prcErr)
        assertTrue(prcErr!!.contains("too large", ignoreCase = true))

        val qaErr = ErpValidation.validatePayloadFieldSizes("qa_compliance_records", mapOf("photoProofDataUrl" to "data:image/jpeg;base64," + "A".repeat(150000)))
        assertNotNull(qaErr)
        assertTrue(qaErr!!.contains("too large", ignoreCase = true))
    }
}
