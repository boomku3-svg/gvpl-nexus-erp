package com.example

import com.example.data.AccountValidation
import com.example.data.GvplAccountCatalog
import com.example.data.PartyContactItem
import com.example.data.PartyGstBranchItem
import com.example.data.PartyRecord
import com.example.data.VendorProcessRateItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountValidationTest {

    private fun computeValidGstin(prefix14: String): String {
        val chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        var sum = 0
        for (i in 0 until 14) {
            val codePoint = chars.indexOf(prefix14[i])
            val factor = if (i % 2 == 0) 1 else 2
            val product = codePoint * factor
            sum += (product / 36) + (product % 36)
        }
        return prefix14 + chars[(36 - (sum % 36)) % 36]
    }

    private val validGstin1 = computeValidGstin("24AAKCG2599R1Z")
    private val validGstin2 = computeValidGstin("27AABCU9603R1Z")
    private val badChecksumGstin =
        validGstin1.substring(0, 14) + if (validGstin1[14] == '0') '1' else '0'

    private fun sampleParty(
        id: String = "p_1",
        partyType: String = "CUSTOMER",
        partyCode: String = "",
        companyName: String = "Alpha Valves Pvt Ltd",
        salesExecutive: String = "Sales Head",
        contactPerson: String = "Ramesh Patel",
        mobile: String = "9876543210",
        whatsapp: String = "9876543210",
        email: String = "info@alphavalves.in",
        gstin: String = validGstin1,
        pan: String = "AAKCG2599R",
        creditDays: Int = 30,
        registrationType: String = "Registered",
        distanceKm: Double = 15.0,
        state: String = "Gujarat",
        city: String = "Ahmedabad",
        pincode: String = "382430",
        address: String = "Plot 12, GIDC Kathwada",
        ledgerGroup: String = "Sundry Debtors",
        active: Boolean = true
    ) = PartyRecord(
        id = id,
        partyType = partyType,
        partyCode = partyCode,
        companyName = companyName,
        salesExecutive = salesExecutive,
        contactPerson = contactPerson,
        mobile = mobile,
        whatsapp = whatsapp,
        email = email,
        gstin = gstin,
        pan = pan,
        creditDays = creditDays,
        registrationType = registrationType,
        distanceKm = distanceKm,
        state = state,
        city = city,
        pincode = pincode,
        address = address,
        ledgerGroup = ledgerGroup,
        active = active
    )

    @Test
    fun normalizeRegistrationTypeAndGstinRequirementMatchSpec() {
        assertEquals("Registered", AccountValidation.normalizeRegistrationType("Registerd"))
        assertEquals("Registered", AccountValidation.normalizeRegistrationType(""))
        assertEquals("Unregistered", AccountValidation.normalizeRegistrationType("Un-Registerd"))
        assertEquals("Unregistered", AccountValidation.normalizeRegistrationType("Un-Registered"))
        assertEquals("UIN Holder", AccountValidation.normalizeRegistrationType("UIN"))
        assertEquals("Overseas", AccountValidation.normalizeRegistrationType("Overseas"))
        assertEquals("Export", AccountValidation.normalizeRegistrationType("Export"))

        assertTrue(AccountValidation.isGstinRequired("Registered"))
        assertTrue(AccountValidation.isGstinRequired("Composition"))
        assertTrue(AccountValidation.isGstinRequired("SEZ"))
        assertTrue(AccountValidation.isGstinRequired("UIN Holder"))
        assertFalse(AccountValidation.isGstinRequired("Unregistered"))
        assertFalse(AccountValidation.isGstinRequired("Export"))
        assertFalse(AccountValidation.isGstinRequired("Overseas"))
    }

    @Test
    fun validateAndNormalizePartyAcceptsValidPartyAndFlagsBadFormatsAndWarnings() {
        assertTrue(GvplAccountCatalog.verifyGstinChecksum(validGstin1))
        val ok = AccountValidation.validateAndNormalizeParty(sampleParty(), emptyList())
        assertTrue(ok.isValid)
        assertTrue(ok.hardErrors.isEmpty())
        assertTrue(ok.softWarnings.isEmpty())

        val bad = AccountValidation.validateAndNormalizeParty(
            raw = sampleParty(
                gstin = "",
                pan = "BADPAN",
                email = "not-an-email",
                mobile = "123",
                pincode = "12",
                creditDays = -5,
                distanceKm = Double.NaN
            ),
            existingParties = emptyList(),
            creditDaysText = "-5",
            distanceKmText = "abc"
        )
        assertFalse(bad.isValid)
        assertTrue(bad.hardErrors.any { it.contains("GSTIN is required", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("PAN format", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Email", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Mobile", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Pincode", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Credit Days", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Distance", ignoreCase = true) })

        val warn = AccountValidation.validateAndNormalizeParty(
            raw = sampleParty(
                gstin = badChecksumGstin,
                pan = "BBBBB1234Z",
                contactPerson = "",
                email = "",
                city = ""
            ),
            existingParties = emptyList()
        )
        assertTrue(warn.isValid)
        assertTrue(warn.softWarnings.any { it.contains("check digit", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("does not match the PAN embedded", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("Contact Person is blank", ignoreCase = true) })
    }

    @Test
    fun duplicateChecksBlockCollisionsAndIgnoreSelf() {
        val existing = listOf(
            sampleParty(id = "p_existing", partyType = "CUSTOMER", partyCode = "C-01", companyName = "Hawa Engineers")
        )
        val dup = AccountValidation.validateAndNormalizeParty(
            raw = sampleParty(id = "p_new", partyType = "CUSTOMER", partyCode = "c-01", companyName = "hawa engineers"),
            existingParties = existing
        )
        assertFalse(dup.isValid)
        assertTrue(dup.hardErrors.any { it.contains("Duplicate CUSTOMER account", ignoreCase = true) })
        assertTrue(dup.hardErrors.any { it.contains("Duplicate Party Code", ignoreCase = true) })

        val self = AccountValidation.validateAndNormalizeParty(
            raw = sampleParty(id = "p_existing", partyType = "CUSTOMER", partyCode = "c-01", companyName = "hawa engineers"),
            existingParties = existing
        )
        assertTrue(self.isValid)
    }

    @Test
    fun leadConversionUpdatesLedgerGroupActiveAndBlocksDuplicateCustomer() {
        val lead = sampleParty(
            id = "lead_1",
            partyType = "LEAD",
            companyName = "New Valve Lead",
            ledgerGroup = "Sundry Creditors",
            active = false
        )
        val ok = AccountValidation.validateLeadConversion(lead, listOf(lead))
        assertTrue(ok.isValid)
        assertEquals("CUSTOMER", ok.normalized.partyType)
        assertEquals("Sundry Debtors", ok.normalized.ledgerGroup)
        assertTrue(ok.normalized.active)

        val dupCust = sampleParty(id = "cust_1", partyType = "CUSTOMER", companyName = "New Valve Lead")
        val blocked = AccountValidation.validateLeadConversion(lead, listOf(lead, dupCust))
        assertFalse(blocked.isValid)
        assertTrue(blocked.hardErrors.any { it.contains("already exists", ignoreCase = true) })
    }

    @Test
    fun subModalValidationsCoverContactsGstBranchesProcessesAndSettings() {
        // Contacts
        assertFalse(AccountValidation.validateContactToAdd(PartyContactItem(name = ""), emptyList()).isValid)
        assertFalse(
            AccountValidation.validateContactToAdd(
                PartyContactItem(name = "Raj", mobile = "123", email = "bad"),
                emptyList()
            ).isValid
        )
        val existingContacts = listOf(PartyContactItem(name = "Raj", designation = "PM", mobile = "9876543210"))
        assertFalse(
            AccountValidation.validateContactToAdd(
                PartyContactItem(name = "raj", mobile = "9876543210"),
                existingContacts
            ).isValid
        )
        assertTrue(
            AccountValidation.validateContactToAdd(
                PartyContactItem(name = "Kiran", mobile = "9876501234", email = "kiran@gvpl.in"),
                existingContacts
            ).isValid
        )

        // GST Branches
        assertTrue(
            AccountValidation.validateGstBranchToAdd(
                PartyGstBranchItem(gstin = "", deliveryAddress = "Warehouse B", pincode = "395003"),
                emptyList(),
                validGstin1
            ).isValid
        )
        assertFalse(
            AccountValidation.validateGstBranchToAdd(
                PartyGstBranchItem(gstin = validGstin1, deliveryAddress = "HQ"),
                emptyList(),
                validGstin1
            ).isValid
        )
        assertFalse(
            AccountValidation.validateGstBranchToAdd(
                PartyGstBranchItem(gstin = validGstin2, deliveryAddress = "Unit 2"),
                listOf(PartyGstBranchItem(gstin = validGstin2)),
                validGstin1
            ).isValid
        )
        assertFalse(
            AccountValidation.validateGstBranchToAdd(
                PartyGstBranchItem(gstin = "INVALID", deliveryAddress = "Unit 2", pincode = "12"),
                emptyList(),
                validGstin1
            ).isValid
        )

        // Vendor Processes
        val existingProcs = listOf(VendorProcessRateItem(processName = "CNC Turning", ratePerUnit = "45"))
        assertFalse(AccountValidation.validateVendorProcessToAdd(VendorProcessRateItem(processName = ""), existingProcs).isValid)
        assertFalse(
            AccountValidation.validateVendorProcessToAdd(VendorProcessRateItem(processName = "cnc turning"), existingProcs).isValid
        )
        assertFalse(
            AccountValidation.validateVendorProcessToAdd(
                VendorProcessRateItem(processName = "Shot Blasting", ratePerUnit = "-5"),
                existingProcs
            ).isValid
        )
        assertFalse(
            AccountValidation.validateVendorProcessToAdd(
                VendorProcessRateItem(processName = "Shot Blasting", ratePerUnit = "abc"),
                existingProcs
            ).isValid
        )
        assertTrue(
            AccountValidation.validateVendorProcessToAdd(
                VendorProcessRateItem(processName = "Shot Blasting", ratePerUnit = "12.5"),
                existingProcs
            ).isValid
        )

        // Party Settings
        val (blankGrp, _, _) = AccountValidation.validatePartySettings("", false, "", false, "")
        assertFalse(blankGrp.isValid)
        val (badTds, _, _) = AccountValidation.validatePartySettings("Sundry Creditors", true, "", false, "")
        assertFalse(badTds.isValid)
        val (outRange, _, _) = AccountValidation.validatePartySettings("Sundry Creditors", true, "abc", true, "105")
        assertFalse(outRange.isValid)
        val (okSettings, tds, tcs) = AccountValidation.validatePartySettings("Sundry Creditors", true, "2", false, "999")
        assertTrue(okSettings.isValid)
        assertEquals(2.0, tds, 0.001)
        assertEquals(0.0, tcs, 0.001)
    }

    @Test
    fun mobileOnlyContactDuplicateAndNonFiniteDistanceHandledSafely() {
        val existing = listOf(PartyContactItem(name = "", mobile = "9876543210"))
        val dupMobileOnly = AccountValidation.validateContactToAdd(
            PartyContactItem(name = "", mobile = "9876543210"),
            existing
        )
        assertFalse(dupMobileOnly.isValid)
        assertTrue(dupMobileOnly.hardErrors.any { it.contains("already added", ignoreCase = true) })

        val infDistance = AccountValidation.validateAndNormalizeParty(
            raw = sampleParty(distanceKm = Double.POSITIVE_INFINITY),
            existingParties = emptyList(),
            distanceKmText = "Infinity"
        )
        assertFalse(infDistance.isValid)
        assertTrue(infDistance.hardErrors.any { it.contains("Distance", ignoreCase = true) })
    }

    @Test
    fun emptyCreditDaysAndDistanceTextResetToZero() {
        val cleared = AccountValidation.validateAndNormalizeParty(
            raw = sampleParty(creditDays = 45, distanceKm = 180.5),
            existingParties = emptyList(),
            creditDaysText = "",
            distanceKmText = "   "
        )
        assertTrue(cleared.isValid)
        assertEquals(0, cleared.normalized.creditDays)
        assertEquals(0.0, cleared.normalized.distanceKm, 0.0001)
    }
}
