package com.example.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.ApkChecksumVerification
import com.example.data.AppSettingsEngine
import com.example.data.ChecksumAlgorithm
import com.example.data.ChecksumVerifyResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

const val EXTRA_OPEN_UPDATE_DIALOG = "gvpl_open_update_dialog"
const val EXTRA_UPDATE_VERSION_CODE = "gvpl_update_version_code"

private const val UPDATE_CHANNEL_ID = "gvpl_app_updates"
private const val UPDATE_NOTIFICATION_ID = 9021
private const val UPDATE_JOB_ID = 9022
private const val TAG = "Updater"

data class ReleaseUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releasePageUrl: String,
    val sizeBytes: Long = 0L,
    val releaseNotes: String = "",
    val publishedAt: String = "",
    val sha1: String = "",
    val sha256: String = "",
    val signingCertSha1: String = ""
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(
        val currentVersionName: String,
        val currentVersionCode: Int,
        val checkedAt: String
    ) : UpdateUiState
    data class UpdateAvailable(val release: ReleaseUpdateInfo) : UpdateUiState
    data class Downloading(
        val release: ReleaseUpdateInfo,
        val progressPct: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState
    data class ReadyToInstall(
        val release: ReleaseUpdateInfo,
        val apkFile: File,
        val needsPermissionPrompt: Boolean = false,
        val checksumStatus: ChecksumVerifyResult = ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH,
        val checksumAlgorithm: ChecksumAlgorithm = ChecksumAlgorithm.NONE
    ) : UpdateUiState
    data class Error(
        val message: String,
        val release: ReleaseUpdateInfo? = null
    ) : UpdateUiState
}

enum class ApkInstallResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    CHECKSUM_MISMATCH,
    FAILED
}

data class ApkDownloadFailure(
    val userMessage: String,
    val httpCode: Int = 0
)

