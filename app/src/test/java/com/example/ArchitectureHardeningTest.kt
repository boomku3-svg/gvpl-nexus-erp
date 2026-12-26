package com.example

import com.example.data.ActionRateLimiter
import com.example.data.AppSettingsEngine
import com.example.data.CircuitBreakerRegistry
import com.example.data.CircuitOpenException
import com.example.data.CircuitState
import com.example.data.ObservabilityTracker
import com.example.data.WriteIdempotencyGuard
import com.example.data.buildAndroidWriteFingerprint
import com.example.ui.components.clampDebounceMillis
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchitectureHardeningTest {

    @Test
    fun circuitBreaker_transitionsAcrossStatesAndListsOpen() {
        var now = 1_000L
        val breaker = CircuitBreakerRegistry { now }

        assertEquals(CircuitState.CLOSED, breaker.getState("github", 30_000L))
        breaker.recordFailure("github", "HTTP 502", 3)
        breaker.recordFailure("github", "HTTP 502", 3)
        assertEquals(CircuitState.CLOSED, breaker.getState("github", 30_000L))

        breaker.recordFailure("github", "HTTP 502", 3)
        assertEquals(CircuitState.OPEN, breaker.getState("github", 30_000L))
        assertEquals(1, breaker.openCircuitsSnapshot(30_000L).size)

        var rejected = false
        try {
            breaker.assertCanRequest("github", 30_000L)
        } catch (_: CircuitOpenException) {
            rejected = true
        }
        assertTrue(rejected)

        now += 31_000L
        assertEquals(CircuitState.HALF_OPEN, breaker.getState("github", 30_000L))
        breaker.recordSuccess("github")
        assertEquals(CircuitState.CLOSED, breaker.getState("github", 30_000L))
        assertTrue(breaker.openCircuitsSnapshot(30_000L).isEmpty())
    }

    @Test
    fun writeIdempotencyGuard_deduplicatesParallelAndQuickRepeatSaves() = runBlocking {
        var now = 20_000L
        val guard = WriteIdempotencyGuard { now }
        var executions = 0

        val fpA = buildAndroidWriteFingerprint("prcs", null, mapOf("prcNo" to "PRC-1", "updatedAt" to 1L))
        val fpB = buildAndroidWriteFingerprint("prcs", null, mapOf("prcNo" to "PRC-1", "updatedAt" to 999L))
        assertEquals(fpA, fpB)

        val d1 = async {
            guard.runDeduped(fpA, 1500L) {
                executions += 1
                delay(20L)
                Result.success("prc-doc-1")
            }
        }
        val d2 = async {
            guard.runDeduped(fpA, 1500L) {
                executions += 1
                Result.success("prc-doc-duplicate")
            }
        }
        assertEquals("prc-doc-1", d1.await().getOrNull())
        assertEquals("prc-doc-1", d2.await().getOrNull())
        assertEquals(1, executions)

        now += 600L
        val quickRepeat = guard.runDeduped(fpA, 1500L) {
            executions += 1
            Result.success("prc-doc-should-not-run")
        }
        assertEquals("prc-doc-1", quickRepeat.getOrNull())
        assertEquals(1, executions)

        now += 2_000L
        val afterExpiry = guard.runDeduped(fpA, 1500L) {
            executions += 1
            Result.success("prc-doc-2")
        }
        assertEquals("prc-doc-2", afterExpiry.getOrNull())
        assertEquals(2, executions)
    }

    @Test
    fun actionRateLimiter_blocksBurstsAndSlidingWindowOverflows() {
        var now = 5_000L
        val limiter = ActionRateLimiter { now }

        assertTrue(limiter.tryAcquire("msg:u1", minIntervalMs = 400L, maxPerWindow = 3, windowMs = 10_000L))
        now += 100L
        assertFalse(limiter.tryAcquire("msg:u1", minIntervalMs = 400L, maxPerWindow = 3, windowMs = 10_000L))

        now += 400L
        assertTrue(limiter.tryAcquire("msg:u1", minIntervalMs = 400L, maxPerWindow = 3, windowMs = 10_000L))
        now += 500L
        assertTrue(limiter.tryAcquire("msg:u1", minIntervalMs = 400L, maxPerWindow = 3, windowMs = 10_000L))
        now += 500L
        assertFalse(limiter.tryAcquire("msg:u1", minIntervalMs = 400L, maxPerWindow = 3, windowMs = 10_000L))

        now += 10_500L
        assertTrue(limiter.tryAcquire("msg:u1", minIntervalMs = 400L, maxPerWindow = 3, windowMs = 10_000L))
    }

    @Test
    fun observabilityTracker_computesPercentilesAndRedactsSecrets() {
        val tracker = ObservabilityTracker(800L)
        val latencies = listOf(50L, 100L, 150L, 200L, 250L, 300L, 350L, 400L, 900L, 1200L)
        latencies.forEachIndexed { idx, dur ->
            tracker.recordOperation(
                "firestore:save:items",
                dur,
                ok = idx != 9,
                detail = if (idx == 9) "Bearer topsecret.jwt.token nvapi-SecretValue1234567890" else ""
            )
        }

        val snap = tracker.snapshot(listOf("gdrive:OPEN"))
        assertEquals(10, snap.totalOps)
        assertEquals(1, snap.errorOps)
        assertEquals(2, snap.slowOps)
        assertEquals(250L, snap.p50Ms)
        assertEquals(1200L, snap.p95Ms)
        assertEquals(listOf("gdrive:OPEN"), snap.openCircuits)
        assertEquals(2, snap.recentEvents.size)
        assertFalse(snap.recentEvents.first().detail.contains("nvapi-SecretValue"))
        assertFalse(snap.recentEvents.first().detail.contains("topsecret.jwt"))
    }

    @Test
    fun verifyBackupBundleIntegrity_validatesCleanAndCorruptJson() {
        val validJson = """
            {
              "app": "GVPL Nexus ERP",
              "schemaVersion": "GVPL_NEXUS_BACKUP_V4",
              "collections": {
                "items": [{"_id": "itm1", "itemCode": "GV-1", "itemName": "Valve"}],
                "prcs": [{"_id": "prc1", "prcNo": "PRC-001"}]
              }
            }
        """.trimIndent()
        val okReport = AppSettingsEngine.verifyBackupBundleIntegrity(validJson)
        assertTrue(okReport.valid)
        assertEquals(0, okReport.malformedDocs)
        assertEquals(2, okReport.totalDocuments)
        assertEquals(2, okReport.verifiedCollections)

        val corruptJson = """
            {
              "app": "GVPL Nexus ERP",
              "schemaVersion": "GVPL_NEXUS_BACKUP_V4",
              "collections": {
                "items": [{"_id": "itm1"}, "bad-string", ["nested"]]
              }
            }
        """.trimIndent()
        val badReport = AppSettingsEngine.verifyBackupBundleIntegrity(corruptJson)
        assertFalse(badReport.valid)
        assertEquals(2, badReport.malformedDocs)
        assertTrue(badReport.errors.size >= 2)
    }

    @Test
    fun clampDebounceMillis_enforcesSafeBounds() {
        assertEquals(0L, clampDebounceMillis(-100L))
        assertEquals(280L, clampDebounceMillis(280L))
        assertEquals(2000L, clampDebounceMillis(10_000L))
    }
}
