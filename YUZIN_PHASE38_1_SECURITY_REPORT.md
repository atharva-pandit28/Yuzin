# YUZIN PHASE 38.1 — SECURITY REPORT

## 1. Secret Management & APK Bytecode Audit
- **Backend Credential Isolation:** External teacher keys (`OPENAI_API_KEY`, `ANTHROPIC_API_KEY`, `GROQ_API_KEY`) live solely in `backend/app/core/config.py` (`field(default="", repr=False)`) and `backend/.env.example`, unset by default.
- **Android Source & APK `.dex` Verification (`yuzin-debug.apk`, 20 `.dex` files):**
  - `OPENAI_API_KEY`: `0` hits in Android sources & `.dex`
  - `ANTHROPIC_API_KEY`: `0` hits in Android sources & `.dex`
  - `GROQ_API_KEY`: `0` hits in Android sources & `.dex`
  - `sk-proj-`: `0` hits in Android sources & `.dex`
  - `sk-ant-`: `0` hits in Android sources & `.dex`
  - `gsk_`: `5` hits in `.dex`, verified via source grep to consist of:
    1. Redaction regex patterns (`ProviderContextBridge.kt:20`, `ResearchIntelligenceCoordinator.kt:42`, `TeacherCouncilCoordinator.kt:93`).
    2. Phase 36's in-app synthetic self-test fixture (`"Continue carefully with secret gsk_1234567890abcdef"` inside `ModelOrchestrationCoordinator.kt:299–304`). Zero real API credentials exist anywhere in the Android codebase or APK.
- **Redaction Engine (`backend/app/security/redaction.py`):** `_SENSITIVE_KEY_NAMES` covers `authorization`, `x-firebase-appcheck`, `x-api-key`, `openai_api_key`, `anthropic_api_key`, `groq_api_key`, tokens, passwords, and secrets. Pattern scrubbing redacts `sk-*`, `gsk_*`, `AIza*`, JWTs, Bearer tokens, PEM keys, and emails. Both `OpenAITeacherAdapter` and `ClaudeTeacherAdapter` pass `extra_secrets=(api_key,)` into `redact_text()` on error paths and normalized output.

## 2. Authentication, App Check, UID Spoofing & HTTP Hardening
- **Dispatcher Routes (`backend/app/api/dispatcher.py` lines 522, 1694–1988):**
  - All `/v1/teacher-council/*` routes require verified Firebase Auth Bearer tokens and Firebase App Check enforcement (according to environment policy).
  - Phase 38.1 added `assert_no_client_uid_spoofing(owner_uid, ...)` checks on `reviewer_uid` (`POST /v1/teacher-council/candidates/review`), `approver_uid` (`POST /v1/teacher-council/models/approve`), and `reviewer_uid` (`POST /v1/teacher-council/models/reject`), passing canonical `owner_uid` into the model governance registry so callers cannot forge another user's identity.
  - Added strict `_parse_float()` numeric parsing returning structured HTTP 400 (`INVALID_NUMERIC_FIELD`) rather than unhandled `ValueError` HTTP 500 on malformed budget, experiment, evaluation, or scheduler numbers.
  - Owner-scoped cleanup verified on `/v1/account/delete` via `TeacherCouncilEngine.clear_owner_state(owner_uid)` clearing cost budgets/usage, dedupe cache, cancel events, candidates, experiments, model artifacts, scheduler reports/state, and recent comparisons.

## 3. Transport & TLS Policy
- `OpenAITeacherAdapter.is_configured()` and `ClaudeTeacherAdapter.is_configured()` enforce `https://` URLs (`http://127.0.0.1` / `http://localhost` permitted solely when `environment != "production"`).

## 4. Verification Status
- **Verified (dispatcher / mock auth tests):** Unauthenticated requests return 401 (`MISSING_TOKEN`), spoofed `owner_uid` / `approver_uid` / `reviewer_uid` return 403 (`UID_MISMATCH`), invalid numbers return 400 (`INVALID_NUMERIC_FIELD`), and account deletion clears owner workspace state (`test_teacher_council.py` `12/12`, `test_auth_and_security.py` `9/9`).
- **Blocked by missing dependencies:** Live ASGI/uvicorn HTTP integration tests (`test_asgi_uvicorn.py`) and Firebase Admin SDK initialization checks (`test_firebase_admin_sdk.py`) require `httpx`, `fastapi`, and `firebase_admin` outside the stdlib test container.