object GitHubUpdater {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun nowTimestamp(): String = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US).format(Date())

    fun isOnWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun canInstallUnknownApps(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private suspend fun executeWithRetry(
        request: Request,
        maxAttempts: Int = 3
    ): Response {
        var lastError: IOException? = null
        for (attempt in 1..maxAttempts) {
            try {
                val resp = client.newCall(request).execute()
                if (resp.code in setOf(429, 500, 502, 503, 504) && attempt < maxAttempts) {
                    val code = resp.code
                    resp.close()
                    Log.w(TAG, "Transient HTTP $code on ${request.url.encodedPath} (attempt $attempt/$maxAttempts)")
                    delay(700L * attempt)
                    continue
                }
                return resp
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    Log.w(TAG, "Network error on attempt $attempt/$maxAttempts: ${e.message}")
                    delay(700L * attempt)
                }
            }
        }
        throw lastError ?: IOException("Network request failed after $maxAttempts attempts")
    }

    private fun parseManifestJson(
        body: String,
        owner: String,
        repo: String,
        releasePageUrl: String
    ): ReleaseUpdateInfo? {
        if (!body.trimStart().startsWith("{")) return null
        val json = JSONObject(body)
        val verCode = json.optInt("versionCode", 0)
        val verName = json.optString("versionName", "3.0.0").trim()
        val rawApkUrl = json.optString(
            "apkUrl",
            "https://github.com/$owner/$repo/releases/download/latest/GVPL-Nexus-ERP.apk"
        ).trim()
        val apkUrl = if (rawApkUrl.startsWith("https://", ignoreCase = true)) {
            rawApkUrl
        } else {
            "https://github.com/$owner/$repo/releases/download/latest/GVPL-Nexus-ERP.apk"
        }
        if (verCode <= 0 && verName.isBlank()) return null
        return ReleaseUpdateInfo(
            versionCode = verCode,
            versionName = verName.ifBlank { "3.0.0" },
            apkUrl = apkUrl,
            releasePageUrl = releasePageUrl,
            sizeBytes = json.optLong("sizeBytes", 0L).coerceAtLeast(0L),
            releaseNotes = json.optString("releaseNotes", "Latest GVPL Nexus ERP release."),
            publishedAt = json.optString("publishedAt", ""),
            sha1 = AppSettingsEngine.normalizeHexHash(json.optString("sha1", "")),
            sha256 = AppSettingsEngine.normalizeHexHash(json.optString("sha256", "")),
            signingCertSha1 = json.optString("signingCertSha1", "").trim()
        )
    }

    suspend fun fetchLatestRelease(
        repoOwner: String,
        repoName: String
    ): Result<ReleaseUpdateInfo> = withContext(Dispatchers.IO) {
        val owner = repoOwner.trim().ifBlank { AppSettingsEngine.DEFAULT_GITHUB_OWNER }
        val repo = repoName.trim().ifBlank { AppSettingsEngine.DEFAULT_GITHUB_REPO }
        val releasePageUrl = "https://github.com/$owner/$repo/releases/tag/latest"
        val cacheBuster = System.currentTimeMillis()

        // 1. Try static update-manifest.json with cache-busting query & no-cache headers
        try {
            val manifestUrl = "https://github.com/$owner/$repo/releases/download/latest/update-manifest.json?t=$cacheBuster"
            val req = Request.Builder()
                .url(manifestUrl)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache, no-store, max-age=0")
                .header("Pragma", "no-cache")
                .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                .build()
            executeWithRetry(req, maxAttempts = 2).use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    val parsed = parseManifestJson(body, owner, repo, releasePageUrl)
                    if (parsed != null) {
                        return@withContext Result.success(parsed)
                    }
                    Log.w(TAG, "Manifest JSON invalid or incomplete (HTTP ${resp.code})")
                } else {
                    Log.w(TAG, "Manifest direct fetch returned HTTP ${resp.code}")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Manifest direct fetch fallback to GitHub API: ${e.message}")
        }

        // 2. Fallback to GitHub public Releases API (pinned to Android 'latest' tag)
        try {
            val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/tags/latest"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                .build()
            executeWithRetry(req, maxAttempts = 2).use { resp ->
                if (!resp.isSuccessful) {
                    val hint = if (resp.code == 404) {
                        "No public GitHub release found for $owner/$repo. Ensure the repository is public and GitHub Actions published a release."
                    } else {
                        "GitHub check failed (HTTP ${resp.code})."
                    }
                    return@withContext Result.failure(IllegalStateException(hint))
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val title = json.optString("name", json.optString("tag_name", "Latest"))
                val notes = json.optString("body", "New GitHub release available.")
                val htmlUrl = json.optString("html_url", releasePageUrl)
                val publishedAt = json.optString("published_at", "")
                val assets = json.optJSONArray("assets")

                var apkUrl = "https://github.com/$owner/$repo/releases/download/latest/GVPL-Nexus-ERP.apk"
                var apkSize = 0L
                var apiSha256 = ""
                var manifestAssetUrl = ""

                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name")
                        val dlUrl = asset.optString("browser_download_url", "")
                        if (name.equals("update-manifest.json", ignoreCase = true) && dlUrl.isNotBlank()) {
                            manifestAssetUrl = dlUrl
                        } else if (name.equals("GVPL-Nexus-ERP.apk", ignoreCase = true) ||
                            (name.endsWith(".apk", ignoreCase = true) && apkSize == 0L)
                        ) {
                            if (dlUrl.isNotBlank()) apkUrl = dlUrl
                            apkSize = asset.optLong("size", 0L).coerceAtLeast(0L)
                            val rawDigest = asset.optString("digest", "")
                            if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                                apiSha256 = AppSettingsEngine.normalizeHexHash(rawDigest.removePrefix("sha256:"))
                            }
                        }
                    }
                }

                // If API listed update-manifest.json URL explicitly, attempt fetching it cleanly
                if (manifestAssetUrl.isNotBlank()) {
                    runCatching {
                        val mReq = Request.Builder()
                            .url("$manifestAssetUrl?t=$cacheBuster")
                            .header("Accept", "application/json")
                            .header("Cache-Control", "no-cache, no-store")
                            .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                            .build()
                        executeWithRetry(mReq, maxAttempts = 2).use { mResp ->
                            if (mResp.isSuccessful) {
                                parseManifestJson(mResp.body?.string().orEmpty(), owner, repo, htmlUrl)
                            } else null
                        }
                    }.getOrNull()?.let { manifestFromApi ->
                        return@withContext Result.success(manifestFromApi)
                    }
                }

                // Parse Build NNN and vX.Y.Z safely — NEVER fake VERSION_CODE + 1
                val buildMatch = Regex("Build\\s+(\\d+)", RegexOption.IGNORE_CASE).find(notes)
                val verMatch = Regex("v?(\\d+\\.\\d+\\.\\d+)").find(title)
                val parsedCode = buildMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val parsedName = verMatch?.groupValues?.getOrNull(1)
                    ?: title.removePrefix("GVPL Nexus ERP ").trim().ifBlank { BuildConfig.VERSION_NAME }

                return@withContext Result.success(
                    ReleaseUpdateInfo(
                        versionCode = parsedCode,
                        versionName = parsedName,
                        apkUrl = apkUrl,
                        releasePageUrl = htmlUrl,
                        sizeBytes = apkSize,
                        releaseNotes = notes,
                        publishedAt = publishedAt,
                        sha256 = apiSha256
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun isReleaseNewerThanInstalled(release: ReleaseUpdateInfo): Boolean {
        return AppSettingsEngine.isReleaseNewer(
            remoteVersionCode = release.versionCode,
            remoteVersionName = release.versionName,
            currentVersionCode = BuildConfig.VERSION_CODE,
            currentVersionName = BuildConfig.VERSION_NAME
        )
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseUpdateInfo,
        onProgress: (progressPct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean all old cached APKs and stale .tmp files before starting
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && (old.name.endsWith(".apk", true) || old.name.endsWith(".tmp", true))) {
                old.delete()
            }
        }
        val targetFile = File(updatesDir, "GVPL-Nexus-ERP-v${release.versionCode.coerceAtLeast(1)}.apk")
        val tempFile = File(updatesDir, "GVPL-Nexus-ERP-downloading-${System.currentTimeMillis()}.tmp")
        var httpStatus = 0
        var downloadedBytes = 0L

        try {
            val request = Request.Builder()
                .url(release.apkUrl)
                .header("Accept", "application/octet-stream, application/vnd.android.package-archive")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                .build()

            executeWithRetry(request, maxAttempts = 2).use { response ->
                httpStatus = response.code
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("APK download failed (HTTP $httpStatus from GitHub Releases).")
                    )
                }
                val contentType = response.header("Content-Type").orEmpty().lowercase(Locale.US)
                if (contentType.contains("text/html") ||
                    contentType.contains("application/json") ||
                    contentType.contains("text/plain")
                ) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Download blocked or redirected to '$contentType' (HTTP $httpStatus) instead of an APK binary. Check Wi-Fi captive portal or GitHub access."
                        )
                    )
                }
                val body = response.body ?: return@withContext Result.failure(
                    IllegalStateException("Empty APK response from GitHub (HTTP $httpStatus).")
                )
                val headerLength = body.contentLength()
                val totalBytes = headerLength.takeIf { it > 0L } ?: release.sizeBytes
                var lastPct = -1
                var checkedMagic = false

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        val magicBuf = ByteArray(4)
                        var magicCount = 0
                        while (true) {
                            if (!isActive) throw CancellationException("Download cancelled")
                            val read = input.read(buffer)
                            if (read == -1) break
                            if (!checkedMagic) {
                                val needed = (4 - magicCount).coerceAtMost(read)
                                System.arraycopy(buffer, 0, magicBuf, magicCount, needed)
                                magicCount += needed
                                if (magicCount == 4) {
                                    checkedMagic = true
                                    if (!AppSettingsEngine.hasZipMagicHeader(magicBuf)) {
                                        return@withContext Result.failure(
                                            IllegalStateException(
                                                "Downloaded stream is not a valid APK/ZIP archive (HTTP $httpStatus, Content-Type: ${contentType.ifBlank { "unknown" }})."
                                            )
                                        )
                                    }
                                }
                            }
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            val pct = if (totalBytes > 0L) {
                                ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (pct != lastPct || downloadedBytes == totalBytes) {
                                lastPct = pct
                                onProgress(pct, downloadedBytes, totalBytes)
                            }
                        }
                        output.fd.sync()
                        output.flush()
                    }
                }

                if (downloadedBytes <= 0L) {
                    return@withContext Result.failure(
                        IllegalStateException("Downloaded APK was empty (0 bytes, HTTP $httpStatus).")
                    )
                }
                if (headerLength > 0L && downloadedBytes != headerLength) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Incomplete download: received $downloadedBytes of $headerLength bytes (HTTP $httpStatus)."
                        )
                    )
                }
                if (release.sizeBytes > 0L && downloadedBytes != release.sizeBytes) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Package size mismatch: downloaded $downloadedBytes bytes, manifest expected ${release.sizeBytes} bytes (HTTP $httpStatus)."
                        )
                    )
                }
            }

            // Validate archive integrity & checksum BEFORE committing .tmp -> .apk
            val check = verifyDownloadedApkChecksumDetailed(tempFile, release.sha256, release.sha1)
            if (check.status == ChecksumVerifyResult.MISMATCH) {
                val diag = buildChecksumMismatchMessage(check, downloadedBytes, release.sizeBytes, httpStatus)
                Log.e(TAG, diag)
                return@withContext Result.failure(IllegalStateException(diag))
            }

            val pkgCheckError = validateApkArchiveError(context, tempFile, release.versionCode)
            if (pkgCheckError != null) {
                Log.e(TAG, pkgCheckError)
                return@withContext Result.failure(IllegalStateException(pkgCheckError))
            }

            if (targetFile.exists()) targetFile.delete()
            val promoted = tempFile.renameTo(targetFile) || run {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
                targetFile.exists()
            }
            if (!promoted || !targetFile.exists() || targetFile.length() <= 0L) {
                return@withContext Result.failure(
                    IllegalStateException("Could not save verified APK into app cache storage.")
                )
            }
            onProgress(100, targetFile.length(), targetFile.length())
            Result.success(targetFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "APK download failed (HTTP $httpStatus, bytes=$downloadedBytes)", e)
            Result.failure(e)
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    private fun buildChecksumMismatchMessage(
        check: ApkChecksumVerification,
        actualBytes: Long,
        expectedBytes: Long,
        httpStatus: Int
    ): String {
        val expShort = check.expectedHash.take(12).ifBlank { "missing" }
        val actShort = check.actualHash.take(12).ifBlank { "none" }
        val sizePart = if (expectedBytes > 0L) "$actualBytes/$expectedBytes bytes" else "$actualBytes bytes"
        val httpPart = if (httpStatus > 0) ", HTTP $httpStatus" else ""
        return "Security check failed: downloaded APK ${check.algorithm.label} checksum did not match the release manifest " +
            "(expected ${expShort}..., got ${actShort}..., $sizePart$httpPart). The cached file was removed."
    }

    fun computeFileDigest(file: File, algorithm: String): String {
        if (!file.exists() || !file.isFile) return ""
        return try {
            val md = MessageDigest.getInstance(algorithm)
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to compute APK $algorithm", e)
            ""
        }
    }

    fun computeFileSha1(file: File): String = computeFileDigest(file, "SHA-1")

    fun computeFileSha256(file: File): String = computeFileDigest(file, "SHA-256")

    fun verifyDownloadedApkChecksumDetailed(
        apkFile: File,
        expectedSha256: String,
        expectedSha1: String
    ): ApkChecksumVerification {
        val hasSha256 = AppSettingsEngine.normalizeHexHash(expectedSha256).isNotBlank()
        val hasSha1 = AppSettingsEngine.normalizeHexHash(expectedSha1).isNotBlank()
        if (!hasSha256 && !hasSha1) {
            return ApkChecksumVerification(
                status = ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH,
                algorithm = ChecksumAlgorithm.NONE
            )
        }
        val actualSha256 = if (hasSha256) computeFileSha256(apkFile) else ""
        val actualSha1 = if (!hasSha256 && hasSha1) computeFileSha1(apkFile) else ""
        return AppSettingsEngine.verifyBestChecksum(
            expectedSha256 = expectedSha256,
            actualSha256 = actualSha256,
            expectedSha1 = expectedSha1,
            actualSha1 = actualSha1
        )
    }

    fun verifyDownloadedApkChecksum(apkFile: File, expectedSha1: String): ChecksumVerifyResult {
        return verifyDownloadedApkChecksumDetailed(apkFile, expectedSha256 = "", expectedSha1 = expectedSha1).status
    }

    fun getUpdateCacheStats(context: Context): Pair<Int, Long> {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) return 0 to 0L
        val files = updatesDir.listFiles()?.filter { it.isFile && (it.name.endsWith(".apk") || it.name.endsWith(".tmp")) }.orEmpty()
        return files.size to files.sumOf { it.length() }
    }

    fun clearUpdateCache(context: Context): Long {
        val updatesDir = File(context.cacheDir, "updates")
        if (!updatesDir.exists()) return 0L
        var freed = 0L
        updatesDir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".apk") || f.name.endsWith(".tmp"))) {
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        return freed
    }

    private fun certSha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02X".format(it) }
    }

    private fun extractPackageCertDigests(pkgInfo: android.content.pm.PackageInfo?): Set<String> {
        if (pkgInfo == null) return emptySet()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo ?: return emptySet()
            val sigs = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            sigs?.map { certSha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.map { certSha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        }
    }

    fun validateApkArchiveError(
        context: Context,
        apkFile: File,
        expectedVersionCode: Int = 0
    ): String? {
        return try {
            if (!apkFile.exists() || apkFile.length() < 1024L) {
                return "Downloaded APK file is missing or corrupted (${apkFile.length()} bytes)."
            }
            val magic = ByteArray(4)
            FileInputStream(apkFile).use { input ->
                if (input.read(magic) < 4 || !AppSettingsEngine.hasZipMagicHeader(magic)) {
                    return "Downloaded file failed ZIP/APK header check."
                }
            }
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            val installedPkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, flags)
            }
            val archivePkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            }
            if (archivePkg == null) {
                return "Android PackageManager could not parse the downloaded APK archive."
            }
            if (archivePkg.packageName != context.packageName) {
                return "APK package ID mismatch (${archivePkg.packageName} != ${context.packageName})."
            }
            val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archivePkg)
            if (archiveVersionCode < BuildConfig.VERSION_CODE.toLong()) {
                return "Downloaded APK build ($archiveVersionCode) is older than installed build (${BuildConfig.VERSION_CODE}); refusing downgrade."
            }
            if (expectedVersionCode > 0 && archiveVersionCode != expectedVersionCode.toLong()) {
                Log.w(TAG, "Manifest versionCode ($expectedVersionCode) differs from archive versionCode ($archiveVersionCode)")
            }
            val installedDigests = extractPackageCertDigests(installedPkg)
            val archiveDigests = extractPackageCertDigests(archivePkg)
            if (installedDigests.isEmpty() || archiveDigests.isEmpty()) {
                return "Missing signing certificates on APK package."
            }
            if (installedDigests.intersect(archiveDigests).isEmpty()) {
                return "APK signing key does not match installed app (release vs debug keystore mismatch). Install via GitHub Releases browser download or match keystore."
            }
            null
        } catch (e: Exception) {
            Log.e(TAG, "APK validation exception", e)
            "APK package verification error: ${e.localizedMessage ?: "Unknown error"}"
        }
    }

    fun verifyApkSignatureMatchesInstalled(context: Context, apkFile: File): Boolean =
        validateApkArchiveError(context, apkFile) == null

    fun installDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha1: String = "",
        expectedSha256: String = ""
    ): ApkInstallResult {
        return try {
            if (!apkFile.exists() || apkFile.length() <= 0L) return ApkInstallResult.FAILED
            val check = verifyDownloadedApkChecksumDetailed(apkFile, expectedSha256, expectedSha1)
            if (check.status == ChecksumVerifyResult.MISMATCH) {
                Log.e(TAG, "Install aborted: ${check.algorithm.label} mismatch (expected=${check.expectedHash}, actual=${check.actualHash})")
                apkFile.delete()
                return ApkInstallResult.CHECKSUM_MISMATCH
            }
            val archiveErr = validateApkArchiveError(context, apkFile)
            if (archiveErr != null) {
                Log.e(TAG, "Install aborted: $archiveErr")
                return ApkInstallResult.FAILED
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (permIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(permIntent)
                }
                return ApkInstallResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (installIntent.resolveActivity(context.packageManager) == null) {
                Log.e(TAG, "No system package installer available to handle APK URI")
                return ApkInstallResult.FAILED
            }
            context.startActivity(installIntent)
            ApkInstallResult.LAUNCHED
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch APK installer", e)
            ApkInstallResult.FAILED
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                UPDATE_CHANNEL_ID,
                "GVPL App Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifies all installed devices when a new GVPL Nexus ERP update is pushed to GitHub."
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showUpdateAvailableNotification(context: Context, release: ReleaseUpdateInfo): Boolean {
        if (!hasNotificationPermission(context)) return false
        ensureNotificationChannel(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE_DIALOG, true)
            putExtra(EXTRA_UPDATE_VERSION_CODE, release.versionCode)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = "Version ${release.versionName} (Build ${release.versionCode}) is ready. Tap to download and install inside GVPL Nexus ERP."
        val notification = NotificationCompat.Builder(context, UPDATE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("GVPL Nexus ERP Update Ready (v${release.versionName})")
            .setContentText(bodyText)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("$bodyText\n${release.releaseNotes.take(180)}")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        nm.notify(UPDATE_NOTIFICATION_ID, notification)
        return true
    }

    fun scheduleBackgroundChecks(context: Context, intervalMinutes: Int) {
        val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
        if (intervalMinutes <= 0) {
            scheduler.cancel(UPDATE_JOB_ID)
            return
        }
        val intervalMs = (intervalMinutes.coerceAtLeast(15) * 60L * 1000L)
        val component = ComponentName(context, UpdateCheckJobService::class.java)
        val builder = JobInfo.Builder(UPDATE_JOB_ID, component)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(intervalMs)
            .setPersisted(true)
        try {
            scheduler.schedule(builder.build())
        } catch (e: Exception) {
            Log.w(TAG, "Retrying JobScheduler without persisted flag: ${e.message}")
            try {
                val fallback = JobInfo.Builder(UPDATE_JOB_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(intervalMs)
                    .build()
                scheduler.schedule(fallback)
            } catch (err: Exception) {
                Log.e(TAG, "JobScheduler failed: ${err.message}")
            }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        return AppSettingsEngine.formatBytes(bytes)
    }
}
