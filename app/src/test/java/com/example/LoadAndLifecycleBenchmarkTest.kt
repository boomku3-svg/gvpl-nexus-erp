package com.example

import com.example.data.CrossSystemReconciliation
import com.example.data.ObservabilityTracker
import com.example.data.SagaRecoveryEngine
import com.example.data.SagaStatus
import com.example.data.SagaStep
import com.example.data.SagaType
import com.example.data.SerialDispatchGateInput
import com.example.data.StockBalanceInput
import com.example.data.ThreeWayMatchInput
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.system.measureTimeMillis

class LoadAndLifecycleBenchmarkTest {

    @Test
    fun endToEndValveLifecycle_passesSagaReconciliationAndTelemetry() = runTest {
        val saga = SagaRecoveryEngine()
        val tracker = ObservabilityTracker()
        val state = mutableMapOf<String, Double>(
            "stock_valve_100" to 0.0,
            "grn_qty" to 0.0,
            "po_qty" to 10.0,
            "billed_qty" to 0.0
        )

        val grnResult = saga.executeSaga(
            sagaId = "e2e_grn_po_1",
            type = SagaType.GRN_STOCK_PO,
            referenceId = "PO-2026-001",
            steps = listOf(
                SagaStep("grn", "Inward GRN", 0, { state["grn_qty"] = 10.0 }, { state["grn_qty"] = 0.0 }),
                SagaStep("stock", "Stock Credit", 0, { state["stock_valve_100"] = 10.0 }, { state["stock_valve_100"] = 0.0 }),
                SagaStep("bill", "3-Way Match Bill", 0, { state["billed_qty"] = 10.0 }, { state["billed_qty"] = 0.0 })
            )
        )
        assertEquals(SagaStatus.COMPLETED, grnResult.status)

        val report = CrossSystemReconciliation.buildReport(
            stockItems = listOf(
                StockBalanceInput("GV-BALL-100", reportedStock = state["stock_valve_100"]!!, ledgerInQty = 10.0, ledgerOutQty = 0.0)
            ),
            threeWayItems = listOf(
                ThreeWayMatchInput(
                    poNumber = "PO-2026-001",
                    poQty = state["po_qty"]!!,
                    grnQty = state["grn_qty"]!!,
                    billedQty = state["billed_qty"]!!,
                    poAmount = 150000.0,
                    billedAmount = 150000.0
                )
            ),
            serialGates = listOf(
                SerialDispatchGateInput("GVPL-SN-2026-001", qcStatus = "PASS", dispatched = true, hasActiveNcrHold = false)
            )
        )
        assertEquals(0, report.totalFindings)
        tracker.recordSpan("lifecycle.po_to_dispatch", durationMs = 42L, ok = true)
        assertEquals(1, tracker.snapshot().recentSpans.size)
    }

    @Test
    fun reconciliationLoadBenchmark_10000RecordsCompletesWithinBudget() {
        val stockItems = (1..10_000).map { i ->
            StockBalanceInput("ITEM-$i", reportedStock = (i % 50).toDouble(), ledgerInQty = (i % 50 + 5).toDouble(), ledgerOutQty = 5.0)
        }
        val elapsedMs = measureTimeMillis {
            val findings = CrossSystemReconciliation.reconcileStockVsLedger(stockItems)
            assertEquals(0, findings.size)
        }
        assertTrue("10,000-record stock reconciliation should finish in < 2000ms, took ${elapsedMs}ms", elapsedMs < 2000L)
    }
}
