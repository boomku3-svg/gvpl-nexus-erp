package com.example

import com.example.data.BomDefinitionRecord
import com.example.data.BomRollupEngine
import com.example.data.ItemRecord
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BomRollupEngineTest {

    private fun loadGoldenJson(): JSONObject {
        val candidates = listOf(
            File("../shared/bom_rollup_golden.json"),
            File("shared/bom_rollup_golden.json")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate shared/bom_rollup_golden.json from ${File(".").absolutePath}")
        return JSONObject(file.readText())
    }

    private fun parseItems(arr: JSONArray): List<ItemRecord> =
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ItemRecord(
                id = o.optString("id"),
                itemType = o.optString("itemType", "RAW_MATERIAL"),
                itemCode = o.optString("itemCode"),
                itemName = o.optString("itemName"),
                uom = o.optString("uom", "NOS"),
                price = o.optDouble("price", 0.0),
                weightKg = o.optDouble("weightKg", 0.0)
            )
        }

    private fun parseBoms(arr: JSONArray): List<BomDefinitionRecord> =
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            BomDefinitionRecord(
                id = o.optString("id"),
                parentItemId = o.optString("parentItemId"),
                parentItemCode = o.optString("parentItemCode"),
                parentItemName = o.optString("parentItemName"),
                drawingNo = o.optString("drawingNo", "DWG-001"),
                drawingRev = o.optString("drawingRev", "R0"),
                revisionDate = o.optString("revisionDate", "01-01-2027"),
                bomLinesJson = o.optString("bomLinesJson", "[]"),
                workbenchJson = o.optString("workbenchJson", ""),
                totalEstCost = o.optDouble("totalEstCost", 0.0),
                status = o.optString("status", "ACTIVE")
            )
        }

    @Test
    fun multiLevelBomRollupMatchesEveryGoldenJsonFixtureCase() {
        val golden = loadGoldenJson()
        val cases = golden.getJSONArray("cases")
        assertTrue(cases.length() >= 6)

        for (i in 0 until cases.length()) {
            val tc = cases.getJSONObject(i)
            val caseId = tc.getString("id")
            val items = parseItems(tc.getJSONArray("items"))
            val boms = parseBoms(tc.getJSONArray("bomDefinitions"))
            val expected = tc.getJSONObject("expected")

            val report = BomRollupEngine.evaluateMultiLevelBomRollup(
                rootItemName = tc.getString("rootItemName"),
                rootQty = tc.optDouble("rootQty", 1.0),
                items = items,
                bomDefinitions = boms,
                maxDepth = tc.optInt("maxDepth", BomRollupEngine.DEFAULT_MAX_DEPTH)
            )

            assertEquals("$caseId: hasCycle", expected.getBoolean("hasCycle"), report.hasCycle)
            val expectedCyclesArr = expected.getJSONArray("cyclePaths")
            assertEquals("$caseId: cyclePaths size", expectedCyclesArr.length(), report.cyclePaths.size)
            for (cIdx in 0 until expectedCyclesArr.length()) {
                val pathArr = expectedCyclesArr.getJSONArray(cIdx)
                val expectedPath = (0 until pathArr.length()).map { pathArr.getString(it) }
                assertEquals("$caseId: cyclePath[$cIdx]", expectedPath, report.cyclePaths[cIdx])
            }
            assertEquals("$caseId: isDepthTruncated", expected.getBoolean("isDepthTruncated"), report.isDepthTruncated)
            assertEquals("$caseId: materialCost", expected.getDouble("materialCost"), report.materialCost, 0.0)
            assertEquals("$caseId: insideProcessCost", expected.getDouble("insideProcessCost"), report.insideProcessCost, 0.0)
            assertEquals("$caseId: subcontractProcessCost", expected.getDouble("subcontractProcessCost"), report.subcontractProcessCost, 0.0)
            assertEquals("$caseId: totalProcessCost", expected.getDouble("totalProcessCost"), report.totalProcessCost, 0.0)
            assertEquals("$caseId: totalCost", expected.getDouble("totalCost"), report.totalCost, 0.0)
            assertEquals("$caseId: unitCost", expected.getDouble("unitCost"), report.unitCost, 0.0)
            assertEquals("$caseId: netWeightKg", expected.getDouble("netWeightKg"), report.netWeightKg, 0.0)
            assertEquals("$caseId: grossWeightKg", expected.getDouble("grossWeightKg"), report.grossWeightKg, 0.0)
            assertEquals("$caseId: unitNetWeightKg", expected.getDouble("unitNetWeightKg"), report.unitNetWeightKg, 0.0)
            assertEquals("$caseId: unitGrossWeightKg", expected.getDouble("unitGrossWeightKg"), report.unitGrossWeightKg, 0.0)
            assertEquals("$caseId: flattenedCount", expected.getInt("flattenedCount"), report.flattenedMaterials.size)
            assertEquals("$caseId: routingGroupCount", expected.getInt("routingGroupCount"), report.routingGroups.size)

            val nodeIds = report.flatNodes.map { it.nodeId }
            assertEquals("$caseId: nodeIds must be unique", nodeIds.toSet().size, nodeIds.size)

            val reqWarnings = expected.optJSONArray("requiredWarningCodes")
            if (reqWarnings != null) {
                for (wIdx in 0 until reqWarnings.length()) {
                    val code = reqWarnings.getString(wIdx)
                    assertTrue(
                        "$caseId: expected warning $code",
                        report.warnings.any { it.code == code }
                    )
                }
            }

            val flatAssertions = expected.optJSONArray("flattenedAssertions")
            if (flatAssertions != null) {
                for (fIdx in 0 until flatAssertions.length()) {
                    val fa = flatAssertions.getJSONObject(fIdx)
                    val itemName = fa.getString("itemName")
                    val row = report.flattenedMaterials.firstOrNull { it.itemName == itemName }
                    assertNotNull("$caseId: missing flattened row $itemName", row)
                    assertEquals("$caseId: $itemName occurrenceCount", fa.getInt("occurrenceCount"), row!!.occurrenceCount)
                    assertEquals("$caseId: $itemName totalNetQty", fa.getDouble("totalNetQty"), row.totalNetQty, 0.0)
                    assertEquals("$caseId: $itemName totalEffectiveQty", fa.getDouble("totalEffectiveQty"), row.totalEffectiveQty, 0.0)
                    assertEquals("$caseId: $itemName totalMaterialCost", fa.getDouble("totalMaterialCost"), row.totalMaterialCost, 0.0)
                }
            }
        }
    }

    @Test
    fun zeroOrInvalidRootQtyFallsBackSafelyWithoutExceptions() {
        val report = BomRollupEngine.evaluateMultiLevelBomRollup(
            rootItemName = "Unknown Valve",
            rootQty = 0.0,
            items = emptyList(),
            bomDefinitions = emptyList()
        )
        assertFalse(report.hasCycle)
        assertEquals(1.0, report.rootQty, 0.0)
        assertEquals(0.0, report.totalCost, 0.0)
        assertEquals(0.0, report.netWeightKg, 0.0)
    }

    @Test
    fun bomLineScrapAndWeightSerializeRoundTripAndValidate() {
        val lines = listOf(
            com.example.data.Phase3Engines.BomLine(
                partCode = "RM-01",
                partName = "WCB Body Casting",
                qtyPerValve = 2.0,
                unitCost = 500.0,
                scrapAllowancePct = 10.0,
                unitWeightKg = 250.0,
                weightUom = "G"
            )
        )
        val json = com.example.data.Phase3Engines.serializeBomLines(lines)
        val parsed = com.example.data.Phase3Engines.parseBomLines(json)
        assertEquals(1, parsed.size)
        assertEquals(10.0, parsed[0].scrapAllowancePct, 0.0)
        assertEquals(250.0, parsed[0].unitWeightKg, 0.0)
        assertEquals("G", parsed[0].weightUom)

        val valid = com.example.data.ItemValidation.validateValveBom(
            BomDefinitionRecord(
                parentItemName = "Gate Valve",
                drawingNo = "DWG-SC-01",
                bomLinesJson = json
            ),
            emptyList()
        )
        assertTrue(valid.isValid)
        assertEquals(1100.0, valid.normalized.totalEstCost, 0.001)

        val invalidJson = com.example.data.Phase3Engines.serializeBomLines(
            listOf(
                com.example.data.Phase3Engines.BomLine(
                    partCode = "RM-02",
                    partName = "Bad Line",
                    qtyPerValve = 1.0,
                    unitCost = 100.0,
                    scrapAllowancePct = 120.0,
                    unitWeightKg = -5.0
                )
            )
        )
        val invalid = com.example.data.ItemValidation.validateValveBom(
            BomDefinitionRecord(
                parentItemName = "Gate Valve",
                drawingNo = "DWG-SC-02",
                bomLinesJson = invalidJson
            ),
            emptyList()
        )
        assertFalse(invalid.isValid)
    }
}
