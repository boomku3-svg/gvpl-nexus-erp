package com.example

import com.example.data.BomDefinitionRecord
import com.example.data.ConfigMasterRecord
import com.example.data.ItemRecord
import com.example.data.ItemValidation
import com.example.data.PrcRecord
import com.example.data.StoreTxnRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ItemValidationTest {

    private fun sampleItem(
        id: String = "item_1",
        itemType: String = "FINISH_GOODS",
        itemCode: String = "FG-101",
        itemName: String = "Gate Valve 2 Inch #800",
        category: String = "Gate Valve",
        groupName: String = "GV-2-800",
        materialGrade: String = "A105",
        uom: String = "NOS",
        hsnCode: String = "84818030",
        gstPercent: Double = 18.0,
        price: Double = 4500.0,
        weightKg: Double = 8.5,
        minStockQty: Double = 10.0,
        stockQty: Double = 25.0,
        mfgStatus: String = "Regular",
        makeBrand: String = "GVPL",
        packingType: String = "Wooden Box",
        bomSummary: String = "",
        demandQty: Double = 0.0
    ) = ItemRecord(
        id = id,
        itemType = itemType,
        itemCode = itemCode,
        itemName = itemName,
        category = category,
        groupName = groupName,
        materialGrade = materialGrade,
        uom = uom,
        hsnCode = hsnCode,
        gstPercent = gstPercent,
        price = price,
        weightKg = weightKg,
        minStockQty = minStockQty,
        stockQty = stockQty,
        demandQty = demandQty,
        mfgStatus = mfgStatus,
        makeBrand = makeBrand,
        packingType = packingType,
        bomSummary = bomSummary
    )

    private fun sampleConfig(
        id: String = "cfg_1",
        masterType: String = "ITEM_CATEGORY",
        code: String = "GV",
        name: String = "Gate Valve",
        parentGroup: String = "NA",
        refCode: String = "",
        entryType: String = "",
        ledgerName: String = "",
        numericA: Double = 0.0
    ) = ConfigMasterRecord(
        id = id,
        masterType = masterType,
        code = code,
        name = name,
        parentGroup = parentGroup,
        refCode = refCode,
        entryType = entryType,
        ledgerName = ledgerName,
        numericA = numericA
    )

    private fun sampleBom(
        id: String = "bom_1",
        parentItemCode: String = "FG-101",
        parentItemName: String = "Gate Valve 2 Inch #800",
        drawingNo: String = "GVPL-DWG-1",
        drawingRev: String = "Rev 00",
        status: String = "ACTIVE",
        bomLinesJson: String = """[{"partCode":"RM-101","partName":"Valve Body A105","componentType":"RAW_MATERIAL","materialGrade":"A105","qtyPerValve":2.0,"uom":"KGS","unitCost":250.0,"stageUsed":"Cutting","remark":""},{"partCode":"RM-102","partName":"Bonnet A105","componentType":"RAW_MATERIAL","materialGrade":"A105","qtyPerValve":1.0,"uom":"NOS","unitCost":400.0,"stageUsed":"Machining","remark":""}]"""
    ) = BomDefinitionRecord(
        id = id,
        parentItemId = "item_1",
        parentItemCode = parentItemCode,
        parentItemName = parentItemName,
        drawingNo = drawingNo,
        drawingRev = drawingRev,
        bomLinesJson = bomLinesJson,
        totalEstCost = 900.0,
        status = status
    )

    @Test
    fun itemPredicatesAndCodeHelpersWorkCorrectly() {
        assertTrue(ItemValidation.isDiscontinuedItem("Discontinued"))
        assertTrue(ItemValidation.isDiscontinuedItem("  discontinued "))
        assertFalse(ItemValidation.isDiscontinuedItem("Regular"))

        assertTrue(ItemValidation.isLowOrShortageItem(sampleItem(stockQty = 5.0, minStockQty = 10.0)))
        assertTrue(ItemValidation.isLowOrShortageItem(sampleItem(stockQty = 30.0, demandQty = 34.0)))
        assertFalse(ItemValidation.isLowOrShortageItem(sampleItem(itemType = "PRODUCT_GROUP", stockQty = 0.0, minStockQty = 10.0)))
        assertFalse(ItemValidation.isLowOrShortageItem(sampleItem(mfgStatus = "Discontinued", stockQty = 0.0, minStockQty = 10.0)))

        assertTrue(ItemValidation.isMissingHsn(sampleItem(hsnCode = "  ")))
        assertFalse(ItemValidation.isMissingHsn(sampleItem(hsnCode = "84818030")))
        assertFalse(ItemValidation.isMissingHsn(sampleItem(itemType = "PRODUCT_GROUP", hsnCode = "")))

        assertEquals("FG-101", ItemValidation.nextSequentialCode("FG", emptyList()))
        assertEquals("FG-106", ItemValidation.nextSequentialCode("FG", listOf("FG-101", "FG-105", "RM-999")))
        assertEquals("GVPL-DWG-1", ItemValidation.nextSequentialCode("GVPL-DWG", emptyList(), startAt = 1))
        assertEquals("GVPL-DWG-5", ItemValidation.nextSequentialCode("gvpl-dwg", listOf("GVPL-DWG-1", "GVPL-DWG-4"), startAt = 1))

        assertEquals("itm_cat_fg", ItemValidation.deterministicItemDefaultId("ITEM_CATEGORY", "FG"))
        assertEquals("itm_scr_01", ItemValidation.deterministicItemDefaultId("SCRAP_GROUP", "SCR-01"))
        assertEquals("itm_grd_a105", ItemValidation.deterministicItemDefaultId("MATERIAL_GRADE", "A105"))
    }

    @Test
    fun validateAndNormalizeItemEnforcesRulesStockLockAndWarnings() {
        val ok = ItemValidation.validateAndNormalizeItem(sampleItem(id = ""), emptyList())
        assertTrue(ok.isValid)
        assertTrue(ok.hardErrors.isEmpty())
        assertTrue(ok.softWarnings.isEmpty())

        val bad = ItemValidation.validateAndNormalizeItem(
            raw = sampleItem(id = "", itemName = "A", category = "", hsnCode = "12"),
            existingItems = listOf(sampleItem(id = "other", itemName = "A", itemCode = "FG-101")),
            gstPercentText = "120",
            priceText = "-5",
            weightKgText = "abc",
            minStockQtyText = "-1",
            stockQtyText = "-2"
        )
        assertFalse(bad.isValid)
        assertTrue(bad.hardErrors.any { it.contains("Item Name is required", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Category is required", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Duplicate Item Code", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("HSN Code must be 4 to 8 digits", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("GST (%)", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Rate / Price", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Weight (kg)", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Min Stock Qty", ignoreCase = true) })
        assertTrue(bad.hardErrors.any { it.contains("Opening Stock Qty", ignoreCase = true) })

        val existing = sampleItem(id = "item_self", stockQty = 42.0)
        val edited = ItemValidation.validateAndNormalizeItem(
            raw = sampleItem(id = "item_self", stockQty = 999.0),
            existingItems = listOf(existing),
            stockQtyText = "999",
            lockStockOnEdit = true
        )
        assertTrue(edited.isValid)
        assertEquals(42.0, edited.normalized.stockQty, 0.001)

        val warn = ItemValidation.validateAndNormalizeItem(
            raw = sampleItem(
                id = "",
                itemCode = "",
                hsnCode = "",
                materialGrade = "",
                price = 0.0,
                minStockQty = 0.0,
                groupName = "",
                bomSummary = ""
            ),
            existingItems = emptyList()
        )
        assertTrue(warn.isValid)
        assertTrue(warn.softWarnings.any { it.contains("Item Code is blank", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("HSN Code is blank", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("Material Grade is blank", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("Unit Price is 0", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("Min Stock Qty is 0", ignoreCase = true) })
        assertTrue(warn.softWarnings.any { it.contains("No Product Group", ignoreCase = true) })
    }

    @Test
    fun validateItemConfigMasterChecksDuplicatesSelfParentAndMachineRules() {
        val existing = listOf(sampleConfig(id = "c1", masterType = "ITEM_CATEGORY", code = "GV", name = "Gate Valve"))
        val badCat = ItemValidation.validateItemConfigMaster(
            raw = sampleConfig(id = "", masterType = "ITEM_CATEGORY", code = "", name = "Gate Valve", parentGroup = "Gate Valve"),
            existingConfigs = existing
        )
        assertFalse(badCat.isValid)
        assertTrue(badCat.hardErrors.any { it.contains("Category Code is required", ignoreCase = true) })
        assertTrue(badCat.hardErrors.any { it.contains("Duplicate entry", ignoreCase = true) })
        assertTrue(badCat.hardErrors.any { it.contains("own parent", ignoreCase = true) })

        val badMachine = ItemValidation.validateItemConfigMaster(
            raw = sampleConfig(id = "", masterType = "MACHINE", code = "", name = "CNC-1", ledgerName = "ABC"),
            existingConfigs = existing,
            gstText = "150"
        )
        assertFalse(badMachine.isValid)
        assertTrue(badMachine.hardErrors.any { it.contains("HSN Code must be 4 to 8 digits", ignoreCase = true) })
        assertTrue(badMachine.hardErrors.any { it.contains("GST (%)", ignoreCase = true) })
        assertTrue(badMachine.softWarnings.any { it.contains("Machine Code is blank", ignoreCase = true) })
        assertTrue(badMachine.softWarnings.any { it.contains("Serial No", ignoreCase = true) })
    }

    @Test
    fun validateValveBomAndEvaluateBomPrcIssueWorkCorrectly() {
        val existingBom = sampleBom(id = "b_exist", drawingNo = "GVPL-DWG-1", drawingRev = "Rev 00")
        val okBom = ItemValidation.validateValveBom(
            sampleBom(id = "", parentItemCode = "fg-101", drawingNo = "gvpl-dwg-2"),
            listOf(existingBom)
        )
        assertTrue(okBom.isValid)
        assertEquals("FG-101", okBom.normalized.parentItemCode)
        assertEquals("GVPL-DWG-2", okBom.normalized.drawingNo)
        assertEquals(900.0, okBom.normalized.totalEstCost, 0.001)

        val badBom = ItemValidation.validateValveBom(
            raw = sampleBom(
                id = "",
                parentItemName = "",
                drawingNo = "GVPL-DWG-1",
                drawingRev = "Rev 00",
                status = "DRAFT",
                bomLinesJson = """[{"partCode":"RM-1","partName":"Body","componentType":"RAW_MATERIAL","materialGrade":"A105","qtyPerValve":0.0,"uom":"KGS","unitCost":-10.0,"stageUsed":"Cutting","remark":""},{"partCode":"RM-2","partName":"body","componentType":"RAW_MATERIAL","materialGrade":"A105","qtyPerValve":1.0,"uom":"NOS","unitCost":0.0,"stageUsed":"Cutting","remark":""}]"""
            ),
            existingBoms = listOf(existingBom)
        )
        assertFalse(badBom.isValid)
        assertTrue(badBom.hardErrors.any { it.contains("Valve Name is required", ignoreCase = true) })
        assertTrue(badBom.hardErrors.any { it.contains("Duplicate Drawing", ignoreCase = true) })
        assertTrue(badBom.hardErrors.any { it.contains("Duplicate BOM component", ignoreCase = true) })
        assertTrue(badBom.hardErrors.any { it.contains("Qty per Valve", ignoreCase = true) })
        assertTrue(badBom.hardErrors.any { it.contains("Unit Cost", ignoreCase = true) })
        assertTrue(badBom.softWarnings.any { it.contains("DRAFT", ignoreCase = true) })

        val prc = PrcRecord(id = "prc_1", prcNo = "PRC-2026-01", qty = 10.0)
        val items = listOf(
            sampleItem(id = "rm1", itemType = "RAW_MATERIAL", itemCode = "RM-101", itemName = "Valve Body A105", stockQty = 12.0),
            sampleItem(id = "rm2", itemType = "RAW_MATERIAL", itemCode = "RM-102", itemName = "Bonnet A105", stockQty = 20.0)
        )
        val priorTxn = StoreTxnRecord(
            id = "txn_1",
            txnType = "RM_ISSUE",
            prcNo = "PRC-2026-01",
            remark = "Auto-issued from BOM GVPL-DWG-1 Rev 00"
        )

        val noPerm = ItemValidation.evaluateBomPrcIssue(existingBom, prc, items, emptyList(), hasStoreWrite = false)
        assertFalse(noPerm.canIssue)

        val noPrc = ItemValidation.evaluateBomPrcIssue(existingBom, null, items, emptyList(), hasStoreWrite = true)
        assertFalse(noPrc.canIssue)

        val obsolete = ItemValidation.evaluateBomPrcIssue(
            existingBom.copy(status = "OBSOLETE"),
            prc,
            items,
            emptyList(),
            hasStoreWrite = true
        )
        assertFalse(obsolete.canIssue)

        val shortageBlock = ItemValidation.evaluateBomPrcIssue(
            existingBom.copy(status = "DRAFT"),
            prc,
            items,
            emptyList(),
            hasStoreWrite = true
        )
        assertFalse(shortageBlock.canIssue)
        assertEquals(1, shortageBlock.shortageLineCount)
        assertTrue(shortageBlock.hardError.orEmpty().contains("Insufficient Store stock", ignoreCase = true))
        assertTrue(shortageBlock.warnings.any { it.contains("DRAFT", ignoreCase = true) })

        val partialOk = ItemValidation.evaluateBomPrcIssue(
            existingBom.copy(status = "DRAFT"),
            prc,
            items,
            listOf(priorTxn.copy(itemName = "Valve Body A105", qty = 8.0)),
            hasStoreWrite = true
        )
        assertTrue(partialOk.canIssue)
        assertEquals(1, partialOk.alreadyIssuedCount)
        assertEquals(0, partialOk.shortageLineCount)
        assertEquals(12.0, partialOk.exploded.first { it.line.partName == "Valve Body A105" }.requiredQty, 0.001)
        assertEquals(10.0, partialOk.exploded.first { it.line.partName == "Bonnet A105" }.requiredQty, 0.001)
        assertTrue(partialOk.warnings.any { it.contains("Previous RM_ISSUE qty", ignoreCase = true) })

        val fullBlock = ItemValidation.evaluateBomPrcIssue(
            existingBom,
            prc,
            items,
            listOf(
                priorTxn.copy(id = "txn_1", itemName = "Valve Body A105", qty = 20.0),
                priorTxn.copy(id = "txn_2", itemName = "Bonnet A105", qty = 10.0)
            ),
            hasStoreWrite = true
        )
        assertFalse(fullBlock.canIssue)
        assertTrue(fullBlock.hardError.orEmpty().contains("already fully issued", ignoreCase = true))
    }
}
