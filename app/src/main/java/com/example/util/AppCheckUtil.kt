package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "AppCheckInit"

// App Check contract keys. These strings are defined by the Firebase SDK and
// the runtime harness, so do not rename them.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

data class AppCheckRuntimeStatus(
    val firebaseInitialized: Boolean = false,
    val providerName: String = "UNINITIALIZED",
    val debugTokenProvided: Boolean = false,
    val tokenSource: String = "UNINITIALIZED",
    val configuredAtMillis: Long = 0L,
    val firebaseProjectId: String = "UNKNOWN",
    val firebaseAppIdPresent: Boolean = false,
    val packageMatchesBuildConfig: Boolean = true,
    val tokenAcquisitionState: String = "NOT_CHECKED",
    val tokenAcquisitionError: String = "NONE"
) {
    fun safeGuidance(): String {
        val base = when (tokenSource) {
            "INTENT_EXTRA" -> "Debug token passed via launch intent. Verify that UUID is registered in Firebase Console > App Check > Apps > Manage debug tokens."
            "PERSISTED_SECRET" -> "Using persisted debug secret. If HTTP 403 persists:\n$PHYSICAL_DEVICE_DEBUG_REGISTRATION_STEPS"
            "AUTO_GENERATED_LOGCAT_UUID" -> "No debug token passed via launch intent; DebugAppCheckProviderFactory auto-generates a local UUID in Logcat (tag DebugAppCheckProvider).\n$PHYSICAL_DEVICE_DEBUG_REGISTRATION_STEPS"
            "RECAPTCHA_ENTERPRISE" -> "Release attestation active via reCAPTCHA Enterprise."
            "PLAY_INTEGRITY" -> "Release attestation active via Play Integrity."
            "MISSING_SITE_KEY" -> "Release attestation provider unavailable. Configure Play Integrity SHA-256 fingerprint or recaptcha_site_key."
            "NO_FIREBASE_APP" -> "FirebaseApp not initialized on device. Verify app/google-services.json matches ${BuildConfig.APPLICATION_ID}."
            "INIT_ERROR" -> "App Check provider failed to initialize. Verify FirebaseApp setup and rebuild."
            else -> "App Check not initialized."
        }
        return if (tokenAcquisitionState == "TOKEN_FAILED" && tokenAcquisitionError != "NONE") {
            "Token exchange failed ($tokenAcquisitionError). $base"
        } else {
            base
        }
    }

    companion object {
        const val PHYSICAL_DEVICE_DEBUG_REGISTRATION_STEPS: String =
            "1) Launch this debug build on the physical device with Logcat filtered to tag DebugAppCheckProvider.\n" +
                "2) Copy the generated debug token UUID from Logcat (never commit or embed it in the APK).\n" +
                "3) Open Firebase Console > App Check > Apps > Yuzin Android app (${BuildConfig.APPLICATION_ID}) > Manage debug tokens.\n" +
                "4) Add and save the copied UUID with a device label.\n" +
                "5) Force-stop and relaunch Yuzin, then re-run Safe Diagnostics > TEST LIVE GEMINI."
    }
}

object AppCheckStatusTracker {
    @Volatile
    var latestStatus: AppCheckRuntimeStatus = AppCheckRuntimeStatus()
        internal set
}

