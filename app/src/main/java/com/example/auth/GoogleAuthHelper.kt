package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val PREFS_FIREBASE_RUNTIME = "gvpl_firebase_runtime_config"
private const val KEY_GOOGLE_SERVICES_JSON = "google_services_json"
private const val KEY_WEB_CLIENT_ID = "web_client_id"

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private data class ParsedGoogleServices(
    val options: FirebaseOptions,
    val webClientId: String?
)

private fun parseGoogleServicesJson(rawJson: String, packageName: String): ParsedGoogleServices {
    val root = JSONObject(rawJson.trim())
    val projectInfo = root.getJSONObject("project_info")
    val projectId = projectInfo.getString("project_id")
    val projectNumber = projectInfo.optString("project_number", "")
    val storageBucket = projectInfo.optString("storage_bucket", "")

    val clients = root.getJSONArray("client")
    require(clients.length() > 0) { "No Android client entries found in google-services.json." }

    var matchedClient = clients.getJSONObject(0)
    for (i in 0 until clients.length()) {
        val candidate = clients.getJSONObject(i)
        val pkg = candidate.optJSONObject("client_info")
            ?.optJSONObject("android_client_info")
            ?.optString("package_name")
        if (pkg == packageName) {
            matchedClient = candidate
            break
        }
    }

    val appId = matchedClient.getJSONObject("client_info").getString("mobilesdk_app_id")
    val apiKey = matchedClient.getJSONArray("api_key").getJSONObject(0).getString("current_key")

    var webClientId: String? = null
    val oauthClients = matchedClient.optJSONArray("oauth_client")
    if (oauthClients != null) {
        for (i in 0 until oauthClients.length()) {
            val oauth = oauthClients.getJSONObject(i)
            if (oauth.optInt("client_type") == 3) {
                webClientId = oauth.optString("client_id").takeIf { it.isNotBlank() }
                break
            }
        }
    }

    val builder = FirebaseOptions.Builder()
        .setApplicationId(appId)
        .setApiKey(apiKey)
        .setProjectId(projectId)
    if (projectNumber.isNotBlank()) builder.setGcmSenderId(projectNumber)
    if (storageBucket.isNotBlank()) builder.setStorageBucket(storageBucket)

    return ParsedGoogleServices(options = builder.build(), webClientId = webClientId)
}

fun saveAndInitializeFirebaseJson(context: Context, rawJson: String): Result<Unit> {
    return try {
        val appCtx = context.applicationContext
        val parsed = parseGoogleServicesJson(rawJson, appCtx.packageName)
        if (FirebaseApp.getApps(appCtx).isEmpty()) {
            FirebaseApp.initializeApp(appCtx, parsed.options)
        }
        appCtx.getSharedPreferences(PREFS_FIREBASE_RUNTIME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GOOGLE_SERVICES_JSON, rawJson.trim())
            .putString(KEY_WEB_CLIENT_ID, parsed.webClientId.orEmpty())
            .apply()
        Result.success(Unit)
    } catch (e: Exception) {
        Log.e("Auth", "Invalid google-services.json provided", e)
        Result.failure(e)
    }
}

fun isFirebaseReady(context: Context): Boolean {
    val appCtx = context.applicationContext
    if (FirebaseApp.getApps(appCtx).isNotEmpty()) return true
    try {
        if (FirebaseApp.initializeApp(appCtx) != null) return true
    } catch (e: Exception) {
        Log.w("Auth", "Default FirebaseApp init unavailable: ${e.message}")
    }
    val savedJson = appCtx.getSharedPreferences(PREFS_FIREBASE_RUNTIME, Context.MODE_PRIVATE)
        .getString(KEY_GOOGLE_SERVICES_JSON, null)
    if (!savedJson.isNullOrBlank()) {
        return try {
            val parsed = parseGoogleServicesJson(savedJson, appCtx.packageName)
            FirebaseApp.initializeApp(appCtx, parsed.options)
            true
        } catch (e: Exception) {
            Log.e("Auth", "Saved runtime Firebase config failed: ${e.message}")
            false
        }
    }
    return false
}

private fun resolveWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId != 0) {
        val fromRes = try {
            context.getString(resId).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        if (fromRes != null) return fromRes
    }
    return context.applicationContext
        .getSharedPreferences(PREFS_FIREBASE_RUNTIME, Context.MODE_PRIVATE)
        .getString(KEY_WEB_CLIENT_ID, null)
        ?.takeIf { it.isNotBlank() }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (!isFirebaseReady(context)) {
        onUnauthenticated()
        return
    }
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = resolveWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {}
) {
    if (!isFirebaseReady(context)) {
        onAuthError("Firebase is not configured in this APK build. Add GOOGLE_SERVICES_JSON in GitHub Actions Secrets and rebuild.")
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    val clientId = resolveWebClientId(context) ?: run {
        onAuthError("Firebase google-services.json is missing from this APK build. Add GOOGLE_SERVICES_JSON in GitHub Actions Secrets and rebuild.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or rejected: ${e.message}", e)
            val msg = e.message.orEmpty()
            val isPlayServicesFailure = msg.contains("reauth", ignoreCase = true) ||
                msg.contains("16", ignoreCase = true) ||
                msg.contains("284", ignoreCase = true) ||
                msg.contains("failed", ignoreCase = true) ||
                msg.contains("developer", ignoreCase = true)
            if (isPlayServicesFailure) {
                onAuthError(
                    "Google Sign-In rejected this APK's signing key ($msg). " +
                        "If built via GitHub Actions, add DEBUG_KEYSTORE_BASE64 (from debug.keystore.base64) and GOOGLE_SERVICES_JSON in GitHub Secrets, uninstall the old APK, and reinstall—or use Generate APK directly in AI Studio."
                )
            } else {
                onAuthCancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(e.localizedMessage ?: "Sign in failed. Please try again.")
        }
    }
}

fun signOutFromErp(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                if (isFirebaseReady(context)) {
                    Firebase.auth.signOut()
                }
                onSignOutComplete()
            }
        }
    }
}
