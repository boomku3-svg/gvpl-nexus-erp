package com.example.updater

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.example.data.AppSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Runs periodically in the background (even when GVPL Nexus ERP is closed)
 * to detect new GitHub Releases and fire a system update notification.
 */
class UpdateCheckJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val appContext = applicationContext
        serviceScope.launch {
            try {
                val settingsRepo = AppSettingsRepository(appContext)
                val settings = settingsRepo.getCurrentSettings()
                if (!settings.autoCheckUpdates || !settings.notifyOnNewRelease) {
                    jobFinished(params, false)
                    return@launch
                }
                val result = GitHubUpdater.fetchLatestRelease(
                    repoOwner = settings.githubRepoOwner,
                    repoName = settings.githubRepoName
                )
                result.onSuccess { release ->
                    settingsRepo.update { it.copy(lastCheckedTimestamp = GitHubUpdater.nowTimestamp()) }
                    if (GitHubUpdater.isReleaseNewerThanInstalled(release) &&
                        release.versionCode > settings.lastNotifiedVersionCode
                    ) {
                        val notified = GitHubUpdater.showUpdateAvailableNotification(appContext, release)
                        if (notified) {
                            settingsRepo.update { it.copy(lastNotifiedVersionCode = release.versionCode) }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("UpdateJob", "Background update poll skipped: ${e.message}")
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        serviceScope.cancel()
        return true
    }
}

class BootUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val settings = AppSettingsRepository(context.applicationContext).getCurrentSettings()
                    if (settings.autoCheckUpdates) {
                        GitHubUpdater.scheduleBackgroundChecks(
                            context.applicationContext,
                            settings.backgroundCheckIntervalMinutes
                        )
                    }
                } catch (_: Exception) {
                    // Best-effort reschedule
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