fun configureAppCheck(
    context: Context,
    intent: Intent?,
    allowAutoInitFirebase: Boolean = true
) {
    val now = System.currentTimeMillis()
    val packageMatches = try {
        context.packageName == BuildConfig.APPLICATION_ID
    } catch (_: Exception) {
        false
    }
    try {
        // 1. Ensure FirebaseApp is initialized safely
        val app = try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                if (allowAutoInitFirebase) FirebaseApp.initializeApp(context) else null
            } else {
                FirebaseApp.getInstance()
            }
        } catch (e: Exception) {
            Log.w(TAG, "FirebaseApp could not be initialized from context", e)
            null
        }

        if (app == null || FirebaseApp.getApps(context).isEmpty()) {
            Log.w(TAG, "No initialized FirebaseApp found; App Check configuration deferred.")
            AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                firebaseInitialized = false,
                providerName = "DEFERRED_NO_FIREBASE_APP",
                debugTokenProvided = false,
                tokenSource = "NO_FIREBASE_APP",
                configuredAtMillis = now,
                packageMatchesBuildConfig = packageMatches,
                tokenAcquisitionState = "NO_FIREBASE_APP"
            )
            return
        }

        val projectId = app.options.projectId?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
        val appIdPresent = !app.options.applicationId.isNullOrBlank()

        if (BuildConfig.DEBUG) {
            // 2. Debug: Read debug token from Intent extra or verify existing persisted debug secret
            val persistenceKey = app.persistenceKey
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            val persistedSecret = prefs.getString(DEBUG_SECRET_KEY, null)

            val tokenSource = if (!debugToken.isNullOrEmpty()) {
                // CRITICAL: MUST use commit() instead of apply() so the secret is written
                // synchronously before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured from launch intent.")
                "INTENT_EXTRA"
            } else if (!persistedSecret.isNullOrEmpty()) {
                Log.d(TAG, "App Check using previously persisted debug secret.")
                "PERSISTED_SECRET"
            } else {
                Log.w(TAG, "No debug token in Intent extra; DebugAppCheckProviderFactory will generate/require a registered Logcat debug UUID on device.")
                "AUTO_GENERATED_LOGCAT_UUID"
            }

            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                firebaseInitialized = true,
                providerName = "DEBUG_PROVIDER",
                debugTokenProvided = !debugToken.isNullOrEmpty() || !persistedSecret.isNullOrEmpty(),
                tokenSource = tokenSource,
                configuredAtMillis = now,
                firebaseProjectId = projectId,
                firebaseAppIdPresent = appIdPresent,
                packageMatchesBuildConfig = packageMatches,
                tokenAcquisitionState = "NOT_CHECKED"
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed ($tokenSource, project=$projectId, pkgMatch=$packageMatches).")
        } else {
            // 3. Release builds: Exclusively use production attestation providers.
            // Zero debug token or debug provider fallback is permitted in production.
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            val siteKey = if (resId != 0) context.getString(resId).trim() else ""
            if (siteKey.isNotBlank()) {
                FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                    firebaseInitialized = true,
                    providerName = "RECAPTCHA_ENTERPRISE_PROVIDER",
                    debugTokenProvided = false,
                    tokenSource = "RECAPTCHA_ENTERPRISE",
                    configuredAtMillis = now,
                    firebaseProjectId = projectId,
                    firebaseAppIdPresent = appIdPresent,
                    packageMatchesBuildConfig = packageMatches,
                    tokenAcquisitionState = "NOT_CHECKED"
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for release builds.")
            } else {
                FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                    PlayIntegrityAppCheckProviderFactory.getInstance()
                )
                AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                    firebaseInitialized = true,
                    providerName = "PLAY_INTEGRITY_PROVIDER",
                    debugTokenProvided = false,
                    tokenSource = "PLAY_INTEGRITY",
                    configuredAtMillis = now,
                    firebaseProjectId = projectId,
                    firebaseAppIdPresent = appIdPresent,
                    packageMatchesBuildConfig = packageMatches,
                    tokenAcquisitionState = "NOT_CHECKED"
                )
                Log.i(TAG, "recaptcha_site_key not configured; PlayIntegrityAppCheckProviderFactory installed for release builds.")
            }
        }
    } catch (e: Exception) {
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
            firebaseInitialized = FirebaseApp.getApps(context).isNotEmpty(),
            providerName = "INIT_ERROR",
            debugTokenProvided = false,
            tokenSource = "INIT_ERROR",
            configuredAtMillis = now,
            packageMatchesBuildConfig = packageMatches,
            tokenAcquisitionState = "TOKEN_FAILED",
            tokenAcquisitionError = classifyAppCheckErrorCategory(e)
        )
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/**
 * Safely tests whether Firebase App Check can obtain an attestation token right now.
 * Strictly NEVER stores, returns, or logs any token value or raw secret.
 */
