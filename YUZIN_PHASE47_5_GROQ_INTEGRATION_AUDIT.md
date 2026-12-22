# YUZIN PHASE 47.5 — GROQ INTEGRATION AUDIT

**Status:**
- Server-side adapter & routing policy: `VERIFIED` locally via stdlib tests (`backend/tests/test_phase47_5_groq_audit.py`: 10/10 passed).
- Live Groq API credentials: `IMPLEMENTED_NOT_CONFIGURED` (`GROQ_API_KEY` is `UNSET`).
- HTTP transport test suites (`test_groq_provider.py`, `test_groq_orchestration_and_streaming.py`): `BLOCKED` (`httpx` wheel is not installed in container Python).
- Live Groq inference: `BLOCKED` (missing `GROQ_API_KEY` and `httpx`).

## Architecture Inspected
- `backend/app/providers/groq_adapter.py` (801 lines)
- `backend/app/providers/registry.py` (329 lines)
- `backend/app/providers/routing.py` (336 lines)
- `backend/app/core/config.py` (378 lines)
- `backend/app/services/orchestrator.py` (529 lines)
- `backend/app/schemas/contracts.py` (348 lines; actual request limits class is `ContextLimits`, fixed in `test_phase47_5_groq_audit.py`).

## Verified Adapter Capabilities
1. **Server-Side Secret Boundary:** Reads `GROQ_API_KEY` exclusively from backend settings; `field(default="", repr=False)`. Zero Groq API keys exist inside Android source or APK (`SECRET_HITS_IN_APK_TEXT: 0`).
2. **Configuration Validation (`groq_config_issues`):** Enforces HTTPS for `YUZIN_GROQ_BASE_URL` (loopback HTTP allowed only outside production) and verifies `YUZIN_GROQ_MODEL` is in `YUZIN_GROQ_ALLOWED_MODELS`.
3. **Model Allowlist Enforcement:** `_resolve_model` rejects unlisted models with `INVALID_MODEL` (HTTP 400, non-retryable).
4. **Usage & Rate-Limit Parsing:** `_parse_usage_dict` rejects negative/boolean/non-int values honestly; `_parse_retry_after_seconds` handles positive numeric headers and ignores invalid/negative values.
5. **Secret Redaction:** `_scrub()` passes `extra_secrets=(groq_api_key,)` into `redact_text()`.
6. **Honest Availability Reporting:** `is_configured()` returns `(False, "httpx_not_installed")` or `(False, "missing_groq_api_key")` and `runtime_status()` reports `NOT_CONFIGURED` rather than claiming availability.
7. **No Silent Auto-Switching:** `build_unified_inventory()` reports `active_android_production_provider = "gemini"`, `active_android_production_route = "firebase_ai_logic"`, and `auto_switching_enabled = False`. `TaskRoutingPolicyEngine` blocks unapproved model-suggested overrides to `groq`.

## Defect Found & Fixed in Phase 47.5
- **File:** `backend/app/providers/groq_adapter.py:138-144`
- **Defect:** When `httpx is None`, `_get_client()` instantiated `ProviderAdapterError` with invalid keyword arguments `message=` and `failure_category=` instead of `safe_message=` and `category=`. This would raise `TypeError` instead of a clean `PROVIDER_HTTP_CLIENT_UNAVAILABLE` (HTTP 503).
- **Fix:** Updated to `safe_message=` and `category="dependency_missing"`.
- **Verification:** Covered by `test_missing_httpx_raises_provider_adapter_error_not_type_error` in `backend/tests/test_phase47_5_groq_audit.py` (PASSED).

## Test Contract Fix Completed
- **File:** `backend/tests/test_phase47_5_groq_audit.py`
- **Issue:** Initial draft imported `ContextLimitsSchema`, which does not exist in `backend/app/schemas/contracts.py`.
- **Fix:** Updated test import and instantiation to the actual production dataclass `ContextLimits` (without modifying production contracts).

## External Requirements to Enable Live Groq Verification
1. Install `httpx` in the backend Python runtime.
2. Provide a server-side `GROQ_API_KEY` secret in the backend deployment environment (never inside Android).
3. Run `test_groq_provider.py`, `test_groq_orchestration_and_streaming.py`, and an authorized live inference check.
