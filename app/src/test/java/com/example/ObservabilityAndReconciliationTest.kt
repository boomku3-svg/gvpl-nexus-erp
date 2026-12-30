package com.example

import com.example.data.CrossSystemReconciliation
import com.example.data.ObservabilityTracker
import com.example.data.ReconciliationSeverity
import com.example.data.RecoveryQueueSummary
import com.example.data.SerialDispatchGateInput
import com.example.data.StockBalanceInput
import com.example.data.ThreeWayMatchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObservabilityAndReconciliationTest {

    @Test
    fun observability_tracksSpansP99AndStaleListeners() {
        val tracker = ObservabilityTracker(slowThresholdMs = 800L)
        for (i in 1..100) {
            tracker.recordOperation("firestore.read", i.toLong() * 10L, ok = true)
        }
        val span = tracker.recordSpan(
            spanName = "saga.grn_stock_po",
            durationMs = 120L,
            ok = false,
            attributes = mapOf("apiKey" to "sk-supersecret1234567890"),
            detail = "Failed with token=abc123456789"
        )
        tracker.recordListenerHeartbeat("items_live", nowMs = 1_000L)
        tracker.recordListenerHeartbeat("prc_live", nowMs = 195_000L)

        val snap = tracker.snapshot(nowMs = 200_000L, staleListenerThresholdMs = 120_000L)
        assertTrue(span.traceId.startsWith("gvpl-"))
        assertTrue(snap.p99Ms >= snap.p95Ms)
        assertEquals(1, snap.recentSpans.size)
        assertFalse(snap.recentSpans.first().attributes["apiKey"].orEmpty().contains("sk-supersecret"))
        assertEquals(2, snap.listenerHealth.activeListeners)
        assertEquals(1, snap.listenerHealth.staleListeners)
        assertEquals(listOf("items_live"), snap.listenerHealth.staleNames)
    }

    @Test
    fun crossSystemReconciliation_flagsStockThreeWayAndQcGateMismatches() {
        val report = CrossSystemReconciliation.buildReport(
            stockItems = listOf(
                StockBalanceInput("V-100", reportedStock = 10.0, ledgerInQty = 15.0, ledgerOutQty = 5.0),
                StockBalanceInput("V-200", reportedStock = 20.0, ledgerInQty = 12.0, ledgerOutQty = 2.0)
            ),
            threeWayItems = listOf(
                ThreeWayMatchInput("PO-1", poQty = 10.0, grnQty = 12.0, billedQty = 14.0, poAmount = 1000.0, billedAmount = 1500.0)
            ),
            serialGates = listOf(
                SerialDispatchGateInput("SN-1", qcStatus = "PENDING", dispatched = true),
                SerialDispatchGateInput("SN-2", qcStatus = "PASS", dispatched = true, hasActiveNcrHold = true),
                SerialDispatchGateInput("SN-3", qcStatus = "PASS", dispatched = true)
            )
        )

        assertEquals(6, report.totalFindings)
        assertEquals(5, report.criticalCount)
        assertEquals(1, report.warningCount)
        assertTrue(report.findings.all { it.severity == ReconciliationSeverity.CRITICAL || it.severity == ReconciliationSeverity.WARNING })
    }

    @Test
    fun syntheticHealthProbes_surfaceFailuresAndPassesAccurately() {
        val tracker = ObservabilityTracker(slowThresholdMs = 800L)
        tracker.recordOperation("ok_op", 50L, ok = true)
        val snap = tracker.snapshot()
        val probesNominal = CrossSystemReconciliation.runSyntheticHealthProbes(
            obsSnapshot = snap,
            sagaSummary = RecoveryQueueSummary(0, 0, 0, 0),
            syncErrorCount = 0,
            pendingSyncCount = 0
        )
        assertTrue(probesNominal.all { it.status == "PASS" })

        val probesDegraded = CrossSystemReconciliation.runSyntheticHealthProbes(
            obsSnapshot = snap,
            sagaSummary = RecoveryQueueSummary(1, 1, 0, 0),
            syncErrorCount = 2,
            pendingSyncCount = 5
        )
        assertEquals("FAIL", probesDegraded.first { it.id == "probe_saga_queue" }.status)
        assertEquals("FAIL", probesDegraded.first { it.id == "probe_sync" }.status)
    }
}
