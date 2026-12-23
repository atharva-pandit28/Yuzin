# Yuzin Phase 49.2 — Firebase App Check Verification Report

## Status
- **Debug Build Physical-Device Attestation:** `CONFIGURED_NOT_VERIFIED` (client wiring & diagnostics verified; external Console debug token registration still pending).
- **Release Build Attestation (Play Integrity / reCAPTCHA):** `VERIFIED` (code wiring; production SHA-256 Console registration pending before release).
- **App Check Enforcement Disabled?** **No** (strictly preserved).
- **Hardcoded Debug Tokens / Secrets in APK?** **None** (0 real secrets).

## Confirmed Configuration
- Package: `com.aistudio.yuzin.kmzrt` | Project: `gen-lang-client-0148336519` | Room DB: `16`.
- `MainActivity.onCreate()` calls `configureAppCheck(this, intent)` before UI and ViewModels.
- Release builds (`!BuildConfig.DEBUG`) use `RecaptchaAppCheckProviderFactory` if `recaptcha_site_key` is set, otherwise `PlayIntegrityAppCheckProviderFactory.getInstance()` — zero debug fallback.
- `probeAppCheckTokenStatus` checks `getAppCheckToken(false)` during `TEST LIVE GEMINI` and discards the raw token immediately.

## Manual Firebase Console Registration Steps (5 Steps)
1. Launch this debug APK on your physical phone with Logcat filtered to tag `DebugAppCheckProvider`.
2. Copy the generated debug token UUID from Logcat (do not commit, share, or embed it in the APK).
3. Open **Firebase Console > App Check > Apps > Yuzin Android app (`com.aistudio.yuzin.kmzrt`) > Manage debug tokens**.
4. Add and save the copied UUID with a device label.
5. Force-stop and relaunch Yuzin, then run **Safe Diagnostics > TEST LIVE GEMINI**.
