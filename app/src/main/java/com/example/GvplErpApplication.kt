package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val CRASH_PREFS = "gvpl_crash_guard_prefs"
private const val KEY_LAST_CRASH_MSG = "last_crash_summary"
private const val KEY_LAST_CRASH_AT = "last_crash_at"

private val SECRET_TOKEN_REGEX = Regex(
    "(ghp_[A-Za-z0-9_]{8,}|github_pat_[A-Za-z0-9_]{8,}|nvapi-[A-Za-z0-9_-]{8,}|sk-or-v1-[A-Za-z0-9_-]{8,}|sk-or-[A-Za-z0-9_-]{8,}|sk-[A-Za-z0-9_-]{12,}|AIza[0-9A-Za-z_-]{12,}|(?i)Bearer\\s+[A-Za-z0-9._\\-]{10,})"
)

fun sanitizeCrashText(raw: String?): String =
    com.example.data.EnterpriseSecurityGuards.scrubSensitiveSecrets(raw)
        .trim()
        .take(500)

object CrashGuardStore {
    fun recordCrash(context: Context, threadName: String, throwable: Throwable) {
        runCatching {
            val timestamp = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date())
            val summary = sanitizeCrashText(
                "${throwable::class.java.simpleName} on $threadName: ${throwable.localizedMessage ?: "Unexpected error"}"
            )
            context.applicationContext
                .getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_CRASH_MSG, summary)
                .putString(KEY_LAST_CRASH_AT, timestamp)
                .commit()
        }
    }

    fun consumeLastCrashNotice(context: Context): String? {
        return runCatching {
            val sp = context.applicationContext.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)
            val msg = sp.getString(KEY_LAST_CRASH_MSG, null)
            val at = sp.getString(KEY_LAST_CRASH_AT, null)
            if (msg.isNullOrBlank()) {
                null
            } else {
                sp.edit().remove(KEY_LAST_CRASH_MSG).remove(KEY_LAST_CRASH_AT).apply()
                if (!at.isNullOrBlank()) "[$at] $msg" else msg
            }
        }.getOrNull()
    }
}

class GvplErpApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("GvplCrashGuard", "Uncaught exception on ${thread.name}", throwable)
            CrashGuardStore.recordCrash(applicationContext, thread.name, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