suspend fun probeAppCheckTokenStatus(
    context: Context,
    timeoutMs: Long = 8_000L
): AppCheckRuntimeStatus {
    val current = AppCheckStatusTracker.latestStatus
    val app = try {
        if (FirebaseApp.getApps(context).isEmpty()) null else FirebaseApp.getInstance()
    } catch (_: Exception) {
        null
    }
    if (app == null) {
        val updated = current.copy(
            firebaseInitialized = false,
            tokenAcquisitionState = "NO_FIREBASE_APP",
            tokenAcquisitionError = "NO_FIREBASE_APP"
        )
        AppCheckStatusTracker.latestStatus = updated
        return updated
    }

    val outcome: Result<Boolean>? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            try {
                FirebaseAppCheck.getInstance(app)
                    .getAppCheckToken(false)
                    .addOnSuccessListener { tokenResult ->
                        // Intentionally discard the raw token immediately after presence check.
                        val hasToken = tokenResult?.token?.isNotBlank() == true
                        if (cont.isActive) cont.resume(Result.success(hasToken))
                    }
                    .addOnFailureListener { error ->
                        if (cont.isActive) cont.resume(Result.failure(error))
                    }
            } catch (t: Throwable) {
                if (cont.isActive) cont.resume(Result.failure(t))
            }
        }
    }

    val updated = when {
        outcome == null -> current.copy(
            tokenAcquisitionState = "TOKEN_FAILED",
            tokenAcquisitionError = "TIMEOUT"
        )
        outcome.isSuccess && outcome.getOrDefault(false) -> current.copy(
            firebaseInitialized = true,
            firebaseProjectId = app.options.projectId?.takeIf { it.isNotBlank() } ?: current.firebaseProjectId,
            firebaseAppIdPresent = !app.options.applicationId.isNullOrBlank(),
            tokenAcquisitionState = "TOKEN_ACQUIRED",
            tokenAcquisitionError = "NONE"
        )
        outcome.isSuccess -> current.copy(
            tokenAcquisitionState = "TOKEN_FAILED",
            tokenAcquisitionError = "EMPTY_TOKEN"
        )
        else -> current.copy(
            tokenAcquisitionState = "TOKEN_FAILED",
            tokenAcquisitionError = classifyAppCheckErrorCategory(outcome.exceptionOrNull())
        )
    }
    AppCheckStatusTracker.latestStatus = updated
    Log.d(
        TAG,
        "App Check token probe completed (provider=${updated.providerName}, state=${updated.tokenAcquisitionState}, err=${updated.tokenAcquisitionError})."
    )
    return updated
}

internal fun classifyAppCheckErrorCategory(error: Throwable?): String {
    val msg = error?.message.orEmpty().lowercase()
    return when {
        msg.contains("403") || msg.contains("forbidden") || msg.contains("app attestation failed") -> "HTTP_403_UNREGISTERED_TOKEN"
        msg.contains("429") || msg.contains("too many") || msg.contains("quota") -> "HTTP_429_RATE_LIMITED"
        msg.contains("timeout") || msg.contains("timed out") -> "TIMEOUT"
        msg.contains("network") || msg.contains("unable to resolve") || msg.contains("unreachable") -> "NETWORK_ERROR"
        msg.contains("play integrity") || msg.contains("integrity") -> "PLAY_INTEGRITY_ERROR"
        msg.contains("recaptcha") -> "RECAPTCHA_ERROR"
        else -> "TOKEN_EXCHANGE_FAILED"
    }
}

