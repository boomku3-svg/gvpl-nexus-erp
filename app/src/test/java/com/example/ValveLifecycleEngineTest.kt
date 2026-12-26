package com.example

import com.example.data.ConfigMasterRecord
import com.example.data.DispatchLogisticsMeta
import com.example.data.PackingDispatchEngine
import com.example.data.QaComplianceRecord
import com.example.data.SalesDocRecord
import com.example.data.SalesQapMeta
import com.example.data.SerialAssemblyMeta
import com.example.data.SpecialValveTestKey
import com.example.data.Stage8DispatchMeta
import com.example.data.TpiWitnessMeta
import com.example.data.ValveLifecycleEngine
import com.example.data.ValveSerialRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ValveLifecycleEngineTest {

    @Test
    fun catalogHas85TypesAndResolvesLongestMatch() {
        assertEquals(85, ValveLifecycleEngine.CATALOG.size)

        val trunnion = ValveLifecycleEngine.findSpec("TRUNNION MOUNTED BALL VALVE 150#")
        assertNotNull(trunnion)
        assertEquals("TRBV", trunnion?.code)
        assertTrue(trunnion?.specialTests?.contains(SpecialValveTestKey.TRUNNION_BEARING) == true)

        val bellow = ValveLifecycleEngine.findSpec("BELLOW SEAL GLOBE VALVE")
        assertNotNull(bellow)
        assertEquals("BSGL", bellow?.code)
        assertTrue(bellow?.specialTests?.contains(SpecialValveTestKey.BELLOW_HELIUM) == true)

        val safety = ValveLifecycleEngine.findSpec("SAFETY VALVE")
        assertNotNull(safety)
        assertTrue(safety?.specialTests?.contains(SpecialValveTestKey.SAFETY_POP) == true)
    }

    @Test
    fun processMasterMergesCustomStagesInSequenceOrder() {
        val custom = listOf(
            ConfigMasterRecord(
                masterType = "PROCESS_STAGE",
                status = "ACTIVE",
                category = "Gate",
                numericA = 2.0,
                name = "Cryo Conditioning"
            ),
            ConfigMasterRecord(
                masterType = "PROCESS_STAGE",
                status = "ACTIVE",
                category = "Gate",
                numericA = 1.0,
                name = "Weld Overlay Stellite"
            ),
            ConfigMasterRecord(
                masterType = "PROCESS_STAGE",
                status = "ACTIVE",
                category = "Butterfly",
                numericA = 1.0,
                name = "Vulcanized Liner Cure"
            )
        )
        val steps = ValveLifecycleEngine.resolveDynamicProcessSteps("GATE VALVE", custom)
        assertEquals("Weld Overlay Stellite", steps[0])
        assertEquals("Cryo Conditioning", steps[1])
        assertFalse(steps.contains("Vulcanized Liner Cure"))
    }

    @Test
    fun api598CalculatorCoversCsSsAndAlloy() {
        val cs = ValveLifecycleEngine.calculateTestPressures("150#", "WCB", "GATE VALVE", 100.0)
        assertEquals(19.6, cs.cwpBar, 0.01)
        assertEquals(29.4, cs.shellHydroBar, 0.01)
        assertEquals(21.6, cs.seatHydroBar, 0.01)
        assertTrue(cs.backseatApplicable)
        assertEquals(21.6, cs.backseatHydroBar, 0.01)
        assertNull(cs.chlorideLimitPpm)
        assertEquals(120, cs.minHoldTimeSec)

        val ss = ValveLifecycleEngine.calculateTestPressures("300#", "CF8M", "BALL VALVE", 50.0)
        assertEquals(49.6, ss.cwpBar, 0.01)
        assertEquals(30, ss.chlorideLimitPpm)
        assertFalse(ss.backseatApplicable)
        assertEquals(0.0, ss.backseatHydroBar, 0.01)
        assertEquals(60, ss.minHoldTimeSec)

        val alloy = ValveLifecycleEngine.calculateTestPressures("600#", "WC6", "GLOBE VALVE", 200.0)
        assertEquals(103.4, alloy.cwpBar, 0.01)
        assertEquals(180, alloy.minHoldTimeSec)
    }

    @Test
    fun metadataCodecsRoundTripAndTruncatePlainTextFirst() {
        val qapPacked = ValveLifecycleEngine.mergeSalesQapMeta(
            "A".repeat(700),
            SalesQapMeta(
                designStandard = "API 600",
                pressureClass = "300#",
                sizeNbDn = "150NB",
                endConnection = "Flanged RF",
                inspectionAgency = "IBR (Indian Boiler Regulations)",
                qapStatus = "APPROVED",
                qapDocRef = "QAP-101",
                gadStatus = "APPROVED",
                gadDocRef = "GAD-101"
            )
        )
        assertTrue(qapPacked.length <= 600)
        val qapParsed = ValveLifecycleEngine.parseSalesQapMeta(qapPacked)
        assertEquals("API 600", qapParsed.designStandard)
        assertEquals("APPROVED", qapParsed.qapStatus)
        assertEquals("GAD-101", qapParsed.gadDocRef)
        assertFalse(ValveLifecycleEngine.stripSalesQapMeta(qapPacked).contains("@QAP::"))

        val asmPacked = ValveLifecycleEngine.mergeSerialAssemblyMeta(
            "B".repeat(600),
            SerialAssemblyMeta(
                stemHeatNo = "SH-901",
                seatMaterial = "PTFE",
                actuatorMake = "Rotork"
            )
        )
        assertTrue(asmPacked.length <= 500)
        assertEquals("SH-901", ValveLifecycleEngine.parseSerialAssemblyMeta(asmPacked).stemHeatNo)
        assertEquals("Rotork", ValveLifecycleEngine.parseSerialAssemblyMeta(asmPacked).actuatorMake)
        assertFalse(ValveLifecycleEngine.stripSerialAssemblyMeta(asmPacked).contains("@ASM::"))

        val tpiPacked = ValveLifecycleEngine.mergeTpiWitnessMeta(
            "C".repeat(700),
            TpiWitnessMeta(
                holdPoints = listOf("CLEARED", "CLEARED", "PENDING", "PENDING"),
                callLetterNo = "CL-009",
                callDate = "2026-12-26",
                ibrForm3cSigned = true,
                ibrHardPunchVerified = false
            )
        )
        assertTrue(tpiPacked.length <= 600)
        val tpiParsed = ValveLifecycleEngine.parseTpiWitnessMeta(tpiPacked)
        assertEquals("CL-009", tpiParsed.callLetterNo)
        assertTrue(tpiParsed.ibrForm3cSigned)
        assertFalse(tpiParsed.ibrHardPunchVerified)
        assertFalse(ValveLifecycleEngine.stripTpiWitnessMeta(tpiPacked).contains("@TPI::"))

        val s8Packed = ValveLifecycleEngine.mergeStage8DispatchMeta(
            "D".repeat(1600),
            Stage8DispatchMeta(
                dftMicrons = 185.0,
                ralCode = "RAL 5015",
                nameplateVerified = true,
                flowArrowVerified = true
            )
        )
        assertTrue(s8Packed.length <= 1500)
        val s8Parsed = ValveLifecycleEngine.parseStage8DispatchMeta(s8Packed)
        assertEquals(185.0, s8Parsed.dftMicrons, 0.01)
        assertEquals("RAL 5015", s8Parsed.ralCode)
        assertTrue(s8Parsed.nameplateVerified)

        // Coexistence with PackingDispatchEngine [LOGISTICS_JSON] trailer
        val combined = PackingDispatchEngine.serializeBoxDetailsWithLogistics(
            ValveLifecycleEngine.mergeStage8DispatchMeta(
                "Wooden Box x 2",
                Stage8DispatchMeta(dftMicrons = 160.0, ralCode = "RAL 7035", nameplateVerified = true)
            ),
            DispatchLogisticsMeta(packingNo = "PP/26-27/001", ewayBillNo = "123456789012")
        )
        assertEquals("PP/26-27/001", PackingDispatchEngine.parseLogisticsMeta(combined).packingNo)
        assertEquals(160.0, ValveLifecycleEngine.parseStage8DispatchMeta(combined).dftMicrons, 0.01)
        assertEquals(
            "Wooden Box x 2",
            ValveLifecycleEngine.stripStage8DispatchMeta(PackingDispatchEngine.stripLogisticsMeta(combined))
        )
    }

    @Test
    fun complianceGatesBlockMissingDocsAndPassWhenVerified() {
        val soPending = SalesDocRecord(
            docType = "SALES_ORDER",
            docNo = "SO/26-27/101",
            remark = ValveLifecycleEngine.mergeSalesQapMeta(
                "Urgent",
                SalesQapMeta(
                    inspectionAgency = "IBR (Indian Boiler Regulations)",
                    qapStatus = "PENDING",
                    gadStatus = "PENDING"
                )
            )
        )

        val qapBlocked = ValveLifecycleEngine.evaluateQapGadGate(soPending)
        assertFalse(qapBlocked.allowed)
        assertTrue(qapBlocked.requiresAdminOverride)
        assertEquals(2, qapBlocked.blockers.size)

        val mtcBlocked = ValveLifecycleEngine.evaluateInwardMtcGate(
            mtcVerified = false,
            foundryName = "",
            inspectionAgency = "IBR (Indian Boiler Regulations)",
            ibrFormRef = "",
            ibrStampVerified = false,
            result = "PASS"
        )
        assertFalse(mtcBlocked.allowed)
        assertEquals(3, mtcBlocked.blockers.size)

        val dispatchBlocked = ValveLifecycleEngine.evaluateDispatchComplianceGate(
            soNo = "SO/26-27/101",
            prcNo = "PRC-101",
            salesDocs = listOf(soPending),
            qcRecords = emptyList(),
            qaRecords = emptyList(),
            valveSerials = listOf(ValveSerialRecord(prcNo = "PRC-101", mtcNo = "")),
            stage8 = Stage8DispatchMeta(dftMicrons = 0.0, nameplateVerified = false),
            requireStage8Checks = true
        )
        assertFalse(dispatchBlocked.allowed)
        assertTrue(dispatchBlocked.blockers.size >= 4)

        val tpiReleased = QaComplianceRecord(
            recordType = "TPI_INSPECTION",
            docNo = "TPI-001",
            soNo = "SO/26-27/101",
            prcNo = "PRC-101",
            status = "RELEASED",
            releaseNoteNo = "IRN-999",
            remark = ValveLifecycleEngine.mergeTpiWitnessMeta(
                "",
                TpiWitnessMeta(
                    holdPoints = listOf("CLEARED", "CLEARED", "CLEARED", "CLEARED"),
                    callLetterNo = "CL-1",
                    callDate = "2026-12-26",
                    ibrForm3cSigned = true,
                    ibrHardPunchVerified = true
                )
            )
        )

        val dispatchPass = ValveLifecycleEngine.evaluateDispatchComplianceGate(
            soNo = "SO/26-27/101",
            prcNo = "PRC-101",
            salesDocs = listOf(soPending),
            qcRecords = emptyList(),
            qaRecords = listOf(tpiReleased),
            valveSerials = listOf(ValveSerialRecord(prcNo = "PRC-101", mtcNo = "MTC-101")),
            stage8 = Stage8DispatchMeta(dftMicrons = 180.0, nameplateVerified = true, flowArrowVerified = true),
            requireStage8Checks = true
        )
        assertTrue(dispatchPass.allowed)
        assertTrue(dispatchPass.blockers.isEmpty())
    }
}
