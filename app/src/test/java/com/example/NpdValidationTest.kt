package com.example

import com.example.data.ConfigMasterRecord
import com.example.data.ItemRecord
import com.example.data.NpdQueueBucket
import com.example.data.NpdValidation
import com.example.data.PrcRecord
import com.example.data.PurchaseDocRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesLineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NpdValidationTest {
    private val adminRbac = NpdValidation.buildRbacCapabilities(
        isAdmin = true,
        canApproveNpd = false,
        canModifyNpd = false,
        canWriteSales = false,
        canWriteProduction = false,
        canWritePurchase = false
    )

    private val approverRbac = NpdValidation.buildRbacCapabilities(
        isAdmin = false,
        canApproveNpd = true,
        canModifyNpd = false,
        canWriteSales = true,
        canWriteProduction = true,
        canWritePurchase = true
    )

    private val viewerRbac = NpdValidation.buildRbacCapabilities(
        isAdmin = false,
        canApproveNpd = false,
        canModifyNpd = false,
        canWriteSales = false,
        canWriteProduction = false,
        canWritePurchase = false
    )

    private fun enquiry(
        id: String = "enq-1",
        docNo: String = "SE/26-27/001",
        feasibleStatus: String = "PENDING",
        status: String = "PENDING"
    ) = SalesDocRecord(
        id = id,
        docType = "ENQUIRY",
        docNo = docNo,
        docDate = "10-04-2026",
        customerName = "Apex Valves",
        feasibleStatus = feasibleStatus,
        status = status
    )

    private fun line(
        itemId: String = "item-1",
        itemName: String = "Gate Valve 2\"",
        qty: Double = 2.5,
        toolCost: Double = 5000.0,
        leadDays: Double = 14.0,
        feasibility: String = "PENDING"
    ) = SalesLineItem(
        itemId = itemId,
        itemName = itemName,
        qty = qty,
        toolCost = toolCost,
        estLeadTimeDays = leadDays,
        feasibilityStatus = feasibility
    )

    @Test
    fun escapeAndFormatPreserveDecimalsAndPreventXss() {
        assertEquals("&lt;b&gt;&quot;A&amp;B&quot;&lt;/b&gt;", NpdValidation.escapeHtml("<b>\"A&B\"</b>"))
        assertEquals("2.5", NpdValidation.formatQty(2.5))
        assertEquals("10", NpdValidation.formatQty(10.0))
        assertEquals("1.255", NpdValidation.formatQty(1.255))
    }

    @Test
    fun queueClassificationExcludesCancelled() {
        assertEquals(NpdQueueBucket.PENDING, NpdValidation.classifyEnquiryQueue(enquiry()))
        assertEquals(NpdQueueBucket.ACCEPTED, NpdValidation.classifyEnquiryQueue(enquiry(feasibleStatus = "FEASIBLE")))
        assertEquals(NpdQueueBucket.REJECTED, NpdValidation.classifyEnquiryQueue(enquiry(feasibleStatus = "NOT_FEASIBLE")))
        assertEquals(NpdQueueBucket.REJECTED, NpdValidation.classifyEnquiryQueue(enquiry(status = "REGRETTED")))
        assertEquals(
            NpdQueueBucket.CANCELLED,
            NpdValidation.classifyEnquiryQueue(enquiry(feasibleStatus = "FEASIBLE", status = "CANCELLED"))
        )
    }

    @Test
    fun nfReasonSequenceAndValidation() {
        val masters = listOf(
            ConfigMasterRecord(id = "c1", masterType = "NON_FEASIBILITY_REASON", code = "NF - 004", name = "No machine", status = "ACTIVE")
        )
        assertEquals("NF - 005", NpdValidation.nextNfReasonCode(masters))
        assertFalse(NpdValidation.validateNfReasonSave("NF - 005", "Die missing", masters, viewerRbac).valid)
        assertFalse(NpdValidation.validateNfReasonSave("NF - 004", "Unique name", masters, approverRbac).valid)
        assertFalse(NpdValidation.validateNfReasonSave("NF - 005", "no machine", masters, approverRbac).valid)
        assertTrue(NpdValidation.validateNfReasonSave("NF - 005", "Die missing", masters, approverRbac).valid)
    }

    @Test
    fun newEnquiryItemMatchingDeduplicatesById() {
        val items = listOf(
            ItemRecord(id = "item-1", itemName = "Gate Valve 2\"", enquiryStatus = "NEW_ENQUIRY"),
            ItemRecord(id = "item-2", itemName = "Ball Valve 1\"", enquiryStatus = "EXISTING")
        )
        val lines = listOf(line("item-1"), line("item-1"), line("item-2", "Ball Valve 1\""))
        val matched = NpdValidation.findMatchingNewEnquiryItems(lines, items)
        assertEquals(1, matched.size)
        assertEquals("item-1", matched.first().id)
    }

    @Test
    fun approveValidationHandlesCostingAndPartialWarnings() {
        val enq = enquiry()
        assertFalse(NpdValidation.validateApproveDecision(enq, listOf(line()), rbac = viewerRbac).valid)
        assertFalse(NpdValidation.validateApproveDecision(enq, listOf(line(toolCost = -10.0)), rbac = approverRbac).valid)
        assertFalse(NpdValidation.validateApproveDecision(enq, listOf(line(leadDays = -2.0)), rbac = approverRbac).valid)
        assertFalse(NpdValidation.validateApproveDecision(enq, listOf(line(feasibility = "NOT_FEASIBLE")), rbac = approverRbac).valid)
        val partial = NpdValidation.validateApproveDecision(
            enq,
            listOf(line(feasibility = "FEASIBLE"), line("item-2", "Check Valve", feasibility = "NOT_FEASIBLE")),
            rbac = approverRbac
        )
        assertTrue(partial.valid)
        assertEquals(1, partial.warnings.size)
    }

    @Test
    fun rejectAndReopenEnforceDownstreamLocksAndAdminOverride() {
        val enq = enquiry(feasibleStatus = "FEASIBLE")
        val qt = SalesDocRecord(id = "qt-1", docType = "QUOTATION", docNo = "QT/26-27/001", sourceDocId = "enq-1", status = "PENDING")
        assertFalse(NpdValidation.validateRejectDecision(enq, " ", emptyList(), emptyList(), rbac = approverRbac).valid)
        assertFalse(NpdValidation.validateRejectDecision(enq, "NF-001", listOf(qt), emptyList(), rbac = approverRbac).valid)
        assertFalse(NpdValidation.validateRejectDecision(enq, "NF-001", listOf(qt), emptyList(), rbac = adminRbac).valid)
        assertTrue(NpdValidation.validateRejectDecision(enq, "NF-001", listOf(qt), emptyList(), overrideReason = "Spec withdrawn", rbac = adminRbac).valid)

        val rejected = enquiry(feasibleStatus = "NOT_FEASIBLE", status = "REGRETTED")
        assertFalse(NpdValidation.validateReopenDecision(rejected, "Drawing R2", approverRbac).valid)
        assertFalse(NpdValidation.validateReopenDecision(rejected, "no", adminRbac).valid)
        assertTrue(NpdValidation.validateReopenDecision(rejected, "Drawing R2 received", adminRbac).valid)
    }

    @Test
    fun handoffGuardsBlockDuplicatesAndLinkDocs() {
        val enq = enquiry(feasibleStatus = "FEASIBLE")
        val qt = SalesDocRecord(id = "qt-1", docType = "QUOTATION", docNo = "QT/26-27/001", sourceDocId = "enq-1", status = "PENDING")
        val prc = PrcRecord(id = "p1", prcNo = "PRC/26-27/001", soNo = "SE/26-27/001", productName = "Gate Valve 2\"", mfgRoute = "NPD", status = "PLANNING")
        val indent = PurchaseDocRecord(
            id = "ind-1",
            docType = "INDENT",
            docNo = "IND/26-27/001",
            itemName = "Gate Valve 2\"",
            lineItemsText = "Gate Valve 2\" x 2",
            status = "PENDING",
            remark = "NPD Sample material indent for SE/26-27/001"
        )

        val links = NpdValidation.findEnquiryLinkedDocs(enq, listOf(enq, qt), listOf(prc), listOf(indent))
        assertEquals("QT/26-27/001", links.activeQuotation?.docNo)
        assertEquals(1, links.activeSamplePrcs.size)
        assertEquals(1, links.activeIndents.size)

        assertFalse(NpdValidation.validateQuotationHandoff(enq, listOf(qt), approverRbac).valid)
        assertFalse(NpdValidation.validateSamplePrcHandoff(enq, "Gate Valve 2\"", 2.0, listOf(prc), approverRbac).valid)
        assertFalse(NpdValidation.validateIndentHandoff(enq, "Gate Valve 2\"", 2.0, listOf(indent), approverRbac).valid)
        assertTrue(NpdValidation.validateSamplePrcHandoff(enq, "Globe Valve 3\"", 1.0, listOf(prc), approverRbac).valid)
    }
}
