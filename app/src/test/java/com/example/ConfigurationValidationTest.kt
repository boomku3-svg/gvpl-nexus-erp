package com.example

import com.example.data.CompanyInfo
import com.example.data.ConfigMasterRecord
import com.example.data.ConfigurationValidation
import com.example.data.ReferentialIntegrity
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
class ConfigurationValidationTest {

    @Test
    fun companyInfoAllowsOptionalBlanksWithSoftWarnings() {
        val info = CompanyInfo(
            companyName = "Ghanshyam Valves Pvt Ltd",
            contactPerson = "Sureshbhai",
            email = "sales@gevalves.in",
            city = "Ahmedabad",
            pincode = "382430",
            address = "Plot 12 GIDC Kathwada",
            phone = "",
            gstin = "",
            panNo = "",
            bankName = "",
            accountNo = "",
            ifscCode = "",
            deliveryAddress = ""
        )
        val res = ConfigurationValidation.validateCompanyInfo(info)
        assertTrue(res.isValid)
        assertTrue(res.hardErrors.isEmpty())
        assertTrue(res.softWarnings.size >= 3)
    }

    @Test
    fun companyInfoHardBlocksInvalidStatutoryAndContactFields() {
        val info = CompanyInfo(
            companyName = "GVPL",
            contactPerson = "Admin",
            email = "not-an-email",
            city = "Ahmedabad",
            pincode = "12",
            address = "Plot 12 GIDC",
            gstin = "BADGSTIN",
            panNo = "12345",
            ifscCode = "BADIFSC"
        )
        val res = ConfigurationValidation.validateCompanyInfo(info)
        assertFalse(res.isValid)
        assertTrue(res.hardErrors.any { it.contains("GSTIN", ignoreCase = true) })
        assertTrue(res.hardErrors.any { it.contains("PAN", ignoreCase = true) })
        assertTrue(res.hardErrors.any { it.contains("IFSC", ignoreCase = true) })
        assertTrue(res.hardErrors.any { it.contains("Email", ignoreCase = true) })
        assertTrue(res.hardErrors.any { it.contains("Pincode", ignoreCase = true) })
    }

    @Test
    fun canonicalHsnRatesHandlesNormalAndLegacyInvertedRows() {
        val normal = ConfigMasterRecord(masterType = "HSN", numericA = 18.0, numericB = 9.0, numericC = 9.0)
        assertEquals(Triple(18.0, 9.0, 9.0), ConfigurationValidation.canonicalHsnRates(normal))

        val legacy = ConfigMasterRecord(masterType = "HSN", numericA = 9.0, numericB = 9.0, numericC = 18.0)
        assertEquals(Triple(18.0, 9.0, 9.0), ConfigurationValidation.canonicalHsnRates(legacy))
    }

