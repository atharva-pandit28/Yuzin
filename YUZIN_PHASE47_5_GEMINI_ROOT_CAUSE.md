# YUZIN PHASE 47.5 — GEMINI ROOT CAUSE ANALYSIS

**Status:** Fixes implemented and unit-tested (`VERIFIED` locally); live Firebase AI Logic inference on a physical device remains `CONFIGURED_NOT_VERIFIED`.

## Preservation Baseline
- Application ID: `com.aistudio.yuzin.kmzrt` (`namespace = "com.example"`).
- Firebase config: `app/google-services.json` (`project_id = "gen-lang-client-0148336519"`, `package_name = "com.aistudio.yuzin.kmzrt"`, `certificate_hash = "61820c687f6072e60e6287fb2db80bf7fd2d38bb"` matches `debug.keystore` SHA-1).
- Firebase BoM: `34.17.0` (`firebase-ai`, `firebase-appcheck-recaptcha`, `firebase-appcheck-playintegrity`, `firebase-appcheck-debug`).
- App Check setup: `MainActivity.onCreate` calls `configureAppCheck(this, intent)` first; `AppCheckUtil.kt` uses `.commit()` for debug token injection and `RecaptchaAppCheckProviderFactory` for release.
- Gemini Live remains retired and NOT reintroduced.

## Concrete Root Causes Identified

### 1. Unbounded `thinkingLevel = null` on Thinking-Capable Gemini 3.8 / 4.x Models
- **Where:** `ModelConfigRegistry.kt` and `GeminiApiService.kt` (probe, streaming, default unary diagnostics, unsearched retries, and fallback calls).
- **Cause:** Omitting `thinkingConfig` on `gemini-3.8-flash` defaults to unbounded `MEDIUM` thinking (`gemini-4-hydrogen` defaults to `HIGH`). Combined with tight output token caps (`350`/`550` for `CASUAL_CHAT`, `32` for connectivity probe), internal thought tokens could exhaust `maxOutputTokens` before any visible text was emitted, producing `EMPTY_RESPONSE` or `REQUEST_TIMEOUT`.
- **Severity:** High.

### 2. Connectivity Probe Token Budget Too Small (`maxOutputTokens = 32`)
- **Where:** `GeminiApiService.runLiveConnectivityProbe()`.
- **Cause:** A `32`-token limit with `thinkingLevel = null` risked returning empty output whenever the probe hit a thinking-capable fallback (`gemini-3.8-flash`).
- **Severity:** High.

### 3. HTTP 403 Misclassification (`SERVICE_DISABLED` / Billing / API Key Blocked Reported as App Check Failure)
- **Where:** `GeminiApiService.classifyException()`.
- **Cause:** Generic `"403" || "forbidden"` matching ran *before* explicit project/API/auth patterns (`service_disabled`, `has not been used in project`, `billing`, `api_key_service_blocked`, `permission_denied`). Real configuration or billing 403 errors were misreported as `APP_CHECK_FAILURE`.
- **Severity:** Medium-High.

### 4. Retry / Fallback Behavior & Timeout Budget Stacking
- **Where:** `GeminiApiService.executeProfileRequest()` and `generateContentStreamWithProfile()`.
- **Cause:**
  - Any HTTP `400` / `invalid_argument` stripped `thinkingLevel = null` even when unrelated to `thinkingConfig`.
  - Unsearched retries and fallback model invocations passed `thinkingLevel = null` blindly instead of the target model's safe supported level.
  - Every attempt used up to `60_000L` ms sequentially instead of a split, bounded budget.
  - Non-transient `CONFIG_OR_AUTH_FAILURE` (`401`/`403`) could still fall through to redundant retries on the fallback model.
- **Severity:** Medium.

### 5. `gemini-4-hydrogen` Missing from Registry Constant List
- **Where:** `ModelConfigRegistry.kt`.
- **Cause:** Only `gemini-3.8-flash`, `gemini-3.5-flash-lite`, and `gemini-4-argon` were registered. `gemini-4-hydrogen` needed explicit registration and `ThinkingLevel.LOW` mapping while keeping `gemini-3.8-flash` as `DEFAULT_MODEL` for backward compatibility.
- **Severity:** Low-Medium.

## External Verification Note (Not Tested Live Here)
- Physical-device debug builds that launch without `FIREBASE_APPCHECK_DEBUG_TOKEN` intent extra generate a Logcat UUID that **must** be registered in Firebase Console > App Check > Apps; otherwise Firebase returns HTTP 403.
- Live server responses from Firebase AI Logic (`gemini-3.8-flash` / `gemini-3.5-flash-lite`) were **not** executed in this headless container.
