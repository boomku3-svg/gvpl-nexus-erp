package com.example

import com.example.data.AndroidSmokeCheckInput
import com.example.data.BackgroundJobStatus
import com.example.data.IdempotencyLedgerEntry
import com.example.data.IdempotencyStatus
import com.example.data.InMemoryIdempotencyLedgerStore
import com.example.data.JobPriority
import com.example.data.ObservabilitySnapshot
import com.example.data.OutsourceChallanRecord
import com.example.data.PrcRecord
import com.example.data.PreLaunchSmokeChecks
import com.example.data.PriorityJobQueue
import com.example.data.QcRecord
import com.example.data.SmokeCheckResult
import com.example.data.ValveSerialRecord
import com.example.data.WriteIdempotencyGuard
import com.example.data.buildAndroidWriteFingerprint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4ReliabilityTest {

    @Test
    fun idempotencyGuardHandlesRetryRecoveryAndPersistentStore() = runBlocking {
        val store = InMemoryIdempotencyLedgerStore()
        val now = 1_700_000_000_000L
        val guard = WriteIdempotencyGuard(
            nowProvider = { now },
            store = store,
            maxEntries = 10,
            ttlMs = 60_000L
        )
        val fp = buildAndroidWriteFingerprint("store_txns", null, mapOf("docNo" to "GRN-10", "qty" to 5))
        val observedStatuses = mutableListOf<IdempotencyStatus>()
        var calls = 0

        val res = guard.runWithRetry(
            key = fp,
            windowMs = 5_000L,
            maxRetries = 1,
            onStatus = { st, _ -> observedStatuses += st }
        ) {
            calls += 1
            if (calls == 1) Result.failure(RuntimeException("Transient Wi-Fi drop"))
            else Result.success("doc_grn_10")
        }

        assertTrue(res.isSuccess)
        assertEquals("doc_grn_10", res.getOrNull())
        assertEquals(listOf(IdempotencyStatus.PENDING, IdempotencyStatus.RETRYING, IdempotencyStatus.SUCCEEDED), observedStatuses)

        // Second submission inside window is deduplicated
        val dup = guard.runWithRetry(fp, windowMs = 5_000L) {
            calls += 1
            Result.success("doc_should_not_run")
        }
        assertEquals("doc_grn_10", dup.getOrNull())
        assertEquals(2, calls)
        assertEquals(1, guard.getSummary().dedupedHits)

        // Re-instantiating from persisted store normalizes interrupted pending entries to FAILED
        store.saveAll(
            listOf(
                IdempotencyLedgerEntry(
                    key = "interrupted_key",
                    targetId = "",
                    status = IdempotencyStatus.PENDING,
                    attempts = 1,
                    updatedAtMs = now
                )
            )
        )
        val rehydrated = WriteIdempotencyGuard(nowProvider = { now }, store = store, maxEntries = 10, ttlMs = 60_000L)
        assertEquals(IdempotencyStatus.FAILED, rehydrated.getEntry("interrupted_key")?.status)
        rehydrated.clearFailed("interrupted_key")
        assertNull(rehydrated.getEntry("interrupted_key"))
    }

    @Test
    fun priorityJobQueueExecutesByPriorityAndSupportsCancelRetry() = runBlocking {
        val queue = PriorityJobQueue(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        val order = mutableListOf<String>()

        queue.enqueue("Low", priority = JobPriority.LOW, autoStart = false) { order += "LOW" }
        val cancelId = queue.enqueue("Cancelled", priority = JobPriority.LOW, autoStart = false) { order += "CANCELLED" }
        queue.enqueue("High", priority = JobPriority.HIGH, autoStart = false) { order += "HIGH" }
        queue.enqueue("Normal", priority = JobPriority.NORMAL, autoStart = false) { order += "NORMAL" }

        var shouldFail = true
        val flakyId = queue.enqueue("Flaky", priority = JobPriority.NORMAL, autoStart = false) {
            if (shouldFail) {
                shouldFail = false
                error("Temporary export error")
            }
            order += "FLAKY_OK"
        }

        assertTrue(queue.cancel(cancelId))
        queue.drain()

        assertEquals(listOf("HIGH", "NORMAL", "LOW"), order)
        assertEquals(BackgroundJobStatus.FAILED, queue.jobsFlow.value.first { it.id == flakyId }.status)

        assertTrue(queue.retry(flakyId, autoStart = false))
        queue.drain()
        assertEquals(listOf("HIGH", "NORMAL", "LOW", "FLAKY_OK"), order)
        assertEquals(BackgroundJobStatus.COMPLETED, queue.jobsFlow.value.first { it.id == flakyId }.status)
    }

    @Test
    fun preLaunchSmokeChecksDetectActiveDuplicatesAndScrubSecretsInJson() = runBlocking {
        val results = PreLaunchSmokeChecks.run(
            AndroidSmokeCheckInput(
                valveSerials = listOf(
                    ValveSerialRecord(id = "s1", serialNo = "GV-100", serialMode = "AUTO", remark = ""),
                    ValveSerialRecord(id = "s2", serialNo = "GV-100", serialMode = "AUTO", remark = "VOID cancelled"),
                    ValveSerialRecord(id = "s3", serialNo = "GV-200", serialMode = "AUTO", remark = ""),
                    ValveSerialRecord(id = "s4", serialNo = "GV-200", serialMode = "AUTO", remark = "Active dupe")
                ),
                prcs = listOf(PrcRecord(id = "p1", prcNo = "PRC-01")),
                outsourceChallans = listOf(OutsourceChallanRecord(id = "d1", vendorName = "Apex", processName = "Machining")),
                qcRecords = listOf(QcRecord(id = "q1", prcNo = "PRC-01"), QcRecord(id = "q2", prcNo = "PRC-MISSING")),
                pendingSyncCount = 0,
                fromCacheCount = 0,
                pinLockEnabled = true,
                syncErrorCount = 0
            )
        )

        assertEquals(6, results.size)
        val serialCheck = results.first { it.id == "smoke_serial_uniqueness" }
        assertEquals("FAIL", serialCheck.status)
        assertTrue(serialCheck.summary.contains("GV-200"))
        assertFalse(serialCheck.summary.contains("GV-100"))

        val traceCheck = results.first { it.id == "smoke_trace_links" }
        assertEquals("WARN", traceCheck.status)

        val report = PreLaunchSmokeChecks.buildScrubbedReport(
            appVersion = "3.0.0",
            observability = ObservabilitySnapshot(
                totalOps = 5,
                errorOps = 1,
                slowOps = 0,
                p50Ms = 20L,
                p95Ms = 60L,
                slowThresholdMs = 800L,
                operations = emptyList(),
                recentEvents = emptyList(),
                openCircuits = listOf("AIzaSySecretKeyToken1234567890abcd")
            ),
            idempotencySummary = com.example.data.IdempotencySummary(
                totalTracked = 3,
                inFlightCount = 0,
                succeededCount = 3,
                failedCount = 0,
                dedupedHits = 1,
                recentEntries = emptyList()
            ),
            pendingSyncCount = 0,
            fromCacheCount = 0,
            checks = listOf(
                SmokeCheckResult(
                    id = "secret_test",
                    category = "SECURITY",
                    name = "Scrubbing",
                    status = "WARN",
                    summary = "Token ghp_SecretTokenAbCdEf1234567890 exposed",
                    remediation = "Bearer superSecretTokenValue123456",
                    durationMs = 1L
                )
            )
        )

        val json = PreLaunchSmokeChecks.exportReportJson(report)
        assertFalse(json.contains("AIzaSySecretKey"))
        assertFalse(json.contains("ghp_SecretToken"))
        assertFalse(json.contains("superSecretTokenValue"))
        assertTrue(json.contains("[REDACTED]"))
    }
}
