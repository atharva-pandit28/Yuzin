# YUZIN PHASE 29.1 — SECURITY HARDENING REPORT

**Phase:** Phase 29.1 — Backend Production Readiness & Security Hardening  
**Date:** 2026-12-07  
**Project:** Yuzin Android (`com.aistudio.yuzin.kmzrt`) + `backend/` (`gen-lang-client-0148336519`)  

---

## 1. Security Hardening Objectives & Implementation Proof

| Security Domain | Pre-Hardening Gap (Phase 29) | Hardened Behavior (Phase 29.1) | Verification Evidence |
| --- | --- | --- | --- |
| **Shared Rate Limiting (IP + UID)** | In-memory `deque` per process; bypassed by scaling out or container restart. | Delegated to `RateLimitStore` (`FirestoreSecurityStorage` for prod; `SqliteSharedSecurityStorage` WAL for multi-process dev tests). | `test_two_os_processes_share_rate_limits_across_instances_and_restart`, `test_firestore_transaction_retry_on_aborted_and_fail_closed_on_exhaustion_or_timeout` |
| **Shared Quotas & Request Idempotency** | Process-local dict counters; retries inflated usage count. | Atomic `begin_or_replay` / `commit_success` / `record_failure` transactions tracking UTC day (`YYYY-MM-DD`), month (`YYYY-MM`), in-flight conflicts (`409`), and completed response replay without double counting. | `test_idempotency_replay_conflict_failure_recovery_and_account_deletion`, `test_two_os_processes_share_quotas_ownership_idempotency_and_survive_restart` |
| **Conversation Ownership Enforcement** | Process-local `dict`; forgotten on restart; separate instances had isolated maps. | Persistent owner binding using SHA-256 hashed conversation IDs and owner UIDs; cross-account requests return uniform `403 CONVERSATION_OWNERSHIP_VIOLATION` without confirming conversation existence or owner identity. | `test_07_ownership_isolation_and_spoofed_uid_rejection`, `test_two_os_processes_share_quotas_ownership_idempotency_and_survive_restart` |
| **Production Fail-Closed Enforcement** | `YUZIN_ENV=production` did not block `memory` storage, `optional`/`disabled` App Check, or missing storage readiness. | `BackendSettings.production_policy_issues()` + `RequestDispatcher._assert_production_ready()` reject `/v1/*` with `503 PRODUCTION_SECURITY_NOT_READY` and fail `/ready` (`503`) unless Firestore storage, HTTPS, `check_revoked=True`, App Check `required`, Firebase Auth verifier, and non-wildcard CORS are all active and ready. | `test_production_fail_closed_policy_matrix_and_sqlite_unready`, `test_04_revoked_token_and_fail_closed_admin_verifier` |
| **Firebase Auth & App Check Verification** | `firebase-admin` unverified in container Python (SDK absent). | Verified with `firebase-admin==6.9.0` installed in `backend/.venv`; `check_revoked=True` verified; SDK unavailability and credential/network exceptions (`CertificateFetchError`, `UnavailableError`, etc.) fail closed with `503 AUTH_VERIFIER_UNAVAILABLE` or `503 APP_CHECK_VERIFIER_UNAVAILABLE`. | `test_firebase_admin_sdk.py` (all 3 SDK integration tests), `test_real_uvicorn_subprocess_serves_app_main_app_and_gracefully_shuts_down` |
| **Storage Timeout & Contention Fail-Closed** | N/A (in-memory only). | Firestore transactions retry bounded `Aborted`/`Contention` errors; exhausted retries, `DeadlineExceeded`, timeouts (`storage_timeout_seconds`), or uninitialized clients raise `503 STORAGE_UNAVAILABLE` — never falling back to permissive unauthenticated or unlimited access. | `test_firestore_transaction_retry_on_aborted_and_fail_closed_on_exhaustion_or_timeout`, `test_firestore_security_storage_recognizes_real_google_api_core_exceptions` |

---

## 2. Client Firestore Rules Integrity

- `/firestore.rules` remains **unmodified** (root default-deny `allow read, write: if false;`, client access strictly scoped under `/users/{userId}/sessions/...` and `/users/{userId}/messages/...`).
- Backend collections (`_yuzin_backend_rate_limits`, `_yuzin_backend_quotas_daily`, `_yuzin_backend_quotas_monthly`, `_yuzin_backend_quotas_meta`, `_yuzin_backend_idempotency`, `_yuzin_backend_ownership`) sit outside any client `match` rule and are therefore **blocked from all mobile/web client SDK reads and writes**, accessible exclusively via privileged server-side Firebase Admin SDK IAM credentials.

---

## 3. ASGI Compatibility Security Fix Discovered During Testing

- During first real FastAPI/Uvicorn execution in Phase 29.1, `fastapi_app.py` returned HTTP `422 Unprocessable Entity` on all routes because `from __future__ import annotations` postponed evaluation of locally-imported `Request`/`Response` types inside `create_fastapi_app()`, causing FastAPI `0.165.2` to parse `request` as a required query parameter.
- Removing `from __future__ import annotations` in `backend/app/api/fastapi_app.py` resolved the bug immediately; both in-process ASGI (`httpx.ASGITransport`) and a live `uvicorn app.main:app` HTTP server now enforce the full `RequestDispatcher` security pipeline (`401`, `403`, `413`, CORS, security headers, `/health`, `/ready`).

---

## 4. Secret, Credential & Repository Hygiene

- No API keys, service account JSONs, OAuth client secrets, or Firebase ID tokens were committed or logged.
- `backend/.venv/` is isolated and gitignored via `backend/.gitignore`.
- `backend/.env.example` contains placeholder configuration keys only (`GOOGLE_APPLICATION_CREDENTIALS=`, `YUZIN_STORAGE_BACKEND=memory`, etc.).
- Temporary `get-pip.py` bootstrapper was deleted immediately after creating `backend/.venv`.
