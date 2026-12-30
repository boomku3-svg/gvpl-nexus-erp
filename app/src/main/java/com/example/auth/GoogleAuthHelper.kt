package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import java.security.MessageDigest
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.BuildConfig
import com.example.R
import com.example.data.GoogleDriveService
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthCredential
import com.google.firebase.auth.OAuthProvider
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
private const val EXPECTED_FIREBASE_SHA1 = "F4:5D:13:D9:FF:10:47:97:95:C6:19:37:94:C9:30:59:37:AD:85:AD"

@Suppress("DEPRECATION")
fun getInstalledApkSha1(context: Context): String? {
    return try {
        val pm = context.packageManager
        val pkgName = context.packageName
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        } ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { "%02X".format(it) }
    } catch (e: Exception) {
        Log.w("Auth", "Could not read APK SHA-1: ${e.message}")
        null
    }
}

private fun buildSigningKeyMismatchMessage(context: Context, fallbackMsg: String): String {
    val installedSha1 = getInstalledApkSha1(context)
    val isMismatch = installedSha1 != null && !installedSha1.equals(EXPECTED_FIREBASE_SHA1, ignoreCase = true)
    val looksLikeCertMismatch =
        fallbackMsg.contains("certificate hash", ignoreCase = true) ||
            (BuildConfig.DEBUG && fallbackMsg.contains("reauth", ignoreCase = true))
    return if (BuildConfig.DEBUG && (isMismatch || looksLikeCertMismatch)) {
        buildString {
            append("APK signing key does not match Firebase.\n")
            if (installedSha1 != null) {
                append("This APK SHA-1: $installedSha1\n")
            }
            append("Required SHA-1: $EXPECTED_FIREBASE_SHA1\n\n")
            append("Fastest fix: Download the APK from AI Studio (Settings -> Generate APK) and reinstall.\n")
            append("Or for GitHub builds: add repository secret DEBUG_KEYSTORE_BASE64 (copy contents of debug.keystore.base64 from AI Studio), rebuild, uninstall this APK, and install the new one.")
        }
    } else if (isMismatch || fallbackMsg.contains("certificate hash", ignoreCase = true)) {
        "This app build's signing key is not authorized for Google Sign-In. Please install the official signed release build or contact your administrator."
    } else {
        fallbackMsg.ifBlank { "Google Sign-In failed. Please verify internet connection and try again." }
    }
}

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

