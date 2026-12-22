# YUZIN PHASE 47.5 — PROVIDER REPAIR REPORT

## Summary of Minimal, Targeted Repairs

### 1. Android Gemini Model Registry (`app/src/main/java/com/example/domain/ai/ModelConfigRegistry.kt`)
- Added `MODEL_HYDROGEN = "gemini-4-hydrogen"` constant and included it in `supportedModels`, while preserving `MODEL_BALANCED_FLASH = "gemini-3.8-flash"` as default and `MODEL_FAST_LITE = "gemini-3.5-flash-lite"` as fallback.
- Added `recommendedThinkingLevelFor(modelName: String): ThinkingLevel?`:
  - `gemini-3.5-flash-lite` → `ThinkingLevel.MINIMAL`
  - `gemini-3.8-flash` → `ThinkingLevel.LOW`
  - `gemini-4-hydrogen` → `ThinkingLevel.LOW`
  - `gemini-4-argon` → `ThinkingLevel.LOW`
- Updated `resolveProfile()`:
  - Raised `CASUAL_CHAT` `maxOutputTokens` from `350`/`550` to `700`/`1024` (and `concisePreferred` default from `700` to `900`, standard from `1400` to `1600`).
  - Explicitly sets `thinkingLevel` on every tier (never leaves `gemini-3.8-flash` / `gemini-4-hydrogen` unbounded).
  - Bounded profile timeouts (`30_000L` casual, `35_000L` standard, `45_000L` high/search).

### 2. Android Gemini Service (`app/src/main/java/com/example/domain/ai/GeminiApiService.kt`)
- **`classifyException()` reordering:**
  1. Explicit App Check terms (`appcheck`, `app check`, `app_check`, `attestation`) → `APP_CHECK_FAILURE`.
  2. Rate limit / quota (`429`, `resource_exhausted`, `quota`, `rate limit`) → `QUOTA_EXCEEDED`.
  3. Explicit API/billing/auth terms (`api key`, `api_key`, `api_key_service_blocked`, `service_disabled`, `has not been used in project`, `billing`, `401`, `unauthenticated`, `unauthorized`, `developer_error`, `permission_denied`) → `CONFIG_OR_AUTH_FAILURE` (now preserving HTTP `403` status code accurately!).
  4. Generic `403` / `forbidden` fallback → `APP_CHECK_FAILURE`.
- **`runLiveConnectivityProbe()`:** Raised `maxOutputTokens` from `32` to `256`, set `thinkingLevel = recommendedThinkingLevelFor(FALLBACK_MODEL)` (`MINIMAL`), and set `timeoutMs = 20_000L`.
- **`generateContentWithDiagnostics()`:** Set explicit `thinkingLevel = recommendedThinkingLevelFor(DEFAULT_MODEL)` (`LOW`) and `timeoutMs = 35_000L`.
- **`generateContentStreamWithProfile()`:** Always resolves `effectivePrimaryThinking = profile.thinkingLevel ?: recommendedThinkingLevelFor(primaryModel)`, caps stream timeout to `10_000L..40_000L`, and stops immediately on non-transient `CONFIG_OR_AUTH_FAILURE` (HTTP 401/403).
- **`executeProfileRequest()`:**
  - Resolves explicit thinking levels for both primary and fallback models and never passes `null` blindly on unsearched/fallback retries.
  - Strips `thinkingLevel = null` only when the server error explicitly mentions `"thinking"`.
  - Splits timeout budget (`primaryTimeoutMs` in `10_000L..40_000L`, `fallbackTimeoutMs` capped at `30_000L`).
  - Gates immediate abort on `APP_CHECK_FAILURE`, `QUOTA_EXCEEDED`, `NETWORK_FAILURE`, and non-transient `CONFIG_OR_AUTH_FAILURE` (HTTP 401/403).

### 3. Python Backend Groq Adapter (`backend/app/providers/groq_adapter.py`)
- Fixed invalid keyword arguments in `ProviderAdapterError` when `httpx` is missing:
  - `message=` → `safe_message=`
  - `failure_category=` → `category="dependency_missing"`

### 4. Backend Audit Test (`backend/tests/test_phase47_5_groq_audit.py`)
- Fixed `ContextLimitsSchema` → `ContextLimits` matching `backend/app/schemas/contracts.py`.

## Guardrails Preserved
- No Gemini Live reintroduced.
- No automatic Groq fallback or silent provider switching.
- No API keys embedded inside Android source code or APK.
- All repairs verified locally via deterministic tests (`YuzinPhase47_5RecoveryTest`: 14/14, `YuzinFirebaseAiDiagnosticsTest`: 11/11, `test_phase47_5_groq_audit.py`: 10/10).
