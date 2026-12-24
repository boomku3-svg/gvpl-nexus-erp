package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ChecksumAlgorithm
import com.example.data.ChecksumVerifyResult
import com.example.updater.GitHubUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubUpdaterTest {

    @Test
    fun computeDigestsAndVerifyDownloadedApkChecksumDetailed_verifiesSha256AndSha1() {
        val tempFile = File.createTempFile("gvpl-test-apk", ".apk")
        try {
            val payload = ByteArray(2048) { idx -> (idx % 251).toByte() }
            payload[0] = 0x50
            payload[1] = 0x4B
            payload[2] = 0x03
            payload[3] = 0x04
            tempFile.writeBytes(payload)

            val expectedSha256 = MessageDigest.getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }
            val expectedSha1 = MessageDigest.getInstance("SHA-1")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

            assertEquals(expectedSha256, GitHubUpdater.computeFileSha256(tempFile))
            assertEquals(expectedSha1, GitHubUpdater.computeFileSha1(tempFile))

            val sha256Res = GitHubUpdater.verifyDownloadedApkChecksumDetailed(
                apkFile = tempFile,
                expectedSha256 = "  ${expectedSha256.uppercase()} \n",
                expectedSha1 = "0".repeat(40)
            )
            assertEquals(ChecksumVerifyResult.MATCH, sha256Res.status)
            assertEquals(ChecksumAlgorithm.SHA256, sha256Res.algorithm)

            val sha1FallbackRes = GitHubUpdater.verifyDownloadedApkChecksumDetailed(
                apkFile = tempFile,
                expectedSha256 = "",
                expectedSha1 = expectedSha1.uppercase()
            )
            assertEquals(ChecksumVerifyResult.MATCH, sha1FallbackRes.status)
            assertEquals(ChecksumAlgorithm.SHA1, sha1FallbackRes.algorithm)

            val mismatchRes = GitHubUpdater.verifyDownloadedApkChecksumDetailed(
                apkFile = tempFile,
                expectedSha256 = "f".repeat(64),
                expectedSha1 = expectedSha1
            )
            assertEquals(ChecksumVerifyResult.MISMATCH, mismatchRes.status)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun validateApkArchiveError_rejectsHtmlPayloadsAndCorruptFiles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val htmlFile = File.createTempFile("captive-portal", ".apk")
        try {
            htmlFile.writeText("<html><body>Sign in to Wi-Fi</body></html>".repeat(50))
            val err = GitHubUpdater.validateApkArchiveError(context, htmlFile)
            assertNotNull(err)
            assertTrue(err.orEmpty().contains("ZIP/APK header", ignoreCase = true))
        } finally {
            htmlFile.delete()
        }
    }
}
