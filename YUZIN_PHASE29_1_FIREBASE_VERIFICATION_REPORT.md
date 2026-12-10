# YUZIN PHASE 29.1 — FIREBASE VERIFICATION REPORT

**Phase:** Phase 29.1 — Backend Production Readiness & Security Hardening  
**Date:** 2026-12-07  
**Firebase Project ID:** `gen-lang-client-0148336519` (`project_number: 519376884017`)  
**Firestore Database ID:** `ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`  

---

## 1. Evidence Classification Matrix (Honest Boundary Separation)

This report strictly distinguishes four verification levels so no mocked or offline check is misrepresented as a live Firebase cloud integration test:

| Verification Category | What Was Executed & Observed | Verified? | Requires Live External Service / Creds? |
| --- | --- | --- | --- |
| **A. Real `firebase-admin` SDK Initialization & Exception Flows** (`firebase-admin==6.9.0`, `google-cloud-firestore==2.34.2`) | Installed exact pinned wheels in `backend/.venv`; verified `firebase_admin.initialize_app(options={'projectId': 'gen-lang-client-0148336519'})`, `firebase_admin.auth.verify_id_token`, `firebase_admin.app_check.verify_token`, `firebase_admin.firestore.client(database_id=...)`, `google.cloud.firestore_v1.transaction.Transaction` lifecycle (`_clean_up`, `_begin`, `_commit`, `_rollback`), and real exception classes (`ExpiredIdTokenError`, `RevokedIdTokenError`, `InvalidIdTokenError`, `CertificateFetchError`, `google.api_core.exceptions.Aborted`, `DeadlineExceeded`). Tested in `test_firebase_admin_sdk.py`. | **YES (Verified in `backend/.venv`)** | No (SDK runtime + mocked RPC returns + unmocked malformed token rejection) |
| **B. Cryptographic RS256 Signature & Claim Verification** | Tested `Rs256JwtTokenVerifier` with OpenSSL-generated 2048-bit RSA keys verifying valid JWTs, forged signatures (`401 INVALID_TOKEN`), wrong `aud`/`iss`, `alg=none`, expired `exp` (`401 TOKEN_EXPIRED`), and revoked claims (`401 TOKEN_REVOKED`) in `test_auth_and_security.py`. | **YES** | No |
| **C. Transaction Logic Under Mocked Firestore Client & SQLite WAL Multi-Process** | Verified `FirestoreSecurityStorage` read/write/tx retry logic against deterministic mock Firestore client (`Aborted`, `DeadlineExceeded`, `client=None`) and real cross-OS-process concurrency/restarts via `SqliteSharedSecurityStorage`. | **YES** | No |
| **D. Live Firebase Project Auth/Revocation, Live App Check & Live Named Firestore Database Writes** | Calls to Google Identity Toolkit (`accounts:lookup` for `check_revoked=True`), live Firebase App Check JWKS attestation verification, and real network writes to `gen-lang-client-0148336519` database `ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779`. **Intentionally NOT executed** in this workspace container (no project service account key provisioned and no external mutation performed). | **PENDING LIVE CREDENTIALS** | **YES** (`GOOGLE_APPLICATION_CREDENTIALS` / Cloud Run IAM SA + real client Firebase ID & App Check tokens) |

---

## 2. Specific SDK Verification Details (`backend/.venv`)

1. **`FirebaseAdminIdTokenVerifier` (`backend/app/security/firebase_auth.py`):**
   - Verified `firebase_admin.auth.verify_id_token(id_token, app=None, check_revoked=False, clock_skew_seconds=0)` is invoked with `check_revoked=True`.
   - Verified real unmocked malformed JWT `"Bearer not_a_valid_jwt"` triggers `InvalidIdTokenError` -> HTTP `401 INVALID_TOKEN` both in unit tests and against live `uvicorn app.main:app`.
   - Verified official `ExpiredIdTokenError` -> `401 TOKEN_EXPIRED`, `RevokedIdTokenError` -> `401 TOKEN_REVOKED`, `InvalidIdTokenError` -> `401 INVALID_TOKEN`, and `CertificateFetchError` / SDK service errors -> `503 AUTH_VERIFIER_UNAVAILABLE`.
2. **`FirebaseAdminAppCheckVerifier` (`backend/app/security/app_check.py`):**
   - Verified `firebase_admin.app_check.verify_token(token, app=None)` parses `app_id`/`sub` on valid claim payload, rejects real malformed `"not.a.real.appcheck"` (`ValueError`) with HTTP `403 APP_CHECK_INVALID` in `required` mode, rejects missing token with `401 APP_CHECK_REQUIRED`, and fails closed (`503`) if SDK is unavailable.
3. **`FirestoreSecurityStorage` & `google.cloud.firestore` (`v2.34.2`):**
   - Verified `firestore.client(database_id="ai-studio-android-yuzin-c60dc825-abb9-4820-ad53-f10156b21779")` initializes cleanly cleanly with `firebase-admin==6.9.0`.
   - Verified `Transaction` methods (`_clean_up`, `_begin`, `_commit`, `_rollback`, `set`, `delete`, `get`) match our `_run_transaction` retry loop and real `google.api_core.exceptions.Aborted` / `DeadlineExceeded` map to bounded retries and `503 STORAGE_UNAVAILABLE`.

---

## 3. Firebase Emulator & Live Credential Status

- Installed CLI checked: `firebase` `15.37.0` is present, but local Firestore Emulator Java archives (`~/.cache/firebase/emulators`) are not cached in this offline container, and container metadata ADC belongs to host sandbox project `ais-asia-northeast1-67f6f4febb` rather than `gen-lang-client-0148336519`.
- **Pre-production Cloud Staging Gate:** Once deployed to Cloud Run (or tested against staging with a real `gen-lang-client-0148336519` IAM service account having `roles/datastore.user` and `roles/firebaseauth.viewer`), run one live smoke test with a real signed-in Android client Firebase ID Token + App Check debug/Play Integrity token before enabling Cloud Run traffic.
