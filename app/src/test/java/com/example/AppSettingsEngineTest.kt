package com.example

import com.example.data.AccentPalette
import com.example.data.AppSettingsEngine
import com.example.data.AppSettingsState
import com.example.data.ChecksumVerifyResult
import com.example.data.DisplayMode
import com.example.data.SettingsResetCategory
import com.example.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsEngineTest {

    @Test
    fun validateGithubRepo_acceptsValidAndRejectsInvalid() {
        val valid = AppSettingsEngine.validateGithubRepo("boomku3-svg", "gvpl-nexus-erp")
        assertTrue(valid.ok)
        assertEquals("boomku3-svg", valid.owner)
        assertEquals("gvpl-nexus-erp", valid.repo)

        assertFalse(AppSettingsEngine.validateGithubRepo("", "gvpl-nexus-erp").ok)
        assertFalse(AppSettingsEngine.validateGithubRepo("owner/extra", "repo").ok)
        assertFalse(AppSettingsEngine.validateGithubRepo("bad owner", "repo").ok)
        assertFalse(AppSettingsEngine.validateGithubRepo("-leading", "repo").ok)
    }

    @Test
    fun verifyChecksum_handlesSkippedMatchAndMismatch() {
        val hash = "a94a8fe5ccb19ba61c4c0873d391e987982fbbd3"
        assertEquals(ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH, AppSettingsEngine.verifyChecksum("", hash))
        assertEquals(ChecksumVerifyResult.MATCH, AppSettingsEngine.verifyChecksum(hash.uppercase(), hash))
        assertEquals(ChecksumVerifyResult.MISMATCH, AppSettingsEngine.verifyChecksum(hash, "0000000000000000000000000000000000000000"))
        assertEquals(ChecksumVerifyResult.MISMATCH, AppSettingsEngine.verifyChecksum("short", hash))
    }

    @Test
    fun verifyBestChecksum_prefersSha256AndSupportsSha1Fallback() {
        val sha1 = "a94a8fe5ccb19ba61c4c0873d391e987982fbbd3"
        val sha256 = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"

        val bothMatch = AppSettingsEngine.verifyBestChecksum(
            expectedSha256 = " $sha256 \n".uppercase(),
            actualSha256 = sha256,
            expectedSha1 = sha1,
            actualSha1 = sha1
        )
        assertEquals(ChecksumVerifyResult.MATCH, bothMatch.status)
        assertEquals(com.example.data.ChecksumAlgorithm.SHA256, bothMatch.algorithm)

        val sha256Mismatch = AppSettingsEngine.verifyBestChecksum(
            expectedSha256 = sha256,
            actualSha256 = "0".repeat(64),
            expectedSha1 = sha1,
            actualSha1 = sha1
        )
        assertEquals(ChecksumVerifyResult.MISMATCH, sha256Mismatch.status)
        assertEquals(com.example.data.ChecksumAlgorithm.SHA256, sha256Mismatch.algorithm)

        val sha1Fallback = AppSettingsEngine.verifyBestChecksum(
            expectedSha256 = "",
            actualSha256 = "",
            expectedSha1 = " $sha1 ".uppercase(),
            actualSha1 = sha1
        )
        assertEquals(ChecksumVerifyResult.MATCH, sha1Fallback.status)
        assertEquals(com.example.data.ChecksumAlgorithm.SHA1, sha1Fallback.algorithm)

        val skipped = AppSettingsEngine.verifyBestChecksum("", "", "", "")
        assertEquals(ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH, skipped.status)
        assertEquals(com.example.data.ChecksumAlgorithm.NONE, skipped.algorithm)
    }

    @Test
    fun hasZipMagicHeader_andReleaseVersionComparison() {
        assertTrue(AppSettingsEngine.hasZipMagicHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14)))
        assertFalse(AppSettingsEngine.hasZipMagicHeader("<!DOCTYPE html>".toByteArray()))
        assertFalse(AppSettingsEngine.hasZipMagicHeader(byteArrayOf(0x50, 0x4B)))

        assertTrue(AppSettingsEngine.isReleaseNewer(3070, "3.0.70", 3068, "3.0.68"))
        assertFalse(AppSettingsEngine.isReleaseNewer(3070, "3.0.70", 3070, "3.0.70"))
        assertFalse(AppSettingsEngine.isReleaseNewer(3068, "3.0.68", 3070, "3.0.70"))
        // API fallback without Build NNN uses semantic version comparison
        assertTrue(AppSettingsEngine.isReleaseNewer(0, "3.0.70", 3068, "3.0.68"))
        assertFalse(AppSettingsEngine.isReleaseNewer(0, "3.0.68", 3068, "3.0.68"))
    }

    @Test
    fun shouldShowUpdate_respectsSkipOnlyForBackgroundChecks() {
        assertFalse(AppSettingsEngine.shouldShowUpdate(remoteVersionCode = 10, currentVersionCode = 10, skippedVersionCode = 0, manualOrNotification = true))
        assertFalse(AppSettingsEngine.shouldShowUpdate(remoteVersionCode = 11, currentVersionCode = 10, skippedVersionCode = 11, manualOrNotification = false))
        assertTrue(AppSettingsEngine.shouldShowUpdate(remoteVersionCode = 11, currentVersionCode = 10, skippedVersionCode = 11, manualOrNotification = true))
        assertTrue(AppSettingsEngine.shouldShowUpdate(remoteVersionCode = 12, currentVersionCode = 10, skippedVersionCode = 11, manualOrNotification = false))
    }

    @Test
    fun isQuietHoursActive_supportsSameDayAndOvernight() {
        // Overnight 22:00 -> 07:00
        assertTrue(AppSettingsEngine.isQuietHoursActive(true, "22:00", "07:00", 23 * 60))
        assertTrue(AppSettingsEngine.isQuietHoursActive(true, "22:00", "07:00", 6 * 60 + 30))
        assertFalse(AppSettingsEngine.isQuietHoursActive(true, "22:00", "07:00", 12 * 60))
        // Same-day 09:00 -> 17:00
        assertTrue(AppSettingsEngine.isQuietHoursActive(true, "09:00", "17:00", 10 * 60))
        assertFalse(AppSettingsEngine.isQuietHoursActive(true, "09:00", "17:00", 18 * 60))
        // Disabled or invalid
        assertFalse(AppSettingsEngine.isQuietHoursActive(false, "22:00", "07:00", 23 * 60))
        assertFalse(AppSettingsEngine.isQuietHoursActive(true, "99:00", "07:00", 23 * 60))
        assertFalse(AppSettingsEngine.isQuietHoursActive(true, "10:00", "10:00", 10 * 60))
    }

    @Test
    fun shouldAutoLockOnResume_enforcesTimeout() {
        assertFalse(AppSettingsEngine.shouldAutoLockOnResume(false, "hash", 0, 1000L))
        assertFalse(AppSettingsEngine.shouldAutoLockOnResume(true, "", 0, 1000L))
        assertTrue(AppSettingsEngine.shouldAutoLockOnResume(true, "hash", 0, 100L))
        assertFalse(AppSettingsEngine.shouldAutoLockOnResume(true, "hash", 5, 4 * 60_000L))
        assertTrue(AppSettingsEngine.shouldAutoLockOnResume(true, "hash", 5, 5 * 60_000L))
    }

    @Test
    fun buildExportFilename_andFormatBytes() {
        assertEquals("GVPL_Items_2026-12-22.csv", AppSettingsEngine.buildExportFilename("GVPL Items", ".csv", true, "2026-12-22"))
        assertEquals("GVPL_Items.csv", AppSettingsEngine.buildExportFilename("GVPL Items", "csv", false, "2026-12-22"))
        assertEquals("0 KB", AppSettingsEngine.formatBytes(0L))
        assertEquals("2.0 MB", AppSettingsEngine.formatBytes(2L * 1024L * 1024L))
    }

    @Test
    fun parseBackupPreview_validatesAndroidAndWebSchemas() {
        val androidJson = """
            {
              "app": "GVPL Nexus ERP",
              "schemaVersion": 2,
              "exportedAt": "2026-12-22T10:00:00Z",
              "collections": {
                "items": [{"id":"1"},{"id":"2"}],
                "parties": [{"id":"p1"}],
                "unknown_col": [{"id":"x"}]
              }
            }
        """.trimIndent()
        val p1 = AppSettingsEngine.parseBackupPreview(androidJson)
        assertTrue(p1.ok)
        assertEquals("2", p1.schemaVersion)
        assertEquals(3, p1.totalDocuments)
        assertEquals(1, p1.warnings.size)

        val webJson = """
            {
              "schemaVersion": "GVPL_NEXUS_BACKUP_V4",
              "workspaceId": "gvpl-prod",
              "exportedAt": "2026-12-22",
              "collections": { "prcs": [{"id":"r1"}] }
            }
        """.trimIndent()
        val p2 = AppSettingsEngine.parseBackupPreview(webJson)
        assertTrue(p2.ok)
        assertEquals("GVPL_NEXUS_BACKUP_V4", p2.schemaVersion)
        assertEquals(1, p2.totalDocuments)

        assertFalse(AppSettingsEngine.parseBackupPreview("").ok)
        assertFalse(AppSettingsEngine.parseBackupPreview("{not json").ok)
        assertFalse(AppSettingsEngine.parseBackupPreview("""{"app":"test"}""").ok)
        assertFalse(AppSettingsEngine.parseBackupPreview("""{"collections":{"unknown":[{"id":"1"}]}}""").ok)

        val canonicalJson = """
            {
              "schemaVersion": "GVPL_NEXUS_BACKUP_V4",
              "collections": {
                "ai_learning_memory": [{"id":"m1"}],
                "ai_config": [{"id":"main"}],
                "audit_logs": [{"id":"a1"}],
                "members": [{"id":"u1"}],
                "ai_learning_rules": [{"id":"stale"}]
              }
            }
        """.trimIndent()
        val pCanonical = AppSettingsEngine.parseBackupPreview(canonicalJson)
        assertTrue(pCanonical.ok)
        assertEquals(4, pCanonical.totalDocuments)
        assertEquals(1, pCanonical.warnings.size)
        assertTrue(pCanonical.warnings.first().contains("ai_learning_rules"))
    }

    @Test
    fun resetCategory_andSafeGlobalReset_preserveCloudProfileAndPin() {
        val customized = AppSettingsState(
            displayMode = DisplayMode.PC,
            themeMode = ThemeMode.DARK,
            accentPalette = AccentPalette.AMBER_FORGE,
            githubRepoOwner = "custom-org",
            githubRepoName = "custom-repo",
            skippedVersionCode = 99,
            alertsEnabled = false,
            pdfPaperSize = "LETTER",
            currencySymbol = "USD",
            pinLockEnabled = true,
            pinHash = "salted-hash-123",
            pinFailedAttempts = 4,
            pinLockoutUntilMs = 1_900_000_000_000L,
            autoLockMinutes = 1,
            requirePinForDelete = true,
            requirePinForExport = true,
            activeStorageProfile = "BACKUP",
            customFirebaseProjectId = "gvpl-backup",
            customFirebaseApiKey = "backup-key",
            driveLinked = true,
            driveAccountEmail = "ops@gvpl.example"
        )

        val displayReset = AppSettingsEngine.resetCategory(customized, SettingsResetCategory.DISPLAY)
        assertEquals(DisplayMode.AUTO, displayReset.displayMode)
        assertEquals(ThemeMode.LIGHT, displayReset.themeMode)
        assertEquals("custom-org", displayReset.githubRepoOwner)

        val safeReset = AppSettingsEngine.resetGeneralPreservingSafeState(customized)
        assertEquals(DisplayMode.AUTO, safeReset.displayMode)
        assertEquals(ThemeMode.LIGHT, safeReset.themeMode)
        assertEquals("boomku3-svg", safeReset.githubRepoOwner)
        assertEquals(0, safeReset.skippedVersionCode)
        assertTrue(safeReset.alertsEnabled)
        assertEquals("A4", safeReset.pdfPaperSize)
        assertEquals("INR", safeReset.currencySymbol)

        // Preserved state
        assertTrue(safeReset.pinLockEnabled)
        assertEquals("salted-hash-123", safeReset.pinHash)
        assertEquals(4, safeReset.pinFailedAttempts)
        assertEquals(1_900_000_000_000L, safeReset.pinLockoutUntilMs)
        assertEquals(1, safeReset.autoLockMinutes)
        assertTrue(safeReset.requirePinForDelete)
        assertTrue(safeReset.requirePinForExport)
        assertEquals("BACKUP", safeReset.activeStorageProfile)
        assertEquals("gvpl-backup", safeReset.customFirebaseProjectId)
        assertEquals("backup-key", safeReset.customFirebaseApiKey)
        assertTrue(safeReset.driveLinked)
        assertEquals("ops@gvpl.example", safeReset.driveAccountEmail)
    }

    @Test
    fun buildDownloadRouteCandidates_enforcesMirrorHashGateAndApiStream() {
        val primary = "https://github.com/boomku3-svg/gvpl-nexus-erp/releases/download/latest/GVPL-Nexus-ERP.apk"
        val apiUrl = "https://api.github.com/repos/boomku3-svg/gvpl-nexus-erp/releases/assets/12345"

        val withoutHash = AppSettingsEngine.buildDownloadRouteCandidates(
            primaryUrl = primary,
            apiAssetUrl = apiUrl,
            hasVerifiedHash = false
        )
        assertEquals(2, withoutHash.size)
        assertEquals("Direct GitHub (IPv4)", withoutHash[0].first)
        assertEquals("GitHub API Stream", withoutHash[1].first)

        val withHash = AppSettingsEngine.buildDownloadRouteCandidates(
            primaryUrl = primary,
            apiAssetUrl = apiUrl,
            hasVerifiedHash = true
        )
        assertEquals(4, withHash.size)
        assertTrue(withHash[2].second.startsWith("https://ghfast.top/https://github.com/"))
        assertTrue(withHash[3].second.startsWith("https://gh-proxy.com/https://github.com/"))

        assertTrue(AppSettingsEngine.hasVerifiableManifestHash("a".repeat(64), ""))
        assertTrue(AppSettingsEngine.hasVerifiableManifestHash("", "b".repeat(40)))
        assertFalse(AppSettingsEngine.hasVerifiableManifestHash("short", "tiny"))

        assertEquals(0L, AppSettingsEngine.normalizeDownloadPartialBytes(500L, 400L))
        assertEquals(300L, AppSettingsEngine.normalizeDownloadPartialBytes(300L, 400L))
    }

    @Test
    fun parseBackupPreviewAndIntegrity_supportBothObjectMapAndArraySchemas() {
        val objectMapJson = """
            {
              "app": "GVPL Nexus ERP",
              "schemaVersion": "GVPL_NEXUS_BACKUP_V4",
              "workspaceId": "gvpl-prod",
              "exportedAt": "2026-12-30T00:00:00Z",
              "collections": {
                "items": {
                  "item_1": {"itemCode": "V-01", "itemName": "Gate Valve"},
                  "item_2": {"itemCode": "V-02", "itemName": "Globe Valve"}
                },
                "parties": [
                  {"id": "p1", "companyName": "Alpha Valves"}
                ]
              }
            }
        """.trimIndent()
        val preview = AppSettingsEngine.parseBackupPreview(objectMapJson)
        assertTrue(preview.ok)
        assertEquals(3, preview.totalDocuments)

        val integrity = AppSettingsEngine.verifyBackupBundleIntegrity(objectMapJson)
        assertTrue(integrity.valid)
        assertEquals(3, integrity.totalDocuments)
        assertEquals(2, integrity.verifiedCollections)
        assertEquals(0, integrity.malformedDocs)

        val malformedJson = """
            {
              "schemaVersion": "GVPL_NEXUS_BACKUP_V4",
              "collections": {
                "items": {
                  "": {"itemName": "Blank Key"},
                  "bad_doc": "not-an-object"
                },
                "parties": [123]
              }
            }
        """.trimIndent()
        val badReport = AppSettingsEngine.verifyBackupBundleIntegrity(malformedJson)
        assertFalse(badReport.valid)
        assertEquals(3, badReport.malformedDocs)
        assertTrue(badReport.errors.isNotEmpty())
    }
}
