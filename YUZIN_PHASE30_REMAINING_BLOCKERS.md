# YUZIN PHASE 30 — REMAINING BLOCKERS & EXTERNAL GATES

**Date:** 2026-12-08  
**Scope:** Honest inventory of external blockers, deferred capabilities, documentation discrepancies, and sandbox operational constraints remaining after Phase 30 verification.

---

## 1. External Infrastructure & Credential Blockers (Cannot Run Locally)

| Blocker | Current Evidence | Impact | Required Action in Staging / CI |
| --- | --- | --- | --- |
| **1. Unset `GROQ_API_KEY` (`GROQ_KEY_LEN=0`)** | `GroqProviderAdapter` defaults to `NOT_CONFIGURED`; all HTTP/SSE checks used `httpx.MockTransport` or a local Uvicorn TCP mock byte stream. | Live request/response behavior against `https://api.groq.com/openai/v1/chat/completions` (real latencies, model ID availability, live `x_groq.usage`, real TLS handshake) is **unverified**. | Provision `GROQ_API_KEY` in Cloud Run Secret Manager / AI Studio Secrets panel and execute one authenticated non-streaming + streaming staging smoke test. |
| **2. Live Firebase Auth (`check_revoked=True`), App Check, & Firestore (`ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`)** | `GOOGLE_APPLICATION_CREDENTIALS` / ADC and live Firebase client ID + App Check tokens are unavailable locally. Verified via `firebase-admin==6.9.0` SDK checks, RS256 test signer, mocked Firestore transactions, and multi-process SQLite WAL persistence. | Live GCP IAM permissions, Firestore indexes/transaction contention in Cloud Run, and real App Check token verification against `gen-lang-client-0148336519` remain **unverified**. | Deploy backend with Cloud Run service account credentials (`YUZIN_ENV=production`, `YUZIN_STORAGE_BACKEND=firestore`, `YUZIN_APP_CHECK_ENFORCEMENT=required`) and run live authenticated smoke checks. |
| **3. Missing Container Engine (`docker` / `podman`)** | `which docker podman` returned `NO_CONTAINER_ENGINE` in the sandbox container. | `backend/Dockerfile` image build, non-root `appuser` execution, and container `HEALTHCHECK` could not run locally (live `uvicorn app.main:app` process check ran via `backend/.venv` instead). | Build and smoke-test `backend/Dockerfile` in Cloud Build / CI before Cloud Run deployment. |

---

## 2. Non-Blocking Documentation & Environment Notes

1. **Documentation Discrepancy in Earlier Report (`YUZIN_PHASE30_GROQ_API_REFERENCE.md` §5):**
   - Earlier reference table in `YUZIN_PHASE30_GROQ_API_REFERENCE.md` listed draft error codes (`INVALID_PROVIDER_REQUEST`, `PROVIDER_AUTH_FAILED`, `PROVIDER_PERMISSION_DENIED`, `PROVIDER_MODEL_OR_ROUTE_NOT_FOUND`, `CONTEXT_TOO_LARGE`, `498 -> 503 PROVIDER_TEMPORARILY_UNAVAILABLE`), whereas the implemented and verified adapter (`backend/app/providers/groq_adapter.py` and `YUZIN_PHASE30_RELIABILITY_REPORT.md`) emits `PROVIDER_BAD_REQUEST` (`400/404/422 -> 400`), `PROVIDER_AUTHENTICATION_FAILED` (`401/403 -> 502`), `CONTEXT_LIMIT_EXCEEDED` (`413 -> 413`), `PROVIDER_RATE_LIMITED` (`429/498 -> 429`), and `PROVIDER_UNAVAILABLE` (`>=500 -> 503`). Clients and future phases should follow `groq_adapter.py` / `YUZIN_PHASE30_RELIABILITY_REPORT.md`.
2. **Ephemeral `backend/.venv/` Across Container Resets:**
   - Because `backend/.gitignore` excludes `.venv/`, container restarts wipe `backend/.venv/` while preserving source files; running tests in fresh containers requires provisioning a Python 3.11 venv and installing `backend/requirements.txt`.
3. **Android Single-Command Gradle RPC Deadline Workaround:**
   - Running all 46 Android suites in a single cold CLI call can hit the platform HTTP/RPC command timeout (`360s`–`900s`) especially when competing with initial startup `assembleDebug`. Pre-compiling (`:app:compileDebugUnitTestKotlin`) and running `:app:testDebugUnitTest` across 3 exhaustive `--tests` batches verified all `46 / 46` suites (`799 / 799` tests) cleanly without timeouts.
4. **Deferred Phase 31+ Capabilities (By Design):**
   - Tool execution loops, Knowledge Studio RAG injection, Memory retrieval, Gemini/OpenAI/Local adapters, and routing Android `ConversationEngine` traffic away from Firebase AI Logic remain intentionally deferred to Phase 31+.
