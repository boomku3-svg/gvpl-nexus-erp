package com.example

import com.example.data.CompanyInfo
import com.example.data.ValveEngineeringEngine
import com.example.data.ValveEngineeringEngine.CostingInput
import com.example.data.ValveEngineeringEngine.FlowUnit
import com.example.data.ValveEngineeringEngine.PricingMode
import com.example.data.ValveEngineeringEngine.SeatType
import com.example.data.ValveEngineeringEngine.TaxSplitMode
import com.example.data.ValveEngineeringEngine.ValveTestCategory
import com.example.data.ValveEngineeringEngine.WeightShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValveEngineeringEngineTest {

    @Test
    fun hollowPipeRejectsInnerDiaGreaterOrEqualOuterDia() {
        val eq = ValveEngineeringEngine.calculateWeight(
            shape = WeightShape.HOLLOW_PIPE,
            densityGcm3 = 7.85,
            dimAMm = 50.0,
            dimBMm = 50.0,
            lengthOrThicknessMm = 1000.0,
            qty = 1.0,
            ratePerKg = 100.0,
            wastagePct = 5.0
        )
        assertFalse(eq.valid)
        assertTrue(eq.errors.any { it.contains("Inner bore ID") })

        val larger = ValveEngineeringEngine.calculateWeight(
            shape = WeightShape.FLANGE_RING,
            densityGcm3 = 8.0,
            dimAMm = 100.0,
            dimBMm = 120.0,
            lengthOrThicknessMm = 25.0,
            qty = 2.0,
            ratePerKg = 340.0,
            wastagePct = 5.0
        )
        assertFalse(larger.valid)
    }

    @Test
    fun roundBarWeightIncludesCuttingWastageAndCost() {
        val res = ValveEngineeringEngine.calculateWeight(
            shape = WeightShape.ROUND_BAR,
            densityGcm3 = 7.85,
            dimAMm = 50.0,
            dimBMm = 0.0,
            lengthOrThicknessMm = 1000.0,
            qty = 2.0,
            ratePerKg = 100.0,
            wastagePct = 10.0
        )
        assertTrue(res.valid)
        // pi/4 * 50^2 * 1000 / 1e6 * 7.85 = 15.4134 kg
        assertEquals(15.413, res.unitNetKg, 0.01)
        assertEquals(res.unitNetKg * 1.10, res.unitGrossKg, 0.001)
        assertEquals(res.unitGrossKg * 2.0 * 100.0, res.totalMaterialCost, 0.01)
    }

    @Test
    fun api598ExactAsmeB1634AndTable4Table6() {
        // Class 800 Group 1.1 (A105): CWP 136.2, Shell 204.3, Seat 149.82
        val cs800 = ValveEngineeringEngine.calculateApi598("800#", "GRP_1_1", "8\"", ValveTestCategory.NON_CHECK, SeatType.METAL)
        assertEquals(136.2, cs800.cwpBar, 0.01)
        assertEquals(204.3, cs800.shellHydroBar, 0.01)
        assertEquals(149.82, cs800.seatHydroBar, 0.01)
        assertNotNull(cs800.backseatHydroBar)
        // API 598 Table 4 for 8": Shell 120s, Backseat 60s, Closure 120s
        assertEquals(120, cs800.shellDurationSec)
        assertEquals(60, cs800.backseatDurationSec)
        assertEquals(120, cs800.closureDurationSec)
        // API 598 Table 6 for 8" metal non-check: 20 drops/min, 40 bubbles/min
        assertEquals(20, cs800.closureLiquidLeakageDropsPerMin)
        assertEquals(40, cs800.closureGasLeakageBubblesPerMin)

        // Check valve 16" -> Shell 300s, Backseat null, Closure 120s
        val chk16 = ValveEngineeringEngine.calculateApi598("300#", "GRP_2_2", "16\"", ValveTestCategory.CHECK, SeatType.RESILIENT)
        assertEquals(49.6, chk16.cwpBar, 0.01)
        assertEquals(300, chk16.shellDurationSec)
        assertNull(chk16.backseatHydroBar)
        assertEquals(120, chk16.closureDurationSec)
        assertEquals(0, chk16.closureLiquidLeakageDropsPerMin)
        assertEquals(0, chk16.closureGasLeakageBubblesPerMin)

        // Non-check 16" metal seated -> 2 drops/in * 16 = 32 drops/min
        val gate16 = ValveEngineeringEngine.calculateApi598("150#", "GRP_2_8", "16\"", ValveTestCategory.NON_CHECK, SeatType.METAL)
        assertEquals(20.0, gate16.cwpBar, 0.01)
        assertEquals(32, gate16.closureLiquidLeakageDropsPerMin)
        assertEquals(64, gate16.closureGasLeakageBubblesPerMin)

        // PN16 series
        val pn16 = ValveEngineeringEngine.calculateApi598("PN16", "GRP_1_1", "2\"", ValveTestCategory.NON_CHECK, SeatType.METAL)
        assertTrue(pn16.isPnSeries)
        assertEquals(24.0, pn16.shellHydroBar, 0.01)
        assertEquals(15, pn16.shellDurationSec)
        assertEquals(0, pn16.closureLiquidLeakageDropsPerMin)
    }

    @Test
    fun valveCostingMarginVsMarkupAndGstSplit() {
        val marginRes = ValveEngineeringEngine.calculateValveCosting(
            CostingInput(
                rmCostPerUnit = 600.0,
                machiningCostPerUnit = 250.0,
                trimTestingCostPerUnit = 150.0,
                overheadPct = 0.0,
                pricingPct = 20.0,
                pricingMode = PricingMode.MARGIN,
                qty = 10.0,
                gstPct = 18.0,
                taxSplitMode = TaxSplitMode.LOCAL
            )
        )
        assertTrue(marginRes.valid)
        // True 20% gross margin on 1000 cost -> 1000 / 0.8 = 1250
        assertEquals(1250.0, marginRes.sellUnitPrice, 0.01)
        assertEquals(20.0, marginRes.effectiveMarginPct, 0.01)
        assertEquals(25.0, marginRes.effectiveMarkupPct, 0.01)
        assertEquals(marginRes.cgstAmount, marginRes.sgstAmount, 0.01)
        assertEquals(0.0, marginRes.igstAmount, 0.01)

        val markupRes = ValveEngineeringEngine.calculateValveCosting(
            CostingInput(1000.0, 0.0, 0.0, 0.0, 20.0, PricingMode.MARKUP, 1.0, 18.0, TaxSplitMode.INTERSTATE)
        )
        assertEquals(1200.0, markupRes.sellUnitPrice, 0.01)
        assertEquals(216.0, markupRes.igstAmount, 0.01)

        val invalidMargin = ValveEngineeringEngine.calculateValveCosting(
            CostingInput(1000.0, 0.0, 0.0, 0.0, 100.0, PricingMode.MARGIN, 1.0, 18.0, TaxSplitMode.LOCAL)
        )
        assertFalse(invalidMargin.valid)
    }

    @Test
    fun cvKvAndLiquidSizing() {
        assertEquals(86.5, ValveEngineeringEngine.cvToKv(100.0), 0.01)
        assertEquals(100.0, ValveEngineeringEngine.kvToCv(86.5), 0.01)

        val sizing = ValveEngineeringEngine.calculateLiquidFlowSizing(
            flowValue = 100.0,
            flowUnit = FlowUnit.GPM,
            specificGravity = 1.0,
            dpValue = 4.0,
            dpIsBar = false,
            nps = "2\""
        )
        assertTrue(sizing.valid)
        // Cv = 100 * sqrt(1/4) = 50
        assertEquals(50.0, sizing.requiredCv, 0.1)
        assertEquals(50.0 * 0.865, sizing.requiredKv, 0.1)
    }

    @Test
    fun unitConverterGstAndCatalogSanity() {
        assertEquals(34, ValveEngineeringEngine.GVPL_VALVE_TYPES.size)
        assertTrue(ValveEngineeringEngine.ASME_B16_5_FLANGES.size >= 42)
        val gstExcl = ValveEngineeringEngine.calculateGst(1000.0, 18.0, true, TaxSplitMode.LOCAL)
        assertEquals(1180.0, gstExcl.grandTotal, 0.01)
        val gstIncl = ValveEngineeringEngine.calculateGst(1180.0, 18.0, false, TaxSplitMode.INTERSTATE)
        assertEquals(1000.0, gstIncl.taxableValue, 0.01)
        assertEquals(180.0, gstIncl.igstAmount, 0.01)

        val csv = ValveEngineeringEngine.escapeCsvCell("Valve, 2\" \"Class 800\"")
        assertEquals("\"Valve, 2\"\" \"\"Class 800\"\"\"", csv)

        val html = ValveEngineeringEngine.buildBrandedReportHtml(CompanyInfo(companyName = "GVPL"), "Test", "Sub", listOf("A" to "B"))
        assertTrue(html.contains("GVPL"))
    }
}
