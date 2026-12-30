package com.example

import com.example.data.BridgeReplayGuard
import com.example.data.EnterpriseSecurityGuards
import com.example.data.PresenceEngine
import com.example.data.PresenceSessionRecord
import com.example.data.StepUpChallengeType
import com.example.data.StepUpSensitivity
import com.example.data.UploadFileKind
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class EnterpriseSecurityGuardsTest {

    @Test
    fun stepUpDecisionMatrix_enforcesSensitivityAndAdminRole() {
        assertEquals(
            StepUpChallengeType.NONE,
            EnterpriseSecurityGuards.resolveStepUpDecision("View", StepUpSensitivity.LOW, hasPinConfigured = false, isAdmin = false).required
        )
        assertEquals(
            StepUpChallengeType.PIN,
            EnterpriseSecurityGuards.resolveStepUpDecision("Change PIN", StepUpSensitivity.PIN_OR_REAUTH, hasPinConfigured = true, isAdmin = false).required
        )
        assertEquals(
            StepUpChallengeType.GOOGLE_REAUTH,
            EnterpriseSecurityGuards.resolveStepUpDecision("Change PIN", StepUpSensitivity.PIN_OR_REAUTH, hasPinConfigured = false, isAdmin = false).required
        )
        assertEquals(
            StepUpChallengeType.DENIED,
            EnterpriseSecurityGuards.resolveStepUpDecision("Restore Backup", StepUpSensitivity.STRICT_ADMIN_REAUTH, hasPinConfigured = true, isAdmin = false).required
        )
        assertEquals(
            StepUpChallengeType.PIN,
            EnterpriseSecurityGuards.resolveStepUpDecision("Restore Backup", StepUpSensitivity.STRICT_ADMIN_REAUTH, hasPinConfigured = true, isAdmin = true).required
        )
        assertEquals(
            StepUpChallengeType.GOOGLE_REAUTH,
            EnterpriseSecurityGuards.resolveStepUpDecision("Restore Backup", StepUpSensitivity.STRICT_ADMIN_REAUTH, hasPinConfigured = false, isAdmin = true).required
        )
    }

    @Test
    fun sanitizeAuthErrorMessage_preventsAccountEnumeration() {
        val a = EnterpriseSecurityGuards.sanitizeAuthErrorMessage("auth/user-not-found: no account for bob@gvpl.in")
        val b = EnterpriseSecurityGuards.sanitizeAuthErrorMessage("auth/wrong-password for admin@gvpl.in")
        assertEquals(a, b)
        assertFalse(a.contains("bob@gvpl.in"))
        assertFalse(a.contains("admin@gvpl.in"))
    }

    @Test
    fun scrubSensitiveSecrets_redactsApiKeysTokensAndPins() {
        val raw = "Failed AIzaSyD1234567890abcdef nvapi-1234567890abcdef Bearer eyJhbGciOiJIUzI1NiJ9.token pin=123456 ?key=abcdef12345678"
        val scrubbed = EnterpriseSecurityGuards.scrubSensitiveSecrets(raw)
        assertFalse(scrubbed.contains("AIzaSyD"))
        assertFalse(scrubbed.contains("nvapi-123456"))
        assertFalse(scrubbed.contains("eyJhbGciOi"))
        assertFalse(scrubbed.contains("123456"))
        assertFalse(scrubbed.contains("abcdef12345678"))
        assertTrue(scrubbed.contains("[REDACTED]"))
    }

    @Test
    fun validateOutboundUrl_blocksSsrfMetadataPrivateAndUnsafeSchemes() {
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("file:///etc/passwd").allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("javascript:alert(1)").allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("data:text/html,<script>").allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("https://user:pass@api.github.com/repos").allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("http://169.254.169.254/latest/meta-data", allowLanBridge = true).allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("https://metadata.google.internal/computeMetadata/v1", allowLanBridge = true).allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("http://192.168.1.50:8080/api", allowLanBridge = false).allowed)
        assertTrue(EnterpriseSecurityGuards.validateOutboundUrl("http://192.168.1.50:8080/api", allowLanBridge = true).allowed)
        assertFalse(EnterpriseSecurityGuards.validateOutboundUrl("https://evil.example.com/hook", requireTrustedHost = true).allowed)
        assertTrue(EnterpriseSecurityGuards.validateOutboundUrl("https://api.github.com/repos/gvpl/erp", requireTrustedHost = true).allowed)
    }

    @Test
    fun validateUploadFile_enforcesMagicBytesAndBlocksSpoofedSvgHtml() {
        val fakePdf = "<html><script>alert(1)</script></html>".toByteArray()
        assertFalse(
            EnterpriseSecurityGuards.validateUploadFile("report.pdf", "application/pdf", fakePdf).valid
        )
        val realPdf = "%PDF-1.7\n1 0 obj\n".toByteArray()
        val okPdf = EnterpriseSecurityGuards.validateUploadFile("tc.pdf", "application/pdf", realPdf)
        assertTrue(okPdf.valid)
        assertEquals(UploadFileKind.PDF, okPdf.detectedKind)

        val svgBytes = "<svg onload=alert(1)></svg>".toByteArray()
        assertFalse(
            EnterpriseSecurityGuards.validateUploadFile("logo.svg", "image/svg+xml", svgBytes).valid
        )
        val jsonBytes = """{"schemaVersion":"2.0","collections":{}}""".toByteArray()
        assertTrue(
            EnterpriseSecurityGuards.validateUploadFile(
                fileName = "backup.json",
                mimeType = "application/json",
                bytes = jsonBytes,
                allowedKinds = setOf(UploadFileKind.JSON)
            ).valid
        )
    }

    @Test
    fun bridgeReplayGuard_acceptsFreshAndRejectsTamperedExpiredAndReplayed() {
        var now = 1_700_000_000_000L
        val guard = BridgeReplayGuard(windowMs = 120_000L, nowProvider = { now })
        val secret = "gvpl-bridge-secret-key"

        val valid = EnterpriseSecurityGuards.signBridgeEnvelope("""{"cmd":"ping"}""", secret, now, "nonce_0001_fresh")
        assertTrue(guard.verifyEnvelope(valid, secret).accepted)

        // Replay rejected
        assertFalse(guard.verifyEnvelope(valid, secret).accepted)

        // Tampered payload rejected
        val tampered = valid.copy(nonce = "nonce_0002_tamper", payloadJson = """{"cmd":"drop"}""")
        assertFalse(guard.verifyEnvelope(tampered, secret).accepted)

        // Expired timestamp rejected
        val expired = EnterpriseSecurityGuards.signBridgeEnvelope("""{"cmd":"ping"}""", secret, now - 300_000L, "nonce_0003_old")
        assertFalse(guard.verifyEnvelope(expired, secret).accepted)
    }

    @Test
    fun escapeCsvCellSafe_neutralizesFormulaInjectionWithoutBreakingNumbers() {
        assertEquals("'=CMD|' /C calc'!A0", EnterpriseSecurityGuards.escapeCsvCellSafe("=CMD|' /C calc'!A0"))
        assertEquals("'+1+2", EnterpriseSecurityGuards.escapeCsvCellSafe("+1+2"))
        assertEquals("'@SUM(A1)", EnterpriseSecurityGuards.escapeCsvCellSafe("@SUM(A1)"))
        assertEquals("-42.5", EnterpriseSecurityGuards.escapeCsvCellSafe(-42.5))
    }

    @Test
    fun presenceRevokedSessions_detectedAndFilteredOutOfActiveList() {
        val now = 1_700_000_000_000L
        val recentTs = Timestamp(Date(now - 10_000L))
        val activeCurrent = PresenceSessionRecord(
            id = "u1_d1_s1",
            uid = "u1",
            deviceId = "d1",
            sessionId = "s1",
            platform = "android",
            status = "online",
            displayName = "Admin One",
            role = "admin",
            lastSeen = recentTs
        )
        val activeRemote = PresenceSessionRecord(
            id = "u2_d2_s2",
            uid = "u2",
            deviceId = "d2",
            sessionId = "s2",
            platform = "web",
            status = "online",
            displayName = "Operator Two",
            role = "staff",
            lastSeen = recentTs
        )
        val revokedRemote = PresenceSessionRecord(
            id = "u3_d3_s3",
            uid = "u3",
            deviceId = "d3",
            sessionId = "s3",
            platform = "desktop",
            status = "revoked",
            displayName = "Old PC",
            role = "staff",
            lastSeen = recentTs
        )

        assertTrue(PresenceEngine.isPresenceSessionRevoked(revokedRemote))
        assertFalse(PresenceEngine.isPresenceSessionRevoked(activeCurrent))

        val listed = PresenceEngine.listActiveDeviceSessions(
            sessions = listOf(revokedRemote, activeRemote, activeCurrent),
            currentSessionDocId = "u1_d1_s1",
            currentSessionId = "s1",
            nowMs = now
        )
        assertEquals(2, listed.size)
        assertEquals("s1", listed.first().sessionId)
        assertTrue(listed.first().isCurrentDevice)
        assertFalse(listed.any { it.sessionId == "s3" })
    }
}