    @Test
    fun hsnAutoSplitsIgstAndRejectsNegative() {
        val ok = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "HSN", code = "84818030", name = "84818030", numericA = 12.0),
            emptyList()
        )
        assertTrue(ok.isValid)
        assertEquals(12.0, ok.normalized.numericA, 0.001)
        assertEquals(6.0, ok.normalized.numericB, 0.001)
        assertEquals(6.0, ok.normalized.numericC, 0.001)

        val bad = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "HSN", code = "84818030", name = "84818030", numericA = -5.0),
            emptyList()
        )
        assertFalse(bad.isValid)
    }

    @Test
    fun transportCanonicalFallbackAndGstinCheck() {
        val legacy = ConfigMasterRecord(masterType = "TRANSPORT", name = "ABC", code = "", refCode = "24ajupc6391h2zv")
        assertEquals("24AJUPC6391H2ZV", ConfigurationValidation.canonicalTransportId(legacy))

        val bad = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "TRANSPORT", name = "ABC", code = "INVALID"),
            emptyList()
        )
        assertFalse(bad.isValid)

        val good = ConfigurationValidation.validateAndNormalizeConfigMaster(legacy, emptyList())
        assertTrue(good.isValid)
        assertEquals("24AJUPC6391H2ZV", good.normalized.code)
        assertEquals("24AJUPC6391H2ZV", good.normalized.refCode)
    }

    @Test
    fun singleDefaultExclusivityScopedByCategoryAndEntryType() {
        val existing = listOf(
            ConfigMasterRecord(id = "trm_po", masterType = "TERMS", name = "PO 1", category = "Purchase Order", flagA = true, details = "Clause"),
            ConfigMasterRecord(id = "trm_so", masterType = "TERMS", name = "SO 1", category = "Sales Order", flagA = true, details = "Clause"),
            ConfigMasterRecord(id = "tc_pur", masterType = "TAX_CLASS", name = "Pur 1", entryType = "Purchase", ledgerName = "Pur Ac", flagA = true),
            ConfigMasterRecord(id = "tc_sal", masterType = "TAX_CLASS", name = "Sal 1", entryType = "Sales", ledgerName = "Sal Ac", flagA = true)
        )

        val trmRes = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "TERMS", name = "PO 2", category = "Purchase Order", flagA = true, details = "New"),
            existing
        )
        assertTrue(trmRes.isValid)
        assertEquals(listOf("trm_po"), trmRes.defaultIdsToClear)

        val tcRes = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "TAX_CLASS", code = "GST", name = "Pur 2", entryType = "Purchase", ledgerName = "Pur Ac", flagA = true),
            existing
        )
        assertTrue(tcRes.isValid)
        assertEquals(listOf("tc_pur"), tcRes.defaultIdsToClear)
    }

    @Test
    fun circularGroupParentBlocked() {
        val groups = listOf(
            ConfigMasterRecord(id = "g1", masterType = "GROUP", name = "Assets", parentGroup = ""),
            ConfigMasterRecord(id = "g2", masterType = "GROUP", name = "Current Assets", parentGroup = "Assets"),
            ConfigMasterRecord(id = "g3", masterType = "GROUP", name = "Bank Accounts", parentGroup = "Current Assets")
        )
        assertTrue(ConfigurationValidation.hasCircularGroupParent("g1", "Assets", "Assets", groups))
        assertTrue(ConfigurationValidation.hasCircularGroupParent("g1", "Assets", "Bank Accounts", groups))
        assertFalse(ConfigurationValidation.hasCircularGroupParent("g3", "Bank Accounts", "Assets", groups))

        val res = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(id = "g1", masterType = "GROUP", name = "Assets", parentGroup = "Bank Accounts"),
            groups
        )
        assertFalse(res.isValid)
    }

    @Test
    fun currencyBatchRejectsNegativeAndNaN() {
        val usd = ConfigMasterRecord(id = "cfg_cur_usd", masterType = "CURRENCY", code = "USD", name = "US Dollar")
        assertNull(ConfigurationValidation.validateCurrencyBatch(listOf(Triple(usd.id, usd, 84.5))))
        assertNotNull(ConfigurationValidation.validateCurrencyBatch(listOf(Triple(usd.id, usd, -1.0))))
        assertNotNull(ConfigurationValidation.validateCurrencyBatch(listOf(Triple(usd.id, usd, Double.NaN))))
    }

    @Test
    fun referentialIntegrityBlocksParentGroupAndLinkedTaxOrExpense() {
        val cfg = listOf(
            ConfigMasterRecord(id = "g_parent", masterType = "GROUP", name = "Current Assets"),
            ConfigMasterRecord(id = "g_child", masterType = "GROUP", name = "Cash-in-Hand", parentGroup = "Current Assets"),
            ConfigMasterRecord(id = "tax_cgst", masterType = "TAX", name = "CGST", entryType = "Purchase"),
            ConfigMasterRecord(id = "exp_fr", masterType = "EXPENSE", name = "Freight", entryType = "Purchase"),
            ConfigMasterRecord(id = "tc_1", masterType = "TAX_CLASS", name = "Local GST", entryType = "Purchase", taxNames = "CGST, SGST", expenseNames = "Freight")
        )
        val snap = WorkspaceIntegritySnapshot(configMasters = cfg)

        assertEquals(1, ReferentialIntegrity.findLinkedRecordsForMaster("config_masters", "g_parent", snap).second.size)
        assertEquals(1, ReferentialIntegrity.findLinkedRecordsForMaster("config_masters", "tax_cgst", snap).second.size)
        assertEquals(1, ReferentialIntegrity.findLinkedRecordsForMaster("config_masters", "exp_fr", snap).second.size)
        assertEquals(0, ReferentialIntegrity.findLinkedRecordsForMaster("config_masters", "g_child", snap).second.size)
    }

    @Test
    fun expensePercentageBoundsAndCompanyInfoGstinPanMismatchValidated() {
        val overPct = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(
                masterType = "EXPENSE",
                name = "Handling Fee",
                entryType = "Sales",
                calcType = "Percentage",
                ledgerName = "Handling Charges",
                numericA = 1.0,
                numericB = 120.0
            ),
            emptyList()
        )
        assertFalse(overPct.isValid)
        assertTrue(overPct.hardErrors.any { it.contains("between 0 and 100", ignoreCase = true) })

        val mismatchCompany = ConfigurationValidation.validateCompanyInfo(
            CompanyInfo(
                companyName = "Ghanshyam Valves Pvt Ltd",
                contactPerson = "Sureshbhai",
                email = "sales@gevalves.in",
                city = "Ahmedabad",
                pincode = "382430",
                address = "Plot 12 GIDC Kathwada",
                gstin = "24AAKCG2599R1ZN",
                panNo = "BBBBB1234Z"
            )
        )
        assertTrue(mismatchCompany.isValid)
        assertTrue(mismatchCompany.softWarnings.any { it.contains("PAN", ignoreCase = true) })
    }

    @Test
    fun testTypeRejectsNonFiniteSamplingQuantities() {
        val nanA = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "UT", name = "Ultrasonic", numericA = Double.NaN),
            emptyList()
        )
        assertFalse(nanA.isValid)
        val infB = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "RT", name = "Radiography", numericB = Double.POSITIVE_INFINITY),
            emptyList()
        )
        assertFalse(infB.isValid)
        val negInfC = ConfigurationValidation.validateAndNormalizeConfigMaster(
            ConfigMasterRecord(masterType = "TEST_TYPE", code = "PT", name = "Penetrant", numericC = Double.NEGATIVE_INFINITY),
            emptyList()
        )
        assertFalse(negInfC.isValid)
    }
}
