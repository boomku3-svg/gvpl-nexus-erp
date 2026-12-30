package com.example.data

import kotlin.math.abs

enum class ReconciliationSeverity {
    INFO,
    WARNING,
    CRITICAL
}

data class StockBalanceInput(
    val itemCode: String,
    val reportedStock: Double,
    val ledgerInQty: Double,
    val ledgerOutQty: Double
)

data class ThreeWayMatchInput(
    val poNumber: String,
    val poQty: Double,
    val grnQty: Double,
    val billedQty: Double,
    val poAmount: Double,
    val billedAmount: Double
)

data class SerialDispatchGateInput(
    val serialNumber: String,
    val qcStatus: String,
    val dispatched: Boolean,
    val hasActiveNcrHold: Boolean = false
)

data class ReconciliationFinding(
    val domain: String,
    val referenceId: String,
    val severity: ReconciliationSeverity,
    val summary: String,
    val delta: Double = 0.0
)

data class SyntheticHealthProbe(
    val id: String,
    val name: String,
    val status: String, // PASS | WARN | FAIL
    val detail: String
)

data class ReconciliationReport(
    val totalFindings: Int,
    val criticalCount: Int,
    val warningCount: Int,
    val findings: List<ReconciliationFinding>
)

/**
 * Pure, deterministic cross-system ledger reconciliation & synthetic health probes.
 * 100% parity with desktop-web/src/lib/crossSystemReconciliation.ts.
 */
object CrossSystemReconciliation {
    private const val QTY_EPSILON = 0.001
    private const val AMT_EPSILON = 1.0

    fun reconcileStockVsLedger(items: List<StockBalanceInput>): List<ReconciliationFinding> {
        val out = mutableListOf<ReconciliationFinding>()
        for (item in items) {
            val expected = item.ledgerInQty - item.ledgerOutQty
            val delta = item.reportedStock - expected
            if (abs(delta) > QTY_EPSILON) {
                out.add(
                    ReconciliationFinding(
                        domain = "STOCK_LEDGER",
                        referenceId = item.itemCode.ifBlank { "UNKNOWN_ITEM" },
                        severity = if (abs(delta) > 5.0 || expected < -QTY_EPSILON) {
                            ReconciliationSeverity.CRITICAL
                        } else {
                            ReconciliationSeverity.WARNING
                        },
                        summary = "Stock mismatch: reported=${fmt(item.reportedStock)}, ledger=${fmt(expected)} (delta=${fmt(delta)})",
                        delta = delta
                    )
                )
            }
        }
        return out
    }

    fun reconcileThreeWayMatch(entries: List<ThreeWayMatchInput>): List<ReconciliationFinding> {
        val out = mutableListOf<ReconciliationFinding>()
        for (e in entries) {
            if (e.grnQty > e.poQty + QTY_EPSILON) {
                val delta = e.grnQty - e.poQty
                out.add(
                    ReconciliationFinding(
                        domain = "PO_GRN_QTY",
                        referenceId = e.poNumber,
                        severity = ReconciliationSeverity.WARNING,
                        summary = "GRN over-receipt against PO: grn=${fmt(e.grnQty)} > po=${fmt(e.poQty)}",
                        delta = delta
                    )
                )
            }
            if (e.billedQty > e.grnQty + QTY_EPSILON) {
                val delta = e.billedQty - e.grnQty
                out.add(
                    ReconciliationFinding(
                        domain = "GRN_BILL_QTY",
                        referenceId = e.poNumber,
                        severity = ReconciliationSeverity.CRITICAL,
                        summary = "Billed qty exceeds received GRN qty: billed=${fmt(e.billedQty)} > grn=${fmt(e.grnQty)}",
                        delta = delta
                    )
                )
            }
            if (e.billedAmount > e.poAmount + AMT_EPSILON) {
                val delta = e.billedAmount - e.poAmount
                out.add(
                    ReconciliationFinding(
                        domain = "PO_BILL_AMOUNT",
                        referenceId = e.poNumber,
                        severity = ReconciliationSeverity.CRITICAL,
                        summary = "Vendor bill exceeds PO value by INR ${fmt(delta)}",
                        delta = delta
                    )
                )
            }
        }
        return out
    }

