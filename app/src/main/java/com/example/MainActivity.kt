package com.example

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppSettingsRepository
import com.example.data.AppSettingsState
import com.example.data.DisplayMode
import com.example.data.OrientationLock
import com.example.data.ThemeMode
import com.example.ui.ErpRootApp
import com.example.ui.components.ErpFormatters
import com.example.ui.theme.GvplNexusTheme
import com.example.updater.EXTRA_OPEN_UPDATE_DIALOG
import com.example.updater.GitHubUpdater
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val updateNotificationTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        if (intent?.getBooleanExtra(EXTRA_OPEN_UPDATE_DIALOG, false) == true) {
            updateNotificationTrigger.intValue += 1
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        setContent {
            val settingsRepo = remember { AppSettingsRepository(applicationContext) }
            val loadedPair by remember(settingsRepo) {
                settingsRepo.settingsFlow.map { it to true }
            }.collectAsStateWithLifecycle(initialValue = AppSettingsState() to false)
            val appSettings = loadedPair.first
            val settingsLoaded = loadedPair.second
            val scope = rememberCoroutineScope()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (appSettings.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
            }

            // Apply system bar contrast dynamically for Light/Dark Mode
            LaunchedEffect(isDark) {
                val barStyle = if (isDark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            // Apply Screen Orientation Lock
            LaunchedEffect(appSettings.orientationLock) {
                requestedOrientation = when (appSettings.orientationLock) {
                    OrientationLock.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    OrientationLock.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    OrientationLock.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }

            // Apply Keep Screen Awake flag
            LaunchedEffect(appSettings.keepScreenAwake) {
                if (appSettings.keepScreenAwake) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            // Sync global currency, date, CSV & privacy formatters
            LaunchedEffect(
                appSettings.currencySymbol,
                appSettings.showCurrencyDecimals,
                appSettings.showCompactNumbers,
                appSettings.maskFinancialValues,
                appSettings.dateFormatPattern,
                appSettings.csvDelimiter
            ) {
                ErpFormatters.activeCurrency = appSettings.currencySymbol
                ErpFormatters.showDecimals = appSettings.showCurrencyDecimals
                ErpFormatters.showCompact = appSettings.showCompactNumbers
                ErpFormatters.maskFinancial = appSettings.maskFinancialValues
                ErpFormatters.datePattern = appSettings.dateFormatPattern
                ErpFormatters.csvDelimiter = appSettings.csvDelimiter
            }

            // Schedule / update background GitHub Release check job only AFTER DataStore loads
            LaunchedEffect(settingsLoaded, appSettings.autoCheckUpdates, appSettings.notifyOnNewRelease, appSettings.backgroundCheckIntervalMinutes) {
                if (!settingsLoaded) return@LaunchedEffect
                val mins = if (appSettings.autoCheckUpdates && appSettings.notifyOnNewRelease) {
                    appSettings.backgroundCheckIntervalMinutes
                } else {
                    0
                }
                GitHubUpdater.scheduleBackgroundChecks(applicationContext, mins)
            }

            GvplNexusTheme(
                themeMode = appSettings.themeMode,
                accentPalette = appSettings.accentPalette,
                uiScale = appSettings.uiScale,
                fontScale = appSettings.fontScale,
                densityMode = appSettings.densityMode,
                highContrastBorders = appSettings.highContrastBorders,
                isPcModeForced = appSettings.displayMode == DisplayMode.PC
            ) {
                ErpRootApp(
                    appSettings = appSettings,
                    settingsLoaded = settingsLoaded,
                    onUpdateSettings = { transform ->
                        scope.launch { settingsRepo.update(transform) }
                    },
                    onResetSettings = {
                        scope.launch { settingsRepo.resetGeneralPreservingSafeState() }
                    },
                    updateNotificationTrigger = updateNotificationTrigger.intValue,
                    onQuitApp = { finishAffinity() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE_DIALOG, false)) {
            updateNotificationTrigger.intValue += 1
        }
    }
}
