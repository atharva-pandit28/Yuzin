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
    val configuredAtMillis: Long = 0L
)

object AppCheckStatusTracker {
    @Volatile
    var latestStatus: AppCheckRuntimeStatus = AppCheckRuntimeStatus()
        internal set
}

fun configureAppCheck(context: Context, intent: Intent?) {
    val now = System.currentTimeMillis()
    try {
        // 1. Ensure FirebaseApp is initialized safely
        val app = try {
            if (FirebaseApp.getApps(context).isEmpty()) {
                FirebaseApp.initializeApp(context)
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

            if (!debugToken.isNullOrEmpty()) {
                // CRITICAL: MUST use commit() instead of apply() so the secret is written
                // synchronously before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured from launch intent.")
            } else if (!persistedSecret.isNullOrEmpty()) {
                Log.d(TAG, "App Check using previously persisted debug secret.")
            } else {
                Log.w(TAG, "No debug token in Intent extra; DebugAppCheckProviderFactory will generate/require a registered Logcat debug UUID on device.")
            }

            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                firebaseInitialized = true,
                providerName = "DEBUG_PROVIDER",
                debugTokenProvided = !debugToken.isNullOrEmpty() || !persistedSecret.isNullOrEmpty(),
                configuredAtMillis = now
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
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
                        configuredAtMillis = now
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed for release builds.")
                } else {
                    AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                        firebaseInitialized = true,
                        providerName = "RELEASE_MISSING_SITE_KEY",
                        debugTokenProvided = false,
                        configuredAtMillis = now
                    )
                    Log.e(TAG, "recaptcha_site_key string resource is blank. App Check release attestation will fail.")
                }
            } else {
                AppCheckStatusTracker.latestStatus = AppCheckRuntimeStatus(
                    firebaseInitialized = true,
                    providerName = "RELEASE_MISSING_SITE_KEY",
                    debugTokenProvided = false,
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
            configuredAtMillis = now
        )
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}
