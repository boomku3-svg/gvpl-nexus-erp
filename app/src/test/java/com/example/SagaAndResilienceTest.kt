package com.example

import com.example.data.JobBulkheadLane
import com.example.data.JobPriority
import com.example.data.OfflineQueueKind
import com.example.data.OfflineStorageQueueItem
import com.example.data.PriorityJobQueue
import com.example.data.SagaRecoveryEngine
import com.example.data.SagaStatus
import com.example.data.SagaStep
import com.example.data.SagaType
import com.example.data.StorageOfflineQueue
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SagaAndResilienceTest {

    @Test
    fun sagaOrchestrator_compensatesPriorStepsInReverseAndParksOnTerminalFailure() = runTest {
        val engine = SagaRecoveryEngine()
        val trace = mutableListOf<String>()
        val result = engine.executeSaga(
            sagaId = "saga_grn_101",
            type = SagaType.GRN_STOCK_PO,
            referenceId = "GRN-2026-101",
            steps = listOf(
                SagaStep(
                    id = "grn_create",
                    label = "Create GRN",
                    maxRetries = 0,
                    execute = { trace.add("exec:grn") },
                    compensate = { trace.add("comp:grn") }
                ),
                SagaStep(
                    id = "stock_credit",
                    label = "Credit Stock",
                    maxRetries = 0,
                    execute = { trace.add("exec:stock") },
                    compensate = { trace.add("comp:stock") }
                ),
                SagaStep(
                    id = "po_update",
                    label = "Update PO",
                    maxRetries = 1,
                    execute = {
                        trace.add("exec:po")
                        throw IllegalStateException("PO locked by bearer sk-secret1234567890")
                    },
                    compensate = { trace.add("comp:po") }
                )
            )
        )

        assertEquals(SagaStatus.COMPENSATED_PARKED, result.status)
        assertEquals(listOf("grn_create", "stock_credit"), result.completedSteps)
        assertEquals(listOf("stock_credit", "grn_create"), result.compensatedSteps)
        assertEquals("po_update", result.failedStepId)
        assertEquals(listOf("exec:grn", "exec:stock", "exec:po", "exec:po", "comp:stock", "comp:grn"), trace)
        assertEquals(1, engine.summary().totalParked)
        assertTrue(engine.markResolved("saga_grn_101"))
        assertEquals(0, engine.summary().totalParked)
        assertEquals(1, engine.summary().resolvedCount)
    }

    @Test
    fun sagaOrchestrator_marksNeedsManualCompensationWhenRollbackFails() = runTest {
        val engine = SagaRecoveryEngine()
        val result = engine.executeSaga(
            sagaId = "saga_disp_202",
            type = SagaType.DISPATCH_STOCK_SERIAL_GST,
            referenceId = "INV-2026-202",
            steps = listOf(
                SagaStep(
                    id = "stock_deduct",
                    label = "Deduct Stock",
                    maxRetries = 0,
                    execute = {},
                    compensate = { throw RuntimeException("Ledger offline") }
                ),
                SagaStep(
                    id = "gst_invoice",
                    label = "Post GST Invoice",
                    maxRetries = 0,
                    execute = { throw RuntimeException("GSTN timeout") },
                    compensate = {}
                )
            )
        )

        assertEquals(SagaStatus.NEEDS_MANUAL_COMPENSATION, result.status)
        assertEquals(1, engine.summary().needsManualCompensation)
    }

    @Test
    fun outboxIdempotencyAndCausalOrdering_areDeterministic() {
        val a = OfflineStorageQueueItem(
            id = "b_2",
            kind = OfflineQueueKind.FILE_UPLOAD,
            profileId = "p1",
            isOtherCloud = true,
            fileName = "mtc.pdf",
            sha256Hex = "abc123",
            createdAtIso = "2026-04-01T10:00:02Z"
        )
        val aDup = a.copy(id = "z_9")
        val b = OfflineStorageQueueItem(
            id = "a_1",
            kind = OfflineQueueKind.MIRROR_DOC,
            profileId = "p1",
            isOtherCloud = true,
            collectionName = "items",
            docId = "item_1",
            payloadJson = "{\"code\":\"V1\"}",
            createdAtIso = "2026-04-01T10:00:01Z"
        )

        assertEquals(
            StorageOfflineQueue.computeOutboxIdempotencyKey(a),
            StorageOfflineQueue.computeOutboxIdempotencyKey(aDup)
        )
        val ordered = StorageOfflineQueue.sortOutboxCausally(listOf(a, b))
        assertEquals(listOf("a_1", "b_2"), ordered.map { it.id })
    }

    @Test
    fun priorityQueue_drainsBulkheadLanesInCriticalInteractiveBackgroundOrder() = runTest {
        val queue = PriorityJobQueue()
        val order = mutableListOf<String>()
        queue.enqueue("Bg", priority = JobPriority.LOW, autoStart = false) { order.add("BACKGROUND") }
        queue.enqueue("Crit", priority = JobPriority.HIGH, autoStart = false) { order.add("CRITICAL") }
        queue.enqueue("Int", priority = JobPriority.NORMAL, autoStart = false) { order.add("INTERACTIVE") }

        val before = queue.bulkheadMetrics()
        assertEquals(1, before.criticalQueued)
        assertEquals(1, before.interactiveQueued)
        assertEquals(1, before.backgroundQueued)
        assertEquals(JobBulkheadLane.CRITICAL, queue.jobsFlow.value.first().lane)

        queue.drain()
        assertEquals(listOf("CRITICAL", "INTERACTIVE", "BACKGROUND"), order)
    }
}