private suspend fun signInWithGoogleWebFallback(activity: Activity): Result<Unit> {
    return try {
        val pending = Firebase.auth.pendingAuthResult
        if (pending != null) {
            pending.await()
            return Result.success(Unit)
        }
        val provider = OAuthProvider.newBuilder("google.com")
            .addCustomParameter("prompt", "select_account")
            .build()
        Firebase.auth.startActivityForSignInWithProvider(activity, provider).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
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
    val pending = Firebase.auth.pendingAuthResult
    if (pending != null) {
        scope.launch {
            try {
                pending.await()
                if (Firebase.auth.currentUser != null) {
                    onAuthSuccess()
                } else {
                    onUnauthenticated()
                }
            } catch (_: Exception) {
                onUnauthenticated()
            }
        }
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
        onAuthError("Firebase is not configured in this APK build. Paste google-services.json or add GOOGLE_SERVICES_JSON in GitHub Actions Secrets.")
        return
    }
    val activity = context.findActivity() ?: run {
        onAuthError("Unable to launch Google Sign-In without an Activity context.")
        return
    }
    val clientId = resolveWebClientId(context)
    scope.launch {
        if (clientId == null) {
            // Directly use official Firebase Google OAuth if web client ID resource wasn't bundled
            signInWithGoogleWebFallback(activity).fold(
                onSuccess = { onAuthSuccess() },
                onFailure = { err ->
                    val errMsg = err.localizedMessage.orEmpty()
                    if (errMsg.contains("cancel", ignoreCase = true)) {
                        onAuthCancelled()
                    } else {
                        onAuthError(com.example.data.EnterpriseSecurityGuards.sanitizeAuthErrorMessage(errMsg))
                    }
                }
            )
            return@launch
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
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
            Log.w("Auth", "Credential Manager returned cancellation/error: ${e.message}", e)
            val msg = e.message.orEmpty()
            val isPlayServicesFailure = msg.contains("reauth", ignoreCase = true) ||
                msg.contains("16", ignoreCase = true) ||
                msg.contains("284", ignoreCase = true) ||
                msg.contains("failed", ignoreCase = true) ||
                msg.contains("developer", ignoreCase = true) ||
                msg.contains("sha", ignoreCase = true)
            if (isPlayServicesFailure) {
                // Auto-heal: fall back seamlessly to official Firebase Google OAuth in Chrome Custom Tab
                Log.i("Auth", "Auto-recovering from Credential Manager error via Firebase Google OAuth...")
                signInWithGoogleWebFallback(activity).fold(
                    onSuccess = { onAuthSuccess() },
                    onFailure = { fallbackErr ->
                        Log.e("Auth", "Firebase Google OAuth fallback failed", fallbackErr)
                        val fbMsg = fallbackErr.localizedMessage.orEmpty()
                        if (fbMsg.contains("cancel", ignoreCase = true)) {
                            onAuthCancelled()
                        } else {
                            onAuthError(
                                com.example.data.EnterpriseSecurityGuards.sanitizeAuthErrorMessage(
                                    buildSigningKeyMismatchMessage(context, fbMsg)
                                )
                            )
                        }
                    }
                )
            } else {
                onAuthCancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Credential Manager exception (${e.message}), attempting Firebase Google OAuth fallback", e)
            signInWithGoogleWebFallback(activity).fold(
                onSuccess = { onAuthSuccess() },
                onFailure = { fallbackErr ->
                    Log.e("Auth", "Google Sign-In fallback failed", fallbackErr)
                    val fbMsg = fallbackErr.localizedMessage.orEmpty()
                    if (fbMsg.contains("cancel", ignoreCase = true)) {
                        onAuthCancelled()
                    } else {
                        onAuthError(
                            com.example.data.EnterpriseSecurityGuards.sanitizeAuthErrorMessage(
                                buildSigningKeyMismatchMessage(context, fbMsg.ifBlank { e.localizedMessage.orEmpty() })
                            )
                        )
                    }
                }
            )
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
                FirebaseApp.getApps(context.applicationContext)
                    .firstOrNull { it.name == DRIVE_AUTH_APP_NAME }
                    ?.let { driveApp -> runCatching { FirebaseAuth.getInstance(driveApp).signOut() } }
                GoogleDriveService.clearSession()
                onSignOutComplete()
            }
        }
    }
}

/**
 * Step-up Google re-authentication for forgotten PIN recovery, App Lock disable,
 * and sensitive Admin/Checker overrides. Confirms the verified UID matches the active session.
 */
fun reauthenticateWithGoogleErp(
    context: Context,
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
    onCancelled: () -> Unit = {}
) {
    if (!isFirebaseReady(context)) {
        onError("Firebase is not ready. Please sign out and sign in again.")
        return
    }
    val currentUser = Firebase.auth.currentUser
    if (currentUser == null) {
        onError("No active Google session found. Please sign in again.")
        return
    }
    val activity = context.findActivity() ?: run {
        onError("Unable to open Google verification without an Activity context.")
        return
    }
    val expectedUid = currentUser.uid
    val clientId = resolveWebClientId(context)

    scope.launch {
        suspend fun webReauthFallback() {
            try {
                val provider = OAuthProvider.newBuilder("google.com")
                    .addCustomParameter("prompt", "select_account")
                    .apply {
                        currentUser.email?.takeIf { it.isNotBlank() }?.let { addCustomParameter("login_hint", it) }
                    }
                    .build()
                val res = currentUser.startActivityForReauthenticateWithProvider(activity, provider).await()
                if (res.user?.uid != null && res.user?.uid != expectedUid) {
                    onError("Verified Google account does not match the signed-in user.")
                } else {
                    onSuccess()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage.orEmpty()
                if (msg.contains("cancel", ignoreCase = true)) {
                    onCancelled()
                } else {
                    onError(buildSigningKeyMismatchMessage(context, msg.ifBlank { "Google re-authentication failed." }))
                }
            }
        }

        if (clientId == null) {
            webReauthFallback()
            return@launch
        }

        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                val res = currentUser.reauthenticateAndRetrieveData(GoogleAuthProvider.getCredential(token, null)).await()
                if (res.user?.uid != null && res.user?.uid != expectedUid) {
                    onError("Verified Google account does not match the signed-in user.")
                } else {
                    onSuccess()
                }
            } else {
                onError("Unexpected credential type returned.")
            }
        } catch (e: GetCredentialCancellationException) {
            val msg = e.message.orEmpty()
            val isPlayServicesFailure = msg.contains("reauth", ignoreCase = true) ||
                msg.contains("16", ignoreCase = true) ||
                msg.contains("284", ignoreCase = true) ||
                msg.contains("failed", ignoreCase = true) ||
                msg.contains("developer", ignoreCase = true) ||
                msg.contains("sha", ignoreCase = true)
            if (isPlayServicesFailure) {
                Log.w("Auth", "Re-auth Play Services failure (${e.message}), trying OAuth re-auth fallback")
                webReauthFallback()
            } else {
                Log.w("Auth", "Re-auth cancelled by user: ${e.message}")
                onCancelled()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Credential Manager re-auth failed (${e.message}), trying OAuth re-auth fallback")
            webReauthFallback()
        }
    }
}


const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
private const val DRIVE_AUTH_APP_NAME = "gvpl-drive-oauth"

sealed class DriveAuthAttempt {
    data class Token(val accessToken: String) : DriveAuthAttempt()
    data class NeedsResolution(val intentSenderRequest: IntentSenderRequest) : DriveAuthAttempt()
}

private fun getOrCreateIsolatedDriveAuth(context: Context): FirebaseAuth? {
    if (!isFirebaseReady(context)) return null
    val appCtx = context.applicationContext
    val primary = FirebaseApp.getApps(appCtx).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
        ?: FirebaseApp.getApps(appCtx).firstOrNull()
        ?: return null
    val driveApp = FirebaseApp.getApps(appCtx).firstOrNull { it.name == DRIVE_AUTH_APP_NAME }
        ?: FirebaseApp.initializeApp(appCtx, primary.options, DRIVE_AUTH_APP_NAME)
    return FirebaseAuth.getInstance(driveApp)
}

suspend fun requestGoogleDriveAuthorization(
    context: Context,
    forceAccountPicker: Boolean = false
): Result<DriveAuthAttempt> {
    val activity = context.findActivity()
        ?: return Result.failure(IllegalStateException("Activity context required to connect Google Drive."))

    // 1. Primary official Android AuthorizationClient flow (skipped when user explicitly chooses Switch Drive Account)
    if (!forceAccountPicker) {
        try {
            val authRequest = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
                .build()
            val authResult = Identity.getAuthorizationClient(activity).authorize(authRequest).await()
            if (authResult.hasResolution() && authResult.pendingIntent != null) {
                return Result.success(
                    DriveAuthAttempt.NeedsResolution(
                        IntentSenderRequest.Builder(authResult.pendingIntent!!.intentSender).build()
                    )
                )
            }
            val token = authResult.accessToken
            if (!token.isNullOrBlank()) {
                return Result.success(DriveAuthAttempt.Token(token))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("DriveAuth", "AuthorizationClient unavailable/failed (${e.message}), trying isolated Firebase OAuth fallback")
        }
    }

    // 2. Isolated secondary FirebaseApp OAuthProvider so users can authorize a separate Drive account independently
    val driveAuth = getOrCreateIsolatedDriveAuth(context)
        ?: return Result.failure(IllegalStateException("Firebase is not initialized for Google Drive OAuth."))
    return try {
        runCatching { driveAuth.signOut() }
        val provider = OAuthProvider.newBuilder("google.com")
            .setScopes(listOf(DRIVE_FILE_SCOPE))
            .addCustomParameter("prompt", "select_account consent")
            .addCustomParameter("include_granted_scopes", "true")
            .build()
        val authResult = driveAuth.pendingAuthResult?.await()
            ?: driveAuth.startActivityForSignInWithProvider(activity, provider).await()
        val accessToken = (authResult.credential as? OAuthCredential)?.accessToken
        if (!accessToken.isNullOrBlank()) {
            Result.success(DriveAuthAttempt.Token(accessToken))
        } else {
            Result.failure(IllegalStateException("Google Drive access token was not granted."))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(IllegalStateException(buildSigningKeyMismatchMessage(context, e.localizedMessage.orEmpty()), e))
    } finally {
        runCatching { driveAuth.signOut() }
    }
}

fun extractDriveTokenFromIntent(context: Context, data: Intent?): Result<String> {
    return try {
        val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
        val token = authResult.accessToken
        if (!token.isNullOrBlank()) {
            Result.success(token)
        } else {
            Result.failure(IllegalStateException("Google Drive permission was not granted."))
        }
    } catch (e: Exception) {
        Result.failure(e)
    }
}

suspend fun requestGoogleDriveSilentToken(context: Context): DriveAuthAttempt? {
    val activity = context.findActivity() ?: return null
    return try {
        val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
            .build()
        val authResult = Identity.getAuthorizationClient(activity).authorize(authRequest).await()
        if (authResult.hasResolution() && authResult.pendingIntent != null) {
            DriveAuthAttempt.NeedsResolution(
                IntentSenderRequest.Builder(authResult.pendingIntent!!.intentSender).build()
            )
        } else {
            authResult.accessToken?.takeIf { it.isNotBlank() }?.let { DriveAuthAttempt.Token(it) }
        }
    } catch (_: Exception) {
        null
    }
}

