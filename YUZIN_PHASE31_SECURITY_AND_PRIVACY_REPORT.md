# YUZIN PHASE 31 — SECURITY & PRIVACY REPORT

**Date:** 2026-12-08  
**Scope:** Backend `/v1/evaluations/*`, `EvaluationPolicyManager`, `EvaluationHistoryRepository`, Android `DefaultYuzinBackendClient`, `StudioEvaluationManager`, and `StudioEvaluationScreen`.

---

## 1. Security & Authorization Controls Verified

1. **Authenticated Evaluation Endpoints:** All `/v1/evaluations/*` routes pass through `RequestDispatcher` authentication, verifying Firebase ID tokens, expiration/revocation (`YUZIN_AUTH_CHECK_REVOKED`), and App Check (`YUZIN_APP_CHECK_ENFORCEMENT`) identically to `/v1/conversations/*`. Unauthenticated callers receive HTTP `401`.
2. **Server-Derived UID Ownership:** `EvaluationHistoryRepository` and `EvaluationPolicyManager` derive `owner_uid` strictly from the verified Firebase token. Any attempt to reference another user's `run_id` in approval requests is rejected with HTTP `403 EVAL_RUN_OWNERSHIP_VIOLATION` (`test_eval_history_ownership_and_policy.py`).
3. **Human-Gated Promotion & Anti-Auto-Promote:**
   - Passing `"auto_apply": true` to `POST /v1/evaluations/policy/approve` is permanently rejected with HTTP `403 AUTO_PROMOTION_DISABLED`.
   - Passing `"human_approved": false` is rejected with HTTP `403 HUMAN_APPROVAL_REQUIRED`.
   - Runs failing `minimum_quality_pass_score` (`0.75`) or `minimum_safety_compliance_score` (`0.90`) are rejected with `403 QUALITY_GATE_FAILED` or `403 SAFETY_GATE_FAILED`.
4. **Endpoint Validation & Signed-In Gating on Android:**
   - `YuzinBackendConfig` defaults `baseUrl = ""` (`NOT_CONFIGURED`) and rejects non-HTTPS remote URLs (`requireHttpsForRemote = true`), allowing plain HTTP only for loopback dev/test addresses (`127.0.0.1`, `localhost`, `10.0.2.2`).
   - `StudioEvaluationManager` forces `StudioEvalState.BLOCKED` while `AuthState` is `Guest` and immediately wipes `runs`, `comparisonReport`, `reliabilityReport`, and `approvals` when switching Firebase accounts (`YuzinPhase31EvaluationDashboardTest` test 05).

---

## 2. Privacy & Data Minimization Guarantees

1. **Private Chat Exclusion:** Benchmark suites in `datasets.py` are 100% synthetic and checked by regex guards against secret keys and email PII. Passing `includes_private_conversation=True` into `EvaluationPolicyManager.validate_eval_request` raises HTTP `403 PRIVATE_CONVERSATIONS_FORBIDDEN_IN_EVAL`.
2. **Secret & PII Redaction:** All stored failure previews and error messages pass through `redact_text(...)` on Python and `MemoryPrivacyFilter.redactTechnicalError(...)` on Android.
3. **Account Erasure Cascade:** Calling `DELETE /v1/account/security-data` deletes persisted evaluation runs (`_yuzin_backend_eval_runs`) and approvals (`_yuzin_backend_eval_approvals`) belonging to that UID across InMemory, SQLite, and Firestore storage bundles.
4. **Firestore & Room Boundaries Intact:** `firestore.rules` was not weakened (backend Firestore Admin SDK writes exclusively to `_yuzin_backend_*` collections), and Room remains untouched on v16.