    fun reconcileSerialDispatchGates(serials: List<SerialDispatchGateInput>): List<ReconciliationFinding> {
        val out = mutableListOf<ReconciliationFinding>()
        for (s in serials) {
            val st = s.qcStatus.trim().uppercase()
            val qcPassed = st == "PASS" || st == "PASSED" || st == "APPROVED" || st == "RELEASED"
            if (s.dispatched && (!qcPassed || s.hasActiveNcrHold)) {
                out.add(
                    ReconciliationFinding(
                        domain = "SERIAL_QC_DISPATCH",
                        referenceId = s.serialNumber,
                        severity = ReconciliationSeverity.CRITICAL,
                        summary = if (s.hasActiveNcrHold) {
                            "Dispatched serial carries an active NCR hold"
                        } else {
                            "Dispatched serial lacks passed QC release (status=$st)"
                        }
                    )
                )
            }
        }
        return out
    }

    fun buildReport(
        stockItems: List<StockBalanceInput> = emptyList(),
        threeWayItems: List<ThreeWayMatchInput> = emptyList(),
        serialGates: List<SerialDispatchGateInput> = emptyList()
    ): ReconciliationReport {
        val findings = reconcileStockVsLedger(stockItems) +
            reconcileThreeWayMatch(threeWayItems) +
            reconcileSerialDispatchGates(serialGates)
        return ReconciliationReport(
            totalFindings = findings.size,
            criticalCount = findings.count { it.severity == ReconciliationSeverity.CRITICAL },
            warningCount = findings.count { it.severity == ReconciliationSeverity.WARNING },
            findings = findings
        )
    }

    fun runSyntheticHealthProbes(
        obsSnapshot: ObservabilitySnapshot,
        sagaSummary: RecoveryQueueSummary,
        syncErrorCount: Int,
        pendingSyncCount: Int
    ): List<SyntheticHealthProbe> {
        val probes = mutableListOf<SyntheticHealthProbe>()

        probes.add(
            SyntheticHealthProbe(
                id = "probe_latency",
                name = "Telemetry Latency SLA (p95 <= 800ms)",
                status = when {
                    obsSnapshot.p95Ms > obsSnapshot.slowThresholdMs * 2 -> "FAIL"
                    obsSnapshot.p95Ms > obsSnapshot.slowThresholdMs -> "WARN"
                    else -> "PASS"
                },
                detail = "p50=${obsSnapshot.p50Ms}ms, p95=${obsSnapshot.p95Ms}ms, p99=${obsSnapshot.p99Ms}ms"
            )
        )

        probes.add(
            SyntheticHealthProbe(
                id = "probe_saga_queue",
                name = "Saga Recovery Queue",
                status = when {
                    sagaSummary.needsManualCompensation > 0 -> "FAIL"
                    sagaSummary.totalParked > 0 -> "WARN"
                    else -> "PASS"
                },
                detail = "parked=${sagaSummary.totalParked}, manual=${sagaSummary.needsManualCompensation}"
            )
        )

        probes.add(
            SyntheticHealthProbe(
                id = "probe_circuits",
                name = "Outbound Circuit Breakers",
                status = if (obsSnapshot.openCircuits.isEmpty()) "PASS" else "WARN",
                detail = if (obsSnapshot.openCircuits.isEmpty()) {
                    "All circuits closed"
                } else {
                    "Open: ${obsSnapshot.openCircuits.joinToString(", ")}"
                }
            )
        )

        probes.add(
            SyntheticHealthProbe(
                id = "probe_sync",
                name = "Firestore Sync & Listeners",
                status = when {
                    syncErrorCount > 0 -> "FAIL"
                    obsSnapshot.listenerHealth.staleListeners > 0 || pendingSyncCount > 25 -> "WARN"
                    else -> "PASS"
                },
                detail = "errors=$syncErrorCount, pending=$pendingSyncCount, staleListeners=${obsSnapshot.listenerHealth.staleListeners}"
            )
        )

        return probes
    }

    private fun fmt(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(v)
}
