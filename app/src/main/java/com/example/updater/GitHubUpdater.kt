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
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.AppSettingsEngine
import com.example.data.ChecksumVerifyResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

const val EXTRA_OPEN_UPDATE_DIALOG = "gvpl_open_update_dialog"
const val EXTRA_UPDATE_VERSION_CODE = "gvpl_update_version_code"

private const val UPDATE_CHANNEL_ID = "gvpl_app_updates"
private const val UPDATE_NOTIFICATION_ID = 9021
private const val UPDATE_JOB_ID = 9022

data class ReleaseUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val releasePageUrl: String,
    val sizeBytes: Long = 0L,
    val releaseNotes: String = "",
    val publishedAt: String = "",
    val sha1: String = ""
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
        val checksumStatus: ChecksumVerifyResult = ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH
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

object GitHubUpdater {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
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

    suspend fun fetchLatestRelease(
        repoOwner: String,
        repoName: String
    ): Result<ReleaseUpdateInfo> = withContext(Dispatchers.IO) {
        val owner = repoOwner.trim().ifBlank { "boomku3-svg" }
        val repo = repoName.trim().ifBlank { "gvpl-nexus-erp" }
        val releasePageUrl = "https://github.com/$owner/$repo/releases/tag/latest"

        // 1. Try fast static update-manifest.json directly from GitHub Releases (no API rate limit)
        try {
            val manifestUrl = "https://github.com/$owner/$repo/releases/download/latest/update-manifest.json"
            val req = Request.Builder()
                .url(manifestUrl)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    if (body.trimStart().startsWith("{")) {
                        val json = JSONObject(body)
                        val verCode = json.optInt("versionCode", 0)
                        val verName = json.optString("versionName", "3.0.0")
                        val apkUrl = json.optString(
                            "apkUrl",
                            "https://github.com/$owner/$repo/releases/download/latest/GVPL-Nexus-ERP.apk"
                        )
                        if (verCode > 0 && apkUrl.isNotBlank()) {
                            return@withContext Result.success(
                                ReleaseUpdateInfo(
                                    versionCode = verCode,
                                    versionName = verName,
                                    apkUrl = apkUrl,
                                    releasePageUrl = releasePageUrl,
                                    sizeBytes = json.optLong("sizeBytes", 0L),
                                    releaseNotes = json.optString("releaseNotes", "Latest GVPL Nexus ERP release."),
                                    publishedAt = json.optString("publishedAt", ""),
                                    sha1 = json.optString("sha1", "")
                                )
                            )
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Updater", "Manifest direct fetch fallback to GitHub API: ${e.message}")
        }

        // 2. Fallback to GitHub public Releases API (pinned to Android 'latest' tag)
        try {
            val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/tags/latest"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                .build()
            client.newCall(req).execute().use { resp ->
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
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", apkUrl)
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                // Parse Build NNN from notes if present
                val buildMatch = Regex("Build\\s+(\\d+)", RegexOption.IGNORE_CASE).find(notes)
                val verMatch = Regex("v?(\\d+\\.\\d+\\.\\d+)").find(title)
                val parsedCode = buildMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: (BuildConfig.VERSION_CODE + 1)
                val parsedName = verMatch?.groupValues?.getOrNull(1) ?: title.removePrefix("GVPL Nexus ERP ").trim()

                return@withContext Result.success(
                    ReleaseUpdateInfo(
                        versionCode = parsedCode,
                        versionName = parsedName.ifBlank { "Latest" },
                        apkUrl = apkUrl,
                        releasePageUrl = htmlUrl,
                        sizeBytes = apkSize,
                        releaseNotes = notes,
                        publishedAt = publishedAt
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseUpdateInfo,
        onProgress: (progressPct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Remove older cached APKs to keep storage clean
            updatesDir.listFiles()?.forEach { old ->
                if (old.name.endsWith(".apk")) old.delete()
            }
            val targetFile = File(updatesDir, "GVPL-Nexus-ERP-v${release.versionCode}.apk")
            val tempFile = File(updatesDir, "GVPL-Nexus-ERP-downloading.tmp")
            if (tempFile.exists()) tempFile.delete()

            val request = Request.Builder()
                .url(release.apkUrl)
                .header("User-Agent", "GVPL-Nexus-ERP/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("APK download failed (HTTP ${response.code}).")
                    )
                }
                val body = response.body ?: return@withContext Result.failure(
                    IllegalStateException("Empty APK response from GitHub.")
                )
                val totalBytes = body.contentLength().takeIf { it > 0 } ?: release.sizeBytes
                var downloaded = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            if (!isActive) throw CancellationException("Download cancelled")
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val pct = if (totalBytes > 0) {
                                ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            if (pct != lastPct || downloaded == totalBytes) {
                                lastPct = pct
                                onProgress(pct, downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            tempFile.renameTo(targetFile)
            onProgress(100, targetFile.length(), targetFile.length())
            Result.success(targetFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Updater", "APK download failed", e)
            Result.failure(e)
        }
    }

    fun computeFileSha1(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return try {
            val md = MessageDigest.getInstance("SHA-1")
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
            Log.e("Updater", "Failed to compute APK SHA-1", e)
            ""
        }
    }

    fun verifyDownloadedApkChecksum(apkFile: File, expectedSha1: String): ChecksumVerifyResult {
        if (AppSettingsEngine.normalizeSha1(expectedSha1).isEmpty()) {
            return ChecksumVerifyResult.SKIPPED_NO_MANIFEST_HASH
        }
        val actual = computeFileSha1(apkFile)
        return AppSettingsEngine.verifyChecksum(expectedSha1, actual)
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

    fun verifyApkSignatureMatchesInstalled(context: Context, apkFile: File): Boolean {
        return try {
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
            if (archivePkg == null || archivePkg.packageName != context.packageName) {
                Log.e("Updater", "APK package mismatch: ${archivePkg?.packageName} != ${context.packageName}")
                return false
            }
            val installedDigests = extractPackageCertDigests(installedPkg)
            val archiveDigests = extractPackageCertDigests(archivePkg)
            if (installedDigests.isEmpty() || archiveDigests.isEmpty()) {
                Log.e("Updater", "Missing signing certificates during APK verification")
                return false
            }
            val matched = installedDigests.intersect(archiveDigests).isNotEmpty()
            if (!matched) {
                Log.e("Updater", "APK signing certificate mismatch — refusing install")
            }
            matched
        } catch (e: Exception) {
            Log.e("Updater", "APK signature verification failed", e)
            false
        }
    }

    fun installDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha1: String = ""
    ): ApkInstallResult {
        return try {
            if (!apkFile.exists() || apkFile.length() <= 0L) return ApkInstallResult.FAILED
            if (verifyDownloadedApkChecksum(apkFile, expectedSha1) == ChecksumVerifyResult.MISMATCH) {
                Log.e("Updater", "APK SHA-1 checksum mismatch against manifest — refusing install")
                apkFile.delete()
                return ApkInstallResult.CHECKSUM_MISMATCH
            }
            if (!verifyApkSignatureMatchesInstalled(context, apkFile)) {
                return ApkInstallResult.FAILED
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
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
            context.startActivity(installIntent)
            ApkInstallResult.LAUNCHED
        } catch (e: Exception) {
            Log.e("Updater", "Failed to launch APK installer", e)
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
            Log.w("Updater", "Retrying JobScheduler without persisted flag: ${e.message}")
            try {
                val fallback = JobInfo.Builder(UPDATE_JOB_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(intervalMs)
                    .build()
                scheduler.schedule(fallback)
            } catch (err: Exception) {
                Log.e("Updater", "JobScheduler failed: ${err.message}")
            }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        return AppSettingsEngine.formatBytes(bytes)
    }
}
