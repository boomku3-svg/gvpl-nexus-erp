package com.example

import com.example.data.CloudSyncParity
import com.example.data.ServerDeleteStatus
import com.example.data.ServerResyncReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudSyncParityTest {

    @Test
    fun normalizeDatabaseId_handlesBlankDefaultAndNamed() {
        assertEquals(CloudSyncParity.PRIMARY_DATABASE_ID, CloudSyncParity.normalizeDatabaseId(null))
        assertEquals(CloudSyncParity.PRIMARY_DATABASE_ID, CloudSyncParity.normalizeDatabaseId(""))
        assertEquals(CloudSyncParity.PRIMARY_DATABASE_ID, CloudSyncParity.normalizeDatabaseId("   "))
        assertEquals("(default)", CloudSyncParity.normalizeDatabaseId("default"))
        assertEquals("(default)", CloudSyncParity.normalizeDatabaseId("DEFAULT"))
        assertEquals("(default)", CloudSyncParity.normalizeDatabaseId("(default)"))
        assertEquals("custom-db-1", CloudSyncParity.normalizeDatabaseId("  custom-db-1  "))
    }

    @Test
    fun isPrimaryTarget_checksProjectAndDatabaseId() {
        assertTrue(
            CloudSyncParity.isPrimaryTarget(
                CloudSyncParity.PRIMARY_PROJECT_ID,
                CloudSyncParity.PRIMARY_DATABASE_ID
            )
        )
        assertTrue(
            CloudSyncParity.isPrimaryTarget(
                " ${CloudSyncParity.PRIMARY_PROJECT_ID} ",
                ""
            )
        )
        assertFalse(
            CloudSyncParity.isPrimaryTarget(
                "other-project-id",
                CloudSyncParity.PRIMARY_DATABASE_ID
            )
        )
        assertFalse(
            CloudSyncParity.isPrimaryTarget(
                CloudSyncParity.PRIMARY_PROJECT_ID,
                "(default)"
            )
        )
    }

    @Test
    fun formatDeleteStatusMessage_reportsExactOutcome() {
        val verified = CloudSyncParity.formatDeleteStatusMessage("GRN-101", ServerDeleteStatus.VERIFIED_DELETED)
        assertTrue(verified.contains("GRN-101"))
        assertTrue(verified.contains("verified", ignoreCase = true))

        val forceVerified = CloudSyncParity.formatDeleteStatusMessage(
            "PO-55",
            ServerDeleteStatus.VERIFIED_DELETED,
            isAdminForceOverride = true
        )
        assertTrue(forceVerified.startsWith("Admin Force Deleted PO-55"))

        val pending = CloudSyncParity.formatDeleteStatusMessage("GRN-101", ServerDeleteStatus.STILL_PENDING)
        assertTrue(pending.contains("locally ONLY", ignoreCase = true))

        val exists = CloudSyncParity.formatDeleteStatusMessage("GRN-101", ServerDeleteStatus.STILL_EXISTS)
        assertTrue(exists.contains("still exists", ignoreCase = true))

        val offline = CloudSyncParity.formatDeleteStatusMessage("GRN-101", ServerDeleteStatus.UNVERIFIED_OFFLINE)
        assertTrue(offline.contains("timed out", ignoreCase = true))
    }

    @Test
    fun serverResyncReport_flagsPartialAndFullFailures() {
        val fullFail = ServerResyncReport(
            totalDocs = 0,
            succeededCollections = 0,
            totalCollections = 3,
            failedCollections = mapOf(
                "store_transactions" to "PERMISSION_DENIED",
                "prcs" to "PERMISSION_DENIED",
                "items" to "UNAVAILABLE"
            )
        )
        assertTrue(fullFail.hasErrors)
        assertTrue(fullFail.allFailed)
        assertTrue(CloudSyncParity.formatResyncSummary(fullFail).contains("FAILED across all 3"))

        val partial = ServerResyncReport(
            totalDocs = 42,
            succeededCollections = 2,
            totalCollections = 3,
            failedCollections = mapOf("payroll_records" to "PERMISSION_DENIED")
        )
        assertTrue(partial.hasErrors)
        assertFalse(partial.allFailed)
        val partialMsg = CloudSyncParity.formatResyncSummary(partial)
        assertTrue(partialMsg.contains("2/3"))
        assertTrue(partialMsg.contains("payroll_records"))

        val flushTimeout = ServerResyncReport(
            totalDocs = 15,
            succeededCollections = 3,
            totalCollections = 3,
            pendingWriteFlushTimedOut = true
        )
        assertFalse(flushTimeout.hasErrors)
        assertFalse(flushTimeout.allFailed)
        assertTrue(CloudSyncParity.formatResyncSummary(flushTimeout).contains("pending local writes"))

        val clean = ServerResyncReport(
            totalDocs = 120,
            succeededCollections = 10,
            totalCollections = 10
        )
        assertTrue(CloudSyncParity.formatResyncSummary(clean).contains("120 records"))
    }
}
