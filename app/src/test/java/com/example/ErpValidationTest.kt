package com.example

import com.example.data.DispatchRecord
import com.example.data.ErpValidation
import com.example.data.PartyRecord
import com.example.data.PurchaseDocRecord
import com.example.data.PurchaseLineItem
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertTrue(result.error!!.contains("5300.0"))
        assertTrue(result.error!!.contains("500.0"))
    }

    @Test
    fun breakdownValidationRejectsNegativeAndZeroTotalsAndAllowsExactMatch() {
        val negative = ErpValidation.validateBreakdownWithinLimit(
            parts = listOf("OK Qty" to 400.0, "Rejected Qty" to -10.0),
            maxQty = 500.0
        )
        assertFalse(negative.valid)
        assertTrue(negative.error!!.contains("negative"))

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
        assertEquals("Un-Registered", ErpValidation.sanitizeRegistrationType("Un-Registerd"))
        assertEquals("Composition", ErpValidation.sanitizeRegistrationType("Composition"))
    }
}
