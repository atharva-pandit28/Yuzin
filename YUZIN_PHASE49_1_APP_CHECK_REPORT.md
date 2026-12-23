# Yuzin Phase 49.1 — Firebase App Check & HTTP 403 Report

## Root Cause Analysis
- **Status:** `CONFIGURED_NOT_VERIFIED` (Client wiring fixed & hardened; external Firebase Console debug token registration still required for physical devices).
- **Client Wiring Verified:**
  - `MainActivity.onCreate()` calls `configureAppCheck(this, intent)` before `setContent` and lazy ViewModels.
  - `app/google-services.json` matches package `com.aistudio.yuzin.kmzrt`, Firebase project `gen-lang-client-0148336519`, project number `519376884017`, `mobilesdk_app_id` `1:519376884017:android:e22861719e07cb3da0e010`, and debug signing certificate SHA-1 `61820c687f6072e60e6287fb2db80bf7fd2d38bb`.
  - No `Application` subclass performs competing initialization.
- **Why HTTP 403 Happens on a Physical Device:**
  - When launched directly on a physical phone (without the AI Studio runtime harness injecting `FIREBASE_APPCHECK_DEBUG_TOKEN`), `DebugAppCheckProviderFactory` auto-generates a local debug secret UUID and logs it once to Logcat under tag `DebugAppCheckProvider`.
  - Because that physical device UUID is **not registered** in Firebase Console > App Check, Firebase rejects attestation requests with **HTTP 403**. Source code changes cannot register a device token in Firebase Console.

## Phase 49.1 Fixes Applied
1. **Release Attestation Gap Fixed (`AppCheckUtil.kt`):**
   - Release builds (`!BuildConfig.DEBUG`) previously fell through to `RELEASE_MISSING_SITE_KEY` with **no** provider installed because `recaptcha_site_key` is absent in `strings.xml`.
   - Now uses `RecaptchaAppCheckProviderFactory.getInstance(siteKey)` when `recaptcha_site_key` is present and non-blank; otherwise installs `PlayIntegrityAppCheckProviderFactory.getInstance()` (dependency `libs.firebase.appcheck.playintegrity` was already present in `app/build.gradle.kts`). Zero debug fallback exists in release builds.
2. **Non-Logging Token Exchange Probe (`AppCheckUtil.kt`, `GeminiApiService.kt`):**
   - Added `suspend fun probeAppCheckTokenStatus(context)` (8s timeout) calling `FirebaseAppCheck.getInstance(app).getAppCheckToken(false)` inside `runLiveConnectivityProbe`.
   - Immediately discards the token string after checking non-blank presence. Records only safe metadata: `firebaseProjectId`, `firebaseAppIdPresent`, `packageMatchesBuildConfig`, `tokenAcquisitionState` (`NOT_CHECKED` / `TOKEN_ACQUIRED` / `TOKEN_FAILED` / `NO_FIREBASE_APP`), and redacted `tokenAcquisitionError`.
3. **Actionable 5-Step Diagnostics (`AppCheckUtil.kt`, `AiDiagnostics.kt`, `SafeDiagnostics.kt`):**
   - Added `PHYSICAL_DEVICE_DEBUG_REGISTRATION_STEPS` to `safeGuidance()` and `AiDiagnostic.appCheckFailure(...)` (preserving HTTP 403).
   - Surfaced `Project`, `AppIdPresent`, `Token Exchange` state, and redacted error in `SafeDiagnosticsSnapshot` and `formatHumanReadableReport()` while preserving lowercase Firebase project ID.
   - `TOKEN_FAILED` is now flagged as `ACTION_REQUIRED` in the 8-check matrix.

## Exact 5-Step Manual Registration Steps (Physical Device Debug Build)
1. Launch this debug build on the physical device with Logcat filtered to tag `DebugAppCheckProvider`.
2. Copy the generated debug token UUID from Logcat (never commit, share, or embed it in the APK).
3. Open Firebase Console > App Check > Apps > Yuzin Android app (`com.aistudio.yuzin.kmzrt`) > Manage debug tokens.
4. Add and save the copied UUID with a device label.
5. Force-stop and relaunch Yuzin, then re-run **Safe Diagnostics > TEST LIVE GEMINI**.

## Release Build Note
- Add the production signing key's **SHA-256** fingerprint to Firebase Console > Project Settings > Your apps (`com.aistudio.yuzin.kmzrt`) and enable Play Integrity under App Check before shipping release builds (or supply `recaptcha_site_key` if using reCAPTCHA Enterprise).
- App Check enforcement was **not** disabled anywhere.
