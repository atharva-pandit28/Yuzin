package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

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
    val configuredAtMillis: Long = 0L
) {
    fun safeGuidance(): String = when (tokenSource) {
        "INTENT_EXTRA" -> "Debug token passed via launch intent. Ensure that UUID is registered in Firebase Console > App Check."
        "PERSISTED_SECRET" -> "Using saved debug token. If HTTP 403 persists, register this device's Logcat debug UUID in Firebase Console."
        "AUTO_GENERATED_LOGCAT_UUID" -> "Physical device debug builds auto-generate a local UUID in Logcat (tag DebugAppCheckProvider). Register it in Firebase Console > App Check to pass 403."
        "RECAPTCHA_ENTERPRISE" -> "Release attestation active via reCAPTCHA Enterprise."
        "MISSING_SITE_KEY" -> "Release recaptcha_site_key resource missing or blank."
        "NO_FIREBASE_APP" -> "FirebaseApp not initialized on device."
        else -> "App Check not initialized."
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
                configuredAtMillis = now
            )
            return
        }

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
                configuredAtMillis = now
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed ($tokenSource).")
        } else {
            // 3. Release builds: Exclusively use production attestation providers.
            // Zero debug token or debug provider fallback is permitted in production.
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                        firebaseInitialized = true,
                        providerName = "RECAPTCHA_ENTERPRISE_PROVIDER",
                        debugTokenProvided = false,
                        tokenSource = "RECAPTCHA_ENTERPRISE",
                        configuredAtMillis = now
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for release builds.")
                } else {
                    AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                        firebaseInitialized = true,
                        providerName = "RELEASE_MISSING_SITE_KEY",
                        debugTokenProvided = false,
                        tokenSource = "MISSING_SITE_KEY",
                        configuredAtMillis = now
                    )
                    Log.e(TAG, "recaptcha_site_key string resource is blank. App Check release attestation will fail.")
                }
            } else {
                AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                    firebaseInitialized = true,
                    providerName = "RELEASE_MISSING_SITE_KEY",
                    debugTokenProvided = false,
                    tokenSource = "MISSING_SITE_KEY",
                    configuredAtMillis = now
                )
                Log.e(TAG, "recaptcha_site_key string resource not found. App Check release attestation will fail.")
            }
        }
    } catch (e: Exception) {
        AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
            firebaseInitialized = FirebaseApp.getApps(context).isNotEmpty(),
            providerName = "INIT_ERROR",
            debugTokenProvided = false,
            tokenSource = "INIT_ERROR",
            configuredAtMillis = now
        )
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
